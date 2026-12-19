# 3.1.3 验证记录

本记录对应版本码 201。构建日期为 2026-12-19（北京时间）。

## 变更范围

- 工作区终端生命周期、信号和 Rootfs 路径边界修复。
- 聊天引号渐变文字、浅色背景和滚动后的字形遮罩修复。
- 区域字体缺省值改为系统字体，并增加旧配置解码回归。
- 近期模型参数、媒体能力、图标和 GPT 6.3 Astra 音频入口调整。

## 构建与测试

构建使用 `D:/Codex/rikkahub/build-resources` 中的本地 Gradle、JDK、SDK 和依赖资源。

- 正式 ARM64 APK：`app-arm64-v8a-release-3.1.3.apk`，87,713,170 字节。
- SHA-256：`2C3191715CD87807F5ADFB635DAD8B6F8A2DCA79E5DC3C66DB0265478AC49D92`。
- 包名为 `me.rerere.rikkahub.revised`，版本名 `3.1.3`，版本码 `201`，最低 API 26，目标 API 37。
- `apksigner` 已确认正式证书 SHA-256 为 `6C:69:B3:B5:F8:20:6C:C7:21:08:D7:81:4E:76:0A:D6:2D:3D:8D:92:E3:02:02:03:B1:25:0C:E3:76:50:E6:FE`，与 3.1.2 一致。
- `assembleRelease` 和 `lintVitalRelease` 通过；完整 JVM `test` 通过 2,768 项，失败 0、错误 0、跳过 6 项（Workspace 的平台条件测试）。
- 本轮使用本地 `D:/Codex/rikkahub/build-resources`，未下载新的 Gradle、JDK 或 SDK。

## 发布范围

只发布 ARM64 APK 和 `SHA256SUMS.txt`。Desktop、Three.js 实验、设备证据、私密配置、签名材料和 `build` 目录不进入源码或发行附件。本轮未重新进行真机覆盖安装；设备专项验证沿用 3.1.2 的记录，正式包签名和构建检查已完成。
