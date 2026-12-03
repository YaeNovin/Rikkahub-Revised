# 命名语言与趣味文字：本机接入验证

后续状态：langgen、Tracery 已接入[聊天原生候选与离线工具](creative-text-in-chat.md)；Lexiconlang 的受控修复与接入见[修正记录](lexiconlang-integration.md)。本文保留未修改的原发布包的初次评估及缺陷复现，不代表补丁版当前状态。

验证日期：2026-12-03。结论：**langgen 可以在种子与状态适配后继续接入；Tracery 普通文字输出及组合扩展可行；Lexiconlang 发布版应先修正本轮复现的问题，再进入正式集成。**

本轮新增独立验证适配层、固定版本准备脚本和离线浏览器样例。没有把新库注册到 Android 工具、加入 APK 或改变应用设置。所有名字和故事均为合成数据，没有访问真实聊天、供应商账户或付费模型。

## 固定版本和资源

| 包 | 本轮实际运行版本 | 作用 |
| --- | --- | --- |
| `@dropecho/langgen` | 0.7.1 | 命名语言、词汇及短语 |
| `@lexiconlang/language` | 0.3.0 | 音节、词素与名字模板 |
| `@lexiconlang/fantasy` | 0.4.0 | 文化预设、人物和地点 |
| `@lexiconlang/core` | 0.2.0 | 随机数、分层上下文 |
| `@lexiconlang/grammar` | 0.2.0 | fantasy 配套语法依赖 |
| `@lexiconlang/markov` | 0.2.0 | fantasy 配套 Markov 依赖 |
| 随包 `tracery-grammar` | 2.8.4 | 复用现有生产 Worker |

六个 npm 包固定 tarball 与 SHA-512，并对解包文件记录 SHA-256；不执行 npm 安装脚本。准备脚本只写入忽略的 `build/text-generators-20261203/`，不修改根目录或 Web UI 的依赖文件。六个归档共 123,641 字节，解包共 532,962 字节，包含类型声明、映射及多目标产物，不等于 APK 增量。浏览器联合验证实际加载 58 个第三方 ESM 模块，原始源码共 161,564 字节，另复用 Tracery 资产。

首次下载需要网络；之后的生成与验证完全使用本地文件。浏览器模块 Worker 不使用页面 import map，而将五个固定 npm 包名映射到同源 ESM 文件地址；只调整模块解析位置，算法源码不变。Tracery 继续使用生产的经典 Worker，不在正文主线程展开。

## 本机结果

| 验证 | 结果 |
| --- | --- |
| Node | Node 24.21.0，33 项检查通过，其中包含对已知限制 / 缺陷的复现断言；不表示三套库均达到发布条件 |
| Tracery 既有回归 | 24 项生产 Worker 检查通过；4 个随包资源摘要通过 |
| 浏览器 | 本机真实 Edge，8 组页面：320 / 412px、浅 / 深色、17 / 27.2px；48 次 Node / 浏览器输出对比一致 |
| 文字显示 | 无代码围栏或源码卡片；名字、释义和故事均为可选取正文；滚动后结果不变；实际生成 / 复现按钮通过 |
| 字面输出 | 包含 HTML、Markdown 链接和特殊符号的生成结果以文字显示，没有创建图片、链接或脚本节点 |
| 退出与取消 | 最终 65 个 Worker 均退出；额外注入的持续 CPU 循环 Worker 在点击停止后约 47ms 内使取消 Promise 完成；普通生产任务也检查完成后的 Worker 关闭 |
| 离线边界 | 浏览器上下文离线，所有外部地址均被拦截；最终外部请求为 0，无页面脚本错误 |
| 复现与持久化 | 三个生成器的相同请求结果一致、不同种子有差异、请求之间不串状态；langgen 的有序词汇操作记录可 JSON 保存并恢复后续结果 |

取消耗时是本机 Playwright 与浏览器共同观察值，不是手机触摸响应指标。对真实应用的 Compose 文本选择、Android WebView、消息持久化与模型工具协议尚未做集成验证，也没有构建安装包或运行 Android Lint。

## 生成性能与样本

已预热的 Node 进程分别执行 125 次请求，每次 8 条结果，三个引擎各生成 1,000 条。以下为单请求耗时：

| 引擎 | P50 | P95 | 125 次总耗时 |
| --- | --- | --- | --- |
| langgen | 0.084ms | 0.295ms | 13.8ms |
| Lexiconlang | 0.337ms | 0.627ms | 48.2ms |
| Tracery | 1.794ms | 2.574ms | 235.4ms |

Tracery 每次包含新的 Node VM 和生产适配器初始化，另外两个直接运行已导入模块，不能据此比较引擎的纯算法效率。本轮适配层还会同时加载两个命名库；浏览器新 Worker 连同模块导入与 6 条生成的端到端耗时约为 langgen 77–96ms、Lexiconlang 67–85ms、Tracery 12–15ms。后续正式实现应按引擎懒加载、合理复用 Worker。所有数据为这台电脑的观察值，不能推断 Android 延迟。

langgen 样本中有 978 个不同名字，Lexiconlang 有 984 个，因此都不能承诺批量唯一。Tracery 基础短故事语法只有 4 个名字 × 3 个场景，共 12 种组合，1,000 条输出中的重复属于预期，不能拿它与两个命名库的唯一率作质量排名。Node heap 的临时增减受 GC 和 VM 分配影响，本轮不据此声称内存泄漏或稳定驻留内存大小。

固定种子 `世界观.一号` 的实际输出示例：

- langgen：`uuwog`、`onaq`、`egoqoos`。
- Lexiconlang：`TapkhuTugkdad`，释义 `strong-stone`，并保留词素分解。
- Tracery：月白在山间车站拾到一封信，信封上也写着“月白”。

