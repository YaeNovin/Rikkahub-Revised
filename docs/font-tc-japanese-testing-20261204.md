# LXGW WenKai TC、Kaisei Opti、Zen Kurenaido 本机测字

2026-12-04。延续[前六组候选测字](font-candidate-testing-20261204.md)，本轮仅下载与检查候选字库，不安装到系统、不加入应用，不改变现有局部字体 ID、全局设置或外语字体回退。

## 实际文件与版本

- **LXGW WenKai TC**：官方 `lxgw/LxgwWenkaiTC` Release `v1.530`，Light / Regular / Medium 三个文件；未把 Google Fonts 中可能较旧的同名字库、Bold 名称或 Mono TC 当作本轮文件。下载内容与官方 Release SHA-256 一致。
- **Kaisei Opti**：Google Fonts 固定修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`，Regular / Medium / Bold，内部版本 **5.003**。
- **Zen Kurenaido**：相同 Google Fonts 修订，Regular，内部版本 **1.001**。
- 七个文件均为 **SIL OFL 1.1**。实际文件大小、SHA-256、来源、完整版本与度量见[JSON 记录](font-tc-japanese-testing-20261204.json)。来源修订、发行标签、内部版本分别记录。

## 覆盖结果

参考集合来自 Python 编解码器解码得到的唯一 Unicode 标量，不是国家或行业标准符合性认证。Big5HKSCS 包含增补平面与部分组合序列，不能只遍历 BMP 或单个 UTF-16 单元。下表为直接 cmap 中非 `.notdef` 的映射；映射存在不代表字形一定符合特定地区标准。

| 文件 | 内部版本 | 字重 | cmap 映射 | Big5 参考集合 | Big5HKSCS 参考集合 | JIS X 0208 参考集合 | UVS 映射 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| KaiseiOpti-Regular.ttf | Version 5.003 | 400 | 7930 | 6080/13706 | 6639/18388 | 6846/6879 | 0 |
| KaiseiOpti-Medium.ttf | Version 5.003 | 500 | 7930 | 6080/13706 | 6639/18388 | 6846/6879 | 0 |
| KaiseiOpti-Bold.ttf | Version 5.003 | 700 | 7930 | 6080/13706 | 6639/18388 | 6846/6879 | 0 |
| ZenKurenaido-Regular.ttf | Version 1.001 | 400 | 7815 | 6034/13706 | 6594/18388 | 6878/6879 | 0 |
| LXGWWenKaiTC-Light.ttf | Version 1.530; October 13, 2026 | 300 | 25694 | 13706/13706 | 16018/18388 | 6879/6879 | 41 |
| LXGWWenKaiTC-Medium.ttf | Version 1.530; October 13, 2026 | 500 | 25693 | 13705/13706 | 16017/18388 | 6878/6879 | 41 |
| LXGWWenKaiTC-Regular.ttf | Version 1.530; October 13, 2026 | 400 | 25694 | 13706/13706 | 16018/18388 | 6879/6879 | 41 |

## 发现与建议

### LXGW WenKai TC

繁体中文、港澳台用字与本轮注音样本可用性优于两个日文字体。Regular/Light 覆盖 Big5 参考集合 **13,706/13,706**；Big5HKSCS 为 **16,018/18,388**，仍不能宣称覆盖全部香港增补字符。

**Medium 存在一个可复现缺口：全角小写 `ｌ`（U+FF4C）映射到 `.notdef`；Regular/Light 正常。** 该项同时造成 Big5、GB2312 和 JIS 参考集合各少一个。字库哈希与上游发行一致，属于本次二进制的覆盖差异，不能归因为源文件 UTF-8 损坏；后续若接入需保留缺字回退，或换经核验的修复版。此次不修改上游字体。

上游说明与 cmap 均确认“真／眞”“為／爲”“緒／緖”共用字形。**码点和文本仍不同，但外观被合并**，不适合需要视觉区分这些字形的校勘、古籍比较或地区规范教学。`臺／台`、`裏／裡` 等本轮字对仍分开映射，不能把局部合并概括成所有异体字都合并。

TC 三个文件均有 41 个显式 UVS 映射和 `vert`，测试额外读取其声明的前三个 UVS。样本 `辻 + U+E0100` / `葛 + U+E0100` 没有显式映射，不能因基字可见就认为指定异体受支持。

建议：繁体局部手写/文楷优先从 **Regular** 比较起；Light 要检查深色小字号笔画，Medium 则需对 U+FF4C 缺字与回退做接入前处理。用于古籍时提供字形差异说明，不能靠更换字体更正原文。

### Kaisei Opti

三个字重的 cmap 覆盖一致。JIS X 0208 参考集合为 **6,846/6,879**；缺口包括 prime/double-prime `′″`（U+2032/U+2033）、`⇒`（U+21D2）及若干数学符号。缺字需交由应用原有符号字体回退；不应让这些符号触发整段公式。

有 `vert` / `vrt2`，没有 Format 14 UVS。未直接映射组合浊点 U+3099，但本机 Chromium 对测试 `か + U+3099` 可整形显示；字形来源记录保留在浏览器报告中。这不是所有 Android 设备的保证。

适合日文文学正文、明朝风格的短段与标题；它是具体字体，不应误称为通用“手写”字体，也不宜用其日文字形替代繁体中文规范字体。注音和数学符号不在同等覆盖范围内。

### Zen Kurenaido

本轮内部版本 **1.001**，只有 400 字重。日文参考集合 **6,878/6,879**，未直接映射 **U+2015 `―` HORIZONTAL BAR**，应与 U+2014 EM DASH 分开检查，不自动替换字符。含 `ccmp` / `mark` / `mkmk` 和 `vert` / `vrt2`，但组合浊点 U+3099 仍未单独出现在 cmap 中；本机测试由整形路径正常显示。

适合轻松的日文短句、手写观感的局部段落；笔画较细，深色小字号比标题更需检查，不能凭浏览器页面无报错就判定长正文可读性最佳。无增补平面 cmap 和显式 UVS；古假名、罕见字、注音及符号需要回退。

### 名称编码与字体身份

TC 的实际 `name` 表包含正确的 UTF-16BE 简繁体中文名称及英文 PostScript 名称。本机 Chromium 的 CDP `familyName` 字段出现了中文名称乱码，但页面原文没有变化，PostScript 名称和加载字形均匹配。测试因此使用实际 `postScriptName` 与字体 name ID 6 核对身份，原始日志保留；不能从调试元数据的乱码推断字库文件或正文已被破坏，更不能拿这个字段充当稳定的模型字体 ID。

## 验证范围

**7 个文件 × 深浅色，共 14 页检查通过**：实际字体加载、全部样本文本逐字一致，UTF-8/增补平面/NFC/NFD/选择符保留，无外部请求或 JavaScript 错误。测试覆盖繁简、港台用字、注音、全半角、历史假名、组合浊点、IPA/数学、Emoji、Ruby 与竖排。已视觉查看代表截图；字库缺字与系统回退仍记录为选型限制。

使用 FontTools 4.61.1。本轮未改生产渲染代码、未构建 APK、未进行真机验证，不将这 14 页检查描述为 Android 已接入验证。

本机文件位于忽略目录 `build/font-expansion-20261204/`：

- `fonts/`：七个字库及下载清单所指文件。
- `report/gallery.html`：深浅色截图对照。
- `report/coverage.json`：完整码点、字形合并与覆盖数据。
- `report/browser-results.json`：各段实际字体来源。

```sh
python scripts/test_font_candidates.py --manifest build/font-expansion-20261204/test-manifest.json --output build/font-expansion-20261204/report --dependencies build/font-fontid-20261204/python-deps
node scripts/verify-font-candidates.cjs build/font-expansion-20261204/report
```

## 官方来源

- [LXGW WenKai TC](https://github.com/lxgw/LxgwWenkaiTC)、[v1.530](https://github.com/lxgw/LxgwWenkaiTC/releases/tag/v1.530)：字形合并与 UVS 边界。
- [Kaisei Opti 固定源码](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/kaiseiopti)、[Zen Kurenaido 固定源码](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/zenkurenaido)。
- 字体介绍经 AnySearch / Tavily 交叉检索；最终版本与覆盖结论以下载字库本体为依据。网页抽取中的乱码不进入测字语料。
