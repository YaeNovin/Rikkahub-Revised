# 正文注音、古文竖排与校勘注

更新：2026-12-02。Android 用户消息、模型回复和整条消息的网页预览使用同一组受控正文语义；渲染目录版本为 13。原有语言学 JSON 围栏与工具入口继续保留。后文带日期的旧测试数量描述当时的验证范围。

## 无需代码围栏的正文

下面的内容直接写入 Markdown 正文。存储的消息、复制出的原始消息和发送给模型的文本不因显示而改写。

| 内容 | 写法 | 显示 |
| --- | --- | --- |
| 拼音 / 假名 | `<ruby>汉字<rt>hàn zì</rt></ruby>`、`<ruby>漢字<rt>かんじ</rt></ruby>` | 读音附在原文上方，词组整体保留 |
| 注音符号 | `<ruby lang="zh-Bopo" data-position="inter-character">漢<rt>ㄏㄢˋ</rt></ruby>` | 原文右侧的竖向注音；建议每个汉字独立一组 |
| IPA | `word /t͡ʃ/`、`<ipa>kat</ipa>` | 原生系统字体回退 / 网页随包 Doulos SIL，统一显示 `/…/` |
| 句法树 | `<syntax-tree>{"version":1,"root":{"label":"S","children":[{"label":"NP"},{"label":"VP"}]}}</syntax-tree>` | 正文中的树图，沿用既有节点、深度与标签上限 |
| 日文竖排 | `<vertical lang="ja">古文与注音……</vertical>` | 由右向左排栏、从上向下阅读，宽内容横向滑动 |

也接受 `<div class="vertical-rl" lang="ja">…</div>` 和限定的 `writing-mode: vertical-rl` 声明；`vertical-lr` 必须显式声明。作者的其他 CSS 与属性不会带入显示页。Ruby 可用 `data-position="under"` 在另一侧注音。多层 Ruby、任意样式和自动读音推断不在本轮范围内。

普通 ASCII 路径 `/tmp/`、网址、数学中的除号不会自动解释成 IPA。自动识别斜杠写法需要包含 IPA 专用字符、组合附加符号或重音等特征；纯 ASCII 音标用 `<ipa>` 明确指定。此前 IPA JSON 的 `notation` 字段仍可读取，但当前显示统一用斜杠，不把显示分隔符当作音系学分析结论。

语义标签必须完整闭合。流式输出尚未闭合时保留源码，不猜测缺失内容；代码围栏、缩进代码和链接目标不应用这些转换。Markdown 行内代码中的完整学术标记按既定规则渲染，其余部分仍为字面代码；关闭对应设置时保留原始标签、定界符和反斜杠。裸 JSON、任意方括号树和普通词语不自动生成句法分析。

## 古日语与文献学

原样保留历史假名、踊字、组合浊点、异体字符和变体选择符，包括 `ゐゑヰヱ`、`々ゝゞ`、`〱〲`。不进行 NFKC、现代假名转换或音读/训读推断。竖排使用 CSS Writing Modes、严格换行规则及字体的 `vert` / `vrt2` 特性处理标点与小假名，Ruby 随排版方向位于字旁。短数字串可用 `<tcy>12</tcy>` 作纵中横。

日文、汉字及罕见古字仍依赖设备字体的覆盖；本轮没有引入一套完整的变体假名字库，也不声称能重现手稿字形、全部训点或完整日文禁则。缺字不能通过自动改写原文来掩盖。

支持以下 **TEI P5 启发的受控片段子集**，不是完整 TEI 文件导入或校勘数据库：

```xml
本文<app><lem>春</lem><rdg wit="#A #B">花</rdg><note>底本作春。</note></app>。
<choice><sic>旧</sic><corr>舊</corr></choice>
<note n="一">本段的校注。</note>
<vertical lang="ja"><ruby>物語<rt>ものがたり</rt></ruby>。<unclear>疑</unclear><supplied>補</supplied><gap extent="二字"/><lb/>次行。</vertical>
```

- `app` 的 `lem` 作为正文读法，点击 `〔校〕` 展开异文、`rdg wit` 的见证本标记及注释。
- `choice` 优先显示 `corr`、`reg` 或 `expan`，展开后保留 `sic` / `orig` / `abbr` 等原读法。
- `note n` 显示可展开的校注。`lb` 为换行，`supplied` 用括号标记补字，`unclear` 加虚线下划线，`gap extent` 显示缺文说明。
- 标签、文本和见证本标记都是数据，不会读取远程文献、执行脚本或自动产生链接请求。

