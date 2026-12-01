# 渲染交互审查与改进

2026-12-01。按 `RendererCatalog` 版本 **13 / 31 类**逐项检查 Android 聊天、代码卡片、全屏与导出路径，并交叉使用 AnySearch、Tavily、DeepSeek 检索官方交互文档。普通图片、GIF、Emoji、徽章、GitHub 卡片属于正文或图片路径，不额外虚增渲染器数量。

## 本轮修改

1. **全屏图形相机**：SVG、Mermaid、Graphviz、WaveDrom、铁路图和分子结构继续整体变换，不改内部节点坐标。双指与滚轮以操作中心缩放，支持方向键平移、加减号缩放、0 / Home / 双击复位。保留原始点击目标，拖动后抑制误点击；触摸取消、失焦、窗口变化和页面退出清理指针与监听器。纯文本 HTML 不安装图像相机，保留滚动和选择。缺少 viewport 声明的旧内容补默认移动布局。
2. **专用数据交互**：ECharts、Vega 与 Leaflet 显式保留自己的输入面，外层不再把图例点击、数据选择或地图操作当成整图拖动。WebView 原生缩放与应用的相机 / 地图缩放分开，避免双重缩放。全屏复位分别恢复 ECharts 配置、Vega 初始交互状态及 Leaflet 初始视角；Vega 不重置当前容器宽高。ECharts / Leaflet 在页面退出时清理 ResizeObserver、待处理帧、定时器和实例。
3. **谱面阅读**：ABC、简谱、MusicXML、MEI 共用页码选择框，可直达任意页；谱面区域支持 PageUp / PageDown / Home / End。全屏翻页回到页首，不把上一页底部位置带到新页。输入框、选择框和带修饰键的快捷键保留原生行为，分页控件采用当前主题、至少 44 CSS 像素高度；原生 PDF 导出改用图标，整谱导出语义不变。
4. **保存后的可继续操作**：PNG 保存先检查就绪，等系统文件选择器返回后才准备截图，并等待 WebView 视觉状态完成。取消选择不改变页面。截图成功、失败或协程取消后执行恢复钩子：Tracery 操作按钮重新出现，sigil / pattern 恢复截图前的播放或暂停状态。消息长图导出仍使用独立副本，其静态化行为不恢复。
5. **科学图像**：天文 SVG / ECharts 图面增加可聚焦的键盘平移、缩放与复位；短按仍保留星点目标，双指结束后残留的单指不立即变成拖拽，滚轮增量按单位归一化并限幅。MapLibre 继续使用自己的键盘与手势实现。

6. **紧凑图标操作**：新增随包的固定 SVG 图标组件，几何绘图的放大 / 缩小 / 重置 / 变换 / 播放、科学图的信息按钮、Tracery 的生成 / 复现 / 停止 / 复制以及谱面前后页均为纯图标。保留 `aria-label`、标题提示、焦点轮廓和至少 44 CSS 像素的网页点击区域；数据名称及页码选择框继续作为正文和输入显示。原生整谱 PDF 使用 PDF 图标。
7. **硬件 Canvas 导出**：真机发现 WebView 软件截图会遗漏 p5 / WebGL 的 Canvas 图面。保存时按固定脚本临时以本地 PNG 位图替换可见 Canvas，等待解码与视觉状态完成后截图；在成功、失败、超时、取消或页面退出时恢复原元素，保留监听器、相机及播放状态。总计限制 800 万源像素、1600 万 data URI 字符，原生目标图限制 400 万像素。几何渲染 CSP 仅增加 `img-src data:` 以加载应用生成的位图；仍禁止网络与作者脚本。
8. **全屏操作补齐**：卡片与全屏共用 PNG 保存链路。通用图像相机增加显式缩放入口；原生文本 / 谱面 / 终端预览增加页面缩放和恢复初始比例；ECharts 仅为声明了 `dataZoom` 的图表开放数据范围缩放。Leaflet 保留自身地图按钮，科学图及几何图保留自己的控件。窄屏工具栏横向滚动，避免按钮溢出；全屏保存的是当前可见视图，整谱导出仍使用逐页矢量 PDF。

## 31 类的交互边界

