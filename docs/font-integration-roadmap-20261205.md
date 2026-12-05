# 字体接入方向与阶段计划

后续状态：四款已选 GB/TC/Klee/Hina Regular 已正式随包并收紧内容与语言范围，见[正式接入记录](bundled-local-fonts-20261205.md)。本文件的前置测字、PLANNED 或仅测试包描述保留其当时的验证范围。

实施进度：用户已确定简体采用 **LXGW WenKai GB**、繁体采用 **LXGW WenKai TC**；本轮 Regular 1.530 的选择和 P0 共享基础见[实施记录](font-foundation-and-chinese-preparation-20261205.md)。下文保留阶段规划和实施前接点，当前可用状态以该记录及[局部字体说明](local-font-styles.md)为准。

日语后续选择已固定为 **Klee One 与 Hina Mincho**，本轮均采用 Regular 400 / 1.100；接入前复核和独立测试见[日语 P1](font-japanese-p1-20261205.md)。这两款仍未进入生产可用名单，Hentaigana 与完整 IVS 继续单独跟踪。

2026-12-05。依据[已测清单](font-audit-inventory-20261205.md)制定后续方案。本文件记录阶段进度与接入提案，不表示候选已加入软件；当前仍只有 `caveat` 是可用的具体局部字体 ID。P0 共享基础及简繁中文前置复核已实施，其余阶段仍待落实。

## 三种用途分别设计

| 方向 | 用户怎么使用 | 模型怎么使用 | 初期候选 |
| --- | --- | --- | --- |
| 局部艺术字体 | 预览、启用已安装的具体字体，保留正文 | 用已公布的具体英文 ID 包裹词组/短句；不写设置 | Patrick Hand、Dancing Script、Sriracha；后续按需求加入其他候选 |
| 用户侧阅读字体 | 自行选择聊天阅读外观；后续可评估受控字体包 | 不修改用户全局设置，不提供通用 `serif/sans/mono` 映射 | 中文已选 GB/TC Regular；Literata、Alegreya Sans 等另行评估 |
| 专用文字补充 | 普通正文自然出现相关 Unicode 时正确显示；需要时可查看字库来源 | 使用原字符与明确语义；只有已安装时才告知能力 | Hentaigana、选定一款 Runic；IPA/IVS 待独立测字 |

具体字体可同时具有艺术性和阅读用途，但两类入口的权限不能混合。文学明朝风格不统称为“手写”，历史文字字体也不等于把普通拉丁字母变成装饰字的滤镜。

## 保持的既有约定

- 原有外语艺术字体、Caveat 2.000、Unicode 数学花体、Emoji 及其回退策略保持原有行为；新增以独立 ID 和受控资源扩展，不偷换旧 ID 所指文件。
- 延续 `<span data-font="具体英文id">文字</span>`，不要求代码围栏。模型只选择已公布字体和局部范围；不得设置全局字体、任意 CSS、路径或网络字体 URL。
- 普通 `body/sans/serif/mono` 和旧 `handwriting` 泛称不恢复到模型局部映射。未知、禁用、卸载和旧 ID 按当前规则继承周围字体，正文不丢失、不发起请求。
- 保留源消息、大小写、NFC/NFD、IVS、ZWJ/ZWNJ 和 Emoji 选择符；显示替代不修改原文。字体样式不负责翻译、音值转换或历史拼写生成。
- 代码、公式、IPA 对象、Ruby 注音和 SVG 内部文本等继续保留其既有专用字体边界。若要为某类对象新增专用字体，单独设计和测试，不通过艺术字体 Span 强制覆盖。

## 现有代码接点

| 接点 | 当前实现 | 后续扩展目标 |
| --- | --- | --- |
| [LocalFontStyles.kt](../app/src/main/java/me/rerere/rikkahub/data/render/LocalFontStyles.kt) | 同源元数据、资源状态、具体 ID、JSON 说明；当前仅公布 Caveat | 按实际安装资源扩展；继续过滤不可用项 |
| [LocalFontText.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/LocalFontText.kt) | 有界标记解析、字体映射、完整簇与对象隔离；字体族由有界缓存提供 | 新候选逐项验收实际整形及混排边界 |
| [SymbolFonts.kt](../app/src/main/java/me/rerere/rikkahub/ui/theme/SymbolFonts.kt) | 缓存随包字体，后台加载 Emoji | 保持已有缓存与回退；新增字体不在启动时全量解码 |
| [ChatFont.kt](../app/src/main/java/me/rerere/rikkahub/ui/theme/ChatFont.kt) | 全局阅读选项、私有目录的自定义字体 | 与模型局部选择分离；扩展用户字体包时保持路径边界 |
| [AcademicProse.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/AcademicProse.kt)、[MarkdownNew.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/MarkdownNew.kt) | 净化/解析具体字体标记，保留正文结构 | 同一注册表解析身份，不扩大 HTML 允许列表 |
| [MarkdownWeb.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/MarkdownWeb.kt)、[局部字体 CSS](../app/src/main/assets/html/renderers/local-fonts-v1.css) | 共用字体清单生成/验证身份及 CSS；局部字体边界和实际墨迹测量 | 已安装字体包的服务与完整预览、导出验收 |
| [UnicodeSymbolText.kt](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/UnicodeSymbolText.kt) | 数学/符号按完整簇分配，组合选择符与 joiner 序列保持完整回退 | 历史文字字库、具体合字与 IVS 仍需独立设计 |
| [CategorizedCapabilitiesTools.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/tools/CategorizedCapabilitiesTools.kt)、[RenderingTools.kt](../app/src/main/java/me/rerere/rikkahub/data/ai/tools/RenderingTools.kt) | 文字能力查询和 renderer 查询复用局部字体 JSON | 可用性变化后查询一致，不把候选表作为工具能力 |

