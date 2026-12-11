# 搜索服务余额与额度查询

日期：2026-12-11。

## 已接入

| 服务 | 固定接口（GET） | 展示范围与单位 | 官方依据 |
| --- | --- | --- | --- |
| Tavily | `https://api.tavily.com/usage` | 当前计费周期的账户套餐额度、按量用量、所选密钥的用量与上限；单位 credits，不作为美元余额 | [Usage](https://docs.tavily.com/documentation/api-reference/endpoint/usage) |
| DeepSeek | `https://api.deepseek.com/user/balance` | 账户钱包的可用余额；按返回结果分别显示 CNY、USD。搜索与模型使用同一账户钱包 | [Get User Balance](https://api-docs.deepseek.com/api/get-user-balance) |
| Linkup | `https://api.linkup.so/v1/credits/balance` | 账户剩余 credits，不推断货币换算 | [Balance](https://docs.linkup.so/pages/documentation/endpoints/account/balance) |
| Firecrawl | `https://api.firecrawl.dev/v2/team/credit-usage` | 团队剩余 credits、计划额度；不将 rollover 后的剩余额度限制在计划额度以内 | [Credit Usage](https://docs.firecrawl.dev/api-reference/endpoint/credit-usage) |
| 博查 | `https://api.bocha.cn/v1/fund/remaining` | `data.remaining`，人民币 CNY | [余额查询](https://docs.bocha.cn/api/fund-remaining.md) |

入口：设置 → 搜索服务 → 对应服务 → 余额与额度。复用此搜索配置的 API 密钥，不要求重复填写。多个密钥时按序号选择其中一个；不会随机轮询、合计不同账户的钱包或额外查询其他密钥。

Tavily 的密钥 `limit: null` 按官方含义显示“未设密钥上限”，同时说明仍受账户额度约束；缺失字段则显示“未返回上限”，两者不混淆。

## 尚未接入的边界

“未确认公开接口”指本轮未找到适合当前搜索凭据、可作为稳定接入契约的官方接口，不代表供应商绝对没有此能力。检索交叉使用 Tavily、AnySearch、DeepSeek，最终以官方正文为准。

| 服务 | 处理方式与原因 |
| --- | --- |
| AnySearch（内置 MCP） | [官方用量文档](https://www.anysearch.com/docs/usage-and-rate-limits.md) 指引控制台查看每日额度、Pro credits，未公开确认可用搜索 API Key 查询余额的接口。在 MCP 密钥处提供控制台入口；不抓取登录会话、不使用社区发现的私有账户接口、不估算剩余额度。 |
| Exa | [Team Management 用量接口](https://exa.ai/docs/reference/team-management/get-api-key-usage) 需要单独开通及服务账户密钥，用量统计也不等于预付余额。当前搜索密钥不用于尝试账户管理接口。 |
| Grok / xAI | [Management API](https://docs.x.ai/developers/management-api) 使用团队管理凭据；普通搜索密钥不能替代。自定义代理的余额应由其自己的控制台提供。 |
| Jina | Token 余额与资金不同。[官方仓库历史讨论](https://github.com/jina-ai/reader/issues/64) 提到过 Reader 根页面的文本额度展示，未确认为当前稳定 JSON 契约。社区提及的控制台 `fe_user?api_key=...` 不作为公开接口接入，不把密钥放入查询 URL。 |
| Perplexity | [API 账户文档](https://docs.perplexity.ai/docs/getting-started/projects) 提供控制台查看余额；检索到的 [Computer Analytics](https://docs.perplexity.ai/docs/admin/computer-analytics-api) 属于组织产品用量，不当作搜索 API 钱包余额。 |
| Brave | 速率限制与订阅额度不同；未确认公开余额接口，提供官方控制台入口。 |
| 豆包 / 火山引擎 | 搜索 Custom / Global 凭据与云账户账务凭据不同，未用搜索密钥查询云账户资金。 |
| 智谱、秘塔、Serper、Tinyfish、Ollama、RikkaHub 搜索 | 本轮未确认适用当前搜索凭据的官方余额接口。已提供相应说明；有已知控制台的服务提供跳转，避免用推断或响应限速数据代替余额。 |
| Bing、本地 / 自建 SearXNG、自定义 HTTP / JS | 没有统一账户契约，不发起自动余额探测。 |

## 请求、缓存与日志

- 进入页面、修改设置、滚动列表和发送聊天消息均不会触发账户请求；只有点击查询图标才会请求。重开页面可读取已有的内存缓存。
- 成功结果缓存 5 分钟；手动刷新最短间隔 1 分钟，适配 Tavily `/usage` 的低频率要求。失败结果也有冷却期；429 支持 `Retry-After` 秒数和 HTTP 日期，等待范围为 1 分钟至 24 小时。
- 缓存按供应商和密钥摘要区分，最多 64 项；同一凭据的并发查询合并，不按配置分组重复查询。不落盘保存余额缓存和查询凭据。
- 接口固定使用 HTTPS 和 Bearer 请求头，禁止跟随重定向，限定超时和响应体大小；错误展示不回显服务端正文、URL 或凭据。
- 使用本地 `BalanceLogContext` 标记，进入“余额查询 → Base URL → 记录”，沿用请求日志的脱敏、正文开关及 36 小时过期清理，不新增服务端参数或头。
- 缺少金额字段、业务失败、格式异常不会显示为零余额；区分鉴权失败、额度不足、限流、接口不可用、网络和服务异常。
- 仍保留账户与密钥的不同作用域，不把 credits、Token、调用次数、速率限制直接换算成资金。

## 验证

`python scripts/build_qa.py :search:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug --offline --heap-mib 2048` 通过，单工作进程运行，Gradle 堆限制为 2 GiB。

- 搜索模块 47 项、应用模块 1,634 项，共 1,681 项单元测试通过，无失败、错误或跳过。
- 本轮新增 16 项测试：五家固定接口和认证、金额精度、币种与 credits 区分、Tavily 无上限语义、缺失 / 异常响应、分密钥缓存、刷新间隔、并发合并、鉴权 / 限流 / 接口错误、Retry-After，以及余额日志分类与 36 小时边界。
- 最终 Debug APK 构建成功；构建记录：`build/reports/qa-build/20261211-125851/attempt-1.log`。测试 XML 位于 `search/build/test-results/testDebugUnitTest/` 和 `app/build/test-results/testDebugUnitTest/`。

验证使用官方响应格式的合成数据与本地 HTTP 拦截器，不读取用户密钥，不发起真实余额或付费搜索请求。本轮未进行真机安装、真实账户联调或完整 Lint；测试结果不替代供应商账户权限与在线服务可用性的验证。
