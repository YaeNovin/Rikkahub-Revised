# 占星、星座与八字：首版离线渲染

## 使用入口

聊天支持三个明确命名的 JSON 代码围栏：`astrology`、`bazi`、`zodiac_daily`。复用现有代码块的源码、复制、全屏与保存入口。星盘在全屏支持缩放、拖动、复位；图内操作使用图标且只在全屏出现。八字详情使用可展开表格，内嵌高度随展开事件更新，不在滚动过程中轮询计算。

助手设置 → 本地工具，分别控制离线占星、八字和每日星座计算。常规设置中的“占星 / 星座 / 八字渲染”控制预览；关闭后显示源码。计算工具与预览开关分离，模型能查询当前状态，不能修改用户设置。

模型使用 `get_entertainment_capabilities` 查询工具、库、版本、参数与说明，用 `list_renderers` 获取单个格式，用 `calculate_entertainment(renderer, source)` 计算后将原始 `source` 放入对应围栏。参数与结果为结构化 JSON；不把出生信息注入其他请求的系统提示词。用户缺少出生时刻时应先询问，本版不虚构时柱或宫位。

## 固定版本与规则

| 组件 | 版本 / 授权 | 用途 |
| --- | --- | --- |
| Tyme Kotlin/JVM | 1.5.2 / MIT | 四柱、藏干、十神、纳音、旬空、十二运、辅助项及起运大运 |
| Astronomy Engine | 2.1.19 / MIT | 十个天体的地心视位置；上升点计算所需坐标变换 |
| @astrodraw/astrochart | 3.0.2 / MIT | 有宫位的离线 SVG 星盘绘制；不作为星历计算器 |
| tracery-grammar | 2.8.4 / 原有授权文件 | 固定 grammar-v1 的每日趣味文字 |

原始 JAR、JS、许可证及哈希清单随项目保存；运行时不下载依赖、不做地理位置查询、不请求运势服务。此前评估的 `circular-natal-horoscope-js` 和 `lunar-javascript` 未进入生产计算链路。`prepare_entertainment_runtime.py` 只用于从此前评估目录复原相同字节，不参与应用启动或构建。

### 时间基础

公历年份限制 1900–2100。输入明确的 `localTime`、IANA `timeZone` 或固定偏移；夏令时跳跃导致不存在的时间会报错，重复时间必须通过匹配的 `offset` 消歧。保存本地时间、UTC、选定偏移及应用内置 IANA 2026f 的版本。计算独立于平台旧规则，覆盖全部 598 个时区名称及兼容别名；详见[时区规则](time-zone-rules-20261205.md)。

### 八字

所有时刻先转换为**固定 UTC+08 民用时**，再比较节气和起运边界；不混用历史夏令时墙钟与固定东八区节气。采用立春定年、节定月；`dayBoundary=zi23` 默认将晚子时日柱按次日处理，`midnight` 按当天处理。该选项不同时改写时干，时干仍遵循 Tyme 原有干支时规则。

四柱、日主、阴阳五行、藏干本/中/余气、十神、纳音、旬与空亡、日主十二运和自坐分别计算。明干、地支本气、藏干的五行“项数”分别展示，不伪造能量百分比或旺衰。胎元、胎息、命宫、身宫放在详情内。

`decadeCount=0..10`，大于 0 时需要用户提供传统顺逆规则使用的 `gender=man|woman`，不推断。起运默认使用 Tyme `DefaultChildLimitProvider`；`onsetMethod` 可选 `default/china95/lunar_sect1/lunar_sect2`。`compareOnset=true` 按需展示四种起运时刻，不复制四份大运。`minorCount=0..10` 独立控制从起运年开始的小运；小运和起运对照也需要明确 gender。流年最多十年，以立春至次年立春为范围，区别于小运；`monthlyYear=1900..2100` 按需提供立春起的十二节令月，不是农历月。所有层级都不默认生成人生解释。

四柱详情在手机上按柱展开；五行三类项数都包含五行零值。干支关系提供五合、六合、六冲、六害配对，点击可标记对应柱位，不代表合化或吉凶。交节依据展示前一节、下一节的 UTC/UTC+08 时刻及间隔。结果带 `rulesetId`、结果版本、输入精度和时区版本；计算到秒不代表独立天文精度认证。Tyme 的换日与起运 provider 在完整同步事务中保存、设置、计算、恢复，结果只包含不可变 JSON。详见[基础增强与验证](bazi-foundation-20261208.md)。

**目前不支持**真太阳时、地方平太阳时、农历输入、未知出生时刻的不完整盘；不能用中午或推测时区替代用户缺少的信息。

### 占星

采用热带黄道，十个天体，`Ecliptic(GeoVector(body, instant, true))` 获取地心视黄经/黄纬、日期黄道和春分点（ECT）。UTC 输入由引擎内部转换 UT/TT；显示到 0.01° 只是舍入位数，不构成精度认证。

支持 `none`（默认无宫位）、`whole_sign`（整宫）与 `equal`（等宫）。宫位需要明确时间、经纬度；绝对纬度达到 66° 时明确省略宫位及上升点，仍显示天体。上升点通过日期黄道与当地东侧地平的交点求解，另用赤道坐标和 Horizon 几何校验。整宫制第一宫起点不等于实际上升点，等宫/整宫宫头也不定义真实 MC，因此移除绘图库以宫头推断的 AS/MC 等轴标，实际上升点单独显示。

主要相位仅 0/60/90/120/180°，固定 6° 容许度，结果表显示实际偏差。不支持恒星黄道、Placidus、合盘、行运预测；首版不对轨道参数或人生事件作推断。

### 每日星座

明确星座、日期、种子，同输入始终复现。使用应用固定短语规则生成小任务和写作灵感，不计算运势分数或暗示医学、投资结论。星座边界不根据一个不完整出生日期猜测。不会在卡片重绘或日期变化时自动替换结果。

## 示例

````markdown
```astrology
{"version":1,"localTime":"2000-02-29T12:00:00","timeZone":"Asia/Shanghai","latitude":31.23,"longitude":121.47,"houses":"whole_sign"}
```

```bazi
{"version":1,"localTime":"2000-02-29T12:00:00","timeZone":"Asia/Shanghai","dayBoundary":"zi23","gender":"woman","decadeCount":8,"annualStart":2026,"annualCount":5}
```

```zodiac_daily
{"version":1,"sign":"pisces","date":"2026-12-05","seed":42}
```
````

## 可复核资料

- [Tyme 官方资料](https://6tail.cn/tyme.html)：四柱、子限和 provider。
- [Tyme Kotlin 源码与授权](https://github.com/6tail/tyme4kt)。
- [Astronomy Engine JS 官方参考](https://github.com/cosinekitty/astronomy/tree/master/source/js)：GeoVector、Ecliptic、ECT/EQD、SiderealTime、Horizon。
- [AstroDraw 绘图项目](https://github.com/AstroDraw/AstroChart)：仅负责绘图。
- [原版库评估](entertainment-libraries-local-evaluation-20261203.md)、[辅助资料评估](entertainment-auxiliary-reference-evaluation-20261203.md)、[优先级与详细度方案](entertainment-development-priorities-20261203.md)。

本轮使用 AnySearch 与 Tavily 交叉检索，并以官方 API 文档与固定版本源码确定调用。测试记录见同目录 `entertainment-rendering-verification-20261205.md`。
