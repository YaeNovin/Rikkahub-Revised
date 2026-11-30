# 星图与 Tracery 无线真机验证

> 历史验证快照：本文对应图像预览与全屏手势更新之前的代码。后续同日更新仅做本机验证，结果见[本机记录](scientific-preview-qa-20261130.md)，未重复真机操作。

2026-11-30，使用 **无线 ADB** 完成。本轮验证此前新增的科学图表、离线星图与 Tracery，使用固定合成文本和数据，不调用模型供应商、不读取真实聊天。

## 环境与安装

- 手机：vivo **V2301A / PD2301**，Android **16**。
- 系统 WebView：`com.google.android.webview` **150.0.7871.181**。
- 独立 Debug 包：`me.rerere.rikkahub.revised.offlinerenderqa`；保留正式版和 QA 的包与数据。
- 构建：`:app:assembleDebug`，复用本地 Gradle/SDK 缓存，离线构建通过，约 14 分 58 秒。
- ADB 配对后使用 TLS 无线连接；安装、启动、点击、滑动、截图和日志均通过该连接执行，未使用 USB ADB。
- 测试期间延长息屏时间，结束后已恢复原来的 **600000 ms / 10 分钟**；本轮 CDP 转发端口已删除。

## 结果

**16 / 16 项通过**，本轮没有发现需要修复的生产渲染缺陷。

| 场景 | 数量 | 验证内容 | 结果 |
| --- | ---: | --- | --- |
| Tracery 全屏 | 6 | 浅深色、1/2 倍页面字号、中文故事/短诗、递归限制、HTML/URL 仅显示为文字 | 通过 |
| d3-celestial 全屏 | 3 | 浅深色全天图、北极正射投影、随包星表与 SVG | 通过 |
| MapLibre 全屏 | 2 | 浅深色、真实 WebGL 与本地模块 Worker、缩放/复位、中央经线与接缝、导出画布 | 通过 |
| 科学图表 | 1 | ECharts SVG 图表与导出就绪 | 通过 |
| 生产聊天消息链路 | 4 | Tracery 用户/模型消息、d3-celestial 模型消息、MapLibre 模型消息 | 通过 |

全屏场景用生产 HTML 和应用 WebView 组件，聊天场景使用生产 `ChatList → ChatMessage → HighlightCodeBlock`。界面点击以 UI 树边界定位，执行 Tracery“再来一组/复现初始”和星图“放大/复位”；全屏页面采集原生滑动后的滚动值与截图。

Tracery 真实 Worker 可从 APK 本地载入引擎并生成中文结果。换组后种子改变，恢复初始种子得到原结果；无限递归在限制内停止并显示错误。字符串中的 `<script>`、`<img>` 和 URL 没有变成页面脚本或图片。

MapLibre **确实运行了 WebGL，未走 SVG 回退**。深色全屏样例载入 5044 颗底图星，在该投影/视野中查询到 5028 个底图星要素和 3 个输入目标。更改中央经线到 180° 后仍能查询到这 3 个目标；画布能够导出 PNG。赤纬范围外的底图星不用于断言“全部可见”。d3-celestial 全天/极区底图也正常绘制。

## 离线证据与边界

所有场景的外部渲染资源请求为 **0**。全屏样例先显示空白等待页，接入 CDP 网络观测后再点击“加载本地样例”，捕获初次载入过程及 Worker 请求。聊天场景同时读取资源时序记录。请求地址均为 `https://rikkahub.local/assets/...` 的随包映射，没有在线瓦片、图像、字体、星表或 CDN 请求。

Wi-Fi 保持开启以维持无线 ADB，未把整机断网。因此结论是**这些合成页面在应用禁止网络的 WebView 配置下，实际仅使用本地资源且未观察到外部请求**，不将它扩大为全应用网络行为审计。原有电脑浏览器离线模式测试与本轮手机结果互为补充。

截取的应用进程日志未发现本轮渲染相关的 `FATAL EXCEPTION`、`Fatal signal`、ANR、OOM 或未处理的 JavaScript 异常。各场景结束后的 Debug 主进程 PSS 约 **325–467 MiB**；这是冷启动的完整应用快照，未汇总所有 WebView 子进程，也不是内存泄漏或压力测试结论。

本轮未覆盖：手机剪贴板读回、长按文字选择、真正的整条长消息分页截图、长期循环或低内存压测、其他 WebView/Android 版本。停止/超时与 WebGL 故障回退已有本机浏览器用例，本轮未在真机强制注入这些故障。

## 工具与记录

新增 Debug-only `OfflineRenderingQaActivity`，只接受固定样例标识、主题、字号、角色和显示方式，不接受外部 HTML 或会话数据。页面调试能力仅用于独立 Debug 测试。

```text
python scripts/build_offline_render_device.py
python scripts/qa_offline_renderers.py --serial <无线连接IP:端口> --install
```

驱动脚本拒绝普通 USB serial。采集路径在忽略的 `build/reports/offline-render-device/`：`results.json`、`device.json`，以及每项的 `result.json`、UI XML、截图、logcat、meminfo；MapLibre 全屏项还保存 `gl-canvas.png`。运行中修正了报告收集脚本使用 Windows 默认 GBK 解码 UTF-8 JSON 的问题，未改变生产渲染算法。

本轮没有构建正式/QA 发布包，没有推送 GitHub。
