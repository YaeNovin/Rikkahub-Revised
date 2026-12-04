# 聊天中的趣味文字与候选选择

2026-12-03。Android 聊天使用原生 Compose Markdown/GFM 显示折叠候选，不为文字候选创建 WebView。生成与显示分离：离线工具先产生固定结果，作为 Tool 消息保存并进入模型上下文；重绘、滚动和主题切换不会再次生成。

## 专用折叠语法

```markdown
<details data-rikka-candidates="1" data-purpose="小镇名称">
<summary>名字候选</summary>

- [青岚](#rk-candidate) — **青色山岚**
- [星禾](#rk-candidate) — 与田野有关

| 词汇 | 用途 |
| --- | --- |
| 青岚 | 地名 |

</details>
```

只识别完整的专用容器。属性为 `data-rikka-candidates="1"` 与 `data-purpose`；`summary` 是纯文字标题。正文支持现有列表、GFM 表格、强调、删除线、任务列表，以及现有公式和 Ruby 等正文渲染。普通 `<details>`、其他链接、代码围栏、行内代码、未闭合容器不变成发送操作，不放宽原有任意 HTML 预览策略。不支持嵌套折叠容器。

选择链接写作 `[候选文字](#rk-candidate)`，仅在容器内激活，最多 32 个。标签为单行纯文字，最长 120 个 UTF-16 单元；用途最长 80，标题最长 120。说明放在链接旁，避免将一整段说明作为选中值。

点击完成的助手消息中的候选，发送：`已选择「青岚」作为小镇名称。`。使用现有持久化发送流程；输入框草稿和附件保留，不混入这次发送。生成、生图、编辑、加载或未选择模型时不接受新候选，连续点击有 800ms 防重复窗口。用户消息、翻译、非聊天预览没有发送权限；尚在流式生成的内容不发送。

## 离线生成工具

助手设置 → 本地工具中的 langgen、Tracery、Lexiconlang 可分别开关；旧助手保持原有可用行为。支持工具调用且至少一个库启用时注册 `generate_creative_text`；`get_entertainment_capabilities` 按库报告 JSON 参数与候选行为，详见[分类能力查询](assistant-tool-discovery.md)。声明和系统提示包含格式约定，不要求模型猜测隐藏语法。调用返回 `items`、版本、种子、续接记录和可直接复用的 `markdown`。

| 引擎 | 固定版本 | 作用 |
| --- | --- | --- |
| `@dropecho/langgen` | 0.7.1，原始 ESM 产物 | 虚构语言的词汇、名字和短语；`mode=word/phrase` |
| `tracery-grammar` | 2.8.4，现有随包引擎 | 规则组合、作用域变量、短诗/短故事、基础英语词形修饰 |
| Lexiconlang | language 0.3.0 / fantasy 0.4.0 + `rikkahub-lexicon-1` | 带释义的文化名字、全名与世界级词汇 |

langgen 使用原始 ESM，保留 MIT 声明。种子编码采用 UTF-8 十六进制 `rk1-` 前缀，避免原库在句点截断种子。相同种子不等于完整状态：续接必须复制返回的 `operations` 到 `history`，按原顺序重放 word/phrase 操作。`keys` 是词汇的含义或标识，不是自动翻译；保留 `of`、`the` 作为内部功能词。`phonemes` 是生成器的原始音素串，不承诺严格 IPA 或真实语言读音，也不承诺批量唯一。

Tracery 接受符号到文字/文字数组的 JSON：`#symbol#`、`#[hero:#names#]story#`、`[hero:value]`、`[hero:POP]`，以及无参数的 `capitalize`、`capitalizeAll`、`a`、`s`、`ed`。`literal_symbols` 接受独立的字面候选池，可将 langgen 或模型已经生成的名字带入规则；适配层转义 `# [] \\`，避免名字被解释为规则。原有 Tracery 图形卡片、重新生成与导出入口保留；该卡片仍是预览，不把每次重生成偷偷追加进模型上下文。工具路径才返回可持久化结果。

