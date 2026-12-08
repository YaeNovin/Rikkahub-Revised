# 八字排盘渲染复核与扩展方向

审查日期：2026-12-08。通过 AnySearch、Tavily、DeepSeek 扩散并交叉检索，复核当前 Kotlin 计算、模型工具、JSON 格式、离线 HTML 渲染及已有测试。本轮新增审查文档，不修改生产功能，不接入新依赖、不进行真机操作。

同日后续实施见[Tyme 基础增强](bazi-foundation-20261208.md)，包含关系、交节依据、小运、节令月与起运约定选择；本篇保留实施前的审查基线。

## 当前已经实现

现有链路是 **Tyme Kotlin 原生计算 + 离线 WebView 表格展示**，不是由模型推算四柱，也不是全部采用 Compose 绘制盘面。

| 层面 | 已实现 |
| --- | --- |
| 引擎 | 固定 Tyme Kotlin/JVM 1.5.2，MIT，439,895 字节；本地 JAR 与哈希清单随项目保存 |
| 输入 | 严格 JSON v1，公历已知出生时刻，1900–2100；明确时区；内置 IANA 2026f；拒绝夏令时缺口，重复时间需偏移消歧 |
| 时间基准 | 先将输入解析成 UTC 瞬间，再转固定 UTC+08 民用时；立春定年、节定月；两种日柱晚子时处理 |
| 本命数据 | 四柱、日主、天干地支、阴阳五行、藏干及本/中/余气、十神、纳音、旬空、日主十二运、自坐 |
| 附加数据 | 胎元、胎息、命宫、身宫；明干、地支本气和藏干项数分别统计 |
| 时间序列 | 固定一种起运算法、顺逆、起运时刻；最多 10 步大运；最多 10 个所选干支年，流年与小运明确分开 |
| 模型入口 | 按需查询娱乐能力及单个渲染格式；`calculate_entertainment(renderer, source)` 返回本地结果；模型将原始输入放入 `bazi` 围栏 |
| 展示 | 四柱表、折叠详情、宽表横向滚动、深浅主题、大字号、代码块统一全屏/复制/保存入口；渲染开关与助手工具开关分离 |
| 隔离与性能 | Provider 在锁内设置、计算、恢复；结果只含不可变 JSON；16 项预览计算缓存；HTML 在后台线程生成，展开高度通过事件通知，不在滚动中轮询 |

