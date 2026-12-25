# 3 分钟演示脚本 —— AI 智能电商 + 高并发秒杀中台

> 配套：[`portfolio.md`](./portfolio.md)（总览与截图占位）、[`architecture.md`](./architecture.md)（设计权衡）。
> T06 起，文案演示需在 admin 和 mall-ai 启动前注入相同的非空 `MALL_AI_COPY_KEY`。使用后台 JWT 调用 `/admin/ai/copy`。密钥仅由后端持有，详见 [T06 启动说明](phase-6.md)。
>
> **本脚本所有「预期返回」均按当前仓库代码推导，占位符用 `<...>` 表示需要现场填的真实值，不含任何编造的业务数据或压测数字。**

---

## 0. 状态图例与红线（先读）

| 标记 | 含义 | 本脚本中的分镜 |
|---|---|---|
| `已实现` | 现在就能现场跑通 | 1、2、3、4、5、6、7（T01 / T02 / T03 / T04 全部落地） |
| `已实现`（T05 进阶） | T05 五项能力已落地、可演示，但演示耗时较长 | 第 7 节「T05 进阶演示」：延迟关单、对账、ES 同步、后台文案按钮 |
| 部分实测 | 本机秒杀突发请求 | 仅引用 [T07](phase-7.md) 和 [T07.1](phase-7.1.md) 已验证的范围 |
| 部分实测 | 本机导购与检索 | [T08](phase-8.md) 使用真实 ES 与模拟向量。演示时区分模拟网关、HTTP 故障验证和外部真实模型 |

**红线**：
- 分镜 4、5 已由 T03 落地，直接按正式路径演示；**不要**再讲「这部分正在开发」。
- 分镜 6 主路径在 `mock-mode=true` 下即可跑（无关关键词 / `__provider_down__` 探针），**无需切换配置或重启**；若要演示真实异常降级才切 `--ai.provider.mock-mode=false`，可提前录屏（占位 S09 / S10）。
- T05 的五项增强均已实现，独立 QA 8/8 PASS。演示性能时区分 HTTP 排队成功与数据库落单。
- 不展示任何 API Key；不报任何 QPS / P95 / recall@10 数字（见 [`performance-report.md`](./performance-report.md)）。文中出现的 `sessionId` / sku 编号 / `esCount` 等是 **T03 本机功能演示的观测示例值，随本地数据变化，不是压测指标**。
- 文中 JSON / URL 里的 `<...>` 均为**占位符**，需替换为对应类型的真实值；示例是字段示意，不是可直接复制执行的合法 JSON。

---

## 1. 演示前准备（不计入 3 分钟）

| # | 事项 | 命令 / 位置 | 检查点 |
|---|---|---|---|
| 1 | JDK 17 | `set JAVA_HOME=E:\develop\jdk-17.0.21.1+2` | **不能用 JDK 21**，否则登录 401（见 [`phase-0.md`](./phase-0.md)） |
| 2 | 中间件 | MySQL 3306、Redis 6379、RabbitMQ 5672（管理台 `http://localhost:15672`，guest/guest）；秒杀与 ES 检索另需 ES 9200 | 端口 LISTENING，见 [`environment.md`](./environment.md)。**AI 导购链路（分镜 4/5/6）只需 MySQL + Redis + RabbitMQ + `mall-ai`(8083)**：关键词通道走 `pms_product` DB 兜底 + 演示候选池，不强依赖 ES |
| 3 | 数据库 | 导入 `document/sql/mall.sql` + `ai_ddl.sql` + `seckill_ddl.sql` | 6 张新表存在；`pms_product` 有商品数据 |
| 4 | 检查演示数据 | 使用专用会员与新活动，核对 Redis 库存和现有队列 TTL | 保留历史活动与库存 |
| 5 | 编译 | `mvn clean install -DskipTests -Ddocker.skip=true` | T03 验收：9 个模块 BUILD SUCCESS |
| 6 | 测试（可选） | 见 [T08 验证命令](phase-8.md)，使用隔离 ES，本机已有队列 TTL 为 10 秒 | T08 后端回归 143 项通过，包含 3 项按需基础设施测试 |
| 7 | 启动 | `mall-admin` 8080、`mall-portal` 8085、`mall-ai` 8083、`mall-search` 8081 | 四个 Swagger UI 可访问；AI 演示只启 8083 即可 |
| 8 | mock 开关 | 确认 `mall-ai/src/main/resources/application-dev.yml` 中 `ai.provider.mock-mode: true` | 凭证保持空占位 |
| 9 | 演示数据 | 准备一个**真实存在的 skuId**、秒杀价、库存、起止时间，记下 `<skuId>` / `<stock>` / `<activityId>` | 不在文档里写死数字 |
| 10 | 令牌 | 后台用 `admin / 123456` 登录取 JWT；C 端用前台会员登录取 JWT，在 Swagger 的 Authorize 中填入 | 下单接口要带 JWT |
| 11 | 前端构建（录屏时用） | 独立仓库 `mall-app-web`：`npx vite build --emptyOutDir false` | T03 验收 EXIT=0；本机原样 `npx vite build` 会因 safe-delete 权限被拒，需带该参数 |
| 12 | 预录降级段 | 按分镜 6 提前跑一次并录屏 / 截图 | 占位 S09、S10 |

