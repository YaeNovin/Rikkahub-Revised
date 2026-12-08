# 余额与额度查询扩展

2026-12-08 参考 CC Switch 的「内置模板、独立查询凭据、请求描述与提取、测试入口」进行 Android 适配。查询不依赖聊天协议；OpenAI、Google、Claude 的供应商都能配置。

## 查询方式

供应商设置 → 余额与额度查询 → 展开。仍需用户开启原有查询开关。

| 方式 | 使用情景 |
| --- | --- |
| 自动识别 / 原有配置 | 官方域名模板、Sub2API / NewAPI / OneAPI；保留用户自定义的旧路径与表达式 |
| 官方钱包模板 | DeepSeek、SiliconFlow、OpenRouter、Moonshot、StepFun、Novita AI、MiMo 按量账户 |
| NewAPI / OneAPI 账户令牌 | 查询控制台账户 quota；需账户访问令牌及用户 ID，与推理 API Key 不同 |
| 自定义请求 | 私有部署、非标准认证、POST JSON、其他公开余额接口 |

自动识别按实际 host 匹配，不使用模型名、供应商显示名称或 URL 路径内的关键词。已有默认官方余额配置按模板解释，用户改过的路径或表达式优先作为自定义请求，显式选择模板可覆盖它。手动选择的网关保持固定接口优先；选择自定义请求可绕过固定网关接口。

## 已实现的官方格式

| 服务 | 路径 | 金额含义 |
| --- | --- | --- |
| DeepSeek | `/user/balance` | 各币种 total_balance；存在有余额的钱包时隐藏空钱包 |
| SiliconFlow | `/v1/user/info` | totalBalance；国内 CNY / 国际 USD |
| OpenRouter | `/api/v1/credits` | total_credits - total_usage，不把密钥消费上限当账户余额 |
| Moonshot | `/v1/users/me/balance` | available_balance |
| StepFun | `/v1/accounts` | balance，CNY |
| Novita AI | `/v3/user/balance` | availableBalance / 10000，USD |
| MiMo 按量 | `/v1/platform/balance` | total_available - frozen_balance，保留返回币种 |

零或负余额不等于密钥失效；缺少有效金额、业务失败或未知结构不会伪造为 0。此处没有实现 CLI OAuth 官方订阅额度，也没有把 Coding Plan 与钱包余额混为一谈。未提供余额接口的供应商，需要由站点开放接口或配置其支持的查询方式，无法仅凭聊天 API Key 保证查询成功。

## 查询凭据与自定义请求

- 查询 Base URL、查询 API Key 留空时复用供应商当前配置；填写后仅用于余额，不影响聊天。
- 账户模板使用 `Authorization: Bearer <访问令牌>` 和 `New-Api-User: <用户 ID>` 查询 `/api/user/self`。未确认站点换算规则时显示原始 quota，不硬编码美元汇率。
- 自定义请求支持 GET / POST、JSON 请求头与 JSON 请求体。请求头及 JSON 字符串支持 `{{apiKey}}`、`{{baseUrl}}`、`{{accessToken}}`、`{{userId}}`；凭据在 JSON 解析后替换，不拼接成可执行代码。
- 路径延续旧行为，拼接到查询 Base URL 后；同源完整 URL 可指定根路径。控制台在不同域名时应单独填写查询 Base URL。
- 请求不跟随重定向，拒绝 URL 内嵌凭据，要求 HTTPS；手机本地 loopback 测试例外。每个自定义请求的超时可设为 3–60 秒。网关探测与固定查询使用各自既有超时。
- 使用现有 JSON 路径、算术和字符串拼接表达式；余额专用严格模式拒绝缺失字段、非数字操作数及无穷值，不影响其他功能的旧表达式语义。数值处理不随手机数字区域格式变化。

本次没有移植 QuickJS，也不执行下载的 JavaScript。CC Switch 的示例固定换算常数未直接复制到 NewAPI 账户模板。

## 回退与刷新

NewAPI 密钥额度接口仅在 HTTP 404 / 405 时回退 OneAPI Billing。公共状态接口不开放的通用站点，在旧默认路径缺失时可尝试密钥额度 / Billing；鉴权失败、限流和业务错误不会触发路径遍历或更换凭据。

设置页「测试余额查询」使用当前尚未保存的编辑值，并显示结果或分类错误。供应商上的余额文字可点击刷新；临时失败时标注上次成功值与「刷新失败」，鉴权失败仍显示错误，不将旧值冒充新结果。配置、查询账户或地址变化会隔离缓存。

## 参考与验证

通过 AnySearch 与 Tavily 交叉检索并阅读 [CC Switch 用量查询文档](https://github.com/farion1231/cc-switch/blob/main/docs/user-manual/zh/2-providers/2.5-usage-query.md)、[官方余额服务](https://github.com/farion1231/cc-switch/blob/main/src-tauri/src/services/balance.rs)、[域名路由](https://github.com/farion1231/cc-switch/blob/main/src/config/balanceProviders.ts)。核对的余额服务源码 blob 为 `400d6c88df15c31bcf8cbcb39193c48861e029d8`。实现使用项目自身 Kotlin、HTTP 与表达式模块。

本机回归：common 28、AI 661、app 1,584、speech 129，共 2,402 项通过。日志为忽略目录中的 `build/reports/qa-build/20261208-133811/attempt-1.log`。覆盖路径、币种、多钱包、旧配置、自定义凭据、三个协议、POST 替换、账户令牌、网关回退、错误分类及严格提取。

USB 真机：vivo V2301A / Android 16，独立 Debug 包 `me.rerere.rikkahub.revised.speechqa`。13 项全部通过，耗时 26.756 秒，包含原网关回归、三个聊天协议下的自定义 POST 与独立查询凭据、明亮/深色设置页测试按钮、手机本地真实 HTTP、手动刷新及临时失败保留上次结果。主包与测试 APK 已安装。

真机首轮发现 Android ICU 正则不接受未转义的右花括号；已修正占位符表达式并重跑 AI 661 项及全部 13 项真机测试。最终构建日志：`build/reports/qa-build/20261208-134433/attempt-1.log`；设备结果及截图：`build/reports/balance-device-20261208/`，均为忽略的本地证据。手机亮屏设置已恢复。本轮未执行完整 Lint。

验证使用合成账户和手机本地 HTTP，不代表已验证某个真实供应商账户的余额可用性。
