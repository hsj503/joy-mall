# JoyMall 本地启动指南

[返回项目首页](../README.md) · [查看启动脚本](dev.ps1)

在 Windows 上用 **PowerShell 7.4+**（`pwsh`）打开仓库根目录。启动器管理四个 Spring Boot 服务和两个前端开发服务器，所有应用只监听 `127.0.0.1`。请先自行启动本机中间件。

**已经初始化过**的环境可在保留原环境变量的终端运行以下命令。示例使用 10 秒关单，已有队列请按第 1 节改成对应毫秒数。

```powershell
.\scripts\dev.ps1 -Action start -DelayMs 10000
.\scripts\dev.ps1 -Action status
```

| 页面 | 地址 | 后端 |
| --- | --- | --- |
| 商城 H5 | [打开商城](http://127.0.0.1:5173/) | portal 8085、AI 8083、检索 8081 |
| 运营后台 | [打开后台](http://127.0.0.1:5174/) | admin 8080 |

## 1. 准备开发环境

使用完整的 JDK 17、Maven 3.9、Node.js 22.12+ 和 npm。Node.js 20.x 需至少 20.19。只有后端时可以省去 Node.js 和 npm。脚本通过 `-MavenPath`、`MAVEN_HOME\bin\mvn.cmd`、`PATH` 依次定位 Maven。

建议给演示分配独立的本机实例、数据库和消息队列。启动后的消费者和定时任务会处理已有消息和活动。下表列出 `dev` 配置及可在当前 PowerShell 会话设置的覆盖项。

| 依赖 | 默认配置 | 常用环境变量 |
| --- | --- | --- |
| MySQL 8 | 3306，库 `mall` | `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`MALL_DB_PASSWORD` |
| Redis | 6379，库 0 | `SPRING_DATA_REDIS_PORT`、`SPRING_DATA_REDIS_DATABASE` |
| RabbitMQ | 5672，虚拟主机 `/` | `SPRING_RABBITMQ_PORT`、`SPRING_RABBITMQ_VIRTUAL_HOST` |
| MongoDB | 27017，库 `mall-port` | `SPRING_DATA_MONGODB_URI` 或 `SPRING_DATA_MONGODB_PORT` 和 `SPRING_DATA_MONGODB_DATABASE` |
| Elasticsearch 7.17.3 | 9200，索引 `pms` | `SPRING_ELASTICSEARCH_URIS` |

**先确定关单时间。** 在 RabbitMQ 管理界面检查目标虚拟主机的 `mall.order.delay.queue`。首次启动会自动声明队列。已有队列时，`-DelayMs` 必须与队列参数 `x-message-ttl` 相同，否则可能出现 `PRECONDITION_FAILED`。不传参数时为 `900000` 毫秒（15 分钟）。要演示 10 秒关单，请使用空的独立虚拟主机或已有 `10000` 毫秒队列的环境。不要删除或清空已有队列。

## 2. 设置本机变量

后续命令在同一个 PowerShell 窗口执行。已由本地密钥管理工具注入的变量可以保留。以下示例只在当前进程及子进程中设置变量。

```powershell
$env:JAVA_HOME = Read-Host 'JDK 17 根目录'
$env:SPRING_DATASOURCE_USERNAME = Read-Host '本机 MySQL 用户名'
$env:MALL_DB_PASSWORD = Read-Host '本机 MySQL 密码' -MaskInput

$keys = 'MALL_ADMIN_JWT_SECRET', 'MALL_PORTAL_JWT_SECRET', 'MALL_AI_JWT_SECRET', 'MALL_AI_COPY_KEY'
foreach ($name in $keys) {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name))) {
        $secret = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
        [Environment]::SetEnvironmentVariable($name, $secret, 'Process')
    }
}
```

- `MALL_DB_PASSWORD` 和三个独立的 JWT 签名密钥必填。新窗口重新生成密钥后，重启全部后端并重新登录。
- `MALL_AI_COPY_KEY` 由 admin 和 mall-ai 共享，缺失时后台 AI 文案鉴权无法通过。请勿将密钥放进 `VITE_*`、命令参数、日志或仓库。
- 如需真实大模型，在启动前按[模型接入指南](../mall-master/docs/phase-11.md)设置 `MALL_AI_MOCK`、`MALL_AI_PROVIDER` 和模型专用密钥。它和服务间密钥用途不同。
- 如需真实向量检索，在启动商城前按 [T12 安装说明](../mall-master/docs/phase-12.md)启动本机 BGE-M3 与 Qdrant。`MALL_AI_VECTOR_ENABLED=true` 与 `MALL_AI_MOCK=false` 同时生效，单独调用 `/search/hybrid` 无需付费模型密钥。
- [T13 订单问答](../mall-master/docs/phase-13.md)默认用本地关键词和原文，无需额外密钥或导入数据。启用 T12 后自动建立独立的帮助向量集合。按 T11 配置直连模型后可摘录原文。
- 默认连接 `127.0.0.1:3306` 的 `mall` 库。若需更换端口或库名，请同步调整下方 JDBC 地址和下一节的客户端连接、建库命令。

```powershell
$env:SPRING_DATASOURCE_URL = 'jdbc:mysql://127.0.0.1:3306/mall?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
```

## 3. 首次初始化 MySQL

> **只对全新的空库执行。** [mall.sql](../mall-master/document/sql/mall.sql) 含有 `DROP TABLE`。已初始化的库请跳过本节。若建库报错，请停止并选择未使用的库名。

在仓库根目录运行 MySQL 命令行客户端，在提示时输入密码。以下步骤采用默认库名 `mall`，若已覆盖 JDBC 地址请保持一致。

```powershell
mysql.exe --host=127.0.0.1 --port=3306 --user=$env:SPRING_DATASOURCE_USERNAME --password --default-character-set=utf8mb4
```

在 MySQL 提示符中先单独执行建库语句。

```sql
CREATE DATABASE mall CHARACTER SET utf8mb4;
```

确认成功后逐行执行。先导入基础表和样例商品，再导入 [AI 表](../mall-master/document/sql/ai_ddl.sql) 和 [秒杀表](../mall-master/document/sql/seckill_ddl.sql)。最后一条查询应返回 6。

```sql
USE mall;
SOURCE mall-master/document/sql/mall.sql
SOURCE mall-master/document/sql/ai_ddl.sql
SOURCE mall-master/document/sql/seckill_ddl.sql
SELECT COUNT(*) FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name IN
('ai_call_log', 'ai_chat_session', 'ai_chat_message', 'ai_search_feedback', 'seckill_activity', 'seckill_order');
exit
```

## 4. 准备搜索索引

[商品映射](../mall-master/mall-search/src/main/java/com/macro/mall/search/domain/EsProduct.java) 使用 `ik_max_word`。若专用开发节点已安装匹配 ES 7.17.3 的 IK 插件，或已有兼容的开发索引，可直接进入第 5 节。

**无 IK 的本地演示**可以在独立节点上预建 `pms`，仅在该索引内将 `ik_max_word` 定义为标准分析器。这会改变中文分词和召回效果，不能据此评价 IK 检索质量。

另开一个 PowerShell 窗口，用干净的 ES 7.17.3 发行包启动独立节点。确认以下数据目录和端口未被其他实例使用。运行期间保持该窗口打开。

```powershell
$esHome = Read-Host 'Elasticsearch 7.17.3 根目录'
$env:ES_JAVA_HOME = Read-Host 'JDK 17 根目录'
$devRoot = Join-Path $env:LOCALAPPDATA 'JoyMall\es-dev'
& "$esHome\bin\elasticsearch.bat" '-Ecluster.name=joymall-dev' '-Ediscovery.type=single-node' `
    '-Enetwork.host=127.0.0.1' '-Ehttp.port=19200' '-Etransport.port=19300' `
    "-Epath.data=$devRoot\data" "-Epath.logs=$devRoot\logs" '-Expack.ml.enabled=false'
