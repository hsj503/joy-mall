# 原版 mall vs 改造后（A+B）对照表

> 本文件的表格**可直接复制到根目录 README 的「二次开发（A+B）」章节**。技术描述以 [`design-ab.md`](./design-ab.md) 与本仓库实际代码为准。
> T01 到 T05 全部已实现，T05 独立 QA 8/8 PASS。后续见 [T06](phase-6.md) 和 [T07](phase-7.md)。

---

## 1. 工程结构与模块

| 项 | 原版 mall | 改造后（A+B） | 状态 |
|---|---|---|---|
| 后端模块 | `mall-common`、`mall-mbg`、`mall-security`、`mall-admin`、`mall-search`、`mall-portal`、`mall-demo` | 新增 **`mall-ai`**（端口 8083）；改造 `mall-portal`（秒杀 / 导购聚合 / 对账）、`mall-admin`（活动管理 / 文案 / 对账看板）、`mall-search`（关键词召回 / ES 同步）、`mall-common`（公共底座） | 全部 `已实现`，含 ES 异步同步消费者 `EsSyncConsumer` |
| `mall-security` | Spring Security + JWT | **不改**，A/B 两线复用同一 `SecurityConfig` | `已实现` |
| `mall-mbg` | MyBatisGenerator 生成代码 | **禁止修改**，新增表 Mapper 放各模块自己的 `mapper` 包 | `已实现` |
| 分支 / 基线 | `master`：Spring Boot 3.5 + JDK 17 | 保持 `master`，不切 `dev-v2`、不降级依赖 | `已实现` |
| 根目录 `pom.xml` | 7 个模块 | `<modules>` 增加 `mall-ai`，`dependencyManagement` 增加对应声明 | `已实现` |

---

## 2. 能力对照

| 能力域 | 原版 mall | 改造后（A+B） | 状态 |
|---|---|---|---|
| AI 网关 | 无 | `AiGateway` 统一收口：用户级限流、8s 超时闸门、异常与超时统一降级、`degraded` + `source` 标记、调用日志埋点 | `已实现` |
| AI Provider 接入 | 无 | `DifyClient` / `FastGPTClient` / `VectorStoreClient`（Spring WebFlux WebClient），凭证全部配置读取、空占位 | `已实现` |
| AI 健康检查 | 无 | `GET /ai/health`，mock 下返回 `MOCK` 状态 | `已实现` |
| AI 商品文案 | 无 | `POST /ai/copy`，结果 `editable=true`、可人工编辑后保存，不自动覆盖 | `已实现` |
| AI 调用日志 | 无 | `ai_call_log` 一张表按 `module` 区分，A/B 两线共用；MQ 异步落库 + 故障同步兜底 | `已实现` |
| 无凭证演示 | 无 | `ai.provider.mock-mode=true`，客户端返回带 `[MOCK]` 标记的结构化数据，仍走完整网关链路 | `已实现` |
| 智能导购 / 上下文追问 | 无 | `POST /ai/chat` 意图识别 → 两路召回 → schema 校验 → 会话落库 → 商品卡；响应带 `source / degraded / provider / gatewaySource / searchSource / requestId`；复用 `sessionId` 追问重排 | `已实现` |
| 混合检索 | 仅 ES 关键词搜索 | 关键词召回（`/esProduct/recall`）+ 向量召回，`RRF` 融合（`k=60`），`GET/POST /search/hybrid` 返回 `HybridSearchResult`（带 `esCount / vectorCount / rrfK / source`） | `已实现` |
| 检索反馈回写 | 无 | `POST /ai/feedback` 写 `ai_search_feedback`，`action` 限 `view/cart/buy` | `已实现` |
| 降级链接入关键词搜索 | 无 | 三态：正常 `source=both`/`es`/`vector` + `degraded=false`；无关关键词 / 乱码 / `<script>` → `degraded=true` + `source=keyword_search`（`esCount=0`/`vectorCount=0`、兜底 `[MOCK] ...`、绝不标 `both`）；`empty_result` 仅 `mock-mode=false` 且 ES/DB 全空可达、mock 下运行时不可达。`__provider_down__` 探针可在 mock 下触发 `AiGateway.chatFallback` | `已实现` |
| 售后知识库问答 | 帮助中心静态内容 | 接入 FastGPT 知识库并保留引用溯源 | 规划中（需外部语料/凭证） |
| 秒杀库存扣减 | 无秒杀（仅普通下单同步扣库存） | **Redis Lua 原子预扣**（读库存 / 判断 / 扣减 / 用户去重一次完成），返回码 `1/0/-1/-2/-3` | `已实现` |
| 库存值归一化 | 无 | Lua 用 `SET KEYS[1] tostring(stock-count)` 写回纯数字，规避 Jackson 带引号值导致 `DECRBY` 报错 | `已实现`（缺陷修复） |
| 削峰 | 同步写库 | RabbitMQ 削峰，发布确认后返回「排队中」，Consumer 异步落库 | `已实现` |
| 幂等 | 无 | `@Idempotent` SETNX token + `uk_activity_member` 唯一索引 + `INSERT IGNORE` 三层 | `已实现` |
| 限流 | 无 | `@RateLimit` + `rate_limit.lua`，Redis 故障 fail-open 放行并告警（幂等切面相反，fail-close）；`RedisServiceImpl.executeLua` 用 `DefaultRedisScript<Long>` 修复 Lua 整型回复解析后**真正可达**：60s 内第 11 次 `POST /ai/chat` 返回 `10003`（只改 T01 实现、未改切面逻辑） | `已实现` |
| 活动管理 | 无 | 活动 CRUD、上下架、上架时预热库存到 Redis | `已实现` |
| 延迟关单 | 无 | 队列级 TTL（`x-message-ttl=900000`）+ DLX，15min 未支付关单；`closeIfUnpaid` CAS 保证库存只回补 1 次 | `已实现`（T05，QA 实测 10.3s 关单） |
| 定时对账 | 无 | `@Scheduled` 口径 `configuredStock - validOrderCount(status IN (1,2))`，结果写 Redis `mall:seckill:reconcile:last`（不新增表），异常写 `ai_call_log(module=reconcile)` | `已实现`（T05，QA 实测 99/0 双路径） |
| ES 异步同步 | 手动导入 `importAll` | `EsSyncConsumer` 异步 UPSERT→create / DELETE→delete，失败进 `mall.es.retry.queue`（TTL 30000、超 3 次丢弃） | `已实现`（T05，QA 实测 found:true→false） |
| 商品详情多级缓存 | 无 | Caffeine→Redis→互斥锁→DB 三级读，Redis/锁异常 fail-open 读 DB；锁不在 Lua 预扣路径 | `已实现`（T05） |
| 后台对账看板 / 文案按钮 | 无 | `reconcile.vue`（hidden 路由，活动管理页按钮进入）+ `AiCopyButton.vue`（可编辑、不自动保存、skuId 绑定当前商品） | `已实现`（T05） |
| 检索效果评估 | 无 | `ai_search_feedback` 表 + 纯 ES 基线 vs 混合检索 `recall@10` 对比 | 评估脚本待明确，数值 `TODO` |
| 压测报告 | 无 | [秒杀突发实测](phase-7.md) 和 [离线复核](perf/node/README.md) | 持续容量、真实 AI 与召回率待验收 |

