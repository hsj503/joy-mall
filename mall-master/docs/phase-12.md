# T12 · 用 BGE-M3 和 Qdrant 做商品检索

[项目首页](../../README.md) · [本机启动](../../scripts/README.md) · [模型配置](phase-11.md) · [向量客户端](../mall-ai/src/main/java/com/macro/mall/ai/client/QdrantClient.java) · [索引同步](../mall-ai/src/main/java/com/macro/mall/ai/service/ProductVectorIndexer.java)

在 H5 导购里问“地铁通勤想安静听歌”，不需要先输入“耳机”。本机商品库的关键词搜索没有命中，向量通道返回了 AirPods Pro 3。商城核对了商品编号、上架状态、价格和参数后，把这件商品交给 DeepSeek Flash 生成回答。点击推荐卡可以直接选规格。

<p align="center">
  <img src="../../docs/demo/hybrid-guide.png" width="285" alt="按型号查询，关键词与向量同时命中 iPhone 17e">
  　<img src="../../docs/demo/vector-guide.png" width="285" alt="按通勤场景查询，仅向量命中 AirPods Pro 3">
</p>

## 本机验证结果

验证使用 [38 件演示商品](../../docs/catalog.md)、Elasticsearch 7.17.3、本地 BGE-M3 量化模型和独立的 Qdrant 进程。Qdrant 集合有 38 个点，按商品而非颜色规格建索引。以下是功能样例，价格来自演示商品库。

| 问题或操作 | 实际结果 |
| --- | --- |
| iPhone 17e 多少钱？ | 关键词和向量各命中 1 项，合并为同一个商品，4499 元 |
| 地铁通勤想安静听歌 | 关键词 0 项，向量 1 项，AirPods Pro 3，1899 元 |
| 预算3000到5000元的手机 | 返回 4499 元的 iPhone 17e |
| iPhone 17e 预算3000元、iPhone 17 手机壳 | 两次查询均无符合条件的商品，没有用手机本体代替手机壳 |
| 暂停嵌入进程再恢复，连续查同一型号 | 来源依次为 `both`、`es`、`both`，三次均返回同一商品 |
| 真实生成接口在复验中多次超时 | 商品检索仍为 `both`，导购返回本地说明和商品卡。模型响应正常时能生成回答 |

H5 两个示例均检查了回答来源、召回数量、商品价格和规格面板跳转。截图展示成功请求，单次回答随模型变化。后端全仓 242 个功能测试通过，嵌入服务 6 个测试通过。未对真实模型或向量通道进行性能压测，未测标注集 `recall@10`。后续的 [T13](phase-13.md) 使用独立集合检索商城操作说明。

## 在 Windows 上复现

准备 Windows x64、Python 3.13、PowerShell 7.4+，并按[启动指南](../../scripts/README.md)准备商城环境。下面每个窗口都从仓库根目录开始。先停止启动器管理的旧应用，保留已有数据库、索引和消息队列。启动向量服务的窗口不需要配置任何商城或模型密钥。

### 1. 准备独立运行目录

```powershell
.\scripts\embedding\setup.ps1
```

[安装脚本](../../scripts/embedding/setup.ps1)使用同级目录 `../joymall-vector-runtime`，创建虚拟环境并安装[固定版本的推理依赖](../../scripts/embedding/requirements.txt)。首次下载约 620 MB 的模型、分词器和数据库程序，另需 Python 软件包。下载文件会校验 SHA-256。可传入 `-RuntimeDir` 指定其他仓库外目录，后续命令需使用同一路径。

