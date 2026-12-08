# 语音服务：可靠性修正与模型参数

官方资料核对日期：2026-12-02。

## 本轮范围

当前实现包含语音识别的收尾、排序、取消、草稿保护，朗读的对话隔离、预取内存控制、播放状态和网络取消，以及按型号区分的参数约束、请求校验和设置界面。本次将助手中的文字转语音工具统一为 JSON 能力契约，覆盖全部 11 类既有 TTS 服务。

锁屏媒体会话、完整的音频文件管理、多角色对白、离线识别、实时通话与打断，属于后续独立功能，不应与本轮可靠性修正混淆。

## 录音与播放

- 录音结果先显示为独立草稿，可编辑后插入当前光标位置，不覆盖录音期间手动编辑的输入框。
- 可取消连接或录音；MiMo/Step 失败的音频段保留在本次会话内，可手动重试。取消本次录音会释放这些暂存内容。
- OpenAI/Qwen 识别按 item_id 整理结果，重复完成事件不重复追加。Qwen 停止时发送 session.finish 并等待 session.finished；OpenAI 提交剩余缓冲并等待最终转写；火山识别等待最后响应标志。收尾均有超时提示。
- 网络积压不再静默丢帧；达到容量限制时停止录音并提示。已发送但尚未识别完成的网络语音不保证能恢复。
- 朗读只响应当前对话的生成完成事件。合成与播放器的暂停状态保持一致，停止时取消未完成请求。
- 每次最多预取当前段之后两段，已播放的音频及时释放。超长无标点文字会切段，避免整篇落入单次请求。
- MiMo、Qwen，以及选择 PCM 的 MiniMax 支持 PCM 分片边收边播；MP3 等压缩格式继续按文本段合成后播放。尚未生成完毕的 PCM 流不提供快进。
- MiniMax/MiMo 的 SSE 采用按需读取及小容量缓冲，暂停/慢速消费不会因回调队列满而丢弃事件；流提前结束会报告错误。
- 来电/其他应用夺取音频焦点、耳机拔出时暂停。完整后台 MediaSessionService 仍需单独实施。

## 外观适配

- 语音模型选择、参数表单与状态说明使用所在表面的可读文字色，输入框保持透明底色；普通主题的强调色仍由应用主题控制。
- 下拉菜单按可见视口绘制背景，选项列表在内部单独滚动；固有尺寸预测使用有限边界，避免长列表造成 Constraints 溢出或把背景图片放大到整张列表的高度。
- 语音供应商及播放速度卡片复用页面卡片的透明度、虚化与液态玻璃策略。选中状态通过描边、单选按钮及状态标签表达。
- 模型获取区域与转写草稿使用轻量半透明描边；转写草稿沿用聊天输入栏的背景与文字设置，不单独铺设背景图片。
- 语音播放详情复用现有外观弹窗，悬浮播放器复用弹出层表面样式、透明度与虚化选项。
- 悬浮播放器的独立 ComposeView 继承父页面的主题及设置；修改背景或文字配色后能收到更新。

## 能力约束

配置界面与实际请求共用 speech 模块的 SpeechCapabilities、normalized 和请求构造函数。模型切换及保存时校验旧值；隐藏的专属参数不继续发送。未识别型号不默认继承全部高级能力。

### 助手中的文字转语音工具

入口为“助手设置 → 本地工具 → 文字转语音”；供应商与型号仍在“设置 → 语音服务”选择。两个页面均展示实际语音型号及其支持的可选参数。说明文字沿用所在表面的文字颜色。

`text_to_speech` 的工具描述、参数 Schema 和实际请求序列化均使用同一份型号能力。契约版本为 2，`parameters` 与其他工具一样使用完整 JSON Schema：`type=object`、`properties`、`required`；型号、标记用法与回退规则通过工具描述中的 JSON 提供，标记 `snapshot_scope=current_request`。描述不重复包含参数 Schema、必填列表或可选列表，也不再向 OpenAI `instructions` / system 消息、Google `systemInstruction` / `system_instruction`、Claude `system` 追加第二份 TTS 契约。用户自己编写的系统提示词保持原样。

