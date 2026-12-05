# 可复现的排盘时区转换

占星与八字输入使用应用自带的 **IANA 2026f** 规则，独立于 Android、JDK 和浏览器所附带的时区数据库。它只影响这些明确输入的计算，不修改手机系统时区或应用内普通消息的时间显示。

## 输入与边界

- `localTime`：公历 1900–2100 年，精确到整秒。
- `timeZone`：598 个 IANA 名称与兼容别名之一，或明确的固定偏移（例如 `+08:00`、`UTC+05:45`）。不猜测含义不唯一的 `CST` 等缩写。
- `offset`：当地时间重复时必须明确选择其中一个偏移；即使填写了偏移，也必须与所选地区当时的规则匹配。
- 不存在的时间直接报错，包括一小时的夏令时缺口、半小时跳变和整日跳过，不静默挪到另一个时间。
- 结果保存输入地区、实际偏移、UTC、固定东八区时刻、规则来源和数据版本。

例如，`America/Havana` 的 `2026-12-05T12:00` 按 2026f 转换为 `16:00Z`。较旧规则可能得到 `17:00Z`；传入星盘时会因此影响天体与宫位，传入八字时也可能跨入不同的时柱。八字继续以同一个 UTC 时刻转换至**固定 UTC+08 民用时**，不将这个规则称为地方平太阳时或真太阳时。

## 数据与算法

`app/src/main/resources/timezones/` 包含生成数据和上游授权。PSF `tzdata 2026.6` 原始 wheel 通过 SHA-256 固定；其中的 `IANA_VERSION` 必须是 `2026f`。

生成器读取各地区的 TZif 显式转换，以及文件尾的 POSIX 延续规则。后者必须展开，否则部分地区在 2038 年前后就会失去夏令时转换。表覆盖 UTC `1899-01-01` 至 `2102-01-01`（不含末端），为输入年份及正负偏移留出边界空间。

341 组去重规则包含 36,395 个偏移转换，映射 598 个名称；运行数据为 90,306 字节，解压后 449,714 字节。区域偏移通过转换点二分查找。本地时间转换会尝试该地区出现过的精确秒级偏移，再反向验证 UTC 处的偏移，得到零个、一个或多个有效解。支持历史秒级偏移，不将所有地区粗略化为整小时。

不向系统注册全局 provider，不回退到可能过期的平台数据，不进行在线解析；数据缺失或损坏会明确报错。版本、覆盖区间和源文件摘要见同目录 `manifest.json`。未来的当地立法变化仍需更新数据版本，不能把按现有规则推算的 2100 年时间理解为未来法律不会改变。

## 验证与更新

生成时使用纯 Python TZif/POSIX 解析结果提出转换点，再由 CPython 的 C 实现 `ZoneInfo.from_file` 核对所有边界前后各一秒、各区间中点，并对全部地区逐日扫描。两个实现都直接读取固定 wheel，不从主机时区路径取数据。

另生成跨 JVM / Android 的 6,061 组对照样本，覆盖全部 598 个名称、历史时刻、近期转换和未来转换。原生端验证 UTC→当地时间的偏移、本地时间的反向解及显式消歧。人工边界样本包含古巴与加拿大新规则、纽约夏令时、Lord Howe 半小时跳变、Apia 跳过整日、加德满都 45 分钟及历史秒级偏移、上海 1991 年夏令时。

```text
python scripts/prepare_time_zones.py --fetch
python scripts/build_qa.py :app:testDebugUnitTest --offline --tests '*TimeZones*'
python scripts/qa_time_zones.py --serial DEVICE_SERIAL
```

本次只允许固定的来源版本及摘要。升级时需修改生成器的数据版本、重新产生规则/对照样本、更新 Kotlin 的版本与资源路径，并重跑本机和真机测试。生成器使用 Python 3.14 的私有解析字段，仅用于开发期；版本变化时它应失败并重新检查，不应在应用运行时依赖这些字段。

官方资料：[IANA 当前版本](https://www.iana.org/time-zones)、[2026f 发行记录](https://data.iana.org/time-zones/tzdb-2026f/NEWS)、[TZif 规则](https://github.com/eggert/tz/blob/main/tzfile.5)、[Python zoneinfo](https://docs.python.org/3/library/zoneinfo.html)。本轮用 AnySearch 与 Tavily 交叉检索，直接读取官方说明后固定版本。

## 本轮真机证据

vivo V2301A / Android 16、USB、独立 Debug 包。6,061 组跨运行时样本和六项完整流程通过；规则对照流程耗时 1,011ms（包含全部样本，不是单次转换），更改 Java 默认时区后的结果仍一致，结束恢复默认值与亮屏时间。

手机报告 ICU 时区数据版本为 **2025a**；这不是对设备全部内部时区实现版本的推断。实际 `java.time` 样本比较如下，同为当地 `2026-12-05 12:00`：

| 地区 | 手机平台 UTC | 内置 2026f UTC | 差异 |
| --- | --- | --- | --- |
| Havana | 17:00Z | 16:00Z | 1 小时 |
| Vancouver | 20:00Z | 19:00Z | 1 小时 |
| Edmonton | 19:00Z | 18:00Z | 1 小时 |
| Winnipeg | 18:00Z | 17:00Z | 1 小时 |
| Casablanca | 11:00Z | 12:00Z | -1 小时 |
| Shanghai | 04:00Z | 04:00Z | 一致 |

纠正后的 Havana UTC 已实际传入 QuickJS 计算与 Android WebView 星盘，两条链路天体黄经在 1e-8° 容差内一致。相同时刻以 Havana 与 UTC 输入，八字结果一致。
原生端获取平台版本改用 Android ICU 的公开接口，不依赖 Android 没有提供的 `ZoneRulesProvider.getVersions` JVM 方法。

设备证据保留在忽略目录 `build/timezones/device-final/`，不上传手机日志或截图。测试过程中取得的 439,408 KiB PSS 属于同时装载 Compose、WebView 和自动化的整个进程，不能归因于约 88KiB 的时区数据，也不是泄漏结论。