实现位置：[BaziCalculator](../app/src/main/java/me/rerere/rikkahub/data/render/BaziCalculator.kt)、[输入与能力描述](../app/src/main/java/me/rerere/rikkahub/data/render/EntertainmentSpec.kt)、[工具](../app/src/main/java/me/rerere/rikkahub/data/ai/tools/EntertainmentTools.kt)、[HTML 构造](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/EntertainmentRenderer.kt)、[异步预览](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/HighlightCodeBlock.kt#L232)、[DOM 展示](../app/src/main/assets/html/renderers/entertainment-v1/preview.js)。

## 首先补强的规则与数据语义

### 1. 将日柱规则与晚子时时干规则讲清楚

当前 `dayBoundary=midnight` 实际选择 `LunarSect2EightCharProvider`。它保留晚子时当天的日柱，但时柱仍来自库原有的干支时计算，不是把全部柱位统一延后至 00:00 再变。

本轮用项目实际的 1.5.2 JAR 对照固定 UTC+08 的 `2023-01-22 23:30`：

| 模式 | 日柱 | 时柱 |
| --- | --- | --- |
| `zi23` | 辛巳 | 戊子 |
| `midnight` | 庚辰 | 戊子 |

这是规则差异的确认，不构成算法错误的结论。建议显示「晚子时日柱按次日/当天」，并单独披露时干取法；将未来规则保存为独立标识，避免仅用“子初/子正”概括完整流派。除非新增另一套明示规则，不应为了让日干与用户预期看起来一致而改写时干。

对照证据：忽略目录 `build/reports/bazi-review-20261208/probe/results.json`；源码参考 [DefaultEightCharProvider](https://github.com/6tail/tyme4kt/blob/152f2e2cbb51eb613d20d068b5682643c1a23983/src/commonMain/kotlin/com/tyme/eightchar/provider/impl/DefaultEightCharProvider.kt)、[LunarSect2EightCharProvider](https://github.com/6tail/tyme4kt/blob/152f2e2cbb51eb613d20d068b5682643c1a23983/src/commonMain/kotlin/com/tyme/eightchar/provider/impl/LunarSect2EightCharProvider.kt)。

### 2. 显示实际交节依据

当前返回「立春定年、节定月」的说明，但没有返回本次输入前后的节令名称、UTC/UTC+08 时刻、距交节差值。应增加这些可核对数据，使用户能理解临界时刻为什么换年或换月。

年、月、日、时四柱不应都被一个未拆分的“真太阳时开关”控制。将来增加地方平太阳时或地方视太阳时时，需分别定义物理 UTC 瞬间、节令比较基准、日/时柱所用钟面，以及起运差值基准。仅把出生时间加减若干分钟后重新传给整个旧计算器，会有错移节令/起运比较的风险。

香港天文台提供 1901–2100 年公农历对照；其说明指出，数十年后的朔和节气计算可能有数分钟不确定度，接近午夜时日期也可能差一天。因此显示到秒、按秒折算起运，并不等于节气已获得秒级独立精度认证。

### 3. 完善结果口径与版本

- 输出并显示 `rulesetId`、计算引擎版本、时区数据版本和输入时刻精度。当前 `version:1` 是输入语法版本，不能代替算法版本。
- 为历史卡片考虑可回放的结果快照：当前卡片依据原始输入重新计算，未来升级引擎或规则时应能区分旧结果与重新计算结果。
- 五行统计补齐木火土金水的零值，保持明干、地支本气、藏干三个口径分开。若增加条形图，单位仍为“项数”，不标成能量比例、旺衰评分或喜用神结论。
- 保留传统年龄与周岁、历年标签与交运瞬间的区别。当前大运只有干支年范围和传统岁数；更详细时间轴需要明确精确交运时刻，不能直接用 1 月 1 日切大运。
- 「六合/五合」与「满足条件后合化」应分开。库的配对关系及候选五行查询不能证明具体命盘中已合化成功。

## 可扩展内容

| 方向 | 建议新增内容 | 当前实现基础与成本 |
| --- | --- | --- |
| 四柱详情增强 | 点击某柱/某字联动显示藏干、十神、十二运、纳音；术语解释使用现有气泡交互 | 已有结构化字段，主要补 UI 和术语数据；优先级高 |
| 干支关系图 | 五合、六合、六冲、六害；点击关系高亮具体柱位；列表与连线互相定位 | 本地 JAR 已确认 `HeavenStem.getCombine`、`EarthBranch.getCombine/getOpposite/getHarm`；先复用现有库 |
| 更完整的关系规则 | 三合、三会、刑、破、自刑等，可筛选本命/大运/流年关系 | 部分需新增具备出处、版本和条件的规则表；不能把所有流派当成统一算法 |
| 层级时间轴 | 大运 → 流年 → 节令月 → 流日，点选后计算一层；显示当前选中时段与本命的关系 | `Fortune`、`DecadeFortune`、`SixtyCycleYear/Month` 已在固定 JAR 中；小运须独立命名，不能替换成流年 |
| 起运算法比较 | 默认秒差折算、China95、LunarSect1、LunarSect2；显示采用节令、顺逆、时间差及结果差异 | 四种 Provider 已存在于固定 JAR；继续在完整同步事务中隔离，适合先做本地对照面板 |
| 农历输入 | 年月日、闰月标识、出生时间/时辰；转换后同时展示公历与原始输入 | 可复用 Tyme；必须明确输入所在时区及历法约定，不能把农历月当八字月柱 |
| 生时未知与区间 | 不完整盘、候选时柱、某时间段跨界后的差异，明确哪些字段未确定 | 固定 JAR 已有 `ThreePillars`；不能用中午替代未知时间。若区间跨子时/交节，应保留多个候选，不能宣称三柱必然唯一 |
| 时间基准比较 | 固定 UTC+08、出生地民用时、地方平太阳时、地方视太阳时的并列展示 | 需经度、均时差及独立验证；可以评估已有 Astronomy Engine，工程量高于纯盘面扩展 |
| 节气与月令可视化 | 出生点置于前后节令的刻度上，显示距交节多久；与月份详情联动 | 现有节令计算和离线 SVG/图表可以复用，不需要新的大型盘面库 |
| 神煞与规则出处 | 默认折叠、独立开关；每条显示基准（年干/日干/年支等）、命中柱位、规则版本和出处 | `@lunisolar/plugin-char8ex` 可作候选参考；个人四柱神煞不能与黄历当日吉凶混用 |
| 规则解读 | 月令、根、透、关系等分条证据，用户按需请求模型解释 | 先有可复核规则，再评估旺衰/格局等多口径解释；模型不能覆盖本地确定字段 |
| 对照与娱乐联动 | 两套规则/两个明确档案的并列盘、差异高亮；为虚构角色生成传统文化风格设定 | 可复用现有表格、局部字体、Tracery/langgen；不把比较图包装为有精度依据的匹配百分比 |
| 整盘导出 | 完整 JSON、文字表、展开详情长图；后续多页 PDF | 复用代码块保存与现有导出基础；导出应区分“当前可见”与“全部数据”，并附规则/版本 |

### 盘面与交互的具体补强

本机生产 HTML 截图确认四柱主体可在窄屏阅读，但详情表固定最小宽度 `32em`，在 412px、大字号下需横向滚动才能看到右侧纳音/旬空/十二运。这是当前表格方案的可用性边界，不是整张页面溢出。

建议保留简洁的四柱概览，手机上的详情可切为逐柱展开，宽屏再用完整横表；保留横表时固定柱名列、改善横向溢出提示与逐项换行。给表头补 `scope`/说明，将五行颜色作为可选辅助，兼容深色主题和文字取色，并保留文字标签。

`details` 展开状态目前存在于页面 DOM，计算缓存只保存 JSON；可以补按消息/代码块保存展开及选中流年状态，减少重建后复位。内嵌高度目前上限 3200dp，后续更长时间轴、全部展开或更大字号需要重新测量裁切与导出，不宜直接堆叠全部年代的数据。

术语查看、切换流年或规则对照应首先本地更新；用户明确选择「解读」后再给模型发送所选范围。渲染图的操作按钮延续现有约定：代码块工具栏不变，图内操作收在全屏；可访问性命中范围应保留。

## 候选库与资料的取舍

| 候选 | 本轮确认 | 建议定位 |
| --- | --- | --- |
| Tyme Kotlin 1.5.2 | 本地 JAR 已验证可用方法；官方 master 为 `152f2e2cbb51eb613d20d068b5682643c1a23983`，本轮读取更新记录至 1.5.2 | 保留为主计算引擎；关系、小运、月份和起运比较先在这一基础扩展 |
| Lunar JavaScript | 同作者文档建议转向 Tyme；原有评估版本可继续作对照 | 开发期兼容验证；无需为已有字段再维护第二套生产引擎 |
| sxtwl_cpp | C++ 实现，可经 SWIG 用于 Python/Java；README 说明参考寿星天文历 | 开发期历法/节气交叉实现参考；Tyme 同样引自寿星算法，不能称为完全独立天文认证 |
| lunisolar 2.6.0 + char8ex 0.2.5 | 所读仓库快照提供四柱十神、个人神煞与对象模型；规则和默认时间行为需另核对；核心包标 GPL-3.0，插件包标 MIT | 先作字段、术语、神煞规则及差异测试参考；完整依赖授权需与本项目 AGPLv3 一并核对，不能将组合整体标为 MIT |
| 香港天文台 | 官方公农历/节气参考及未来边界不确定度说明 | 扩展独立日期级回归数据；不作为所有排盘流派、起运或秒级节气的认证来源 |
| NOAA 时间概念与太阳位置资料 | 明确平太阳时、视太阳时、经度与均时差的区别 | 时间基准设计和验证参考；不能只做经度修正就称为真太阳时 |

关于 char8ex：作者文档区分四柱神煞与黄历 `theGods` 插件；独立插件还有 takesound/utils 等依赖，2.x 内置导入与独立插件导入也有差异。本轮只核对资料及包清单，没有安装或验证该候选运行时。

## 推荐顺序

1. **P0：规则可核对。** 补晚子时日柱/时干说明、交节依据、时间精度、版本/快照口径；扩展临界时刻与异常日期的回归，保持已有时区和 Provider 隔离。
2. **P1：盘面信息联动。** 逐柱详情、术语气泡、五行零值及项数图、五合/六合/冲/害关系索引、展开状态恢复和完整导出。
3. **P1：时间线和输入。** 点选式大运/流年/节令月、小运独立展示、起运对照、农历和未知生时；参数仍按模型实际查询范围返回，避免一次灌入几十年的详情。
4. **P2：时间基准和可选规则。** 独立验证真太阳时后再开放；个人神煞、关系进阶和规则解读用独立开关、出处和版本，不与默认确定性计算混为一体。

## 本轮验证

- 应用 JVM：`EntertainmentRenderingTest` 8 项、`BundledTimeZonesTest` 6 项，共 14 项，全部通过。
- 现有离线浏览器脚本：36 组生产卡片检查通过，其中八字 12 组；宽度 320/412/1000、深浅主题、字号 1.0/1.4，包含详情展开、离线请求及共用全屏流程。八字主体正文最低对比度约 14.35:1；不代表所有强调色或未来五行配色均已测量。
- 固定 Tyme JAR：4 个 23 点前后时刻 × 2 种规则，共 8 组结果对照；校验 JAR SHA-256 后运行。另以 `javap` 复核上述扩展 API 实际存在于本地二进制。
- Gradle 日志：`build/reports/qa-build/20261208-144418/attempt-1.log`；浏览器结果：`build/entertainment-runtime/browser/results.json`；边界对照：`build/reports/bazi-review-20261208/probe/results.json`。均为忽略的本机证据。
- 本轮没有重测全范围历法精度、秒级交节误差、候选插件、真机无障碍或长时间滚动性能；这些是后续验证项。

## 资料

- [Tyme 官方文档](https://6tail.cn/tyme.html)、[固定快照 README](https://github.com/6tail/tyme4kt/blob/152f2e2cbb51eb613d20d068b5682643c1a23983/README.md)、[更新记录](https://github.com/6tail/tyme4kt/blob/152f2e2cbb51eb613d20d068b5682643c1a23983/CHANGELOG.md)。
- [天干关系](https://github.com/6tail/tyme4kt/blob/152f2e2cbb51eb613d20d068b5682643c1a23983/src/commonMain/kotlin/com/tyme/sixtycycle/HeavenStem.kt)、[地支关系](https://github.com/6tail/tyme4kt/blob/152f2e2cbb51eb613d20d068b5682643c1a23983/src/commonMain/kotlin/com/tyme/sixtycycle/EarthBranch.kt)、[童限](https://github.com/6tail/tyme4kt/blob/152f2e2cbb51eb613d20d068b5682643c1a23983/src/commonMain/kotlin/com/tyme/eightchar/ChildLimit.kt)。
- [Lunisolar 四柱增强文档](https://lunisolar.js.org/guide/plugins/char8ex.html)、[char8ex 0.2.5 包清单](https://github.com/lunisolars/plugins/blob/ecf4311611d0b16ac26aab70abe5eb893c5657fd/packages/char8ex/package.json)、[Lunisolar 2.6.0 包清单](https://github.com/waterbeside/lunisolar/blob/541bd5ea513a3eb32966ef9e2ee7391d5ae12b66/package.json)。
- [sxtwl_cpp](https://github.com/yuangu/sxtwl_cpp)、[香港天文台对照与不确定度说明](https://www.hko.gov.hk/en/gts/time/conversion.htm)、[NOAA 时间概念](https://gml.noaa.gov/ozwv/dobson/papers/report6/appi.html)、[太阳位置计算公式](https://gml.noaa.gov/grad/solcalc/solareqns.PDF)。
- 项目已有[首版实现](entertainment-rendering-20261205.md)、[时区规则](time-zone-rules-20261205.md)、[早期扩展讨论](entertainment-development-priorities-20261203.md)。早期文档中的“未接入/未隔离”等状态以本轮代码复核为准。
