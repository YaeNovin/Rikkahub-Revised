# 上游 2.5.6 选择性集成与设置调整

日期：2026-12-10。来源固定为上游 `447bb7e89710d31f1204d7a2973baa19fdbd5b28`（2.5.6），基于[此前源码比对](upstream-2.5.6-comparison-20261210.md)按模块适配。本轮不发布、不推送、不递增版本，也不把整个上游范围标成已集成。

## 已适配的上游修复

| 范围 | 实现与本地保留项 | 上游依据 |
| --- | --- | --- |
| 请求兼容 | Chat Completions 跳过空的 choices/delta/tool_calls 等可选结构；空 error 不视为错误；保留 FIM 与前缀处理。tool 结果不再发送 name。Responses 加密推理不重复回传明文，按 call_id、item_id、output_index 关联流事件，冲突时停止，避免并行工具串线 | [请求兼容提交及来源索引](upstream-2.5.6-commit-index-20261210.json) |
| 设置可靠性 | 主设置和 Web 设置遇到临时 IO 有限重试，失败不发布空默认配置；设置写入成功后再发布状态；损坏设置保留原始文件后恢复。启动恢复与日常设置共用同一个 DataStore 实例 | [70b382f5](https://github.com/rikkahub/rikkahub/commit/70b382f531bb1d8f60a670536f2c9f4f2c56ab5a) |
| 数据库备份 | S3/WebDAV 改用 VACUUM INTO 一致快照，不再分别复制活动数据库/WAL/SHM。恢复先暂存、校验旧格式 WAL、数据库完整性和 Room 迁移，再在下次启动前安装；恢复日志支持继续与回滚。保留本地大行窗口、FTS、全部迁移，以及工作区/图片/字体/附件/密钥的备份范围 | [540b9dfa](https://github.com/rikkahub/rikkahub/commit/540b9dfaf238d66b71f3b4de58a032f1a72028ff) |
| 审批与会话 | 已执行工具不再视为待审批；连续审批串行执行，等待前一次保存完成。停止会取消整个审批队列，新回合等待清理结束；保留用户消息独立落盘和生图任务管理 | [55506496](https://github.com/rikkahub/rikkahub/commit/5550649666bbed65716ab0ad128cabd492456fda) |
| 应用合成消息 | 提示词注入消息携带非持久化 isSynthetic，跳过用户消息模板与时间提醒；不额外制造用户回合 | [942d0d28](https://github.com/rikkahub/rikkahub/commit/942d0d28b8431bcf315142c0200388cf9d6234e3) |
| MCP Schema | 展开本地 refs/defs，保持 enum/default/examples 等字面数据，限制大小、深度和展开次数，循环引用保留类型；未知引用按上游回退为无类型约束，不发出悬空引用。普通 MCP 与 AnySearch 均过滤空请求头名称 | [cf79246b](https://github.com/rikkahub/rikkahub/commit/cf79246bf4209c2abc6ed9402b655a2bbe0e256c)、[8b696c0c](https://github.com/rikkahub/rikkahub/commit/8b696c0cfc301754689c0bb04e965fe60af6277c) |
| MCP OAuth | 引入独立 oauth 模块、protected-resource/授权服务器发现、loopback 回调、临时前台服务、PKCE/state、超时和取消；保留已存令牌，客户端注册仅在 redirectUri 匹配时复用，必要时重新注册。取消不会被普通错误回退吞掉 | [7a53065a](https://github.com/rikkahub/rikkahub/commit/7a53065a858c6b87ac441c88e9d1b915c63dc496) |
| 独立稳定性修复 | think 标签仅匹配起始位置；分支继承文件夹；纯附件不带空 Text；Shell 无输入时关闭 stdin；SAF 缺失文件不返回虚假条目；导出文本截断旧文件；大文本编辑不进入 saved state；收藏移除/撤销等待持久化；JavaScript 上下文和 fetch 响应在 finally/use 释放 | 见[比对清单](upstream-2.5.6-comparison-20261210.md)对应来源 |

未替换整个 ChatService、DI、渲染器和模型注册表。本地已有 GenerationKeepAlive，继续复用；此前比对文档中“本地没有聊天前台服务”的判断不准确，已更正。

## 日志与入口

- 所有非模型请求归入“其他请求”，包括搜索、抓取、MCP、模型列表、余额、普通 HTTP。模型推理/生成/Embedding 继续保留供应商与模型分组。
- GitHub 与 githubusercontent 官方域名的请求单独归为 GitHub；相似域名不会误归类。原始 URL、正文、时间与错误仍保留在条目中，只改变列表分组。
- 检查更新移动至“设置 → 关于”，按点击检查，显示检查中、已是最新和错误状态；保留更新暂停设置及 Play Store 分发限制。移除设置中的赞助和使用文档入口。
- AnySearch 始终显示为固定内置 MCP 项，移除专用添加入口；可开关、绑定助手并填写可选 API key，默认关闭。旧配置自动迁移固定 ID，保留密钥、工具开关及助手绑定；旧多密钥的额外配置仍保留，避免丢失用户配置。固定项的地址与传输类型不能通过导入或 Web 修改指向其他服务。

## Gemini 搜索与缓存

依据 [Google 缓存文档](https://ai.google.dev/gemini-api/docs/caching)，稳定请求前缀有利于隐式缓存；隐式缓存仍是服务端的尽力而为机制。

本轮移除 search_web 描述中每天变化的日期，统一工具排序，递归稳定参数对象键顺序，并在 Google 协议出口固定函数声明顺序。相同有序搜索结果采用稳定引用 ID；已经保存的历史结果、旧引用 ID 和工具调用元数据不重写，不自动重新执行历史搜索。新搜索仍获取当次结果，不以过期数据换取缓存。

时间提醒继续使用每条真实消息的发送时刻；应用合成消息不参与时间间隔计算，也不再次套用用户模板。工具按需发现、旧目录摘要收缩、真实上下文压缩和模型/供应商切换的隔离策略仍保留：这些主动改变历史前缀的操作可以导致一次缓存失配，不应承诺 100% 命中。账号/路由/模型版本变化、最小缓存长度、过期淘汰和网关统计遗漏仍需供应商侧对照。

## 明确保留的后续批次

- MCP SDK 暂保留已使用的官方 `io.modelcontextprotocol:kotlin-sdk:0.15.0`；本轮 Schema/OAuth 不依赖 fork API。上游 `0.15.0-rikka.2` 是不同坐标/transport 实现，不能把这轮编译通过写成已验证该 fork。
- QuickJS 保留现有 3.2.3，仅先修资源释放；整体迁往 quickjs-kt 需要 common/search/app 同步改造及取消/同步与 await 回归。
- 不捆绑发送队列、整套 UI、供应商级请求头、Responses 自定义路径或新语音模式；各自仍按原比对清单开展。
- OAuth JVM 回调测试和本机协议夹具不等于实际远程服务授权成功；Gemini 请求前缀测试不等于真实供应商缓存命中率测试。

## 验证

测试包与数据库均使用独立 Debug 目标或唯一 fixture，不覆盖正式应用数据。最终整合 Debug 主包与自动化测试包构建成功，未构建正式版。

| 验证 | 结果 |
| --- | --- |
| AI 单元测试 | 671 项通过，覆盖空流结构、加密推理回放、并行/冲突/外层 call_id、Google 搜索续聊的完整请求前缀 |
| App 单元测试 | 1,628 项通过，包括设置 IO 重试、恢复日志、审批队列与停止、固定 AnySearch 迁移及 Web 配置保护、日志分组和搜索引用稳定性 |
| OAuth 单元测试 | 4 项通过，覆盖 PKCE/请求参数、错误 state、并行回调隔离、重复消费拒绝、超时与授权拒绝 |
| Workspace 单元测试 | 40 项通过，4 项依赖 Unix shell 的既有测试在 Windows 上按原有假设跳过 |
| USB 真机备份验证 | vivo V2301A / Android 16；4 项通过：提交到 WAL 的快照及旧 WAL 导入、并发事务快照、Room/FTS 校验、恢复失败回滚 |
| USB 真机工作区验证 | 2 项通过：无输入时立即关闭 stdin 并正常结束；有输入时写完再关闭，输出完整 |
| 手工界面检查 | 更新入口在关于页，设置中不再显示赞助/使用文档；AnySearch 固定项、可选密钥、不可编辑的身份信息正常；透明外观下旧删除背景已去除 |
| 完整 Debug Lint | 未通过：1,742 Error、495 Warning、8 Hint。生产范围 1,733 项与 `.20` Release 报告按 ID、完整消息和相对文件逐项比较，无新增或消失；另 9 项来自未修改的两个 Debug 诊断页面。没有新增 baseline 或禁用检查 |
| OAuth 独立 Lint | 通过，0 Error、3 Warning；警告为已有平台判断和依赖版本目录建议 |

单元测试合计 2,343 项通过，4 项跳过，无失败；设备自动化合计 6 项通过。最终固定 AnySearch 的透明外观也已在重新安装的主包上复核。

本机原始证据位于忽略目录 `build/upstream-review-20261210/`：`final-validation-8.log`、`unit-test-counts.json`、`final-validation-7.log`、`lint-comparison.json`、`oauth-lint.log`、`final-device-build.log`、`device-backup-tests-final.log`、`device-stdin-tests.log` 与界面截图。原始日志、截图、数据库和重复上游源码不进入公开文档目录。