---

## 3. 中间件与运行时版本

> 原版 README「开发环境」表声明的是**推荐版本**；本机实测版本见 [`environment.md`](./environment.md)，两者不同属实，不要混用。

| 组件 | 原版 README 声明 | 本机实测 | 本次改造中的用法 |
|---|---|---|---|
| JDK | 17 | **17.0.21.1**（`E:\develop\jdk-17.0.21.1+2`） | 必须 17，JDK 21 会导致 BouncyCastle 验签失败、登录 401 |
| Maven | 未列 | 3.9.16（IDEA 内置） | 构建需 `-Ddocker.skip=true` |
| MySQL | 5.7 | **8.0.46**（3306，root / $MALL_DB_PASSWORD） | 原业务表 + 6 张新增表 |
| Redis | 7.0 | **3.0.504**（6379，无密码） | 库存预扣、幂等 token、限流、会话、缓存；因版本低**不引入 Redisson** |
| Elasticsearch | 7.17.3 | **7.17.3**（9200，需 `xpack.ml.enabled: false`） | 商品检索；**无原生 knn**，向量召回走外部向量库 |
| RabbitMQ | 3.10.5 | **3.13.7**（5672，vhost `/` + guest/guest，Erlang 26.2.5.21） | 削峰 / 死信 / ES 同步 / 日志；延迟关单用 TTL + DLX，不装插件 |
| MongoDB | 5.0 | **9.0.9**（27017） | 对话归档，可选，默认不用 |
| Node | 未列 | 22.23.4 | 前端独立仓库构建 |
| MinIO / Nginx / ELK | 有 | 沿用 | 本次未改动 |
| 新增后端依赖 | — | Spring WebFlux WebClient（Boot BOM 管版本）、Spring AMQP（沿用）、Caffeine（T05 已引入） | 不引入 Redisson、不引入 Milvus SDK（可选） |

---

## 4. 新增数据表（6 张，DDL 均已落地）

