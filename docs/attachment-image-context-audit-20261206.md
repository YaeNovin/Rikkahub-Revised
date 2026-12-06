# 附件上下文复核：约 10 MB 图片与多图历史

审查日期：2026-12-06。以当前工作区为准，HEAD 为 `b270e751fbc80cf15e9c21b0b336186fe2718bb0`，包括此前尚未提交的工具、图片生成和参数链路修改。本轮增加受控审查测试和本文，应用发送策略未改动。

承接[历史消息与附件上下文审查](conversation-request-context-audit-20261129.md)，重点补查图片导入后的体积变化、多个历史附件、当前轮工具续跑、嵌套工具媒体及上下文计数。以下供应商差异为本地适配器行为，不代表已实测服务端传输量、计费或限额。

## 关键结论

**约 10 MB 的相册原图不一定按“大历史图片”被省略。判断依据是应用导入后保存的附件大小。**

静态图片原文件达到 10 MiB（10,485,760 字节）时，导入会尝试降采样并以 JPEG 质量 86 保存，最长边目标 4096、像素数目标不超过 1200 万；GIF 不走这条优化路径。优化失败则复制原文件。没有固定的压缩后字节目标，所以不能保证导入后小于 8 MiB。

历史媒体规则则以 **8 MiB** 为界：达到阈值的顶层历史图片转为占位文本，低于阈值继续发送。因而可能出现原图更大、优化后反而在更多历史轮次中持续保留的情况。十进制 10 MB 约为 9.54 MiB，尚未达到 10 MiB 导入优化门槛，但已超过 8 MiB 历史门槛。

