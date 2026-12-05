# 已测字体清单与选型结论

后续状态：四款已选 GB/TC/Klee/Hina Regular 已正式随包并收紧内容与语言范围，见[正式接入记录](bundled-local-fonts-20261205.md)。本文件的前置测字、PLANNED 或仅测试包描述保留其当时的验证范围。

2026-12-05。与[总览](font-audit-overview-20261205.md)、[接入计划](font-integration-roadmap-20261205.md)、[待办](font-audit-backlog-20261205.md)配套使用。

后续选择已确定：简体 **GB Regular 1.530**、繁体 **TC Regular 1.530**。P0 共享基础及两款的接入前处理见[实施记录](font-foundation-and-chinese-preparation-20261205.md)；Screen 保留为历史对照，不作为本次简体交付选择。

日语选择进一步固定为 **Klee One Regular 1.100 与 Hina Mincho Regular 1.100**，均为 PLANNED。新一轮复核、原生与浏览器证据见[日语 P1](font-japanese-p1-20261205.md)；下表仍保留最初所测文件数量，不将 Klee SemiBold 计为已启用字重。

表内 27 家族均为**仅本机测过，尚未接入**；版本来自实际 name 表，完整版本原串、原文件、SHA-256、字重和来源见[JSON 清单](font-audit-inventory-20261205.json)。大小为已测原文件合计，不是建议打包量。覆盖数字只针对原报告明示的参考集合。

## 中文与现代日文：9 家族、14 文件

| 家族 / 建议未来 ID | 版本；已测文件 | 原文件合计 | 适合方向 | 主要限制和处理 |
| --- | --- | --- | --- | --- |
| LXGW WenKai GB / `lxgw-wenkai-gb` | 1.530；Regular 400 × 1 | 24.96 MiB | 简体局部文楷、较长阅读片段 | GB2312 7,445/7,445；仍缺部分增补汉字，完整文件较大；不保证任意 IVS |
| LXGW WenKai Screen / `lxgw-wenkai-screen` | 1.530；400 × 1 | 24.89 MiB | 小字号、深色背景阅读对照 | 同样覆盖本轮 GB/JIS 集合；笔画与度量不同于 GB，应择一试点，避免重复打包 |
| LXGW WenKai TC / `lxgw-wenkai-tc` | 1.530；300/400/500 × 3 | 44.00 MiB | 繁体局部文楷，优先 Regular | Regular/Light 为 Big5 13,706/13,706、HKSCS 16,018/18,388；Medium 缺 `ｌ`；部分字对共形，不适合作为忠实校勘字形基准 |
| Zhi Mang Xing / `zhi-mang-xing` | 2.001；400 × 1 | 3.88 MiB | 简体行草短句、标题 | GB2312 6,892/7,445；多语、繁体、生僻姓名与符号需回退，不适合整段正文 |
| Klee One / `klee-one` | 1.100；400/600 × 2 | 16.81 MiB | 日文手写、Ruby 与竖排试点 | JIS X 0208 6,879/6,879；缺历史假名、部分重复号及 UVS，不能据 JIS 集合推及全部日文 |
| Hina Mincho / `hina-mincho` | 1.100；400 × 1 | 6.15 MiB | 柔和文学正文、历史假名混排对照 | JIS 缺 `‖`、全角空格和 `ヾ` 直接映射；另缺重复号及 `𠮷`，无 UVS |
| Shippori Antique / `shippori-antique` | 2.001；400 × 1 | 7.06 MiB | 复古日文标题/短段落 | JIS 6,673/6,879，部分希腊/西里尔和重复号需回退；与 Hentaigana 400 的笔画反差明显 |
| Kaisei Opti / `kaisei-opti` | 5.003；400/500/700 × 3 | 12.48 MiB | 明朝风格文学段落、古日文混排 | JIS 6,846/6,879；`′/″/⇒` 等、重复号、`𠮷` 和 IVS 有边界；不是通用手写字体 |
| Zen Kurenaido / `zen-kurenaido` | 1.001；400 × 1 | 4.10 MiB | 轻松日文短句、手写注释 | JIS 6,878/6,879，缺 `―`；古假名、重复号、罕见字和 UVS 需补；小字号笔画偏细 |

中文、日文两批原字库共 **151,339,994 B，约 144.33 MiB**，占全部候选体积约 94%。选 Regular 和按需启用比一次打包全家族更值得优先评估。LXGW 的 GB/Screen/TC 地区用途应分别选择，不能仅凭 Unicode 汉字范围自动替用户决定地区字形。

原报告：[中日初测](font-candidate-testing-20261204.md)、[繁中与日文追加](font-tc-japanese-testing-20261204.md)。日文与 Hentaigana 的复合测试另见第六轮。

## 拉丁及扩展文字的艺术字体：13 家族、15 文件

