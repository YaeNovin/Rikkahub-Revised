# Emoji、花体字与符号字体

新增候选字体的全部本机测字结果、接入方向和未完成事项见[字体测字总览](font-audit-overview-20261205.md)。本页仍描述当前已有的随包字体基线，不将候选视为已接入。

本轮固定的离线资源基线如下。数据格式版本、字体版本和 AndroidX 版本分别记录，不将它们合并成一个版本号。

| 部分 | 版本 | 用途 |
| --- | --- | --- |
| Unicode Emoji 数据 | **18.0**（选择器标记 `18.0.0`） | 3972 个完整序列/独立组件，3963 个完整 Emoji 序列；由官方 `emoji-test.txt` 生成 |
| AndroidX Emoji2 | **1.7.0** | 原生 Compose 的 EmojiCompat 识别、组合序列和离线字形加载 |
| Noto Emoji 2D | **2.057** | 随包彩色 Emoji；发布标签 `v2026-09-24-unicode18_0`，使用带 EmojiCompat 元数据的字体 |
| Noto Sans Math | **3.000** | Unicode 数学花体、Script、Fraktur、双线体，以及普通箭头、数学运算符和相关技术符号的字形回退 |
| Noto Sans Symbols 2 | **2.008** | 装饰箭头、框线、盲文、部分装饰和补充符号回退 |
| Caveat | **2.000** | 可选手写艺术字体，支持 400–700 字重；不覆盖的文字继续使用系统字体 |

Google Fonts 文件固定于提交 `5026800714d07231937d92eb4cceabf06e05d74e`。实际字体的 name 表版本、来源 URL、SHA-256 和许可证记录在 `app/src/main/assets/html/renderers/fonts/symbol-fonts-manifest.json`。Unicode 数据和字体的更新状态可能不同，升级必须核对实际文件及序列支持，不能仅凭网页标题判断。

## 使用方式

设置 → 界面偏好 → 聊天显示：

- **新版 Emoji**：默认使用随包字体，关闭后优先采用系统 Emoji；系统字库缺少的完整 Emoji 序列仍由随包字体补齐。系统字体所支持的版本随 Android、ROM 和系统更新变化。
- **聊天字体 → 手写艺术字 · Caveat 2.000**：为普通文字提供装饰性外观。中文等不在字体覆盖中的文字回退系统字体；仍可使用原有的自定义字体入口导入适合其语言的字体。

已有的 `𝓐`、`𝒜`、`𝔄`、`𝔸`、`ℬ` 等使用专门的符号字体，不将普通 A 自动换成数学字符。不进行 NFKC 改写，发送、存储、检索和复制保留原文。Unicode 数学字母还可能具有数学意义，字体外观不替代其语义。

聊天正文还支持[具体字体的局部标记](local-font-styles.md)，模型使用已安装字体的英文 ID（目前为 `caveat`）选择局部字体，每个字体有独立说明；不映射系统普通字体类别，不修改全局字体设置。另见[中文、日文候选资源](font-candidates-cn-ja-20261204.md)，指定候选字库只在本机目录测字，尚未加入应用。

## 显示链路与边界

- 原生正文通过 Span 字体回退显示符号；代码块和行内源码保持其自身字体。链接及引用注解的偏移不变。
- 普通 Unicode 箭头和运算符只选择字体，不触发公式识别。2026-12-02 核对固定字体的 cmap 后，将 `→`、`←`、`⇒`、`⟶` 等从缺少对应字形的 Symbols 2 改到实际收录它们的 Math 字体；原生和离线预览使用相同范围。Emoji 可用的箭头保留表现选择符与用户的 Emoji 设置。字体文件和上述版本号没有变化。
- EmojiCompat 使用随包字体在后台加载一次，替代系统可下载字体初始化器；本功能不向字体服务或 CDN 请求资源。Android 15 以上也显式启用这份固定 Emoji 字体，用户仍可在聊天中切换系统样式。
- 系统优先模式在原生层按完整 Emoji 序列检查 `Paint.hasGlyph`，只对缺失序列补字体 Span，保留既有字形；结果缓存有上限。行内源码也保留缺字补齐，不改文字或注解。浏览器的系统/手写/等宽字体链末尾保留离线 Emoji 字体，不能将关闭样式开关等同于禁用所有缺字回退。
- Emoji 选择器在后台读取数据和构建索引，按基础序列进行分组；搜索覆盖所有分类，保留肤色、性别、方向和 ZWJ 差异。暂未加入 CLDR 中文关键词，不把英文名称检索描述为中文语义搜索。
- 学术正文和整条消息预览共用离线符号排版器，使用相同的手写字体、数学符号及 Emoji。尊重文本/Emoji 表现选择符，不处理代码、公式、IPA、Ruby 注音和 SVG 内部文字。
- 原有自定义字体目前仍主要用于原生聊天；本次没有扩大 WebView 的文件访问权限来加载任意自定义字体。新增的随包 Caveat 在三条路径中统一。
- 头像占位文字按字素边界截取；已加载的 EmojiCompat 元数据补充新 Emoji 组合序列，避免直接截断 UTF-16 代理项。系统 ICU 的字素规则随系统版本变化。

本轮不引入 3D Emoji、贴纸、动画或将图片 Emoji 替换为网络图片。随包字体原始文件合计约 13.6 MB，APK 压缩后的实际增量以构建产物为准。

## 更新及验证

构建和运行不下载字体。更新时先获取并审阅上游资源，固定版本、提交及哈希，再执行：

```sh
python scripts/update_symbol_assets.py --source-dir <reviewed-source-directory>
```

目录应包含经审阅的 `download-manifest.json`、官方字体/许可证、`emoji-test.txt` 和 Unicode 许可证。脚本先校验哈希，再生成选择器数据、浏览器序列表及随包来源清单。

JVM 验证包括 `EmojiUtilsTest`、`UnicodeSymbolTextTest`、`SymbolTypographyPageTest`。后者生成真实生产 HTML 页面，再用 `node scripts/verify-symbol-typography.cjs` 检查原文不变、组合序列、主题、字体选择、源码隔离及离线加载。`SymbolTypographyDeviceTest` 使用独立 Debug 测试包验证 Emoji 元数据、字体字形、头像和实际布局。

## 官方参考

- [Unicode Emoji 18.0 数据文件](https://www.unicode.org/Public/18.0.0/emoji/emoji-test.txt)
- [AndroidX Emoji2 1.7.0](https://developer.android.com/jetpack/androidx/releases/emoji2#1.7.0)
- [MetadataRepo 的本地字体加载](https://developer.android.com/reference/androidx/emoji2/text/MetadataRepo)
- [Noto Emoji 固定发布](https://github.com/googlefonts/noto-emoji/releases/tag/v2026-09-24-unicode18_0)
- [Google Fonts 固定源码](https://github.com/google/fonts/tree/5026800714d07231937d92eb4cceabf06e05d74e)
- [Caveat](https://fonts.google.com/specimen/Caveat)

Unicode 数据遵循随包 Unicode License V3；本轮字体均保留上游 SIL Open Font License 1.1。字体文件未修改。
