# 局部中文与日文字体的字形一致性

2026-12-05。在[正式接入](bundled-local-fonts-20261205.md)的四款原字库上增加物理字形来源约束。语言声明用于表达语种并排除冲突，不能单独证明实际用了哪一份字形。

## 固定字体，而不是从系统语言猜字形

| 字体 ID | 字形来源 | 固定排版语言 | OpenType 语言 |
| --- | --- | --- | --- |
| `lxgw-wenkai-gb` | 原始 GB Regular 1.530 | `zh-Hans` | `ZHS` |
| `lxgw-wenkai-tc` | 原始 TC Regular 1.530 | `zh-Hant` | `ZHT` |
| `klee-one` | 原始 Klee One Regular 1.100 | `ja` | `JAN` |
| `hina-mincho` | 原始 Hina Mincho Regular 1.100 | `ja` | `JAN` |

所选字体 ID 固定文件、字重、区域语言和局部字形特性。原生 `SpanStyle` 固定 `localeList`、Regular 400、正常样式和 `locl`，关闭合成粗体/斜体；WebView 使用相同字体、规范化后的 `lang` 和对应 CSS。周围段落或手机的语言不能把 GB 字形切换成 TC/JP 字形。已有全局外语字体选项和 Caveat 策略不变。

仍要求四款新字体有明确语种声明。`zh` 可按所选 GB/TC 字体确定固定排版区域；`zh-CN`/`zh-SG` 与 GB 一致，`zh-TW`/`zh-HK`/`zh-MO` 与 TC 一致。GB 配 `zh-Hant`、TC 配 `zh-Hans`、脚本与地区矛盾的组合，以及中文字体配日语声明，均撤销整段局部字体。声明不用于覆盖固定字体的地区字形。

## 拒绝字体内部悄悄补字

`scripts/font_cmap.py` 直接读取固定原 TTF 的 Unicode cmap 与 format 14 变体序列，排除 glyph 0。生成器输出同源 Kotlin 区间表与浏览器覆盖表；常规生成/校验仅使用 Python 标准库，不增加 Gradle 或应用运行时的 Python/FontTools 依赖。

每个成功应用的中文/日文字体片段必须由所选字库完整覆盖，包括普通标点、空白及通过内容规则的组合簇和变体序列。不再因为一个汉字在某个 Unicode 汉字区段中，就认定原字库一定有它。

遇到缺字、未验证变体或不完整字簇时，**整个字体片段退回原有正文**，不会留下半段手写、半段系统字体的局部字形拼接。Klee 经过验证的 58 对分解浊音沿用原来的显示修复；源 NFD 文本、复制与选择偏移不改写。WebView 字体未实际加载时同样撤销完整指令；不能用 `document.fonts.check()` 对不存在字体返回真来假装接入成功。浏览器也会清除与所选 ID 不符的局部字体 CSS 类。

## 不做的字符转换和不能承诺的部分

这里的一致性是**同一个字体片段始终由指定的、固定区域的原字库绘制**，不要求 GB、TC、Klee、Hina 四款原本不同风格的字体画出相同轮廓。缺字后撤销局部字体的普通正文，仍使用用户既有的正文与系统回退策略；不能把这一回退称为跨 ROM 字形完全相同。

不自动简繁转换、不把日文新字体换成中文汉字，也不通过 NFKC 消除兼容字或异体字选择符。共享汉字本身不能可靠证明一段纯汉字是中文还是日语；作者的语种语义仍需要正确。此次通过固定文件与实际覆盖验证，保证显示来源，而不是声称能检测作者是否把纯汉字的语种写错。

TC 原字库已有的共形字（如 `真/眞`、`為/爲`、`緒/緖`）不会因固定区域而重新长出不同轮廓。忠实字形校勘、全部 IVS/历史假名、完整导出与多设备矩阵仍是独立待办。本轮不修改原字体文件或许可证。

## 校验入口

```sh
python scripts/generate_local_font_catalog.py --check
python scripts/verify_local_font_glyphs.py --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps
node scripts/verify-local-font-glyphs.cjs
```

`LocalFontGlyphPolicyTest` 生成 360 个原生/浏览器策略对照样本及两种生产 HTML。浏览器检查真实字体来源、五种外层语言下的截图像素一致性、错误声明/缺字回退和不可加载字体回退。真机测试通过生产字体解析器获取 `Typeface`，对 Android 实际整形使用的字体缓冲区计算 SHA-256，核对其是否来自所选原 TTF；仅更改测试进程的语言，并在结束后恢复。

官方依据与交叉资料：

- [Compose SpanStyle](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/SpanStyle)：`localeList` 参与区域字形选择；同时提供字体、特性与合成控制。
- [OpenType cmap](https://learn.microsoft.com/en-us/typography/opentype/spec/cmap)：实际字符到 glyph ID 的映射及默认/非默认变体序列。
- [Font fallback deep dive](https://raphlinus.github.io/rust/skribo/text/2019/04/04/font-fallback.html)：Han 统一编码下，码点不足以决定区域字形，回退还需要语言信息。

本轮结果：**124 项 JVM 测试、94 个离线浏览器场景、3 项 USB 真机测试全部通过**。新增浏览器场景覆盖五种外层语言的 40 个页面组合，各执行 360 个原生/JavaScript 策略对照；四款字库共 90,765 个码点与 82 个变体序列的映射通过 FontTools 独立比对。覆盖表记录不等于绕过纯文本内容规则、自动开放全部变体序列。

真机为 vivo V2301A：20 个原生显示组合、4 个 WebView 显示组合，以及四款字体 × 五种进程语言的 20 个实际字形来源组合通过，保留 28 张截图。Android 实际整形字体缓冲区的 SHA-256 与四款原 TTF 一致，临时亮屏设置恢复，无测试包崩溃记录。设备默认语言只在测试进程内临时调整，不改变手机的系统语言设置。

主 APK 与测试 APK 构建、签名及覆盖安装检查通过。构建使用离线缓存、1280 MiB Gradle 堆和单工作进程；此前 1536 MiB 的启动方案因主机内存预算不足而未启动，没有绕过预算检查。此前正式接入记录中的 97/118/2 是上一轮结果；本轮证据路径、摘要与安装包身份见[机器可读验证记录](local-font-glyph-consistency-verification-20261205.json)。本轮只覆盖独立 Debug 测试包，没有推送 GitHub 或覆盖日常 QA/正式包。