> 前端页面在独立仓库 `mall-admin-web` / `mall-app-web`，本仓库不含 `.vue` 源码。**推荐用接口直调（Swagger UI 或 curl）演示**，最稳且不依赖前端仓库。若要用页面，先切到对应仓库：T04 已产出「秒杀活动管理页」「秒杀专区页」，T03 已产出「AI 智能导购页」`src/pages/ai/assistant.vue`、「帮助中心」`src/pages/help/index.vue`、浮窗 `AiChatFloat.vue`、商品卡 `ProductCard.vue`；前端通过 `.env` 的 `VITE_AI_API_BASE_URL=http://localhost:8083` 连 `mall-ai`。

---

## 2. 时间轴总览

| 时间 | 分镜 | 主题 | 状态 |
|---|---|---|---|
| 0:00 - 0:20 | 1 | 后台创建并上架秒杀活动（预热库存） | `已实现` |
| 0:20 - 0:50 | 2 | C 端秒杀下单，立即返回「排队中」 | `已实现` |
| 0:50 - 1:10 | 3 | 轮询查排队结果，订单已异步落库 | `已实现` |
| 1:10 - 1:40 | 4 | AI 导购问答（含会话上下文追问） | `已实现` |
| 1:40 - 2:00 | 5 | 推荐商品卡片 / 混合检索 RRF | `已实现` |
| 2:00 - 2:35 | 6 | mock-mode 下演示两种降级（无关关键词 / `__provider_down__` 探针） | `已实现`，主路径无需改配置或预录 |
| 2:35 - 3:00 | 7 | 后台 AI 文案生成 + 收尾 | `已实现` |

---

## 3. 分镜详情

### 分镜 1 ｜ 0:00 - 0:20 ｜ 后台创建并上架秒杀活动 `已实现`

**操作路径**

- 页面：`mall-admin-web` → 秒杀活动管理页 → 新建活动 → 上架（T04 已产出该页，前端独立仓库）。
- 接口（推荐）：
  1. `POST http://localhost:8080/admin/seckill/activity`，Body：
     ```json
     {
       "skuId": <真实SKU，数值>,
       "seckillPrice": <秒杀价，数值>,
       "stock": <库存整数，数值>,
       "startTime": "<yyyy-MM-dd HH:mm:ss，需早于当前时间>",
       "endTime": "<yyyy-MM-dd HH:mm:ss，需晚于当前时间>"
     }
     ```
  2. `POST http://localhost:8080/admin/seckill/activity/{activityId}/online` 上架并预热库存。
  3. `redis-cli GET mall:seckill:stock:<activityId>` 观察预热结果。

> 时间窗必须覆盖当前时刻，`SeckillServiceImpl` 会校验 `status` 与 `startTime/endTime`，否则返回 `S0003 活动未开始或已结束`。

**预期返回**

- 创建：`CommonResult<Long>`，`data` 为 `<activityId>`。
- 上架：`CommonResult<Boolean>`，`data = true`。
- Redis：`mall:seckill:stock:<activityId>` 存在，值为 `<stock>`。由于 `RedisService` 使用 Jackson 序列化，**可能看到带引号的字符串值**（如 `"5"`）—— 这正是分镜 2 里 Lua 必须归一化写回的原因，讲解时一定要指出来。

**讲解词**

> 「先从后台建一个秒杀活动并上架。上架这个动作不只是改状态，它会把库存预热到 Redis 的 `mall:seckill:stock:{activityId}`。注意这里的值可能是带引号的字符串——因为 RedisTemplate 用了 Jackson 序列化。这个细节后面会直接决定 Lua 脚本怎么写。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-admin` 控制台 | 上架请求处理日志 |
| Redis | `mall:seckill:stock:{activityId}` | 预热值 = `<stock>`；无 TTL，活动结束才清理 |
| MQ | 此时无消息 | 上架不投递 MQ |
| DB | `seckill_activity` | 新增一行，`status = 1`（活动进行中） |
| `ai_call_log` | 此时无记录 | — |
| 截图占位 | S01、S02 | 待产出 |

---

### 分镜 2 ｜ 0:20 - 0:50 ｜ C 端秒杀下单，立即返回「排队中」 `已实现`

**操作路径**

- 页面：`mall-app-web` → 秒杀专区 → 选活动 → 立即抢购（T04 已产出该页）。
- 接口（推荐）：`POST http://localhost:8085/portal/seckill/order?activityId=<activityId>`，Header 带会员 JWT。
- 同时打开 RabbitMQ 管理台 `http://localhost:15672` 观察队列。

**预期返回**

```json
// CommonResult.success(0L, "排队中")，形如：
{ "code": 200, "message": "排队中", "data": 0 }
```

> `data = 0` **不是订单 id**，而是一个「排队中」哨兵值：订单 id 由 MQ 消费者异步生成。这一点面试时常被追问，务必讲清。
> 重复点一次（10s 内）会被 `@Idempotent` 拦截，返回 `S0002 请勿重复下单`；库存耗尽返回 `S0001 秒杀商品已抢完`；未预热返回 `-2` 映射的「秒杀活动尚未预热库存」。

