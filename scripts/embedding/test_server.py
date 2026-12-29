"""Offline tests with a tiny tokenizer and a stand-in for the ONNX session."""

from http.client import HTTPConnection
import io
import json
from pathlib import Path
import threading
import unittest
from unittest.mock import Mock, patch

import numpy as np
import tokenizers

import server


class EncoderTests(unittest.TestCase):
    def setUp(self):
        tiny = tokenizers.Tokenizer.from_str("""{
            "version":"1.0",
            "model":{"type":"WordLevel","unk_token":"<unk>",
                     "vocab":{"<s>":0,"<pad>":1,"</s>":2,"<unk>":3,"x":4}},
            "pre_tokenizer":{"type":"WhitespaceSplit"},
            "post_processor":{"type":"RobertaProcessing","sep":["</s>",2],
                              "cls":["<s>",0],"trim_offsets":true,"add_prefix_space":true}
        }""")
        with patch.object(server.tokenizers, "Tokenizer") as loader, \
                patch.object(server.ort, "InferenceSession") as session:
            loader.from_file.return_value = tiny
            self.encoder = server.Encoder(Path("."), threads=1)
            self.run_model = session.return_value.run

    def test_padding_truncation_and_normalized_cls(self):
        hidden = np.full((2, 256, 1024), 10, dtype=np.float32)
        hidden[:, 0, :] = 0
        hidden[:, 0, :2] = [[3, 4], [0, -2]]
        self.run_model.return_value = [hidden]
        vectors = self.encoder.embed(["x", "x " * 300])
        outputs, inputs = self.run_model.call_args.args
        self.assertEqual(outputs, ["last_hidden_state"])
        self.assertEqual(inputs["input_ids"].shape, (2, 256))
        self.assertEqual(inputs["input_ids"].dtype, np.int64)
        np.testing.assert_equal(inputs["input_ids"][0, :4], [0, 4, 2, 1])
        np.testing.assert_equal(inputs["attention_mask"].sum(axis=1), [3, 256])
        self.assertEqual(inputs["input_ids"][1, -1], 2)
        np.testing.assert_allclose(np.asarray(vectors)[:, :2], [[0.6, 0.8], [0, -1]])
        np.testing.assert_allclose(np.linalg.norm(vectors, axis=1), [1, 1])

    def test_invalid_model_output(self):
        for value, dim in [(0, 1024), (np.nan, 1024), (np.inf, 1024), (1, 512)]:
            with self.subTest(value=value, dim=dim), self.assertRaises(ValueError):
                self.run_model.return_value = [np.full((1, 3, dim), value)]
                self.encoder.embed(["x"])


class HttpTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.encoder = Mock()
        cls.service = server.EmbeddingServer(0, cls.encoder)
        cls.addClassCleanup(cls.service.server_close)
        worker = threading.Thread(target=cls.service.serve_forever)
        worker.start()
        cls.addClassCleanup(worker.join)
        cls.addClassCleanup(cls.service.shutdown)

    def setUp(self):
        self.encoder.reset_mock(side_effect=True)

    def request(self, body=None, path="/v1/embeddings", content_type="application/json"):
        conn = HTTPConnection(*self.service.server_address, timeout=3)
        self.addCleanup(conn.close)
        if body is None:
            conn.request("GET", path)
        else:
            raw = body if isinstance(body, bytes) else json.dumps(body).encode()
            conn.request("POST", path, raw, {"Content-Type": content_type})
        response = conn.getresponse()
        return response.status, json.loads(response.read())

    def test_health(self):
        self.assertEqual(self.service.server_address[0], "127.0.0.1")
        self.assertEqual(self.request(path="/health"), (200, {"model": "bge-m3", "dimension": 1024}))
        self.assertEqual(self.request(path="/v1/embeddings")[0], 404)

    def test_single_and_batch_order(self):
        for texts in [["退款"], ["文" * 2048] + [str(i) for i in range(15)]]:
            vectors = [[float(i)] * 1024 for i in range(len(texts))]
            self.encoder.embed.return_value = vectors
            status, body = self.request({"model": "bge-m3", "input": texts[0] if len(texts) == 1 else texts})
            self.assertEqual(status, 200)
            self.encoder.embed.assert_called_with(texts)
            self.assertEqual(body["model"], "bge-m3")
            self.assertEqual([item["index"] for item in body["data"]], list(range(len(texts))))
            self.assertEqual([item["embedding"] for item in body["data"]], vectors)

    def test_bad_requests_never_reach_model(self):
        for value in [None, [], "", "  ", 1, ["x", 2], ["x"] * 17, "x" * 2049, "\ud800"]:
            with self.subTest(value=value):
                self.assertEqual(self.request({"model": "bge-m3", "input": value})[0], 400)
        self.assertEqual(self.request({"model": "other", "input": "x"})[0], 400)
        self.assertEqual(self.request(b"{")[0], 400)
        self.assertEqual(self.request(b"x" * (server.MAX_BODY + 1))[0], 413)
        self.assertEqual(self.request(b"{}", content_type="text/plain")[0], 415)
        self.encoder.embed.assert_not_called()

    def test_inference_error_keeps_text_private(self):
        self.encoder.embed.side_effect = RuntimeError("private-input")
        with patch("sys.stderr", new_callable=io.StringIO) as logs:
            status, body = self.request({"model": "bge-m3", "input": "private-input"})
        self.assertEqual(status, 500)
        self.assertNotIn("private-input", json.dumps(body))
        self.assertEqual(logs.getvalue(), "")


if __name__ == "__main__":
    unittest.main()
