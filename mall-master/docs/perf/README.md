# 压测脚本框架 —— mall A+B 二次开发（T05 / C6）

[T15 商品筛选对比](../phase-15.md)用 60 道回归题和 36 道保留题复核修复效果。[对比工具](t15/README.md)支持完全离线复算。

[T14 商品检索报告](../phase-14.md)及[离线评估工具](t14/README.md)覆盖 60 道标注题和 BGE-M3、Qdrant 的本机短测。T08 的[导购与检索验证](../phase-8.md)及[离线核验工具](t08/README.md)覆盖模拟网关、故障降级与真实 ES 查询。[秒杀工具](node/README.md)用于 T07 与 T07.1。以下保留早期 Python 方案。

> **文档状态：框架已有初步实测。** 2026-12-12 用户授权后完成本机1/10/50线程测试，详见 [实测报告](results-2026-12-12.md) 与 [原始记录](raw/2026-12-12/manifest.json)。新增 `python/scenario_bounded.py` 支持专用多会员有限批次；原有三个脚本保留。
>
> 本轮为小数据集、同机、mock AI的初步基线；正式目标表与未测项继续为 `TODO`，不能外推1000并发或生产容量。已测数字均附原始证据；本目录不保存JWT、密码或API凭证。
>
> 文中出现的 `code == 200`（统一返回码）、业务失败码（`10003` / `20001` / `20002`）、
> 百分位定义值、请求超时 / 连接池配置、`topN` / `rrfK` 等接口参数，
> **均为协议与客户端常量，不是压测结果**。
>
> 规范源优先级：[`../performance-report.md`](../performance-report.md) > 本目录。
> 关联：[`../design-ab.md`](../design-ab.md) §7.6、[`../architecture.md`](../architecture.md) §5、
> [`../environment.md`](../environment.md)、[`../phase-0.md`](../phase-0.md)。

---

## 1. 本机工具可行性结论（只读静态探测，未启动任何服务）

| 工具 | 结论 | 说明 |
|---|---|---|
| **Python + `requests` + `ThreadPoolExecutor` + `time.perf_counter`** | **主方案** | Python `python`，`requests` 已装；指标计算只用标准库 `math` / `json`，**不依赖 numpy**；零安装、可控并发、原始记录直接落 JSON |
| `curl` | 辅助 | `C:/Windows/system32/curl`，用于 HTTP 冒烟与 ES 只读观测 |
| `redis-cli.exe` | 辅助 | PATH 内**未见**，绝对路径 `C:\Program Files\Redis\redis-cli.exe`；只读 `GET` / `SCARD` 观测库存终值与孤儿预扣 |
| `mysql.exe` | 辅助 | 绝对路径 `E:\develop\MySQL\MySQL Server 8.0\bin\mysql`；执行 [`python/common/reconcile.sql`](python/common/reconcile.sql) |
| RabbitMQ 管理台 | 辅助 | `http://localhost:15672`（`guest/guest`），`GET /api/queues` 观察队列深度；**需启动服务后** |
| `redis-benchmark.exe` | **不能替代 HTTP 压测** | 只做 Redis 侧基准，无法反映接口 RT / MQ 削峰 / 异步落库链路 |
| `JMeter` / `wrk` / `ab` / `hey` | **本机未见** | PATH 与常见安装路径均未找到；如确需使用，需人工提供安装路径并补充 `.jmx` 等脚本 |
| `locust` / `aiohttp` / `matplotlib` | **本机未见** | Python 环境未安装，本框架不依赖它们 |
| `autocannon` | **未见 / 需确认** | `npx` 会联网下载，未确认前不使用 |
| Node 原生 `fetch` | **备选方案** | Node 22.23.4 可用；需要时另写等价场景脚本，本框架当前用 Python |
| `mvn` | PATH 内**未见** | 绝对路径 `E:\develop\JetBrains\IntelliJ IDEA 2026.2.3\plugins\maven-plugin\lib\maven3\bin\mvn`；构建/测试须带 `-Ddocker.skip=true`，跑测试须带 `-DskipTests=false` |

