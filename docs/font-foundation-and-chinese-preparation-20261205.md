# 字体 P0 基础与简繁中文 P1 处理

后续状态：四款已选 GB/TC/Klee/Hina Regular 已正式随包并收紧内容与语言范围，见[正式接入记录](bundled-local-fonts-20261205.md)。本文件的前置测字、PLANNED 或仅测试包描述保留其当时的验证范围。

2026-12-05。实施[字体待办](font-audit-backlog-20261205.md)中的 P0 基础，并处理本轮简繁中文选择所涉及的 Regular、共形字与 UVS 事项。简体固定为 **LXGW WenKai GB Regular 1.530**，繁体固定为 **LXGW WenKai TC Regular 1.530**。

两款中文字体目前为**已选择、已验证的待接入资源**：完整原文件只装入独立测试 APK，用于真机测字；应用主包没有加入中文 TTF，模型仍只能选择 `caveat`。不会因模型输出字体 ID 而下载资源、启用候选或修改全局设置。

## P0 的实现

| 事项 | 本轮改动 | 验证边界 |
| --- | --- | --- |
| F-001 安全截断 | 校勘标题、见证本、注号和缺文说明改为完整字素/保守整形簇截断；保持原 UTF-16 长度预算，向下取完整边界 | 增补假名、CJK+IVS、NFD、ZWJ Emoji、组合卢恩和天城文；原消息与链接偏移不改 |
| F-002 同源注册 | 新增规范字体 manifest，生成 Kotlin 元数据与 CSS；状态区分 READY/PLANNED/DISABLED/INVALID；能力 JSON 仅公布可用资源 | 构建拒绝文件缺失、大小/哈希异常和生成文件版本漂移；运行时后台复核，不在每条消息中读文件 |
| F-003 组合回退 | 局部样式按完整簇应用；跨 HTML 元素的半个簇撤掉字体指令；数学/符号回退不切割组合重音、ZWJ 或 IVS | 不改写字符；显式词组标记保持整段字体，工具提示建议按词或词组使用；不宣称系统分段器为固定 Unicode 18 |
| F-004 字形空间 | 原生复用 Compose 字体解析缓存，按实际 Paint 字形边界补两侧空间与行高；WebView 等字体就绪后测实际墨迹，逐行保留边界 | 普通段落不全局加行距；Ruby/公式继续用已有实际对象测量，局部字体不覆盖 Ruby/IPA/代码/公式的专用路径 |
| F-005 资源与预算 | 初期只保留已有 Caveat；新增字体对象缓存上限 8，按需实例化；已有 Caveat FontFamily 复用 | 主 APK 的原字库文件保持一致，新增 TTF 为 0；记录独立 Debug 的实际 APK、首次显示、PSS 和滚动帧数据 |
| F-006 既有兼容 | 保留 Caveat 2.000、全局字体、数学花体/箭头、Emoji 与源码隔离；未知/未安装字体保留文字 | 当前字体及既有原生/WebView 路径回归通过；尚未接入的其他候选仍须单独验收 |

核心文件：

- [TextClusters.kt](../app/src/main/java/me/rerere/rikkahub/utils/TextClusters.kt)：UTF-16 索引与完整簇边界，采用平台 `\X` 并保守合并 joiner/virama 等序列；不做规范化。
- [字体 manifest](../app/src/main/assets/html/renderers/local-fonts-manifest.json)、[生成器](../scripts/generate_local_font_catalog.py)、[生成元数据](../app/src/main/java/me/rerere/rikkahub/data/render/LocalFontCatalog.kt)：一个字体身份来源，具体版本、字重、哈希、说明、限制和交付状态。
- [LocalFontStyles.kt](../app/src/main/java/me/rerere/rikkahub/data/render/LocalFontStyles.kt)、[LocalFontFamilies.kt](../app/src/main/java/me/rerere/rikkahub/ui/theme/LocalFontFamilies.kt)：不可用状态过滤、后台完整性检查、按需字体缓存。
- [LocalFontText.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/LocalFontText.kt)、[LocalFontInk.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/LocalFontInk.kt)、[WebView 字体边界和度量](../app/src/main/assets/html/renderers/local-font-metrics-v1.js)：原生与浏览器保护。

