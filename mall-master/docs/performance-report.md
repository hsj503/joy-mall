# 压测报告 —— mall A+B 二次开发

> **T08 导购与检索**　使用独立的 20 件商品索引，关键词搜索和混合检索的三轮 P95 中位数分别为 94.584 ms 和 258.748 ms。向量通道使用本地模拟结果。详见[环境、异常验证与统计口径](phase-8.md)。

> **T07.1 本机复测**　最终组预热后，1000 个预连接客户端的五轮首批 HTTP P99 均低于 1 秒。中间组有一轮发生 200 次确认超时。详见 [复测结果与异常核对](phase-7.1.md)。
>
> **T07 本机突发实测**　28 个活动未发现超卖、丢单或重复订单。1000 客户端首轮 P99 小于 1 秒的目标未通过。详见 [原始记录与复现方法](phase-7.md)。
>
> **早期基线**　2026-12-12 经用户授权完成本机 1/10/50 线程基线，见 [实测报告与原始记录](perf/results-2026-12-12.md)。秒杀/导购为有限批次，检索每组10秒；AI为mock，ES仅1条文档，关单TTL沿用QA环境10秒。这些结果不能替代1000并发、真实AI或召回率验收。
>
> 已测场景按实际负载模型记录，其他指标保留 `TODO`。目标、功能测试数和模拟服务响应时间均不能用作生产性能证据。
> 简历、作品集、演示脚本里的量化指标一律以本文实测记录为准；未压测前不得填具体数字。

---

## 1. 压测目标

2026-12-23 至 25 日实测覆盖秒杀下单、逐会员重放、模拟导购和商品检索。持续负载、外部 AI 与检索质量仍待验收。

### 1.1 要回答的问题

| # | 问题 | 对应场景 | 判定指标 |
|---|---|---|---|
| 1 | 高并发下会不会超卖 / 重复下单 / 丢单 | 秒杀下单 | 超卖数、重复订单数、丢单数 |
| 2 | 削峰后下单接口的吞吐与长尾延迟 | 秒杀下单 | QPS、P95、P99、错误率 |
| 3 | AI Provider 全部不可用时，交易链路是否受影响、降级是否 100% 生效 | AI 导购 / 文案 | 降级率、下单成功率对比 |
| 4 | 混合检索相对纯 ES 基线的召回提升 | 混合检索 | recall@10 |
| 5 | 优化措施是否真的有效 | 三个场景 | 优化前后对比表 |

### 1.2 目标值（**目标，不是实测结果**）

> 以下来自 `AGENT.md` Phase 8 与 [`design-ab.md`](./design-ab.md) §8 待明确事项 #5「压测目标值与机器规格需实测校准」。**这些是待验证的期望值，绝不能当作实测结果写进简历。**

| 项 | 目标值 | 性质 | 实测结果 |
|---|---|---|---|
| 秒杀并发 | 1000 并发 | 目标 | T07 共 15 轮，T07.1 共 14 轮 1000 客户端突发首批，持续并发待测 |
| 秒杀超卖 | 0 超卖 | 目标 | T07 的 28 个和 T07.1 的 20 个专用活动均未发现超卖 |
| 秒杀下单 P99 | < 1s | 目标 | T07 未达标。T07.1 最终组预热后 5 轮均达标，P99 中位数 664.477 ms |
| 关键词搜索 P95 | < 300ms | 目标 | 本机 16 客户端，预热后三轮 P95 中位数 94.584 ms |
| 混合检索 P95 | < 800ms | 目标 | 真实 ES 与模拟向量，预热后三轮 P95 中位数 258.748 ms。真实向量服务待测 |
| AI 失败 / 超时降级率 | 100%，且不影响下单 | 目标 | 空回答、503 与超时共 72/72 次降级返回推荐卡。并行下单影响待测 |
| 同一用户重复点击 | 只生成一笔订单 | 目标 | T07 重放 12,590 次获准请求，T07.1 重放 10,155 次获准请求，均拒绝重复下单。活动 48 未重放 |

### 1.3 范围说明

- T03 智能导购与混合检索、T05 一致性增强均已实现。T07 的结果只覆盖 T06 之后的本地秒杀链路。
- T05 的延迟关单、对账、ES 同步、热点 key 互斥锁、后台看板与文案按钮均**已实现**（独立 QA 8/8 PASS），但涉及它们的优化前后性能对比仍标 `TODO`，待实测。
- T05 验收通过 116 项功能测试。T07 回归通过 130 项，T07.1 通过 135 项，均包含 3 项按需基础设施测试，9 个模块打包成功。测试计数与压测指标分开记录。