通用参数：`engine`、`seed`、`purpose` 必填；`count` 默认 3，范围 1–8。`presentation=candidates` 用于可点击的字面词汇（langgen 默认），`presentation=markdown` 保留文本中的 GFM/公式/Ruby（Tracery 默认），均置于折叠容器内。长于 120 字的内容作为正文显示，不把整篇故事变成选择链接。英语修饰器不等于中文分词或中文语法能力。

```json
{"engine":"langgen","seed":"小镇.1","purpose":"小镇名称","count":3,"keys":["river","forest","hill"]}
```

```json
{"engine":"tracery","seed":"故事.1","purpose":"故事灵感","count":2,"presentation":"markdown","grammar":{"origin":"#[hero:#名字#]故事#","故事":"**#hero#的旅程**\n\n#hero#来到月光图书馆。"},"literal_symbols":{"名字":["青岚","星禾"]}}
```

## 执行与边界

复用现有 QuickJS 3.2.3，在后台串行执行，每次使用独立、最终关闭的上下文；32 MiB JS 内存、1 MiB 栈。模块加载限定随包 langgen 目录，没有网络、DOM 或作者 JS 入口。Tracery 复用原有 Worker 验证和展开预算，并在展开节点检查约 1.5 秒的时间预算。取消在进入及离开同步运行段检查；此版本 QuickJS 包装器没有硬中断接口，不宣称可以在任意 JS 指令处抢占。

langgen 最多 128 条累计操作；Tracery 最多 128 符号、64 候选/符号、512 规则、4096 字/规则、32768 字输入，递归 32 层、4096 次展开。工具最终输出合计最多 8192 字，超限返回结构化错误，不静默截断。结果只在工具执行时生成，渲染器读取已保存的 `markdown`。

Lexiconlang 已按[受控修正方案](lexiconlang-integration.md)接入同一工具。使用 `engine=lexicon`，通过世界种子、文化和稳定人物 ID 复现，候选旁保留释义；不使用 langgen 的顺序历史。此前的[本机评估](text-generators-evaluation-20261203.md)保留为原发布包的缺陷基线。

本机与独立无线真机检查见下节；真实模型供应商调用不在本轮合成测试范围内。

## 本机验证

```text
python scripts/vendor_langgen.py
python scripts/vendor_tracery.py
node scripts/verify-creative-text.mjs
```

已通过：

- 70 项 JVM 回归：专用语法边界、GFM 表格/删除线、字面候选/释义、Ruby/IPA 混排、连续点击/忙碌状态、长中文 UTF-8 编码、工具验证/取消/输出预算，以及现有渲染和 WebView 策略。
- 16 项生产生成适配器检查（含 128 组命名批次、句点/Unicode 种子、word/phrase 重放、变量、POP、修饰器、GFM 输出、递归限制、字面注入与两个引擎组合），24 项既有 Tracery Worker 回归。
- 32 个 langgen 与 4 个 Tracery 随包文件摘要。
- Android `assembleDebug` 编译通过，生成 arm64、x86_64 和 universal 包。
- 3 组无线真机回归：实际 QuickJS 的三个生成引擎、原生候选触摸、单次发送与持久化、草稿保留、深浅色/大字号和不应发送的情形。锁屏时间已恢复，详见 [Lexiconlang 验证](lexiconlang-integration.md)。
- 2026-12-04 在独立 Debug 包补做 USB 验证：三个助手开关、分类能力查询及描述、历史刷新，连同以上候选与原生生成回归共 5 项全部通过；关联 JVM 回归 85 项通过，详见[本轮验证](assistant-tool-discovery.md#描述补齐与-usb-真机复核2026-12-04)。

本机复用了已有隔离源码构建目录和归档工具链；保留、排除了此前未完成的三项实验配置（Debug Manifest、版本目录、Gradle settings），本轮应用源码与测试文件均核对一致。真机验证使用独立包与合成数据；消息保存测试不启动真实供应商回答。

来源：[langgen](https://github.com/dropecho/langgen)、[Tracery](https://github.com/galaxykate/tracery/tree/tracery2)。本轮使用 AnySearch 与 Tavily 交叉核对公开 API，能力边界以随包固定版本和实际执行结果为准。
