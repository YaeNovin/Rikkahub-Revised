# 工具历史恢复、网关与请求上下文验证

日期：2026-12-08。范围包括此前未做真机验证的 Sub2API 单密钥与供应商切换、TTS 工具说明去重、时间提醒、Google 流式函数配对，以及本轮错误恢复和 NewAPI / OneAPI。

## 验证环境与边界

- Windows 本机缓存工具链，单 Gradle 工作进程、Kotlin in-process。
- USB 连接 vivo V2301A（Android 16）。独立 Debug 包 `me.rerere.rikkahub.revised.speechqa`；不修改正式版或 QA 的设置与对话。
- 合成消息、合成账户、HTTP 拦截响应与手机本地 loopback 服务；不使用真实供应商密钥或付费模型。
- 本轮不验证第三方控制台真实命中率，不将合成的 cached usage 视为真实缓存收益。

## 本机回归

AI 652 项、应用 1,584 项、语音 129 项，共 2,365 项 JVM 测试通过，0 失败、0 错误、0 跳过。主代码及单元测试编译通过。

初轮应用完整编译因手动指定的 1536 MiB Gradle 堆不足触发 GC thrashing；后续按机器余量提升为 2560 MiB，仍保持一个工作进程；本机回归日志为 `build/reports/qa-build/20261208-124501/attempt-1.log`。本轮没有执行完整 Android Lint，不将单元测试结果等同于 Lint 通过。

## 真机项目

入口：`app/src/androidTest/java/me/rerere/rikkahub/GatewayContextDeviceTest.kt`。

| 项目 | 范围 |
| --- | --- |
| 原生错误恢复 | 400 配对错误后恢复，再发送下一轮；旧会话不变；新消息合法重用旧调用 ID 时保留其原生调用 |
| 流式工具配对 | 缺 ID 分片合并，签名保留，下一请求结果 ID 与调用 ID 一致 |
| 兼容协议恢复 | OpenAI Chat / Responses 中的 Gemini 错误后恢复及继续对话 |
| 三类余额 | Sub2API / NewAPI / OneAPI，额度与鉴权错误 |
| 本地真实 HTTP | 手机 loopback Base URL 自动识别、无密钥公共探测、带密钥余额查询 |
| 供应商与缓存 | A → B → A 状态隔离、稳定亲和头、缓存 usage 解析 |
| 大附件账号隔离 | 9 MiB 合成音频，A → A → B → A 四次请求共两次上传，文件 URI 不跨账号复用 |
| 时间提醒 | 时区变化、序列化、追加回合的历史前缀稳定性与消息身份 |
| TTS 说明去重 | Google / Interactions / Chat / Responses / Claude，普通与流式共 10 种请求 |
| 配置界面 | 明亮、深色，网关选择与固定余额接口说明 |

最终 10 项测试全部通过，`OK (10 tests)`，耗时 20.094 秒。日志：`build/reports/gateway-device-20261208/instrumentation-final-scoped.txt`。覆盖五种协议的 TTS 普通/流式请求共 10 条；大附件 4 次生成请求共 2 次上传，A、B 各用自己的文件 URI。手机本地 HTTP 测试执行 3 条实际套接字请求（Sub2API 特征未匹配、公开状态匹配、推理密钥余额查询）。

首轮 7/9 通过；两项失败来自测试宿主未提供 LocalToaster 及签名断言误用了字段名。修正测试后 9/9 通过，再补充大附件测试，10/10 通过。收尾发现恢复记录需按消息隔离，防止新回合重用调用 ID 被当作旧记录；补齐后 AI 652 项回归及 10 项真机再次全部通过。没有将测试代码问题记录为生产应用缺陷。

明亮和深色截图 `balance-light.png`、`balance-dark.png` 已查看，文字与说明均可见。独立包正常冷启动，ADB 报告 3,767 ms（仅一次启动观测，不是性能基准），聊天输入界面正常。最终独立进程日志中未发现 FATAL EXCEPTION；exit-info 确认最后退出原因为 `due to finished inst`，是自动化测试结束后的正常停止。

测试产物保存在忽略目录 `build/reports/gateway-device-20261208/`。最后一次按消息隔离修正后的 AI 回归、主包及测试 APK 构建日志为 `build/reports/qa-build/20261208-130812/attempt-1.log`；应用与语音完整回归日志见上文。旧自动化测试 APK 的签名与本轮不同，仅卸载并重装 `.revised.speechqa.test`；用户正式版、QA 包未卸载或清数据。

结束时恢复并读回确认：`screen_off_timeout=600000`、`stay_on_while_plugged_in=0`。时区切换仅发生在测试进程的 Java 默认时区中，并在 finally 中恢复，未修改手机系统时区。

## 对照说明

功能行为与服务端配置限制见[工具历史恢复](tool-history-recovery.md)、[NewAPI / OneAPI](newapi-oneapi-gateway.md)、[Sub2API](sub2api-gateway.md)。
