# Sub2API Gemini 音频输入

日期：2026-12-11。Android 已接入 OpenAI Chat Completions 与 Responses 两条路径，默认发送原始音频字节；本次不扩展其他聚合框架的音频或 Sub2API 视频输入。

## 使用

选择 Gemini 聊天模型，在附件菜单中选择音频。供应商的“网关框架”可以设为 Sub2API，或由自动模式识别。自动识别只在打开附件菜单、导入或原有发送准备阶段发生，使用已有只读识别接口及缓存，不随消息渲染、滑动或预览发起请求。

供应商配置中的旧“Gemini 音视频输入（Responses）”选择项已移除。旧备份字段保留解码兼容；新 Sub2API 音频路径按实际网关和模型能力判断，不依赖该字段。

“Gemini 音频预处理”位于常规设置，默认关闭，仅影响新添加且已识别为 Sub2API Gemini 链路的音频：

- 关闭：复制保存原文件，校验容器和预算，直接做 Base64 传输编码。不转写、不改变采样率、声道或媒体编码。
- 开启：通过设备的 MediaExtractor / MediaCodec 解码，取音轨并转换为 16 kHz、单声道、16-bit PCM WAV；界面附件名称改为 `.wav`。这是媒体转码，需要重新添加已有附件后才生效，不修改用户原文件。
- 预处理流式读写，不保留整段 PCM 内存；原始导入上限 64 MiB、处理最多 60 秒，转换后仍受附件总预算约束。解码能力取决于设备，失败会提示，不会改后缀冒充 WAV 或静默转回原文件发送。

## 为什么使用文件输入

核对 Sub2API 主分支快照 **`741c287a78c0d70dbfeaed0c7d2ee7a84f962495`** 后确认：

1. Chat 转 Responses 仅转换文字、图片和 `file`，会跳过 `input_audio`。
2. Responses 的 `input_file.file_data` data URL 会保留 MIME 和 Base64，转换成 document。
3. Gemini 和 Antigravity 的 document 转换都将此 base64 内容写入 Gemini `inlineData`，不做文本提取或改成图片。

因此这是显式的 **Sub2API 文件输入适配**，不是把音频伪装为 `image_url`，也不冒称 OpenAI 官方 Responses 的通用音频协议。

Chat Completions：

```json
{
  "model": "gemini-4-carbon",
  "messages": [{"role": "user", "content": [
    {"type": "text", "text": "描述这段音频"},
    {"type": "file", "file": {
      "filename": "audio.wav",
      "file_data": "data:audio/wav;base64,<原始音频字节>"
    }}
  ]}]
}
```

Responses：

```json
{
  "model": "gemini-4-carbon",
  "input": [{"role": "user", "content": [
    {"type": "input_text", "text": "描述这段音频"},
    {"type": "input_file", "filename": "audio.wav", "file_data": "data:audio/wav;base64,<原始音频字节>"}
  ]}]
}
```

