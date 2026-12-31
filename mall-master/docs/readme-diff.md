# 原版 mall vs 改造后（A+B）对照表

> [JoyMall](../../README.md) 将后端、H5 商城与管理后台放在同一仓库。设计见 [A+B 方案](design-ab.md)，落地差异见 [架构说明](architecture.md)。
> T01 至 T05 已实现，T05 独立 QA 8/8 通过。后续记录包括 [T06 可靠性](phase-6.md)、[T07 秒杀突发](phase-7.md)、[T07.1 复测](phase-7.1.md) 和 [T08 导购与检索](phase-8.md)。

---

## 1. 工程结构与模块

| 项 | 原版 mall | 改造后（A+B） | 状态 |
|---|---|---|---|
| 后端模块 | `mall-common`、`mall-mbg`、`mall-security`、`mall-admin`、`mall-search`、`mall-portal`、`mall-demo` | 新增 **`mall-ai`**（端口 8083）；改造 `mall-portal`（秒杀 / 导购聚合 / 对账）、`mall-admin`（活动管理 / 文案 / 对账看板）、`mall-search`（关键词召回 / ES 同步）、`mall-common`（公共底座） | 全部 `已实现`，含 ES 异步同步消费者 `EsSyncConsumer` |
| `mall-security` | Spring Security + JWT | T07.1 在单次认证内复用已验签载荷，保留有效期和用户状态检查。各服务使用独立 JWT 密钥 | `已实现` |
| `mall-mbg` | MyBatisGenerator 生成代码 | **禁止修改**，新增表 Mapper 放各模块自己的 `mapper` 包 | `已实现` |
| 分支 / 基线 | 上游 `master` 使用 Spring Boot 3.5 + JDK 17 | JoyMall 的 `main` 分支沿用 Spring Boot 3.5.14 + JDK 17 | `已实现` |
| [后端父 POM](../pom.xml) | 7 个子模块 | 新增 `mall-ai` 子模块与依赖声明，含父项目共 9 个构建单元 | `已实现` |

---

## 2. 能力对照