简单局部字体继续走原生文字路径，复杂 Ruby、竖排和校勘复用已有离线 WebView。不要因为字体变多就把所有普通段落转换为 WebView。

## 阶段 0：先补共享基础

优先级与验收条目对应[待办 P0](font-audit-backlog-20261205.md)。共享基础已完成本轮验收；以下保留其约束，新候选仍需按相同标准验证。

1. **统一原文边界。** 为标题、注号、见证本及缺文说明提供安全截断，覆盖代理对、组合符、IVS 和 ZWJ；保留 Compose 注解使用的 UTF-16 索引。码点遍历解决半个代理对，但不能替代字素/整形簇边界。
2. **统一资源注册与可用状态。** 区分已安装、禁用、损坏和候选；未通过文件完整性检查的资源不出现在模型可用列表。原生、WebView、预览共用同一版本和 ID。
3. **补行框与边界方案。** 装饰花体、天城文/泰文叠加、Ruby 和公式按真实字体与对象度量预留空间，不能仅按 advance 裁切或给全部消息统一增加固定行距。
4. **保留组合整形。** 完整词组切换连笔字体；Hentaigana + 组合浊点、Runic + ZWJ、天城文音节应作为组合处理。不能逐字符拆 Span 后期望所有合字仍成立。
5. **确定资源预算。** 评估最终 APK、首用时间、页面帧数据及内存；候选原文件 153.72 MiB 不是可接受包体预算的自动结论。先记录基线，再定数值目标。

完成后应仍能通过现有 Caveat、Emoji、符号、链接与源码隔离回归。对既有策略的修改仅在有明确失败证据时另立修复项。

## 阶段 1：少量互补字体试点

这是建议次序，尚未决定随包名单。每批只选实际需要的文件，允许分批停止或撤回。

| 小批次 | 建议对象 | 为什么先试 | 接入前条件 |
| --- | --- | --- | --- |
| 1A 轻量拉丁 | Patrick Hand、Dancing Script | 日常手写与连笔差异明确，两个原文件共 348,408 B | 单一字重回退、真实可变轴、连笔边界与深色小字号测试 |
| 1B 多文字刷笔 | Sriracha；有现代天城文需求再加 Kalam Regular | 越南语/泰文、天城文与已有 Caveat 互补 | 声调堆叠、必要整形、换行和行高；不承诺吠陀支持 |
| 1C 中文/日文 | 简体 GB Regular、繁体 TC Regular；日语 Klee One Regular、Hina Mincho Regular | 提供明确的简中/繁中/日文局部外观 | 按各自记录复核；正式启用仍需资源交付及跨链路验收 |
| 1D 高装饰 | Great Vibes 或 Beau Rivage；其他作为替代比较 | 风格明显，能够在签名、名字和题词中发挥作用 | 花饰留白、小字号限制、表格/气泡边缘和导出不裁切 |

该顺序不意味着以后只能选这些字库。Caveat Brush、Neucha、Alex Brush、Courgette、Mea Culpa、Zhi Mang Xing、Shippori Antique、Kaisei Opti、Zen Kurenaido 等保留为具体用途的候选，避免同一批引入大量接近风格而没有额外覆盖收益的文件。

## 阶段 2：历史文字与阅读选项

**Hentaigana**：先以 400 + 日文正文 400 比较，字库使用范围不能抢占普通汉字或假名。原文件默认 200 必须显式处理；补测 500/600/700 与相应正文权重的协调。对 U+1B11F、U+1B123–U+1B128、小假名和 IVS 单独处理缺口，不自动替换成现代读音。