[上游 #7861](https://github.com/Wei-Shaw/sub2api/pull/7861) 在本轮核对时仍为开放状态，未合并；不能将其 `input_audio` 修复当作当前主分支或已部署站点的能力。

精确源码：[Chat 文件转换](https://github.com/Wei-Shaw/sub2api/blob/741c287a78c0d70dbfeaed0c7d2ee7a84f962495/backend/internal/pkg/apicompat/chatcompletions_to_responses.go#L449)、[Responses 文件转换](https://github.com/Wei-Shaw/sub2api/blob/741c287a78c0d70dbfeaed0c7d2ee7a84f962495/backend/internal/pkg/apicompat/responses_to_anthropic_request.go#L606)、[Gemini document 转换](https://github.com/Wei-Shaw/sub2api/blob/741c287a78c0d70dbfeaed0c7d2ee7a84f962495/backend/internal/service/gemini_messages_compat_service.go)、[Antigravity document 转换](https://github.com/Wei-Shaw/sub2api/blob/741c287a78c0d70dbfeaed0c7d2ee7a84f962495/backend/internal/pkg/antigravity/request_transformer.go#L611)。

## 原样上传边界

Gemini 原生可以理解音频，不要求应用先做 ASR 转写、重采样或声道转换。但模型、网关转换、容器和请求大小四个条件必须同时成立，模型的能力不能替代网关支持。

| 条件 | 本次处理 |
| --- | --- |
| 模型 | Gemini 音频理解聊天模型；不扩大至 1.0、TTS、Live、图片、Embedding、Robotics 等专用型号。名称别名和模型独立供应商覆盖沿用现有识别策略。 |
| 网关 | 已选择或识别为 Sub2API，实际分组应路由至 Gemini / Antigravity。不能从框架名保证管理员的模型映射或任意分叉都支持音频。 |
| 容器 | WAV、MP3/MPEG、AIFF、AAC（ADTS）、OGG、FLAC、M4A、Ogg Opus、音频 WebM。原始字节不变，按协议规范化 MIME；M4A 使用 `audio/m4a`。 |
| 文件头 | 校验容器特征，发现 MIME / 后缀不符则拒绝；这不等于完整解码验证，损坏的音频内容仍可能由上游拒绝。 |
| 原始 PCM | L16、ALAW、MULAW 等需要采样率、声道等额外契约，本次不因 Google 支持相关 MIME 就自动放开。设备能解码的文件可显式预处理；没有这些参数的裸流不猜测。 |
| 字节预算 | 所有进入本次请求的历史和当前音频合计最多 14 MiB；最终 UTF-8 JSON（含 Base64、系统提示、正文、图片和工具）最多 20 MiB。14 / 20 MiB 是应用保守预算，不是所有站点的承诺。 |
| 时长与上下文 | 仍受所选型号上下文、Google 音频时长及站点限制约束；文件小不等于 Token 消耗低。 |
| 来源 | 本地托管附件或已有 data URL。不下载任意远程音频，不上传到未经确认的 Files 服务，不跨供应商复用 Google Files URI / file_id。 |
| 角色与视频 | 本次只接受用户音频，拒绝该路径不支持的视频及其他角色的音频，不静默丢弃附件。MIDI 继续走原有文档处理。 |

Google 依据：[音频理解与格式/大小限制](https://aistudio.google.com/docs/audio?generate-content=true)、[OpenAI 兼容音频](https://aistudio.google.com/docs/openai#audio-understanding)。Google 官方兼容接口中的 `input_audio` 并不能证明 Sub2API 同名路径会正确转换。

## 上下文、停止与日志

- 应用现有上下文选取后，编码器对实际要发送的完整历史统一校验。历史音频仍可能随上下文重发并计费；没有新增“只上传一次即免后续媒体费用”的假设。
- 新增字段仅为本地设置，模型不能开启预处理，也不会收到此开关参数。编码沿用稳定会话与工具顺序策略。
- 导入/转换失败或取消会回滚本批托管文件及临时文件；读取与编码检查协程取消。
- 纯音频可以作为非空草稿发送；导入/转换期间显示进度并可取消，普通发送和生图发送会等待附件处理完成。正在回答时的停止按钮保持可用。
- 格式不支持、文件丢失、MIME 不符或超预算会在模型请求前失败。不会重复付费请求猜测格式，不跨渠道回退，不把音频替换为空文字继续请求。
- 请求日志继续遮蔽 `file_data`，不记录音频 Base64；示例通用文件名不含用户原文件名。

## 验证

本轮分阶段完成 AI 690 项、应用 1,642 项，共 **2,332 项 JVM 测试**，无失败、错误或跳过；新增 17 项专项测试，覆盖两条协议、流式/非流式、原字节与 MIME、预算、取消、旧设置解码、PCM 重采样、日志脱敏及纯音频草稿。最终 Debug 构建通过，最后构建记录为 `build/reports/qa-build/20261211-134757/attempt-1.log`。

USB 真机 vivo V2301A（Android 16）使用签名匹配的独立 Debug 包完成 **8 项离线合成音频检查**：

- 48 kHz 立体声 WAV → 16 kHz 单声道 PCM WAV；原文件不变。
- 设备 AAC/M4A 解码 → 有大小限制的 PCM WAV；检查输出格式、时长和非零音频能量。
- 原始 WAV、原始 M4A、预处理 WAV 分别通过 Chat 和 Responses 构造真实请求体，与文件字节逐一对照。

最终包已覆盖安装并复跑以上 8 项，全部通过；亮屏超时已恢复。证据位于不入库的 `build/gemini-sub2api-audio-20261211/`，自动化脚本为 `scripts/qa_sub2api_audio.py`。

客户端传输、设备解码和上游源码复核均已完成，但没有向真实供应商发送音频、调用付费模型或验证实际计费。合成响应不能证明某个部署站点的分组映射正确、模型确实理解了音频；此项仍需有权限的真实站点联调。完整 Lint 未在本轮重跑。
