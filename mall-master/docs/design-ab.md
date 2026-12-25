# A+B 组合详细系统设计 —— AI 智能电商 + 高并发秒杀中台

> 版本：v1.0 ｜ 作者：架构师 高见远 ｜ 分支：`master`（Spring Boot 3.5.14 / JDK 17）
> 定位：本文是工程师实施的**直接依据**，覆盖总体架构、文件清单、DDL、接口、时序、任务分解、依赖与共享约定。
> 组合关系：**A 线（AI 智能电商）**负责"AI 网关 + 智能导购 + 混合检索 + 知识库/文案"；**B 线（秒杀中台）**负责"Redis Lua 原子预扣 + RabbitMQ 削峰 + 延迟关单 + 多级缓存 + 对账"。两线共享同一套 JWT / Redis / MQ / 日志表 / 降级约定，避免重复建设。

---

## 1. 总体架构

### 1.1 模块关系图

```mermaid
graph TB
    FE[前端 mall-app-web<br/>对话浮窗/商品卡/秒杀专区] -->|HTTP| PORTAL
    ADMINFE[后台 mall-admin-web<br/>活动管理/对账看板/文案按钮] -->|HTTP| ADMIN

    subgraph 应用层
        PORTAL[mall-portal<br/>C端聚合: /portal/ai/*<br/>/portal/seckill/*]
        ADMIN[mall-admin<br/>管理端: /admin/seckill/*<br/>文案入口]
    end

    subgraph AI能力层
        AI[mall-ai 新增<br/>AI网关/导购编排/混合检索<br/>降级/调用日志]
    end

    subgraph 检索层
        SEARCH[mall-search<br/>ES关键词召回<br/>MQ消费异步更新ES]
    end

    subgraph 基础层
        COMMON[mall-common<br/>CommonResult/异常码/RedisKey/MQ常量<br/>Lua脚本/幂等&限流注解/RedisService]
        SECURITY[mall-security<br/>JWT鉴权 复用]
        MBG[mall-mbg<br/>生成代码 只读依赖 禁改]
    end

    subgraph 外部依赖
        DIFY[(Dify<br/>Agent工作流/文案)]
        FASTGPT[(FastGPT<br/>售后知识库)]
        VDB[(向量库<br/>Dify知识库API<br/>或Milvus可选)]
    end

    subgraph 中间件
        REDIS[(Redis 3.0.504<br/>会话/限流/库存预扣/缓存)]
        MQ[(RabbitMQ 3.13.7<br/>削峰/死信关单/ES同步)]
        MYSQL[(MySQL 8.0.46<br/>业务表+新增表)]
        ES[(ES 7.17.3<br/>商品检索)]
        MONGO[(MongoDB 9.0.9<br/>可选:对话归档)]
    end

    PORTAL -->|HTTP| AI
    PORTAL -->|HTTP| SEARCH
    ADMIN -->|HTTP| AI
    PORTAL & ADMIN & AI & SEARCH --> COMMON
    PORTAL & ADMIN --> SECURITY
    AI & SEARCH & PORTAL & ADMIN --> MBG
    AI -->|超时降级| DIFY
    AI -->|超时降级| FASTGPT
    AI --> VDB
    AI -->|HTTP关键词召回| SEARCH
    SEARCH --> ES
    AI & SEARCH & PORTAL --> REDIS
    AI & SEARCH & PORTAL --> MQ
    ADMIN & PORTAL & AI --> MYSQL
    AI -.可选.-> MONGO
    MQ -->|异步落库/关单/同步| MYSQL
```

### 1.2 各模块职责与新增包结构

| 模块 | 既有职责 | 本次新增职责 | 新增包结构（`com.macro.mall.*`） |
|---|---|---|---|
| **mall-ai**（新建） | — | AI 统一网关、智能导购编排、混合检索 RRF 融合、AI 文案、调用日志与降级 | `ai.client`（Dify/FastGPT/VectorStore 客户端）、`ai.gateway`（AiGateway 降级限流）、`ai.controller`、`ai.service` + `ai.service.impl`、`ai.domain`（DTO/VO）、`ai.config`、`ai.enums` |
| **mall-search** | ES 商品检索 `/esProduct/*` | 供 AI 调用的关键词召回内部接口；MQ 消费异步更新 ES 索引 | `search.service.impl` 增补、`search.mq`（EsSyncConsumer）、`search.domain`（HybridItem） |
| **mall-portal** | C 端商品/订单 | 智能导购与会话聚合接口、秒杀下单/查询接口、MQ 消费落库与关单 | `portal.controller`（AiPortalController/SeckillController）、`portal.service` + `impl`、`portal.mq`（SeckillOrderConsumer/OrderCloseConsumer）、`portal.domain` |
| **mall-admin** | 后台管理 | 秒杀活动 CRUD/上下架、对账看板、AI 文案生成入口 | `admin.controller`（SeckillActivityController/AiCopyController）、`admin.service` + `impl`、`admin.domain` |
| **mall-common** | 通用工具/RedisService | 全局异常码、Redis Key 常量、MQ 常量、Lua 脚本加载器、幂等/限流注解与切面、调用日志落库能力 | `common.constant`（RedisKey/MqConstant/AiErrorCode/SeckillErrorCode）、`common.annotation` + `common.aspect`（Idempotent/RateLimit）、`common.redis`（LuaScriptLoader）、`common.api`（增强 CommonResult） |
| mall-security | SpringSecurity+JWT | **不改**，复用其 JWT 鉴权 | — |
| mall-mbg | 生成代码 | **禁止修改**，仅作为只读依赖被各模块引用 | — |

### 1.3 两线如何复用基础设施（关键：避免重复建设）

