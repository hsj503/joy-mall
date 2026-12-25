# mall

<p>
  <a href="#公众号"><img src="http://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/badge/%E5%85%AC%E4%BC%97%E5%8F%B7-macrozheng-blue.svg" alt="公众号"></a>
  <a href="#公众号"><img src="http://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/badge/%E4%BA%A4%E6%B5%81-%E5%BE%AE%E4%BF%A1%E7%BE%A4-2BA245.svg" alt="交流"></a>
  <a href="https://github.com/macrozheng/mall-learning"><img src="http://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/badge/%E5%AD%A6%E4%B9%A0%E6%95%99%E7%A8%8B-mall--learning-green.svg" alt="学习教程"></a>
  <a href="https://github.com/macrozheng/mall-swarm"><img src="http://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/badge/Cloud%E7%89%88%E6%9C%AC-mall--swarm-brightgreen.svg" alt="SpringCloud版本"></a>
  <a href="https://github.com/macrozheng/mall-admin-web"><img src="https://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/badge/%E5%90%8E%E5%8F%B0%E7%AE%A1%E7%90%86%E7%B3%BB%E7%BB%9F-mall--admin--web-green.svg" alt="后台管理系统"></a>
  <a href="https://github.com/macrozheng/mall-app-web"><img src="https://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/badge/%E5%89%8D%E5%8F%B0%E5%95%86%E5%9F%8E%E9%A1%B9%E7%9B%AE-mall--app--web-green.svg" alt="前台商城项目"></a>
  <a href="https://gitee.com/macrozheng/mall"><img src="http://macro-oss.oss-cn-shenzhen.aliyuncs.com/mall/badge/%E7%A0%81%E4%BA%91-%E9%A1%B9%E7%9B%AE%E5%9C%B0%E5%9D%80-orange.svg" alt="码云"></a>
</p>

## 友情提示

