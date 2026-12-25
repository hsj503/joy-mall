# T07.1 秒杀接口长尾延迟与订单核对

2026-12-24，在同一台开发机上对照 [T07](phase-7.md) 的 4 消费者配置与本次改动。预热后，每轮由 1000 个预连接客户端突发请求 `POST /portal/seckill/order`。**最终组 5 轮首批 HTTP P99 均低于 1 秒，最慢一轮为 894.740 ms。** 冷启动、持续负载和异步落库需分别看待。

## 两组完整试验

每组先跑 250、500 客户端各一轮，随后跑 5 轮 1000 客户端。每轮换新活动，首批请求完成后由相同会员重放。下表仅比较 1000 客户端首批，除逐轮列外，各项指标分别取 5 轮中位数。每轮 666 次获准排队、334 次售罄，未出现系统或非预期业务错误。

| 组别及原始记录 | 活动 | 成功 QPS | P95 ms | P99 ms | 逐轮 P99 ms | 首次观测全部落库 ms |
|---|---|---:|---:|---:|---|---:|
| [改动前](perf/raw/t071-before/) | 38–42 | 527.259 | 1224.443 | 1250.025 | 1313.690 / 1503.865 / 1250.025 / 1080.993 / 1193.859 | 4393.020 |
| [最终组](perf/raw/t071-final/) | 51–55 | 988.286 | 658.621 | 664.477 | 894.740 / 664.477 / 598.601 / 621.637 / 700.584 | 2653.091 |

首批 HTTP P99 中位数下降 46.84%，单批成功 QPS 中位数提高 87.44%。最终组刚启动的 [250 客户端首批](perf/raw/t071-final/1-c250.json) P99 为 2049.743 ms。**低于 1 秒的结论仅适用于上述预热后的五轮。**

## 保留一次失败的中间试验

[中间组](perf/raw/t071-after/) 使用新的验签和接口日志代码，MQ 消费日志仍为 INFO。预热后活动 45–47 的首批 P99 分别为 874.917、807.190、761.887 ms。[活动 48](perf/raw/t071-after/6-c1000.json) 的 P99 达到 2723.633 ms，出现非预期业务码。工具停止重放该轮，也没有继续第五轮。该组未计入完整的五轮对照。

- HTTP 状态均为 200。业务结果为 466 次获准、334 次售罄、200 次状态待确认（`20004`）。该轮错误率 20%，**判为失败**。日志中有 200 次发布确认超时，投递状态未知的 200 个会员与返回该码的会员逐一匹配。
- 订单表最终有 666 笔，会员集合恰为 466 名获准会员与 200 名状态待确认会员的并集。相对于获准集合多出的 200 笔保留在 `reconcile.unexpected` 中。确认超时后应查询订单结果，不能据此直接回补库存或把请求计为成功。
- [等待事件](perf/raw/t071-after/waits.tsv) 中，该窗口内 AMQP 连接单次读取最长 1947.477 ms，消费线程在日志调用中单次停驻最长 2040.546 ms，HTTP 发布等待最长 1504.158 ms。通道确认栈有 355 个监视器等待事件，GC 暂停累计 29.579 ms。多处等待时间重叠，尚无法确定单一原因。最终组没有再次观测到超时，仍需更长时间的验证。

## 代码调整与采样