已将两个命名库的结果分别注入 Tracery 名字池，检查同一段故事两处人物名一致。也验证了 Lexiconlang 自定义中文释义标签；这属于显式配置 meaning pack，并非发布版自动中文本地化。

## 已复现的问题与接入条件

### langgen 0.7.1

1. **种子小数点碰撞。**实际源码对种子执行 `split('.')[0]`，`world.1` 与 `world.2` 生成完全相同的一组结果。本轮独立适配层采用带版本前缀的 UTF-8 十六进制编码后再传入，两个种子得以区分。厂商源码没有修改。
2. **词汇分配有状态。**相同种子，先创建 `river` 和先创建 `mountain` 再创建 `river`，后者的河流词形会不同。本轮复现为 `wriz` 与 `hrayzhoq`。适配层验证了有序词汇调用记录的恢复；正式实现还需要版本、预算和完整操作类型，不能只存一个 seed 或直接序列化 Haxe 对象。

ESM 和 CommonJS 产物的同种子结果一致；短语可复用已缓存的语义词。可进入下一阶段，但应保存已生成结果，正文重绘时不重新生成。

### Lexiconlang language 0.3.0 / fantasy 0.4.0

1. **最后一个语义候选不可选。**模板调用 `nextInt(0, candidates.length - 1)`，而 core 的上界为 exclusive。给两个候选运行 256 个种子，结果为第一项 256 次、最后一项 0 次。这会明显降低内容多样性。
2. **禁止音节组合未严格执行。**自定义规则禁止唯一可生成的 `C V`，库在八次重试后仍输出 `Ka`，没有返回约束不可满足的错误。正式工具不能把这种结果当作已经通过约束验证。
3. **人物名与姓的文化可能不一致。**32 个固定种子的 NPC 测试有 19 个出现名与姓来自不同文化。例如 `qa-1` 的 race 为 dwarf，名来自 dwarvish，姓来自 draconic。需要确定一次人物文化并同时用于名与姓。
4. **词汇一致性的上下文范围需要设计。**同一个世界种子下，如果为每个人物创建独立上下文再调用默认名字接口，词汇表也随人物上下文派生。同一 `river` 可变成 `Gaghkhghag` 与 `Khpud`。单一词汇表内部按 key 查词不受调用顺序影响，但世界级词汇应独立固定文化上下文。
5. **发布版能力小于主分支文档。**本轮发布包没有 `deriveDialectFromCulture`；传入中文 locale 不会自动把英文释义翻成中文。不能把主分支的后续能力宣称为本轮已验证支持。

五个文化预设的 given / surname 共十组、每组八条基本生成通过；这不抵消上述分布和约束问题。第三方源码保留原样，方便复现；本轮没有悄悄修补库后再宣称原版通过。建议先建立受控 fork、修正及补充上游回归，再考虑 Android 正式集成。

### Tracery 扩展

现有生产 Worker 可以直接返回 `outputs`，供原生正文使用，而无需显示规则卡片。中文规则、局部人物变量、命名库结果注入、固定种子和递归错误均已验证。适配层将字符串种子映射到带版本说明的 32 位种子；该映射不是无碰撞标识，不应当作为会话 / 世界的唯一 ID。

规则中 `#`、`[`、`]` 有语法含义；将外部生成结果当作字面规则注入时应先按 Tracery 规则转义，不能把模型文字直接拼成可执行规则。输出阶段保持文字数据；本轮 HTML 和 Markdown 链接没有被自动解释为活动内容。

## 下一阶段建议

1. 优先复用 Tracery 的普通文字输出，新增受控的名字生成工具；规则、模型工具结果和最终正文分别存储，滑动、切换主题及导出只读取固定结果。
2. langgen 增加种子适配、有序状态 / 操作恢复、去重和生成预算，再决定保留随包 JS Worker 还是 Kotlin 移植。
3. Lexiconlang 先处理范围、约束和 NPC 文化问题；世界级词汇与人物级随机上下文分离。暂不直接开放任意作者函数、无限规则或主分支未发布能力。
4. 正式注册工具后，再做 Kotlin JSON 参数校验、用户关闭时的回退、请求日志、持久化、Android 原生正文与真机验证。本轮没有替代这些后续检查。

## 复现入口与证据

```text
python scripts/prepare_text_generator_probe.py --fetch
python scripts/prepare_text_generator_probe.py
node scripts/verify-text-generators.mjs
node scripts/verify-text-generators-browser.cjs
node scripts/verify-tracery-worker.cjs
python scripts/vendor_tracery.py
```

`--fetch` 仅首次取得固定 npm 归档时需要。Node 验证使用本机 Node，浏览器验证使用现有 Playwright 与本机 Edge；不调用 Gradle，不下载浏览器。证据保存在忽略的 `build/text-generators-20261203/`：

- `manifest.json`：版本、源地址、完整性和逐文件摘要。
- `node-results.json`：33 项检查、7 项限制 / 缺陷记录、性能和实际输出。
- `browser-results.json`：8 组离线页面、模块来源及退出记录。
- `prose-light-large.png`、`prose-dark-large.png`：无需围栏的最终大字号文字截图。

参考来源：[langgen 源码与更新记录](https://github.com/dropecho/langgen)、[Lexiconlang 源码](https://github.com/ianlintner/lexiconlang)、[language 发布包元数据](https://registry.npmjs.org/@lexiconlang%2Flanguage/0.3.0)、[fantasy 发布包元数据](https://registry.npmjs.org/@lexiconlang%2Ffantasy/0.4.0)、[现有 Tracery 集成](tracery-rendering.md)。本轮通过 AnySearch 获取原始包元数据，并使用 DeepSeek 与 Tavily 交叉查阅公开文档；最终结论以校验后的真实发布包运行结果为准。
