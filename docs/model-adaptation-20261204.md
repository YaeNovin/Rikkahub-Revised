# 模型适配记录（2026-12-04）

后续补全记录见 [官方模型与参数补全](model-parameter-expansion-20261204.md)，包括当前 Claude 型号、混元独立参数页、Gemini 图片型号与 MiniMax 视觉参数。

本轮使用 AnySearch、Tavily、DeepSeek 交叉定位资料，以供应商官方模型页、迁移指南和 API 文档核对参数。新增规则沿用现有 HTTP 请求与助手参数体系；模型名称参与本地能力匹配，实际请求仍使用用户配置的 model ID。

## 型号与协议

| 模型 | 本轮支持范围 | 关键规则 |
| --- | --- | --- |
| Gemini 4 Neon / `gemini-4-neon` | Google generateContent；现有 Interactions 思考档位识别；OpenAI 兼容 Chat / Responses 的模型参数归一化 | low / medium / high / xhigh，默认 high；不发送旧采样字段或显式缓存 ID；文本、图像、音频、视频输入，文本输出 |
| MiniMax M4 / `MiniMax-M4` | Anthropic Messages、Chat Completions、MiniMax 官方 Responses；助手 MiniMax 参数页 | 必须开启思考；low / medium / high / xhigh / max，AUTO 为 max；移除可变采样、service_tier 和 reasoning_split；输出上限 262,144 |
| Claude Haiku 5.5 / `claude-haiku-5-5` | Anthropic Messages；OpenAI 兼容 Chat / Responses 的模型参数归一化 | adaptive thinking；五档 effort，默认由服务端采用 medium；旧 budget_tokens 转为 adaptive；禁用采样及 Priority Tier；xhigh / max 与 disabled 冲突时恢复 adaptive；保留 forced tool choice；末尾 assistant prefill 转为保留历史后追加续写请求 |
| Qwen4-Max / `qwen4-max` | 补齐现有百炼 Chat / Responses 实现 | Responses 使用 reasoning.effort：minimal→low，medium→high，max→xhigh，none 关闭；删除互斥旧字段；思考输出上限 262,144，非思考 131,072 |
| 混元 Hy4 / Hy4 Flash / Hy4 Preview / Hy3 | TokenHub Chat、Responses、Messages 的模型参数；旧混元预设保留 | Hy4 / Flash 的 Chat 关闭值是 no_think，Preview / Hy3 是 none；Hy3 支持 low/high，无 tools 时可用 low；有 tools 时提升为 high；回传历史思考内容 |

兼容协议的参数归一化不意味着任意中继都实现了该协议。Google 官方 OpenAI 兼容入口不提供 Responses；Gemini Responses 仍沿用项目已有的第三方网关能力边界。音频上传复用 `MediaInputSupport`，不另建重复的音频配置枚举。

Qwen4 的 Anthropic 兼容专用参数页、Gemini Live、Tencent 翻译术语库不在本轮实现范围。已下线的 `qwen4-max-preview` 可使用正式型号的能力匹配，但应用不会擅自改写它的请求 ID。

## 腾讯入口与凭据

新增独立、默认关闭的「腾讯 TokenHub」预设，使用国际站：

```text
https://tokenhub-intl.tencentcloudmaas.com/v1
```

官方国内域名 `https://tokenhub.tencentmaas.com/v1` 也参与精确主机匹配。
用户须在相应地域开通模型并填写该平台 API Key。旧「腾讯Hunyuan」的
`https://api.hunyuan.cloud.tencent.com/v1` 与原 ID 保留，不自动迁移地址、密钥或账户。
Chat / Responses 继续使用 Bearer；Messages 依其协议文档使用 x-api-key 与 anthropic-version。
保留式思考遵循平台默认策略，不额外强制设置 preserved_thinking。

Hy4 / Flash / Preview 以 1,000,000 上下文和 64,000 输出作保守本地容量；Hy3 为 256,000 / 128,000。Hy4 Preview 保持文本输入，避免把正式版视觉能力误套给预览版。用户自设容量与 API 模型发现返回值继续优先。

## 图标

- 新增 Tencent、Kling 的本地 SVG；固定 LobeHub 1.107.0，保留 MIT 授权及文件校验清单。
- 补充千问、豆包、混元、Hy3/Hy4、海螺/稀宇、可灵、TokenHub 等名称。
- 模型品牌优先于本轮相关供应商品牌前缀；TokenHub 与混元图标区分。
- 收紧 o 系列、K3、Ling/Ring、Step、Auto、Exa 的匹配边界，避免普通单词误判。

## 官方依据

- [Gemini 4 Neon 模型](https://aistudio.google.com/docs/models/gemini-4-neon.md)
- [Neon generateContent 迁移说明](https://aistudio.google.com/docs/whats-new-gemini-4-neon.md?generate-content=true)
- [MiniMax 文本生成指南](https://platform.minimax.io/docs/guides/text-generation)
- [MiniMax Chat Completions](https://platform.minimax.io/docs/api-reference/text-chat-openai)
- [MiniMax Responses](https://platform.minimax.io/docs/api-reference/responses-create)
- [Haiku 5.5 概述](https://platform.claude.com/docs/en/models/haiku-5-5/overview)
- [Haiku 5.5 迁移指南](https://platform.claude.com/docs/en/models/haiku-5-5/migration-guide)
- [Claude effort](https://platform.claude.com/docs/en/build-with-claude/effort)
- [Qwen4-Max](https://www.alibabacloud.com/help/zh/model-studio/qwen4-max)
- [百炼 Responses 参数](https://www.alibabacloud.com/help/zh/model-studio/qwen-api-via-openai-responses)
- [腾讯模型表](https://www.tencentcloud.com/document/product/1300/78934)
- [腾讯深度思考](https://www.tencentcloud.com/document/product/1300/80637)
- [TokenHub 调用指南](https://www.tencentcloud.com/document/product/1300/80695)
- [TokenHub Messages](https://cloud.tencent.com/document/product/1823/135874)
- [TokenHub 保留式思考](https://cloud.tencent.com/document/product/1823/133534)

## 验证边界

使用本地构建资源、隔离源码和合成请求进行编译与 JVM 回归，不消耗付费供应商额度。
真实账户的区域开通、定价、服务端路由、缓存命中率及网关对 Responses 的实现，仍需在对应供应商环境验证。

已完成：

- `:ai:testDebugUnitTest`：572 项通过，包含本轮 10 个跨模型、跨协议请求测试。
- `:app:testReleaseUnitTest`：相关筛选的 12 项通过，覆盖图标、供应商预设、MiniMax 地址迁移及关联现有测试；应用 Release Kotlin/Java 编译通过。
- 两个新增 SVG 的 XML 解析、npm 固定归档 SHA-512、所选资源 SHA-256 和 MIT 许可证检查通过。
- 隔离源码与主工作区的 32 个改动或新增源文件、测试及资源逐字节一致；`git diff --check` 通过。

测试采用单工作进程、Kotlin in-process、Gradle 堆 1,536 MiB、测试堆 384 MiB；未执行全仓 Lint。
构建输出记录在本地忽略目录 `build/categorized-tools-20261204/source/build/reports/qa-build/20261204-173456/`。

本轮未请求真机安装、GitHub 推送或正式发布。
