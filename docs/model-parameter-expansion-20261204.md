# 官方模型与参数补全（2026-12-04）

本记录延续 [第一轮适配](model-adaptation-20261204.md)，使用 AnySearch、Tavily、DeepSeek 交叉定位资料，再以供应商官方模型目录、迁移指南和 API 文档核对。下面区分新增型号、已有型号的参数补全，以及尚需独立协议实现的能力。

## Claude

当前对话型号补齐 Opus 5.5、Sonnet 5.5、Fable 5.2、Mythos 5.2，并复核已适配的 Haiku 5.5。Mythos 是否可调用取决于账户权限；本地能力识别不会替用户开通模型。

| 参数或行为 | 支持与限制 |
| --- | --- |
| `output_config.effort` | 按型号提供 low / medium / high / xhigh / max；Opus 5.5、Haiku 5.5 默认 medium，Sonnet 5.5、Fable/Mythos 5.2 默认 high |
| `thinking.type` | Opus 5.5、Fable/Mythos 5.2 始终 adaptive；Sonnet 5.5 可选择 between_tools，关闭回答前思考并保留工具间思考；xhigh/max 要求 adaptive |
| `speed` | 对官方原生接口的 Opus 5.5、Fable/Mythos 5.2 开放 standard / fast；默认不指定，Fast 有额外费用 |
| `thinking.block_binding.prefix_mismatch_behavior` | 提供供应商默认、error、drop_block；仅在官方接口、支持的型号及 adaptive 模式下发送 |
| 请求头 | 选择前缀检查行为时合并 `thinking-binding-controls-2026-08-01`，保留用户已有的其他 `anthropic-beta` 值 |
| 请求校验 | 在自定义 JSON 合并后清理不支持的采样、旧思考预算与服务等级，将上述当前型号输出上限限制为 128,000 |
| 工具选择 | 当前 Opus/Sonnet/Fable/Mythos 的强制调用回退 auto；Haiku 5.5 保留其官方强制调用能力 |
| 历史回放 | 保留空文本但有签名的 Haiku 思考块；不允许 assistant prefill 的新型号保留历史并追加续写指令 |

助手的 Claude 参数页增加思考深度、生成速度、Sonnet 思考方式和历史前缀处理。Fast 与前缀处理仅在官方原生接口开放。OpenAI 兼容 Chat/Responses 保留模型参数归一化，但原生专有字段不自动转发到中继；Responses 的 Claude 专有参数页仍沿用原有限制。

## 腾讯混元

增加「混元参数」页，覆盖 TokenHub 的 Hy4 / Hy4 Flash / Hy4 Preview / Hy3，支持以下持久化设置：

- 保留式思考：供应商默认、开启、关闭。
- 工具选择：供应商默认、自动、不调用。
- 输出格式：默认、文本、JSON 对象、JSON Schema；Messages 仅提供默认或 JSON Schema。
- 思考深度继续按型号约束，Hy3 有 low/high，Hy4 系列为 high，另可关闭思考。

三个协议分别编码，避免字段串用：

| 参数 | Chat Completions | Responses | Messages |
| --- | --- | --- | --- |
| 保留式思考 | 顶层 `preserved_thinking` | `reasoning.preserved_thinking` | 请求头 `HY-Preserved-Thinking` |
| 思考深度 | `reasoning_effort` | `reasoning.effort` | `output_config.effort` 与 `thinking.type` |
| 输出格式 | `response_format` | `text.format` | `output_config.format` |

专有选项只向精确匹配的 `tokenhub.tencentmaas.com`、`tokenhub-intl.tencentcloudmaas.com` 发送。旧混元地址及旧型号不自动迁移，未识别的旧型号保留原协议的通用参数页。

增加 Hy-MT3 Pro / Plus / Lite 预设，并识别 Hy-MT2 对应别名。翻译型号使用文字输入，不发送思考与函数工具，容量为 8,000 上下文、4,000 输出。国际模型目录已列 MT3，部分中文调用指南仍使用 MT2 示例；应用同时识别两者，实际请求 ID 保持用户配置值，型号可用性以账户所在地域为准。翻译术语库和 TokenHub 平台管理接口不在本轮范围。

## Gemini

- 补齐 Gemini 3.6 Flash、3.1 Flash-Lite、3.1 Flash-Lite Image 的识别与能力，复核 3.5 Flash-Lite 及现有 Gemini 4 系列的视频输入声明。
- 在 Google 原生 generateContent 中，3.6 Flash / 3.5 Flash-Lite 清理旧采样字段与 `thinkingBudget`，输出上限 65,536；保留历史并避免 assistant prefill。显示名、带供应商前缀的 ID 都参与识别。
- 对支持 minimal 的 Flash 型号补齐思考档位，包括 Interactions 的 minimal 编码，避免错误映射为 low。
- Gemini 参数页增加函数名称白名单：仅在 ANY / VALIDATED 模式及 generateContent 下提供。发送时与实际注册工具取交集并去重；配置非空但无可用匹配时使用 NONE，避免扩大调用范围。Interactions 不展示此项。
- Nano Banana 2.1（`gemini-nano-banana-2.1`）复用已有原生图片生成和编辑流程：1K / 2K / 4K、扩展比例、minimal / medium / high 思考、最多 14 张参考图，以及网页/图片 grounding。图片分辨率、比例等仍使用现有生成参数界面。

Google 官方 OpenAI 兼容入口与第三方 Responses 网关的能力不同；本轮不把原生新增字段直接套到任意兼容协议。Gemini Live、实时翻译、独立 TTS/转写模型需要各自的流式媒体协议，本轮未将其作为普通对话模型接入。

## MiniMax