---

## 2. 测试环境

### 2.1 软件环境（实测，来源 [`environment.md`](./environment.md) / [`phase-0.md`](./phase-0.md)）

| 组件 | 版本 | 位置 / 端口 | 备注 |
|---|---|---|---|
| JDK | 17.0.21.1 | `E:\develop\jdk-17.0.21.1+2` | **必须 17**，JDK 21 会导致 BouncyCastle 验签失败 |
| Maven | 3.9.16 | IDEA 内置 | 构建需 `-Ddocker.skip=true` |
| MySQL | 8.0.46 | 3306 | 开发环境连接配置由本机提供 |
| Redis | 3.0.504 | 6379 | 每轮创建独立活动，禁止清空共享数据 |
| Elasticsearch | 7.17.3 | 9200 / 9300 | 需 `xpack.ml.enabled: false`；**无原生 knn** |
| RabbitMQ | 3.13.7 | 5672，管理台 15672，vhost `/` | 队列 TTL + DLX |
| MongoDB | 9.0.9 | 27017 | 对话归档可选，默认不用 |
| Node | 24.21.0 | 系统 PATH | T07 压测客户端 |

### 2.2 应用端口

| 模块 | 端口 |
|---|---|
| `mall-admin` | 8080 |
| `mall-search` | 8081 |
| `mall-demo` | 8082 |
| `mall-ai` | 8083 |
| `mall-portal` | 8085 |

### 2.3 T07 与 T07.1 机器规格

| 项 | 值 |
|---|---|
| CPU 型号 / 核数 | T07 使用 i9-12900H，14 核 20 线程 |
| 内存 | 系统可见约 31.80 GiB |
| 磁盘类型 | `TODO` |
| 操作系统 | Windows 11 家庭版 |
| 压测机与被压测机是否同机 | 同机，服务和负载端共享资源 |
| JVM 参数（堆大小 / GC） | admin 与 portal 使用 JDK 17，`-Xms256m -Xmx512m`，GC 未单独指定 |
| 连接池配置（Druid / Redis / RabbitMQ） | portal 的 Druid 最大活跃连接 20，Redis 沿用 dev，MQ 设置见 T07 各组说明 |
| 网络环境 | 本地回环地址，Node 24.21.0 客户端 |

> `design-ab.md` §8 #5 明确「压测目标值与机器规格需实测校准」，机器规格不填则 1000 并发等目标值无法判定是否现实。

---

## 3. 工具与脚本

[T07 的 Node 工具](perf/node/README.md) 使用内置 HTTP 和 TCP 模块建立预连接。下面保留 Python 持续负载方案。

| 项 | 工具 | 版本 | 脚本 / 配置路径 | 执行命令 | 状态 |
|---|---|---|---|---|---|
| T07 秒杀突发 | Node | 24.21.0 | `docs/perf/node/` | [执行与离线复核](perf/node/README.md) | 已实测 |
| T08 导购与检索 | Node | 24.21.0 | `docs/perf/t08/` | [隔离环境和离线复核](perf/t08/README.md) | 已实测 |
| 秒杀持续负载 | Python + `requests` | 3.13 | `docs/perf/python/scenario_a_seckill.py` | 见 `docs/perf/README.md` §3 | 持续容量待测 |
| AI 导购 / 文案 | 同上 | `TODO` | `docs/perf/python/scenario_b_ai.py` | `TODO` | `框架已产出`，待实测 |
| 混合检索 | 同上 | `TODO` | `docs/perf/python/scenario_c_hybrid.py` | `TODO` | `框架已产出`，待实测 |
| 数据准备 / 核对 | SQL 脚本 + `mysql` CLI（绝对路径见 `docs/perf/README.md` §1） | `TODO` | `docs/perf/python/common/reconcile.sql` | `TODO` | `框架已产出`，待实测 |
| 结果采集 | 标准库 `math` / `json`（**不依赖 numpy**）+ 原始 JSON 输出 | `TODO` | `docs/perf/python/common/metrics.py`、`docs/perf/python/common/http_client.py`；原始输出 `docs/perf/raw/` | `TODO` | `框架已产出`，待实测 |
| Redis 观测 | `C:\Program Files\Redis\redis-cli.exe`（PATH 内未见）/ 管理台 | `TODO` | `docs/perf/python/common/reconcile.sql` 内只读观测命令 | `TODO` | `框架已产出`，待实测 |
| MQ 观测 | RabbitMQ 管理台 | 3.13.7 | `docs/perf/node/local.mjs` | 每批前后获取队列快照 | 峰值待测 |

