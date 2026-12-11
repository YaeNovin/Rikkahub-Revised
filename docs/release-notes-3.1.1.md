更新内容:

- 修复云母、亚克力菜单、多层浮层及全屏预览的背景显示；生成结果和相册图片的详情菜单正确显示当前图片背景。
- 改善引号内文字的背景配色，支持同一文字内部渐变、随滑动平顺变色，并减少细碎纹理干扰；常规设置新增高亮总开关及纯色／渐变色选择。
- Gemini 通过 Sub2API 的两种 OpenAI 对话方式均可上传音频，支持保留兼容文件的原始格式及按需预处理；预处理开关移至常规设置，保留已有开启状态。
- 搜索设置新增 Tavily、DeepSeek、Linkup、Firecrawl、博查的余额或额度查询，区分金额、币种与服务额度；余额日志按供应商地址分组，36 小时后自动清理。修复非 OpenAI 配置在聊天、图片生成模型选择页中的余额显示，并修正应用请求标识。
- 改善停止工具审批后继续对话的稳定性，确保前一项写入清理完成后再处理后续操作。

Updates:

- Fixed backgrounds in mica and acrylic menus, layered overlays, and fullscreen previews; image-details menus now show the current generated or gallery image as their background.
- Improved background-aware quote colors with gradients within individual characters, smooth changes while scrolling, and less fine-texture interference; added a master switch and solid/gradient selection in General settings.
- Added Gemini audio uploads through both OpenAI conversation modes on Sub2API, preserving supported original formats with optional preprocessing; moved preprocessing to General settings while preserving enabled legacy preferences.
- Added balance or credit queries for Tavily, DeepSeek, Linkup, Firecrawl, and Bocha, keeping amounts, currencies, and service credits distinct; grouped balance logs by provider address with automatic cleanup after 36 hours. Fixed missing balances for non-OpenAI configurations in chat and image-generation model selectors, and corrected the app's request identity.
- Improved conversation stability after stopping tool approvals, ensuring earlier writes finish cleanup before subsequent operations proceed.
