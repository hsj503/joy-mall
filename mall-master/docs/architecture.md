# 整合版架构说明 —— mall A+B 二次开发

> 本文把 [`design-ab.md`](./design-ab.md)（详细设计主文档）、[`class-diagram.mermaid`](./class-diagram.mermaid)（类图）、[`sequence-diagram.mermaid`](./sequence-diagram.mermaid)（时序图）串成一套可讲解的架构叙述，并逐条解释**关键技术权衡为什么这么选**。
> 规范源优先级：`design-ab.md` > 两个 `.mermaid` 图 > 本文。本文不复制原图，只做结构化索引与解读，避免多处维护导致不一致。
> [项目进度](portfolio.md)　T01 至 T05 全部已实现，T05 独立 QA 8/8 PASS。后续改动见 [T06 可靠性增强](phase-6.md) 与 [T07 秒杀突发实测](phase-7.md)。

---

## 1. 两线一底座的整体思路

原版 mall 是一个模块划分清晰但只有「同步 CRUD」的电商系统。本次改造不推翻原结构，而是：

- **加两条增强线**：A 线（AI 智能电商）与 B 线（高并发秒杀中台）；
- **共用一套底座**：JWT 鉴权、Redis、RabbitMQ、`ai_call_log` 日志表、限流/幂等注解、统一返回与异常码，全部收敛到 `mall-common`，避免每个业务线各建一套；
- **守住一条底线**：**核心交易链路不可被增强能力拖垮**。AI 超时、限流组件故障、MQ 积压，都要么降级、要么放行、要么快速失败，绝不把异常抛进下单主流程。

A/B 两线在代码上是解耦的（`class-diagram.mermaid` 中 `AiGateway ..> SeckillService : 无(解耦)` 明确表达了这一点），只在基础设施层汇合。

---

## 2. 模块关系图（规范化）

```mermaid
graph TB
    FE["前台 mall-app-web"] -->|HTTP| PORTAL
    ADMINFE["后台 mall-admin-web"] -->|HTTP| ADMIN

    subgraph APP["应用层"]
        PORTAL["mall-portal 8085"]
        ADMIN["mall-admin 8080"]
    end
    subgraph AIC["AI 能力层 新增"]
        AI["mall-ai 8083"]
    end
    subgraph SRCH["检索层 修改"]
        SEARCH["mall-search 8081"]
    end
    subgraph BASE["基础层 复用不改造"]
        COMMON["mall-common 常量 注解切面 Lua RedisService CommonResult"]
        SECURITY["mall-security JWT"]
        MBG["mall-mbg 只读依赖"]
    end
    subgraph EXT["外部 AI 服务"]
        DIFY["Dify"]
        FASTGPT["FastGPT"]
        VDB["向量库 Dify KB 或 Milvus Qdrant"]
    end
    subgraph MW["中间件"]
        REDIS["Redis 3.0.504"]
        MQ["RabbitMQ 3.13.7"]
        MYSQL["MySQL 8.0.46"]
        ES["Elasticsearch 7.17.3"]
        MONGO["MongoDB 9.0.9 可选"]
    end

    PORTAL -->|内网 HTTP| AI
    ADMIN -->|内网 HTTP| AI
    PORTAL -->|HTTP| SEARCH
    AI -->|关键词召回| SEARCH
    AI -->|8s 超时降级| DIFY
    AI -->|超时降级| FASTGPT
    AI --> VDB
    SEARCH --> ES

    PORTAL --> COMMON
    ADMIN --> COMMON
    AI --> COMMON
    SEARCH --> COMMON
    PORTAL --> SECURITY
    ADMIN --> SECURITY
    AI --> MBG
    SEARCH --> MBG

    AI --> REDIS
    SEARCH --> REDIS
    PORTAL --> REDIS
    AI --> MQ
    SEARCH --> MQ
    PORTAL --> MQ
    ADMIN --> MYSQL
    PORTAL --> MYSQL
    AI --> MYSQL
    MQ -->|异步落库 关单 同步| MYSQL
    AI -->|可选归档| MONGO
```

**模块职责增量**（源自 `design-ab.md` §1.2）：

| 模块 | 本次新增职责 | 约束 |
|---|---|---|
| `mall-ai` | AI 统一网关、导购编排、混合检索 RRF、文案、调用日志与降级 | 新建模块，端口 8083 |
| `mall-search` | 供 AI 调用的关键词召回内部接口、MQ 消费异步更新 ES | `GET` / `POST /esProduct/recall`、`EsSyncConsumer` ES 异步同步与重试全部 `已实现` |
| `mall-portal` | C 端导购聚合（RestTemplate 转发）、秒杀下单/查询、MQ 消费落库与关单 | `POST /portal/ai/chat`、延迟关单、定时对账（写 `mall:seckill:reconcile:last`）全部 `已实现` |
| `mall-admin` | 秒杀活动 CRUD/上下架、对账看板、AI 文案入口 | 对账看板 `reconcile.vue`、`POST /admin/ai/copy`、`@Scheduled` 对账读 Redis 全部 `已实现` |
| `mall-common` | 异常码、Redis Key、MQ 常量、Lua 加载器、幂等/限流注解与切面、RedisService 扩展 | 全部 `已实现` |
| `mall-security` | — | **不改**，复用 JWT |
| `mall-mbg` | — | **禁止修改**，只读依赖 |

---

## 3. 规范化引用：类图与时序图

### 3.1 类图索引 —— [`class-diagram.mermaid`](./class-diagram.mermaid)

类图把对象分成四组，讲解时按组介绍比逐个念类名更清楚：

