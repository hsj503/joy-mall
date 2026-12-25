"""压测指标计算 —— 只用 Python 标准库，不依赖 numpy。

口径严格对齐 ``docs/performance-report.md`` §5「指标定义与计算口径」：

* 「成功」= HTTP 2xx **且** ``CommonResult.code == 200``；下单返回「排队中」计入成功，
  但最终是否落库要靠对账 SQL 发现，不在这里判断。
* QPS = 成功请求数 / 压测时长（秒）。
* P95 / P99 = 接口响应时间分位；**默认只统计接口 RT，不含 Consumer 异步落库时间**。
* 错误率 = (非 2xx + 业务失败码) / 总请求数；业务失败码与系统错误**分开分桶，不混算**。

本模块只定义「怎么算」，不产生任何压测结果。
所有 QPS / P95 / P99 / 错误率 / 超卖数 / recall@10 在报告中一律保持 ``TODO``；
空样本返回 ``None``，避免凭空产生「看起来像结果」的数字。
"""

from __future__ import annotations

import math
from typing import Any, Dict, Iterable, List, Optional, Sequence

__all__ = [
    "SUCCESS_CODE",
    "BIZ_FAILURE_BUCKETS",
    "BUCKET_SUCCESS",
    "BUCKET_HTTP_ERROR",
    "BUCKET_SYSTEM_ERROR",
    "BUCKET_OTHER_BIZ",
    "ALL_BUCKETS",
    "classify_bucket",
    "percentile",
    "summarize",
]

# 协议常量：CommonResult.code == 200 才算业务成功（配合 HTTP 2xx 使用）。不是压测指标。
SUCCESS_CODE = 200

# 业务失败码：属于「预期内的业务拒绝」，不是系统错误，必须单独分桶。
# 数字码取自 mall-common 的 AiErrorCode（A0003=10003 / S0001=20001 / S0002=20002）。
BIZ_FAILURE_BUCKETS = {
    10003: "A0003 限流",
    20001: "S0001 已抢完",
    20002: "S0002 重复下单",
}

BUCKET_SUCCESS = "success"
BUCKET_HTTP_ERROR = "http_error"
BUCKET_SYSTEM_ERROR = "system_error"
BUCKET_OTHER_BIZ = "other_biz_failure"

ALL_BUCKETS: List[str] = (
    [BUCKET_SUCCESS, BUCKET_HTTP_ERROR, BUCKET_SYSTEM_ERROR, BUCKET_OTHER_BIZ]
    + [name for _, name in sorted(BIZ_FAILURE_BUCKETS.items())]
)


def classify_bucket(http_ok: bool, code: Optional[int]) -> str:
    """把一次请求按口径归入某个桶。

    :param http_ok: 是否 HTTP 2xx
    :param code: ``CommonResult.code``；解析不到响应体时为 ``None``
    :return: 桶名
    """
    if not http_ok:
        return BUCKET_HTTP_ERROR
    if code is None:
        return BUCKET_SYSTEM_ERROR
    if code == SUCCESS_CODE:
        return BUCKET_SUCCESS
    return BIZ_FAILURE_BUCKETS.get(code, BUCKET_OTHER_BIZ)


def percentile(latencies: Sequence[float], p: float) -> Optional[float]:
    """线性插值百分位，自己实现（不依赖 numpy）。

    ``p`` 传 95 / 99 这类**百分位定义值**；空样本返回 ``None``。
    """
    if not 0.0 <= p <= 100.0:
        raise ValueError("百分位 p 必须落在 [0, 100]")
    samples: List[float] = [float(x) for x in latencies if x is not None]
    if not samples:
        return None
    samples.sort()
    if len(samples) == 1:
        return samples[0]
    rank = (p / 100.0) * (len(samples) - 1)
    low = math.floor(rank)
    high = math.ceil(rank)
    if low == high:
        return samples[int(rank)]
    weight = rank - low
    return samples[low] + weight * (samples[high] - samples[low])


def summarize(
    records: Iterable[Dict[str, Any]], duration_s: Optional[float] = None
) -> Dict[str, Any]:
    """汇总一批 record，返回 ``{qps, p95, p99, error_rate, total, success, buckets}``。

    record 由 ``http_client.PerfHttpClient.request`` 产出，至少包含
    ``bucket`` / ``http_ok`` / ``code`` / ``latency_ms`` 字段。

    * ``error_rate`` 按 §5 口径为 ``(非 2xx + 业务失败码) / 总请求数``，
      等价于 ``(total - success) / total``；各失败原因仍保留在 ``buckets`` 里便于分桶分析。
    * ``duration_s`` 由压测驱动器显式传入；为空或非法时 ``qps`` 返回 ``None``。
    * 分位数默认统计**全部请求的接口 RT**；是否剔除失败请求的 RT 属 §5 标注的
      ``TODO 定口径``，调整时只改这里，不要改报告表格。
    """
    items = list(records)
    total = len(items)
    buckets: Dict[str, int] = {name: 0 for name in ALL_BUCKETS}
    latencies: List[float] = []
    success = 0

    for record in items:
        bucket = record.get("bucket") or classify_bucket(
            bool(record.get("http_ok")), record.get("code")
        )
        buckets[bucket] = buckets.get(bucket, 0) + 1
        if bucket == BUCKET_SUCCESS:
            success += 1
        latency = record.get("latency_ms")
        if latency is not None:
            latencies.append(float(latency))

    window = duration_s if (duration_s is not None and duration_s > 0) else None
    return {
        "qps": (success / window) if window else None,
        "p95": percentile(latencies, 95.0),
        "p99": percentile(latencies, 99.0),
        "error_rate": ((total - success) / total) if total else None,
        "total": total,
        "success": success,
        "buckets": buckets,
    }
