# 官方模型、容量与参数入口核对

2026-12-05。以本地与 GitHub 同步前的代码为基线，使用 AnySearch、Tavily、DeepSeek 交叉查找资料，再核对厂商官方模型目录及接口文档。覆盖已接入的官方对话模型家族；第三方聚合平台自行增加的型号、模型开通权限、实时音视频及独立训练/批处理服务，不等同于普通聊天接口适配。

本轮发现并修正了遗漏，不能把“有一个通用参数页”解释成“该厂商所有 API 功能已经接入”。

## 当前模型与入口

| 厂商 | 核对型号/系列 | 本地上下文规则 | 参数入口与协议边界 |
| --- | --- | --- | --- |
| OpenAI | GPT 6.2 Astra/Sol，保留 6.1/6 与既有型号 | 6 系列 1,050,000；模型发现的容量与用户显式值优先 | OpenAI 参数页；6.2 的工具调用采用 Responses，清理不支持的采样字段 |
| Google | Gemini 4 Neon/Argon/Carbon/Hydrogen，3.x Flash/Flash-Lite，已有图片型号 | 通用已知 Gemini 文本型号 1,048,576；图片型号单独取值 | Gemini 页、内置工具页与图片参数页；generateContent、兼容协议和 Interactions Beta 按实际支持项显示 |
| Anthropic | Opus/Sonnet/Haiku 5.5，Fable/Mythos 5.2，保留可调用旧系列 | 新系列 1,000,000；Models API 的 `max_input_tokens` 已能解析 | Claude 页；effort、adaptive/between_tools、速度、前缀检查按型号和官方端点限制 |
| DeepSeek | `deepseek-flash`、V4 Pro 及兼容旧别名 | **修正为 1,048,576**，旧 V3/R1 规则保留 | DeepSeek 页；Chat、Responses、Messages 分别映射；Beta 前缀、FIM、严格工具有独立限制 |
| MiniMax | M4、M3.1 Flash、M3 | 1,000,000 | MiniMax 页；M4 最大输出 262,144，M3/M3.1 524,288；视觉参数不套入不支持它的 Responses 字段 |
| Kimi | K3、K3.1 Pro/Highspeed，保留 K2.x 兼容 | K3 **修正为 1,048,576**，K2 262,144 | OpenAI 兼容通用页；支持的输出格式、工具选项与思考档位随型号/协议变化 |
| 小米 MiMo | V2.6 Pro/Flash/Pro Ultraspeed | 1,000,000 | 协议通用页；已有思考开关、JSON、采样/工具限制，移除未声明的 OpenAI 服务等级等字段 |
| 智谱/Z.AI | **新增 GLM 5.4**，复核 5.3/Flash/FlashX、5.2 | 5.2–5.4 1,000,000 | 协议通用页；强制思考系列只提供有效深度；原生 Chat 新增保留思考及流式工具控件 |
| 阿里云千问 | Qwen4 Max、3.8 Max/Flash、3.x 与常用别名 | Max/Flash 按具体系列取值；修复将所有 Qwen2.5 误判成 1M 的规则 | Qwen 页覆盖已实现的 OpenAI Chat/Responses 参数；Anthropic 的专用 Qwen 控件仍有边界，见下文 |
| 腾讯混元 | Hy4/Flash、Hy3、Hy-MT3/MT2 | Hy4 1,000,000；Hy3 256,000；翻译 8,000 | 混元页；Chat、Responses、Messages 独立映射，不迁移旧混元地址/密钥 |
| xAI | **补齐 Grok 4.7**，复核 4.3 与既有型号 | 4.7 500,000；4.3 1,000,000 | Grok 页；4.7 支持 low/medium/high/xhigh，隐藏不支持的关闭思考和 logprobs |
| 阶跃星辰 | **补齐 Step 5/Preview**，复核 3.7/3.5 Flash | Step 5 1,000,000；3.7/3.5 256,000 | 协议通用页与基础思考选项；Chat 用 `reasoning_effort`，Messages 用 `output_config.effort`，各型号档位不同 |
| 火山引擎 | Seed Evolving、Seed 2.1、补齐 Seed 2.0 Lite/Mini 容量 | Evolving 1,024,000；Seed 2.0/2.1 256,000 | 协议通用参数、既有思考/搜索能力；endpoint ID 不足以证明实际型号，保留人工容量配置 |

这里的容量是明确已知值或注明的保守值，不是所有部署的承诺。特别是 Qwen2.5 开源权重默认配置通常为 32,768，YaRN/特定托管版本可以扩展；应用不再仅凭家族前缀猜测 1M。服务端返回的容量及用户已填写的值继续优先，不覆盖用户数据。

## 本轮请求与页面修复

- GLM 5.3/5.4 的 Responses 不再把关闭思考编码成 `none`，也不再把有效 `low` 提升成 `high`；迁移旧配置时归一化为允许的 low/high/max。Messages 的 effort 使用独立字段。
- GLM 原生 Chat 新增 `thinking.clear_thinking` 与 `tool_stream` 的开关，默认选择供应商默认；保留思考不再硬编码。工具流开关仅发送到官方端点的流式 Chat 请求，不泄漏给其他供应商或兼容中继。页面继续使用应用主题的卡片、正文、背景和控件颜色。
- GLM 强制思考系列在 Chat、Responses、Messages 下都约束已知最大输出；DeepSeek Flash 带日期后缀的名称也能进入视觉参数路径，Pro 仍保持文字型号边界。
- Step 5 支持五档、Preview/3.7 支持三档、3.5 支持 low/high；请求归一化与基础选项一致。Chat 请求显式选择文档提供的 DeepSeek 风格思考字段，复用已有推理流解析。
- Grok 4.7 补齐本地容量和思考参数匹配；新版不支持的 logprobs 选项不再显示为可用。
- 继续从显示名匹配能力，实际发送的 model ID 保留用户配置。普通自定义型号仍有协议通用参数页，不能因为品牌未匹配就丢失所有设置入口。

