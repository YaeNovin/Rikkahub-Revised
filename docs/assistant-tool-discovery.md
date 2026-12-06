# 助手娱乐文字开关与分类能力查询

2026-12-04。本地开发改动，沿用现有工具协议与聊天渲染。

## 助手设置

入口：**助手设置 → 本地工具 → 娱乐文字工具**。

- langgen 名称与词语：离线生成名称、词语和短语。
- Tracery 故事与短文：文字规则、变量和候选组合。
- Lexiconlang 虚构语言与名字：文化名字、地点名和可复用世界词汇。

三个开关分别保存到助手的 `creativeTextTools`。没有新字段的旧助手和备份保持原先三库可用的行为；
显式关闭会持久保存，不影响其他助手。设置变更在后续请求的能力快照中生效，不改写已经开始执行的请求。

只要有一个库启用且本轮协议允许工具调用，才声明 `generate_creative_text`。
可选引擎和参数随启用库收缩；即使模型沿用旧参数请求已关闭的库，也会在解析生成内容和进入运行时之前返回 `library_disabled`，不替换成其他库。
关闭 Tracery 同时限制模型通过 `render_content` 提交 Tracery 预览；已保存消息的显示及用户手动预览不受此工具开关影响。

## 分层查询

四类接口继续为 `get_image_capabilities`、`get_text_capabilities`、`get_entertainment_capabilities` 和 `get_other_capabilities`。
空参数只返回小目录。`section=tools/renderers` 按页列举，默认 6 项、最大 12 项，使用 `next_offset` 继续。
`tool` 返回参数名索引，配合 `parameter` 读取单个字段；明确设置 `section=parameters` 或 `section=usage` 才展开对应 Schema 或用法。
`renderer` 获取一个格式；`library` 的参数、规则、展示约定通过 `section` 分开获取。
“其他”通过 `feature` 选择单个功能，`details=true` 只展开这一项。

字体使用 `get_font_parameters(id=具体ID)`；图片模型使用 `get_image_generation_parameters(group=组名或parameter=字段)`，两者的空请求均是精简索引。
`list_renderers` 同样分页。查询不执行生成、搜索、朗读或修改设置，也不替代实际工具审批。
分类按真实工具注册与当前配置决定，不凭工具名片段推断权限；缺少用途说明的第三方工具提示先查 Schema。
完整调用格式和后台图片任务见[分层查询与后台图片](scoped-discovery-and-background-images-20261206.md)。

## 娱乐工具的 JSON 契约

参数资料与真实工具声明由同一个构造函数产生。顺序为 **工具名称 → 工具说明 → 库及其说明 → 每库参数 → 其他规则**。
不再把精简 JSON 自动注入系统提示。分类目录只列出库与可用状态；模型选择 `library` 后按 `section=parameters/rules/presentation` 获取对应部分，或选择 `tool` 后按字段或分区查询。

以下为按需查询工具用法时、仅启用 langgen 的精简结构示例：

```json
{
  "tool": "generate_creative_text",
  "description": "Generate offline fictional names, words or stories with enabled libraries.",
  "libraries": {
    "langgen": {
      "description": "Build a seeded fictional language and generate words, names or short phrases; not factual translation.",
      "version": "0.7.1",
      "parameters": {
        "description": "Parameter names for langgen; query get_entertainment_capabilities with library=langgen for full descriptions and constraints.",
        "required": ["engine", "seed", "purpose"],
        "optional": ["presentation", "count", "mode", "keys", "history"]
      }
    }
  },
  "other": {
    "discovery_tool": "get_entertainment_capabilities",
    "offline": true
  }
}
```

显式选择参数分区时，`parameters` 包含 `type`、`description`、`properties`、`required` 和 `additionalProperties`。
工具、库、参数、数组元素和历史操作字段都有用途说明；精简契约保留说明和完整查询入口。
`engine`、文化、名称类别和模式具有明确枚举；长度、数量、默认值及条件要求分别说明。
Tracery 的 `grammar` 是必填；Lexiconlang 的 `kind=word` 要求 `meanings`，其他类别不得携带该字段。
langgen 续接仍要求相同种子和有序历史。各库的共享参数与专属参数不会互相混用。

实际执行参数保持原有的平铺 JSON，模型不应把说明契约整体当作调用参数：

```json
{"engine":"langgen","seed":"world.1","purpose":"小镇名称","count":3,"mode":"word"}
```

契约中的 `other` 还包含输出预算、回退要求、原生折叠候选格式和点击发送行为。
关闭的库不提供参数契约；全部关闭时移除生成工具，并报告娱乐生成未启用。
固定版本与补丁范围见[文字生成](creative-text-in-chat.md)和[Lexiconlang](lexiconlang-integration.md)。

## 按需参数与历史（2026-12-06）