```

回到启动应用的原窗口。每次新开终端都要重新指定该节点，避免误连默认的 9200。

```powershell
$env:SPRING_ELASTICSEARCH_URIS = 'http://127.0.0.1:19200'
```

仅在首次启动前执行以下建索引操作。若索引已存在，请核对映射，保留原有数据。

```powershell
$es = $env:SPRING_ELASTICSEARCH_URIS
$node = Invoke-RestMethod -Uri "$es/" -ErrorAction Stop
if ($node.cluster_name -ne 'joymall-dev' -or $node.version.number -ne '7.17.3') {
    throw '请检查独立开发节点的地址和版本'
}
$keyword = @{ type = 'keyword' }
$text = @{ type = 'text'; analyzer = 'ik_max_word' }
$index = @{
    settings = @{
        number_of_shards = 1
        number_of_replicas = 0
        analysis = @{ analyzer = @{ ik_max_word = @{ type = 'standard' } } }
    }
    mappings = @{ properties = @{
        name = $text
        subTitle = $text
        keywords = $text
        productSn = $keyword
        brandName = $keyword
        productCategoryName = $keyword
        attrValueList = @{ type = 'nested'; properties = @{ name = $keyword; value = $keyword } }
    } }
}
Invoke-RestMethod -Method Put -Uri "$es/pms" -ContentType 'application/json' `
    -Body ($index | ConvertTo-Json -Depth 12) -ErrorAction Stop
```