| 分组 | 包含的类 | 关系要点 |
|---|---|---|
| 统一封装 | `CommonResult~T~` | 所有接口统一返回；`..>` 封装 `AiChatResponse` / `HybridItem` |
| A 线数据模型 | `AiChatRequest`、`AiChatResponse`、`RecommendItemDTO`、`HybridItem`、`AiCallLog` | `AiChatResponse *-- RecommendItemDTO`（组合，响应包含推荐项列表） |
| A 线服务 | `AiGateway`、`AiChatService`、`HybridSearchService`、`DifyClient`、`FastGPTClient`、`VectorStoreClient` | `AiChatService --> AiGateway`（编排）、`AiGateway --> DifyClient/FastGPTClient`（调用）、`AiGateway --> AiCallLogService`（记录）、`HybridSearchService --> VectorStoreClient`（向量召回）、`AiGateway ..> AiCallLog`（落库） |
| B 线数据与服务 | `SeckillActivity`、`SeckillOrder`、`SeckillOrderMessage`、`SeckillService`、`SeckillOrderConsumer`、`OrderCloseConsumer`、`ReconcileJob`、`EsSyncConsumer` | `SeckillActivity "1" --> "0..*" SeckillOrder`（一对多）、`SeckillOrderMessage ~> SeckillOrderConsumer`（消息被消费）、`ReconcileJob ..> RedisService`（读库存对账） |
| 公共底座 | `RedisService`、`LuaScriptLoader` | `SeckillService --> RedisService`（Lua 预扣）、`SeckillService --> LuaScriptLoader`（加载脚本）、`RedisService --> LuaScriptLoader` |

> 图中 `AiGateway ..> SeckillService : 无(解耦)` 是刻意标注：两线**没有**直接调用关系，只在 `mall-common` 与中间件层共享。面试时这是一个很好的「高内聚低耦合」佐证。

### 3.2 时序图索引 —— [`sequence-diagram.mermaid`](./sequence-diagram.mermaid)

图 1「AI 导购 + 混合检索链路（含降级分支）」的关键分支点：

1. `POST /portal/ai/chat` → `AiGateway`，先过 `@RateLimit` 用户级限流；
2. `Note over G: 超时闸门 8s + fallback 开关` —— 这是整条链路的**唯一收口**；
3. `alt Dify 正常且返回合法 JSON schema`：关键词召回 top20 + 向量召回 top20 → RRF 融合 `score = Σ 1/(k+rank_i)` + 销量/库存加权 → 落库 session/message/feedback → MQ 异步写 `ai_call_log(success=1)` → `degraded=false`；
4. `else Dify 超时/异常/输出校验失败`：**不抛 500**，直接关键词搜索 `/esProduct/recall` → 落库 `ai_call_log(success=0, fallback=1, error_msg)` → `source=es, degraded=true`；
5. `P-->>U: CommonResult<AiChatResponse> 渲染商品卡`。

图 2「秒杀下单 + 延迟关单链路（含幂等与对账）」的关键分支点：

1. 前置 `Note over P,R: 活动开始前 admin 预热库存 SET seckill:stock:{aid}=stock`；
2. `@Idempotent token SETNX 防重复点击` → `EVAL seckill_deduct.lua`；
3. `alt Lua 返回成功`：发 MQ（延迟 TTL=15min 进死信）→ **立即返回「排队中」** → Consumer 异步落 `seckill_order`（唯一索引兜底幂等）→ 发状态变更消息 → ES 同步 → 前端轮询 `/portal/seckill/result`；
4. 延迟消息到期后，以 `closeIfUnpaid` 条件更新关单。已支付订单跳过，成功关单后通过 `seckill_restock.lua` 回补库存。
5. `else Lua 返回失败(0 / -1)`：`CommonResult.failed(已抢完/请勿重复下单)`；
6. `Note over J`：定时对账 Redis 预扣 vs MySQL，差异写日志告警。

> 图 2 展示设计流程。T05 已实现延迟关单、对账与 ES 同步。T06 的发布确认、失败回补和重试边界见 [可靠性说明](phase-6.md)。

---

## 4. 数据流

### 4.1 A 线：AI 导购与混合检索（已实现，T03 落地）

```mermaid
flowchart LR
    Q["用户问题"] --> GW["网关 限流与 8s 超时闸门"]
    GW -->|正常| DIFY["意图识别与结构化输出"]
    DIFY --> K["关键词召回 top20 经 esProduct recall 或 DB 兜底"]
    DIFY --> V["向量召回 top20 mock 语义重排"]
    K --> RRF["RRF 融合 k=60 加销量库存加权"]
    V --> RRF
    RRF --> OUT["AiChatResponse 或 HybridSearchResult 带 source degraded"]
    GW -->|超时或异常| FB["一级降级 keyword_search 关键词召回 兜底不标 both"]
    FB --> OUT
    GW --> LOG["ai_call_log 每次调用必写"]
    OUT --> FEED["POST ai feedback 回写 ai_search_feedback"]
```

> **T03 落地要点**：`GET /search/hybrid` 返回 `CommonResult<HybridSearchResult>`（含 `items / esCount / vectorCount / rrfK / source / degraded`），不是设计文档写的 `List<HybridItem>`；`POST /search/hybrid`、`POST /esProduct/recall`、`POST /ai/feedback` 为按任务书补充的接口。降级链已接上 T02 预留的 `FallbackEnum.KEYWORD_SEARCH`，**三态真实口径**：正常 `source=both`/`es`/`vector` + `degraded=false`；无关关键词 / 乱码 / `<script>` → `degraded=true` + `source=keyword_search`（`esCount=0`/`vectorCount=0`、兜底 `[MOCK] ...`、**绝不标 `both`**）；`empty_result` 仅 `mock-mode=false` 且 ES/DB 全空时可达、mock 下运行时不可达（见 §7.1）。通道细节保留在 `gatewaySource` / `searchSource`；`__provider_down__` 探针可在 mock 下触发 `AiGateway.chatFallback`。`mock-mode=true` 下关键词通道走 `pms_product` DB 兜底 + 演示候选池，向量通道用 `[MOCK]` 命中对同一候选池做语义重排，**无需 ES、无需任何真实凭证**。

### 4.2 B 线：秒杀下单（已实现部分）

```mermaid
flowchart LR
    U["用户下单"] --> IDEM["Idempotent 切面 SETNX EX token"]
    IDEM --> LUA["EVAL seckill_deduct.lua 原子预扣"]
    LUA -->|返回 1| MQ["发 mall.seckill.order.queue"]
    MQ --> ACK["确认入队后返回 排队中 0L"]
    MQ --> CONS["SeckillOrderConsumer INSERT IGNORE 落库"]
    CONS --> DB["seckill_order status=1 待支付"]
    DB --> POLL["GET portal seckill result 轮询"]
    LUA -->|返回 0 或 -1| FAIL["CommonResult.failed 已抢完或重复下单"]
```

