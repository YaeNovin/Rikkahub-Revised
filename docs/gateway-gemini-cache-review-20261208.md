# One API、Bifrost 与 Gemini 网关缓存审阅

核对时间：2026-12-07 至 2026-12-08。本轮通过 AnySearch、Tavily、DeepSeek 交叉检索，并阅读 Google 官方文档和固定版本源码。本文补充 [Sub2API / New API 首轮审阅](gateway-balance-gemini-review-20261207.md)，属于讨论与实施方向，没有修改生产代码，也未调用付费模型。

后续已实施的客户端范围见 [Sub2API 网关适配](sub2api-gateway.md)；下文保留审阅当时的事实和未实施的服务端方向。

## 1. 核对范围

| 项目 | 基线 | 固定提交 |
| --- | --- | --- |
| One API 官方发行 | `v0.6.10` | `3915ce9814b8261a1ab13ed93adec58b463cd75c` |
| One API 官方 main，补查发行后的改动 | 本轮查询的主干快照 | `8df4a2670b98266bd287c698243fff327d9748cf` |
| Bifrost 社区 HTTP transport | `transports/v2.8.0` | `310ffd6e4a27231083399c5f206b5ef8265f95e4` |
| New API | `v1.0.0-rc.52` | `04dfcbb7128982d78b63a2ecb15f6d20c7305f44` |
| Sub2API | `v0.2.28` | `aa5d53fe81509314f371d53e3b3aa6495ac88b00` |

One API 指 `songquanpeng/one-api`，Bifrost 指 `maximhq/bifrost`。不同分叉、插件、渠道类型及企业部署可能改变结论。Bifrost 的管理 API、企业访问配置和社区推理能力也不能混为一谈。

## 2. 先区分“缓存”的含义

| 类型 | 实际复用什么 | 是否仍调用模型 | 是否能证明 Gemini token 折扣 |
| --- | --- | --- | --- |
| 应用本地编码、解析缓存 | Base64、图片或文档解析结果 | 是 | 不能 |
| Files 资源复用 | 已上传媒体的 URI / 文件 ID | 是 | 不能，只能减少重复传输 |
| Gemini 隐式上下文缓存 | 稳定提示前缀 | 是 | 看上游返回的 cached tokens |
| Gemini 显式缓存 | 创建后带 TTL 的 `cachedContents` 资源 | 是 | 看资源引用及 cached tokens；另有存储费用 |
| Responses 历史状态 | `previous_response_id` 对应的历史 | 是 | 不能；重放的历史仍可能正常计费 |
| Bifrost 响应缓存 | 以前生成的整条回答，精确或语义匹配 | 命中时不调用该次上游生成 | 不能；与供应商的前缀缓存是不同路径 |

因此，“没有 cache creation 字段”“开了缓存开关”“文件只上传一次”“返回了 cache_hit”均不足以单独判断 Gemini 的上下文缓存。

## 3. One API：余额、协议与缓存

### 余额

审阅发行版仍使用推理密钥访问以下 OpenAI Billing 兼容接口：[O1]

```text
GET /dashboard/billing/subscription
GET /dashboard/billing/usage
```

也有带 `/v1` 的别名。`hard_limit_usd` 是授予总量，`total_usage` 是已用展示值乘 100；还受 `DisplayTokenStatEnabled`、`DisplayInCurrencyEnabled`、`QuotaPerUnit` 等站点配置影响。不限额密钥使用大数哨兵值，HTTP 200 也可能包含 `error`。

仅在单位和作用域一致、且不是哨兵值时，才能用 `hard_limit_usd - total_usage / 100` 推算剩余。原始钱包、当前密钥预算不能合并成一个不加说明的“余额”。本轮没有在官方审阅版本确认 New API 新增的 `/api/usage/token/`，不能因两者有继承关系就直接复用该预设。

发行版账户级分支还存在 `GetUserQuota` 后仅在 `err != nil` 时读取已用量的代码；这使旧 Billing 口径更值得谨慎处理。该分支不是应用端可通过单字段提取可靠修复的能力。

### Gemini 的 OpenAI 转换

审阅的 Gemini 原生适配器主要支持文字、图片和函数声明，没有完整的 `input_audio / input_video`、Google Search、URL Context、原生代码执行及缓存资源映射。[O2]