> 初期工具探测时，持续负载方案选用 Python 3.13
> （`python`）+ `requests` +
> `ThreadPoolExecutor` + `time.perf_counter`，指标计算只用标准库；辅助工具为
> `curl`（HTTP 冒烟 / ES 只读观测）、`redis-cli.exe`（PATH 内未见，用绝对路径）、`mysql.exe`、
> RabbitMQ 管理台 15672。`redis-benchmark.exe` 只能作 **Redis 侧基准，不能替代 HTTP 压测**
> （无法反映接口 RT / MQ 削峰 / 异步落库）。**JMeter / wrk / ab / hey / locust / autocannon
> 本机未见 / 需人工提供**；Node 22 原生 `fetch` 为备选。详见 `docs/perf/README.md` §1。

**压测前置检查清单**

- [ ] `mvn clean install -DskipTests -Ddocker.skip=true` 构建通过
- [ ] 6 张新表已导入，演示活动已创建并上架预热
- [ ] 每批使用全新活动和独立库存键，检查队列、TTL 和消费者状态，保留历史库存
- [ ] `ai.provider.mock-mode` 的取值已记录（**mock 与非 mock 的结果必须分开记录，不可混算**）
- [ ] 所有 Dify / FastGPT `api-key` / `app-id` 保持空占位，不引入真实凭证
- [ ] 压测期间监控 CPU / 内存 / 连接池 / MQ 队列深度
- [ ] 原始输出文件已归档，报告中的每个数字都能追溯到原始输出路径

---

## 4. 压测场景

### 场景 A：秒杀下单（`已实现`，可压测）

| 项 | 内容 |
|---|---|
| 入口 | `POST /portal/seckill/order?activityId=<activityId>`（带会员 JWT） |
| 链路 | 幂等校验与 Lua 预扣后发布下单消息，收到确认才返回排队成功。消费者在成功插入后发布延迟关单消息并等待确认 |
| 前置数据 | 活动已上架预热、库存 `<stock>`、N 个不同会员账号（用于测一人一单） |
| 客户端数 | T07 预跑 10、50、100，五组各跑 250、500 和三轮 1000。T07.1 各组跑 250、500 后计划跑五轮 1000，中间组第四轮停止 |
| 压测时长 | 有限批次，每名会员发一次首轮请求。无非预期错误时重放一次。每批耗时见原始 JSON 的 `elapsedMs` |
| 采集项 | QPS、P95、P99、错误率、超卖数、丢单数、重复订单数、Redis 库存终值、MQ 队列深度峰值 |
| 通过标准 | 见 §1.2，分别检查订单一致性和接口耗时 |
| 结果 | [T07](phase-7.md) 1000 客户端 P99 未达标。[T07.1](phase-7.1.md) 最终组预热后达标，中间组有一次发布确认超时事件 |
| 注意 | 下单返回 `0L`「排队中」不等于订单已生成，必须等 Consumer 消费完再用 SQL 核对超卖 / 丢单 |

### 场景 B：AI 导购 / 文案（`已实现`，可压测）