### 4.3 日志与降级流（已实现）

`AiGateway.generateCopy` → 无论成功/失败都构造 `AiCallLog(module=copy, provider, apiPath=/workflows/run, costMs, tokens, success, fallback, errorMsg)` → `AiCallLogService.asyncLog` 投递 `mall.ai.log.exchange` / `ai.log` → `AiCallLogConsumer` 异步写 `ai_call_log`。**MQ 不可用时同步落库兜底**；**日志写失败只记日志、绝不影响业务响应**。

### 4.4 共享流：为什么两线不重复建设

| 基础设施 | A 线用法 | B 线用法 | 统一约定 |
|---|---|---|---|
| JWT | `/ai/chat`、`/search/hybrid` 复用用户态 | `/portal/seckill` 同样鉴权 | 同一 `SecurityConfig` |
| Redis | 会话缓存、用户级限流、结果短缓存 | 库存预扣、幂等 token、限流、多级缓存、锁 | 统一 `mall:` 前缀 |
| RabbitMQ | AI 日志异步落库、对话归档（可选） | 秒杀削峰、死信关单、ES 同步 | 统一 exchange/queue/routingKey |
| 日志表 | `ai_call_log` 记每次 AI 调用 | 秒杀关键节点复用同一埋点风格，`module=seckill` | **一张表按 `module` 区分，不建多张日志表** |
| 限流/幂等 | AI 网关 `@RateLimit` | 下单 `@Idempotent` + `@RateLimit` | 同一套注解与切面，配置不同 key 维度 |
| 返回/异常 | 全部 `CommonResult` + 统一异常码 | 同左 | 见 §5.9 |

---

## 5. 关键设计权衡：为什么这么选

### 5.1 为什么用 Redis Lua 原子预扣，而不是「先查库存再扣减」

- **问题**：秒杀的接口层是多实例、多线程并发的。「`GET stock` → 判断 `stock > 0` → `DECR`」是三次 Redis 往返，中间没有任何互斥，N 个线程可以同时读到 `stock=1` 并都判断通过，结果是超卖。即使在 Java 里加 `synchronized`，也只对单 JVM 有效，多实例部署立刻失效。
- **选择**：把「读库存 → 判断 → 扣减 → 用户去重」整体放进一个 Lua 脚本 `seckill_deduct.lua`，由 Redis 单线程原子执行。返回码语义完整：`1 成功 / 0 库存不足 / -1 重复下单 / -2 库存未预热 / -3 参数非法`，Java 侧只做映射，不做任何库存判断。
- **用户去重为什么放在扣减之前**：脚本先 `SISMEMBER KEYS[2] member`，命中重复直接 `return -1`，**重复请求不产生任何写操作**，避免「扣了库存才发现重复」需要回滚。
- **代价 / 边界**：Redis 预扣只是前置过滤，真正的持久化幂等仍靠数据库唯一索引（见 5.2）；Redis 与 MySQL 之间的最终一致性靠 MQ 消费与 T05 的定时对账兜底。
- **状态**：`已实现`。全仓整套验收：全仓 **116 个测试全绿**（common 13 / demo 2 / search 7 / portal 33 / ai 61），0F/0E/0S；`9` 个模块 BUILD SUCCESS、前端 `npx vite build --emptyOutDir false` EXIT=0（本机 safe-delete 守卫会拦截原样 `vite build` 删除 `dist/assets`，需带该参数，属环境约束、非项目问题）、admin-web `npx vue-tsc --build` 无类型错误。**116 为团队功能验收测试数，不是性能压测指标**；T05 独立 QA 8/8 PASS。

### 5.2 为什么 Lua 里用 `SET` 归一化写回，而不是 `DECRBY`

- **问题（真实踩坑）**：`RedisTemplate` 的 value 序列化器由 `BaseRedisConfig` 统一配置，Jackson 会把整数序列化成**带引号的字符串**（例如库存 `2` 存成 `"2"`）。此时执行 `DECRBY` 会直接抛 `ERR value is not an integer or out of range`，预扣失败；而且部分写入路径可能带类型信息，格式更不统一。
- **选择**：脚本用 `parse_int` 统一解析（先 `tonumber`，失败再用 `string.match(tostring(value), '-?%d+')` 抽取数字），判断通过后用 `redis.call('SET', KEYS[1], tostring(stock - count))` **归一化写回纯数字字符串**，而不是 `DECRBY`。
- **为什么这样更稳**：无论预热侧写入的是纯数字、带引号字符串还是带类型信息的 JSON，读侧都能解析；写回后永远是纯数字，后续扣减与解析都可重复、稳定。脚本注释也说明库存 key 设计为「活动结束后清理、无 TTL」，所以 `SET` 清除 TTL 是可接受的。
- **附带收益**：`parse_int` 对 `-1` / `-2` / `-3` 这类返回码与参数非法场景也能给出确定行为（`count < 1` 返回 `-3`）。
- **状态**：`已实现`（这是 T01 之后专门修复的一个缺陷，见 `seckill_deduct.lua` 注释）。

### 5.3 为什么幂等要「双保险」甚至三保险

- **问题**：重复点击、网络重试、MQ 消息重投，都会在三个不同层面制造重复：请求层、DB 层、消费层。只防一层必然漏。
- **选择**：
  1. **请求层**：`@Idempotent` 切面用 `SETNX EX` 抢占 token（TTL 10s），key 为 `mall:seckill:idem:{token}`；token 可来自 `Idempotent-Token` 头或 `token` / `idempotentToken` 参数，否则按「方法签名 + 参数 + IP」生成 UUID。Redis 故障时 **fail-close 拒绝请求**，因为秒杀链路不允许「无幂等保护」地放行。
  2. **DB 层**：`seckill_order` 上的 `UNIQUE KEY uk_activity_member(activity_id, member_id)`（一人一单）+ `uk_order_no`，是最终防线和唯一真相来源。
  3. **消费层**：`SeckillOrderConsumer` 用 `INSERT IGNORE` 落库，重复消息不会重复生成订单；插入返回 0 时只打一条 info 日志。
