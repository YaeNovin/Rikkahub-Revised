# 字体与编码扩展讨论：古日语、卢恩及其他历史文字

2026-12-05。范围为代码检查、Unicode/排版标准、字体上游资料和发展方向讨论。本轮不修改生产代码，不下载新字库，不宣称这些候选已经通过字形、Android 或设备验证。已有五轮测字结果保持独立。

## 建议方向

先补强原文、字素簇、字形选择和方向的共同基础，再分别测试 **Noto Serif Hentaigana** 与 **Noto Sans Runic / BabelStone Runic**。普通现代日文、变体假名、旧汉字/IVS 应组合使用相应字库；不用一套艺术字体承担全部古日语。卢恩以标准 Unicode 字符的文字显示开始，再讨论特定时期字形、组合卢恩和碑铭布局。

“古日语”此处按广义古典日语内容讨论。若严格指上代日语，应与中古、近世等时期区分；变体假名、历史假名遣、草书手稿并不只属于一个时期，也不等于某种字体样式。

## 当前代码与实际字库

现有 [学术正文](academic-prose-rendering.md) 已支持无围栏 Ruby、`vertical`、`tcy`、校勘/异文、缺文和补字，源文与显示分离。竖排与复杂校勘走既有离线 WebView，较简单的正文可走原生路径。

本轮直接查看了：

- `AcademicProse.kt`：Ruby、竖排、校勘和受控 `span data-font` 的净化/重建。
- `NativeAcademicProse.kt`：遇到复杂竖排、校勘等时回退至 WebView。
- `academic-prose.css`：`writing-mode`、`vert/vrt2`、Ruby 与 `text-combine-upright`。
- `LocalFontStyles.kt` / `LocalFontText.kt`：目前只有具体字体 ID **`caveat`**，未知 ID 继承正文，不接受外部字体路径或 URL。
- `UnicodeSymbolText.kt`：现有符号回退按码点遍历，明确处理数学与技术符号；没有为本轮历史文字建立专门的字体路由。

同时只读检查三份实际随包字体的直接 cmap。参考集合来自本机 Python Unicode 16.0.0；不能据此声称应用的所有 Unicode 支持版本都是 16，也不能用它枚举新版本新增字符：

| 实际随包文件 | 变体假名选定集合 U+1B001–U+1B11E | Runic 的 UCD16 已分配字符 | Ogham 的 UCD16 已分配字符 | Gothic 的 UCD16 已分配字符 |
| --- | --- | --- | --- | --- |
| Caveat.ttf | 0/286 | 0/89 | 0/29 | 0/27 |
| NotoSansMath-Regular.ttf | 0/286 | 0/89 | 0/29 | 0/27 |
| NotoSansSymbols2-Regular.ttf | 0/286 | 0/89 | 0/29 | 0/27 |

这是字库检查，不是真机缺字复现；系统字体仍可能补字。结论是**现有离线符号字库不能保证这些文字跨设备一致显示**，不能因为已经打包 Symbols 2 就视为卢恩已支持。此前中文/日文候选测字也已经发现历史假名和变体假名缺口。

## 古日语需要分开处理的内容

| 层次 | 示例/范围 | 需要补强的部分 |
| --- | --- | --- |
| 历史假名遣 | `ゐ/ゑ/ヰ/ヱ`、原有送假名与拼写 | 保留拼写；现代读音或转写作为额外注释，不替换原文 |
| 变体假名 | Kana Supplement、Kana Extended-A 中已编码字符 | 专用字库、字母表/字母来源、现代读音注释 |
| 上代特殊假名遣、万叶假名 | 以汉字表音及文献中的类别区别 | 保存字形来源与语言学标记；不能靠换字体或自动把现代假名“古风化” |
| 旧汉字/异体字 | 旧字体、生僻字、基字 + IVS | 日文字形、具体 IVS 集合和 format 14 映射；基字可见不等于选定异体已正确 |
| 竖排与注音 | Ruby、踊字、纵中横、竖排标点 | 保留已有入口，补复杂注音、禁则、重叠及导出验证 |
| 古典籍手稿 | 连绵、散写、合字、训点 | 原件图像与释文对照；必要时按区域记录，不能只靠字体重现笔迹 |

### 编码范围

本次读取的 Unicode 核心说明区分：

- **Kana Supplement：U+1B000–U+1B0FF**。
- **Kana Extended-A：U+1B100–U+1B12F**。
- **Small Kana Extension：U+1B130–U+1B16F**，包含额外小假名，其中部分与古日语用途有关，不等于全块都是古日语专用。
- **Kana Extended-B：U+1AFF0–U+1AFFF**，主要编码台湾语假名所用声调符号；不能按名字把它当作“更多古日语变体假名”。