**讲解词**

> 「下单接口只做两件事：用一段 Lua 脚本在 Redis 里原子完成『读库存 → 判断 → 扣减 → 用户去重』，然后发一条 MQ 消息，立刻返回『排队中』。没有同步写数据库，所以能扛住瞬时峰值。为什么不用先查后扣？因为那是三次往返、没有互斥，并发下必然超卖。脚本还有个坑：Jackson 写进去的库存是带引号的字符串，直接 `DECRBY` 会报 `value is not an integer`，所以我用 `SET key tostring(stock-count)` 归一化写回。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-portal` 控制台 | `秒杀下单MQ投递失败...`（仅在异常时）；成功路径无 ERROR |
| Redis | `mall:seckill:stock:{activityId}` | 值减 1，且被 Lua 用 `SET` 写成**纯数字** |
| Redis | `mall:seckill:user:{activityId}:{memberId}` | `SADD` 写入当前 memberId（用户去重 set） |
| Redis | `mall:seckill:idem:{token}` | 幂等 token，`SETNX EX` 10s；业务异常时会被删除 |
| MQ | `mall.seckill.exchange` → `seckill.order` → `mall.seckill.order.queue` | 消息入队，body 为 `SeckillOrderMessage` 的 JSON 字符串 |
| DB | 此时 `seckill_order` | 尚无记录（异步落库） |
| `ai_call_log` | 此时无记录 | — |
| 截图占位 | S03、S04 | 待产出 |

---

### 分镜 3 ｜ 0:50 - 1:10 ｜ 查排队结果 `已实现`

**操作路径**

- 页面：秒杀专区的排队态自动轮询。
- 接口：`GET http://localhost:8085/portal/seckill/result?activityId=<activityId>`，带会员 JWT。
- 同时查库：`SELECT id, activity_id, member_id, order_no, status FROM seckill_order WHERE activity_id = <activityId>;`

**预期返回**

```json
// Consumer 落库成功后，形如：
{ "code": 200, "data": { "status": 1, "orderNo": "SK..." } }
```

`status` 语义：`0 排队中 / 1 待支付 / 2 已支付 / 3 已关闭 / 4 失败`。`orderNo` 以 `SK` 开头。若 Consumer 尚未消费完，会是 `{"status": 0, "orderNo": null}`——**这正好演示异步最终一致**，稍等再查一次即可。

**讲解词**

> 「前端不盯着下单接口的返回值，而是轮询结果接口。消息由 `SeckillOrderConsumer` 消费，用 `INSERT IGNORE` 落库——重复消息靠 `uk_activity_member(activity_id, member_id)` 唯一索引兜底，不会生成两笔订单。幂等是三层：请求层的 SETNX token、数据库唯一索引、消费层的 INSERT IGNORE。这里也埋了下一个话题：15 分钟不支付要自动关单并回补库存，用 TTL + 死信队列，T05 已实现。演示时按实际队列 TTL 说明延迟时间。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-portal` 控制台 | `延迟关单消息已确认 orderNo=...`；重投时 `重复秒杀消息已忽略 activityId=... memberId=...` |
| Redis | `mall:seckill:result:{orderNo}` | 排队结果缓存（30min） |
| MQ | `mall.seckill.order.queue` | 消息已被 ack，队列回落 |
| DB | `seckill_order` | 新增一行，`status = 1`，`order_no` 唯一，`uk_activity_member` 生效 |
| `ai_call_log` | 此时无记录 | — |
| 截图占位 | S05、S06 | 待产出 |

---

### 分镜 4 ｜ 1:10 - 1:40 ｜ AI 导购问答 `已实现`

**操作路径**

- 主路径（字段最全，推荐）：`POST http://localhost:8083/ai/chat`，Body：
  ```json
  { "memberId": <会员ID>, "question": "想要 2000 元以内的拍照手机", "topN": 3 }
  ```
- 上下文追问：带上一步返回的 `sessionId` 再问「再便宜点」：
  ```json
  { "sessionId": <上一步返回的sessionId>, "memberId": <会员ID>, "question": "再便宜点", "topN": 3 }
  ```
- 会话验证：`GET http://localhost:8083/ai/session/<sessionId>/messages`；`POST http://localhost:8083/ai/session/create?memberId=<会员ID>` 可显式建会话。
- C 端聚合路径：`POST http://localhost:8085/portal/ai/chat`。`mall-portal` 用 RestTemplate 轻量转发到 `ai.service.base-url=http://localhost:8083` + `/ai/chat`（连接 2s / 读 8s），失败返回同构 `degraded=true` 降级响应而非 500 堆栈；**会话与消息不在 portal 落库，由 `mall-ai` 落库**。
- 前端页面：`mall-app-web` 的 `src/pages/ai/assistant.vue`（路由 `pages/ai/assistant`，标题「AI 智能导购」），浮窗 `AiChatFloat.vue` + 商品卡 `ProductCard.vue`。

**预期返回**

