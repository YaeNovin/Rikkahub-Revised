# 天文学展示与科学数据语义

2026-11-30。首阶段以展示为主，新增 `scientific_chart` 和 `sky_map` 两类入口；离线底图增强后目录版本 **13，共 31 类**（含后续加入的 Tracery）。两者接入 Android 用户消息、模型回复的明确代码围栏，以及 `list_renderers` / `render_content`。它们共用原生输入校验、源码回退、全屏和当前预览 PNG；独立 Web UI 与整条消息的 `mark.html` 仍按现有代码块回退，不宣称已同步全部天文能力。

本轮没有接入 Aladin Lite、在线巡天、FITS/VOTable 文件解析、实时星历或定位权限。Astronomy Engine 的结果是独立本机可行性评估，不自动加入模型工具或 APK。

## 共享科学数据契约

原生校验位于 [ScientificData](../app/src/main/java/me/rerere/rikkahub/data/render/ScientificData.kt) 和 [ScientificRenderSpec](../app/src/main/java/me/rerere/rikkahub/data/render/ScientificRenderSpec.kt)，两个入口均要求 `version:1`：

| 字段 | 含义与要求 |
| --- | --- |
| `title` | 非空标题，最多 120 字符 |
| `sources` | 1–8 条 `{id,citation,uri?,license?}`；ID 唯一，正文声明来源；URI 只接受无账号的 HTTP(S)，显示不请求 |
| `origin` | `{kind,sourceId,method?}`；kind 为 observed / derived / simulated / illustrative；derived 必须写 method，sourceId 引用已有来源 |
| `precision` | 必填 `statement`；可另声明 `significantDigits:1..15`、`angularArcsec`。界面标为来源声明，不把有效数字当作误差或精度证明 |
| 坐标与时间 | 单独描述参考架、位置历元、分点、参考位置、观测时刻和时间标度；不从标题、星名、当前手机时区推断 |

数据的原文、数值顺序和复制内容保留。渲染时只对声明为小时的赤经按 15°/h 投影，0/360° 周期位置做显示归一化；不改写原始经度，也不自动做一般单位换算、岁差、自行、章动或时间标度转换。

这是受限传输 schema，不是完整 VOUnits、FITS、VOTable 或测量误差传播系统。单位大小写敏感；本阶段支持：

`1`、`s`、`min`、`h`、`d`、`rad`、`deg`、`arcmin`、`arcsec`、`m`、`km`、`nm`、`um`、`au`、`pc`、`Hz`、`GHz`、`K`、`Jy`、`mJy`、`mag`、`m/s`、`km/s`、`W/m**2`。

轴的 `quantity` 必须匹配单位维度，例如 `time`、`length`、`angle`、`frequency`、`temperature`、`spectral_flux_density`、`magnitude`、`velocity`、`flux`、`dimensionless`。`mag` 还要求 `band`，避免把不同测光频带无标记地混合。`1` 表示无量纲，不自动给它补物理意义。尚不接受任意复合单位或执行单位表达式。

## 科学 / 天文图表

入口为 `scientific_chart`，别名 `science_chart`、`astro_series`，使用已随包的 ECharts 5.5.0 SVG 后端。光变、光谱、速度曲线、颜色—星等图等使用同一结构，不为每一种曲线增加独立绘图库。

```scientific_chart
{
  "version": 1,
  "title": "光变示意",
  "sources": [{"id":"demo","citation":"合成教学数据，非真实观测"}],
  "origin": {"kind":"illustrative","sourceId":"demo"},
  "precision": {"statement":"只演示缺失值和不对称误差"},
  "xAxis": {"label":"观测时间","quantity":"time","unit":"d",
    "time":{"format":"MJD","scale":"UTC","referencePosition":"GEOCENTER"}},
  "yAxis": {"label":"星等","quantity":"magnitude","unit":"mag","band":"V","reverse":true},
  "series": [{"id":"demo","label":"示意序列","mode":"line","points":[
    {"x":60000,"y":10.2,"yError":{"minus":0.1,"plus":0.2,"kind":"standard"}},
    {"x":60001,"y":null},
    {"x":60002,"y":10.6},
    {"x":60003,"y":11.0,"limit":"lower"}
  ]}]
}
```