| 项 | 内容 |
|---|---|
| 入口 | `POST /ai/chat`、`POST /ai/copy`、`GET /ai/health`（`mall-ai` 8083）；C 端聚合 `POST /portal/ai/chat`（8085）；检索 `GET` / `POST /search/hybrid` |
| 两种模式 | `mock-mode=true`（有响应、无真实 HTTP；关键词通道走 `pms_product` DB 兜底，不强依赖 ES）、`mock-mode=false` + 空凭证（必然降级） |
| 降级链验证 | **首选 `mock-mode=true` 下即可验证**：无关关键词 / 乱码 / `<script>` 触发 `degraded=true` + `source=keyword_search`（`esCount=0` / `vectorCount=0`、兜底商品 `[MOCK] ...`、绝不标 `both`），`__provider_down__` 探针触发 Provider 侧 `chatFallback`；切 `mock-mode=false` + 空凭证是第二种（真实异常）方式，非唯一方式。HTTP 仍 200、不抛 500。**边界**：`empty_result` 在 mock-mode 下运行时不可达，仅 `mock-mode=false` 且 ES/DB 全空时可达，见 `architecture.md` §7.1 |
| 关键对照 | **AI 全量降级时，秒杀下单成功率 / P99 是否变化** —— 验证「增强能力不拖垮交易链路」 |
| 限流参数 | `@RateLimit(key="ai", limit=10, window=60)`，`DefaultRedisScript<Long>` 修复后**真正可达**：带固定 `X-Member-Id`（或同一 IP）60s 内第 11 次 `POST /ai/chat` 返回 `code=10003`；压测设计需考虑限流对结果的干扰并记录 |
| 采集项 | QPS、P95、P99、错误率、`ai_call_log` 中 `fallback=1` 占比（按 `module=chat/search/copy` 分组）、8s 超时触发次数 |
| 结果 | [T08](phase-8.md) 直接验证导购网关与检索。文案和并行下单仍待测 |
| 注意 | mock 与非 mock 结果**必须分开两张表记录**，混算会得出误导性结论 |

### 场景 C：混合检索（`已实现`，可压测）

| 项 | 内容 |
|---|---|
| 入口 | `GET` / `POST /search/hybrid?keyword=<...>&topN=20&rrfK=60`（返回 `CommonResult<HybridSearchResult>`）；基线 `GET /esProduct/search?keyword=<...>` 或 `/esProduct/recall` |
| 对照 | 纯 ES 基线 vs ES + 向量两路 RRF 融合 |
| 数据集 | 标注集 / 相关商品判定规则 `TODO`（未定义则 recall@10 无意义） |
| 采集项 | P95、P99、QPS、错误率、`source` 分布（`both/es/vector/keyword_search/empty_result`）、`esCount` / `vectorCount`、`recall@10`（基线 vs 混合） |
| 结果 | [T08](phase-8.md) 真实 ES 与固定向量样本已测，外部向量服务未测 |

---

## 5. 指标定义与计算口径

> 定义先于数字。填写结果前必须先固定口径，否则优化前后不可比。

| 指标 | 定义 | 计算 / 采集口径 | 备注 |
|---|---|---|---|
| 并发数 | 压测工具同时发起的请求线程 / 连接数 | 工具配置 | 需与机器规格一起记录 |
| QPS | 每秒成功请求数 | 成功请求数 / 压测时长 | **「成功」的定义必须固定**：HTTP 2xx 且 `CommonResult.code = 200`；下单返回「排队中」计入成功，但最终落库失败要靠对账发现 |
| P95 / P99 | 响应时间的 95 / 99 分位 | JMeter 聚合报告 / 直方图 | 需说明是否含 Consumer 异步落库时间（**默认只统计接口 RT**） |
| 错误率 | HTTP 异常或非预期业务码占比 | 逐请求检查状态与业务码 | 售罄及重复下单单独统计，计入业务非成功率 |
| 超卖数 | 同一批次内超过库存的订单数 | T07 首次观测落满时未关单，每轮按 `max(0, 落库总数 - 配置库存)` 校验 | 多轮销售且关单后重新放货的场景应按同时占用库存的订单统计 |
| 丢单数 | 获准排队但无落库记录的会员数 | 按活动比较 HTTP 成功会员集合与数据库会员集合 | 已经关闭的订单仍计入已落库 |
| 重复订单数 | 同一活动同一会员多出的记录数 | 活动订单数减去去重后的会员数 | 见附录 A |
| AI 降级率 | 触发降级的调用占比 | `ai_call_log` 中 `fallback=1` / 总调用数 | 需按 `mock-mode` 取值分组统计 |
| recall@10 | 相关商品集合中进入前 10 的比例 | 前 10 中相关商品数除以相关商品总数 | 需要标注集，未评估 |
| 优化前后对比 | 同一场景调优前后的指标变化 | 保持并发梯度、数据集、环境一致 | 环境不一致的对比无效 |

---

## 6. 结果记录表

### 6.1 场景 A：秒杀下单

