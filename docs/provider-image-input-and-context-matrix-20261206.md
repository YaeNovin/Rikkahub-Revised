# 各供应商图片输入、原图与历史上下文对照

审查日期：2026-12-06。承接 [Gemini 原图推演](gemini-original-image-hypothesis-20261206.md)及[附件上下文复核](attachment-image-context-audit-20261206.md)，扩展到项目涉及的其他官方供应商。通过 AnySearch、Tavily、DeepSeek 交叉检索并读取官方正文；本轮仅研究和文档整理，未改变应用发送策略、调用付费推理或进行真机验证。

## 结论与口径

**这些供应商已确认的视觉接口均支持 PNG，不需要统一转成 JPEG。** 但能否原图上传还取决于具体模型、端点、像素、单图体积、编码后体积和整个请求预算；同品牌的纯文本模型不能因此获得视觉能力。

本文的“原图”指保留文件格式和二进制，不在应用端重新解码、缩放或有损编码。Base64 是可逆传输编码，不是图片格式转换。服务端仍可能缩放、切片、抽帧，保留 PNG 不代表模型逐像素读取，也不保证 EXIF、透明度、动画或原始坐标不变。

- **MB、MiB、M 保留文档原口径**，未标明字节基数的 M 不自行解释为 MiB。
- 原始文件、Base64 字符串、JSON 请求体、引用文件总量和视觉 Token 是不同预算，不能共用一个大小阈值。
- 以下是官方路由规则。第三方网关可能有更低的限制、不同字段或不支持 Files；OpenAI 兼容不等于具有 OpenAI 全部能力。
- “未确认”表示本轮资料不能支持该断言，不表示服务一定不支持。

## 格式与大小矩阵