| 能力域 | 原版 mall | 改造后（A+B） | 状态 |
|---|---|---|---|
| AI 网关 | 无 | `AiGateway` 统一收口：用户级限流、8s 超时闸门、异常与超时统一降级、`degraded` + `source` 标记、调用日志埋点 | `已实现` |
| AI Provider 接入 | 无 | [多厂商与 OpenAI 兼容接口](phase-11.md)，保留 Dify 和 FastGPT 客户端 | DeepSeek Flash 已实测，其他直连厂商仅验证协议 |
| AI 健康检查 | 无 | `GET /ai/health`，mock 下返回 `MOCK` 状态 | `已实现` |
| AI 商品文案 | 无 | 后台通过 `POST /admin/ai/copy` 获取可编辑文案。T06 起，内部 `/ai/copy` 校验服务间密钥 | `已实现` |
| AI 调用日志 | 无 | `ai_call_log` 一张表按 `module` 区分，A/B 两线共用；MQ 异步落库 + 故障同步兜底 | `已实现` |
| 无凭证演示 | 无 | `ai.provider.mock-mode=true`，客户端返回带 `[MOCK]` 标记的结构化数据，仍走完整网关链路 | `已实现` |
| 智能导购 / 上下文追问 | 无 | `POST /ai/chat` 意图识别 → 两路召回 → schema 校验 → 会话落库 → 商品卡；响应带 `source / degraded / provider / gatewaySource / searchSource / requestId`；复用 `sessionId` 追问重排 | `已实现` |
| 混合检索 | 仅 ES 关键词搜索 | 关键词召回与 [BGE-M3 + Qdrant](phase-12.md) 按商品 ID 回查上架状态、价格和条件，再由 RRF 融合 | 已在本机验证 |
| 检索反馈回写 | 无 | `POST /ai/feedback` 写 `ai_search_feedback`，`action` 限 `view/cart/buy` | `已实现` |
| 检索降级 | 无 | `GET/POST /search/hybrid` 区分双路 `both`、单路 `es` 或 `vector`、兜底 `keyword_search` 和无匹配 `empty_result`。导购通过 `gatewaySource` 与 `searchSource` 分开标记生成与检索 | 已验证嵌入中断后关键词可用，恢复后双路自动生效 |
| 订单与售后问答 | 帮助中心静态内容 | [帮助中心检索与原文引用](phase-13.md)，缺少条款时提示向商家核实 | 操作问答已实现，正式售后政策待提供，未接入 FastGPT 语料 |
| 秒杀库存扣减 | 无秒杀（仅普通下单同步扣库存） | **Redis Lua 原子预扣**（读库存 / 判断 / 扣减 / 用户去重一次完成），返回码 `1/0/-1/-2/-3` | `已实现` |
| 库存值归一化 | 无 | Lua 用 `SET KEYS[1] tostring(stock-count)` 写回纯数字，规避 Jackson 带引号值导致 `DECRBY` 报错 | `已实现`（缺陷修复） |
| 削峰 | 同步写库 | RabbitMQ 削峰，发布确认后返回「排队中」，Consumer 异步落库 | `已实现` |
| 幂等 | 无 | `@Idempotent` SETNX token + `uk_activity_member` 唯一索引 + `INSERT IGNORE` 三层 | `已实现` |
| 限流 | 无 | `@RateLimit` + `rate_limit.lua`，Redis 故障 fail-open 放行并告警（幂等切面相反，fail-close）；`RedisServiceImpl.executeLua` 用 `DefaultRedisScript<Long>` 修复 Lua 整型回复解析后**真正可达**：60s 内第 11 次 `POST /ai/chat` 返回 `10003`（只改 T01 实现、未改切面逻辑） | `已实现` |
| 活动管理 | 无 | 创建、编辑、列表与详情查询，上架时预热库存到 Redis | `已实现` |
| 延迟关单 | 无 | 队列级 TTL + DLX，默认 15 分钟。`closeIfUnpaid` 仅在待支付状态更新成功时触发库存回补 | `已实现`（T05，10 秒队列下 QA 观测约 10.3 秒） |
| 定时对账 | 无 | `@Scheduled` 口径 `configuredStock - validOrderCount(status IN (1,2))`，结果写 Redis `mall:seckill:reconcile:last`（不新增表），异常写 `ai_call_log(module=reconcile)` | `已实现`（T05，QA 实测 99/0 双路径） |
| ES 异步同步 | 手动导入 `importAll` | `EsSyncConsumer` 异步 UPSERT→create / DELETE→delete，失败进 `mall.es.retry.queue`（TTL 30000、超 3 次丢弃） | `已实现`（T05，QA 实测 found:true→false） |
| 商品详情多级缓存 | 无 | Caffeine → Redis → 互斥锁 → DB。T06 起缓存商品静态属性，库存单独读取。锁不进入 Lua 预扣路径 | `已实现` |
| 后台对账看板 / 文案按钮 | 无 | 活动管理页可进入对账看板，商品编辑页使用当前商品生成可编辑文案 | `已实现`（T05） |
| 检索效果评估 | 无 | [独立标注与离线复核](perf/t14/README.md)，覆盖两种 ES 搜索与混合检索 | [T14 已实测](phase-14.md) |
| 商品条件核对 | 无 | 结合在售商品标价、品牌、型号、品类及同一 SKU 的可选规格筛选。无匹配时返回本地提示 | [T15 逐题对比](phase-15.md) |
| 压测报告 | 无 | [本机秒杀与复测](phase-7.1.md)、[导购与检索](phase-8.md)、[原始结果与口径](performance-report.md) | 持续容量、真实 AI 性能与召回率待验收 |

---

## 3. 中间件与运行时版本

> 原版 README「开发环境」表声明的是**推荐版本**；本机实测版本见 [`environment.md`](./environment.md)，两者不同属实，不要混用。

| 组件 | 原版 README 声明 | 本机实测 | 本次改造中的用法 |
|---|---|---|---|
| JDK | 17 | **17.0.21.1**（`E:\develop\jdk-17.0.21.1+2`） | 必须 17，JDK 21 会导致 BouncyCastle 验签失败、登录 401 |
| Maven | 未列 | 3.9.16（IDEA 内置） | 构建需 `-Ddocker.skip=true` |
| MySQL | 5.7 | **8.0.46**（3306） | 原业务表 + 6 张新增表 |
| Redis | 7.0 | **3.0.504**（6379） | 库存预扣、幂等、限流、缓存 |
| Elasticsearch | 7.17.3 | **7.17.3**（9200，需 `xpack.ml.enabled: false`） | 关键词检索。T08 向量通道使用本地固定样本 |
| RabbitMQ | 3.10.5 | **3.13.7**（5672，vhost `/`） | 削峰、死信、ES 同步、日志。延迟关单采用 TTL + DLX |
| MongoDB | 5.0 | **9.0.9**（27017） | 对话归档可选，默认不用 |
| Node | 未列 | 22.23.4 / 24.21.0 | 前端构建与 T07 至 T08 的本机压测分别记录环境 |
| MinIO / Nginx / ELK | 有 | 沿用 | 本次未改动 |
| 新增后端依赖 | — | Spring WebFlux WebClient（Boot BOM 管版本）、Spring AMQP（沿用）、Caffeine（T05 已引入） | 不引入 Redisson、不引入 Milvus SDK（可选） |

