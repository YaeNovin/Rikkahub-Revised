# 第七轮测字：Noto Sans Runic 与 BabelStone Runic

2026-12-05。紧接第六轮，完成两款原字库的本机比较。测试标准 Unicode 文字、组合卢恩、显式方向与镜像；不把拉丁文字自动替换成卢恩，不接入应用或系统字体。

## 实际文件与版本

| 项目 | Noto Sans Runic | BabelStone Runic |
| --- | --- | --- |
| name 表实际版本 | **2.002**，附 ttfautohint 字符串 | **7.004 November 9, 2023** |
| 原始文件体积 | **55,800 B，约 54.5 KiB** | **57,444 B，约 56.1 KiB** |
| 字重 | 静态 400 | 静态 400 |
| 字形 / 直接 Unicode 映射 | 431 / 426 | 339 / 198 |
| 本轮 Runic 已分配字符 | **89/89** | **89/89** |
| format 14 UVS 映射 | 0 | 0 |
| 实际特性 | `ccmp/kern/locl/mark/mkmk/ordn` | **`liga/rtlm`** |
| 许可证 | OFL 1.1 | OFL 1.1，另核验 name ID 13 完整许可 |

Noto 来自固定 Google Fonts 修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`，核验大小、Git blob SHA-1 和 SHA-256。BabelStone 来自官网实际下载链接，核验实际版本及许可并保存网页快照和本地 SHA-256；官网页面没有独立发布校验摘要，不能将本地摘要称为“上游独立校验通过”。

这里测的是通用 **BabelStone Runic**，不是另一个 **BabelStone Runic Elder Futhark** 或 Ruled 字体，不能借用它们的时期字形和非标准变体序列能力。

## 标准文字覆盖和混排

以固定 **Unicode 18.0.0 UCD** 枚举 U+16A0–U+16FF 的 89 个已分配字符。两款的 cmap、无回退 HarfBuzz、浏览器全部字形来源都通过，分组包括：

- Elder Futhark 24 个字母。
- Younger Futhark 长枝、短枝各 16 字符样本。
- Anglo-Saxon 8 个补充字符样本。
- Medieval dotted 16 字符样本。
- 卢恩标点和历法符号 6 项。
- Unicode 7 增补的 U+16F1–U+16F8 共 8 项。

两款都不是完整的拉丁转写、汉字、Emoji 或变体假名字库。本轮拉丁参考集合直接 cmap 为 Noto **13/15**、BabelStone **6/15**，两者均缺 `ǫ/ʀ` 直接映射，BabelStone 还缺 `þ/ð/ŋ/æ/œ` 等。整形可能将部分缺少直接 cmap 的字符分解成已有字形，浏览器也会使用系统字体；这些层次分开记录，不能从整句可见反推原生覆盖。

浏览器混排记录了 Times New Roman、Microsoft YaHei UI、Segoe UI Emoji 等实际回退。生产使用应保留普通正文和转写字库兜底，不能把整个消息统一交给 Runic 字体。

## 26 组 ZWJ 合字

从 BabelStone 原文件的 GSUB `liga` 提取并验证 **26 组**规则，包含 `ᚷ‍ᚨ`、`ᛖ‍ᚱ`、`ᚠ‍ᚠ`、`ᛞ‍ᛞ` 等。每组分别测试：原 ZWJ 序列、去掉 ZWJ、改为 ZWNJ、关闭 `liga`。

| 输入/开关 | Noto | BabelStone |
| --- | --- | --- |
| 原 ZWJ 序列 | 两个可见字形 | **一个已声明合字** |
| 去掉 ZWJ | 两字 | 两字 |
| ZWNJ | 两字 | 两字 |
| `liga:0` | 两字 | 两字 |
| 未声明的 `ᚠ‍ᛟ` | 两字 | 两字 |

HarfBuzz 的“可见字形”按有 advance 的字形统计。Chromium CDP 在未合字序列中还统计零墨迹 ZWJ/ZWNJ，因此接口常返回 **3**；BabelStone 成功合字时返回 **1**，纯两字返回 **2**。没有把接口中的隐藏控制字形计数误判成第三个可见字符。

全部 26 组也在 16 个浏览器场景逐项验证原序列、字体来源、字形数、ZWNJ 与 `liga:0` 对照。源文本和选区保持 ZWJ，不用预合成的 PUA 替换。未知组合保留分字，不自动造字或推测其历史读法。

官网示例表与实际文件有差异：网页列出 23 行，原文件有 26 组；额外三组与 IOR 组合有关。F–F 一行的码点栏写成 `16A0 + ZWJ + 16A9`，S–S 写成 `16CB + ZWJ + 16BC`，其可见示例及实际 GSUB 分别为相同字母重复，即 `16A0/16A0` 与 `16CB/16CB`。测试以实际二进制规则为准，没有将网页码点栏的笔误复制成测试预期。

## 方向、字序与镜像

Unicode Runic 为强 LTR。两款均验证：

1. 默认 LTR 按原顺序排列。
2. **仅 `dir=rtl` 不会把强 LTR 卢恩字母倒序。**
3. 受控 `<bdo dir="rtl">` 可以改变视觉排列，DOM 和复制仍保留原逻辑文本。
4. 在同一 DOM 节点、相同像素位置切换 `rtlm`，排除两行截图位置不同带来的伪差异。

Noto 可以在显式 RTL override 下重排，但没有 `rtlm` 字形替换，同一位置的特性开关截图一致。BabelStone 在 HarfBuzz 对 89 个单字符均出现 `rtlm` 字形替换；代表方向字符串的浏览器像素也随开关变化，验证了真正的镜像效果。对称字形存在替换不一定肉眼不同，不能把“89 项替换”理解为每个字形都不对称。

官网把 U+202D 误称为 RLO；正确的是 **U+202D=LRO，U+202E=RLO**。本轮用受控 HTML/CSS 表达方向，没有向普通源文注入隐藏控制符。字序重排、镜像、旋转和沿路径碑铭是不同能力，本轮没有实现后两项，也没有决定某段史料应采用哪个方向。

两款均无 format 14 映射。额外保留 `ᚠ + VS1/VS2` 原文探针；基字可见不能作为选择序列支持的证据，更不能宣称通用 BabelStone 字体支持 Elder Futhark 文件中的非标准 UVS。

## 显示、测试结果与建议

**160 项核心断言、774 组整形记录和 16 个浏览器场景通过。** 整形记录保留拉丁/CJK/Emoji 等负向缺字，不代表全部混排样本原生覆盖。

浏览器矩阵：两字体 × 320/440px × 深浅色 × 100%/130% 字号。每页含 89 字符清单、全部合字/普通字对照、四种方向、混排与代表墨迹/基线探针。所测探针没有裁切，文档没有横向溢出；原文、选区及 ZWJ 保留。外部请求 **0**，JavaScript 错误 **0**。

环境：Chromium **153.0.8010.12**，FontTools **4.61.1**，uharfbuzz **0.57.0 / HarfBuzz 15.0.0**。覆盖集合来自官方 Unicode 18.0.0 文件并核验哈希，Python 16.0.0 数据库版本另记。

实际对照图中，Noto 同字号更紧凑、便于普通正文中连续排布；BabelStone 占宽稍大、符号和合字的差异更明显。两款深色窄屏 130% 均能自然换行，无代表探针裁切。以上是本轮截图的比较，不是所有字号、字体栈或设备上的保证。

**标准学术文字显示优先 Noto；明确需要组合卢恩或镜像碑铭模式时优先 BabelStone。** 两文件体积只差 1,644 B，不能以体积作为主要取舍依据。如果只选一款且确实需要这两项能力，BabelStone 更全面，但必须附上合字清单、受控方向和正文/转写回退。字体覆盖不等于时期字形认证、读音、翻译或碑铭真实性。

本轮结果限定于本机，未验证 Android 原生、WebView、设备、截图导出或 PDF 链路，不构建 APK，也不推送 GitHub。

## 产物与复现

`build/historical-font-rounds6-7-20261205/round7/coverage.json` 保存完整 cmap、许可、合字、字形/定位与方向结果；`browser-results.json` 为实际字体和像素记录；`gallery.html` 为截图入口；`comparison.png` 为两款原字库对照。原 TTF、官网快照、UCD 和许可保存在上级忽略目录。摘要见[机器可读结果](font-runic-round7-20261205.json)。

```sh
python scripts/test_historical_font_candidates.py --round 7 --source build/historical-font-rounds6-7-20261205 --output build/historical-font-rounds6-7-20261205/round7 --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps
node scripts/verify-historical-font-candidates.cjs build/historical-font-rounds6-7-20261205/round7
```

脚本只使用已经准备的本地字库及依赖，不自动下载。`--comparison-only` 可只生成对照图。

来源：[固定 Noto 字库](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a/ofl/notosansrunic)、[Noto 发行](https://github.com/notofonts/runic/releases)、[BabelStone 官网](https://www.babelstone.co.uk/Fonts/Runic.html)、[实际 TTF 下载](https://www.babelstone.co.uk/Fonts/Download/BabelStoneRunic.ttf)、[Unicode 18 UCD](https://www.unicode.org/Public/18.0.0/ucd/)、[Unicode 双向算法](https://www.unicode.org/reports/tr9/)。研究经 AnySearch 与 Tavily 交叉核验，最终以原字库和实测为准。
