# T08 本机验证工具

[结果和测量范围](../../phase-8.md)包括模拟导购、真实 ES 查询、受控 HTTP 响应和原始记录链接。以下命令在 `mall-master` 运行。

## 离线复核

使用 Node 24.21.0，无需安装第三方包或启动服务。

```sh
node --test docs/perf/t08/metrics.test.mjs
node docs/perf/t08/verify.mjs
```

脚本按请求复算 QPS 和分位数，校验响应结构、业务码、降级标志、ES 查询计数、测试服务调用数和优化前后的商品顺序，再核对 [SQL 汇总](../raw/t08-audit.json)。针对归档数据断言四个关键词对应的候选数量。换数据集时要重新核对候选，避免将兜底命中计为双路成功。

## 重新采样

以下步骤仅用于已获授权的隔离开发环境，会生成会话、消息和日志。不要连接线上数据库或共享消费者。使用单独的输出目录，保留所有历史结果。启动应用前按[仓库说明](../../../../README.md)在进程内提供数据库密码和 JWT 密钥，禁止提交凭证。

1. 使用 JDK 17 及 Maven 3.9，在改动前和改动后的工作目录分别运行 `mvn package -pl mall-ai,mall-search -am -DskipTests -Ddocker.skip=true`，分开保留两版应用包。全程使用本阶段的 Node 工具。
2. 从本地测试会员池选择 456 个连续的测试编号。下文 `$firstMember` 为第一个编号。检查这些编号属于测试会员。使用 MySQL 8 客户端，在同一连接执行 `SET @firstMember = ...` 和 `SOURCE docs/perf/t08/seed.sql`，将省略号替换为该编号。先确认 `joymall_t08` 不存在，任何错误立即停止。该脚本只从开发库 `mall` 复制表结构和上架商品，新建两组各 64 个合成会话，每个会话预置 512 条消息。
3. 使用回环地址上的独立 ES 7.17.3 节点，集群名 `joymall-t08`、HTTP 端口 19200、传输端口 19300，使用独立数据目录。先建空 `pms`，使用与原开发环境一致的 mapping，1 主分片、0 副本。将 `settings.analysis.analyzer.ik_max_word.type` 配为 `standard`。本次从原节点只读获取 `GET /pms/_mapping` 中的 `pms.mappings`，只向独立节点写入。不要重新创建原索引。
4. 启动 `mall-search`，端口 18081，指向上述独立 ES，数据库读取开发库上架商品。传入 `--spring.rabbitmq.listener.simple.auto-startup=false`，避免消费已有同步消息。确认服务连接到测试节点后，调用一次本机 `POST /esProduct/importAll`。刷新测试索引，检查有 20 件商品。脚本依赖独占索引的查询计数，采样期间避免其他访问。
5. Redis 使用空闲的 DB 14。RabbitMQ 使用本机开发配置，确认 `mall.ai.log.queue` 无积压、无其他消费者。每次仅启动一份 `mall-ai`。所有 JVM 使用 `-Xms256m -Xmx512m`，应用统一使用 `--spring.profiles.active=dev --server.address=127.0.0.1 --spring.elasticsearch.uris=http://127.0.0.1:19200 --logging.level.com.macro.mall=info --logging.level.com.macro.mall.common.log=off`。

AI 服务使用以下额外参数。全程保持外部 API Key 和应用 ID 为空。仅最后一组使用本地协议测试服务，`t08-local` 是脚本内部的数据集名称。

```text
--server.port=18083
--spring.datasource.url=jdbc:mysql://127.0.0.1:3306/joymall_t08?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
--spring.data.redis.database=14
--ai.search.base-url=http://127.0.0.1:18081
--ai.dify.base-url=http://127.0.0.1:18086/v1
--ai.dify.api-key=
--ai.dify.app-id=
--ai.fastgpt.api-key=
```

各组按下表顺序启动，运行完等待日志队列清空后停止该进程。每个输出目录必须是新路径。在 PowerShell 中将带有 `&` 的 JDBC 参数整体加引号。

| 应用和参数 | 采样命令 |
|---|---|
| 原版 `--ai.provider.mock-mode=true` | `node docs/perf/t08/run.mjs before $beforeDir $firstMember` |
| 优化版 `--ai.provider.mock-mode=true` | `node docs/perf/t08/run.mjs after $afterDir $firstMember` |
| 优化版 `--ai.provider.mock-mode=false --ai.dify.dataset-id=t08-local` | `node docs/perf/t08/run.mjs integrated $integratedDir $firstMember` |

- 两组 mock 正式采样前均用手机、小米、华为、苹果、三星、耳机依次试查 `/search/hybrid`，参数 `topN=10`。两组都会额外执行编号 0 的预热轮。测量词按手机、小米、华为、三星循环，聊天固定提问“手机”，空回答使用专用探针。会员编号同时传入请求头和请求体，保留每会员每分钟 10 次的限制。
- 完成 after 组后、停服前，先读 `GET /ai/session/65/messages`，再以编号 `$firstMember + 64` 向 `POST /ai/chat` 传入相同的 `X-Member-Id` 和 `memberId`，指定 `sessionId=65`、`question=再便宜点`、`topN=3`。核对会话从 520 条增至 522 条，最后两条分别为用户追问和助手回答。这一次额外验证计入 SQL 对账，排除在性能统计外。
- integrated 组由脚本在 127.0.0.1:18086 临时启动本地服务并在结束时关闭。通过真实 `/esProduct/search/simple` 查询预先生成四组固定候选，取前 3 个倒序返回。模拟回答、503、延迟 9.5 秒三种响应，网关仍使用 8 秒超时。脚本会写入当前批次再检查，遇到异常停止。
- 最后等待日志队列排空，在 `joymall_t08` 运行 [audit.sql](audit.sql)。将结果保存为独立 JSON，使用与已归档结果相同的目录结构离线复核。不要覆盖本仓库的旧样本。
