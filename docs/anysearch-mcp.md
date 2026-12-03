# AnySearch 内置 MCP

更新：2026-12-03。

## 使用入口

设置 → MCP 服务 → **添加 AnySearch（内置 MCP）**。使用官方托管地址
`https://api.anysearch.com/mcp` 和 Streamable HTTP，复用应用的 MCP SDK、重连、工具发现、工具开关与审批。
搜索服务页保留跳转提示，不再提供 AnySearch REST 搜索类型。

API 密钥可选。留空时不发送 `Authorization`；填写单个密钥时发送
`Authorization: Bearer …`。连接带 `X-Anysearch-Client: mcp/1.0.0`。
保存配置后，需要在聊天或助手的 MCP 选择中启用。新安装不会自动添加并连接远程服务。

不内置工具 Schema，不把 MCP 转译成原来的 REST `/search` 或 `/extract`。
实际能力以服务端的 `tools/list` 为准。已发现的搜索工具会进入本轮会话能力提示，
不会仅凭“已经添加配置”就宣称可以成功搜索。

## 旧配置迁移

- 保留旧 `type: anysearch` 的反序列化能力，支持已有设置与备份；正常设置加载、导入和更新都会转换为 MCP。
- 尽量沿用原配置 ID。与已有 MCP ID 冲突时生成确定性 ID；名称冲突时使用 `AnySearch1` 等名称。
- 原来选中 AnySearch 且使用外部搜索的助手，会绑定迁移后的 MCP，并关闭旧的外部搜索开关。
  第三方协议遗留的“内置搜索”标记同样处理，避免误用剩余搜索列表中的另一家服务。
  在此迁移中清除无法由原协议执行的遗留搜索标记，解除 MCP 绑定后也不会因此自动调用其他服务。
- 原来使用其他搜索服务的助手和现有 MCP 配置保持各自设置。
- 多密钥池转换为多个独立 MCP 配置。原来选中服务的第一个连接启用，其余连接禁用，供用户自行切换；
  原来未选中的服务只迁移为禁用配置，避免额外自动连接。
  不再进行旧 REST 的逐请求密钥轮询，也不会把多个密钥拼成一个 Bearer 值。
- 旧 `zone` / `language` 为 REST 参数，官方 MCP 未定义同名连接配置，因此不伪造映射；
  搜索参数遵循动态发现的工具 Schema。
- MCP 密钥在编辑器中掩码显示；配置日志屏蔽请求头值，Web 配置接口继续将请求头视为只写字段。

## 验证边界

本机检查覆盖匿名/密钥请求头、旧设置及备份迁移、重复执行、ID/名称冲突、
多密钥、搜索回退、会话能力、Web 模板及密钥屏蔽。
本地 HTTP fixture 使用生产所用的 Kotlin MCP SDK，验证初始化、工具发现、Schema 和工具调用。

2026-12-03 对官方端点完成了**免密 initialize / tools/list**，协议为 `2025-11-25`，
发现 `batch_search`、`extract`、`get_sub_domains`、`score`、`search`，全部带输入 Schema。
此次在线检查没有执行搜索；fixture 中的密钥认证使用合成值，不代表实测了某个付费账户的额度。
本轮不包含手机安装验证。

## 官方资料

经 AnySearch、Tavily 交叉检索并读取原文：

- [官方 MCP 安装文档](https://www.anysearch.com/docs/mcp-install.md)
- [官方 MCP 服务仓库](https://github.com/anysearch-ai/anysearch-mcp-server)