- 发行版把 system 改成 user，并加入 `Okay` 模型消息。补查 main 后，部分模型已能使用独立 `system_instruction`，但没有因此补齐其他现代能力。
- 审阅适配器没有 Responses 实现；核心 `/files` 路由为未实现。[O3]
- 站点若将渠道设为 OpenAI 原样转发，实际能力取决于下一级网关；那是另一条路径，不能用本段原生 Gemini 适配器的结论概括。

### 已确认的“缓存看不见”原因

One API 的 Gemini 响应结构和处理没有读取 `usageMetadata.cachedContentTokenCount`。非流式重新估算 prompt / completion，流式也用输出文本估算 usage，没有保留缓存细分。[O2]

由此可以确定：**即使 Google 上游已经隐式命中，这条转换链路也不能向客户端准确报告缓存读取量。** 不能据客户端或该转换后的零值反推上游没有缓存；网关计费是否传递折扣还需核对部署版本与账单代码。

对本项目而言，One API 应作为独立的兼容基线，使用“缓存用量未提供”的状态，不把缺字段默认解释成“未命中”。

## 4. Bifrost：余额、协议与两种缓存

### 自助配额查询

社区 HTTP transport 已有：[B1]

```text
GET /api/governance/virtual-keys/quota
x-bf-vk: <虚拟密钥>
```

该接口无需管理员认证；源码也允许带 `sk-bf-` 前缀的 Bearer 等形式。自定义、不带标准前缀的虚拟 key 应使用 `x-bf-vk`，不能假设当前应用硬编码 Bearer 足够。

返回包含 `budgets`、`current_usage`、重置周期、provider / model 限制及速率限制。过期虚拟 key 返回 403；停用但未过期的 key 仍可返回配额并标明 `is_active:false`。

这里查询的是**虚拟密钥治理预算**，不是 Google 账户余额。所有适用预算独立约束请求，不能把不同周期、模型、团队等预算相加。还要考虑临时 override：有效上限为 `max_limit + 有效 override_amount`，再扣当前周期 usage。[B2]

普通模型 API key、Bifrost virtual key 和管理凭据应分别处理；应用不需要为查询自身配额收集管理员凭据。

### Gemini 协议与媒体

Bifrost 有 Chat / Responses 到 Gemini 的转换、GenAI 原生入口，以及 Files 和 cached-content 操作；比 One API 的审阅适配器完整。[B3]

- Chat `input_audio` 可转为带 MIME 的 `inlineData`，不要求应用先做转写。
- Chat `web_search_options` 有到 Google Search 的映射；其他服务器工具需按各入口的实际方言逐项确认。
- Chat / Responses 的 `cached_content` 扩展有明确转换，形成出站 `cachedContent`。
- 缓存用量分别映射到 Chat 的 `prompt_tokens_details.cached_tokens` 和 Responses 的 `input_tokens_details.cached_tokens`。
- 文件上传、文件资源和视频能力存在实现基础，但仍不能据此默认启用本应用专为 OpenRouter 编写的所有媒体字段。具体容器、wire format、大小和资源绑定必须联调。
- 文档中的部分说明与示例较旧，涉及 Gemini 4 缓存支持范围时以 Google 当前官方说明为准。

### Prompt cache auto-inject 对 Gemini 不生效

Bifrost 的 `prompt_cache.auto_inject` 是为接受缓存标记的模型增加断点。官方文档明确 Gemini 不接受这种逐块标记，注入为 no-op。[B4]

因此：

1. 开启 auto-inject 不会自动为 Gemini 创建 `cachedContents`。
2. 关闭 auto-inject 也不会关闭 Google 默认的隐式缓存。
3. 对支持显式缓存的 Gemini 模型，需要真正创建资源、管理 TTL 并在请求中引用。
4. 对 Google 当前不支持显式缓存的 Gemini 4，网关即使实现 cached-content API，也不能让模型凭空支持。

### 响应缓存不是 Gemini 缓存

Bifrost semantic-cache 插件支持 direct 精确匹配及 semantic 语义匹配，命中后直接回放结果。通常需要 `x-bf-cache-key` 或站点配置的 `default_cache_key`，工具调用响应默认不缓存。[B5]

