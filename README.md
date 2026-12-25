# JoyMall · 悦购商城

JoyMall 是一个全栈电商项目。用户可以在商城里搜索商品、咨询 AI 导购、参与秒杀和下单。运营人员可以在管理后台维护商品、生成商品文案、查看秒杀对账结果。

## 代码与文档

| 目录 | 技术栈 | 开发环境服务 |
| --- | --- | --- |
| [商城前端](mall-app-web) | uni-app、Vue 3、TypeScript | 对接商城 API 和 AI 服务 |
| [管理后台](mall-admin-web) | Vue 3、Element Plus、Vite | 对接后台 API |
| [后端](mall-master) | Java 17、Spring Boot 3.5、MyBatis | 管理 8080、检索 8081、AI 8083、商城 8085 |

- **秒杀与对账**。Redis Lua 预扣库存，RabbitMQ 异步处理订单，数据库唯一索引限制重复购买。见 [系统架构](mall-master/docs/architecture.md) 和 [秒杀实测](mall-master/docs/phase-7.1.md)。
- **导购与检索**。支持关键词和向量检索结果融合。开发环境默认使用模拟 AI 响应，无需外部模型密钥。见 [设计说明](mall-master/docs/design-ab.md)。
- **性能验证**。[导购和混合检索实测](mall-master/docs/phase-8.md) 使用含 20 件商品的本机 ES 索引和模拟向量结果。预热后 16 个客户端下，关键词搜索与混合检索三轮 P95 中位数分别为 94.584 和 258.748 毫秒。72 次故障测试均返回降级商品卡。详见[性能报告](mall-master/docs/performance-report.md)和[离线复核命令](mall-master/docs/perf/t08/README.md)。

## 本地运行

准备 JDK 17、Maven 3.9、Node.js 22、MySQL 8、Redis、RabbitMQ、MongoDB 和 Elasticsearch 7.17.3。文件上传可配置 MinIO。

### 1. 初始化数据库

在独立的空数据库 `mall` 中依次执行 [mall.sql](mall-master/document/sql/mall.sql)、[ai_ddl.sql](mall-master/document/sql/ai_ddl.sql) 和 [seckill_ddl.sql](mall-master/document/sql/seckill_ddl.sql)。基础脚本包含删表语句，请勿对已有业务库执行。

### 2. 配置并启动后端

在启动服务的终端或 IDE 中设置以下环境变量。开发配置默认连接本机 MySQL，用户名为 `root`，可用 `SPRING_DATASOURCE_USERNAME` 覆盖。

| 环境变量 | 用途 |
| --- | --- |
| `MALL_DB_PASSWORD` | MySQL 登录密码 |
| `MALL_ADMIN_JWT_SECRET` | 管理后台 JWT 签名密钥 |
| `MALL_PORTAL_JWT_SECRET` | 商城 JWT 签名密钥 |
| `MALL_AI_JWT_SECRET` | AI 服务 JWT 签名密钥 |

为三个服务分别生成独立的随机密钥。请勿将真实凭据写入仓库。各模块的 `application-dev.yml` 包含本地中间件示例配置，部署前请替换默认账号和密码。

在仓库根目录构建后端。

```sh
cd mall-master
mvn package -DskipTests "-Ddocker.skip=true"
```

在 `mall-master` 目录下分别打开终端，每个终端运行一条命令。

```sh
java -jar mall-admin/target/mall-admin-1.0-SNAPSHOT.jar
java -jar mall-portal/target/mall-portal-1.0-SNAPSHOT.jar
java -jar mall-search/target/mall-search-1.0-SNAPSHOT.jar
java -jar mall-ai/target/mall-ai-1.0-SNAPSHOT.jar
```

### 3. 启动前端

在两个前端目录分别执行 `npm ci`，然后在 `mall-admin-web` 运行 `npm run dev`，在 `mall-app-web` 运行 `npm run dev:h5`。使用终端打印的地址访问。生产构建前请检查两个项目的 `.env.production`，将上游示例 API 地址换成自己的服务地址。

## 项目来源

本项目基于 macrozheng 的 [mall](https://github.com/macrozheng/mall)、[mall-admin-web](https://github.com/macrozheng/mall-admin-web) 和 [mall-app-web](https://github.com/macrozheng/mall-app-web) 二次开发，保留各子项目的原始许可证和说明。JoyMall 将三个项目合并维护，并扩展了 AI 导购、混合检索、秒杀和对账功能。详见 [Apache License 2.0](LICENSE)。