- `xAxis` / `yAxis` 为 `{label,quantity,unit,scale?,reverse?,band?,time?}`；scale 为 linear / log，reverse 默认为 false。反向星等轴由输入明确选择，不按名称猜测。温度或波长轴同样可明确反向。
- 最多 8 条 series，每条必填唯一 `id`、`label`，mode 为 line / scatter；可提供自己的 origin，缺省继承顶层 origin。合计最多 **1500 点**，不自动抽样或拟合。
- 点为 `{x,y,label?,xError?,yError?,limit?}`。缺失值必须写 `y:null`，不会按零绘制或连线插值。line 的 x 必须严格递增，不重新排序原始测量。
- `xError` / `yError` 使用 `{minus,plus,kind,confidence?}`；minus / plus 是轴单位的非负绝对偏移。standard 明确为 1σ；interval 必须给出 0–1 之间的 confidence，且不冒称标准差。它们显示为独立误差棒，尚未表达协方差、相关误差或拟合带。
- limit 为 none / upper / lower，按数值上下界定义；三角指向允许的数值方向，随反向轴调整；限值点不作为检出点连线。y:null 不能附误差/限值；yError 不能与上下限同时使用。
- log 轴要求值与误差端点均为正数。未知单位、字符串代替数字、非有限值和超限输入均被拒绝。
- 坐标轴为误差端点与上下限标记预留显示范围，减少窄屏刻度密度；大字体下保持图面比例，全屏可缩放、拖动。刻度排版不会改变原始数值或把 MJD 转为本地时间。
- 所有数据可在表格展开查看，注明缺失值、误差统计含义、数据性质和来源。界面不把 observed 标签等同于真实性验证。

数值绝对时间轴采用 `time:{format:JD|MJD,scale:UTC|UT1|TAI|TT|TDB,referencePosition:TOPOCENTER|GEOCENTER|BARYCENTER|HELIOCENTER}`，轴单位必须为 d，且为线性轴。JD / MJD 数值按提供值绘制，不交给 JavaScript Date，也不自动减去某个日期原点。单纯经过时间可只使用时间单位，不伪装为绝对时刻。

可选 `observationTime` 增加 `value`；另允许 ISO8601，但只接受 UTC 且必须有 Z 或明确偏移。无时区字符串、无效日期、ISO 中的 TT/TDB、闰秒字面写法不自动修补；需要时使用明确数值时间。JD/MJD 与时间参考位置是不同字段，不会因为标记了 JD 就默认它是 BJD 或 TDB。

## 离线二维星图

入口为 `sky_map`，别名 `star_map`、`sky_chart`。现已增强为[随包底图与双渲染入口](offline-sky-rendering.md)：默认使用 d3-celestial 的天球投影绘制受控 SVG，可显式选用 MapLibre GL 的墨卡托星区视图。匹配 J2000 参考的输入可叠加 5044 颗恒星、星座连线及银河轮廓；输入目标与底图分开标识。不使用 Leaflet 地球底图、在线瓦片或巡天影像，不从星名在线检索坐标。

```sky_map
{
  "version": 1,
  "title": "离线天球点图",
  "sources": [{"id":"demo","citation":"合成位置，不对应真实恒星"}],
  "origin": {"kind":"illustrative","sourceId":"demo"},
  "precision": {"statement":"展示用，不做自行或岁差修正"},
  "coordinates": {"system":"equatorial","frame":"ICRS","referencePosition":"BARYCENTER",
    "epoch":"J2000.0","longitudeUnit":"h"},
  "projection":"equirectangular",
  "engine":"celestial",
  "basemap":"stars6",
  "center":{"longitude":0,"latitude":0},
  "stars":[
    {"id":"a","label":"示例 A","longitude":23.8,"latitude":10},
    {"id":"b","label":"示例 B","longitude":0.2,"latitude":15}
  ],
  "lines":[{"from":"a","to":"b"}]
}
```

- 赤道坐标明确 `frame:ICRS|FK5`、`referencePosition:BARYCENTER|GEOCENTER`、位置历元 `epoch:J…`、赤经单位 deg / h；纬度固定 deg。**ICRS 不使用 equinox**；当前 FK5 只接受 `equinox:J2000.0`。图形不把 FK5 等同于 ICRS，也不在两者之间转换。
- 地平坐标采用 `system:horizontal,frame:topocentric,longitudeUnit:deg`，并要求 observer 的 latitudeDeg、longitudeDeg、elevationM，完整 time 和 `refraction:none|included`。方位角北 0°、东 90°，纬度是高度角；时间参考位置为 TOPOCENTER。应用不申请定位、不施加折射或计算升落时刻。
- 投影为 `equirectangular` 全天图或 `orthographic` 半球图。前者中心纬度固定为 0；后者可取极区中心。赤道图北向上、东向左；地平图明确方位方向。支持 0/360° 接缝分段、背半球剔除和球面大圆连线；对跖点不决定唯一连线，要求增加中间点。
- 最多 **512 点、256 条连线**。star 必填稳定 id、label、longitude、latitude。可提供 magnitude，但此时必须声明顶层 magnitudeBand；星点大小只按星等作有界示意，不承诺通量、角直径或精确面积比例。未提供星等时使用统一点大小。
- 可选 `uncertaintyArcsec` 原样显示为来源声明的角误差，不自动画成有确定置信概率的二维误差椭圆；其统计定义可写入 precision.statement。
- 点击星点或数据表中的名称查看原坐标和可见状态。重叠名称仅在图面避让，完整表格仍保留全部对象；背半球对象也不从原数据删除。聊天预览只适配完整图面，纵向滑动留给聊天列表。全屏支持单指拖动、双指缩放、滚轮缩放及双击复位，并提供放大、缩小、复位图标。SVG / ECharts 使用单一图像变换，MapLibre 使用地图自身手势；禁用 WebView 的第二层原生缩放。

