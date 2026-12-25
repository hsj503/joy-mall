# T07 与 T07.1 秒杀突发测试

在 mall-master 根目录使用 Node 24.21.0 运行。脚本只访问回环地址，无需 npm 安装依赖。仅在已获授权的本地开发环境运行写入步骤。每轮会新建专用活动和订单，准备阶段会注册专用会员。脚本不会删除业务数据。

## 只读复核已保存结果

```powershell
node docs/perf/node/verify.mjs docs/perf/raw/t07-pilot docs/perf/raw/t07-base docs/perf/raw/t07-info docs/perf/raw/t07-info-runs docs/perf/raw/t07-workers docs/perf/raw/t07-bounded docs/perf/raw/t07-channels
```

无需启动应用、访问数据库或提供凭证。输出列按顺序为活动、客户端数、库存、首轮成功 QPS、首轮 P95、首轮 P99、成功子集 P99、首次观测已落满的时间、最终快照时间和落单消费者数。时间单位均为毫秒。逐会员校验会检查首轮和重放的业务码、最终订单集合、关单状态、库存及队列快照。结果解读见 [T07 说明](../../phase-7.md)。

验算工具会单独列出关单期间前后订单数均等于库存的孤立空读，并在汇总中计为 `emptySamples`。这段时间不适合计算关单速率。订单数减少、末次快照不完整或获准会员与落库会员不符会令校验失败。

### T07.1 两组对照

在仓库根目录执行以下命令可离线重算 [T07.1 结果](../../phase-7.1.md)。脚本会先调用逐会员核验，再检查两组的会员顺序、库存、初始队列和消费者数是否一致。汇总只取每组 1000 客户端的首轮，重放单独核验。

```powershell
node docs/perf/node/compare.mjs docs/perf/raw/t071-before docs/perf/raw/t071-final
node docs/perf/node/verify.mjs docs/perf/raw/t071-after/1-c250.json docs/perf/raw/t071-after/2-c500.json docs/perf/raw/t071-after/3-c1000.json docs/perf/raw/t071-after/4-c1000.json docs/perf/raw/t071-after/5-c1000.json
node docs/perf/node/audit-uncertain.mjs docs/perf/raw/t071-after/6-c1000.json
```

中间组 `t071-after` 的活动 48 发生发布确认超时，脚本按设计在重放前停下。常规验算该目录应失败。单独的核对命令检查已关闭订单是否与成功及状态未知的会员集合完全匹配，保留 `performance: FAILED` 结论。不得将超时请求改写为成功。

## 重新运行

1. 仅使用本机测试库和开发环境模拟验证码服务。确认 MySQL 的 mall 库有 SKU 98，Redis DB 0、MongoDB 和 RabbitMQ 已启动，管理接口可用。当前脚本检查已有延迟队列 TTL 为 10000 ms。若参数不同，保留原队列并使用独立环境。不要清空 Redis。
2. JDK 17 打包后启动 admin 8080、portal 8085，绑定 127.0.0.1。portal 传入 `--mall.order.close.delay-ms=10000`。T07 说明列出各组配置，切换前等待当前批次全部关单、队列排空，确保只有一个 portal 实例消费。开发环境请求日志可能含登录参数，禁用两个服务的 WebLogAspect 日志并妥善保护其余日志。
3. 在仓库外创建仅当前用户可读的私有目录。其 `local.json` 需要字符串字段 `mysql`、`redis`（本机 mysql.exe、redis-cli.exe 的可信绝对路径）、`dbPassword`（本机开发库 root）、`mqUser`、`mqPassword` 和 `adminPassword`（本机测试管理员）。不要在命令行输入密码或将私有目录加入版本库。服务端与本机时区使用 UTC+8。
4. 下面的 `$private` 指向该目录，`$newResults` 是尚不存在的输出目录。先用 0 做预检，再按需创建 1 到 1000 个测试会员。准备工具仅保存会员 ID 与授权头到私有 `members.json`，不保留随机密码。过期令牌不能继续使用。回收本次私有文件前先完成全部实验。

```powershell
node docs/perf/node/prepare.mjs $private 0
node docs/perf/node/prepare.mjs $private 1000
node docs/perf/node/burst.mjs $private $newResults 250,500,1000,1000,1000
node docs/perf/node/verify.mjs $newResults
```

每个批次先发不同会员请求，随即以相同会员列表重放。每个请求都携带真实登录令牌和对应会员 ID。脚本等待数据库关单并检查库存及三条队列。检查不通过时保留当前文件并停止升压。工具不会修改限流参数，也不会预热已使用过的活动。批次结束后请将专用活动纳入演示数据隔离范围。

如果中断前已保存 `final.rows` 但尚未写入 `after`，可在队列空闲时执行 `node docs/perf/node/recheck.mjs $private $file`。它只读查询该活动，逐行比对数据库，通过后创建独立的 `.recheck` 文件。晚取快照可能对应后续的消费者配置。其他不完整批次保留原件、单独说明，不纳入已验证结果。

## T07.1 JVM 采样

每次复测都使用 JDK 17。以下命令生成同一份 JFR 采样配置，原始录制保存在仓库外。JFR 可能包含启动参数和环境信息，切勿上传或提交。仅在本机、已获授权的压测进程上使用。

```powershell
$env:JAVA_HOME = 'E:/develop/jdk-17.0.21.1+2'
& "$env:JAVA_HOME/bin/jfr.exe" configure --input "$env:JAVA_HOME/lib/jfr/profile.jfc" --output ../t071-sample.jfc 'jdk.ThreadPark#threshold=2 ms' 'jdk.JavaMonitorEnter#threshold=2 ms' 'jdk.SocketRead#threshold=2 ms' 'jdk.FileWrite#threshold=2 ms'
```

启动 portal 时在 `-jar` 前加 `-Xms256m -Xmx512m -XX:StartFlightRecording=name=seckill,settings=../t071-sample.jfc,maxsize=96m -XX:FlightRecorderOptions=stackdepth=96`。各组共用参数 `--spring.profiles.active=dev,perf --server.address=127.0.0.1 --mall.order.close.delay-ms=10000 --logging.level.com.macro.mall.common.log=off`。后台服务也关闭接口日志。各组共用同一个会员池，分别启动独立的 portal 进程。

| 组别 | portal 构建版本 | MQ 日志参数 |
|---|---|---|
| 改动前 | T07 阶段原包 | INFO，沿用 T07 配置 |
| 中间组 | T07.1 | `--logging.level.com.macro.mall.portal.mq=info` |
| 最终组 | T07.1 | `--logging.level.com.macro.mall.portal.mq=warn`，与当前 perf 默认值相同 |

工具均使用本阶段版本，以便记录采样所需的批次时间。下列命令中的 `$portalPid` 指向本组进程，`$recording` 指向本组仓库外的新录制文件绝对路径。每组使用不同的 `$newResults`。遇到异常时，停止继续发压，导出录制并单独核对该轮数据。

```powershell
node docs/perf/node/burst.mjs $private $newResults 250,500,1000,1000,1000,1000,1000
& "$env:JAVA_HOME/bin/jcmd.exe" $portalPid JFR.dump name=seckill "filename=$recording"
node docs/perf/node/profile.mjs $newResults $recording "$newResults/waits.tsv"
```

`profile.mjs` 读取 JSON 中的本机批次起始时间和持续时间，用 JDK 17 直接运行 `WaitProfile.java`，仅输出与 1000 客户端首轮窗口重叠的事件汇总。运行 `compare.mjs` 时传入改动前和最终组两个完整目录。请求耗时使用单调时钟，跨进程对齐依赖同一台机器的系统时间。
