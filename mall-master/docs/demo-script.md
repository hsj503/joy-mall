# JoyMall 三分钟演示与接口核验

[观看三分钟演示](../../docs/demo/joymall.mp4) · [本地启动](../../scripts/README.md) · [系统架构](../../docs/diagrams/architecture.svg) · [技术文档](portfolio.md)

## 页面演示

用一个已登录的演示会员，在 [H5 商城](http://127.0.0.1:5173/) 分别体验导购加购和秒杀。普通购物车与秒杀订单独立，两个流程可以使用不同的商品。

复现视频时，使用[新版目录](../../docs/catalog.md)中的 `iPhone 17e`。会员可从[注册页](http://127.0.0.1:5173/#/pages/public/register?mode=register)创建，开发验证码在页面显示。用后台账号为 SKU `3001` 创建活动，演示库存设为 3，活动价设为 3999 元。视频的四个章节从 00:00、00:55、01:50 和 02:20 开始。[本轮验证记录](phase-9.md)包含库存核对方法。

| 流程 | 页面操作 | 核验方式 |
| --- | --- | --- |
| [导购推荐](../../docs/diagrams/guide.svg) | 打开[智能导购](http://127.0.0.1:5173/#/pages/ai/assistant)，询问「推荐一款拍照手机」，再追问「再便宜点」 | 观察推荐卡和排序。开发环境使用模拟回答，商品随本机数据变化 |
| 选规格并加购 | 从推荐卡打开有库存的商品详情，选择规格和数量，确认加入购物车 | 打开[购物车](http://127.0.0.1:5173/#/pages/cart/cart)，核对商品、规格和数量。卡片点击反馈只记录操作意图 |
| [独立秒杀](../../docs/diagrams/seckill.svg) | 进入[秒杀专区](http://127.0.0.1:5173/#/pages/seckill/index)，选择已预热的进行中活动并抢购 | 订单异步落库后显示待支付。排队状态可能一闪而过，可用订单号确认 |
| 未付关单 | 保持未支付，等待延迟消息到期。停止自动更新时点「刷新订单」 | 观察订单变为已关闭。无其他请求时库存回补一件，同一会员不能重复抢购 |

## 1. 演示准备

1. 依照[本地启动指南](../../scripts/README.md)准备 JDK 17、PowerShell 7.4+、依赖服务、专用数据库和索引。使用新环境时按指南初始化数据。已有环境保留原表、订单和队列。
2. 检查 RabbitMQ 的 `mall.order.delay.queue`。下列命令仅适用于空的独立虚拟主机或现有队列的 `x-message-ttl=10000`。其他环境将 `-DelayMs` 改成队列的实际毫秒值。默认值为 900000，关单需要等待约 15 分钟。
3. 设置本机数据库连接与各服务独立 JWT 密钥。演示后台文案时，admin 和 mall-ai 还需相同的非空 `MALL_AI_COPY_KEY`。录屏避开登录、令牌和配置值。

在仓库根目录执行首次构建和启动。已完成构建与依赖安装时，可省略 `-Build -Install`。

```powershell
pwsh -NoProfile -File ./scripts/dev.ps1 -Action check -Build -Install -DelayMs 10000
pwsh -NoProfile -File ./scripts/dev.ps1 -Action start -Build -Install -DelayMs 10000
```

| 检查项 | 验证方式 |
| --- | --- |
| 后端 | admin 8080、search 8081、AI 8083、portal 8085 均已启动。访问 [AI 健康检查](http://127.0.0.1:8083/ai/health) 确认模拟模式 |
| 前端 | [H5 商城](../../mall-app-web/) 运行在 5173，开发代理 `/_mall-ai` 转发至本机 8083。[运营后台](../../mall-admin-web/) 运行在 5174 |
| 活动 | 用[运营后台](http://127.0.0.1:5174/)创建并上架本次专用活动。选择已有 SKU，检查活动覆盖当前时刻并已预热库存 |
| 账号 | 后台与商城各自登录。用接口核验时，管理操作带后台 JWT，秒杀下单和结果查询带同一会员 JWT |

## 2. 可选的三分钟接口演示

以下七个分镜可单独用 Swagger UI 或 HTTP 客户端演示，顺序与页面视频独立。将 JSON 和 URL 中的 `<...>` 替换为本机实际值。T03 的商品编号、会话 ID 与命中数量仅用于说明响应结构。实测条件和结论见 [T07](phase-7.md)、[T07.1](phase-7.1.md)、[T08](phase-8.md) 与[性能报告](performance-report.md)。

| 时间 | 分镜 | 主题 | 状态 |
|---|---|---|---|
| 0:00 - 0:20 | 1 | 后台创建并上架秒杀活动（预热库存） | `已实现` |
| 0:20 - 0:50 | 2 | C 端秒杀下单，发布确认后返回「排队中」 | `已实现` |
| 0:50 - 1:10 | 3 | 按活动和会员查询订单，核对待支付或已关闭状态 | `已实现` |
| 1:10 - 1:40 | 4 | AI 导购问答（含会话上下文追问） | `已实现` |
| 1:40 - 2:00 | 5 | 推荐商品卡片 / 混合检索 RRF | `已实现` |
| 2:00 - 2:35 | 6 | mock-mode 下演示两种降级（无关关键词 / `__provider_down__` 探针） | `已实现`，主路径无需改配置或预录 |
| 2:35 - 3:00 | 7 | 后台 AI 文案生成 + 收尾 | `已实现` |

---

## 3. 分镜详情

### 分镜 1 ｜ 0:00 - 0:20 ｜ 后台创建并上架秒杀活动 `已实现`

**操作路径**

- 在[运营后台](http://127.0.0.1:5174/)打开[秒杀活动管理页](../../mall-admin-web/src/views/seckill/activity/index.vue)，新建并上架活动。
- 也可通过管理接口创建并上架。
  1. 向 `POST http://localhost:8080/admin/seckill/activity` 提交以下请求体。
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
- 在 Redis 中检查 `mall:seckill:stock:<activityId>` 对应值等于 `<stock>`。Jackson 序列化后可能带引号。

**讲解词**

> 「上架时，后台把活动库存预热到 Redis。Lua 读取时兼容带引号的数值，写回时统一保存为纯数字。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-admin` 控制台 | 上架请求处理日志 |
| Redis | `mall:seckill:stock:{activityId}` | 核对预热值和活动配置库存 |
| MQ | 此时无消息 | 上架不投递 MQ |
| DB | `seckill_activity` | 新增一行，`status = 1`（活动进行中） |
| `ai_call_log` | 此时无记录 | — |

---

### 分镜 2 ｜ 0:20 - 0:50 ｜ C 端秒杀下单，发布确认后返回「排队中」 `已实现`

**操作路径**

- 进入[秒杀专区](http://127.0.0.1:5173/#/pages/seckill/index)，选择活动并抢购。
- 接口（推荐）：`POST http://localhost:8085/portal/seckill/order?activityId=<activityId>`，Header 带会员 JWT。
- 同时打开 RabbitMQ 管理台 `http://localhost:15672` 观察队列。

**预期返回**

```json
// CommonResult.success(0L, "排队中")，形如：
{ "code": 200, "message": "排队中", "data": 0 }
```

> `data = 0` 表示消息已获发布确认。订单号由 portal 在发布前生成，数据库记录由消费者异步写入。
> 重复点一次（10s 内）会被 `@Idempotent` 拦截，返回 `S0002 请勿重复下单`；库存耗尽返回 `S0001 秒杀商品已抢完`；未预热返回 `-2` 映射的「秒杀活动尚未预热库存」。

**讲解词**

> 「Lua 在 Redis 中检查库存、原子预扣并记录会员。库存值用 `SET` 和 `tostring` 归一化。消息获发布确认后，接口才返回排队中。明确未送达时撤销预扣，发布状态未知时保留预扣并查询结果，避免重复释放库存。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-portal` 控制台 | 异常时区分 `下单消息未送达` 和 `下单投递状态未知，保留预扣待对账` |
| Redis | `mall:seckill:stock:{activityId}` | 值减 1，且被 Lua 用 `SET` 写成**纯数字** |
| Redis | `mall:seckill:user:{activityId}:{memberId}` | `SADD` 写入当前 memberId（用户去重 set） |
| Redis | `mall:seckill:idem:{token}` | 幂等 token，`SETNX EX` 10s；业务异常时会被删除 |
| MQ | `mall.seckill.exchange` → `seckill.order` → `mall.seckill.order.queue` | 消息入队，body 为 `SeckillOrderMessage` 的 JSON 字符串 |
| DB | `seckill_order` | 消费者异步写入，首次查询可能已经落库 |
| `ai_call_log` | 此时无记录 | — |

---

### 分镜 3 ｜ 0:50 - 1:10 ｜ 查排队结果 `已实现`

**操作路径**

- 页面：秒杀专区的排队态自动轮询。
- 接口：`GET http://localhost:8085/portal/seckill/result?activityId=<activityId>`，带会员 JWT。
- 同时查库核对本人的记录。`SELECT id, activity_id, member_id, order_no, status FROM seckill_order WHERE activity_id = <activityId> AND member_id = <memberId>;`

**预期返回**

```json
// Consumer 落库成功后，形如：
{ "code": 200, "data": { "status": 1, "orderNo": "SK..." } }
```

`status` 取值为 `0 排队中 / 1 待支付 / 2 已支付 / 3 已关闭 / 4 失败`。查询按活动和当前会员查订单表，尚未查到记录时返回 `status=0`。如果演示队列使用 10 秒 TTL，首次查询可能已经显示 `status=3`。

**讲解词**

> 「提交请求后，前端轮询结果。`SeckillOrderConsumer` 用 `INSERT IGNORE` 落库，`uk_activity_member(activity_id, member_id)` 唯一索引限制同一会员在一个活动内只生成一笔订单。只有新订单写入成功后，消费者才发送延迟关单消息。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-portal` 控制台 | `延迟关单消息已确认 orderNo=...`；重投时 `重复秒杀消息已忽略 activityId=... memberId=...` |
| MQ | `mall.seckill.order.queue` | 消息已被 ack，队列回落 |
| DB | `seckill_order` | `order_no` 唯一。待支付时 `status=1`，未付关单后 `status=3` |
| `ai_call_log` | 此时无记录 | — |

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
- [导购页面](../../mall-app-web/src/pages/ai/assistant.vue)可从 [H5 智能导购](http://127.0.0.1:5173/#/pages/ai/assistant)打开，相关组件包括 `AiChatFloat.vue` 和 `ProductCard.vue`。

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
> 推荐会优先展示预算内的商品，数量不足时可能补充预算外的机型。可以复用 `sessionId` 追问「再便宜点」，对比前后商品顺序。

**讲解词**

> 「这里运行的是模拟模式。网关负责限流、8 秒超时和故障降级。`gatewaySource` 说明回答来源，`searchSource` 说明商品召回来源，`requestId` 用于关联本次请求与反馈。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` 控制台 | `com.macro.mall: debug` 级别可见网关与召回链路日志 |
| Redis | `mall:ai:ratelimit:{memberId}` | 用户级限流固定窗口（60s / 10 次） |
| MQ | `mall.ai.log.exchange` / `ai.log` / `mall.ai.log.queue` | `ai_call_log` 异步落库，`module=chat` |
| DB | `ai_chat_session` / `ai_chat_message` | 生成会话与 user/assistant 消息，`sku_ids` 记录推荐 SKU |
| DB | `ai_search_feedback` | 点击商品卡或表达加购意向时通过 `POST /ai/feedback` 回写，实际加购结果在购物车核对 |
| `ai_call_log` | `module=chat`、`success=1`、`fallback=0` | 每次调用必写 |

---

### 分镜 5 ｜ 1:40 - 2:00 ｜ 推荐商品卡片 / 混合检索 RRF `已实现`

**操作路径**

- `GET http://localhost:8083/search/hybrid?keyword=拍照手机&topN=10&rrfK=60`；也支持 `POST /search/hybrid`，Body 为 `HybridSearchRequest{keyword, topN, rrfK}`。
- 关键词单路召回：`GET` 或 `POST http://localhost:8081/esProduct/recall?keyword=<关键词>&topN=20`，返回 `CommonResult<List<RecallItemDTO>>`（精简字段 `skuId / name / price / pic / sale / stock / subTitle`）。设计文档 §3.2 只写了 GET，POST 是按任务书补的。
- 反馈回写：`POST http://localhost:8083/ai/feedback`，Body `AiFeedbackRequest{memberId, keyword, requestId, skuId, action, score}`，`action` 严格限 `view/cart/buy`，合法请求返回 `data=true`；**参数非法 5 类**（缺 skuId / 缺 action / 空格 action / 非法 action / score 越界）返回 `10005/A0005`，**仅写入异常**才返回 `10006/A0006`、message `[A0006] 反馈写入失败，请稍后重试`（异常码双轨：字母 bizCode + 数字码；前端 `aiFeedbackAPI` 对 10005 不展示到 UI，属 best-effort 设计）。
- [推荐卡](../../mall-app-web/src/components/ProductCard.vue)可打开商品详情。点击加购入口后，在[详情页](../../mall-app-web/src/pages/product/product.vue)选择规格并提交，再去[购物车](../../mall-app-web/src/pages/cart/cart.vue)核验。

**预期返回**

> `/search/hybrid` 的实际响应为 `CommonResult<HybridSearchResult>`。其中 `items` 是商品列表，`esCount`、`vectorCount` 和 `rrfK` 用于说明两路候选数量与融合参数。对照 [T14 逐题排名](perf/t14/cases.md)可以核对相关商品是否进入前十。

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

> 「RRF 使用候选商品的排名融合两路结果。模拟模式用本地商品和模拟向量重排，`source=both` 只说明有两路命中。T08 单独验证了 Elasticsearch 7.17.3 的关键词检索，向量仍取本机固定样本。[T14](phase-14.md) 另用本机 BGE-M3 和 Qdrant 验证了召回率，也保留了无匹配时误推荐的样例。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` / `mall-search` 控制台 | 两路召回与 RRF 融合日志 |
| MQ | `mall.es.sync.exchange` | ES 同步消费者已 `已实现`（T05），本分镜不触发；见第 7 节进阶演示 |
| DB | `ai_search_feedback` | `POST /ai/feedback` 写入 `view/cart/buy` 记录 |
| DB | `pms_product` | 关键词通道的 DB 兜底候选池 |
| `ai_call_log` | `module=search`、`success=1`、`fallback=0` | 每次检索必写 |

---

### 分镜 6 ｜ 2:00 - 2:35 ｜ 演示 AI 降级（mock-mode 下即可）`已实现`

> 保持 `mock-mode=true`，用无关词测试召回降级，用 `__provider_down__` 测试回答生成失败。两条路径均可直接演示，无需外部 AI 凭证。

**操作路径**

1. **主演示 A（召回侧一级降级，mock-mode 下即可）**：`POST http://localhost:8083/ai/chat`，Body 用无关关键词，例如 `{"question": "zzzqqq无关词", "topN": 3}`；乱码 / `<script>` 同理。
2. **主演示 B（Provider 侧降级探针，mock-mode 下即可）**：`POST http://localhost:8083/ai/chat`，Body `{"question": "手机 __provider_down__"}` → 触发 `AiGateway.chatFallback`，无需改配置、不发 HTTP。
3. 用「拍照手机」作正常对照，有命中时检查 `degraded=false` 与 `source=both/es/vector`，商品以本机可用数据为准。
4. 如需查看上游 HTTP 异常处理，可参考 [T08 故障验证](phase-8.md)。空回答、503 和超时由独立的本机 HTTP 服务模拟。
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
> 结果级 `source` 的取值为 `both / es / vector / keyword_search / empty_result`。
> **降级边界**　模拟模式有兜底商品。只有关闭模拟且检索与兜底均无结果时，才可能出现 `empty_result`。详见 [架构说明](architecture.md) §7.1。

对照后台 `POST /admin/ai/copy` 转发至网关后的文案降级响应。

```json
{
  "code": 200,
  "data": { "text": "", "provider": "local", "degraded": true, "source": "empty_result", "editable": true }
}
```

> `AiGateway.generateCopy` 按 `empty_result` 返回空文本。后台转发出现网络或鉴权异常时，admin 会另行返回不可用提示。

通过 `ai_call_log` 中的 `module` 区分 `chat` 与 `copy`，按 `fallback`、`error_msg` 和 `cost_ms` 确认降级原因与耗时。

**讲解词**

> 「这里使用模拟服务。无关词会触发兜底推荐，`__provider_down__` 用于演示回答生成失败。可以从 `degraded`、`gatewaySource` 与 `searchSource` 判断发生了哪种降级。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` 控制台 | 召回侧降级与关键词召回日志，探针产生 `AI返回内容为空` |
| Redis | `mall:ai:ratelimit:{memberId}` | 限流计数照常工作（`degraded` 响应也算一次调用）；带固定 `X-Member-Id` 在 60s 内连打 11 次，第 11 次返回 `code=10003` |
| MQ | `mall.ai.log.exchange` / `ai.log` / `mall.ai.log.queue` | 降级日志经 `AiCallLogConsumer` 异步落库；MQ 不可用时同步落库 |
| DB | `ai_call_log` | 新增 `module=chat` 的 `success=0, fallback=1` 记录；探针 B 的 `error_msg="AI返回内容为空"`；文案对照为 `module=copy` |
| DB | `ai_chat_session` / `ai_chat_message` | 降级会话与消息仍落库 |
| 交易链路 | `/portal/seckill/result` | 可另查前面的活动和订单。并行负载对下单性能的影响仍待测试 |

---

### 分镜 7 ｜ 2:35 - 3:00 ｜ 后台 AI 文案生成 + 收尾 `已实现`

**操作路径**

1. `GET http://localhost:8083/ai/health` 确认状态为 `MOCK`。
2. 调用 `POST http://localhost:8080/admin/ai/copy`，携带后台 JWT，提交以下请求体。
   ```json
   { "skuId": <真实SKU，数值>, "type": "title", "extra": "" }
   ```
3. 在后台商品编辑页查看[文案组件](../../mall-admin-web/src/components/AiCopyButton/index.vue)绑定的当前商品，确认生成结果可以编辑并由运营人员决定是否保存。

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

> 「生成的文案可以编辑，保存前由运营人员确认。秒杀接口收到发布确认后才返回排队成功。T07.1 最终组用 1000 个预连接客户端做了五轮本机突发测试，预热后的首批 HTTP P99 都在 1 秒以内。中间组另有一轮发生确认超时，逐会员核对后确认相应订单都已落库。」

**可观测点**

| 类别 | 观察位置 | 预期 |
|---|---|---|
| 日志 | `mall-ai` 控制台 | 正常链路无 ERROR |
| Redis | `mall:ai:ratelimit:{memberId}` | 限流计数 +1 |
| MQ | `mall.ai.log.exchange` | 成功日志异步落库 |
| DB | `ai_call_log` | 新增 `module=copy, provider=mock, success=1, fallback=0` 记录 |

---

## 4. 可观测点速查

| 类别 | 名称 | 分镜 | 看什么 |
|---|---|---|---|
| Redis | `mall:seckill:stock:{activityId}` | 1、2 | 预热值 → 每次下单减 1，被 Lua 归一化成纯数字 |
| Redis | `mall:seckill:user:{activityId}:{memberId}` | 2 | 用户去重 set 是否新增 member |
| Redis | `mall:seckill:idem:{token}` | 2 | 10s TTL 幂等 token；业务异常时被删除 |
| Redis | `mall:ai:ratelimit:{memberId}` | 4、6、7 | 用户级限流固定窗口（60s / 10 次） |
| MQ 队列 | `mall.seckill.order.queue`（`mall.seckill.exchange` / `seckill.order`） | 2、3 | 削峰消息入队与消费 |
| MQ 队列 | `mall.ai.log.queue`（`mall.ai.log.exchange` / `ai.log`） | 6、7 | 调用日志异步落库 |
| MQ 队列 | `mall.order.delay.queue` → `mall.order.close.queue` | 进阶 | 延迟队列 TTL 到期后路由至关单队列，见第 7 节 |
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
| 管理台 | `http://localhost:15672` | 2、3、6 | 队列深度、消息速率 |
| 管理台 | `http://localhost:8080/swagger-ui.html`、`http://localhost:8083/swagger-ui.html` | 全程 | 接口直调 |

---

## 5. 演示结束

- 记录本次的活动编号、订单号和导购会话编号，以便查询。保留历史订单、日志、库存与会员去重标记。重复演示时使用新活动。
- 如需停止本次启动的应用，在仓库根目录执行 `pwsh -NoProfile -File ./scripts/dev.ps1 -Action stop`，参见[停止与排查](../../scripts/README.md)。

---

## 6. 复查流程

| 问题 | 从哪里开始查 |
| --- | --- |
| 导购有卡片却没有购物车记录 | [导购流程图](../../docs/diagrams/guide.svg)与[商品详情页](../../mall-app-web/src/pages/product/product.vue)。确认已选择规格并提交加购，在购物车核对实际记录 |
| 已返回排队中，尚未看到订单 | [秒杀流程图](../../docs/diagrams/seckill.svg)。按活动和会员查订单表，再看发布确认、消费日志和订单队列 |
| 到期仍处于待支付 | 检查 portal 是否在线、延迟队列的实际 TTL、关单队列的积压与消费者日志 |
| 查看项目整体结构 | [系统架构图](../../docs/diagrams/architecture.svg)与[设计差异](architecture.md) |

---

## 7. T05 进阶演示（不计入 3 分钟，可单独录屏）

> T05 五项已通过独立 QA 验收，本节为可选进阶演示。请先确认 mall-search 和 portal 在线，避免消息积压。演示数据与 [T07 实测数据](phase-7.md) 分开讲解。

### 进阶 A ｜ 延迟关单（TTL + DLX）

1. 在独立演示环境确认 `mall.order.delay.queue` 的 TTL。10 秒演示使用 `-DelayMs 10000`，已有队列必须与启动参数一致。
2. 按分镜 1 至 3 创建专用活动并下单，记录 `<orderNo>`、`<activityId>` 和预扣后的库存。
3. 保持订单未付，用 `SELECT status FROM seckill_order WHERE order_no = '<orderNo>';` 查看状态从待支付（1）变为已关闭（3）。
4. 观察延迟消息从 `mall.order.delay.queue` 经死信路由 `order.close` 到达 `mall.order.close.queue`。到期后的实际处理时间还受消费进度影响。
5. `closeIfUnpaid` 只有更新一行待支付订单后才触发库存回补。无其他请求时确认库存回补一次，且 `mall:seckill:user:{activityId}:{memberId}` 去重标记保留。

### 进阶 B ｜ 定时对账

1. 选用本次活动，确保订单和关单队列已完成消费。按 `expectedStock = configuredStock - validOrderCount` 计算预期库存，只有状态 1、2 的订单占用库存。
2. 等待下一轮定时对账。在[后台看板](../../mall-admin-web/src/views/seckill/reconcile/index.vue)查看结果，或从 Redis 读取 `mall:seckill:reconcile:last`。portal 生成快照，admin 读取。
3. `diff = redisStock - expectedStock`。差值为 0 表示 `OK`，负数标记为 `OVERSOLD`，正数标记为 `UNDERSOLD`，未预热时标记为 `NOT_WARMED`。若有差异，结合在途消息与具体订单进一步核对。
4. 对账异常时可在 `ai_call_log` 中按 `module=reconcile` 查看汇总。

### 进阶 C ｜ ES 异步同步与重试（`found` 变化）

1. 前置：`mall-search`(8081) 必须在线，否则 `EsSyncConsumer` 不消费、消息只堆积。
2. 仅在独立测试索引上使用专用商品执行 `POST /admin/es/sync/product/{id}?action=upsert`，等待消费后用 `GET /pms/_doc/{id}` 查看 `found:true`。删除路径可参考 T05 的 `action=delete` 后 `found:false` 记录，保留共享索引中的商品。
3. 讲解词要点：UPSERT→`create`、DELETE→`delete`；失败进 `mall.es.retry.queue`（TTL 30000）、超 3 次丢弃；同步在消费端异步完成，不阻塞下单主链路。
4. 可观测点：MQ 管理台 `mall.es.sync.exchange` / `mall.es.sync.queue` / `mall.es.retry.queue` 的消息流转；`mall-search` 控制台消费日志。

### 进阶 D ｜ 后台 AI 文案按钮（`AiCopyButton`）

1. 在[运营后台](http://127.0.0.1:5174/)的商品编辑页点击「生成文案」，确认 `skuId` 绑定当前编辑商品。
2. 成功路径：外层 `data.text="[MOCK] Dify copy generated"`、`degraded=false`、`source=provider`；文案可编辑、**不自动保存、不覆盖人工内容**。
3. 降级时检查单层 `degraded=true`。网关生成失败返回空文本，admin 转发异常时返回不可用提示。
4. admin 校验后台身份后，使用服务间密钥转发到 mall-ai。前端只拿到解包后的文案或降级结果。