| 表 | 归属 | 关键字段 / 约束 | 状态 |
|---|---|---|---|
| `ai_call_log` | A/B 共用 | `module`、`provider`、`api_path`、`cost_ms`、`tokens`、`success`、`fallback`、`error_msg`；`idx_module_created` | `已实现` |
| `ai_chat_session` | A | `member_id`、`title`、`updated_at`；`idx_member` | 表与 Mapper 均 `已实现` |
| `ai_chat_message` | A | `session_id`、`role`、`content`、`sku_ids`；`idx_session` | 表与 Mapper 均 `已实现` |
| `ai_search_feedback` | A | `request_id`、`sku_id`、`action(view/cart/buy)`、`score` | 表 `已实现`，评估脚本待明确 |
| `seckill_activity` | B | `sku_id`、`seckill_price`、`stock`、`start_time`、`end_time`、`status` | `已实现` |
| `seckill_order` | B | `order_no`、`status`；**`UNIQUE uk_activity_member(activity_id, member_id)`**、`uk_order_no` | `已实现` |

> DDL 源文件：`document/sql/ai_ddl.sql`、`document/sql/seckill_ddl.sql`（均为 `CREATE TABLE IF NOT EXISTS`）。

---

## 5. 新增接口

| 接口 | 方法 | 说明 | 状态 |
|---|---|---|---|
| `/ai/health` | GET | Provider 连通状态；mock 下返回 `MOCK` | `已实现` |
| `/ai/copy` | POST | 通过内部密钥校验后生成文案（title / detail / script），结果 `editable=true` | `已实现` |
| `/ai/chat` | POST | 智能导购；`AiChatRequest{sessionId, memberId, question, topN=3}` → `AiChatResponse{sessionId, answer, items, source, degraded, provider, gatewaySource, searchSource, requestId}` | `已实现` |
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
| `mall.order.delay.exchange` | `mall.order.close.queue` | 延迟关单（队列级 TTL 900000 + DLX 回同一 exchange） |
| `mall.es.sync.exchange` | `mall.es.sync.queue` / `mall.es.retry.queue` | ES 异步同步与重试（重试队列 TTL 30000、超 3 次丢弃） |

---

## 6. 前端页面

> 前端是**独立仓库**：`mall-app-web`（前台）、`mall-admin-web`（后台），不在本后端仓库内，改前需单独建分支。文件名基准来自 [`design-ab.md`](./design-ab.md) §2.7；**T03 落地后按前端仓库实际文件名校正**：设计写 `src/api/ai.js`，实际是 TypeScript + `src/apis/ai.ts`；设计把 `help/index.vue` 标为「修改」，实际仓库原本没有帮助中心，为**新增**页面。前端框架版本以各仓库 `package.json` 为准。

| 仓库 | 文件 | 作用 | 状态 |
|---|---|---|---|
| `mall-app-web` | `src/pages/seckill/index.vue` | 秒杀专区（倒计时 / 排队态 / 结果轮询） | `已实现`（T04） |
| `mall-app-web` | `src/api/seckill.js` | 秒杀 API 封装 | `已实现`（T04） |
| `mall-app-web` | `src/pages/ai/assistant.vue` | AI 智能导购页（路由 `pages/ai/assistant`，标题「AI 智能导购」） | `已实现`（T03） |
| `mall-app-web` | `src/pages/help/index.vue` | 帮助中心页（路由 `pages/help/index`，标题「帮助中心」） | 页面 `已实现`（T03）；FastGPT 语料 / 凭证接入为规划中（需外部资源） |
| `mall-app-web` | `src/components/AiChatFloat.vue` | AI 对话浮窗 | `已实现`（T03） |
| `mall-app-web` | `src/components/ProductCard.vue` | 推荐商品卡（跳详情 / 加购） | `已实现`（T03） |
| `mall-app-web` | `src/composables/useAiChat.ts` | 导购对话逻辑 | `已实现`（T03） |
| `mall-app-web` | `src/apis/ai.ts` | AI API 封装 | `已实现`（T03） |
| `mall-app-web` | `src/pages.json`（修改） | 注册两个新页面，未破坏 `pages/seckill/index` | `已实现`（T03） |
| `mall-app-web` | `src/pages/index/index.vue`（修改） | 首页接入 AI 浮窗 | `已实现`（T03） |
| `mall-app-web` | `.env`（修改） | 新增 `VITE_AI_API_BASE_URL=http://localhost:8083` | `已实现`（T03） |
| `mall-admin-web` | `src/views/seckill/activity.vue` | 秒杀活动管理页 | `已实现`（T04） |
| `mall-admin-web` | `src/views/seckill/reconcile.vue` | 对账看板（路由 hidden，从活动管理页按钮进入） | `已实现`（T05） |
| `mall-admin-web` | `src/components/AiCopyButton.vue` | 商品编辑页文案生成按钮（skuId 绑定当前商品，可编辑、不自动保存） | `已实现`（T05） |

---

## 7. 新增公共组件、常量与脚本

