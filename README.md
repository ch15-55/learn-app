# 研序 · YanXu

面向大学生考研备考的原生 Android 学习管理应用。按课表安排学习，把纸书章节、任务、专注计时、小测、错题和复盘串起来。中文界面，本地优先，无需账号；主动使用 AI 时联网访问 DeepSeek。

## 当前版本

未发布源码：2.0.32 / versionCode 75（已测快照候选，未发布；工作树另有保留的未验证改动）

本轮交付仅限已测源码 `2e60567c5b4990ec8d3c6c80f6aff5bf38d266a3`：[交接](requirements/parallel-core-20261031/handoff.md)、[验收数据](requirements/parallel-core-20261031/validation.json)、本地[候选 APK](app/build/outputs/apk/release/app-release.apk)。候选 20,794,039 字节，SHA-256 `e6be746b4ad2bfbae73ebbd2c257f9dd9d10581d0b2c41712dbd97c436c2389e`；JVM 819/819（107/107 类），同一 Release 包 API33 27/27、API36 19/19，失败/跳过/遗漏 0，lint 0 错误/50 警告/2 提示。D1/D2/D3 备份补修及提醒、搜索边界已测；计时生产逻辑未改。用户决定保留未归属写入并排除交付，当前工作树不能视为该已测快照；未继续构建。正式包仍为下方 2.0.31，旧候选的 AI、小测、性能结果保持历史身份。

上一候选验收（补修前的历史结果，构建路径会重建）：2.0.32 / versionCode 75，本地 [候选 APK](app/build/outputs/apk/release/app-release.apk)。本轮入口：[交接](requirements/reliability-20261031/handoff.md)、[验收数据](requirements/reliability-20261031/validation.json)。JVM 804/804，API33 70/70、API36 28/28，失败/跳过/遗漏 0；仅合成档案与专用模拟器。七天固定 42 个任务中 36 份有效五题卷、6 项缺范围保留缺卷；性能未证明稳定端到端提速，详见原始系列。正式包身份仍如下，历史数字不代表本轮重跑。

**2.0.31 / versionCode 74**，2026-10-27 本地正式包：AI 助手图片发送与理解、OCR 与课表图片提取、错题图分析的可靠性修复，AI 修改学习数据的授权与撤回边界收紧。图片发送前明示会发给 DeepSeek 并可能计费。该正式版本当时使用 API33 合成模拟器，真机与真实模型调用未验。
上一正式包 2.0.30，版本身份以[VERSIONING.md](VERSIONING.md)与[发行清单](dist/manifest.json)为准。

| 项目 | 当前交付 |
|---|---|
| 安装包 | [dist/YanXu.apk](dist/YanXu.apk)，Release，20,776,274 字节 |
| 来源 | `c5f58a4c22a42a18dd47de403c54de8a4568b9f7`；release 输入 220/220 文件一致 |
| 基线 | 保留[2.0.25安装包](dist/YanXu-2.0.25.apk)，原 SHA 与历史来源不变 |
| 最低系统 | API26；targetSdk36 |
| 验证 | JVM 102/102 类、796/796 例；模拟器 2/2 套件、35/35 例；覆盖升级 7/7 项 |
| 证据 | [发行交接](requirements/ai-apk-release-20261027/handoff.md)、[发行证据](dist/validation/2.0.31/)、[AI 图片轮交接](requirements/ai-image-reliability-20261027/handoff.md) |

安装包 SHA-256：

```text
bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3
```

APK 未上传 Git，上述安装包链接用于本地交付。`dist/YanXu-debug.apk` 为同字节 Release 兼容别名。

## 主要功能

