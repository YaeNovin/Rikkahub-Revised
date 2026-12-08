# 八字扩展候选库检索与本机验证

日期：2026-12-08。承接[八字排盘复核与扩展方向](bazi-rendering-expansion-review-20261208.md)，使用 AnySearch、Tavily、DeepSeek 交叉检索，并运行固定版本的 JVM、C++、Node 和离线浏览器测试。本轮新增验证脚本与文档，没有接入新的生产依赖、修改盘面算法或进行真机测试。

后续已完成[Tyme 基础增强](bazi-foundation-20261208.md)；本篇保留候选库评估时点的结果与限制。

结论：**先扩展现有 Tyme；Lunisolar/char8ex 作为可选神煞候选；sxtwl 作为开发对照；GitHub bazi-engine 暂作研究参考。** 已有库能够覆盖相当一部分扩展，无需立即更换排盘引擎。

## 候选清单

| 库与本次固定版本 | 可以解决的部分 | 授权与 Android 适配 | 本次定位 |
| --- | --- | --- | --- |
| [Tyme Kotlin/JVM 1.5.2](https://github.com/6tail/tyme4kt) | 干支关系、节令月、小运、大运、农历转换、三柱、四种起运算法 | MIT；项目已包含 JVM JAR，无需新增运行时 | 主引擎，优先复用 |
| [Lunisolar 2.6.0](https://github.com/waterbeside/lunisolar) + [char8ex 0.2.5](https://lunisolar.js.org/guide/plugins/char8ex.html) | 四柱十神、藏干十神、个人神煞、纳音、旬空、胎元/命宫/身宫 | 核心 GPL-3.0；独立插件 MIT。可离线打包到 WebView，但组合不能整体标为 MIT | 神煞和规则来源候选，先处理边界与版本差异 |
| [sxtwl 2.0.7](https://pypi.org/project/sxtwl/2.0.7/) / [sxtwl_cpp](https://github.com/yuangu/sxtwl_cpp) | 农历、闰月、干支、节气时刻、四柱反查 API | C++，可经 JNI/SWIG 对接；PyPI 元数据写 BSD，但本次源码包没有完整 LICENSE，分发授权仍需复核 | 开发期历法与节气对照，不增加 JNI 维护成本 |
| [ruanxiaoer888/bazi-engine v1.3.20](https://github.com/ruanxiaoer888/bazi-engine/tree/f0d976c67e3d785cd5f3b6533a172dccdd05a9f9) | 神煞、关系、加权五行、旺衰/格局、喜忌、规则解读、大运、内置城市经度表 | JS 可离线执行；代码 MIT，内联规则/数据 CC BY-NC-SA 4.0，不能当作纯 MIT 库直接打包 | 比较字段与交互思路，暂不接入 |
| [lunar-javascript 1.7.8](https://github.com/6tail/lunar-javascript) | 历法、四柱、晚子时两种规则等 | MIT；项目早期评估已有这一版本，与 Tyme 同作者 | 保留开发对照，不并行维护第二套生产排盘 |

这些主要是**计算库**，不是可直接替换现有卡片的原生 Android UI 库。浏览器截图中的表格是本次验证界面，不能视为候选库原生提供的盘面。

### 版本与依赖陷阱

- 独立 `char8ex 0.2.5` 需要 `@lunisolar/plugin-takesound >=0.1.0` 和 `@lunisolar/utils ^0.0.2`。本轮分别固定为 **0.1.2 / 0.0.2**；`^0.0.2` 不包含 utils 0.6.1，不能直接全部升级为 latest。
- Lunisolar 自带的 `plugins/char8ex` 与独立 npm 包不是同一份规则结果，不能混用或只记录核心版本。
- npm 的 **`bazi-engine 0.1.0`** 不是本次 GitHub 项目。检索时所见包依赖还含 `bazi-terms:workspace:*`；本轮没有安装或执行它。GitHub 候选按仓库和 commit 获取，不能用同名 npm 包代替。
- 本机 Python 为 3.14.7，另有 3.12.14；sxtwl 2.0.7 的 Windows wheel 未覆盖它们。本轮使用已有 MSVC 编译其原始 C++ 核心，**不代表 Python wheel 已安装验证**。

## 本机验证结果

### 1. 现有 Tyme 已经能做哪些扩展

固定项目实际使用的 JAR，先核对 SHA-256，再运行 74 项检查，全部通过：

- 十天干五合配对、十二地支六合/冲/害；检查配对对称性。
- `Default`、`China95`、`LunarSect1`、`LunarSect2` 四种起运 Provider，分别运行男女样本，提取三步大运和三步小运。
- 2024 年十二个节令月；农历 2023 闰二月初一到公历 2023-03-22 的转换。
- 不提供时柱的 `ThreePillars` 数据对象；无效公历日期拒绝。
- 本机独立进程中，修改 Provider 后均在 `finally` 恢复。这不替代应用现有的同步事务锁，也未验证多线程并发。

起运算法确实存在可展示的差别。例如合成男性样本 `2000-02-29 12:00`：

| Provider | 本次输出的交运时刻 |
| --- | --- |
| Default | 2001-11-12 01:20:00 |
| China95 | 2001-11-11 12:00:00 |
| LunarSect1 | 2001-11-08 12:00:00 |
| LunarSect2 | 2001-11-12 00:00:00 |

这适合做“采用规则与差异”的比较面板，不能解释成某个算法已经获得更高客观精度。六合/五合配对也不等于具体命盘已成功合化。

### 2. 四柱普通样本与边界

准备 **115 个不同输入**：108 个普通午间日期（9 个年份 × 12 个月），5 个晚子时/闰日样本，2 个立春前后 60 秒样本。在 `UTC`、`Asia/Shanghai`、`America/New_York` 三个独立 Node 进程重跑，不修改系统时区。

| 实现 | 每个运行时区成功执行的普通日期 | 普通日期四柱与 Tyme 的差异数 |
| --- | --- | --- |
| Lunisolar，分别测试 `isUTC:true/false` | 各 96 / 108 | 0，但另 12 个样本异常，不能记作一致 |
| lunar-javascript，sect 1 | 108 / 108 | 0 |
| GitHub bazi-engine | 108 / 108 | 0 |
| sxtwl 日级干支 API | 108 / 108 | 0 |

边界不能按上述普通样本推断：

- **Lunisolar 2100 年异常：**本次 12 个逐月样本全部在完整排盘路径抛出 `Cannot read properties of undefined (reading 'toString')`。源码虽声明上限 2100，不能据此认为完整 char8ex 链路可用到该年。
- **Lunisolar UTC 路径受宿主时区影响：**相同显式钟面字符串配 `isUTC:true`，在不同运行时区的日/时柱结果不同。`computeSBDay` 的参考锚点调用默认本地 `parseDate`，年界计算也包含默认本地解析。这是实际运行结果支持的风险，不只是“调用者忘记传时区”。
- **`isUTC:false` 是另一条受测路径，不是生产修复：**本次临界样本中的日/时柱跨运行时区差异消失，但它仍依赖宿主本地 Date，不能取代应用内固定 IANA 时区与夏令时消歧。
- **交节精度不同：**立春前 60 秒，Lunisolar 已给出新年/月柱；其源码年界以节气日期前一日 23:00 为起点。sxtwl 本次所用 `getYearGZ/getMonthGZ` 也是按日期查询，不能当作按秒完成交节判定。需要独立使用其节气 JD 再作比较。
- **晚子时是规则差异：**2023-01-22 23:30，Tyme `zi23` 为“辛巳日、戊子时”，GitHub engine 与本次 sxtwl 路径为“庚辰日、戊子时”。不要直接改成统一结果；应先约定日柱与时干的规则。
- GitHub engine 排盘入口本轮只传到分钟，不据此声称它经过了秒级边界验证。

每个 Node 时区有 443 项运行断言通过。这些包含结构、接口和固定样本检查；**候选异常和算法差异另存报告，不因断言通过而被抹掉**。

### 3. 农历、无效输入与时区

- 各库闰月编码不同：Tyme/sxtwl 使用负月份，Lunisolar 将闰二月记为 `102`。比较前已统一为 `-2`，不能把字段编码差异报成历法错误。
- **2057-10-15**：Tyme 为农历九月十七；Lunisolar 与 sxtwl 为九月十八。当前只确认差异，尚未用独立官方历表裁定哪一实现应改。应作为后续历法回归的首要待核验输入。
- Lunisolar 在 23:00 后的农历日期进入次日，Tyme/sxtwl 本次农历日期仍为当天；这是需明确展示口径的地方。
- Lunisolar 的 `isUTC:true` 路径在纽约运行时区还有 1901 年初两例农历日期偏一天；本地钟面路径本次未出现这两项。
- 对 `2023-02-29`：Tyme 与 GitHub strict API 拒绝；Lunisolar 接受并得到归一化结果；lunar-javascript 甚至仍返回字符串 `2023-02-29`；sxtwl 归一化到 3 月 1 日。**生产层必须先严格校验日期，不能把校验下放给候选库。**
- 直接把同一个 JS `Date` 瞬间传给 Lunisolar，四柱随运行时区变化；输入应先通过应用现有时区层变成明确的计算钟面。纽约夏令时缺失/重复时间也被本地 Date 自动选择或归一化，没有应用要求的拒绝/偏移消歧行为。

### 4. 神煞、规则与太阳时

独立 char8ex 已运行出四柱十神、藏干十神、纳音、旬空、胎元、命宫、身宫和个人神煞；男女输入不改变本次四柱。

同一个 `2023-01-15 12:26` 男性样本，**内置插件和独立插件**分别出现“文星贵人”有无、“太白星/羊刃”、“将星”位置等差异。正式接入前必须固定具体插件、规则版本、所据柱位及来源；不能只显示“由 Lunisolar 计算”。个人四柱神煞也不能用黄历每日宜忌插件替代。

GitHub engine 已跑通严格输入、四柱、神煞、大运和 `validateCtx`。其五行采用藏干权重和月令加权，和项目现有“项数”不同，不能直接替换统计口径。内部校验通过也不代表旺衰、喜忌或断语得到了独立验证。

该引擎的太阳时路径实际为：

```text
diffMin = (longitude - 120) * 4
corrected = BeijingClock + diffMin
```

从 `paipan → solarCorrection` 的本次源码路径未见均时差计算。这是**经度对应的地方平太阳时修正，不是完整地方视太阳时**。缺城市时会产生 `SOLAR_TIME_SKIPPED` 并回退北京时间；其 724 项城市表和中国历史夏令时助手也不能替代 IANA 全球时区规则。未来视太阳时仍应结合已接入的 Astronomy Engine 独立验证，经度和均时差分开记录。

### 5. 节气与性能边界

- Tyme 生成 5 个年份的 120 项节气；与 sxtwl 返回范围按相同名称和公历年对齐后，有 **105 项可直接比较**，不是 120 项全部对应。
- 最大时刻差约 **51.05 秒**，出现在 2057 年立春附近；该年雨水等也有相近差值。这里只记录实现差异，未确定误差归因。
- 两者均与寿星算法体系有关，不属于完全独立的天文认证；显示到秒不等于已证明秒级精度。
- 本机重复 500 次 Lunisolar 完整详情调用约 **53–57 ms**。这是桌面 Node 热进程的循环耗时，未测 Android PSS、冷启动、JNI 或 WebView 移动端性能，不能用于宣称手机端耗时。

### 6. 离线浏览器

使用本机 Edge Chromium 158.0.4370.61，执行 **18 个环境**：3 个运行时区 × 深浅主题 × 320/412/1000px。每个环境重新加载原始 JS 分发文件并执行 115 个日期输入，和同版本 Node 结果逐项比较。

共 10,512 项断言通过，主要是浏览器/Node 输出一致性及页面结构检查，包含重复环境，不等于同数量独立历法样本。另检查了库异常的可见回退、详情折叠、1.4 倍字号与页面溢出；离线模式下无外部网络请求、无未捕获页面错误。完整宽表通过局部横向滚动呈现，手机宽度不会同时显示全部列。

截图保存在本机忽略目录 `build/bazi-libraries-20261208/screenshots/`（`libraries-dark-412.png`、`libraries-light-1000.png`）。它们是验证界面，不是已接入应用的新 UI；Tyme/sxtwl 在该页面使用本机结果快照，只有 JS 候选在浏览器直接计算。

## 建议的接入顺序

1. **先做规则与输入边界。** 把日期严格校验、固定时区、晚子时、交节和算法版本集中到原生计算边界；补独立历表核验 2057 样本，新增任何引擎前先保留差异记录。
2. **复用 Tyme 完成低成本增强。** 干支关系、逐柱详情、小运、节令月、四种起运算法比较、农历输入与未知生时。未知生时只生成可确定部分，不能用中午替代，也不能忽略跨交节等区间风险。
3. **神煞独立开关与数据契约。** 新增 `ruleId/source/basis/matchedPillars/ruleVersion` 等字段，再决定固定 char8ex 或基于可合法使用的规则编写 Kotlin 规则层。保留 Tyme 为唯一确定性四柱来源，避免两个引擎分别生成互相冲突的本命盘。
4. **进阶刑冲合害/三合三会需单独选规则。** 这轮已直接运行的 Tyme 方法是五合、六合、冲、害，不能扩写成所有关系已受测。关系成立、合化条件、格局和解释应分层。
5. **sxtwl 留在开发验证。** 需要更宽历法范围或反查时再评估 JNI、授权和线程安全；本轮不为重复字段增加原生动态库。
6. **视太阳时与规则解读放后。** 完成经度、均时差和基准时间设计再开放；GitHub engine 的混合授权分发文件不直接进入 APK。

## 复现与证据

准备脚本固定 npm 版本和 SHA-512；GitHub 使用完整 commit 并验证 blob；sxtwl 源码固定 SHA-256。不运行 npm 安装脚本，不修改根依赖与锁文件。

```powershell
python scripts/prepare_bazi_library_probe.py --fetch
python scripts/run_bazi_library_probe.py --browser
```

资源已经缓存时第一条可去掉 `--fetch`。本机需配置已有 JDK 21、Kotlin stdlib 2.4.10、MSVC C++ 工具链、Node 和 Playwright/Edge；MSVC 路径在本机脚本中明示，不是跨平台一键安装器。JVM 堆上限 256 MiB，外部进程有超时，不进行完整 Android 构建。

脚本：[资源准备](../scripts/prepare_bazi_library_probe.py)、[运行入口](../scripts/run_bazi_library_probe.py)、[Tyme](../scripts/entertainment-probe/BaziExtensionProbe.java)、[sxtwl](../scripts/entertainment-probe/SxtwlProbe.cpp)、[Node](../scripts/entertainment-probe/bazi-libraries.cjs)、[浏览器](../scripts/entertainment-probe/bazi-libraries-browser.cjs)。

本机证据统一在忽略目录 `build/bazi-libraries-20261208/`：

- `vendor-manifest.json`：来源、版本、依赖、字节数、哈希；下载包体积不等于 APK 增量。
- `results/tyme.json`、`results/sxtwl.json`：原始 JVM/C++ 输出。
- `results/node-{UTC,Asia_Shanghai,America_New_York}.json`：逐输入结果、候选异常、差异及接口数据。
- `results/browser.json`、`screenshots/`：18 个离线环境的报告和 6 张截图。
- `results/sxtwl/compile.log`：已有 MSVC 对原始核心的编译记录。

第三方资源、可执行文件和图片不进入源码变更。未作生产集成、真机、长期压力、全部年份穷举、流派正确性或独立天文精度认证。

## 主要资料

- [Tyme 文档](https://6tail.cn/tyme.html)、[Tyme Kotlin](https://github.com/6tail/tyme4kt)。
- [Lunisolar](https://github.com/waterbeside/lunisolar)、[四柱增强说明](https://lunisolar.js.org/guide/plugins/char8ex.html)、[独立插件仓库](https://github.com/lunisolars/plugins)。
- [sxtwl C++](https://github.com/yuangu/sxtwl_cpp)、[Python 接口说明](https://github.com/yuangu/sxtwl_cpp/blob/master/python/README.md)、[2.0.7 发布元数据](https://pypi.org/pypi/sxtwl/2.0.7/json)。
- [GitHub engine 固定源码](https://github.com/ruanxiaoer888/bazi-engine/blob/f0d976c67e3d785cd5f3b6533a172dccdd05a9f9/engine/engine.dist.js)、[数据许可](https://github.com/ruanxiaoer888/bazi-engine/blob/f0d976c67e3d785cd5f3b6533a172dccdd05a9f9/LICENSE-DATA)。
- [香港天文台公农历对照](https://www.hko.gov.hk/en/gts/time/conversion.htm)、[NOAA 时间概念](https://gml.noaa.gov/ozwv/dobson/papers/report6/appi.html)。后二者承接前轮参考，本轮未把官方历表导入为自动断言。
