# 日语字体 P1：Klee One 与 Hina Mincho

后续状态：四款已选 GB/TC/Klee/Hina Regular 已正式随包并收紧内容与语言范围，见[正式接入记录](bundled-local-fonts-20261205.md)。本文件的前置测字、PLANNED 或仅测试包描述保留其当时的验证范围。

2026-12-05。按用户选择，将日语局部字体的准备范围固定为 **Klee One** 与 **Hina Mincho**。两款初期都选择 **Regular 400、内部版本 1.100**；Klee One 的真实 SemiBold 600 保留为已测替代文件，不把它当成 Regular 文件的可变轴或已启用字重。

两款继续处于 **PLANNED**：主 APK 只保留元数据，原 TTF 和原 OFL 仅放入独立仪器测试 APK。生产能力查询仍只公布 `caveat`，不会因模型输出候选 ID 而启用或下载字库。原有外语、全局字体、符号与 Emoji 的选择保持原有规则。

## 文件身份与用途

| 项目 | Klee One | Hina Mincho |
| --- | --- | --- |
| 英文 ID | `klee-one` | `hina-mincho` |
| 用途 | 日文钢笔手写、短句及正文局部样式 | 柔和明朝风格、文学正文局部样式 |
| 原文件 | `KleeOne-Regular.ttf` | `HinaMincho-Regular.ttf` |
| 内部版本 / 字重 | 1.100 / 400 | 1.100 / 400 |
| 大小 | 8,724,204 B | 6,451,924 B |
| SHA-256 | `bf4063f030cc2ae6adf0a11424a1888e5c0eb4438f1f6d02f52294af868e9b3a` | `8395fafa0c2721b4b5c274031e1336fea0f703d908b175ee21f8ba2f1ad566a0` |
| 许可 | SIL OFL 1.1 | SIL OFL 1.1 |

