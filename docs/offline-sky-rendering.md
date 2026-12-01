# 离线星图底图与双渲染入口

2026-11-30。`sky_map` 延续[科学数据契约](astronomy-rendering.md)，目录版本 **13 / 31 类**（含 Tracery）。本轮完善 Android 专用星图预览，全部运行资源随 APK；不接入在线瓦片、巡天影像、Aladin 或地理定位。整条消息网页预览与独立 Web UI 仍按源码回退。

## 渲染与投影

| engine | 投影 | 用途与边界 |
| --- | --- | --- |
| `celestial`（赤道图默认） | equirectangular、orthographic | 使用 **d3-celestial 0.7.35 + D3 3.5.17** 的反向天球投影与 D3 球面裁切，在项目的受控 SVG 中绘制全天、半球及极区底图和输入目标 |
| `maplibre`（显式选择） | **mercator** | 使用 **MapLibre GL JS 6.4.1** 的 WebGL 与本地模块 Worker，提供平面星区缩放；将显示经度设为负赤经，使赤经向左增加，纬度为赤纬。这是天球图适配，不是 WGS84 地理坐标，也不使用地球底图 |
| `svg` | equirectangular、orthographic | 项目内轻量绘制，地平图默认使用；无 WebGL 时也用于保持输入点、参考恒星与星座连线。轻量回退不绘制银河多边形 |

MapLibre 的墨卡托纬度范围为 **±85.05112878°**，中心超限会拒绝输入；范围外目标仍在原始数据表中，不能把它们夹到边界后当作真实位置。极区应选择 `celestial + orthographic`。投影、视图缩放不改变原数值、赤经单位或来源声明。

GL 画布适配聊天图像区域及全屏横竖屏尺寸。全屏采用地图自身的拖动与双指缩放，不叠加 WebView 缩放或通用 SVG 手势；聊天卡片关闭地图交互，纵向手势交还消息列表。经度采用周期重复以连续通过接缝；连线先按大圆采样，在接缝处分段。底图与输入目标使用同一负赤经映射，切换中央经线后不会留下半幅空白。

当前不是调用上游 `Celestial.display()` 整页表单：该函数会自行加载星名、深空天体、行星等数据。应用只使用固定版本的投影 API，由项目适配层加载明确的随包数据；不启用上游定位、日期推断、星历或网络加载配置。

## 随包底图

`basemap` 只接受 `stars6` 或 `none`。`stars6` 只叠加到 **ICRS / BARYCENTER / J2000** 的输入；其他参考架、历元或观测位置默认 `none`，显式强行叠加会报错。它是 J2000 赤道位置的展示性参考，不承诺精密天体测量，不做自行、岁差、章动、折射或时间换算。

| 数据 | 内容 | 上游来源 |
| --- | --- | --- |
| stars.6.json | **5044 颗**至 V=6 的恒星，Hipparcos ID、位置、星等与 B−V；本轮按星等示意大小，未把 B−V 当作显示器的精确颜色 | d3-celestial 转换的 XHIP，Anderson & Francis 2012，VizieR V/137D |
| constellations.lines.json | **89 个**连线要素（不等于 89 个 IAU 星座），用于辨认图样 | d3-celestial / IAU 图样，经上游调整；不是正式星座边界或古代星官 |
| mw.json | **5 层**银河轮廓多边形 | José R. Vieira, Milky Way Outline Catalog，经 d3-celestial 转换；不是巡天照片或可定量测光影像 |

完整上游 README、数据格式说明和库许可随包保存于 `sky-v1/licenses/`。代码库的 BSD 许可不替代底层科学数据的来源引用。底图来源与输入的 `sources/origin/precision` 分开显示；强调色标记是输入目标，不把模型编造的点混入参考星表，也不把背景标成模型实测结果。

附加参数：

```json
{
  "engine": "celestial",
  "basemap": "stars6",
  "basemapMagnitudeLimit": 6,
  "layers": {"constellations":true,"milkyWay":true,"graticule":true}
}
```

这些是完整 `sky_map` JSON 的附加字段，不能单独代替必需的来源、坐标和星点。`basemapMagnitudeLimit` 为 0–6，只筛选背景星，不删减输入目标或数据表。`none` 不加载三个底图文件，此时不能同时要求星座或银河图层。切换 GL 时同时指定 `"engine":"maplibre","projection":"mercator"`；模型可通过 `list_renderers` 获得这些字段。

