# 娱乐计算与原版渲染：本机验证

后续已完成[辅助资料的三服务检索与独立数据对照](entertainment-auxiliary-reference-evaluation-20261203.md)，包括 HKO 年表、IANA 2026f、公开题库和语料。

两轮测试汇总后的[开发优先级与八字详细排盘扩展方案](entertainment-development-priorities-20261203.md)已整理，区分本机证据、源码能力与待实现内容。

2026-12-03。先通过 GitHub Git Data API 发布 AnySearch MCP 改动，提交
[`a70e04cdd0b7ad34de67f98f42239497e501e4c0`](https://github.com/YaeNovin/Rikkahub-Revised/commit/a70e04cdd0b7ad34de67f98f42239497e501e4c0)，
再执行本轮独立验证。测试资源位于忽略的 `build/entertainment-eval-20261203/`。
本轮没有将下列新库加入 Android 依赖或工具注册表。

## 实际运行的原版包

| 库 | 固定版本 | 原版能力与本轮展示 |
| --- | --- | --- |
| CircularNatalHoroscopeJS | 1.1.0，Unlicense | 行星、宫位、相位等计算对象；发布包本身不提供星盘 UI |
| `@astrodraw/astrochart` | 3.0.2，MIT | 原版 SVG 星盘、本命/行运、密集点位、相位图；保留默认绘图设置 |
| `tyme4kt-jvm` | 1.5.2，MIT | 原始 Kotlin/JVM 包计算四柱，展示 `toString` 和捕获的结果 |
| `lunar-javascript` | 1.7.8，MIT | 原始四柱、农历、五行、纳音、十神和全文输出 |
| Tracery | 2.8.4，复用随包原版资源 | 原版 `createGrammar / setRng / flatten`；中文每日签规则与种子映射由测试样例提供 |
| SurveyJS Form Library | core / js-ui 3.3.0，MIT | 原版表单、条件展开、多页、评分公式、简体中文与默认深色主题 |

npm 包以固定 tarball 和 SHA-512 校验；Tyme 原始 JAR、POM、源码包固定 SHA-256。
没有执行 npm 安装钩子或修改第三方源码。CircularNatal 的发布包仅有 CommonJS 分发入口，
浏览器样例在外部提供很小的 `module.exports` 桥接，不改写其 bundle。

星盘绘图库是 **带 scope 的 `@astrodraw/astrochart`**，不要与 npm 上用途不同的同名 `astrochart` 混淆。
Tyme / Lunar 没有自带排盘卡片；展示它们的原始文字和 JSON 不代表已经有原生八字 UI。
每日签也不是 Tracery 自带的运势内容，问答题目和计分规则均为合成样例。

## 本机结果

| 检查 | 结果 |
| --- | --- |
| JVM | 真实执行 Tyme 1.5.2，24 条样本记录；另执行 500 次合成排盘 |
| Node | 46 项检查记录通过，涵盖计算、两库对照、规则展开、评分与已知问题复现 |
| 浏览器 | 真实 Edge，320 / 412 / 1100px × 浅 / 深色共 6 组，60 项检查记录通过 |
| 原始效果 | 66 张截图；本命盘、显式相位、已知角度相位诊断、行运、密集点位、八字文字、趣味文本和原版表单 |
| 离线 | 浏览器上下文离线、本地资源拦截供给；外部请求 0，未捕获页面脚本错误 |
| 文本 | Tracery 相同输入可复现、Node 与浏览器一致；文字可选择、滚动不重新生成；检查 27.2px 大字号文本 |
| 表单 | 实际点击选择、填写、翻页、完成，规则分数为 8；320px 原版评分控件自动切为下拉，412px / 桌面为单选按钮 |

JVM 先真实计算 Tyme 的固定样本并保存，浏览器展示这些捕获结果；
Lunar、星盘和 Tracery 在浏览器中调用原始 JS 库。测试页不是通用在线 Java 服务。

两个历法库在 11 组有效时刻、两种子时规则下的 **22 对四柱结果一致**，
包含闰日、闰月、立春前后和 23 点边界。同作者两个库的一致性不是独立历法精度认证。

## 发现与接入条件

### 占星与星盘

1. **随包时区数据陈旧。**墨西哥城 `2026-07-01 12:00` 被原版转换为 `17:00Z`；
   用本机 Node ICU 78.3 / tz 2026c 回转后为当地 `11:00`，相差一小时。
   上海与加德满都样本未发现此差异。后续要明确由当前时区库转换 UTC，不能直接信任该旧包内置规则。
2. **Koch 高纬度样本出现非有限宫位。**在纬度 78.22° 的合成输入下，部分宫头为 NaN，
   JSON 序列化后为 null。必须验证结果，并提供明确的宫制回退。
   其他宫制本轮产生有限值，不代表已认证其所有高纬度语义正确。
3. **夏令时缺口会归一化。**纽约不存在的 `2026-03-08 02:30` 被接受并转换为 `07:30Z`，
   需要在输入层向用户显示消歧方式。
4. **发布元数据的 ESM 入口不存在。**`module: src/index.js` 指向未发布文件，实际运行应选择有效的 `dist/index.js`，
   或建立受控构建适配。第三方依赖与历史数据也需要进一步核验。
5. **原版图形需要移动端和主题适配。**320px 页面可绘制，但符号与数字比较拥挤；
   深色背景下默认 `#333` 轴标签对比度不足，默认白色内环不会跟随应用主题。
   这需要通过公开设置和现有全屏/手势体系适配，而不是仅加载库文件。

相位方面，默认本命样例确实生成两条合相线，但默认合相颜色为 `transparent`；
因此中间看起来没有明显连线，**并非本轮证实的渲染缺陷**。
默认调用和显式传入原版 `AspectCalculator` 结果均检查；
额外使用 0 / 60 / 90 / 120 / 180 / 270° 的诊断数据确认其它相位可见。

### 八字与历法

1. **Lunar 接受非法日期。**`2023-02-29` 仍返回四柱，并在原始文字中显示该日期；Tyme 正确拒绝。
   应在调用前验证真实的日期容量，不能只限制“日期在 1–31”。
2. **Tyme Provider 为全局可变状态。**同一个已创建的 `LunarHour`，切换子时规则前后会返回不同四柱。
   并发、后台请求及不同人物档案之间需要隔离；不能在共享进程中无保护切换规则。
3. **原始年月日时没有时区语义。**本轮数值样例按北京时间墙上时间对照；
   海外出生、历史夏令时、真太阳时仍需应用侧定义与另行测试。

Tyme 原始输出更精简，适合本地计算层；Lunar 结果字段更丰富，适合开发期对照。
正式界面仍需设计四柱、五行、藏干及解释的展示范围。

### 每日趣味与问答

Tracery 的文字规则扩展可用，已验证十二星座样例、HEX 字面值、同种子复现和跨运行时一致。
日期种子、内容池、幸运色及任务是编写的娱乐规则，应保存生成结果而不是在重绘时重新抽取。
原版 RNG setter 是共享状态，正式接入继续使用已有的隔离运行方式。

SurveyJS 原版表单可以完整完成条件题、多页、评分和默认深色主题。
它使用独立的 CSS 和 DOM 组件；在聊天中是否采用仍应与现有 `ask_user` 原生卡片比较，
尤其是正文缩放、主题一致性和控件占用。当前合成测评不是库自带的心理量表。

## 观察到的开销

本机 Node 24.21.0，已加载模块的样本调用 P50 / P95 大致为：

- CircularNatal：3.6 / 4.8ms。
- Lunar：0.04 / 0.09ms。
- Tracery：0.007 / 0.017ms。
- Tyme JVM：500 次合成请求约 31ms。

这些是本机、样例及本轮运行方式的观察，不是 Android 延迟，也不适合跨引擎直接排名。
浏览器初次样例图形计算与 SVG 创建约为个位至几十毫秒，原始数据见 `browser-results.json`。
验证页同时加载全部库，第三方浏览器脚本及样式合计约 4.2MB（未压缩传输量口径）；
不是 APK 增量。正式接入需要按用途选择、懒加载或继续使用原生 UI。

## 复现与证据

已配置 Node、Playwright / Edge、Python，以及本地构建资源中的 JDK 与 Kotlin 标准库时：

```text
python scripts/prepare_entertainment_probe.py --fetch
python scripts/run_entertainment_probe.py
node scripts/verify-entertainment-browser.cjs
python scripts/serve_entertainment_probe.py
```

下载完成后，准备脚本省略 `--fetch` 即只复用本地固定包。
预览服务仅监听 `127.0.0.1`，终端打印实际端口。

原始输出、检查记录和截图分别为：

- `build/entertainment-eval-20261203/tyme-results.json`
- `build/entertainment-eval-20261203/node-results.json`
- `build/entertainment-eval-20261203/browser-results.json`
- `build/entertainment-eval-20261203/vendor-manifest.json`
- `build/entertainment-eval-20261203/screenshots/`

本轮仅做本机评估，没有手机结果；原版库发现的问题保留在记录中，未修改上游代码。

## 资料

经 AnySearch / Tavily 交叉查阅，最后以固定包的实际行为为准：

- [CircularNatalHoroscopeJS](https://github.com/0xStarcat/CircularNatalHoroscopeJS)
- [AstroDraw / AstroChart](https://github.com/AstroDraw/AstroChart)
- [Tyme Kotlin](https://github.com/6tail/tyme4kt) / [官方文档](https://6tail.cn/tyme.html)
- [lunar-javascript](https://github.com/6tail/lunar-javascript)
- [SurveyJS 原生 JavaScript 入门](https://surveyjs.io/form-library/documentation/get-started-html-css-javascript)