- **一个容易被追问的细节**：幂等切面在**业务方法抛异常时会释放 token**（`catch (Throwable e) → redisService.del(key)`）。否则一次「已抢完」或「MQ 投递失败」会导致用户在 10s 内无法重试。这体现了 token 是「防并发重复」而不是「永久封禁」。
- **状态**：`已实现`。

### 5.4 为什么要 MQ 削峰、消息确认后返回「排队中」

- **问题**：如果下单接口同步做完「预扣 + 写 `seckill_order` + 写真实订单 + 更新 ES」，一次请求要串起 4 次 DB/ES 写，瞬时高并发下数据库连接池与 RT 都会被打爆，秒杀的意义就没了。
- **选择**：接口只做「Lua 预扣」+「投递一条 MQ 消息」两件轻量操作，收到 broker 确认且未退回后返回「排队中」（`SeckillServiceImpl.seckill` 返回 `0L`，`CommonResult` 的 message 为「排队中」），由 `SeckillOrderConsumer` 异步落库。前端用 `GET /portal/seckill/result` 轮询状态（0 排队中 / 1 待支付 / 2 已支付 / 3 已关闭 / 4 失败）。
- 发布失败按送达状态处理。明确未送达时，`seckill_cancel_reservation.lua` 在同一脚本内回补并移除会员标记。确认超时或状态不明时保留预扣，返回 `20004` 并提示查询订单，异常需对账。
- **延迟关单为什么用队列级 TTL + 死信队列（T05 已实现）**：15 分钟未支付自动关单并回补库存。实现用**队列级** `x-message-ttl=900000`（而非逐消息 `expiration`）+ 死信回同一 exchange，`MqConstant` 定义 `mall.order.delay.exchange` / `mall.order.close.queue` / `ORDER_CLOSE_DELAY_MS = 15 * 60 * 1000`。选队列级 TTL 是因为逐消息 expiration 在RabbitMQ 里不会提前出队、要等队头过期，队列级 TTL 更简单可靠；选 TTL + DLX 而不是 `x-delayed-message` 插件，是为了**不依赖额外插件**、兼容当前 RabbitMQ 3.13.7；选 MQ 而不是定时扫表，是为了避免全表扫描对 DB 造成周期压力。库存只回补一次靠 `closeIfUnpaid` 的 CAS（status 1→3），关单后**不清除** seckillUser 去重标记以维持一人一单；QA 实测 10.3s 关单、回补恰好 1 次。
- **代价 / 边界**：异步意味着「返回成功」不等于「订单已生成」，必须靠结果轮询 + `mall-portal` 的 `@Scheduled` 定时对账（`mall:seckill:reconcile:last` 跨进程传递结果）给用户确定答案；这也是面试里最值得主动讲的一致性权衡。
- **状态**：削峰与异步落库、延迟关单、定时对账、ES 同步、热点锁**全部 `已实现`**（T05 独立 QA 8/8 PASS）。

### 5.5 为什么 ES 7.17.3 不做向量，而要两路召回 + RRF 融合

- **问题**：本项目锁定 Elasticsearch 7.17.3（AGENT.md 明确禁止升级到 8.x），而 7.17 **没有原生 knn / dense_vector 近邻检索能力**。硬把向量塞进 ES 要么不可用，要么要靠 script-score 暴力计算，性能与可维护性都很差。
- **选择**：把混合检索拆成两路，各做自己擅长的事：
  - **关键词路**：复用 `mall-search`，`GET` / `POST /esProduct/recall(keyword, topN=20)` 返回精简 `RecallItemDTO{skuId/name/price/pic/sale/stock/subTitle}`；mock 下另有 `pms_product` DB 兜底 + 演示候选池，**不强依赖 ES**；
  - **语义 / 向量路**：`VectorStoreClient` 抽象，mock 下用 `[MOCK]` 向量命中对同一候选池做语义重排；真实通道默认 Dify 知识库 API，外接 Milvus / Qdrant 为可选（选型仍待明确）；
  - **融合**：用 **RRF（Reciprocal Rank Fusion）** `score = Σ 1/(k + rank_i)`，`k=60`（设计文档 §4.1 与 AGENT.md Phase 4 一致），再按销量/库存做轻量加权；结果封装为 `HybridSearchResult{keyword, requestId, items, source, degraded, esCount, vectorCount, rrfK, message}`，Service 层 `List<HybridItem> hybridSearch(keyword, topN, k)` 签名仍保留可用。
- **为什么选 RRF 而不是分数加权**：两路的原始分数**量纲完全不同**（ES 的 BM25 分 vs 向量余弦相似度），直接加权需要先做归一化、调参且对分布敏感。RRF 只依赖**排名**，不需要分数可比，也不需要训练，对异常分数鲁棒，是工业界混合检索的低成本默认方案。结果携带 `source(both / es / vector / keyword_search / empty_result)`，便于评估与前端解释。
- **检索评估**　`POST /ai/feedback` 记录反馈，混合检索结果返回 `esCount` 与 `vectorCount`。计算 recall@10 仍需标注集和评估脚本。
- **状态**：`已实现`（T03 落地：两路召回、RRF、HybridSearchResult、反馈回写、前端商品卡）；`recall@10` 评估脚本与真实向量库选型仍是 `design-ab.md` §8 的待明确项 / T05 规划。

### 5.6 为什么 AI 调用一律 8s 超时 + `degraded` / `source` 标记