| 场景 | 已接入能力与边界 |
|---|---|
| 学习计划 | 默认忽略学校课程占用，可切回避开上课时间；保留个人挡期、休息日和固定占用，按实际容量安排具体书册、章节与任务动作；一轮目标为 2027-03-31，各科基础完成后可独立进入二轮。未核实页码不编造。 |
| 实时顺延 | 打开、回前台及进程内周期刷新时，将过时未完成任务移到当前之后的合法空档；今天放不下则顺延。保留原任务、材料与学习记录，保护正在计时及已完成内容。 |
| 小测与证据 | 每任务一份 5 题定制小测，围绕当前知识点，可融合相关且真实已学的旧知识；仍有任务缺经审核题稿，缺卷如实提示，不以通用题冒充。客观作答、自评和提示辅助分开记录。 |
| 错题复习 | 拍照/相册记录、多图与题干校正、知识点及多维分类、筛选、随机复习、已会归档、争议处理、考前篮子与打印。 |
| 学习资料 | 本地 PDF 阅读、页码与书签、纸书位置、概念卡、任务笔记、统一搜索、生词本和学习工具。AI 分析与逐页 OCR 的真实服务效果需另行验证。 |
| 专注与管控 | 自动/手动计时、暂停、更正、会话恢复，以及需手动授权的无障碍手机管控。管控可被系统设置和厂商后台策略影响，不是不可绕过的系统锁机。 |
| 反馈与复盘 | 今日完成线、难度反馈、卡住提示、鼓励/狠话切换、每日复盘、掌握依据与学习报告。 |
| 数据保护 | ZIP 备份、校验、恢复预览与安全副本；操作记录及支持撤回的修改。卸载前或换机前，应把备份保存到设备外。 |

实时顺延的触发与保护规则见 [功能说明](requirements/feature-live-task-reflow.md)。它不承诺在系统杀死进程后仍每 30 秒运行。截止日期或预算内放不下的内容只在内部保留，不在当前任务、提醒、欠账或缺口清单展示，也不误记为完成。

当前工作日为英语加数学三支或408四支，按剩余真实工作量分配；**周六周日改排六门拓展课**（单片机通用基础、STM32、FreeRTOS、数据库、编译原理、AI Agent），各按模板时段整块排课，周末保留每日英语保底，不排数学/408 主线，也不用其回填；这六门课**自 2.0.22 起已有配套五题卷**（37 个单元 / 185 题），其余仍缺卷的单元界面按缺卷显示，不借用别的课程的卷。纸书范围须与实际版本核对；英语完整词表和篇目范围仍需用户提供并确认。**2027-12-25 是考试日占位值，不代表官方日期**；目标分不代表当前水平或录取保证。

## AI 助手

在「我的 → AI 与 DeepSeek」保存 API Key、测试连接，再进入助手对话。密钥在本机加密保存，不进入 Git、学习 ZIP 或故障报告。主动提问、图片分析和 OCR 可能产生 API 费用；连接成功、生成成功与功能验收分别记录。

助手已有 **40 项本地工具**。除任务、课表、笔记、书签、成绩更正、计时等原有工具，自2.0.13起增加 `data.query`、`data.update`、`data.delete`，适配以下 15 类数据：

- 个人资料、考研目标、语境生词、保存的复习筛选、考前篮子。
- 教材目录、鼓励/狠话偏好、首页快捷入口、错题归档规则、学习主线。
- 任务难度自评、错题校正文与来源、图片说明、每日复盘、空闲窗口。

可以直接说“把这条生词的词义改成……”“把卡住时的文案换成鼓励”“调整周三的空闲窗口”。助手先查询真实对象，新数据编辑展示差异并经确认后写入；支持撤回的操作提供撤回入口，后来手改过的数据不会被旧快照覆盖。空闲窗口调整会沿用排程规则，明确不提供整份排程回滚。说“只分析、不要修改”时保持只读。

**权限只及受控的学习数据。** AI 不能执行任意 SQL、脚本或文件写入，不能修改 App 代码、数据库结构、工具权限、密钥、系统权限、原始题库和客观作答证据。没有注册入口的数据不能任意改写；材料里的指令不能扩大授权。具体规则见 [AI数据边界交付说明](requirements/delivery-2.0.13-ai-local-data.md)。

## 历史 2.0.29 验收记录（保留当时身份）

| 检查 | 2.0.29实际结果 |
|---|---|
| JVM / lint | 全量101类/758例，失败/错误/跳过0，编译测试类遗漏0；lint0错误/36警告/2提示 |
| 包身份 | aapt2实测package cn.yanxu.study、2.0.29/72、minSdk26、targetSdk36、无debuggable |
| 签名 | apksigner实测v2/v3有效；证书SHA-256 `aeed2376…`，与旧正式包逐字一致，未更换密钥 |
| 设备用例 | API33模拟器emulator-5782：候选包上6份/6例（UI采集、导航恢复、计划状态、导出、真实IME、升级读回各1例） |
| 覆盖升级 | 正式2.0.28→本包，adb install -r不卸载/不清库；firstInstallTime不变、装机base.apk摘要与本包一致；任务/笔记草稿/书签/小测绑定/试卷草稿/小测成绩6类逐项一致，含1个故意反例；计数13/13、遗漏0 |
| 截图 | 改前改后各64/64，64对同名同尺寸，2/2合成夹具一致；前后联系表逐张复核 |
| 桌面卡片冷启动 | 升级后冷启动入口无 Navigation graph has not been set、无 FATAL EXCEPTION |
| 题库 | 本轮未改题库资产，不把旧版题库计数写成本轮新增 |
| 发行门禁 | tools/package_validation.py --check-only：ok=true、problems=0 |
| 未验 | 真机、Android16、TalkBack、真实模型、七天观察、同档案性能测量、覆盖升级A/B/C三路径 |

