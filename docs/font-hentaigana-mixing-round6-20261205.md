# 第六轮测字：Noto Serif Hentaigana 与日文字体混排

2026-12-05。完成本机原字库、Unicode、HarfBuzz 整形与离线浏览器测字。仅在忽略的 `build/` 目录保存字库和截图，不接入应用、不安装系统字体，不改变现有外语字体策略或模型字体映射。

## 固定字库与版本

新增测试对象为 **Noto Serif Hentaigana 1.000**，来自 Google Fonts 固定修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`。读取完整原 TTF 的 name 表确认版本，文件 **454,624 B，约 444 KiB**；799 个字形，621 条直接 Unicode 映射。

原字库为可变字体，`wght` **200–900，默认 200**；`OS/2.usWeightClass` 同为 200。本轮明确测 200、400、900，没有把名为 ExtraLight 的默认实例误当成固定的 400 字重。原文件的 Git blob SHA-1、SHA-256、大小及 OFL 1.1 均核验；JSON 保存精确来源和摘要。

复用此前已经下载并有 SHA-256 的八份日文字库，没有从 CDN 随机更换版本：

| 家族 | 实际内部版本 | 测试文件/字重 |
| --- | --- | --- |
| Klee One | 1.100 | Regular 400、SemiBold 600 |
| Shippori Antique | 2.001 | Regular 400 |
| Hina Mincho | 1.100 | Regular 400 |
| Kaisei Opti | 5.003 | Regular 400、Medium 500、Bold 700 |
| Zen Kurenaido | 1.001 | Regular 400 |

## 覆盖范围与缺口

集合及新增字符名称采用固定的 **Unicode 18.0.0 UCD**。Python 自带 Unicode 16.0.0 仅用于既有通用分析及 CJK 算法名称，不能用其“未分配”结果否认 Unicode 18 新增字符。

| 参考集合 | Noto Serif Hentaigana 直接 cmap |
| --- | --- |
| 286 个变体假名 U+1B001–U+1B11E | **286/286** |
| Kana Supplement 已分配字符 | **256/256** |
| Kana Extended-A 已分配字符 | **34/41** |
| Small Kana Extension 已分配字符 | **0/10** |
| Kana Extended-B 已分配字符 | **0/13** |

Kana Extended-A 缺 **U+1B11F（历史平假名 WU）及 U+1B123–U+1B128** 六项；后六项包括 KOTO/TOKI/TOTE/YORI 合字及另外的 NE/WI 字形。不要把“286 个变体假名齐全”表述成“所有历史假名齐全”。Kana Extended-B 主要是台湾语假名声调字符，也不能视为更多古日语变体假名。

Hentaigana 字库覆盖组合浊点/半浊点 U+3099/U+309A，但不承担常规日文汉字、普通假名、标点和踊字。本轮八份搭配字库本身均不覆盖这 286 个变体假名，二者应互补。

已有字库也存在自身缺口：Klee One、Shippori Antique 缺选定的 `〱/〲`；Hina Mincho、Kaisei Opti、Zen Kurenaido 缺更多纵向重复号，Hina Mincho 还缺 `ヾ`。Hina Mincho、Kaisei Opti、Zen Kurenaido 不直接覆盖本轮探针 `𠮷`。本机有些内容会由 Meiryo 等系统字体补足，不能将其计入候选覆盖。

Hentaigana 和八份搭配文件的 **format 14 UVS 映射均为 0**。`辻 + U+E0100`、`葛 + U+E0100` 原文保留，浏览器来源也有记录；基字可见不代表指定 IVS 字形已经正确。本轮没有接入或验证 IPAmj。

## 混排、组合与竖排

共构造 **32 个配置**：八份日文字库分别搭配 Hentaigana 200/400/900；400 另比较一种自然回退策略。

- **限定范围策略**：历史假名字体只用于 `U+1B000–U+1B16F` 及组合浊点，常规正文使用搭配字库。
- **自然回退策略**：日文字库在前、完整 Hentaigana 在后、系统字体兜底，测试 Hentaigana 400。

两者是本机测试夹具的策略比较，没有修改生产 CSS。浏览器 CDP 核验全部 286 个变体假名确实由原 Hentaigana 字库绘制，常规汉字/假名确实由目标日文字库绘制。字体来源接口本身也可能统计 `.notdef`，因此它与 cmap、无回退整形联合使用，不以“检测到自定义字体”替代缺字检测。

HarfBuzz 验证三个 Hentaigana 字重下的全 286 字形、浊点和半浊点序列没有缺字，纵向整形使用 Y 轴 advance。八份搭配字库的现代浊音 NFC/NFD 样本整形等价；没有对保存或复制的原文做规范化改写。

页面包含 16px 混排正文、22px 字形、28px 边界探针、单字/整词 Ruby、`vertical-rl`、竖排重复号、`text-combine-upright:all`、IVS、增补平面和组合字符。竖排超出容器时可横向滚动，分别保存开头、末尾截图，不把滚动区域外的文字当作丢字。

原文件没有 `vert/vrt2` 特性，不能据此断言直立假名无法竖排；实际布局及纵向整形均已验证。也不能由本轮成功推定所有复杂训点、禁则或古籍布局已支持。

## 本机结果与选择建议

**31 项核心断言、149 组整形记录、256 个浏览器场景通过。** 整形记录包含刻意的缺字/IVS 负向探针，不代表全部语料由每个字库支持。

256 场景为 32 配置 × 320/440px × 深浅色 × 100%/130% 字号。各页核验原文、选区、实际字体身份、Ruby/竖排样式与滚动、字号/字重和代表浊点墨迹边界。所测边界探针没有裁切，文档没有水平溢出；允许竖排内容在自己的容器中滚动。外部请求 **0**，JavaScript 错误 **0**。浏览器为 Chromium **153.0.8010.12**，FontTools **4.61.1**，uharfbuzz **0.57.0 / HarfBuzz 15.0.0**。

已人工查看八份字库的实际混排对照、深色窄屏 130% 和竖排首尾截图。Hina Mincho、Kaisei Opti 与历史假名的衬线正文氛围接近；Klee One、Zen Kurenaido 更适合手写注释气氛；Shippori Antique 的正文笔画更粗，同字号下与 Hentaigana 400 的笔画反差更明显。这属于本轮截图的视觉判断，不是覆盖排序。

建议以 **Hentaigana 400 + 日文正文 400** 作为下一阶段基准。200 在小字号下偏轻，900 与常规正文反差较大；500/600/700 正文应另测相近的 Hentaigana 中间字重，本轮只测了 200/400/900。16px 能显示，但辨别形近变体假名宜提供放大或较大字号。历史 WU、Unicode 18 新增合字、小假名、旧汉字及 IVS 仍需独立补充方案。

上述通过限定于本机离线浏览器及 HarfBuzz，不等同于 Android 原生、WebView、设备或导出已经通过。本轮不构建 APK、不进行真机测试或 GitHub 推送。

## 本机产物与复现

`build/historical-font-rounds6-7-20261205/` 保存固定下载 manifest、原 TTF、许可与 UCD；`round6/coverage.json` 为完整分析，`round6/browser-results.json` 为实际字体与布局证据，`round6/gallery.html` 为页面入口，`round6/comparison.png` 为八份字库混排对照。摘要见[机器可读结果](font-hentaigana-mixing-round6-20261205.json)。

```sh
python scripts/test_historical_font_candidates.py --round 6 --source build/historical-font-rounds6-7-20261205 --output build/historical-font-rounds6-7-20261205/round6 --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps
node scripts/verify-historical-font-candidates.cjs build/historical-font-rounds6-7-20261205/round6
```

脚本只读取已经准备的本地资源，不自动下载。需要 FontTools、uharfbuzz 和现有 Playwright。`--comparison-only` 可只重建对照图。下载字库及大体积截图均保持忽略状态。

来源：[固定 Hentaigana 文件与元数据](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notoserifhentaigana)、[Noto 上游发行](https://github.com/notofonts/hentaigana/releases)、[CODH 286 字符集合](https://codh.rois.ac.jp/char-shape/hentaigana/noto-serif/)、[Unicode 18.0.0 UCD](https://www.unicode.org/Public/18.0.0/ucd/)、[W3C 日文排版](https://www.w3.org/TR/jlreq/)。研究经 AnySearch 与 Tavily 交叉核验，版本与覆盖以本轮实际文件为准。