- **问题**：AI Provider 是外部不可控依赖，网络抖动、限流、输出不合法都会发生。如果直接把 `WebClient` 调用放在业务同步链路里，一次超时就会占住 Tomcat 线程，进而拖垮交易链路 —— 这违背「核心交易链路不可被增强能力拖垮」的底线。
- **选择**：`AiGateway` 作为**唯一收口**，业务 Service 不裸调 Provider：
  - `Mono.fromCallable(...).subscribeOn(Schedulers.boundedElastic()).timeout(Duration.ofMillis(gatewayMs)).block()`，`ai.timeout.gateway-ms=8000`、`connect-ms=2000`，Dify/FastGPT 客户端另有各自 `timeout-ms=8000`；
  - 任何异常（含超时、空响应、schema 校验失败）都 `catch` 后走 `fallback`，**不向调用方抛异常**；
  - 响应必带 `degraded` 与 `source`：正常为 `degraded=false` + `source=both`（或单路 `es` / `vector`）+ 真实 SKU（26/27/28/29/37，真实 name/price；T02 文案为 `source=provider`）；`AiChatResponse` 另补 `provider / gatewaySource / searchSource / requestId` 便于排查。降级为 `degraded=true`：**T03 导购链**已接上 `FallbackEnum.KEYWORD_SEARCH`，无关关键词 / 乱码 / `<script>` 触发 `source=keyword_search`（`esCount=0` / `vectorCount=0`、兜底 `[MOCK] ...`、绝不标 `both`），`__provider_down__` 探针可触发 `AiGateway.chatFallback`；**T02 文案链**仍是 `provider=local` + `source=empty_result` 空结果占位。二级降级 `empty_result` 仅 `mock-mode=false` 且 ES/DB 全空时可达、mock 下运行时不可达（见 §7.1，两条链路降级深度不同）；
  - 每次调用无论成败都写 `ai_call_log`（`module / provider / api_path / cost_ms / tokens / success / fallback / error_msg`），失败日志同样记录，便于统计**降级率**。
- **为什么标记要让前端看见**：`degraded` / `source` 是压测时统计降级率、前端做「当前为智能推荐 / 普通搜索」提示、以及面试讲解「AI 挂了不影响下单」的直接证据，不是可有可无的字段。
- **为什么 `mock-mode=true` 如此重要**：`DifyClient` / `FastGPTClient` 在 mock 下返回带 `[MOCK]` 标记的结构化数据、**不发真实 HTTP**，但仍完整经过限流 → 超时闸门 → 降级判定 → 日志链路。因此**无需任何真实 API Key** 就能端到端演示 AI 能力，**并且无需改配置即可演示降级**：无关关键词触发召回侧 `keyword_search`、`__provider_down__` 探针触发 Provider 侧 `chatFallback`。把 `mock-mode` 改为 `false` 且保持凭证为空是第二种（真实异常）方式，**非唯一方式**（见 §7.1）。
- T03 已接入网关、导购、混合检索、会话和反馈。T05 增加延迟关单、对账、ES 同步和热点缓存，T06 补齐商品静态属性缓存接入和文案服务鉴权。

### 5.7 为什么 Redis 故障时，限流 fail-open、幂等却 fail-close

这是一组**看起来矛盾、其实完全合理**的选择，面试很值得主动讲：

| 组件 | Redis 故障时的行为 | 为什么 |
|---|---|---|
| `@RateLimit` 限流切面 | **fail-open**：`catch (Exception e) → LOGGER.warn("限流组件不可用，本次请求放行")`，然后继续 `joinPoint.proceed()` | 限流是**增强型保护**，不是正确性前提。若因 Redis 挂了就拒绝所有请求，等于一个可选组件把整个交易入口打挂，故障被放大。放行只是暂时失去频率限制，业务仍然可用，同时告警让人介入。 |
| `@Idempotent` 幂等切面 | **fail-close**：`catch (Exception e) → 抛 ApiException("幂等校验服务暂时不可用，请稍后重试")` | 幂等是**正确性前提**。秒杀场景下无幂等保护地放行，会产生重复订单、超卖风险，属于数据错误，恢复成本远高于短暂拒绝服务。宁可快速失败，也不能在不确定状态下写数据。 |

判断依据可以归纳成一句话：**「失去它会不会产生错误数据」**——会，就 fail-close；只是少一层保护，就 fail-open。
同理还有第三处：AI 调用日志投递失败时降级为同步落库、落库再失败只记日志，因为**日志绝不能影响业务响应**（`AiCallLogServiceImpl` 与 `AiGateway.asyncLog` 都做了这层保护）。

- **限流曾经「看起来有、实际不生效」（已修复，只改 T01 实现）**：`RedisServiceImpl.executeLua` 原用 `DefaultRedisScript<Object>`；Spring Data Redis 3.x + Lettuce 下 `ValueOutput` 不支持 `set(long)`，解析 Lua 整型回复会抛 `UnsupportedOperationException`，被 `RateLimitAspect` 的 `catch` 吞掉后按 fail-open 放行，于是**限流永远不触发**。改为 `DefaultRedisScript<Long>` 后限流真正可达：带固定 `X-Member-Id` 头（或不带头用同一 IP）在 60s 内连打 11 次 `POST /ai/chat`，第 1~10 次 `code=200`，**第 11 次 `code=10003`「操作过于频繁，请稍后再试」**。**未改切面逻辑**（fail-open 仍是设计选择）；`SeckillServiceImpl.parseLuaResult` 按 `Number` 处理，秒杀 19 个测试全绿未破坏。
- **状态**：`已实现`（`RateLimitAspect` / `IdempotentAspect` / `AiCallLogServiceImpl`；含上述 `DefaultRedisScript<Long>` 修复）。

### 5.8 其余几个值得讲清的约束

| 约束 | 为什么 |
|---|---|
| 统一 `mall:` key 前缀 | 原工程已有 `ums:` / `oms:` 等业务 key，统一前缀避免冲突、便于按前缀批量排查与清理；`RedisKey` 集中模板与 TTL，杜绝散落的字符串拼接 |
| 一张 `ai_call_log` 按 `module` 区分 | A/B 两线共用埋点风格，不建多张日志表；`module` 取值 `chat/copy/search/reconcile/seckill`，压测时一条 SQL 就能统计全链路 |
| 不引入 Redisson | 新版 Redisson 要求 Redis ≥ 5，本机是 **3.0.504**，不兼容。分布式锁改用 `RedisService + Lua` 自己实现，`SET key val NX EX sec`（2.6.12+ 支持），释放时用唯一随机 value + Lua 校验后删，防误删 |
| 不升级 ES、不引入 Milvus SDK | ES 锁 7.17.3（AGENT.md 硬约束）；Milvus SDK 是 `可选`，默认走 Dify 知识库 API，避免为未验证的效果增加依赖 |
| JDK 17，不能用 21 | JDK 21 下 `bcprov-jdk18on` 在 fat jar 内 JCE 验签失败（`JCE cannot authenticate the provider BC`），登录报 401。见 `phase-0.md` 踩坑 1 |
| `mall-mbg` 禁改、`mall-security` 复用 | `mall-mbg` 是生成代码，手改会被下次生成覆盖；新增表 Mapper 放各模块自己的 `mapper` 包。JWT 已有成熟实现，重写只会引入不一致 |
| 延迟关单不用插件、不轮询扫表 | 见 §5.4 |
| `CommonResult` + 双轨异常码 | 设计文档写字母业务码 `A0001/S0001`，但工程现有 `CommonResult.code` 与 `IErrorCode.getCode()` 是 `long`。`AiErrorCode` 同时保留 `bizCode`（字母，前端精确识别）与 `code`（A 段 10001+、S 段 20001+，传输用），是**对既有工程的兼容**，不是设计漂移 |
| 构建加 `-Ddocker.skip=true` | 父 pom 硬编码 `docker.host = 192.168.3.101:2375`，默认 `mvn install` 会尝试构建镜像并超时 |