正常运行使用构建时已验证的随包快照，后台复核成功不改变注册状态、不触发一次无意义的字体切换。发现坏资源时移除其局部可用资格；未公布的中文候选不会被访问。未来用户侧启用/卸载字体包的设置入口不在本轮范围。

## 简繁中文 P1 结论

| 项目 | GB Regular | TC Regular |
| --- | --- | --- |
| 精确文件 | `LXGWWenKaiGB-Regular.ttf` | `LXGWWenKaiTC-Regular.ttf` |
| 内部版本 | 1.530 | 1.530 |
| 原文件大小 | 26,170,696 B | 15,341,148 B |
| SHA-256 | `5561d48097d92e5ab99fe7b1459d381bbcdff533bfc479207b089c6860c3990e` | `6662480a3f95b4a90c80b189c679617a48adce3a505118a6af63ce5a482b83fa` |
| 原生字重 | 400 | 400 |
| `ｌ` U+FF4C | 直接 cmap 存在，真机字形检查通过 | 直接 cmap 存在，真机字形检查通过 |
| 显式 UVS | 41 项 | 41 项 |
| 当前应用状态 | PLANNED，未公布给模型 | PLANNED，未公布给模型 |

**F-101：排除 TC Medium。** 测试的 Medium 1.530 确认 U+FF4C 为 `.notdef`；选择 Regular 解决本次接入文件选择问题，没有修补或篡改上游字体，也没有把 Medium 宣称为已经修好。

**F-102：保留 TC 共形字事实。** `真/眞`、`為/爲`、`緒/緖` 在 TC 原文件中共用字形；元数据明确其不适合忠实字形校勘。`臺/台`、`裏/裡` 仍为不同映射。显示、选区和原文保持不同码点，不能用字体选择代替地区字形规范。

**F-106 的中文部分：逐序列确认。** 两款原字库各 41 项 UVS 已完整枚举；选定的 `辻 + U+E0100`、`葛 + U+E0100` 不在映射内。源序列保留，不能把基字显示或平台 `hasGlyph` 返回成功解释为 IVS 已正确。旧汉字/IVS 的完整字形方案，以及未接入的日文字体/Hentaigana 部分继续留在 F-106/F-303，不勾成全部完成。

本轮没有选择 Screen 作为未来简体资源，也没有加入 TC Light/Medium 或伪造 Bold。切换简繁由明确的具体字体/用户选择表达，不根据汉字码点自动猜地区、不自动转换原文简繁。

## 资源交付与撤回

两款选定原文件共 **41,511,844 B，约 39.59 MiB**。在测试 APK 中实际压缩后的两项字体合计 **23,928,672 B，约 22.82 MiB**；这只统计 TTF 条目，不是将来正式 APK 的完整增量或内存消耗。

生产阶段先保留元数据和 PLANNED 状态，后续再决定随包还是用户明确安装的本地字体包。保留完整原文件和许可，不按区间盲目裁字。测试资源和原 OFL 文本由脚本暂存到忽略目录，只有专用 init script 会将其纳入测试 APK；普通构建不依赖本机下载目录。

撤回某个新增字体时，将其维持 PLANNED/禁用状态或从可用快照移除即可；已有消息标记按未知 ID 回退，文字和链接保留。若回退本轮代码，按文件/补丁选择性撤回，不重置整个工作区；原有其他模块改动不属于本轮。

## 验证与复现

最终结果和原始证据位置见[验证摘要](font-foundation-verification-20261205.json)。核心验证包含：

- JVM：安全截断、原文/注解保留、状态过滤、规范元数据一致性、跨 DOM 字簇、字体/源码隔离、Markdown/GFM、公式/Ruby 对象等。
- 离线浏览器：现有局部字体、符号、学术正文及新混排夹具；新夹具含表格、引用、选择、导出准备、深浅色、320/440px、100%/130%。透明学术 WebView 的截图使用与宿主一致的主题底色。
- 真机：V2301A，Android 16 / SDK 36，Google WebView 150.0.7871.181；仅独立 `.revised.fontfoundationqa` 包、合成文本和测试 APK 内的 GB/TC 原字库。
- 前台预算：在实际保持显示的测试页采集 `gfxinfo` 和 `meminfo`。测试进程退出后的无效帧/内存记录不纳入性能结论。

