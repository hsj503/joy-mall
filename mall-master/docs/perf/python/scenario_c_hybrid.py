"""场景 C：混合检索压测脚本**框架**（不执行真实压测、不填任何性能数字）。

两路对照（对齐 ``docs/performance-report.md`` §4 场景 C / §6.3 / 附录 B）：

* 基线 ``GET {baseline}/esProduct/search?keyword=<...>``（mall-search）；
* 混合 ``GET {base}/search/hybrid?keyword=<...>&topN=<N>&rrfK=<K>``（mall-ai，两路召回 + RRF 融合）。

``--arm`` 为必填，强制**纯 ES 基线**与 **ES + 向量 RRF** 分两次运行、写入不同 ``--out``、
分两张结果表；同一环境、同一并发梯度、同一查询集才可比（§7 对比表前提）。

**recall@10 不可计算**：需要先定义查询集 / 标注集来源与「相关商品」判定规则，
以及 ``ai_search_feedback.request_id`` 如何关联一次检索（``performance-report.md`` 附录 B 仍为 ``TODO``）。
本框架**不计算 recall@10、不填任何数字**；只采集接口 RT 与 ``source`` /
``esCount`` / ``vectorCount`` 分布，报告 §6.3 与附录 B 保持 ``TODO``。

ES 约束：本机 ES 7.17.3 无 IK 插件、无原生 knn；关键词路走既有 ES 查询，
向量路走 Dify 知识库 / mock 语义重排，不把向量硬塞进 ES。
"""

from __future__ import annotations

import argparse
import itertools
import sys
from pathlib import Path
from typing import List

sys.path.insert(0, str(Path(__file__).resolve().parent))

from common.http_client import DEFAULT_TIMEOUT_S, PerfHttpClient, run  # noqa: E402

ARMS = ("baseline", "hybrid")


def load_keywords(value: str) -> List[str]:
    """查询集：逗号分隔串，或每行一个 keyword 的文件（``#`` 为注释）。"""
    path = Path(value)
    if path.is_file():
        return [
            line.strip()
            for line in path.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.strip().startswith("#")
        ]
    return [item.strip() for item in value.split(",") if item.strip()]


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="场景 C：混合检索压测框架（--help 不请求任何服务）",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--base-url", required=True, help="mall-ai 地址（混合检索），如 <http://localhost:8083>")
    parser.add_argument("--baseline-url", required=True, help="mall-search 地址（纯 ES 基线），如 <http://localhost:8081>")
    parser.add_argument("--arm", required=True, choices=ARMS, help="本次运行的对照分组；两个 arm 必须分两次运行")
    parser.add_argument("--keywords", required=True, help="查询集：逗号分隔串或每行一个 keyword 的文件路径")
    parser.add_argument("--top-n", default=None, type=int, help="hybrid 的 topN 占位符 <N>；留空用接口默认值")
    parser.add_argument("--rrf-k", default=None, type=int, help="hybrid 的 rrfK 占位符 <K>；留空用接口默认值")
    parser.add_argument("--concurrency", required=True, type=int, help="并发线程数 <N>")
    parser.add_argument("--duration", required=True, type=float, help="压测时长（秒）<secs>")
    parser.add_argument("--out", required=True, help="原始输出路径，须指向 docs/perf/raw/<name>.json；不同 arm 用不同文件")
    parser.add_argument("--timeout", default=DEFAULT_TIMEOUT_S, type=float, help="单请求超时（秒），客户端配置非压测指标")
    parser.add_argument("--token", default=None, help="可选 JWT（hybrid 在 mall-ai 白名单内，通常不需要）")
    return parser


def main(argv: List[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    keywords = load_keywords(args.keywords)
    if not keywords:
        raise SystemExit("--keywords 解析后为空：请提供查询集（本框架不编造关键词）")

    if args.arm == "baseline":
        target, path = args.baseline_url, "/esProduct/search"
    else:
        target, path = args.base_url, "/search/hybrid"

    client = PerfHttpClient(
        target,
        token=args.token,
        timeout_s=args.timeout,
        pool_size=args.concurrency,
    )
    counter = itertools.count()

    def worker():
        keyword = keywords[next(counter) % len(keywords)]
        params = {"keyword": keyword}
        if args.arm == "hybrid":
            if args.top_n is not None:
                params["topN"] = args.top_n
            if args.rrf_k is not None:
                params["rrfK"] = args.rrf_k
        return client.request("GET", path, params=params, marker=f"{args.arm}:{keyword}")

    meta = {
        "scenario": "C 混合检索",
        "arm": args.arm,
        "interface": "GET " + path,
        "target": target,
        "query_set_size": len(keywords),
        "concurrency": args.concurrency,
        "duration_s": args.duration,
        "note": "纯 ES 基线与 RRF 混合必须分组；recall@10 需标注集，当前不可计算，保持 TODO",
    }
    run(worker, args.concurrency, args.duration, args.out, meta=meta)

    print("结果骨架已写入：" + args.out + "（arm=" + args.arm + "）")
    print("summary 字段：qps / p95 / p99 / error_rate / total / success / buckets（报告数值仍全部 TODO）")
    print("【对照红线】baseline 与 hybrid 必须分两次运行、写入不同 --out、分两张结果表；环境/并发梯度/数据集须一致。")
    print("【recall@10 不可计算】未定义查询集 / 标注集与「相关商品」判定规则，附录 B 仍 TODO；本框架不计算该指标、不填数字。")
    print("【来源分布】source / esCount / vectorCount 随 records 落盘；P95/P99 只统计接口 RT，不含异步链路。")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
