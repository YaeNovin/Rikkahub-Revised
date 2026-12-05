# 拉丁字体第五轮测字：哥特视觉与扩展拉丁参考

2026-12-05。测试 **Pirata One、UnifrakturMaguntia、Literata、Alegreya Sans**。用户所写 `Priata One` 按既有候选清单和官方字体名称解析为 **Pirata One**。本轮只做本机测字，不接入应用、不安装到系统，不改变已有普通字体或局部字体映射。

前两款用于哥特/历史视觉比较，后两款用于扩展拉丁与正文阅读参考，不能因风格相似就认为它们覆盖同一文献范围。

## 实际版本、字重和体积

采用固定 Google Fonts 源码修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`。18 份完整 TTF 均核对官方 Git blob SHA-1 和大小，另记录 SHA-256。版本来自实际 name ID 5：

| 家族 | 内部版本 | 本轮文件与实例 | 字形 / cmap |
| --- | --- | --- | --- |
| Pirata One | **1.001** | 静态 400，1 文件 | 386 / 382 |
| UnifrakturMaguntia | **2010-11-24** | Book/400，1 文件 | 270 / 247 |
| Literata | **3.103** | 正体、斜体 2 个可变文件，各测 6 个轴组合 | 正体 1,789、斜体 1,769 / 1,163 |
| Alegreya Sans | **2.004** | 7 个字重 × 正体/斜体，共 14 文件 | 正体 2,109、斜体 2,119 / 1,235 |

UnifrakturMaguntia 的原版本字符串末尾空格保存在 JSON，表格去掉空格以便阅读。所有文件都是具体固定版本，不代表当前上游最新版本。

**Literata** 实际轴为 `opsz` **7–72，默认 12**；`wght` **200–900，默认 400**。正体/斜体各测默认、字重最小/最大、光学尺寸最小/最大、700 字重，共 12 个实例。两轴的边界分别测试，没有声称穷尽轴空间或全部交叉组合。

**Alegreya Sans Thin 存在元数据差异**：官方 METADATA 把 Thin / Thin Italic 配为 **100**，但这两个原 TTF 的 `OS/2.usWeightClass` 是 **250**。其余为 300、400、500、700、800、900。浏览器按官方 100 配置映射至原 Thin 文件，并核验实际 PostScript 字体身份；测试没有改写二进制，也没有把 250 当成新增字重。

| 家族 | 原字库总大小 |
| --- | --- |
| Pirata One | 56,316 B |
| UnifrakturMaguntia | 88,508 B |
| Literata，正体 + 斜体 | 1,857,860 B |
| Alegreya Sans，14 文件 | 3,749,252 B |
| 合计 | **5,751,936 B，约 5.49 MiB** |

这是本机完整原文件体积，不是建议打包量或 APK 增量。字库均仅存于忽略目录。

四家许可证均核验为 **SIL OFL 1.1**，包含各自版权及保留名称条件。搜索结果中有站点把 UnifrakturMaguntia 标成 GPL；固定来源的 `OFL.txt` 与本轮字体 name ID 13 均明确为 OFL，应按实际再分发文件附带许可证处理，不能照搜索摘要改标。

## 拉丁、希腊与西里尔覆盖

| 参考集合 | Pirata One | UnifrakturMaguntia | Literata | Alegreya Sans |
| --- | --- | --- | --- | --- |
| ASCII 可打印 | 95/95 | 95/95 | 95/95 | 95/95 |
| CP1252 西欧 | 215/217 | 216/217 | 217/217 | 217/217 |
| CP1250 中东欧 | 217/217 | 164/217 | 217/217 | 217/217 |
| CP1254 土耳其 | 213/215 | 208/215 | 215/215 | 215/215 |
| CP1257 波罗的海 | 208/210 | 163/210 | 210/210 | 210/210 |
| CP1251 西里尔 | 126/221 | 127/221 | **221/221** | **221/221** |
| 越南语声调 U+1EA0–U+1EF9 | 6/90 | 0/90 | **90/90** | **90/90** |
| 现代希腊字母参考 | 1/69 | 0/69 | **69/69** | **69/69** |
| 中世纪选定字符 | 2/25 | 4/25 | 2/25 | 2/25 |
| IPA 选定符号 | 7/48 | 5/48 | 12/48 | 10/48 |
| 组合拉丁小写字母 U+0363–U+036F | 0/13 | 0/13 | 0/13 | 0/13 |

参考集合为明确定义的码点集合和 codec 解码集合，不是语言或国家标准完整认证；IPA 48 项与中世纪 25 项也只是选定探针，不代表完整 IPA/MUFI 标准。

**Pirata One** 主要适合哥特标题。CP1252 缺 `¼/¾`，古典拉丁样本缺 `ȳ`，没有 `ſ` 长 s；越南语、希腊、西里尔和历史缩写需回退。其 `kern` 在本轮部分语料发生变化，但无 `liga/rlig/hlig` 标签，不能照外观推定历史合字功能。

**UnifrakturMaguntia** 的 CP1252 缺 `÷`；古典拉丁长短音样本缺 `ā/ă/ē/ĕ/ī/ĭ/ō/ŏ/ū/ŭ/ȳ` 等，扩展拉丁覆盖有限。中世纪探针命中的 4 项为 `ſ/ꝛ/þ/ð`，仍缺 `ꝑ/ꝓ/ꝗ/ꝯ/ƿ/ȝ` 等，不能替代专门文献字库。

**Literata、Alegreya Sans** 完整覆盖本轮西欧、中东欧、土耳其、波罗的海、西里尔、越南语和现代希腊参考集合。原生正体与斜体的本轮古典拉丁样本（含 `ȳ`）、罗马尼亚 `Ș/Ț`、多调希腊及西里尔句子都没有缺字。它们的历史探针仍只命中共用 `þ/ð`，连长 s 都不在直接 cmap 中；正文阅读覆盖广，不等于完整中世纪文献支持。

四款都不是完整 IPA、历史缩写或组合上标字母字库。CJK、Emoji、数学花体及部分历史字符会交给系统回退，有些本机负向样本仍显示缺字框，已保留记录。图上文字可见不能当作候选字体原生支持。

## Unicode、组合和整形

全部 28 个实例的代表 `é` NFC/NFD 等价。Pirata One 虽没有 U+0301 直接 cmap 映射，HarfBuzz 能把测试的 NFD `e + acute` 合成为字体已有的 `é`；因此“没有单独组合符”不能直接推导“所有 NFD 都失败”。

Literata、Alegreya Sans 在所测实例中通过全部 90 个越南语声调字母 NFC/NFD、代表 `ớ` 与可规范重排组合序列的字形/定位等价检查。源文保持原样，没有进行 NFKC、去除变音符、替换土耳其字符或把普通字母转换为数学哥特字符。

cmap、无回退 HarfBuzz 和带系统回退的浏览器三层结果分开保存。整形簇以 Unicode 标量偏移记录，保留增补平面和 ZWJ/ZWNJ，不按 UTF-16 半个代理项切割。

## UnifrakturMaguntia 的历史合字与边界

本轮实际 OpenType 行为已验证：

- **`rlig` 必要合字**：`ch/ck/ſt/tz` 在关闭普通 `liga` 后仍保留；同时关闭 `liga/rlig` 才改变。
- **`liga` 普通合字**：`fi/fl/ff` 随 `liga` 关闭而拆开。部分长 s、`ſch` 和其他合字也在文件规则中，但不可据此认定全部历史拼写均正确。
- **`hlig` 历史缩写**：开启后 `mm/nn` 会变成带横线的收缩形式；视觉字形变化不会改写 DOM 原文。
- **字距**：在本机 Chromium 从正常字距改为 `.15em` 后，`ch ck ſt tz fi fl` 的实际字形数从 **11 变为 13**，对应 `fi/fl` 两组拆开，必要合字保留。深浅色、缩放与两种屏宽共 8 组检查通过。此结论限定本机浏览器，不直接代表 Android 原生文字栈的同样表现。

官方介绍提到 OpenType、AAT 和 Graphite。**本轮固定 TTF 实际含 GSUB/GPOS，未含 AAT `morx/mort` 或 Graphite `Silf` 等表**；因此只宣称验证 OpenType，没有声称多种整形引擎均已验证。搜索中“缺少 OpenType 功能”的笼统介绍也与实际文件不符。

本轮没有自动把普通 `s` 改成 `ſ`，也没有套用现代词形到历史拼写。长 s、词内断连与缩写规则需由源文和排版语境决定，不能只看字库分类。

## 阅读字体、可变轴与小型大写

Literata 的正体与斜体都实际测试了 `wght/opsz`。八组轴变化在 HarfBuzz 中改变字形/定位，在浏览器中也改变同一探针的 advance，确认不是只声明了 CSS。光学尺寸保持显式设置，`font-optical-sizing:none`，避免字号缩放自动覆盖本轮轴值。

Literata 的 `smcp/c2sc`、数字、连字和部分 stylistic set 在语料中有实际变化；Alegreya Sans 的小型大写、连字、数字与部分 stylistic set 同样有变化。特性标签存在但本轮语料切换不变，不自动判成失效；默认 oldstyle/lining 取向与样本也会影响对照结果。

这两款作为普通阅读参考，仍遵守此前约定：本轮不把衬线/无衬线普通字体加入模型的艺术字体映射，不修改全局字体。若未来加入用户侧阅读选项，应单独讨论具体字重、斜体、光学尺寸和覆盖范围。

## 窄屏、深浅色和可读性

共 **18 个文件、28 个整形/浏览器实例**。全部实例测试 440px 下的深浅色 × 100%/130% 字号，共 112 场景；六个默认 400 正体/斜体实例再补 320px 的相同组合，共 **136 场景**。没有声称全部字重和轴组合都测了 320px。

页面含 16px 阅读段、24px 语料、32px 标题和中外文局部混排，保持 1.9em 行高，关闭合成字重/伪斜体。每页核验 PostScript 实际来源、原文、原生字重/斜体、轴设置、基线及实际像素边界。所测墨迹探针无上下裁切或触屏边缘，页面无水平溢出；不是所有字符任意混排都不会重叠的保证。

| 全部测试实例中的探针边界 | 左侧最大超出占位 | 右侧最大超出占位 | 无缺字语料最大墨迹高度 |
| --- | --- | --- | --- |
| Pirata One | 0.133em | 0.101em | 1.245em |
| UnifrakturMaguntia | 约 0.468em | 约 0.312em | 约 1.141em |
| Literata，含斜体与轴变化 | 0.309em | 0.335em | 1.501em |
| Alegreya Sans，含全部字重/斜体 | 0.477em | 0.156em | 1.357em |

部分极值来自单独组合符，不能直接当作正常词语所需 padding；这些也不是全字库所有特性的上限。

实际对照中，Pirata One 在大标题上有直接、紧凑的哥特效果；UnifrakturMaguntia 更像旧式 Fraktur 印刷，长 s 和历史合字也增加辨认成本。两者的 16px 长段落不适合作为默认聊天阅读字体。Literata、Alegreya Sans 的 16px 更适合作为阅读比较；Alegreya Sans Thin 在小字号、尤其深色背景上偏细，不建议作为默认正文。

## 完成情况与选择建议

- **3,949 组整形结果**已采集，含负向缺字与特性开关，不能表述为全部文字均支持。
- **15,785 次单字边界探针**；**561 项核心断言**及 **8 项轴变化检查**通过。
- **136 个浏览器场景**、8 项浏览器轴变化和 **8 项 Fraktur 字距检查**通过；外部请求 0、JavaScript 错误 0。
- 本机脚本语法、Unicode/UTF-8 LF、报告与字库哈希已检查；本轮没有构建 APK、做真机或向 GitHub 上传。

选型可分两条：**Pirata One** 用于较轻量的哥特标题；**UnifrakturMaguntia** 用于需要长 s 和特定历史合字的氛围短文。若目标是可靠呈现完整古文献，这两款和本轮阅读参考均不够，应继续评估专门文献字体，不能用“黑字体”标签代替覆盖证据。

**Literata** 适合文学阅读和需要光学尺寸调整的比较；**Alegreya Sans** 适合人文无衬线阅读与多字重参考。完整家族体积较大，未来即使决定接入，也应按实际使用选择具体文件、授权和缺字策略，而非自动打包全部 18 文件。

## 本机产物与复现

忽略目录 `build/latin-gothic-reference-round5-20261205/` 保存原字体、许可证和下载 manifest。`report/coverage.json` 为完整 cmap/特性/字形/定位，`report/browser-results.json` 为实际来源、字距与像素范围，`report/gallery.html` 为逐实例截图入口，`report/comparison.png` 为四家族对照图。图与字体不随文档自动上传。

```sh
python scripts/test_latin_gothic_reference.py --manifest build/latin-gothic-reference-round5-20261205/test-manifest.json --output build/latin-gothic-reference-round5-20261205/report --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps
node scripts/verify-latin-gothic-reference.cjs build/latin-gothic-reference-round5-20261205/report
```

FontTools 4.61.1、uharfbuzz 0.57.0 / HarfBuzz 15.0.0、Unicode 16.0.0、Chromium 153.0.8010.12。依赖复用前轮忽略目录，没有全局安装；该版本不代表 Android 内部使用同一整形器。测试脚本只读本地字库，不联网下载或操作系统字体目录。

资料经 AnySearch、Tavily 交叉检索，介绍再以固定源码确认：[Pirata One](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/pirataone/DESCRIPTION.en_us.html)、[UnifrakturMaguntia](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/unifrakturmaguntia/DESCRIPTION.en_us.html)、[Literata](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/literata/DESCRIPTION.en_us.html)、[Alegreya Sans](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/alegreyasans/DESCRIPTION.en_us.html)。机器可读的精简结果见 [JSON](font-latin-gothic-reference-round5-20261205.json)。