## 5. 构建、启动与验证

若第 1 节选择了其他 TTL，请同步替换下方两处 `10000`。Maven 不在环境变量中时，两条命令都可追加 `-MavenPath` 并指定 `mvn.cmd` 的完整路径。

```powershell
.\scripts\dev.ps1 -Action check -Build -Install -DelayMs 10000
.\scripts\dev.ps1 -Action start -Build -Install -DelayMs 10000
```

- `check` 只预检环境、端口和所需工具。它不会安装依赖，也无法核验数据库权限、表结构、索引或队列 TTL。
- `start -Build` 执行 `mvn package -DskipTests -Ddocker.skip=true`。`-Install` 在两个前端目录按锁文件运行 `npm ci`，会重建各自的 `node_modules`。
- 只启动四个后端可用 `-Action start -BackendOnly -Build` 并带上选定的 `-DelayMs`，不能同时传 `-Install`。应用端口就绪等待时间默认 180 秒，可用 `-TimeoutSec 300` 调整。

首次向**专用空索引**导入商品时，确认 mall-search 连接的是开发库与开发节点。以下 POST 会写入 ES，返回值中的 `data` 为导入量。索引刷新后可查询文档数。

```powershell
Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8081/esProduct/importAll'
$es = $env:SPRING_ELASTICSEARCH_URIS ?? 'http://127.0.0.1:9200'
Invoke-RestMethod -Uri "$es/pms/_count"
Invoke-RestMethod -Uri 'http://127.0.0.1:8083/ai/health'
```

启动器启用 `dev`，默认使用模拟模式。直连模型时健康检查显示所配置的厂商与模型，探针本身不会消耗模型额度。H5 开发时经同源 `/_mall-ai` 代理访问 AI，避免浏览器直接跨域请求 8083。请保持 8083 仅本机可访问，后台文案通过 admin 的 `/admin/ai/copy` 调用。

## 6. 停止与排查

```powershell
.\scripts\dev.ps1 -Action status
Get-Content .\logs\dev\mall-portal.log -Tail 50
.\scripts\dev.ps1 -Action stop
```

`status` 显示的就绪状态仅代表端口可连接。启动失败时检查仓库根目录 `logs/dev/` 下对应的 `.log`、`.err.log` 和前端 `.install.err.log`。若端口由外部进程占用，请确认来源后自行处理。

重复启动会跳过脚本已管理的运行中服务。更改环境变量、TTL、重新构建或重装依赖前先停止服务。`stop` 只结束脚本记录且身份匹配的应用，保留中间件和业务数据。独立 ES 节点可在其窗口用 Ctrl+C 停止。