```json
// POST /ai/chat，mock-mode=true，形如：
{
  "code": 200,
  "data": {
    "sessionId": <会话ID>,
    "answer": "<导购话术>",
    "items": [
      { "skuId": <SKU>, "name": "<商品名>", "price": <价格，数值>, "pic": "<图>", "reason": "<推荐理由>", "score": <分数>, "source": "both" }
    ],
    "source": "both",
    "degraded": false,
    "provider": "mock",
    "gatewaySource": "<网关通道>",
    "searchSource": "<检索通道>",
    "requestId": "<请求ID>"
  }
}
```

> `AiChatRequest` 为 `{sessionId, memberId, question, topN=3}`（比设计多了 `memberId`）。`AiChatResponse` 保留设计要求的 `sessionId / answer / items / source / degraded`，另补 `provider / gatewaySource / searchSource / requestId` 四个可观测字段；`RecommendItemDTO` 保留 `skuId / reason / score`，另补 `name / price / pic / source` 供前端商品卡直接渲染。
>
> **T03 本机功能演示观测示例（数值随本地数据变化，不是压测指标）**：`sessionId=6`、`source=both`、`degraded=false`，返回 3 张手机卡（sku `28/26/27`）；追问「再便宜点」复用同一 sessionId 后重排为 `28/27/26`；`GET /ai/session/6/messages` 返回 4 条消息，两条 assistant 消息的 `skuIds` 分别为 `[28,26,27]`、`[28,27,26]`。
>
> 预算提示：「2000 元以内」是「预算内优先 + 预算外补齐」，本机 2000 元以下手机只有 1 款，所以 top3 会含预算外机型；品类已严格限定为手机，不会串到无关品类。**演示时建议用「再便宜点」展示会话重排**，比强调预算更直观。

**讲解词**

> 「AI 这一侧我做了统一网关收口：限流、8s 超时闸门、降级、调用日志都在网关里，业务 Service 不裸调 Provider。现在 `/ai/health` 全返回 MOCK，说明 `mock-mode=true`——不需要任何真实 API Key 就能把整条链路跑通。意图识别之后走两路召回并做 RRF 融合，输出必须过 schema 校验，校验失败就降级成关键词搜索，绝不把异常抛到交易链路。响应里除了 `source` 和 `degraded`，还有 `provider / gatewaySource / searchSource / requestId`，方便排查通道与后面算 recall。追问一句『再便宜点』，复用同一个 sessionId，商品顺序会重排——这就是会话上下文。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` 控制台 | `com.macro.mall: debug` 级别可见网关与召回链路日志 |
| Redis | `mall:ai:ratelimit:{memberId}` | 用户级限流固定窗口（60s / 10 次） |
| Redis | `mall:ai:session:{sessionId}` | 会话上下文短缓存（30min） |
| MQ | `mall.ai.log.exchange` / `ai.log` / `mall.ai.log.queue` | `ai_call_log` 异步落库，`module=chat` |
| DB | `ai_chat_session` / `ai_chat_message` | 生成会话与 user/assistant 消息，`sku_ids` 记录推荐 SKU |
| DB | `ai_search_feedback` | 前端点击/加购经 `POST /ai/feedback` 回写 |
| `ai_call_log` | `module=chat`、`success=1`、`fallback=0` | 每次调用必写 |
| 截图占位 | S07 | 待产出 |

---

### 分镜 5 ｜ 1:40 - 2:00 ｜ 推荐商品卡片 / 混合检索 RRF `已实现`

**操作路径**

- `GET http://localhost:8083/search/hybrid?keyword=拍照手机&topN=10&rrfK=60`；也支持 `POST /search/hybrid`，Body 为 `HybridSearchRequest{keyword, topN, rrfK}`。
- 关键词单路召回：`GET` 或 `POST http://localhost:8081/esProduct/recall?keyword=<关键词>&topN=20`，返回 `CommonResult<List<RecallItemDTO>>`（精简字段 `skuId / name / price / pic / sale / stock / subTitle`）。设计文档 §3.2 只写了 GET，POST 是按任务书补的。
- 反馈回写：`POST http://localhost:8083/ai/feedback`，Body `AiFeedbackRequest{memberId, keyword, requestId, skuId, action, score}`，`action` 严格限 `view/cart/buy`，合法请求返回 `data=true`；**参数非法 5 类**（缺 skuId / 缺 action / 空格 action / 非法 action / score 越界）返回 `10005/A0005`，**仅写入异常**才返回 `10006/A0006`、message `[A0006] 反馈写入失败，请稍后重试`（异常码双轨：字母 bizCode + 数字码；前端 `aiFeedbackAPI` 对 10005 不展示到 UI，属 best-effort 设计）。
- 前端：`AiChatFloat.vue` 把 `items` 渲染为 `ProductCard.vue` 可点击卡片；逻辑在 `src/composables/useAiChat.ts`，API 封装在 `src/apis/ai.ts`。

**预期返回**

> **结构差异（讲解时务必说清）**：`/search/hybrid` 返回 `CommonResult<HybridSearchResult>`，**不是** design-ab §3.2 写的 `List<HybridItem>`。`HybridSearchResult{keyword, requestId, items:List<HybridItem>, source, degraded, esCount, vectorCount, rrfK, message}`，用于前端做召回来源对比与 recall 评估；Service 层 `List<HybridItem> hybridSearch(keyword, topN, k)` 签名仍保留可用。