- [JWT 过滤器](../mall-security/src/main/java/com/macro/mall/security/component/JwtAuthenticationTokenFilter.java) 调用 [JwtTokenUtil](../mall-security/src/main/java/com/macro/mall/security/util/JwtTokenUtil.java)，在一次认证内复用已验签载荷。每次认证仍查询用户，检查主体和启用状态，在查询前后检查有效期。令牌刷新也复用本次验签结果。移除逐请求用户名日志，验签失败日志不再写入令牌。共享安全模块的改动对使用该过滤器的服务生效。
- [WebLogAspect](../mall-common/src/main/java/com/macro/mall/common/log/WebLogAspect.java) 在 INFO 关闭时直接调用业务方法，跳过日志参数收集和返回体序列化。仅 [portal 的 perf 配置](../mall-portal/src/main/resources/application-perf.yml) 关闭接口日志，将 MQ 消费日志设为 WARN，保留告警和错误。没有提高 1500 ms 发布确认超时，也没有绕过限流、幂等、Lua 预扣、发布确认或关单。
- [改动前](perf/raw/t071-before/waits.tsv)与[最终组](perf/raw/t071-final/waits.tsv)的五个首批窗口内，鉴权日志栈的 `ThreadPark` 事件从 9177 次降至 0 次，发布栈的同类事件从 2976 次增至 4328 次。基线服务日志含 23,000 条逐请求鉴权记录。多项改动一起生效，无法将收益单独归给某一项。
- [采样工具](perf/node/WaitProfile.java) 按首批 HTTP 时间窗口截取 JFR 事件，按线程和调用栈分类。`ThreadPark`、`JavaMonitorEnter`、`SocketRead`、`FileWrite` 阈值为 2 ms，其余使用 JDK 17 的 profile 设置。总等待时长会叠加多个线程的时间，不能当作单个请求耗时。

## 订单与测量范围

| 分组（含预热） | 活动 | 请求数（含重放） | 获准 | 状态待确认 | 已关闭订单 |
|---|---|---:|---:|---:|---:|
| 改动前 | 36–42 | 11,500 | 3,829 | 0 | 3,829 |
| 中间组 | 43–48 | 8,500 | 2,963 | 200 | 3,163 |
| 最终组 | 49–55 | 11,500 | 3,829 | 0 | 3,829 |
| 合计 | 20 个活动 | 31,500 | 10,621 | 200 | 10,821 |

逐活动、逐会员比对，10,621 次获准全部落库。样本内未发现超卖、获准后丢单或重复订单。19 个完整活动的重放均未再次获准。最终 10,821 笔订单全部关闭，20 个活动 Redis 库存均恢复到配置值，下单、延迟、关单队列的末次快照均无待投递和未确认消息。保留测试会员、活动和订单。

- 同机运行 Windows 11、i9-12900H、可见内存约 31.8 GiB、JDK 17.0.21.1、Node 24.21.0。admin 和 portal 均绑定回环地址，使用 `-Xms256m -Xmx512m`。每组重启 portal，保留 4 个落单和 1 个关单消费者，队列 TTL 为 10 秒。三组顺序执行，使用相同的 1000 个专用会员、派发顺序、SKU 98 和库存规则 `floor(2N/3)`。
- 首批 P95/P99 含售罄响应，从客户端创建请求到读取完整响应，按 `(N-1) × p` 线性插值。排除 TCP 预连和异步落库。成功 QPS 为获准数除以从开始派发到接收最后响应的秒数，不能外推到持续吞吐或生产环境。
- 落库观测从创建连接前开始。首批完成后查一次，重放后约每 300 ms 加查询耗时采样一次。首次观测全部落库是包含采样间隔的整批耗时上界。未测队列深度峰值。

## 验证与复现

在仓库根目录按[离线核对与复现说明](perf/node/README.md)运行。常规验算拒绝不完整批次，活动 48 必须单独审计。日志位于本机工作区根目录的 `t071-before.log`、`t071-after.log`、`t071-final.log` 和 `t071-full.log`。仅归档批次 JSON 和等待汇总，私有凭证和原始 JFR 已清理。

JDK 17 下 9 个模块打包成功。135 项测试通过，失败、错误和跳过均为 0，含 3 项 `SeckillInfrastructureIT`。新增 [4 项认证测试](../mall-security/src/test/java/com/macro/mall/security/component/JwtAuthenticationTokenFilterTest.java) 和 [1 项日志切面测试](../mall-common/src/test/java/com/macro/mall/common/log/WebLogAspectTest.java)。使用已有 10 秒延迟队列，命令如下。

```powershell
mvn package '-Ddocker.skip=true' '-DskipTests=false' '-Dmall.order.close.delay-ms=10000' '-Dtest=**/*Test,**/*Tests,**/SeckillInfrastructureIT' '-Dsurefire.failIfNoSpecifiedTests=false'
```
