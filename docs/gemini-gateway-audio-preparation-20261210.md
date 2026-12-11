# 非 Google 协议的 Gemini 音频上传准备

后续状态（2026-12-11）：Sub2API 的 Chat / Responses 音频已完成客户端接入和离线真机验证，采用已复核的文件输入转换链，详见 [Sub2API Gemini 音频](sub2api-gemini-audio.md)。以下保留 12 月 10 日准备阶段的结论。

日期：2026-12-10。本轮仅建立契约、样例和验收条件；没有新增附件入口、自动启用网关或修改现有媒体发送策略。已有显式选择的 Responses 媒体扩展仍按原规则运行。

## 核对结果

| 服务 / 路径 | 已有证据 | 本轮结论 |
| --- | --- | --- |
| Google 官方 OpenAI Chat Completions | [官方兼容文档](https://ai.google.dev/gemini-api/docs/openai#audio-understanding) 使用 `input_audio: {data, format: "wav"}`，正文为 Base64，不是转写文本 | 可作为下一阶段优先支持的明确契约；本轮不开放 |
| New API Responses → Gemini | 固定提交 `57345547be11b8cc0d58252622d7319545fc6fdd` 的转换器显式处理 `input_audio`，解析 MIME 后写为 Gemini `inlineData` | 存在源码支持，但仍需站点版本、渠道和大小限制验证，不能按域名猜测 |
| Sub2API Chat / Responses → Gemini | [前次固定快照复核](gateway-media-context-review-20261208.md) 的转换链未证实 `input_audio` 支持；此次检索中 Grok 的相关测试不能证明 Gemini 通道支持 | 维持未验证，不启用；不能把音频偷偷改成 `input_file` 来绕过缺失能力 |
| Google Files / 聚合平台 Files | 文件 ID、URI 和权限归属不同，聚合平台的 Files 路由不保证实现 | 不跨账号、供应商或协议复用，不把文件 URI 当作音频字节 |

New API 精确来源：[音频转换](https://github.com/QuantumNous/new-api/blob/57345547be11b8cc0d58252622d7319545fc6fdd/relaykit/relayconvert/internal/oai_responses/to_gemini_chat_req.go)、[文件来源与格式解析](https://github.com/QuantumNous/new-api/blob/57345547be11b8cc0d58252622d7319545fc6fdd/relaykit/relayconvert/internal/oai_responses/req_helpers.go)。`format` 会影响推导的 MIME；支持一个音频分支不等于支持所有容器。工具结果中的音频还有独立限制，不能直接套用用户附件路径。

## 待接入契约

- 能力维度：实际供应商、Base URL、账号、网关框架及版本、渠道、协议、模型、MIME/容器；状态区分已验证、不支持和未知。模型具有原生多模态能力不构成网关支持证明。
- Google 兼容 Chat 样例：`messages[].content[] = {"type":"input_audio","input_audio":{"data":"<base64>","format":"wav"}}`。Responses 使用 `input[].content[]`，不能混用两种外层结构。
- 先以原始 WAV / MP3 合成样本验证，不预先转码；只在已确认需要转换时提供用户可见的回退。扩展其他容器须同时验证客户端 MIME、网关 MIME 和模型支持。
- 沿用已有 Responses 的单请求 14 MiB 媒体原始字节 / 20 MiB 编码请求预算作为保守起点，统计全部历史和本轮附件及 Base64 膨胀；这是应用预算，不是厂商承诺。
- 历史音频需要明确重放/保留策略与费用提示，不因滑动或预览重复上传。缓存键基于文件内容及实际端点、凭据、模型；不加入每回合变化的值破坏前缀稳定性。
- 日志只记 MIME、字节量、数量、协议和失败阶段，不记录 Base64、密钥或可复用文件令牌。媒体源变化、文件消失、读取取消、越界须在发送前终止。
- 400/415 明确提示该渠道不支持；413 提示缩小附件；401/403/429 沿用鉴权和限流处理。禁止用重复付费请求猜测格式、跨账号回退或静默丢弃音频。

## 下一阶段验收

1. 在固定版本的本地网关验证 WAV/MP3 → Gemini `inlineData` 的字节和 MIME 不变；测试 Chat 与 Responses 的不同外层结构。
2. 覆盖文本+音频、纯音频、多音频、历史重放、工具结果、流式/非流式、停止取消、模型和供应商切换。
3. 验证损坏 Base64、空文件、MIME 不符、总量越界、未实现 Files、渠道静默丢附件等失败场景。
4. 经授权在真实站点确认模型听到音频并观察计费；离线结构测试不能替代真实上游验证。

本轮复用 `ResponsesMediaTest` 验证原字节、格式、预算、取消和路由边界；音频能力入口保持原状。
