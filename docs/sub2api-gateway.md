# Sub2API 网关适配

实现日期：2026-12-08。适配 Android 供应商配置、Google GenerateContent 与 OpenAI Chat / Responses 中的 Gemini 聊天请求。Interactions API 和 Vertex 直连不使用本轮适配。

## 使用

供应商设置中的“网关适配”提供：

- **自动识别**：按当前 Base URL 和密钥查询同源 `/v1/sub2api/billing`，仅在响应的 `object` 为 `sub2api.key_billing` 且 `schema_version` 为 1 时启用。
- **Sub2API**：明确知道站点框架时手动选择，适用于旧版、精简模式、额外认证层或不开放特征接口的站点。
- **通用兼容**：禁用自动识别和本轮 Sub2API 请求适配，保留原通用配置。

不依靠域名关键词识别，自建域名也可工作。Base URL 可使用 `/v1`、`/v1beta` 或根路径；反向代理前缀会保留，例如 `/gateway/v1beta` 对应 `/gateway/v1/usage`。

自动识别是只读查询，不调用模型。禁用跨站重定向，探测最多 2.5 秒；成功识别缓存 1 小时，未识别缓存 5 分钟，按 URL 与密钥指纹隔离，并限制条目数。缓存中只保留识别结果，不保留倍率或余额。已知 Google / OpenAI / Anthropic 官方地址不做自动探测。供应商设置输入有短暂防抖。

## Gemini 会话与缓存

本轮修正了应用可控制的会话漂移：

1. Sub2API 适配按**单个 API 密钥**处理。聊天与余额查询使用当前填写的密钥；不提供密钥池、自动换密钥或自动切换供应商。手动选择 Sub2API 时，误填多个密钥会明确报错；自动识别也不会用多个密钥进行探测。
2. OpenAI Chat / Responses 发送稳定的 `session_id` 与 `prompt_cache_key`，不使用每次变化的统计请求 ID。标识绑定供应商、规范化 Base URL、密钥指纹、实际请求协议、模型和对话，可在进程重启后复现。它们用于 Sub2API 路由身份，不是 Google 缓存创建参数。用户已有有效自定义配置优先。

Gemini 的函数工具按名称保持固定顺序。工具内容、当前提示词不被冻结；正常的工具结果与用户输入继续追加。

Google 原生请求使用当前密钥和固定工具顺序，保持原生协议，不插入 OpenAI 字段或伪装 Gemini CLI。其原生账号亲和仍由 Sub2API 根据内容等规则决定；动态 system / tools 仍可能改变原生内容种子。这一服务端限制不能通过添加一个网关不识别的头来修复。

遇到 401、403 时按原有鉴权错误策略结束并提示检查当前密钥；429 由应用现有自动重试设置、错误分类和 `Retry-After` 决定是否等待重试。重试仍使用当前密钥，不切换其他供应商。本适配层不增加重发，也不维护密钥冷却池；取消正常传播。

### 同一对话切换供应商

- A → B：为 B 使用独立会话标识。即使地址、模型相同，供应商条目或密钥不同也会隔离；切换 Chat / Responses、Google 原生 / Interactions 同样隔离。
- B → A：配置未变化时恢复 A 的稳定标识。仍发送当前的历史正文与附件，不回滚对话，也不强制新建会话；新增内容可能影响上游的前缀命中。
- 模型级覆盖使用实际生效的供应商配置。上下文用量校准也绑定实际端点和凭据，避免把旧供应商的输入测量值套到新供应商。
- Google Files 上传缓存按供应商和凭据隔离，同地址换账号后重新上传，不复用旧账号的文件 URI。
- 新回复的协议签名、加密推理和服务端工具状态记录本地来源指纹，粒度到消息部件。发送给其他供应商、账号、协议或模型时，只在请求副本中移除不兼容状态，保留历史正文、附件和普通工具结果；服务端工具改为历史文本。原始会话不被改写，切回原配置仍能读取其状态。来源指纹不作为模型输入或 API 字段发送。

历史未标记来源的旧回复无法可靠判断其原账号，保留原兼容行为；不能据此保证旧会话中的所有签名都已隔离。用户手动填写的固定 `session_id`、`prompt_cache_key` 等自定义值仍优先，需要自行确保其作用域合适。

### 诊断

已识别请求的现有请求诊断参数增加：

