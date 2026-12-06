<div align="center">
  <img src="docs/icon.png" alt="Rikkahub Revised app icon" width="88" />
  <h1>Rikkahub Revised</h1>
  <p>An independent Android AI chat client based on <a href="https://github.com/rikkahub/rikkahub">RikkaHub</a>.</p>
  <p>English · <a href="README_ZH_CN.md">简体中文</a></p>
  <p>
    <a href="https://github.com/YaeNovin/Rikkahub-Revised/releases/latest"><img alt="Latest stable release" src="https://img.shields.io/github/v/release/YaeNovin/Rikkahub-Revised?label=Release" /></a>
    <a href="https://developer.android.com/about/versions/oreo"><img alt="Android 8.0 or newer" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" /></a>
    <a href="https://github.com/YaeNovin/Rikkahub-Revised/stargazers"><img alt="GitHub stars" src="https://img.shields.io/github/stars/YaeNovin/Rikkahub-Revised?style=flat&amp;logo=github" /></a>
    <a href="LICENSE"><img alt="AGPL-3.0 license" src="https://img.shields.io/badge/License-AGPL--3.0-blue" /></a>
  </p>
  <p>
    <a href="https://trendshift.io/repositories/178561?utm_source=trendshift-badge&amp;utm_medium=badge&amp;utm_campaign=badge-trendshift-178561" target="_blank" rel="noopener noreferrer"><img src="https://trendshift.io/api/badge/trendshift/repositories/178561/daily?language=Kotlin" alt="YaeNovin/Rikkahub-Revised | Trendshift" width="250" height="55" /></a>
  </p>
</div>

## 📲 Download

**[Download the latest APK from GitHub Releases](https://github.com/YaeNovin/Rikkahub-Revised/releases/latest)**

The latest stable release provides a versioned ARM64 APK and `SHA256SUMS.txt`. Open the [release archive](https://github.com/YaeNovin/Rikkahub-Revised/releases) for older builds. Revised uses the Android package ID `me.rerere.rikkahub.revised` and can be installed alongside upstream RikkaHub. Each app keeps its own data. In-place updates require the [Revised signing certificate](docs/RELEASE_SIGNING.md).

## ✨ What you can do

- **Chat with your models.** Connect OpenAI-, Gemini- or Claude-compatible providers, configure assistants and model parameters, and use streaming replies and supported image, audio, video or document inputs.
- **Keep long conversations useful.** Branch from a message, summarize context, and attach memories, local knowledge bases or world books to assistants. Source citations can open a webpage or the matching knowledge passage.
- **Read more than plain text.** View Markdown tables, formulas and chemistry, syntax highlighting, diagrams, charts, music notation and read-only ANSI output directly in chat.
- **Use search and tools.** Configure web search services, provider tools, MCP and Skills; interactive questions can collect structured answers before a conversation continues.
- **Create and organize media.** Generate and edit images with supported providers, reuse prompts and reference images, and use configured speech recognition or read-aloud services.
- **Make the interface your own.** Choose wallpaper-derived text colors, backgrounds and materials, HEX swatches, quote highlights, offline Emoji and an optional handwriting font. An embedded Web interface offers browser access to chats and selected settings.

<details>
<summary>🔭 Explore rendering and preview features</summary>

| Area | Examples |
| --- | --- |
| Science and astronomy | Offline sky maps and scientific charts with units, coordinates, time and source information; fullscreen zoom, pan and image saving. |
| Languages and literature | IPA, Ruby pronunciation guides, word/morpheme glosses, syntax trees, dependency arcs, vertical text and critical notes. |
| Music | ABC, numbered notation, MusicXML and MEI; score attachments, long-score pagination, harmony labels and whole-score PDF export. |
| Diagrams and data | Mermaid, SVG, Graphviz, charts, maps, sequence/waveform and molecule previews; dedicated fullscreen controls. |
| Creative writing | Generate names, fictional words and stories offline with langgen, Lexiconlang and Tracery; expand candidates in chat and tap to send a selection. |
| Entertainment charts | Offline astrology wheels, Bazi detail tables and seeded daily zodiac cards; birth times use bundled IANA rules. |
| Code and symbols | Highlighted code, differences, read-only terminal output, Unicode artistic letters and bundled Emoji/font fallbacks. |

</details>

Features depend on the model, protocol and preview surface. Science renderers display supplied data; they do not provide a live telescope survey or automatically calculate an ephemeris. See the [documentation index](docs/README.md), [rendering guide](docs/rendering-components.md) and [Web interface guide](docs/webui.md) for the current scope.

<details>
<summary>📚 Release history and upstream baseline</summary>

- [2.4.8-revised.19 release notes](docs/release-notes-2.4.8-revised.19.md) and [verification record](docs/release-verification-2.4.8-revised.19.md)
- [2.4.8-revised.17 release notes](docs/release-notes-2.4.8-revised.17.md) and [verification record](docs/release-verification-2.4.8-revised.17.md)
- [2.4.8-revised.16 release notes](docs/release-notes-2.4.8-revised.16.md) and [verification record](docs/release-verification-2.4.8-revised.16.md)
- [2.4.8-revised.15 release notes](docs/release-notes-2.4.8-revised.15.md) and [verification record](docs/release-verification-2.4.8-revised.15.md)
- [2.4.8-revised.14 release notes](docs/release-notes-2.4.8-revised.14.md) and [verification record](docs/release-verification-2.4.8-revised.14.md)
- [2.4.8-revised.13 release notes](docs/release-notes-2.4.8-revised.13.md) and [verification record](docs/release-verification-2.4.8-revised.13.md)
- [2.4.8-revised.12 release notes](docs/release-notes-2.4.8-revised.12.md) and [verification record](docs/release-verification-2.4.8-revised.12.md)
- [All releases](https://github.com/YaeNovin/Rikkahub-Revised/releases) and [modification record](docs/MODIFICATIONS.md)
- The upstream baseline for this release line is [RikkaHub 2.4.8 at `8824e0e8`](https://github.com/rikkahub/rikkahub/commit/8824e0e841f2008b322ca8214a27a978e4b4abaa).

</details>

<details>
<summary>🛠️ Build from source</summary>

Install JetBrains JDK 21, Android SDK API 37, and the Web UI dependencies described in the [build guide](docs/building.md).

```bash
git clone --recurse-submodules https://github.com/YaeNovin/Rikkahub-Revised.git
cd Rikkahub-Revised
./gradlew :app:assembleDebug
```

On Windows, run `.\gradlew.bat :app:assembleDebug`. See the [project structure](docs/PROJECT_STRUCTURE.md) and [developer scripts](scripts/README.md) for test commands and module entry points.

</details>

## 💬 Support and credits

Rikkahub Revised is independently maintained. Use this repository’s [issues](https://github.com/YaeNovin/Rikkahub-Revised/issues) and [pull requests](https://github.com/YaeNovin/Rikkahub-Revised/pulls) for feedback. Include the app version and reproduction steps, keeping credentials and private chat content out of reports.

Rikkahub Revised is licensed under the [GNU Affero General Public License v3.0](LICENSE). See [NOTICE](NOTICE), [contributors](docs/CONTRIBUTORS.md), and [third-party notices](docs/THIRD_PARTY_NOTICES.md) for attribution and bundled licenses.