| 基础设施 | A 线用法 | B 线用法 | 统一约定 |
|---|---|---|---|
| **JWT 鉴权** | `/ai/chat`、`/search/hybrid` 复用 mall-security 用户态 | `/portal/seckill` 同样鉴权 | 全部走同一 `SecurityConfig`，无独立鉴权逻辑 |
| **Redis** | 会话缓存、用户级限流、调用结果短缓存 | 库存预扣、幂等 token、限流、多级缓存、分布式锁 | 统一 key 前缀 `mall:{模块}:`，见 §7.4 |
| **RabbitMQ** | AI 调用日志异步落库、对话归档（可选） | 秒杀削峰、死信延迟关单、ES 同步 | 统一 exchange/queue/routingKey，见 §7.5 |
| **调用/操作日志表** | `ai_call_log` 记录每次 AI 调用 | 秒杀关键节点复用同一埋点风格写 `ai_call_log(module=seckill)` | 一张表按 `module` 字段区分，不建多张日志表 |
| **限流/幂等组件** | AI 网关用户级限流（`@RateLimit`） | 下单接口幂等（`@Idempotent`）+ 限流 | 同一套注解与切面（mall-common），配置不同 key 维度 |
| **统一返回/异常** | 全部 `CommonResult` + 统一异常码 | 同左 | 见 §7.1 / §7.2 |
| **降级策略** | AI 超时→关键词搜索/默认推荐 | MQ 积压→同步限流返回"排队中"；Redis 故障→熔断拒绝 | 统一"核心交易链路不可被增强能力拖垮"原则 |

---

## 2. 文件清单（工程师实施清单）

> 路径相对于 `mall-master`。标注【新增】/【修改】。所有新包以 `com.macro.mall` 为根。

### 2.1 根工程与构建

| 文件 | 状态 | 作用 |
|---|---|---|
| `pom.xml` | 修改 | `<modules>` 增加 `<module>mall-ai</module>`；`<properties>` 增加 `mall-ai.version`、`redisson.version`(可选)、`dify.version`(无则用HTTP)；`<dependencyManagement>` 增加 mall-ai 声明 |
| `document/sql/ai_ddl.sql` | 新增 | AI 线 4 张表 DDL（ai_call_log / ai_chat_session / ai_chat_message / ai_search_feedback） |
| `document/sql/seckill_ddl.sql` | 新增 | 秒杀线 2 张表 DDL（seckill_activity / seckill_order） |

### 2.2 mall-common（公共底座）

| 文件 | 状态 | 作用 |
|---|---|---|
| `common/src/main/java/com/macro/mall/common/constant/RedisKey.java` | 新增 | Redis key 前缀与模板常量（会话/限流/库存/幂等/缓存） |
| `common/src/main/java/com/macro/mall/common/constant/MqConstant.java` | 新增 | exchange/queue/routingKey 常量 |
| `common/src/main/java/com/macro/mall/common/constant/AiErrorCode.java` | 新增 | AI 与秒杀统一异常码枚举 |
| `common/src/main/java/com/macro/mall/common/annotation/RateLimit.java` | 新增 | 限流注解（维度/阈值/时间窗） |
| `common/src/main/java/com/macro/mall/common/annotation/Idempotent.java` | 新增 | 幂等注解（token key/过期时间） |
| `common/src/main/java/com/macro/mall/common/aspect/RateLimitAspect.java` | 新增 | 基于 Redis Lua 的限流切面 |
| `common/src/main/java/com/macro/mall/common/aspect/IdempotentAspect.java` | 新增 | 基于 Redis SETNX 的幂等切面 |
| `common/src/main/java/com/macro/mall/common/redis/LuaScriptLoader.java` | 新增 | 加载并缓存 Lua 脚本（库存扣减/限流/锁） |
| `common/src/main/resources/lua/seckill_deduct.lua` | 新增 | 原子"读库存→判断→扣减→用户去重"脚本 |
| `common/src/main/resources/lua/rate_limit.lua` | 新增 | 滑动窗口/固定窗口限流脚本 |
| `common/src/main/java/com/macro/mall/common/service/RedisService.java` | 修改 | 增补 `executeLua`、`setNxEx`、`acquireLock/releaseLock` 方法（保持向后兼容） |

### 2.3 mall-ai（新建模块）

| 文件 | 状态 | 作用 |
|---|---|---|
| `mall-ai/pom.xml` | 新增 | 依赖 mall-common / mall-mbg / mall-security、WebClient、Jackson、可选 Redisson |
| `mall-ai/src/main/java/com/macro/mall/ai/MallAiApplication.java` | 新增 | 启动类（`@SpringBootApplication`，扫描 `com.macro.mall`） |
| `mall-ai/src/main/resources/application.yml` | 新增 | 端口 8083、注册中心不适用、数据源/Redis/MQ/ES 配置 |
| `mall-ai/src/main/resources/application-dev.yml` | 新增 | 本机中间件地址（MySQL/Redis/ES/RabbitMQ/Dify/FastGPT） |
| `ai/config/AiProperties.java` | 新增 | Dify/FastGPT/向量库地址、密钥、超时、限流阈值配置绑定 |
| `ai/config/WebClientConfig.java` | 新增 | 带超时/连接池的 WebClient Bean |
| `ai/client/DifyClient.java` | 新增 | Dify workflow/chat-messages/completions API 封装（超时+异常） |
| `ai/client/FastGPTClient.java` | 新增 | FastGPT 知识库检索 API 封装 |
| `ai/client/VectorStoreClient.java` | 新增 | 向量召回接口（默认走 Dify 知识库 API，预留 Milvus 实现） |
| `ai/gateway/AiGateway.java` | 新增 | 统一入口：鉴权透传、限流、超时、降级 fallback、调用日志埋点 |
| `ai/service/AiChatService.java` + `impl/AiChatServiceImpl.java` | 新增 | 智能导购编排：意图识别→工具调用→结构化输出→会话落库 |
| `ai/service/HybridSearchService.java` + `impl/HybridSearchServiceImpl.java` | 新增 | 关键词召回(调mall-search)+向量召回→RRF融合→加权 |
| `ai/service/AiCopyService.java` + `impl/AiCopyServiceImpl.java` | 新增 | 商品标题/详情/导购话术生成（结果可编辑不覆盖） |
| `ai/service/AiCallLogService.java` + `impl/AiCallLogServiceImpl.java` | 新增 | 调用日志落库 + MQ 异步落库消费 |
| `ai/mq/AiCallLogConsumer.java` | 新增 | 消费 AI 调用日志消息异步入库 |
| `ai/controller/AiChatController.java` | 新增 | `/ai/chat`、`/ai/session/**` |
| `ai/controller/AiSearchController.java` | 新增 | `/search/hybrid` |
| `ai/controller/AiCopyController.java` | 新增 | `/ai/copy` |
| `ai/controller/AiHealthController.java` | 新增 | `/ai/health` Provider 连通状态 |
| `ai/domain/AiChatRequest.java`、`AiChatResponse.java`、`RecommendItemDTO.java` | 新增 | 导购入参/出参/推荐项 |
| `ai/domain/HybridSearchResult.java`、`HybridItem.java` | 新增 | 混合检索结果（带 source/recall 来源） |
| `ai/domain/AiCopyRequest.java`、`AiCopyResponse.java` | 新增 | 文案生成入参/出参 |
| `ai/enums/ProviderEnum.java`、`FallbackEnum.java` | 新增 | Provider 与降级策略枚举 |
| `ai/mapper/AiCallLogMapper.java`、`AiChatSessionMapper.java`、`AiChatMessageMapper.java`、`AiSearchFeedbackMapper.java` | 新增 | 新增表 Mapper（不进 mall-mbg） |

