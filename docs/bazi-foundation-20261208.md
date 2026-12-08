# Tyme 八字基础增强

实施、本机与真机验证日期：2026-12-08。沿用 Tyme Kotlin/JVM **1.5.2 / MIT**，不引入第二个生产排盘引擎。输入语法保持 `version:1`，旧消息与围栏继续可用；结果格式新增 `resultVersion:2` 与 `rulesetId:bazi-fixed08-v2`。

## 已落地

| 内容 | 行为与口径 |
| --- | --- |
| 干支关系 | 对本命四柱的不同柱位，列出天干五合、地支六合、六冲、六害；记录类别、字与柱位索引。点击配对标记四柱概览，再点取消；不声称满足合化条件 |
| 四柱详情 | 手机按柱显示藏干、十神、纳音、旬空、十二运、自坐；宽屏自适应多列，减少固定宽表对阅读的影响 |
| 五行项数 | 明干、地支本气、藏干仍分别统计；木火土金水固定顺序并补齐零值，不加入旺衰权重 |
| 交节依据 | 显示出生时刻前一节与下一节的名称、UTC+08 和 UTC 时刻、距离秒数。前一节包含相等时刻，下一节严格在出生时刻之后 |
| 起运约定 | 默认保持 Default 秒差折算；新增 China95、LunarSect1、LunarSect2 选择；只有明确请求时才返回四种约定的交运时刻对照 |
| 小运 | 与流年分开；明确从所选起运约定的**起运年**开始列示，最多十年，不冒充从出生起完整小运 |
| 节令月 | 按所选干支年给十二个月，立春至次年立春；每段记录起节和下一个节的 UTC/UTC+08 时刻，区间左闭右开 |
| 规则披露 | 记录结果/规则版本、IANA 版本、分钟/秒输入精度；说明晚子时日柱策略与时干取法独立，显示精细程度不等于独立精度认证 |

计算沿用固定 UTC+08；用户民用时首先由现有 IANA 2026f 层转换，夏令时缺口拒绝、重复时刻显式消歧。全局 Provider 的设置、计算、可选比较与恢复均处在原有同步锁内，异常路径也恢复。缓存仍只保存有界不可变 JSON，不保存 Tyme 对象或 WebView。

## 新增可选参数

模型仍通过现有单项 `list_renderers(renderer=bazi)` 或娱乐能力参数查询取得这些字段；没有加入每次发送的系统提示词，也没有新建默认全量资料注入。

| 参数 | 默认 / 范围 | 约束 |
| --- | --- | --- |
| `onsetMethod` | `default`；可选 `china95/lunar_sect1/lunar_sect2` | 四种传统约定，不表示精度排序 |
| `compareOnset` | `false` | `true` 需要明确 `gender`；只返回四种交运结果，不重复整条大运 |
| `minorCount` | `0`，范围 0–10 | 正数需要明确 `gender`；从所选起运年起，不是流年干支 |
| `monthlyYear` | 不提供 | 1900–2100；提供才返回该年的十二节令月 |

原有 `decadeCount`、`annualStart/annualCount`、日柱策略等继续生效。未知字段、未知起运枚举、字符串形式的布尔值、超范围与缺失方向信息均拒绝。模型应只请求当前需要的层级；没有选择性增加这些字段的历史消息不会自动取得多年/月的时间线。

````markdown
```bazi
{"version":1,"localTime":"2000-02-29T12:00:00","timeZone":"Asia/Shanghai","gender":"man","decadeCount":3,"onsetMethod":"default","minorCount":3,"monthlyYear":2026,"compareOnset":true}
```
````

## 验证

- JVM 编译及测试：`BaziFoundationTest` 5 项、`EntertainmentRenderingTest` 8 项、`BundledTimeZonesTest` 6 项，**共 19 项通过**。包括 1900/2100 边界、立春前/本刻/后一秒、关系去重、零值、十二节令月连续区间、独立小运、四种起运结果、参数拒绝，以及混合 Provider/日柱规则的并发与异常恢复。
- 生产 HTML 浏览器：**48 组通过**，320/412/1000px、深浅配色、字号 1.0/1.4、详情折叠、关系选择/取消、时间线与对照表、原有占星全屏流程；离线模式，无外部请求与未捕获页面错误。新增外观使用已有主题变量。
- 目视检查 412px 深色 1.4 倍字号：四柱详情不再依赖原来的横向宽表；起运/年月时间线保留局部横向滚动，页面本身不横向溢出。
- Gradle：`build/reports/qa-build/20261208-173528/attempt-1.log`。浏览器：`build/entertainment-runtime/browser/results.json`；截图含 `bazi-compare-true-1.4.png`。

```powershell
python scripts/build_qa.py :app:testDebugUnitTest --tests me.rerere.rikkahub.data.render.BaziFoundationTest --tests me.rerere.rikkahub.data.render.EntertainmentRenderingTest --tests me.rerere.rikkahub.data.render.BundledTimeZonesTest --offline --max-attempts 1
node scripts/verify-entertainment-cards.cjs
```

### 补充真机验证

- USB 连接 vivo V2301A，Android 16 / API 36；独立测试包使用合成出生信息，不读取用户对话。
- `EntertainmentDeviceTest` **6 项通过**，包括原生及 QuickJS 计算、助手开关持久化、标准聊天围栏、源码切换、全屏和主题显示；新增四种起运方法与两种日柱边界组合、十二节令月、三项小运、四种交运对照、立春前后秒边界及 Provider 恢复检查。
- Android 实际触摸验证关系选中与取消、滚动及深浅主题 1.4 倍字号，未捕获外部 HTTP 请求或崩溃。内嵌 `data:` 文档单独记录，不计为外部网络请求。
- 首轮发现测试仍读取旧版能力查询结构；修正为按分类查询。后续修正了主题切换时测试 WebView 复用导致的等待超时；未因此修改生产计算或渲染逻辑。最终证据保存在本机 `build/release-2.4.8-revised.20/tyme-device-verified/`。
- 正式包 `.20` 已覆盖 `.19` 并通过启动观察，未清除数据，测试结束恢复原亮屏超时；完整发行验证见[正式版记录](release-verification-2.4.8-revised.20.md)。本轮未取得有效 PSS 快照，因此不作内存性能结论。

没有增加农历输入、未知生时、太阳时、三合三会刑破、神煞、旺衰或喜用神推演；这些需要独立的数据与规则契约。上一轮发现的 **2057-10-15 农历差一天**仍待独立历表核验，不能据本轮基础测试宣称整个历法范围已获认证。

实现：[计算层](../app/src/main/java/me/rerere/rikkahub/data/render/BaziCalculator.kt)、[参数与校验](../app/src/main/java/me/rerere/rikkahub/data/render/EntertainmentSpec.kt)、[DOM 展示](../app/src/main/assets/html/renderers/entertainment-v1/preview.js)、[主题样式](../app/src/main/java/me/rerere/rikkahub/ui/components/richtext/EntertainmentRenderer.kt)、[回归测试](../app/src/test/java/me/rerere/rikkahub/data/render/BaziFoundationTest.kt)。后续资料方向见[非排盘扩展验证](bazi-knowledge-local-evaluation-20261208.md)。