## 已检查但仍需独立开发的范围

| 项目 | 当前实际状态 |
| --- | --- |
| Qwen 的 Anthropic 专有参数页 | Messages 可按兼容协议调用，并有通用控制；Qwen 专有页仍限已实现的 Chat/Responses。不能把该回退当成专有设置全部完成 |
| Gemini Interactions 长输出 | 当前同步调用按已有上限处理；后台任务与 long decode 的更大输出窗口需要任务生命周期/续接实现，不能只增加一个数值选项 |
| 语音、视频、图像等独立服务 | 已有各自模块；模型目录中的 Live、实时语音、3D、训练服务等不能套入聊天 JSON。新型号原生支持某模态，也不代表所有兼容协议的附件上传都已开放 |
| GitHub 默认预设与完整历史目录 | 默认预设保持简洁；实际可用型号通过服务端发现或手动添加。退役别名可保留兼容，但不据此宣称官方仍提供旧模型 |
| 所有部署的最大输入/输出分开计量 | 现有容量字段与用户预算仍工作；不能把客户端示例中的 8K 输出值或某套餐的 512K 限制误当成 API 全局限制 |
| 动态模型能力与账户配额 | 已解析服务端容量；不同厂商的实时权限、全部能力元数据和配额仍以其服务端为准，本轮没有使用个人密钥消耗付费推理额度 |

## 资料和验证

下列目录/接口正文优先于旧版本 SDK 例子。检索时 GLM 5.4 的独立型号链接返回 404，实际依据为官方迁移、思考及 Coding Plan 文档中已经明确写出的 5.4 信息；不把不存在的页面作为证据。

- [OpenAI GPT 6.2 Astra](https://developers.openai.com/api/docs/models/gpt-6.2-astra)、[迁移指南](https://developers.openai.com/api/docs/guides/latest-model)
- [Google 模型目录](https://aistudio.google.com/docs/models)、[Neon 迁移](https://aistudio.google.com/docs/whats-new-gemini-4-neon)
- [Claude 模型目录](https://platform.claude.com/docs/en/models/overview)
- [DeepSeek Models API](https://api-docs.deepseek.com/api/list-models)、[型号与价格](https://api-docs.deepseek.com/quick_start/pricing)
- [MiniMax 模型目录](https://platform.minimax.io/docs/guides/text-generation)、[Messages](https://platform.minimax.io/docs/api-reference/text-chat-anthropic)
- [Kimi 型号](https://platform.kimi.com/docs/models)、[容量与定价](https://platform.kimi.com/docs/pricing/chat)、[Chat 参数](https://platform.kimi.com/docs/api/chat)
- [MiMo 型号更新](https://platform.xiaomimimo.com/docs/en-US/updates/model)
- [GLM 迁移](https://docs.z.ai/guides/overview/migrate-to-glm-new)、[思考模式](https://docs.z.ai/guides/capabilities/thinking-mode)、[Flash 多模态](https://docs.z.ai/guides/vlm/glm-5.3-flash)
- [百炼 Anthropic 参数](https://www.alibabacloud.com/help/en/model-studio/anthropic-api-messages)、[Qwen 官方权重配置说明](https://huggingface.co/Qwen/Qwen2.5-7B-Instruct-AWQ)
- [腾讯模型表](https://www.tencentcloud.com/document/product/1300/78934)
- [Grok 4.7](https://docs.x.ai/developers/models/grok-4.7)、[Grok 4.3](https://docs.x.ai/developers/models/grok-4.3)
- [Step 型号目录](https://platform.stepfun.com/docs/zh/guides/models/list)、[推理强度](https://platform.stepfun.com/docs/zh/guides/developer/reasoning)、[Chat 参数](https://platform.stepfun.com/docs/zh/api-reference/chat/chat-completion-create)
- [火山模型广场](https://ai.volcengine.com/model)

[机器可读型号矩阵](model-coverage-matrix-20261205.json)列出 42 个回归样本。最终 `ai` 模块 **604 项**、`app` 模块 **1,521 项** JVM 测试全部通过；应用主代码、参数页面和测试代码编译通过。另有构建预算 Python 回归 **9 项**通过。既有厂商请求与助手参数序列化回归同时保留，未运行完整 Android Lint、付费在线模型调用或本轮新增参数的真机交互测试。

全量检查还补齐了新增 `inline_font` 的交互夹具，并移除 Tracery 测试对旧目录版本及固定总条目数的依赖。最终日志位于本地忽略目录 `build/reports/qa-build/20261205-175815/attempt-1.log`。构建采用离线缓存、单工作进程、2,048 MiB Gradle 堆与 384 MiB 测试堆；1.5 GiB 曾不足以完成应用重编译，已按实际主机余量调整并通过预算检查。
