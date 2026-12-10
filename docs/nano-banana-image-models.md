# Nano Banana 2.1 / 3

核对日期：2026-12-10。

| 模型 | 分辨率 | 思考等级 | 背景 | 参考图 |
| --- | --- | --- | --- | --- |
| Google `gemini-nano-banana-2.1` | 1K / 2K / 4K | minimal / medium / high | 无独立选项 | 最多 14 张 |
| Google `gemini-nano-banana-3` | 1K / 2K / 4K / 8K | minimal / medium / high | AUTO / OPAQUE / TRANSPARENT | 最多 14 张 |
| 灵刻 `banana-2.1` / `banana-2.1-token` 媒体接口 | 1K / 2K / 4K | minimal / high | 无独立选项 | 最多 14 张 |
|  部分供应商`banana-3` / `banana-3-token` 媒体接口 | 1K / 2K / 4K / 8K | minimal / medium / high | AUTO / OPAQUE / TRANSPARENT | 最多 14 张 |

均提供 14 种固定比例，不开放自由像素尺寸。模型请求 ID 原样发送；名称识别只用于能力和选项。官方两款模型的输入窗口为 131,072；不把图像模型当作普通音频聊天模型。

Google 原生使用 `generationConfig.imageConfig`、`thinkingConfig` 和搜索工具，支持网页与图片搜索；透明背景使用原生背景选项。分层、分割、蒙版和专用放大任务没有新增独立操作入口；可依文档自行配置，不宣称应用已完成这些专用工作流。

灵刻已知主机 `api.lk888.ai` / `api.lk666.ai` 自动采用 `/media/generate`；显式图片路径优先，其他供应商路径不变。请求封装为 `model`、`prompt`、`params`，参数映射到 `aspectRatio`、`imageSize`、`thinkingLevel`、`background`、`web_search`、`images`、`n`。每次一张；不发送 GPT 专有 `version`。2.1 不提供背景和 medium；媒体接口没有经确认的独立图片搜索字段。

新 Banana 任务查询 `/media/status?task_id=...`，旧 GPT Image 仍走原有状态接口。超时不自动重复提交付费任务；停止取消客户端等待，不能保证供应商取消已提交任务。参考图每张不超过 10 MB、合计不超过 30 MB，请求体不超过 50 MB。生成结果下载不向图片 CDN 转发供应商密钥。

配置页和聊天工具发现共用模型能力约束。供应商原生 Google 协议路径仍可使用；文档中的 `response_format=url` 没有自动开启。

来源：[Google 2.1](https://aistudio.google.com/docs/models/gemini-nano-banana-2.1.md)、[Google 3](https://aistudio.google.com/docs/models/gemini-nano-banana-3.md)、[原生生成参数](https://ai.google.dev/gemini-api/docs/image-generation?generate-content=true)、[灵刻 2.1](https://yk.lk666.ai/apidoc#model/banana-2.1)、[灵刻 3](https://yk.lk666.ai/apidoc#model/banana-3)。供应商页面为动态文档，须读取对应模型页，不能使用忽略 URL 片段后得到的默认豆包说明。