**Runic**：先选一个基准。标准学术显示可用 Noto；需要已声明合字和镜像时优先 BabelStone。按实际 glyph/序列能力声明 26 组组合，不开放任意造字。LTR、显式 RTL、镜像应分开；方向通过受控段落属性表达，不在普通消息中散布隐藏双向控制符。原文复制仍为逻辑顺序。

**阅读字体**：Literata、Alegreya Sans 单独评估用户阅读入口。Literata 明确 `opsz` 与字号联动策略；Alegreya Thin 的元数据和实际权重需映射。不会因为测试了阅读字体就恢复模型的普通类别映射或允许模型修改全局设置。

**IPA、旧汉字/IVS、文献字符**：暂时没有通过本轮测试的完整替代方案。下一轮测字另看 Charis/Gentium/Junicode/IPAmj 等；字体能显示某个形近符号不等于语义、标准异体或音值已经正确。

## 资源交付建议

先复用已审阅的本地资产路径和权限；提供以下方案对比后再落地，不由模型临时下载：

| 方案 | 优点 | 代价/前提 |
| --- | --- | --- |
| 少量随包字体 | 离线稳定、最容易保持三条显示链一致 | 需按文件精简，中文/日文大字库会显著增加包体 |
| 用户明确安装的本地字体包 | 不必将所有候选随包，首次安装后离线使用 | 需要哈希/许可/版本、私有目录、启用/卸载、损坏回退和跨端资产服务 |
| 保留现有自定义导入 | 用户已有入口，按需使用 | 当前主要是原生聊天，不宣称 WebView/预览天然一致；不能扩大任意文件访问来补齐 |

初期优先保持原字体文件，暂不为减小体积直接按 Unicode 区间裁字。若以后做子集，必须保留 GSUB/GPOS 闭包、组合符和完整必要序列，重新核对许可及保留名称，并将裁剪结果视为新的受测资产。安装文件大小、APK 压缩大小和实际 PSS 分别测量。

字体对象按需加载、缓存有界，注册表与能力列表轻量常驻；避免每条消息重新解析字体、重复复制多份 TTF、滚动时重载字库或在首屏同时实例化全部家族。流式输出中未闭合标记维持可读回退，不等待整条回答才显示正文。

## 用户与模型的使用契约

用户侧建议提供实际字库预览、语言/用途、版本、体积、启用状态、缺字策略及恢复默认；设置自身字体与聊天内容字体分离，保持界面可读。模型仅获得当前实际可用的名单，不获得文件路径或安装能力。

JSON 建议在现有结构上增量补充，并继续由同一注册表输出。以下是**未来字段草案**，没有代表新 API 已实现：

```json
{
  "syntax": "<span data-font=\"FONT_ID\">local Markdown text</span>",
  "scope": "local_prose_only",
  "changes_global_settings": false,
  "unknown_font": "inherit_surrounding_font",
  "external_fonts": false,
  "fonts": [
    {
      "id": "caveat",
      "name": "Caveat",
      "version": "2.000",
      "description": "Informal pen handwriting for short Latin and Cyrillic passages.",
      "availability": "installed",
      "weights": { "min": 400, "max": 700 },
      "limitations": ["Not a Chinese or Japanese handwriting font"]
    }
  ]
}
```

只有 `id/name/version/description` 等既有字段按当前实现生效，`availability/weights/limitations` 为拟新增结构。字体名和描述明确“推荐用途/所测范围”，不能把子集标签转换为“完整支持所有语言”。初期沿用普通 Markdown 粗体等，另行确定无原生粗体时的回退；不允许模型任意设置轴值或强开所有 OpenType 特性。

## 每批的验收关口

1. 核验原文件、版本、许可、哈希、轴和完整组合语料；保持已知缺字，不通过删字让测试通过。
2. JVM 验证有界标记、未知 ID、嵌套、源码隔离、模型 JSON、UTF-16 注解和字素安全截断。
3. 使用生产 HTML/Compose 夹具，验证普通正文、用户消息、模型回复、列表、表格、引用、链接、Ruby/公式混排、完整消息预览与图片/PDF 导出各自实际支持的路径。
4. 真机先用独立 Debug 包和合成上下文，覆盖深浅色、背景取色、100%/130%/大字号、快速滑动、键盘、长段落、冷启动和首用。记录帧数据、加载时间、内存及设备/系统/WebView 版本。
5. 核验离线无请求；卸载/损坏/禁用回退不丢正文；资源就绪不重复跳布局或重置滚动位置；现有字体及无新字体场景无回归。
6. 通过后更新可用名单、第三方归属、文档和发布说明；正式包体、签名与覆盖更新验证按原发布流程处理。

文档整理、候选字库测字通过、生产链路接入通过和正式发布是不同状态。具体失败项和退出条件由[待办清单](font-audit-backlog-20261205.md)跟踪。
