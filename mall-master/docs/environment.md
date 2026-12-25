# 本机开发环境清单（2026-12-10）

## 安装位置

| 组件 | 版本 | 安装位置 | 状态 |
|---|---|---|---|
| JDK | 17.0.21.1 | `E:\develop\jdk-17.0.21.1+2` | ✅ 必须用这个，不能用 JDK 21 |
| JDK（系统默认） | 21.0.12.1 | `E:\develop\Java\jdk-21.0.12.1` | ⚠️ 与 BCrypt 不兼容，别用来启动 |
| Maven | 3.9.16 | `E:\develop\JetBrains\IntelliJ IDEA 2026.2.3\plugins\maven-plugin\lib\maven3` | ✅ IDEA 自带 |
| MySQL | 8.0.46 | `E:\develop\MySQL\MySQL Server 8.0` | ✅ 端口 3306，root / $MALL_DB_PASSWORD |
| Redis | 3.0.504 | `C:\Program Files\Redis` | ✅ 端口 6379，无密码 |
| Elasticsearch | 7.17.3 | `E:\develop\elasticsearch-7.17.3` | ✅ 端口 9200/9300 |
| RabbitMQ | 3.13.7 | `C:\Program Files\RabbitMQ Server\rabbitmq_server-3.13.7` | ✅ 端口 5672 |
| Erlang | 26.2.5.21 | `C:\Program Files\Erlang OTP` | ✅ RabbitMQ 依赖 |
| MongoDB | 9.0.9 | `C:\Program Files\MongoDB\Server\9.0` | ✅ 端口 27017 |
| Node | 22.23.4 | 系统 PATH | ✅ |

## 服务启动命令

```bash
# MySQL：已作为 Windows 服务运行
# Redis：
"C:\Program Files\Redis\redis-server.exe" "C:\Program Files\Redis\redis.windows.conf"

# Elasticsearch（需 JDK 17，已关闭 ML）：
set JAVA_HOME=E:\develop\jdk-17.0.21.1+2
E:\develop\elasticsearch-7.17.3\bin\elasticsearch.bat

# RabbitMQ（需 ERLANG_HOME）：
set ERLANG_HOME=C:\Program Files\Erlang OTP
"C:\Program Files\RabbitMQ Server\rabbitmq_server-3.13.7\sbin\rabbitmq-server.bat"

# MongoDB：Windows 服务，已运行

# mall-admin：
set JAVA_HOME=E:\develop\jdk-17.0.21.1+2
java -jar mall-master\mall-admin\target\mall-admin-1.0-SNAPSHOT.jar
```

## 特殊配置说明

1. **ES 关闭机器学习**：`E:\develop\elasticsearch-7.17.3\config\elasticsearch.yml` 末尾加了
   `xpack.ml.enabled: false`。不关的话 Windows 上 ML native code 启动失败。

2. **RabbitMQ 版本**：项目原本指定 3.10.5，实际装 3.13.7（配 Erlang 26）。
   Spring AMQP 客户端兼容，业务代码不受影响；管理插件已启用，重启 RabbitMQ 后
   访问 `http://localhost:15672`（默认 guest/guest）。

3. **MongoDB 9.0**：项目原本指定 5.0，实际装 9.0.9。mall 只用来存少量文档，
   兼容性没问题。没装 mongosh 客户端，不影响项目。

4. **Redis 3.0**：winget 只有老版本。Phase 7 秒杀要用的 Lua 脚本能力够用，
   但 `SETNX + EX` 之类新语法要注意；如果发现不兼容再换更高版本。

5. **Redis 缓存**：改数据库里 user/admin 信息后，要 `redis-cli FLUSHALL` 或重启服务，
   否则登录还读旧密码。

## 验证结果（2026-12-10 16:50）

所有端口已确认 LISTENING：3306 / 6379 / 9200 / 9300 / 5672 / 27017 / 8080。
`mall-admin` 登录接口返回 `code:200` + JWT。