除 TTS 外，渲染、字体、娱乐库、技能目录、工作区和搜索能力的固定说明不再自动追加到系统提示。
四类接口均接受可选 `tool`：默认仅返回用途与参数名，显式选择分区或字段后才展开具体资料，不执行实际工具，
不读取审批状态来绕过权限。查询接口也可通过自己的 `tool` 名检查其当前 Schema。`tool`、`renderer`、`library`、`feature` 互斥；参数字段与分区只对对应选择器生效。
目录查询不再返回所有字体或所有娱乐库的详细 Schema；使用 `renderer=inline_font`、具体 `renderer` 或 `library` 展开。

技能用 `use_skill({})` 查询启用目录，再提供 `name` 加载正文；只提供 `path` 会被拒绝。
工作区用 `get_workspace_context({})` 获取当前目录、Rootfs/SAF 使用规则；实际权限仍由执行工具检查。

发送和断线续作只处理请求副本，**不自动执行历史能力查询**。
当前用户回合主动查询的结果保留；下一用户回合把旧目录替换为简短的 `historical_not_current` 标记，
模型需要重新查询具体参数。技能目录同样处理，已经加载的技能正文继续保留。
待审批调用、已有生成结果、工具调用 ID、元数据和数据库历史不变。
旧 `get_session_capabilities` 不再注册，历史输出失效后由现有分类工具提供当前信息。

TTS 的模型专属 JSON 契约仍自动注入。用户配置的系统提示、世界书、实际记忆、摘要与检索内容继续按原规则处理。
协议要求的工具声明仍随请求发送；本轮减少的是重复系统资料和历史目录，不删除调用所需的工具定义。
完整范围及验证见[按需参数链路](on-demand-tool-discovery-20261206.md)。

## 验证

第一轮已在隔离源码中编译包含本地工具设置页的 Release 生产代码，并临时启用 Release 单元测试组件。
**10 类、83 项定向 JVM 回归全部通过，0 失败、0 错误、0 跳过**，覆盖：

- 旧助手配置与备份兼容、独立设置保存、全部八种开关组合。
- 参数枚举与专属字段过滤、JSON 契约顺序、必填/可选规则、禁用后先拦截再进入生成运行时。
- 四类查询的字段隔离、渲染格式完整分组、格式别名、按需详情及无关回调不执行。
- 历史状态刷新、旧总览迁移、重复查询缓存、请求重建、元数据保留、失败与取消。
- 原有图片工具权限、文字生成、语言学渲染与原生候选交互的关联回归。

隔离构建的 15 个功能与测试文件摘要与工作区一致，原有 Desktop/Three.js 实验改动未纳入构建。
文档内 JSON 示例、相对链接与 `git diff --check` 校验通过。
第一轮未构建新安装包、安装手机或调用真实模型供应商；不把该轮 JVM 结果当作设置页的真机触摸与视觉验证。

### 描述补齐与 USB 真机复核（2026-12-04）

补齐工具、库与嵌套参数的用途说明后，**10 类、85 项定向 JVM 回归全部通过**，
0 失败、0 错误、0 跳过；新增覆盖描述完整性、与当前工具声明的一致性及第三方空说明回退。
独立 Debug 主包和测试 APK 构建成功；隔离源码的 18 个功能与测试文件摘要均与工作区一致，
Desktop/Three.js 实验配置仍未纳入本次构建。

USB 真机为 vivo V2301A / Android 16，使用独立包
`me.rerere.rikkahub.revised.assistanttoolsqa`，**5 项仪器测试全部通过**：

- 生产设置页实际触摸三个开关、独立保存、全部关闭与单库启用、页面重建后保留状态、其他助手不变。
- 四类查询的工具说明、娱乐契约字段顺序、禁用库拦截、历史能力结果刷新且原历史不变。
- Android 原生 QuickJS 中 langgen、Tracery 和 Lexiconlang 的实际执行与可复现性。
- 原生 Markdown/GFM 折叠候选触摸、连续点击只发送一次、消息持久化及草稿和附件元数据保留。
- 流式输出、忙碌状态及普通链接不误触发候选发送。

浅色正常字号、深色 1.4 倍字号的设置页与候选截图已人工复核，三个新设置项说明可换行且开关可操作。
首次截图未完整收进最后一项说明，调整测试滚动定位后重新安装、复跑 5 项检查并复核截图；应用实现未因此改变。
测试期间未记录到该包崩溃；自动锁屏超时从 600000 ms 临时延长后已恢复原值。
测试助手和对话均为合成数据并在结束后清理，没有覆盖现有正式版或 QA 包。

证据仅保留于忽略目录 `build/assistant-tools-device-20261204/`：
`instrumentation.txt`、`result.json`、APK 校验、JSON 契约和浅深色截图；JVM XML 与源码摘要在
`build/categorized-tools-20261204/`。仪器测试结束时测试进程已退出，`meminfo` 没有有效进程快照，
本轮不据此作内存性能结论。未调用真实模型供应商，因此没有验证模型选择工具的实际准确率。
本轮未推送 GitHub 或发布安装包。

复核入口见 [Python QA 脚本](../scripts/README.md) 的 `qa_assistant_tools.py`；
脚本安装前核对独立包名、版本及主包与测试包签名，并在结束时恢复亮屏超时。