---

## 4. 新增数据表（6 张，DDL 均已落地）

| 表 | 归属 | 关键字段 / 约束 | 状态 |
|---|---|---|---|
| `ai_call_log` | A/B 共用 | `module`、`provider`、`api_path`、`cost_ms`、`tokens`、`success`、`fallback`、`error_msg`；`idx_module_created` | `已实现` |
| `ai_chat_session` | A | `member_id`、`title`、`updated_at`；`idx_member` | 表与 Mapper 均 `已实现` |
| `ai_chat_message` | A | `session_id`、`role`、`content`、`sku_ids`；`idx_session` | 表与 Mapper 均 `已实现` |
| `ai_search_feedback` | A | `request_id`、`sku_id`、`action(view/cart/buy)`、`score` | 表 `已实现`，另有[公开题集](perf/t14/queries.json)用于离线评估 |
| `seckill_activity` | B | `sku_id`、`seckill_price`、`stock`、`start_time`、`end_time`、`status` | `已实现` |
| `seckill_order` | B | `order_no`、`status`；**`UNIQUE uk_activity_member(activity_id, member_id)`**、`uk_order_no` | `已实现` |

> DDL 源文件：`document/sql/ai_ddl.sql`、`document/sql/seckill_ddl.sql`（均为 `CREATE TABLE IF NOT EXISTS`）。

---

## 5. 新增接口

| 接口 | 方法 | 说明 | 状态 |
|---|---|---|---|
| `/ai/health` | GET | Provider 连通状态；mock 下返回 `MOCK` | `已实现` |
| `/ai/copy` | POST | 通过内部密钥校验后生成文案（title / detail / script），结果 `editable=true` | `已实现` |
| `/ai/chat` | POST | 导购与帮助问答共用。`helpOnly=true` 限定在帮助中心检索，`citations` 返回引用文章 | `已实现` |
| `/ai/help/articles` | GET | 获取公开帮助文章的 `id`、`title`、`content` | `已实现` |
| `/ai/session/create` | POST | `@RequestParam memberId`，返回新 `sessionId` | `已实现` |
| `/ai/session/{id}/messages` | GET | 历史消息，assistant 消息 `sku_ids` 记录推荐 SKU | `已实现` |
| `/ai/feedback` | POST | `AiFeedbackRequest{memberId, keyword, requestId, skuId, action, score}`，`action` 限 `view/cart/buy` | `已实现` |
| `/search/hybrid` | GET / POST | GET 参数 `keyword, topN=20, rrfK=60`；POST body `HybridSearchRequest`；返回 `CommonResult<HybridSearchResult>`（含 `esCount / vectorCount / rrfK`，**非** 设计文档的 `List<HybridItem>`） | `已实现` |
| `/esProduct/recall` | GET / POST | 供 mall-ai 调用的精简关键词召回，返回 `CommonResult<List<RecallItemDTO>>` | `已实现` |
| `/portal/ai/chat` | POST | C 端聚合：RestTemplate 转发到 `http://localhost:8083/ai/chat`（连接 2s / 读 8s），返回 `CommonResult<JsonNode>`；会话由 mall-ai 落库 | `已实现` |
| `/portal/seckill/order` | POST | 秒杀下单，返回「排队中」（`0L`） | `已实现` |
| `/portal/seckill/result` | GET | 轮询下单结果 `{status, orderNo}` | `已实现` |
| `/portal/seckill/activity/list` | GET | 活动进行中 / 未开始活动列表 | `已实现` |
| `/admin/seckill/activity`（POST / PUT） | — | 创建 / 编辑活动 | `已实现` |
| `/admin/seckill/activity/list` | GET | 活动列表 | `已实现` |
| `/admin/seckill/activity/{id}` | GET | 活动详情 | `已实现` |
| `/admin/seckill/activity/{id}/online` | POST | 上架并预热库存到 Redis | `已实现` |
| `/admin/seckill/reconcile` | GET | 定时对账结果查询（portal 写 Redis `mall:seckill:reconcile:last`、admin 读） | `已实现`（T05） |
| `/admin/ai/copy` | POST | 后台商品文案生成入口；admin 转发层解包 mall-ai 的 `CommonResult`，成功时 `data.text="[MOCK] Dify copy generated"`、`degraded=false`、`source=provider` | `已实现`（T05） |
| `/admin/es/sync/product/{id}` | POST | ES 异步同步触发（`?action=upsert/delete`），经 `mall.es.sync.exchange` → `EsSyncConsumer`；需 mall-search(8081) 在线 | `已实现`（T05） |

