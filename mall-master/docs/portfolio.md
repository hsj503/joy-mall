# JoyMall 技术导航 · 智能导购与秒杀订单处理

[项目首页](../../README.md) · [启动说明](../../scripts/README.md) · [实测报告](performance-report.md) · [演示脚本](demo-script.md)

JoyMall 基于开源商城 [macrozheng/mall](https://github.com/macrozheng/mall) 二次开发。沿用商品、购物车和会员体系，新增智能导购与秒杀两条业务流程。话术生成失败时，导购仍会检索商品供用户选择。秒杀流量集中到达时，系统先预扣库存，再异步生成订单，定期核对有效订单数与剩余库存。

[商城前端](../../mall-app-web)、[运营后台](../../mall-admin-web)和[后端服务](../)在同一个仓库维护。后端使用 Java 17、Spring Boot 3.5、MyBatis、MySQL、Redis、RabbitMQ 和 Elasticsearch 7.17.3。商城前端使用 uni-app 与 Vue 3，后台使用 Vue 3 与 Element Plus。

## 五组可复核的结果

| 关注点 | 本机实测 | 测试范围 |
|---|---|---|
| [秒杀接口响应](phase-7.1.md) | 首批 HTTP P99 中位数从 **1250.025 ms** 降至 **664.477 ms**，下降 **46.84%** | 预热后 1000 个预连接客户端，各测 5 轮突发请求。含售罄响应，异步落库另计 |
| [关键词与混合检索](phase-8.md) | 关键词搜索 P95 中位数 **94.584 ms**，混合检索 **258.748 ms** | 20 件商品，4 个有命中的查询词，16 个客户端，预热后各测 3 轮。使用真实 ES 和模拟向量结果 |
| [真实向量与商品召回](phase-14.md) | ES 综合搜索与混合检索的 Recall@10 分别为 **80.53%** 与 **86.83%** | 50 道正例。另有 10 道负例，混合检索仅 1 道返回空列表 |
| [按购买条件筛选](phase-15.md) | 在保留题中，首位命中从 **14/26** 增至 **22/26**，正确返回空列表从 **1/10** 增至 **9/10** | 36 道新题，另有 60 道回归题。仅核对排名，未做并发测试 |
| [导购故障处理](perf/raw/t08-audit.json) | **72/72** 次返回降级回答和商品卡 | 内置模拟空回答 32 次，本地 HTTP 503 共 32 次，触发 8 秒超时 8 次 |

以上为同机有限批次。持续吞吐、外部生成模型性能和 AI 故障期间的并行下单表现仍待验证。

## 从需求到代码

### 导购如何处理追问和故障

用户在[导购页](../../mall-app-web/src/pages/ai/assistant.vue)询问“2000 元以内的拍照手机”，再追问“再便宜点”。[会话服务](../mall-ai/src/main/java/com/macro/mall/ai/service/impl/AiChatServiceImpl.java)复用会话 ID 生成检索词。新会话和独立问题跳过历史查询，追问只读取最后一条有效用户提问。完整历史仍可通过 `GET /ai/session/{id}/messages` 查看。

[AI 网关](../mall-ai/src/main/java/com/macro/mall/ai/gateway/AiGateway.java)处理话术生成、限流和超时。[混合检索](../mall-ai/src/main/java/com/macro/mall/ai/service/impl/HybridSearchServiceImpl.java)按两路召回中的排名融合商品。响应中的 `gatewaySource` 与 `searchSource` 分别记录话术来源和检索路径，方便区分模型失败、检索降级和业务限流。

开发环境默认模拟话术与向量，关键词从 MySQL 查询。后台通过 `POST /admin/ai/copy` 请求可编辑文案，转发到内部接口时还需[服务间鉴权](phase-6.md)。可切换到 [DeepSeek Flash](phase-11.md) 和本地 [BGE-M3 + Qdrant](phase-12.md)。[帮助中心](phase-13.md)已接入公开操作说明，商家售后条款待提供。

### 秒杀如何处理确认超时

运营人员在[活动管理页](../../mall-admin-web/src/views/seckill/activity/index.vue)上架活动并预热库存。用户在[秒杀专区](../../mall-app-web/src/pages/seckill/index.vue)发起请求后，系统分三步处理。

1. [Redis Lua](../mall-common/src/main/resources/lua/seckill_deduct.lua)原子检查库存和购买资格，扣减库存并标记会员。[消息发布器](../mall-portal/src/main/java/com/macro/mall/portal/mq/SeckillPublisher.java)检查 RabbitMQ 确认与路由退回。下单接口返回排队成功后，用户通过 `GET /portal/seckill/result` 查询订单状态。
2. [落单消费者](../mall-portal/src/main/java/com/macro/mall/portal/mq/SeckillOrderConsumer.java)用活动与会员的联合唯一索引限制重复落单。只有新插入一笔订单才发送延迟关单消息。队列 TTL 到期后经死信交换机触发[关单处理](../mall-portal/src/main/java/com/macro/mall/portal/mq/OrderCloseConsumer.java)，只有未付款订单成功转为已关闭才回补库存。
3. 明确未送达时，补偿脚本释放预扣和购买标记。确认超时存在消息已送达的可能，系统保留预扣并提示查单。定时任务核对库存和有效订单数，差异在[对账看板](../../mall-admin-web/src/views/seckill/reconcile/index.vue)展示，异常仍需排查。

**一个保留的失败案例**　[活动 48](perf/raw/t071-after/6-c1000.json) 发生了 200 次发布确认超时。按活动和会员核对后，这 200 名会员均有订单。接口测量仍记为失败。整个 T07.1 阶段共核对 20 个活动的 10,821 笔订单，样本内未发现超卖、获准后丢单或重复订单。

## 验证记录

| 阶段 | 交付与判断依据 |
|---|---|
| T01–T05 | [基础能力与实现差异](architecture.md)。功能验收通过 116 项测试，T05 独立 QA 通过 8 项 |
| T06 | [商品静态属性缓存、消息确认、失败补偿与文案鉴权](phase-6.md) |
| T07、T07.1 | [消费者并发对照](phase-7.md)与[JFR 等待分析](phase-7.1.md)。分别测量接口耗时和整批落库时间 |
| T08 | [导购与检索性能验证](phase-8.md)。后端 9 个模块打包成功，143 项测试通过，另通过 3 项 Node 统计测试 |
| T09–T10 | [商品目录](../../docs/catalog.md)、[商城界面和演示视频](../../README.md) |
| T11–T12 | [多厂商模型](phase-11.md)、[向量检索与候选回查](phase-12.md)，在 H5 实测双路召回和纯向量召回 |
| T13 | [订单与售后问答](phase-13.md)，在 H5 验证关键词与向量检索、原文跳转、缺失政策提示 |
| T14 | [商品检索实测](phase-14.md)，附 [60 道题的排名](perf/t14/cases.md)和[离线复算工具](perf/t14/README.md) |
| T15 | [商品筛选与空结果处理](phase-15.md)，附[独立保留题及新旧版本核验工具](perf/t15/README.md) |

从仓库根目录执行以下命令即可复核两组完整的秒杀对照、一次异常和导购结果。只读取归档数据，无需启动服务或访问数据库。`audit-uncertain.mjs` 专门核对失败批次，输出 `performance: FAILED` 表示保留原判定。

```sh
cd mall-master
node docs/perf/node/compare.mjs docs/perf/raw/t071-before docs/perf/raw/t071-final
node docs/perf/node/audit-uncertain.mjs docs/perf/raw/t071-after/6-c1000.json
node docs/perf/t08/verify.mjs
node docs/perf/t14/verify.mjs
node docs/perf/t15/verify.mjs
```

完整流程见[秒杀核验说明](perf/node/README.md)与[导购核验说明](perf/t08/README.md)。