CODH 将 **U+1B001–U+1B11E 的 286 个字符**作为变体假名展示集合。Unicode 将 U+1B001 命名为 `HIRAGANA LETTER ARCHAIC YE`，并赋予 Hentaigana E-1 别名；其后 U+1B002–U+1B11E 是另 285 个变体假名。计数口径需要说明，不应在清单里产生重复的 E-1 字符。

这些字多位于增补平面。例如 U+1B006 `𛀆` 是一个 Unicode 标量，在 Kotlin/Java 的 UTF-16 中占两个代码单元。它的字母来源“以”和现代读音“い”应作为映射或注释保留，不能把原字符替换为“以”或“い”。同一读音可有多个字母来源和不同字形，通常没有唯一逆向转换。

### 优先字体资源

| 候选 | 本轮确认的版本口径 | 作用与边界 | 许可证 |
| --- | --- | --- | --- |
| **Noto Serif Hentaigana** | 上游 Release **v1.000**；固定 Google Fonts 元数据为 `wght` 200–900 | 变体假名首选测试对象；需与普通日文汉字/假名字库组合，不能据名称宣称所有 Kana 扩展块全覆盖 | OFL 1.1 |
| **IPAmj 明朝** | 官网发布 **006.01** | 广泛日本汉字与 Moji_Joho IVS 参考；不是连绵/草书或完整变体假名字体 | **IPA Font License 1.0** |
| 既有日文候选 | 以此前实际测字版本为准 | Klee One、Hina Mincho 等可比较常规正文/注音的风格，覆盖不足处需专用回退 | 逐字体沿用已核验授权 |

上述新增候选版本来自发布页/元数据，**不是本轮下载后读取 name 表的结果**。Noto Hentaigana 的发布页显示原仓库已归档，后续应固定具体发行或 Google Fonts 修订，而非依赖某个 CDN 的 `latest`。CODH 页面、Fontsource 包及不同发行所列字形/字重数量不完全一致，必须测具体文件。

IPAmj 官网的字体版本 006.01 与 MJ 字符信息表 006.02 是不同资源版本，不能当作字体已经升级到 006.02。其许可证也不是 OFL；若复用字母来源、字形图或 MJ 数据表，需另看数据/图片授权，不能沿用字体授权一概打包。

### 排版发展方向

继续复用现有正文语义，但区分单字 Ruby、整词 Ruby 与熟语 Ruby。长读音、双侧注音、训点位置、跨行禁则、竖排两格重复号，都需要专门语料；把 `vert/vrt2` 打开并不能完成这些任务。W3C JLReq 也区分 mono-ruby、group-ruby、jukugo-ruby，而非一种注音布局通吃。

完整连绵与原件忠实度要求更高时，建议“原件图像/局部字形 + Unicode 释文 + 现代读法/校注”并存。现代假名到历史字形没有唯一映射，不建议让模型按装饰效果随意更换字母来源；明确的娱乐性仿古生成应与真实文献转写区分。

## 卢恩与其他历史文字

卢恩是书写系统，不是把 ASCII A–Z 换成花体的样式。现代英文、古诺斯语与不同 Futhark 系统之间不存在通用的一对一替字表。字符、转写、音值和翻译应分别表示；转写不应伪装成翻译。

### 卢恩优先从标准 Unicode 开始

**Runic：U+16A0–U+16FF**。Unicode 的说明涉及 Elder Futhark、Younger Futhark、盎格鲁-弗里西亚及中世纪等体系；部分长枝/短枝字形已编码为不同字符，另一些差异属于字体或碑铭变体。

Unicode Runic 的默认方向是**强 LTR**，适合现代学术转写。历史碑铭还可能从右到左、交替行向或沿物体边缘书写，不能因为文本外观像卢恩就自动 RTL。文本次序、镜像字形、旋转和沿路径排版是四种不同需求。

| 字体候选 | 官网/上游版本 | 适合的比较方向 |
| --- | --- | --- |
| **Noto Sans Runic** | Release **v2.002** | 标准 Unicode 卢恩的显示基准，优先验证字库本身覆盖与跨端回退 |
| **BabelStone Runic** | 官网版本记录 **7.004** | 更深入的组合卢恩、镜像及完整通用字符显示比较 |
| **BabelStone Runic Elder Futhark** | 官网版本记录 **3.005** | 明确限定 Elder Futhark 的时代字形比较；不应视为整个 Runic 块的全覆盖字库 |