| 渲染器 | 当前交互与本轮处理 |
| --- | --- |
| markdown | 原生链接、引用气泡、图片预览、表格横滑、正文选择；维持现有点击后加载策略 |
| latex | 原生公式横滑；化学公式进入正文排版，不套用图形相机 |
| code | 源码复制、保存、折叠、换行；不执行代码 |
| diff | 原生横滑与增删标记；不增加未经验证的 AST / 字符编辑器 |
| html | 手动打开已清理的静态页面，正文可选择和滚动；没有图像时不接管手势 |
| svg | 共用全屏图形相机、复位、PNG；保持 SVG viewBox 和内部节点 |
| mermaid | 同上；保留 strict 模式，未开放作者回调或任意点击脚本 |
| railroad | 同上；原来的宽图横滑与源码入口保留 |
| wavedrom | 同上；不把波形变成电路仿真或可编辑信号 |
| graphviz | 同上；布局仍在受限 Worker 中完成，节点链接遵循现有导航策略 |
| smiles | 同上；二维结构展示，不增加未经定义的原子编辑行为 |
| echarts | 原生图例、数据提示、声明的 dataZoom；新增有效复位、声明范围的缩放及销毁清理 |
| vega | 原生点选 / 选择信号 / tooltip；新增初始交互状态复位，退出 finalize 保留 |
| leaflet | 原生标记弹窗、地图缩放和平移；新增有效复位与实例清理 |
| abc | 共用页码选择、键盘翻页、全屏回页首；保留全谱 PDF |
| jianpu | 同上；不改变字重、谱面系统及歌词位置 |
| musicxml | 同上；XML / MXL 附件、和声与完整页面继续走原链路 |
| mei | 同上；保留真实 Verovio 页，不凭空生成音符语义或播放 |
| terminal | 横向查看长行、全屏纵向 scrollback、只读和读屏支持；不安装普通图形相机，不唤起输入法 |
| math_plot | 参数滑杆、数学相机 / 键盘和图标缩放控制，不执行作者 JavaScript |
| sigil | 既有缩放、平移、播放 / 暂停；图标控制播放 / 缩放，新增 PNG 截图后的播放状态恢复 |
| pattern | 同上，保留换组、固定种子、自适应绘制和后台暂停 |
| scientific_chart | 图面拖动与缩放、信息面板 / 原始数据；新增键盘操作和指针清理 |
| sky_map | 同上；MapLibre 使用自己的地图相机，SVG 使用图像相机 |
| tracery | 换组、复现、停止、复制；新增保存后的按钮恢复，生成仍在可终止 Worker 中 |
| ipa | 可选取的原文本与随包音标字体；保留文字阅读交互 |
| ruby_annotation | 原生 Ruby / 注音和横竖阅读；不把读音从基本文字拆开拖动 |
| gloss | 逐词 / 词素保持成组换行和可选取文字，不增加自动释义行为 |
| syntax_tree | 保留横滑和结构文本展开；本轮未加入节点折叠或子树编辑 |
| dependency | 保留横滑、基本 / 增强关系与原始字段展开；本轮未加入依存修改 |
| annotated_text | 校勘和内部引用仍为气泡、外部点击关闭；知识库跳转沿用原路径，不把竖排正文套进图像相机 |

`mark.html` 整条消息网页预览与独立 Web UI 仍有不同覆盖，不能把 Android 31 类注册表理解为三个界面全部同等支持。独立 Web UI 的 workbench 仍有单独的 Mermaid 加载和交互实现，后续应单独同步本地资源与移动手势契约；本轮没有修改 Desktop 或实验性 Three.js。

## 文档依据与采用方式