继续使用此前固定的 Google Fonts 源码修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`，本轮复核字节、内部版本和原许可证，不重新下载或把源码日期当作字库版本。来源见[原测字](font-candidate-testing-20261204.md)和[候选资源清单](font-candidates-cn-ja-20261204.md)。

## F-103：区分直接覆盖、整形与系统补字

| 探针 | Klee One Regular | Hina Mincho Regular | 处理 |
| --- | --- | --- | --- |
| JIS X 0208 编解码参考集合 | 6,879 / 6,879 | 6,876 / 6,879 | 是 cmap 参考集合，不作标准认证或现代日文全覆盖声明 |
| CP932 非私用区参考集合 | 7,316 / 7,326 | 7,322 / 7,326 | 完整缺口保留在审计 JSON；不能将 JIS/CP932 混为同一集合 |
| `‖` U+2016 | 有直接映射 | 无直接映射 | Hina 路径使用系统回退；不替换成 `∥` U+2225 |
| U+3000 全角空格 | 有直接映射 | 无直接映射 | 原空格保留，不能用半角空格冒充修复 |
| `ヾ` U+30FE | 有直接映射 | 无直接映射，但能整形 | Hina 的 HarfBuzz 和 Chromium 实际用自身两个字形显示；不能把 cmap 缺口直接等同于显示失败 |
| `〱/〲` | 缺直接映射 | 缺直接映射 | 平台补字；不替换为相似斜线 |
| `〳/〴/〵` | 有直接映射 | 缺直接映射 | 平台补字与原字库覆盖分别记录 |
| `𠮷` U+20BB7 | 有直接映射 | 缺直接映射 | 保留增补平面和整簇回退 |
| `𩸽` U+29E3D | 缺直接映射 | 缺直接映射 | 依赖设备系统字库，不宣称两款原字体已覆盖 |

两款的 NFC 浊音/半浊音与对应 NFD 序列产生相同的 HarfBuzz 字形序列。特别是 Klee One 不单独映射 U+3099，不能因此强拆 `か + U+3099`。应用原文、复制文本和 UTF-16 链接索引保持不变；测试只比较整形结果，不将规范化后的文本写回消息。

真机截图复核进一步确认，Android 原生在字体选择阶段会将 Klee One 的部分 NFD 假名送往较粗的系统字形，虽然单独 HarfBuzz 和 Chromium 可用 Klee 正确组合。为此新增 `JapaneseKanaText.kt`：只对已解析为 Klee 的完整假名组合使用经过原字库验证的预组合字形绘制，外层仍保留原始两个字符作为行内内容的 alternate text。原消息、链接和注解偏移不改写，Canvas 没有第二份可选择文本；未解析的候选、代码、公式、IVS、非规范组合和其他字体均不进入该路径。共 58 组规范假名对已逐一核对原文件的直接字形和整形结果。

该处理属于显示层修复，不宣称 Klee 原文件新增了组合符映射，也不改变用户全局输入或 Unicode 规范化策略。超长、大量分解假名、后台恢复及完整导出仍纳入 F-203/F-205 的正式启用前测试。

离线 Chromium 字体来源探针确认：普通汉字使用所选原字库；Hina 的 `‖` 使用系统字库，`ヾ` 使用 Hina 自身的组合字形。这是对具体测试环境的观察，不将 Windows 的回退字体名称硬编码到 Android。

## 度量与竖排

原生测字暴露出预先解析的局部字体未进入墨迹测量的问题：较高的重复号容易挤入相邻行。`LocalFontInk.kt` 现在也识别带局部字体注解、且已解析为具体 FontFamily 的范围，按实际墨迹预留行框；代码和内嵌对象仍有隔离。新增断言比较重复号的实际墨迹高度和所处行框，没有给全局正文增加固定行距。

两款均有 `vert` / `vrt2`；以日语 `ttb` 方向实际整形标点，确认产生不同的竖排字形及纵向 advance。Klee One 另有 `ruby` 特性，但不因此强制覆盖 Ruby 注音的专用字体。

浏览器夹具复用生产学术正文页和完整消息预览，补测 `vertical-rl`、横中纵、Ruby、标点、GFM 表格/引用、公式/IPA/源码隔离、选择和导出准备。测试用 CSS 和字体路由只存在于忽略的测试资源中，不放宽应用的字体 URL、HTML 或文件访问边界。

## F-106 与历史假名边界

两款都没有 cmap format 14 的显式 UVS 映射。`辻 + U+E0100`、`葛 + U+E0100` 的原序列保留，但基字显示或系统 `hasGlyph` 为真均不证明请求的异体字形正确。**完整 IVS 回退仍未完成，F-106 继续未勾选。**

Klee One 与 Hina Mincho 也不能承担完整 Hentaigana。F-104 的历史 WU、小假名等缺口，以及 F-105 的 Noto Serif Hentaigana 具体轴值和搭配字重仍单独跟踪；本轮没有擅自增加该第三家族。相关原始证据见[第六轮测字](font-hentaigana-mixing-round6-20261205.md)。

## 验证与复现

最终数量、APK 摘要、真机结果和限制见[机器可读验证](font-japanese-p1-verification-20261205.json)。字体原文件、依赖、截图和日志均留在忽略的 `build/japanese-font-p1-20261205/` 或 `app/build/reports/japanese-fonts/`，不复制到公共文档目录。

最终构建、**97 项 JVM 回归、32 个日语浏览器场景及 16 个既有混排场景、2 项真机测试**通过。真机为 USB 连接的 vivo V2301A、Android 16 / SDK 36、WebView 150.0.7871.181；保存 8 张原生与 8 张 WebView 截图。复测确认 Klee 的 NFC/NFD 假名字形及基线一致，父文本保留原序列，较高重复号的墨迹不超过所处分配的行高。没有捕获到测试包崩溃，临时亮屏超时已恢复为 600,000 ms，插电保持亮屏仍为 0。

所选两份原 TTF 合计 **15,176,128 B（约 14.47 MiB）**，测试 APK 中压缩后合计 **8,287,455 B（约 7.90 MiB）**；主 APK 新增字体字节为 **0**。完整 Kotlin 编译在较小堆下触发 GC thrashing 后，以单工作进程、Gradle 2,048 MiB、测试堆 384 MiB 通过；调整只用于本轮命令，并经过主机内存预算检查。

离线浏览器检查没有外部请求或 JavaScript 错误。真机结果是所选原文件和受控夹具的验证，不是正式字体交付、所有系统回退、完整复制/导出或性能压力测试已完成；特别是没有自动操作系统剪贴板，不把父文本的原序列断言写成整套剪贴板流程已通过。

```sh
python scripts/generate_local_font_catalog.py --check
python scripts/verify_japanese_font_plan.py --dependencies build/font-fontid-20261204/python-deps --dependencies build/latin-handwriting-round1-20261204/python-deps --stage-device-assets

python scripts/build_qa.py :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --tests '*JapaneseFontPlanTest' --tests '*LocalFont*Test' --init-script scripts/japanese-font-qa.init.gradle --offline --max-attempts 1 --heap-mib 2048
node scripts/verify-japanese-fonts.cjs

python scripts/qa_japanese_fonts.py --serial SERIAL --install --apk app/build/outputs/apk/debug/app-arm64-v8a-debug.apk --test-apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python scripts/qa_japanese_fonts.py --serial SERIAL
```

`japanese-font-qa.init.gradle` 复用独立 `.revised.fontfoundationqa` 包，与日常 QA/正式版数据分离；与上一轮中文夹具分开选择 init script，不能同时叠加两套测试资源。正式启用仍需确定交付方式、启用/卸载、完整导出和更多设备上的验收。