> 全部返回 `CommonResult<T>`；异常码为 `AiErrorCode` 双轨（字母 `bizCode` + 数字 `code`）：基础段 `A0001~A0003 → 10001~10003`、`S0001~S0004 → 20001~20004`，T03 增补 `10004/A0004`（空 question）、`10005/A0005`（反馈参数非法 5 类）、`10006/A0006`（**仅**写入异常）；`404` 仅用于空 keyword 校验（GET / POST 一致），`10003` 为限流。`/ai/chat` / `/ai/feedback` / `/ai/search` 已移除 `@Valid` 改显式校验，不再被 `GlobalExceptionHandler → VALIDATE_FAILED(404)` 接管；前端业务码经 `AiApiError` 上抛、`useAiChat` 以 `ai_business_error:<code>` 展示，`aiFeedbackAPI` 的 10005 不展示到 UI（best-effort）。T03 按任务书补充了 `POST /search/hybrid`、`POST /esProduct/recall`、`POST /ai/feedback` 三个接口，设计文档 §3.2 只列了 GET。

**T05 新增 MQ 队列**（均 `已实现`）：

| exchange | queue | 用途 |
|---|---|---|
| `mall.order.delay.exchange` | `mall.order.delay.queue` → `mall.order.close.queue` | 延迟队列 TTL 到期后通过 `order.close` 路由至关单队列 |
| `mall.es.sync.exchange` | `mall.es.sync.queue` / `mall.es.retry.queue` | ES 异步同步与重试（重试队列 TTL 30000、超 3 次丢弃） |

---

## 6. 前端页面