## 公式与化学式

支持正文的 `$…$`、`$$…$$`、`\(…\)`、`\[…\]`，以及明确的 `\ce{…}` / `\pu{…}`。在 Markdown 处理前保护完整公式，避免反斜杠、下标、紧邻中文、对齐环境和 HTML 混排被解释成普通 Markdown；不重复包裹已有定界符。

普通行内与独立公式复用原生 JLaTeXMath；化学式、复杂文学片段及整条消息的网页预览继续使用随包 KaTeX / mhchem。金额 `$5 … $10` 不作公式。裸宏推断仅提取完整宏及其参数；宏后接正文时按行内公式处理，余下文字保持正文。未闭合的行内定界符不跨越空行去匹配后面的段落。关闭「LaTeX 渲染」时保留显式公式的分隔符与反斜杠，未知命令沿用相应引擎的回退。

## 设置、模型与运行边界

「设置 → 常规」中的 IPA、Ruby、句法树开关同时控制正文与既有围栏。新增「文学竖排 / 校勘注」开关；关闭后显示原文标签和文字。模型的当前请求提示、`list_renderers` 和 `get_session_capabilities` 会获知开关；`annotated_text` / `literature` / `critical_apparatus` 工具入口可提交相同片段，关闭时返回 `renderer_disabled`。

普通上方 Ruby 注音、IPA 与常规公式使用 Compose 原生文字和行内占位；Ruby 只为实际基字及注音预留高度，不再把所在段落整体交给 WebView，也不占用图形加载预算。注音按当前字体测量，正文继续使用原生的换行、链接、选择、引号和 HEX 配色。独立公式与前后正文分开排版。关闭设置后，Ruby / IPA / 公式原式以字面源码显示，不再解释成 HTML 或公式。

竖排、侧方/下方注音、句法树、校勘注及化学式仍使用透明的离线 WebView。正文颜色取当前文字样式，字号随 Compose 字体缩放；浏览器 IPA 使用随包 Doulos SIL，原生 IPA 使用系统衬线字体回退。只重建许可的 DOM 元素，丢弃作者样式、事件及外部资源，KaTeX 使用 `trust:false` 与展开预算。正文链接和引用只有实际点击才交给原生处理器，脚本触发的导航被阻止。这些复杂排版仍沿用最多 6 个活跃内嵌 WebView 的预算、可见区域加载、父列表垂直滑动与离开后回收。

校勘展开通过 `ResizeObserver` 更新原生高度，不进行后台定时轮询。消息图片导出展开校勘注，长竖排按栏宽分为纵向排列的图片面板；过长内容沿用导出上限与提示。独立 Web UI 尚未同步本轮新增标签。

## 验证

本机入口：`AcademicProseTest`、`LatexNormalizationTest`、`LinguisticRenderSpecTest`、`RenderingToolsTest`，并回归 Markdown、HTML 保护、WebView 资产与导出。`node scripts/verify-academic-prose.cjs` 读取生产 Kotlin 生成的 HTML，使用本地真实 KaTeX/mhchem、字体和句法树脚本，测试 320/412 宽度、深浅色、校勘展开、长竖排横滑与分栏导出、关闭开关、恶意属性和整条消息网页预览；所有远程资源请求均被测试拦截。

真机用例为 `AcademicProseDeviceTest`，在独立 `.revised.citationqa` Debug 包中通过生产 `MarkdownBlock` 检查用户/模型两条路径、深浅色、大字体、化学式、竖排、校勘高度、关闭设置和真实链接手势。不修改真实会话或调用付费模型。

最终结果：

| 检查 | 结果 |
| --- | --- |
| Kotlin / APK | 主源码、androidTest 编译及独立 Debug 主包/测试包构建成功 |
| JVM | 112 项定向回归通过，包括代码/URL 排除、公式边界、金额保护、CJK UTF-8 编码预算、设置回退和模型工具发现 |
| 浏览器 | 新正文 34 场景、既有语言学 33 场景通过；新正文场景外网资源请求为 0 |
| USB 真机 | vivo V2301A 最终包新增 3 项正文用例全部通过；11 项联合回归通过 10 项，旧知识库引用用例发生等待超时，单独重跑通过。更早一轮曾 11/11 通过，但该用例仍存在测试时序不稳定，不把重跑记作最终联合零失败 |
| 目视核对 | 深色大字体的注音、IPA 与反应式清晰；竖排完整显示多字符栏，Ruby 随列排布；校勘展开可读 |
| 校验 | `git diff --check`、脚本语法和文档链接检查通过，临时 USB 保持亮屏设置恢复为原值 |

