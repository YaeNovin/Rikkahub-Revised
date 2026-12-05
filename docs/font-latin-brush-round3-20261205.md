# 拉丁字体第三轮测字：刷笔与记号笔

2026-12-05。本机测试 **Sriracha、Caveat Brush、Courgette**。沿用前两轮的实际字库、Unicode、HarfBuzz 和离线浏览器流程，追加泰文上下元音、声调堆叠与窄屏换行检查。字体只存于忽略目录，没有接入应用、安装到系统或替换已有 Caveat。

## 版本与来源

字体来自固定 Google Fonts 源码修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`。三份原 TTF 均与官方 Git blob SHA-1、文件大小匹配，另保存 SHA-256；许可证文本与此前核验的哈希一致。

| 字体 | name ID 5 内部版本 | 原生字重 | cmap 映射 / 字形数 | 原文件大小 |
| --- | --- | --- | --- | --- |
| Sriracha | **1.002g** | 静态 400 | 772 / 965 | 319,896 B |
| Caveat Brush | **1.096** | 静态 400 | 641 / 642 | 295,568 B |
| Courgette | **1.002** | 静态 400 | 406 / 419 | 122,072 B |

保留 Sriracha 版本中的 `g`，不把字体版本、npm 包版本和 Google Fonts 修订混用。三款均为 **SIL OFL 1.1**，原字库共 **737,536 B，720.25 KiB**，不是 APK 增量。哈希、下载链接、许可证/元数据校验值和完整缺字清单见 [JSON 结果](font-latin-brush-round3-20261205.json)。

AnySearch、Tavily 用于交叉检索；随后读取官方页面与固定版本介绍，实际能力以二进制测试为准。Courgette 的 Google Fonts 展示页提取失败，已改读同修订的官方 `DESCRIPTION.en_us.html`，不把失败页面算作已确认来源。

工具为 **FontTools 4.61.1、uharfbuzz 0.57.0 / HarfBuzz 15.0.0、Unicode 16.0.0、Chromium 153.0.8010.12**。依赖复用前轮忽略目录，没有全局安装；这不代表 Android 内部采用相同整形器版本。

## 字符覆盖

| 参考集合 / 代表语料 | Sriracha | Caveat Brush | Courgette |
| --- | --- | --- | --- |
| 可打印 ASCII | 95/95 | 95/95 | 95/95 |
| CP1252 西欧参考 | 217/217 | 217/217 | 217/217 |
| CP1250 中东欧参考 | 217/217 | 217/217 | 217/217 |
| CP1254 土耳其参考 | 215/215 | 215/215 | 215/215 |
| CP1257 波罗的海参考 | 210/210 | 210/210 | 210/210 |
| 越南语声调字母 U+1EA0–U+1EF9 | **90/90** | 14/90 | 2/90 |
| 泰文块已分配的 Thai 命名字符 | **87/87** | 0/87 | 0/87 |
| CP1251 西里尔参考 | 127/221 | 127/221 | 126/221 |
| 现代希腊字母参考 | 4/69 | 4/69 | 1/69 |
| 古典拉丁样本 | 缺 `ȳ` | 缺 `ȳ` | 缺 `ȳ` |
| 罗马尼亚/波罗的海样本 | 完整 | 完整 | 缺 `Ț/ț` |

以上为解码后的参考集合和具体语料，不是完整语言认证。CP1250 本身没有涵盖所有现代罗马尼亚字符，所以 **217/217 不等于 `Ț/ț` 已支持**；CP1251 的命中也主要包含共用字符，不能据此宣称支持西里尔。

三款在英文、西欧与本轮中东欧、土耳其样本中无缺字。Sriracha 的越南语声调完整，Caveat Brush、Courgette 缺 `ư`、`ắ/ề/ữ/ộ` 等常见字符，需要系统回退；实际对照图会出现字体风格混杂，不能因为文字可见就认定字库完整覆盖。

三款均不是完整 IPA、非洲拉丁或历史文献字体。本轮 IPA 样本含 `ɹ/ʃ/ɛ/ɔ/ɲ/ɓ/ɗ` 与连音符等缺口；Courgette 还缺 `ə`。古文字样本及 CJK、Emoji、增补平面字符仍有缺字或系统回退。负向样本保留原样，不通过删字或替换成普通字母掩盖缺口。

## Unicode 与泰文整形

三款的 `é` NFC/NFD 整形等价；Sriracha 对全部 90 个越南语声调字母的 NFC/NFD、代表 `ớ` 及组合顺序重排均得到一致字形和位置。测试保留原始 Unicode，未改写土耳其大小写、剥除重音、执行 NFKC 或按 UTF-16 单元拆字。

Sriracha 追加测试了上下元音、元音上叠声调、带下降笔画的基字、泰文数字/标点、拉丁混排及无空格长句。全部泰文语料无 `.notdef`；浏览器核验正文、堆叠声调及 `น้ำ` 使用原 Sriracha 字库。`mkmk` 开关会改变堆叠样本，表明并非只是基础字形覆盖。

本轮也记录了一项重要的**组合顺序差异**：

- 原词 `น้ำ`：`U+0E19 U+0E49 U+0E33`。
- 直接展开 Sara Am：`U+0E19 U+0E49 U+0E4D U+0E32`。
- 本轮顺序对照：`U+0E19 U+0E4D U+0E49 U+0E32`。

前两者在 HarfBuzz 下的声调字形和定位不同；第三者在本轮恰好与原词一致。**U+0E33 的展开涉及兼容分解，不是本轮拉丁 NFC/NFD 等价测试的同类情形**，不能把这些字符串强行当作同一码点序列。原词会使用较小的声调字形并偏移定位，直接展开后的样本不同；后续接入时应保留源文，让整形器处理，不在应用里擅自重排泰文。

87/87 是字符集合证据，不等于通过了所有泰语排版与正字法组合。泰文单独出现的组合符可能超出零 advance；这类探针边界不应直接用作整段正文的 padding 值。

## 特性与实际外观

**Sriracha**：官方定位为 Thai + Latin 的轻松手写风格。实际文件有 `liga/dlig/kern/mark/mkmk` 等特性；默认 `liga` 影响拉丁连写与重复字母样本，`mkmk` 影响泰文堆叠。默认状态下切 `dlig` 未改变语料，因为部分 `fi/fl/ft/tt` 效果与 `liga` 重叠；关闭 `liga` 后可验证独立的 `dlig` 变化。介绍所说的替代设计不等于存在可单独设置的 `ss01/ss02`：本轮二进制没有这些标签，不能照介绍直接开放参数。

**Caveat Brush**：与 Caveat 是不同字库。实际文件有 `liga/kern`、分数和上下标相关特性；`liga` 切换能改变重复字母与连写语料。没有 `calt` 标签，不把自然笔画变化误写成单独可开关的 `calt`。短句外观更像记号笔，较窄、笔画粗细与字形大小起伏明显，适合批注或轻松标题。

**Courgette**：中低笔画对比的倾斜刷笔风格，实际文件没有 GSUB/GPOS，也没有旧式 `kern` 字偶表。字形本身的书写感仍然存在，但本轮不能提供标准合字、替代样式或 kerning 参数。官方说明强调较小字号与较长文字的可读性，实际 16px 对照也较清楚；仍需遵守语言覆盖限制，尤其是越南语和罗马尼亚语。

三款只有静态 400；测试禁止合成粗体与伪斜体，没有把 UI 请求 500/700 当作新增原生字重。若未来允许模型局部使用，继续按词或词组选择具体字体，保留默认整形，不额外拉开连笔字距。

## 墨迹、行距与窄屏

| 本轮单字及完整语料扫描 | 左侧超出占位 | 右侧超出占位 | 无缺字语料的最大墨迹高度 |
| --- | --- | --- | --- |
| Sriracha | 0.518em（单独泰文 `ู`） | 0.440em（单独组合符 `̈`） | 1.627em |
| Caveat Brush | 0.096em（`ȉ`） | 0.086em（`[`） | 1.129em |
| Courgette | 约 0.189em（`ƒ`） | 约 0.261em（`ď`） | 约 1.252em |

单独组合符故意用于边界探针，不是正常音节；表格不是全部文本和特性组合的全局上限。Sriracha 的泰文上下标记需要比基础拉丁更多垂直空间，不能只按字母 x-height 设置行框。

浏览器使用 **320px/440px 窄屏 × 深浅色 × 100%/130% 字号，共 24 个场景**，包含 16px 正文、24px 语料与 36px 标题，采用 1.9em 行高。Canvas 实际墨迹与 DOM 基线联合核验拉丁探针和 Sriracha 泰文探针：所测探针无上下裁切，页面无水平溢出。长泰文与中外文局部字体换行截图保留在产物中。

深浅色对照已人工查看：Sriracha 笔画饱满，适合多语轻松短文；Caveat Brush 的记号笔特色最明显，但长段落视觉起伏较多；Courgette 更优雅紧凑。刷笔字库仍适合局部强调，是否用于长段落应由用户预览选择。

## 结果与选型

- **301 组整形结果已采集**，包括故意暴露缺口的负向样本和特性开关；不能声称 301 组都完整支持。
- 另有 **1,391 次单字墨迹边界探针**；**56 项核心断言通过**。
- **24 个浏览器场景通过**：真实字体来源、原文不变、深浅色、缩放、基线墨迹和布局；外部请求 0，JavaScript 错误 0。
- 本轮不构建 APK、不做真机、不接入模型字体清单；现有应用字体和回退策略不变。

若这一类只选一款，优先考虑 **Sriracha**：拉丁、越南语和泰文覆盖更互补。**Caveat Brush** 更适合鲜明的记号笔批注，与已有 Caveat 的风格差异值得保留比较。**Courgette** 的原文件最小，适合优雅刷笔短句，但不宜用于需完整越南语或自定义 OpenType 特性的场景。

候选 ID 可继续使用 `sriracha`、`caveat-brush`、`courgette`，目前并不表示已经安装或可供模型调用。需完整古典拉丁、IPA、希腊或西里尔时，继续选择专门字库并按字素簇回退。

## 本机产物与复现

忽略目录 `build/latin-brush-round3-20261205/`：`fonts/` 为原字库，`test-manifest.json` 为来源与哈希，`report/coverage.json` 为完整字形/位置，`report/browser-results.json` 为真实字体来源，`report/gallery.html` 为截图入口，`report/comparison.png` 为对照图。字体和图片不会随文档自动上传。

```sh
python scripts/test_latin_brush.py --manifest build/latin-brush-round3-20261205/test-manifest.json --output build/latin-brush-round3-20261205/report --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps
node scripts/verify-latin-brush.cjs build/latin-brush-round3-20261205/report
```

脚本只读取本地已核验字库与测试依赖。浏览器通过本地路由加载原 TTF，外部请求一律阻断并记录。cmap、无回退 HarfBuzz 整形和带系统回退的页面显示分层存储。

资料：[Sriracha](https://fonts.google.com/specimen/Sriracha)、[Caveat Brush](https://fonts.google.com/specimen/Caveat+Brush)、[Courgette 固定版介绍](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/courgette/DESCRIPTION.en_us.html)、[Sriracha 固定版介绍](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/sriracha/DESCRIPTION.en_us.html)、[Caveat Brush 固定版介绍](https://github.com/google/fonts/blob/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/caveatbrush/DESCRIPTION.en_us.html)。
