# 指定中文、日文字体测字（2026-12-04）

## 范围与版本

指定的六组候选已完成本机检查，共七个文件：GB Regular、Screen，以及 Zhi Mang Xing、Klee One Regular/SemiBold、Hina Mincho、Shippori Antique。没有把整个仓库的所有字重/等宽变体当作本轮已测范围。

全部为 SIL OFL 1.1。字库仅存放于忽略目录 `build/font-fontid-20261204/fonts/`，不安装到系统、不复制到应用资源，也不向模型公布为可用字体。七个原文件合计 87,816,062 字节，约 83.7 MiB。不要将字体、截图、依赖缓存提交至仓库。

- Google Fonts 四个家族固定源码修订 `3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a`，按官方 Git blob SHA-1 核验下载内容，再记录 SHA-256。
- LXGW 两个文件固定官方 Release `v1.530`，与 GitHub Release API 公布的 SHA-256 一致。直链网络失败后通过公开下载镜像传输；镜像不作为版本或授权依据。
- 版本表来自实际字体 `name` 表。**源码修订、Release 标签、字体内部版本不混用。** Hina 的上游 README/其他源码版本不能替代当前所测二进制的版本。

完整文件来源、哈希、实际版本、码点和特性见[机器可读结果](font-candidate-testing-20261204.json)，原资源目录见[候选资源清单](font-candidates-cn-ja-20261204.md)。

## 字形覆盖

下表数字为 Unicode cmap 中非 `.notdef` 的映射数，不是“所有字形数”或“汉字总数”。GB2312 参考集合为 Python 解码得到的 7,445 个 Unicode 标量；JIS X 0208 参考集合为 `iso2022_jp` 解码得到的 6,879 个标量。后者不包含所有现代 JIS 扩展字符；本测试不是 GB18030/JIS 合规认证。

| 文件 | 内部版本 | cmap 映射 | GB2312 参考集合 | JIS X 0208 参考集合 | vert/vrt2 | 显式 UVS 映射 |
| --- | --- | ---: | ---: | ---: | --- | ---: |
| ZhiMangXing-Regular.ttf | Version 2.001 | 7015 | 6892/7445 | 3455/6879 | 未发现 | 0 |
| KleeOne-Regular.ttf | Version 1.100 | 10178 | 4396/7445 | 6879/6879 | 有 | 0 |
| KleeOne-SemiBold.ttf | Version 1.100 | 10178 | 4396/7445 | 6879/6879 | 有 | 0 |
| ShipporiAntique-Regular.ttf | Version 2.001 | 15367 | 4954/7445 | 6673/6879 | 有 | 0 |
| HinaMincho-Regular.ttf | Version 1.100 | 7967 | 3908/7445 | 6876/6879 | 有 | 0 |
| LXGWWenKaiScreen.ttf | Version 1.530;October 19,2026 | 47883 | 7445/7445 | 6879/6879 | 有 | 41 |
| LXGWWenKaiGB-Regular.ttf | Version 1.530; October 18, 2026 | 46926 | 7445/7445 | 6879/6879 | 有 | 41 |

另对 CP932 解码后的非私用区集合（7,326 个标量）检查：GB/Screen 均为 7,326/7,326，Klee One 为 7,316/7,326，Hina Mincho 为 7,322/7,326，Shippori Antique 为 7,048/7,326，Zhi Mang Xing 为 3,505/7,326。CP932 与 JIS 的 Unicode 映射并不完全相同。

## Unicode 与排版发现

