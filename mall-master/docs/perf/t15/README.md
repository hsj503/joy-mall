# T15 · 复核商品筛选前后的检索质量

[结果与局限](../../phase-15.md) · [逐题排名](cases.md) · [回归题](../t14/queries.json) · [保留题](holdout.json) · [标注依据](labels.md) · [两次采集](../raw/t15/)

## 离线复算

在仓库根目录使用 Node.js 22 或更新版本。只读取本地文件，无需安装依赖或启动商城。

```powershell
node --test mall-master/docs/perf/t15/*.test.mjs
node mall-master/docs/perf/t15/verify.mjs
```

[核验程序](sets.mjs)检查两份文件的先后顺序、题号、题序、标注摘要、商品 ID 与价格摘要、向量点内容摘要、引擎版本和查询计数。两组问题合并校验，拒绝重复题号和去除首尾空白后完全相同的问题。近义改写和相同商品可以出现在两组中。

默认读取两份公开归档，并核对[对比图](results.svg)与[排名表](cases.md)能否从归档重建。仅在主动执行 `node mall-master/docs/perf/t15/verify.mjs --render` 时重写这两个展示文件。指定两份本机路径时只计算统计结果。

- `regression` 是 T14 的 60 题，修复过程中可见。`holdout` 是另外标注的 36 题。本次对比后两组都已公开，以后调试时再使用应视为回归题。
- `overall` 与 `byGroup` 沿用 [T14 评分](../t14/quality.mjs)。Recall@10 先对每道正例计算相关商品进入前十的比例，再取算术平均。`recallChanges` 按正例逐题比较命中数量的增减。
- `negatives.correct` 只计成功返回空列表的负例。`precision.micro` 是所有题里命中的相关商品数除以全部展示数，包含负例展示的商品。未展示任何商品时输出 `null`。热门兜底计入展示，不计命中。请求失败的正例得零分，失败的负例也不得分。
- 按商品 ID 评分。接口沿用 `skuId` 字段名，商品的多个可选规格不拆成多条命中。

## 本机串行采集

下列命令会发起请求。先按[启动说明](../../../../scripts/README.md)和 [T12 向量配置](../../phase-12.md)准备独立测试环境。两次采集使用相同的 [38 件商品](../../../../docs/catalog.md)、价格、SKU 和索引。核对 MySQL 商品与规格数据，两次运行之间禁止改动。脚本只校验 ES 商品 ID、价格与 Qdrant 点位摘要，无法证明 MySQL 所有字段完全一致。

启用 `MALL_AI_MOCK=false` 和 `MALL_AI_VECTOR_ENABLED=true`。保持 mall-ai、mall-search、BGE-M3、Qdrant 和独立 ES 在线，端口分别为 8083、8081、18084、6333、19200。若 ES 端口不同，在两次采集前设置相同的 `T14_ES_PORT`。避免其他查询干扰计数。无需生成模型密钥。

1. 保留本目录中的脚本和题集不变，在旧版商城上运行第一条命令。
2. 换成新版商城并等待服务就绪，再运行第二条命令。每次先查回归题，再查保留题，每题一次，共 96 次。阶段名由操作者指定，脚本不会切换应用版本。
3. 取两次输出的实际文件路径替换示例中的占位文件名，执行最后一条命令。输出写入本地忽略目录 `logs/t15/`，不会覆盖公开归档。

```powershell
node mall-master/docs/perf/t15/run.mjs before
node mall-master/docs/perf/t15/run.mjs after
node mall-master/docs/perf/t15/verify.mjs logs/t15/before-xxx.json logs/t15/after-yyy.json
```

[采集程序](run.mjs)只访问回环地址，拒绝重定向。商城请求固定为 `GET /search/hybrid`、`topN=10`、`rrfK=60`，单次超时 10 秒，不重试。仅查询商品并读取本机服务状态，没有聊天、下单、并发压测或导入操作。归档保留题号、商品排名、来源、候选数、计数及计时信息，不保存完整响应。单次串行计时仅供核查请求，不能推算并发吞吐或长尾延迟。