官方当前聊天目录的 M4、M3.1 Flash、M3 已有模型识别，本轮补全参数页与请求映射，没有虚构新的聊天型号。

| 参数 | 实现 |
| --- | --- |
| 视觉清晰度 | 供应商默认、low、default、high |
| `max_long_side_pixel` | 可选正整数，限制视觉输入的最长边 |
| 视频 `fps` | 0.2–5，留空使用供应商默认 |
| 字段位置 | Chat 放在 `image_url` / `video_url` 内；Messages 放在媒体 `source` 内；不写入顶层 |
| 文件引用 | 保留 `mm_file://` 引用，避免误当作本地文件读取 |
| Responses 思考 | M3 映射开启/关闭到 high/none；M3.1 Flash、M4 始终思考，默认 max |

Responses 隐藏该协议未声明的视觉缩放、service tier、reasoning split 控件，并清理不支持的有状态字段。M3/M3.1 使用现有输出限制，M4 为 262,144。H3 视频任务、H3 独立图像接口及新的语音协议仍需单独实现，未混入聊天请求。

## 图标与配置兼容

- `Qwen`、`QwQ`、`QVQ`、千问/千問、通义/通義等继续匹配 Qwen 图标。
- 百炼/百煉、Bailian、DashScope、Alibaba Model Studio 匹配新增的百炼图标；名称同时包含明确 Qwen 品牌时优先使用模型图标。
- 补齐 Hy-MT2/3 的混元图标匹配。
- 新图标固定来源 `@lobehub/icons-static-svg` 1.107.0（MIT），文件校验与许可证见资源目录的 `lobehub-additions.json`、`LobeHub-LICENSE.txt` 及 [第三方声明](THIRD_PARTY_NOTICES.md)。

新增助手字段都有默认值，旧备份缺少字段时可正常读取。新增预设只影响新的默认配置；不会覆盖用户已保存的地址、密钥、API 版本或模型列表。已有供应商可手动添加对应模型或通过供应商模型发现获取；原生 Claude 参数需使用官方当前支持的 API 版本。

参数页沿用现有 Compose 控件、主题色与 `CustomColors`，没有增加固定黑白文字颜色。本轮 UI 指南检索未命中专门的参数表单条目，因此复用项目已有交互方式。

## 官方依据

- [Claude 模型目录](https://platform.claude.com/docs/en/models/overview)、[Opus 5.5](https://platform.claude.com/docs/en/models/opus-5-5/whats-new-opus-5-5)、[Sonnet 5.5 迁移](https://platform.claude.com/docs/en/models/sonnet-5-5/migration-guide)。
- [Fable 5.2](https://platform.claude.com/docs/en/models/fable-5-2/overview)、[Mythos 5.2](https://platform.claude.com/docs/en/models/mythos-5-2/overview)、[Fast mode](https://platform.claude.com/docs/en/build-with-claude/fast-mode)、[思考前缀检查](https://platform.claude.com/docs/en/build-with-claude/preserved-thinking/prefix-checks)。
- [腾讯模型目录](https://www.tencentcloud.com/document/product/1300/78934)、[调用指南](https://www.tencentcloud.com/document/product/1300/80695)、[深度思考](https://www.tencentcloud.com/document/product/1300/80637)、[国内调用指南](https://cloud.tencent.com/document/product/1823/132252)。
- [Gemini 模型目录](https://aistudio.google.com/docs/models)、[3.6 Flash 迁移](https://aistudio.google.com/docs/whats-new-gemini-3.6?generate-content=true)、[Nano Banana 2.1](https://aistudio.google.com/docs/models/gemini-nano-banana-2.1)、[generateContent REST](https://ai.google.dev/api/rest/v1beta/models/generateContent?hl=en)。
- [MiniMax 模型目录](https://platform.minimax.io/docs/guides/models-intro)、[Chat 参数](https://platform.minimax.io/docs/api-reference/text-openai-api)、[Messages 参数](https://platform.minimax.io/docs/api-reference/text-anthropic-api)、[Responses 参数](https://platform.minimax.io/docs/api-reference/responses-create)。

## 本机验证

使用统一本地构建资源、隔离源码与离线合成请求，不调用付费模型。

- AI 模块 Debug 单元测试 **583 项通过**；包含当前型号请求、思考冲突、工具选择、请求头、媒体字段、函数白名单和图片能力回归。
- 应用 Release 相关筛选测试 **20 项通过**；覆盖参数路由、配置序列化与旧备份默认值、供应商预设、实际请求参数、图标匹配等。合计 **603 项**，没有失败或跳过。
- 应用及 AI 的 Release Kotlin/Java 编译通过；未构建或安装 APK。
- 隔离源码与主工作区 **46 个**改动/新增源文件、测试、资源逐字节一致；`git diff --check` 通过。
- 新增的三个 SVG 和既有 Qwen SVG 均可解析；资源清单的四个 SHA-256 与字节数一致，MIT 许可证已保留。
- 单工作进程、Kotlin in-process、Gradle 堆 **1,280 MiB**、测试堆 **384 MiB**；通过系统提交余量预算检查后运行，未执行全仓 Lint。

最后一次完整回归输出位于本地忽略目录 `build/categorized-tools-20261204/source/build/reports/qa-build/20261204-183416/`；XML 结果位于该隔离源码的 `ai/build/test-results/testDebugUnitTest/`、`app/build/test-results/testReleaseUnitTest/`。资源与源码检查结果位于 `build/model-expansion-20261204/verification.json`。

以上结果不代表真机界面检查或付费供应商调用验证。实际账户权限、地域开通、网关协议支持与服务端执行效果仍需对应环境验证。