1. **增补平面不能按单个 UTF-16 单元检查。** 样本含 `𠮷`（U+20BB7）、`𩸽`（U+29E3D）、U+20000、U+2A6A5；按 Unicode 标量遍历、记录码点，原文不归一化、不截断代理对。GB/Screen 对这些样本仍非全覆盖，例如 U+20000 缺映射。
2. **NFC/NFD 分开检查。** 原文 `é` 与 `é`、`が` 与 `が` 均按原序列保留。Klee One 的 cmap 未单独映射 U+3099，但本机 Chromium 实际把 NFD `か + U+3099` 整形为 Klee One 的一个字形；这不等同于保证所有 Android 版本也如此。Zhi Mang Xing 对组合音标与假名需回退。
3. **IVS 不能只看基字。** Format 14 单独检查基字+选择符。GB/Screen 各有 41 个显式 UVS 映射；其他四个家族未发现 Format 14。`辻 + U+E0100`、`葛 + U+E0100` 在全部本轮文件中都没有显式匹配，显示基字不算异体字已支持。另取 GB/Screen 字库声明的前三个 UVS 做原文保留与渲染检查。
4. **Hina Mincho 的少量映射差异需注意。** JIS 参考集合缺 U+2016 `‖`、U+3000 全角空格、U+30FE `ヾ` 的直接 cmap 映射。空格缺映射不等于会显示方框；U+2016 与 U+2225、U+301C 与 U+FF5E 也不能擅自互换。样本已单列这些符号与重复号。
5. **Shippori Antique 不宜承担全部外语。** 其 JIS 参考集合的缺口包含希腊/西里尔等字符，即使常见日文段落能显示也不能声称完整集合覆盖。Zhi Mang Xing 更适合少量简体短句，不宜覆盖繁体、生僻姓名、公式或多语正文。
6. **竖排特性不等于古日语完整支持。** 除 Zhi Mang Xing 外均发现 `vert` / `vrt2`；Klee One 有 `ruby`。全部候选仍缺部分历史假名、变体假名。本轮截图观察了竖排标点、注音与 16px 正文；实际 Android 行高和字体回退仍需接入后验证。
7. **系统回退和缺字框必须单独看。** 14 张候选页面刻意使用“候选字体 + 系统字体”，通过 Chromium 的实际字体信息记录字形来源。古假名、数学花体、新 Emoji 样本中仍可见缺字框；这不是 UTF-8 损坏，也不是“浏览器测试通过”就不存在缺字。应用已有的符号/Emoji 专用回退本轮保持不变，候选页面不冒充已接入应用。

## 建议的后续选择

| 候选英文 ID（尚不可用于应用） | 用途和边界 |
| --- | --- |
| `lxgw-wenkai-gb` | 简体中文局部文楷和较长文字的优先候选；覆盖较广，保留生僻字/符号回退 |
| `lxgw-wenkai-screen` | 小字号、深色背景阅读的优先比较项；笔画较厚、度量与 GB 不同，需单独验证行高 |
| `zhi-mang-xing` | 少量行草短句、标题；不推荐承担多语长正文 |
| `klee-one` | 日文手写、注音、竖排优先候选；Regular/SemiBold 已测，需保留缺字与古假名回退 |
| `hina-mincho` | 柔和文学段落；需针对上述标点/重复号和罕见字回退 |
| `shippori-antique` | 日文复古标题/短段落；外语混排需要专门回退 |

上述 ID 仅作未来映射建议。当前软件的具体局部字体仍只有 `caveat`，说明与调用语法见[局部字体文档](local-font-styles.md)。

## 验证与复现

- FontTools **4.61.1**，Unicode 属性数据库版本见 JSON；检查 name、cmap format 4/12/14、OpenType 特性、度量与所有文件 SHA-256。
- **14 个候选页面通过自动检查**：七个文件 × 深浅色，字体实际加载、原文/组合序列/选择符不变，无脚本错误、无外部渲染请求。此结果验证加载与内容完整性，不代表覆盖率 100%。
- 应用修改 **116 项 JVM 测试通过**，**24 组局部字体 + 16 组既有符号浏览器回归通过**。普通字体类别和旧泛称均已从可用映射移除。
- 本轮没有安装 APK、进行真机测试、向 GitHub 推送或把候选字库加入应用。

本机截图与逐段字形来源在 `build/font-fontid-20261204/report/`，打开 `gallery.html` 查看深浅色对照；`coverage.json` 保留完整缺字列表，`browser-results.json` 保留实际字体来源。复现：

```sh
python scripts/test_font_candidates.py --manifest build/font-fontid-20261204/test-manifest.json --output build/font-fontid-20261204/report --dependencies build/font-fontid-20261204/python-deps
node scripts/verify-font-candidates.cjs build/font-fontid-20261204/report
```

脚本读取已下载且带哈希的测试文件，不联网获取字体。FontTools 为本机测试依赖，不是应用依赖。

## 上游与标准

- [LXGW WenKai GB](https://github.com/lxgw/LxgwWenkaiGB/releases/tag/v1.530)、[LXGW WenKai Screen](https://github.com/lxgw/LxgwWenKai-Screen/releases/tag/v1.530)
- [Google Fonts 固定修订](https://github.com/google/fonts/tree/3e6a55cf5c3a745ae5a90fef4229e9bcb8f1352a)
- [OpenType cmap format 12/14](https://learn.microsoft.com/en-us/typography/opentype/spec/cmap)：区分增补平面字符与变体序列。
- [Hina Mincho 上游](https://github.com/satsuyako/Hina-Mincho)：源码和历史二进制可能不同，最终以所测文件版本为准。

资料通过 AnySearch 与 Tavily 交叉检索，覆盖结论以本轮实际字库和浏览器数据为依据。
