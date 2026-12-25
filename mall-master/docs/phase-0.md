# Phase 0 — 环境搭建记录

## 实测环境

| 组件 | 版本 / 路径 |
|---|---|
| 源码分支 | master（Spring Boot 3.5.14，JDK 17 目标） |
| JDK | `E:\develop\jdk-17.0.21.1+2`（实际用 17，见下方踩坑） |
| Maven | `E:\develop\JetBrains\IntelliJ IDEA 2026.2.3\plugins\maven-plugin\lib\maven3\bin\mvn` (3.9.16) |
| MySQL | 8.0.46，端口 3306，密码由 MALL_DB_PASSWORD 提供 |
| Redis | 3.0.504，`C:\Program Files\Redis\redis-server.exe`，端口 6379 |
| Node | 22.23.4 |

## 启动步骤

```bash
# 1. 数据库（已导入 document/sql/mall.sql）
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS mall DEFAULT CHARACTER SET utf8mb4;"

# 2. Redis（Windows 服务方式或手动启动）
"C:\Program Files\Redis\redis-server.exe" "C:\Program Files\Redis\redis.windows.conf"

# 3. 编译（跳过 Docker 镜像构建）
mvn clean install -DskipTests -Ddocker.skip=true

# 4. 启动后台
java -jar mall-admin/target/mall-admin-1.0-SNAPSHOT.jar
```

后台地址：`http://localhost:8080`，接口文档：`http://localhost:8080/swagger-ui.html`
测试账号：`admin / 123456`

## 验证结果

- 登录接口 `POST /admin/login` 返回 `code:200` + JWT token。
- Swagger UI 与 `/v3/api-docs` 均返回 200。
- MySQL 中 `ums_admin` 表 admin 密码已重置为 BCrypt(`123456`)。

## 踩坑记录（重要）

1. **必须用 JDK 17，不能用 JDK 21**
   JDK 21 下 `bcprov-jdk18on-1.84.jar` 在 fat jar 内 JCE 验签失败（`JCE cannot authenticate the provider BC`），
   导致登录时报 401 且日志出现 `JarException: ... unsigned entries - META-INF/services/java.security.Provider`。
   切到 JDK 17 后立即正常。

2. **Maven 构建要加 `-Ddocker.skip=true`**
   父 pom 硬编码 `docker.host = 192.168.3.101:2375`，`mvn install` 默认会尝试构建 Docker 镜像并超时失败。

3. **application-dev.yml 数据库密码**
   启动前通过环境变量 `MALL_DB_PASSWORD` 设置数据库密码。

4. **Redis 缓存导致密码修改不生效**
   `getAdminByUsername` 先读 Redis 缓存 `mall:ums:admin:admin`。改数据库密码后必须清缓存（`redis-cli FLUSHALL`）或重启服务。

5. **Redis 版本偏低（3.0.504）**
   winget 只有老版本，Phase 7 秒杀的 Lua 脚本能力有限，届时需评估是否换成更高版本。
