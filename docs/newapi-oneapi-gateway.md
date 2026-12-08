# NewAPI / OneAPI 余额与 Gemini 缓存

实现日期：2026-12-08。适用 Google GenerateContent、OpenAI Chat Completions / Responses 下的 Gemini；不为 Interactions API 或 Vertex 直连添加网关缓存参数。

## 识别与设置

供应商配置 → 网关适配，可选择自动识别、通用兼容、Sub2API、NewAPI、OneAPI / Billing 兼容。

自动识别先检查已有 Sub2API 特征，再只读查询同源 `/api/status`。只有成功响应同时包含有效 `quota_per_unit`、`version`、`system_name` 与对应展示字段时才识别；结果缓存 5 分钟，按连接身份隔离并限制数量。公共状态请求不带 API 密钥，也不跟随重定向。官方 Google、OpenAI、Anthropic 地址不做探测。

这是接口兼容性判断，无法证明站点使用某个原版框架。隐藏状态接口、旧分叉和额外认证层可手动选择；通用兼容禁用识别和此处请求适配。所有查询保留反向代理挂载前缀，支持 `/v1`、`/v1beta` 和 `/v1beta/openai` Base URL。

## 固定余额接口

只使用供应商当前填写的一个推理 API 密钥，不读取控制台登录凭据或管理员接口。

| 类型 | 接口 | 展示边界 |
| --- | --- | --- |
| NewAPI | `GET /api/usage/token/` | `code:true` / `success:true` 与 `token_usage` 格式；密钥剩余额度、密钥不限额、过期状态；账户额度仅在站点允许并返回时展示 |
| OneAPI / Billing | `GET /dashboard/billing/subscription` + `GET /dashboard/billing/usage` | `hard_limit_usd - total_usage / 100`；标为站点展示额度，单位及作用域取决于站点配置 |

NewAPI 的 quota 不使用硬编码换算常数。只有 `/api/status` 明确声明 USD 且提供正的 `quota_per_unit` 时才换算美元；其他情况保留原始 quota，不将人民币、token 或自定义单位误标为美元。OneAPI 仅将精确的 `100000000` 哨兵识别为不限额。

HTTP 401 / 403、429 分别提示鉴权失败与限流。HTTP 200 中的业务错误、缺失字段或未知结构同样是错误，不显示为零余额。响应体大小有上限，不转发凭据到重定向站点。固定接口说明位于现有余额查询展开区；通用供应商仍保留自定义接口设置。

## Gemini 缓存

- 工具声明按名称排序；同一配置、模型、对话产生稳定的 `X-Rikka-Session`，绑定供应商 UUID、规范化 URL、密钥指纹和实际协议，不使用每次变化的请求 ID。
- NewAPI 管理员需要配置 Gemini 的渠道亲和规则：匹配站点实际 Gemini 模型名及路径，将 `request_header` 类型、`X-Rikka-Session` 作为键源。官方当前默认亲和规则未包含 Gemini，客户端发送头本身不会启用亲和。
- 旧 OneAPI 没有对应的原生会话亲和能力；该头只供已配置的代理或分叉使用，不能宣称默认生效。
- 不注入伪造的 `cachedContent` 或 OpenAI 缓存字段到 Google 请求，不自动创建有存储费用的显式缓存资源。
- Google 的 `cachedContentTokenCount`、Chat 的 `prompt_tokens_details.cached_tokens`、Responses 的 `input_tokens_details.cached_tokens` 继续进入应用统计。旧 OneAPI 若未透传缓存 usage，客户端无法补造该数值。
- A → B → A 供应商切换、签名来源隔离与文件缓存隔离延续 [Sub2API 适配](sub2api-gateway.md)；时间提醒修正见[按需工具与时间提醒](on-demand-tool-discovery-20261206.md)。

诊断保留现有日志布局，展示网关类型及 system、tools、首条用户内容哈希，帮助识别前缀变化。稳定前缀和路由只能减少应用造成的缓存损失，不能保证命中；阈值、TTL、上游项目与账号轮换、网关转换及统计版本仍需实站对照。

## 依据

本轮使用 AnySearch 与 Tavily 交叉检索，读取官方源码；版本与历史差异见[余额协议审阅](gateway-balance-gemini-review-20261207.md)及[缓存审阅](gateway-gemini-cache-review-20261208.md)。

- [NewAPI token 查询](https://github.com/QuantumNous/new-api/blob/main/controller/token.go)
- [NewAPI 公共状态](https://github.com/QuantumNous/new-api/blob/main/controller/misc.go)
- [NewAPI 渠道亲和默认设置](https://github.com/QuantumNous/new-api/blob/main/setting/operation_setting/channel_affinity_setting.go)
- [OneAPI Billing](https://github.com/songquanpeng/one-api/blob/main/controller/billing.go)
- [OneAPI 公共状态](https://github.com/songquanpeng/one-api/blob/main/controller/misc.go)

验证记录见[工具历史恢复与网关实测](gateway-context-verification-20261208.md)。
