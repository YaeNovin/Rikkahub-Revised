# Agnes 文本模型适配

## 范围与依据

Agnes 是独立模型系列，不复用 Gemini 的参数或 Google 图标。

| 模型标识 | 自动上下文上限 | 最大输出 | 输入 |
| --- | ---: | ---: | --- |
| `agnes-3.0-flash`、`agnes-3-flash` | 512,000 | 65,536 | 文本、图片；Chat Completions 可传视频 |
| `agnes-3.0-pro`、`agnes-3-pro` | 1,000,000 | 256,000 | 文本、图片；Chat Completions 可传视频 |
| `agnes-2.5-pro`、`agnes-2.5-pro-beta`、`agnes-2.5-pro-theta` | 1,000,000 | 65,536 | 文本、图片 |

官方文档使用 `512K`、`1M`、`256K` 简写，自动推断采用十进制保守上限；供应商模型列表中的明确容量优先，用户已有的自定义容量保留。别名用于本地能力识别，请求中的原始模型 ID 不变。供应商不接受别名时，应填写它实际提供的 ID。

模型支持工具调用。已废弃的 `agnes-2.5-pro-alpha`、文生图、视频生成和 Sys1 决策模型不混用本次聊天参数。旧 `agnes-2.5-flash` 文档已重定向到 3.0 Flash，不据此虚构旧模型的现行能力。

## 参数及协议边界

- Chat Completions：温度、Top P、最大输出沿用助手设置；思考模式使用 `chat_template_kwargs.enable_thinking`；可在 Agnes 参数页设置 `tool_choice`。默认思考模式不注入开关，其他已配置的 template 字段保留。
- Messages：思考使用 `thinking.type` 与 `budget_tokens`；预算小于实际输出上限，输出预算不足时关闭思考。
- Responses：支持基本聊天、图片与工具链路；只提供官方已经明确的输出预算，不伪造 `reasoning.effort` 或思考开关。
- 视频只开放 Agnes 3 系列 Chat Completions；音频不开放。未验证的媒体路径不自动套用 Gemini 扩展。
- 图标使用 Lobe Icons 的 Agnes AI 专用标志，离线打包；支持供应商前缀、大小写及展示名称匹配。

## 来源

- [Agnes 3.0 Flash](https://wiki.agnes-ai.com/zh-Hans/docs/agnes-30-flash)
- [Agnes 3.0 Pro](https://wiki.agnes-ai.com/en/docs/agnes-30-pro.md)
- [Agnes 2.5 Pro](https://wiki.agnes-ai.com/zh-Hans/docs/agnes-25-pro)
- [Agnes 2.5 Pro Beta](https://wiki.agnes-ai.com/en/docs/agnes-25-pro-beta.md)
- [Agnes 2.5 Pro Theta](https://wiki.agnes-ai.com/en/docs/agnes-25-pro-theta.md)
- [Agnes AI 图标源码](https://github.com/lobehub/lobe-icons/blob/master/packages/static-svg/icons/agnesai.svg)（Lobe Icons，MIT）

官方文档经 AnySearch 与 DeepSeek Search 交叉检索后核对。请求构造测试不等同于使用付费供应商的真实模型调用；本轮不读取或发送用户 API 密钥。
