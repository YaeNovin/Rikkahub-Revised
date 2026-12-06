<div align="center">
  <img src="docs/icon.png" alt="Rikkahub Revised 应用图标" width="88" />
  <h1>Rikkahub Revised</h1>
  <p>基于 <a href="https://github.com/rikkahub/rikkahub">RikkaHub</a> 独立维护的 Android AI 聊天应用。</p>
  <p><a href="README.md">English</a> · 简体中文</p>
  <p>
    <a href="https://github.com/YaeNovin/Rikkahub-Revised/releases/latest"><img alt="最新正式版" src="https://img.shields.io/github/v/release/YaeNovin/Rikkahub-Revised?label=Release" /></a>
    <a href="https://developer.android.com/about/versions/oreo"><img alt="Android 8.0 或更高版本" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" /></a>
    <a href="https://github.com/YaeNovin/Rikkahub-Revised/stargazers"><img alt="GitHub 星标数" src="https://img.shields.io/github/stars/YaeNovin/Rikkahub-Revised?style=flat&amp;logo=github" /></a>
    <a href="LICENSE"><img alt="AGPL-3.0 许可证" src="https://img.shields.io/badge/License-AGPL--3.0-blue" /></a>
  </p>
  <p>
    <a href="https://trendshift.io/repositories/178561?utm_source=trendshift-badge&amp;utm_medium=badge&amp;utm_campaign=badge-trendshift-178561" target="_blank" rel="noopener noreferrer"><img src="https://trendshift.io/api/badge/trendshift/repositories/178561/daily?language=Kotlin" alt="YaeNovin/Rikkahub-Revised | Trendshift" width="250" height="55" /></a>
  </p>
</div>

## 📲 下载安装