| 来源 | 本轮采用的结论 |
| --- | --- |
| [MDN Pointer events](https://developer.mozilla.org/en-US/docs/Web/API/Pointer_events) | 捕获会改变后续事件目标；保留原目标，处理 pointercancel / lostpointercapture 和多指状态，按输入面约定 touch-action |
| [MDN wheel](https://developer.mozilla.org/en-US/docs/Web/API/Element/wheel_event) | wheel 增量有不同单位；应用相机归一化并限制一次缩放幅度 |
| [ECharts Event and Action](https://apache.github.io/echarts-handbook/en/concepts/event/) | 图例和 dataZoom 是引擎自身的事件 / action，外层不应吞掉点击或拖动 |
| [Vega View API](https://vega.github.io/vega/docs/api/view) 与 [Vega Embed](https://vega.github.io/vega-embed) | 状态恢复与 input events 留给 view，退出应 finalize，避免遗留定时器和外部监听 |
| [Leaflet 1.9.4 reference](https://leafletjs.com/reference-1.9.4.html) | 使用自身 dragging / touchZoom / keyboard 等 handler，重置视角与 remove 生命周期分开 |
| [Mermaid config](https://mermaid.js.org/config/schema-docs/config.html#securitylevel) | 改善浏览操作不以降低 strict 安全级别为代价；搜索中的新插件不是当前打包 10.9.8 的可用能力 |
| [Verovio CSS and SVG](https://book.verovio.org/interactive-notation/css-and-svg.html) | MEI 的 ID / 结构可为后续音符高亮提供基础；现有统一分页会复制 SVG，不能直接宣称已实现源码同步或播放 |
| [abcjs example generator](https://paulrosen.github.io/abcjs/overview/example-generator.html) | 音符选择 / click listener 属于可选后续能力；本轮优先统一跨四种谱面格式的阅读操作 |
| [xterm ITerminalOptions](https://xtermjs.org/docs/api/terminal/interfaces/iterminaloptions/) | 保留 disableStdin、scrollback 与 screenReaderMode，操作优化不把只读输出变为终端执行入口 |

AnySearch 用于多方向检索与原页提取，Tavily 交叉确认 Vega / Leaflet API，DeepSeek 交叉检索并读取 Verovio 原文。搜索中出现的第三方转载、未来版本和非官方同名站点没有用来替换已固定的运行依赖；未升级任何渲染库版本。

## 验证

生产 Release 源码编译和 **24 类、133 项 JVM 回归**通过，失败 / 错误 / 跳过均为 0。测试覆盖共用 WebView 策略和手势、图表、谱面、语言学、天文、终端、Markdown 表格 / 引用 / 图片等路径。

新增 `RendererInteractionTest` 直接调用生产构建器生成 **108 个**浅深色、内嵌 / 全屏 HTML 样例；原生的 markdown / latex / code / diff 分别用 JVM 与现有原生测试边界覆盖，不冒称浏览器结果。浏览器检查包含真实引擎的图例 / 选择信号、图像相机、保存后恢复和本地 Worker，结果保存在忽略的 `app/build/reports/renderer-interactions/`。

最终 **108 / 108** 页面场景通过，外部渲染请求 **0**。谱面回归 **16 组**有效长谱场景及非法输入回退通过，逐页检查 SVG / PDF 输入、选择末页、键盘翻页、横竖尺寸重排和消息导出的完整页面；全屏图像专项通过真实双指输入、锚点保持、短按目标、拖动后误点击抑制、滚轮、键盘及触摸取消。科学图面全屏专项 **4 组**、离线天文 SVG 手势专项 **2 组**通过。已检查 Mermaid、Graphviz 和全屏简谱截图。附加专项与全目录样例有重叠，不合并为“独立渲染器”数量。

复现：

```text
python scripts/check_renderer_interactions.py
python scripts/build_offline_render_device.py
python scripts/qa_render_controls.py --adb adb --serial <device> --install
python scripts/qa_offline_renderers.py --adb adb --serial <device> --allow-usb --smoke
```

设备脚本使用独立 Debug 包并验证安装包 ID；无线和已授权 USB 均可指定，`--allow-usb` 显式开放旧专项脚本的 USB 路径。`qa_render_controls.py --resume` 仅在 APK 哈希相同时复用已通过场景；`--case <fixture> --rerun --resume` 可重测指定场景。

浏览器使用本地 Edge / Chromium 和合成数据，不访问供应商。另补充科学图原始数据表的图标点击检查，确认目标名称保留在单元格，详情图标可定位对应目标。

### Android 真机验证

独立 Debug 包 `me.rerere.rikkahub.revised.offlinerenderqa` 使用固定合成上下文，设备为 vivo V2301A / Android 16 / WebView 150.0.7871.181，通过 USB ADB 连接。既有 QA / 正式版数据不参与验证。测试直接打开生产 `WebViewPage`，并从真实聊天卡片进入预览、返回聊天；网页按钮按 UI 树中的可访问名称定位，触控坐标来自 UI 树。

修复后的最终 Debug 包 **22 / 22** 场景通过，包含 3 组聊天卡片入口及其全屏子检查。覆盖 SVG / Mermaid / Graphviz / 铁路图 / 分子结构、数学及装饰图、ABC 长谱及 MEI、ECharts / Vega / Leaflet、Tracery、两种天文引擎、终端与 Ruby 注音的代表场景。原生控件验证缩放、恢复初始比例、翻页、信息面板及前后返回；SVG 的实际 ADB 拖动和双指输入通过，图像相机没有再次叠加页面缩放。

浅、深色装饰图与 MapLibre 的实际 PNG 均检查中央图面像素、完整 IEND 文件尾以及保存后继续操作；已人工查看保存后的装饰图和星图。ABC 整谱 PDF 实际导出 **8 页**，由独立 PDF 读取器确认页数与渲染器一致，并检查 EOF；取消 PDF / PNG 选择保持视角。系统文件创建和流写入为异步，脚本等待文件尾完整后才复制测试文件，避免把尚未写完的文件当作完成品。

另 **3 / 3** 离线专项通过，包含 Tracery 操作、Celestial 与 MapLibre 的真实拖动 / 双指 / 原生按钮、信息弹窗和原页资源检查。额外手势场景与上述代表场景有重叠，不作为新增渲染器数量。采集的独立测试进程日志未见 FATAL EXCEPTION、Fatal signal 或该包的 ANR；这不代表其他机型或长时间后台运行已覆盖。

固定 Canvas 导出脚本另有 **3 组浏览器专项**，检查 PNG 解码、布局保持、原元素恢复和解码中取消，外部请求为 0。报告与截图保留在忽略的 `build/reports/render-controls-device-20261201/`；系统生成的临时 PNG / PDF 在校验并复制到报告后删除。屏幕超时由脚本在 `finally` 中恢复，ADB 转发在每组结束后移除。TalkBack 朗读、外接键盘以及其他 Android / WebView 版本仍需独立验证。

## 后续可增强但未在本轮开放

- 语言学树的子树折叠、依存词 / 弧线联动及结构化复制：先定义稳定节点 ID、可访问名称和导出语义，避免单纯改色却不能说明关系。
- 乐谱按音符选择并关联原始 ABC / MusicXML / MEI：需要跨系统分页后仍有效的 ID 映射，不能只依赖被复制的 SVG 事件监听器；播放是另一项能力。
- 图形的节点搜索、定位与可访问数据表：优先使用真实结构，图像式 SVG 不自动推断知识图谱关系。
- 独立 Web UI 与整条消息 HTML 的预览、点击与离线资源策略对齐；不要一次性向其宣称完整 31 类能力。

## 同日后续：操作控件仅在全屏显示

代码块上的预览、源码切换、复制、保存等原生工具栏维持原样。图内操作控件改为按生产全屏标记显示：几何图的缩放 / 重置 / 播放 / 变换、Tracery 操作、谱面翻页及页码选择、Leaflet 缩放和 ECharts 自带 toolbox。科学图原先已只在全屏显示控制栏，沿用既有行为。地图署名、图例、提示和数据内容继续按原渲染规则显示。

谱面翻页按钮使用透明、无边框的图标，移除翻页栏上下内边距与按钮间隔，缩短页码选择框的横向内边距；栏高从约 52 降至 44 CSS 像素，同时保留 44 像素点击区域和键盘焦点指示。打印及消息长图导出显式隐藏翻页栏。

本次 Release 源码编译、133 项 JVM 回归、108 个浅深色 / 内嵌 / 全屏离线页面及 16 组长谱场景通过，外部渲染请求为 0。页面检查直接核验内嵌控件不可见、全屏控件可操作、谱面按钮边框为 0、栏高不超过 44 CSS 像素；已查看深色全屏简谱截图。前文 22 组真机记录对应上一批操作补齐和 Canvas 导出修复，本次未另行构建安装包或重复真机验证。