| 供应商与视觉范围 | 已确认格式 | 大小与数量边界 | 保留原格式的结论 |
| --- | --- | --- | --- |
| [OpenAI](https://developers.openai.com/api/docs/guides/images-vision) 的视觉模型 | JPEG、PNG、WebP、非动画 GIF | 当前正文：请求总载荷 ≤512 MB、≤1,500 张；同时受具体模型的上下文和视觉缩放预算限制 | 可以；Responses 可使用 URL、Base64 或上传后的 `file_id`。不能将 Responses 图片引用结构直接套用到 Chat Completions |
| [Claude](https://platform.claude.com/docs/en/build-with-claude/vision) | JPEG、PNG、GIF、WebP；动画仅首帧 | 第一方单图上限 10 MB **Base64 编码后**，请求 ≤128 MB；200k 上下文模型 ≤100 张，其他模型 ≤600 张；Bedrock 单图为 5 MB 编码后 | 可以，但约 10 MiB 原文件不能据此认为可内联；Files 可减小请求体，仍受图像校验 |
| [DeepSeek](https://api-docs.deepseek.com/zh-cn/guides/vision/) 的 `deepseek-flash` 视觉路径 | JPEG、PNG、GIF、WebP，按真实字节识别 | 内联／URL 单图 ≤32 MiB；Files 图片 ≤64 MiB；请求体 ≤48 MiB；≤600 张；不含 file_id 的图片总量 ≤64 MiB，含 file_id 时最高 200 MiB | 可以；Chat、Responses 和 Anthropic 兼容路径的内容块不同。不能推广至全部旧款或纯文本型号 |
| [MiniMax](https://platform.minimax.io/docs/api-reference/text-openai-api) M4、M3.1-Flash、M3 | JPEG、PNG、GIF、WebP | URL／Base64 图片 ≤10 MB；整个请求 ≤128 MB；所有历史消息合计 ≤200 张。单图 10 MB 的编码前后口径未明确 | 可以；10 MB 边界需保守处理。不能因为视频支持 `mm_file://` 就认定图片也支持 |
| [Kimi](https://platform.kimi.ai/docs/guide/use-kimi-vision-model) K3 系列视觉路径 | JPEG、PNG、GIF、WebP、BMP、HEIC、HEIF | 视觉页未给固定张数，整个请求不超过文档所写 `100M`，并受上下文限制；建议图片不超过 4096×2160，属于建议而非硬性拒绝值 | 可以；**不支持公网图片 URL**，使用 Base64 或上传引用。动画 GIF／WebP 可能按视频解码计量 |
| [小米 MiMo](https://mimo.mi.com/docs/en-US/quick-start/usage-guide/multimodal-understanding/image-understanding) v2.6 视觉型号 | JPEG、PNG、GIF、WebP、BMP | URL 单个原文件 ≤50 MB；Base64 单个编码字符串 ≤50 MB；图片数受上下文限制 | 可以；文档所称“不支持本地文件上传”指没有直接传本地路径的入口，本地图片仍可读取原字节后 Base64 发送 |
| [GLM／Z.AI](https://docs.z.ai/api-reference/llm/chat-completion.md) 视觉路径 | 图片字段公开 schema：JPG、JPEG、PNG | schema 仍写单图 `<5M`、≤6000×6000，并将 150 张限定于 GLM-5V；新版 GLM-5.3-Flash／5.4 的独立放宽值未确认 | 可以，但不能把 10 MB 原图直接套用。通用 File 字段的 50M 不等于 image_url 的图片上限 |
| [千问／百炼](https://docs.modelstudio.console.alibabacloud.com/en/model-studio/visual-reasoning) 的视觉系列 | <4K：JPEG、PNG、WebP、BMP、TIFF、HEIC；4K–8K：JPEG／PNG | 新控制台文档：指定 Qwen4／3.x 视觉系列 URL 单图 ≤200 MiB；OpenAI／DashScope 的单个 Data URI ≤50 MiB，Anthropic <32 MiB；整请求分别 ≤128／64 MiB。**DashScope 域名另有 16 MiB 请求限制** | 可以，但需先识别实际域名与协议，不能仅按模型名称采用最大值；旧文档入口仍有更低限制，见下文 |
| [腾讯混元](https://cloud.tencent.com/document/product/1729/101837) 的 Vision 路由 | 官方示例确认 JPEG、PNG、WebP、BMP | 本轮未核实到适用于当前各 Vision 路由的统一单图体积／张数；不以其他产品或图像生成接口的数字替代 | 已确认格式可原样 Base64 或 URL 输入；约 10 MB 能否通过仍待路由级验证；不能推定 HY3／HY4 全部型号具有视觉输入 |
| [xAI Grok](https://docs.x.ai/developers/model-capabilities/images/understanding.md) 视觉路径 | 当前 Markdown 正文：JPEG、PNG、WebP、ICO | 单图 ≤25 MiB；无固定张数，受上下文限制；URL 必须公开 HTTPS 且能在 5 秒内下载 | 可以；URL／Base64 已确认。搜索服务的旧正文还返回 20 MiB、JPG／PNG，不能用旧摘要覆盖当前 Markdown，也不据此自动提高应用限制 |
| [阶跃星辰](https://platform.stepfun.com/docs/zh/guides/developer/image-chat) Step 5 等视觉路径 | JPEG、PNG、静态 GIF、WebP | Step 5／Preview ≤60 张；[视觉概览](https://platform.stepfun.com/docs/zh/guides/models/vision)要求多图总量控制在 `20M` 内，未明确编码口径；建议长宽不超过 4096 | 可以；支持 URL、Base64 和 Files 的 `stepfile://`；旧视觉型号的透明 PNG 需关注黑底问题 |
| [火山方舟／豆包](https://docs.volcengine.com/docs/ark/image-understanding?lang=zh) 的 Seed 视觉路径 | JPEG、PNG、GIF、WebP、BMP、TIFF；还列 ICO、DIB、ICNS、SGI、JPEG2000；HEIC／HEIF 限相应新型号 | **非托管 DeepSeek-V4.1-Flash 的普通规则**：URL／Base64 单图 <10 MB，Base64 请求 ≤64 MB；Files 上传图片 ≤512 MB，等待 active 后可供 Chat／Responses 引用；张数受上下文限制 | 可以；约 10 MB 优先评估 Files，不把普通内联路径当成 50 MB 单图 |

## 分供应商的上下文、精度与复用

### OpenAI

- Chat Completions 通常由客户端发送选定的历史消息与图片。Responses 可使用官方支持的会话状态，但是否使用状态续接是另一项适配，当前通用图片路径不能被认为已经启用。
- Responses 的 Files `file_id` 可以复用上传结果，减少 Base64 和重复上传；文件仍作为图片进入模型上下文，不等于免费、不占 Token 或必定命中缓存。
- `detail=low/high/original/auto` 取决于型号。`original` 是服务端细节选项，和应用是否保留原文件是两件事。
- 当前指南对 patch 型输入另设每图处理后 30,000 patch 的拒绝上限；更低的型号／细节预算仍然生效。512 MB 不是允许任意分辨率的保证。

### Claude

- Messages 请求中包含此前完整历史时，旧图片仍可供追问；无需将同一图片再追加到最新用户消息里，但历史内容块或文件引用仍要在所需上下文中。
- 计数包含历史图片与嵌套 `tool_result` 图片。单图绝对尺寸 ≤8000×8000；超过 20 图时适用更严格尺寸检查，官方跨平台建议每边不超过 3000，或控制在 20 图内。
- [Files API](https://platform.claude.com/docs/en/build-with-claude/files) 支持上传一次、多次用 `file_id`。通用文件上传上限 500 MB 不能证明 500 MB 图片可直接参与理解，也不能证明绕过单图／多图校验。
- 标准视觉层原生最长边 1568、最多 1568 视觉 Token；当前指南将 4.7 及以后列入更高分辨率层，最长边 2576、最多 4784 视觉 Token。不要将所有 Claude 型号写成同一图片成本。
- 第一方、Google 托管和 Bedrock 的接入能力存在差别；文档页头与正文对部分 Google 托管大小还存在口径差异，本项目不能仅凭品牌套用第一方规则。

### DeepSeek

- Chat 接口图片可在 `user/system/tool` 中，**assistant 携图会返回 400**。Responses 对应 `user/developer` 和工具输出的结构也有约束。生成图片不能直接原样回放进 assistant 历史。
- 每图单边 ≤8192 像素；一次 ≥15 图时，每边降至 ≤4096。URL 最长 8192 字符、下载限 60 秒。
- 内联 `image_url`、Chat 的 `file` 内容块和 Responses 的 `input_image.file_id` 不是同一种 JSON。Files 引用确实有独立的图片体积上限，不能从其他供应商推导。
- 服务端按像素缩放至约 1300² 的量级，每图最多 1024 视觉 Token；原图字节大并不必然增加视觉 Token。保留原图仍有透明度和避免重复编码的价值。

### MiniMax

- 200 张计数跨越所有 `messages`，包含历史。支持视觉的 M4／M3 系列不能推广到纯文本旧模型。
- `detail=low/default/high`、`max_long_side_pixel` 控制视觉处理，不能作为文件限额的替代。
- 本轮读取的文本 API 页面只明确视频可使用 `mm_file://`，没有据此确认图片文件引用复用；应继续使用已证实的图片 URL／Base64，避免拿图像生成服务的上传接口代替视觉聊天。
- 工具续跑按文档保留完整返回消息及其工具／思考字段，和历史图片选择一起规划，不能因媒体裁剪破坏调用配对。

### Kimi

- 本地原图适合 `purpose="image"` 上传后使用 `ms://<file-id>`；反复引用时官方推荐文件上传。`file-extract` 是文档抽取路线，不能代替视觉图片。
- [上传文档](https://platform.kimi.ai/docs/api/files-upload)写单文件 100 MiB、组织存储默认 10 GiB，但该页含大量文档解析内容；接入图片时仍需按 `purpose=image` 验证，不能将存储容量当成理解能力。
- 图片／视频可用 estimate tokens 接口预估；历史可沿用所需图片引用，不能只把上轮文字描述当作等价视觉输入。
- SVG 不是允许的图片输入；可将 SVG 的 XML 当作文本发送，或另行生成受控预览。HEIC／HEIF 支持不代表全部兼容网关都支持。

### 小米 MiMo

- URL 与 Base64 都保留原字节；没有从本轮文档确认可复用的原生图片 file ID。
- 官方示例按 16 像素 patch、合并 2 估算，缩放按 32 像素对齐，像素预算约 8192 至 8388608；这属于视觉编码规则，不是原文件 MB 上限。
- 无固定张数不等于无限历史：图片和文本共同受上下文限制；不能沿用每图固定 1024 Token 估计。

### GLM／Z.AI

- [GLM-5.3-Flash](https://docs.z.ai/guides/vlm/glm-5.3-flash.md)说明 URL／Base64 及多图输入，公开 Chat schema 也列出 5.3-Flash／5.4 多模态。
- 但 `image_url` 字段仍沿用 `<5M`、6000×6000、GLM-5V 的 150 张说明。150 不能推广为全系列；新模型支持多图也不能反推已放宽单图体积。
- 通用 `file` 字段的 `file_id/file_url/file_data` 和 50M 更偏文档入口，不能证明用它就能读取 50M 图片像素。当前应将“新型号精确限额”和“图像文件引用”作为待核实项目。

### 千问／百炼

- 新控制台文档把 URL／路径多图分为最多 2048 张（Qwen3.8-Max／Flash、3.7-Plus）与 256 张（列出的其他视觉系列）；Base64 最多 250。对应行没有单独写清 Qwen4 的张数，不能直接填 2048。
- SDK 支持本地路径通常会代为上传或编码，不代表本项目的原始 HTTP／OpenAI 兼容 JSON 可以直接传 `C:\\...`。
- 公网 URL 可使用 OSS／签名 URL，但必须是服务端能访问的地址；内网 OSS 域名不能当公网输入。URL 引用不保证供应商永远缓存该图。
- `min_pixels/max_pixels`、`detail`、高分辨率参数随模型变化，和格式保留分开处理。
- [旧官方入口](https://www.alibabacloud.com/help/en/model-studio/visual-reasoning)仍出现 10／20 MB 单图及 20 MB Data URI 口径，新控制台文档已给出更高限制。后续配置应区分模型、区域、域名及协议；尤其不能绕过仍为 16 MiB 的 DashScope 域名预算。

### 腾讯混元

- [数据结构](https://cloud.tencent.com/document/product/1729/101838)和官方示例证实 URL／Base64 图片内容；需要维持每个 Vision 型号独立能力声明。
- 本轮没有获得可信、统一且适用于当前型号的体积与张数上限，也未确认可复用图片 Files 路线。应保留“未知／需要验证”，不能借用腾讯其他图像产品的 5 MB 等限制。
- 老版 ChatCompletions 文档及新型号路由有代际差异，后续应验证用户配置的具体 endpoint；原 PNG 可用和 10 MB 原 PNG 必定可用不是同一结论。

### xAI

- 当前官方 HTML 与 `.md` 都为 25 MiB，JPEG／PNG／WebP／ICO；Tavily 对相同页面仍提取到旧的 20 MiB、JPG／PNG 版本。限额实现前建议用实际 endpoint 做边界测试，可先保守以 20 MiB 为兼容预算，但这是提案，不是本轮代码行为。
- 每边至少 8 像素、总像素至少 512。公网 HTTPS URL 的 5 秒下载要求意味着大图、慢源站可能在体积合规时仍失败。
- 公开示例支持 response ID 续接，但本轮未证实通用 SDK `file()` 就等同于所有模型的可复用视觉 `file_id`。不能把普通文件工具当成已经适配的图像上传接口。

### 阶跃星辰

- 推荐对反复使用的图片调用 Files、`purpose=storage`，再用 `stepfile://<file-id>` 传入图片 URL 字段。
- 超过张数或上下文限制时，可将旧图的描述／摘要保留为文字，并提供原附件按需重读；不能让摘要替代用户明确要求再次查看的原图。
- 概览的 60 张明确指 Step 5／Preview；图片聊天页能力概述写法更宽，旧型号应查各自文档，不采用旧示例中的 10／50 张或固定 169 Token 作为全系列策略。
- 旧款 `step-3.7-flash/step-1o-turbo-vision` 的透明 PNG 可能变黑底。必要时可提供临时白底副本，但应保留原附件，不能全局强制 JPEG。

### 火山方舟／豆包

- 当前长文同时覆盖豆包与托管 DeepSeek。**50 MB 单图、64 MB 请求、3600 张、URL 图片总量 200 MB 的表格明确针对托管 DeepSeek-V4.1-Flash 系列，不是豆包 Seed 的统一限制。** 短提取片段省略小节标题时很容易混淆。
- 豆包普通图片 URL／Base64 路径仍为单图 <10 MB；Files 最大 512 MB 并需要等待 active。Responses 用 `input_image.file_id`，Chat 示例用 `image_url.file_id`；具体结构不能统一套成 OpenAI 图片对象。
- Chat 是无状态接口，需要时重传图片信息／引用；Files 上传完成不代表新一轮自动拥有所有旧图。
- 当前通用像素要求宽高 >14、总像素在 196 至 36000000 范围、宽高比在 1/150 至 150 内，仍需结合具体模型。Seed 2.0 及后续的 `detail`／视觉 Token 档位也不是旧款的规则。
- 对文件存储期限与“处理后删除”的说明，应按 Files 生命周期单独核实；不能把在线 URL 处理说明理解成已上传文件永久有效或立即失效。

## 约 10 MiB 原图与多图历史的推演

在**保留原始字节并以内联 Base64 发送**的假设下：

| 输入 | 仅 Base64 部分，不含 JSON／正文 |
| --- | --- |
| 1 张 ×10 MiB | 13,981,016 字节，约 13.33 MiB |
| 3 张 ×10 MiB | 约 40 MiB |
| 10 张 ×10 MiB | 约 133.33 MiB |

- OpenAI 当前请求总量允许较大载荷，但仍有模型视觉预算和设备内存开销，不能据此默认重放全部历史。
- Claude 的 10 MB 编码后单图限额不能容纳 10 MiB 原图的内联编码；Files 是候选路径，仍需验证图片处理限制。
- DeepSeek 三张的编码约 40 MiB，可能装入 48 MiB 请求体；十张显然不能内联。Files 还需核算引用图片总量与 Token。
- MiMo 的单个 Base64 50 MB 规则可容纳这样的单图；不代表多图请求总量无限。
- MiniMax 与豆包普通路径的 10 MB 单图边界不能接受“10 MiB 一定安全”的推断。豆包已有独立 Files 候选。
- GLM 的公开 `<5M` 图片字段不能容纳；腾讯混元没有足够依据作容量承诺。
- 千问单图 Data URI 可符合新文档，但 3 张的约 40 MiB 会超过 DashScope 域名 16 MiB 请求上限；工作区域名的限制又不同。
- 阶跃十张原图已经明显超过多图 20M 口径；xAI 单图合规也仍需考虑整体上下文与公开 URL 下载时延。

这些是体积推演，未测服务端边界。PNG 内容复杂度、尺寸、透明度、EXIF 方向与动画应另外验证；不能将文件 MB 直接换算成视觉 Token。

## 当前应用与官方能力的差距

当前实现仍见[附件复核](attachment-image-context-audit-20261206.md)。本轮重新核对了以下路径：

| 本地环节 | 当前行为 | 与原图策略的关系 |
| --- | --- | --- |
| [附件导入](../app/src/main/java/me/rerere/rikkahub/data/files/FilesManager.kt) | 静态原图达到 10 MiB 后尝试 JPEG 质量 86、最长边目标 4096、1200 万像素 | 原文件可能在发送之前已经被替换，单改协议层不能恢复 |
| [通用图片编码](../ai/src/main/java/me/rerere/ai/util/FileEncoder.kt) | 本地静态图再次编码 JPEG 质量 85、采样至 1600 万像素；GIF 保留，已有 data URL 直通 | 大多数非 Google 的本地 PNG 发送路径目前不能称为原图上传 |
| [历史媒体策略](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestMediaPolicy.kt) | 顶层历史图片 ≥8 MiB 转占位；小图／未知大小图保留，无多图总预算 | 该阈值不是任何一家完整的请求／上下文规则，工具输出内图片还存在递归遗漏 |
| [OpenAI Chat](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ChatCompletionsAPI.kt)、[Responses](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt)、[Claude](../ai/src/main/java/me/rerere/ai/provider/providers/claude/ClaudeProvider.kt) | 普通本地图主要是 Base64／data URL，未建立各家图片 Files 生命周期 | 供应商有 file ID 不等于本项目已经接入 |

此外，当前最后一条 USER 的判定发生在转换后，合成 USER 注入可能使真实当前图片被当成历史；本地统一 1024 Token／图估算也无法覆盖各家像素／细节规则。当前轮工具续跑继续带图是上下文行为，不能拿本地编码缓存命中证明线上不再发送。

## 建议的后续方向

1. **独立保存原附件与发送副本。** 原图不覆盖；原格式符合已知端点要求时可直接流式读取，避免为转码而分配巨大 Bitmap。对缩图、白底、去敏和兼容处理生成可追踪副本，并明确选择原因。
2. **按“供应商＋端点／区域＋协议＋模型”配置能力。** 同时判断格式、动画、像素、原字节、编码后字节、整请求、张数与 Token；未知限制不伪装成已确认的无限制。不按所有图片一律转 JPEG，也不按所有图片一律原图。
3. **先规划历史，再编码／上传。** 固定真实用户消息 ID，递归处理工具图片，保护工具调用配对；保留必要的近期／固定图片，对其余图保留附件 ID、简述和按需重读入口。
4. **优先接入已有明确图片复用协议。** OpenAI Responses、Claude、DeepSeek、Kimi、Step、豆包均有文档支持的候选；各自使用真实字段。缓存键至少区分账号／端点与文件哈希，并处理过期、删除、失败重传及本地清理。
5. **将复用层分开记录。** 本地编码缓存、上传文件引用、服务端会话状态和 Prompt Cache 分别统计；记录实际发送图数／字节、视觉 Token／缓存 Token，避免把传输节省误报为上下文节省。
6. **分档验证，再改变默认行为。** 先用合成 PNG／JPEG／透明图／HEIF 和 1／3／10 图做接口结构与预算测试，再验证少量真实端点边界及 Android 内存。GLM 新版、混元限额、MiniMax 图片引用、千问路由差异优先补证。

## 本轮验证边界

- 已进行官方资料交叉检索、本地链路复核和文档链接／空白检查。
- 没有进行供应商付费请求、真实原图上传、API 限额探测或手机 PSS 测量。
- 先前附件复核中的 13 项本机测试是已有行为刻画，不能作为本轮 12 家官方接口已联调的证据。