> 1. **快速体验项目**：[在线访问地址](https://www.macrozheng.com/admin/index.html) 。
> 2. **全套学习教程**：[《mall学习教程》](https://www.macrozheng.com) 。
> 3. **视频教程**：[《mall视频教程》](https://www.macrozheng.com/mall/catalog/mall_video.html) 。
> 4. **微服务版本**：基于Spring Cloud Alibaba的项目：[mall-swarm](https://github.com/macrozheng/mall-swarm) 。
> 5. **分支说明**：`master`分支基于Spring Boot 3.5+JDK 17，`dev-v2`分支基于Spring Boot 2.7+JDK 8。

## 前言

`mall`项目致力于打造一个完整的电商系统，采用现阶段主流技术实现。

## 项目文档

文档地址：[https://www.macrozheng.com](https://www.macrozheng.com)

## 项目介绍

`mall`项目是一套电商系统，包括前台商城系统及后台管理系统，基于SpringBoot+MyBatis实现，采用Docker容器化部署。前台商城系统包含首页门户、商品推荐、商品搜索、商品展示、购物车、订单流程、会员中心、客户服务、帮助中心等模块。后台管理系统包含商品管理、订单管理、会员管理、促销管理、运营管理、内容管理、统计报表、财务管理、权限管理、设置等模块。

### 项目演示

#### 后台管理系统

前端项目`mall-admin-web`地址：https://github.com/macrozheng/mall-admin-web

项目演示地址： [https://www.macrozheng.com/admin/index.html](https://www.macrozheng.com/admin/index.html)  

![后台管理系统功能演示](./document/resource/mall_admin_show.png)

#### 前台商城系统

前端项目`mall-app-web`地址：https://github.com/macrozheng/mall-app-web

项目演示地址（将浏览器切换为手机模式效果更佳）：[https://www.macrozheng.com/app/](https://www.macrozheng.com/app/)

![前台商城系统功能演示](./document/resource/re_mall_app_show.jpg)

### 组织结构

```
mall
├── mall-common -- 工具类及通用代码
├── mall-mbg -- MyBatisGenerator生成的数据库操作代码
├── mall-security -- SpringSecurity封装公用模块
├── mall-admin -- 后台商城管理系统接口
├── mall-search -- 基于Elasticsearch的商品搜索系统
├── mall-portal -- 前台商城系统接口
└── mall-demo -- 框架搭建时的测试代码
```

### 技术选型

#### 后端技术

| 技术                 | 说明                | 官网                                           |
| -------------------- | ------------------- | ---------------------------------------------- |
| SpringBoot           | Web应用开发框架      | https://spring.io/projects/spring-boot         |
| SpringSecurity       | 认证和授权框架      | https://spring.io/projects/spring-security     |
| MyBatis              | ORM框架             | http://www.mybatis.org/mybatis-3/zh/index.html |
| MyBatisGenerator     | 数据层代码生成器     | http://www.mybatis.org/generator/index.html    |
| Elasticsearch        | 搜索引擎            | https://github.com/elastic/elasticsearch       |
| RabbitMQ             | 消息队列            | https://www.rabbitmq.com/                      |
| Redis                | 内存数据存储         | https://redis.io/                              |
| MongoDB              | NoSql数据库         | https://www.mongodb.com                        |
| LogStash             | 日志收集工具        | https://github.com/elastic/logstash            |
| Kibana               | 日志可视化查看工具  | https://github.com/elastic/kibana              |
| Nginx                | 静态资源服务器      | https://www.nginx.com/                         |
| Docker               | 应用容器引擎        | https://www.docker.com                         |
| Jenkins              | 自动化部署工具      | https://github.com/jenkinsci/jenkins           |
| Druid                | 数据库连接池        | https://github.com/alibaba/druid               |
| OSS                  | 对象存储            | https://github.com/aliyun/aliyun-oss-java-sdk  |
| MinIO                | 对象存储            | https://github.com/minio/minio                 |
| JWT                  | JWT登录支持         | https://github.com/jwtk/jjwt                   |
| Lombok               | Java语言增强库      | https://github.com/rzwitserloot/lombok         |
| Hutool               | Java工具类库        | https://github.com/looly/hutool                |
| PageHelper           | MyBatis物理分页插件 | http://git.oschina.net/free/Mybatis_PageHelper |
| SpringDoc            | API文档生成工具      | https://github.com/springdoc/springdoc-openapi |
| Hibernator-Validator | 验证框架            | http://hibernate.org/validator                 |

#### 前端技术

| 技术       | 说明                  | 官网                                   |
| ---------- | --------------------- | -------------------------------------- |
| Vue        | 前端框架              | https://vuejs.org/                     |
| Vue-router | 路由框架              | https://router.vuejs.org/              |
| Vuex       | 全局状态管理框架      | https://vuex.vuejs.org/                |
| Element    | 前端UI框架            | https://element.eleme.io               |
| Axios      | 前端HTTP框架          | https://github.com/axios/axios         |
| v-charts   | 基于Echarts的图表框架 | https://v-charts.js.org/               |
| Js-cookie  | cookie管理工具        | https://github.com/js-cookie/js-cookie |
| nprogress  | 进度条控件            | https://github.com/rstacruz/nprogress  |

#### 移动端技术

| 技术         | 说明             | 官网                                    |
| ------------ | ---------------- | --------------------------------------- |
| Vue          | 核心前端框架     | https://vuejs.org                       |
| Vuex         | 全局状态管理框架 | https://vuex.vuejs.org                  |
| uni-app      | 移动端前端框架   | https://uniapp.dcloud.io                |
| mix-mall     | 电商项目模板     | https://ext.dcloud.net.cn/plugin?id=200 |
| luch-request | HTTP请求框架     | https://github.com/lei-mu/luch-request  |

#### 架构图

##### 系统架构图

![系统架构图](./document/resource/re_mall_system_arch.jpg)

##### 业务架构图

![业务架构图](./document/resource/re_mall_business_arch.jpg)

#### 模块介绍

##### 后台管理系统 `mall-admin`

- 商品管理：[功能结构图-商品.jpg](document/resource/mind_product.jpg)
- 订单管理：[功能结构图-订单.jpg](document/resource/mind_order.jpg)
- 促销管理：[功能结构图-促销.jpg](document/resource/mind_sale.jpg)
- 内容管理：[功能结构图-内容.jpg](document/resource/mind_content.jpg)
- 用户管理：[功能结构图-用户.jpg](document/resource/mind_member.jpg)

##### 前台商城系统 `mall-portal`

[功能结构图-前台.jpg](document/resource/mind_portal.jpg)

#### 开发进度

![项目开发进度图](./document/resource/re_mall_dev_flow.jpg)

## 环境搭建

### 开发工具

| 工具          | 说明                | 官网                                            |
| ------------- | ------------------- | ----------------------------------------------- |
| IDEA          | 开发IDE             | https://www.jetbrains.com/idea/download         |
| RedisDesktop  | redis客户端连接工具 | https://github.com/qishibo/AnotherRedisDesktopManager  |
| Robomongo     | mongo客户端连接工具 | https://robomongo.org/download                  |
| SwitchHosts   | 本地host管理        | https://oldj.github.io/SwitchHosts/             |
| X-shell       | Linux远程连接工具   | http://www.netsarang.com/download/software.html |
| Navicat       | 数据库连接工具      | http://www.formysql.com/xiazai.html             |
| PowerDesigner | 数据库设计工具      | http://powerdesigner.de/                        |
| Axure         | 原型设计工具        | https://www.axure.com/                          |
| MindMaster    | 思维导图设计工具    | http://www.edrawsoft.cn/mindmaster              |
| ScreenToGif   | gif录制工具         | https://www.screentogif.com/                    |
| ProcessOn     | 流程图绘制工具      | https://www.processon.com/                      |
| PicPick       | 图片处理工具        | https://picpick.app/zh/                         |
| Snipaste      | 屏幕截图工具        | https://www.snipaste.com/                       |
| Postman       | API接口调试工具      | https://www.postman.com/                        |
| Typora        | Markdown编辑器      | https://typora.io/                              |

### 开发环境

| 工具          | 版本号 | 下载                                                         |
| ------------- | ------ | ------------------------------------------------------------ |
| JDK           | 17     | https://www.oracle.com/java/technologies/javase/jdk17-archive-downloads.html |
| MySQL         | 5.7    | https://www.mysql.com/                                       |
| Redis         | 7.0    | https://redis.io/download                                    |
| MongoDB       | 5.0    | https://www.mongodb.com/download-center                      |
| RabbitMQ      | 3.10.5 | http://www.rabbitmq.com/download.html                        |
| Nginx         | 1.22   | http://nginx.org/en/download.html                            |
| Elasticsearch | 7.17.3 | https://www.elastic.co/downloads/elasticsearch               |
| Logstash      | 7.17.3 | https://www.elastic.co/cn/downloads/logstash                 |
| Kibana        | 7.17.3 | https://www.elastic.co/cn/downloads/kibana                   |

### 搭建步骤

> Windows环境部署

- Windows环境搭建请参考：[mall在Windows环境下的部署](https://www.macrozheng.com/mall/deploy/mall_deploy_windows.html);
- 注意：如果只启动`mall-admin`模块，仅需安装MySQL、Redis即可;
- 克隆`mall-admin-web`项目，并导入到IDEA中完成编译：[前端项目地址](https://github.com/macrozheng/mall-admin-web);
- `mall-admin-web`项目的安装及部署请参考：[mall前端项目的安装与部署](https://www.macrozheng.com/mall/deploy/mall_deploy_web.html) 。

> Docker环境部署

- 使用虚拟机安装CentOS7.6请参考：[虚拟机安装及使用Linux，看这一篇就够了](https://www.macrozheng.com/tool/linux_install.html);
- 本项目Docker镜像构建请参考：[使用Maven插件为SpringBoot应用构建Docker镜像](https://www.macrozheng.com/project/maven_docker_fabric8.html);
- 本项目在Docker容器下的部署请参考：[mall在Linux环境下的部署（基于Docker容器）](https://www.macrozheng.com/mall/deploy/mall_deploy_docker.html);
- 本项目使用Docker Compose请参考： [mall在Linux环境下的部署（基于Docker Compose）](https://www.macrozheng.com/mall/deploy/mall_deploy_docker_compose.html);
- 本项目在Linux下的自动化部署请参考：[mall在Linux环境下的自动化部署（基于Jenkins）](https://www.macrozheng.com/mall/deploy/mall_deploy_jenkins.html);

> 相关环境部署

- ELK日志收集系统的搭建请参考：[mall项目ELK日志收集解决方案](https://www.macrozheng.com/project/mall_kibana_start.html);
- 使用MinIO存储文件请参考：[使用MinIO实现文件存储](https://www.macrozheng.com/project/minio_console_start.html);
- 读写分离解决方案请参考：[你还在代码里做读写分离么，试试这个中间件吧](https://www.macrozheng.com/project/gaea.html);
- Redis集群解决方案请参考：[Docker环境下秒建Redis集群](https://www.macrozheng.com/blog/redis_cluster.html) 。

## 公众号

加微信群交流，关注公众号「**macrozheng**」，回复「**加群**」即可。

![公众号图片](./document/resource/qrcode_for_macrozheng_258.jpg)

## 许可证

[Apache License 2.0](https://github.com/macrozheng/mall/blob/master/LICENSE)

Copyright (c) 2018-2026 macrozheng

---

## 二次开发（A+B）：AI 智能电商 + 高并发秒杀中台

> 本节为二次开发说明；原版 mall 的介绍、组织结构与技术选型见上文。基座保持 `master` 分支（Spring Boot 3.5.14 / JDK 17），不改动原版业务模块，`mall-mbg` 禁止修改、`mall-security` 复用。
> 全部交付文档位于 [`docs/`](docs/)，总入口为 [`docs/portfolio.md`](docs/portfolio.md)。

### 一句话亮点

在成熟电商基座上新增 **A 线**（AI 网关 + 智能导购 + 混合检索）与 **B 线**（Redis Lua 原子预扣 + RabbitMQ 削峰秒杀），两线共享同一套 JWT / Redis / MQ / 日志表 / 降级约定；AI 调用一律 8s 超时并带 `degraded` / `source` 降级标记，`mock-mode=true` 不依赖外部 AI 凭证。T06 起，后台文案需要为 admin 和 mall-ai 注入相同的非空环境变量 `MALL_AI_COPY_KEY`。

### 状态一览

| 状态 | 阶段 | 内容 |
| --- | --- | --- |
| 已实现 | T01 / T02 / T03 / T04 | 公共底座（统一 Redis Key、MQ 常量、异常码、限流与幂等注解切面、Lua 脚本、RedisService 扩展、6 张新表）；`mall-ai` 模块（T02：AI 网关、Provider 客户端、8s 超时降级 + `empty_result` 兜底、调用日志、`/ai/health`、`/ai/copy`、mock 模式；文案 `AiGateway.generateCopy` 降级保持 `empty_result` 空结果占位，`keyword_search` 关键词降级是 **T03 导购链** `AiChatServiceImpl.keywordRecallFallback()` / `HybridSearchServiceImpl.keywordFallbackHits()` 接入的分支、并非 T02 能力，两条链区别见 `architecture.md` §7）；**智能导购** `/ai/chat`、`/ai/session/create`、`/ai/session/{id}/messages`、`/ai/feedback`、`/portal/ai/chat`；**混合检索** `GET/POST /search/hybrid`（RRF 融合，返回带 `esCount/vectorCount/rrfK` 的 `HybridSearchResult`）、`/esProduct/recall`；前台 AI 浮窗、推荐商品卡、导购页、帮助中心页；秒杀核心（Lua 原子预扣、MQ 削峰、三层幂等、活动 CRUD 与上架预热、C 端下单/结果/活动列表接口、前端秒杀页与活动管理页） |
| 已实现 | T05 | 延迟关单（队列级 TTL + 死信队列、`closeIfUnpaid` CAS 只回补一次）、定时对账（`@Scheduled`，口径 `configuredStock - validOrderCount(status IN (1,2))`，结果经 Redis `mall:seckill:reconcile:last` 跨进程传递）、ES 异步同步与重试（`EsSyncConsumer`，失败进 `mall.es.retry.queue`）、热点 key 互斥锁 + Caffeine 三级读（fail-open）、后台对账看板 `reconcile.vue` 与 AI 文案按钮 `AiCopyButton`；独立 QA 8/8 PASS |
| 已实现 | T06 | [可靠性增强](docs/phase-6.md) · 商品静态属性缓存、MQ 发布确认与关单重试、预扣原子回补、内部文案鉴权 |
| 已实测 | T07 | [本机秒杀突发压测与调优](docs/phase-7.md) · 逐会员核对下单、关单及库存回补，比较不同消费并发和服务配置 |
| 已实测 | T07.1 | [秒杀接口长尾延迟与订单核对](docs/phase-7.1.md) · 优化验签和日志处理，最终组预热后 1000 个预连接客户端五轮首批 HTTP P99 均低于 1 秒，保留中间组确认超时记录 |
| 已实测 | T08 | [导购与混合检索](docs/phase-8.md) · 减少历史消息和商品查询，验证真实 ES 搭配模拟向量的检索路径、空回答、503 与 8 秒超时降级 |

T05 验收：全仓 **116 个测试全绿**（common 13 / demo 2 / search 7 / portal 33 / ai 61），0F/0E/0S；9 个模块 BUILD SUCCESS、前端 `npx vite build --emptyOutDir false` EXIT=0、admin-web `npx vue-tsc --build` 无类型错误。**116 为团队功能验收测试数，不是性能压测指标。**

> T01 到 T05 已通过团队验收。T08 后端回归通过 143 项测试，含 3 项本机中间件测试，9 个模块打包成功。持续吞吐、真实 AI 服务和 recall@10 仍待验证。Dify / FastGPT 凭证保留空占位。接口与原设计的差异见 [架构文档](docs/architecture.md) §7。

### 交付文档

| 文档 | 内容 |
| --- | --- |
| [`docs/portfolio.md`](docs/portfolio.md) | 作品集总览：定位、架构图、技术栈、A/B 能力矩阵、截图录屏占位 |
| [`docs/architecture.md`](docs/architecture.md) | 整合版架构：模块关系、数据流、关键设计权衡的「为什么」、设计与落地差异 |
| [`docs/demo-script.md`](docs/demo-script.md) | 3 分钟演示分镜脚本：操作路径、预期返回、讲解词、可观测点 |
| [`docs/readme-diff.md`](docs/readme-diff.md) | 原版 mall vs 改造后对照表（模块 / 能力 / 中间件 / 接口 / 前端 / 测试） |
| [`docs/performance-report.md`](docs/performance-report.md) | 指标与待验收场景，另见 [T07 秒杀实测](docs/phase-7.md) |
| [`docs/design-ab.md`](docs/design-ab.md) | 详细设计主文档：文件清单、6 张表 DDL、接口清单、2 张时序图、T01~T05 任务分解、共享约定（T03 落地后的字段 / 结构偏差见 `architecture.md` §7） |
| [`docs/class-diagram.mermaid`](docs/class-diagram.mermaid) · [`docs/sequence-diagram.mermaid`](docs/sequence-diagram.mermaid) | 类图与时序图 |
| [`docs/environment.md`](docs/environment.md) · [`docs/phase-0.md`](docs/phase-0.md) | 本机环境清单、启动命令与踩坑记录 |

### 快速启动

前置：JDK 17（**不能用 JDK 21**，否则 BouncyCastle 验签失败导致登录 401）、MySQL 8.0.46（3306，root / $MALL_DB_PASSWORD）、Redis 3.0.504（6379，无密码）、ES 7.17.3（需 `xpack.ml.enabled: false`）、RabbitMQ 3.13.7（vhost `/` + guest/guest）。导入 `document/sql/mall.sql` 及新增的 `ai_ddl.sql`、`seckill_ddl.sql`（共 6 张新表）。

```bash
# 必须用 JDK 17；加 -Ddocker.skip=true 跳过父 pom 硬编码的 Docker 镜像构建
set JAVA_HOME=E:\develop\jdk-17.0.21.1+2
mvn clean install -DskipTests -Ddocker.skip=true

# 按需启动；JAR_NAME 请替换为各模块 target/ 下实际的构建产物文件名
java -jar mall-admin/target/mall-admin-1.0-SNAPSHOT.jar   # 8080 后台（该产物名已在 docs/phase-0.md 验证）
java -jar mall-search/target/JAR_NAME.jar                 # 8081 检索
java -jar mall-ai/target/JAR_NAME.jar                     # 8083 AI 网关
java -jar mall-portal/target/JAR_NAME.jar                 # 8085 C 端
```

后台测试账号 `admin / 123456`；接口文档 `http://localhost:8080/swagger-ui.html`、`http://localhost:8083/swagger-ui.html`。改过账号密码后需 `redis-cli FLUSHALL` 清缓存。详见 [`docs/environment.md`](docs/environment.md) 与 [`docs/phase-0.md`](docs/phase-0.md)。

### 演示入口

- **3 分钟脚本**：[`docs/demo-script.md`](docs/demo-script.md)，按时间轴给出每步操作、预期返回、讲解词与可观测点（日志 / Redis key / MQ 队列 / DB 表 / `ai_call_log`）。
- **推荐方式：接口直调**，用 Swagger UI 或 curl 依次演示「后台创建并上架秒杀活动 → C 端下单返回排队中 → 轮询结果 → `/ai/chat` 导购问答与会话追问重排 → `/search/hybrid` 混合检索与 `source` 来源 → `mock-mode` 下演示降级（无关关键词 / `__provider_down__` 探针）→ `/admin/ai/copy` 文案（后台 JWT）」，7 个分镜全部可跑，不依赖前端仓库。**AI 导购链路只需 MySQL + Redis + RabbitMQ + `mall-ai`(8083)**：关键词通道走 `pms_product` DB 兜底，不强依赖 ES。
- **前端页面**在独立仓库 `mall-app-web` / `mall-admin-web`（改前需单独建分支）：T04 的秒杀专区页、活动管理页与 T03 的 AI 导购页、帮助中心页、AI 对话浮窗、推荐商品卡均已产出；前端通过 `.env` 的 `VITE_AI_API_BASE_URL=http://localhost:8083` 连 `mall-ai`。

### mock-mode 说明

`mall-ai/src/main/resources/application-dev.yml` 中 `ai.provider.mock-mode: true`，且 `ai.dify.api-key` / `app-id` / `dataset-id`、`ai.fastgpt.api-key` / `app-id` 均为空字符串占位，`base-url` 为本机占位地址。

- `mock-mode=true`：`DifyClient` / `FastGPTClient` 返回带 `[MOCK]` 标记的结构化数据，**不发起真实 HTTP 请求**，但仍完整经过网关的限流 → 8s 超时闸门 → 降级判定 → `ai_call_log` 日志链路，因此零凭证即可演示全链路。关键词通道走 `pms_product` DB 兜底 + 演示候选池，向量通道用 `[MOCK]` 命中对同一候选池做语义重排，**不强依赖 ES**。
- 拿到真实凭证后填入上述字段并把 `mock-mode` 改为 `false` 即切换真实调用。
- **降级演示首选：`mock-mode=true` 下即可**（无需改配置、无需真实凭证、不发 HTTP）：① 无关关键词 / 乱码 / `<script>` 触发召回侧降级 → `degraded=true` + `source=keyword_search`，`esCount=0` / `vectorCount=0`，兜底商品为 `[MOCK] ...`（skuId 1005/1008/1006）、**绝不标 `both`**；② `POST /ai/chat {"question":"手机 __provider_down__"}` 触发 Provider 侧 `AiGateway.chatFallback`，`ai_call_log` 记 `module=chat, success=0, fallback=1, error_msg="AI返回内容为空"`。正常链路为 `source=both`（或单路 `es` / `vector`）+ `degraded=false` + 真实 SKU（26/27/28/29/37，真实 name/price）。
- **第二种方式（真实异常，非唯一方式）**：保持凭证为空、把 `mock-mode` 改为 `false`（或启动时加 `--ai.provider.mock-mode=false` 覆盖），主动触发真实 Provider 异常降级，HTTP 仍 200、不抛 500，用于验证「AI 不可用时交易链路不受影响」；演示完请改回 `true`。
- **必须讲清的边界**：二级降级 `empty_result` + `degraded=true` **仅在 `mock-mode=false` 且 ES/DB 全空时可达，`mock-mode` 下运行时不可达**（QA 用 8 keyword × 10 topN = 80 组探测，0 次命中；根因 `DemoProductCatalog.java:32` 的 size 恒 ≥1、`KeywordRecallClient.fallbackHits()` 恒返回演示池）。已拍板**不修代码、只注明**（建议级、非阻断；生产路径由 `HybridSearchDegradationTest` 以 mockMode=false + 不可达 baseUrl 覆盖通过）。**面试时不要声称 mock 下能看到 `empty_result`**。详见 [`docs/demo-script.md`](docs/demo-script.md) 分镜 6 与 [`docs/architecture.md`](docs/architecture.md) §7.1。

### 原版 vs 改造对照

完整对照表见 [`docs/readme-diff.md`](docs/readme-diff.md)（含可直接粘贴进 README 的精简版）。