### 2.4 mall-search（修改）

| 文件 | 状态 | 作用 |
|---|---|---|
| `search/src/main/java/com/macro/mall/search/controller/EsProductController.java` | 修改 | 增加内部关键词召回接口 `/esProduct/recall`（供 mall-ai 调用，返回精简字段） |
| `search/src/main/java/com/macro/mall/search/service/EsProductService.java` | 修改 | 增加 `recall(keyword, topN)` 方法 |
| `search/src/main/java/com/macro/mall/search/service/impl/EsProductServiceImpl.java` | 修改 | 实现 `recall`，取 topN 轻量结果 |
| `search/src/main/java/com/macro/mall/search/mq/EsSyncConsumer.java` | 新增 | 消费商品上下架/订单状态变更 MQ，异步更新 ES 索引，失败进重试 |
| `search/src/main/java/com/macro/mall/search/config/SearchMqConfig.java` | 新增 | 队列/交换机绑定配置 |

### 2.5 mall-portal（修改）

| 文件 | 状态 | 作用 |
|---|---|---|
| `portal/src/main/java/com/macro/mall/portal/controller/AiPortalController.java` | 新增 | C 端导购对话与会话接口 `/portal/ai/**`（透传 mall-ai + 会话落库） |
| `portal/src/main/java/com/macro/mall/portal/controller/SeckillController.java` | 新增 | `/portal/seckill/**` 秒杀下单、结果查询、活动列表 |
| `portal/src/main/java/com/macro/mall/portal/service/SeckillService.java` + `impl/SeckillServiceImpl.java` | 新增 | 秒杀核心：预热校验、Lua 预扣、发 MQ、幂等、查单 |
| `portal/src/main/java/com/macro/mall/portal/service/SeckillCacheService.java` + `impl` | 新增 | 商品详情多级缓存（Caffeine+Redis）+ 热点 key 互斥锁 |
| `portal/src/main/java/com/macro/mall/portal/mq/SeckillOrderConsumer.java` | 新增 | 消费秒杀下单消息，异步落 `seckill_order` + 真实订单 |
| `portal/src/main/java/com/macro/mall/portal/mq/OrderCloseConsumer.java` | 新增 | 消费死信延迟消息，超时未支付关单并回补库存 |
| `portal/src/main/java/com/macro/mall/portal/mq/ReconcileJob.java` | 新增 | 定时对账 Redis 预扣 vs MySQL 库存，差异记录告警 |
| `portal/src/main/java/com/macro/mall/portal/config/SeckillMqConfig.java` | 新增 | 秒杀交换机/延迟队列/死信队列绑定 |
| `portal/src/main/java/com/macro/mall/portal/domain/SeckillOrderMessage.java` | 新增 | MQ 消息体 |
| `portal/src/main/java/com/macro/mall/portal/mapper/SeckillActivityMapper.java`、`SeckillOrderMapper.java` | 新增 | 秒杀表 Mapper |
| `portal/src/main/resources/application-dev.yml` | 修改 | 增加 seckill 开关、MQ 地址、缓存配置 |

### 2.6 mall-admin（修改）

| 文件 | 状态 | 作用 |
|---|---|---|
| `admin/src/main/java/com/macro/mall/admin/controller/SeckillActivityController.java` | 新增 | `/admin/seckill/activity/**` CRUD、上下架、库存预热 |
| `admin/src/main/java/com/macro/mall/admin/service/SeckillActivityService.java` + `impl/SeckillActivityServiceImpl.java` | 新增 | 活动管理逻辑、库存预热到 Redis、时间校验 |
| `admin/src/main/java/com/macro/mall/admin/controller/ReconcileController.java` | 新增 | `/admin/seckill/reconcile` 对账结果查询 |
| `admin/src/main/java/com/macro/mall/admin/controller/AiCopyAdminController.java` | 新增 | `/admin/ai/copy` 商品文案生成入口 |
| `admin/src/main/java/com/macro/mall/admin/mapper/SeckillActivityMapper.java` | 新增 | 活动表 Mapper |

### 2.7 前端（独立仓库，改前先 branch）

