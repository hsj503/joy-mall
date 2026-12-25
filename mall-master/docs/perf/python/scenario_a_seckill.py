"""场景 A：秒杀下单压测脚本**框架**（只定义脚本，不执行真实压测、不填任何性能数字）。

接口：``POST {base}/portal/seckill/order?activityId=<activityId>``（带会员 JWT）。

要点（对齐 ``docs/performance-report.md`` §4 场景 A / §5 口径）：

* 用**多个不同会员的 JWT 池**轮换，验证「一人一单」与 ``uk_activity_member`` 幂等；
* 下单返回 ``0L``「排队中」**不等于订单已生成**，成功判定只按
  ``HTTP 2xx 且 CommonResult.code == 200``，最终落库靠对账 SQL 发现；
* 压测结束后**必须等 RabbitMQ ``mall.seckill.order.queue`` 队列清空**，
  再执行 ``docs/perf/python/common/reconcile.sql`` 核对超卖 / 丢单 / 重复订单；
* ``S0001 已抢完`` / ``S0002 重复下单`` 与系统错误分开分桶（由 ``common.metrics`` 处理）。

本机执行前需启动 MySQL / Redis / RabbitMQ / mall-portal，且活动已创建并上架预热。
本脚本本身不启动或停止任何中间件，也不改动服务端配置。
"""

from __future__ import annotations

import argparse
import itertools
import sys
from pathlib import Path
from typing import List

# 让 common/ 作为包被导入（脚本位于 docs/perf/python/ 下）
sys.path.insert(0, str(Path(__file__).resolve().parent))

from common.http_client import DEFAULT_TIMEOUT_S, PerfHttpClient, run  # noqa: E402


def load_token_pool(value: str) -> List[str]:
    """JWT 池：``--tokens`` 可以是逗号分隔串，或每行一个 token 的文件。

    文件行支持 ``memberId=token`` 形式（``=`` 之后取 token），``#`` 开头为注释。
    文件内容由使用者提供，本框架不内置任何凭证。
    """
    path = Path(value)
    if path.is_file():
        pool: List[str] = []
        for raw in path.read_text(encoding="utf-8").splitlines():
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            pool.append(line.split("=", 1)[1].strip() if "=" in line else line)
        return pool
    return [item.strip() for item in value.split(",") if item.strip()]


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="场景 A：秒杀下单压测框架（不执行真实压测时不请求任何服务）",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--base-url", required=True, help="mall-portal 地址，如 <http://localhost:8085>")
    parser.add_argument("--activity-id", required=True, help="秒杀活动 ID 占位符 <activityId>")
    parser.add_argument(
        "--tokens",
        required=True,
        help="多会员 JWT 池：逗号分隔串，或每行一个 token 的文件路径（不内置凭证）",
    )
    parser.add_argument("--concurrency", required=True, type=int, help="并发线程数 <N>")
    parser.add_argument("--duration", required=True, type=float, help="压测时长（秒）<secs>")
    parser.add_argument("--out", required=True, help="原始输出路径，须指向 docs/perf/raw/<name>.json")
    parser.add_argument("--timeout", default=DEFAULT_TIMEOUT_S, type=float, help="单请求超时（秒），客户端配置非压测指标")
    parser.add_argument("--idem-token", default=None, help="可选：Idempotent-Token 请求头值占位符")
    return parser


def main(argv: List[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    pool = load_token_pool(args.tokens)
    if not pool:
        raise SystemExit("--tokens 解析后为空：请提供至少一个会员 JWT（本框架不内置凭证）")

    default_headers = {"Idempotent-Token": args.idem_token} if args.idem_token else None
    client = PerfHttpClient(
        args.base_url,
        timeout_s=args.timeout,
        pool_size=args.concurrency,
        default_headers=default_headers,
    )
    counter = itertools.count()

    def worker():
        index = next(counter)
        slot = index % len(pool)
        return client.request(
            "POST",
            "/portal/seckill/order",
            params={"activityId": args.activity_id},
            token=pool[slot],
            marker=f"memberPool#{slot}",
        )

    meta = {
        "scenario": "A 秒杀下单",
        "interface": "POST /portal/seckill/order",
        "base_url": args.base_url,
        "activity_id": args.activity_id,
        "concurrency": args.concurrency,
        "duration_s": args.duration,
        "token_pool_size": len(pool),
        "note": "返回「排队中」不等于订单已生成；须等 MQ 队列清空后再核对 DB",
    }
    run(worker, args.concurrency, args.duration, args.out, meta=meta)

    print("结果骨架已写入：" + args.out)
    print("summary 字段：qps / p95 / p99 / error_rate / total / success / buckets（报告数值仍全部 TODO）")
    print("注意：下单返回「排队中」不等于订单已生成。")
    print("必须等 RabbitMQ 队列 mall.seckill.order.queue 清空后，再执行核对 SQL：")
    print("  docs/perf/python/common/reconcile.sql")
    print("核对口径见 docs/performance-report.md §5 与附录 A。")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
