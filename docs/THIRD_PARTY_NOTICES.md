# Third-Party Notices

## Selected upstream Android code (2026-12-10)

The `oauth` module and selected request, persistence, MCP and stability fixes
derive from [RikkaHub 2.5.6](https://github.com/rikkahub/rikkahub/tree/447bb7e89710d31f1204d7a2973baa19fdbd5b28),
under the upstream AGPL-3.0 terms. Original authors retain their copyright.
The integration adapts module dependencies, local database settings, callback
discovery and existing app behavior; it is not an unmodified upstream snapshot.
The fixed source commits and local differences are listed in
[the integration record](upstream-selected-integration-20261210.md) and
[commit index](upstream-2.5.6-commit-index-20261210.json). The root LICENSE and
NOTICE continue to apply. No fonts or new browser libraries are added by this batch.

## Offline entertainment and civil-time data (2026-12-05)

- Tyme Kotlin/JVM **1.5.2**, MIT, by 6tail: the unmodified JAR is in
  `third_party/tyme4kt/`; its license and SHA-256 manifest accompany it.
  The APK also includes `html/renderers/entertainment-v1/Tyme-LICENSE`.
- Astronomy Engine **2.1.19**, MIT, and `@astrodraw/astrochart` **3.0.2**, MIT:
  unmodified browser distributions, original notices and file hashes are in
  `html/renderers/entertainment-v1/`. App-owned calculator/presentation adapters
  are separate; the chart library is not an ephemeris calculator.
- Civil-time transitions are generated from PSF `tzdata` **2026.6**, containing
  IANA **2026f**, for UTC 1899 through 2101 inclusive. The data file, source
  archive hash, generation format and original Apache notices are packaged as
  Java resources in `timezones/`. IANA source data is public domain; the tzdata
  distribution's Apache notices remain included. The app-owned finite-table
  generator is `scripts/prepare_time_zones.py`; no Python runtime is bundled.
  Generation reads the pinned archive directly, not the build host's timezone
  database. This scoped resolver does not replace Android's global time rules.

See [entertainment rendering](entertainment-rendering-20261205.md) and
[civil-time rules](time-zone-rules-20261205.md) for sources and limitations.

This document covers third-party browser and text-generation assets copied into
`app/src/main/assets/html/` and `app/src/main/assets/text-generators/`. These components are not relicensed as AGPL-3.0;
their original license terms continue to apply. The referenced license files
are also stored under `app/src/main/assets/html/licenses/` so they are included
in Android application packages.

## Bundled Assets

### Provider icons (2026-12-04)

`icons/tencent-color.svg`, `icons/kling-color.svg`, and `icons/bailian-color.svg` come unmodified from
`@lobehub/icons-static-svg` **1.107.0** (MIT). The fixed npm archive integrity
and file hashes are recorded in `icons/lobehub-additions.json`; the original
copyright and MIT terms are bundled in `icons/LobeHub-LICENSE.txt`.
Source: [LobeHub Icons](https://github.com/lobehub/lobe-icons/tree/979a584b5e04a0354532c3ec296092ce57d9a9c9).

### Offline text-generation tools (2026-12-03)

`@dropecho/langgen` **0.7.1** is bundled as its original ESM distribution under
`text-generators/langgen-0.7.1/`, with Benjamin Van Treese's MIT notice and the
fixed archive/file digests in its manifest. The app-owned seed/history adapter
is separate from upstream code.

Lexiconlang uses fixed MIT packages: `core` **0.2.0**, `language` **0.3.0**,
`fantasy` **0.4.0**, `grammar` **0.2.0**, and `markov` **0.2.0**. The bundled
distribution under `text-generators/lexicon-v1/` is explicitly maintained as
**rikkahub-lexicon-1**, with fixes for sampling bounds, bounded whole-word
phonotactics, shared vocabulary, and consistent NPC culture. It is not an
unmodified upstream release. Every package's full MIT notice is retained;
the manifest records both original and final SHA-256 values, and `changes.patch`
records the algorithm changes. Sibling ESM import paths are resolved locally.
See [integration and supported API scope](lexiconlang-integration.md).

### Tracery playful grammar generation (2026-11-30)

The dedicated `tracery` renderer uses the **unmodified tracery-grammar 2.8.4**
source, packaged by v21 from Kate Compton's Tracery project. It is not the
unrelated npm package named `tracery`. The app-owned Worker and UI adapters are
separate files; no package lifecycle scripts, recursive npm dependencies,
author callbacks or network services are used.

Fixed archive: `https://registry.npmjs.org/tracery-grammar/-/tracery-grammar-2.8.4.tgz`.
Pinned npm integrity and every selected asset's SHA-256/size are recorded in
the [packaged manifest](../app/src/main/assets/html/renderers/tracery-v1/manifest.json).

The npm package metadata declares **ISC**, but its archive has no LICENSE
file. That original `package.json` and README are retained alongside the
source. The original galaxykate/tracery project provides **Apache-2.0**;
its complete `LICENSE.MD` from fixed commit
`11db07cb8e3564477de7b9d1eef0b5bb5bd6f391` is also included as
`html/renderers/tracery-v1/galaxykate-Apache-2.0.txt`. These distinct declarations
are preserved rather than claiming the work is dual-licensed. Original author
attribution is retained: Kate Compton (packaged by v21). Source and notice
files remain separately replaceable. See [format and runtime boundaries](tracery-rendering.md).

### Offline sky rendering (2026-11-30)

The dedicated `sky_map` renderer packages **d3-celestial 0.7.35**, its bundled
**D3 3.5.17**, and **MapLibre GL JS 6.4.1** under `html/renderers/sky-v1/`.
Vendor script/module/CSS bytes are unchanged. Full upstream BSD notices and
MapLibre's additional notices are in that directory's `licenses/`, alongside
the original d3-celestial README and data-format documentation. No Mapbox token,
online styles, tiles, glyph service, sprites or CDN is used. MapLibre's worker
and its shared module are deployed together, and loaded only for the GL view.

Fixed archives:

- `https://registry.npmjs.org/d3-celestial/-/d3-celestial-0.7.35.tgz`
- `https://registry.npmjs.org/maplibre-gl/-/maplibre-gl-6.4.1.tgz`

The [packaged inventory](../app/src/main/assets/html/renderers/sky-v1/manifest.json)
records pinned npm SHA-512 integrity and every selected file's SHA-256, size and
archive member. `scripts/vendor_sky_assets.py` verifies that inventory offline;
`--fetch` is an explicit development-time operation, never an app behavior.
The separately supplied D3 notice is from its immutable `v3.5.17/LICENSE`, read
through AnySearch when direct access to raw.githubusercontent.com failed.

Scientific data retain their own source attribution; the library BSD license
does not relicense upstream scientific catalogues. `stars.6.json` contains
5044 XHIP-derived positions/magnitudes (Anderson & Francis 2012, VizieR V/137D),
`constellations.lines.json` contains 89 line features derived from the upstream
IAU constellation illustrations, and `mw.json` contains five Milky Way outline
layers credited upstream to José R. Vieira. The original upstream source list
is preserved in `sky-v1/licenses/d3-celestial-0.7.35-README.md`. These reference
layers are not survey imagery, official constellation boundaries or a precision
astrometry service. No translated star-name datasets or deep-sky catalogues are
bundled. See [implementation and offline boundaries](offline-sky-rendering.md).

### Offline ECharts map data (2026-09-09)

`html/maps/china.json` and `html/maps/world.json` are unchanged data files from
the Apache ECharts 4.9.0 npm distribution, under its Apache-2.0 license (packaged
as `html/licenses/echarts-maps-4.9.0-Apache-2.0.txt`). The China file uses ECharts'
UTF8Encoding format; ECharts decodes it when registering the map. These are the
historical visualization boundaries supplied with that version, not a current
administrative boundary database. Explicit user-supplied geometry takes priority.

| Asset | Fixed source | SHA-256 |
| --- | --- | --- |
| `maps/china.json` | `https://cdn.jsdelivr.net/npm/echarts@4.9.0/map/json/china.json` | `d392f651a48e6213c9bfc83f406711069de296c17f426cffc0ad1148078ee226` |
| `maps/world.json` | `https://cdn.jsdelivr.net/npm/echarts@4.9.0/map/json/world.json` | `049b334579e5a42d5d16c72d014d380e048e39fc1504049f212acb589484d2fa` |

### Rendering libraries

| Local asset | Component/version | License | Immutable source | SHA-256 |
| --- | --- | --- | --- | --- |
| `mermaid.min.js` | Mermaid 10.9.8 | MIT | `https://cdn.jsdelivr.net/npm/mermaid@10.9.8/dist/mermaid.min.js` | `be7ad45eafe33b6753d65e0b020dbcf041dd7d54264053bd3f942d2ce01c823d` |
| `renderers/abcjs-basic-min.js` | ABCJS 6.2.2 | MIT | `https://cdn.jsdelivr.net/npm/abcjs@6.2.2/dist/abcjs-basic-min.js` | `059b1bcc67998ac89dd7fa3575aef49855ed31fd0a1d00354d34430436a91ae3` |
| `renderers/atom-one-dark.min.css` | highlight.js 11.9.0, Atom One Dark theme | BSD-3-Clause | `https://cdn.jsdelivr.net/gh/highlightjs/cdn-release@11.9.0/build/styles/atom-one-dark.min.css` | `4237ffca7ce6aadb438c457e0a675b125c534bbdda5b87f41f3a1495603bcc9b` |
| `renderers/echarts.min.js` | Apache ECharts 5.5.0 | Apache-2.0; bundled d3 portions under BSD-3-Clause | `https://cdn.jsdelivr.net/npm/echarts@5.5.0/dist/echarts.min.js` | `42f8329d989b6f6539dd2b15bbdf0d82025762ac112fbb60dc57b27d7bcf3946` |
| `renderers/highlight.min.js` | highlight.js 11.9.0 | BSD-3-Clause | `https://cdn.jsdelivr.net/gh/highlightjs/cdn-release@11.9.0/build/highlight.min.js` | `837a6fa5b0c736b52bbde2b2b6190f305da3fc9ed41681db5321507057b5c846` |
| `renderers/leaflet.css` | Leaflet 1.9.4 | BSD-2-Clause | `https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.css` | `a7837102824184820dfa198d1ebcd109ff6d0ff9a2672a074b9a1b4d147d04c6` |
| `renderers/leaflet.js` | Leaflet 1.9.4 | BSD-2-Clause | `https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js` | `db49d009c841f5ca34a888c96511ae936fd9f5533e90d8b2c4d57596f4e5641a` |
| `renderers/railroad-diagrams.css` | Railroad Diagrams 1.0.0 | CC0-1.0 | `https://cdn.jsdelivr.net/npm/railroad-diagrams@1.0.0/railroad-diagrams.css` | `cbffdbb716d877d9cb2353dd57c95f47770fd6a770f827e1b999f2e9b81e9fb1` |
| `renderers/railroad-diagrams.js` | Railroad Diagrams commit 736dec7 | CC0-1.0 | `https://github.com/tabatkins/railroad-diagrams/blob/736dec7cc847530ab7d498b1a3331e61b1752ada/railroad.js` | `6fe4cf84a9bd9ca56edd1316923ff8b711a21d2c7d6d174d72fa345d95b977ec` |

The Mermaid file is derived from the official 10.9.8 distribution and differs
only in 18 whitespace bytes; all non-whitespace content is identical. The seven
other original assets retain the recorded fixed-version bytes. Railroad JS now
uses the pinned source commit above with a browser wrapper: ESM exports are
removed and public constructor factories are exposed globally, including Stack.
The stylesheet remains at 1.0.0 and the CC0 license continues to apply. The hash
in its row identifies the packaged wrapper, not the upstream source file.

## Copyright and Attribution

- Mermaid: Copyright (c) 2014-2022 Knut Sveidqvist.
- ABCJS: Copyright (c) 2009-2023 Paul Rosen and Gregory Dyke.
- Apache ECharts: Copyright 2017-2024 The Apache Software Foundation. It
  includes identified d3 portions, Copyright 2010-2016 Mike Bostock.
- highlight.js and the packaged Atom One Dark stylesheet: Copyright (c) 2006
  Ivan Sagalaev and contributors.
- Leaflet: Copyright (c) 2010-2023 Volodymyr Agafonkin and Copyright (c)
  2010-2011 CloudMade.
- Railroad Diagrams: Tab Atkins Jr. and contributors dedicated the project
  files to the public domain under CC0-1.0.

## Packaged License Files

- `licenses/mermaid-10.9.8-MIT.txt`
- `licenses/abcjs-6.2.2-MIT.txt`
- `licenses/echarts-5.5.0-Apache-2.0.txt`
- `licenses/echarts-5.5.0-NOTICE.txt`
- `licenses/echarts-5.5.0-d3-BSD-3-Clause.txt`
- `licenses/highlight.js-11.9.0-BSD-3-Clause.txt`
- `licenses/leaflet-1.9.4-BSD-2-Clause.txt`
- `licenses/railroad-diagrams-1.0.0-CC0-1.0.txt`

The Gradle dependency graph is not enumerated in this static-asset notice.
Before distributing an APK/AAB, generate and review a dependency-license report
for the exact release variant and preserve any additional notices required by
those dependencies.

## Additional renderer assets (2026-09-09)

The user-supplied files below are copied without changes; `index.min.js` is
renamed to `graphviz.min.js` to identify its module. Versions were checked from
bundle exports/headers. `SmilesDrawer.Version` is 2.4.1; its bundled chroma code
also contains a separate 2.4.2 version string.

| Local asset under `html/renderers` | Component | License | SHA-256 |
| --- | --- | --- | --- |
| `graphviz.min.js` | @hpcc-js/wasm-graphviz 1.29.0, embedded Graphviz 16.1.0 | Apache-2.0 wrapper; EPL-2.0 Graphviz | `ba9b08b9a8c96613075c7b4f6c49512e04ddc6ce2e9cc20675837b976fe6caab` |
| `wavedrom.min.js` | WaveDrom 3.1.0 | MIT | `eba17f2bd0e72ba737c65f5488a75657d3592f6b0a59aff2a43870439ae6fee5` |
| `vega-embed.js` | Vega Embed 7.2.0 | BSD-3-Clause | `b69eac2846a0061683b7e03501790fb0bcbdb851c797c6baf3417c9d8852819e` |
| `smiles-drawer.js` | SmilesDrawer 2.4.1 | MIT; embedded chroma notices preserved in bundle | `6b0397cd52a708eeafb995f191d6d972449377e5603ae603cb210f537666fddc` |
| `opensheetmusicdisplay.js` | OpenSheetMusicDisplay 2.1.2 | BSD-3-Clause; dependencies retain their licenses | `888b744196665ab10dba7ee311784deea9e1c545cf60b6089d455afec6b50a3f` |
| `jquery.min.js` | jQuery 3.6.4, supplied utility, not loaded by renderers | MIT | `a0fe8723dcf55da64d06b25446d0a8513e52527c45afcb37073465f9c6f352af` |

Required fixed-version dependencies fetched from official npm distributions:

| Asset | Source | SHA-256 |
| --- | --- | --- |
| `wavedrom-skin.js` | `https://cdn.jsdelivr.net/npm/wavedrom@3.1.0/skins/default.js` | `7ddb9cfd9b339397b35b0b36b889d8fc02d656622b995e954e05dbb184917852` |
| `vega.min.js` | `https://cdn.jsdelivr.net/npm/vega@6.4.0/build/vega.min.js` | `8f6a3587cf8d4f42c7e08120e3eb05d067e746d554e39d2dcf52acc0bd5ba28f` |
| `vega-lite.min.js` | `https://cdn.jsdelivr.net/npm/vega-lite@6.4.3/build/vega-lite.min.js` | `35a9821df838825b05a6a73e9414b58747a1b18321583858ed903c66393a5c7e` |

License texts are packaged in `html/licenses`: `wavedrom-3.1.0.txt`,
`graphviz-wasm-1.29.0.txt`, `graphviz-16.1.0-EPL-2.0.txt`, `vega-6.4.0.txt`,
`vega-lite-6.4.3.txt`, `vega-embed-7.2.0.txt`, `smiles-drawer-2.4.1.txt`,
`opensheetmusicdisplay-2.1.2.txt`, `jquery-3.6.4.txt`, `jszip-3.10.1.txt`,
`vexflow-1.2.93.txt`, `loglevel.txt` and `typescript-collections-1.3.3.txt`.
Graphviz's corresponding source is available at
`https://gitlab.com/graphviz/graphviz/-/tree/16.1.0`; the wrapper source is
`https://github.com/hpcc-systems/hpcc-js-wasm` and npm package
`@hpcc-js/wasm-graphviz@1.29.0`. The repository's small `graphviz-worker.js`
adapter is separate from these unmodified vendor assets.

## Offline whole-message HTML preview

All URLs in this table are fixed npm package distributions under
`https://cdn.jsdelivr.net/npm/`. Scripts/styles live in `html/renderers`.

| Asset | Source suffix | License | SHA-256 |
| --- | --- | --- | --- |
| `markdown-it.min.js` | `markdown-it@14.0.0/dist/markdown-it.min.js` | MIT | `bcdac8ec17bb3afb710adf35a50162c28b8f7d6ebfd5d7e59b808002a1391995` |
| `markdown-it-task-lists.min.js` | `markdown-it-task-lists@2.1.1/dist/markdown-it-task-lists.min.js` | ISC | `4f3b23f41bb3787957da2602fbccc4df0d017928c1fce62583159e096b832a81` |
| `katex.min.js` | `katex@0.16.8/dist/katex.min.js` | MIT | `d4f0ea25c4ccb7986b229d6427794b7063cf3209b0376cf5a64bfc4dd7918c95` |
| `mhchem.min.js` | `katex@0.16.8/dist/contrib/mhchem.min.js` | bundled notices retained | `f0ca03df194b8c3d6017ff455db6a0ef98857905663fa311a6cded788b15340b` |
| `markdown-it-katex.source.js` | `@vscode/markdown-it-katex@1.1.2/dist/index.js` | MIT | `27f34d152f9773e5f7200effaab9157bbd2669409e85a0a5faa86ff85c05f1f9` |

`katex.min.css` and all 60 referenced files under `fonts/` come from the same
KaTeX 0.16.8 distribution. License files are packaged under `html/licenses`:
`markdown-it-14.0.0.txt`, `markdown-it-task-lists-2.1.1.txt`, `katex-0.16.8.txt`
and `markdown-it-katex-1.1.2.txt`.

`markdown-it-katex.js` is generated from the preserved source with esbuild
0.25.12, `--bundle --format=iife --global-name=markdownItKatex --target=chrome74`
and `--alias:katex=./scripts/katex-browser-global.cjs`. The adapter shares the
page's KaTeX instance so the mhchem extension remains available. Its SHA-256 is
`a3beaaf7c426689b8d600f266ef6bb70591a38e8a2cbdd0a14573955eacf653e`.

## Read-only terminal preview (2026-09-23)

These unchanged, pinned npm distributions are packaged for the Android chat's
read-only terminal renderer. They are not automatically injected into arbitrary
HTML previews, and no socket/PTY attachment addon is included. The previously
shared `xterm.min.js` 5.3.0 file is not the bundled runtime.

| Local asset under `html/renderers` | Component/version | Fixed source | SHA-256 |
| --- | --- | --- | --- |
| `xterm-6.0.0.js` | @xterm/xterm 6.0.0 | `https://cdn.jsdelivr.net/npm/@xterm/xterm@6.0.0/lib/xterm.js` | `14903579ff54664cd72f8e8699e6961a6272c21863ec1c3b118cdc8af5d4a972` |
| `xterm-6.0.0.css` | @xterm/xterm 6.0.0 | `https://cdn.jsdelivr.net/npm/@xterm/xterm@6.0.0/css/xterm.css` | `854a7c0fb70e8b1a083c16797ab827299fb18744f5ad34f227b48337e33293c6` |
| `xterm-addon-fit-0.11.0.js` | @xterm/addon-fit 0.11.0 | `https://cdn.jsdelivr.net/npm/@xterm/addon-fit@0.11.0/lib/addon-fit.js` | `ba3ea256ce0620a0992a197d6c9baea64823fc93d8da07a9e366ca9943c18527` |

Both packages use the MIT license. Full notices are packaged in
`html/licenses/xterm-6.0.0-MIT.txt` and
`html/licenses/xterm-addon-fit-0.11.0-MIT.txt`, taken from the respective npm
package's `LICENSE` file. They retain attribution to the xterm.js authors,
SourceLair Private Company and Christopher Jeffrey as specified upstream.
The project's `terminal-preview.js` adapter is separate from these vendor files.
`TerminalPreviewTest` checks all three vendor hashes and the license presence.

## JSXGraph math renderer (2026-09-24)

The dedicated `math_plot` renderer packages the unchanged JSXGraph 1.13.3
browser distribution. JSXGraph is dual-licensed MIT / LGPL-3.0-or-later; this
distribution uses the MIT option and retains the original bundle header and
full `LICENSE.MIT` text at `html/licenses/jsxgraph-1.13.3-MIT.txt`.
It is not injected into arbitrary HTML and the JSXGraph/JessieCode scripting
interfaces are not exposed to model input. No npm install or recursive package
dependencies are needed at runtime.

| Local asset under `html/renderers` | Fixed source | SHA-256 |
| --- | --- | --- |
| `jsxgraph-1.13.3.js` | `https://cdn.jsdelivr.net/npm/jsxgraph@1.13.3/distrib/jsxgraphcore.js` | `4e196b10dc77e22ec0eda897e0271636edf8dadd91d76cc2cf2e136c61c35537` |
| `jsxgraph-1.13.3.css` | `https://cdn.jsdelivr.net/npm/jsxgraph@1.13.3/distrib/jsxgraph.css` | `86e8f917ba2b4bc1b979375808cc4d1aeda8b0fddb4b23a96cfee9ccc870b8b8` |

The MIT notice comes from `https://cdn.jsdelivr.net/npm/jsxgraph@1.13.3/LICENSE.MIT`.
Upstream source and documentation: [JSXGraph repository](https://github.com/jsxgraph/jsxgraph)
and [API reference](https://jsxgraph.org/docs/). Package metadata was checked at
`https://registry.npmjs.org/jsxgraph/1.13.3`. The project's mathematical AST,
sampling code, SVG sigil generator and `geometry-preview.js` controller are
separate from the vendor distribution. `GeometryPreviewTest` checks the vendor
hashes and packaged license.

## p5.js decorative patterns

The dedicated `pattern` renderer bundles the unmodified **p5.js 1.11.11**
browser distribution, licensed LGPL-2.1. It is not injected into author HTML,
math_plot or sigil. Only app-owned Canvas 2D drawing code invokes it; user p5
sketches, p5.sound, camera/microphone access and WebGL are not enabled.
The previously shared temporary p5.js 1.9.0 file is not used.

| Local asset under `html/renderers` | Fixed source | SHA-256 |
| --- | --- | --- |
| `p5-1.11.11.min.js` | `https://unpkg.com/p5@1.11.11/lib/p5.min.js` | `1343f616bf9914da8253faae00201ea5f72772916998bc6add4c2a07e00a662c` |

Version and license metadata were checked at
`https://registry.npmjs.org/p5/1.11.11`. The original version header is retained.
The full license from `https://unpkg.com/p5@1.11.11/license.txt` and provenance
notice are packaged as `html/licenses/p5-1.11.11-LGPL-2.1.txt` and
`html/licenses/p5-1.11.11-NOTICE.txt`. The jsDelivr download timed out; the
successful file is from unpkg's fixed version of the same npm package.

Corresponding upstream source and build instructions are available at
[p5.js v1.11.11](https://github.com/processing/p5.js/tree/v1.11.11), with a
[source archive](https://github.com/processing/p5.js/archive/refs/tags/v1.11.11.tar.gz).
The [readable browser bundle](https://unpkg.com/p5@1.11.11/lib/p5.js) is also
available. Redistributors must retain the LGPL notices and fulfill the
corresponding-source and library-modification requirements when publishing
binary packages; listing an upstream URL alone is not a substitute for those
distribution obligations. The library remains a separate asset, not merged
into application-owned scripts. `PatternPreviewTest` checks its pinned hash
and license presence. App adapters and shared geometry code are separate files.


## Verovio MEI engraving (2026-11-21)

Verovio 6.4.1, LGPL-3.0-only, is bundled as two **unmodified, separately replaceable**
ES modules under `html/renderers/verovio-6.4.1/`. The app-owned Worker and pagination
host are separate source files. Only an MEI preview loads the WASM module; rendering
runs in a disposable Worker. Existing ABC / numbered notation / MusicXML do not
load Verovio. No Humdrum build is included.

| Asset | Bytes | SHA-256 |
| --- | --- | --- |
| `verovio.mjs` | 25,815 | `0659cecb1f4c70ab47773f51f4bfd30a7c17273a0b8075cb4dc6407974ad1338` |
| `verovio-module.mjs` | 7,400,749 | `50939c8976c90992c9e20521424d9128066daa0b219ca86bad1578f2dc6eb013` |

Binary source: https://registry.npmjs.org/verovio/-/verovio-6.4.1.tgz

Exact corresponding source: https://github.com/rism-digital/verovio/tree/fbe8f4695ab0a123cb096e0cf92354b44f7a2fb8

`html/renderers/verovio-6.4.1/NOTICE.txt` accompanies the assets in the APK, identifies
the corresponding source and explains replacement/rebuilding. Both upstream
`COPYING` (GPL v3) and `COPYING.LESSER` (LGPL v3) are included in `html/licenses/`
as `verovio-6.4.1-GPL-3.0.txt` and `verovio-6.4.1-LGPL-3.0.txt`. The main app's source
and Android build files permit rebuilding a separate install with modified assets;
no library hash check prevents replacement. Preserve these notices, corresponding
source access and build instructions with any future binary distribution.


## Bundled Chinese and Japanese local fonts (2026-12-05)

The app includes unmodified Regular 400 originals of LXGW WenKai GB 1.530,
LXGW WenKai TC 1.530, Klee One 1.100 and Hina Mincho 1.100 under SIL OFL 1.1.
Each original license is packaged next to its TTF as `<font-file>.OFL.txt` in
`html/renderers/fonts/`. Copyright and reserved font names remain in those
original notices; no subsetting, renaming or glyph editing is performed.

Exact versions, sources, file sizes, SHA-256 hashes and license hashes are recorded
in [local-fonts-manifest.json](../app/src/main/assets/html/renderers/local-fonts-manifest.json).
Klee/Hina use the pinned Google Fonts revision
`3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`; LXGW files use the recorded v1.530
release assets. Caveat and the existing symbol/Emoji fonts keep their previous
sources and licenses. See the [integration guide](bundled-local-fonts-20261205.md)
for language/content restrictions and known glyph limitations.
