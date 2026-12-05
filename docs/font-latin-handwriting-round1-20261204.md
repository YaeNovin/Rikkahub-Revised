# 拉丁手写字体测字第一轮：Patrick Hand、Kalam、Neucha

2026-12-04。范围为三个家族、五个文件：Patrick Hand Regular；Kalam Light/Regular/Bold；Neucha Regular。只在本机忽略目录测试，没有安装到系统、加入应用、变更现有 Caveat/符号/Emoji 回退或模型字体 ID。

## 来源、版本与工具

统一采用 Google Fonts 源码修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a` 的完整 TTF，五个文件均与官方 Git blob SHA-1 一致，另记录 SHA-256。每个家族的 SIL OFL 1.1 文本与前轮已核验许可证哈希一致。原字库合计 **1,681,972 字节，约 1.60 MiB**，不是 APK 增量。

版本来自字体 name 表：**Patrick Hand 1.003；Kalam 2.001；Neucha 001.001**。Google Fonts 修订、包管理器版本和字体内部版本不混用，Neucha 版本保留原表中的前导零。

检查工具为 **FontTools 4.61.1、uharfbuzz 0.57.0 / HarfBuzz 15.0.0**；整形依赖仅放在测试目录，下载轮包与 PyPI 官方 SHA-256 匹配。该整形器版本不代表 Android 或本机 Chromium 内部使用同一版本。

机器可读数据、字体哈希、缺字列表与代表字形序列见 [JSON 结果](font-latin-handwriting-round1-20261204.json)。

## 字符覆盖

以下为字体自身 cmap 中非 `.notdef` 的映射。参考集合是 Python 编解码器解码后的唯一 Unicode 标量；CP1252/1250/1251 只是西欧/中东欧/西里尔的比较基准，不是“支持该语言全部字符”的认证。越南语集合特指 U+1EA0–U+1EF9 的 90 个预组声调字母，不包含越南语所有字符或任意叠加形式。

| 文件 | 内部版本 | 字重 | cmap 映射 | CP1252 参考 | CP1250 参考 | CP1251 参考 | 越南语声调字母 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| PatrickHand-Regular.ttf | Version 1.003 | 400 | 515 | 216/217 | 216/217 | 125/221 | 90/90 |
| Kalam-Light.ttf | Version 2.001 | 300 | 1026 | 217/217 | 217/217 | 126/221 | 0/90 |
| Kalam-Regular.ttf | Version 2.001 | 400 | 1026 | 217/217 | 217/217 | 126/221 | 0/90 |
| Kalam-Bold.ttf | Version 2.001 | 700 | 1026 | 217/217 | 217/217 | 126/221 | 0/90 |
| Neucha.ttf | Version 001.001 | 400 | 283 | 182/217 | 155/217 | 221/221 | 0/90 |

五个文件均覆盖全部 95 个 ASCII 可打印字符。三个 Kalam 文件的本轮字符覆盖相同，笔画、字宽和墨迹高度仍不同，不将它们当作同一个文件的伪粗体。

## 各家族结论

### Patrick Hand 1.003

- 适合作为日常拉丁手写的首选比较项。西欧、中东欧、土耳其与罗马尼亚/波罗的海样本中的字母覆盖良好，越南语声调集合为 **90/90**；本轮越南语句子在浏览器中全部由 Patrick Hand 本身绘制。
- CP1252 参考集合唯一缺口是 **µ（U+00B5，MICRO SIGN）**，不能拿外观相似的希腊 μ 或普通 u 替换语义。
- 古典拉丁样本缺 **ȳ（U+0233，带长音符的小写 y）**；IPA、历史字符与任意叠加变音符不完整。不能因为普通带重音元音可见就开放“所有拉丁转写”承诺。
- `é` 与 `e + U+0301` 在 HarfBuzz 中得到同一非零 glyph；越南语 `ớ` 的 NFC、NFD 和等价组合顺序也得到相同 glyph。原文序列分别保留，没有预先改写文本。
- 只有 400 文件。尚未接入，未来若需要粗体/斜体，应明确采用什么策略，不能把当前文件描述成有原生 Bold/Italic。

### Kalam 2.001：拉丁 + 天城文

**拉丁部分：** 本轮 CP1252、CP1250、土耳其 CP1254、波罗的海 CP1257 参考集合均完整覆盖，但越南语预组声调集合为 **0/90**。浏览器能显示越南语，是 Times New Roman 等系统字体在补字；不能把回退成功记成 Kalam 自身支持。古典拉丁的 ĕ/ĭ/ŏ/ŭ/ȳ 等样本仍需回退，IPA 和西里尔文字也不完整。

**现代天城文：** 三个字重对本轮 Hindi、Marathi、Nepali 句子、元音符号、数字、nukta、reph 和常见合字均无 glyph 0。浏览器代表样本的实际字体来源也确认由 Kalam 自己绘制，没有借用系统天城文字体通过测试。上游称面向天城文主要语言，本轮结论仅覆盖已列语料，不推断所有语言和全部历史形式。

整形检查包括：

- `कि`：输入保持“क + ि”的逻辑顺序，显示产生前置元音字形。
- `र्कि`：产生包含 reph 的字形序列；关闭可选 `liga/clig` 后仍保留必要天城文整形。
- `क्ष`：三个字重均替换为单个非零字形；`akhn`、`half`、`nukt`、`rphf` 等特性存在。
- `क़` 与 `क + U+093C`：NFC/分解形式得到相同字形，原字符串不变。
- `क् + ZWJ + ष` 与 `क् + ZWNJ + ष`：得到不同字形序列，均无缺字，不移除 joiner 或把控制符当作独立可见字符。

**限制：** 吠陀/扩展天城文样本中 U+0951、U+0952、U+1CDA、U+A8E0 以及 U+093A、U+093B、U+094E、U+094F 未覆盖。本轮不能据现代词句正常显示就宣布完整吠陀梵文支持。

**行高：** 本轮现代样本最大单行墨迹高度约为 Light **1.407em**、Regular **1.451em**、Bold **1.551em**。测试页面使用 1.85em 行高，16px 与 130% 字号下未发现测试块裁切。该值是本语料的测量，不是所有字符的最大值；后续接入不能直接套用较紧的拉丁正文行高。

### Neucha 001.001

- 适合紧凑、直立的日常手写；其明显优势是本轮 **CP1251 西里尔参考集合 221/221**，俄语样本完全由 Neucha 绘制。
- 仅有 283 个直接 cmap 映射。ASCII 可打印字符完整，但西欧/中东欧扩展集合明显不完整，例如缺 ã/õ/ø/ð/þ/š/ž 等部分字母或对应大写。
- 越南语声调集合 **0/90**，古典拉丁长短音、IPA 与天城文均不能独立承担。英文加少量常见重音字可用，不等于普遍拉丁语言支持。
- 只有 400 文件；没有把系统补字或伪粗体当作新增原生字重。

## Unicode、显示与回退边界

逐字比较原文，包括增补平面、NFC/NFD、组合顺序、ZWJ/ZWNJ；没有 NFC/NFKC 自动替换、剥除变音符、改写土耳其大小写或把普通字符转成数学花体。

直接 cmap、**不带回退的 HarfBuzz 整形**、**带系统回退的浏览器显示**三层分开记录。cmap 缺少组合符号不一定意味着组合显示失败，例如 `é` 的 NFD 可被整形成预组字形；反过来，浏览器页面没有方框也不代表候选字库覆盖该字符。复合/历史字符和缺字框仍是测字发现，不因自动检查通过而抹去。

20 个浏览器场景为 **5 文件 × 深浅色 × 100%/130% 字号**，每页包含 16px 正文、22px 语料、32px 标题；关闭合成字重，核验 PostScript 字体身份、逐段实际字体来源、正文布局与横向溢出。字体版本与屏幕尺寸固定，本机视觉检查不能代替 Android 实际显示验证。

## 完成的检查

- **176 组 HarfBuzz 整形结果已采集**，包括故意用于发现缺字的负向语料；不能表述成 176 组都完整支持。
- **81 项核心行为断言通过**：包括 ASCII、代表 NFC/NFD 等价、Patrick Hand 越南语、Kalam 现代天城文与 joiner、Neucha 西里尔基准。
- **20 个浏览器场景通过**：字库加载、实际身份、原文不变与布局检查；外部请求 0、JavaScript 错误 0。
- 本轮不修改生产代码、不安装 APK、不进行真机或在线模型测试。三款字体仍不在应用模型能力清单中。

## 下一步选型建议

优先级可以为：**Patrick Hand** 用于较广泛的日常拉丁手写和越南语；**Kalam** 用于现代天城文与拉丁混排；**Neucha** 用于英文/西里尔的紧凑手写短句。三者都不宜替代专门的 IPA、完整古典拉丁或中世纪文献字库。

若以后接入，继续用 `patrick-hand`、`kalam`、`neucha` 这类具体英文 ID，并逐家说明覆盖与回退，模型只选择局部文字；现阶段这些仅为候选 ID，不能使用尚未安装的字库。

## 复现与资料

本机产物位于忽略目录 `build/latin-handwriting-round1-20261204/`：`fonts/` 为原字库，`report/gallery.html` 为截图入口，`coverage.json` 为完整字形序列和缺字，`browser-results.json` 为实际字体来源。`report/comparison.png` 为三款 Regular 的对照图。

```sh
python scripts/test_latin_handwriting.py --manifest build/latin-handwriting-round1-20261204/test-manifest.json --output build/latin-handwriting-round1-20261204/report --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps
node scripts/verify-latin-handwriting.cjs build/latin-handwriting-round1-20261204/report
```

测试脚本只读取本地、带哈希的字库，不下载字体或操作全局字体目录。FontTools 和 uharfbuzz 为显式测试依赖。

- [Patrick Hand 固定源码](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/patrickhand)
- [Kalam 固定源码](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/kalam)、[Indian Type Foundry 上游](https://github.com/itfoundry/kalam)
- [Neucha 固定源码](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/neucha)
- [前轮拉丁字体候选](font-candidates-latin-20261204.md)。字体介绍使用 AnySearch/Tavily 交叉检索；最终版本和覆盖以实际文件为准。