最终离线构建与 **91 项 JVM 回归、102 个离线浏览器场景、3 项真机仪器测试**通过；浏览器检查未产生外部请求或 JavaScript 错误。最终主 APK 为 108,234,011 B，其中现有 TTF/WOFF2 的条目、大小和压缩大小与基线一致，全部字体内容与本地源文件一致，没有加入 GB/TC 字库。

实际前台对照使用相同的 40 段合成文本和 18 次短滑动，只切换是否带有 `caveat` 局部标记。每组各运行一次，测试包及设备相同；下表属于 Debug 页面采样，不是正式版性能承诺或独立字体成本。

| 指标 | 局部字体 | 无局部字体标记对照 |
| --- | --- | --- |
| 采集帧数 / 卡顿帧 | 298 / 5（1.68%） | 302 / 3（0.99%） |
| P95 / P99 | 11 / 22 ms | 11 / 16 ms |
| 冷 Activity 启动 TotalTime | 1,618 ms | 1,539 ms |
| 首次前台 PSS | 513,796 KiB | 556,391 KiB |
| 三轮滑动后的 PSS | 400,349 KiB | 406,651 KiB |

仪器测试的 120 行首次就绪为 **509 ms**；GB/TC 在测试进程中首次通过 `Typeface.createFromAsset` 打开的测量值分别为 **119.76 / 65.14 ms**，不能等同于物理冷读或完整首屏耗时。仪器测试的整进程 PSS 在 432,308–740,923 KiB 间波动，前台对照则在滑动后下降；这些证据不足以确定泄漏或将差值归因于字体。后续实际启用中文字库时仍需单独测量其加载、持有和释放。

原始预算在 `build/font-foundation-20261205/device/foreground-budget/` 与 `foreground-control/`，仪器证据在 `device/files/font-foundation/`。这轮真机使用 USB，结束后已核对亮屏超时恢复为 600,000 ms、插电保持亮屏恢复为 0。

首段显示耗时包含 Compose/测试初始化，不称为纯字体加载时间。PSS 是整个 Debug 进程的采样，仪器测试期间可因图形/原生分配和 GC 明显浮动；单次测试不能诊断泄漏，也不能推定正式版等量内存。后续正式启用 GB/TC 仍须测后台装载、字体包安装/卸载、长文本与导出。

```sh
python scripts/generate_local_font_catalog.py --check
python scripts/verify_chinese_font_plan.py --dependencies build/font-fontid-20261204/python-deps

# 仅测试 APK 暂存中文原字库与 OFL，不加入应用主资源
python scripts/verify_chinese_font_plan.py --dependencies build/font-fontid-20261204/python-deps --stage-device-assets

python scripts/build_qa.py :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --tests '*LocalFont*Test' --tests '*Academic*Test' --tests '*UnicodeSymbolTextTest' --tests '*TextClustersTest' --init-script scripts/font-foundation-qa.init.gradle --offline --max-attempts 1 --heap-mib 1536
node scripts/verify-local-fonts.cjs
node scripts/verify-font-foundation.cjs
node scripts/verify-symbol-typography.cjs
node scripts/verify-academic-prose.cjs

python scripts/qa_font_foundation.py --serial SERIAL --install --apk APK --test-apk TEST_APK
python scripts/qa_font_foundation.py --serial SERIAL
python scripts/capture_font_budget.py --serial SERIAL
python scripts/capture_font_budget.py --serial SERIAL --control
```

本机编译使用既有资源仓库、离线缓存、单工作进程、Gradle 1536 MiB、测试堆 384 MiB。所有新脚本为 Python/Node，不新增 PowerShell 测试流程。本轮没有发布、推送 GitHub、覆盖 QA/正式版或改变现有外语字体选择。
