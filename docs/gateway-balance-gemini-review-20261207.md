# Sub2API / New API：余额、Gemini 转换与后续适配

核对日期：2026-12-07。本轮使用 AnySearch、Tavily、DeepSeek 交叉检索，再以官方文档和固定发行版本源码核实。本文是讨论及适配建议，不表示相关功能已经接入。

后续补充见 [One API / Bifrost 与 Gemini 缓存审阅](gateway-gemini-cache-review-20261208.md)，进一步区分 Gemini 4 隐式缓存、较早系列显式缓存、网关亲和与 usage 观测。

审阅基线：

| 项目 | 发行版本 | 固定提交 |
| --- | --- | --- |
| [Sub2API](https://github.com/Wei-Shaw/sub2api/releases/tag/v0.2.28) | `v0.2.28` | `aa5d53fe81509314f371d53e3b3aa6495ac88b00` |
| [New API](https://github.com/QuantumNous/new-api/releases/tag/v1.0.0-rc.52) | `v1.0.0-rc.52` | `04dfcbb7128982d78b63a2ecb15f6d20c7305f44` |
| RikkaHub Revised | 当前本地公开基线 | `ae8713d5871a29ca4426b2ccc634ca5e5cf404a5` |

结论只能直接用于这些上游实现；站点可能部署旧版、分叉版、插件或不同渠道配置。模型相同、入口都叫 OpenAI 兼容，不代表媒体与内置工具的映射相同。

## 1. 余额获取

### 1.1 三种额度必须区分

- **账户钱包**：账户可以消费的余额。
- **当前密钥额度**：站点为这个 API key 分配的预算，可能小于账户钱包，也可能不限额。
- **订阅窗口**：日、周、月或其他窗口中的剩余用量，不等于可提现或可累加的钱包余额。

同时存在这些限制时，不能简单相加，也不能把某一个数当作“供应商总余额”。

### 1.2 New API

优先入口为 `GET /api/usage/token/`，使用 `Authorization: Bearer <推理密钥>`，不要求另填管理员凭据。[N1][N2]

主要字段：

| 字段 | 含义 |
| --- | --- |
| `data.total_available` | 当前密钥的剩余额度，站点内部 quota 数值 |
| `data.total_granted` | 当前密钥已用与剩余之和，不是剩余额度 |
| `data.total_used` | 当前密钥已用额度 |
| `data.unlimited_quota` | 仅说明当前密钥不限额 |
| `data.expires_at` | 秒级过期时间；此接口将永久有效转换为 `0` |
| `data.user_quota.total_available` | 账户 quota，仅在密钥允许 `AllowUserQuotaQuery` 时返回 |
| `data.model_limits` / `model_limits_enabled` | 密钥的模型限制 |

`TokenAuthReadOnly` 允许已过期、已耗尽的密钥查询；仍拒绝禁用密钥，并检查 IP 限制和用户状态。因此比普通推理鉴权更适合余额查询，不能将查询成功解释为该密钥仍可推理。

quota 不是通用货币单位。审阅版本默认 `QuotaPerUnit = 500000`，但应用不能据此给所有部署硬编码美元换算；站点展示还可能使用 CNY、TOKENS 等。缺少明确换算配置时应显示“额度”，而非金额。

旧兼容入口仍有：

```text
GET /dashboard/billing/subscription
GET /dashboard/billing/usage
```

也注册了 `/v1/dashboard/billing/...` 别名。[N3]

需要注意：

1. `hard_limit_usd` 是总授予量；`total_usage` 是已用展示值的 100 倍。仅在作用域和展示单位一致、且不是无限额哨兵值时，才可用 `hard_limit_usd - total_usage / 100` 推算剩余。
2. 站点的 `DisplayTokenStatEnabled` 决定这些接口展示当前密钥还是用户额度。
3. 虽然字段名带 `usd`，实际数值跟随站点的展示类型；不能只读名字判断货币。
4. 不限额密钥可能返回 `100000000` 哨兵值，不能当真实钱包余额。
5. 业务错误可能装在 HTTP 200 的 `error` 对象中；旧路由使用普通 `TokenAuth`，查询耗尽、过期密钥可能先被鉴权拒绝。

面板的 `/api/user/self`、订阅接口与上述推理密钥接口属于不同鉴权范围。新版面板访问令牌也不等于模型调用 key。若以后需要面板订阅数据，应单独适配低权限凭据，不能要求用户把管理员 key、密码或登录 Cookie 填进普通供应商 API key 栏。[N10]

### 1.3 Sub2API

优先入口为 `GET /v1/usage`，使用当前推理密钥鉴权。该路由跳过过期、额度等计费执行检查，以便读取自身用量，但仍执行密钥、用户和 IP 等认证检查。[S1][S2]

| 返回情况 | 需要读取的内容 | 展示含义 |
| --- | --- | --- |
| `mode = quota_limited`，密钥有总额度 | `quota.limit / used / remaining`，顶层也有 `remaining` | 当前密钥预算，单位 USD |
| `mode = quota_limited`，配置了窗口限额 | `rate_limits[]`，含 `window / limit / used / remaining / reset_at` 等 | 5h、1d、7d 等窗口用量；仅有窗口限制时可能没有顶层 `remaining` |
| `mode = unrestricted`，钱包模式 | `balance` / `remaining`，`unit` | 账户钱包余额 |
| `mode = unrestricted`，订阅模式 | `subscription` 与 `remaining` | 日、周、月中约束最紧的剩余额度 |

订阅 `remaining` 的算法是取已配置的日、周、月剩余额度最小值；任一耗尽则为 `0`，没有设置这些限额时为 `-1`。`-1` 应解释为这一维度不限额，不能显示负余额。读取不到有效订阅时，响应可能缺少 `remaining`，也不能自行填 `0`。

`GET /v1/sub2api/billing` 是**当前密钥倍率自省**，提供分组、用户、峰时及最终倍率，**不是余额接口**；响应有 `Cache-Control: no-store`。[S3]

检索中出现的 `/v1/sub2api/account` 来自其他分叉项目，未在上述官方发行版的路由中确认，不能作为通用默认配置。

### 1.4 本项目当前缺口

当前 [BalanceOption](../ai/src/main/java/me/rerere/ai/provider/ProviderSetting.kt)、[OpenAIProvider.getBalance](../ai/src/main/java/me/rerere/ai/provider/providers/openai/OpenAIProvider.kt) 仅支持一个 GET URL、Bearer 推理 key 和一个 JSON 提取路径；[ProviderBalanceText](../app/src/main/java/me/rerere/rikkahub/ui/components/ai/ProviderBalanceText.kt) 仅为 OpenAI 配置展示单项文本。

- URL 是 `baseUrl + apiPath` 拼接。例如 base 含 `/v1` 时，New API 根路由会被错误拼成 `/v1/api/usage/token/`。现有功能可用完整 URL 暂时避开，但不能解决单位和结构差异。
- 没有 quota 换算、币种、无限额、过期、订阅窗口、多字段计算和业务错误识别。
- 缓存为两分钟，键只含供应商 ID 和余额选项，没有 base URL、密钥指纹或账户作用域。换 key / 端点可能继续显示旧值，甚至直到组件重建才重新查询。
- 多 key 轮换会查其中一个 key，不能标成全部 key 或账户的总余额。
- 余额请求未复用自定义鉴权头；以后接入独立余额凭据时还需要明确允许发送的目标地址，避免凭据随探测或跨站跳转扩散。
- 数字先转 Float 再格式化，金额更适合 Decimal；HTTP 响应应统一以 `use` 管理，尤其补全非成功响应的关闭路径。

建议建立结构化余额结果，保留作用域、原始额度、单位、无限额状态、窗口与重置时间、查询时间及错误类别。站点类型可选“通用 / New API / Sub2API”，也允许手动路径覆盖；不能靠站点名称或模型名自动认定部署能力。

## 2. Gemini 使用 OpenAI 协议

### 2.1 Google 官方兼容层与第三方转换层

Google 官方 OpenAI 兼容 base URL 为：

```text
https://generativelanguage.googleapis.com/v1beta/openai/
```

本轮官方文档明确示例包括 Chat Completions、函数调用、图片理解、音频输入，以及 `extra_body.google` 下的部分 Gemini 扩展。音频使用裸 Base64 加 `format`：[G1]

```json
{
  "type": "input_audio",
  "input_audio": {
    "data": "<原始文件的Base64>",
    "format": "wav"
  }
}
```

这不等于 Google 提供 Gemini Responses API，也不证明任意网关接受相同格式的视频或完整的 Google 内置工具。文档的 Batch 兼容部分还明确说明上传、下载使用原生 genai Files 接口，不能据此假定 OpenAI `/files` 已兼容。

本轮官方兼容文档没有提供通用聊天场景下 Google Search、URL Context、代码执行的完整映射；其中 `extra_body.tools` 的表格说明属于特定 Images 场景，不能推广成所有聊天模型均可直接使用。

### 2.2 New API 的 Gemini 通道

审阅版本有 OpenAI Chat / Responses 到 Gemini 原生请求的转换，以及对应的流式响应转换。[N4][N5]

**用户媒体输入：**

- Chat 的 `input_audio` 可以转 Gemini `inlineData`；视频有网关自己的 `video_url` 扩展。
- Responses 转换明确处理 `input_image / input_file / input_audio / input_video`，经文件解析和 MIME 检查后形成 `inlineData`。
- 本项目已实现的 Responses `input_audio.input_audio.data + format`、`input_video.video_url` 字符串形式，在这些字段解析器中都有对应路径。
- 编码转换本身不要求把音频先转写或把视频先抽帧；Base64 是传输编码，不是转码。但仍须实测站点版本、通道、MIME 白名单、请求大小和 Gemini 模型限制。
- 不能把用户媒体输入能力推广到工具结果；Gemini 的 `functionResponse` 有不同约束。
- 本轮检查的默认路由将 OpenAI `/files` 注册为未实现；Responses 的文件解析也不能把孤立 `file_id` 当成可读取媒体。[N6][N7]

**内置工具：**

- `web_search` / `web_search_options` 有到 Gemini `googleSearch` 的转换。
- Chat 还保留特殊方言：名字恰为 `googleSearch`、`codeExecution`、`urlContext` 的 function 声明会被识别成服务器工具。[N8]
- 普通 Responses `code_interpreter`、`url_context` 并不因此自动具有相同语义。转换器对代码执行、URL Context 的跨协议映射有额外限制，并可能记录语义损失。[N9]
- 当前转换损失策略默认是 `allow`，允许转换并产出诊断；`safe / strict` 为可选策略。不能因某处旧注释写着 Safe 就断言站点默认会拒绝所有能力损失。[N9]

因此可以增加 New API 专用方言适配，但不应将其特殊工具声明原样发往所有 OpenAI 端点。应用本地工具也应避开这些保留名称，防止客户端函数被误解释为服务器执行工具。

### 2.3 Sub2API 的 Gemini 转换

审阅版本的 Gemini Chat 大致经过：

```text
OpenAI Chat → Responses 中间表示 → Anthropic Messages 中间表示 → Gemini 原生请求
```

Responses 也先转 Anthropic Messages，再进入同一 Gemini 转换服务。实际出站可能是 API key、服务账号或 OAuth 通道；请求不是原样透传。[S4][S5]

**内置工具：**

- 显式类型 `web_search* / google_search` 能转换为 Gemini `googleSearch`，并存在 grounding 引用及 Responses 搜索事件映射。
- 一个普通函数仅仅叫 `web_search` 仍是客户端工具，不会因此变成 Google 内置搜索。
- 最终工具构造明确输出函数声明和 Google Search；本轮没有确认同等完整的 URL Context、原生代码执行映射。Chat 入口识别 `code_execution` 不代表它在后续转换仍能作为 Gemini 原生工具执行。[S6]

**媒体：**

- Chat 内容转换只处理 text、image_url 和 file；Responses 用户内容转换只处理 text、input_image、input_file。
- 因此本项目当前的 `input_audio / input_video` 内容块在这条链路中没有对应转换，可能被省略。图片转换也要求可解析的 data URL，不能假定远程图片 URL 会被下载。[S7]
- `input_file.file_data` 的 base64 文档路径会进一步转成带 MIME 的 `inlineData`，值得作为独立的媒体方言验证；这不能证明官方承诺所有音视频 MIME、尺寸和上游账号类型均可用，也不应仅为绕过检查将所有媒体伪装成 PDF。
- 只有 `file_id` 的输入在转换器注释和实现中明确无法转换。

Sub2API 也提供 `/v1beta/models/...` 原生入口，并有自管 `/v1beta/cachedContents` 资源；这为使用 Google 协议提供了更直接的路径。但本轮未确认完整的 Google Files 上传、查询、删除路由，原生生成入口不能等同于完整文件服务代理。[S1]

### 2.4 与本项目当前实现的关系

| 项目 | 当前状态 | 后续工作 |
| --- | --- | --- |
| Gemini Responses 音视频 | 自动仅识别 OpenRouter；其他站点需手动兼容开关 | 按网关及 wire format 分适配器，不一概启用 |
| Gemini Chat 音视频 | 现有音视频编码主要是 Qwen / MiMo 专用路径 | 补 Gemini Chat 编码、附件入口和发送前校验 |
| Responses 内置搜索 | 发送 `{"type":"web_search"}` | 对已验证网关保留；验证搜索实际调用及引用 |
| Responses URL Context | 当前分支明确不发送 | 选择已验证网关方言或 Google 原生路径 |
| Google 助手内置工具设置 | Google 原生侧有完整配置 | 逐项明确是否能映射到当前 OpenAI 端点，避免设置显示启用而请求没有携带 |
| 原始音视频 | 现有 Responses 编码保留原字节 | 保持原文件；按端点校验 MIME、大小与编码，不默认转写或抽帧 |

当前媒体范围和应用预算见 [Gemini Responses 音视频](gemini-responses-media.md)：原始音视频总计 14 MiB、完整请求 20 MiB 是本应用阶段性内联预算，不是所有 Gemini 或网关的通用上限。Base64 约增加三分之一传输体积，实际还要计入历史图片、文字和工具参数。

建议能力判断至少使用“模型能力、所选协议、网关方言、站点实际通道”这四层交集。未知能力应标为未验证；不能只见模型名含 Gemini 就开放全部按钮。

## 3. 其他需要同时考虑的内容

### 上下文缓存与 Responses 状态不同

Sub2API 的 `previous_response_id` 用于读取网关保存的历史，再完整重放给无状态 Gemini，不是 Google 的 token 缓存，也不代表历史 token 免计费。审阅实现默认保存 24 小时，单条状态最大 4 MiB；超出可能跳过保存，之后引用旧 ID 会失败。生产可用 Redis，缺少相应缓存能力时有本地回退；资源还受调用者归属校验。[S8]

本应用 Responses 当前默认 `store:false`、发送自身管理的历史，没有自动改用该状态链路；不能把上述网关限制直接归因为本应用现有问题。

显式 `cachedContents`、隐式前缀命中和 Responses 历史状态应分别记录。网关账号池、分组路由、凭据轮换、模型映射以及转换后的前缀稳定性可能影响缓存或资源可用性，需要站点联调确认；不能仅靠调用次数或客户端 token 估算判断供应商是否实际计入缓存。

### 参数、签名和使用量

- Google 官方兼容层的 `extra_body.google.cached_content / thinking_config` 不能假定在每个网关都会保留。New API 本轮转换代码明确适配部分 thinking、image 参数，但没有在已读 Chat 转换函数中看到 `cached_content` 同等映射；还需排除站点自定义规则或透传通道。
- New API 对已支持的 `thinking_config / image_config` 部分字段要求 snake_case；SDK 的 `extra_body` 参数也不等于 wire JSON 中可以无限重复嵌套 `extra_body`。
- 保留工具调用 ID、签名、grounding annotations 和 usage，需要同时核对请求和流式回包。能生成普通文字，不等于多轮工具、缓存统计和引用都已兼容。
- 建议区分原始 token usage、缓存 token、搜索调用、推理 token、网关倍率后的账单；UI 不自行用模型公开价格代替实际站点结算。

### 错误、重试和取消

建议分别展示认证失败、密钥禁用、额度耗尽、订阅窗口耗尽、模型无权限、网关无可用通道、上游限流、媒体不支持及协议转换损失。HTTP 200 也可能是业务错误；HTTP 429 也不总是同一种限流。

客户端停止不保证上游已停止计费。尤其媒体上传、搜索和生图，不应在响应中断后盲目跨协议自动重试；应保留请求 ID、已收到结果及实际状态，避免重复执行与重复扣费。

### 模型目录与可发现能力

`/models` 可用于获知当前密钥可见的模型，但不能单凭模型目录得出 MIME、内置工具、上下文窗口、文件上传、价格和缓存支持。建议允许用户明确选择网关类型并覆盖能力，查询不到功能时回退到普通聊天，而不是移除已选模型。

余额和能力查询应有缓存及并发合并，缓存键包含端点、非明文凭据标识、分组和配置版本。余额保留手动刷新、更新时间；未知或无权读取应显示对应状态，不显示伪造的零余额。

## 4. 建议开发顺序

1. **P0：余额结构与错误处理。** 修正 URL 解析及缓存身份；新增 New API、Sub2API 余额预设，区分账户、密钥、窗口、单位和无限额，保留通用配置。
2. **P0：发送前能力校验。** 对已知不支持的媒体/工具明确提示，杜绝客户端“已发送附件”而网关实际只收到正文的静默降级。
3. **P1：Gemini OpenAI 方言。** 先补 Google 官方 / New API Chat 音频；验证 New API Responses 媒体和搜索，再单独验证 Sub2API 的 input_file 媒体路径及原生 Google 入口。
4. **P1：工具与元数据闭环。** 将设置、实际请求、工具执行、引用展示、thought signature 和 usage 统一验证；不支持的项隐藏或标出原因。
5. **P2：高级资源与账单。** 再加入网关自管缓存、文件生命周期、订阅窗口明细与倍率。任何服务器历史存储应单独设置，不与缓存折扣合并成一个开关。

实施后应先做本地请求体与错误夹具测试，再对明确站点版本做联调：钱包/订阅/耗尽 key、普通函数与内置搜索共存、图片及短音视频、两轮工具调用、流式取消、缓存 usage。当前只完成文档和源码审查，没有向用户网关提交文件或调用付费模型，也没有执行本轮真机验证。

## 来源

- [G1] [Google 官方 OpenAI compatibility](https://ai.google.dev/gemini-api/docs/openai)。
- [N1] [New API：GetTokenUsage](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/controller/token.go#L231)。
- [N2] [New API：TokenAuthReadOnly](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/middleware/auth.go#L455)。
- [N3] [New API：兼容 billing 计算](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/controller/billing.go)、[路由](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/router/dashboard.go)。
- [N4] [New API：Chat → Gemini](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/oai_chat/to_gemini_chat_req.go)。
- [N5] [New API：Responses → Gemini](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/oai_responses/to_gemini_chat_req.go#L220)。
- [N6] [New API：Responses 媒体字段解析](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/oai_responses/req_helpers.go#L241)。
- [N7] [New API：relay 路由及 Files 未实现项](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/router/relay-router.go#L170)。
- [N8] [New API：特殊工具名解析](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/toolconv/decode.go#L652)。
- [N9] [New API：Gemini 工具编码](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/toolconv/encode.go#L745)、[默认 allow 策略](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/convmeta/options.go#L127)。
- [N10] [New API 官方文档：用户 API 令牌](https://docs.newapi.pro/zh/docs/guide/feature-guide/user/token)、[安全设置](https://docs.newapi.pro/zh/docs/guide/feature-guide/user/security)。
- [S1] [Sub2API：网关路由](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/server/routes/gateway.go#L202)。
- [S2] [Sub2API：Usage](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/handler/gateway_handler.go#L1841)、[查询与计费执行的鉴权区别](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/server/middleware/api_key_auth.go#L30)。
- [S3] [Sub2API：倍率自省](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/handler/gateway_key_billing.go)。
- [S4] [Sub2API：Gemini Chat 兼容服务](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_chat_completions_compat_service.go)。
- [S5] [Sub2API：Gemini Responses 兼容服务](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_responses_compat_service.go#L35)。
- [S6] [Sub2API：最终 Gemini 工具构造](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_messages_compat_service.go#L4128)。
- [S7] [Sub2API：Chat 内容转换](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/pkg/apicompat/chatcompletions_to_responses.go#L449)、[Responses 用户内容转换](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/pkg/apicompat/responses_to_anthropic_request.go#L570)。
- [S8] [Sub2API：Responses 状态 TTL、上限与历史重放](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_responses_state.go)。