## 离线边界与失败处理

- 厂商脚本、CSS、Worker 及共享模块、星表与银河轮廓全部使用 `https://rikkahub.local/assets/...` 的本地资源映射；这个虚拟地址不会解析到在线服务器。缺失资产返回本地 404。
- CSP 只允许星图的固定本地数据目录用于连接、固定本地 MapLibre 目录用于 Worker；不允许外部连接、字体、框架或表单。图像仅允许 CSS 自带的 data URI。内嵌与全屏 WebView 仍设置 `blockNetworkLoads=true`，禁用 file/content 与 DOM 持久存储。
- MapLibre 样式由应用构造，所有源均为内存 GeoJSON；没有 style URL、tiles、sprite、glyphs 或在线图片。`transformRequest` 拒绝资源 URL，禁止瓦片过期重新拉取。输入不能填写任意底图地址、样式或脚本。
- 默认不加载 MapLibre 模块；仅显式 GL 入口才导入固定本地 ES 模块。Worker 固定为 **1 个**，保留必需的同目录 shared 模块；不使用 CDN、Blob Worker 或 eval。
- WebGL 缺失、初始化失败或上下文丢失时，切换轻量 SVG，降级原因在全屏信息面板查看。底图文件丢失时保留输入目标和坐标网格，在信息面板记录缺失，不在线补取或定时重试。
- 离开页面时销毁 MapLibre、Worker 所属地图与 ResizeObserver；底图读取有超时与页面退出取消。PNG/消息导出保留 GL 画布，并在绘制稳定后截取；星图沿用数据表、源码及全屏入口。

发布原始资源共 **2,703,430 字节**，不包含项目适配器；这是未压缩资产大小，不是 APK 增量。没有引入 Android 地图 SDK 或远程服务依赖。

## 本机验证与复现

```text
python scripts/vendor_sky_assets.py
python scripts/check_scientific_renderers.py
```

第一条默认仅校验已随源码提供的 14 项资产及 SHA-256，不需要下载缓存；`--fetch` 才在开发时读取固定版本 npm 包，并验证固定 SHA-512 后选取必要文件。运行时没有下载行为，也不执行 npm 生命周期脚本。版本、来源、字节数和摘要见 [资产清单](../app/src/main/assets/html/renderers/sky-v1/manifest.json)。

固定资产校验、输入约束与图形交互分别由 Python 清单校验、JVM 和离线浏览器脚本覆盖；浏览器的软件 WebGL 不能替代设备 GPU 验证。当前代表场景的本机与 Android 结果集中见[渲染交互记录](renderer-interaction-review-20261201.md)，正式安装包边界见[`.15` 验证](release-verification-2.4.8-revised.15.md)。星图的低内存压力、更多系统 WebView 与其他设备仍需单独确认。

## 上游文档

- [d3-celestial](https://github.com/ofrohn/d3-celestial) 与[使用和数据来源](https://github.com/ofrohn/d3-celestial/blob/master/readme.md)。运行资源固定 npm 0.7.35，不跟随 master 在线更新。
- [MapLibre GL JS 6.4.1 的模块与 CSP 文档](https://github.com/maplibre/maplibre-gl-js/blob/v6.4.1/docs/index.md)：Worker 与 shared 模块需一同部署。
- [MapLibre 样式规范](https://maplibre.org/maplibre-style-spec/)：本实现只由应用生成 GeoJSON 样式，不开放任意样式文档。

## 图像卡片与全屏交互更新

聊天图像内去除常驻数据来源、精度、操作提示和展开表格，沿用代码卡片的源码工具栏、预览和 PNG 保存按钮。全屏右上角提供放大、缩小、复位和信息图标，信息面板保留坐标、时间标度、来源、降级状态和按需数据表。支持单指拖动、双指缩放；SVG / ECharts 另支持滚轮和双击复位。图面缩放不改变原始科学数值。

图像卡片不显示图内操作按钮，全屏提供对应控件；取消保存保持相机，Canvas / WebGL 导出按固定临时位图链路处理。详见[统一交互与导出](renderer-interaction-review-20261201.md)。
