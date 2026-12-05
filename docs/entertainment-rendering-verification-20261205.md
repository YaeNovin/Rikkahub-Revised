# 离线占星、星座、八字：验证记录

范围与使用格式见 [接入说明](entertainment-rendering-20261205.md)。所有出生信息均为合成样本；使用独立 Debug 包 `me.rerere.rikkahub.revised.entertainmentqa`，不读取或覆盖日常 QA / 正式版的数据。

## 本机

- 204 项受影响的渲染、预览和能力查询 JVM 回归通过，包含新时间基础、非法日期、DST 跳跃/重复、偏移校验、两种换日规则并发隔离、provider 恢复、模型工具开关、JSON 参数与源码转义。
- 48 组星盘计算样本通过：四个时刻、四种纬度、三种宫位选择；上升点额外校验赤道坐标转地平高度接近 0° 且位于东方；春分与夏至样本做黄经检查。
- 12 个星座的固定日期/种子文字可复现，不在重新绘制时变化。
- 36 组生产 HTML 浏览器检查通过：320/412/1000px、深浅色、1.0/1.4 倍字体、表格、展开、全屏缩放、拖动、复位、信息框；外部网络请求为 0。正文与背景对比度最低 14.35:1。
- 五份固定版本原始构件的 SHA-256 校验通过，合计 658,128 字节（包含 Tyme JAR 与两个 JS 发行物及相应许可证）。Android 计算使用原始 Kotlin/JVM 包及 QuickJS，浏览器使用相同固定引擎；没有打包旧星历计算库。

这些检查验证输入、几何和链路一致性，不构成天文星历全部年代精度、各派传统术数规则或起运流派的认证。

## 真机环境与流程

vivo V2301A，Android 16 / API 36，USB 调试；独立主包和自动化测试包均经过包名与签名校验后安装。自动化临时延长亮屏时间，结束恢复原有 600000ms。测试只导出本包截图、合成结果和本包崩溃片段。

四个验证流程覆盖：

1. 原生 Tyme 和 QuickJS 实际计算；1986-05-29 12:00、UTC+08 的四柱为丙寅、癸巳、癸酉、戊午；同输入重复计算一致。
2. 三个助手开关的点击、持久化、模型能力查询与禁用参数隐藏。
3. 三类卡片的 12 组主题/字号组合，4 组星盘全屏操作；浏览器与 QuickJS 的黄经相差不超过 1e-8°，八字与每日卡结果一致。
4. 实际聊天 `HighlightCodeBlock` 路径中的三种围栏、源码/预览切换和全局渲染关闭回退。

最终结果：**4/4 通过**，运行 36.099 秒；`device-final/result.json` 中 `passed=true`、`settingsRestored=true`、`crashDetected=false`。共覆盖 12 组卡片和 4 组星盘全屏；聊天额外检查预览原生高度已覆盖 DOM 自然高度，避免把首帧的暂定高度当作最终布局。保存 21 张截图，并抽查实际聊天及深色、大字体样本。

测试结束后 instrumentation 进程已退出，因此宿主 `dumpsys meminfo` 没有取得有效常驻进程快照；本轮不据此给出内存泄漏或低内存稳定性结论。独立测试 APK 保留在本机，未发布正式包。

首轮检查发现两个测试同步问题：WebView 被 Compose 复用后不会再次发出创建回调；设置的界面状态、乐观内存值和落盘数据不是同一时刻更新。测试按主题/内容建立独立 fixture，等待已保存的配置和界面一致，再用该不可变快照查询模型工具。未修改应用现有设置存储机制。

## 复现

```text
python scripts/build_qa.py :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --init-script scripts/entertainment-qa.init.gradle --offline --heap-mib 2048 --tests '*Render*' --tests '*Capabilities*' --tests '*Preview*'
node scripts/verify-entertainment-runtime.cjs
node scripts/verify-entertainment-cards.cjs
python scripts/qa_entertainment.py --serial DEVICE_SERIAL --install --apk app/build/outputs/apk/debug/app-arm64-v8a-debug.apk --test-apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python scripts/qa_entertainment.py --serial DEVICE_SERIAL
```

首次完整编译使用 2048MiB 堆、单工作进程；后续增量资源/测试编译使用 1536MiB，通过统一预算门控，无并行 Gradle 进程。没有绕过低内存保护。本轮未执行全仓 Lint、线上供应商调用或正式版发布。

本机证据保存在忽略目录 `build/entertainment-runtime/`；生产 HTML 夹具由 JVM 测试生成至 `app/build/entertainment-fixtures/`。设备结果必须以最终 `result.json` 的 `passed/settingsRestored/crashDetected` 为准；中间失败轮次不计为通过。