| 文件（相对 `mall-common`） | 作用 | 状态 |
|---|---|---|
| `constant/RedisKey.java` | 统一 `mall:` 前缀与各业务 key 模板 / TTL | `已实现` |
| `constant/MqConstant.java` | exchange / queue / routingKey 常量（含 AI 日志队列补全） | `已实现` |
| `constant/AiErrorCode.java` | AI 与秒杀统一异常码（字母 bizCode + 数字 code 双轨） | `已实现` |
| `annotation/RateLimit.java` + `aspect/RateLimitAspect.java` | 限流注解与切面（Redis 故障 fail-open） | `已实现` |
| `annotation/Idempotent.java` + `aspect/IdempotentAspect.java` | 幂等注解与切面（fail-close，业务异常释放 token） | `已实现` |
| `redis/LuaScriptLoader.java` | 加载并缓存 Lua 脚本 | `已实现` |
| `resources/lua/seckill_deduct.lua` | 原子预扣（含 `SET` 归一化写回） | `已实现` |
| `resources/lua/rate_limit.lua` | 固定窗口限流 | `已实现` |
| `service/RedisService.java`（修改） | 增补 `executeLua` / `setNxEx` / `acquireLock` / `releaseLock` | `已实现` |

---

## 8. 测试与可复现性

| 项 | 原版 mall | 改造后（A+B） |
|---|---|---|
| 单元 / 集成测试与构建 | 原工程自带 `mall-demo` 示例 | 全仓 **116 个测试全绿**（common 13 / demo 2 / search 7 / portal 33 / ai 61），0F/0E/0S；9 模块 `mvn clean install -DskipTests -Ddocker.skip=true` BUILD SUCCESS；前端 `npx vite build --emptyOutDir false` EXIT=0（本机原样 `vite build` 因 safe-delete 权限被拒，需带该参数）、admin-web `npx vue-tsc --build` 无类型错误。`mall-ai` 含 `AiGatewayTest` / `AiQaBoundaryTest`。**116 为团队功能验收测试数，非性能压测指标** |
| 性能压测 | 无 | [T07](phase-7.md) 提供逐会员对账及 5 组配置对照，1000 客户端首轮 P99 仍高于目标 |
| 检索效果评估 | 无 | `recall@10` 对比（纯 ES vs 混合）评估脚本待明确，数值 `TODO` |
| 本地环境记录 | 无 | [`environment.md`](./environment.md)、[`phase-0.md`](./phase-0.md)（JDK 17、docker.skip、清缓存、ES 关 ML 等踩坑） |
| 架构图 | 原版系统 / 业务架构图 | [`class-diagram.mermaid`](./class-diagram.mermaid)、[`sequence-diagram.mermaid`](./sequence-diagram.mermaid)、[`architecture.md`](./architecture.md) |
| 演示脚本 | 无 | [`demo-script.md`](./demo-script.md)（3 分钟分镜 + 可观测点） |
| 作品集 / 简历 | 无 | [`portfolio.md`](./portfolio.md) |

---

## 9. 可直接贴进 README 的精简版

```markdown
## 二次开发（A+B）：AI 智能电商 + 高并发秒杀中台

在 mall（Spring Boot 3.5.14 / JDK 17）基础上新增两条线：**A 线** AI 网关 + 智能导购 + 混合检索，**B 线** Redis Lua 原子预扣 + RabbitMQ 削峰秒杀。两线共享同一套 JWT / Redis / MQ / 日志表 / 降级约定。

| 维度 | 原版 | 改造后 |
|---|---|---|
| 模块 | 7 个 | 新增 `mall-ai`（8083），改造 portal / admin / search / common |
| AI | 无 | 统一网关、8s 超时降级、调用日志、文案生成、mock 模式（接口直调可用） |
| 秒杀 | 无 | Lua 原子预扣 + MQ 削峰 + 三层幂等 + 活动管理与上架预热 |
| 检索 | ES 关键词 | ES + 向量两路召回，RRF 融合（`HybridSearchResult` 带 `esCount / vectorCount / rrfK`） |
| 数据表 | 原业务表 | 新增 6 张表 |
| 接口 | 原版接口 | 新增秒杀 / AI / 导购 / 会话 / 反馈接口（详见 `docs/readme-diff.md`） |
| 测试 | — | T07 后端回归 130 项通过，9 模块打包成功。压测范围见 [T07](docs/phase-7.md) |

T01 到 T05 全部已实现。保留 T05 的 116 项功能验收记录，T06 和 T07 的回归与性能结果分开说明。
完整文档见 [`docs/portfolio.md`](docs/portfolio.md)。
```

---

## 10. 使用说明

- 保留功能验收与实测范围，避免把本机突发负载外推到生产环境。
- 版本列中「原版 README 声明」与「本机实测」是两组不同事实，不要合并成一个版本号。
- 引用性能数字需关联 [实测记录](./performance-report.md)。真实 AI 凭证和 recall@10 标注集仍待提供。