每次生成绑定当前设置快照，避免旧的惰性工具长期保留另一型号的说明。`get_other_capabilities` 中的 `speech` 也来自该快照；工具不可调用、未选供应商或协议不匹配时不会报告为已启用。显式查询完整用法仍可返回完整契约，该返回仅在模型主动查询后产生。

| 应用工具参数 | 含义及发送规则 |
| --- | --- |
| `text` | 唯一必填参数。纯朗读文字，1–32768 个字符；应用按供应商限制分段。 |
| `delivery` | 可选的本次表演/风格指导。仅在当前型号支持独立指令或已确认的方向标记时声明。 |
| `emotion` | 可选情绪枚举；目前按 MiniMax 型号声明，不能向其他服务泛发。 |
| `speed` | 可选的合成语速倍率，省略保留用户配置；与播放器倍速不同。 |
| `pitch` | 可选的音调变化，单位统一为半音；Android/Qwen 的倍率接口由应用转换。 |
| `volume` | 可选的合成音量倍率，1 为正常；按当前型号限制范围，与手机媒体音量不同。Qwen 的倍率转换为原生 0–100 数值。 |
| `normalization` | 可选的文本归一化策略；枚举来自当前服务，不能跨供应商复用。 |
| `style` | 可选的 ElevenLabs 数值风格强度，范围 0–1；仅模型接口明确确认支持时开放，不等同于 `delivery`。 |
| `speaker_boost` | 可选的 ElevenLabs 音色增强布尔值；仅接口明确确认支持时开放，显式 `false` 仍会发送。 |
| `text_format` | 可选，默认 `plain`。有意使用当前型号的控制标记时填 `provider_markup`；不支持标记的型号只声明 `plain`。 |

模型不能通过该工具选择供应商、语音型号、音色、密钥或服务地址。能力 JSON 只包含服务类别、型号、参数定义、标记示例及回退规则，不包含密钥、地址、音色样本或用户的音色设计描述。显式查询完整契约时的 JSON 形态如下；常规请求的工具描述省略其中的 `required_parameters`、`optional_parameters`、`parameters`，由工具自身的 Schema 提供这些约束：

```json
{
  "contract_version": 2,
  "snapshot_scope": "current_request",
  "tool": "text_to_speech",
  "enabled": true,
  "provider": "mimo",
  "model": "mimo-v2.5-tts",
  "model_recognized": true,
  "model_selected_by_user": true,
  "required_parameters": ["text"],
  "optional_parameters": ["delivery", "text_format"],
  "parameters": {
    "type": "object",
    "properties": {
      "text": {"type": "string", "minLength": 1, "maxLength": 32768},
      "delivery": {"type": "string", "maxLength": 1200, "examples": ["温柔但坚定，开头略迟疑，最后放松下来。"]},
      "text_format": {"type": "string", "enum": ["plain", "provider_markup"], "default": "plain"}
    },
    "required": ["text"]
  }
}
```

例如 MiMo 可调用 `{"text":"你好，欢迎回来。","delivery":"温柔、轻快，稍作停顿"}`。只有需要原生控制标记时才使用 `{"text":"[轻笑]你好。","text_format":"provider_markup"}`。普通括号、引用及公式使用 `plain`，不会被当作需要删除的语音控制指令。

工具返回 `status=queued` 和 `playback_confirmed=false`，只代表播放请求已入队，不代表合成或播放成功。播放错误仍由现有播放器状态报告。工具卡片预览可隐藏显式控制标记，但重播及分段保留原始文字和全部可选参数；新调用的结果记录原供应商 ID 和型号，切换后不会用另一个模型直接重播旧指令。

### 语气、情绪与模型接口的来源

`delivery` 是自由描述。MiMo、OpenAI 指令型号、Gemini、Step 指令型号、Qwen 现代 HTTP 型号，以及支持原生方向标签的 Fish S2、Eleven v3/v4、Groq 英语型号，都不将工具中的几个示例当作固定可选词。`emotion` 则是另一类参数：MiniMax 官方规定了枚举及代际限制，不能把任意描述直接传入该字段；省略它时保持配置或让服务自动选择。