模型为 [BAAI BGE-M3](https://huggingface.co/BAAI/bge-m3) 的 [Xenova ONNX 量化版本](https://huggingface.co/Xenova/bge-m3)。数据库使用 [Qdrant Windows x64 发行版](https://github.com/qdrant/qdrant/releases/tag/v1.21.0)。仅使用这两个服务的回环地址，勿对外开放端口。

### 2. 启动检索服务

第一个窗口在独立目录启动 Qdrant。数据库文件会保留在该目录中。

```powershell
Set-Location ../joymall-vector-runtime/qdrant
$env:QDRANT__SERVICE__HOST = '127.0.0.1'
$env:QDRANT__TELEMETRY_DISABLED = 'true'
.\qdrant.exe
```

第二个窗口启动 [Python 嵌入服务](../../scripts/embedding/server.py)。默认在 CPU 上使用 4 个线程，一次处理一个请求，输入最多 16 条。每条限制 2048 字符，分词后最多 256 个 token。输出为经过 L2 归一化的 1024 维 CLS 向量。

```powershell
$runtime = (Resolve-Path ../joymall-vector-runtime).Path
& "$runtime/.venv/Scripts/python.exe" scripts/embedding/server.py --model-dir "$runtime/model"
```

### 3. 启用商城向量通道

第三个窗口保留商城启动需要的环境变量。检查两个服务，然后启用向量检索。

```powershell
Invoke-RestMethod http://127.0.0.1:18084/health -NoProxy
Invoke-RestMethod http://127.0.0.1:6333/ -NoProxy
$env:MALL_AI_MOCK = 'false'
$env:MALL_AI_VECTOR_ENABLED = 'true'
```

只验证 `/search/hybrid` 可以不配生成模型，保留默认 Dify 设置即可。需要真实导购时，在这个窗口按 [T11](phase-11.md) 设置厂商和密钥。启动一次即可。下例沿用 10 秒关单队列，按已有队列 TTL 调整。

```powershell
try {
    .\scripts\dev.ps1 -Action start -Build -DelayMs 10000
} finally {
    $env:MALL_AI_MODEL_KEY = $null
}
```

商城启动后异步建立索引。首次等待商品数量稳定，再查询检索接口。也可以打开 [H5 导购](http://127.0.0.1:5173/#/pages/ai/assistant) 发送问题，点击“查看召回来源”。发送聊天消息可能产生模型费用。

```powershell
$collection = 'http://127.0.0.1:6333/collections/joymall_products_bge_m3_v1'
(Invoke-RestMethod $collection -NoProxy).result | Select-Object status,points_count
$body = @{keyword='地铁通勤想安静听歌';topN=3} | ConvertTo-Json
$r = Invoke-RestMethod 'http://127.0.0.1:8083/search/hybrid' -NoProxy -Method Post -Body $body -ContentType 'application/json; charset=utf-8'
$r.data | Select-Object source,degraded,esCount,vectorCount
$r.data.items | Select-Object skuId,name,price,source
```

用 `.\scripts\dev.ps1 -Action stop` 停止商城，在前两个窗口各按 Ctrl+C 停止向量服务。重启后沿用原目录。关闭向量开关可恢复原有 Dify 检索配置，`MALL_AI_MOCK=true` 会优先启用模拟模式并停用真实同步和向量查询。

## 索引、筛选与降级

- **商品同步**　首次延迟 3 秒执行，之后默认每轮结束 60 秒再同步。单实例按商品 ID 分页读取上架且未删除的商品，对名称、品类、品牌、关键词和副标题计算摘要。每批最多 8 件，只编码新增和变化的文本。完整扫描与写入成功后，清理本集合中已失效的受管向量点。同步失败留到下一轮重试。任务不修改 MySQL 或 ES。
- **隔离**　Qdrant 使用带所有者元数据的专用集合，存储商品 ID、向量、归属标记和摘要。遇到同名且配置不匹配的集合会停止同步。每个商品库都应单独指定集合，避免不同目录相互覆盖。更换嵌入模型或量化版本时请使用新集合。当前实现面向本机小目录，周期核对会遍历在售商品和向量摘要。
- **查询**　关键词和向量分别取最多 20 项。[混合检索](../mall-ai/src/main/java/com/macro/mall/ai/service/impl/HybridSearchServiceImpl.java)把候选 ID 合并后一次回查 MySQL，核实商品是否上架、当前价格和选购条件。字段 `skuId` 沿用现有协议，对应 `pms_product.id`。规格和实际可售库存由商品页及下单链路校验。
- **排序**　BGE-M3 使用余弦相似度。默认过滤低于 0.42 的结果。回查后首项低于 0.50 时仅保留首项，否则保留分数至少 0.50 且距首项不超过 0.06 的候选。这些经验阈值来自本机商品样例，未经过标注集评估。两路按排名做 RRF 融合，默认 `k=60`。
- **排查**　`/search/hybrid` 双路命中返回 `both`，单路 `es` 或 `vector` 都标记 `degraded=true`。单路可能是另一通道没有匹配。导购中看 `searchSource` 判断检索来源，看 `gatewaySource=provider` 判断是否由真实模型生成。未匹配显式条件或商品回查失败时不返回未经核实的卡片。生成模型的 8 秒时限与向量调用的时限分别计算。

| 可选环境变量 | 默认值 | 用途 |
| --- | --- | --- |
| `MALL_AI_VECTOR_COLLECTION` | `joymall_products_bge_m3_v1` | 集合前缀为 `joymall_`，后接小写字母、数字或下划线 |
| `MALL_AI_VECTOR_SYNC_MS` | `60000` | 同步间隔，至少 5000 毫秒 |
| `MALL_AI_VECTOR_TIMEOUT_MS` | `1500` | 查询编码和 Qdrant 检索共享的时限，最多 5000 毫秒 |
| `MALL_AI_VECTOR_MIN_SCORE` | `0.42` | 数据库检索最低余弦分 |
| `MALL_AI_EMBEDDING_PORT` | `18084` | 本地嵌入服务端口，对应 `server.py --port` |
| `MALL_AI_QDRANT_PORT` | `6333` | Qdrant HTTP 端口 |
