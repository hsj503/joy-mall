# 作品集总览 —— AI 智能电商 + 高并发秒杀中台（mall A+B 二次开发）

> 用途：简历投递、面试讲解、3 分钟现场演示的**总入口**。技术细节以 [`design-ab.md`](./design-ab.md) 为准，本文件只做导航与状态说明。
> 基座：[`macrozheng/mall`](https://gitee.com/macrozheng/mall) `master` 分支，Spring Boot 3.5.14 / JDK 17。

---

## 0. 一句话亮点

> 在原商城上增加 AI 网关、混合检索与秒杀链路。AI 支持超时降级。秒杀采用 Redis Lua 预扣及 RabbitMQ 异步落单。模拟导购无需真实 AI 凭证，后台文案需配置 [T06 服务间密钥](phase-6.md)。

---

## 1. 状态声明（务必先读）

T01 到 T05 已通过团队功能验收。[T06](phase-6.md) 增强了消息确认、补偿和服务间鉴权。[T07](phase-7.md) 在本机用专用会员测试秒杀突发流量，并按活动和会员核对异步订单。

| 状态 | 含义 | 对应阶段 | 验收情况 |
|---|---|---|---|
| `已实现` | 代码已落地、可运行、已通过团队验收 | T01 公共底座、T02 AI 网关、T03 智能导购 + 混合检索、T04 秒杀核心、**T05 延迟关单 / 对账 / ES 同步 / 热点锁 / 后台看板与文案按钮** | 全仓 **116 个测试全绿**（common 13 / demo 2 / search 7 / portal 33 / ai 61），0F/0E/0S；9 模块 `mvn clean install -DskipTests -Ddocker.skip=true` BUILD SUCCESS；前端 `npx vite build --emptyOutDir false` EXIT=0、admin-web `npx vue-tsc --build` 无类型错误。**均为团队功能验收记录，不是性能压测指标**；T05 独立 QA 8/8 PASS |
| 部分实测 | 本机秒杀突发请求 | [T07 配置对照](phase-7.md) 与 [T07.1 验签和日志优化](phase-7.1.md) | 最终组预热后 1000 个预连接客户端五轮首批 HTTP P99 中位数为 664.477 ms。中间组出现确认超时，持续容量待测 |
| 部分实测 | 本机导购与检索 | [T08 查询优化和故障验证](phase-8.md) | 20 件商品，真实 ES 搭配模拟向量。72 次故障全部返回降级卡片，真实模型和召回质量待测 |

> 补充边界：
> - 引用压测结果时注明机器、配置、负载模型和测量范围，未覆盖的指标保留 `TODO`。
> - **凭证全部为空占位**：`application-dev.yml` 里 Dify / FastGPT 的 `api-key` / `app-id` / `dataset-id` 均为空字符串，由使用者自行提供，仓库内不含任何真实凭证。
> - **前端为独立仓库**：`mall-app-web`（前台）、`mall-admin-web`（后台）不在本仓库内，改前需单独建分支；本仓库仅含后端与文档。

---

## 2. 系统架构图

```mermaid
graph TB
    FE["前台 mall-app-web：对话浮窗、推荐商品卡、秒杀专区"] -->|HTTP| PORTAL
    ADMINFE["后台 mall-admin-web：活动管理、文案按钮、对账看板"] -->|HTTP| ADMIN

    subgraph APP["应用层"]
        PORTAL["mall-portal 8085 C 端聚合"]
        ADMIN["mall-admin 8080 管理端"]
    end
    subgraph AIC["AI 能力层 新增模块"]
        AI["mall-ai 8083 网关 编排 混合检索 降级 日志"]
    end
    subgraph SRCH["检索层"]
        SEARCH["mall-search 8081 ES 关键词召回 MQ 异步同步"]
    end
    subgraph BASE["基础层 复用不改造"]
        COMMON["mall-common CommonResult 异常码 RedisKey MQ常量 Lua 注解切面 RedisService"]
        SECURITY["mall-security JWT 鉴权 复用不改"]
        MBG["mall-mbg 生成代码 只读依赖 禁止修改"]
    end
    subgraph EXT["外部 AI 服务 凭证待提供"]
        DIFY["Dify Agent 工作流与文案"]
        FASTGPT["FastGPT 售后知识库"]
        VDB["向量库 Dify 知识库 API 或 Milvus Qdrant 可选"]
    end
    subgraph MW["中间件"]
        REDIS["Redis 3.0.504 会话 限流 库存预扣 缓存"]
        MQ["RabbitMQ 3.13.7 削峰 死信 ES同步 日志"]
        MYSQL["MySQL 8.0.46 业务表与 6 张新增表"]
        ES["Elasticsearch 7.17.3 商品检索 无原生 knn"]
        MONGO["MongoDB 9.0.9 对话归档 可选"]
    end

    PORTAL -->|HTTP 内网调用| AI
    PORTAL -->|HTTP| SEARCH
    ADMIN -->|HTTP 内网调用| AI
    PORTAL --> COMMON
    ADMIN --> COMMON
    AI --> COMMON
    SEARCH --> COMMON
    PORTAL --> SECURITY
    ADMIN --> SECURITY
    AI --> MBG
    SEARCH --> MBG
    AI -->|8s 超时降级| DIFY
    AI -->|超时降级| FASTGPT
    AI --> VDB
    AI -->|关键词召回| SEARCH
    SEARCH --> ES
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

> 端口说明（本机实测）：`mall-admin` 8080、`mall-search` 8081、`mall-demo` 8082、`mall-ai` 8083、`mall-portal` 8085。设计文档 [`design-ab.md`](./design-ab.md) §8 曾把端口列为待确认项，实际无冲突。
> 规范化的类图与时序图见 [`class-diagram.mermaid`](./class-diagram.mermaid)、[`sequence-diagram.mermaid`](./sequence-diagram.mermaid)；整合讲解见 [`architecture.md`](./architecture.md)。

---

## 3. 技术栈

| 层次 | 技术 / 组件 | 版本（本机实测） | 在本次改造中的角色 |
|---|---|---|---|
| 运行时 | JDK | **17.0.21.1**（必须，不能用 21） | JDK 21 下 BouncyCastle JCE 验签失败导致登录 401，见 [`phase-0.md`](./phase-0.md) |
| 后端框架 | Spring Boot | 3.5.14 | `master` 分支基线，不降级、不改 `dev-v2` |
| 后端框架 | Spring Security + JWT | 沿用 | A/B 两线复用同一 `SecurityConfig`，无独立鉴权 |
| 后端框架 | Spring WebFlux WebClient | Boot BOM 管版本 | 调 Dify / FastGPT / 向量库 HTTP API，异步非阻塞 + 超时 |
| 持久层 | MyBatis / MyBatisGenerator | 沿用 | 新增表 Mapper 放各模块 `mapper` 包，**`mall-mbg` 禁止修改** |
| 连接池 / 文档 | Druid / SpringDoc | 沿用 | Swagger UI 与 `/v3/api-docs` |
| 数据库 | MySQL | 8.0.46 | 原业务表 + 6 张新增表 |
| 缓存 | Redis | **3.0.504** | 会话、限流、库存预扣、幂等 token、多级缓存；**因版本低不引入 Redisson**，锁用 `RedisService + Lua` 实现 |
| 消息 | RabbitMQ | 3.13.7 | 秒杀削峰、死信延迟关单、ES 同步、AI 日志异步落库；默认 vhost `/` + guest/guest |
| 检索 | Elasticsearch | **7.17.3** | 商品关键词检索；**无原生 knn**，向量召回不走 ES |
| 文档库 | MongoDB | 9.0.9 | 对话归档，可选，默认不用 |
| 对象存储 | MinIO | 沿用 | 原版能力，本次未改动 |
| AI 编排 | Dify / FastGPT | 外部服务 | Agent 工作流 / 文案 / 售后知识库；**凭证空占位，未接入真实实例** |
| 向量召回 | `VectorStoreClient` 抽象；mock 下用 `[MOCK]` 向量命中对同一候选池做语义重排，真实通道默认 Dify 知识库 API，外接 Milvus / Qdrant 为可选 | `已实现`（mock 通道与 RRF 融合）；真实 Provider 凭证与外接选型仍是待明确项 | 与 ES 关键词召回做 RRF 融合 |
| 前端 | `mall-app-web` uni-app + Vue | 独立仓库 | 对话浮窗、推荐商品卡、秒杀专区 |
| 前端 | `mall-admin-web` Vue + Element UI | 独立仓库 | 秒杀活动管理、对账看板、文案按钮 |
| 构建 | Maven（IDEA 内置 3.9.16） | 3.9.16 | 构建必须加 `-Ddocker.skip=true` |

> 前端框架版本以各自前端仓库 `package.json` 为准，本表不臆测具体版本。原版 README 声明的中间件版本（MySQL 5.7 / Redis 7.0 / MongoDB 5.0 / RabbitMQ 3.10.5）与本机实测不同，逐项对照见 [`readme-diff.md`](./readme-diff.md)。

---

## 4. A 线 / B 线能力矩阵

### 4.1 A 线：AI 智能电商

| 能力 | 关键实现 / 文件 | 状态 | 对外接口 |
|---|---|---|---|
| 统一 AI 网关 | `AiGateway`：限流、8s 超时闸门、异常与超时统一降级、`degraded` + `source` 标记、调用日志埋点 | `已实现` | 内部收口，业务 Service 不裸调 Provider |
| Provider 客户端 | `DifyClient` / `FastGPTClient` / `VectorStoreClient` | `已实现` | — |
| 健康检查 | `AiHealthController`，mock 下各 Provider 返回 `MOCK` | `已实现` | `GET /ai/health` |
| AI 商品文案 | `AiCopyService`，结果可编辑不自动覆盖 | `已实现` | `POST /ai/copy` |
| 调用日志 | `AiCallLogService`：MQ 异步落库，MQ 故障时同步落库兜底 | `已实现` | 表 `ai_call_log`（按 `module` 区分，A/B 共用一张表） |
| 无凭证演示 | `ai.provider.mock-mode=true`，客户端返回带 `[MOCK]` 标记的结构化数据，仍走同一套网关/降级/日志链路 | `已实现` | — |
| 智能导购编排 | `AiChatService` 意图识别 → 两路召回 → 结构化输出 schema 校验 → 会话落库；`AiChatResponse` 保留 `sessionId/answer/items/source/degraded` 并补 `provider/gatewaySource/searchSource/requestId` | `已实现` | `POST /ai/chat` |
| 会话与上下文追问 | 表 `ai_chat_session` / `ai_chat_message` 的 Mapper 与 Service，追问复用 `sessionId` 重排推荐 | `已实现` | `POST /ai/session/create`（`@RequestParam memberId`）、`GET /ai/session/{id}/messages` |
| 混合检索与 RRF 融合 | 关键词召回 top20 + 向量召回 top20 → `score = Σ 1/(k + rank_i)`，`k=60`，再按销量/库存轻量加权；结果带 `source(both/es/vector/keyword_search/empty_result)` | `已实现` | `GET /search/hybrid?keyword&topN=20&rrfK=60`、`POST /search/hybrid`；返回 `CommonResult<HybridSearchResult>`（含 `esCount/vectorCount/rrfK`，**不是** 设计文档写的 `List<HybridItem>`） |
| 关键词召回内部接口 | `mall-search` 增加 `recall(keyword, topN)`，返回精简 `RecallItemDTO` | `已实现` | `GET` 与 `POST /esProduct/recall`（POST 为按任务书补充） |
| C 端导购聚合 | `mall-portal` 用 RestTemplate 轻量转发到 `http://localhost:8083/ai/chat`（连接 2s / 读 8s），失败返回同构 `degraded=true` 降级响应；会话由 `mall-ai` 落库 | `已实现` | `POST /portal/ai/chat`，返回 `CommonResult<JsonNode>` |
| 检索反馈回写 | `ai_search_feedback` 表 + `AiFeedbackRequest{memberId, keyword, requestId, skuId, action, score}`，`action` 限 `view/cart/buy` | `已实现` | `POST /ai/feedback`（失败码 `10006` / `[A0006]`） |
| 降级链接入关键词搜索（三态） | 正常：`source=both`（或单路 `es` / `vector`）+ `degraded=false` + 真实 SKU（26/27/28/29/37）。一级降级：无关关键词 / 乱码 / `<script>` → `degraded=true` + `source=keyword_search`，`esCount=0` / `vectorCount=0`，兜底商品 `[MOCK] ...`（sku 1005/1008/1006）、**绝不标 `both`**。二级 `empty_result` 仅 `mock-mode=false` 且 ES/DB 全空时可达，mock 下运行时不可达（见 §9 已知限制） | `已实现` | `source` / `gatewaySource` 标记；`__provider_down__` 探针可触发 `AiGateway.chatFallback` |
| 前台 AI 浮窗 / 推荐卡片 / 导购页 | `AiChatFloat.vue`、`ProductCard.vue`、`useAiChat.ts`、`src/apis/ai.ts`、`src/pages/ai/assistant.vue`；首页浮窗与路由注册 | `已实现` | 前端独立仓库 `mall-app-web` |
| 帮助中心页面 | `src/pages/help/index.vue`（路由 `pages/help/index`） | `已实现`（页面） | 前端独立仓库 |
| 售后知识库问答 | 接入 FastGPT 并保留引用溯源（需知识库语料与凭证） | 规划中（需外部语料/凭证） | — |
| recall@10 评估脚本 | 纯 ES 基线 vs 混合检索的量化对比 | 待实测 | 前端 `src/pages/ai/assistant.vue` 召回来源**定性对比展示已实现**（无压测数字）；量化 recall@10 对比待真实压测，数值 `TODO`；面试讲清「能定性看、不能定量说」，见 [`performance-report.md`](./performance-report.md) |
| 后台文案按钮 | `AiCopyButton.vue`（T05），生成后可编辑、不自动保存、不覆盖人工内容，skuId 绑定当前编辑商品 | `已实现` | `POST /admin/ai/copy`；admin 转发层解包 mall-ai 的 `CommonResult` 避免双层嵌套 |

### 4.2 B 线：高并发秒杀中台

| 能力 | 关键实现 / 文件 | 状态 | 对外接口 |
|---|---|---|---|
| Redis Lua 原子预扣 | `seckill_deduct.lua`：读库存 → 判断 → 扣减 → 用户去重一次原子完成；返回码 `1 成功 / 0 库存不足 / -1 重复下单 / -2 库存未预热 / -3 参数非法` | `已实现` | 内部 Lua |
| 库存值归一化写回 | Lua 用 `SET KEYS[1] tostring(stock-count)` 而非 `DECRBY`，规避 Jackson 序列化带引号库存值导致的 `ERR value is not an integer or out of range` | `已实现`（缺陷修复） | — |
| 幂等双保险 | `@Idempotent` 切面 `SETNX EX` token（业务异常释放 token）+ `seckill_order.uk_activity_member(activity_id, member_id)` 唯一索引 + MQ 消费 `INSERT IGNORE` | `已实现` | — |
| 限流 | `@RateLimit` 切面 + `rate_limit.lua`，Redis 故障时 **fail-open** 放行并告警 | `已实现` | — |
| MQ 削峰 | 发布确认后返回「排队中」，`SeckillOrderConsumer` 异步落 `seckill_order`；明确未送达时原子回补并清除去重标记，状态未知时保留预扣 | `已实现` | `mall.seckill.exchange` / `mall.seckill.order.queue` |
| 活动 CRUD + 上架预热 | `SeckillActivityController` / `SeckillActivityService`，上架时把库存写入 `mall:seckill:stock:{activityId}` | `已实现` | `POST/PUT/GET /admin/seckill/activity*`、`POST /admin/seckill/activity/{id}/online` |
| C 端秒杀接口 | 下单、结果轮询、活动列表 | `已实现` | `POST /portal/seckill/order`、`GET /portal/seckill/result`、`GET /portal/seckill/activity/list` |
| 前端页面 | 秒杀专区（倒计时/排队态/结果轮询）、后台活动管理页 | `已实现` | 前端独立仓库 |
| 测试 | 全仓 **116 个测试全绿**（common 13 / demo 2 / search 7 / portal 33 / ai 61），0F/0E/0S；9 模块 BUILD SUCCESS；前端 `npx vite build --emptyOutDir false` EXIT=0（本机 safe-delete 守卫会拦截原样 `vite build` 删除 `dist/assets`，需带该参数，属环境约束、非项目问题）；admin-web `npx vue-tsc --build` 无类型错误 | `已实现` | 团队功能验收记录，**非性能压测指标** |
| 延迟关单 | 队列级 TTL（`x-message-ttl=900000`）+ DLX 死信回同一 exchange；`closeIfUnpaid` CAS 保证库存只回补 1 次，关单后不清除 seckillUser 标记（一人一单） | `已实现`（T05，QA 实测 10.3s 关单） | `mall.order.delay.exchange` / `mall.order.close.queue` |
| 定时对账 | `@Scheduled` 口径 `configuredStock - validOrderCount(status IN (1,2))`，正/负判 UNDERSOLD/OVERSOLD；portal 写 Redis `mall:seckill:reconcile:last`、admin 读；异常才写 1 条 `ai_call_log(module=reconcile)` | `已实现`（T05，QA 实测 redisStock=99/0 双路径） | `GET /admin/seckill/reconcile` |
| ES 异步同步 | mall-search 的 `EsSyncConsumer`：UPSERT→create / DELETE→delete，失败进 `mall.es.retry.queue`（TTL 30000）、超 3 次丢弃 | `已实现`（T05，QA 实测 found:true→delete→false） | `POST /admin/es/sync/product/{id}`；演示前 mall-search(8081) 须在线 |
| 热点 key 互斥锁 | Caffeine→Redis→互斥锁+DB 三级读；Redis/锁异常 fail-open 读 DB，锁不在 Lua 预扣路径上 | `已实现`（T05） | — |
| 后台对账看板 | `reconcile.vue`（路由 hidden，从活动管理页按钮进入） | `已实现`（T05） | 前端独立仓库 `mall-admin-web` |
| 集成压测与调优 | QPS / P95 / P99 / 错误率 / 超卖数 / recall@10 | 部分实测 | [秒杀突发复测](phase-7.1.md)，其余验收目标见 [压测报告](performance-report.md) |

### 4.3 公共底座（T01，全部 `已实现`）

统一 `mall:` key 前缀的 `RedisKey`、`MqConstant`、`AiErrorCode`（字母业务码 `A0001/S0001` + 数字传输码 `10001+/20001+`）、`@RateLimit` / `@Idempotent` 注解与切面、`seckill_deduct.lua` / `rate_limit.lua`、`RedisService` 扩展（`executeLua` / `setNxEx` / `acquireLock` / `releaseLock`）、6 张新增表 DDL。

---

## 5. 文档导览

| 文档 | 内容 | 适合谁看 |
|---|---|---|
| [`portfolio.md`](./portfolio.md) | 本文：项目定位、架构图、技术栈、能力矩阵、演示与截图占位 | 所有人，先看这篇 |
| [`architecture.md`](./architecture.md) | 整合版架构：模块关系、数据流、**每一条设计权衡的「为什么」**、与设计文档的差异 | 面试前深读 |
| [`demo-script.md`](./demo-script.md) | 3 分钟演示分镜脚本：操作路径 / 预期返回 / 讲解词 / 可观测点 | 现场演示、录屏 |
| [`readme-diff.md`](./readme-diff.md) | 原版 mall vs 改造后对照表，可直接贴进 README | 写 README / 项目介绍 |
| [`performance-report.md`](./performance-report.md) | 性能指标、测量范围与未覆盖项 | [T07 实测](phase-7.md) 与 [T07.1 复测](phase-7.1.md) |
| [`design-ab.md`](./design-ab.md) | 详细设计主文档：约 60 个文件清单、6 张表 DDL、12 个接口、2 张时序图、T01~T05 分解、共享知识 | 技术核对的唯一基准 |
| [`class-diagram.mermaid`](./class-diagram.mermaid) | 数据模型 + 服务类关系类图 | 架构讲解 |
| [`sequence-diagram.mermaid`](./sequence-diagram.mermaid) | AI 导购（含降级分支）、秒杀下单（含幂等与对账）时序图 | 架构讲解 |
| [`environment.md`](./environment.md) | 本机中间件安装位置、版本、启动命令、特殊配置 | 本地复现 |
| [`phase-0.md`](./phase-0.md) | 环境搭建记录与踩坑（JDK 17、docker.skip、密码、清缓存等） | 本地复现排错 |

---

## 6. 本地启动与演示方式

### 6.1 前置条件

1. **JDK 17**：`E:\develop\jdk-17.0.21.1+2`。**不能用系统默认的 JDK 21**，否则 BCrypt / BouncyCastle 验签失败、登录报 401。
2. **中间件**：MySQL 8.0.46（3306，root / $MALL_DB_PASSWORD）、Redis 3.0.504（6379，无密码）、ES 7.17.3（9200，需 `xpack.ml.enabled: false`）、RabbitMQ 3.13.7（5672，vhost `/` + guest/guest）。MongoDB 9.0.9 可选。启动命令见 [`environment.md`](./environment.md)。
3. **导入 SQL**：原版 `document/sql/mall.sql` + 新增 `document/sql/ai_ddl.sql` + `document/sql/seckill_ddl.sql`（共 6 张新表）。
4. 开发环境 JDBC 已带 `allowPublicKeyRetrieval=true`。修改登录信息后仅检查对应账号缓存，保留共享 Redis 中的库存和幂等数据。

### 6.2 编译与启动

```bash
# 必须用 JDK 17，且加 -Ddocker.skip=true（父 pom 硬编码了 docker.host）
set JAVA_HOME=E:\develop\jdk-17.0.21.1+2
mvn clean install -DskipTests -Ddocker.skip=true

# 按需启动各模块（端口互不冲突）
java -jar mall-admin/target/mall-admin-1.0-SNAPSHOT.jar   # 8080 后台（该产物名已在 phase-0.md 验证）
java -jar mall-search/target/JAR_NAME.jar                 # 8081 检索
java -jar mall-ai/target/JAR_NAME.jar                     # 8083 AI 网关
java -jar mall-portal/target/JAR_NAME.jar                 # 8085 C 端
```

> `JAR_NAME` 为占位符，请替换为各模块 `target/` 下实际的构建产物文件名（本机当前尚无已构建 jar）。后台测试账号 `admin / 123456`。Swagger UI：`http://localhost:8080/swagger-ui.html`、`http://localhost:8083/swagger-ui.html`。

### 6.3 三种演示方式

| 方式 | 适用 | 说明 |
|---|---|---|
| **A. 接口直调（推荐，当前仓库即可复现）** | 本地 / 面试现场 | 用 Swagger UI 或 curl 依次调 `/admin/seckill/activity*` → `/portal/seckill/order` → `/portal/seckill/result` → `/ai/chat`（含追问）→ `/search/hybrid` → `mock-mode` 下演示降级（无关关键词 / `__provider_down__` 探针）→ `/admin/ai/copy`，每一步的可观测点见 [`demo-script.md`](./demo-script.md)。**AI 导购链路只需 MySQL + Redis + RabbitMQ + `mall-ai`(8083)**，关键词通道走 `pms_product` DB 兜底，不强依赖 ES |
| **B. 前端页面** | 录屏 / 作品集 | 需切到独立仓库 `mall-admin-web` / `mall-app-web`。T04 已产出秒杀活动管理页与秒杀专区页；T03 已产出「AI 智能导购页」「帮助中心页」、AI 浮窗、推荐商品卡，并通过 `.env` 的 `VITE_AI_API_BASE_URL=http://localhost:8083` 连 `mall-ai` |
| **C. 3 分钟脚本** | 面试讲解 | 7 个分镜与 T05 进阶演示见 [演示脚本](demo-script.md)。讨论性能时注明 [复测范围与限制](phase-7.1.md) |

### 6.4 mock-mode 说明（关键）

`mall-ai/src/main/resources/application-dev.yml`：

```yaml
# 节选自 mall-ai/src/main/resources/application-dev.yml；下方行末注释为本文档附加的说明，字段与值均与配置文件一致
ai:
  provider:
    mock-mode: true
  dify:
    base-url: http://localhost:8000/v1   # 占位地址，非真实实例
    api-key: ""
    app-id: ""
    dataset-id: ""
    timeout-ms: 8000
  fastgpt:
    base-url: http://localhost:3000/api  # 占位地址，非真实实例
    api-key: ""
    app-id: ""
    timeout-ms: 8000
  timeout:
    gateway-ms: 8000
    connect-ms: 2000
  rate-limit:
    limit: 10
    window: 60
```

所有 `api-key` / `app-id` / `dataset-id` 均为空字符串占位，`base-url` 为本机占位地址；仓库内不含任何真实凭证。

- `mock-mode=true` 时 `DifyClient` / `FastGPTClient` 直接返回带 `[MOCK]` 标记的结构化数据，**不发起真实 HTTP 请求**，但仍完整经过网关的限流 → 8s 超时闸门 → 降级判定 → `ai_call_log` 日志链路。
- 因此**无需任何真实 API Key** 就能演示 AI 全链路；拿到真实凭证后填入 `api-key` / `app-id` 并把 `mock-mode` 改为 `false` 即切换真实调用。
- **`mock-mode=true` 下即可演示两种降级**：无关关键词 / 乱码 / `<script>` 触发召回侧 `degraded=true` + `source=keyword_search`；`POST /ai/chat {"question":"手机 __provider_down__"}` 触发 Provider 侧 `AiGateway.chatFallback`（`ai_call_log` 记 `module=chat, success=0, fallback=1, error_msg="AI返回内容为空"`）。无需改配置、无需凭证、不发 HTTP。
- 把 `mock-mode` 改为 `false` 而保持凭证为空，是**第二种方式（真实异常，非唯一方式）**，用于演示「AI 挂了交易链路不受影响」，详细步骤见 [`demo-script.md`](./demo-script.md) 分镜 6。
- **边界**：二级降级 `empty_result` 在 `mock-mode` 下运行时不可达，仅 `mock-mode=false` 且 ES/DB 全空时可达；**面试不要声称 mock 下能看到 `empty_result`**（见 §9 已知限制与 [`architecture.md`](./architecture.md) §7.1）。

---

## 7. 截图 / 录屏占位清单

> 以下均为**待产出占位**，当前仓库不含任何截图或录屏文件。产出后把文件名填进「文件」列，并在 README 二次开发章节引用。

| 编号 | 内容 | 对应演示步骤 | 建议文件 | 状态 |
|---|---|---|---|---|
| S01 | 后台 Swagger UI：创建秒杀活动返回 `activityId` | 分镜 1 | `docs/assets/s01-create-activity.png` | `TODO 待产出` |
| S02 | Redis 中 `mall:seckill:stock:{activityId}` 预热后的值 | 分镜 1 | `docs/assets/s02-stock-warmup.png` | `TODO 待产出` |
| S03 | C 端下单返回「排队中」与 `0L` | 分镜 2 | `docs/assets/s03-seckill-order.png` | `TODO 待产出` |
| S04 | RabbitMQ 管理台 `mall.seckill.order.queue` 消息入队 / 消费 | 分镜 2 | `docs/assets/s04-mq-queue.png` | `TODO 待产出` |
| S05 | `/portal/seckill/result` 从「排队中」变为「待支付」 | 分镜 3 | `docs/assets/s05-order-result.png` | `TODO 待产出` |
| S06 | `seckill_order` 表新增一行（`status=1`） | 分镜 3 | `docs/assets/s06-db-order.png` | `TODO 待产出` |
| S07 | `/ai/chat` 返回商品卡与 `source=both`，追问「再便宜点」后顺序重排 | 分镜 4 | `docs/assets/s07-ai-chat.png` | `TODO 待产出` |
| S08 | `/search/hybrid` 结果带 `source` / `esCount` / `vectorCount` / `rrfK` | 分镜 5 | `docs/assets/s08-hybrid-source.png` | `TODO 待产出` |
| S09 | mock-mode 下无关关键词触发 `degraded=true, source=keyword_search` 与 `__provider_down__` 探针降级（对照 `/ai/copy` 的 `empty_result`） | 分镜 6 | `docs/assets/s09-degraded.png` | `TODO 待产出` |
| S10 | `ai_call_log` 中 `module=chat/copy`、`success=0, fallback=1` 的降级记录 | 分镜 6 | `docs/assets/s10-ai-call-log.png` | `TODO 待产出` |
| S11 | `/ai/copy` mock 返回 `[MOCK]` 文案且 `editable=true` | 分镜 7 | `docs/assets/s11-ai-copy.png` | `TODO 待产出` |
| S12 | 3 分钟完整演示录屏 / GIF | 全部分镜 | `docs/assets/demo-3min.mp4` | `TODO 待产出` |
| S13 | 前台「AI 智能导购页」`src/pages/ai/assistant.vue` 与对话浮窗 | 分镜 4 | `docs/assets/s13-ai-assistant-page.png` | `TODO 待产出` |
| S14 | 帮助中心页 `src/pages/help/index.vue` | 旁白 | `docs/assets/s14-help-page.png` | `TODO 待产出` |
| S15 | 会话历史 `GET /ai/session/{id}/messages` 的 `skuIds` 变化 | 分镜 4 | `docs/assets/s15-session-messages.png` | `TODO 待产出` |
| S16 | `POST /ai/feedback` 回写 `ai_search_feedback` 表 | 分镜 5 | `docs/assets/s16-feedback.png` | `TODO 待产出` |

---

## 8. 红线提醒

- T01 / T02 / T03 / T04 / **T05（延迟关单、对账、ES 同步、热点锁、后台看板与文案按钮）全部已实现**，五个阶段闭环；可以如实写成已上线成果。
- **不要**填写任何压测数字，除非来自 [`performance-report.md`](./performance-report.md) 的实测结果；`116` 是团队功能验收测试数，**不是性能压测指标**。
- **不要**编造或展示任何 API Key / 应用 ID / 知识库 ID；仓库内只有空占位。
- **不要**引用不存在的接口；接口清单以 [`design-ab.md`](./design-ab.md) §3.2 **加 T03 实际落地口径**为准（见 [`architecture.md`](./architecture.md) §7 差异表：新增 `POST /search/hybrid`、`POST /esProduct/recall`、`POST /ai/feedback`、`/ai/session/create`，且 `/search/hybrid` 返回 `HybridSearchResult` 而非 `List<HybridItem>`）。
- **不要**声称 `mock-mode` 下能看到 `empty_result` 兜底；该分支在当前运行时不可达（见 §9 与 [`architecture.md`](./architecture.md) §7.1）。

---

## 9. 已知限制与后续处理

保留 T05 的 QA 记录。第 5 条已按 T06 实现更新，详见 [T06 说明](phase-6.md)。

| # | 事项 | 现状 / 影响 |
|---|---|---|
| 1 | `mock-mode` 下 `empty_result` 不可达 | 仅 `mock-mode=false` 且 ES/DB 全空时可达；QA 用 8 keyword × 10 topN = 80 组探测，0 次命中；根因 `DemoProductCatalog.java:32` 的 size 恒 ≥1、`KeywordRecallClient.fallbackHits()` 恒返回演示池。生产路径由 `HybridSearchDegradationTest` 以 mockMode=false + 不可达 baseUrl 覆盖通过 |
| 2 | `src/apis/ai.ts:93` `AI_BUSINESS_CODE` 常量定义后 0 引用 | 实际判定靠 `AiApiError.business`，属无害死代码 |
| 3 | `src/apis/ai.ts:192-198` `aiFeedbackAPI` catch 无差别 `return false` | `10005` 不展示到 UI，属 best-effort 设计 |
| 4 | `--emptyOutDir false` 让 `dist/assets` 新旧 chunk 并存 | 本机 safe-delete 守卫所致，非代码问题；发布前可手动清理 |
| 5 | T06 文案服务鉴权 | admin 与 mall-ai 需配置同一非空 `MALL_AI_COPY_KEY`。内部接口校验 `X-Mall-Copy-Key`，缺失或错误时拒绝生成。8083 仅供受信网络访问。 |
| 6 | 对账 / ES 同步演示前置条件 | 演示前需确保 `mall-search`(8081) 与 `mall-portal`(8085) 在线，否则 MQ 消息只堆积不消费（QA 实测） |
