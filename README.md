[![JoyMall 智能导购与限时秒杀，点击查看三分钟演示](docs/demo/cover.png)](https://github.com/hsj503/joy-mall/raw/refs/heads/main/docs/demo/joymall.mp4)

<h1 align="center">JoyMall · 悦购商城</h1>

<p align="center">
  <a href="https://github.com/hsj503/joy-mall/raw/refs/heads/main/docs/demo/joymall.mp4"><strong>▶ 下载 3 分钟演示</strong></a>　·　
  <a href="mall-app-web/README.md">桌面与手机界面</a>　·　
  <a href="scripts/README.md">本地启动</a>　·　
  <a href="mall-master/docs/phase-11.md">接入大模型</a>　·　
  <a href="mall-master/docs/phase-12.md">向量检索</a>　·　
  <a href="mall-master/docs/phase-13.md">订单问答</a>　·
  <a href="docs/catalog.md">商品图册</a>　·　
  <a href="mall-master/docs/architecture.md">系统设计</a>　·　
  <a href="mall-master/docs/phase-15.md">检索效果</a>　·
  <a href="mall-master/docs/performance-report.md">性能报告</a>
</p>

在首页打开智能导购，输入 **iPhone 17e**，从推荐卡选定浅粉色、256G，加入购物车。再用同一位会员参加独立秒杀，观察库存从 **3 件降到 2 件**，未支付订单关闭后回到 **3 件**。

[![导购查找商品、选择规格加入购物车、秒杀订单自动关闭的 H5 操作回放](docs/demo/preview.gif)](mall-master/docs/demo-script.md)

| 视频章节 | 在页面上看什么 | 实现入口 |
| --- | --- | --- |
| 00:00　智能导购 | 输入型号，展开关键词和向量召回结果，查看合并后的商品卡 | [导购时序](docs/diagrams/guide.svg) · [混合检索](mall-master/mall-ai/src/main/java/com/macro/mall/ai/service/impl/HybridSearchServiceImpl.java) |
| 00:55　选规格与加购 | 核对 SKU、单价和库存，调整购物车数量，观察合计变化 | [商品详情](mall-app-web/src/pages/product/product.vue) · [购物车](mall-app-web/src/pages/cart/cart.vue) |
| 01:50　限时秒杀 | 进入独立活动，提交后从排队中转为待支付 | [秒杀时序](docs/diagrams/seckill.svg) · [订单状态](mall-app-web/src/pages/seckill/state.ts) |
| 02:20　超时关单 | 保持未支付，确认回补一件，刷新后仍然限购 | [活动管理](mall-admin-web/src/views/seckill/activity/index.vue) · [验证步骤](mall-master/docs/demo-script.md) |

> 画面来自本机 H5。演示使用模拟 AI 话术和向量结果，关键词从 MySQL 取商品。购物车与秒杀分别下单。活动价、库存为演示设置，关单队列采用 10 秒 TTL。

## 在本机体验

**不用记商品名，也能问导购。** 输入“地铁通勤想安静听歌”，关键词没有命中，本地 [BGE-M3 和 Qdrant](mall-master/docs/phase-12.md) 找到 AirPods Pro 3。DeepSeek Flash 根据商城核实过的价格和参数说明推荐理由，点卡片就能选规格。

<p align="center">
  <a href="mall-master/docs/phase-12.md"><img src="docs/demo/hybrid-guide.png" width="285" alt="按 iPhone 17e 型号双路检索，商城价 4499 元"></a>
  　<a href="mall-master/docs/phase-12.md"><img src="docs/demo/vector-guide.png" width="285" alt="地铁通勤听歌，语义召回 1899 元的 AirPods Pro 3"></a>
</p>
<p align="center"><sub>左图按型号双路命中，右图按使用场景仅向量命中。两次回答均由 DeepSeek Flash 生成。</sub></p>

**下单后，也可以直接问。** 在首页浮窗问“如何查看配送进度？”，点击回答下的参考文章，就能在[帮助中心](mall-master/docs/phase-13.md)核对完整步骤。遇到“退货运费谁承担？”这类缺少商家条款的问题，助手会提示向商家核实。

[![桌面商城的 AI 导购回答物流查询方法，并提供帮助中心原文入口](docs/demo/help-desktop.png)](mall-master/docs/phase-13.md)

默认模拟模式无需密钥。选择 [DeepSeek Flash、OpenAI 兼容接口或 Claude](mall-master/docs/phase-11.md) 后，导购和后台商品文案可共用同一模型。后台生成的文案支持预览后填入。

准备 JDK 17、Maven 3.9、Node.js 22、MySQL 8、Redis、RabbitMQ、MongoDB 和 Elasticsearch 7.17.3。先按[启动指南](scripts/README.md)配置环境变量、中间件、空数据库与开发索引。**已有数据库请跳过初始化**，基础 SQL 含删表语句。

在仓库根目录使用 Windows 上的 PowerShell 7.4+ 启动四个后端和两个前端。已有延迟队列时，`-DelayMs` 需匹配队列的 TTL。

```powershell
.\scripts\dev.ps1 -Action start -Build -Install -DelayMs 10000
```

完成首次构建后可省去 `-Build -Install`。用 `-Action status` 查看状态，`-Action stop` 停止脚本管理的应用。

- **商城会员**　打开 [H5 商城](http://127.0.0.1:5173/) 或[注册页](http://127.0.0.1:5173/#/pages/public/register?mode=register)，用独立测试账号注册。开发环境的验证码显示在页面提示中。
- **运营人员**　使用本机有活动管理权限的账号登录[运营后台](http://127.0.0.1:5174/)。创建覆盖当前时间的秒杀活动并上架预热。新版空库可选 SKU `3001`，对应浅粉色 iPhone 17e。
- **演示数据**　[38 条商品、107 个可售 SKU](docs/catalog.md) 覆盖手机、电脑、平板、音频和穿戴配件。示意图随项目提供，官方参考价和资料来源可逐项查阅。

## 从原版商城到 JoyMall

[![JoyMall 桌面端首页，顶部导航、导购与秒杀入口、分类及新品](docs/demo/storefront.png)](mall-app-web/README.md)

| 原有能力 | 本次扩展 |
| --- | --- |
| 移动商城 | [JoyMall 响应式界面](mall-app-web/README.md)覆盖 29 个页面。手机用底栏切换，桌面用顶部导航和多列商品网格。导购浮窗与完整页共享当前对话 |
| 商品目录、关键词搜索 | 自然语言导购、上下文追问、RRF 排名融合和召回来源展示。模型不可用时保留关键词检索路径 |
| 规格、购物车、普通订单 | 从推荐卡直达规格面板，按所选 SKU 加购。普通购物车与限时抢购分别处理库存 |
| 帮助中心 | [订单与售后问答](mall-master/docs/phase-13.md)支持关键词和语义检索，回答可跳回原文。模型超时或擅自补充内容时，直接展示原文 |
| 促销与活动管理 | Redis Lua 原子预扣、RabbitMQ 异步落库、数据库联合唯一索引、延迟关单与库存对账 |
| 后台商品维护 | 商品文案生成、ES 索引同步与失败重试、活动库存看板 |

[完整能力对照](mall-master/docs/readme-diff.md) · [技术导航](mall-master/docs/portfolio.md) · [演示数据](mall-master/docs/phase-9.md) · [模型接入与验证](mall-master/docs/phase-11.md)

## 系统架构

[![商城、运营后台、四个后端服务与中间件的调用关系](docs/diagrams/architecture.svg)](docs/diagrams/architecture.svg)

| 代码 | 主要职责 | 本机端口 |
| --- | --- | --- |
| [mall-app-web](mall-app-web) | uni-app、Vue 3、TypeScript 商城 | 5173 |
| [mall-admin-web](mall-admin-web) | Vue 3、Element Plus、Pinia 运营后台 | 5174 |
| [mall-portal](mall-master/mall-portal) · [mall-admin](mall-master/mall-admin) | 会员交易、秒杀订单、运营管理 | 8085 · 8080 |
| [mall-ai](mall-master/mall-ai) · [mall-search](mall-master/mall-search) | AI 网关、关键词索引、混合检索、帮助问答 | 8083 · 8081 |
| [本地语义检索](mall-master/docs/phase-12.md) | 可选的 BGE-M3 嵌入服务与 Qdrant 向量库 | 18084 · 6333 |

可编辑的 draw.io 源文件　[系统架构](docs/diagrams/architecture.drawio) · [智能导购](docs/diagrams/guide.drawio) · [限时秒杀](docs/diagrams/seckill.drawio)

## 推荐的商品符合要求吗

输入“换个苹果手机，最多拿出六千块，能挑哪些？”旧版返回 10 件商品，符合要求的两件排在第三、第四。新版只留下 **iPhone 17（5999 元）** 和 **iPhone 17e（4499 元）**。没有合适商品时，导购会提示调整条件。

[![36 道独立保留题上，修复前后 Recall@10 为 78.85% 和 82.69%，首件答对 14 题和 22 题，无匹配时正确返回空列表 1 题和 9 题](mall-master/docs/perf/t15/results.svg)](mall-master/docs/phase-15.md)

在未参与调试的 36 道新题上，**首件命中从 14/26 提升到 22/26**，无匹配时正确返回空列表从 **1/10 提升到 9/10**。仍有 4 道正例完全漏检。“不超过 42 毫米的手表”还漏掉了原本能找到的 40 毫米款。

[检索改动与局限](mall-master/docs/phase-15.md) · [逐题对照 96 道题](mall-master/docs/perf/t15/cases.md) · [离线复算](mall-master/docs/perf/t15/README.md) · [早期 ES 对照与向量短测](mall-master/docs/phase-14.md)

## 性能与可靠性

以下是更换商品目录前的本机实测。各报告保留实验条件、原始数据、失败批次和复核命令。

| 场景 | 结果 | 适用范围 |
| --- | --- | --- |
| [秒杀首批响应](mall-master/docs/phase-7.1.md) | HTTP P99 中位数从 1250.025 ms 降至 **664.477 ms** | 预热后 1000 个预连接客户端，5 轮突发。包含售罄响应，异步落库另计 |
| [导购与检索](mall-master/docs/phase-8.md) | 关键词检索 P95 中位数 **94.584 ms**，混合检索 **258.748 ms** | 当时索引有 20 件商品，16 个客户端，3 轮，真实 ES、模拟向量 |
| [故障演练](mall-master/docs/perf/raw/t08-audit.json) | **72 / 72** 次返回降级回答和商品卡 | 模拟空回答、本地 HTTP 503 和 8 秒超时 |

上表的 T08 测试使用模拟向量。T14 改用了真实向量、不同的商品和并发，两个阶段的耗时不能直接比较。[复核秒杀数据](mall-master/docs/perf/node/README.md) · [复核导购数据](mall-master/docs/perf/t08/README.md)

## 项目来源

基于 macrozheng 的 [mall](https://github.com/macrozheng/mall)、[mall-admin-web](https://github.com/macrozheng/mall-admin-web) 和 [mall-app-web](https://github.com/macrozheng/mall-app-web) 二次开发，三个子项目合并在本仓库维护。原始许可证和说明保留在各子目录，详见 [Apache License 2.0](LICENSE)。
