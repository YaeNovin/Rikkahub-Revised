# Build Scripts

Production chat text generation assets and local adapter checks:

```text
python scripts/vendor_langgen.py
python scripts/vendor_tracery.py
python scripts/vendor_lexicon.py
node scripts/verify-creative-text.mjs
node scripts/verify-lexicon.mjs
```

These verify the bundled langgen 0.7.1 ESM and the existing Tracery 2.8.4 engine.
Lexiconlang's fixed release packages are distributed with the explicitly
versioned `rikkahub-lexicon-1` patch; `vendor_lexicon.py --stage` replays changes
from the pinned local archives, and the default command verifies packaged hashes.
Wireless device QA uses `qa_creative_text.py --serial IP:PORT --server-port PORT`;
the isolated package and screen-timeout restoration are enforced by the script.
Assistant-tool settings and description QA supports an explicit USB serial or
wireless IP:port with `qa_assistant_tools.py --serial SERIAL`. It uses a separate
`.revised.assistanttoolsqa` package, synthetic assistants and messages. Pass
`--install --apk PATH --test-apk PATH` to validate package IDs, versions and
matching certificates before installation, then run without `--install` for the
five instrumented checks. Evidence stays under ignored `build/`, and the original
screen timeout is restored. Build this variant with
`-I scripts/assistant-tools-qa.init.gradle`; `RIKKAHUB_QA_KEYSTORE` optionally
selects an existing Debug keystore without changing production signing.
They differ from the broader evaluation below: Android now registers the
langgen/Tracery tool and native candidate format. See [chat integration](../docs/creative-text-in-chat.md).

Local naming-library evaluation (fixed dependencies are staged only under `build/`):

```text
python scripts/prepare_text_generator_probe.py --fetch
node scripts/verify-text-generators.mjs
node scripts/verify-text-generators-browser.cjs
```

After the first download, preparation and tests run from local files. The probe
uses Node, the existing Playwright installation, and local Edge. It does not
register Android tools or modify the app's dependency manifests. See the
[evaluation and reproduced upstream issues](../docs/text-generators-evaluation-20261203.md).

Run the QA package build from the repository root:

```text
python scripts/build_qa.py
```

The script uses normal Gradle dependency resolution and retries only failures
that look like repository or network outages. It intentionally does not force
`--refresh-dependencies`, because refreshing every artifact on every build is
slow and can turn a transient repository issue into a long failure.

On this Windows checkout, the script automatically reads
`../build-resources/resources.json`. It uses that directory's Gradle, JDK,
Android SDK, dependency cache, local Maven mirror and matching AAPT2. This
changes only the build subprocess environment; other projects and the global
`GRADLE_USER_HOME` remain independent. Explicit toolchain arguments take
precedence. Without the configuration file it uses the usual Gradle wrapper.

`RIKKAHUB_BUILD_RESOURCES` can select another resource-store directory. Keep
one stable writable Gradle user home for this project rather than making a new
cache for each test. Direct wrapper/IDE builds must select the same Gradle user
home themselves; the Python entry point configures it automatically.

For a deliberate cache-only build:

```text
python scripts/build_qa.py --offline --max-attempts 1
```

`--offline` and `--refresh-dependencies` are mutually exclusive. A missing
artifact in offline mode is reported immediately instead of being mistaken for
a source compilation failure.

Optional toolchain arguments are `--gradle PATH`, `--java-home PATH`,
`--gradle-user-home PATH`, `--init-script PATH`, and repeated `--tests PATTERN`.
Pass Gradle task names before options. Build logs are under `build/reports/qa-build/`.

