# 会话历史、提示词注入与附件发送审查

审查日期：2026-11-29。代码基线：`74426dd7edead2b6f0fdb7931c38227e7aecdfac`。

本轮沿 Android 聊天的历史选择、摘要、输入转换、工具循环和协议序列化检查，覆盖 OpenAI Chat Completions、Responses、Google GenerateContent、Interactions，以及 Claude Messages。未修改应用行为，未读取手机上的私人对话，未向供应商发送附件，未执行新的 JVM、构建或真机测试。以下“代码确认”表示执行条件可由当前源码确定；实际传输量、计费、命中率和设备耗时仍需受控测量。

## 核心结论

**新消息确实可能带上历史图片，且普通小图是现有策略明确保留的对象。** 当前规则只省略较早轮次的音视频和原始大小至少 8 MiB 的图片；旧小图、未知大小图片和部分工具结果图片仍可进入请求。它与“图片在本地已缓存”并不矛盾：本地编码缓存减少解码工作，不会自动省略请求体里的图片。

同时存在应优先处理的正确性问题：合成的 user 注入可能改变当前轮判定，多条 system 注入在部分协议中丢失，文档和 OCR 内容可能成为超长检索查询，摘要不能完整保留工具与媒体信息。建议先建立带来源的统一请求计划，再改媒体保留策略。

## 1. 当前发送链路

```mermaid
flowchart TD
    A[当前会话每个节点所选消息] --> B[可选消息范围]
    B --> C[文档展开与摘要规划]
    C --> D[按有效摘要或回退窗口截取历史]
    D --> E[构造系统提示和工具说明]
    E --> F[时间提醒 → 世界书 → 占位符 → 文档 → OCR]
    F --> G[模板 → 工作区 → 知识库 → 记忆检索]
    G --> H[历史媒体整理与当前能力快照]
    H --> I[请求分类统计]
    I --> J[协议序列化及媒体编码或上传]
    J --> K[供应商请求]
    K --> L{模型调用工具?}
    L -->|执行后继续| D
    L -->|完成| M[保存模型输出]
```

