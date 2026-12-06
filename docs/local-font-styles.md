# 聊天内具体字体标记

四款已处理的中文、日语字体现已正式随包，具体资源、内容/语言契约和验证见[正式接入记录](bundled-local-fonts-20261205.md)。此前测字及 P0/P1 记录保留其当时状态，不代表当前可用名单。

共享汉字的显示已进一步约束到原字库实际覆盖与固定区域排版，见[字形一致性](local-font-glyph-consistency-20261205.md)。四款新字体不再在成功应用的片段内混入系统缺字回退。

用户与模型使用成对的 `span data-font`，按**已安装字体的英文 ID**选择局部字体：

```markdown
普通正文，<span data-font="caveat">A handwritten note</span>，一段普通正文。

<span data-font="lxgw-wenkai-gb" lang="zh-Hans">一段中文。</span>
<span data-font="klee-one" lang="ja">日本語の文章。</span>
```

## 当前可用字体

| 英文 ID | 字体 | 固定版本 | 说明 |
| --- | --- | --- | --- |
| `caveat` | Caveat | 2.000 | 随笔式钢笔手写，适合拉丁/西里尔字母的短句、便签和创作片段，400–700 字重；不覆盖的字形沿用既有回退，不承诺中文、日文变为手写 |
| `lxgw-wenkai-gb` | LXGW WenKai GB | 1.530 | Regular 400；中文，须 `lang="zh-Hans"` 或有效中文声明 |
| `lxgw-wenkai-tc` | LXGW WenKai TC | 1.530 | Regular 400；中文，推荐 `lang="zh-Hant"`；保留共形字限制 |
| `klee-one` | Klee One | 1.100 | Regular 400；日文手写，须 `lang="ja"` |
| `hina-mincho` | Hina Mincho | 1.100 | Regular 400；日文文学明朝体，须 `lang="ja"`；缺字时整段撤销局部字体 |

不再把 `body`、`sans`、`serif`、`mono` 等系统普通字体类别加入局部字体清单，也不再把不同字体统称为 `handwriting`。模型查询结果逐字体提供名称、版本、说明。实际可用的英文 ID 才能用于选择字体；大小写不敏感。

未知 ID、旧的普通字体类别、旧 `handwriting`、路径、URL 和未安装字体名均不选择字体，文字继承所在位置的字体，不会重设正文或发起下载。旧标记中的正文继续可读；嵌套字体指令不生效。结束 `</span>` 后自然恢复外部正文，无需额外的“普通正文”字体 ID。

原有全局外语艺术字体与符号/Emoji 机制保留；本次将局部字体内容规范为纯文本，公式、Emoji、IPA、Ruby、代码和其他格式放在字体标记外。四款新增原 TTF 和许可证均已随包，完整摘要见字体 manifest。

## 渲染与交互边界

- 支持正文、列表、引用、表格中的纯文字；链接可包裹局部字体，局部字体本身不包裹其他格式。
- 中文字体只接受中文语言声明及汉字正文；日语字体只接受日语声明及汉字/假名正文。共享汉字的实际语言由作者声明，不靠字形自动猜测。
- 内容或语言校验不通过时，整段取消局部字体，保留文字及原有格式显示。
- 四款中文/日文字体按 ID 固定地区字形；不接受与该区域矛盾的 `lang`。实际字库覆盖不足时整段回退，不保留零散的局部字体片段。
- 单段最多 32,768 字符、解析上限 32 层（不接受嵌套字体应用）；未闭合或超限标记不作为局部字体指令。
- 代码围栏、行内源码、显式 code/pre/kbd/samp、公式与内嵌占位对象保留自身字体。
- 原始消息与标记按原样保存、发送；字体选择不进行 NFC/NFKC 改写，不替换普通字母为花体 Unicode，不改变 UTF-16 链接注解偏移。
- 不接受任意 CSS、事件处理器、外部字体资源或全局字体设置写入。原有自定义字体与 WebView 文件访问权限边界不变。
- 原生正文复用既有 Caveat 字体实例与符号/Emoji 回退；复杂文学段落与完整消息预览采用相同的具体字体 ID。普通局部字体不新建 WebView。

## 模型如何发现

渲染目录版本为 **18**，`inline_font`（别名 `local_font` / `local-font`）归入文字类：

- `get_font_parameters` 返回字体 ID、版本、用途索引；提供 `id` 才展开一个字体的规则。`get_text_capabilities(section="fonts")` 也可获取该索引。
- `list_renderers(renderer="inline_font")` 返回精简索引；具体字体语法与语言规则通过 `get_font_parameters(id="字体id")` 获取。索引包含 `changes_global_settings: false`、`external_fonts: false` 和逐字体的 `id` / `version` / `description`（字体选择仅使用 `id`）。
- 工具提示只推荐实际可用的英文 ID，包含四款随包中文/日语字体，其他未安装候选仍不可选。
- `render_content` 校验完整标记、可用 ID、语言与纯文本内容；普通字体类别、未知 ID 及代码围栏内标记不能当作可用字体。
- 逐字体提供 `language_scope`、`shaping_locale`、`lang_required`、`example` 和 `limitations`，保留语言、字形和字符限制。只从当前可用快照输出，因此不逐项重复 `availability`；统一的 `glyph_source` 放在清单级。模型不能通过受控标记选择字重，不返回 `weights`。界面显示名与字重资源继续由 `local-fonts-manifest.json` 管理，构建核对其完整性与版本。

## 历史本机验证（2026-12-04）

以下数字对应最初 Caveat 实现，当前接入验证见[正式接入记录](bundled-local-fonts-20261205.md)。

- **116 项定向 JVM 回归通过**，Release 主代码与测试编译通过。覆盖消息、GFM 容器、链接偏移、Unicode 增补平面字符与 NFD 组合字符保留、旧 ID 回退、源码隔离及模型 JSON。
- **24 组局部字体离线浏览器检查通过**：深浅色 × 默认/手写/等宽全局字体 × 两种 Emoji 选择 × 段落/完整消息预览；外部请求 0，JavaScript 错误 0。
- **16 组原有符号排版浏览器回归通过**，继续核对既有字体与缺字策略，外部请求 0、脚本错误 0；详见本机 `app/build/reports/symbol-typography/` 记录。
- 构建使用统一离线 Gradle 缓存、单工作进程、Gradle 堆 1024 MiB 和测试堆 384 MiB，遵守内存预算。

测试源码位于忽略目录 `build/categorized-tools-20261204/source/`，JVM 日志为其 `build/reports/qa-build/20261204-210748/attempt-1.log`。

生成生产 HTML 夹具后，运行 `node scripts/verify-local-fonts.cjs <测试源码根目录>`；原有符号回归在测试源码目录中运行 `node scripts/verify-symbol-typography.cjs`。本轮为本机检查，没有安装包发布或真机验证。