以下是 [T07](phase-7.md) 的 4 消费者配置，记录首轮 1000 名会员的全部 HTTP 响应。每轮 666 次排队成功，334 次售罄。错误率列只统计系统、HTTP 和非预期业务错误。含售罄的非成功率为 33.4%。重放另计，MQ 峰值未采集。

| 并发数 | QPS | P95 | P99 | 错误率 | 超卖数 | 丢单数 | 重复订单数 | MQ 队列深度峰值 | 原始输出路径 |
|---|---|---|---|---|---|---|---|---|---|
| 1000 | 394.763 | 1635.698 ms | 1667.862 ms | 0% | 0 | 0 | 0 | `TODO` | [活动 23](perf/raw/t07-workers/3-c1000.json) |
| 1000 | 454.997 | 1445.852 ms | 1453.585 ms | 0% | 0 | 0 | 0 | `TODO` | [活动 24](perf/raw/t07-workers/4-c1000.json) |
| 1000 | 479.566 | 1357.171 ms | 1371.016 ms | 0% | 0 | 0 | 0 | `TODO` | [活动 25](perf/raw/t07-workers/5-c1000.json) |

[T07.1](phase-7.1.md) 重新测量基线，保留 4 个落单消费者。下表为最终组预热后的五轮首批，均包含 334 次售罄。成功 QPS 仅统计获准排队的请求。

| 活动及原始记录 | 客户端数 | 成功 QPS | P95 ms | P99 ms | 非预期错误率 | 超卖 / 丢单 / 重复 |
|---|---:|---:|---:|---:|---:|---|
| [51](perf/raw/t071-final/3-c1000.json) | 1000 | 729.500 | 888.468 | 894.740 | 0% | 0 / 0 / 0 |
| [52](perf/raw/t071-final/4-c1000.json) | 1000 | 988.286 | 658.621 | 664.477 | 0% | 0 / 0 / 0 |
| [53](perf/raw/t071-final/5-c1000.json) | 1000 | 1097.062 | 594.275 | 598.601 | 0% | 0 / 0 / 0 |
| [54](perf/raw/t071-final/6-c1000.json) | 1000 | 1039.928 | 614.377 | 621.637 | 0% | 0 / 0 / 0 |
| [55](perf/raw/t071-final/7-c1000.json) | 1000 | 928.323 | 693.173 | 700.584 | 0% | 0 / 0 / 0 |

**未通过的样本**　[中间组活动 48](perf/raw/t071-after/6-c1000.json) 首批 P99 为 2723.633 ms，466 次获准、334 次售罄、200 次发布确认超时，非预期错误率 20%。超时会员均有对应订单，未计入获准数。该组中止，未与最终组合并。最终组冷启动 250 客户端首批 P99 为 2049.743 ms。

### 6.2 场景 B：AI 导购 / 文案

T08 直连 `/ai/chat`。前两行以 16 个客户端运行三轮，每轮 64 个请求，取各项中位数。预期降级单独计数，网关失败时必须同时有降级标志和商品卡。以下两表使用独立测试库，未同时开展下单测试。

| [内置 mock](perf/raw/t08-after/) | 样本 | 有效 QPS | P95 ms | P99 ms | 降级 | 非预期错误 |
|---|---:|---:|---:|---:|---:|---:|
| 续聊 | 192 | 301.273 | 61.844 | 70.932 | 0 | 0 |
| 新会话 | 192 | 312.219 | 61.342 | 68.443 | 0 | 0 |
| 空回答 | 32 | 163.595 | 50.735 | 51.508 | 32 | 0 |

| [本机 HTTP 测试服务](perf/raw/t08-integrated/) | 样本 | 有效 QPS | P95 ms | P99 ms | 降级 | 非预期错误 |
|---|---:|---:|---:|---:|---:|---:|
| 正常回答 | 32 | 24.267 | 1034.309 | 1036.040 | 0 | 0 |
| HTTP 503 | 32 | 57.493 | 246.635 | 247.992 | 32 | 0 |
| 9.5 秒延迟触发 8 秒超时 | 8 | 0.990 | 8078.065 | 8079.326 | 8 | 0 |

其他独立场景保留待测状态。