```json
// GET /search/hybrid，mock-mode=true，形如：
{
  "code": 200,
  "data": {
    "keyword": "拍照手机",
    "requestId": "<请求ID>",
    "items": [
      { "skuId": <SKU>, "name": "<商品名>", "price": <价格，数值>, "pic": "<图>", "score": <分数>, "source": "both", "reason": "<理由>" }
    ],
    "source": "both",
    "degraded": false,
    "esCount": 5,
    "vectorCount": 4,
    "rrfK": 60,
    "message": "<说明>"
  }
}
```

> `esCount=5` / `vectorCount=4` / `rrfK=60` / 5 条 items（4 个 `both` + 1 个 `es`）为 **T03 本机功能演示观测示例，随本地数据变化，不是压测指标**。`HybridItem` 保留设计字段 `skuId / score / source`，另补 `name / price / pic / reason`；结果级 `source` 取值 `both / es / vector / keyword_search / empty_result`。

**讲解词**

> 「这里有个必须解释的约束：ES 锁在 7.17.3，这个版本没有原生 knn，所以我不会把向量硬塞进 ES。关键词路复用 mall-search 的 `/esProduct/recall`，向量路走 Dify 知识库 API（或外接 Milvus / Qdrant），两路各取 top20，用 RRF 按排名融合，`k=60`。为什么用 RRF 而不是分数加权？因为 BM25 分和余弦相似度不是一个量纲，直接加权要归一化还要调参；RRF 只看排名，不需要分数可比，也不用训练。返回里我特意包了一层 `HybridSearchResult`，把 `esCount`、`vectorCount`、`rrfK` 和每条结果的 `source` 都带出来，前端能直接展示召回来源，后面也算得出 recall@10。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` / `mall-search` 控制台 | 两路召回与 RRF 融合日志 |
| Redis | `mall:ai:session:{sessionId}` | 会话上下文（追问时复用） |
| MQ | `mall.es.sync.exchange` | ES 同步消费者已 `已实现`（T05），本分镜不触发；见第 7 节进阶演示 |
| DB | `ai_search_feedback` | `POST /ai/feedback` 写入 `view/cart/buy` 记录 |
| DB | `pms_product` | 关键词通道的 DB 兜底候选池 |
| `ai_call_log` | `module=search`、`success=1`、`fallback=0` | 每次检索必写 |
| 截图占位 | S08 | 待产出 |

---

### 分镜 6 ｜ 2:00 - 2:35 ｜ 演示 AI 降级（mock-mode 下即可）`已实现`

> **现场提示**：主路径**不需要改任何配置、不需要重启、不需要真实凭证、不发 HTTP**，`mock-mode=true` 下直接可跑。若要额外演示「真实 Provider 异常」这第二种方式，才需要切 `--ai.provider.mock-mode=false` 并重启 `mall-ai`（约十几秒，3 分钟直播建议提前预录，占位 S09 / S10）。

**操作路径**

1. **主演示 A（召回侧一级降级，mock-mode 下即可）**：`POST http://localhost:8083/ai/chat`，Body 用无关关键词，例如 `{"question": "zzzqqq无关词", "topN": 3}`；乱码 / `<script>` 同理。
2. **主演示 B（Provider 侧降级探针，mock-mode 下即可）**：`POST http://localhost:8083/ai/chat`，Body `{"question": "手机 __provider_down__"}` → 触发 `AiGateway.chatFallback`，无需改配置、不发 HTTP。
3. **对照（正常链路）**：`POST /ai/chat` 用「拍照手机」，返回 `degraded=false` + `source=both`（或单路 `es` / `vector`）+ 真实 SKU（26/27/28/29/37，真实 name/price）。
4. **第二种方式（真实异常，可选、非唯一方式）**：切 `--ai.provider.mock-mode=false` + **保持 `api-key` / `app-id` 为空占位**（不填任何真实凭证），触发真实 Provider 异常降级；这一步现场可省略，需重启 `mall-ai`：`java -jar <JAR_NAME>.jar --ai.provider.mock-mode=false`（Spring Boot 命令行参数优先级高于配置文件）。
5. **对照演示（T02 文案兜底）**：`POST http://localhost:8080/admin/ai/copy`（携带后台 JWT），Body：
   ```json
   { "skuId": <真实SKU>, "type": "title", "extra": "" }
   ```
6. 查库：`SELECT module, provider, api_path, cost_ms, success, fallback, error_msg FROM ai_call_log ORDER BY id DESC LIMIT 5;`

**预期返回**

主演示 A `POST /ai/chat`（**HTTP 仍然是 200，业务不抛 500**，这是本分镜要证明的核心）：

```json
{
  "code": 200,
  "data": {
    "sessionId": <会话ID>,
    "answer": "<降级话术>",
    "items": [ { "skuId": 1005, "reason": "关键词召回降级，返回兜底推荐（非真实命中）", "score": <分数>, "source": "keyword_search", "name": "[MOCK] ..." } ],
    "source": "keyword_search",
    "degraded": true,
    "provider": "local",
    "gatewaySource": "keyword_search",
    "searchSource": "<检索通道>",
    "requestId": "<请求ID>"
  }
}
```