**环境硬约束**：JDK 17（`E:\develop\jdk-17.0.21.1+2`，JDK 21 会导致 BCrypt/JCE 验签失败）；
MySQL `root/<占位密码>` + `allowPublicKeyRetrieval=true`；Redis 3.0.504（库存值可能是
Jackson 带引号字符串，Lua 用 `SET` 归一化，勿用 `DECRBY`）；RabbitMQ 3.13.7 dev 配置统一
`virtual-host: /` + `guest/guest`；ES 7.17.3（`xpack.ml.enabled: false`，**无 IK 插件、无原生 knn**，
`pms` 索引需预创建）。应用端口：admin 8080 / search 8081 / demo 8082 / ai 8083 / portal 8085。

---

## 2. 目录结构

```
docs/perf/
├── README.md                         本文件
├── raw/
│   └── 2026-12-12/                    首轮原始输出、夹具标识、环境、对账与SHA256
└── python/
    ├── common/
    │   ├── metrics.py                 指标计算：percentile / summarize / 分桶口径（纯标准库）
    │   ├── http_client.py              PerfHttpClient（Session 池 / JWT / 超时 / 成功判定 / 分桶）+ run 驱动器
    │   └── reconcile.sql               核对 SQL + Redis / MQ / ES 只读观测命令
    ├── scenario_a_seckill.py          场景 A：秒杀下单
    ├── scenario_b_ai.py               场景 B：AI 导购 / 文案 / 混合检索
    └── scenario_c_hybrid.py          场景 C：混合检索（纯 ES 基线 vs RRF 融合）
```

---

## 3. 统一 CLI 与执行命令

三个场景共用同一组参数形状：

```
--base-url <url> --concurrency <N> --duration <secs> --out docs/perf/raw/<name>.json [--timeout <secs>]
```

定义 Python 变量（PowerShell / Bash 各自设路径，下面用 `<PY>` 代称）：

```
<PY> = python
```

**只验证框架（不联网、不请求服务、不执行压测）**

```bash
# --help：argparse 直接退出，不会发起任何请求
<PY> docs/perf/python/scenario_a_seckill.py --help
<PY> docs/perf/python/scenario_b_ai.py --help
<PY> docs/perf/python/scenario_c_hybrid.py --help

# 语法检查（把 .pyc 写到临时目录，避免污染 docs/perf/）
PYTHONPYCACHEPREFIX=<tmp> <PY> -m py_compile \
  docs/perf/python/common/metrics.py \
  docs/perf/python/common/http_client.py \
  docs/perf/python/scenario_a_seckill.py \
  docs/perf/python/scenario_b_ai.py \
  docs/perf/python/scenario_c_hybrid.py
```

**真实压测（本框架未执行；执行前须完成 §7 前置检查并启动服务）**

```bash
# 场景 A：秒杀下单（多会员 JWT 池，验证一人一单）
<PY> docs/perf/python/scenario_a_seckill.py \
  --base-url <http://portal> --activity-id <activityId> --tokens <tokens-file> \
  --concurrency <N> --duration <secs> --out docs/perf/raw/<name>.json

# 场景 B：必须按 mock 分组跑两次，写入两个不同 --out
<PY> docs/perf/python/scenario_b_ai.py \
  --base-url <http://ai> --mode mock --endpoint chat \
  --question <question> --concurrency <N> --duration <secs> --out docs/perf/raw/<name-mock>.json
<PY> docs/perf/python/scenario_b_ai.py \
  --base-url <http://ai> --mode non-mock --endpoint chat \
  --question <question> --concurrency <N> --duration <secs> --out docs/perf/raw/<name-nonmock>.json

# 场景 C：必须按对照分组跑两次，写入两个不同 --out
<PY> docs/perf/python/scenario_c_hybrid.py \
  --base-url <http://ai> --baseline-url <http://search> --arm baseline \
  --keywords <keywords-file> --concurrency <N> --duration <secs> --out docs/perf/raw/<name-baseline>.json
<PY> docs/perf/python/scenario_c_hybrid.py \
  --base-url <http://ai> --baseline-url <http://search> --arm hybrid \
  --keywords <keywords-file> --top-n <N> --rrf-k <K> \
  --concurrency <N> --duration <secs> --out docs/perf/raw/<name-hybrid>.json
```