语气示例、标记示例、MiniMax 的情绪枚举和文档来源保存在 [speech-expression-profiles.json](../speech/src/main/resources/speech-expression-profiles.json)，由设置页、能力说明和请求校验共用。JSON Schema 只对真正的枚举使用 `enum`；自由描述使用普通字符串及 `examples`。能力说明另行标记 `delivery_mode=free_text`、`emotion_mode=documented_enum` 和 `examples_are_exhaustive=false`。Fish、ElevenLabs、Groq 等不再共享一组方括号示例。

词表约束与长度保护也分开：总朗读文字 32768 字符及部分风格说明长度是应用端保护值，Step 的 200/500 字符则来自型号文档。能力 JSON 标明长度来源；实际分段采用应用保护值与已知供应商上限中的较小者，不将应用保护值声称为供应商的最大能力。

目前核实到可直接使用的模型能力接口是 ElevenLabs 的 `GET /v1/models`。点击现有“获取模型”时，同步该响应明示的 `can_do_text_to_speech`、`can_use_style`、`can_use_speaker_boost`、`maximum_text_length_per_request` 和语言代码；不新增渲染时或后台定期查询。已选择的型号也会同步，即使它已被接口标记为不支持语音。

- 元数据缓存 24 小时，并绑定型号、当前账号及服务地址。更换其中任何一项、缓存过期或时间异常时，回到已核实的本地文档约束；接口不可用时仍可使用预设或手动填写。
- 服务明确报告不支持 TTS 时，阻止合成；服务给出更短的请求长度时，实际分段与请求采用更短限制。接口确认新型号支持基础 TTS，不会自动赋予它尚未核实的风格、情绪或标记能力。
- `can_use_style` 指 ElevenLabs 的数值型 `voice_settings.style`，并非自然语言语气或情绪词表；不会据此开启或关闭已有的文档化音频标签。只返回这些已核实字段，不把服务的任意模型描述注入提示词。
- 不采用已废弃且官方说明不再生效的 `max_characters_request_free_user` / `max_characters_request_subscribed_user`。
- 其他服务的模型列表通常只提供 ID、用途或配额，没有已核实的通用语气枚举接口。能力说明明确区分文档资料、缓存模型元数据与保守回退，不将预设或示例伪装成在线获取结果。

### 各供应商与型号差异

| 服务 | 已识别的型号/代际 | 本次工具参数与标记处理 |
| --- | --- | --- |
| OpenAI | `gpt-4o-mini-tts` 及日期快照；`tts-1` / `tts-1-hd` 及已知 1106 快照 | 前者支持 `instructions` 和 0.25–4 倍语速；旧型号只发语速，不发风格。Realtime 型号不能发给 Speech 接口。 |
| Gemini | 2.5 Flash/Pro Preview TTS、3.1 Flash TTS Preview；3.8 Flash/Flash-Lite TTS | 旧代际使用风格提示；3.8 的朗读文本保持原样，风格放入 `parts[].speech_metadata.style`，音色使用 `voiceConfig.voice`，支持专用角括号事件。3.8 非流式默认 WAV，应用显式请求 `AUDIO_L16` 并按返回 MIME 解码。仍走 `generateContent`，不改用 Interactions。 |
| MiniMax | speech-01/02、2.6、2.8 的 HD/Turbo | 按型号提供情绪、0.5–2 倍语速、-12–12 半音。2.8 才声明 `(laughs)` 等插入语；旧代际保留暂停格式，移除不支持的已知插入语。 |
| MiMo | v2.5 基础、音色设计、音色克隆，以及旧 v2 基础 | 表演指导放 `user`，朗读文字放 `assistant`；不覆盖音色设计。允许原生括号/方括号标记，只有基础型号声明唱歌。 |
| Step | step-tts-mini/vivid/2；stepaudio-2.5-tts / stepaudio-3-tts | 旧代际不发独立指导；2.5/3 分别最多 200/500 字符。REST 使用 `response_format`、`sample_rate`，支持 0.5–2 倍语速。 |
| Qwen | qwen-tts、qwen3-tts-flash 及日期快照；qwen-audio-3.0/3.1 的 tts-flash/plus 及日期快照 | 旧接口保持 `language_type`；现代 HTTP 接口使用 `instruction`、`rate`、音调倍率和原生方括号标记，固定 24 kHz PCM。未核实的 instruct/realtime 型号不继承高级能力。 |
| ElevenLabs | v3/v4；Multilingual v1/v2、Flash v2.5、Turbo v2/v2.5、Monolingual v1 | v3/v4 将方向编译为原生方括号提示；旧代际只声明 SSML break。语速按保守范围 0.7–1.2 限定。 |
| Fish | S1、S2 Pro、S2.1 Pro/Free | S1 使用括号提示；S2 系列使用方括号风格/事件，支持 0.5–2 倍语速。 |
| Groq | Orpheus English、Arabic Saudi | 英语支持方向标记；阿语型号不声明英语方向标记。单次输入含标记最多 200 字符，分段预留风格开销。 |
| xAI | 当前服务默认引擎，无独立模型字段 | 支持原生事件及 whisper/sing 范围标记、0.7–1.5 倍语速；长文本分段闭合并重开范围标记。 |
| Android 系统 TTS | 实际安装的系统引擎 | 提供基础朗读、语速与音调，不宣称自然语言风格/唱歌能力；引擎的语言与音色可用性由设备决定。 |