---

## 6. 数据结构与接口现状

### 6.1 六张新增表（DDL 均已落地）

| 表 | 归属 | 关键字段 / 约束 | 用途 |
|---|---|---|---|
| `ai_call_log` | A/B 共用 | `module`、`provider`、`cost_ms`、`tokens`、`success`、`fallback`、`error_msg`；索引 `idx_module_created` | 每次 AI 调用与秒杀关键节点埋点 |
| `ai_chat_session` | A | `member_id`、`updated_at`；`idx_member` | 导购会话 |
| `ai_chat_message` | A | `session_id`、`role`、`content`、`sku_ids`（JSON 数组）；`idx_session` | 上下文追问 |
| `ai_search_feedback` | A | `request_id`、`sku_id`、`action(view/cart/buy)`、`score` | `recall@10` 评估 |
| `seckill_activity` | B | `sku_id`、`seckill_price`、`stock`、`start_time`、`end_time`、`status`；`idx_sku_time` | 秒杀活动 |
| `seckill_order` | B | `activity_id`、`member_id`、`order_no`、`status`；**`UNIQUE uk_activity_member`**、`uk_order_no` | 一人一单幂等 |

> DDL 源文件：`document/sql/ai_ddl.sql`、`document/sql/seckill_ddl.sql`，均使用 `CREATE TABLE IF NOT EXISTS`。

### 6.2 接口清单与状态

| 接口 | 方法 | 状态 | 说明 |
|---|---|---|---|
| `/ai/health` | GET | `已实现` | mock 下各 Provider 返回 `MOCK` |
| `/ai/copy` | POST | `已实现` | 内部密钥校验后生成文案，返回 `text / provider / degraded / source / editable` |
| `/portal/seckill/order` | POST | `已实现` | 返回 `0L` + 「排队中」 |
| `/portal/seckill/result` | GET | `已实现` | `{status, orderNo}` 轮询 |
| `/portal/seckill/activity/list` | GET | `已实现` | 活动进行中 / 未开始活动 |
| `/admin/seckill/activity`（POST/PUT）、`/list`、`/{id}`、`/{id}/online` | — | `已实现` | CRUD、详情、上架预热 |
| `/ai/chat` | POST | `已实现` | 智能导购；`AiChatRequest{sessionId, memberId, question, topN=3}`，返回 `AiChatResponse` |
| `/ai/session/create` | POST | `已实现` | `@RequestParam memberId`，返回新 `sessionId` |
| `/ai/session/{id}/messages` | GET | `已实现` | 历史消息，`sku_ids` 记录推荐 SKU |
| `/ai/feedback` | POST | `已实现` | `AiFeedbackRequest`，`action` 限 `view/cart/buy`；失败码 `10006` / `[A0006]` |
| `/search/hybrid` | GET / POST | `已实现` | GET 参数 `keyword, topN=20, rrfK=60`；POST body `HybridSearchRequest`；返回 `CommonResult<HybridSearchResult>`（**非** `List<HybridItem>`） |
| `/esProduct/recall` | GET / POST | `已实现` | 返回 `CommonResult<List<RecallItemDTO>>`（mall-search 8081，供 mall-ai 内部调用） |
| `/portal/ai/chat` | POST | `已实现` | C 端聚合，RestTemplate 转发到 `http://localhost:8083/ai/chat`（连接 2s / 读 8s），返回 `CommonResult<JsonNode>`；会话由 mall-ai 落库 |
| `/admin/seckill/reconcile` | GET | `已实现` | T05 定时对账结果（portal 写 Redis `mall:seckill:reconcile:last`、admin 读）；对账看板 `reconcile.vue` |
| `/admin/ai/copy` | POST | `已实现` | T05 后台文案入口；admin 转发层解包 mall-ai 的 `CommonResult`，成功时外层 `data.text="[MOCK] Dify copy generated"`、`degraded=false`、`source=provider` |
| `/admin/es/sync/product/{id}` | POST | `已实现` | T05 ES 异步同步触发（`?action=upsert/delete`），经 `mall.es.sync.exchange` → `EsSyncConsumer` |

### 6.3 关键 Redis Key 与 MQ 命名（可观测点，讲解时很有用）

| 类型 | 名称 | 用途 |
|---|---|---|
| Redis | `mall:seckill:stock:{activityId}` | 秒杀库存预扣（无 TTL，活动结束清理） |
| Redis | `mall:seckill:user:{activityId}:{memberId}` | Lua 内用户去重 set |
| Redis | `mall:seckill:idem:{token}` | 幂等 token，TTL 10s |
| Redis | `mall:ai:ratelimit:{memberId}` | 用户级 AI 限流，60s 窗口 |
| Redis | `mall:ai:session:{sessionId}` | 会话上下文，30min |
| Redis | `mall:seckill:result:{orderNo}` | 排队结果缓存，30min |
| MQ | `mall.seckill.exchange` / `seckill.order` / `mall.seckill.order.queue` | 秒杀削峰 |
| MQ | `mall.order.delay.exchange` / `order.close` / `mall.order.close.queue` | 延迟关单（T05 已实现，队列级 TTL 900000 + DLX） |
| MQ | `mall.es.sync.exchange` / `es.sync` / `mall.es.sync.queue` / `mall.es.retry.queue` | ES 同步与重试（T05 已实现；重试队列 TTL 30000、超 3 次丢弃） |
| MQ | `mall.ai.log.exchange` / `ai.log` / `mall.ai.log.queue` | AI 调用日志异步落库（已实现） |

