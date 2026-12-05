# 字体测字总览与文档入口

后续状态：四款已选 GB/TC/Klee/Hina Regular 已正式随包并收紧内容与语言范围，见[正式接入记录](bundled-local-fonts-20261205.md)。本文件的前置测字、PLANNED 或仅测试包描述保留其当时的验证范围。

后续实施：[P0 基础与简繁中文 P1 准备](font-foundation-and-chinese-preparation-20261205.md)。简体已确定 GB、繁体已确定 TC；此处仍保留各轮测字的原始统计口径。

日语选择与后续复核：[Klee One / Hina Mincho P1](font-japanese-p1-20261205.md)。两款均选 Regular 400 / 1.100，继续保留 PLANNED 状态。

整理日期：2026-12-05。汇总此前中文、日文两批测字及第一至第七轮测试；保留每轮原报告作为证据。本轮只整理文档、复核清单和本地字库哈希，没有新增字体接入、运行新一轮渲染测试、构建 APK 或执行真机验证。

## 从哪里开始

| 想了解的内容 | 文档 |
| --- | --- |
| 哪些字体测过、版本、用途和缺口 | [已测字体清单](font-audit-inventory-20261205.md) |
| 下一步先接什么、怎样接、模型与用户如何使用 | [接入方向与阶段计划](font-integration-roadmap-20261205.md) |
| 已知问题、接入前条件、测试和后续测字 | [待处理事项](font-audit-backlog-20261205.md) |
| 48 份原文件、版本原串、哈希、体积和来源 | [机器可读清单](font-audit-inventory-20261205.json) |
| 当前已经能使用的局部字体语法 | [局部字体说明](local-font-styles.md) |
| 当前已随包的 Emoji、数学花体和符号字体 | [符号排版基线](symbol-typography.md) |

## 总体结论

已有 **27 个候选家族、48 份不同原字库文件**完成本机测试。按 SHA-256 去重，原文件共 **161,187,830 B，约 153.72 MiB**；第六轮重复使用的八份日文字库不再次计入。该体积不是 APK 增量、压缩后大小或运行时内存。

九批报告合计记录 **520 个离线浏览器页面场景**，报告均记录外部请求和 JavaScript 错误为 0。第一至第七轮合计保存 **6,381 组整形记录**，包括刻意暴露缺口的负向语料和特性开关，不能称为 6,381 组全部文字均支持。

当前代码的局部字体注册只有 **`caveat` / Caveat 2.000**。上述 27 个候选家族都没有加入应用或模型可用清单。现有 Emoji/Math/Symbols 字体继续承担原有显示作用，不计入这 27 个候选家族。

选型建议为：**先完善 Unicode、回退、行距与资源装载，再按用途接入少量互补候选**。普通阅读字体、局部艺术字体、历史文字回退应有各自入口；不通过“通用手写/衬线/等宽”别名混用，也不把所有测过的文件全部打包。

## 测试批次索引

“新增文件”只统计该批主要测试对象；正文中的“实例”可以是同一可变字体的不同轴值，并非多个文件。

| 批次 | 主要对象 | 新增家族 / 文件 | 浏览器场景 | 整形记录 | 原报告 |
| --- | --- | --- | --- | --- | --- |
| 中文、日文初测 | LXGW GB/Screen、Zhi Mang Xing、Klee One、Hina Mincho、Shippori Antique | 6 / 7 | 14 | 未单独给出 HarfBuzz 总数 | [初测](font-candidate-testing-20261204.md) |
| 繁中、日文追加 | LXGW WenKai TC、Kaisei Opti、Zen Kurenaido | 3 / 7 | 14 | 未单独给出 HarfBuzz 总数 | [追加](font-tc-japanese-testing-20261204.md) |
| 第一轮 | Patrick Hand、Kalam、Neucha | 3 / 5 | 20 | 176 | [日常手写](font-latin-handwriting-round1-20261204.md) |
| 第二轮 | Dancing Script、Great Vibes、Alex Brush | 3 / 3 | 24 | 732 | [连笔与签名](font-latin-signatures-round2-20261205.md) |
| 第三轮 | Sriracha、Caveat Brush、Courgette | 3 / 3 | 24 | 301 | [刷笔与记号笔](font-latin-brush-round3-20261205.md) |
| 第四轮 | Beau Rivage、Mea Culpa | 2 / 2 | 16 | 300 | [华丽书法](font-latin-calligraphy-round4-20261205.md) |
| 第五轮 | Pirata One、UnifrakturMaguntia、Literata、Alegreya Sans | 4 / 18 | 136 | 3,949 | [哥特与阅读参考](font-latin-gothic-reference-round5-20261205.md) |
| 第六轮 | Noto Serif Hentaigana + 已测八份日文字库 | 1 / 1，复用 8 份 | 256 | 149 | [变体假名混排](font-hentaigana-mixing-round6-20261205.md) |
| 第七轮 | Noto Sans Runic、BabelStone Runic | 2 / 2 | 16 | 774 | [Runic 比较](font-runic-round7-20261205.md) |
| 合计 | 去重后 27 家族 | **27 / 48** | **520** | **6,381** | 原始结果分批保留 |

