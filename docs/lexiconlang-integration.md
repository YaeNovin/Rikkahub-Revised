# Lexiconlang：受控修正与聊天接入

2026-12-03。接入的是固定 npm 发布包及应用维护补丁 **`rikkahub-lexicon-1`**，不是声称上游发布了新版本。

| 包 | 原始版本 | 用途 |
| --- | --- | --- |
| `@lexiconlang/core` | 0.2.0 | 分层随机上下文 |
| `@lexiconlang/language` | 0.3.0 | 词汇、音节、名字模板 |
| `@lexiconlang/fantasy` | 0.4.0 | 文化与名字预设 |
| `@lexiconlang/grammar` / `markov` | 0.2.0 / 0.2.0 | fantasy 固定依赖；不因此开放任意脚本或新增模型工具 |

本轮用 AnySearch 与 Tavily 交叉核对了上游说明及 npm 元数据，固定版本没有变化。主分支说明中的方言、自动本地化与其他新 API 不作为这几个发布包的能力依据。

## 修正

1. 名字词素候选、地点文化候选使用 exclusive 上界，修复最后一个候选永远选不到的问题。
2. 名字模板权重使用连续权重区间，修复末项不可达，也支持正的有限小数权重。
3. 音节生成保留词素 token，在整词层面检查约束，覆盖单槽、跨音节边界与所有重复 token。禁止的组合在 32 次受限重试后返回错误，不再输出已知不合法结果；同时限制音节数、模板大小、字素池和约束规模。
4. NPC 全名只选择一次 race/culture，名与姓共享同一文化与词汇表，避免文化和元数据不一致。工具也按一次明确选择的文化生成全名。
5. 名字接口增加显式的共享 lexicon 选项；聊天适配层把世界/文化词汇与人物随机上下文分开。每个词素返回 `meaningId`，后续调用可用同一个世界种子和文化查询原来的词形。

所有原始归档先按固定 SHA-512 校验，再应用可重放补丁；每个随包文件同时记录原始与最终 SHA-256。原始评估用的包保持不动，仍可复现问题。变更清单在随包 `changes.patch`；维护逻辑在 `scripts/lexicon-patches/`，许可证随包保留。

## 聊天工具

继续使用 `generate_creative_text`，新增 `engine=lexicon`，并在当前会话能力中报告版本。输出复用[原生折叠候选](creative-text-in-chat.md)，候选旁展示释义；点击只发送名字，不把释义一起当作选择值。

```json
{"engine":"lexicon","seed":"世界.一号","purpose":"人物姓名","culture":"elvish","kind":"full","count":2,"entity_ids":["hero:1","hero:2"]}
```

```json
{"engine":"lexicon","seed":"世界.一号","purpose":"虚构语言词汇","culture":"elvish","kind":"word","count":2,"meanings":["river","stone"],"glosses":{"river":"河","stone":"石"}}
```

- `culture`：`dwarvish`、`elvish`（默认）、`orcish`、`halfling`、`draconic`。
- `kind`：`given`（默认）、`surname`、`full`、`word`，以及预设实际提供的 `settlement`、`mountain`、`river`、`forest`。未提供的组合返回错误，不悄悄替换为人物名。
- `entity_ids`：数量与 `count` 一致、相互不同。默认 `candidate:0` 等；同一世界的新批次应使用新 ID，相同 ID 可复现原结果。调换人物生成顺序不改变各人的结果。
- `meanings`：只在 `kind=word` 使用，数量与 `count` 一致，未知含义 ID 返回错误。
- `glosses`：可选的显式“含义 ID → 显示释义”，最多 32 项，不改变词形或随机分布。原发布包默认是英文释义；不宣称自动中文翻译。

固定 `seed + culture` 决定世界词汇，`entity_ids` 只控制人物/地点组合。此引擎不需要 langgen 的顺序操作历史。结果、词素、词汇条目、种子和补丁版本保存在工具消息里，滑动与重绘不重新生成。输出可以通过 Tracery 的 `literal_symbols` 继续参与故事组合。

生成使用同一后台 QuickJS 运行时；只加载本地 ESM 与固定依赖，当前工具路径直接导入文化数据，不初始化 fantasy 索引中的 Markov 训练。未开放作者函数、任意 JS、无限自定义文化或网络资源。

## 验证

```text
python scripts/vendor_lexicon.py
node scripts/verify-lexicon.mjs
```

已通过 19 项离线行为检查，包含 512 个 NPC 种子、256 个候选/权重种子、五种文化全名、跨音节约束、世界词汇复用、显式中文释义和失效回退。41 个随包文件的版本与摘要校验通过；最终 70 项 JVM 回归及独立 Debug/测试 APK 构建通过。

无线真机 3 组回归通过：

- 在实际 Android QuickJS 中执行 Lexiconlang 五种文化全名、世界词汇/显式释义，以及 langgen、Tracery；结果可复现，人物变化不改变世界词形。
- 原生折叠候选的浅色、深色和 1.4 倍字号；真实触摸连续点击仅发出一条自动补全文字，经现有 ChatService 持久化；输入草稿与附件元数据保留。
- 流式输出、忙碌状态和普通 Markdown 标记链接不误发送；展开/收起和上下滑动不重新发送。

三组运行约 7.8 秒；手机自动锁屏时间已在 finally 恢复。这里没有调用真实付费模型，候选发送的保存测试使用 `answer=false`；不把本地合成测试视为供应商端生成验证。

真机脚本为 `scripts/qa_creative_text.py`，仅接受无线 IP:端口，运行独立 Debug 包与合成会话；截图、日志和设备信息留在忽略的 `build/`，不会上传。

来源：[上游项目](https://github.com/ianlintner/lexiconlang)、[language npm 元数据](https://registry.npmjs.org/@lexiconlang/language/latest)、[fantasy npm 元数据](https://registry.npmjs.org/@lexiconlang/fantasy/latest)。接入前的缺陷复现见[评估记录](text-generators-evaluation-20261203.md)。
