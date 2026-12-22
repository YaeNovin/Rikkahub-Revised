# locale-tui

Android 语言文件翻译管理 TUI 工具。

## 功能

- 模块选择界面
- 翻译表格显示所有语言
- AI 自动翻译缺失条目
- 可由模型调用的只读翻译 MCP 工具
- 支持需要密钥或允许无密钥访问的 OpenAI 兼容端点
- Dead entry 检测和过滤
- 搜索过滤
- 编辑和删除条目

## 快捷键

| 快捷键 | 功能 |
|--------|------|
| `Enter` | 选择/编辑 |
| `t` | AI翻译缺失条目 |
| `d` | 切换Dead Entry过滤 |
| `m` | 切换Missing过滤 |
| `/` | 聚焦搜索框 |
| `Delete` | 删除条目 |
| `s` | 保存更改 |
| `r` | 刷新数据 |
| `Escape` | 返回/取消 |
| `q` | 退出 |

## 运行

```bash
cd locale-tui
uv run python src/main.py
```

## 测试 AI 连接

```bash
cd locale-tui
uv run python src/main.py test-connection
```

## 配置

编辑 `config.yml` 配置模块列表、语言列表和翻译设置。

在 `.env` 文件中配置 OpenAI API：

```
OPENAI_API_KEY=your_api_key
OPENAI_BASE_URL=https://api.openai.com/v1
```

`OPENAI_API_KEY` 可省略。官方 OpenAI 端点仍要求有效密钥；省略密钥时，`OPENAI_BASE_URL` 必须指向允许无密钥请求的 OpenAI 兼容服务。无密钥请求不会发送伪造的 Bearer token。

## 模型可调用的翻译接口

### CLI

`translate-batch` 从 JSON 文件或标准输入读取 `资源键: 原文` 对象，只返回译文 JSON，不会写入资源文件：

```powershell
'{"welcome":"Welcome"}' | uv run --directory locale-tui python src/main.py translate-batch --language values-zh-rTW
```

### MCP stdio

启动只读 MCP 服务：

```bash
uv run --directory locale-tui python src/main.py mcp-serve
```

在支持 `mcpServers` 的模型宿主中，将本机 stdio 服务加入工具配置，并把目录改成仓库中的 `locale-tui` 绝对路径：

```json
{
  "mcpServers": {
    "locale-tui": {
      "command": "uv",
      "args": [
        "run",
        "--directory",
        "D:/path/to/repo/locale-tui",
        "python",
        "src/main.py",
        "mcp-serve"
      ]
    }
  }
}
```

宿主启动该服务并发现 `translate_strings` 后，模型即可调用。目标语言必须在 `config.yml` 中配置且不能是源语言；调用受批次和字符数限制。若端点需要密钥，在宿主的本机环境配置中提供 `OPENAI_API_KEY`，不要把密钥提交到 MCP JSON。

服务提供 `translate_strings` 工具。模型需要提供已配置的目标语言代码和最多 `translation.batch_size` 条字符串；工具只返回译文，不修改文件。单条原文最多 12,000 字符，整批最多 48,000 字符。MCP 客户端应将 `mcp-serve` 配置为本机 stdio 服务器，并在其环境中按需设置 `OPENAI_BASE_URL` 与 `OPENAI_API_KEY`。不要把密钥写进仓库里的 MCP 配置。

stdio 服务支持 2026-07-28 无状态协议，也兼容 2025-11-25、2025-06-18 和 2025-03-26 的初始化握手。
