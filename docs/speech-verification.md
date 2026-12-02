# 语音服务验证

## 本机回归

`speech` 模块的 JVM 测试覆盖请求字段、模型能力、元数据缓存、文本分段、SSE 收尾与解码；应用层的 `TextToSpeechToolTest`、`SpeechToolPreviewTest` 和会话能力测试覆盖 JSON 工具定义、参数校验、回放与配置快照。

```text
python scripts/build_qa.py -- :speech:testDebugUnitTest
python scripts/build_qa.py -- :common:testDebugUnitTest --tests '*RequestTest'
python scripts/build_qa.py --init-script scripts/scientific-qa.init.gradle -- :app:testReleaseUnitTest --tests '*TextToSpeechToolTest' --tests '*SpeechToolPreviewTest' --tests '*SessionCapabilities*Test' --tests '*LocalToolPrivacyPolicyTest'
```

## 独立设备测试

`SpeechServicesDeviceTest` 仅允许在 `.revised.speechqa` 包名下执行。它以内存中的设置和虚构凭据驱动真实组件，不读取现有正式包或 QA 包的会话和语音账号。

```text
python scripts/build_qa.py --init-script scripts/speech-device-qa.init.gradle -- :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class me.rerere.rikkahub.SpeechServicesDeviceTest me.rerere.rikkahub.revised.speechqa.test/androidx.test.runner.AndroidJUnitRunner
```

设备同时连接多个目标时，为 ADB 指定 `-s`；Android 多用户设备按实际需要明确 `--user`。安装文件名以构建输出的 `output-metadata.json` 为准。

测试包含：

- 11 类服务的设置页在明暗主题中的显示，及新增控件的编辑。
- 10 类云服务经过应用工具、供应商 HTTP 实现和音频响应解码的完整链路。响应由设备上的回环 HTTP 服务提供，检查实际发送的 JSON 字段及端点。
- WAV、MP3 的真实设备解码、播放，以及长文本暂停、恢复和停止。
- 首个音频片段后阻塞的 SSE 请求取消。
- 已安装 Android TTS 引擎的合成与播放；没有引擎时明确跳过。

测试记录和截图写入独立测试包私有目录 `files/speech-qa`，通过 Debug 包的 `run-as` 读取。不要将含真实请求、账号、设备标识或用户内容的日志提交到仓库。

## 验证边界

回环 HTTP 用例验证的是实际设备上的请求构造、网络处理和响应兼容性，不能证明真实供应商的音色质量、账号权限或区域可用性。真实供应商合成需要另行选择已配置账号并明确测试文本；测试失败不应自动换供应商或执行付费重试。

## 2026-12-02 验证结果

| 范围 | 结果 |
| --- | --- |
| speech JVM | 129 项通过 |
| 应用工具、回放及会话能力 JVM | 37 项通过 |
| 公共 HTTP 取消与错误传播 JVM | 4 项通过 |
| 实体手机自动化 | 5 项通过，无跳过 |
| 设置页 | 11 类服务 × 明暗主题，共 22 个场景通过 |
| 云服务协议链路 | 10 类服务通过，全部使用设备回环模拟响应 |
| 设备音频 | WAV、MP3 解码播放，长文本暂停/恢复/停止通过 |
| 系统 TTS | 实际安装引擎合成 97324 字节 WAV 并播放通过 |

阻塞 SSE 在 700 ms 超时触发取消，总耗时 704 ms；暂停、恢复及停止操作在测试的 1500 ms 断言内完成。修复了取消关闭响应体时，`Socket closed` 抢先作为网络错误传播的问题，同时验证正常的 I/O 错误仍按原错误类型与内容报告。

测试使用独立 Debug 包。原有正式版和 QA 数据未参与测试；测试期间临时调整的屏幕超时与 USB 保持唤醒设置已恢复。
