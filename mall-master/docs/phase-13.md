# T13 · 带原文引用的订单与售后问答

[项目首页](../../README.md) · [本机启动](../../scripts/README.md) · [模型配置](phase-11.md) · [向量配置](phase-12.md) · [帮助文章](../mall-ai/src/main/resources/help/articles.json)

问“待付款的订单怎么取消？”，助手会告诉你在「我的订单」中找到待付款订单，并附上参考文章。点一下文章标题，帮助中心会置顶并展开对应原文。接着问“退货运费谁承担？”，助手会提示向商家核实，因为现有资料没有这项约定。

<p align="center">
  <img src="../../docs/demo/help-chat.png" width="285" alt="待付款取消操作附原文引用，退货运费问题提示向商家核实">
  　<img src="../../docs/demo/help-article.png" width="285" alt="点击引用后，帮助中心展开提交订单后还能取消吗的完整说明">
</p>

## 先试一次

按[启动指南](../../scripts/README.md)准备商城。已安装依赖的环境可以在仓库根目录用 PowerShell 7.4+ 执行以下命令。先停止启动器管理的旧版本，关单延迟按已有队列的 TTL 设置。

```powershell
.\scripts\dev.ps1 -Action stop
.\scripts\dev.ps1 -Action start -Build -DelayMs 10000
```