| 模式 | 接口 | 并发数 | QPS | P95 | P99 | 错误率 | 降级率 | 8s 超时触发次数 | 下单成功率对照 | 原始输出路径 |
|---|---|---|---|---|---|---|---|---|---|---|
| `mock-mode=true` | `/ai/copy` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` |
| `mock-mode=false` 空凭证 | `/ai/copy` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` |
| `mock-mode=true` | `/portal/ai/chat` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` |
| 外部真实服务 | `/ai/chat` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` |

### 6.3 场景 C：混合检索

| 方案 | 并发数 | QPS | P95 | P99 | 错误率 | recall@10 | `source` 分布 | 原始输出路径 |
|---|---|---|---|---|---|---|---|---|
| 纯 ES 基线 | 16 | 401.589 | 94.584 ms | 136.148 ms | 0% | `TODO` | 不适用 | [三轮各 256 条](perf/raw/t08-integrated/) |
| ES + 本机模拟向量 RRF | 16 | 158.820 | 258.748 ms | 334.194 ms | 0% | `TODO` | both 768/768 | [三轮各 256 条](perf/raw/t08-integrated/) |
| ES + 真实向量 RRF | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` |

---

## 7. 优化前后对比表

[T08 导购对照](phase-8.md) 中，续聊 P95 中位数从 64.912 ms 降至 61.844 ms，新会话从 60.668 ms 升至 61.342 ms。两版同负载下商品顺序一致。

T07 对照使用相同机器、会员池和库存比例，每轮换新活动。下表第 8 行为 1000 客户端突发首轮各项指标的三轮中位数。两组日志级别均为 INFO，优化目标是更快完成异步落库。

第 9 行为 T07.1 当天两组完整对照的五轮中位数。两组共用机器、会员池、库存比例、预热梯度、JFR 设置和消费者数，仅比较 1000 客户端首批。各组单独重启 portal，按顺序测试。

| # | 优化项 | 场景 | 优化前 QPS | 优化后 QPS | 优化前 P99 | 优化后 P99 | 优化前错误率 | 优化后错误率 | 结论 | 状态 |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | Lua 原子预扣 + `SET` 归一化写回 | 秒杀下单 | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `已实现`，待实测 |
| 2 | MQ 削峰（同步落库 → 异步落库） | 秒杀下单 | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `已实现`，待实测 |
| 3 | 幂等 token + 唯一索引 + `INSERT IGNORE` | 秒杀下单 | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `已实现`，待实测 |
| 4 | AI 网关 8s 超时 + 降级 + 日志异步化 | AI 导购 | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `已实现`，待实测 |
| 5 | 商品详情多级缓存 + 热点 key 互斥锁 | 秒杀 / 检索 | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `已实现`（T05），待实测 |
| 6 | RRF 混合检索 | 混合检索 | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `已实现`（T03），待实测 |
| 7 | 连接池 / JVM / GC 调优 | 三个场景 | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO` | `TODO 待定` |
| 8 | 秒杀落单消费者从 1 增至 4 | 秒杀下单 | 519.334 | 454.997 | 1268.779 ms | 1453.585 ms | 0% | 0% | HTTP 变慢，观察到全部落库的时间从 6.55 s 降至 4.28 s | 仅在 perf 配置启用 |
| 9 | 单次验签、跳过关闭的日志处理、降低逐单日志量 | 秒杀下单 | 527.259 | 988.286 | 1250.025 ms | 664.477 ms | 0% | 0% | P99 中位数下降 46.84%，成功 QPS 中位数提高 87.44% | [T07.1 预热后实测](phase-7.1.md) |

> 每一行都必须注明「优化前后是否使用同一环境、同一并发梯度、同一数据集」，否则对比无效。

---

## 8. 瓶颈分析与结论

| 项 | 内容 |
|---|---|
| 观测到的主要瓶颈 | HTTP 排队成功后仍有未落库订单。异步落库时间随消费者数变化 |
| 依据 | [逐批记录](phase-7.md) 的 `initial`、`timeline` 和队列消费者数量 |
| 已实施的优化 | 独立配置秒杀落单消费者数量。启用 `dev,perf` 使用 4 个，常规配置仍为 1 个 |
| 复测结果 | 4 消费者组较 INFO 单消费者组更早观察到订单全部写入，同时 HTTP P99 增大 |
| 已知边界 | 同机顺序执行，存在预热和资源竞争。无法据此判定 HTTP 瓶颈的单一原因 |
| T07.1 等待采样 | 鉴权日志栈的 ThreadPark 事件从 9177 降为 0。中间组出现确认超时，详见 [等待统计与异常分析](phase-7.1.md) |
| 总体结论 | 保留可选压测配置和 1500 ms 发布确认超时。最终组预热后五轮 HTTP P99 均小于 1 秒，持续容量与超时发生频率仍需验证 |