真机截图发现初版 `max-height:65vh` 会依赖内嵌 WebView 初始高度，把竖排挤成短列；最终改为有界字行长度，新增“初始视口仅 80px”浏览器检查及真机原生高度断言。校勘注另发现 DOM 已增高但原生控件未增高，原因是私有桥接类无法被 WebView 正常反射调用；修正类可见性后，新增 DOM/原生高度共同断言，最终截图确认不再裁切。正文引号高亮、HEX 色块、颜色和字重继承也保持可用，字面代码区域不加装饰。

本机证据保存在忽略的 `docs/local/academic-prose-20261128/`，生产 HTML 与浏览器截图位于 `app/build/reports/academic-prose/`，最终高度修复后的真机截图位于 `app/build/reports/academic-prose-device-height-final/`。验证使用独立 Debug，未覆盖正式版或旧 QA。测试未覆盖所有 Android ROM、罕见古字字体及完整 TEI 排版。

```text
python scripts/build_qa.py :app:assembleDebug :app:assembleDebugAndroidTest --init-script scripts/academic-prose-qa.init.gradle --offline
adb -s SERIAL install -r -t app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
adb -s SERIAL install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s SERIAL shell am instrument -w -r -e class me.rerere.rikkahub.AcademicProseDeviceTest me.rerere.rikkahub.revised.citationqa.test/androidx.test.runner.AndroidJUnitRunner
```

## 2026-12-02：行内范围、即时显示与源码回退

修复三条互相叠加的路径：裸宏原先可把同一行后面的说明一起包成公式；含任一学术标记的段落整体进入浏览器，放大了局部排版的行高影响；普通注音段落还会触发六个内嵌浏览器的资源预算。另将 HTML/GFM 文档缓存从 24 条对齐到 AST 的 48 条，保留原有 1 MiB 字符预算，减少短消息回看时的重复准备。

现在完整宏只取自身参数，后文保留原生文字；IPA 自动识别排除普通中文、路径和 Markdown 混排，未闭合的行内公式不跨空行匹配。常规上方注音、音标和普通公式走原生文字，Ruby 按实际基字 / 注音测量；短 IPA 和两端斜杠作为整体换行。关闭开关或普通行内公式无法排版时，源码保持字面显示，显式标签、公式定界符及反斜杠不再被吞掉。复杂排版继续使用前述离线引擎和预算。

| 验证 | 本轮结果与范围 |
| --- | --- |
| 编译与 JVM | 最终独立 Debug 主包、androidTest 构建成功；9 类、68 项用例全部通过，失败 / 错误 / 跳过均为 0。测试源码摘要与工作目录逐项一致 |
| 离线浏览器 | 46 个浅深色、320/412 宽度场景通过，外部资源请求为 0；覆盖化学式、侧方注音、竖排、校勘、源码回退和整条消息预览。最后的 IPA 整体换行变更仅作用于原生路径，由后述真机用例验证 |
| USB 真机 | vivo V2301A / Android 16，独立 `me.rerere.rikkahub.revised.citationqa` 包，最终联合 5 项测试通过。使用 32 条合成消息，四组主题 / 消息角色组合，各组切换八个列表位置并执行上下滑动，共 32 次位置切换、64 次快速滑动 |
| 原生路径断言 | 测试位置不存在 WebView 或“加载图形”按钮；注音、IPA、分式与正文同时可见，IPA 短音标与两端斜杠在同一行；关闭渲染后仍可找到原始标签和公式；链接只在点击后跳转 |
| 兼容回归 | 竖排分栏、化学式、校勘气泡及点击外部关闭、未完成流式片段和浏览器链接手势仍通过。已目视检查最终浅深色原生截图，发现并修复初轮大字号 IPA 的孤立斜杠 |

独立包首次覆盖遇到新 Android 用户目录产生的 Debug 证书差异；核验手机原包的公开证书后，使用匹配的原 Debug 证书重签并覆盖成功，没有卸载或清除数据。正式版和旧 QA 没有被本轮测试替换。临时亮屏设置已恢复为原值：屏幕超时 600000 ms、充电保持亮屏 0；未创建 ADB 转发。

源码、JVM XML、浏览器和最终手机截图保存在忽略的 `build/inline-prose-20261202/` 与 `build/reports/inline-prose-device-20261202/`。本轮没有完整 Lint、正式版发布、所有机型验收或性能 / 内存压力测试；仪器测试结束后应用进程已退出，不将该时刻的空内存快照作为内存评估。

