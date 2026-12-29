"""Loopback-only dense embeddings using a local quantized Xenova/bge-m3 export."""

import argparse
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from pathlib import Path

import numpy as np
import onnxruntime as ort
import tokenizers


MODEL = "bge-m3"
DIMENSION = 1024
MAX_BODY = 512 * 1024
MAX_BATCH = 16
MAX_CHARS = 2048
MAX_TOKENS = 256


class Encoder:
    def __init__(self, model_dir: Path, threads: int):
        tokenizers.set_max_threads(1)
        tokenizer = tokenizers.Tokenizer.from_file(model_dir / "tokenizer.json")
        tokenizer.truncation = tokenizers.Truncation(max_length=MAX_TOKENS)
        # XLM-R uses ID 0 for CLS and ID 1 for right padding.
        tokenizer.padding = tokenizers.Padding(pad_id=1, pad_token="<pad>")
        self.tokenizer = tokenizer.compile()

        options = ort.SessionOptions()
        options.intra_op_num_threads = threads
        options.inter_op_num_threads = 1
        self.session = ort.InferenceSession(
            str(model_dir / "model_quantized.onnx"),
            sess_options=options,
            providers=["CPUExecutionProvider"],
        )

    def embed(self, texts: list[str]) -> list[list[float]]:
        batch = self.tokenizer.encode_batch(texts, add_special_tokens=True)
        inputs = {
            "input_ids": np.asarray([item.ids for item in batch], dtype=np.int64),
            "attention_mask": np.asarray([item.attention_mask for item in batch], dtype=np.int64),
        }
        (hidden,) = self.session.run(["last_hidden_state"], inputs)
        cls = hidden[:, 0, :].astype(np.float32, copy=False)
        if cls.shape != (len(texts), DIMENSION):
            raise ValueError("Unexpected embedding shape")
        norms = np.linalg.norm(cls, axis=1, keepdims=True)
        if not np.isfinite(norms).all() or (norms == 0).any():
            raise ValueError("Invalid embedding norm")
        return (cls / norms).tolist()


def parse_input(raw: bytes) -> list[str]:
    body = json.loads(raw.decode("utf-8"))
    if not isinstance(body, dict) or body.get("model") != MODEL:
        raise ValueError("Invalid model")
    texts = body.get("input")
    if isinstance(texts, str):
        texts = [texts]
    if not isinstance(texts, list) or not 1 <= len(texts) <= MAX_BATCH:
        raise ValueError("Invalid batch")
    for text in texts:
        if not isinstance(text, str) or len(text) > MAX_CHARS or not text.strip():
            raise ValueError("Invalid text")
        text.encode("utf-8")  # Reject unpaired surrogates from JSON escapes.
    return texts


class Handler(BaseHTTPRequestHandler):
    timeout = 10

    def log_message(self, *args):
        pass  # Keep request paths and text out of logs.

    def send_json(self, status, body):
        payload = json.dumps(body, separators=(",", ":"), allow_nan=False).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(payload)

    def send_error(self, code, *args, **kwargs):
        self.send_json(code, {"error": "request rejected"})

    def do_GET(self):
        if self.path != "/health":
            return self.send_error(404)
        self.send_json(200, {"model": MODEL, "dimension": DIMENSION})

    def do_POST(self):
        if self.path != "/v1/embeddings":
            return self.send_error(404)
        if self.headers.get_content_type() != "application/json":
            return self.send_error(415)
        lengths = self.headers.get_all("Content-Length", [])
        if "Transfer-Encoding" in self.headers or len(lengths) != 1:
            return self.send_error(400)
        length = lengths[0]
        if not length.isascii() or not length.isdigit():
            return self.send_error(400)
        if len(length) > 10:
            return self.send_error(413)
        size = int(length)
        if size > MAX_BODY:
            self.send_error(413)
            # On Windows, closing with an unread upload can reset the connection
            # before the client sees the 413. Discard only a bounded amount.
            self.connection.settimeout(0.05)
            self.rfile.read(min(size, 2 * MAX_BODY))
            return
        try:
            raw = self.rfile.read(size)
            if len(raw) != size:
                return self.send_error(400)
            texts = parse_input(raw)
        except (ValueError, RecursionError):
            return self.send_error(400)
        try:
            vectors = self.server.encoder.embed(texts)
        except Exception:
            return self.send_json(500, {"error": "embedding failed"})
        self.send_json(200, {
            "object": "list",
            "model": MODEL,
            "data": [
                {"object": "embedding", "index": i, "embedding": vector}
                for i, vector in enumerate(vectors)
            ],
        })


class EmbeddingServer(HTTPServer):
    # One batch at a time limits peak model memory and CPU usage.
    request_queue_size = 8

    def __init__(self, port: int, encoder: Encoder):
        self.encoder = encoder
        super().__init__(("127.0.0.1", port), Handler)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model-dir", required=True, type=Path)
    parser.add_argument("--port", type=int, default=18084)
    parser.add_argument("--threads", type=int, choices=range(1, 17), default=4)
    args = parser.parse_args()
    with EmbeddingServer(args.port, Encoder(args.model_dir, args.threads)) as server:
        print(f"Serving {MODEL} on 127.0.0.1:{server.server_port}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
