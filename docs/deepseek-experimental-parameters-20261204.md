# DeepSeek 实验性参数（2026-12-04）

使用 AnySearch、Tavily、DeepSeek 交叉检索，并读取 DeepSeek 官方 API 参考与指南。当前明确标记 Beta 的能力包括对话前缀续写、严格工具调用，以及独立的 FIM 文本补全。本轮为它们增加助手级设置，入口为「助手设置 → DeepSeek 参数 → 实验性参数（Beta）」。

## 入口与默认行为

- 默认为普通对话，严格工具调用关闭；旧备份没有新增字段时保持这些默认值。
- Beta 选项只在精确匹配 `api.deepseek.com`、使用 OpenAI Chat Completions 协议的 DeepSeek 对话型号上启用。
- 请求期间将官方根地址、`/v1` 或 `/beta` 切换为对应 Beta 路径，不修改已保存的供应商地址。自定义 Chat 路径或其他官方路径会返回明确配置错误，不猜测路由。
- 第三方中继、Responses、Anthropic 协议及无关模型保留原请求方式，不发送本轮新增的 Beta 字段。切换回受支持的配置后仍可使用已保存的实验设置。
- 页面沿用现有 Compose 控件与 `CustomColors`。UI 指南数据库两次表单查询没有匹配条目，因此依据项目现有页面和通用表单原则实现：清楚标注适用协议、隐藏 FIM 下无效的聊天选项、就地提示参数冲突。

## 对话前缀续写（Beta）

接口为 `/beta/chat/completions`，在最后一条 assistant 消息中发送 `prefix: true`。

| 设置 | 实际行为 |
| --- | --- |
| 回复前缀 | 保留空格和换行，在完整对话上下文末尾加入一条 assistant 前缀消息 |
| 思考前缀 | 在新加入的前缀消息中设置 `reasoning_content`；关闭思考时不发送 |
| 原上下文已以 assistant 结尾 | 直接标记该消息为续写，不用配置中的前缀覆盖已有文字或思考 |
| 未完成的工具调用 | 不在工具调用与结果之间插入前缀，返回错误提示先完成工具调用 |
| 回复展示 | 对新加入的回复前缀，将它与补全文字一起显示和保存；流式解析处理跨数据包的前缀回显，避免重复。续写已有 assistant 消息时不额外添加配置前缀 |

不改写数据库中的历史消息，也不把思考前缀当作普通正文显示。

## 严格工具调用（Beta）

接口同样为 `/beta/chat/completions`，支持思考和非思考模式，严格标记位于 `tools[].function.strict`，不是请求顶层。

官方要求所有函数都启用严格模式、每个对象的属性全部 required、`additionalProperties: false`，并限定 Schema 子集。本实现：

1. 检查本轮全部函数 Schema，只在每一个都能保持原含义时整组启用。
2. 为已全部必填的对象补充 `additionalProperties: false`；支持嵌套对象、数组、enum、anyOf 与本地定义引用。
3. 保留原工具描述、属性名和数值约束，不修改原始工具对象。
4. 遇到可选字段、任意键对象、不支持的约束或类型、无法解析的本地引用等，整组回退为普通工具调用。不会把 ask_user 的可选字段强行设为必填，也不会默默删除原约束。
5. 不执行自动重试，不因服务端错误额外产生一次调用。

请求诊断增加实际启用 strict 的函数数量，可与工具总数对照；不会将 Schema 内容写入普通系统诊断。既有需用户主动开启的请求日志仍按原机制处理。

## FIM 中间补全（Beta）

使用 `/beta/completions`，与聊天接口分开编码和解析。本轮依官方当前 API 型号表，仅开放 `deepseek-flash`、`deepseek-v4-pro` 的能力识别；请求仍保留用户填入的 model ID。

| 参数 | 设置与限制 |
| --- | --- |
| `prompt` | 使用最新用户消息中的纯文字；不携带系统提示、历史、工具或媒体内容。非文字消息会报出明确错误 |
| `suffix` | 可选后缀，保留空格与换行 |
| `echo` | 是否同时返回 prompt；不能与 suffix、logprobs 一起使用 |
| `logprobs` | 独立可选整数 0–20；与普通聊天的布尔 logprobs 分开保存 |
| `stop` | 复用停止序列，最多 16 项 |
| `temperature` / `top_p` / `max_tokens` | 复用基础设置；按当前接口校验数值与类型，temperature 为 0–2，top_p 为 (0, 1] |

自定义 JSON 合并后再次校验，剔除不属于 FIM 的聊天字段，并保证 model、stream 与当前请求和传输方式一致。参数冲突在发出请求前报错。

普通响应读取 `choices[].text`；SSE 响应同样读取 `choices[].text`，复用现有的请求认证、错误处理、取消逻辑与流事件处理器。保留结束原因、Token 用量和缓存读取用量。发生断流续写时，将已生成的纯文字追加到原 prompt，并在该次续写关闭 echo，避免丢失已生成部分或重复显示 prompt。

早期 2024 年公告中的「8K max_tokens Beta」不作为当前型号的容量依据。FIM 未沿用陈旧的固定 4K/8K 输出限制；服务端仍可按模型实际容量拒绝过大的输出预算。

## 官方来源

- [对话前缀续写 Beta](https://api-docs.deepseek.com/guides/chat_prefix_completion/)
- [工具调用及严格 Schema Beta](https://api-docs.deepseek.com/guides/tool_calls/#strict-mode-beta)
- [Chat Completions 参数参考](https://api-docs.deepseek.com/api/create-chat-completion/)
- [FIM 指南](https://api-docs.deepseek.com/guides/fim_completion/)
- [FIM 接口参考](https://api-docs.deepseek.com/api/create-completion)
- [Responses 兼容范围](https://api-docs.deepseek.com/guides/responses_api/)
- [联网工具与续写限制](https://api-docs.deepseek.com/guides/web_tools/)

## 验证

测试使用合成请求及本地 HTTP/SSE 响应夹具，不调用付费模型。

- AI Debug 单元测试 **599 项通过**，其中新增 **16 项**实验功能回归，覆盖 Beta 路由、前缀与思考、严格 Schema 的启用和整组回退、FIM 参数、普通与流式响应、断流续写、429 错误，以及其他供应商数组内容的兼容性。
- 应用 Release 相关筛选测试 **20 项通过**，包含新增设置的序列化及旧备份默认值验证；合计 **619 项**，没有失败或跳过。
- AI 与应用的 Release Kotlin/Java 编译通过，参数页复用已有外观控件；未执行真机界面验证或真实供应商调用，未构建安装包、推送或发布。
- 隔离源码与工作区 **51 个**改动或新增源文件、测试和资源逐字节一致；`git diff --check` 通过。
- 使用统一构建资源、单工作进程、Kotlin in-process，Gradle 堆 1,280 MiB，测试堆 384 MiB；每次构建前通过内存预算检查，未执行全仓 Lint。

本机最终回归输出位于忽略目录 `build/categorized-tools-20261204/source/build/reports/qa-build/20261204-194449/`。XML 结果位于隔离源码的 `ai/build/test-results/testDebugUnitTest/` 与 `app/build/test-results/testReleaseUnitTest/`。