以上公开资源按 OFL 1.1 提供，但本轮未下载核验二进制；版本与覆盖应在下一轮测字重新确认。BabelStone 的不同命名字库各有范围，不能用一个家族介绍替代全部文件。

### 组合卢恩、方向与变体

BabelStone 提供部分 **ZWJ 序列组合卢恩**，这是字体实际支持的序列清单，不意味着任意两个卢恩加 U+200D 都能得到正确合字。应保留原序列，测不支持时的分字回退与复制行为。

其 Elder Futhark 页明确把部分选择序列称为 **unofficial variation sequences**。这些不能与 Unicode 已注册的标准变体或日本汉字 IVD 混为一谈，也不能默认保证换字体、导出纯文本后仍有同样字形。未来若开放这些效果，应记录具体字体版本和变体标识，保留可互换的基础文本。

官网 RTL 示例还存在码点与名称不一致：页面把 U+202D 与 RLO 混写，而 Unicode 明确 **U+202D 是 LRO、U+202E 才是 RLO**。未来应以 Unicode 双向算法为准，优先通过受控排版属性表达明确的方向要求，不让模型把隐藏方向控制符散落在普通消息里。

只加 `dir="rtl"` 也不保证把强 LTR 的 Runic 字母逐个倒序或镜像。若要碑铭模式，必须明确“阅读顺序、行向、字形是否镜像”的契约，分别验证原生与 WebView；不能翻转整张含中文注释的消息来代替。

### 其他值得分批测试的文字

| 方向 | 编码/语义重点 | 建议阶段 |
| --- | --- | --- |
| **Ogham 欧甘字母** | U+1680–U+169F；U+1680 是文字空白标记，可能有可见茎线，不可无条件当作普通空格删除 | 卢恩后可优先；横排转写较易，碑刻自下向上需专门布局 |
| **Gothic 哥特语字母** | U+10330–U+1034F；是真实文字，与 Fraktur/Pirata One 的拉丁哥特风格不同 | 卢恩后可优先，含增补平面与组合附加符测试 |
| **Old Italic 古意大利字母** | U+10300–U+1032F；时代、语言与方向需说明 | 可用专用 Noto 字库作基准，不能只用拉丁字体替字 |
| **Old Turkic 古突厥文** | U+10C00–U+10C4F；与日耳曼卢恩仅外观相近，默认方向为 RTL | 在受控方向与混排基础完善后加入 |
| 手稿私用字、未编码变体、虚构文字 | 无约定的 PUA 不能独立交换；不同字库可能同码异字 | 独立实验层，先记录映射/来源，不与标准历史文字自动混用 |

各类专用 Noto 字库是后续候选，除本轮已说明的 Runic 发布页外，没有在本轮逐一确认其版本或字形覆盖。虚构文字的编码状态也应查目标 Unicode 版本，不能以二十年前邮件讨论当作当前标准结论。

## 共同底层需要补强的地方

1. **原文与搜索/转写视图分离。** 保存与复制的默认原文不执行 NFC/NFKC 改写；需要搜索等价、现代读法、转写时另建派生视图。NFKC 会把 `ſ` 变成 `s`、`ﬃ` 变成 `ffi`；连 NFC 对 `神` U+FA19 也会变成 `神` U+795E，不能把 NFC 当成始终不损失原始码点的操作。
2. **字素簇与整形簇。** 码点遍历能避免半个代理项，但仍不足以处理组合浊点、IVS、ZWJ 合字或 Ruby。分页、截断、选区、字体切换应采用有版本记录的字素/整形边界，库与系统 ICU 的 Unicode 版本分开记录。
3. **真实覆盖与回退。** 分别记录基本 cmap、format 14 UVS、OpenType 整形与实际绘制字体。缺字检测须考虑整个序列；不能用“首字符存在”证明 IVS/组合卢恩已正确。
4. **跨端字体一致。** Android 原生正文、WebView、整条消息预览/导出都要有相应字库和策略。仅写 `@font-face` 不会修复原生正文；目前自定义导入字体在 WebView 的使用也有边界，不能把全局导入当成全链路已覆盖。
5. **方向与语言独立。** 单独保存语言、书写系统、时代/字形配置、排版方向，字体 ID 仍指具体字体。普通标准字符可以自然出现在正文里，不要求每个卢恩字符都套专用围栏。
6. **显示不冒充解释。** 字形显示、读音、拉丁转写、现代翻译和史料来源分别表示。模型仅选择已公布的本地能力；未安装字体不出现在能力 JSON 中，也不根据外观自动生成“古代原文”。