**[在 GitHub Releases 下载最新版 APK](https://github.com/YaeNovin/Rikkahub-Revised/releases/latest)**

当前正式版提供带版本号的 ARM64 APK 和 `SHA256SUMS.txt` 校验文件。旧版本可在[发行归档](https://github.com/YaeNovin/Rikkahub-Revised/releases)中找到。Revised 使用独立的应用 ID `me.rerere.rikkahub.revised`，可与上游 RikkaHub 同时安装，两者分别保存数据。覆盖更新需要匹配 [Revised 签名证书](docs/RELEASE_SIGNING.md)。

## ✨ 你可以用它做什么

- **用自己的供应商和模型聊天。** 接入 OpenAI、Gemini 或 Claude 兼容服务，配置助手和模型参数，使用流式回答，以及对应模型和协议支持的图片、音频、视频与文档输入。
- **管理长对话的上下文。** 从消息创建分支、总结历史，为助手绑定记忆、本地知识库或世界书；引用可打开网页，也可定位到知识库的对应片段。
- **在对话中阅读丰富内容。** 查看 Markdown 表格、数学与化学公式、代码高亮、图表、关系图、曲谱及只读 ANSI 终端输出。
- **接入搜索与工具。** 配置网页搜索、供应商内置工具、MCP 和 Skills，通过交互式问答卡片收集结构化信息后继续对话。
- **生成和整理媒体。** 使用支持的供应商生成或编辑图片，复用提示词与参考图，配合语音识别和朗读服务。
- **按自己的习惯使用界面。** 选择壁纸取色、背景和材质，开启 HEX 色块、引号高亮、离线 Emoji 或可选手写字体；也可通过内置 Web 界面访问聊天和部分设置。

<details>
<summary>🔭 展开查看学科渲染与预览功能</summary>

| 方向 | 可用内容 |
| --- | --- |
| 科学与天文学 | 离线星图、科学图表，携带单位、坐标、时间与来源信息；全屏缩放、拖动和保存图片。 |
| 语言与文学 | IPA 音标、Ruby 注音、逐词/词素释义、句法树、依存弧线、竖排与校勘注。 |
| 音乐 | ABC、简谱、MusicXML、MEI，支持谱面附件、长谱分页、和声标注与整谱 PDF 导出。 |
| 图形与数据 | Mermaid、SVG、Graphviz、图表、地图、时序/波形与分子结构预览，全屏提供对应操作。 |
| 趣味写作 | 使用 langgen、Lexiconlang 和 Tracery 离线生成名字、虚构词汇与故事，在聊天内展开候选并点击发送选择。 |
| 娱乐排盘 | 离线占星轮盘、八字详情与可复现的每日星座趣味卡；出生时间使用内置 IANA 时区规则。 |
| 代码与符号 | 代码高亮、差异显示、只读终端，以及 Unicode 花体、离线 Emoji 和字体缺字回退。 |

</details>

功能覆盖随模型、协议和预览入口而异。科学图像用于展示提供的数据，不等同于实时巡天或自动星历计算。当前范围见[文档索引](docs/README.md)、[渲染指南](docs/rendering-components.md)与 [Web 界面指南](docs/webui.md)。

<details>
<summary>📚 版本记录与上游基线</summary>

- [2.4.8-revised.19 更新说明](docs/release-notes-2.4.8-revised.19.md)与[验证记录](docs/release-verification-2.4.8-revised.19.md)
- [2.4.8-revised.17 发行说明](docs/release-notes-2.4.8-revised.17.md)和[验证记录](docs/release-verification-2.4.8-revised.17.md)
- [2.4.8-revised.16 发行说明](docs/release-notes-2.4.8-revised.16.md)和[验证记录](docs/release-verification-2.4.8-revised.16.md)
- [2.4.8-revised.15 发行说明](docs/release-notes-2.4.8-revised.15.md)和[验证记录](docs/release-verification-2.4.8-revised.15.md)
- [2.4.8-revised.14 发行说明](docs/release-notes-2.4.8-revised.14.md)和[验证记录](docs/release-verification-2.4.8-revised.14.md)
- [2.4.8-revised.13 发行说明](docs/release-notes-2.4.8-revised.13.md)和[验证记录](docs/release-verification-2.4.8-revised.13.md)
- [2.4.8-revised.12 发行说明](docs/release-notes-2.4.8-revised.12.md)和[验证记录](docs/release-verification-2.4.8-revised.12.md)
- [完整发行记录](https://github.com/YaeNovin/Rikkahub-Revised/releases)和[修改声明](docs/MODIFICATIONS.md)
- 本发行系列的上游基线为 [RikkaHub 2.4.8 的 `8824e0e8`](https://github.com/rikkahub/rikkahub/commit/8824e0e841f2008b322ca8214a27a978e4b4abaa)。

</details>

<details>
<summary>🛠️ 从源码构建</summary>

安装 JetBrains JDK 21、Android SDK API 37，并按[构建指南](docs/building.md)准备 Web UI 依赖。

```bash
git clone --recurse-submodules https://github.com/YaeNovin/Rikkahub-Revised.git
cd Rikkahub-Revised
./gradlew :app:assembleDebug
```

在 Windows 上执行 `.\gradlew.bat :app:assembleDebug`。测试命令及模块入口见[开发脚本](scripts/README.md)和[项目结构](docs/PROJECT_STRUCTURE.md)。

</details>

## 💬 反馈与归属

Rikkahub Revised 独立维护。欢迎通过本仓库的 [Issues](https://github.com/YaeNovin/Rikkahub-Revised/issues) 或 [Pull Requests](https://github.com/YaeNovin/Rikkahub-Revised/pulls) 反馈。报告问题时请附应用版本和复现步骤，提交前去除凭据和私密对话。

项目采用 [GNU Affero General Public License v3.0](LICENSE)。上游归属、贡献和依赖许可见 [NOTICE](NOTICE)、[贡献者](docs/CONTRIBUTORS.md)和[第三方声明](docs/THIRD_PARTY_NOTICES.md)。