判断应读独立的 `cache_debug` / `x-bifrost-cache-hit`，不能用它代替 Gemini 的 cached tokens。默认未配置响应缓存也不妨碍 Gemini 上游隐式缓存。

联调 Gemini 时要排除这一插件的命中，否则可能测到回放的旧 usage。注意 `x-bf-cache-no-store:true` 只禁止写入，仍可能读取旧响应，不能作为“彻底绕过缓存”的测试条件。需由站点明确禁用该路径或使用确认隔离且不会命中的测试分区。

## 5. Google 官方缓存边界

以下按本轮读取的 `generateContent` 缓存文档；不把 Interactions 的历史状态机制带入本轮结论。[G1]

| 模型范围 | 隐式缓存 | 显式缓存 |
| --- | --- | --- |
| Gemini 2.5 | 默认启用；官方说明的隐式门槛为 2,048 input tokens | 支持范围、显式门槛与配额按具体型号检查 |
| 官方表列的 Gemini 3.8 Flash、3.6 Flash、3.1 Pro Preview | 默认启用；4,096 input tokens | 可在支持的模型上使用 GenerateContent 显式缓存 |
| Gemini 4 Neon / Carbon / Hydrogen / Argon | 默认启用；4,096 input tokens | 官方明确不支持，只有隐式缓存 |

这些数字不能简单套用到第三方任意模型别名、历史退役型号或其他 Google 产品。

### 隐式缓存没有稳定命中保证

- 缓存按 Google 项目隔离，内存保留为 best effort，最长可达 24 小时，但可能因容量、请求路由提前驱逐。
- Gemini 4 还可能使用加密持久缓存；这不改变其隐式、非保证命中的性质。
- 不是换一次 API key 就必然换缓存：**同项目的多个 key 与跨项目账号池不同**。需要追踪实际项目、模型、区域和上游通道，而不是只看客户端 key。
- 定时发送保活、重复“预热”均不能保证保留，可能增加正常费用。

### Gemini 4 的序列化前缀

官方说明 GenerateContent 的顺序大致为：模型配置及内置服务器工具 → 工具/函数声明 → system instruction → 历史与当前 contents。[G1]

这意味着即使用户文字没有变化，以下情况也可能破坏前缀：thinking level 改变、工具增删或换序、system 中动态时间/检索结果变化、旧消息重新格式化、历史图片被替换、签名或附件列表改变。改变工具还会影响其后的 system 与历史复用。

应比较模型实际接收到的结构和内容，不是比较 Android 请求日志中正文是否相同，也不能笼统认定 HTTP JSON 的空白变化都会导致 miss。

### 有命中却仍有普通输入是正常现象

Gemini 4 每次至少以普通输入价格处理尾部 2,050 tokens。较小增量的后续轮还会重新处理上一轮尾部窗口；不能把全部输入未达到 100% 缓存当成故障。[G1]

缓存 token 仍计入上下文窗口与对应 TPM 限制。Gemini 隐式缓存没有单独的写入附加费；不出现 Claude 风格 cache creation 字段，不表示缓存没有建立。

## 6. New API 的 Gemini 缓存补查

### 确认存在的支持

- 原生请求 DTO 有 `cachedContent` 字段；原生生成路径能保留该字段。
- 当前 Gemini 回包转换明确读取 `cachedContentTokenCount`，流式也有累积 usage 的处理；不能把所有 New API 都描述成“一律不返回缓存”。[N1]

### 已确认的两个适配缺口

1. **OpenAI → Gemini 的显式缓存字段没有对应映射。** 本轮审阅 Chat 转换适配了 `extra_body.google.thinking_config`、image 配置，但没有将 `cached_content` 填入目标 DTO；Responses 转换也未见同等赋值。客户端手填 Google 官方兼容层字段不能保证通过该转换路径生效。[N2]
2. **默认渠道亲和没有覆盖 Gemini。** 默认规则虽然总开关启用，但具体规则是 GPT Responses 的 `prompt_cache_key` 与 Claude Messages 的 `metadata.user_id`，没有 Gemini 默认项。[N3]