古代星官、二十八宿和年代判断尚未加入。后续若加入，应分别记录文化图层与现代天体映射的文献、年代和不确定性，不能从当前二维点图推出古籍的确定年代。

## 显示与资源边界

两类输入最多 131072 个 UTF-16 代码单元、24 层 JSON 嵌套；未知字段和不明确的科学语义报错。需要明确围栏，普通 JSON 不因含 series 被当作科学图表；带科学契约的普通 JSON 也不会误交给原始 ECharts。

模型可调用现有 list_renderers 查询完整 schema 和示例，再用 render_content 提交。接受结果仍为 `runtime_verified:false`，不等同于设备绘制成功；本轮没有为模型开放星历计算工具。围栏未完成时不提前启动科学渲染。用户可以沿用代码块的源码/预览切换。

所有脚本、图表库和样式均随包；来源 URL 只显示文本。WebView 禁止网络、file/content 访问和持久 DOM 存储；科学图表 CSP 禁止连接，星图只允许固定随包数据目录和 MapLibre 本地 Worker，不允许外部连接、图像、字体、表单和任意作者代码。文字通过 textContent 放入 DOM，图表回调由应用固定提供，源 JSON 不携带函数或 HTML。

复用现有延迟初始化和可见区域生命周期，图表 ResizeObserver 在 pagehide 断开并 dispose ECharts。聊天代码卡片沿用 Mermaid / SVG 的顶部源码工具栏和底部预览、保存按钮，图面高度按卡片宽度限定为 220–380 dp；不再随元数据测量而拉高或出现大段说明。标题、来源、精度、坐标、时间、降级详情与惰性数据表移入全屏右上角的信息图标面板，点面板外部关闭。科学数据契约与原始 JSON 保留，图中只保留必要的轴名称、单位、星点标签。字体缩放、浅深主题、文字取色保留；科学画布使用当前主题的实色纸面，避免复杂壁纸降低数据可读性，全屏也不覆盖全局壁纸。原生 UI 的色彩语义仍按现有外观设置处理。

PNG 按按钮语义保存当前可见预览；整条消息导出复用既有分页/尺寸限制，星图和科学图表在消息导出副本中复位为适配完整图面的视图，并保持统一缩放比例；保存当前预览不会重置用户视角。消息导出隐藏信息面板与手势按钮，避免无 viewBox 的 SVG 被通用缩放样式裁切。原始数值表可展开，默认不声称 PNG 包含所有表格行；需要完整数据时复制或下载原 JSON。

## Astronomy Engine 实现评估

固定候选版本 **2.1.19，MIT**。本机下载验证 npm SHA-512 完整性，并记录源文件 SHA-256。浏览器压缩版本 **116424 字节**，保留源码中完整 MIT 声明；这些文件仅在忽略的评估目录，不增加 APK 大小。

| 路径 | 可行性与本轮结果 |
| --- | --- |
| Kotlin / JVM | 上游提供同版本 API，适合应用后台计算与平台类型约束；本轮审阅 API，未新增 JitPack 运行依赖，也未编译比较 Kotlin 版本 |
| JavaScript / Node | 已运行实际固定包，验证太阳/月亮/火星的 EQJ↔EQD 旋转往返，并计算 96 个太阳高度样本；单次耗时不能当作手机基准 |
| 浏览器 JavaScript Worker | 已在实际 Chromium 中运行固定浏览器包，计算六个参考位置，完成后销毁 Worker；所有运行资源均本地提供，外网请求为 0 |

通过 AnySearch 读取 JPL Horizons 的 DE441 地心天体测量 ICRF 坐标（quantity 1），保存了 2026-11-29、11-30 各一天的太阳、月亮和火星六个参考点及完整查询 URL。引擎结果与这些有限参考点的角距离为约 **0.14–15.28 arcsec**，均低于本轮使用的 60 arcsec 检查阈值。该比较将引擎 EQJ 与 Horizons ICRF 的差异一并包含，不能因此声称两个参考架相同，或为所有日期/天体认证精度。