第一、二批主要验证 cmap、字库加载、内容和字体身份，不具备后续各轮所有墨迹断言。第二轮没有补测 320px；第五轮只有部分默认实例补测 320px。不能把 520 页描述为全部字体均完成相同的窄屏、缩放和轴组合矩阵。

另有局部字体实现的 **116 项 JVM、24 组局部字体浏览器、16 组符号浏览器回归**，来自此前[局部字体记录](local-font-styles.md)。这些不重复计入候选的 520 页，也不证明新候选已经通过 Android 验证。

## 状态与证据规则

| 状态 | 当前对象 | 可以据此说明什么 |
| --- | --- | --- |
| 已有应用资源/代码 | Caveat、Noto Emoji、Noto Sans Math、Noto Sans Symbols 2 | 当前随包基线；具体入口和限制见现行文档 |
| 仅本机测字 | 本清单中的 27 个候选家族 | 固定原文件的覆盖、整形和本机页面证据；不是已接入 |
| 资料候选/讨论 | 原资源目录中的其余字体、IPAmj、Junicode、Charis 等 | 有来源或方向；不能借用本轮字体的测试结论 |
| 未来接入方案 | 后文阶段、建议 ID、可选功能 | 待实现和验收的提案，不自动成为发布内容 |

字形覆盖、整形、浏览器实际字体与人工观察分别记账。`cmap` 没有组合符，不必然导致 NFD 显示失败；页面可见也不代表由目标字库绘制；CDP 报告字体身份可能仍统计缺字字形，必须与原字库检查结合。测试集合不是整门语言、GB/JIS 合规或历史真实性认证。

第一至第五轮和两批中日测试以 Python Unicode **16.0.0**、指定 codec 参考集合及语料为口径；第六、七轮使用固定官方 Unicode **18.0.0 UCD**，同时记录 Python 数据库版本。不要把不同版本的“已分配字符”集合不加区别地比较，也不将本机 HarfBuzz 15.0.0 等同于 Android 整形器。

## 资源和授权

本轮 48 份候选原文件均沿用各自报告核验的 **SIL OFL 1.1**。大范围拉丁资料候选另含 Apache 2.0 字体；IPAmj 使用 IPA Font License，不能由候选子集的授权推及全部资源。

Google Fonts 候选固定修订为 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`；已有符号基线固定修订为 `5026800714d07231937d92eb4cceabf06e05d74e`；LXGW 三类采用报告中的 v1.530 原文件；BabelStone 为官网取得的 7.004。版本均为已测快照，不是“上游最新”声明。

本次重新核验 **48 份候选及 4 份现有随包字体**的文件大小和 SHA-256，汇总 JSON 保存逐文件结果和报告来源。没有重新联网检查版本；本任务整理既有证据，不需要把原检索再跑一遍。BabelStone 的本地哈希用于冻结下载字节，官网没有独立公开摘要，二者不能混称。

原字体、截图、浏览器依赖与完整字形日志继续保存在忽略的 `build/`。文档 JSON 是摘要，不复制字库或大体积截图；仍需从原报告中的带版本来源重新准备资源，不能让干净克隆依赖本机绝对路径。

## 尚未测字的资源入口

[中日资源目录](font-candidates-cn-ja-20261204.md)最初收录 41 个 Google Fonts 候选及 6 个独立上游入口；[拉丁资源目录](font-candidates-latin-20261204.md)最初收录 62 个 Google Fonts 候选及 6 个专家家族。目录存在同家族、不同来源和与已测项重叠的情况，不把数量相加当作独立已测家族总数。

古日语、其他历史文字及编码设计见[扩展讨论](font-historic-japanese-symbols-discussion-20261205.md)。只有测过的项目才能升级为本机验证状态，具体后续次序见[待处理事项](font-audit-backlog-20261205.md)。
