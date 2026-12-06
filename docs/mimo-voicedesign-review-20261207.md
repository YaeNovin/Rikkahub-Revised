# MiMo-V2.5-TTS-VoiceDesign：现状与后续方向

2026-12-07。通过 AnySearch 与 Tavily 交叉检索，并读取小米官方使用指南及 API 文档；结合当前语音实现讨论，不在本轮修改语音模型逻辑，也未进行付费语音生成或音质评测。

## 模型定位

`mimo-v2.5-tts-voicedesign` 使用自然语言描述声音，再将指定正文合成为这一声音，不需要参考音频。它和普通 `mimo-v2.5-tts` 的预置音色、`mimo-v2.5-tts-voiceclone` 的样本克隆是三条不同路径。

官方确认：

- `user` 消息必填，描述音色；`assistant` 消息是需要朗读的正文，两者不能反置。
- 音色描述可包含年龄、音质、口音、节奏、情绪、人物和场景，中英文均可。推荐 1–4 句话，避免互相冲突的特征或混响、EQ 等后期处理要求。
- **不支持 `audio.voice`、预置音色、声音克隆和唱歌模式**。不能给它自动附加 `mimo_default`。
- `audio.optimize_text_preview` 可选，默认 false。true 会润色正文，省略正文时还可能生成适合该音色的试听文本；这不适合默认的逐字朗读。
- 支持 `wav/mp3/pcm/pcm16`；`pcm` 与 `pcm16` 同义。流式使用 PCM16，官方例子为 24 kHz、单声道 PCM16LE。
- 使用同一 `/v1/chat/completions`；`api-key` 或 Bearer 鉴权选择一种即可，不要求同时传两个密钥头。
- 当前指南明确其低延迟流式功能尚未上线：兼容流式可能在推理完成后一次返回，不能以 `stream=true` 承诺边生成边播。

最小的忠实朗读请求：

```json
{
  "model": "mimo-v2.5-tts-voicedesign",
  "messages": [
    {"role": "user", "content": "成熟女声，温暖清晰，普通话，节奏舒缓自然。"},
    {"role": "assistant", "content": "夜色渐深，我们明天再继续这个故事。"}
  ],
  "audio": {"format": "wav", "optimize_text_preview": false},
  "stream": false
}
```

## 项目已经接入的部分

这不是尚未适配的新型号，现有代码已经提供：

| 环节 | 当前实现 |
| --- | --- |
| 型号识别 | `SpeechModels.miMoTts` 包含三个 v2.5 TTS 型号；VoiceDesign 对应 `SpeechVoiceInput.DESCRIPTION` |
| 设置入口 | 语音服务的 MiMo 配置可选择该型号，显示“音色设计”、独立风格、格式和优化朗读文本开关 |
| 请求结构 | 音色描述与风格合并到 `user`，朗读正文放在 `assistant`；VoiceDesign 不发送 `audio.voice` |
| 参数保护 | 音色描述必填；不支持的音色／样本／润色字段随型号归一化，PCM 别名统一为 PCM16 |
| 播放 | 非流式音频解码和流式 PCM 处理；校验空音频、提前断流及结束原因 |
| 润色回传 | `final_text_preview` 解析为 `spoken_text`，可区分实际朗读文本与原文 |
| 模型工具契约 | 按当前型号暴露可用表达方式，普通 MiMo 可唱歌，VoiceDesign 不开放唱歌 |

来源：[能力表](../speech/src/main/java/me/rerere/tts/provider/SpeechCapabilities.kt)、[设置](../app/src/main/java/me/rerere/rikkahub/ui/pages/setting/components/SpeechCapabilityOptions.kt)、[请求构造](../speech/src/main/java/me/rerere/tts/provider/SpeechRequests.kt)、[工具请求](../speech/src/main/java/me/rerere/tts/provider/SpeechToolRequests.kt)、[播放适配](../speech/src/main/java/me/rerere/tts/provider/providers/MiMoTTSProvider.kt)。

## 建议的扩展顺序

1. **先做可保存的音色描述预设。** 保存描述、默认风格、语言偏好和试听结果；将它称为本地预设，不伪造服务端 `voice_id`。本轮读取的官方接口没有证明存在可创建永久音色 ID 或锁定声音的入口。
2. **区分稳定音色与本次表达。** 用户决定基本音色，模型按工具契约调整本次语气、节奏和场景；不让一次对话覆盖全局音色，不把音色描述写入朗读正文。
3. **加入独立试听模式。** 固定试听文本便于比较音色。允许用户明确选择“生成试听台词／润色”，日常消息朗读默认保持原文，避免模型改写正文后读出不同内容。
4. **长文分段保持描述一致。** 同一朗读会话使用固定描述和配置快照，改变语气时仍保留基本人物特征；取消后停止播放和后续提交。描述相同不保证服务端每次生成音色完全相同，需做跨段听感评测。
5. **缓存成品音频。** 缓存键区分账号／端点、型号、正文、完整音色描述、风格、格式和润色选项；只复用完整成功结果，不能用本地缓存宣称服务端缓存命中。
6. **显示真实生成状态。** 对 VoiceDesign 采用“合成中→可播放”反馈，独立测量等待时间，避免将兼容流式的一次性返回表现成低延迟播放。

暂不建议新增“固定情绪枚举”或虚构数值音色参数。该模型的主要控制面是自然语言，工具侧可以用 JSON 把正文、描述与表达要求分开，但供应商请求仍应使用其文档规定的 `messages/audio` 结构。

## 需要补的实际验证

- 相同描述在多次生成、长文分段中的声音一致性；中文、日语和混合外文的实际效果分别评估，不能从描述可用语言推断全部合成语言质量。
- 非流式与兼容流式的首声时间、耗时、内存及取消延迟。
- 润色开启时 `final_text_preview` 的完整性、分片合并和对应 UI 是否清楚展示。
- 音色描述与临时表达发生冲突时的实际遵循程度；必要时由应用先合成一段简短、无冲突的描述。
- 多段提交的价格与限流、失败后重试是否产生重复计费；没有明确重试安全依据时不自动重提已提交请求。

## 官方资料

- [语音合成使用指南](https://mimo.mi.com/docs/zh-CN/quick-start/usage-guide/audio/speech-synthesis-v2.5)
- [TTS API 请求与响应](https://mimo.mi.com/docs/en-US/api/audio/tts-post)
- [VoiceDesign 模型介绍](https://mimo.mi.com/models/en-US/mimo-v2.5-tts-voicedesign)

搜索摘要对鉴权、正文是否必填和流式能力容易省略条件；本文采用正文的具体限制，不将普通 TTS 的低延迟能力推广到 VoiceDesign。