本轮代码检查还发现一组需后续处理的具体风险：`AcademicProse.kt` 的气泡标题、见证本标记、注释编号和缺文长度说明分别使用 `.take(240)`、`.take(40)`、`.take(24)` 等 UTF-16 截断。若边界恰好落在增补字符、组合符或 IVS 内，可能截坏可见字符。这是静态检查发现的风险，**本轮没有构造生产回归或实施修复**；后续应统一采用保留原索引语义的安全截断帮助函数。

## 建议下一轮的测字顺序

**第六轮：古典日文基础。** Noto Serif Hentaigana 与已测常规日文字体混排，检查 286 字符集合、额外历史假名、小假名、浊点/半浊点、Ruby、竖排重复号、标点、IVS、字号缩放及原文复制。IPAmj 作为旧汉字/IVS 的可选参照，独立处理体积和 IPA 授权。

**第七轮：卢恩。** Noto Sans Runic 对照 BabelStone Runic；Elder/Younger/Anglo-Saxon/Medieval 样本分开，逐项核对字母、标点、ZWJ 与已声明变体。先验收 LTR 学术转写，再加明确的镜像/RTL 实验，不能把未知方向自动猜成某种历史形式。

**第八轮：其他历史文字。** Ogham、Gothic、Old Italic 先行，Old Turkic 与更复杂碑铭布局后置。所有测字继续沿用原字库、Unicode、无回退整形、实际字体来源、深浅色/缩放/窄屏与复制导出的多层验证。

本轮没有决定将候选打包进软件。优先目标是稳定显示、可复制、可解释来源；忠实碑铭或手稿再引入可选择的图像/字形层，而非把所有普通文字转成图片。

## 本轮查阅来源

检索使用 AnySearch、Tavily、DeepSeek 交叉进行，重要结论回到 Unicode、W3C、字体上游或文字信息机构确认：

- [Unicode 核心说明：日文与历史假名](https://www.unicode.org/versions/Unicode18.0.0/core-spec/chapter-18)。此处引用固定版本，不将系统/字体能力直接等同于该版本。
- [Unicode：Runic、Ogham、Gothic 等](https://www.unicode.org/versions/Unicode18.0.0/core-spec/chapter-8)、[Old Turkic](https://www.unicode.org/versions/Unicode18.0.0/core-spec/chapter-14)。
- [UAX #15 规范化](https://www.unicode.org/reports/tr15/)、[UAX #29 文本分段](https://www.unicode.org/reports/tr29/)、[UAX #9 双向算法](https://www.unicode.org/reports/tr9/)。
- [W3C JLReq](https://www.w3.org/TR/jlreq/)、[CSS Writing Modes](https://www.w3.org/TR/css-writing-modes-3/)。
- [Noto Hentaigana 发布页](https://github.com/notofonts/hentaigana/releases)、[固定 Google Fonts 元数据](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notoserifhentaigana/METADATA.pb)。
- [CODH 286 字形和字母来源](https://codh.rois.ac.jp/char-shape/hentaigana/noto-serif/)。其字形页面/数据许可与字体许可需分别判断。
- [IPAmj 明朝及许可证](https://moji.or.jp/mojikiban/font)、[MJ 字符信息表](https://moji.or.jp/mojikiban/mjlist)。
- [Noto Sans Runic 发布页](https://github.com/notofonts/runic/releases)、[固定 Google Fonts 元数据](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notosansrunic/METADATA.pb)。
- [BabelStone Runic](https://www.babelstone.co.uk/Fonts/Runic.html)、[Elder Futhark](https://www.babelstone.co.uk/Fonts/ElderFuthark.html)。

## 后续已完成的本机测字

以上讨论保留其当时范围。随后经用户授权，已下载固定原字库并完成[第六轮 Hentaigana 混排](font-hentaigana-mixing-round6-20261205.md)及[第七轮 Runic 比较](font-runic-round7-20261205.md)：分别通过 256、16 个离线浏览器场景，覆盖与版本以两份实测报告为准。

特别补充：固定 Unicode 18 参考集合下，Noto Hentaigana 虽覆盖全部 286 个变体假名，但 Kana Extended-A 仅 34/41，Small Kana Extension 为 0/10；两款 Runic 均为 89/89，BabelStone 原文件验证 26 组 ZWJ 合字与 RTL 镜像。上述资源仍只用于本机测试，未加入应用。
