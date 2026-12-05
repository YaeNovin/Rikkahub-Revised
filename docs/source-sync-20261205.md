# 2026-12-05 分批源码同步

本轮从本地与远端共同提交 `2ce1176faca61d30e82752269eec80ddc75341e0` 出发，通过 GitHub Git Data API 分主题提交和非强制更新 `main`。没有创建 Release、标签或上传安装包。保留既有版本号。

| 批次 | 内容 | 提交 |
| --- | --- | --- |
| 构建资源管理 | 单工作进程、Gradle/Kotlin/Lint 内存预算与可复用 Python 构建工具 | [9701bd1](https://github.com/YaeNovin/Rikkahub-Revised/commit/9701bd13663903dc261d11007caa4452bb8172f5) |
| 字体与渲染 | 四款中文/日文原字库及 OFL、局部字体与字簇基础、区域/真实字形覆盖约束、九批测字资料 | [ef23fa0](https://github.com/YaeNovin/Rikkahub-Revised/commit/ef23fa09a020c629f9dc062122540f758314c5e2) |
| 字体回归补充 | 新字体加入交互夹具，移除旧渲染目录版本/条目数假设 | [8789aa0](https://github.com/YaeNovin/Rikkahub-Revised/commit/8789aa045185abf917a6b8eb3a33e9394d5b2449) |
| 模型适配 | 厂商请求、型号/容量、参数页、图标，以及本轮覆盖审阅和矩阵 | [e52c57a](https://github.com/YaeNovin/Rikkahub-Revised/commit/e52c57a69deef3341b1fe7aff4e7c48e8f57288e) |
| 文档索引 | 本文、索引、脚本说明与第三方许可说明 | 随本文最后提交 |

每次推送都检查远端父提交，按实际内容校验 blob/tree/commit 标识；遇到临时 TLS 超时可恢复上传，未进行强制覆盖。最后核对远端完整文件树与本地发布提交，并将本地分支及 `origin/main` 指向同一个结果。

Desktop 和实验性 Three.js 保持本地：不上传模块与资源，也不上传 `settings.gradle.kts`、版本目录中仅服务 Desktop 的新增配置。Debug Manifest 只提交字体测试入口，Three.js 实验 Activity 声明保留在本地。下载的技能包、缓存、原始设备证据、密钥/签名材料和安装包不在本轮提交中。

公开 JSON 文档统一按 LF 存入 Git；应用自有图标来源清单同样规范化换行。原字体、SVG 与许可证继续按已记录的原始摘要校验，不对供应商原文件统一改写换行。

验证：模型模块 **604 项**与应用 **1,521 项** JVM 回归通过，构建预算 Python 回归 **9 项**通过；应用参数页面及主代码编译通过。字体真机/浏览器验证沿用其实际独立测试记录，不能解释为本轮进行了付费在线模型调用。完整 Android Lint 与新参数的额外真机操作未在本轮执行。

详见[字体字形一致性](local-font-glyph-consistency-20261205.md)、[模型覆盖审阅](model-coverage-review-20261205.md)和[42 型号矩阵](model-coverage-matrix-20261205.json)。模型审阅明确列出已实现范围、通用参数回退及仍需独立开发的协议功能。
