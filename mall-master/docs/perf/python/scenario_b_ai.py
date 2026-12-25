"""场景 B：AI 导购 / 文案 / 混合检索压测脚本**框架**（不执行真实压测、不填任何性能数字）。

接口（mall-ai）：``POST /ai/chat``、``POST /ai/copy``、``GET /ai/health``、
``GET|POST /search/hybrid``；C 端聚合入口 ``POST /portal/ai/chat`` 在 mall-portal。

两条硬规则（对齐 ``docs/performance-report.md`` §4 场景 B / §5 / §10）：

1. **``mock-mode=true`` 与 ``mock-mode=false`` 必须分两次运行、写入两个不同的 ``--out``，
   分两张结果表记录，禁止混算**。``--mode`` 为必填参数，强制显式分组。
   非 mock 且凭证为空时走降级链：导购 ``source=keyword_search``、文案 ``source=empty_result``，
   HTTP 仍为 200，不抛 500。
2. **AI 网关有用户级限流 ``@RateLimit(ai,10,60)``**，会把「限流拒绝」混入错误率。
   压测前需记录当前限流配置，或临时调大并写进报告；**本框架不修改服务端配置**，
   ``A0003 限流`` 由 ``common.metrics`` 单独分桶，不与系统错误混算。

``degraded`` / ``source`` 随每条 record 落盘；``ai_call_log`` 中 ``fallback=1`` 占比
用 ``docs/perf/python/common/reconcile.sql`` 按 ``module / provider`` 分组核对。
关键对照：AI 全量降级时，秒杀下单成功率 / P99 是否变化（本框架不自动做对照，需人工按两次运行比较）。
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional

sys.path.insert(0, str(Path(__file__).resolve().parent))

from common.http_client import DEFAULT_TIMEOUT_S, PerfHttpClient, run  # noqa: E402

ENDPOINTS = ("chat", "copy", "health", "hybrid")
MODES = ("mock", "non-mock")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="场景 B：AI 导购 / 文案 / 混合检索压测框架（--help 不请求任何服务）",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--base-url", required=True, help="mall-ai 地址，如 <http://localhost:8083>")
    parser.add_argument(
        "--mode",
        required=True,
        choices=MODES,
        help="本次运行所属的 mock 分组；true/false 必须分两次运行、分别落盘，禁止混算",
    )
    parser.add_argument("--endpoint", required=True, choices=ENDPOINTS, help="本次压测的接口")
    parser.add_argument("--hybrid-post", action="store_true", help="hybrid 走 POST（默认 GET）")
    parser.add_argument("--concurrency", required=True, type=int, help="并发线程数 <N>")
    parser.add_argument("--duration", required=True, type=float, help="压测时长（秒）<secs>")
    parser.add_argument("--out", required=True, help="原始输出路径，须指向 docs/perf/raw/<name>.json；不同 mode 用不同文件")
    parser.add_argument("--timeout", default=DEFAULT_TIMEOUT_S, type=float, help="单请求超时（秒），客户端配置非压测指标")
    parser.add_argument("--token", default=None, help="可选 JWT；/ai/copy 不在 mall-ai 白名单，直连需有效 token")
    parser.add_argument("--question", default=None, help="chat 的问题占位符 <question>")
    parser.add_argument("--member-id", default=None, type=int, help="chat 的 memberId 占位符 <memberId>")
    parser.add_argument("--session-id", default=None, type=int, help="chat 追问时的 sessionId 占位符 <sessionId>")
    parser.add_argument("--sku-id", default=None, type=int, help="copy 的真实 SKU ID 占位符 <skuId>")
    parser.add_argument("--copy-type", default="title", choices=("title", "detail", "script"), help="copy 的文案类型")
    parser.add_argument("--keyword", default=None, help="hybrid 的关键词占位符 <keyword>")
    parser.add_argument("--top-n", default=None, type=int, help="hybrid 的 topN 占位符 <N>；留空则用接口默认值")
    parser.add_argument("--rrf-k", default=None, type=int, help="hybrid 的 rrfK 占位符 <K>；留空则用接口默认值")
    return parser


def build_call(args: argparse.Namespace):
    """按 endpoint 构造 (method, path, params, body)；不在这里发请求。"""
    params: Optional[Dict[str, Any]] = None
    body: Optional[Dict[str, Any]] = None

    if args.endpoint == "chat":
        payload: Dict[str, Any] = {}
        if args.question is not None:
            payload["question"] = args.question
        if args.member_id is not None:
            payload["memberId"] = args.member_id
        if args.session_id is not None:
            payload["sessionId"] = args.session_id
        if args.top_n is not None:
            payload["topN"] = args.top_n
        return "POST", "/ai/chat", params, payload

    if args.endpoint == "copy":
        if args.sku_id is None:
            raise SystemExit("--endpoint copy 需要 --sku-id <skuId>（本框架不编造 SKU）")
        return "POST", "/ai/copy", params, {
            "skuId": args.sku_id,
            "type": args.copy_type,
            "extra": "",
        }

    if args.endpoint == "health":
        return "GET", "/ai/health", params, body

    # hybrid
    hybrid: Dict[str, Any] = {}
    if args.keyword is not None:
        hybrid["keyword"] = args.keyword
    if args.top_n is not None:
        hybrid["topN"] = args.top_n
    if args.rrf_k is not None:
        hybrid["rrfK"] = args.rrf_k
    if args.hybrid_post:
        return "POST", "/search/hybrid", params, hybrid
    return "GET", "/search/hybrid", (hybrid or None), body


def main(argv: List[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    method, path, params, body = build_call(args)

    client = PerfHttpClient(
        args.base_url,
        token=args.token,
        timeout_s=args.timeout,
        pool_size=args.concurrency,
    )

    def worker():
        return client.request(
            method, path, params=params, json_body=body, marker=f"{args.mode}:{args.endpoint}"
        )

    meta = {
        "scenario": "B AI 导购 / 文案 / 混合检索",
        "mode": args.mode,
        "endpoint": args.endpoint,
        "http_method": method,
        "path": path,
        "base_url": args.base_url,
        "concurrency": args.concurrency,
        "duration_s": args.duration,
        "note": "mock 与 non-mock 必须分组统计；A0003 限流单独分桶；降级率用 ai_call_log 核对",
    }
    run(worker, args.concurrency, args.duration, args.out, meta=meta)

    print("结果骨架已写入：" + args.out + "（mode=" + args.mode + "）")
    print("summary 字段：qps / p95 / p99 / error_rate / total / success / buckets（报告数值仍全部 TODO）")
    print("【分组红线】mock-mode=true 与 false 必须分两次运行、写入不同 --out、分两张结果表，禁止混算。")
    print("【限流干扰】@RateLimit(ai,10,60) 会干扰结果：需记录当前限流配置或临时调大并写入报告；本框架不改服务端配置。")
    print("【降级核对】degraded / source 已随 records 落盘；ai_call_log 的 fallback=1 占比见 docs/perf/python/common/reconcile.sql。")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