| 家族 / 建议未来 ID | 版本；已测文件/轴 | 原文件合计 | 适合方向 | 主要限制和处理 |
| --- | --- | --- | --- | --- |
| Patrick Hand / `patrick-hand` | 1.003；400 × 1 | 209.74 KiB | 日常拉丁手写的优先试点 | 越南语声调 90/90；缺 `µ`、古典样本 `ȳ`，非完整 IPA；无原生 Bold/Italic |
| Kalam / `kalam` | 2.001；300/400/700 × 3 | 1.26 MiB | 现代天城文与拉丁混排 | 本轮现代 Hindi/Marathi/Nepali、joiner 和必要整形通过；越南语 0/90、吠陀及扩展天城文有缺口；需足够行高 |
| Neucha / `neucha` | 001.001；400 × 1 | 138.12 KiB | 紧凑手写、英文/西里尔短句 | CP1251 221/221；扩展拉丁有限、越南语 0/90，不能作为全面拉丁回退 |
| Dancing Script / `dancing-script` | 2.001；`wght` 400–700，测四字重 | 130.50 KiB | 连笔短句的优先试点 | 越南语/本轮古典拉丁完整；非完整西里尔/希腊/IPA；按词组切换，保持自然字距 |
| Great Vibes / `great-vibes` | 1.103；400 × 1 | 446.86 KiB | 华丽签名、有西里尔需求的名字 | CP1251 221/221，越南语 90/90；仍缺部分 IPA；细笔画与侧向花饰不宜 16px 长正文 |
| Alex Brush / `alex-brush` | 1.111；400 × 1 | 113.52 KiB | 紧凑刷笔签名 | 越南语与古典样本完整；侧向花饰可超 advance 约 0.65em，需留白；不提供伪造 Bold |
| Sriracha / `sriracha` | 1.002g；400 × 1 | 312.40 KiB | 刷笔类优先试点，拉丁/越南语/泰文互补 | 越南语 90/90、Thai 参考 87/87；`ำ` 按泰文整形处理，不能强套拉丁分解等价；非完整古典拉丁/IPA |
| Caveat Brush / `caveat-brush` | 1.096；400 × 1 | 288.64 KiB | 记号笔批注，与现有 Caveat 风格互补 | 越南语仅 14/90；不是 Caveat 的字重或版本升级，不能复用 `caveat` ID |
| Courgette / `courgette` | 1.002；400 × 1 | 119.21 KiB | 较紧凑、轻量的优雅刷笔短句 | 越南语 2/90，缺罗马尼亚 `Ț/ț`；无 GSUB/GPOS 和旧式 kern 表，不提供虚构特性开关 |
| Beau Rivage / `beau-rivage` | 1.010；400 × 1，另测 `ss01/salt` | 233.23 KiB | 简洁/装饰可比较的题词 | 默认和装饰态空间需求不同；约 28–40px 更适合比较，非整段小字号正文 |
| Mea Culpa / `mea-culpa` | 1.010；400 × 1 | 158.43 KiB | 默认即繁复的正式题词/邀请卡 | 无 `ss01/salt`；侧向花饰探针约 0.637em、垂直约 1.577em，需留白；非完整 IPA |
| Pirata One / `pirata-one` | 1.001；400 × 1 | 55.00 KiB | 轻量哥特标题 | 原请求 `Priata One` 按上游名称更正为 Pirata One；无长 s，历史探针有限，不是哥特语字母字体 |
| UnifrakturMaguntia / `unifraktur-maguntia` | 2010-11-24；Book/400 × 1 | 86.43 KiB | Fraktur 氛围、已知长 s/历史合字 | `rlig/liga/hlig` 已测；扩展拉丁与历史字符不全；增加字距会拆部分普通合字，不能冒充完整古文献字库 |

第二至第四轮中，Great Vibes、Alex Brush、Beau Rivage、Mea Culpa 适合较大字号题词。具体字号是本机视觉建议，不宜设置为强制正文规则；边界极值只来自该轮语料，不是可直接复制为全局 padding 的常数。

原报告：[第一轮](font-latin-handwriting-round1-20261204.md)、[第二轮](font-latin-signatures-round2-20261205.md)、[第三轮](font-latin-brush-round3-20261205.md)、[第四轮](font-latin-calligraphy-round4-20261205.md)、[第五轮](font-latin-gothic-reference-round5-20261205.md)。

## 普通阅读参考：2 家族、16 文件

| 家族 / 保留的资源标识 | 版本；本轮范围 | 原文件合计 | 接入方向 | 主要限制 |
| --- | --- | --- | --- | --- |
| Literata / `literata` | 3.103；正/斜体两个可变文件；`wght` 200–900、`opsz` 7–72；各测 6 实例 | 1.77 MiB | 用户侧文学阅读参考；不加入模型的艺术字体清单 | 本轮扩展拉丁、西里尔、现代/多调希腊样本表现良好；不是完整 IPA/中世纪文献字库；轴空间未穷尽 |
| Alegreya Sans / `alegreya-sans` | 2.004；7 字重 × 正/斜体，14 文件 | 3.58 MiB | 用户侧多语无衬线阅读参考；按需选文件 | Thin 元数据 100、OS/2 实际 250，需显式映射；薄字重不宜默认深色小字号；历史字符有限 |

