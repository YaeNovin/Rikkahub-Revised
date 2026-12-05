# 中文与日语局部字体正式接入

2026-12-05。本轮将已完成前置处理的四款原字库纳入应用资产，与 Caveat 一起用于聊天正文中的受控局部字体。模型仅能选择局部范围，不能改变用户的全局阅读设置。

后续[字形一致性修复](local-font-glyph-consistency-20261205.md)增加固定区域排版与实际 cmap 覆盖校验；四款新字体缺字时改为整段撤销局部字体，下文测试次数保留为正式接入当时的结果。

| 英文 ID | 字体与版本 | 实际字重 | 语言声明 |
| --- | --- | --- | --- |
| `caveat` | Caveat 2.000 | 原有 400–700 | 可省略，既有外语选择保留 |
| `lxgw-wenkai-gb` | LXGW WenKai GB 1.530 | Regular 400 | 中文 `lang="zh-Hans"` |
| `lxgw-wenkai-tc` | LXGW WenKai TC 1.530 | Regular 400 | 中文 `lang="zh-Hant"` |
| `klee-one` | Klee One 1.100 | Regular 400 | 日语 `lang="ja"` |
| `hina-mincho` | Hina Mincho 1.100 | Regular 400 | 日语 `lang="ja"` |

文件大小、SHA-256、固定源版本、用途、语言范围和限制均来自同一份[字体 manifest](../app/src/main/assets/html/renderers/local-fonts-manifest.json)。四款新增字体各附原始 OFL 1.1 文本，未裁字、改名或修补字形。TC Medium 与 Klee SemiBold 不在本次交付名单中。

## 使用契约

```html
普通正文，<span data-font="caveat">A handwritten note</span>，普通正文。
普通正文，<span data-font="lxgw-wenkai-gb" lang="zh-Hans">春风又绿江南岸。</span>，普通正文。
普通正文，<span data-font="lxgw-wenkai-tc" lang="zh-Hant">春風又綠江南岸。</span>，普通正文。
普通正文，<span data-font="klee-one" lang="ja">春の風。が が。</span>，普通正文。
普通正文，<span data-font="hina-mincho" lang="ja">花の色。「文学」</span>，普通正文。
```

代码围栏这里只用于展示语法；实际聊天直接输出 `span` 标记。标记中的内容限定为自然语言文字及相邻的普通数字、空白和标点，不包括 Emoji、数学/其他符号、LaTeX、IPA 标记、代码、Markdown 格式、Ruby、链接或嵌套字体标记。这些元素放在字体标记外，继续走原有渲染。若需要整个链接中的文字采用局部字体，可以让链接包裹字体标记；字体标记本身不再包裹链接或其他格式。

不合规时撤销**整个标记的局部字体指令**，保留其文字和现有语义渲染，不删除消息内容，也不把混入的公式转换成普通字。源码、存储、复制文本及 UTF-16 注解位置不因规则变化而改写。

中文字体只接受声明为 `zh` 或其受控子标签的汉字正文，不接受假名、拉丁、韩文等混入；日语字体只接受声明为 `ja` 或其子标签的汉字/假名正文，不用于声明为中文的内容，也不接管拉丁字母。需要混排时将外语或特殊对象置于独立的普通正文范围。

**汉字并不能自动标识语言。** 应由模型或作者声明实际语言，应用校验声明与字体类别、字符范围是否相符。对于汉字完全相同却语言不同的句子，应用不声称能进行可靠的语义识别；缺少有效语言声明的四款新字体标记不生效。原有 `caveat` 格式可不加 `lang`，新规则只收紧其内容边界，不改变既有全局艺术字体选项。

## 实现与回退

- 原生正文在 DOM 入场和最终 `AnnotatedString` 两处检查；只有完整字簇、正确语言、纯文本且资源可用时才附加字体。
- 学术 WebView 与完整消息预览使用同源生成的资源目录和匹配的 JavaScript 策略；在符号与公式排版前清理无效字体指令，不开放外部字体或任意 CSS。
- `get_text_capabilities` / `list_renderers` 返回全部实际可用字体、版本、`language_scope`、`lang_required`、字重和限制，并同步说明内容规则。
- 字库及许可证在构建时校验摘要；应用后台验证资源完整性。不可用字体撤下能力列表，既有消息保留可读回退。
- 延续完整字簇与实际墨迹行框；Klee 的分解浊音仍只在显示层使用已验证的等价字形，原始 NFD 序列保留。

已知字库边界仍然成立：TC 共形字不能用于忠实视觉校勘；Hina 的部分标点和生僻字依赖系统回退；所选文件不保证任意 IVS 或全部历史假名。具体前置证据见[中文 P1](font-foundation-and-chinese-preparation-20261205.md)、[日语 P1](font-japanese-p1-20261205.md)。正式接入不等于这些覆盖缺口已经补齐。

## 验证与资源预算

本轮使用真实生产资产进行 JVM、离线浏览器和独立 Debug 包验证，结果及 APK/字库摘要见[验证记录](bundled-local-fonts-verification-20261205.json)。没有推送 GitHub、发布正式版或覆盖日常 QA/正式应用。

最终通过 **97 项 JVM 测试、118 个离线浏览器场景和 2 项真机测试**。真机覆盖 20 个原生与 4 个 WebView 字体显示组合，包含浅色/深色及字号变化；浏览器验证未产生外部请求或 JavaScript 错误。设备临时亮屏设置已恢复。本轮结果仅代表该设备及合成样本，不替代完整 IVS、历史假名、导出或内存生命周期验证。

四款新增原 TTF 共 **56,687,972 B（约 54.06 MiB）**，在本轮 Debug APK 中的 TTF 压缩条目合计 **32,216,127 B（约 30.72 MiB）**。这两项分别是原字库与 APK 字体条目大小，不是整包增量或运行时内存。字体族按当前消息请求的 ID 装载、缓存上限保持 8；原有 Caveat 实例复用，普通消息不实例化四款新字体。

```sh
python scripts/generate_local_font_catalog.py --check
python scripts/build_qa.py :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --tests '*BundledLocalFontsTest' --tests '*JapaneseFontPlanTest' --tests '*LocalFont*Test' --init-script scripts/bundled-font-qa.init.gradle --offline --max-attempts 1 --heap-mib 2048
node scripts/verify-bundled-fonts.cjs
python scripts/qa_bundled_fonts.py --serial SERIAL --install --apk app/build/outputs/apk/debug/app-debug.apk --test-apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python scripts/qa_bundled_fonts.py --serial SERIAL
```

新 init script 只隔离应用 ID，不注入任何候选字库或测试字体 CSS。四款字体和许可证均来自主 APK，避免将此前测试包注入成功误当成正式资源已经接通。