来源：[FilesManager.kt](../app/src/main/java/me/rerere/rikkahub/data/files/FilesManager.kt#L166)、[ImageUtils.kt](../app/src/main/java/me/rerere/rikkahub/utils/ImageUtils.kt#L112)、[RequestMediaPolicy.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestMediaPolicy.kt#L9)。

## 多图场景的实际行为

| 场景 | 当前结果 | 影响 |
| --- | --- | --- |
| 10 张历史图片，应用内每张仍为 10 MiB | 10 张均转为占位文本 | 后续只能依据先前文字分析，不能自动重新看原图 |
| 原图 10 MiB，导入后附件为 2 MiB | 按 2 MiB 保留 | 2 MiB 是受控场景，不是实测压缩率；说明策略读取的是保存后的文件 |
| 12 张历史图片，每张 7 MiB | 全部保留，文件合计 84 MiB | 没有总字节数、图片数或历史轮数预算 |
| 当前轮上传 2 张各 10 MiB 图片 | 两张均保留；同轮工具续跑也继续保留 | 本地缓存和上传引用可能复用，但图片仍可参与每次模型输入 |
| 同一张图片在当前消息重复出现 | 不去重 | 编码缓存不等于请求内容去重 |
| 工具结果内的 10 MiB 图片 | 通用策略不递归裁剪 | 工作区图片、视觉模型的历史显式看图结果仍可带图 |
| 远程 URL、无法查到长度的 content URI | 大小最终按 0 处理并保留 | 未知大小不是单独的预算状态 |
| 用户当前图片之后追加合成 USER 注入 | 真实用户图片可能被当作历史省略 | 当前轮判定依赖转换后的最后一条 USER |
| 手动选中的消息范围完全没有 USER | 普通图片均走保留分支 | 与有 USER 的同样内容行为不同 |

通用裁剪只检查 `message.parts`，不会递归进入 `Tool.output`。已有生成图片工具会将自动生成和状态回传的图片替换成文本，而显式 `inspect_generated_image` 对视觉模型保留图片；这两条路径不能混同。

来源：[历史裁剪](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestMediaPolicy.kt#L15)、[生成图片请求副本](../app/src/main/java/me/rerere/rikkahub/data/ai/ImageToolContext.kt)、[转换后裁剪位置](../app/src/main/java/me/rerere/rikkahub/data/ai/GenerationHandler.kt#L801)。

## 传输量、上下文与内存

### 体积不能直接换算为视觉 Token

当前本地估算每张图片固定为 1,024 Token，不读取其尺寸、细节档位、图片字节量或供应商视觉切片规则。实际请求快照会在裁剪后统计，供应商返回的总输入量可以校准总量，但图片分类的本地估算仍不精确。自动压缩规划也不是图片字节预算，不能依靠它阻止多图请求过大。

来源：[RollingContext.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/context/RollingContext.kt)、[RequestContextAccounting.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/context/RequestContextAccounting.kt)。

### Base64 与编码缓存

以下是假设每张**最终需要内联的二进制**为给定大小时，仅 Base64 部分的数学量，不是实测网络流量或进程内存：

| 图片组合 | 二进制合计 | Base64 合计约值 |
| --- | --- | --- |
| 1 × 10 MiB | 10 MiB | 13.33 MiB |
| 3 × 10 MiB | 30 MiB | 40 MiB |
| 10 × 10 MiB | 100 MiB | 133.33 MiB |
| 12 × 7 MiB | 84 MiB | 112 MiB |

本地普通图片在编码时会再次采样、转 JPEG，因此编码后大小可能改变；GIF 与已有 data URL 不走相同的静态图压缩流程。不能将上述数值直接套用到每张相册 JPEG。

编码缓存单项上限为 8 Mi 个 Base64 字符，总预算为 24 Mi 个字符；按字符数计权，并非完整进程堆预算。GIF 不进入该缓存。缓存命中仍会把对应 data URL 放入新请求，不会因“本地已缓存”而自动只传引用。

静态图编码的采样目标为 1600 万像素；ARGB_8888 位图若达到该像素数，单张像素缓冲约 61 MiB。方向校正可能再创建位图，随后还有 Base64 缓冲、JSON 字符串及网络请求字节副本。图片处理一般逐项进行，不能将所有图片的位图开销直接相加作为实测峰值，但最终请求可同时保留多张编码结果。本轮没有测量 Android PSS 或实际堆峰值。

来源：[FileEncoder.kt](../ai/src/main/java/me/rerere/ai/util/FileEncoder.kt)、[Responses 请求体构造](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ResponseAPI.kt#L249)。

### 协议与复用边界

| 协议 | 保留图片的通常发送方式 | 多轮复用边界 |
| --- | --- | --- |
| OpenAI Chat Completions / Responses | 本地图编码进 data URL；远程图以 URL 交给端点 | 普通图片路径重新构造历史内容；本地编码缓存不减少线上图片内容 |
| Google GenerateContent 官方非 Vertex 端点 | 符合条件的本地大媒体尝试 Files API，使用 `fileData` | 进程内文件引用可复用；不等同于模型上下文缓存命中，失败会回退 inline |
| Google 兼容端点 | 未满足官方 Files API 条件时使用 inline | 不能假定第三方路由也能获得官方文件上传复用 |
| Google 远程图片 | 应用下载后内联；同次调用按 URL 去重，总下载预算 20 MiB | 下一次模型请求重新准备；历史未知大小 URL 不会由上游裁剪提前拦住 |
| Claude Messages | 本地图 Base64，远程图 URL | 每次重建内容块；供应商 Prompt Cache 属于另外的复用机制 |

Google 大文件上传候选只遍历顶层媒体，嵌套工具图片也不能自动获得同样的上传引用优化。Responses 的 20 MiB 请求检查目前由音视频附件触发，不能视为纯图片请求的统一总量限制。请求日志对超过正文预算的已知大请求体直接省略捕获，日志体积限制也不等于发送限制。

来源：[Google 上传与资格判断](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleProvider.kt#L1168)、[远程图准备](../ai/src/main/java/me/rerere/ai/provider/providers/google/GoogleRemoteMedia.kt)、[Chat Completions 图片](../ai/src/main/java/me/rerere/ai/provider/providers/openai/ChatCompletionsAPI.kt#L977)、[Claude 图片](../ai/src/main/java/me/rerere/ai/provider/providers/claude/ClaudeProvider.kt#L894)、[请求日志边界](../app/src/main/java/me/rerere/rikkahub/data/ai/RequestLoggingInterceptor.kt#L237)。

## 后续修正顺序

1. **先统一附件选择。** 在输入转换之前固定真实用户消息 ID；统一处理顶层与工具结果媒体，保持工具调用配对及供应商元数据。当前裁剪没有“已成功读取”标记，不能把“属于上一轮”当作模型一定处理成功。
2. **同时保证上下文可恢复。** 为附件建立稳定 ID、简短分析记录和受当前分支约束的按需重读入口。用户说“比较前几张图”时，应能精确选择，而不是只剩没有编号的占位说明。
3. **增加多维预算和保留方式。** 组合最近 N 轮、图片数、实际编码字节、供应商限制及显式固定保留。完整多轮视觉上下文仍有用途，不应无条件裁掉所有历史图片；预算不足要有明确反馈。
4. **让 OCR、文档和编码共用本次计划。** OCR 目前先于媒体裁剪执行，非视觉模型可能先识别旧大图；缓存未命中时还会调用 OCR 模型。文档全文也仍按历史展开。应先选附件，再生成 OCR／文档片段及供应商媒体输入。
5. **补足发送清单与资源证据。** 分别记录原始导入大小、保存后大小、编码后大小、发送媒体数、排除理由、上传引用及 Token 用量；对纯图片请求增加最终体积预检。后续在设备上测 1/3/10 张图的编码时延、峰值 PSS、GC、工具续跑和中断恢复。

## 本机验证

使用真实媒体策略与上下文统计函数。稀疏临时文件只用于验证 7/10/20 MiB 文件大小判定；data URL 测试使用合成 Base64 字符串。这些样本不是可解码的真实照片，未用于评估图片质量或 Android Bitmap 压缩率，也未向任何供应商发送。

- 新增 [RequestMediaHistoryAuditTest](../app/src/test/java/me/rerere/rikkahub/data/ai/RequestMediaHistoryAuditTest.kt)：11 项。
- 原有 [RequestMediaPolicyTest](../app/src/test/java/me/rerere/rikkahub/data/ai/RequestMediaPolicyTest.kt)：2 项。
- 合计 13 项，失败、错误、跳过均为 0。测试包含对当前缺口的行为记录，不表示这些缺口已修复。
- 命令：`python scripts/build_qa.py :app:testDebugUnitTest --tests "me.rerere.rikkahub.data.ai.RequestMedia*" --offline --heap-mib 2048`。
- 结果：`BUILD SUCCESSFUL`，日志 `build/reports/qa-build/20261206-193357/attempt-1.log`。

本轮未操作私人对话、未安装测试包、未进行真机内存测试。