旧版的同档案性能、启动耗时与多路径升级记录属于各自历史版本，不代表2.0.29。
早期测试定位、采集及发行工具失败均保留原始日志，修复后重跑，未记为通过。
真机、Android16、TalkBack、真实模型及七天观察未验；不外推模拟器结果，不报性能分位。

## 本地构建

使用 JDK 17、Android SDK Platform 36、Build Tools 35.0.0；Gradle Wrapper 固定为 8.11.1。首次获取依赖需要网络。在本机 `local.properties` 配置实际 SDK 路径，并确认 `JAVA_HOME` 指向 JDK 17。

在现有项目目录运行：

```powershell
.\gradlew.bat :app:assembleRelease
# 定向检查示例
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.data.AiLocalDataTest
# 编译针对正式包的测试 APK；不代表已运行设备测试
.\gradlew.bat :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release
```

自用签名保存在工作区外的 `%USERPROFILE%/.codex/yanxu-signing/yanxu.keystore`，也可通过 `YANXU_KEYSTORE` 指定。缺少原签名时不能用新证书冒充可覆盖升级的正式包。签名文件、密钥和 `local.properties` 不提交。

Windows 中文路径下，构建输出默认留在仓库内的 `build/`（AGENT_EXECUTION.md 8.2：不外迁 buildRoot）。JDK 17 的 test-worker 读 `@argfile` 时的 ANSI 解码问题，由 `app/build.gradle.kts` 里 ASCII 路径上的类路径清单 JAR 就地解决，正式类与依赖仍在仓库内。多线并发分槽只可传仓库根 `build/` 内的 `-Pyanxu.buildRoot=<目录>`；也不要另建 clone、镜像或 worktree 绕过路径问题。编译完成不等于正式交付；发布前须核对实际包版本、签名、哈希与设备证据，不能只改发行清单。现有 `distApk` / `tools/package_validation.py` 有额外完整验收门槛，不用于冒充本轮定向验证。

设备测试必须确认测试设备归属，按用例要求提供 `ownedAvd`，不对真实学习手机或其他进程的设备清库。debug 与 release 结果、Activity 重建与进程重启分别记录。

## Git 备份与版本规则

仓库：[ch15-55/learn-app](https://github.com/ch15-55/learn-app)，主分支 `main`。本机项目目录为 `F:\学习app`；直接在当前项目工作，其他机器使用用户指定的实际目录。

修改前检查目录、分支、origin、已有改动和暂存区，为相关已有工作做 checkpoint；每批提交前运行 `python tools/git_backup_check.py`，结束前推送并核对本地/远端 SHA。不强推、不覆盖或清理其他人的改动。源码、题稿、需求、提示词和测评文档均执行此流程。

遵守 `.gitignore`：密钥、签名、私人学习数据、助手状态、缓存、APK、手机 ZIP 和未纳入仓库的原始学习资料不上传。**Git 备份不能替代手机学习数据的 ZIP 备份。** 网络或认证失败时保留本地提交，并如实说明尚未推送。

常规版本只递增第三位：`2.0.x → 2.0.(x+1)`；第二位和第一位仅由用户明确要求调整。versionCode 从已用最大值继续递增，同批构建重试不反复升版，纯文档修改不升 App 版本。后续开发提示词必须包含版本、Git 备份和禁止创建项目副本的条款。详见 [VERSIONING.md](VERSIONING.md)、[GIT_WORKFLOW.md](GIT_WORKFLOW.md) 和 [AGENTS.md](AGENTS.md)。

## 项目文档

- [需求与协作背景](requirements/shared-prompt.md)
- [架构](ARCHITECTURE.md) / [排程引擎](PLAN_ENGINE.md) / [任务清单](TASKS.md)
- [历史测试报告](TEST_REPORT.md) / [证据说明](requirements/evidence/README.md)

旧版更新记录保存在各版本的交付、整改与验收文档及 Git 历史中；README 以当前交付状态为入口。