> 一级降级真实口径：`degraded=true` + `source=keyword_search`，`esCount=0` / `vectorCount=0`，items 的 `source=keyword_search`、`reason="关键词召回降级，返回兜底推荐（非真实命中）"`，商品为 `[MOCK] ...`（skuId 1005/1008/1006）。**兜底绝不标 `both`**；正常链路才是 `source=both`（或单路 `es` / `vector`）+ `degraded=false` + 真实 SKU（26/27/28/29/37，真实 name/price）。通道细节保留在 `gatewaySource` / `searchSource`。
> 主演示 B（`__provider_down__` 探针）同样 `degraded=true`，触发 `AiGateway.chatFallback`；`ai_call_log` 落 `module=chat, success=0, fallback=1, error_msg="AI返回内容为空"`。
> `source=fallback` 全仓已 0 处；结果级 `source` 取值为 `both / es / vector / keyword_search / empty_result`（`AiSearchController` Javadoc 同口径）。
> **边界（面试别说反）**：二级降级 `empty_result` + `degraded=true` **仅在 `mock-mode=false` 且 ES/DB 全空时可达，`mock-mode` 下运行时不可达**（QA 用 8 keyword × 10 topN = 80 组探测，0 次命中；根因 `DemoProductCatalog.java:32` 的 size 恒 ≥1、`KeywordRecallClient.fallbackHits()` 恒返回演示池）。已拍板**不修代码、只注明**（建议级、非阻断；生产路径由 `HybridSearchDegradationTest` 以 mockMode=false + 不可达 baseUrl 覆盖通过）。

对照演示 `POST /ai/copy`（T02 文案）：

```json
{
  "code": 200,
  "data": { "text": "", "provider": "local", "degraded": true, "source": "empty_result", "editable": true }
}
```

> **T02 的 `AiGateway.generateCopy` 降级仍是空结果占位（`empty_result`），未接关键词召回**。这是两条链路的差别，讲清它比含糊说「都降级」更专业；不要声称文案接口也降级为关键词搜索。

**`ai_call_log` 预期**：主演示 A 与探针 B 各新增一条 `module=chat` 的 `success=0`、`fallback=1` 记录；探针 B 的 `error_msg="AI返回内容为空"`。第二种方式（真实异常）下另有 `provider=dify`、`error_msg` 为异常类名与消息（截断 500 字符）、`cost_ms` 非负的记录；T02 文案对照为 `module=copy`。

**讲解词**

> 「注意，我现在**没有关 mock、也没有填任何凭证**。用一个无关关键词提问，接口 **HTTP 还是 200**、没有 500，但返回 `degraded=true`、`source=keyword_search`、`gatewaySource=keyword_search`、`provider=local`——召回侧按设计降级成兜底推荐，商品卡还在但明确标注『非真实命中』，绝不冒充 `source=both`。再用 `手机 __provider_down__` 这个探针，不改配置就能触发网关 `AiGateway.chatFallback`，`ai_call_log` 会记下 `success=0, fallback=1` 与『AI返回内容为空』。这里有个**必须讲清的边界**：`empty_result` 这二级兜底在 mock 模式下运行时是走不到的，QA 用 8 keyword × 10 topN = 80 组探测 0 次命中，根因是演示候选池恒不为空；只有关掉 mock 且 ES/DB 全空时才可达，生产路径有 `HybridSearchDegradationTest` 覆盖。所以面试讲降级链时，别声称 mock 下能看到 `empty_result`。所有 Provider 异常都在网关里被吃掉并转成降级响应，绝不穿透到交易链路。超时闸门 8 秒、连接超时 2 秒；日志走 MQ 异步投，MQ 挂了同步兜底，日志写失败也只记一行日志，绝不影响业务响应。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` 控制台 | 召回侧降级与关键词召回日志；`__provider_down__` 探针的 `AI返回内容为空`；第二种方式下才有 `Dify workflow 调用失败 apiPath=/workflows/run` |
| Redis | `mall:ai:ratelimit:{memberId}` | 限流计数照常工作（`degraded` 响应也算一次调用）；带固定 `X-Member-Id` 在 60s 内连打 11 次，第 11 次返回 `code=10003` |
| MQ | `mall.ai.log.exchange` / `ai.log` / `mall.ai.log.queue` | 降级日志经 `AiCallLogConsumer` 异步落库；MQ 不可用时同步落库 |
| DB | `ai_call_log` | 新增 `module=chat` 的 `success=0, fallback=1` 记录；探针 B 的 `error_msg="AI返回内容为空"`；文案对照为 `module=copy` |
| DB | `ai_chat_session` / `ai_chat_message` | 降级会话与消息仍落库 |
| DB | 下单相关表 | **不受影响**，可顺带再调一次 `/portal/seckill/result` 证明交易链路正常 |
| 截图占位 | S09、S10 | 待产出 |

---

### 分镜 7 ｜ 2:35 - 3:00 ｜ 后台 AI 文案生成 + 收尾 `已实现`

**操作路径**

1. **仅当分镜 6 用了第二种方式（`mock-mode=false`）时**，把 `mock-mode` 改回 `true` 并重启 `mall-ai` 复位；主路径（mock-mode 下两种降级）无需改配置、无需重启。
2. `GET http://localhost:8083/ai/health` 确认状态为 `MOCK`。
3. `POST http://localhost:8080/admin/ai/copy`（携带后台 JWT），Body：
   ```json
   { "skuId": <真实SKU，数值>, "type": "title", "extra": "" }
   ```