Qwen 现代 HTTP 型号使用 `/services/audio/tts/SpeechSynthesizer`，旧型号保持 `/services/aigc/multimodal-generation/generation`。使用用户所填的地域/工作空间服务地址，不自动改主机、不跨地域转移密钥；音色须属于该型号及服务区域。未验证的自定义型号保留原路由标识，按当前服务的基础接口请求，不能保证任意第三方私有协议兼容。

### 补充参数与音频格式

- OpenAI Speech 支持 MP3、Opus、AAC、FLAC、WAV、PCM，播放器按所选格式处理，原始 PCM 为 24 kHz。现代型号列出 13 个内置音色，旧型号列出六个；未知型号不套用内置列表，自定义 `voice_*` ID 按 `{ "id": "…" }` 发送。支持指令的型号允许最多 4096 字符的 `instructions`。
- MiniMax 使用顶层 `text_normalization_mode`。旧配置 `textNormalization=true` 迁移为 `basic`，不再发送已废弃的 `voice_setting.text_normalization`。`quality` 仅对非流式 speech-2.6/2.8 生效；换成其他型号或流式时回退为 `basic`，工具调用会记录回退原因。`off` 保持不启用。
- Step 使用 `text_normalization=standard/enhanced`，默认 `standard` 时保持省略；补充 48 kHz 采样率，修正 FLAC 音频被误标为 MP3。新型号的风格指导仍按 200/500 字符限制，未添加其不支持的 `voice_label`。
- ElevenLabs 的风格强度和音色增强设置依赖有效的模型元数据缓存。缓存失效或更换账号/地址后，设置和工具均停止发送未经确认的数值参数；方向标签与这两个数值参数分别判定。
- Qwen 现代 HTTP 型号可填写单个 `language_hints` 语言代码，留空时由服务判断；语言或方言还须由当前音色支持。旧接口不发送该字段。合成音量倍率 0–2 映射为原生 0–100，1 对应默认 50。
- xAI 补充 MP3、WAV、PCM 与 8–48 kHz 中受支持的采样率，以及布尔 `text_normalization`。不开放播放器尚未适配的 G.711 格式。长文本对 `<slow>`、`<soft>` 等成对范围标签同样闭合并续接，不重复事件。
- OpenAI、Step、ElevenLabs、Fish 与 xAI 保留所填网关路径；已带 `/v1` 或完整端点时避免重复拼接。ElevenLabs 音色 ID 作为单个 URL 路径段编码。

### 回退与分段规则

