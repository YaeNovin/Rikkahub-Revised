# 拉丁字体第二轮测字：连笔与签名

2026-12-05。本机测试 **Dancing Script、Great Vibes、Alex Brush**，范围为字符覆盖、Unicode、组合重音、连笔与可选合字、可变字重、花体笔画边界，以及深浅色和字号缩放。原字体与详细产物放在忽略的 `build/latin-signatures-round2-20261205/`，没有加入应用、安装到系统或修改已有字体映射。

## 字库与版本

采用与[首轮日常手写测字](font-latin-handwriting-round1-20261204.md)相同的 Google Fonts 修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`，版本从实际字体 name ID 5 读取。

| 字体 | 二进制版本 | 原生字重与本轮实例 | cmap 映射 / 字形数 | 文件大小 |
| --- | --- | --- | --- | --- |
| Dancing Script | **2.001** | 可变 `wght` 400–700；测试 400、500、600、700 | 559 / 643 | 133,636 B |
| Great Vibes | **1.103** | 静态 400 | 1,081 / 2,025 | 457,588 B |
| Alex Brush | **1.111** | 静态 400 | 575 / 617 | 116,244 B |

三个原文件共 **707,468 B，约 691 KiB**，不是 APK 增量。均为 **SIL OFL 1.1**；许可证哈希与已核验元数据一致，下载文件大小和官方 Git blob SHA-1 一致，另记录 SHA-256。具体哈希、下载地址、度量与缺字列表见 [JSON 结果](font-latin-signatures-round2-20261205.json)。

搜索使用 AnySearch、Tavily 交叉核对，并读取 Google Fonts 页面和上游说明。旧站点仍把 Great Vibes 描述为约 400 字符，官方仓库 README 的变更记录停在 1.100；本轮实际文件为 **1.103 / 2,025 字形**，不把旧介绍当作当前二进制证据。

测试工具：**FontTools 4.61.1、uharfbuzz 0.57.0 / HarfBuzz 15.0.0、Chromium 153.0.8010.12**，Python Unicode 数据库版本见 JSON。Python 包复用首轮的测试目录，没有全局安装；HarfBuzz 版本不代表 Android 或 Chromium 使用相同版本。

## 字符覆盖与组合

| 参考集合 / 语料 | Dancing Script | Great Vibes | Alex Brush |
| --- | --- | --- | --- |
| 可打印 ASCII | 95/95 | 95/95 | 95/95 |
| CP1252 西欧参考 | 217/217 | 217/217 | 217/217 |
| CP1250 中东欧参考 | 217/217 | 217/217 | 217/217 |
| CP1254 土耳其参考 | 215/215 | 215/215 | 215/215 |
| CP1257 波罗的海参考 | 210/210 | 210/210 | 210/210 |
| 越南语声调字母 U+1EA0–U+1EF9 | 90/90 | 90/90 | 90/90 |
| CP1251 西里尔参考 | 127/221 | **221/221** | 127/221 |
| 现代希腊字母参考 | 0/69 | 4/69 | 1/69 |
| 古典拉丁长短音样本，含 `ȳ` | 完整 | 完整 | 完整 |
| 完整 IPA / 历史拉丁 / CJK / 天城文 | 不完整 | 不完整 | 不完整 |

这些是解码后的参考字符集合，不是国家标准认证；CP1251 的 127 个命中包含其共用字符，不能当作支持西里尔。Great Vibes 的 `greek-ext` 元数据也不能解释成完整现代或多调希腊语。

三者在本轮西欧、中东欧、土耳其语、罗马尼亚语与波罗的海、越南语、古典拉丁语料中无直接 cmap 缺字，HarfBuzz 无 `.notdef`。全部 90 个越南语声调字母的 NFC/NFD 整形等价；代表 `é`、`ớ` 及可规范重排的 `o + acute + horn` 也等价。原输入始终保留，未自动归一化或改写；字素簇以 Unicode 标量偏移记录，不按 UTF-16 单元切割。

Great Vibes 对本轮非洲拉丁样本覆盖较广，但 IPA 样本仍缺 **`ɹ` U+0279、连音符 U+0361**，不能作为完整音标字体。另两款缺 `ɛ/ɔ/ɲ/ɓ/ɗ` 等多个样本字符。三款均缺样本中的 `ſ/ƿ/ȝ/ꝑ/ꝛ` 等历史文字。希腊语、数学箭头、中文、日文、Emoji 的可见部分可能来自系统回退；增补平面与 Emoji 负向样本仍可出现本机缺字框，已保留记录。

## 连笔、合字与字重

- **Dancing Script**：`liga`、`kern` 和部分 `dlig/salt` 在语料中产生实际变化；`br/ee/or/th/va/wr` 等为字体声明的可选合字输入。四个字重由同一个可变文件实际整形，浏览器字体身份与字重均已核验，不使用伪粗体。
- **Great Vibes**：包含 `calt`、`salt`、`ss01–ss04`、数字变体等较多特性。默认 `calt` 已覆盖部分可选连字，因此直接切换 `dlig` 在本轮默认上下文中没有变化；关闭 `liga/calt` 后单独测试 `dlig`，确认能产生变化，不能据此误判特性失效。部分 stylistic sets 在西里尔样本中才发生变化。
- **Alex Brush**：标准合字与 `dlig` 有实际变化，例如字体中的 `os/ou` 组合。声明存在 `kern`，但本轮特性对照语料切换时没有变化；只报告样本行为，不声称字体完全没有 kerning。

不应默认强开所有特性。`init/fina` 作为诊断开关测试，不建议对整个词全局启用；模型可控字体若以后接入，应保持默认整形，按完整词或词组切换字体。增加字距、逐字符换字体、跨词拆出不同字号，均可能破坏连笔。

Dancing Script 的浏览器 PostScript 名随可变实例变化。测试读取 name ID 25 和 fvar 的命名实例，不仅拿默认 `DancingScript-Regular` 去判断其他字重是否回退。

## 笔画边界、行距与可读性

| 400 字重，本轮单字与样本扫描 | 最大左侧超出占位 | 最大右侧超出占位 | 无缺字整形语料的最大墨迹高度 |
| --- | --- | --- | --- |
| Dancing Script | 0.239em（`ƒ`） | 0.246em（`ł`） | 1.280em |
| Great Vibes | 0.400em（`ß`） | 0.585em（`Ƙ`） | 1.558em |
| Alex Brush | 0.446em（`ß`） | 0.650em（`K`） | 1.142em |

这不是所有文本和 OpenType 组合的全局上限。另扫描了其他 Dancing Script 字重，全部边界与病例保留在 JSON/完整产物中。侧向花体可能超出 advance，不能用字符占位宽度直接裁切；例如 32px Alex Brush 的 0.65em 约为 **20.8px**。

浏览器采用 440px 窄屏、16px 正文 / 24px 语料 / 36px 签名、**1.9em 行高**，禁止合成字体，保留可见溢出与两侧留白。深浅色 × 100%/130% 共 24 个场景；基线探针通过 Canvas 实际墨迹边界与 DOM 基线联合检查，所测签名没有超出探针行框，页面无水平溢出。这不等于仅凭 `scrollHeight` 就证明所有字形均无裁切。

实际截图中，Dancing Script 节奏较轻快，短句可读性相对好；Great Vibes 的上伸、下探与细笔画更明显；Alex Brush 更紧凑，但横向花体不能省略安全空间。**Great Vibes、Alex Brush 的 16px 长段落偏细且辨认成本高，适合约 28–36px 的签名、题词、名字，不宜整段替换聊天正文**。深色模式也不会消除小字号细笔画的问题。

对照图位于 `build/latin-signatures-round2-20261205/report/comparison.png`。图片与逐页截图为本机忽略产物，不随文档自动上传；离线目录的 `report/gallery.html` 可查看全部实例。

## 检查结果与后续建议

- **732 组整形结果**已采集，含负向缺字、可选特性开关，不能表述为全部文字均支持；另有 **3,261 次单字边界探针**。
- **104 项核心断言通过**：ASCII、四种拉丁参考集合、越南语、NFC/NFD 等价、古典拉丁样本、原文保留和 Great Vibes 西里尔等。
- **24 个浏览器场景通过**：真实字库来源、可变字重、原文不变、主题/缩放、基线墨迹与布局；外部请求 0、JavaScript 错误 0。代表截图已人工查看。
- 本轮只做本机测试，不构建应用、不做真机、不新增模型可用字体。现有外语字体、全局设置和回退逻辑不变。

建议保留三个互补候选：**Dancing Script** 用于较自然的连笔短句；**Great Vibes** 用于华丽签名及有西里尔需求的名字；**Alex Brush** 用于较紧凑的刷笔签名。若只选一款作为连笔入口，优先比较 Dancing Script；若选华丽签名入口，优先比较 Great Vibes，同时评估其约 447 KiB 体积与笔画留白。

未来若接入，建议具体 ID `dancing-script`、`great-vibes`、`alex-brush`；它们目前仍是候选，不能向模型公布为已安装。使用范围以本轮字符证据为边界，希腊语、IPA、历史文字保留专门字体与字素簇回退。

## 复现

准备本地完整字库及带 SHA-256 的 manifest，复用前轮显式依赖目录：

```sh
python scripts/test_latin_signatures.py --manifest build/latin-signatures-round2-20261205/test-manifest.json --output build/latin-signatures-round2-20261205/report --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps
node scripts/verify-latin-signatures.cjs build/latin-signatures-round2-20261205/report
```

测试脚本不联网下载、不改系统字体或应用资源。浏览器只从本地路由读取原 TTF，阻断并记录外部请求。完整字形日志保留在 `report/coverage.json`，逐段回退来源见 `report/browser-results.json`，便于区分字体覆盖与系统补字。

资料：[Dancing Script](https://fonts.google.com/specimen/Dancing+Script)、[Great Vibes](https://fonts.google.com/specimen/Great+Vibes)、[Alex Brush](https://fonts.google.com/specimen/Alex+Brush)、[Great Vibes 上游](https://github.com/googlefonts/great-vibes)、[固定 Google Fonts 源码](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a)。