[H5 商城](../../mall-app-web/) 与 [管理后台](../../mall-admin-web/) 的源码位于仓库根目录。使用 [启动脚本](../../scripts/README.md) 时，浏览器分别访问 [5173](http://127.0.0.1:5173/) 和 [5174](http://127.0.0.1:5174/)。

| 仓库 | 文件 | 作用 | 状态 |
|---|---|---|---|
| `mall-app-web` | `src/pages/seckill/index.vue` | 秒杀专区（倒计时 / 排队态 / 结果轮询） | `已实现`（T04） |
| `mall-app-web` | `src/apis/seckill.ts` | 秒杀 API 封装 | `已实现`（T04） |
| `mall-app-web` | `src/pages/ai/assistant.vue` | AI 智能导购页（路由 `pages/ai/assistant`，标题「AI 智能导购」） | `已实现`（T03） |
| `mall-app-web` | `src/pages/help/index.vue` | 帮助文章搜索、转入订单问答、按 `articleId` 展开引用原文 | `已实现`（[T13](phase-13.md)） |
| `mall-app-web` | `src/components/AiChatFloat.vue` | AI 对话浮窗 | `已实现`（T03） |
| `mall-app-web` | [推荐卡](../../mall-app-web/src/components/ProductCard.vue) | 打开推荐商品详情，记录用户反馈 | `已实现`（T03） |
| `mall-app-web` | [商品详情](../../mall-app-web/src/pages/product/product.vue) → [购物车](../../mall-app-web/src/pages/cart/cart.vue) | 选择规格后加入购物车，与秒杀活动的下单流程分开 | `已实现` |
| `mall-app-web` | `src/composables/useAiChat.ts` | 导购对话逻辑 | `已实现`（T03） |
| `mall-app-web` | `src/apis/ai.ts` | AI API 封装 | `已实现`（T03） |
| `mall-app-web` | `src/pages.json`（修改） | 注册两个新页面，未破坏 `pages/seckill/index` | `已实现`（T03） |
| `mall-app-web` | `src/pages/index/index.vue`（修改） | 首页接入 AI 浮窗 | `已实现`（T03） |
| `mall-app-web` | `VITE_AI_API_BASE_URL` | 启动脚本配置开发代理 `/_mall-ai`，转发至本机 8083 | `已实现` |
| `mall-admin-web` | [src/apis/seckill.ts](../../mall-admin-web/src/apis/seckill.ts) | 秒杀管理 API 封装 | `已实现` |
| `mall-admin-web` | [src/views/seckill/activity/index.vue](../../mall-admin-web/src/views/seckill/activity/index.vue) | 秒杀活动管理页 | `已实现`（T04） |
| `mall-admin-web` | [src/views/seckill/reconcile/index.vue](../../mall-admin-web/src/views/seckill/reconcile/index.vue) | 对账看板，从活动管理页进入 | `已实现`（T05） |
| `mall-admin-web` | [src/components/AiCopyButton/index.vue](../../mall-admin-web/src/components/AiCopyButton/index.vue) | 商品编辑页生成文案，绑定当前商品，可编辑、不自动保存 | `已实现`（T05） |

---

## 7. 新增公共组件、常量与脚本

| 文件（Java 类相对 [common 包](../mall-common/src/main/java/com/macro/mall/common/)，资源相对 [src/main](../mall-common/src/main/)） | 作用 | 状态 |
|---|---|---|
| `constant/RedisKey.java` | 统一 `mall:` 前缀与各业务 key 模板 / TTL | `已实现` |
| `constant/MqConstant.java` | exchange / queue / routingKey 常量（含 AI 日志队列补全） | `已实现` |
| `constant/AiErrorCode.java` | AI 与秒杀统一异常码（字母 bizCode + 数字 code 双轨） | `已实现` |
| `annotation/RateLimit.java` + `aspect/RateLimitAspect.java` | 限流注解与切面（Redis 故障 fail-open） | `已实现` |
| `annotation/Idempotent.java` + `aspect/IdempotentAspect.java` | 幂等注解与切面（fail-close，业务异常释放 token） | `已实现` |
| `redis/LuaScriptLoader.java` | 加载并缓存 Lua 脚本 | `已实现` |
| `resources/lua/seckill_deduct.lua` | 原子预扣（含 `SET` 归一化写回） | `已实现` |
| `resources/lua/seckill_cancel_reservation.lua` | 对明确未送达的消息撤销预扣，投递状态未知时保留预扣待对账 | `已实现` |
| `resources/lua/seckill_restock.lua` | 未支付订单关单后归一化回补库存 | `已实现` |
| `resources/lua/rate_limit.lua` | 固定窗口限流 | `已实现` |
| `service/RedisService.java`（修改） | 增补 `executeLua` / `setNxEx` / `acquireLock` / `releaseLock` | `已实现` |

---

## 8. 测试与可复现性

| 项 | 原版 mall | 改造后（A+B） |
|---|---|---|
| 单元 / 集成测试与构建 | 原工程自带 `mall-demo` 示例 | T05 功能验收 116 项。T07、T07.1、T08 后端分别通过 130、135、143 项测试，9 个模块打包成功 |
| 秒杀实测 | 无 | [T07](phase-7.md) 首轮 P99 未达标。[T07.1](phase-7.1.md) 最终组预热后 1000 个预连接客户端五轮首批 HTTP P99 均低于 1 秒，中间组有一轮发生发布确认超时 |
| 导购与检索实测 | 无 | [T08](phase-8.md) 使用真实 ES、20 件商品与模拟向量结果，另测空回答、503 和超时降级 |
| 检索效果评估 | 无 | [T14](phase-14.md) 在 50 道正例上的 Recall@10 为 ES 综合搜索 80.53%、混合检索 86.83%。混合检索有 9/10 道负例返回了商品 |
| 商品筛选复核 | 无 | [T15](phase-15.md) 在 36 道保留题上将首位命中从 14/26 提升至 22/26，正确返回空列表从 1/10 提升至 9/10。另有[旧题逐题回归](perf/t15/cases.md) |
| 本地运行 | 上游部署资料 | [启动指南](../../scripts/README.md)、[环境记录](environment.md)、[初始部署](phase-0.md) |
| 架构图 | 原版系统 / 业务架构图 | [系统架构](../../docs/diagrams/architecture.svg)、[导购流程](../../docs/diagrams/guide.svg)、[秒杀流程](../../docs/diagrams/seckill.svg) |
| 演示 | 无 | [三分钟视频](../../docs/demo/joymall.mp4)、[演示指南](demo-script.md) |
| 技术文档 | 无 | [功能与验证记录索引](portfolio.md) |

引用性能数字时请同时说明[实测环境、负载和数据集](performance-report.md)。持续容量和外部生成模型性能 仍待验证。
