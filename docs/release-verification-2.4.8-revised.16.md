# 2.4.8-revised.16 验证记录

2026-12-02。正式包名 `me.rerere.rikkahub.revised`，版本 `2.4.8-revised.16`，版本码 192。[双语发行说明](release-notes-2.4.8-revised.16.md)。

## 源码与正式构建

从 `7c199b8ed921352154650c528aa7dad9d954fea6` 导出独立源码，生产代码仅追加 `.16 / 192` 版本变更；本次发布提交另更新 README、修改声明和发布文档。Material Color Utilities 子模块固定为 `6fd88eb3e95ba1d457842e2a2bf847d06b3a018a`。Desktop、Three.js 实验配置及资源未进入发布源码和安装包，原目录的实验改动保留。

复用本机统一 Gradle、JDK、Android SDK、AAPT2 与缓存，离线运行 `:app:assembleRelease`：**BUILD SUCCESSFUL，18 分 50 秒，344 项任务全部执行**。Web 前端从本次源码重新构建，无依赖下载。

- Kotlin 编译、R8、资源优化、模块关键 Lint 与 `:app:lintVitalRelease` 通过。本轮未运行完整 `:app:lintRelease`，关键 Lint 通过不代表完整 Lint 零问题。
- R8 阶段出现 2 GiB 堆内存偏紧及构建结束后退出 daemon 的提示，最终仍成功；没有关闭警告或检查。既有弃用、源码映射等警告保留。
- 相较 `.15`，本次没有新增依赖或替换第三方库；固定版本、随包许可证和第三方声明继续保留。
- 签名凭据、机器路径、缓存、设备记录及测试用 init 配置不进入发布源码或公开附件。

## 安装包与资产

| 项目 | 结果 |
| --- | --- |
| 文件名 | `app-arm64-v8a-release-2.4.8-revised.16.apk` |
| 大小 | **56,968,275 字节**，约 54.3 MiB |
| SHA-256 | `f498980ed8899bdfcf2bd1a5aec3a3441aa5b430bd30b9abe9e2be3e0f08cf07` |
| 签名 | APK 签名验证成功，与已知 `.15` 正式包和[正式证书](RELEASE_SIGNING.md)一致 |
| 证书 SHA-256 | `6c69b3b5f8206cc72108d7814e760ad62d3d8d92e3020203b1250ce37650e6fe` |
| 包属性 | 正式包名、`.16 / 192`、不可调试、仅 ARM64 原生库 |
| ZIP 对齐 | `zipalign -c -P 16 4` 通过；不等同于全部 ELF 内部段的完整认证 |
| 应用资产 | **259 个文件**与构建源码逐字节一致 |
| Web 资产 | **380 个静态文件**与本次前端输出逐字节一致 |
| 排除项 | 无 Three.js 实验资产、私有签名文件或 `local.properties` |

公开附件仅包含 ARM64 APK 与 `SHA256SUMS.txt`，不上传缓存、混淆映射、签名材料或设备证据。历史版本的标签和附件保留。

## Release 回归与既有功能证据

通过隔离 init 脚本启用 Release 单元测试组件，运行 `:app:testReleaseUnitTest`：**35 类、214 项全部通过，0 失败、0 错误、0 跳过**。用时 1 分 21 秒，179 项任务中 6 项执行、173 项复用。覆盖正文公式与货币定界、文字容器边界、XML 误识别、符号字体、注音、Markdown、引用、图表、乐谱、离线星图、Tracery 与 WebView 边界。测试使用相同生产源码，不把测试配置收入正式包。

本次另核对前一轮 23 个源码文件的 SHA-256，均与本次导出的版本一致，确认[正文渲染记录](academic-prose-rendering.md)中的 **105 项 Debug JVM、50 个离线浏览器页面和 6 项独立 Debug 真机联合测试**对应相同渲染代码。这些是版本递增前的功能证据，本轮没有将其重复计算为新运行的正式包功能测试，也没有重跑浏览器场景。

## 正式包真机覆盖与启动

通过 USB ADB 在 vivo V2301A / Android 16 上，将正式 `.15` **覆盖更新**到 `.16`，核对包名、版本名及版本码 192。没有卸载、清除数据或读取、修改用户聊天。

`am start -W` 成功，单次冷启动 `TotalTime` 为 **1071 ms**；这只是一次启动样本，不作为性能对比结论。随后至少 **30 秒、15 次检查**进程保持存活，该进程崩溃缓冲未发现新崩溃。临时亮屏设置已恢复为原来的 **600000 ms**，未修改充电亮屏设置或创建 ADB 转发。

本轮正式包真机范围为更新、启动及短时稳定性；未重复完整渲染交互、内存压力、长时间后台恢复或多机型测试。源码、构建日志、测试 XML、资产校验、设备采集及发布收据保留在忽略的 `build/release-2.4.8-revised.16/` 和 `docs/local/release-2.4.8-revised.16/`。

发布源码前核查常见凭据标记、上传范围和公共文档链接；源码通过 GitHub Git Data API 提交，保持非强制更新，并核对完整远端树。正式附件按本地文件的大小和 SHA-256 校验后才公开发布，实际发布状态以 [GitHub Releases](https://github.com/YaeNovin/Rikkahub-Revised/releases) 为准。