---

## 7. 与设计文档 / 目标态的差异说明（落地核对结果）

以下是把 `design-ab.md`、`class-diagram.mermaid`、`sequence-diagram.mermaid` 与**当前仓库实际代码**（含 T03、T05 落地结果）逐项核对后的差异。**T01~T05 全部落地，早期的阶段性状态差异已全部消除**；剩余差异主要是设计文档的字段 / 结构 / 文件名与实际实现的偏差，以及待明确项 / 待实测数据。对外讲解时必须说清，否则容易被追问穿帮。

| # | 设计文档表述 | 当前实现 | 讲解时的正确说法 |
|---|---|---|---|
| 1 | §3.2 的接口清单 | T01~T05 接口全部落地；另按任务书补充 `POST /search/hybrid`、`POST /esProduct/recall`、`POST /ai/feedback`、`/ai/session/create`、`/admin/es/sync/product/{id}` | 含 `/admin/seckill/reconcile`、`/admin/ai/copy` 均已 `已实现`，可如实写为上线 |
| 2 | §7.2 异常码为 `A0001/S0001` 字母码 | `AiErrorCode` 双轨：字母 `bizCode` + 数字 `code`（A 段 `10001+`、S 段 `20001+`）；T03 增补 `10004/A0004`（空 question）、`10005/A0005`（反馈参数非法）、`10006/A0006`（**仅**写入异常） | 因 `CommonResult.code` 是 `long` 做了兼容；`/ai/chat` / `/ai/feedback` / `/ai/search` 已移除 `@Valid` 改显式校验，不再被 `GlobalExceptionHandler → VALIDATE_FAILED(404)` 接管（`404` 仅留给空 keyword 校验），详见 §7.1 |
| 3 | §7.3 降级链「Dify 异常 → 关键词搜索 → 空结果兜底」 | **三态真实口径**：正常 `source=both`/`es`/`vector` + `degraded=false`；一级降级（无关关键词 / 乱码 / `<script>`）→ `degraded=true` + `source=keyword_search`，`esCount=0`/`vectorCount=0`、兜底 `[MOCK] ...`、**绝不标 `both`**；二级 `empty_result` **仅 `mock-mode=false` 且 ES/DB 全空时可达，mock 下运行时不可达**。**T02 文案链 `AiGateway.generateCopy`** 仍是 `empty_result` 空结果占位；`source=fallback` 全仓 0 处 | 讲清两条链路降级深度不同 + mock 下看不到 `empty_result` 的边界，不要笼统说「都降级为关键词搜索」，详见 §7.1 |
| 4 | 类图 / 时序图中 `AiGateway.chat(...)` | T03 已落地完整导购编排（`POST /ai/chat`、会话、混合检索、降级），网关仍承担超时 / 降级 / 日志收口 | 讲「编排已落地、网关职责不变」即可，不要照图念方法签名 |
| 5 | §3.2 `/portal/seckill/order` 出参「返回秒杀订单 id 或排队中」 | 实现统一返回 `0L` 且 message 为「排队中」，订单 id 由 Consumer 异步生成 | 结果靠 `/portal/seckill/result` 轮询；T03 未改动这一行为 |
| 6 | §8 待确认项 #7「mall-ai 8083 与 8080/8081/8082 是否冲突」 | 实测 `mall-portal` 是 **8085**，`mall-search` 8081、`mall-demo` 8082、`mall-admin` 8080 | 端口无冲突，可直接并行启动 |
| 7 | §7.5 MQ 表未写 `mall.ai.log.exchange` 的队列名 | `MqConstant.AI_LOG_QUEUE = "mall.ai.log.queue"`（注释说明由设计推导） | 属合理补全，非偏差 |
| 8 | §2.7 前端文件清单 | 前端为**独立仓库**（`mall-app-web` / `mall-admin-web`），本仓库不含 `.vue` 源码 | 演示需切到对应前端仓库，或直接用后端接口演示 |
| 9 | 原版 README 声明 MySQL 5.7 / Redis 7.0 / MongoDB 5.0 / RabbitMQ 3.10.5 | 本机实测 8.0.46 / 3.0.504 / 9.0.9 / 3.13.7 | 以 `environment.md` 为准，逐项对照见 `readme-diff.md` |
| 10 | §3.2 `/search/hybrid` 出参 `List<HybridItem>` | 返回 `CommonResult<HybridSearchResult>`：`{keyword, requestId, items, source, degraded, esCount, vectorCount, rrfK, message}`；Service 层 `List<HybridItem> hybridSearch(keyword, topN, k)` 签名仍保留 | T03 为做召回来源对比与 recall 评估包了一层结果对象，**不是字段删改** |
| 11 | §3.2 只列 `GET` 的召回 / 混合检索接口；`AiChatRequest` 无 `memberId` | `POST /search/hybrid`（body `HybridSearchRequest{keyword, topN, rrfK}`）、`POST /esProduct/recall`、`POST /ai/feedback` 为按任务书补充；`AiChatRequest` 增加 `memberId` | 属「补充」而非改名，设计要求的字段全部保留 |
| 12 | DTO 字段：`RecommendItemDTO{skuId, reason, score}`、`HybridItem{skuId, score, source}`、`AiChatResponse{sessionId, answer, items, source, degraded}` | 三者设计字段全部保留；另补 `name/price/pic/source`（供前端商品卡）、`HybridItem` 补 `name/price/pic/reason`、`AiChatResponse` 补 `provider/gatewaySource/searchSource/requestId` | 讲「保留设计 + 补可观测字段」，不要说改了契约 |
| 13 | §2.7 写 `src/api/ai.js`；`help/index.vue` 标注为「修改」 | 前端实际是 TypeScript + `src/apis/`，落地为 `src/apis/ai.ts`、`src/composables/useAiChat.ts`；仓库原本没有帮助中心，故 `src/pages/help/index.vue` 是**新增**而非修改 | 以各前端仓库实际文件名为准；`.env` 新增 `VITE_AI_API_BASE_URL=http://localhost:8083` |
| 14 | §3.2 `/portal/ai/chat` 描述为「透传 + 会话落库」 | `mall-portal` 用 RestTemplate 轻量转发到 `http://localhost:8083/ai/chat`（连接 2s / 读 8s），返回 `CommonResult<JsonNode>`；**会话与消息由 `mall-ai` 落库，portal 不落库** | 讲清聚合层只做转发与超时降级，避免说反 |
| 15 | 原设计 §8 的外部依赖与待测项 | 向量通道未接入真实 Milvus / Qdrant。凭证与售后语料待提供 | 机器规格与本机秒杀结果见 [T07](phase-7.md)。持续容量及真实 AI 效果待测 |