```text
gateway
cache.optimization
cache.session
cache.tools.sha256
cache.system.sha256
cache.firstUser.sha256
```

仅记录哈希和状态，不新增原始提示词、密钥或 Base64 日志。比较相邻请求可以发现 system、工具或首条用户内容变化。原有请求日志与预览布局不变。

本轮保持读取上游的标准缓存字段：Google `cachedContentTokenCount`、Chat `prompt_tokens_details.cached_tokens`、Responses `input_tokens_details.cached_tokens`。本机请求拦截器覆盖普通及流式传输，验证缓存读取量能进入应用统计。

**这些改动减少客户端造成的缓存漂移，不保证 Google 每次命中。** Google 项目轮换、上游驱逐、模型门槛、Gemini 4 尾部重处理与网关统计版本仍影响结果。控制台只显示输入/输出时，需要对照请求诊断与上游原始 usage；输入量大本身不是已命中的证明。本轮不创建付费显式缓存资源。

## 固定余额接口

启用原有“余额查询”开关后，已识别或手动选择的 Sub2API 使用：

```text
GET /v1/usage?days=1
Authorization: Bearer <当前配置的 API 密钥>
```

查询当前唯一配置密钥对应的额度，不称为全部供应商或全部账户的汇总。

| 返回情况 | 显示 |
| --- | --- |
| 钱包模式的 `balance` | 钱包金额 |
| 密钥总额度 | 密钥剩余金额 |
| 只有窗口额度 | 分别显示 5 小时、日、周剩余 |
| 订阅 `remaining >= 0` | 当前最紧窗口的订阅剩余 |
| 订阅 `remaining = -1` | 订阅不限额 |
| 无有效订阅、无返回额度、业务错误 | 明确错误，不转换为 0 |

金额使用 Decimal。设置页可显示多行窗口信息；普通供应商条目保持紧凑显示。Google / Claude 配置也可以查询已识别的 Sub2API 余额。

Sub2API 下隐藏自定义路径与 JSON 提取框，展示固定接口说明；通用 OpenAI 配置仍保留原入口，并允许完整 URL。没有新增应用内外部文档按钮。

余额缓存同时绑定供应商、Base URL、密钥指纹、协议配置、网关类型和余额选项；修改配置会重新查询，不复用另一账户或端点的结果。切换协议时保留网关选择。

## 验证

2026-12-08 单密钥与供应商切换修正：AI 模块 627 项、应用模块 1,581 项 JVM 测试通过，包含应用主代码与测试代码编译。专项覆盖 Sub2API 和消息来源共 23 项，以及上下文统计 8 项。`git diff --check` 与文档本地链接检查通过。

完整回归日志：`build/reports/qa-build/20261208-011601/attempt-1.log`。随后补充不规范来源标记的兼容处理，AI 627 项和上下文统计 8 项再次通过，记录见 `build/reports/qa-build/20261208-012020/attempt-1.log`。

回归入口：

```text
python scripts/build_qa.py :ai:testDebugUnitTest --tests "*Sub2Api*" --offline --max-attempts 1 --heap-mib 1536
python scripts/build_qa.py :ai:testDebugUnitTest :app:testDebugUnitTest --offline --max-attempts 1 --heap-mib 1536
```

测试覆盖身份识别、假阳性、路径前缀、旧配置、单密钥跨轮与进程稳定性、A → B → A 会话隔离、自定义参数优先、鉴权与限流错误不换密钥和不额外重发、流式提前取消、历史协议状态隔离、上传缓存身份、Chat / Responses / Google 实际 wire 请求与缓存 usage、流式 usage，以及钱包、订阅、窗口和缺失额度。

测试使用合成内容和本地 HTTP 拦截器。本轮未上传真实对话或附件，没有执行供应商付费调用，也没有真机安装；因此不能把本机回归结果当作某个真实站点缓存命中率已经提升的证明。

相关依据：[网关缓存审阅](gateway-gemini-cache-review-20261208.md)、[余额及协议审阅](gateway-balance-gemini-review-20261207.md)。

后续 NewAPI / OneAPI 实施见[网关适配补充](newapi-oneapi-gateway.md)；本日后续统一回归与 USB 真机结果见[验证记录](gateway-context-verification-20261208.md)，包含本页早先尚未实测的修改。
