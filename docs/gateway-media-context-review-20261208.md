# 聚合网关待适配项与多图上下文复核

审查日期：2026-12-08。范围为 Sub2API、New API、旧 One API，另以 Bifrost 官方资料作为后续能力设计参考。本轮执行代码审查、公开资料交叉检索及现有专项测试，新增本文；没有修改发送策略，没有向真实供应商提交图片或调用付费模型。

## 结论

下一步应优先统一「发送前媒体计划 + 网关能力约束」，而非继续按模型名称开放更多附件类型。

当前存在两个相互独立的缺口：应用没有覆盖全部图片来源的请求总量预算；网关识别结果也没有进入完整的媒体能力判定。它们叠加时，可能表现为请求过大、附件被网关静默丢弃、模型声称没有看见图片，或历史视觉上下文和缓存前缀发生变化。

不应把本地 Base64 编码缓存、上传文件引用、模型前缀缓存、网关保存的 Responses 历史、整条回答缓存当成同一种缓存。

## 资料版本与已完成部分

公开源码采用以下提交快照；站点部署和分叉不保证与此一致：

| 框架 | 本轮核对快照 | 说明 |
| --- | --- | --- |
| Sub2API | `aa5d53fe81509314f371d53e3b3aa6495ac88b00` | 通过公开 GitHub ref 核对 main；复核媒体转换、路由、Responses 状态和异步生图说明 |
| New API | `6e40d9a639ff048ac4e0ac6634b724a8c16215cb` | main 提交时间为 2026-12-05；复核 Chat / Responses 转换、路由和默认亲和规则 |
| One API | `8df4a2670b98266bd287c698243fff327d9748cf` | main 提交时间为 2025-02-21；旧适配器的限制不能推广至所有同名分叉或原生透传路径 |
| Bifrost | 本轮读取官方在线文档 | 用于文件路由、响应缓存和诊断设计，不代表应用已实现专用适配 |

已落地的能力包括网关自动识别与手动选择、固定余额/额度查询、独立查询凭据、稳定会话标识、工具顺序稳定化、跨供应商来源状态隔离、Google 工具调用配对修复与回退。余额模板扩展及官方钱包按 Base URL 自动匹配也已存在于当前工作区，不能再列为未实施任务。

现有实现及历史验证分别见 [Sub2API](sub2api-gateway.md)、[NewAPI / OneAPI](newapi-oneapi-gateway.md)、[余额查询](balance-query-cc-switch.md)、[网关上下文验证](gateway-context-verification-20261208.md)。

## 1. 不同网关不能共用一套媒体假设

| 路径 | 本轮确认的实际行为 | 需要适配的部分 |
| --- | --- | --- |
| Sub2API：Chat → Responses → Gemini 兼容链 | Chat 接收 `image_url`，下一层仅将 `data:...;base64,...` 转为图片；普通 HTTP 图片 URL 在此转换函数中返回空并被跳过 | 针对此链路下载并内联远程图片，或明确拒绝不支持的来源；不能只检查应用是否成功写出 `image_url` |
| Sub2API：Responses → Gemini 兼容链 | 用户内容只显式转换文字、`input_image`、`input_file`；`input_audio` / `input_video` 没有对应分支。`input_file` 仅含 `file_id` 时不能转换 | 音视频兼容扩展须按网关方言约束；评估已支持 MIME 的 `input_file.file_data` 路径，不能直接把已选文件静默改成其他类型 |
| Sub2API：Google 原生 | 有模型调用与 `cachedContents` 路由；本轮读取的公共路由未确认完整 Google Files 上传、查询和删除代理 | 支持生成不等于支持 Files；保持内联或经确认的文件路径，不盲目把 Google 官方文件 URI 发给其他账号池 |
| New API：Chat / Responses → Gemini | 多媒体解析为 Base64 / MIME 后转为 `inlineData`；Responses 转换显式包含图片、文件、音频、视频 | 框架存在转换分支不代表站点所有渠道可用，仍需验证 MIME、内置工具、请求上限及当前实际路由 |
| New API：文件与计数 | 所审阅路由中的 `/v1/files` 为未实现；原生 `:countTokens` 返回 404；Responses 媒体解析没有孤立 `file_id` 的读取路径 | 不用失败的 Files / countTokens 请求反复探测；能力未知与明确不支持分开，回退到本地估算或可用媒体格式 |
| 旧 One API：Chat → Gemini | `VisionMaxImageNum = 16`；计数在每条消息内重置，超过后 `continue`，不向客户端报错；图片读取错误也未在此处返回 | 已确认使用该适配器时，在客户端拦截单条消息超过 16 张；更推荐明确提示换路径，避免模型只看见前 16 张 |
| Bifrost | 官方提供跨供应商 Files 路由；文件操作需明确 `provider`。响应缓存可以直接回放已有回答，与模型前缀缓存独立 | 后续以独立网关能力接入；文件有供应商和凭据归属，不能把所有网关的 `/files` 当作同一个公共文件池 |