4. （可选）展示「结果可编辑、不自动覆盖人工内容」的设计：后台商品编辑页的 `AiCopyButton.vue`（T05 已实现）绑定的 skuId 即当前编辑商品；也可走 `POST /admin/ai/copy` 由 admin 转发解包后演示，详见第 7 节进阶演示。

**预期返回**

```json
// mock-mode=true 时，形如：
{
  "code": 200,
  "data": {
    "text": "[MOCK] Dify copy generated",
    "provider": "mock",
    "degraded": false,
    "source": "provider",
    "editable": true
  }
}
```

> `[MOCK]` 前缀来自 `DifyClient` 的 mock 常量，**不发真实 HTTP 请求**，但完整经过网关的限流 → 8s 超时闸门 → 降级判定 → 日志链路。

**讲解词（收尾）**

> 「文案结果可以编辑，不会覆盖运营已写好的内容。秒杀接口收到消息确认后才返回排队成功。我们优化了验签和日志处理，本机预热后用 1000 个预连接客户端做了五轮突发测试，首批 HTTP P99 都在 1 秒以内。调优中有一轮出现确认超时，我们逐个会员核对，确认这些订单最终都已落库。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` 控制台 | 正常链路无 ERROR |
| Redis | `mall:ai:ratelimit:{memberId}` | 限流计数 +1 |
| MQ | `mall.ai.log.exchange` | 成功日志异步落库 |
| DB | `ai_call_log` | 新增 `module=copy, provider=mock, success=1, fallback=0` 记录 |
| 截图占位 | S11、S12 | 待产出 |

---

## 4. 可观测点速查表（打印出来放在手边）

| 类别 | 名称 | 分镜 | 看什么 |
|---|---|---|---|
| Redis | `mall:seckill:stock:{activityId}` | 1、2 | 预热值 → 每次下单减 1，被 Lua 归一化成纯数字 |
| Redis | `mall:seckill:user:{activityId}:{memberId}` | 2 | 用户去重 set 是否新增 member |
| Redis | `mall:seckill:idem:{token}` | 2 | 10s TTL 幂等 token；业务异常时被删除 |
| Redis | `mall:seckill:result:{orderNo}` | 3 | 排队结果缓存，30min |
| Redis | `mall:ai:ratelimit:{memberId}` | 4、6、7 | 用户级限流固定窗口（60s / 10 次） |
| Redis | `mall:ai:session:{sessionId}` | 4、5 | 会话上下文短缓存（30min），追问复用 |
| MQ 队列 | `mall.seckill.order.queue`（`mall.seckill.exchange` / `seckill.order`） | 2、3 | 削峰消息入队与消费 |
| MQ 队列 | `mall.ai.log.queue`（`mall.ai.log.exchange` / `ai.log`） | 6、7 | 调用日志异步落库 |
| MQ 队列 | `mall.order.close.queue` | 进阶 | T05 `已实现`，延迟关单（队列级 TTL + DLX），见第 7 节 |
| DB 表 | `seckill_activity` | 1 | `status=1` 上架 |
| DB 表 | `seckill_order` | 3 | `status=1`、`order_no` 唯一、`uk_activity_member` |
| DB 表 | `ai_call_log` | 4、5、6、7 | `module=chat/search/copy`；`success / fallback / provider / cost_ms / error_msg` |
| DB 表 | `ai_chat_session` / `ai_chat_message` | 4、6 | 会话与 user/assistant 消息，`sku_ids` 记录推荐 SKU |
| DB 表 | `ai_search_feedback` | 5 | `POST /ai/feedback` 写入 `view/cart/buy` |
| DB 表 | `pms_product` | 4、5、6 | 关键词通道的 DB 兜底候选池 |
| 日志关键字 | `延迟关单消息已确认 orderNo=` | 3 | 延迟消息已确认，落库状态另查订单 |
| 日志关键字 | `重复秒杀消息已忽略` | 3 | `INSERT IGNORE` 幂等生效 |
| 日志关键字 | `AI文案生成失败，触发降级` | 6 | 降级触发 |
| 日志关键字 | `限流组件不可用，本次请求放行` | 旁白 | 限流 fail-open |
| 日志关键字 | `幂等校验不可用，拒绝请求` | 旁白 | 幂等 fail-close |
| 管理台 | `http://localhost:15672`（guest/guest） | 2、6 | 队列深度、消息速率 |
| 管理台 | `http://localhost:8080/swagger-ui.html`、`http://localhost:8083/swagger-ui.html` | 全程 | 接口直调 |

---

## 5. 演示后复位

1. 仅当分镜 6 用了第二种方式时，把 `ai.provider.mock-mode` 改回 `true`（或去掉启动参数覆盖）并重启 `mall-ai`；主路径无需复位。`mock-mode` 下的限流计数会随 60s 窗口自然过期。
2. 若需要重复演示：`redis-cli DEL mall:seckill:stock:<activityId> mall:seckill:user:<activityId>:<memberId>`，重新走一次上架预热；或直接新建活动。
3. 清空演示产生的 `seckill_order` / `ai_call_log` 数据（按需），避免下次讲解时数字混乱。
4. 把录屏 / 截图按 [`portfolio.md`](./portfolio.md) §7 的编号命名并放入 `docs/assets/`，更新占位状态。

