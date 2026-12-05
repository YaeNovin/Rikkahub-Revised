# 构建与本地验证

## 环境

Android 工程使用 Gradle wrapper、JDK 21 和 Android SDK；具体插件及依赖版本以 `gradle/libs.versions.toml` 为准，SDK 版本以 `app/build.gradle.kts` 为准。首次克隆需要初始化 Material Color Utilities 子模块：

```text
git submodule update --init --recursive
```

在本机 `local.properties` 中设置 `sdk.dir`，或使用 `ANDROID_HOME`。该文件、签名密钥与密码不进入 Git。保留 `gradle/wrapper/`、Room schema、离线渲染依赖、第三方许可证和 `third_party/hugeicons-compose/` 的校验后 AAR，它们属于构建输入。

Web 模块的前端资源来自 `web-ui/`；先依据该目录的 `package.json` 安装相应 Node/pnpm 版本并运行 `pnpm install --frozen-lockfile`。根目录的 npm 开发工具与 Web 子项目的 pnpm 依赖分别管理，不上传任何 `node_modules`。

## 日常命令

```text
python scripts/build_qa.py
python scripts/build_qa.py :app:assembleDebug
python scripts/build_qa.py :app:testDebugUnitTest --tests '*MarkdownCitationTest'
```

Python 入口使用标准库，可在没有本机资源库时直接调用 Gradle wrapper。需要仅使用已有依赖时加 `--offline --max-attempts 1`；缺少依赖会直接失败，此时应恢复依赖后再构建，而不是删除全部缓存。

QA 包 ID 为 `me.rerere.rikkahub`，沿用旧测试安装身份；Debug 和 Revised 正式版使用独立包 ID。覆盖安装前必须核对包 ID 和签名。详见 [签名连续性](RELEASE_SIGNING.md)。

## 内存预算

优先使用 Python 构建入口。它会读取物理可用内存和 Windows 系统提交余量，取较小值进行预算，
为系统及其他应用预留约 1.5–3 GiB；余量不足时退出，不启动 Gradle，也不会自动终止其他应用。
这属于估算保护，堆上限不等于进程实际内存或整个构建的硬性上限。

| 进程或任务 | 默认预算 |
| --- | --- |
| Gradle | 通常 2 GiB 堆；普通构建余量至少 7 GiB 时用 3 GiB；Metaspace 768 MiB，代码缓存 192 MiB |
| Kotlin | 在 Gradle 进程内编译，避免额外 Kotlin daemon 的堆 |
| Lint | 独立 JVM 堆 1 GiB；余量至少 8 GiB 时允许 1.5 GiB，计入合并预算 |
| JVM 测试 | 最大 384 MiB 堆，保留任务自身更小的限制；单测试 fork |
| 前端 Node | 512 MiB old-space，保留其他 `NODE_OPTIONS`，只改子进程环境 |
| 并行 | 默认单 worker、禁用项目并行；同一资源库只允许一个 Python 构建入口运行 |

```text
python scripts/build_qa.py :app:assembleQa --print-plan
python scripts/build_qa.py :app:lintQa --print-plan
python scripts/build_qa.py :search:lintDebug --heap-mib 1024 --offline --max-attempts 1
python -m unittest discover -s scripts -p test_build_memory.py
```

`--print-plan` 仅显示当前预算，不构建。`--heap-mib` 可显式指定 1024–4096 MiB；较小值适合小模块或已编译的定向测试，
不要据此认为完整应用编译也只需 1 GiB。`--max-workers` 增大时会相应增加 Lint 的预算需求。
只有明确接受内存不足风险时才使用 `--allow-low-memory`；它仍保留各 JVM 上限。
不要通过原始 `-Dorg.gradle.jvmargs` 或 Kotlin daemon 参数绕过入口预算。

每次尝试启动前会重新测量，并在 `build/reports/qa-build/` 保存 `memory-plan.json` 和
`memory-attempt-N.json`。资源库的操作系统文件锁在进程退出后释放，不用删除锁文件来处理失败。
其他系统无法读取可用内存时采用保守上限，但不能声称已有同等的系统余量检测。

IDE 和直接调用 Gradle 的静态默认值为 3 GiB 堆、768 MiB Metaspace、单 worker、进程内 Kotlin 及 1 GiB Lint 堆；
它们不会执行 Python 的动态检查和共享资源库互斥。空闲 Gradle daemon 的超时为五分钟；Python 入口仍使用 `--no-daemon`。

## 本地空间与清理边界

共享 SDK、JDK、Gradle、AAPT2、依赖、AAR 和 Maven 镜像统一复用资源库，不为每次验证复制一套用户缓存。
保留一个当前隔离验证目录；旧的无 Git 隔离源码和可重建产物在保存测试结果后清理。
旧检出含有 `.git` 时，先核对分支、未提交文件和其他任务使用情况，不按临时目录整体删除。
Windows junction、符号链接只检查链接本身，不沿链接进入其他项目或共享资源后执行递归删除。

保留构建输入、Git 历史、实验源码、签名与 ADB 密钥、发布记录及正式产物。
可删除的通常是旧隔离构建副本、重复的源码 tar、过期中间产物和已核对一致的归档；
不要用清空 `modules-2`、SDK 或 Gradle transforms 的办法解决磁盘占用，这会破坏离线复用。
机器专用清理清单、压缩后的历史报告和执行回执保留在忽略的 `docs/local/`，不作为可移植脚本发布。

## 可选的本机资源库

`scripts/local_build_resources.py` 从环境变量 `RIKKAHUB_BUILD_RESOURCES` 或仓库上一级的 `build-resources/resources.json` 读取可选配置。不存在该文件时使用普通 wrapper/SDK 配置，其他开发者不需要复刻维护者的磁盘布局。

配置格式为 `schemaVersion: 1`，包含 `gradle`、`javaHome`、`gradleUserHome`、`androidSdk` 和 `mavenRepository` 的本机路径。`agpVersion`、`aapt2` 可用于匹配本机 AAPT2。配置与资源库留在仓库外，Python 入口仅为构建子进程设置环境变量，不改系统环境。

本机历史迁移脚本属于维护工具；不要在另一台电脑上直接运行带预设清理目标的操作。C/D 盘迁移、空间统计和设备原始报告仅保留在忽略的 `docs/local/`。

## 推送前清单

```text
python scripts/prepare_github.py
python -m unittest discover -s scripts -p test_prepare_github.py
```

脚本只读取 Git 路径与候选文件，生成源码、单独审阅、待处理、排除四类清单；不会暂存、提交、推送或访问远端。输出在 `docs/local/github-preparation-current/`，匹配的凭据值不进入报告。它检查常见凭据形式和本地链接，不能替代内容、图片来源与 Git 历史审阅。