引擎用 UTC 近似 UT1，并用自身 Delta-T 模型产生 TT；它不等同于完整闰秒/EOP 服务。EQJ（J2000 平赤道）、EQD（当日真赤道）与 ICRS 必须单独标记。公开文档中对 J2000 的简述也不能替代严格的时间标度定义。

后续若实际接入，展示性需求可优先采用 **固定本地 JS + 可销毁 Worker**，现有页面资源链路较短；若要求统一应用后台计算或离开页面仍可得结果，再采用 Kotlin。计算工具应输出带引擎版本、参数、参考架、时间近似和精度范围的数据，不能由模型只输出一组星历数字便标为已计算。

复现：

```text
python scripts/check_scientific_renderers.py
python scripts/evaluate_astronomy_engine.py --fetch
node scripts/evaluate-astronomy-engine-browser.cjs
```

首次 --fetch 只下载已固定完整性的 npm 包；已有本地包后不带参数即可离线运行。--refresh-references 可单独更新 JPL 参考；默认使用仓库内审阅过的六点夹具，不依赖实时网络。这里的评估脚本不是应用向模型开放的 API。

## 首阶段验证记录（目录 v11）

本机报告位于忽略的 `app/build/reports/scientific-renderers/`、`app/build/test-results/testReleaseUnitTest/` 和 `build/reports/astronomy-engine-evaluation/`。使用合成图表和星点，不读取真实会话，不请求模型供应商。

最终生产源码编译与 **12 个类、74 项 JVM 测试通过，失败/错误/跳过均为 0**。覆盖单位维度、误差与限值、来源关联、时间/坐标拒绝规则，以及工具与围栏一致性。

实际 Chromium / Edge 离线渲染 **82 组场景通过，外部资源请求为 0**：10 种输入 × 浅深主题 × 1/2 倍字号 × 320/412 像素宽度，加 2 组全屏。覆盖图表、全景/极区/地平图、接缝、选择和缩放、来源折叠、源代码注入隔离、1500 数据点与 512 星点、数据表、导出就绪及尺寸。误差棒按实际 SVG 中的主线和端帽逐一比对投影坐标；还检查刻度不越界、图表导出后误差棒仍完整、星图导出不改变纵横比。本轮据此修正了刻度拥挤、边缘标记裁切和通用导出样式缩放科学 SVG 的问题。

共用预览/导出逻辑的 **33 组既有语言学 HTML 场景通过**。Astronomy Engine 的 Node 及浏览器 Worker 评估均通过六点 JPL 参考比较；这些参考点及往返变换检查不能替代全范围精度认证。Python/JavaScript 语法检查、本轮文档相对链接检查和 `git diff --check` 通过。

本轮没有手机测试、完整 Android Lint、安装包发布或 GitHub 推送；浏览器结果不代替 Android WebView、低内存设备、旋转恢复或真机字体验证。

后续 v12 的库版本、底图来源、离线策略和验证记录见[离线底图文档](offline-sky-rendering.md)。

## 规范与来源

- [VOUnits 1.1 推荐版](https://ivoa.net/documents/VOUnits/20231215/REC-VOUnits-1.1.html)：单位字符串与大小写语义；本实现仅声明受限子集。
- [VOTable 1.5 推荐版](https://www.ivoa.net/documents/VOTable/)：字段、坐标与 TIMESYS 元数据思路，本轮未实现该文件解析器。
- [Astronomy Engine 项目](https://github.com/cosinekitty/astronomy)、[JS API](https://github.com/cosinekitty/astronomy/tree/master/source/js)、[Kotlin API](https://github.com/cosinekitty/astronomy/tree/master/source/kotlin)：模型、坐标转换、时间近似和实现比较。运行评估固定 2.1.19，不能将主分支文档未来变化算作该固定包能力。
- [JPL Horizons API](https://ssd-api.jpl.nasa.gov/doc/horizons.html)：公开参考坐标；具体查询记录在 [六点夹具](../scripts/fixtures/astronomy-horizons-20261129.json)。

## 2026-11-30 图像预览与手势更新

本轮仅本机验证，不执行 ADB、安装或手机测试。覆盖范围和结果见[图像预览本机验证](scientific-preview-qa-20261130.md)。此前[无线真机报告](offline-render-device-qa-20261130.md)对应更新前的界面，不作为本轮手势验证的证据。

后续已完成[新界面无线真机回归](scientific-preview-device-qa-20261130.md)：20 组主场景、4 次聊天进入生产全屏页通过，包含 12 个科学图像页面的原生拖动与双指缩放，渲染外部请求为 0。