1. 进入[帮助中心](http://127.0.0.1:5173/#/pages/help/index)，搜索「取消订单」并展开文章。阅读公开文章无需登录或调用生成模型。
2. 选择「问问 AI 助手」。搜索词只作为草稿，确认发送后才会提问。在[订单与售后](http://127.0.0.1:5173/#/pages/ai/assistant?helpOnly=1)中找不到依据时也不会推荐商品。
3. 选择「切换到导购」继续购物。也可以在首页浮窗直接问物流或订单操作，系统会根据问题选择帮助或导购。

| 想体验的功能 | 启动前的配置 | 回答方式 |
| --- | --- | --- |
| 搜索文章、查看操作说明 | 保持默认模拟模式 | 本地关键词匹配，直接展示文章和引用，无需密钥 |
| 换种说法提问 | 按 [T12](phase-12.md) 启动 BGE-M3 和 Qdrant，开启 `MALL_AI_VECTOR_ENABLED=true` 和 `MALL_AI_MOCK=false` | 关键词与向量共同检索。沿用默认 Dify 配置时，帮助回答仍在本地完成 |
| 由模型摘录相关步骤 | 按 [T11](phase-11.md) 配置直连模型，关闭模拟模式。向量服务可选 | 模型摘录原文，服务端核对后显示。本次实测使用 DeepSeek Flash，调用可能产生费用 |

## 文章依据与回答边界

[公开内容](../mall-ai/src/main/resources/help/articles.json)共 10 条。9 条操作说明分别覆盖订单状态、商品规格、收货地址、优惠券、取消订单、秒杀结果、物流、订单运费和确认收货。每条的 `evidence` 指向对应商城页面，可对照按钮、订单状态及显示条件复核。第 7 条只说明商家政策尚未提供，页面可读，不进入回答候选。

**这里提供操作指引。** 助手无法读取个人订单、定位包裹、代为取消订单或执行退款。退换货期限、退款到账时间、运费承担、保修和配送承诺等问题需要商家提供适用条款。普通订单的运费展示位置不能用来推断退货费用。

### 检索和模型分工

- [会话服务](../mall-ai/src/main/java/com/macro/mall/ai/service/impl/AiChatServiceImpl.java)先处理帮助问题，再处理商品搜索。帮助对话入库时用文章标题或通用主题代替问题原文，保存回答。帮助页和普通导购的草稿、对话状态分开，问题不写入跳转链接。
- [帮助检索](../mall-ai/src/main/java/com/macro/mall/ai/service/HelpCenter.java)对常见手机号、邮箱和长数字串给出本地提醒。规则无法覆盖所有个人信息，请勿在聊天中输入联系方式、地址或真实单号。命中缺失政策的请求直接返回提示。
- 其余帮助问题按标题、命中词和本地向量相似度选择一篇文章。语义通道最多取 3 条候选，单靠向量命中时需达到 0.62 的相似度门槛。此门槛是检索配置，尚未用标注集评估。向量通道故障时仍可按关键词查找。
- [模型网关](../mall-ai/src/main/java/com/macro/mall/ai/gateway/AiGateway.java)只向直连模型发送选中文章的标题、命中词和正文。模型输出须从正文第一句开始，逐字摘录连续完整句子。超过 8 秒、模型异常或摘录不合规时，返回本地全文与引用并标记 `degraded=true`。没有合适依据时不调用生成模型。

### 独立的帮助索引

[同步任务](../mall-ai/src/main/java/com/macro/mall/ai/client/HelpVectorClient.java)复用本机 BGE-M3，按文章 ID 把 1024 维向量写入单独的 Qdrant 集合。名称为商品集合名加 `_help_v1`，默认 `joymall_products_bge_m3_v1_help_v1`。启用向量后约 6 秒开始首次同步，默认每轮完成后间隔 60 秒检查内容摘要，失败在下一轮重试。

集合和向量点都校验归属。完整快照写入成功后，才会清理本集合中已移除的文章 ID。空快照不触发清理。查询只使用候选 ID 和得分，回答正文取自当前版本的公开文章。

## 接口复核

`GET /ai/help/articles` 返回 `CommonResult.data` 数组，每项只含 `id`、`title` 和 `content`。`POST /ai/chat` 增加可选布尔字段 `helpOnly`，默认关闭。下面的命令可在本机查看原文和回答来源。

```powershell
$base = 'http://127.0.0.1:8083/ai'
(Invoke-RestMethod "$base/help/articles" -NoProxy).data | Select-Object id, title

$body = @{ question = '待付款的订单怎么取消？'; helpOnly = $true } | ConvertTo-Json
$reply = Invoke-RestMethod "$base/chat" -NoProxy -Method Post -Body $body -ContentType 'application/json; charset=utf-8'
$reply.data | Select-Object answer, source, searchSource, gatewaySource, provider, degraded, citations
```

| 字段 | 如何判断 |
| --- | --- |
| `source` | `help` 附一条原文引用，`help_unanswered` 只有本地提示。两者的 `items` 都为空 |
| `searchSource` | `help_keyword`、`help_vector`、`help_hybrid` 分别对应关键词、纯向量和双路命中。`help_none` 表示没有可引用的文章 |
| `gatewaySource` | `provider` 表示已通过原文校验的模型摘录，`local` 表示本地回答 |
| `citations` | 引用包含公开文章的 ID、标题及完整正文，可按编号直接打开[文章 5](http://127.0.0.1:5173/#/pages/help/index?articleId=5) |

## 本机验证

验证环境保留 38 个商品向量，独立帮助集合有 9 个向量。以下为 H5 功能验证，未进行性能压测或标注集 `recall@10` 评估。

JDK 17 下全仓 289 个后端测试通过，商城前端 13 个测试通过，类型检查与 H5 构建通过。回归用例覆盖模型超时、输出添加原文以外的内容、向量服务异常、普通导购误收联系方式以及帮助对话夹带商品卡等情况。

| 入口与问题 | 实际结果 |
| --- | --- |
| 手机端 · 待付款的订单怎么取消？ | 双路命中，DeepSeek Flash 摘录文章 5，点击引用后展开对应原文 |
| 手机端 · 下单后不想要了能撤销吗 | 纯向量命中，引用文章 5 |
| 手机端 · 退货运费谁承担？ | 本地提示向商家核实，无引用、无商品卡 |
| 桌面浮窗 · 如何查看配送进度？ | 双路命中，引用文章 8，点击可核对显示物流信息的条件 |

[![桌面浮窗中查看物流查询方法及原文链接](../../docs/demo/help-desktop.png)](../../mall-app-web/src/components/JoyConversation.vue)

## 如何维护

操作步骤变更时，先核对商城页面，再更新公开文章的标题、正文、检索词和依据，保留稳定 ID。补充[路由和引用测试](../mall-ai/src/test/java/com/macro/mall/ai/service/HelpCenterTest.java)，重建并重启 `mall-ai`，复核对应文章及相近问题。

目前没有商家正式条款，也没有接入私有 FastGPT 语料。后续如取得可公开的政策，应先确认适用范围、生效时间和发布权限，再更新对应文章、政策拦截规则与测试。私有条款、模型密钥和向量数据应留在仓库外。
