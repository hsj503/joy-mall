# T06 工程可靠性增强

本阶段延续 T01–T05 编号。变更范围为 mall-portal、mall-common、mall-admin、mall-ai 及对应测试和说明。无需数据库迁移，未修改 mall-mbg、前端或原始设计图。

## 启动与兼容性

- 后台文案需要在启动 mall-admin 和 mall-ai 前为两个进程设置同一非空环境变量 `MALL_AI_COPY_KEY`。由部署方提供随机密钥，仅在服务端注入，勿写入前端、日志或版本库。跨主机部署使用受保护的内部连接，8083 仍只允许受信网络访问。
- 后台浏览器沿用管理员 JWT 请求 `POST /admin/ai/copy`。admin 用服务间请求头 `X-Mall-Copy-Key` 转发，mall-ai 的 `POST /ai/copy` 独立校验密钥。合法请求体缺少正确密钥时返回 HTTP 401。配置为空、认证失败、超时或响应缺少文案时后台返回单层降级结果。mock 模式也要求服务间鉴权。
- portal 默认队列 TTL 保持 900000 ms。本机先前的 QA 队列为 10000 ms，本次测试以 `-Dmall.order.close.delay-ms=10000` 匹配。已有队列参数不一致时 RabbitMQ 会拒绝声明。保留原队列和消息，启动前先检查实际 TTL。
- `mall.seckill.confirm-timeout-ms` 默认 1500 ms，限制等待发布确认的时间。建立连接和发送本身另耗时间。T06 前的压测数据不覆盖新增的确认耗时。

## 行为变化

| 路径 | 实现和失败处理 |
|---|---|
| 商品详情 | `PmsPortalProductServiceImpl.detail` 每次独立组装响应。仅品牌、属性定义和属性值进入 `ProductMetadata`。价格、SKU 库存、促销和优惠券每次查库。 |
| 热点回源 | `SeckillCacheServiceImpl` 用 Caffeine 按完整 key 合并本机并发请求，再读 Redis。持锁者二次检查，其他节点最多等待三次，每次 20 ms，然后可回源。Redis 写入、解锁异常不会触发第二次查库。 |
| 商品编辑 | `PmsProductServiceImpl.update` 在事务提交后删除 Redis 商品缓存。本地缓存默认 5 秒。品牌或属性独立编辑、失效失败、并发旧读回填时，静态描述仍可能保留到 Redis TTL（默认 300 秒加 0–29 秒抖动）和本地缓存到期。 |
| 秒杀发布 | `SeckillPublisher` 检查 correlated confirm 和 mandatory return。确认且未退回才返回排队成功。序列化失败、建连失败或无匹配路由时，`seckill_cancel_reservation.lua` 检查会员标记，归一化回补库存并移除标记，重复补偿不会再次加库存。 |
| 确认不明 | 超时、连接中断或负确认可能伴随实际送达。保留预扣和会员标记，返回 20004 并提示查询结果。按日志的 activityId、memberId、orderNo 核对 MQ、数据库与 Redis。对账只告警，无法自动修复悬挂预扣。 |
| 延迟关单 | `SeckillOrderConsumer` 只在 INSERT IGNORE 返回 1 后发布延迟消息。发布确认失败回滚 MySQL 事务，每次投递最多尝试 3 次，间隔 250、500 ms。耗尽后异常交回监听容器，默认重入队。关单仍使用队列 TTL + DLX、条件更新和独立回补脚本，保留一人一单标记。 |

MySQL 提交和 RabbitMQ 确认之间仍有故障窗口。重复关单消息靠订单状态条件更新去重。持续故障可导致反复重投，应监控下单队列积压和投递错误。数据库关单成功但 Redis 回补失败时沿用异常日志与人工对账。没有新增自动修复或数据库扫表关单。

## 验证

在后端仓库根目录使用 JDK 17 和 Maven 3.9.16。完整验证显式包含按需运行的 `SeckillInfrastructureIT`。运行前确认本机 MySQL、Redis、RabbitMQ、MongoDB 和 Elasticsearch 在线，队列 TTL 参数按实际环境填写。

```powershell
mvn test '-Ddocker.skip=true' '-DskipTests=false' '-Dmall.order.close.delay-ms=10000' '-Dtest=**/*Test,**/*Tests,**/SeckillInfrastructureIT' '-Dsurefire.failIfNoSpecifiedTests=false'
mvn package '-Ddocker.skip=true' '-DskipTests'
```

本次测试共 130 项通过，失败、错误、跳过均为 0。common 13、demo 2、admin 1、search 7、portal 44、ai 63。其中 portal 包含 3 项按需集成测试。详细结果可查各模块的 `target/surefire-reports/`，本次本机日志位于工作区根目录的 `t06-full.log`。

- 真实 Redis 验证预扣、回补两次、再次预扣和去重，并验证商品描述的序列化往返。首次连接失败后仅在这个测试类中指定回环 IP 和 5 秒超时。业务配置未放宽。
- 真实 RabbitMQ 使用临时匿名队列验证正常路由、不可路由退回。测试只回收自建键与临时队列。事务重试测试使用 Spring 代理和模拟事务管理器，未向业务队列投递故障消息。
- 商品详情测试验证两次读取的库存可变化、静态属性复用。另覆盖 8 线程并发回源和缓存异常。
- AI 服务端用 MockMvc 验证未授权与有效密钥。后台用模拟 HTTP 服务验证转发、解包和降级。未调用真实 AI Provider，未进行新一轮性能压测。