## 2026-12-02 后续：符号与所有正文容器的识别边界

将检查扩展到普通多语种文字、Unicode 花体、箭头、运算符、标点、强调、删除线、上下标、键帽、列表、引用、表格、行内源码，以及整条消息的离线预览。普通符号不自动启动数学排版；明确的 LaTeX 定界符和已支持的宏仍按各自片段渲染。

修复的具体路径：

- `价格 $5，方向 $\rightarrow$，预算 $10` 原先把第一个金额当作公式起点。现在识别金额、精确匹配单 / 双美元符号，拒绝空白边界和三美元符号，并保护被拒绝的定界符，避免后面的 GFM / markdown-it 再次把它解释成公式。行内公式和化学宏不能跨越段落或表格单元格；反斜杠按奇偶转义数判断。
- 裸 Unicode `→`、`⇒`、`⟶`、`≤` 等只做字形回退。核对实际随包字体 cmap 后，原生和网页均改为由收录这些字形的 Noto Sans Math 提供；Emoji 箭头与选择符继续遵循 Emoji 设置，字体版本没有改变。
- `mark`、`u` 等纯文字标签可与注音和公式嵌套；学术段落转换保留删除线语义。只接受有界、完整且不带属性的纯文字样式标签，未知 HTML、事件、外部资源仍沿用既有保护。
- 修复以 `mark`、`sup`、`sub`、`kbd`、`samp` 等标签开头的行被误判为独立 XML 源码块：XML 分类复用同一 HTML 标签名单。带 XML 声明的文档、未知 XML 根和真正的 SVG 仍保留整份源码；安全的文字标签块按正文处理。

本次最终验证：

| 检查 | 结果与边界 |
| --- | --- |
| 编译与 JVM | 独立 Debug 主包与测试包构建成功，14 类、105 项用例通过，失败 / 错误 / 跳过均为 0；源码摘要与实际验证快照一致 |
| 离线浏览器 | 50 个页面场景通过，外部请求和脚本错误均为 0；明确检查价格不进入公式、仅显式箭头公式排版、箭头字体选择及 mark / u 语义，另覆盖原有复杂排版 |
| USB 真机 | vivo V2301A / Android 16，独立 citationqa 包最终 6 项联合用例通过。新增符号场景在 32 条合成消息中按 4 组主题 / 角色组合跳转 24 次、快速上下滑动 48 次；既有注音场景另跳转 32 次、滑动 64 次，总计 56 次位置切换与 112 次快速滑动 |
| 目视与原生断言 | 已核对最终浅深色 / 大字号截图；价格、箭头、强调、删除线、上下标、键帽、Ruby、IPA、列表、引用与表格正常，公式占位不包含周围正文，未创建 WebView 或“加载图形”按钮；关闭渲染后公式原式可见 |

初轮联合测试中，符号场景因文字标签被误分到 XML 源码面板而触发测试宿主缺少导航器的异常，其余 5 项通过；修复分类后最终联合为 6/6，不以单项重跑替代联合结果。正式版和旧 QA 未被替换；未卸载或清除数据。亮屏设置最终恢复为 600000 ms / 充电保持亮屏 0。

原始证据继续保留在忽略的 `build/inline-prose-20261202/` 和 `build/reports/inline-prose-device-20261202/`，不使用用户真实聊天作为公开测试夹具。本轮为显示与交互回归，没有运行完整 Lint、发布正式版或进行性能 / 内存压力测试；也不将本机和单机结果推断为所有 ROM、字体或任意 TeX 宏均兼容。

## 参考规范

- [W3C CSS Ruby Level 1](https://www.w3.org/TR/css-ruby-1/)：Ruby 基字、注音配对及方向；该级别为工作草案，不据此声称完整兼容。
- [W3C CSS Writing Modes Level 3](https://www.w3.org/TR/css-writing-modes-3/)：竖排、文字方向与纵中横。
- [W3C 日文排版需求 JLREQ](https://www.w3.org/TR/jlreq/)：假名、标点、Ruby 与日文行排。
- [TEI P5 Critical Apparatus](https://www.tei-c.org/release/doc/tei-p5-doc/en/html/TC.html)：读法、见证本和校勘关联语义。
- [KaTeX 支持表](https://katex.org/docs/supported.html)：公式命令与 mhchem。实际能力以随包版本及回归样例为准。