第一点影响显式缓存，不会自动关闭隐式缓存。第二点仅证明缺少默认 Gemini 规则：如果站点只使用一个 Google 项目，仍可能稳定命中；若多渠道连接不同项目、区域或下级网关，轮转和重试会降低局部性。已有自定义 Gemini 规则的站点不应重复添加冲突规则。

本轮核心路由未确认完整自管 `cachedContents` 生命周期；原生生成能携带资源名不等于网关已替用户完成创建、归属绑定和续期。插件或定制部署需单独核对。

## 7. Sub2API 的 Gemini 缓存补查

### 原生入口存在完整的显式缓存管理

Sub2API 的 `/v1beta/cachedContents` 不只是转发路径，而是将公开 ID 绑定到 API key、group、模型、上游账号及上游资源名。引用时会选择持有缓存的账号，避免任意切号后继续使用不可见资源。[S1]

账号限制也很明确：符合条件的 AI Studio API-key 账号、自定义地址但明确声明支持的账号，以及合适的 Vertex service-account 账号；不是所有 OAuth / Code Assist 账号都可创建。Google 项目和 Vertex 位置等资源约束也必须满足。Gemini 4 官方不支持显式缓存的限制仍然适用。

### 粘性路由可被动态前缀影响

原生内容会话种子包含客户端 key ID、模型、tools、system instruction 和第一条 user parts；后续单纯追加内容可以保持种子稳定，但修改 tools / system / 首条 user 会改变种子。[S2]

于是动态 system 可产生两层影响：一是破坏 Google 提示前缀，二是改变内容派生的路由身份，可能再选不同账号。后者是否真的跨 Google 项目，取决于账号池部署。

原生 handler 还包含摘要匹配等回退；OpenAI 入口也有显式标识、内容派生种子等多条路径，不能把某个兜底 hash 算法直接视为所有请求行为。有效账号被限流、禁用或切换时，粘性也不能强制保留到不可用账号。源码包含切号清理 thought signature 的处理，这既保障请求有效，也意味着出站历史可能发生变化。[S2]

### Usage 与响应状态

Sub2API 当前读取 Google cached tokens，并在转为 Anthropic usage 时使用：普通输入 = `max(promptTokenCount - cachedContentTokenCount, 0)`；缓存读取单列。随后转 OpenAI 时还要核对累计、缓存细分字段和最终 usage 包是否完整。[S3]

该口径不能直接拿来与另一页面的“总输入”比较。Google 的 prompt 总量已包含缓存量，再把两者相加会重复计算。

`previous_response_id` 的历史存储、1 小时级粘性会话、Google 隐式缓存和 `cachedContents` TTL 是不同期限。不能把某个网关 Redis 会话仍存在当作 Google 缓存仍存在；本应用目前 Responses 默认 `store:false` 也不意味着隐式缓存被关闭。

## 8. 根因判断清单

| 现象 / 条件 | 可以确认的机制 | 还需什么证据 |
| --- | --- | --- |
| One API Gemini 适配器没有 cached usage | 缓存观测字段丢失，不能准确报告命中 | 上游原始 usage，确认是否真实命中及折扣传递 |
| New API OpenAI 请求携带 cached_content 但无效果 | 审阅转换函数没有显式资源映射 | 站点实际通道、参数覆写与出站 body |
| Bifrost auto-inject 开启，Gemini 仍无变化 | 该标记对 Gemini 为 no-op | 是否原本就隐式命中；是否创建了支持型号的资源 |
| Gemini 4 尝试创建显式缓存 | 官方模型能力不支持 | 无需用重试或额外开关绕过 |
| New API 多 Google 项目轮转 | 默认没有 Gemini 亲和规则，存在局部性丢失风险 | 每轮 channel / key / Google project / region |
| Sub2API 动态 system / tools | 可同时改变缓存前缀与原生内容路由种子 | 每轮种子来源、选中账号与出站前缀差异 |
| 稳定部分不足模型门槛 | 长对话总量大，也不一定有足够长稳定前缀 | token 级公共前缀，具体模型与官方门槛 |
| 有 cached tokens 但未全覆盖 | 可能是正常尾部重处理及新内容 | Gemini 4 增量规模、原始 usage，不能只看比例 |
| 流式中断后统计为零 | 可能没有收到最终 usage，不能当已证实 miss | 完整 SSE 结束状态、网关上游 usage 与账单 |
| Bifrost cache_hit 为真 | 可能是整条响应回放，未进行本次生成 | 独立的响应缓存标志与真实上游请求 ID |