这里的具体资源名不授权模型修改全局阅读字体，也不恢复已移除的 `body/sans/serif/mono` 通用局部映射。原报告：[第五轮](font-latin-gothic-reference-round5-20261205.md)。

## 历史文字补充：3 家族、3 文件

| 家族 / 建议未来 ID | 版本；已测范围 | 原文件大小 | 接入方向 | 主要限制 |
| --- | --- | --- | --- | --- |
| Noto Serif Hentaigana / `noto-serif-hentaigana` | 1.000；`wght` 200–900，默认 200，测 200/400/900 | 443.97 KiB | 日文正文的专用历史假名补充 | 286/286 变体假名；Kana Extended-A 34/41，Small Kana 0/10，Extended-B 0/13；不能替代普通日文或 IVS 字库 |
| Noto Sans Runic / `noto-sans-runic` | 2.002；400 × 1 | 54.49 KiB | 标准卢恩文字显示基准 | Unicode 18 已分配 89/89；无已测 ZWJ 合字和 rtlm 替换；转写仍需普通字体 |
| BabelStone Runic / `babelstone-runic` | 7.004，2023-11-09；400 × 1 | 56.10 KiB | 需要 26 组组合卢恩和显式 RTL 镜像时优先 | 同样 89/89；仅已声明组合合字，不支持任意拼合；不是 Elder Futhark/Ruled 另款字体，无本轮 UVS 映射 |

第六轮为 32 个配置，既有八份日文字库复用而不增加文件统计。第七轮中，`dir=rtl` 不会自动倒序强 LTR 卢恩；视觉方向和镜像需受控配置，原文保持逻辑顺序。原报告：[第六轮](font-hentaigana-mixing-round6-20261205.md)、[第七轮](font-runic-round7-20261205.md)。

## 已有应用基线：与候选分开

| 资源 | 版本 | 当前作用 | 与新增接入的关系 |
| --- | --- | --- | --- |
| Caveat | 2.000；400–700 | 设置中的手写字体，以及局部 ID `caveat` | 保持现有版本、入口和回退；其他候选不复用其 ID |
| Noto Emoji 2D | 2.057；Emoji 18.0 数据，Emoji2 1.7.0 | 离线 Emoji 及缺失序列回退 | 是字形/序列服务，不作为模型艺术字体选项 |
| Noto Sans Math | 3.000 | Unicode 数学花体、常用箭头及运算符字形 | 字体回退不触发公式识别，不改变字符语义 |
| Noto Sans Symbols 2 | 2.008 | 装饰符号、盲文等已有范围 | 不视为 Hentaigana/Runic 已覆盖，不取代专用历史字体 |

四份已有字体合计 **13,576,412 B**，来源及许可见[符号基线](symbol-typography.md)和[随包 manifest](../app/src/main/assets/html/renderers/fonts/symbol-fonts-manifest.json)。本次仅重新校验实际文件哈希，不重新宣称一轮设备测试。

## 按需求快速选择

| 需求 | 建议先比较 | 必须保留的边界 |
| --- | --- | --- |
| 日常拉丁手写 | 现有 Caveat、Patrick Hand | Patrick 缺 `µ/ȳ`；不代替 IPA |
| 自然连笔 | Dancing Script | 连笔不逐字符拆分，不拉大字距 |
| 华丽签名 | Great Vibes；再比较 Beau Rivage | 大字号、花饰留白；16px 长正文回退 |
| 泰文或越南语刷笔 | Sriracha | 泰文堆叠、换行、实际行框另测 |
| 现代天城文 | Kalam Regular | 不宣称完整吠陀梵文；必要整形不可误关 |
| 西里尔手写/签名 | Neucha / Great Vibes | 风格与扩展拉丁覆盖不同，不自动互代 |
| 简体/繁体中文文楷 | GB 或 Screen / TC Regular | 按地区与空间选择，不默认三类全打包 |
| 日文手写 / 文学 | 已选 Klee One / Hina Mincho Regular；Kaisei 留作历史对照 | 重复号、符号、生僻字及 IVS 缺口 |
| 历史假名 | Hentaigana 400 + 既有日文正文 | 单独补历史 WU、小假名等，不自动“古风化”现代拼写 |
| 卢恩 | 普通显示 Noto；合字/镜像 BabelStone | 选择一款作为初期基准；字符显示不等于翻译 |
| 完整 IPA、MUFI、旧汉字/IVS | 本轮没有合格的完整方案 | 继续测 Charis/Gentium/Junicode/IPAmj 等，不能强选艺术字体填空 |

以上为接入方向，均需通过[阶段验收](font-integration-roadmap-20261205.md)后才能改变应用可用状态。