> `<...>` 全部为占位符，需替换为真实值；脚本不内置任何 JWT、API Key 或数据库密码。
> `--out` 必须指向 `docs/perf/raw/`，归档后报告里每个数字都要能追溯到该原始输出路径。
> `token` 文件每行一个 JWT（支持 `memberId=token`，`#` 为注释）；`keywords` 文件每行一个查询词。

---

## 4. 环境与机器规格（**全部 `TODO`，执行前必须填**）

| 项 | 值 |
|---|---|
| CPU 型号 / 核数 | `TODO` |
| 内存 | `TODO` |
| 磁盘类型 | `TODO` |
| 操作系统 | `TODO` |
| **压测机与被压测机是否同机** | `TODO`（同机会互相争抢资源，必须记录） |
| JVM 参数（堆大小 / GC） | `TODO` |
| 连接池配置（Druid / Redis / RabbitMQ） | `TODO` |
| 网络环境 | `TODO` |
| 并发梯度（级数与各级并发） | `TODO` |
| 压测时长 | `TODO` |
| 数据集 / 查询集与标注集来源 | `TODO` |
| `ai.provider.mock-mode` 取值 | `TODO`（分组依据，必须记录） |
| `@RateLimit` 实际配置 | `TODO`（见 §6） |

> **压测机与被压测机同机会争抢 CPU / 内存 / 连接池，观测值会偏低。**
> 机器规格不填，则 `../AGENT.md` Phase 8 与 `../performance-report.md` §1.2 的
> **并发目标 / P99 目标**（均为**目标值，不是实测结果**）是否现实无法判定；
> 这些目标值连同所有实测结果一律保持 `TODO` 待实测校准，**不得当作结果写进简历或作品集**。

---

## 5. 指标定义与计算口径（照抄 `../performance-report.md` §5，定义先于数字）

| 指标 | 口径 |
|---|---|
| 并发数 | 压测工具同时发起的请求线程 / 连接数；需与机器规格一起记录 |
| **QPS** | **成功请求数 / 压测时长**。「成功」固定为 **HTTP 2xx 且 `CommonResult.code == 200`**；**下单返回「排队中」计入成功**，但最终落库失败要靠对账发现 |
| **P95 / P99** | 响应时间的 95 / 99 分位，**只统计接口 RT（默认不含 Consumer 异步落库时间）**；本框架用 `metrics.percentile` 线性插值自行实现，不依赖 numpy |
| **错误率** | `(非 2xx + 业务失败码) / 总请求数`；`S0001 已抢完` / `S0002 重复下单` / `A0003 限流` 与系统错误**分开分桶，不混算**（`metrics.summarize().buckets`） |
| **超卖数** | `max(0, 有效订单数 - 活动配置库存)`；**有效订单排除 `status=3 已关闭` / `4 失败`**；须同时核对 Redis 终值与 DB 订单数 |
| **丢单数** | `预扣成功次数 - 有效订单数`，**须等 `mall.seckill.order.queue` 队列清空后统计**，区分「仍在排队未落库」与「真的丢了」 |
| 重复订单数 | `SELECT activity_id, member_id, COUNT(*) ... HAVING c > 1`，由 `uk_activity_member` 唯一索引保证，但仍需实测填值 |
| AI 降级率 | `ai_call_log` 中 `fallback=1` / 总调用数，**按 `mock-mode` 取值分组**；8s 超时触发次数另记 |
| **recall@10** | `|top10 ∩ 相关集合| / |相关集合|`；**必须先有查询集 / 标注集与「相关商品」判定规则**，否则该指标**不可计算**，见 §6 与附录 B |
| 优化前后对比 | 同一环境、同一并发梯度、同一数据集；环境不一致的对比无效 |

> §5 中标注 `TODO 定口径` 的项（业务失败码是否与系统错误合并、P95/P99 是否含失败请求 RT 等）
> 在填报告前必须先固定；调整只改 `common/metrics.py`，**不要改报告表格里的占位符**。