- 只取当前节点选中的消息版本；不会把所有重生成版本或其它独立会话全部发送。[Conversation.kt](../app/src/main/java/me/rerere/rikkahub/data/model/Conversation.kt#L69)
- 有效滚动摘要会替换已覆盖前缀；手动消息范围也会影响实际历史。`requestMessages()` 在每个工具步骤使用相同起点截取不断增长的原始消息列表。[ChatService.kt](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L1529)、[GenerationHandler.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationHandler.kt#L163)
- 系统提示与输入转换在请求副本上重新生成，不会每轮把整段注入永久追加到数据库。**重复出现在不同请求中，不等于在同一个请求内无限叠加。**
- 工具循环会再次运行输入转换；普通网络重试通常复用已转换消息，但协议层仍会重新构造请求，部分媒体处理也会重做。

## 2. 附件现在如何发送

### 历史保留规则

| 内容 | 当前实际规则 | 影响 |
| --- | --- | --- |
| 当前用户轮的图片、音视频 | 原则上保留；仍受协议和模型能力限制 | 工具连续调用时，也可能重复带当前轮媒体 |
| 较早用户轮及助手输出中的图片，小于 8 MiB | 保留 | 后续每轮仍可能携带图片 |
| 较早轮次图片，至少 8 MiB | 替换为泛化占位说明 | 无稳定附件编号、视觉摘要或统一重新读取入口 |
| 远程图片、查不到长度的 URI、缺失文件 | 大小估算最终可能成为 0，按小图保留 | “未知”没有独立状态；后续才下载、编码或失败 |
| 较早轮次音视频 | 替换为占位说明 | 原文件仍保存在会话，模型可能无法继续核对细节 |
| `Tool.output` 内的媒体 | 通用历史整理不递归检查 | 可以绕过音视频和大图省略规则 |
| 文档 | 遍历历史附件，把解析全文拼为 `<UploadFile>` 文本 | 命中本地解析缓存也仍然发送全文 |
| `chat_image` 生图工具结果 | 已有专门逻辑，把图片转成文本说明；显式检查工具另行提供图像 | 不能据此认为所有其它工具图片也已受控 |

依据：[RequestMediaPolicy.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestMediaPolicy.kt#L15)、[大小查询](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationHandler.kt#L1042)、[ImageToolContext.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/ImageToolContext.kt#L11)。现有 [RequestMediaPolicyTest](../app/src/test/java/me/rerere/rikkahub/data/ai/RequestMediaPolicyTest.kt#L14) 的断言也明确保留旧小图；本轮仅阅读该测试，未重新执行。

### 最终协议和缓存

| 路径 | 保留的历史本地图片 | 远程图片 | 现有复用边界 |
| --- | --- | --- | --- |
| OpenAI Chat Completions | 编码为 data URL 放进 `image_url` | 发送 URL，由端点处理 | 本地图片编码有缓存；普通路径未改用持久文件 ID |
| OpenAI Responses | 编码为 data URL 放进 `input_image` | 发送 URL | `store=false`，代码主动重建历史 input；音视频扩展按请求内联编码 |
| Google GenerateContent | 小图 `inlineData`；官方 Files API 对符合条件的大本地媒体使用 `fileData` | 应用下载后改成 data URL，再编码 | 上传文件有进程内缓存；远程图片只在一次调用内按 URL 去重 |
| Claude Messages | `source.type=base64` | `source.type=url` | 普通路径每次重建媒体 content block；prompt caching 是另一层机制 |
| Google Interactions | 通过媒体适配器生成内容或 URI | 发送媒体 URI | 当前也是 `store=false` 的历史回放；不能假定服务端保存了整个对话 |

依据：[ChatCompletionsAPI.kt](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ChatCompletionsAPI.kt#L960)、[ResponseAPI.kt](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt#L680)、[GoogleProvider.kt](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1556)、[GoogleRemoteMedia.kt](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleRemoteMedia.kt#L16)、[ClaudeProvider.kt](../ai/src/main/java/me/rerere/ai/provider/providers/claude/ClaudeProvider.kt#L886)、[GoogleInteractionsCodec.kt](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleInteractionsCodec.kt#L50)。

需要分别观察三个缓存：**本地编码缓存**减少 CPU 工作，**上传文件引用**减少二进制重传，**供应商上下文缓存**可能减少输入处理和计费。任何一个命中都不自动证明其它两个也命中。

表中讨论的是消息的原生 Image/Audio/Video/Document part。正文中的 Markdown 图片地址仍是文本；渲染器加载图片、应用准备原生图片、供应商读取图片 URL 是不同的请求来源，应在诊断中分别标记。

## 3. 每次发送可能注入什么

| 来源 | 条件与位置 | 已有预算或稳定性 |
| --- | --- | --- |
| 助手 / 会话 system prompt | 允许会话覆盖且非空时采用会话值，否则用助手值 | 每次使用当前配置；历史消息没有保存完整的当次注入快照 |
| 渲染、搜索与能力说明 | 音乐、语言学渲染说明固定拼入；搜索和无工具能力按当前状态构造 | 渲染说明可进一步按能力压缩，避免每次长篇列举 |
| 滚动摘要 | 摘要启用或被手动请求，且覆盖当前有效历史前缀 | 有消息 ID 前缀校验 |
| 普通记忆 | 启用记忆且未启用记忆 RAG | 总计约 6,000 字符，单项最多 1,200 字符 |
| 工具说明和 JSON Schema | 当前启用的本地、搜索、记忆、工作区、渲染、技能和 MCP 等工具 | 说明与 schema 是两个开销来源；目前没有共享最终总预算 |
| 模式注入、世界书、outlet | 依据绑定、匹配、时序和预算，在 system 前后或聊天深度插入 | 有总/分书预算；可插入 user、assistant、system 三种角色 |
| 时间提醒 | 开启后，在首条 user 和较大时间间隔前插入合成 user 消息 | 用消息时间构造，不是每次用当前时刻改写所有提醒 |
| 占位符与消息模板 | 占位符遍历原有正文及已生成的注入文本；模板随后包装所有 Text | 模板的消息 date/time 使用消息创建时间；占位符的动态值来自当前环境 |
| 文档全文、图片 OCR | 文档展开；非视觉模型对本地图片进行 OCR | 文档缓存只有 16 项数量限制；OCR 有缓存和三天过期 |
| 工作区环境 | 绑定可用 workspace 或授权目录时，追加到首条 system | 状态、目录和工具说明会随环境变化 |
| 知识库 RAG | 绑定启用 RAG 的知识库；取转换后的最后一条 user 文本查询 | 最多 6 个片段，每段正文最多 2,400 字符，另有引用包装 |
| 记忆 RAG / 会话记忆 | 开启记忆 RAG；按当前会话和记忆作用域检索 | 记忆正文约 3,600 字符，会话片段约 3,200 字符；记忆查询向量共享 1,200 ms 预算 |
| 历史能力查询结果 | 历史中有已执行的能力查询时，刷新请求副本里的结果 | 防止旧开关误导模型，但也会修改历史请求前缀 |

主要入口：[GenerationHandler.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationHandler.kt#L680)、[转换顺序](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L509)、[附加转换器](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L1609)、[SessionCapabilitiesContext.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/SessionCapabilitiesContext.kt#L15)。

## 4. 问题与优化清单

### CTX-01 / P1：媒体历史策略过于粗糙，普通图片可无限期跟随历史

代码确认。只按单图原文件 8 MiB 分界，没有“最近 N 个真实用户轮”、累计图片数、编码后字节量或显式固定附件的策略。大量小图也可能形成很大的请求；原文件大小不能代表视觉 token 成本。

建议提供“保持完整 / 最近 N 轮 / 仅当前轮 / 摘要并按需读取”，并支持单附件固定保留。先展示发送清单和预计大小；策略只改变请求，不删除聊天附件。完整历史是多轮视觉理解的有效方案，不能把所有旧图直接删除作为通用修复。

### CTX-02 / P1：工具结果媒体绕过统一策略

代码确认。[历史策略](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestMediaPolicy.kt#L27) 仅处理 `message.parts`。普通工具和 `inspect_generated_image` 返回的图片不属于 `chat_image` 特例；[Google 远程图片准备](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleRemoteMedia.kt#L43) 和各协议工具结果编码却能继续递归处理图片。

应统一递归遍历可传输内容，并携带原消息、工具调用和附件 ID。裁剪时保留 tool call/result 配对、错误状态、签名与供应商所需结构，不能只删除整个工具结果。

### CTX-03 / P1：合成 user 注入可能误判当前轮，并污染检索查询

代码确认。[当前轮](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestMediaPolicy.kt#L19) 在所有输入转换后，按“最后一条 USER”决定；[深度注入](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PromptInjectionTransformer.kt#L778) 允许在末尾插入 user。条件示例：真实用户附带音频 → `AT_DEPTH=0` 的 user 注入；真实音频随即被视为旧轮媒体。工具续跑时也可能遇到类似情况。

知识库和记忆查询同样取转换后最后一条 USER，可能查询了世界书提示而不是用户问题。应在转换前固定真实用户消息 ID、轮 ID 和原始查询，并将合成消息标记为 injection，而非靠角色猜来源。

此外，手动消息范围若完全没有 USER，当前索引为 -1，普通消息会全部走“当前轮保留”分支；该边界也应纳入明确规则。

### CTX-04 / P1：多条 system 注入在部分协议中被静默丢弃

代码确认。聊天顶部、底部和指定深度能生成额外 system 消息，但：

- Google GenerateContent 只读取 [第一条 system](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L933)，随后 [过滤所有 system](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1471)。
- Claude 只读取 [第一条 system](../ai/src/main/java/me/rerere/ai/provider/providers/claude/ClaudeProvider.kt#L546)，普通消息数组也排除 system。
- Responses 常规路径只取 [第一条作为 instructions](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt#L339)，再 [过滤 system](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt#L446)。官方 GPT 6.2 的 developer-prefix 特例已保留全部 system；不能把问题推广到该特例。
- Interactions 已合并全部 system；Chat Completions 会按原消息序列发送。

应定义各协议的角色降级规则：顶层指令完整合并，历史深度注入的位置若协议不支持则明确转换或提示。不能无声遗漏，也不能不加区分地把所有深度消息提升成最高优先级指令。需要覆盖多 system 和工具配对的请求体契约测试。

### CTX-05 / P1：历史文档全文反复注入，解析与内存没有统一权重预算

代码确认。[文档转换](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/DocumentAsPromptTransformer.kt#L36) 为请求历史中的每个 Document 插入全文；缓存按路径、长度、修改时间命中，只有 16 项限制，没有总文本字节量或全文输入预算。

在常规发送前还会为 [上下文统计展开文档](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L1548)；开启摘要规划时有额外展开。缓存可避免重复解析，却仍会遍历、包装和分配全文字符串。工具后续步骤再次执行转换。

前置展开还发生在最终历史截取之前，已被摘要覆盖的旧文档也可能参与这轮读取和包装，虽然最终并不一定发送其全文。

建议导入时建立内容指纹、解析版本、页码/段落索引和按字节计权缓存；当次请求复用一次 PreparedContext。短文全文、长文片段检索或按页读取，并保留明确的全文发送选项。原始 Document part 在 GenerateContent、Chat Completions、Responses 和 Claude 普通路径会被忽略，因此这里主要是**跨请求重复发送提取文本**，不能误报为这些协议同时发送了原文件二进制和全文两份。

### CTX-06 / P1：OCR 早于历史媒体整理，旧大图也可能触发额外模型调用

代码确认。[OCR](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/OcrTransformer.kt#L47) 遍历所有保留的顶层本地图；转换到非视觉模型后，旧大图会先成为 OCR 文本，后面的图片大小策略已无法省略它。过期或未命中缓存时会产生独立 OCR 请求。

应先决定附件参与范围，再对选中的附件派生 OCR。缓存键应包含文件指纹、识别供应商/模型和提示词版本；当前只按 URL，可能返回旧识别结果。`runCatching` 的失败处理还应让协程取消正常传播；[完整 OCR 原文日志](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/OcrTransformer.kt#L109) 应改为元数据诊断。

### CTX-07 / P1：文档全文和 OCR 内容会被当作检索 query

代码确认。知识库和记忆 RAG 在文档、OCR、模板之后运行。[知识库 query](../app/src/main/java/me/rerere/rikkahub/data/ai/transforms/KnowledgeRetrievalTransformer.kt#L42)、[记忆 query](../app/src/main/java/me/rerere/rikkahub/data/ai/transforms/MemoryRetrievalTransformer.kt#L52) 取整条 user 的 `toText()`，再直接提交给配置的 embedding 模型。长文可能超出向量输入上限、增加延迟，甚至把文件全文传到与聊天不同的向量供应商。

应以真实用户问题为主生成有限 query；附件使用受控摘要、关键词或独立文档索引，并明确向量供应商的数据边界。知识库和记忆可共享同模型、同参数、同 query 的当次向量结果。

### CTX-08 / P2：工具循环重复做文档、RAG 和注入准备

代码确认。[每个步骤调用 generateInternal](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationHandler.kt#L262)，后者重新执行输入转换。知识库、记忆的 query 向量没有统一的当次生成缓存；世界书向量匹配已有自己的磁盘缓存，不能笼统认为所有向量都会重算。

建议按“用户发送的一次 generation”保存稳定历史、解析文本、变量、检索 query 和固定注入。工具步骤只增量追加 call/result；能力开关、审批恢复、工具结果触发的检索应有明确失效条件，不能为缓存而冻结必要的新状态。

### CTX-09 / P2：当前配置会重新解释历史文本，并改变缓存前缀

代码确认。[占位符](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/PlaceholderTransformer.kt#L123) 对历史 Text 也按当前环境替换；[模板](../app/src/main/java/me/rerere/rikkahub/data/ai/transformers/TemplateTransformer.kt#L86) 包装所有 Text，包括 system 和新提取的文档文本。历史中用于示例的变量也可能被替换。模板本身不会把 `message` 变量内容再次当作 Pebble 源码解析。

动态记忆、RAG、工作区状态写进前部 system；历史能力结果还会被刷新。它们可使后续历史前缀变化，降低隐式缓存复用，但不能据此断言当前实测命中率。

建议区分模板作用域和“发送时固定 / 每轮动态”变量；固定系统规则保持稳定，动态上下文使用协议允许的独立段并靠近当前轮。当前能力权威性仍须保留。时间提醒和模板的消息时间已经使用创建时间，不应再当成未修复问题。

### CTX-10 / P1：摘要主要保留顶层文本，工具与媒体信息可能消失

代码确认。[摘要输入](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L2670) 调 `summaryAsText()`，而 [该函数](../ai/src/main/java/me/rerere/ai/ui/Message.kt#L29) 只读取顶层 Text。文档预展开能带入提取文本，但媒体、工具输入输出、引用来源和签名本身都不会进入摘要。

如果助手正文未充分复述媒体细节或工具结论，压缩后再追问会缺少信息。泛化占位还声称附件已处理，但策略没有验证上一轮是否成功完成。应保存有出处的媒体摘要、转写、工具结论和附件索引；状态区分已分析、未分析、分析失败、原件不可用。对视觉细节不能把 OCR 等同于完整图像理解。

### CTX-11 / P1：压缩与最终请求使用不同预算口径，回退窗口有丢上下文风险

代码确认。压缩先统计原始历史与展开文档，之后才决定媒体省略、OCR、RAG 和工具 schema；媒体估算是固定值，还使用历史 completion usage 作估算下限。前者可能高估已省略媒体或不回放的隐藏推理，后者可能漏估新增注入。

[阈值](../app/src/main/java/me/rerere/rikkahub/data/ai/context/RollingContext.kt#L51) 的“至少半个窗口”也可能覆盖真实输入余量；[工具输出截断](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationHandler.kt#L1175) 仅在有 shell 且文本超限时生效，并保留非文本输出。摘要失败后 [fallbackWindowStartIndex](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L1562) 可以继续缩短原始历史，新省略部分不一定已有摘要。

应对统一请求计划计算系统、工具、检索、正文、媒体和输出预留的总预算；压缩失败时明确显示被省略范围，提供重试/取消/继续策略。裁剪必须遵守完整用户轮和工具调用闭合，不能只按消息数或字符串长度裁掉必要结构。

### CTX-12 / P2：传输缓存的作用域和生命周期仍可加强

代码确认。[本地图片编码缓存](../ai/src/main/java/me/rerere/ai/util/FileEncoder.kt#L22) 已有总量和单项限制，应保留；它不替代网络复用。[Google 上传缓存](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1186) 的键只有 base URL、路径、长度、修改时间，缺少项目/凭据身份，切换同一主机上的不同项目时可能复用不可访问的文件 URI。缓存采用 24 小时本地 TTL，进程重启后不保留。

远程图片只在单次调用里去重，跨轮、工具步骤或外层重试仍可能再次下载。建议上传引用按供应商及不含明文密钥的账户标识隔离，按服务端过期状态失效，缺失后有限重传；远程资源使用有容量、有效期和 ETag/Last-Modified 校验的缓存。不能仅按 URL 永久缓存，也不能跨供应商复用私有上传 ID。

### CTX-13 / P2：难以回答“这一轮究竟发了哪些历史和注入”

代码确认。[RequestContextSnapshot](../ai/src/main/java/me/rerere/ai/ui/RequestContextSnapshot.kt#L7) 保存分类估算和指纹，但没有逐消息发送/省略原因、注入来源版本、附件动作和最终协议内容差异。[scope key](../app/src/main/java/me/rerere/rikkahub/data/ai/context/RequestContextAccounting.kt#L16) 也没有覆盖所有媒体、OCR、协议选项及注入内容版本。快照位于协议序列化之前，故不能证明某个 system 最后真的被供应商收到。

建议增加默认仅存元数据的“发送内容明细”：源消息 ID、分支、注入来源/版本/哈希、保留/摘要/省略原因、附件 ID、编码/上传引用/缓存状态、估算和实测 token。完整正文诊断应显式开启、脱敏并限期保存，不把 API key、base64 或附件全文写入普通系统日志。历史精确 payload 若从未记录，不能用当前设置事后伪造还原。

### CTX-14 / P1：附件失败行为和 Interactions 文档适配存在协议差异

代码确认。图片读失败时，Chat Completions 会退成空文本，Responses 会发送错误文字，GenerateContent 会跳过失败图片，Claude 会抛错；用户可能只看到回答偏题而不知道图片未送达。

另一个确定的组合问题是：Document 转换保留原 part，[Interactions](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleInteractionsCodec.kt#L101) 会尝试序列化它，但传入的 [媒体回调](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L587) 使用 `toGooglePart()`，后者 [没有 Document 分支](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1619)。普通本地文档即使已成功提取文本，也会触发“附件无法读入”错误；远程 Document 则另有 URI 分支。

建议统一预检查并显示每个附件的真实处理状态；本地文档先使用已成功提取的文本路径，只有模型、端点和格式明确支持时才发送原始文档。失败的当前附件应能重选或明确跳过，不能静默降级为模型已看过附件。

## 5. 后续实施顺序

1. **来源与协议正确性**：固定真实用户轮 ID；给注入、附件和工具结果补来源；修复多 system 丢失和本地文档协议冲突；统一附件预检查。
2. **可见的媒体策略**：按助手配置历史范围，保留单附件固定开关；递归处理工具媒体；在发送前显示将携带的图片/音视频数量、历史范围及省略原因。迁移时保留旧设置的兼容行为，新的节流策略先提供明确选项。
3. **统一请求计划**：一次生成准备一次文档、OCR 和检索输入；把最终内容预算用于压缩判断、请求明细和协议序列化。真正新增的工具结果或状态变化触发局部更新。
4. **有出处的附件记忆**：媒体摘要、转写与文档索引按内容版本复用；提供能返回原生媒体的专用读取路径。普通读文本文件工具不能代替视觉模型读取图像；无工具模型提供重新附加入口。
5. **稳定前缀及缓存治理**：固定规则与动态上下文分离，上传缓存按账户隔离，远程资源有界复用；同时保留必要的供应商签名、推理回放和 call/result 结构。

## 6. 建议验证矩阵（尚未执行）

| 场景 | 核对项 |
| --- | --- |
| 旧 100 KiB 图片、新纯文本，连续三轮 | 对每种策略检查最终 wire body 的媒体数量、总字节量；存储附件不变 |
| 多个小图、单张 8 MiB 临界图、未知长度 URI | 单项/总预算及未知状态，不能把 0 当“确定很小” |
| 图片只位于普通工具输出或显式生图检查结果 | 递归策略生效、call/result 仍完整 |
| 当前音频后添加末尾 user 注入 | 当前真实音频不被误当成历史；RAG query 仍来自真实问题 |
| 多条 system 位于顶部、底部和指定深度 | 各协议明确保留或降级；官方 GPT 6.2 特例与 Interactions 单独核对 |
| 大文档 + 两个同模型 RAG + 三步工具调用 | 文档只准备一次，同 query 的向量复用；输入和时间预算有效 |
| 视觉模型切换到非视觉模型 | 被排除旧图不触发 OCR；OCR 缓存配置变更和取消正确 |
| 含图片、工具结果的长会话压缩及分支 | 摘要保留有出处的结论；需要细节时能重取，不借用其它分支附件 |
| 摘要失败、当前附件损坏或过期 | 显示可理解的省略/失败信息，停止与重试可用 |
| 同主机切换 Google 项目、进程重启、远程图变更 | 不串用上传引用；缓存过期和重新下载有明确行为 |
| 请求统计与真正序列化结果比较 | 不把被丢弃 system 或未发送 reasoning 算成已发送；估算与实测分开 |

验证优先使用随机文本、临时生成媒体和本地 HTTP 拦截器，记录请求体结构及大小。供应商联调再测真实 token、缓存读取、媒体理解和费用；本机测试不能替代这些结果。

## 7. 官方文档对照

本轮通过 AnySearch 读取 Google 官方文档索引及相应 GenerateContent 页面：

- [多轮对话](https://aistudio.google.com/docs/text-generation.md?generate-content=true)：SDK 底层仍调用 GenerateContent，每次追问会发送对话历史；REST 由客户端维护历史。历史重发本身属于正常无状态协议行为。
- [Files API](https://aistudio.google.com/docs/files.md?generate-content=true)：文件可复用，按项目管理，48 小时后自动删除。文件存储期限与应用当前 24 小时缓存 TTL 是不同概念。
- [Context caching](https://aistudio.google.com/docs/caching.md?generate-content=true)：隐式缓存依赖相似稳定前缀；显式缓存需创建缓存资源并引用。Gemini 4 还说明小幅增量的尾部重处理规则，因此“有少量未缓存输入”不能直接判定客户端缓存失效。

当前项目未发现统一的显式缓存创建/续期管理器；Google 的 `cachedContent` 可通过自定义参数进入部分路径，不能把手填参数等同于已实现自动缓存生命周期。第三方兼容端点的文件与缓存能力仍需按各端点文档及实测单独确认。
