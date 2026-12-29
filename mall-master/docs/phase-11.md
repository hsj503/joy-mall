# T11 · 真实模型导购与商品文案

[项目首页](../../README.md) · [本地启动](../../scripts/README.md) · [模型配置](../mall-ai/src/main/resources/application.yml) · [协议实现](../mall-ai/src/main/java/com/macro/mall/ai/client/ModelClient.java)

本机用 **DeepSeek Flash** 完成了两次业务验证。H5 导购按商品库回答 iPhone 17e 的价格和特点，点击推荐卡进入同一商品的规格面板。文案接口从已保存的商品中读取名称和副标题，生成可供运营编辑的副标题。仓库默认使用模拟模式，首页视频仍是 T10 的模拟演示。

<img src="../../docs/demo/deepseek-guide.png" width="300" alt="DeepSeek 真实导购回答与 iPhone 17e 的商品卡，均显示 4499 元">

## 启用模型

先按[本地启动指南](../../scripts/README.md)配置中间件、数据库和服务密钥。以下命令在仓库根目录的 PowerShell 7.4+ 执行。首次构建及安装前端依赖时可先用模拟模式。更换模型前请停止由启动器管理的旧进程，保持已有队列的延时配置。

```powershell
$env:MALL_AI_MOCK = 'false'
$env:MALL_AI_PROVIDER = 'deepseek'
$env:MALL_AI_MODEL_NAME = 'deepseek-flash'
$env:MALL_AI_BASE_URL = $null
$env:MALL_AI_MODEL_KEY = Read-Host 'DeepSeek API Key' -MaskInput
try {
    .\scripts\dev.ps1 -Action start
} finally {
    $env:MALL_AI_MODEL_KEY = $null
}
```

密钥只在服务端输入。不要粘贴到浏览器、`VITE_*`、启动参数、仓库配置或工单里。模型密钥与 admin 调用 mall-ai 所用的 `MALL_AI_COPY_KEY` 分开管理。启动器仅监听本机，导购入口允许匿名访问，启用付费接口前请避免将开发服务暴露到公网。

`MALL_AI_MOCK=true` 优先于厂商配置。关闭模拟模式后，未指定厂商时沿用 Dify。直连模式每次启动选定一个厂商和模型，导购和文案共用该配置。切换厂商时同时更换密钥、模型名并清除旧的地址覆盖，避免向错误的服务发送凭据。

## 厂商与协议

下表为[内置预设](../mall-ai/src/main/java/com/macro/mall/ai/enums/ProviderEnum.java)。除 DeepSeek 自动选择 `deepseek-flash` 外，其他直连厂商均需按账号权限填写 `MALL_AI_MODEL_NAME`。套餐、地域或代理端点不同时可用 `MALL_AI_BASE_URL` 覆盖。

| MALL_AI_PROVIDER | 服务 | 默认基础地址 |
| --- | --- | --- |
| `deepseek` | [DeepSeek](https://api-docs.deepseek.com/) | `https://api.deepseek.com` |
| `openai` | [OpenAI](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create/) | `https://api.openai.com/v1` |
| `qwen` | 通义千问，百炼 | `https://dashscope.aliyuncs.com/compatible-mode/v1` |
| `glm` | 智谱 | `https://open.bigmodel.cn/api/paas/v4` |
| `moonshot` | Kimi | `https://api.moonshot.cn/v1` |
| `doubao` | 豆包，火山方舟 | `https://ark.cn-beijing.volces.com/api/v3` |
| `siliconflow` | 硅基流动 | `https://api.siliconflow.cn/v1` |
| `gemini` | [Gemini 的 OpenAI 兼容接口](https://ai.google.dev/gemini-api/docs/openai) | `https://generativelanguage.googleapis.com/v1beta/openai` |
| `anthropic` | [Claude Messages](https://platform.claude.com/docs/en/build-with-claude/working-with-messages) | `https://api.anthropic.com/v1` |
| `openai-compatible` | 自建模型或其他兼容网关 | 必填，由服务提供方指定 |
| `dify` | 原有工作流、对话 | 沿用 `ai.dify.*` |

直连使用**非流式文本生成**。Claude 使用原生 `POST /messages`，其他直连服务使用 `POST /chat/completions`。基础地址包含服务要求的版本前缀，省略最后的请求路径。DeepSeek 使用非思考模式，OpenAI 使用 `max_completion_tokens`，其他厂商用 `max_tokens`。可用 `MALL_AI_MAX_TOKENS` 调整输出上限，默认 384，范围 1 到 4096。模型须支持对应的请求格式。

例如，连接已运行的本地兼容服务时，替换前面启动示例中的环境变量。只有回环地址上的 `openai-compatible` 服务可省略密钥。远端地址须使用 HTTPS。

```powershell
$env:MALL_AI_MOCK = 'false'
$env:MALL_AI_PROVIDER = 'openai-compatible'
$env:MALL_AI_BASE_URL = 'http://127.0.0.1:11434/v1'
$env:MALL_AI_MODEL_NAME = Read-Host '已部署的模型 ID'
$env:MALL_AI_MODEL_KEY = $null
```

## 验证与排查

```powershell
$base = 'http://127.0.0.1:8083'
(Invoke-RestMethod "$base/ai/health").data
$body = @{question='iPhone 17e 的价格和特点是什么？';topN=3} | ConvertTo-Json
$reply = Invoke-RestMethod -Uri "$base/ai/chat" -Method Post -ContentType 'application/json; charset=utf-8' -Body $body
$reply.data | Select-Object provider,gatewaySource,searchSource,degraded,answer
$reply.data.items | Select-Object skuId,name,price
```

- **模型可用性**　直连模式下健康探针返回 `CONFIGURED`，仅检查配置，不产生计费调用。上面的第二条请求会实际调用模型。DeepSeek 成功时应看到 `provider=deepseek` 和 `gatewaySource=provider`。模型超时、返回错误或正文无效时，网关保留 8 秒上限并切回本地检索。
- **商品依据**　模型收到本轮问题、明确预算和经过筛选的商品字段。直连候选不含原始会话历史、会员 ID、模拟候选、无商品映射的纯向量命中或超出明确预算的商品。模型输出只用作说明文字，商品卡、价格和跳转由商城生成。实际支付价格以结算页为准。
- **检索状态**　未配置真实向量服务时，`searchSource=es` 表示关键词通道，可能由 MySQL 兜底。整体 `degraded=true` 可以与模型生成成功同时出现。[T12](phase-12.md) 已接入本机向量数据库。售后语料和标注集评估仍待接入。
- **后台文案**　编辑已保存的商品，选择 AI 标题、副标题或介绍，预览并确认后才填入对应字段。取消、失败或切换商品时保留原文。点击保存才写入数据库。旧接口的 `script` 口播文案仍受支持。

## 验证范围

- 真实账号仅联调 DeepSeek Flash。曾在服务响应缓慢时观察到网关降级，恢复后通过真实 H5 导购和带服务间鉴权的文案请求。
- [HTTP 回环测试](../mall-ai/src/test/java/com/macro/mall/ai/gateway/ModelProtocolIntegrationTest.java)覆盖 DeepSeek、OpenAI 兼容模式和 Claude 的请求与响应。其他厂商预设通过[离线协议测试](../mall-ai/src/test/java/com/macro/mall/ai/client/ModelClientTest.java)核对，尚未逐家使用真实账号验证。
- 后端全仓 215 个功能测试通过，两个前端的类型检查和构建通过。未对真实模型进行性能压测。
