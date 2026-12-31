# JoyMall 后端

[项目首页](../README.md) · [本地启动](../scripts/README.md) · [三分钟演示](../docs/demo/joymall.mp4) · [技术文档](docs/portfolio.md) · [性能报告](docs/performance-report.md)

本目录包含 JoyMall 的 Java 服务。[H5 商城](../mall-app-web/) 和 [管理后台](../mall-admin-web/) 与后端位于同一仓库。二次开发的模块、接口与验证记录见下方 [JoyMall 二次开发](#joymall-二次开发)。

## 上游 mall 项目资料

以下保留上游项目的技术选型、演示站和部署资料。运行 JoyMall 请使用本仓库的启动说明。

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

### 上游项目演示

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
- JoyMall 已包含 [后台前端](../mall-admin-web/) 和 [H5 前端](../mall-app-web/)，按 [本地启动说明](../scripts/README.md) 启动完整服务。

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

## JoyMall 二次开发

基于上游 `master` 的 Spring Boot 3.5.14 与 JDK 17，保留 `mall-mbg` 生成代码。各服务复用 `mall-security` 的认证逻辑，分别配置 JWT 密钥。模块关系见[架构图](../docs/diagrams/architecture.svg)。

- [智能导购](../docs/diagrams/guide.svg)将关键词与向量候选用 RRF 融合。AI 网关设置 8 秒超时，用 `degraded` 和 `source` 说明降级与来源。
- [秒杀下单](../docs/diagrams/seckill.svg)通过 Redis Lua 预扣库存，收到 RabbitMQ 发布确认后返回排队状态。消费端异步落单，未支付订单到期关闭并回补库存。

### 状态一览

| 状态 | 阶段 | 内容 |
| --- | --- | --- |
| 已实现 | T01 – T04 | 6 张业务表、限流与幂等、AI 网关、导购对话与反馈、混合检索、秒杀活动预热、下单与结果查询 |
| 已实现 | T05 | TTL + DLX 延迟关单、定时对账、ES 异步同步与重试、热点商品缓存、后台看板和文案按钮 |
| 已实现 | T06 | [可靠性增强](docs/phase-6.md) · 商品静态属性缓存、MQ 发布确认与关单重试、预扣原子回补、内部文案鉴权 |
| 已实测 | T07 | [本机秒杀突发压测与调优](docs/phase-7.md) · 逐会员核对下单、关单及库存回补，比较不同消费并发和服务配置 |
| 已实测 | T07.1 | [秒杀接口长尾延迟与订单核对](docs/phase-7.1.md) · 优化验签和日志处理，最终组预热后 1000 个预连接客户端五轮首批 HTTP P99 均低于 1 秒，保留中间组确认超时记录 |
| 已实测 | T08 | [导购与混合检索](docs/phase-8.md) · 减少历史消息和商品查询，验证真实 ES 搭配模拟向量的检索路径、空回答、503 与 8 秒超时降级 |
| 已联调 | T11–T12 | [DeepSeek Flash 与多厂商模型](docs/phase-11.md) · [本地商品向量检索与故障降级](docs/phase-12.md) |
| 已联调 | T13 | [帮助中心检索、原文引用与售后政策缺失提示](docs/phase-13.md) |
| 已实测 | T14 | [60 题检索质量评估、BGE-M3 和 Qdrant 小规模负载验证](docs/phase-14.md) |
| 已验证 | T15 | [按品牌、预算和规格筛选商品，分别核对 60 道旧题与 36 道新题](docs/phase-15.md) |

T05 通过 116 项功能测试和 8 项独立 QA 检查。T08 通过 143 项后端测试，含 3 项本机中间件测试，9 个模块打包成功。T14 另用本机向量库验证了商品召回率与 1、4 并发下的时延。持续吞吐与外部生成模型性能仍待验证。

### 交付文档

| 文档 | 内容 |
| --- | --- |
| [技术文档索引](docs/portfolio.md) | 系统架构、功能与阶段记录 |
| [落地架构](docs/architecture.md) | 模块关系、数据流、设计与实现差异 |
| [演示指南](docs/demo-script.md) | 页面操作、接口示例和排查方法 |
| [功能对照](docs/readme-diff.md) | 与上游工程的模块、接口和前端差异 |
| [性能报告](docs/performance-report.md) | [秒杀突发](docs/phase-7.md)、[预热后复测](docs/phase-7.1.md)、[导购与检索](docs/phase-8.md) 的环境和限制 |
| [`docs/design-ab.md`](docs/design-ab.md) | 详细设计主文档：文件清单、6 张表 DDL、接口清单、2 张时序图、T01~T05 任务分解、共享约定（T03 落地后的字段 / 结构偏差见 `architecture.md` §7） |
| [`docs/class-diagram.mermaid`](docs/class-diagram.mermaid) · [`docs/sequence-diagram.mermaid`](docs/sequence-diagram.mermaid) | 类图与时序图 |
| [环境记录](docs/environment.md) · [初始部署](docs/phase-0.md) | 历史环境版本和故障排查 |

### 本地运行

先按[启动指南](../scripts/README.md)配置 JDK 17、中间件、数据库及环境变量。演示后台文案时，admin 和 mall-ai 还需要相同的非空 `MALL_AI_COPY_KEY`。在仓库根目录执行以下命令，已有 RabbitMQ 延迟队列时请按实际 TTL 指定 `-DelayMs`，默认值为 900000 毫秒。

```powershell
pwsh -NoProfile -File ./scripts/dev.ps1 -Action start -Build -Install
```

| 页面 | 操作 |
| --- | --- |
| [H5 商城](http://127.0.0.1:5173/) | 导购推荐 → 商品详情 → 选择规格 → 加入购物车 |
| [秒杀专区](http://127.0.0.1:5173/#/pages/seckill/index) | 选择独立活动 → 提交抢购 → 查看订单状态 → 未支付到期关单 |
| [管理后台](http://127.0.0.1:5174/) | 创建活动并上架预热、查看对账结果、编辑商品文案 |

### AI 演示范围

开发环境默认 `ai.provider.mock-mode=true`，无需外部 AI 凭证。导购使用本地商品与模拟候选，保留网关限流、超时、降级判定和调用日志。用 `手机 __provider_down__` 可观察关键词降级。模拟模式有兜底候选，真实检索无符合条件的商品时返回 `empty_result`，导购在本地提示调整条件，不请求生成模型。文案生成失败时网关返回空文本，admin 转发异常时返回不可用提示。

[T08 检索验证](docs/phase-8.md)使用真实 ES 和本地模拟向量。[T12](docs/phase-12.md) 实测本机 BGE-M3 与 Qdrant 的功能。[T13](docs/phase-13.md) 支持从商城操作说明检索和引用原文。商家售后政策待提供。[T14](docs/phase-14.md) 对比了 ES 简单搜索、综合搜索和混合检索的 `Recall@10`。[T15](docs/phase-15.md) 对比同一商品目录上修复前后的混合检索，附[离线核验方法](docs/perf/t15/README.md)。