可以确认上述代码及协议层原因，但尚不能把此前约 30% 的实测归结为某一个原因：本轮没有用户站点的出站 payload、实际 Google 项目或逐请求原始 usage。

同一供应商、同一模型名，CLI 与应用仍可能使用不同 API、系统指令、工具目录、签名回放、模型映射或上游账号。CLI 的稳定缓存证明该服务存在可缓存的调用路径，不能单凭此证明网关和客户端的其余路径等价。

## 9. 本项目最值得做的改进

1. **区分未上报和已上报零。** 当前 Google / OpenAI usage 读取路径会将缺字段收敛为零。后续可增加 `reported / unavailable / incomplete` 来源状态，保留协议字段、流结束状态及网关请求 ID；Gemini cache creation 不作为必需字段。
2. **记录请求前缀诊断。** 分别记录 model config、tools、system、历史 part 的内容哈希与数量，标出首个变化位置；不在普通日志中写入凭据、Base64 和附件全文。网关管理侧还需提供路由及上游项目的脱敏标识。
3. **保持稳定规则，后置动态内容。** 继续保留按需工具查询；确认工具声明顺序稳定。动态占位符、记忆、RAG、工作区状态和滚动摘要会改变历史，按实际语义处理，不为缓存删掉必要上下文。仅当模板使用时间变量时才会出现相应变化，不能宣称应用默认每轮都注入时间。
4. **将缓存与网关能力配置关联。** Google 官方 / One API / New API / Sub2API / Bifrost 使用不同方言，分别声明显式缓存、资源归属、统计支持。Gemini 4 优先做前缀和路由治理，Gemini 3 / 2.5 再评估付费显式资源管理。
5. **会话标识只放在已验证的路由字段或头中。** 使用稳定且脱敏的会话身份帮助站点亲和；不把随机每轮 UUID 塞进 system，不伪装 CLI User-Agent，也不假设统一 `prompt_cache_key` 是 Google 原生功能。
6. **历史媒体保持身份稳定。** 旧图被占位、上传 URI 变化、跨凭据误用上传缓存都会改变或破坏内容路径。文件缓存按资源归属管理；传输复用与上下文折扣分别统计。

指标应至少同时显示：请求命中比例 `命中请求数 / 有可用统计的请求数`，和 token 命中比例 `sum(cached tokens) / sum(prompt tokens)`。未上报、流未完整结束、响应缓存回放与正常 miss 分开，不能将“30% 请求命中”解释为“30% 输入 token 复用”。

## 10. 后续可证伪的对照验证

以下为联调方案，本轮未执行付费测试：

1. 准备超过目标模型门槛的固定合成前缀，工具和配置不变，只修改末尾短问题；不要靠无用填充制造缓存以掩盖真实使用成本。
2. 对同一 Google 项目和固定模型，比较官方原生 GenerateContent、网关原生入口和网关 OpenAI 转换入口。客户端文件名与最终模型别名也记录。
3. 固定上游项目与放开账号池各做一组。未固定时，每次记录实际 channel / account / project，不能只保留网关域名。
4. 分别加入动态 system 时间、动态 tools、摘要变化、历史媒体替换，对比第一个前缀变化位置。
5. 先完整非流式，再完整流式，最后测试取消。对照 Google 原始 usage、网关转换 usage、应用最终统计和站点账单。
6. Bifrost 排除响应缓存回放；Gemini 3 / 2.5 可另做显式资源实验，Gemini 4 不做不受支持的创建实验。
7. 记录请求间隔。隐式缓存多轮观察仍是概率性结果，不能把两次都命中称为长期保证。

如果固定项目、稳定前缀的原生入口命中，而 OpenAI 入口不命中，应优先定位请求转换。若上游 usage 命中但客户端为零，应定位统计转换。如果只有账号池模式明显下降，应定位项目分流与亲和；若所有入口均存在偶发 miss，再结合阈值、尾部窗口和 Google 的非保证策略判断。

## 来源

