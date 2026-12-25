"""HTTP 压测客户端 + 通用压测驱动器。

职责：

* ``PerfHttpClient``：``requests.Session`` 连接池、JWT 头、超时、
  ``CommonResult.code == 200`` 成功判定、业务失败码分桶
  （``S0001 已抢完`` / ``S0002 重复下单`` / ``A0003 限流`` 与系统错误**分开**）。
* ``run``：``ThreadPoolExecutor`` 线程池 + 时长控制 + 结果骨架落盘到
  ``docs/perf/raw/``，返回 ``metrics.summarize`` 的结果字典。

本模块不执行任何真实压测、不预先填入任何性能数字，也不改动服务端配置。
所有 QPS / P95 / P99 / 错误率 / 超卖数 / recall@10 在报告中一律保持 ``TODO``。
"""

from __future__ import annotations

import json
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional

import requests
from requests.adapters import HTTPAdapter

from .metrics import (
    BUCKET_SYSTEM_ERROR,
    SUCCESS_CODE,
    classify_bucket,
    summarize,
)

# 客户端配置常量（协议 / 客户端参数，不是压测指标）：
# 默认超时与 mall-ai 网关 8s 闸门对齐；连接池大小由场景按 --concurrency 传入。
DEFAULT_TIMEOUT_S = 8.0


class PerfHttpClient:
    """带连接池、JWT 头与统一 record 产出的轻量 HTTP 客户端。"""

    def __init__(
        self,
        base_url: str,
        *,
        token: Optional[str] = None,
        timeout_s: float = DEFAULT_TIMEOUT_S,
        pool_size: int = 1,
        default_headers: Optional[Dict[str, str]] = None,
    ) -> None:
        self.base_url = base_url.rstrip("/")
        self.token = token
        self.timeout_s = timeout_s
        self.default_headers = dict(default_headers or {})
        self.session = requests.Session()
        adapter = HTTPAdapter(
            pool_connections=max(1, pool_size),
            pool_maxsize=max(1, pool_size),
        )
        self.session.mount("http://", adapter)
        self.session.mount("https://", adapter)

    def _headers(self, token: Optional[str] = None) -> Dict[str, str]:
        headers = dict(self.default_headers)
        chosen = token if token is not None else self.token
        if chosen:
            # 与 mall-admin-web/src/utils/http.ts 一致：直接把 token 放到 Authorization。
            headers["Authorization"] = chosen
        return headers

    def request(
        self,
        method: str,
        path: str,
        *,
        params: Optional[Dict[str, Any]] = None,
        json_body: Optional[Dict[str, Any]] = None,
        token: Optional[str] = None,
        marker: Optional[str] = None,
    ) -> Dict[str, Any]:
        """发一次请求并返回一条 record；任何异常都落入 ``system_error`` 桶，不向外抛。

        record 字段：``ts`` / ``url`` / ``method`` / ``marker`` / ``http_ok`` /
        ``status_code`` / ``code`` / ``ok`` / ``latency_ms`` / ``bucket`` /
        ``biz_code`` / ``degraded`` / ``source`` / ``error``。
        """
        url = self.base_url + path
        started = time.perf_counter()
        record: Dict[str, Any] = {
            "ts": started,
            "url": url,
            "method": method,
            "marker": marker,
            "http_ok": False,
            "status_code": None,
            "code": None,
            "ok": False,
            "latency_ms": None,
            "bucket": BUCKET_SYSTEM_ERROR,
            "biz_code": None,
            "degraded": None,
            "source": None,
            "error": None,
        }
        try:
            response = self.session.request(
                method,
                url,
                params=params,
                json=json_body,
                headers=self._headers(token),
                timeout=self.timeout_s,
            )
            record["latency_ms"] = (time.perf_counter() - started) * 1000.0
            record["status_code"] = response.status_code
            record["http_ok"] = 200 <= response.status_code < 300
            try:
                payload = response.json()
            except ValueError:
                payload = None
            if isinstance(payload, dict):
                record["code"] = payload.get("code")
                data = payload.get("data")
                if isinstance(data, dict):
                    record["degraded"] = data.get("degraded")
                    record["source"] = data.get("source")
            record["ok"] = bool(record["http_ok"] and record["code"] == SUCCESS_CODE)
            record["bucket"] = classify_bucket(record["http_ok"], record["code"])
            if not record["ok"] and record["code"] is not None:
                record["biz_code"] = str(record["code"])
        except Exception as exc:  # requests 异常 / JSON 异常 / 其它任意异常都不阻断压测
            record["latency_ms"] = (time.perf_counter() - started) * 1000.0
            record["error"] = type(exc).__name__
            record["bucket"] = BUCKET_SYSTEM_ERROR
        return record


def run(
    worker_fn: Callable[[], Dict[str, Any]],
    concurrency: int,
    duration_s: float,
    out_path: str,
    *,
    meta: Optional[Dict[str, Any]] = None,
) -> Dict[str, Any]:
    """通用压测驱动器：线程池跑满 ``duration_s``，把结果骨架写入 ``out_path``。

    ``worker_fn`` 每次调用返回一条 record。``--out`` 应指向 ``docs/perf/raw/`` 下的
    ``.json`` 文件；``meta`` 记录场景 / mock 模式 / 并发梯度等上下文，
    **不要**把任何压测结果数字写进 meta。

    :return: ``metrics.summarize`` 的结果字典；真实压测前不会包含任何结果数值。
    """
    if concurrency < 1:
        raise ValueError("concurrency 必须 >= 1")
    if duration_s <= 0:
        raise ValueError("duration_s 必须 > 0")

    records: List[Dict[str, Any]] = []
    lock = threading.Lock()
    started = time.perf_counter()
    deadline = started + duration_s

    def loop() -> None:
        while time.perf_counter() < deadline:
            record = worker_fn()
            with lock:
                records.append(record)

    with ThreadPoolExecutor(max_workers=concurrency) as executor:
        futures = [executor.submit(loop) for _ in range(concurrency)]
        for future in futures:
            future.result()

    elapsed = time.perf_counter() - started
    summary = summarize(records, elapsed)
    output = {
        "meta": dict(meta or {}),
        "elapsed_s": elapsed,
        "summary": summary,
        "records": records,
    }
    path = Path(out_path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        json.dumps(output, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return summary