The launcher now budgets Gradle, Lint, JVM tests and Node from available physical
memory and Windows commit headroom. Kotlin runs in-process, test forks and workers
are bounded, and a shared-cache lock prevents overlapping launches. Use
`--print-plan` to inspect the budget, `--heap-mib N` for a deliberate task-specific
heap, and `python -m unittest discover -s scripts -p test_build_memory.py` to check
the low-memory and concurrency guards. Raw heap/compiler overrides in older
wrapper scripts have been removed. See [memory and cleanup guidance](../docs/building.md#内存预算).

Portable environment setup and optional resource-store configuration are
documented in [the build guide](../docs/building.md). One-time disk migration
tools and machine-specific reports remain local; do not run another maintainer's
cleanup plan on a fresh checkout.

The migrated QA tools use Python's standard library and do not invoke PowerShell:

Python QA scripts resolve the default `adb` from the SDK in
`../build-resources/resources.json`, ahead of the inherited PATH. `--adb PATH`
remains available as an explicit override. The build subprocess also places that
SDK's platform-tools, command-line tools and emulator first on its PATH.

```text
python scripts/verify_custom_search_ui.py --captures app/build/outputs/custom-search
python scripts/verify_floating_chat_controls.py --serial SERIAL --adb PATH_TO_ADB
python scripts/capture_android_flow.py --serial SERIAL --flow scroll --output build/qa/scroll
python scripts/capture_android_trace.py --serial SERIAL --output build/qa/trace
python scripts/analyze_android_trace.py build/qa/trace/TRACE.pftrace --processor PATH_TO_TRACE_PROCESSOR
python scripts/verify_dark_appearance.py --serial SERIAL --adb PATH_TO_ADB
python scripts/verify_appearance_modes.py --serial SERIAL --adb PATH_TO_ADB
python -m unittest discover -s scripts -p test_android_qa.py
```

The navigation tool accepts only the isolated appearanceqa package. The frame
capture tool checks the foreground app and populated scroll region, takes tap
coordinates from the UI tree, and restores the previous device stay-awake setting.
Existing specialist scripts outside this migration retain their current runtimes.

`verify_dark_appearance.py` requires Pillow and the isolated debug build with
`RichTextRegressionActivity`. It checks dark and AMOLED surfaces, toggles all
four text palette modes, and confirms the selected foreground in screenshot pixels.
`capture_android_trace.py` pairs a bounded scroll capture with a 25-second Perfetto
trace; host analysis uses the official Perfetto trace processor.

`verify_appearance_modes.py` requires Pillow and the isolated debug build made
with `scripts/appearance-regression.init.gradle`. It opens
`AppearanceModeRegressionActivity`, which uses the production root theme and
global material components without changing the user's preferences. The default
matrix covers liquid glass and mica on dark, absent and bright backgrounds,
including repeated text-mode switches. It checks screenshot pixels for page,
inherited, card, explicit setting text, real user bubbles and message bodies. Add `--amoled` to repeat with
pure black surfaces; `--materials`, `--backdrops` and `--output` select the matrix
and artifact directory. The script restores the device's stay-awake setting.

`capture_sidebar_transition.py --serial SERIAL --adb PATH_TO_ADB --output build/qa/sidebar`
records four seconds around a sidebar-to-settings handoff in the installed QA.
It uses current UI-tree bounds, leaves preferences intact and restores the previous
stay-awake setting. Optional `--ffmpeg PATH` produces a contact sheet; it needs a
full FFmpeg build with MP4 decoding and the `tile` filter.

`verify_palette_state.py --serial SERIAL --adb PATH_TO_ADB` opens the isolated
appearance fixture with `--es scenario state`, scrolls its list, then toggles text
modes, the page background handoff and dark/light mode. It checks both the exact
scroll anchor and a remembered instance token across glass, mica and opaque themes.
It does not require AndroidX instrumentation or change real QA preferences.

For native ANSI gestures, open that isolated fixture at its initial position,
forward its `webview_devtools_remote_PID` socket to a free port, then run:

```text
node scripts/verify-terminal-device.cjs PORT PATH_TO_ADB SERIAL
```

The device script checks the fixed page marker, uses fresh UI-tree bounds for
real adb swipes, verifies horizontal movement and parent vertical scrolling,
and confirms that the keyboard remains closed. Remove the adb forward afterward.

## Targeted Lint and native library verification

First-batch Lint checks are opt-in and leave the default full Lint configuration unchanged:

```powershell
.\gradlew.bat :app:lintRelease --init-script scripts/lint-batch1.init.gradle --no-configuration-cache
.\scripts\verify-workspace-termux.ps1 -ApkPath app/build/outputs/apk/qa/app-universal-qa.apk -Variant qa
```

Build the selected APK variant first. The native check reads ELF load alignment
from the APK and compares Termux with the matching merged/workspace and stripped
build outputs. It does not install or execute the APK, modify the archive, or
replace a 16 KiB device test. Reports and limits are described in the
[first-batch repair record](../docs/lint-remediation-batch1.md).

The [second-batch record](../docs/lint-remediation-batch2.md) covers configuration,
window, accessibility, and database changes. Check both batches together with:

```powershell
.\gradlew.bat :app:lintRelease --init-script scripts/lint-batch1.init.gradle --init-script scripts/lint-batch2.init.gradle --no-configuration-cache
```

The combined report is written to `app/build/reports/lint-batch2.*`; this is a
targeted check, not a replacement for full Lint.

The third-batch script checks the three deterministic maintenance issues
`EmptySuperCall`, `UnnecessaryArrayInit`, and `Typos`:

```powershell
.\gradlew.bat :app:lintRelease --init-script scripts/lint-batch3.init.gradle --no-configuration-cache
```

Pass all three init scripts when validating the combined first-to-third scope.

Regenerate the adaptive-icon monochrome layers after changing the foreground
assets with:

```powershell
python .\scripts\generate-monochrome-icons.py
```

Audit missing string keys without modifying resource files:

```powershell
.\scripts\audit-locale-resources.ps1
```

## Renderer regressions and asset build

`node scripts/verify-academic-prose.cjs` checks Kotlin-generated fixtures from
`AcademicProseTest`: inline Ruby/IPA, vertical Japanese, literary apparatus,
KaTeX/mhchem, disabled options, offline resources, and message web previews.
Fixtures and screenshots stay in ignored `app/build/reports/academic-prose/`.

Native Markdown table checks use the same isolated Debug build as citation QA:

```text
python scripts/qa_markdown_tables.py --serial SERIAL --output build/reports/markdown-tables-device
```

The script checks alignment, wrapped-row boundaries, wide-table horizontal
gestures, exact citation callbacks, streaming and 130% font scaling. See the
[table guide](../docs/markdown-tables.md). Build and install the matching
`--performance-probe` Debug APK before running it.

Search citation regression on a connected device uses an isolated Debug APK:

```text
python scripts/build_qa.py :app:assembleDebug --performance-probe --offline --max-attempts 1
python scripts/qa_markdown_citations.py --serial SERIAL --output build/reports/markdown-citation-device
```

Install the built `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` before
running the device script. It requires the isolated `renderperf` package and a
version matching local build metadata. It checks native/HTML rendering in both
themes, exact citation callbacks, table citations, long press, streamed completion,
literal code and scrolling stability. It uses synthetic sources, preserves the QA
app's data and restores the previous device stay-awake setting. See the
[repair and device record](../docs/markdown-citation-repairs-20261119.md).

These scripts use repository-relative paths; keep them with the source. They
write fixtures, reports and screenshots below `app/build/reports/`, which is
excluded from version control. Most browser checks require Node.js, Playwright
on Node's module search path, and Microsoft Edge (`channel: msedge`). The map
check also accepts `MAP_TEST_BROWSER` for a Chromium executable.

Generate the HTML fixtures with the corresponding JVM test before running a
browser script. For example:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*HtmlLoadingRegressionTest'
node scripts/verify-html-loading.cjs
```

| Script | Fixture producer / purpose |
| --- | --- |
| `verify-web-renderers.cjs` | `WebRendererRegressionTest`; syntax and mocked API checks, not browser QA |
| `verify-svg-renderer.cjs` | `RawSvgTest`; SVG viewport and export regressions |
| `verify-diagram-regressions.cjs` | `DiagramSourceTest`; Mermaid/railroad source recognition |
| `verify-geographic-renderer.cjs` | `WebRendererRegressionTest`; offline maps, fallback and resize |
| `verify-additional-renderers.cjs` | `AdditionalRendererTest`; music, chemistry, Vega and WaveDrom |
| `verify-html-dependencies.cjs` | `HtmlPreviewDependenciesTest`; author scripts/CDN dependencies stay disabled in static HTML |
| `verify-html-policy.cjs` | `HtmlRenderPolicyTest`; HTML/SVG/Markdown injection isolation and safe map/chart labels |
| `verify-html-loading.cjs` | `HtmlLoadingRegressionTest`; loading, failures and readable fallback |
| `verify-fullscreen-pan.cjs` | `WebViewPageTest`; pan, scale, reset and background toggle |
| `verify-terminal-preview.cjs` | `TerminalPreviewTest`; offline read-only xterm, ANSI, resize, input isolation and fallback; see the [feature guide](../docs/chat-terminal-preview.md) |
| `verify-geometry-preview.cjs` | `GeometryPreviewTest`; JSXGraph/SVG, bounded expression evaluation, gaps, sliders, zoom, animation lifecycle and CSP; see the [feature guide](../docs/math-plot-and-sigil.md) |
| `verify-pattern-preview.cjs` | `PatternPreviewTest`; real p5.js Canvas 2D, shared geometry, deterministic mandalas, roses/fractals, budgets, lifecycle, CSP and screenshot checks (Playwright + pngjs); see the [feature guide](../docs/procedural-patterns.md) |
| `verify-decorative-effects.cjs` | `DecorativeEffectsTest`; particle pixels, layer reveal, native environment constraints, adaptive quality, path reuse, export freeze and lifecycle; see the [performance guide](../docs/decorative-effects-and-performance.md) |
| `verify-geometry-appearance.cjs` | `GeometryAppearanceTest`; decorative-only backgrounds, actual alpha pixels, CDP pinch/pan/cancel, state retention and fullscreen layout; `geometry-gesture-helpers.cjs` provides shared touch input; see the [guide](../docs/geometry-background-and-gestures.md) |
| `verify-three-spike.cjs` | Debug-only `ThreeSpikeTest`; shared-geometry p5/Three comparison, GPU PNG, fallback visibility, context recovery and disposal; [feasibility report](../docs/threejs-feasibility-spike.md) |
| `verify-three-spike-device.cjs` | Isolated debug WebView CDP checks; pass the adb-forwarded port and a documented mode; `three-spike.init.gradle` keeps the test package separate from QA |
| `AndroidLatexProbe.java` | Compile with app classes and convert to DEX before running on Android; see the [LaTeX notes](../docs/latex-composer-fixes.md) |
| `katex-browser-global.cjs` | Build adapter sharing the page's KaTeX instance; required by the [bundled asset recipe](../docs/THIRD_PARTY_NOTICES.md) |

Browser tests intercept network requests and use bundled assets or fixtures.
They do not verify Android WebView lifecycle/GPU/touch behavior, nor do they
call a paid model. `node --check` verifies JavaScript syntax only.

## P0 development baseline device checks

Build the isolated renderer fixture:

```text
python scripts/build_qa.py :app:assembleDebug --init-script scripts/p0-baseline-regression.init.gradle --offline --max-attempts 1
```

The Debug application ID is `me.rerere.rikkahub.revised.baselineqa`. Install its
ARM64 APK explicitly, then run:

```text
python scripts/qa_baseline_alignment.py --serial <device-serial>
```

This drives `BaselineAlignmentActivity` using generated sample text, role/theme
buttons and exact UI text assertions. It checks user/assistant cache isolation,
soft line breaks, pasted source across light/dark themes, and literal inline
code. Results and screenshots go to `build/reports/p0-device/`.
The script does not access user conversations or clear the installed QA data.

### 语言学渲染

- `verify-linguistic-renderers.cjs`：读取 JVM 生成的生产 HTML，离线核对五类渲染、深浅色、大字体、RTL、图形边界与导出。
- `linguistic-qa.init.gradle`：独立 `.revised.linguisticqa` Debug 包与进程内 Kotlin 编译，不修改常用 QA 数据。
- `qa_linguistic_renderers.py`：ADB 外部驱动 Activity 启动、截图与源码 UI 检查，应用内断言使用生产组件；完成后恢复临时亮屏设置。构建与命令见 [语言学说明](../docs/linguistic-rendering.md)。

### 音乐学渲染

- `verify-music-renderers.cjs`：`MusicScoreRenderingTest` 生成生产 HTML；离线验证翻页、系统完整性、屏宽重排、MusicXML 功能和声、MEI 定量谱/纽姆谱、逐页 SVG 与整条消息导出。
- `music-qa.init.gradle`：独立 `.revised.musicqa` Debug 包；合成谱面与常用 QA 数据隔离。
- `qa_music_renderers.py`：通过 ADB 驱动 `MusicRenderingDeviceTest`，检查深浅色、翻页后整谱 PDF 页数和每页墨迹、Android 原生 XML/MXL 解析与模型附件上下文，收集截图/PDF并恢复亮屏设置。命令与结果见 [音乐学说明](../docs/music-rendering.md)。

### 局部字体与候选测字

- `generate_local_font_catalog.py [--check]`：从单一 manifest 生成/核对 Kotlin 与 CSS，并验证实际随包资源。计划中的 GB/TC 不触发下载或装载。
- `verify_chinese_font_plan.py --dependencies PATH`：复核 GB/TC Regular、TC Medium 的排除原因、共形字与 41 项 UVS；`--stage-device-assets` 只把已核验字库及 OFL 放入忽略的测试 APK 资产目录。
- `verify_japanese_font_plan.py --dependencies PATH --dependencies HARFBUZZ_PATH`：复核 Klee One / Hina Mincho Regular 1.100 的原文件、覆盖、NFC/NFD 实际整形、竖排特性和 UVS 缺口；`--stage-device-assets` 只暂存两款原字库及 OFL。`JapaneseFontPlanTest` 生成生产 HTML，`verify-japanese-fonts.cjs` 检查字体实际来源、系统回退、窄屏/主题/缩放和竖排。`qa_japanese_fonts.py --serial SERIAL` 驱动独立包原生及离线 WebView 测试；使用 `japanese-font-qa.init.gradle` 构建，勿与中文 init script 叠加。见[日语 P1](../docs/font-japanese-p1-20261205.md)。
- `verify-font-foundation.cjs`：读取生产夹具，检查跨 DOM 字簇、Ruby/代码隔离、实际字体、窄屏/深浅色、表格与导出准备。先运行 `LocalFontFoundationPageTest` 生成页面。
- `qa_font_foundation.py --serial SERIAL`：复用独立包签名/安装和测试框架，应用包固定为 `.revised.fontfoundationqa`；用 `font-foundation-qa.init.gradle` 构建。`capture_font_budget.py --serial SERIAL` 在前台合成文本中采集帧与 PSS，保持与退出后的无效采样分开。见[实施记录](../docs/font-foundation-and-chinese-preparation-20261205.md)。

- `verify-local-fonts.cjs <测试源码根目录>`：读取 `LocalFontStylesTest` 生成的生产页面，检查具体字体 ID、旧 ID 回退、代码隔离、链接、Unicode 与主题组合；见[局部字体说明](../docs/local-font-styles.md)。
- `test_font_candidates.py`：读取已下载、带 SHA-256 的测试字库，使用 FontTools 检查版本、Unicode cmap/UVS、Big5/HKSCS/JIS 等参考集合、地区字形合并与度量，生成离线测字页面；不下载字库或修改应用资源。
- `verify-font-candidates.cjs <报告目录>`：离线加载测字页面，核对原文与组合字符不变、PostScript 字体身份和实际字形来源，生成深浅色截图。运行方式与结果见[首轮测字](../docs/font-candidate-testing-20261204.md)及[TC/日文追加测字](../docs/font-tc-japanese-testing-20261204.md)。
- `test_latin_handwriting.py`：复用字库分析器，添加拉丁参考集合、NFC/NFD、IPA、现代/吠陀天城文语料和 HarfBuzz 整形断言。`verify-latin-handwriting.cjs <报告目录>` 核对深浅色、100%/130% 字号、实际字形来源与布局；见[拉丁手写首轮测字](../docs/font-latin-handwriting-round1-20261204.md)。只使用本机测试依赖，不加入应用。
- `test_latin_signatures.py`：第二轮 Dancing Script、Great Vibes、Alex Brush 本机测字，覆盖可变字重、连笔/合字/替代字形、NFC/NFD 与花体墨迹边界；`verify-latin-signatures.cjs <报告目录>` 验证实际字体来源、基线、深浅色及 100%/130% 缩放并生成对照图。见[连笔与签名测字报告](../docs/font-latin-signatures-round2-20261205.md)，只读本地字库，不安装到应用或系统。
- `test_latin_brush.py`：第三轮 Sriracha、Caveat Brush、Courgette 本机测字，复用既有覆盖与 HarfBuzz 分析，追加泰文组合、真实特性开关与墨迹边界。`verify-latin-brush.cjs <报告目录>` 核对 320px/440px、深浅色、100%/130% 字号、实际字体来源及拉丁/泰文基线，生成截图和对照图；见[刷笔与记号笔测字报告](../docs/font-latin-brush-round3-20261205.md)。不下载字体或修改应用资源。
- `test_latin_calligraphy.py`：第四轮 Beau Rivage、Mea Culpa 本机测字，分开检查默认与装饰字形、越南语 NFC/NFD、连笔与留白。`verify-latin-calligraphy.cjs <报告目录>` 验证 320px/440px、深浅色、100%/130% 字号和真实字体来源，并通过实际 DOM 截图像素检查 `ss01/salt` 边界；复用 Playwright 自带 PNG 读取器。见[华丽书法测字报告](../docs/font-latin-calligraphy-round4-20261205.md)，不修改应用资源。
- `test_latin_gothic_reference.py`：第五轮 Pirata One、UnifrakturMaguntia、Literata、Alegreya Sans，读取全部静态字重/斜体，测试 Literata 轴边界、历史合字与扩展文字覆盖。`verify-latin-gothic-reference.cjs <报告目录>` 验证实际字体、原生样式、光学尺寸、深浅色和字距下必要/普通合字的区别。见[哥特与扩展拉丁参考测字](../docs/font-latin-gothic-reference-round5-20261205.md)，不修改应用资源或字体映射。
- `test_historical_font_candidates.py --round 6/7`：使用固定 UCD 18、原字库与既有日文候选，分别完成变体假名混排、Runic 全字符/ZWJ 合字/方向与镜像测字。`verify-historical-font-candidates.cjs <报告目录>` 验证真实字体、选区、竖排滚动、深浅色与窄屏布局，并生成原字库对照图；`--comparison-only` 只重建对照图。见[第六轮](../docs/font-hentaigana-mixing-round6-20261205.md)与[第七轮](../docs/font-runic-round7-20261205.md)。仅使用本地已准备资源，不下载或接入应用。


### 正式随包局部字体

- `generate_local_font_catalog.py --check` 验证生产字库及原 OFL 摘要，生成 Kotlin、CSS 和浏览器语言目录。
- `BundledLocalFontsTest` 生成生产夹具；`verify-bundled-fonts.cjs` 核对四款新字体与 Caveat 的真实来源、纯文本/语言规则、公式和 Emoji 回退、窄屏/深浅色/缩放及选择。
- `bundled-font-qa.init.gradle` 仅隔离包名，不注入测试字库。`qa_bundled_fonts.py --serial SERIAL` 运行主 APK 中真实字库的原生与 WebView 验证。
- `verify_chinese_font_plan.py` / `verify_japanese_font_plan.py` 仍可复核原文件；新报告默认写入 `build/bundled-fonts-20261205/`，避免覆盖历史前置证据。
- `font_cmap.py` 为生成器提供标准库实现的 cmap/UVS 读取；`verify_local_font_glyphs.py --dependencies PATH --dependencies HARFBUZZ_PATH` 使用已有 FontTools/HarfBuzz 独立比对真实 glyph ID，不下载字体。
- `LocalFontGlyphPolicyTest` 生成区域与覆盖策略夹具，`verify-local-font-glyphs.cjs` 验证实际字体、五种外层语言下的像素稳定性及整段回退。`qa_bundled_fonts.py` 还通过 Android 实际整形核验原字库 SHA-256。见[字形一致性](../docs/local-font-glyph-consistency-20261205.md)。

当前契约见[正式接入记录](../docs/bundled-local-fonts-20261205.md)。早期 `verify-local-fonts.cjs` 的混排断言已按纯文本规则更新，历史测试次数仍属于各自时点。
