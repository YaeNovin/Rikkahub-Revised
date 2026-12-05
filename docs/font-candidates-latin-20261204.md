# 拉丁文字体：艺术风格、变体与学术方向（2026-12-04）

后续各轮实测及状态统一见[测字总览](font-audit-overview-20261205.md)和[已测清单](font-audit-inventory-20261205.md)。下文保留最初资源收集时的范围，未测候选不能借用已测字体的覆盖结论。

## 范围与版本口径

这里把“拉丁语（含部分变体）”同时按 **拉丁字母书写系统** 和 **古典/中世纪拉丁语文献**讨论。英文只是拉丁字母的一部分；西欧、中东欧、土耳其、越南语、部分非洲语言、音标与古代转写有不同字符和组合要求。

全球商业/个人字库不是封闭全集，不能承诺穷尽“所有字体”。本轮覆盖全部七类主要方向，核验 **62 个 Google Fonts 候选家族 + 6 个学术/扩展语言家族**；另读取 Google 官方完整风格分类快照，但不把只含风格标签的字体自动算作已验证拉丁覆盖。下表是选型清单，而不是全部字库的已测结果。

62 个 Google Fonts 家族固定到源码修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`。已读取每家的官方 METADATA 和许可证，记录哈希、125 个原始字体文件下载链接。**未下载这些新的拉丁字库，故不声称核验内部版本、字形、cmap 或实际整形。** 表中的版本依据统一为该固定源码修订；6 个专家家族的版本来自官方发行/下载页。已有随包 Caveat 2.000 保持不变。

授权核对：Google 候选中 **58 个 OFL 1.1、4 个 Apache 2.0**，不能统一误标为 OFL。Apache 的四个为 Satisfy、Permanent Marker、Rock Salt、Yellowtail；再分发时按各自许可证保留声明。6 个专家家族均为 OFL 1.1。所有链接、逐字体说明、版本口径与授权校验值见[JSON 清单](font-candidates-latin-20261204.json)。

## 先按文字需求分流

后续已完成[日常手写首轮测字](font-latin-handwriting-round1-20261204.md)：Patrick Hand、Kalam（含现代天城文扩展检查）、Neucha。此处仍保留最初的元数据选型口径，具体二进制版本、字形覆盖与整形结果以该实测报告为准；候选未加入应用。

另已完成[连笔与签名第二轮测字](font-latin-signatures-round2-20261205.md)：Dancing Script 2.001（400–700）、Great Vibes 1.103、Alex Brush 1.111，包含连笔特性、越南语组合、笔画超出占位与深浅色检查，仍不加入应用。

[刷笔与记号笔第三轮测字](font-latin-brush-round3-20261205.md)追加 Sriracha 1.002g、Caveat Brush 1.096、Courgette 1.002，包含拉丁/越南语覆盖、泰文堆叠与 320px/440px 深浅色显示；候选均未加入应用。

[华丽书法第四轮测字](font-latin-calligraphy-round4-20261205.md)检查 Beau Rivage、Mea Culpa，内部版本均为 1.010，追加默认/装饰字形的连笔、越南语组合和实际像素边界；候选仍未加入应用。

[哥特与扩展拉丁参考第五轮测字](font-latin-gothic-reference-round5-20261205.md)检查 Pirata One 1.001、UnifrakturMaguntia 2010-11-24、Literata 3.103、Alegreya Sans 2.004，涵盖 18 文件、28 实例、历史合字与可变光学尺寸；阅读参考不加入模型字体映射，所有候选仍未接入应用。

| 文字需求 | 必须检查的内容 | 字体方向 |
| --- | --- | --- |
| 英文与基本西欧 | 大小写、数字、常见标点、é/ñ/ß/æ/œ 等 | 手写/连笔可选范围较广，仍需逐家确认 |
| 中东欧、土耳其、波罗的海 | ł/ą/đ/ğ/İ/ı/ș/ț；土耳其点号与罗马尼亚逗号下标不能替换 | 先筛 latin-ext，再实际测字 |
| 越南语 | ă/â/ê/ô/ơ/ư/đ；如 ắ/ề/ữ/ộ 的声调叠加与定位 | 显式 vietnamese 子集，仍要测 mark/mkmk 与行高 |
| 非洲语言与扩展拉丁 | ɛ/ɔ/ŋ/ɲ/ɓ/ɗ/ƴ/ǃ 等字母、调号及大小写关系 | Charis/Gentium/Andika/Noto 等具体候选 |
| 古典拉丁、音韵与转写 | ā/ē/ī/ō/ū/ȳ、ă/ĕ 等长短音；下点与叠加音符 | EB Garamond、Gentium、Charis；艺术字库不可默认胜任 |
| 中世纪文献 | ſ/ꝛ/ꝑ 等历史字符、缩写、合字、MUFI；复制检索语义 | Junicode 2；哥特外观与学术覆盖分开 |
| IPA 与国际转写 | /t͡ʃ/、/ɹ/、组合连音线、变音符、声调 | Charis/Gentium/Andika；Doulos 仅作比较基准 |

62 个 Google 候选中 **46 个声明 latin-ext、31 个声明 vietnamese**。这些是上游子集声明，不等于每个扩展拉丁 Unicode 区块全覆盖，也不等于组合符号排得正确。例如本快照的 Caveat 声明 latin-ext，却没有 vietnamese 子集，不该据此承诺它完整显示越南语。

## 资源清单

下表“L/E/V”分别表示官方元数据声明 latin / latin-ext / vietnamese；没有 E/V 不等于绝对没有任何对应字符，只表示本快照未声明该子集。下载入口为固定修订的官方目录，其中列出全部文件；125 个直接文件链接在 JSON 中。每一项都有自己的具体字体名，未来只有实际安装后才可映射英文 ID。

### 日常手写

| 字体 / 下载入口 | L/E/V | 授权 | 用途与限制 |
| --- | --- | --- | --- |
| [Caveat](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/caveat) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/caveat/OFL.txt) | 已有随包随笔手写；继续保持原版本与回退，作为基线比较。 |
| [Patrick Hand](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/patrickhand) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/patrickhand/OFL.txt) | 清楚的手写印刷体，适合便签、词汇解释和短段正文的首轮比较。 |
| [Kalam](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/kalam) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/kalam/OFL.txt) | 圆润笔写，字形较有个性；同时含天城文，但不能据此推断覆盖所有转写字符。 |
| [Handlee](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/handlee) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/handlee/OFL.txt) | 轻松细笔手写，适合短句；小字号和深色模式需重点看细笔画。 |
| [Indie Flower](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/indieflower) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/indieflower/OFL.txt) | 松散随笔感，适合角色口吻、日记和娱乐片段。 |
| [Architects Daughter](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/architectsdaughter) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/architectsdaughter/OFL.txt) | 制图笔记感，适合注记和学习卡片；不是代码字体。 |
| [Gloria Hallelujah](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/gloriahallelujah) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/gloriahallelujah/OFL.txt) | 起伏明显的手写，适合有意保留不规则节奏的短句。 |
| [Gochi Hand](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/gochihand) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/gochihand/OFL.txt) | 粗重、俏皮的手写短句，注意与正文的笔画对比。 |
| [Neucha](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/neucha) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/neucha/OFL.txt) | 直立、紧凑的手写风格，适合短条目与轻松说明。 |
| [Marck Script](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/marckscript) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/marckscript/OFL.txt) | 流畅的随意连笔，适合签名式句子；元数据还声明西里尔子集。 |
| [Bad Script](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/badscript) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/badscript/OFL.txt) | 细而倾斜的连笔手写，装饰性强于普通正文。 |
| [Pangolin](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/pangolin) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/pangolin/OFL.txt) | 圆润随笔风格，适合趣味问答、笔记；保持词组整体整形。 |
| [Comic Neue](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/comicneue) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/comicneue/OFL.txt) | 漫画式轻松印刷体，适合对话短句，不等同于 Comic Sans 的可直接替代字库。 |
| [Mali](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/mali) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/mali/OFL.txt) | 圆润可亲的手写，适合学习或娱乐短文；语言覆盖按实际文件确认。 |

### 连笔与签名

| 字体 / 下载入口 | L/E/V | 授权 | 用途与限制 |
| --- | --- | --- | --- |
| [Dancing Script](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/dancingscript) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/dancingscript/OFL.txt) | 轻快连笔与明显字形起伏，适合名字、便签和短诗。 |
| [Allura](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/allura) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/allura/OFL.txt) | 较优雅的连笔，适合姓名与短句的首轮比较。 |
| [Great Vibes](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/greatvibes) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/greatvibes/OFL.txt) | 装饰性大写与长延伸笔画，适合标题、邀请或署名，不宜长正文。 |
| [Parisienne](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/parisienne) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/parisienne/OFL.txt) | 轻细优雅的连笔，适合角色名字、短标题。 |
| [Sacramento](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/sacramento) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/sacramento/OFL.txt) | 签名感单线连笔，适合署名与短标签。 |
| [Satisfy](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/satisfy) | L/—/— | [Apache 2.0](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/satisfy/LICENSE.txt) | 刷笔式连笔，适合温暖的短句；本快照授权为 Apache 2.0。 |
| [Pinyon Script](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/pinyonscript) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/pinyonscript/OFL.txt) | 正式书法连笔，适合短署名；必须检查上伸/下伸是否与相邻行重叠。 |
| [Tangerine](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/tangerine) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/tangerine/OFL.txt) | 细长、书法感强，适合较大字号短语。 |
| [Alex Brush](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/alexbrush) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/alexbrush/OFL.txt) | 流畅刷笔书法，适合名字或短诗标题。 |
| [Italianno](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/italianno) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/italianno/OFL.txt) | 纤细而有装饰感的连笔，手机小字号谨慎使用。 |
| [Monsieur La Doulaise](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/monsieurladoulaise) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/monsieurladoulaise/OFL.txt) | 华丽署名和卷曲大写，适合极少量装饰文字。 |
| [La Belle Aurore](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/labelleaurore) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/labelleaurore/OFL.txt) | 自由随笔连写，适合日记、便签式短句。 |
| [Mrs Saint Delafield](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/mrssaintdelafield) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/mrssaintdelafield/OFL.txt) | 细笔署名风格，适合少量局部，需检查可读性。 |

### 刷笔与记号笔

| 字体 / 下载入口 | L/E/V | 授权 | 用途与限制 |
| --- | --- | --- | --- |
| [Caveat Brush](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/caveatbrush) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/caveatbrush/OFL.txt) | 比 Caveat 更明显的刷笔感，是不同具体字体，不复用 Caveat ID。 |
| [Permanent Marker](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/permanentmarker) | L/—/— | [Apache 2.0](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/permanentmarker/LICENSE.txt) | 粗记号笔，适合强调与短标题；本快照授权为 Apache 2.0。 |
| [Rock Salt](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/rocksalt) | L/—/— | [Apache 2.0](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/rocksalt/LICENSE.txt) | 不规则粗笔手写，适合短口号；不宜大段文本。 |
| [Yellowtail](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/yellowtail) | L/—/— | [Apache 2.0](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/apache/yellowtail/LICENSE.txt) | 复古招牌式连笔，适合短标题；本快照授权为 Apache 2.0。 |
| [Kaushan Script](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/kaushanscript) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/kaushanscript/OFL.txt) | 有力度的刷笔连写，适合角色名字和有节奏的短句。 |
| [Courgette](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/courgette) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/courgette/OFL.txt) | 较紧凑的书写体，适合优雅短段的比较。 |
| [Sriracha](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/sriracha) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/sriracha/OFL.txt) | 直立刷笔与较圆轮廓，适合轻松文字；同时有泰文子集。 |
| [Sedgwick Ave](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/sedgwickave) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/sedgwickave/OFL.txt) | 街头手写感，适合娱乐性的短句或标题。 |

### 华丽书法

| 字体 / 下载入口 | L/E/V | 授权 | 用途与限制 |
| --- | --- | --- | --- |
| [Birthstone](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/birthstone) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/birthstone/OFL.txt) | 装饰性连笔，适合名字和短标题，避免与商业同类字体混淆授权。 |
| [Imperial Script](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/imperialscript) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/imperialscript/OFL.txt) | 华丽卷曲的书法，适合邀请、头衔与少量强调。 |
| [Luxurious Script](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/luxuriousscript) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/luxuriousscript/OFL.txt) | 纤细、延伸明显的署名书法，需较大显示空间。 |
| [Mea Culpa](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/meaculpa) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/meaculpa/OFL.txt) | 繁复书法连写，适合装饰性短语。 |
| [Fleur De Leah](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/fleurdeleah) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/fleurdeleah/OFL.txt) | 装饰大写与连笔，适合标题，不宜复杂符号或学术文本。 |
| [Ephesis](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/ephesis) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/ephesis/OFL.txt) | 流动的现代书法，适合署名、名字和抒情短句。 |
| [Beau Rivage](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/beaurivage) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/beaurivage/OFL.txt) | 优雅连笔，适合短诗、卡片标题。 |
| [Lavishly Yours](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/lavishlyyours) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/lavishlyyours/OFL.txt) | 卷曲与延伸丰富的书法，适合极少量装饰。 |

### 哥特与中世纪视觉

| 字体 / 下载入口 | L/E/V | 授权 | 用途与限制 |
| --- | --- | --- | --- |
| [UnifrakturCook](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/unifrakturcook) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/unifrakturcook/OFL.txt) | Fraktur 黑字体风格；当前元数据只声明 latin，不能当作完整德语历史字库。 |
| [UnifrakturMaguntia](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/unifrakturmaguntia) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/unifrakturmaguntia/OFL.txt) | 古印刷黑字体风格，适合标题或历史氛围，须另查长 s 与合字能力。 |
| [Pirata One](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/pirataone) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/pirataone/OFL.txt) | 强烈哥特视觉，适合角色名与标题。 |
| [Grenze Gotisch](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/grenzegotisch) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/grenzegotisch/OFL.txt) | 哥特式标题与多字重方向，不能仅凭外观认作中世纪文字编码方案。 |
| [MedievalSharp](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/medievalsharp) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/medievalsharp/OFL.txt) | 中世纪氛围的简化字形，适合娱乐展示，不承担文献学完整字符支持。 |
| [New Rocker](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/newrocker) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/newrocker/OFL.txt) | 摇滚/哥特标题感，适合装饰标题。 |

### 古典罗马与文学标题

| 字体 / 下载入口 | L/E/V | 授权 | 用途与限制 |
| --- | --- | --- | --- |
| [Cinzel](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cinzel) | L/E/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cinzel/OFL.txt) | 古罗马铭文风格标题，适合名字或格言；铭文外观不代表古拉丁全部字符已支持。 |
| [Cinzel Decorative](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cinzeldecorative) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cinzeldecorative/OFL.txt) | 比 Cinzel 更装饰的标题分支，应有独立字体 ID。 |
| [Cormorant Garamond](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cormorantgaramond) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cormorantgaramond/OFL.txt) | 文学书籍与典雅标题，可作艺术字体与正文之间的比较项。 |
| [Cormorant Unicase](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cormorantunicase) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/cormorantunicase/OFL.txt) | 大小写视觉融合的特殊标题风格；不得通过改写文本大小写实现。 |
| [IM Fell English](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/imfellenglish) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/imfellenglish/OFL.txt) | 历史印刷质感，适合文学或仿古正文片段。 |
| [IM Fell DW Pica](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/imfelldwpica) | L/—/— | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/imfelldwpica/OFL.txt) | 旧式书籍印刷感，适合文献展示片段；与同系列其他变体区分。 |
| [EB Garamond](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/ebgaramond) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/ebgaramond/OFL.txt) | 古典书籍阅读风格，可作长音符与文学排版的后续测字候选。 |

### 扩展拉丁正文参考

| 字体 / 下载入口 | L/E/V | 授权 | 用途与限制 |
| --- | --- | --- | --- |
| [Literata](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/literata) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/literata/OFL.txt) | 阅读取向的文学正文参考，不自动加入模型的普通字体映射。 |
| [Alegreya](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/alegreya) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/alegreya/OFL.txt) | 文学阅读和较长文本的参考，与华丽连笔对照可读性。 |
| [Alegreya Sans](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/alegreyasans) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/alegreyasans/OFL.txt) | 较轻松的无衬线阅读参考，仅用于选型比较。 |
| [Be Vietnam Pro](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/bevietnampro) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/bevietnampro/OFL.txt) | 越南语优先设计的阅读参考，用来比较叠加声调和多语文本。 |
| [Noto Sans](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notosans) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notosans/OFL.txt) | 扩展语言覆盖的基准候选，具体 IPA/转写序列仍需测试。 |
| [Noto Serif](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notoserif) | L/E/V | [OFL 1.1](https://raw.githubusercontent.com/google/fonts/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notoserif/OFL.txt) | 多语衬线阅读基准，与装饰字库分开定位。 |

## 学术与扩展语言候选

这些字体承担字符覆盖和整形方面的比较，与艺术字体的视觉角色分开。正文参考字体不会因此重新加入模型的“衬线/等宽”等普通类别映射。

| 具体字体 | 官方版本 | 下载 | 适用范围与边界 |
| --- | --- | --- | --- |
| [Junicode](https://github.com/psb1558/Junicode-font) | 2.226 | [官方包](https://github.com/psb1558/Junicode-font/releases/download/v2.226/Junicode_2.226.zip) | 中世纪文献、MUFI、长 s、缩写与历史合字；优先使用 Unicode 加 OpenType 特性，避免任意 PUA。 |
| [Gentium](https://software.sil.org/gentium/download) | 7.000 | [官方包](https://software.sil.org/downloads/r/gentium/Gentium-7.000.zip) | 扩展拉丁、希腊、西里尔与组合变音符；学术语言和多语引文。 |
| [Gentium Book](https://software.sil.org/gentium/download) | 7.000 | [官方包](https://software.sil.org/downloads/r/gentium/GentiumBook-7.000.zip) | 更重的书籍阅读变体；需与 Gentium 独立比较行高与字重。 |
| [Charis](https://software.sil.org/charis/download) | 7.000 | [官方包](https://software.sil.org/downloads/r/charis/Charis-7.000.zip) | 扩展拉丁/西里尔、IPA、语言学文字；可读性优先的衬线参考。 |
| [Andika](https://software.sil.org/andika/download) | 7.000 | [官方包](https://software.sil.org/downloads/r/andika/Andika-7.000.zip) | 识字教育、清楚区分字形的无衬线；IPA 与扩展拉丁参考。 |
| [Doulos SIL](https://software.sil.org/doulos/download) | 7.000 | [官方包](https://software.sil.org/downloads/r/doulos/DoulosSIL-7.000.zip) | 专门语音学/IPA 的比较基准；上游提示考虑迁移至其他家族，不作为首选新增长期依赖。 |

SIL v7 的名称与度量有变化：Charis SIL 改为 Charis，Gentium Plus 改为 Gentium；Gentium Book 单独发行。旧的 Compact/地区子集不应被当作新版完整字体。上游说明 v7 可能引起换行变化，接入前需测量实际字宽和行高。

Junicode 本轮通过官方 API 核验发行 **2.226**，不要沿用第三方网站仍列出的 1.x/早期 2.x 作为“最新版”。其历史合字、长 s 和 MUFI 字符应优先通过正常 Unicode 文本 + 受控 OpenType 能力显示，不为获得字形而把普通字母改成含义不明的私用区字符。

## 对软件的建议

第一批艺术候选可优先测：**Patrick Hand**（清楚的手写印刷）、**Dancing Script / Allura**（连笔）、**Kaushan Script**（刷笔）、**Great Vibes**（华丽书法）、**Cinzel**（铭文标题）、**UnifrakturCook / Grenze Gotisch**（哥特外观）。覆盖互补不代表这些都要打包；先测字、比较实际体积、再决定是否引入。

若下一步也覆盖语言学/文献学，另比较 **Gentium / Charis / Junicode**。这比只增加一款“英文手写”更能补齐长音、转写和历史文字。中世纪字体与长正文阅读字体不应共用一个含糊 ID。

模型继续使用 `<span data-font="具体英文id">局部文字</span>`，只选择应用已公布的实际字体。当前仍只有 `caveat` 可用；本目录所有其他候选都不会立即进入模型能力清单。建议词组或整词为最小选择单位，避免在连笔词中间频繁换字库而切断整形。不同语种沿用原文，缺字按字素/整形簇回退，不能逐 UTF-16 单元或只凭字库类别处理。

对于语言相关的 `locl`、连字、字重与风格集，先审查真实 OpenType 能力，再决定是否开放固定预设；不把任意 CSS、字体 URL 或全局设置写入权交给模型。希腊/西里尔相似字不是拉丁替代字；数学花体 `𝓐` 等也继续由原有符号链处理，不自动改写普通 A。

## 后续测字语料与判定

后续每款候选都应使用以下相同语料进行字体自身覆盖、系统回退与真实整形的三层检查：

```text
Café naïve Ångström Straße Æsir œuvre
Zażółć gęślą jaźń · Ğğ İı Şş · Șș Țț
Tiếng Việt: Trường, tiếng, ắ ề ữ ộ
Lingua Latīna: ā ē ī ō ū ȳ · ă ĕ ĭ ŏ ŭ
ɛ ɔ ŋ ɲ ɓ ɗ ƴ · /t͡ʃ/ /ɹ/ /ə/
ſ ꝛ ꝑ · e + U+0301 · o + U+0302 + U+0301
```

保留 NFC/NFD、增补平面、组合顺序和字符语义，不为“好看”做 NFKC/大小写改写。检查 `mark`/`mkmk`/`ccmp`、连字与字距、16px/放大字体、深浅色、选择复制、链接范围、Ruby/公式邻接行高，以及手写上伸下伸笔画。字体包含 mark 表也不等于所有组合都正确。

本轮拉丁部分是 **来源、版本、授权与子集的资料核验**，没有下载新拉丁字库或执行它们的字形/真机测试；与[TC/日文字体的本机实测](font-tc-japanese-testing-20261204.md)分开陈述。

## 资料与检索

- [Google Fonts 固定源码](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a)：逐字体元数据、许可证和下载文件。本机字体总元数据端点超时，未把无法获取的动态数据当作已核验。
- [SIL 字体总览](https://software.sil.org/fonts)、[SIL v7 官方说明](https://software.sil.org/lcgfonts/charis-doulos-gentium-andika-v7-000/)。
- [Junicode 官方仓库](https://github.com/psb1558/Junicode-font)、[2.226 发行](https://github.com/psb1558/Junicode-font/releases/tag/v2.226)。
- 使用 AnySearch 与 Tavily 交叉检索；下载与授权结论回到官方来源。第三方字体展示页可能版本滞后，未用其字符数量代替 cmap 测试。