---

## 6. 分组红线与已知干扰

1. **mock / non-mock 禁止混算**：`mock-mode=true`（有响应、无真实 HTTP；关键词通道走
   `pms_product` DB 兜底）与 `mock-mode=false` + 空凭证（必然降级）的结果
   **必须分两次运行、写入两个不同 `--out`、分两张结果表记录**。
   `scenario_b_ai.py` 的 `--mode` 为必填，强制显式分组。
2. **纯 ES 基线 / RRF 混合禁止混算**：`scenario_c_hybrid.py` 的 `--arm` 为必填，
   两个 arm 分两次运行；必须同环境、同并发梯度、同查询集才可比。
3. **AI 用户级限流会干扰结果**：AI 网关有 `@RateLimit(ai,10,60)`，会把「限流拒绝」混进错误率。
   压测前需**记录当前限流配置或临时调大并写入报告**；`A0003 限流` 已单独分桶；
   **本框架不修改服务端任何配置**。秒杀侧另有 `@RateLimit(seckill,100,60)`，同理记录。
4. **下单「排队中」不等于订单已生成**：必须等 MQ 队列清空再跑核对 SQL，否则「丢单数」失真。
5. **Recall@10** 由 [T14](t14/README.md) 和 [T15](t15/README.md) 的独立标注与核验工具计算。
   早期 Python 脚本只统计接口表现，
   `scenario_c_hybrid.py` 不计算相关性。
6. **降级链深度不同**　真实导购检索无符合条件的商品时可直接返回 `empty_result`。仅明确要求随便逛逛等场景才尝试热门兜底。
   文案链仍是 `empty_result` 空结果兜底；统计降级率时不要笼统说「都降级为关键词搜索」。
7. **Redis / ES 本机约束**：Redis 3.0.504 库存值可能是带引号字符串；ES 7.17.3 无 IK 插件、
   无原生 knn，`pms` 索引需预创建。观测命令见 `python/common/reconcile.sql`。

---

## 7. 核对、归档与前置检查

- 核对 SQL：[`python/common/reconcile.sql`](python/common/reconcile.sql)
  （有效订单数 / 重复订单数 / 活动库存 / 状态分布 / 关单明细 / 降级率 / 异常分布 / 对账告警；
  含 Redis、MQ、ES 只读观测命令）。**执行前替换全部 `<...>` 占位符**。
- 原始输出归档：[`raw/`](raw/)；报告里每个数字都要附**原始输出文件路径**，可追溯。
- 压测前置检查清单：见 [`../performance-report.md`](../performance-report.md) §3，
  包括构建通过、6 张新表已导入、活动已上架预热、`redis-cli FLUSHALL` 清理残留、
  `mock-mode` 取值已记录、凭证保持空占位、压测期间监控 CPU / 内存 / 连接池 / MQ 队列深度。
- **本框架不启动或停止任何中间件**（MySQL / Redis / RabbitMQ / ES / 各应用进程由人工管理）。
- 结果填写规范见 `../performance-report.md` §10，填写后同步更新 `../portfolio.md`。

---

## 8. 数字纪律（提交前自检）

- [ ] 所有实测数字均来自归档记录；`../performance-report.md` §6 / §7 正式验收表未用小规模样本冒充目标达成。
- [ ] `1000 并发` / `P99 < 1s` / `0 超卖` 等均只作为 **AGENT.md 目标值**出现在
      `../performance-report.md` §1.2，标注「目标、需实测校准」，**未被写成实测值**。
- [ ] `mock-mode=true` 与 `false`、纯 ES 基线与 RRF 混合的结果分开归档，未混算。
- [ ] 机器规格、JVM 参数、并发梯度、数据集、压测时长均为 `TODO`。
- [ ] 优化前后对比确认了环境 / 并发梯度 / 数据集一致。
- [ ] 无编造凭证、无编造工具路径、无「未实现却声称已实现」的表述。
- [ ] 初步结果与未完成正式目标分开记录；所有结论以对应实测原始输出为准。
