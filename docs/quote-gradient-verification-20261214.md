# 引号渐变与 Agnes 适配验证

## 修复内容

本次继续使用正文外层画布绘制颜色、独立字形遮罩裁剪的方案，保留原有取色规则、背景和全局文字设置。

- 生成字形遮罩前清除原始 span 与链接样式中的画刷，避免旧画刷干扰遮罩；保留字体、排版与占位符信息。
- 布局校验仍检查换行位置、基线、占位符等，允许 Android 字体栈产生的一像素取整差异。
- 单帧硬件绘制失败时显示可读的纯色，下一帧允许恢复，不再永久禁用该段渐变。
- 无气泡模型回复直接使用已经就绪的背景明暗样本，减少设置与背景异步就绪期间的错误前景色。
- MCU 颜色表改为内置预计算结果，保持与运行时算法一致；同时兼容源文件 gzip 与 AAPT 解压后的资产。缺失时仍可回退到原算法。
- 先生成长边 128 像素的预览色场，再在后台完成原有完整精度色场。两者共用原始积分采样器、字形范围半径、遮罩和屏幕坐标，通过 240 毫秒交叉淡化切换。
- 完整色场仍保留原有最高 1024 像素的采样精度。滚动复用缓存，不重复截取背景；完整细化失败时保留已有预览。

## 真机与证据范围

使用 vivo V2301A、Android 16，独立包 `me.rerere.rikkahub.revised.debug`。最终安装版本为 `3.1.2-20261219-192300-debug`；此字符串是构建标识，不作为报告日期依据。

测试直接把内置真实参考图 `app/src/androidTest/assets/qa/quote-reference.jpg` 写入测试包私有目录并作为背景，不访问相册、不调用模型、不读取聊天记录。实际正文路径为生产 `MarkdownBlock`；诊断仅在 Debug 测试页通过局部观察器启用。

不能仅凭截图中的蓝色像素认定渐变成功，因为照片本身也包含蓝色。本次同时读取生产画刷的实际绘制状态、遮罩状态与布局匹配结果，并使用另一个 GPU 探针核对字形像素。

## 同一最终包的正文验证

| 模式 | 首次检测到渐变 | 预览色场计算 | 从色场任务开始至完整精度就绪 | 首屏 / 上滑后 / 下滑后 / 细化后的有效渐变段 |
| --- | ---: | ---: | ---: | --- |
| 深色 | 3,275 ms | 1,551 ms | 19,984 ms | 5 / 6 / 5 / 5 |
| 浅色 | 2,459 ms | 1,280 ms | 17,427 ms | 5 / 6 / 5 / 5 |

首次检测时间从测试页启动命令返回后开始轮询，包含背景就绪与预览准备；不是严格的冷启动基准。每个采样点的布局错配数均为 0。最后采样在完整色场就绪后额外等待 400 ms，覆盖淡化完成后的状态。

预览解决完整色场准备期间长时间显示纯色的问题，完整细化仍需约 17–20 秒后台计算。本轮只在一台设备、同一真实参考图上测量，不承诺所有设备的固定耗时，也未对淡化中间每一帧做颜色误差证明。

早期完整精度诊断记录过 17,868 ms 与 21,810 ms 的色场准备耗时，但前者没有可靠版本标识，后者使用旧 Debug 版本命名；它们仅保留为排查材料，不用于严格的最终包 A/B 加速结论。本次可比数据以以上同一已安装版本为准。

## 最终 GPU 像素对比

合成背景与真实照片各 5 组，涵盖字体内部 padding 开关、0.25/0.5/17.5 像素位置变化、1.15 倍缩放等情形。

- 每种背景采样 93,874 个字形像素，共 187,748 个。
- 10 组均实际使用渐变，遮罩布局匹配。
- 遮罩缺失、额外遮罩及超过 5/255 的 RGB 通道误差计数均为 0；最大误差为 5/255。
- 真实照片各组识别到 24–26 个字内多色的字形，确认单字内部也可呈现不同颜色。
- 比对对象是屏幕坐标下的预期完整色场；该测试验证取色坐标、字形裁剪与最终绘制一致性，不等同于对每张照片的审美或任意像素对比度保证。

两个正文用例和 GPU 用例结束后均确认恢复原亮屏超时 `600000 ms`。

## 构建与模型适配

使用 `D:/Codex/rikkahub/build-resources` 的本地资源完成独立 Debug 主包和测试包构建。AI 模块 703 项、App 模块 1,705 项 JVM 测试通过，共 2,408 项，失败、错误和跳过均为 0。本轮未重新执行完整 Lint。

Agnes 已补齐 3 Flash/Pro、2.5 Pro/Beta/Theta 的能力、上下文推断、独立参数页和专用图标。Chat Completions、Responses、Messages 分别处理已确认的参数边界，只有 Agnes 3 的 Chat Completions 开放视频；未开放未经证实的音频能力。详见 [模型适配说明](agnes-model-adaptation-20261214.md)。

请求构造与能力检测测试已通过；本轮没有使用用户凭据调用真实 Agnes 服务，也未执行 GitHub 推送或正式发布。

## 本地证据与复现

证据保留在忽略的 `build/` 目录，不将真实参考图和设备日志追加到版本库：

- `build/quote-production-device/quote-reference-production.json`、`light/quote-reference-production.json`：同版本深浅色正文绘制状态与阶段耗时。
- `build/quote-production-device/comparison.json`：由上述结果生成的简要汇总。
- `build/quote-production-device/quote-reference-gradient.png`、`light/quote-reference-gradient.png`：最终正文截图。
- `build/quote-audit-final/`：合成与照片 GPU 数据、字形遮罩、色场和设置恢复记录。
- `build/reports/qa-build/20261219-192229/attempt-1.log`：最终构建记录。

```powershell
python scripts/qa_quote_reference.py --serial <device>
python scripts/qa_quote_reference.py --serial <device> --skip-install --light
python scripts/qa_quote_gradient.py --serial <device> --reference app/src/androidTest/assets/qa/quote-reference.jpg --only probe --output build/quote-audit-final
```

`--skip-install` 会核对安装版本与当前 APK 元数据；运行前删除旧应用内结果，本地旧证据归档，避免把旧成功记录当作本次结果。设备自动化应顺序运行，避免同时注册 UiAutomation。