- 旧调用只传 `text` 仍有效；未传可选参数保持用户配置。高级能力只按已核实的型号开放，不从展示名称或相似前缀猜测。
- 未知型号使用基础朗读。不支持的可选参数被省略，并在工具结果的 `fallbacks` 中记录；未知键也会报告省略，不直接透传给供应商。
- 类型错误、非有限数值、越界参数、过长风格及未闭合的范围标记在入队前拒绝。原生标记无法支持时，仅对显式 `provider_markup` 执行控制标记回退；`plain` 中的括号、引用和公式保持原文。
- 分段后每段保留本次风格/情绪/语速/音调。MiMo 建议使用 `delivery` 保持全文风格；显式标记模式下，开头的圆括号/全角括号风格会续接到每段，方括号事件只出现在原位置。
- 不支持当前接口的已知 Realtime 型号直接提示更换型号，不偷偷切换接口、供应商或模型；网络错误不自动执行付费重试。
- Qwen SSE 复用有背压的事件读取，处理无尾空行的最后事件和无音频的完成事件；业务错误、坏编码、空音频或流提前结束均报错，不能只以 HTTP 200 判定成功。
- 取消正在读取的响应体时，关闭连接产生的 I/O 异常按协程取消传播，避免主动停止被误报为网络故障；未取消的真实网络异常仍保留。

### 获取语音模型

在“设置 → 语音服务”编辑供应商，填写 API Key 和服务地址后，点击模型输入框下方的“获取模型”，再从下拉框选择。本次查询不会自动更改已选模型。

- OpenAI、Gemini、MiMo、ElevenLabs、Groq、Step，以及提供兼容模型目录的 Qwen/第三方服务接入实际模型查询。鉴权分别使用供应商要求的请求头。
- TTS 列表过滤聊天、生图、嵌入、ASR 和仅用于语音聊天的模型；ASR 列表过滤 TTS。实时识别还排除仅支持文件转写、说话人区分或不同事件协议的型号。
- 优先使用明确的用途/能力标记；没有此类字段时按模型标识匹配语音用途。不能仅因模型名包含 audio 就认定能用于当前接口。
- 成功获取后，下拉框只展示本次服务返回的适用模型，不混入内置预设。空列表、鉴权失败或接口不支持时保留当前模型设置。
- 查询支持分页、取消与重试。修改密钥或地址会使旧列表失效，旧请求结果不能回写新配置；密钥不会进入 URL 或界面错误详情。
- MiniMax 官方文档目前没有模型目录接口，因此官方地址保留预设与说明；自定义兼容服务可查询 /models。Fish Audio 的 Model API 查询的是音色，不作为合成引擎目录使用。
- 系统 TTS、当前 xAI TTS 和火山 ASR 使用音色或资源配置，不增加虚假的模型选择项。
- 带供应商前缀的 MiMo/MiniMax 模型 ID 保留原始路由标识，同时按实际模型识别参数约束。

### MiniMax TTS

- 官方型号预设：speech-2.8-hd/turbo、speech-2.6-hd/turbo、speech-02-hd/turbo、speech-01-hd/turbo。
- 支持手动音色 ID，并可按当前账号获取系统、克隆及设计音色。账号中尚未激活的克隆音色可能不出现在查询结果中。
- 合成语速 0.5–2，音量大于 0 且不超过 10，音调 -12–12；合成语速与客户端播放倍速分开。
- 按型号限定语言与情绪；fluent/whisper 按官方最保守约束只对 speech-2.6 开放。旧 speech-01/02 不开放 Persian、Filipino、Tamil。
- 提供 MP3、PCM、FLAC、WAV、μ-law、Ogg/Opus；μ-law 固定 8 kHz。码率仅对 MP3 生效，固定码率仅对流式 MP3 生效。
- 发音词典每行使用“原文/读法”。LaTeX 朗读会启用中文，公式用双美元符号包裹。
- 提供句级、词级字幕及流式词级字幕；供应商返回的字幕地址或字幕内容保留到该段播放详情。
- 音色明亮度、柔和度、清脆度与声音效果只在官方支持的格式/流式组合中开放。
- 不要求响应携带 ced；检查 base_resp 业务错误和流式完成状态，不把 HTTP 200 当作合成成功。

### MiMo TTS

| 模型 | 音色输入 |
| --- | --- |
| mimo-v2.5-tts | 内置音色：mimo_default、冰糖、茉莉、苏打、白桦、Mia、Chloe、Milo、Dean |
| mimo-v2.5-tts-voicedesign | 必填文字音色描述；不发送 audio.voice |
| mimo-v2.5-tts-voiceclone | MP3/WAV 参考样本；不发送内置音色 ID |