---

## 6. 与截图占位清单的对应

| 占位编号 | 内容 | 分镜 |
|---|---|---|
| S01 / S02 | 创建活动返回、Redis 预热值 | 1 |
| S03 / S04 | 下单返回「排队中」、MQ 队列 | 2 |
| S05 / S06 | 结果轮询、`seckill_order` 落库 | 3 |
| S07 / S08 | AI 导购商品卡、混合检索 `source` / `esCount` / `vectorCount` | 4 / 5 |
| S09 / S10 | 降级响应、`ai_call_log` 降级记录 | 6 |
| S11 | `/ai/copy` mock 文案 | 7 |
| S12 | 3 分钟完整录屏 | 全程 |

---

## 7. T05 进阶演示（不计入 3 分钟，可单独录屏）

> T05 五项已通过独立 QA 验收，本节为可选进阶演示。请先确认 mall-search 和 portal 在线，避免消息积压。演示数据与 [T07 实测数据](phase-7.md) 分开讲解。

### 进阶 A ｜ 延迟关单（TTL + DLX）

1. 临时把关单延迟从 900000ms（15min）改为 `mall.order.close.delay-ms=10000`（启动参数或配置覆盖），重启对应服务；演示后改回。
2. 走分镜 1~3 创建一个秒杀活动并下单，令订单处于 `status=1`（待支付），记下 `<orderNo>` / `<activityId>`。
3. 观察：约 10s 后 `SELECT status FROM seckill_order WHERE order_no=<orderNo>` 从 `1` 变为 `3`（已关闭）；`mall:seckill:stock:{activityId}` 库存**恰好回补 1 次**（靠 `closeIfUnpaid` 的 CAS，status 1→3 只成功一次）。
4. 讲解词要点：队列级 `x-message-ttl=900000` + 死信回同一 exchange；不装 `x-delayed-message` 插件、不扫表；关单后**不清除** `mall:seckill:user:{activityId}:{memberId}` 去重标记，保持一人一单。
5. 可观测点：MQ 管理台 `mall.order.delay.exchange` → `mall.order.close.queue` 的消息入队与死信流转；日志中关单与库存回补记录。

### 进阶 B ｜ 定时对账（人为造差异）

1. 确保有一笔有效订单（`status IN (1,2)`），记下活动库存 `<configuredStock>`。
2. 人为改 Redis 库存造差异：
   - **超卖场景**：`SET mall:seckill:stock:<activityId> 0`（redisStock < 有效订单数）→ 判 `OVERSOLD`；
   - **少卖场景**：`SET mall:seckill:stock:<activityId> 99`（redisStock > 有效订单数）→ 判 `UNDERSOLD`。
3. 等 `@Scheduled` 对账触发，查 Redis `GET mall:seckill:reconcile:last`（portal 写、admin 读，跨进程唯一通道，不新增表），可见 diff 正/负与判定结果。
4. 讲解词要点：口径为 `configuredStock - validOrderCount(status IN (1,2))`；**排除 status=3/4**（已关闭 / 失败订单未真正占用库存，纳入会误报）；QA 实测 redisStock=99/0 双路径均正确；`abnormalCount>0` 才写 1 条 `ai_call_log(module=reconcile)`，避免正常对账刷日志。
5. 可观测点：Redis `mall:seckill:reconcile:last`；`ai_call_log` 的 `module=reconcile` 记录；后台对账看板 `reconcile.vue`（路由 hidden，从活动管理页按钮进入）。

### 进阶 C ｜ ES 异步同步与重试（`found` 变化）

1. 前置：`mall-search`(8081) 必须在线，否则 `EsSyncConsumer` 不消费、消息只堆积。
2. 触发同步：`POST /admin/es/sync/product/{id}?action=upsert`，验证 ES `GET /product/{id}` 返回 `found:true`；再 `?action=delete`，验证返回 `found:false`（QA 实测通过）。
3. 讲解词要点：UPSERT→`create`、DELETE→`delete`；失败进 `mall.es.retry.queue`（TTL 30000）、超 3 次丢弃；同步在消费端异步完成，不阻塞下单主链路。
4. 可观测点：MQ 管理台 `mall.es.sync.exchange` / `mall.es.sync.queue` / `mall.es.retry.queue` 的消息流转；`mall-search` 控制台消费日志。

### 进阶 D ｜ 后台 AI 文案按钮（`AiCopyButton`）

1. 切到独立仓库 `mall-admin-web`，在商品编辑页点「生成文案」按钮，确认 skuId 绑定的是当前编辑商品（不是硬编码 `1`）。
2. 成功路径：外层 `data.text="[MOCK] Dify copy generated"`、`degraded=false`、`source=provider`；文案可编辑、**不自动保存、不覆盖人工内容**。
3. 降级路径（空凭证 / `__provider_down__`）：单层 `degraded=true`、text 为不可用文案提示。
4. admin 校验后台身份后，使用服务间密钥转发到 mall-ai。前端只拿到解包后的文案或降级结果。
