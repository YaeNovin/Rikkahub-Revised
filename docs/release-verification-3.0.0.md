# 3.0.0 验证记录

日期：2026-12-10。候选版本码 197，沿用正式应用 ID 和签名。本文在检查完成后补齐结果；不代表已发布。

本轮范围包含[上游选择性集成](upstream-selected-integration-20261210.md)、[Banana 模型适配](nano-banana-image-models.md)、聊天 MCP 外观修复和[非 Google 音频准备](gemini-gateway-audio-preparation-20261210.md)。音频没有新增入口；没有进行付费供应商生成调用。

发布候选从不含 Desktop、Three.js、下载技能及私人证据的独立源码快照构建。生产 `oauth` 模块和 settings include 必须同时包含；本地实验的 Gradle 差异保持在工作目录。

## 结果

- 正式版单元测试：2,537 项通过、4 项 Unix shell 测试在 Windows 按既有假设跳过，无失败。包含 App 1,626、AI 678、Speech 129、Search 32、Common 28、OAuth 4、Workspace 40 项通过；最终 CI 配置另有 59 项契约检查通过。
- USB UI 真机：vivo V2301A / Android 16，4 组通过。原生 Banana 3 可选 8K 和 TRANSPARENT 并更新状态；媒体 Banana 2.1 可选 4K、不出现 8K / medium，网页搜索入口可见；浅色和深色 MCP 菜单的 35% 透明度像素与计算值误差不超过 1，服务器选择可正常更新。
- 使用独立 Debug 包、合成数据、ADB 直接 Activity 和系统 UI 树验证，无真实 MCP 服务器连接和付费生图。亮屏超时在结束后恢复。Instrumentation 启动 UI 测试出现未进入 Activity 的等待，旧用例也可复现；这些被终止的尝试不计通过，最终改用 ADB 驱动取得实际界面证据。
- 图片与既有音频协议定向回归已通过。完整 Release Lint 有 1,733 Error、492 Warning、8 Hint；Error 指纹与可信 `.20` 清单比较，无新增错误。OAuth 独立 Lint 为 0 Error、3 Warning。完整 Lint 本身仍不通过；CI 接受既有错误，使用完整 XML 指纹拒绝新增项，没有增加基线或禁用检查。首次 1 GiB 堆不足，2 GiB 重跑完成。
- 正式 ARM64 APK 构建、原签名连续性、非 Debug 属性与 ZIP 16 KiB 对齐通过。核对 363 项应用资源、380 项 Web 静态资源及原有离线时区、字体与文字库授权；无 Desktop / Three.js / 私密签名资料。APK 为 86,984,183 字节，SHA-256：`149b53ef940bf71db393ebc1739685bd7da6530f773ad9c7bdade40f5475dac3`。
- USB 正式包从 `.20`（196）覆盖更新到 `3.0.0`（197）通过；首次安装时间保持 `2026-11-19 13:59:39`。冷启动 1,649 ms，30 秒内 15 次进程检查稳定，无新进程崩溃记录；未卸载、未清除数据。已恢复原自动锁屏时间。
- 既有上游批次的隔离备份与 stdin 真机测试见上游集成记录，本轮独立复跑备份 4 项通过。
- 检查时远端已配置仓库管理员提交例外，历史完整性规则继续禁止强推和删除。本轮不改动这些规则；源码通过 Data API 分批提交，读取校验后按已有权限快进同步。Release 说明仍须用户确认。

构建时的运行时代码基线为 `1d04b637bcdeed9f1edcb3c6b84cb47304772b24`。同期独立提交 `3fa135456d1ca9a5dbda3daf6538000cb17399df` 仅变动 GitHub 规则、CI 和维护说明，已逐项核对并保留；本轮源码在此之后提交，不覆盖该工作。上游仅选择性集成，不推进全部上游基线。

本机原始证据位于忽略目录 `build/release-3.0.0/`：`unit-results.json`、完整 Lint XML、`ui-device-results.json`、合成页面截图、`artifact-verification.json` 与 `device-verification.json`。证据与私密配置不作为公开源码或发行附件上传。