| 文件（仓库相对路径） | 状态 | 作用 |
|---|---|---|
| `mall-app-web/src/components/AiChatFloat.vue` | 新增 | 对话浮窗，消息内商品渲染为可点击卡片 |
| `mall-app-web/src/components/ProductCard.vue` | 新增 | 推荐商品卡（跳详情/加购） |
| `mall-app-web/src/pages/ai/assistant.vue` | 新增 | 导购对话页 |
| `mall-app-web/src/pages/seckill/index.vue` | 新增 | 秒杀专区（倒计时/排队态/结果轮询） |
| `mall-app-web/src/api/ai.js`、`seckill.js` | 新增 | 前端 API 封装 |
| `mall-app-web/src/pages/help/index.vue` | 修改 | 帮助中心接入 FastGPT 知识库（iframe/API）保留引用溯源 |
| `mall-admin-web/src/views/seckill/activity.vue` | 新增 | 秒杀活动管理页 |
| `mall-admin-web/src/views/seckill/reconcile.vue` | 新增 | 对账看板 |
| `mall-admin-web/src/components/AiCopyButton.vue` | 新增 | 商品编辑页文案生成按钮 |

---

## 3. 数据结构与接口

### 3.1 新增表 DDL

```sql
-- ===================== A 线：AI =====================
CREATE TABLE `ai_call_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `module` VARCHAR(32) NOT NULL COMMENT '模块: chat/copy/search/reconcile/seckill',
  `provider` VARCHAR(32) DEFAULT NULL COMMENT 'dify/fast gpt/local',
  `api_path` VARCHAR(128) DEFAULT NULL,
  `cost_ms` INT DEFAULT NULL,
  `tokens` INT DEFAULT NULL,
  `success` TINYINT(1) NOT NULL DEFAULT 0,
  `fallback` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否触发降级',
  `error_msg` VARCHAR(512) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_module_created` (`module`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI调用日志(按module区分,两线共用)';

CREATE TABLE `ai_chat_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `member_id` BIGINT NOT NULL,
  `title` VARCHAR(128) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_member` (`member_id`,`updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI导购会话';

