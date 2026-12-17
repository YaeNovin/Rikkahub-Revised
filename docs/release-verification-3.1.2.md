# 3.1.2 验证记录

日期：2026-12-17（北京时间）。版本码 200，正式应用 ID 与 3.1.1 使用同一签名。

## 构建与产物

- `assembleRelease` 通过，正式 ARM64 APK 已生成：`app-arm64-v8a-release.apk`。
- `lintVitalRelease` 通过；正式构建使用项目现有的内存预算和本地 Gradle、Android SDK 资源。
- APK 包名为 `me.rerere.rikkahub.revised`，版本名 `3.1.2`，版本码 `200`，最低 API 26，目标 API 37。
- APK 仅包含 `arm64-v8a`，大小 87,059,753 字节，SHA-256 为 `5F96D275896360A229F5CA82C26585C6AFFE7AB87C84476F6BEF05A79068AAA9`。
- `apksigner` 已确认使用正式证书（SHA-256：`6C:69:B3:B5:F8:20:6C:C7:21:08:D7:81:4E:76:0A:D6:2D:3D:8D:92:E3:02:02:03:B1:25:0C:E3:76:50:E6:FE`），`zipalign -P 16` 校验通过。
- 本机聚合 `test` 运行 2,750 项 JVM 测试：2,746 项通过、4 项按平台条件跳过，无失败或错误。包含 App 1,701、AI 697、Speech 129、Search 52、Common 34、Highlight 62、Material3 21、Workspace 44、OAuth 4、Document 4、Web 2 项。
- GitHub [Android PR validation](https://github.com/YaeNovin/Rikkahub-Revised/actions/runs/50085568367) 完整构建、测试和 Lint 检查通过；Lint 基线检查报告 1,732 项既有错误、0 项新增错误。远端 [Daily Build](https://github.com/YaeNovin/Rikkahub-Revised/actions/runs/50068665432) 的签名构建和证书校验也通过。

## 设备验证

USB 连接 vivo V2301A（Android 16），使用正式 ARM64 包覆盖安装，未卸载或清除数据。安装和启动均通过，启动结果为 `Status: ok`，设备报告版本名 `3.1.2`、版本码 `200`。

既有功能回归记录：[设置、背景与余额](settings-background-balance-verification-20261217.md) 中的 10 组真机检查；[模型、搜索图片与区域字体](pending-features-verification.md) 中的 23 组真机检查；渐变与浮层专项记录见 [3.1.1 验证](release-verification-3.1.1.md)。本轮本机完整 JVM 测试和远端完整 Lint 均已完成。未使用真实供应商密钥发起付费请求。

## 发布范围

源码提交 `cc72f50e2b1749e2781cdda963b30b5c8533b17b` 已推送到 GitHub `main`；源码 CI 和本地分支均已核对。发行附件为 ARM64 APK 与 `SHA256SUMS.txt`。Desktop、Three.js 实验、设备证据、私密配置、签名材料和 `build` 目录不进入源码或发行附件。
