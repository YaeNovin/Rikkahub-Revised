# 上游 2.5.6 比对与选择性合并清单

日期：2026-12-10。本轮产出源码比对、缺口定位和拟定合并批次；没有移植业务代码、升级依赖、递增版本或推送。以下“已有”指静态实现入口存在；“待修复”指源码仍有对应差异，不表示本轮完成了运行时复现。

后续实施状态见[首批选择性集成](upstream-selected-integration-20261210.md)。本文件保留实施前的比对结论；下文涉及“缺少”的描述不能当作实施后的现状。

## 固定范围与证据

| 项目 | 固定值 |
| --- | --- |
| 上游基线 | `rikkahub/rikkahub` 的 2.4.8，`8824e0e841f2008b322ca8214a27a978e4b4abaa` |
| 上游终点 | 正式版 [2.5.6](https://github.com/rikkahub/rikkahub/releases/tag/2.5.6)，`447bb7e89710d31f1204d7a2973baa19fdbd5b28`，发布于 2026-10-01 |
| 本地发布源码 | `1d04b637bcdeed9f1edcb3c6b84cb47304772b24`，当前应用仍为 `2.4.8-revised.20` / 196 |
| 提交范围 | 基线至终点共 211 个提交；GitHub compare 返回 `ahead`，merge base 等于基线 |
| 完整路径差异 | 471 项：新增 145、修改 312、删除 14；无 gitlink 变化。重命名的两端可能分别计数 |
| 实际收集 | 326 个源码/配置路径的前后版本，共校验 540 个不同 Git blob |
| 重点审阅 | 48 个提交的原始补丁，并核对相应本地/上游最终代码；全部 211 项另有索引 |

原始依据：[提交范围](https://github.com/rikkahub/rikkahub/compare/8824e0e841f2008b322ca8214a27a978e4b4abaa...447bb7e89710d31f1204d7a2973baa19fdbd5b28)、[目标源码树](https://github.com/rikkahub/rikkahub/tree/447bb7e89710d31f1204d7a2973baa19fdbd5b28)、[本地比对提交](https://github.com/YaeNovin/Rikkahub-Revised/tree/1d04b637bcdeed9f1edcb3c6b84cb47304772b24)。

GitHub compare 的文件列表达到 300 项上限，不能据此列全文件。本轮改用两端完整递归树计算差异，检查 `truncated=false`，按 `SHA1("blob <长度>\0" + 内容)` 验证下载内容。普通 Git fetch 未完成，已中止；比对不依赖成功 fetch，也没有向本地伪造 upstream Git 历史。

[机器可读索引](upstream-2.5.6-commit-index-20261210.json) 记录所有提交的来源、处置建议与审阅深度。48 项重点审阅不等于其每行均已验证；其中有 100 项仍标记 `indexed-needs-review`，只建立索引，尚需相应专题审阅。路径差异、同名文件缺失及 blob 相等比例均不能作为功能完成率。

本地已有未提交的 Desktop 版本目录/模块声明、Three.js Debug Manifest 和下载技能目录保留。实验内容不是此次上游合并候选，也不纳入公开源码提交。

## 合并判断

应按行为移植修复，保留本项目数据结构与扩展。当前聊天、记忆、图片任务、日志、渲染和 Web API 均已分化，整仓 merge、批量 cherry-pick 或整文件覆盖都容易丢失本地实现。

尤其不能把 2026-11-19 针对较新上游的 [Markdown 同步审阅](markdown-upstream-sync-review-20261119.md) 当成本轮缺口清单。**2.5.6 尚未采用 BetterText**，目标依赖仍是 JetBrains Markdown 和 JLaTeXMath；BetterText、后续 UI 重构及体积缩减应在另一条范围明确的任务中评估。

### 优先：请求兼容和小范围稳定性修复

| 项目 | 当前差异 | 来源及适配要求 |
| --- | --- | --- |
| Chat Completions 流中的 JSON null | `ChatCompletionsStreamDecoder` 仍对 `choices`、`delta/message`、`tool_calls` 使用强制对象/数组访问；`tool_calls: null` 可能导致解码异常 | [f55c8c14](https://github.com/rikkahub/rikkahub/commit/f55c8c14d374fa55f057dca65f39031942d1050d)。移植安全读取，保留本地 FIM、前缀、参数增量及流关闭检查 |
| Responses 加密推理回放 | `ResponseAPI` 仍可能同时发送 `encrypted_content` 和相同 reasoning item 的明文 `content` | [0c52b62b](https://github.com/rikkahub/rikkahub/commit/0c52b62b377260c483dba8f7b385cdc586b6cf6f)。有加密内容时避免回放推理明文，保留合法 summary 与工具顺序 |
| Chat Completions 工具结果多余字段 | `role=tool` 仍携带 `name` | [6e98691c](https://github.com/rikkahub/rikkahub/commit/6e98691cd578580a446ad48efdee69f161cbac60)。删除结果消息中的非协议字段，函数声明及调用名称保留 |
| Responses 缺少 `item_id` | 已有 `output_index`、别名与多调用歧义保护，但 `call_id` 单独出现的关联路径未完整覆盖 | [5ac149b9](https://github.com/rikkahub/rikkahub/commit/5ac149b9bd212737139f94dda95fae74bf0f7fab)。补 call-id 映射，禁止把并行工具参数猜给另一调用 |
| 正文 `<think>` 被误提取 | `ThinkTagTransformer` 与基线相同，正则没有限定开头，会提取正文里的示例标签 | [85402745](https://github.com/rikkahub/rikkahub/commit/8540274583464abb5be6056b1d9ccc514eace003)。只处理消息起始思考段，已有独立 reasoning 时不二次提取 |
| 非交互命令等待 stdin | `WorkspaceShellRunner.readResult()` 在 `stdin=null` 时没有关闭输出管道，等待输入的命令只能等超时 | [b62d29d1](https://github.com/rikkahub/rikkahub/commit/b62d29d16124a4f9a3b2c5ac72178e2cdc58e9a6)。立即发送 EOF；保留本地超时杀进程和输出上限 |
| SAF 文件存在性 | `WorkspaceDocumentsProvider.queryDocument()` 不检查目标存在就返回文件行 | [97df86ec](https://github.com/rikkahub/rikkahub/commit/97df86ec0bc70683aa9a9fc755d8a815cfe14b39)。不存在的文件不返回伪文档 |
| 代码覆盖导出 | `HighlightCodeBlock` 仍使用默认 `openOutputStream(uri)` 和未指定编码的 `toByteArray()` | [5736c05e](https://github.com/rikkahub/rikkahub/commit/5736c05ed6c183f3aacfe39a64827ffd1d41e4c6)。采用截断写入、UTF-8、IO 调度，并明确处理空输出流 |
| 大文本进入 saved state | 工作区使用 `rememberTextFieldState()`；技能编辑弹窗将全文放进 `rememberSaveable` | [ed3569c7](https://github.com/rikkahub/rikkahub/commit/ed3569c70675783f22443c1182476b11c7c9c5e3)。不序列化全文到 Bundle；本地退出确认、文件版本校验与草稿保留策略另行核对 |
| 收藏删除与撤销顺序 | `FavoriteVM.removeFavorite/restoreFavorite` 各自启动协程，调用方无法等待真实写入完成 | [445341e9](https://github.com/rikkahub/rikkahub/commit/445341e91a63fd7731ab61d7d715d3a12e155267)。改为可等待操作，再检查已变化的侧滑控件；[54aa8114](https://github.com/rikkahub/rikkahub/commit/54aa8114800868716e5e793985fd461f32c98c2d) 不直接按旧 UI 套补丁 |
| 分支文件夹继承 | `createForkConversationSnapshot` 已继承工作区、来源、记忆模式及建议配置，但没有设置 `folderId` | [6c6a8458](https://github.com/rikkahub/rikkahub/commit/6c6a8458805cde901f3b0b72f3a9b6f951eb50dc)。仅补文件夹继承，保留本地附件复制与分支上下文保护 |
| 纯图片消息的空文本 | 编辑消息路径可省略空文本，新建消息路径仍固定追加 `Text("")` | [5902feab](https://github.com/rikkahub/rikkahub/commit/5902feab7e123b89c72733cb7f9d47a81b7a4f4a)。区分全空输入、纯附件与编辑场景，不改变上传/历史图片策略 |

Google Schema 不宜直接复制旧过滤补丁：[4391d5a5](https://github.com/rikkahub/rikkahub/commit/4391d5a5e4c9dd19f4713e3a759b4f6b325ae58b) 针对上游旧 `parameters`。本地已经发送 `parametersJsonSchema`，应先按当前 API 校验支持范围，避免删掉合法的 JSON Schema 或同名用户字段。

### 数据可靠性：独立高优先级批次

**设置读取保护。** 当前 `PreferencesStore.nativeSettingsFlow` 在 IOException 后 `emit(emptyPreferences())`，随后构造正常默认 Settings。默认值可能被后续更新当作真实设置保存。上游 [70b382f5](https://github.com/rikkahub/rikkahub/commit/70b382f531bb1d8f60a670536f2c9f4f2c56ab5a) 对临时 IO 进行有限重试，失败继续抛出，不把空配置发布为已加载；损坏文件另行备份处理。适配时须同时覆盖本地 `webSettingsStore`、启动外观读取、现有更新互斥和乐观发布，不能只换一条 Flow 就声称全部完成。

**备份/恢复一致性。** 本地 S3 与 WebDAV 仍依次把正在使用的数据库、WAL、SHM 直接写入 ZIP。不同时间点取得的三份文件不能保证是一致快照。上游 [540b9dfa](https://github.com/rikkahub/rikkahub/commit/540b9dfaf238d66b71f3b4de58a032f1a72028ff) 引入 `VACUUM INTO`、暂存数据库完整性检查、启动前恢复与可回滚日志，应作为完整生命周期改造。

本地已有 `LargeRowOpenHelperFactory`、SQLite 扩展、更多数据库迁移、生成图片与工作区备份、密钥排除及归档路径安全规则。上游工厂不能整体覆盖本地 DI；备份改造也不能遗漏这些新增资源。验收必须在隔离数据库进行，并保留对旧版 db/WAL 备份的兼容。

### MCP、工具和会话

| 范围 | 比对结果 | 建议 |
| --- | --- | --- |
| MCP `$ref` / `$defs` | 当前 `ToolSchema.toSchema()` 只保留 properties/required，根级 defs 丢失，上游 [cf79246b](https://github.com/rikkahub/rikkahub/commit/cf79246bf4209c2abc6ed9402b655a2bbe0e256c) 有内联展开 | 优先移植 Schema 转换与测试，增加循环/深度/大小限制；外部或不存在引用如何回退需明确，不能无声变成可执行的错误参数 |
| 空 MCP 自定义头 | 普通 `resolvedHeaders` 未过滤空名字；AnySearch 提前返回，也需单独覆盖 | 采用 [8b696c0c](https://github.com/rikkahub/rikkahub/commit/8b696c0cfc301754689c0bb04e965fe60af6277c) 的校验意图，并保留可选 AnySearch API key 与 OAuth 头优先级 |
| OAuth 回调与发现 | 当前仍为自定义 scheme，上游新增 `oauth` 模块、loopback 服务和更完整的发现 | [7a53065a](https://github.com/rikkahub/rikkahub/commit/7a53065a858c6b87ac441c88e9d1b915c63dc496) 需连同前置发现/授权改造；固定 loopback 地址、端口、PKCE/state、取消/超时及旧授权兼容一起测试 |
| MCP SDK | 本地 `io.modelcontextprotocol:kotlin-sdk:0.15.0`；上游 `com.github.rikkahub.mcp-kotlin-sdk:kotlin-sdk-client:0.15.0-rikka.2` | 坐标与实现不同，不是简单数字升级；先核对源码 API、AAR 获取和 R8，再决定是否替换旧 transport |
| 连续工具审批 | 当前 `Tool.isPending` 未排除已执行工具；本地也没有上游的排队审批 `activeJobs` 管理 | 参考 [55506496](https://github.com/rikkahub/rikkahub/commit/5550649666bbed65716ab0ad128cabd492456fda)；保留本地用户消息提交与停止响应修复，覆盖并发双击、取消和延迟保存 |
| 合成消息与模板 | 缺少上游 transient `isSynthetic` 和模板豁免 | 参考 [942d0d28](https://github.com/rikkahub/rikkahub/commit/942d0d28b8431bcf315142c0200388cf9d6234e3)，逐类标记应用生成内容；保留本地工具按需查询、时间提醒的稳定缓存前缀及 TTS 工具契约 |
| 会话管理器与消息队列 | 本地 pendingUserMessages 为乐观显示，不能等同上游 MessageQueue 调度；本地会话锁与独立图片任务更复杂 | 先完善生命周期和审批，再单独接入发送队列。禁止用上游 ChatService 全文件替换 |
| 后台生成 | 复核更正：本地已有 GenerationKeepAlive/GenerationKeepAliveService，ChatService 通过 onJobStarted 跟踪生成租约；WebServerService 另有用途 | 复用本地前台保护，不重复创建聊天服务；仍需验证 Android 启动限制、通知权限、用户停止与恢复 |

### 脚本、搜索、协议和模型

- **QuickJS**：本地仍用 `wang.harlon.quickjs:wrapper-android:3.2.3`。搜索服务会在 finally 销毁上下文，但 `JavascriptTool` 未显式销毁；`QuickJSFetch` 的响应关闭也不在 `use/finally` 中。上游 [c8853531](https://github.com/rikkahub/rikkahub/commit/c8853531b4cd6084c6c12f367fb94f61fbb26758) 已迁 `quickjs-kt:1.0.15`，增加中断及请求取消处理。先修资源生命周期，再评估三模块一起迁库和同步/await 返回兼容。
- **Skills**：本地已有按字节导入和原子保存，无需重复移植 [9f02586d](https://github.com/rikkahub/rikkahub/commit/9f02586d3ed4abf571318fb9e66c69e4c38b99f7)。但 frontmatter 仍是逐行冒号解析，未接入上游 SnakeYAML SafeConstructor；多行描述、引号、重复键及恶意深度需要补齐。技能目录现已按需输出 JSON，原上游 XML 注入方式不应恢复。内置 skill-creator 单独选择。
- **Exa**：上游保留 publishedDate、抓取时效等证据；本地虽然 DTO 有日期，SearchResultItem 转换没有传递。补齐结果契约、工具输出与展示，不能只升级请求参数。
- **请求头**：本地已有模型/助手级头和 Sub2API/NewAPI 会话亲和，但没有供应商级默认头及通用 `configureSessionHeaders`。新增时明确“供应商 < 助手 < 模型 < 协议强制头”及禁用语义，沿用现有大小写去重、HTTP 语法校验；避免破坏缓存归属隔离。
- **Responses 路径**：已有 Chat Completions 自定义路径不等于 Responses 自定义路径。接口、探测、流式/非流式请求与 Web 配置白名单需同时接入。
- **模型**：本地有更多近期型号和自定义参数，不能退回上游注册表。发现上游 Qwen 3.8、MiMo V2.6、通用 Gemini 4 和部分 Claude 匹配块与本地结构不同；符号名不同不等于型号不支持，要实际跑别名/模态/上下文/参数匹配矩阵。保留用户已配置旧模型，不照搬移除旧系列的策略。
- **依赖**：上游 AGP 9.4.0、Kotlin 2.4.20、Room 2.8.5、Haze 2.0.0 等与本地不同；仅随采用功能升级必要依赖，先验证本机缓存和 CI。QuickJS/MCP 是更换实现坐标，不能批量替换版本表。

### 新功能：可选接入，不与底层修复绑定

| 候选 | 当前状态与接入边界 |
| --- | --- |
| 导出排除思考 | 当前 ImageExportOptions.expandReasoning 只改变展开状态，Markdown 仍输出 reasoning。新增统一 includeReasoning，覆盖普通推理及工具结果中的推理、图片/Markdown导出 |
| 复制助手时复制记忆 | 尚无选项。现有记忆含 UID、scope、revision、lifecycle、来源与 embeddingKey；不能直接复制整行或全局记忆，需要新身份和明确作用域 |
| 模型按供应商折叠 | 需要核对实际列表入口与持久化；新增为小功能，不引入上游整套选择器外观 |
| 原生 chart_display | 本地已有 ECharts/Vega/科学图表，但没有相同原生工具。可作为简单图的轻量入口，复用分类发现、主题、全屏手势和导出；复杂图继续现有实现 |
| 网络设置 | 上游统一 User-Agent/代理设置页，本地没有同一配置入口。需覆盖 AI、搜索、MCP、媒体和 WebView 的真实网络边界，不把代理误用于本地资源 |
| 连续语音与火山 TTS | 已有火山 ASR，但未见独立火山 TTS provider；上游语音模式还依赖发送队列、服务端 VAD 与轮次状态机，分开接入 |
| videogen 模块 | 本地视频功能在 ai 模块已有实现。新增模块路径不代表功能全缺；只提取协议/状态缺口，不照搬一个平行模块 |
| 快捷方式、终端多 Tab、工作区多选等 | 已建立提交索引；需要专题审阅与用户入口设计，暂不与首批修复一起移植 |

## 已有能力与不直接采用的部分

关键已有实现：无参工具的 object schema；Gemini 服务端/客户端工具与函数配对恢复；Gemini Interactions 的 `GoogleInteractionsAPI/Codec`；JSON 日志弹层中 LongTextContent 的独立 SelectionContainer；技能二进制导入和原子保存；标题模型不可用的明确错误；Web 模型提供商标签的 `max-h-20` 限高。不要因上游文件重命名把这些列为待新建。

不直接移植：新语言、整套新 UI、赞助/群组图片、上游默认供应商推广、上游 PR 政策、版本号和发布签名。依赖与本地定制互相影响的裁剪 JPEG 改动也暂不直接采用：本地输出文件已经是 PNG，换成 JPEG 会损失透明度，应独立做格式策略与性能评估。

分支标题目前为 `分支•原题`，与上游 `(N)` 方案不同。需要防止前缀层层叠加，并决定如何保留层级关系；不能把括号编号函数直接塞入本地来源链路。原渲染、多学科卡片、字体、娱乐、工具参数按需发现、GitHub 缓存、供应商余额及 Gemini 缓存改造都须保留。

## 建议实施批次和验收

| 批次 | 实施内容 | 至少需要的验证 |
| --- | --- | --- |
| A1 请求兼容 | null 流事件、加密推理回放、tool 结果 name、Responses call-id 关联 | 真实格式的请求/流夹具；并行调用、空/缺失/错误类型、参数顺序和终止状态；相关 ai 单测与 Android 编译 |
| A2 独立小修 | think 起始边界、分支文件夹、纯附件空 Text、stdin EOF、SAF、截断导出、编辑器 saved state、收藏撤销，按主题继续拆小 | 相应 JVM/Android 测试；文档覆盖写、大文本后台恢复、分支附件及收藏实际交互 |
| B1 设置可靠性 | 读取失败保护、损坏备份和原配置保留 | 注入 IO/损坏/延迟读取，验证不会出现默认值回写；主/Web设置与冷启动外观回归 |
| B2 备份生命周期 | 一致快照、旧格式导入、暂存恢复、失败回滚 | 隔离数据库并发写入、WAL/完整性、重启中断与恢复失败；工作区/字体/图片/密钥排除回归 |
| C 会话/审批 | 已执行工具 pending、连续审批、合成消息、必要的会话所有权与前台服务 | 双击、连续审批、跨会话、停止、延迟落盘、后台/进程恢复；保留用户消息及时显示和独立生图任务 |
| D MCP/OAuth | 先 Schema/空头，再 SDK与 loopback 授权；通用会话头另拆 | 复杂 refs/循环/字面值、AnySearch、SSE/HTTP、401发现、PKCE/state、取消/重连；授权需实际服务测试 |
| E 脚本/Skills | QuickJS 资源修复、迁库、YAML 与元数据预算 | 无限/大输出/取消与线程/FD指标，fetch异常、同步/await返回、frontmatter语料与二进制归档 |
| F 协议/搜索 | 供应商头、Responses路径、Exa证据、模型覆盖 | 头优先级、禁用与格式、三协议/旁路请求、网关会话稳定性、型号测试矩阵 |
| G 可选功能 | 排除思考导出、复制记忆、列表折叠、原生简单图等逐个提交 | 高级外观、字体/图形导出、记忆身份和作用域、设置持久化与降级 |
| H 语音与其他 | 火山TTS、语音模式及其余索引项逐模块审阅 | 官方协议夹具、队列/VAD/停止与跨对话播放；设备与实际服务验证单独记录 |

A1、A2 和 B1 可优先落地；B2 涉及真实数据，应在进入发布候选前完成隔离恢复测试。每批保留上游来源提交与本地适配理由，不把任意 PR 合成一个“同步上游”大改动。PR 范围和人工审批规则继续生效。

本轮不改 `.github/ci-policy.json` 的 sourceBaseline/reviewTarget，不把“已经审阅”写成“已经集成”。完成并验收一个上游同步发布批次后，再按本项目 `sync.feature.fix[.hotfix]` 规则更新版本；本次不会因下载或审阅提交而自动升版。

## 本轮验证边界

完成了官方 tag/release/SHA 一致性、完整树未截断、211 项提交数量与唯一性、471 项路径统计、下载 blob 摘要以及文档/JSON 检查。未执行 Gradle、Lint、应用真机或在线供应商请求；上一次 CI 的成功结果不记为本轮上游修复验证。

原始树、重点提交补丁和源码快照保存在忽略的 `build/upstream-review-20261210/`，不会把重复上游源码提交进项目。公开文档与机器索引用于后续按批实施和追溯。
