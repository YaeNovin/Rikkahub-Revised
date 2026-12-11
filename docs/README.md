# 文档索引

更新：2026-12-10。本轮准备 `3.0.0`，范围见[发行说明](release-notes-3.0.0.md)与[验证记录](release-verification-3.0.0.md)；实际公开状态以 [GitHub Releases](https://github.com/YaeNovin/Rikkahub-Revised/releases) 为准。当前实现与待办的区别见[开发状态](development-status.md)。

## 使用与开发

本轮新增参考：[引号字形范围、连续颜色与隔离实验](quote-glyph-continuity-20261211.md)、[高精度取色与库选择](quote-color-precision-20261211.md)、[浮层背景](advanced-appearance-backdrops-20261211.md)、[Nano Banana 图片参数](nano-banana-image-models.md)、[Sub2API Gemini 音频](sub2api-gemini-audio.md)、[搜索服务余额与额度查询](search-account-query-20261211.md)。

| 领域 | 主要入口 |
| --- | --- |
| 安装、构建与验证 | [构建指南](building.md)、[开发脚本](../scripts/README.md)、[项目结构](PROJECT_STRUCTURE.md)、[正式签名](RELEASE_SIGNING.md) |
| 聊天与上下文 | [聊天入口](chat-entry-improvements.md)、[上下文与记忆](context-memory-upgrade.md)、[聊天建议](chat-suggestions-upgrade.md)、[记忆提取](memory-extraction-only.md)、[记忆身份与可读性](memory-identity-and-readability.md) |
| 富文本与链接 | [渲染总览](rendering-components.md)、[原生表格](markdown-tables.md)、[引用与按需加载](citation-links-and-network-loading-20261128.md)、[链接与图片操作](chat-links-and-image-tools.md)、[图片导出](chat-image-export.md)、[HEX 与引号](chat-inline-hex-and-quote-highlights.md)、[GitHub 仓库卡片](github-repository-cards.md) |
| 语言、文学与符号 | [语言学](linguistic-rendering.md)、[文学正文与校勘](academic-prose-rendering.md)、[Emoji 与字体](symbol-typography.md)、[趣味文字规则](tracery-rendering.md)、[聊天候选与离线文字生成](creative-text-in-chat.md)、[Lexiconlang 修正与接入](lexiconlang-integration.md) |
| 字体选型与接入 | [测字总览](font-audit-overview-20261205.md)、[27 家族清单](font-audit-inventory-20261205.md)、[接入方向](font-integration-roadmap-20261205.md)、[待处理事项](font-audit-backlog-20261205.md)、[当前局部字体](local-font-styles.md)、[共享汉字的字形一致性](local-font-glyph-consistency-20261205.md) |
| 音乐与科学 | [乐谱与 PDF](music-rendering.md)、[科学数据与天文图表](astronomy-rendering.md)、[离线星图](offline-sky-rendering.md)、[图像交互与验证](renderer-interaction-review-20261201.md) |
| 图形与安全 | [WebView](webview-rendering.md)、[HTML 策略](rendering-tools-and-html-policy.md)、[数学与法阵](math-plot-and-sigil.md)、[纹样](procedural-patterns.md)、[特效预算](decorative-effects-and-performance.md)、[几何手势](geometry-background-and-gestures.md) |
| 外观 | [文字配色](text-color-modes.md)、[液态玻璃](liquid-glass.md)、[背景与输入栏](background-composer-fixes.md)、[云母与聊天控件](mica-background-and-floating-chat-controls.md)、[代码原色](highlight-original-palette-and-comments.md) |
| 模型与搜索 | [模型覆盖审阅](model-coverage-review-20261205.md)、[42 型号验证矩阵](model-coverage-matrix-20261205.json)、[模型名称识别](model-name-and-dark-text.md)、[模型协议](model-protocol-adaptation-20261118.md)、[官方供应商参数](official-provider-audit-20261118.md)、[自定义搜索](custom-search-service.md)、[Gemini 工具与豆包密钥](gemini-assistant-tools-and-doubao-keys.md)、[Sub2API 会话与余额](sub2api-gateway.md)、[NewAPI / OneAPI](newapi-oneapi-gateway.md)、[余额查询扩展](balance-query-cc-switch.md)、[工具历史恢复](tool-history-recovery.md) |
| 图片、媒体与语音 | [图片参数](lingke-image26-shared-parameters.md)、[图片接口与决策模型](image-api-decision-model-and-prompt-fixes.md)、[视频配置](video-provider-setup.md)、[Gemini Responses 音视频](gemini-responses-media.md)、[语音服务](speech-services.md)、[MiMo 音色设计现状与方向](mimo-voicedesign-review-20261207.md) |
| 工具与世界书 | [分类能力查询与娱乐开关](assistant-tool-discovery.md)、[按需工具参数](on-demand-tool-discovery-20261206.md)、[分层查询与后台图片](scoped-discovery-and-background-images-20261206.md)、[交互问答](ask-user-upgrade.md)、[只读终端](chat-terminal-preview.md)、[世界书](worldbook-guide.md)、[兼容范围](worldbook-compatibility-audit.md) |
| 日志 | [日志设计](logging-reliability.md)、[日志重构](logging-refactor-and-response-identity-20261117.md)、[系统日志展示](system-log-presentation-20261117.md)、[余额日志与客户端标识](balance-logs-and-client-identity-20261211.md) |
| Web 界面 | [连接、独立设置、供应商与图片生成](webui.md)、[剩余同步范围](webui-remaining-sync-audit-2026-10-06.md) |

<details>
<summary>带日期的审阅、路线与后续事项</summary>

以下是对应时点的代码审阅或提案，保留未完成事项；不表示当前全部功能已经实现。

- [模块总览](module-review-and-roadmap-20261115.md)：[AI](ai-module-review-and-roadmap-20261115.md)、[日志](logging-review-and-roadmap-20261115.md)、[Material3/Web](material3-web-review-and-roadmap-20261116.md)、[Common/Search](common-search-review-and-roadmap-20261116.md)、[Speech/Workspace](speech-workspace-review-and-roadmap-20261116.md)、[其他模块](remaining-modules-review-and-roadmap-20261116.md)。
- [记忆与分支机制](memory-branch-review-20261120.md)、[记忆首轮优化](memory-optimization-20261120.md)、[聊天链路](chat-stack-review-20261118.md)、[历史消息与附件上下文](conversation-request-context-audit-20261129.md)、[10 MB 图片与多图历史复核](attachment-image-context-audit-20261206.md)、[Gemini 原图与多图历史推演](gemini-original-image-hypothesis-20261206.md)、[其他供应商图片与上下文对照](provider-image-input-and-context-matrix-20261206.md)。
- [Markdown/GFM 覆盖](markdown-gfm-rendering-audit-20261120.md)、[上游同步](markdown-upstream-sync-review-20261119.md)、[渲染路线](rendering-roadmap-20261120.md)、[分学科路线](subject-rendering-roadmap-20261120.md)、[学科讨论](subject-rendering-discussion-20261129.md)。
- [长期方向](long-term-evolution-review-20261122.md)、[服务与功能目录](long-term-feature-and-service-catalog-20261122.md)、[符号与代码预览讨论](symbol-typography.md)、[命名语言与趣味文字本机验证](text-generators-evaluation-20261203.md)。
- [Sub2API / New API 余额与 Gemini 协议审阅](gateway-balance-gemini-review-20261207.md)：额度作用域、内置工具、音视频、缓存与后续适配顺序。
- [One API / Bifrost 与 Gemini 网关缓存补查](gateway-gemini-cache-review-20261208.md)：余额和配额入口、真实 miss 与统计丢失、项目分流、显式缓存及对照验证。
- [开发基线实施](development-baseline-alignment-20261119.md)、[上游组件集成](upstream-component-migration.md)、[早期 Web 链路审阅](web-access-webui-review.md)。
- [上游截至 2.5.6 的源码比对与合并批次](upstream-2.5.6-comparison-20261210.md)、[211 项提交索引](upstream-2.5.6-commit-index-20261210.json)：固定终点、已有实现、修复候选和验证边界；尚不代表已移植。
- [上游首批集成与设置调整](upstream-selected-integration-20261210.md)：请求、备份、稳定性、MCP、AnySearch 固定入口与 Gemini 搜索缓存。
- [字体测字总览](font-audit-overview-20261205.md)、[P0 与简繁中文](font-foundation-and-chinese-preparation-20261205.md)、[日语 Klee One / Hina Mincho P1](font-japanese-p1-20261205.md)、[字体待办](font-audit-backlog-20261205.md)、[中文/日语正式接入](bundled-local-fonts-20261205.md)。

</details>

- [离线占星、星座与八字](entertainment-rendering-20261205.md)、[渲染验证](entertainment-rendering-verification-20261205.md)、[固定时区规则](time-zone-rules-20261205.md)、[八字排盘复核与扩展方向](bazi-rendering-expansion-review-20261208.md)、[八字扩展候选库与本机验证](bazi-library-local-evaluation-20261208.md)、[Tyme 基础增强](bazi-foundation-20261208.md)、[非排盘资料扩展验证](bazi-knowledge-local-evaluation-20261208.md)、[参考盘面与模型自填方案](bazi-reference-model-content-roadmap-20261208.md)。

## 发行与归属

| 版本 | 资料 |
| --- | --- |
| .20 | [更新说明](release-notes-2.4.8-revised.20.md) · [验证](release-verification-2.4.8-revised.20.md) |
| .19 | [更新说明](release-notes-2.4.8-revised.19.md) · [验证](release-verification-2.4.8-revised.19.md) |
| .18 | [更新说明](release-notes-2.4.8-revised.18.md) · [验证](release-verification-2.4.8-revised.18.md) |
| .17 | [更新说明](release-notes-2.4.8-revised.17.md) · [验证](release-verification-2.4.8-revised.17.md) |
| .16 | [更新说明](release-notes-2.4.8-revised.16.md) · [验证](release-verification-2.4.8-revised.16.md) |
| .15 | [更新说明](release-notes-2.4.8-revised.15.md) · [验证](release-verification-2.4.8-revised.15.md) |
| .14 | [更新说明](release-notes-2.4.8-revised.14.md) · [验证](release-verification-2.4.8-revised.14.md) |
| .13 | [更新说明](release-notes-2.4.8-revised.13.md) · [验证](release-verification-2.4.8-revised.13.md) |
| .12 | [更新说明](release-notes-2.4.8-revised.12.md) · [验证](release-verification-2.4.8-revised.12.md) |
| .11 | [更新说明](release-notes-2.4.8-revised.11.md) · [验证](release-verification-2.4.8-revised.11.md) |
| .10 | [更新说明](release-notes-2.4.8-revised.10.md) · [验证](release-verification-2.4.8-revised.10.md) |
| .9 | [更新说明](release-notes-2.4.8-revised.9.md) · [验证](release-verification-2.4.8-revised.9.md) |
| .8 / .7 | [`.8`](release-notes-2.4.8-revised.8.md) · [`.7`](release-notes-2.4.8-revised.7.md) |

历史发行说明和验证数据按实际标签保留；已经合并的功能设计稿、旧设置页说明及阶段性测试流水归档在本机 `docs/local/document-archive-20261201/`，通过 Git 历史仍可追溯。当前链接统一指向现行指南，旧版验证中的来源链接固定为整理前的源码快照。

[完整发行列表](https://github.com/YaeNovin/Rikkahub-Revised/releases) · [修改声明](MODIFICATIONS.md) · [贡献者](CONTRIBUTORS.md) · [第三方归属](THIRD_PARTY_NOTICES.md) · [许可证](../LICENSE) · [NOTICE](../NOTICE)。