证据：[Sub2API Chat 转换](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/pkg/apicompat/chatcompletions_to_responses.go#L449)、[用户媒体转换及 data URL 条件](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/pkg/apicompat/responses_to_anthropic_request.go#L570)、[New API Chat](https://github.com/QuantumNous/new-api/blob/6e40d9a639ff048ac4e0ac6634b724a8c16215cb/relaykit/relayconvert/internal/oai_chat/to_gemini_chat_req.go#L328)、[Responses](https://github.com/QuantumNous/new-api/blob/6e40d9a639ff048ac4e0ac6634b724a8c16215cb/relaykit/relayconvert/internal/oai_responses/to_gemini_chat_req.go#L222)、[文件来源解析](https://github.com/QuantumNous/new-api/blob/6e40d9a639ff048ac4e0ac6634b724a8c16215cb/relaykit/relayconvert/internal/oai_responses/req_helpers.go#L241)、[路由未实现项](https://github.com/QuantumNous/new-api/blob/6e40d9a639ff048ac4e0ac6634b724a8c16215cb/router/relay-router.go#L168)、[One API 上限与循环](https://github.com/songquanpeng/one-api/blob/8df4a2670b98266bd287c698243fff327d9748cf/relay/adaptor/gemini/main.go#L105)、[New API 媒体文档](https://docs.newapi.pro/zh/docs/api/ai-model/chat/gemini/geminirelayv1beta-391536411)、[Bifrost Files](https://docs.getbifrost.ai/integrations/openai-sdk/files-and-batch)。

New API 的原生媒体文档也明确指出：Google Files URI 能否访问取决于上游渠道密钥权限。客户端手中只有一个站点 Key，不代表服务端也只使用一个 Google 项目。

应用 [MediaInputSupport.kt](../ai/src/main/java/me/rerere/ai/provider/MediaInputSupport.kt#L24) 当前对 Gemini Responses 的自动音视频支持仅确认 OpenRouter；其他地址可由用户开启扩展，但判断未结合 `GatewayType`。Google 配置也没有据实际第三方路由缩小音视频范围。这是后续能力层需要填补的具体入口。

## 2. 当前会话及多图发送链路

实际顺序为：当前选中消息/手动消息范围 → 滚动摘要及上下文窗口 → 系统提示与输入转换器（含 OCR）→ 历史媒体裁剪 → 协议编码/可用时上传 → 请求发送。

[Conversation.currentMessages](../app/src/main/java/me/rerere/rikkahub/data/model/Conversation.kt#L69) 仅选择每个节点当前版本；[ChatService](../app/src/main/java/me/rerere/rikkahub/service/ChatService.kt#L1522) 处理手动范围、摘要前缀和生成窗口。不是每次都发送数据库里全部分支。摘要替换历史内容后，不会自动为模型保留原图视觉信息；滚动摘要、上下文 Token 阈值也不是网络字节预算。

### 已复现的媒体选择行为

下表描述裁剪层，图片大小均指应用内保存后的附件大小：

| 场景 | 当前结果 | 影响 |
| --- | --- | --- |
| 历史 12 张，每张 7 MiB | 全部保留，合计 84 MiB 文件 | 单图均低于阈值，没有总量或图片数限制 |
| 当前消息含 2 张各 10 MiB 图片 | 两张保留，同轮工具续跑也保留 | 当前轮没有统一的图片总量预检 |
| 历史 10 张，每张 10 MiB | 顶层图片均变成占位文字 | 无法直接再比较原图；当前没有通用附件按需重读目录 |
| 原图 10 MiB，导入后保存为 2 MiB | 按 2 MiB 保留 | 导入压缩不等于历史发送策略；更大的原图压缩后反而可能持续重传 |
| 同图在当前消息中出现两次 | 保留两个图片部件 | 编码缓存没有请求去重语义 |
| 普通工具或显式看图工具结果含大图 | 通用裁剪不递归处理 | 嵌套图片可能持续进入请求；自动生图/状态工具已有专用文字化处理，不能混同 |
| 大小未知的 URL / content URI | 未解析大小时按 0 保留 | 未知大小没有单独预算状态 |
| 输入转换追加合成 USER 消息 | 真正当前用户的大图可能被当作历史图片 | 能力查询已保存真实用户 ID，但媒体裁剪仍重新寻找最后 USER |
| 手动范围完全没有 USER | 普通图片按保留分支处理 | 不能依赖最后 USER 索引作为唯一当前轮依据 |
| 之前的大图请求实际失败/取消，随后发送新消息 | 仍按是否历史及大小裁剪 | 占位文案声称“已处理”，但策略没有成功读取回执 |

前九项已由现有测试覆盖；最后一项是代码路径审查结论，未执行真实失败服务端调用。

证据：[RequestMediaPolicy](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestMediaPolicy.kt#L15)、[输入转换与裁剪位置](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationHandler.kt#L734)、[生图工具结果策略](../app/src/main/java/me/rerere/rikkahub/data/ai/ImageToolContext.kt)、[导入优化](../app/src/main/java/me/rerere/rikkahub/data/files/FilesManager.kt#L166)。

### 请求大小、格式和内存

- [普通本地静态图编码](../ai/src/main/java/me/rerere/ai/util/FileEncoder.kt#L236) 仍会解码、采样并重新编码为 JPEG；GIF 与现有 data URL 不走相同转换。不能根据原图大小直接推算最终请求，也不能称现有路径为所有格式原样上传。
- Google 官方 Files 自动上传仅处理单个本地文件达到 8 MiB 的情况，且仅限官方非 Vertex 端点。**多张各 6–7 MiB 的图片全部达不到上传门槛，仍可能合计超出内联预算。** 第三方 Google 端点目前不启用此 Files 路径。见 [上传候选](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1207)、[资格](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1356)。
- [Google 远程图片准备](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleRemoteMedia.kt#L13) 限制的是下载的原始二进制总量 20 MiB，不包含本地图片、Base64 膨胀和文字。它不等于 [Google 内联总请求建议小于 20 MB](https://ai.google.dev/gemini-api/docs/image-understanding?generate-content=true)。
- [Responses 的 20 MiB 完整请求预检](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt#L250) 只有顶层音视频存在时才执行；纯图片请求没有获得同样保护，而且检查发生在完整编码为 UTF-8 字节之后。
- 内联二进制保持给定大小时，3 × 7 MiB 的 Base64 约为 28 MiB，12 × 7 MiB 约为 112 MiB，尚未计入正文、工具和 JSON。这里是传输数学量，不是照片实测压缩率或 Android PSS；本地 JPEG 重编码会改变实际大小。
- Base64 LRU 预算是 24 Mi 个字符、单项 8 Mi 个字符，不是请求总量或完整堆预算。位图、方向校正、JSON 对象、字符串和 UTF-8 网络字节仍有额外开销。[编码缓存](../ai/src/main/java/me/rerere/ai/util/FileEncoder.kt#L21) 命中不代表图片不再发送。
- [图片 Token 估算](../app/src/main/java/me/rerere/rikkahub/data/ai/context/RollingContext.kt#L245) 固定每张 1,024；与字节、尺寸和媒体分辨率无关。已有真实 prompt 用量校准可保留，但不能承担发送前大小检查。

### 另外两处媒体完整性风险

1. **编码失败后的行为不一致。** Chat 图片编码失败后写入空文本；Google 失败后返回空并由内容构造过程省略；Responses 替换为错误文字；Claude 则抛错。用户看到的附件和服务端真正收到的附件可能不一致。应统一为发送前指出具体失败附件，或在用户明确允许时采用可见的降级，不能无声继续。见 [Chat](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ChatCompletionsAPI.kt#L978)、[Google](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1601)、[Responses](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt#L686)、[Claude](../ai/src/main/java/me/rerere/ai/provider/providers/claude/ClaudeProvider.kt#L903)。
2. **Google 图片改用上传引用时的元数据。** 当前 `fileData` 分支没有像 `inlineData` 分支一样附加图片 `thoughtSignature`；解析出的带签名图片若转为可上传的大本地文件，存在多轮编辑状态遗漏风险。这是分支差异的代码证据，尚未用真实上游复现错误。与此同时，聊天输出解析主要识别 `inlineData`，应补测网关返回 `fileData`、蛇形命名和图文混合内容。[图片输入](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1601)、[聊天输出解析](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1479)。

## 3. 仍需适配的其他事项

| 优先级 | 事项 | 具体范围与完成条件 |
| --- | --- | --- |
| P0 | 网关能力配置 | 模型 × 协议 × 框架/版本 × 站点配置；声明图片来源、音视频方言、Files、原生工具、计数及上限。支持/不支持/未验证三态，用户覆盖优先；不通过付费推理探测功能 |
| P0 | 统一媒体发送计划 | 转换前固定真实用户消息 ID；覆盖顶层和工具结果；记录实际发送、占位、拒绝与原因；保留工具配对、原消息和协议元数据 |
| P0 | 全请求预算 | 同时约束图片数、单图、原始/编码字节、上下文和完整请求；未知大小单独处理；超限时明确提示，不把本地内存风险留到服务端 413 |
| P0 | 媒体完整性与失败反馈 | 识别 Sub2API 远程图片丢失路径、旧 One API 16 张限制；统一编码失败处理；取消或失败后不能把未成功读取的大图标为已处理 |
| P1 | 历史附件按需重读 | 为当前分支的附件建立稳定 ID、简要索引和可选分析摘要；模型按 ID 重读指定图片。明确最近轮次、固定保留、节省上下文等策略，避免无条件裁掉所有旧图 |
| P1 | Google 聚合上传与资源归属 | 官方端点按整批预算选择 Files；第三方仅在验证上传/资源归属后开启。失效、换账号、过期和删除要可恢复，不能跨凭据共享 URI；上传不能丢签名 |
| P1 | Gemini 内置工具闭环 | 对每个方言验证搜索、URL 上下文、函数调用混用、thought signature、引用及最终 usage；普通文字成功不算工具适配成功 |
| P1 | 缓存观测 | 区分未上报、已上报零、流不完整、前缀命中和整条回答回放；复用现有安全响应头日志，再增加结构化来源、上游请求 ID、媒体计划摘要，不记录图片 Base64 |
| P1 | 异步生图接口 | 接入 Sub2API 提交/轮询接口及 New API 按插件声明的异步任务；与应用已有本地任务状态对接，减少长连接超时和不确定重发 |
| P2 | 网关账单与套餐明细 | 继续区分钱包、Key、订阅窗口、额度单位、模型映射后的实际价格；倍率自省及定价仅作展示，不能用公开模型单价替代站点结算 |
| P2 | Bifrost 专用配置 | 独立支持虚拟密钥、文件 provider 路由和响应缓存诊断；不假定它与 NewAPI / Sub2API 的余额路径兼容 |

异步生图存在的关键限制：[Sub2API 官方说明](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/docs/ASYNC_IMAGE_TASKS.md) 指出仅 OpenAI/Grok 分组、需要站点启用和对象存储，默认关闭；提交后必须用同一 API Key 轮询。不能看到框架名称就直接切到异步模式，也不能把网络取消当作服务端任务取消。应用当前 [生图服务](../app/src/main/java/me/rerere/rikkahub/data/ai/ChatImageGenerationService.kt#L53) 主要收集 `generateImage` 结果，本地后台任务不等于已接入网关异步接口。

## 4. 与上下文和缓存协同的实现顺序

建议先实施一个请求级 `MediaSelectionPlan`，连接现有会话窗口与各协议编码器。它至少需要真实用户回合、当前分支、附件身份、来源/大小状态、保留原因和媒体传输方式；不把这些内部字段塞给模型。

1. 先固定回合边界，递归清点媒体，并以已确认的网关能力阻止不支持的内容；现有保存于生成链路的真实用户 ID 可复用。
2. 再做编码前估算及逐图累计预算，必要时对经过确认的文件服务上传；编码后做最终 UTF-8 请求体检查。纯图片、工具嵌套图和远程下载不能漏检。
3. 接入分支受限的附件索引/重读，再提供保留策略设置。去重应保留“第几张”的可理解关系，不能简单删除重复部件破坏用户比较指令。
4. 让 OCR、正文/文档提取、协议编码与 Token 统计共享计划，避免先为本轮不会发送的历史大图运行 OCR。图片细节分辨率与无损/原图上传作为后续独立选项，不能偷偷牺牲文字识别质量。
5. 最后补齐网关异步任务与缓存可观测性，按确定版本做站点联调。

裁掉旧图片、把内联图换成 URI、更新摘要都会改变发送前缀。这可能造成正常的缓存 miss；不能为了维持命中率无上限保留所有历史图片。相反，[Sub2API Responses 状态](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_responses_state.go#L20) 的默认 24 小时、4 MiB 保存上限是网关历史存储约束，`previous_response_id` 会重放已存历史，不会消除视觉 Token 费用。应用当前完整历史请求不应贸然切成纯 ID 续链。

New API 当前默认亲和规则仅包含 GPT Responses 和 Claude Messages：[规则源码](https://github.com/QuantumNous/new-api/blob/6e40d9a639ff048ac4e0ac6634b724a8c16215cb/setting/operation_setting/channel_affinity_setting.go#L117)。应用的 `X-Rikka-Session` 需要管理员为相应 Gemini 路径配置规则才能生效；站点内部上游账号轮换仍不是客户端可以禁止的行为。[Bifrost 响应缓存](https://docs.getbifrost.ai/features/semantic-caching) 命中则可能完全不调用模型，应在观测层单独标注。

## 5. 本轮验证与后续矩阵

现有 JVM 专项重新运行，66 项全部通过，无失败、错误或跳过：

- app：`RequestMediaPolicyTest`、`RequestMediaHistoryAuditTest`，13 项。
- AI：`Sub2ApiGatewayTest`、`Sub2ApiWireTest`、`OneApiGatewaysTest`、`ResponsesMediaTest`、`GoogleImageProtocolTest`，53 项。
- 日志：`build/reports/qa-build/20261208-142045/attempt-1.log`、`build/reports/qa-build/20261208-142357/attempt-1.log`。

测试记录了部分当前缺口的行为；通过不代表上述问题已修复。历史大小测试使用稀疏临时文件，不能用来证明照片压缩质量、实际网络流量或 Android 内存表现。本轮没有真机内存测试，也没有启用付费显式缓存、私有站点管理接口或真实媒体上传。

落实改动后的必要验证矩阵：

| 维度 | 样本 |
| --- | --- |
| 组合 | 1 / 3 / 10 张、17 张同消息、12 × 7 MiB 历史、重复图；同时区分磁盘大小和实际编码大小 |
| 来源 | 本地 JPEG/PNG、透明 PNG、GIF、已有 data URL、远程 URL、长度未知 URI、工具结果 |
| 会话 | 新一轮、同轮工具续跑、追加合成 USER、取消/失败后追问、编辑/分支/摘要、A → B → A 切换供应商 |
| 网络与协议 | Chat / Responses / Google；已核对框架版本；404/413/429、Files 过期、上游账号变化、流式只收到部分结果 |
| 证据 | 实际媒体数与排除原因、编码/上传耗时、请求字节、PSS/GC、原始缓存 usage 是否上报、路由与任务身份 |

继续参考 [约 10 MB 图片历史复核](attachment-image-context-audit-20261206.md)、[供应商图片输入矩阵](provider-image-input-and-context-matrix-20261206.md)、[Gemini 原图推演](gemini-original-image-hypothesis-20261206.md)。
