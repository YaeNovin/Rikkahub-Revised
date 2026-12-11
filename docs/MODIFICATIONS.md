# Rikkahub Revised Modification Notice

Notice date: 2026-12-12

This repository is a modified distribution of the upstream
[RikkaHub project](https://github.com/rikkahub/rikkahub). It is based on the
upstream `2.4.8` tag at commit
`8824e0e841f2008b322ca8214a27a978e4b4abaa`. The first revised release line is
`2.4.8-revised.1`; this source prepares `3.1.1`.
Published packages are listed on the repository's
[release page](https://github.com/YaeNovin/Rikkahub-Revised/releases).

This file describes the modified work as required for an auditable AGPL-3.0
release. It does not claim authorship of unchanged upstream code. Release checks
are maintained separately from user-facing release descriptions.

## 2026-12-12 候选版 3.1.1 / Release candidate 3.1.1

版本码 199。修复生成结果与相册图片详情弹窗的背景来源；常规设置统一提供音频预处理、
引号高亮总开关及纯色/渐变选择。兼容迁移已有音频设置，不改变模型上传能力边界。
发布验证另发现并修正取消排队审批后遗漏前序写入清理的竞争，增加可控调度回归。
包含下列未正式发布的 3.1.0 候选更改。详见[发行说明](release-notes-3.1.1.md)和[验证记录](release-verification-3.1.1.md)。

## 2026-12-12 候选版 3.1.0 / Release candidate 3.1.0

版本码 198。新增引号文字随背景移动的字内渐变与纹理抑制，修正浮层背景和字体遮罩绘制。
接入 Sub2API 两种 OpenAI 对话方式下的 Gemini 音频上传、可选预处理，以及搜索服务的余额或额度查询。
整理余额日志的供应商分组与 36 小时清理，修复非 OpenAI 配置的余额展示及应用请求标识。
未引入新的外部运行库；Desktop、Three.js、OpenCV 与半透明文字实验不进入正式包。
详见[发行说明](release-notes-3.1.0.md)和[验证记录](release-verification-3.1.0.md)。

## 2026-12-10 候选版 3.0.0 / Release candidate 3.0.0

版本码 197，采用新的纯数字版本规则。按提交选择性移植上游截至 2.5.6 的请求兼容、
设置与数据库可靠性、MCP Schema 和 OAuth、审批和稳定性修复，保留本地功能与协议。
适配 Nano Banana 2.1 / 3 和部分供应商特别的媒体接口；修复 MCP 菜单外观，整理日志、更新与 AnySearch 入口，
稳定 Gemini 搜索工具定义。非 Google 音频仅做契约和验证准备，不新增自动启用路径。
没有推进整个上游集成基线。详见[发行说明](release-notes-3.0.0.md)和[验证记录](release-verification-3.0.0.md)。

## 2026-12-08 正式版 2.4.8-revised.20 / Release 2.4.8-revised.20

版本码 196，保留正式应用 ID 与签名。完善供应商余额的模板与官方地址匹配，
增强 Gemini 工具历史兼容和恢复；Tyme 增加交节依据、干支配对、小运、节令月、
可选起运约定与按需对照，并改善四柱详情和外观适配。候选资料库只作研究，
不增加生产运行时依赖。实验目录和私密测试材料继续排除。
详见[发行说明](release-notes-2.4.8-revised.20.md)和[验证记录](release-verification-2.4.8-revised.20.md)。

Version code 196 retains the release identity and certificate. Expands provider
balance compatibility and Gemini tool-history recovery, and adds explicit term
boundaries, pillar relationships, optional timeline layers and onset conventions
to the existing Tyme engine. Evaluated reference libraries remain research-only.

## 2026-12-07 正式版 2.4.8-revised.19 / Release 2.4.8-revised.19

版本码 195，沿用正式应用 ID 与签名。将非语音工具的固定说明改为按需查询，
分类目录支持分页、参数按组或字段读取；聊天图片工具根据实际图片模型开放固定选项，
图片任务独立执行，支持本地状态等待、用户停止与中断恢复保护。局部字体查询使用 ID。
本轮图片附件供应商对照属于研究，不作为已经启用的原图上传策略。
Desktop、Three.js、下载的辅助技能、私密配置及本机测试材料继续排除。
范围见[更新说明](release-notes-2.4.8-revised.19.md)与[验证记录](release-verification-2.4.8-revised.19.md)。

Version code 195 retains the release identity and certificate. Adds scoped, on-demand
tool discovery and model-specific image options, with independently owned image tasks,
local progress observation, cancellation and interruption recovery. Image attachment
research does not change the current upload policy. Local experiments and private
build or device artifacts are excluded from the corresponding public source.

## 2026-12-05 正式版 2.4.8-revised.18 / Release 2.4.8-revised.18

版本码 194，沿用正式应用 ID 与签名。接入离线占星、星座趣味卡与八字详细排盘，
出生时间转换使用内置 IANA 2026f，明确处理重复/缺失时间；同时纳入自 `.17`
之后已同步的工具开关、中文/日语局部字体及官方模型参数补齐。Desktop、Three.js
和开发期缓存/设备证据继续排除。范围见[更新说明](release-notes-2.4.8-revised.18.md)
和[验证记录](release-verification-2.4.8-revised.18.md)。

Version code 194 retains the release identity and certificate. Adds offline
entertainment charts with pinned civil-time rules, alongside tool discovery,
regional local fonts and provider/model contract updates committed since `.17`.
Bundled third-party originals, licenses, generated timezone data and reproduction
scripts remain part of the corresponding public source.

## 2026-12-04 正式版 2.4.8-revised.17 / Release 2.4.8-revised.17

版本码 193，沿用正式应用 ID 与签名。更新语音识别与朗读工具、各语音模型参数、
聊天内离线文字生成和可点击候选；AnySearch 迁移到内置 MCP，并保留可选密钥。
发行范围见[更新说明](release-notes-2.4.8-revised.17.md)和[验证记录](release-verification-2.4.8-revised.17.md)。
占星、八字与趣味测评仍是本地研究，不作为本版本已实现功能。Desktop、Three.js 实验继续排除。

Version code 193 retains the release application and signing identities.
This release updates speech recognition, model-aware read-aloud tools, offline
text generation and selectable chat candidates, and migrates AnySearch to the
built-in MCP connection with optional authentication. Astrology and calendar
experiments remain local research and are not included as production features.

## 2026-12-02 正式版 2.4.8-revised.16 / Release 2.4.8-revised.16

版本码 192，沿用正式应用 ID 与签名。限定正文公式、注音和符号的识别边界，
改善原生文字混排、滚动显示与原文回退；发行范围见
[更新说明](release-notes-2.4.8-revised.16.md)和[验证记录](release-verification-2.4.8-revised.16.md)。

Version code 192 retains the release application and signing identities.
The changes bound inline notation to its intended text, improve native mixed
typography and scrolling, and preserve literal fallback. Desktop and Three.js
experiments remain excluded from the published source and packages.

## 2026-12-01 正式版 2.4.8-revised.15 / Release 2.4.8-revised.15

版本码 191。新增离线星图、科学图表和趣味文字卡片，改善全屏交互、长谱分页与图片导出。
范围与验证见[更新说明](release-notes-2.4.8-revised.15.md)和[验证记录](release-verification-2.4.8-revised.15.md)。

Version code 191 added offline sky maps, scientific charts and playful text cards,
and improved fullscreen controls, long-score pagination and image exports.

## 2026-11-29 正式版 2.4.8-revised.14 / Release 2.4.8-revised.14

版本码 190。新增离线 Emoji 与可选字体，修复缺字、引用气泡、行内标记与代码围栏识别。
范围与验证见[更新说明](release-notes-2.4.8-revised.14.md)和[验证记录](release-verification-2.4.8-revised.14.md)。

Version code 190 added offline Emoji and optional typography, and fixed missing
glyphs, reference bubbles, inline notation and code-fence classification.

## 2026-11-28 正式版 2.4.8-revised.13 / Release 2.4.8-revised.13

版本码 189，沿用正式应用 ID 与签名。新增正文注音、古文竖排与校勘注、
Gemini Responses 音视频附件，修复头像裁剪、引用来源与重复联网问题。
发布 ARM64 APK 与校验文件；Desktop 和 Three.js 实验继续保留在本地。
详见[中英更新说明](release-notes-2.4.8-revised.13.md)及[验证记录](release-verification-2.4.8-revised.13.md)。

Version code 189 retains the existing release application ID and signing identity.
This update adds inline academic annotations and Gemini Responses media input,
and fixes avatar cropping, source citations and implicit network loads.
The ARM64 APK and checksums exclude local Desktop and Three.js experiments.

## 2026-11-21 正式版 2.4.8-revised.12 / Release 2.4.8-revised.12

版本码 188。该次发布加入 GitHub Token 与原生卡片、记忆同步优化、语言学与音乐学渲染，
并更新 MiniMax 国内入口；范围见[更新说明](release-notes-2.4.8-revised.12.md)与[验证记录](release-verification-2.4.8-revised.12.md)。

Version code 188 added GitHub token/native-card support, memory synchronization,
academic renderers and updated mainland MiniMax endpoints; its release records remain unchanged.

## 2026-11-20 正式版 2.4.8-revised.11 / Release 2.4.8-revised.11

将 Android 富文本、链接交互、曲谱和终端预览等后续改动收入 `2.4.8-revised.11`，
版本码 187，沿用现有正式应用 ID 和签名。发布 ARM64 APK 与 SHA-256 校验文件，
Desktop 和 Three.js 本地实验不包含在发布源码与安装包中。
面向用户的中英双语[更新说明](release-notes-2.4.8-revised.11.md)与
[发布验证](release-verification-2.4.8-revised.11.md)分别维护。

This release includes subsequent Android rich-text, link-interaction, music-score,
and terminal-preview changes as `2.4.8-revised.11`, version code 187, using the
existing application ID and signing identity. It provides an ARM64 APK and
SHA-256 checksums, excluding local Desktop and Three.js experiments. Bilingual
user-facing notes and verification results are maintained separately.

## 2026-11-19 正式版 2.4.8-revised.10 / Release 2.4.8-revised.10

将整合后的源码递增至 `2.4.8-revised.10`，版本码 186，沿用原有正式签名和应用 ID。
本次发布 ARM64 APK 与 SHA-256 校验文件，保留此前版本的标签和资产。
面向用户的中英双语[更新说明](release-notes-2.4.8-revised.10.md)与
[发布验证](release-verification-2.4.8-revised.10.md)分别维护。

The integrated source is released as `2.4.8-revised.10`, version code 186,
using the existing signing identity and application ID. This release provides
an ARM64 APK and SHA-256 checksums; earlier tags and assets remain unchanged.
User-facing bilingual notes and the verification record are maintained separately.

## 2026-11-19 源码整合（随后收入 .10）

整合后续模型协议与搜索工具、聊天取消与恢复、日志规范化、外观取色、
富文本引用和原生表格等开发改动，并保留远端组件分支的用户消息与抽屉修复。
统一自有源码换行规则，排除本机资料与安装包，清理失效文档和无引用图片。
范围及验证记录见[源码同步说明](source-sync-20261119.md)。本次不发布正式版安装包。

## 2026-09-15 正式版 2.4.8-revised.9

在已提交的最新源码上递增版本为 `2.4.8-revised.9`，版本码 185。正式包沿用现有签名，
本次发布带版本号的 ARM64 APK 及校验文件；原 `.7`、`.8` 发行资产与标签保留不变。
完整中文更新说明后接英文版本，见[发行说明](release-notes-2.4.8-revised.9.md)。

## 2026-09-15 Release 2.4.8-revised.9

The latest committed source is released as `2.4.8-revised.9`, version code 185,
with the existing signing identity. This release publishes a versioned ARM64 APK
and its checksum file. The original `.7` and `.8` tags/assets remain unchanged.
The [release notes](release-notes-2.4.8-revised.9.md) contain the complete Chinese
updates followed by their English version.

## 2026-09-15 开发源码上传记录（后续收入 .9）

本次在 `2.4.8-revised.8` 源码基线上提交世界书、工具协议、语音、日志与外观修复，
不变更版本号、历史标签或已发布的安装包。最新源码与 `.8` 发行资产应区分使用。
新增功能、验证结果及边界见 [源码更新记录](changes-2026-09-15.md)；
文档上传、更新、保留及停止跟踪范围见 [文档索引](README.md)。

## 2026-09-15 Source upload record (subsequently included in .9)

This upload adds world-book, tool-protocol, speech, logging, and appearance
changes on top of the `2.4.8-revised.8` source baseline. It does not change
version numbers, existing tags, or published binaries. See the
[source update](changes-2026-09-15.md) for validation and limits, and the
[documentation index](README.md) for publication and retention decisions.

## 2026-09-12 Grouped Upload Scope / 历史分组上传范围

The source changes are organized as grouped commits so provider,
application, rendering, shared-platform, and documentation changes can be
reviewed independently. Generated APKs, local Gradle caches, IDE metadata,
signing files, local properties, and logs are not part of the upload scope.
Reusable regression scripts and the KaTeX build adapter are included so the
documented checks and bundled asset build can be reproduced.

本次待上传源码按 Provider/AI、应用核心、聊天与渲染 UI、公共模块与 Web UI、文档
分组提交。APK、Gradle 缓存、IDE 文件、签名材料、local.properties 和日志不上传。
通用回归脚本与 KaTeX 构建适配器随源码保留，便于复现文档中的检查。

逐条双语更新记录见 [2026-09-12 源码更新](changes-2026-09-12.md)，完整文档入口见
[文档索引](../README.md)。本次源码已递增版本并发布 `2.4.8-revised.8` 的 APK/AAB 资产；
逐条中文后英文的发布说明见 [release-notes-2.4.8-revised.8.md](release-notes-2.4.8-revised.8.md)。

### Latest provider and interaction additions / 最新 Provider 与交互新增

- DeepSeek V4.1-Flash uses the documented `deepseek-flash` model name and keeps
  legacy aliases compatible. The implementation covers the 1M context window,
  384K maximum output, vision input, reasoning effort, JSON output, tool choice,
  and OpenAI/Responses/Anthropic request differences.
  中文：DeepSeek V4.1-Flash 使用官方 `deepseek-flash` 名称并兼容旧别名，补齐
  1M 上下文、384K 最大输出、视觉输入、思考强度、JSON 输出、工具选择，以及
  OpenAI/Responses/Anthropic 协议差异。
- `ask_user` supports richer choices, numeric controls, date/time input,
  confirmation countdowns, conditional fields, and protocol-safe schemas.
  中文：`ask_user` 支持富选项、数值控件、日期/时间、带倒计时确认、条件字段联动
  和协议安全的工具 Schema。
- Media/video generation keeps tasks alive in the background and records output
  safely before writing it back to conversations.
  中文：图片/视频生成支持后台保活，并在写回对话前安全保存生成结果。

### Latest UI and rendering additions / 最新 UI 与渲染新增

- Added offline renderer assets and licenses for diagrams, maps, music notation,
  chemistry, Markdown extensions, SVG, and KaTeX.
- Added full-screen preview positioning, source/render switching, GitHub repository
  cards, request-log formatting, memory diagnostics, inspiration cards, and
  adaptive appearance/text-color controls.
- 增加图表、地图、乐谱、化学式、Markdown 扩展、SVG 与 KaTeX 的离线渲染资源及
  许可证；完善全屏预览定位、源码/渲染切换、GitHub 仓库卡片、请求日志格式化、
  记忆诊断、灵感卡片和自适应外观/文字配色。

## 2.4.8-revised.7 Historical Release / .7 历史版本

- English: Added OrcaRouter as an OpenAI-compatible provider, including its
  endpoint, website, documentation links, and localized provider descriptions.
  中文：新增 OrcaRouter OpenAI 兼容供应商，包含接口地址、官网、文档链接及本地化供应商说明。
- English: Added model- and protocol-aware parameter routing for OpenAI,
  Google, Anthropic, Claude, Gemini, Qwen, DeepSeek, and compatible endpoints,
  with safer tool-argument JSON handling and diagnostics.
  中文：增加面向 OpenAI、Google、Anthropic、Claude、Gemini、Qwen、DeepSeek 及兼容接口的模型与协议参数路由，并改进工具参数 JSON 处理和诊断安全性。
- English: Improved prompt templates, placeholder variables, entertainment
  extensions, memory and world-book diagnostics, request statistics, and
  workspace SAF/local-file operations.
  中文：优化提示词模板、占位符变量、娱乐模式扩展、记忆与世界书诊断、请求统计，以及工作区 SAF/本地文件操作。
- English: Hardened chat loading and streaming recovery, rich-content rendering,
  WebView previews, image-generation settings, and Android compatibility paths;
  focused regression tests were added alongside the fixes.
  中文：修复聊天加载与流式恢复、富内容渲染、WebView 预览、生图设置及 Android 兼容性路径问题，并同步增加针对性回归测试。
- English: The original signed `2.4.8-revised.7` Release is restored with its
  ARM64 APK and original bilingual notes.
  中文：原始签名正式版 `2.4.8-revised.7` 已恢复为原 ARM64 安装包和原双语说明。

## 2.4.8-revised.8 Release / .8 正式版本

中文更新说明与英文更新说明按语言分段记录于
[release-notes-2.4.8-revised.8.md](release-notes-2.4.8-revised.8.md)。该版本版本码为
184，使用最新分组源码构建，并提供 ARM64、x86_64、Universal APK、AAB 与 SHA256 校验文件。

## 2.4.8-revised.7 Release Notes / 发布说明

更新内容:

- 新增 OrcaRouter 供应商，并提供官网、文档和兼容接口说明。
- 优化不同模型与协议的参数、思考深度及工具调用适配。
- 改进工作区本地文件访问、SAF 授权和命令执行安全性。
- 增强提示词模板、占位符、世界书、记忆和娱乐模式扩展。
- 增加请求统计、耗时记录、诊断信息和回归测试。
- 修复聊天加载、流式恢复、分支对话及复杂内容渲染问题。
- 改进图片生成设置、WebView 预览、Diff、LaTeX 和 Mermaid 显示。
- 补充多语言资源与 Android 版本兼容性处理。

Updates:

- Added the OrcaRouter provider with official website, documentation, and compatibility details.
- Improved model and protocol parameter, reasoning-depth, and tool-call handling.
- Hardened workspace local-file access, SAF grants, and command execution.
- Expanded prompt templates, placeholders, world books, memories, and entertainment extensions.
- Added request statistics, timing diagnostics, and focused regression tests.
- Fixed chat loading, stream recovery, conversation branches, and complex-content rendering.
- Improved image-generation settings, WebView previews, Diff, LaTeX, and Mermaid rendering.
- Added localized resources and Android-version compatibility handling.

## 2.4.8-revised.6 Maintenance Changes / 维护变更

- English: Added advanced appearance controls for global and assistant
  backgrounds, page and overlay surfaces, navigation, chat controls, bubbles,
  typography, rich content, and automatic accent colors.
  中文：增加全局与助手背景、页面与浮层、导航、聊天控件、气泡、排版、富内容及
  自动强调色等高级外观设置。
- English: Added safe global-background override behavior that preserves
  assistant backgrounds, defaults new background opacity to 100%, and improves
  contrast and readability across supported surfaces.
  中文：增加安全的全局背景覆盖机制，保留原有助手背景，将新背景默认透明度调整为
  100%，并改善受支持界面的对比度与可读性。
- English: Added Android-version capability detection with reduced effects on
  Android 12 and disabled unsupported blur or glass controls on older systems,
  together with compatibility and performance notices.
  中文：增加 Android 版本能力检测，在 Android 12 上降低效果，并在更旧系统上停用
  不受支持的模糊或玻璃控件，同时补充兼容性与性能提示。
- English: Improved chat Dock, input, sidebar, drawer, dialog, menu, and sheet
  rendering, including stable fallbacks for long or complex message content.
  中文：改善聊天 Dock、输入框、侧边栏、抽屉、对话框、菜单和弹出页渲染，并为长
  消息或复杂内容提供稳定的回退效果。
- English: Expanded diagnostics with concrete provider error reasons,
  localized parameter labels and values, troubleshooting guidance, and reduced
  duplicate request entries.
  中文：扩展诊断日志，显示具体供应商错误原因、本地化参数名称和值、排查建议，并
  减少重复请求记录。
- English: Improved Gemini image and Anthropic Messages diagnostics while
  preventing full prompts, response streams, image Base64 data, credentials,
  and source image URLs from being written to logs.
  中文：改善 Gemini 图片与 Anthropic Messages 诊断，并防止完整提示词、响应流、图片
  Base64、凭据及源图片地址写入日志。
- English: Completed Simplified Chinese resources and expanded Traditional
  Chinese coverage for appearance, diagnostics, Gemini, Claude, and image
  generation, plus several previously hard-coded interface labels.
  中文：补齐简体中文资源，并扩展高级外观、诊断、Gemini、Claude 与图片生成的繁体
  中文覆盖，同时汉化多处原先硬编码的界面文字。
- English: Fixed the search-provider picker so its provider list scrolls while
  Confirm and Cancel remain visible, and improved reproducible QA and offline
  builds with a verified bundled icon dependency.
  中文：修复搜索供应商选择列表遮挡“确定”和“取消”的问题，并通过校验后的内置图标
  依赖改善 QA 与离线构建的可复现性。

## 2.4.8-revised.5 Maintenance Changes / 维护变更

- English: Added model-aware request parameters for OpenAI, Claude, Gemini,
  Grok, Qwen, and DeepSeek, with sanitized request diagnostics that omit
  credentials, prompts, schemas, and binary content.
  中文：为 OpenAI、Claude、Gemini、Grok、Qwen 和 DeepSeek 增加按模型能力适配的
  请求参数，并提供不记录凭据、提示词、Schema 与二进制内容的脱敏请求诊断。
- English: Improved stream reliability with premature-termination detection,
  corrected retry time budgets, and event-stream connection keepalive settings.
  中文：通过流提前终止检测、正确的重试时间预算及事件流连接保活设置，提高流式
  生成可靠性。
- English: Added Gemini image-generation controls and unified source, inline,
  and full-screen previews for supported rich code blocks; crop output now
  remains available until persistence completes.
  中文：增加 Gemini 生图参数，并统一受支持富代码块的源码、内嵌与全屏预览；裁剪
  输出会在持久化完成后再清理。
- English: Fixed stale settings writes that could block conversation switching,
  made navigation replacement atomic, and restored the provider model action bar
  to the bottom of the model list.
  中文：修复可能导致无法切换对话的旧设置快照写入，使导航替换成为原子操作，并将
  供应商模型操作栏恢复到模型列表底部。

## 2.4.8-revised.4 Maintenance Changes / 维护变更

- English: Improved model capability, context-window, and reasoning-parameter
  detection for Qwen, DeepSeek, Doubao, and compatible providers.
  中文：优化千问、DeepSeek、豆包及兼容供应商的模型能力、上下文窗口与推理参数识别。
- English: Standardized GPT Image 2 size, aspect-ratio, and quality parameters,
  and improved Gemini, Grok, and Seedream image-generation compatibility.
  中文：规范 GPT Image 2 的图片尺寸、比例和质量参数，并完善 Gemini、Grok 与
  Seedream 生图兼容性。
- English: Upgraded the image gallery with previews, details, folders, image
  import, metadata backup, and batch add, move, and delete operations.
  中文：升级图库预览、详情、文件夹、图片导入、元数据备份，以及批量添加、移动和删除。
- English: Improved automatic reconnection for network changes, rate limits,
  interrupted connections, chat continuation, and image generation or editing.
  中文：改进网络切换、限流、连接中断、聊天续答，以及生图和图片编辑过程中的自动重连。
- English: Improved full-conversation and file token accounting, context-window
  detection, and automatic context compression reliability.
  中文：提升完整对话和文件的 Token 统计、上下文窗口识别与自动压缩可靠性。
- English: Fixed DOC, DOCX, and XLSX parsing and improved large multimedia
  attachments and complex MIDI processing.
  中文：修复 DOC、DOCX、XLSX 解析，并优化大型多媒体附件和复杂 MIDI 文件处理。
- English: Localized software error messages and added a seven-day,
  entry-based diagnostic log viewer.
  中文：汉化软件错误提示，增加按条目保存七天的诊断日志及查看入口。
- English: Improved MCP OAuth authorization, connection status, and reconnect
  feedback.
  中文：完善 MCP OAuth 授权、连接状态和重连反馈。

## 2.4.8-revised.3 Maintenance Changes / 维护变更

- English: Fixed stale update downloads and repeated installation prompts by
  using versioned download files and strictly newer Android version codes.
  中文：通过版本化下载文件和严格递增的 Android 版本码，修复旧安装包重复提示及
  更新安装后不生效的问题。
- English: Added device ABI matching for update packages and text/image preview
  support for knowledge-base files.
  中文：更新时按设备 ABI 匹配安装包，并为知识库文件增加文本与图片预览。
- English: Added a maximum reasoning level with protocol- and vendor-aware
  request mapping for OpenAI-, Google-, Anthropic-, and compatible model APIs.
  中文：增加“最高”推理深度，并针对 OpenAI、Google、Anthropic 及兼容模型接口按
  协议和厂商映射请求参数。
- English: Added day-based cleanup for chat attachments and generated images
  while preserving conversation text.
  中文：支持按天清理聊天附件与生成图片，同时保留聊天文本。

## 2.4.8-revised.2 Maintenance Changes / 维护变更

- English: Fixed automatic context-window discovery for OpenAI-, Google-, and
  Anthropic-compatible model lists. Explicit provider metadata takes priority,
  known model limits provide a fallback, and saved manual values are preserved.
  中文：修复 OpenAI、Google 与 Anthropic 兼容协议的上下文窗口自动获取；优先采用
  提供商返回值，在缺失时使用已知模型限制回退，并保留用户手动设置。
- English: Removed the upstream official-website entry from the About screen
  and made the displayed application name follow the Revised app resource.
  中文：从“关于”界面移除上游官网入口，并让界面显示名称跟随 Revised 应用资源。
- English: Added a bilingual automatic context-compression status with a
  continuous progress animation during rolling-summary refreshes.
  中文：滚动摘要自动刷新时显示中英文自动压缩状态，并提供持续进度动画。

## Major Modifications

- Replaced fixed message-count truncation with token-aware rolling context
  summaries, context-window discovery/configuration, context usage UI, and
  throttled streaming updates.
- Added local knowledge bases, document ingestion and chunking, vector and
  lexical retrieval, assistant bindings, RAG, source citations, and read-only
  knowledge tools.
- Extended memories with types, timestamps, source conversations, embeddings,
  semantic retrieval, lexical fallback, and scoped management. The current
  pipeline uses background extraction instead of foreground memory tools.
- Added provider capability metadata, embedding support, connection and stream
  diagnostics, sanitized protocol traces, and secret-safe custom-provider
  import/export behavior.
- Tightened local-tool privacy boundaries for workspace/rootfs access,
  clipboard operations, calendar deletion, and screen-time results, with
  approval-policy tests.
- Split backup scopes for databases, settings/credentials, attachments, and
  workspaces; excluded rootfs; and added archive path validation for S3 and
  WebDAV restore flows.
- Added interactive ECharts, ABC staff notation, offline Jianpu numbered
  notation, Leaflet, and railroad-diagram renderers; improved Mermaid, LaTeX,
  Markdown, and animated-background behavior; and hardened local WebView
  settings.
- Added database migrations and Room schemas through version 43, knowledge-base
  navigation, provider configuration UI, multilingual resources, focused tests,
  and architecture documentation.
- Added timestamped Debug/QA versions and an optional QA keystore override.
- Restored the in-app update card and reminder controls, replacing the upstream
  service with this fork's public GitHub Releases feed and device-compatible APK
  selection.
- Renamed the distribution to `Rikkahub Revised`, changed the release
  application ID to `me.rerere.rikkahub.revised`, isolated custom URI schemes,
  app-internal actions, Provider authorities and the Debug package ID, and made
  Firebase integration opt-in for a future fork-owned configuration.
  QA retains the legacy test package ID; see `docs/RELEASE_SIGNING.md`.

Implementation details are preserved in the source and Git history.

## Upstream Version Context

The newer upstream snapshot used during the 2026-08-17 audit is commit
`3b4b80a4173ea626422c7ec037af383b828f8623`, approximately the upstream
`2.4.10` line and 15 commits ahead of `2.4.8`. It was released after this fork's
development baseline and is only a compatibility/security review reference.
Those commits have not been merged into this working tree.

An upstream upgrade should be performed as a separate, reviewable change after
the current modifications are committed and tested. It is not a prerequisite
for accurately publishing the existing `2.4.8`-based source.

## Source Links in Release Builds

The About screen now defaults to the public revised repository and its
AGPL-3.0 license on the `main` branch:

```text
https://github.com/YaeNovin/Rikkahub-Revised
https://github.com/YaeNovin/Rikkahub-Revised/blob/main/LICENSE
```

The Gradle properties `rikkahub.sourceRepositoryUrl` and
`rikkahub.sourceLicenseUrl` remain available for mirrors and reproducibility
tests. Public binaries must point to the complete corresponding source, build
scripts, license, this modification notice, and applicable third-party notices.

## Build and Signing Notes

- `release` uses `2.4.8-revised.8` and signing values
  from ignored `local.properties` when supplied.
- The release application ID is `me.rerere.rikkahub.revised`; Debug and QA add
  `.debug` and `.qa` respectively so test builds do not replace a signed release.
- Debug and QA builds append an Asia/Shanghai build timestamp. The QA signing
  configuration inherits Android debug signing and only uses
  `../android-user-home/debug.keystore` when that optional file exists.
- Google Services and Firebase Crashlytics Gradle plugins are disabled by
  default because the ignored upstream `google-services.json` does not belong
  to the revised application ID. A maintainer-owned matching configuration can
  opt in with `--project-prop=rikkahub.enableFirebase=true`.
- Keystores, passwords, `google-services.json`, `local.properties`, IDE state,
  and build logs must not be committed.

The release certificate fingerprint and key-continuity rules are documented in
[RELEASE_SIGNING.md](RELEASE_SIGNING.md). The private key and recovery passwords
must remain outside the repository and be backed up offline.

## Update Distribution

The restored in-app updater checks only:

```text
https://api.github.com/repos/YaeNovin/Rikkahub-Revised/releases/latest
```

GitHub `404` is treated as no published update. Release tags accept an optional
leading `v`; historical Revised releases use the `2.4.8-revised.N` form with
or without that prefix. Starting with `3.0.0`, versions use
`sync.feature.fix[.hotfix]` under `.github/ci-policy.json`; every distributed
update must also increase Android `versionCode`. The release must be a
non-draft, non-prerelease GitHub Release so it is returned by `/releases/latest`.

The updater accepts APK assets only from this repository. It offers the first
matching ABI from `Build.SUPPORTED_ABIS` plus the Universal fallback and filters
out incompatible architectures. Asset names may include a version suffix; the
updater identifies the ABI from the filename. The current ARM64 asset is:

- `app-arm64-v8a-release-3.0.0.apk` for the current candidate

Android still enforces signing continuity during installation. Every public APK
must use the certificate recorded in `RELEASE_SIGNING.md`. Release descriptions
remain limited to user-facing updates and fixes; asset integrity, signing, and
build-environment details are verified separately during publication.

## License

The modified work is distributed under GNU AGPL-3.0, consistent with the
upstream project. No `-or-later` grant is inferred from the repository's current
license declaration. See [LICENSE](../LICENSE), [NOTICE](../NOTICE), and
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