- [G1] [Google：GenerateContent context caching](https://ai.google.dev/gemini-api/docs/caching?generate-content=true)，[通用缓存与 Gemini 4 前缀规则](https://ai.google.dev/gemini-api/docs/caching)。
- [O1] [One API：Billing](https://github.com/songquanpeng/one-api/blob/3915ce9814b8261a1ab13ed93adec58b463cd75c/controller/billing.go)、[路由](https://github.com/songquanpeng/one-api/blob/3915ce9814b8261a1ab13ed93adec58b463cd75c/router/dashboard.go)。
- [O2] [One API main：Gemini 请求和响应转换](https://github.com/songquanpeng/one-api/blob/8df4a2670b98266bd287c698243fff327d9748cf/relay/adaptor/gemini/main.go)、[DTO](https://github.com/songquanpeng/one-api/blob/8df4a2670b98266bd287c698243fff327d9748cf/relay/adaptor/gemini/model.go)、[流式 usage 估算](https://github.com/songquanpeng/one-api/blob/8df4a2670b98266bd287c698243fff327d9748cf/relay/adaptor/gemini/adaptor.go#L79)。
- [O3] [One API：推理路由](https://github.com/songquanpeng/one-api/blob/3915ce9814b8261a1ab13ed93adec58b463cd75c/router/relay.go)。
- [B1] [Bifrost 官方配额接口文档](https://docs.getbifrost.ai/api-reference/governance/get-virtual-key-quota)、[固定版实现](https://github.com/maximhq/bifrost/blob/310ffd6e4a27231083399c5f206b5ef8265f95e4/transports/bifrost-http/handlers/governance.go#L5974)。
- [B2] [Bifrost：预算及覆盖额度](https://docs.getbifrost.ai/features/governance/budget-and-limits)。
- [B3] [Bifrost Gemini 文档](https://docs.getbifrost.ai/providers/supported-providers/gemini)、[Chat 缓存参数](https://github.com/maximhq/bifrost/blob/310ffd6e4a27231083399c5f206b5ef8265f95e4/core/providers/gemini/chat.go#L105)、[Responses 缓存参数](https://github.com/maximhq/bifrost/blob/310ffd6e4a27231083399c5f206b5ef8265f95e4/core/providers/gemini/responses.go#L271)、[usage 与媒体转换](https://github.com/maximhq/bifrost/blob/310ffd6e4a27231083399c5f206b5ef8265f95e4/core/providers/gemini/utils.go)、[缓存资源操作](https://github.com/maximhq/bifrost/blob/310ffd6e4a27231083399c5f206b5ef8265f95e4/core/providers/gemini/cachedcontents.go)。
- [B4] [Bifrost：自动缓存断点](https://docs.getbifrost.ai/features/prompt-caching)。
- [B5] [Bifrost：响应缓存的匹配、开关和统计](https://docs.getbifrost.ai/features/semantic-caching)。
- [N1] [New API：Gemini usage 映射](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/gemini_chat/to_oai_chat_resp.go#L39)、[原生请求 DTO](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/dto/gemini.go#L22)。
- [N2] [New API：Chat → Gemini](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/oai_chat/to_gemini_chat_req.go)、[Responses → Gemini](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/relaykit/relayconvert/internal/oai_responses/to_gemini_chat_req.go)。
- [N3] [New API：默认渠道亲和规则](https://github.com/QuantumNous/new-api/blob/04dfcbb7128982d78b63a2ecb15f6d20c7305f44/setting/operation_setting/channel_affinity_setting.go#L117)。
- [S1] [Sub2API：缓存归属与账号能力](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_cached_content.go#L81)、[缓存引用路由](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/handler/gemini_v1beta_handler.go#L418)。
- [S2] [Sub2API：原生内容会话种子](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_session.go#L19)、[OpenAI 内容种子](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/openai_content_session_seed.go)、[切号与签名](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/handler/gemini_v1beta_handler.go#L652)。
- [S3] [Sub2API：Gemini usage 拆分](https://github.com/Wei-Shaw/sub2api/blob/aa5d53fe81509314f371d53e3b3aa6495ac88b00/backend/internal/service/gemini_messages_compat_service.go#L3242)。

搜索中的 Issue、第三方博客和自动生成 Wiki 仅用于发现线索；未将其中的未验证事故描述、分叉接口或报价当作当前发行版事实。