---

## 9. 附录

### 附录 A：订单核对 SQL

> 将 `<activityId>` 换为专用活动编号。T07 以实际落库会员集合与获准请求做比对，状态 3 表示曾经落库后被关闭。

```sql
-- A1 逐会员核对，包含已关闭订单
SELECT member_id, status FROM seckill_order
WHERE activity_id = <activityId> ORDER BY member_id;

-- A2 逐会员检查重复订单
SELECT activity_id, member_id, COUNT(*) c
FROM seckill_order WHERE activity_id = <activityId> GROUP BY activity_id, member_id HAVING c > 1;

-- A3 活动配置库存
SELECT stock FROM seckill_activity WHERE id = <activityId>;

-- A4 Redis 预扣终值（在 redis-cli 中执行）
-- GET mall:seckill:stock:<activityId>

-- A5 AI 降级率（按 provider / module 分组）
SELECT provider, module, COUNT(*) total,
       SUM(CASE WHEN fallback = 1 THEN 1 ELSE 0 END) degraded_count,
       SUM(CASE WHEN success = 0 THEN 1 ELSE 0 END) failed_count
FROM ai_call_log
GROUP BY provider, module;

-- A6 限流 / 降级相关异常分布
SELECT error_msg, COUNT(*) c FROM ai_call_log
WHERE fallback = 1 GROUP BY error_msg ORDER BY c DESC;
```

### 附录 B：recall@10 评估方法（`TODO` 待定义）

| 项 | 内容 |
|---|---|
| 查询集与标注集来源 | `TODO` |
| 「相关商品」判定规则 | `TODO` |
| `ai_search_feedback` 中 `request_id` 如何关联一次检索 | `TODO` |
| 评估脚本路径 | `TODO` |
| 纯 ES 基线 vs 混合检索的对比输出路径 | `TODO` |

### 附录 C：可观测点速查

| 类别 | 名称 |
|---|---|
| Redis | `mall:seckill:stock:{activityId}`、`mall:seckill:user:{activityId}:{memberId}`、`mall:seckill:idem:{token}`、`mall:ai:ratelimit:{memberId}` |
| MQ | `mall.seckill.order.queue`、`mall.ai.log.queue`、`mall.order.close.queue`（T05）、`mall.es.sync.queue` / `mall.es.retry.queue`（T05） |
| DB | `seckill_activity`、`seckill_order`、`ai_call_log`、`ai_search_feedback` |
| 日志关键字 | `延迟关单消息已确认 orderNo=`、`重复秒杀消息已忽略`、`限流组件不可用，本次请求放行`、`幂等校验不可用，拒绝请求` |
| 管理台 | RabbitMQ `http://localhost:15672`、各模块 Swagger UI |

### 附录 D：关联文档

- 详细设计与任务分解：[`design-ab.md`](./design-ab.md)
- 整合架构与设计权衡：[`architecture.md`](./architecture.md)
- 环境与踩坑：[`environment.md`](./environment.md)、[`phase-0.md`](./phase-0.md)
- 演示脚本：[`demo-script.md`](./demo-script.md)
---

## 10. 填写规范（提交前自检）

- [ ] 每个数字都附有**原始输出文件路径**（JMeter 报告 / 日志 / SQL 结果），可追溯。
- [ ] 机器规格、JVM 参数、并发梯度、数据集、压测时长均已填写。
- [ ] `mock-mode=true` 与 `mock-mode=false` 的结果分开记录，未混算。
- [ ] 区分 T05 功能验收与 T07 本机实测，未测项保留 `TODO`。
- [ ] 没有把 `116` 个测试通过数、功能演示的示例值（`sessionId` / sku / `esCount` / `vectorCount`）写成压测结果。
- [ ] §1.2 的**目标值**没有被误写成实测值。
- [ ] 优化前后对比确认了环境、并发梯度、数据集一致。
- [ ] 填写后同步更新  [`portfolio.md`](./portfolio.md) 的相关占位。
- [ ] 全文无编造数字、无编造凭证、无「未实现却声称已实现」的表述。