### 7.1 最后一轮落地口径与建议级已知限制

**A. 降级链三态与可演示方式（独立 QA 复验口径）**

| 态 | 触发 | 响应 |
|---|---|---|
| 正常 | 「拍照手机」等真实 query | `source=both`（或单路 `es` / `vector`）+ `degraded=false` + 真实 SKU（26/27/28/29/37，真实 name/price） |
| 一级降级（召回侧） | 无关关键词 / 乱码 / `<script>`，**`mock-mode` 下即可** | `degraded=true` + `source=keyword_search`，`esCount=0` / `vectorCount=0`，items 的 `source=keyword_search`、`reason="关键词召回降级，返回兜底推荐（非真实命中）"`，商品 `[MOCK] ...`（skuId 1005/1008/1006）；**兜底绝不标 `both`** |
| 一级降级（Provider 侧探针） | `POST /ai/chat {"question":"手机 __provider_down__"}`，**`mock-mode` 下即可，无需凭证 / 不改配置 / 不发 HTTP** | 触发 `AiGateway.chatFallback`；`ai_call_log` 落 `module=chat, success=0, fallback=1, error_msg="AI返回内容为空"` |
| 二级降级 | 仅 `mock-mode=false` 且 ES/DB 全空 | `empty_result` + `degraded=true`；**`mock-mode` 下运行时不可达** |

`source` 取值统一为 `both / es / vector / keyword_search / empty_result`（`AiSearchController` Javadoc 同口径），`source=fallback` 全仓已 0 处。正常 / 一级降级的通道细节保留在 `gatewaySource` / `searchSource`。

**B. 错误码口径（全文统一）**

| 码 | 含义 |
|---|---|
| `10004 / A0004` | 空 question（空格 / 缺字段 / 空 body 均同） |
| `10005 / A0005` | 反馈参数非法 5 类（缺 skuId / 缺 action / 空格 action / 非法 action / score 越界） |
| `10006 / A0006` | **仅**写入异常 |
| `404` | 空 keyword 校验（GET / POST 一致） |
| `10003` | 限流触发「操作过于频繁，请稍后再试」 |

`/ai/chat`、`/ai/feedback`、`/ai/search` 已移除 `@Valid` 改显式校验，不再被 `GlobalExceptionHandler → VALIDATE_FAILED(404)` 接管。前端 `aiChatAPI` 仅网络 / HTTP 失败时降级 portal，业务码经 `AiApiError` 上抛、`useAiChat` 以 `ai_business_error:<code>` 展示；`aiFeedbackAPI` 的 10005 不展示到 UI（best-effort 设计）。

**C. 限流从「假」变「真」（已修复，只改 T01 实现）**

见 §5.7：`RedisServiceImpl.executeLua` 由 `DefaultRedisScript<Object>` 改为 `DefaultRedisScript<Long>`，解决 Spring Data Redis 3.x + Lettuce 下 `ValueOutput` 不支持 `set(long)` 导致 Lua 整型回复解析抛 `UnsupportedOperationException`、被 `RateLimitAspect` 的 `catch` 吞掉后 fail-open 放行的问题。修复后 60s 内第 11 次请求返回 `code=10003`。**切面逻辑未改**；`SeckillServiceImpl.parseLuaResult` 按 `Number` 处理，秒杀 19 个测试全绿未破坏。

**D. QA 记录与 T06 变更**

| # | 事项 | 说明 |
|---|---|---|
| 1 | `mock-mode` 下 `empty_result` 不可达 | QA 用 8 keyword × 10 topN = 80 组探测，0 次命中；根因 `DemoProductCatalog.java:32` 的 size 恒 ≥1、`KeywordRecallClient.fallbackHits()` 恒返回演示池。生产路径由 `HybridSearchDegradationTest` 用 mockMode=false + 不可达 baseUrl 覆盖通过；建议级、非阻断，**不修代码，只注明** |
| 2 | `src/apis/ai.ts:93` `AI_BUSINESS_CODE` 常量定义后 0 引用 | 实际判定靠 `AiApiError.business`，无害死代码 |
| 3 | `src/apis/ai.ts:192-198` `aiFeedbackAPI` catch 无差别 `return false` | `10005` 不展示到 UI，best-effort 设计 |
| 4 | `--emptyOutDir false` 让 `dist/assets` 新旧 chunk 并存 | 本机 safe-delete 守卫所致，非代码问题；发布前可手动清理 |
| 5 | T06 文案服务鉴权 | admin 与 mall-ai 需配置同一非空 `MALL_AI_COPY_KEY`。内部接口校验 `X-Mall-Copy-Key`，缺失或错误时拒绝生成。8083 仅供受信网络访问。 |
| 6 | 对账 / ES 同步演示前置条件 | 演示对账或 ES 同步前需确保 `mall-search`(8081) 与 `mall-portal`(8085) 在线，否则 MQ 消息只堆积不消费（QA 实测） |

---

## 8. 小结：三条可以直接讲给面试官的主线

1. **正确性优先**：Lua 原子预扣 + 唯一索引 + `INSERT IGNORE` + 幂等 token 四层防超卖/防重复；Redis 故障时按「会不会产生错误数据」决定 fail-open / fail-close。
2. **可用性优先**：AI 一律 8s 超时 + 降级标记 + 日志异步化；秒杀用 MQ 削峰把同步写变异步；任何增强能力失效都不穿透到交易链路。
3. **工程克制**：不升级 Spring Boot / ES、不改 `mall-mbg`、不引入 Redisson 与 Milvus SDK、不装 MQ 插件、不轮询扫表、不编造凭证与压测数字 —— 在既有工程约束下用最小改动达成目标，本身就是架构能力。