CREATE TABLE `ai_chat_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `session_id` BIGINT NOT NULL,
  `role` VARCHAR(16) NOT NULL COMMENT 'user/assistant/system',
  `content` TEXT,
  `sku_ids` VARCHAR(512) DEFAULT NULL COMMENT '推荐SKU列表,JSON数组',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_session` (`session_id`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI导购消息';

CREATE TABLE `ai_search_feedback` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `member_id` BIGINT DEFAULT NULL,
  `keyword` VARCHAR(128) DEFAULT NULL,
  `request_id` VARCHAR(64) DEFAULT NULL COMMENT '关联一次检索用于评估',
  `sku_id` BIGINT DEFAULT NULL,
  `action` VARCHAR(16) NOT NULL COMMENT 'view/cart/buy',
  `score` DECIMAL(4,3) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_request` (`request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='检索反馈(用于recall评估)';

-- ===================== B 线：秒杀 =====================
CREATE TABLE `seckill_activity` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `sku_id` BIGINT NOT NULL,
  `seckill_price` DECIMAL(10,2) NOT NULL,
  `stock` INT NOT NULL COMMENT '秒杀库存',
  `start_time` DATETIME NOT NULL,
  `end_time` DATETIME NOT NULL,
  `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0未开始 1进行中 2已结束 3已下架',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_sku_time` (`sku_id`,`start_time`,`end_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀活动';

CREATE TABLE `seckill_order` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `activity_id` BIGINT NOT NULL,
  `member_id` BIGINT NOT NULL,
  `sku_id` BIGINT NOT NULL,
  `order_no` VARCHAR(64) NOT NULL,
  `seckill_price` DECIMAL(10,2) NOT NULL,
  `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0排队中 1待支付 2已支付 3已关闭 4失败',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `paid_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_activity_member` (`activity_id`,`member_id`) COMMENT '一人一单幂等',
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_status_created` (`status`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀订单';
```

### 3.2 核心接口定义

> 全部返回 `CommonResult<T>`；C 端经 `mall-portal` 聚合，AI 能力也可直连 `mall-ai`（内网）。

| 接口 | 方法 | 入参 | 出参 | 说明 |
|---|---|---|---|---|
| `/ai/chat` | POST | `AiChatRequest{sessionId?, question, topN=3}` | `AiChatResponse{sessionId, answer, items:[RecommendItemDTO{skuId,reason,score}], source, degraded}` | 智能导购，含降级标记 |
| `/ai/session/create` | POST | `memberId` | `sessionId` | 新建会话 |
| `/ai/session/{id}/messages` | GET | sessionId | `List<AiChatMessage>` | 历史消息 |
| `/ai/copy` | POST | `AiCopyRequest{skuId, type(title/detail/script)}` | `AiCopyResponse{text, provider}` | 文案生成 |
| `/ai/health` | GET | — | `Map<provider, Boolean>` | Provider 连通状态 |
| `/search/hybrid` | GET | `keyword, topN=20, rrfK=60` | `List<HybridItem{skuId, score, source(es/vector/both)}>` | 混合检索 RRF 融合 |
| `/esProduct/recall` | GET | `keyword, topN` | `List<精简EsProduct>` | 内部关键词召回（mall-search→mall-ai） |
| `/portal/ai/chat` | POST | 同 `/ai/chat` | 同 `/ai/chat` | C 端聚合（透传+会话落库） |
| `/portal/seckill/order` | POST | `activityId` + JWT(memberId) | `CommonResult<Long>` 返回秒杀订单id或"排队中" | 原子预扣+发MQ，幂等 |
| `/portal/seckill/result` | GET | `activityId` | `{status, orderNo?}` | 前端轮询下单结果 |
| `/portal/seckill/activity/list` | GET | — | `List<SeckillActivityVO>` | 进行中/未开始活动 |
| `/admin/seckill/activity` | POST/PUT | `SeckillActivityDTO{skuId,seckillPrice,stock,startTime,endTime}` | `activityId` | 创建/编辑活动 |
| `/admin/seckill/activity/{id}/online` | POST | id | `Boolean` | 上架并预热库存到 Redis |
| `/admin/seckill/reconcile` | GET | — | `List<差异记录>` | 对账看板数据 |

**关键 Service 方法签名（示意）**

```java
// mall-ai
AiChatResponse chat(AiChatRequest req);                       // 编排+降级
List<HybridItem> hybridSearch(String keyword, int topN, int k);// RRF融合
AiCopyResponse generateCopy(AiCopyRequest req);
boolean health(ProviderEnum provider);
void asyncLog(AiCallLog log);                                 // MQ异步落库

// mall-portal
Long seckill(Long activityId, Long memberId);                 // 预扣+发MQ,返回订单id
SeckillResult queryResult(Long activityId, Long memberId);
void consumeSeckillOrder(SeckillOrderMessage msg);            // 异步落库
void closeTimeoutOrder(Long orderId);                         // 延迟关单+回补库存
void reconcile();                                             // 定时对账
```

---

## 4. 程序调用流程（时序图）

### 4.1 AI 导购 + 混合检索链路（含降级分支）

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户(前端)
    participant P as mall-portal
    participant G as AiGateway(mall-ai)
    participant C as DifyClient
    participant S as mall-search
    participant V as 向量库(Dify KB)
    participant M as MySQL
    participant MQ as RabbitMQ

    U->>P: POST /portal/ai/chat {question}
    P->>G: chat(req) [JWT透传]
    G->>G: @RateLimit 用户级限流(超限→快速失败)
    Note over G: 超时闸门 8s + fallback 开关
    G->>C: 意图识别+工具调用(workflow)
    alt Dify 正常且返回合法 JSON schema
        C-->>G: {items:[{skuId,reason,score}]}
        G->>S: HTTP /esProduct/recall(keyword) 关键词召回top20
        S-->>G: ES候选集
        G->>V: 向量召回top20
        V-->>G: 向量候选集
        G->>G: RRF融合 score=Σ1/(k+rank_i) + 销量/库存加权
        G->>M: 落库 session/message/feedback
        G->>MQ: 异步写 ai_call_log(success=1)
        G-->>P: AiChatResponse{items, source, degraded=false}
    else Dify 超时/异常/输出校验失败
        Note over G: 触发降级: 不抛500
        G->>S: 直接关键词搜索 /esProduct/recall
        S-->>G: ES候选集
        G->>M: 落库 ai_call_log(success=0, fallback=1, error_msg)
        G-->>P: AiChatResponse{items=ES结果, source=es, degraded=true}
    end
    P-->>U: CommonResult<AiChatResponse> 渲染商品卡
```

### 4.2 秒杀下单 + 延迟关单链路（含幂等与对账）

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户(前端)
    participant P as mall-portal
    participant R as Redis 3.0
    participant MQ as RabbitMQ
    participant DB as MySQL
    participant C as SeckillOrderConsumer
    participant X as OrderCloseConsumer(死信)
    participant J as ReconcileJob
    participant E as ES(mall-search)

    Note over P,R: 活动开始前 admin 预热库存 SET seckill:stock:{aid}=stock
    U->>P: POST /portal/seckill/order {activityId}
    P->>P: @Idempotent token SETNX 防重复点击
    P->>R: EVAL seckill_deduct.lua(库存-1, 用户去重)
    alt Lua 返回成功(库存足且未重复)
        R-->>P: 1 (预扣成功)
        P->>MQ: 发送下单消息(延迟TTL=15min进死信)
        P-->>U: 返回"排队中"(orderNo)
        MQ->>C: 投递下单消息
        C->>DB: 异步落 seckill_order + 真实订单(唯一索引兜底幂等)
        C->>MQ: 发订单状态变更消息
        MQ->>E: EsSyncConsumer 异步更新ES索引
        U->>P: GET /portal/seckill/result 轮询
        P-->>U: {status:待支付}
        alt 用户15min内支付
            U->>P: 支付回调
            P->>DB: status=已支付, 取消延迟关单
        else 15min未支付(死信投递)
            MQ->>X: 死信消息
            X->>DB: status=已关闭
            X->>R: INCR 回补 seckill:stock:{aid}
        end
    else Lua 返回失败(售罄/重复)
        R-->>P: 0 / -1
        P-->>U: CommonResult.failed(已抢完/请勿重复下单)
    end
    Note over J: 定时(如每5min)
    J->>R: 读取 seckill:stock:{aid}
    J->>DB: 统计已支付+待支付订单
    J->>J: 剩余库存 vs Redis预扣 对账,差异写日志告警
```

---

## 5. 任务列表（有序、含依赖、可一次提交一组文件）

> 遵守：≤5 个任务；T01 为项目基础设施（构建+配置+常量+DDL 全部归入）；每个任务≥3 文件；按模块/层次分组；T03 与 T04 可并行（均仅强依赖 T01），避免过长线性链。

### T01 — 项目基础设施与公共底座 ｜ P0 ｜ 依赖：无

- **涉及文件**：根 `pom.xml`（注册 mall-ai + 依赖管理）、`document/sql/ai_ddl.sql`、`document/sql/seckill_ddl.sql`、`mall-common` 下 `RedisKey.java`、`MqConstant.java`、`AiErrorCode.java`、`RateLimit.java`、`Idempotent.java`、`RateLimitAspect.java`、`IdempotentAspect.java`、`LuaScriptLoader.java`、`lua/seckill_deduct.lua`、`lua/rate_limit.lua`、`RedisService.java`(修改)、`mall-ai/pom.xml`、`mall-ai/MallAiApplication.java`、`mall-ai/application.yml`、`mall-ai/application-dev.yml`。
- **验收标准**：`mvn clean install -DskipTests -Ddocker.skip=true` 全模块编译通过；6 张表导入 MySQL 成功；Lua 脚本可由 `LuaScriptLoader` 正确加载并执行；统一异常码/常量可被各模块引用。

### T02 — mall-ai 模块：AI 网关 + 客户端 + 降级 + 调用日志 ｜ P0 ｜ 依赖：T01

- **涉及文件**：`AiProperties.java`、`WebClientConfig.java`、`DifyClient.java`、`FastGPTClient.java`、`VectorStoreClient.java`、`AiGateway.java`、`AiCallLogService/Impl.java`、`AiCallLogConsumer.java`、`AiHealthController.java`、`AiCopyController.java`、`AiCopyService/Impl.java`、`AiCopyRequest/Response.java`、`ProviderEnum.java`、`FallbackEnum.java`、`AiCallLogMapper.java`。
- **验收标准**：`/ai/health` 返回各 Provider 连通状态；断网或假 Key 时网关 8s 超时后返回 fallback 不抛 500；`ai_call_log` 能异步落库（成功/失败/降级各有记录）；文案生成可返回并允许人工编辑。

### T03 — A 线业务：智能导购 + 混合检索 + 会话/反馈 + 前端 ｜ P1 ｜ 依赖：T01、T02

- **涉及文件**：`AiChatService/Impl.java`、`HybridSearchService/Impl.java`、`AiChatController.java`、`AiSearchController.java`、`AiChatRequest/Response.java`、`RecommendItemDTO.java`、`HybridSearchResult.java`、`HybridItem.java`、`AiChatSessionMapper.java`、`AiChatMessageMapper.java`、`AiSearchFeedbackMapper.java`、`AiPortalController.java`(portal)、`mall-search` 的 `EsProductController.java`/`EsProductService.java`/`EsProductServiceImpl.java`(修改) 与 `EsSyncConsumer.java`/`SearchMqConfig.java`、前端 `AiChatFloat.vue`/`ProductCard.vue`/`assistant.vue`/`ai.js`/`help/index.vue`(修改)。
- **验收标准**：输入"2000 元以内拍照手机"返回 3 个真实 SKU 卡且可点进详情；追问"再便宜点"基于会话上下文重排；`/search/hybrid` 结果带 `source`；输出 recall@10 对比数据（纯 ES vs 混合）；断网降级为关键词搜索成功。

### T04 — B 线核心：秒杀原子预扣 + 幂等限流 + MQ 削峰 + 活动管理 ｜ P0 ｜ 依赖：T01

- **涉及文件**：`SeckillService/Impl.java`、`SeckillCacheService/Impl.java`、`SeckillController.java`、`SeckillOrderMessage.java`、`SeckillActivityMapper.java`、`SeckillOrderMapper.java`、`SeckillMqConfig.java`、`SeckillOrderConsumer.java`、`SeckillActivityController.java`(admin)、`SeckillActivityService/Impl.java`(admin)、`SeckillActivityMapper.java`(admin)、前端 `mall-app-web` 的 `seckill/index.vue`/`seckill.js`、`mall-admin-web` 的 `seckill/activity.vue`。
- **验收标准**：活动上架后库存正确预热到 Redis；1000 并发压测 0 超卖；同一用户重复点击只生成一笔订单；下单接口立即返回"排队中"、Consumer 异步落库成功；活动 CRUD 与上下架可用。

### T05 — B 线增强 + 集成压测 + 作品集交付 ｜ P1 ｜ 依赖：T04（对账/ES同步逻辑复用 T01 常量与 T02 日志风格）

- **涉及文件**：`OrderCloseConsumer.java`、`ReconcileJob.java`、`SeckillCacheService/Impl.java`(热点key互斥锁补全)、`ReconcileController.java`(admin)、`mall-search` 的 `EsSyncConsumer.java`(完善重试+对账)、前端 `mall-admin-web` 的 `seckill/reconcile.vue`、`AiCopyButton.vue`、`docs/performance-report.md`、`docs/portfolio.md`、架构图/时序图（draw.io）、演示脚本。
- **验收标准**：下单不支付 15min±10s 自动关单且库存回补准确；下架商品 ES 同步消失（延迟<5s）；输出压测报告（QPS/P95/P99/错误率/超卖数）及优化前后对比；README 原版 vs 改造对照表 + 3 分钟演示脚本 + 简历话术草稿（真实数字）。

### 任务依赖图

```mermaid
graph LR
    T01[T01 基础设施与公共底座] --> T02[T02 AI网关+客户端+降级]
    T01 --> T03[T03 A线:导购+混合检索+前端]
    T01 --> T04[T04 B线核心:秒杀预扣+削峰]
    T02 --> T03
    T04 --> T05[T05 B线增强+压测+作品集]
    T02 -.日志/缓存风格.-> T05
```

---

## 6. 依赖包清单

### 6.1 后端 Maven（新增，坐标写入父 pom 的 dependencyManagement，模块按需引入）

| 依赖 | 坐标 | 用途 | 备注 |
|---|---|---|---|
| Spring WebClient | `org.springframework.boot:spring-boot-starter-webflux`（由 boot BOM 管版本） | 调 Dify/FastGPT/向量库 HTTP API | 异步非阻塞，配超时 |
| Redisson（**可选**） | `org.redisson:redisson-spring-boot-starter:3.27.2` | 分布式锁（增强方案） | ⚠️ 新版本要求 Redis≥5，**本机 Redis 3.0.504 不兼容**；默认用 `RedisService+Lua` 实现锁，**不要引入 Redisson**，除非先升级 Redis |
| Milvus SDK（**可选**） | `io.milvus:milvus-sdk-java:2.5.4` | 向量库（当 Dify 知识库不满足时外接） | 默认走 Dify 知识库 API，暂不引入 |
| Jackson（已传递依赖） | `com.fasterxml.jackson.core:jackson-databind` | 结构化输出 JSON 校验 | boot 自带，无需显式 |
| Caffeine | `com.github.ben-manes.caffeine:caffeine` | 商品详情本地缓存 | boot BOM 管版本 |
| Spring AMQP（已潜在依赖） | `org.springframework.boot:spring-boot-starter-amqp` | RabbitMQ 削峰/死信/同步 | 若 portal/search 未引入则补上 |
| Spring Data Redis（已有） | `org.springframework.boot:spring-boot-starter-data-redis` | Redis 操作 | mall-common 已有，复用 |

> 说明：Hutool、OkHttp、Lombok、SpringDoc、MyBatis 等工程已有，不重复引入。

### 6.2 前端 npm（独立仓库）

| 包 | 用途 |
|---|---|
| `@dcloudio/uni-app`（已有） | 多端框架 |
| `axios`（已有或补） | HTTP 请求封装 |
| `dayjs` | 秒杀倒计时格式化（可选） |
| `echarts` | 对账看板/报表可视化（admin-web，可选） |

---

## 7. 共享知识（跨文件强制约定）

### 7.1 包结构与统一返回

- 根包 `com.macro.mall`；新模块按 `com.macro.mall.ai.*` 等划分，Controller/Service/impl/domain/config 分层。
- 所有接口统一返回 `com.macro.mall.common.api.CommonResult<T>`：`success(data)` / `failed()` / `failed(code,msg)`；分页用 `CommonPage`。
- Controller 用 `@RestController`（与现有 `@Controller+@ResponseBody` 等价），Swagger v3 注解 `@Tag/@Operation`。

### 7.2 统一异常码（AiErrorCode / SeckillErrorCode）

| 码段 | 含义 | 示例 |
|---|---|---|
| `A0001` | AI Provider 不可用/超时 | 触发降级，前端看 `degraded=true` |
| `A0002` | AI 输出 schema 校验失败 | 降级为关键词搜索 |
| `A0003` | 触发限流 | 提示稍后重试 |
| `S0001` | 秒杀已抢完 | 库存不足 |
| `S0002` | 重复下单 | 幂等拦截 |
| `S0003` | 活动未开始/已结束 | 时间校验失败 |
| `S0004` | 下单排队失败 | MQ 投递失败，返回可重试 |

### 7.3 AI 降级策略（硬规则）

1. 任何 AI 调用必须设 **8s 超时 + fallback**；`AiGateway` 统一收口，业务 Service 不裸调 Provider。
2. 降级链：Dify 异常 → 关键词搜索（`/esProduct/recall`）→ 空结果兜底推荐；**绝不把异常抛到交易链路**。
3. 每次调用无论成败都写 `ai_call_log`（`module/provider/cost_ms/success/fallback/error_msg`），失败日志异步落库。
4. C 端响应必须带 `degraded` / `source` 字段，便于前端与压测识别降级率。

### 7.4 Redis Key 设计（前缀 `mall:`）

| Key | 类型 | 用途 | TTL |
|---|---|---|---|
| `mall:ai:session:{sessionId}` | String/JSON | 会话上下文短缓存 | 30min |
| `mall:ai:ratelimit:{memberId}` | String+Lua | 用户级 AI 限流 | 60s 窗口 |
| `mall:seckill:stock:{activityId}` | String(int) | 秒杀库存预扣 | 活动结束后清理 |
| `mall:seckill:idem:{token}` | String | 幂等 token（SETNX EX） | 10s |
| `mall:seckill:user:{activityId}:{memberId}` | Set/Hash | 用户去重（Lua 内判定） | 活动结束后清理 |
| `mall:seckill:lock:{activityId}` | String | 分布式锁（Lua 实现，非 Redisson） | 短 |
| `mall:product:detail:{skuId}` | String | 商品详情分布式缓存 | 5min±随机 |
| `mall:seckill:result:{orderNo}` | String | 排队结果缓存 | 30min |

> Redis 3.0 注意：用 `SET key val NX EX sec`（2.6.12+ 支持）；分布式锁 value 用唯一随机值、释放时 Lua 校验后删，防误删；不用 Redisson。

### 7.5 MQ 命名（RabbitMQ）

| 类型 | 名称 | routingKey | 消费者 |
|---|---|---|---|
| Direct Exchange | `mall.seckill.exchange` | `seckill.order` | SeckillOrderConsumer |
| 下单队列 | `mall.seckill.order.queue` | — | 异步落库 |
| 延迟交换机 | `mall.order.delay.exchange`（x-delayed 或 TTL+DLX） | `order.close` | 死信队列 |
| 死信队列 | `mall.order.close.queue` | — | OrderCloseConsumer（15min关单） |
| Direct Exchange | `mall.es.sync.exchange` | `es.sync` | EsSyncConsumer（ES同步） |
| ES同步队列 | `mall.es.sync.queue` + `mall.es.retry.queue` | — | 失败进重试 |
| Fanout/Topic | `mall.ai.log.exchange` | `ai.log` | AiCallLogConsumer（日志落库） |

> 延迟关单推荐 **TTL + 死信交换机**（不装插件、兼容当前 RabbitMQ 3.13.7）；禁用数据库轮询扫表关单。

### 7.6 其他约定

- **mall-mbg 禁止修改**：新增表 Mapper 放各自模块 mapper 包，不进 `mall-mbg`。
- **ES 7.17.3 无原生 knn**：向量召回走 Dify 知识库 API；不要把向量硬塞 ES。
- **时间**：统一 `LocalDateTime`，DB `DATETIME`，API 输出 `yyyy-MM-dd HH:mm:ss`。
- **压测数字**：必须真实（JMeter/wrk 实测），拿不到如实标注"待压测"，禁止编造 QPS/准确率。
- **凭证**：Dify/FastGPT Key、知识库 ID 由用户提供，配置文件读取，禁止硬编码/编造。
- **一个任务一个 commit**：`feat(ai|seckill): 描述`，每任务结束输出验收结果并暂停确认。

---

## 8. 待明确事项（需用户/后续决策）

| # | 事项 | 影响任务 | 说明 |
|---|---|---|---|
| 1 | Dify API Key + 应用/工作流 ID、FastGPT API Key + 应用/知识库 ID | T02、T03 | **必须用户提供**，不能编造；未拿到前 T02 先写接口抽象 + mock 实现 |
| 2 | 售后政策文档（知识库语料） | T03 | 决定帮助中心问答质量 |
| 3 | 向量库选型：Dify 知识库 API（默认）vs 外接 Milvus/Qdrant | T02、T03 | 影响 recall@10 与依赖；建议先用 Dify KB，效果不足再外接 |
| 4 | Redis 是否升级（3.0.504 → 6/7） | T01、T04 | 当前用 Lua 方案可不动；若要用 Redisson/新特性则需升级 |
| 5 | 压测目标值与机器规格 | T05 | 决定"1000 并发/0 超卖/P99<1s"是否现实，需实测校准 |
| 6 | MongoDB 用途 | T03 | 对话归档可选；默认不用，避免过度设计 |
| 7 | 端口规划（mall-ai 用 8083，与 8080/8081/8082 是否冲突） | T01 | 需确认现有 mall-search/portal 端口占用 |
| 8 | 前端仓库是否本地已有、是否新建分支 | T03、T04 | 前端为独立仓库，改前需 branch 隔离 |

---

## 附：类图（数据模型 + 服务类关系）

```mermaid
classDiagram
    class CommonResult~T~ {
        +Integer code
        +String message
        +T data
        +success(T) CommonResult
        +failed() CommonResult
    }
    class AiChatRequest {
        +Long sessionId
        +String question
        +Integer topN
    }
    class AiChatResponse {
        +Long sessionId
        +String answer
        +List~RecommendItemDTO~ items
        +String source
        +Boolean degraded
    }
    class RecommendItemDTO {
        +Long skuId
        +String reason
        +Double score
    }
    class HybridItem {
        +Long skuId
        +Double score
        +String source
    }
    class AiCallLog {
        +Long id
        +String module
        +String provider
        +Integer costMs
        +Boolean success
        +Boolean fallback
    }
    class SeckillActivity {
        +Long id
        +Long skuId
        +BigDecimal seckillPrice
        +Integer stock
        +LocalDateTime startTime
        +LocalDateTime endTime
        +Integer status
    }
    class SeckillOrder {
        +Long id
        +Long activityId
        +Long memberId
        +Long skuId
        +String orderNo
        +Integer status
    }
    class SeckillOrderMessage {
        +Long activityId
        +Long memberId
        +String orderNo
    }

    class AiGateway {
        -DifyClient difyClient
        -FastGPTClient fastGPTClient
        -AiCallLogService logService
        +chat(AiChatRequest) AiChatResponse
        +generateCopy(AiCopyRequest) AiCopyResponse
        -fallback(String) AiChatResponse
    }
    class AiChatService {
        +chat(AiChatRequest) AiChatResponse
        +listMessages(Long) List~AiChatMessage~
    }
    class HybridSearchService {
        +hybridSearch(String, int, int) List~HybridItem~
        -rrfFusion(List, List, int) List~HybridItem~
    }
    class DifyClient {
        +workflow(String, Object) String
        +chatMessages(String, String) String
    }
    class FastGPTClient {
        +knowledgeSearch(String, String) String
    }
    class VectorStoreClient {
        +search(String, int) List~HybridItem~
    }
    class SeckillService {
        -RedisService redisService
        -LuaScriptLoader luaLoader
        +seckill(Long, Long) Long
        +queryResult(Long, Long) SeckillResult
    }
    class SeckillOrderConsumer {
        +consume(SeckillOrderMessage) void
    }
    class OrderCloseConsumer {
        +closeTimeoutOrder(Long) void
    }
    class ReconcileJob {
        +reconcile() void
    }
    class EsSyncConsumer {
        +syncProduct(Long) void
    }
    class RedisService {
        +executeLua(String, List, Object...) Object
        +setNxEx(String, String, long) Boolean
    }
    class LuaScriptLoader {
        +getScript(String) String
    }

    AiChatRequest ..> AiGateway : 输入
    AiGateway --> DifyClient : 调用
    AiGateway --> FastGPTClient : 调用
    AiGateway --> AiCallLogService : 记录
    AiGateway ..> AiChatResponse : 输出
    AiChatResponse *-- RecommendItemDTO : 包含
    AiChatService --> AiGateway : 编排
    AiChatService --> HybridSearchService : 检索增强
    HybridSearchService --> VectorStoreClient : 向量召回
    HybridSearchService --> DifyClient : 关键词召回(经mall-search)
    HybridSearchService ..> HybridItem : 产出
    AiGateway ..> AiCallLog : 落库
    CommonResult ..> AiChatResponse : 封装
    CommonResult ..> HybridItem : 封装

    AiGateway ..> SeckillService : 无(解耦)
    SeckillService --> RedisService : Lua预扣
    SeckillService --> LuaScriptLoader : 加载脚本
    RedisService --> LuaScriptLoader : 使用
    SeckillService ..> SeckillOrderMessage : 发MQ
    SeckillOrderMessage ~> SeckillOrderConsumer : 消费
    SeckillOrderConsumer ..> SeckillOrder : 落库
    SeckillOrderConsumer ..> EsSyncConsumer : 触发同步
    SeckillActivity "1" --> "0..*" SeckillOrder : 包含
    OrderCloseConsumer ..> SeckillOrder : 关单
    ReconcileJob ..> SeckillActivity : 对账
    ReconcileJob ..> RedisService : 读库存
```