- 普通风格指令放在 user 消息，实际朗读文本放在 assistant 消息。
- 音色样本通过 SAF 选择并保留读取授权，设置仅保存 URI；请求时读取并校验文件签名及编码大小（小于 10 MB）。
- 非流式可选 WAV、MP3、PCM16；流式固定 PCM16。PCM 是 24 kHz、16 位、单声道，不提供虚假的独立采样率选项。
- optimize_text_preview 仅为音色设计模型开放，默认关闭；开启后可能改变朗读内容，返回的最终文本在播放详情中显示。
- 音色设计/克隆的 SSE 可能在合成结束后才一次返回，不承诺实时首声。唱歌仅属于普通内置音色模型。

### MiMo ASR

- 目前公开型号为 mimo-v2.5-asr，支持单个 MP3/WAV 音频输入。
- 服务端可调参数为 asr_options.language（auto/zh/en）和 stream。
- 本地录音采样率、分段秒数属于客户端设置，不作为服务端模型参数发送。
- 不展示文档未提供的热词、时间戳、说话人或风格参数。

## 参考

- [MiniMax TTS OpenAPI（完整字段约束）](https://platform.minimax.io/docs/api-reference/speech-t2a-http.md)
- [MiMo 模型列表](https://mimo.mi.com/docs/en-US/api/model/list-models)
- [OpenAI 模型列表](https://developers.openai.com/api/reference/resources/models/methods/list/)
- [ElevenLabs 模型及 TTS 能力标记](https://elevenlabs.io/docs/api-reference/models/list)
- [MiniMax 音色查询](https://platform.minimax.io/docs/api-reference/voice-management-get)
- [MiMo TTS API](https://mimo.mi.com/docs/en-US/api/audio/tts)
- [MiMo TTS 使用说明](https://mimo.mi.com/docs/en-US/quick-start/usage-guide/audio/speech-synthesis-v2.5)
- [MiMo ASR API](https://mimo.mi.com/docs/en-US/api/audio/Speech-Recognition)
- [Qwen 实时识别流程](https://help.aliyun.com/zh/model-studio/qwen-asr-realtime-interaction-process)
- [OpenAI 实时转写](https://developers.openai.com/api/docs/guides/realtime-transcription)
- [Android 音频焦点](https://developer.android.com/media/optimize/audio-focus)
- [OpenAI Speech 及风格控制](https://developers.openai.com/api/docs/guides/text-to-speech)
- [OpenAI Speech 请求字段与格式](https://developers.openai.com/api/reference/resources/audio/subresources/speech/methods/create)
- [Gemini 语音生成及新旧代际差异](https://aistudio.google.com/docs/speech-generation.md?generate-content=true)
- [Step Speech REST API](https://platform.stepfun.com/docs/zh/api-reference/audio/create-audio)
- [Qwen 现代 HTTP TTS 参数](https://www.alibabacloud.com/help/en/model-studio/qwen-audio-tts-http-api)
- [ElevenLabs 语音标记与最佳实践](https://elevenlabs.io/docs/overview/capabilities/text-to-speech/best-practices)
- [Fish 模型能力](https://docs.fish.audio/developer-guide/models-pricing/models-overview.md)
- [Groq Orpheus 的语言与长度约束](https://console.groq.com/docs/text-to-speech/orpheus)
- [xAI TTS](https://docs.x.ai/developers/model-capabilities/audio/text-to-speech)

## 验证边界

单元测试范围包含模型切换、参数互斥、各供应商请求序列化、JSON 能力说明、工具参数校验、回退、卡片重播、流式错误、转写排序和带语音标记的文本分段。本轮 170 项 JVM 回归与 5 项手机自动化全部通过，包含 22 个明暗主题表单场景、10 类云服务的本地模拟 HTTP 链路、设备音频解码与暂停/恢复/停止、阻塞流取消，以及实际系统 TTS 的合成播放。复现方式和结果见[语音服务验证](speech-verification.md)。

真实供应商的尾句与音色表现、账号权限、弱网重试、录音中编辑和后台/耳机切换仍需各自验证。本次没有使用用户密钥发起付费语音请求；模拟服务测试不能替代真实供应商合成验证。
