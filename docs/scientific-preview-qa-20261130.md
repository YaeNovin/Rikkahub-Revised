# 天文图像预览与全屏手势本机验证

2026-11-30。本轮根据参考图统一聊天代码卡片，验证范围为本机生产源码编译、JVM 和 Chromium / Edge 渲染。**未使用 ADB、未连接手机、未安装测试包。** [此前无线真机记录](offline-render-device-qa-20261130.md)属于这次界面更新之前的代码。

## 修改内容

- `scientific_chart`、`sky_map` 使用统一的代码卡片工具栏及底部全屏预览、PNG 保存按钮。图像区域按实际卡片宽度限制在 220–380 dp，不再因来源和表格拉高预览。
- 普通预览只画图，不显示常驻操作说明、来源、精度或展开数据表；纵向滑动由聊天列表处理。保留坐标轴、单位和必要的目标标签。
- 全屏支持单指拖动、双指缩放、放大、缩小、复位、双击复位；SVG / ECharts 支持锚点滚轮缩放。缩放不改写原科学数据。
- 来源、坐标参考架、时间标度、精度、降级状态和按需数据表放在全屏信息图标的面板中，点击外部关闭。
- SVG / ECharts 使用单一图像变换，MapLibre 使用自身地图手势，禁用 WebView 的第二层缩放。全屏为系统安全区域及原生底部按钮预留空间。
- MapLibre 初始视图按图面适配，取消地理地图为填满竖屏而强制放大的约束；缩小范围遵守库的最低 -2 zoom 限制。关闭会与短距离双指缩放冲突的双指轻点缩小行为。
- WebGL 丢失后同步主预览状态、释放旧地图与手势监听器；回退 SVG 后仍可缩放、复位和查看信息。
- 保存当前 PNG 保持视角；整条消息导出的副本复位为完整图面，隐藏交互按钮和信息面板。
- 移除终端代码块标题额外的“只读展示”。现有终端图面已无参考图中的常驻滑动说明，无需再次修改其绘制链路。

## 验证结果

| 验证 | 结果 |
| --- | --- |
| 生产 Release 源码集编译及 13 类定向 JVM 测试 | **81 项通过**，失败 / 错误 / 跳过均为 0 |
| 科学图表与 SVG 星图生产 HTML | **84 组通过**：浅深色、1 / 2 倍字号、320 / 412 宽度、1500 点图表、512 点星图、非法输入与全屏 |
| 最终全屏手势专项复测 | **4 组通过**，覆盖图表 / SVG 星图的触摸、缩小、拖动、取消、滚轮、复位、点选与信息面板 |
| 离线底图与 MapLibre | **42 组通过**：18 类生产页面 × 2 个窄屏宽度、2 个全屏横屏场景及 4 类故障 |
| 全屏 WebGL 上下文丢失专项 | **1 组通过**：SVG 回退后的拖动、双指缩放、缩小、复位与信息面板，控件无重复 |
| 实际 WebGL / 本地 Worker | 上述星图场景中 **14 组**在回退前运行真实 WebGL 与本地 Worker，未用假地图替代 |
| 外部渲染资源请求 | **0**；星图浏览器上下文处于离线模式，全部响应由固定随包资源提供 |
| 发布资产完整性 | **14 项 / 2,703,430 字节**校验通过 |
| JavaScript 语法、文档本地链接、差异空白检查 | 通过 |

还检查了图表实际绘制的误差棒及端帽、坐标标签裁切、坐标方向、极区和经度接缝、惰性数据表、输入 HTML 不执行、保存视图与消息导出的差异、地图销毁后的画布释放。截图已检查普通图面和全屏按钮布局；它们只展示浏览器中的生产 HTML，不冒充 Android Compose 整张卡片或手机截图。

## 复现

```text
python scripts/check_scientific_renderers.py --skip-browser
node scripts/verify-scientific-renderers.cjs
node scripts/verify-offline-sky.cjs
```

最终全屏专项可用 `node scripts/verify-scientific-renderers.cjs --fullscreen-only`；全屏回退专项可用 `node scripts/verify-offline-sky.cjs --case=fullscreen-maplibre.html --fault=context-loss`。完整星图脚本也包含该回退场景，单次完整运行将汇总为 **43 组**。

生成的生产 HTML、截图和 JSON 结果保留在忽略的 `app/build/reports/scientific-renderers/`、`app/build/reports/offline-sky/`；Gradle 构建日志在 `build/reports/qa-build/20261130-181901/`。未新增远程渲染通道或第三方运行依赖。

本机 Chromium 使用软件 WebGL，结果不能替代 Android WebView、手机 GPU、实际返回手势与聊天滑动验证。本机阶段按当时要求未进行真机验证；后续已完成[新版界面的无线真机回归](scientific-preview-device-qa-20261130.md)，20 组主场景及 4 次生产全屏入口验证通过。
