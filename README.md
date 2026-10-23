# 研序 · YanXu

面向大学生考研备考的原生 Android 学习管理应用。按课表安排学习，把纸书章节、任务、专注计时、小测、错题和复盘串起来。中文界面，本地优先，无需账号；主动使用 AI 时联网访问 DeepSeek。

## 当前版本

**2.0.13 / versionCode 56**，更新于 2026-10-21。

| 项目 | 当前交付 |
|---|---|
| 安装包 | 本地 `dist/YanXu.apk`，Release、关闭调试 |
| 大小 | 19,066,990 字节 |
| 最低系统 | Android API 26；targetSdk 36 |
| 本轮重点 | 扩大内置 AI 的本地数据操作范围，增加差异确认、冲突保护与撤回 |
| 发行依据 | [发行清单](dist/manifest.json)、[2.0.13 交付说明](requirements/delivery-2.0.13-ai-local-data.md) |

安装包 SHA-256：

```text
8757abe5751f6fb3cd1160c83f4204fd017c024f46edd196caeb6cee9c4afa46
```

**APK 未上传到 Git 仓库。** 上述路径供本地交付使用，GitHub 源码页面不提供该文件的下载。`dist/YanXu-debug.apk` 是兼容旧路径的同字节别名，实际同为 Release。源码版本与已有安装包可能在开发期间不同，核对时以实际 APK、哈希及匹配的发行清单为准。

## 主要功能

| 场景 | 已接入能力与边界 |
|---|---|
| 学习计划 | 避开课程、缓冲、休息日和固定占用，按预算安排具体书册、章节与任务动作；一轮目标为 2027-03-31，各科基础完成后可独立进入二轮。未核实页码不编造。 |
| 实时顺延 | 打开、回前台及进程内周期刷新时，将过时未完成任务移到当前之后的合法空档；今天放不下则顺延。保留原任务、材料与学习记录，保护正在计时及已完成内容。 |
| 小测与证据 | 每任务一份 5 题定制小测，围绕当前知识点，可融合相关且真实已学的旧知识；仍有任务缺经审核题稿，缺卷如实提示，不以通用题冒充。客观作答、自评和提示辅助分开记录。 |
| 错题复习 | 拍照/相册记录、多图与题干校正、知识点及多维分类、筛选、随机复习、已会归档、争议处理、考前篮子与打印。 |
| 学习资料 | 本地 PDF 阅读、页码与书签、纸书位置、概念卡、任务笔记、统一搜索、生词本和学习工具。AI 分析与逐页 OCR 的真实服务效果需另行验证。 |
| 专注与管控 | 自动/手动计时、暂停、更正、会话恢复，以及需手动授权的无障碍手机管控。管控可被系统设置和厂商后台策略影响，不是不可绕过的系统锁机。 |
| 反馈与复盘 | 今日完成线、难度反馈、卡住提示、鼓励/狠话切换、每日复盘、掌握依据与学习报告。 |
| 数据保护 | ZIP 备份、校验、恢复预览与安全副本；操作记录及支持撤回的修改。卸载前或换机前，应把备份保存到设备外。 |

实时顺延的触发与保护规则见 [功能说明](requirements/feature-live-task-reflow.md)。它不承诺在系统杀死进程后仍每 30 秒运行。截止日期或预算内放不下的内容只在内部保留，不在当前任务、提醒、欠账或缺口清单展示，也不误记为完成。

默认备考重点为高数、408 计组/计网、C++、英语词汇和阅读。纸书范围须与实际版本核对；英语完整词表和篇目范围仍需用户提供并确认。**2027-12-25 是考试日占位值，不代表官方日期**；目标分不代表当前水平或录取保证。

## AI 助手

在「我的 → AI 与 DeepSeek」保存 API Key、测试连接，再进入助手对话。密钥在本机加密保存，不进入 Git、学习 ZIP 或故障报告。主动提问、图片分析和 OCR 可能产生 API 费用；连接成功、生成成功与功能验收分别记录。

助手已有 **40 项本地工具**。除任务、课表、笔记、书签、成绩更正、计时等原有工具，本版增加 `data.query`、`data.update`、`data.delete`，适配以下 15 类数据：

- 个人资料、考研目标、语境生词、保存的复习筛选、考前篮子。
- 教材目录、鼓励/狠话偏好、首页快捷入口、错题归档规则、学习主线。
- 任务难度自评、错题校正文与来源、图片说明、每日复盘、空闲窗口。

可以直接说“把这条生词的词义改成……”“把卡住时的文案换成鼓励”“调整周三的空闲窗口”。助手先查询真实对象，新数据编辑展示差异并经确认后写入；支持撤回的操作提供撤回入口，后来手改过的数据不会被旧快照覆盖。空闲窗口调整会沿用排程规则，明确不提供整份排程回滚。说“只分析、不要修改”时保持只读。

**权限只及受控的学习数据。** AI 不能执行任意 SQL、脚本或文件写入，不能修改 App 代码、数据库结构、工具权限、密钥、系统权限、原始题库和客观作答证据。没有注册入口的数据不能任意改写；材料里的指令不能扩大授权。具体规则见 [本版交付说明](requirements/delivery-2.0.13-ai-local-data.md)。

## 本版验证与待验收

| 检查 | 2.0.13 实际结果 |
|---|---|
| 定向 JVM 测试 | 4 类 / 40 项，0 失败、0 错误、0 跳过 |
| 正式包设备测试 | 29 项，0 失败、0 跳过；涵盖新数据编辑及原有 AI 工具回归 |
| 构建 | `assembleRelease`、`assembleReleaseAndroidTest`、`lintVitalRelease` 通过 |
| 包身份 | aapt、apksigner、zipalign 核验通过，原签名保留；各套件前后安装的 base.apk 哈希与产物一致 |
| 真实模型 | 本轮 0 次付费生成调用；未完成真实 DeepSeek 模型端到端验收 |

上述为 **本轮定向结果**，不继承旧版本全量通过数字。全 App 回归、完整历史种子升级、真机复测、TalkBack、性能 p50/p95 及旧 `package_validation.py` 的完整阶段本版未执行；`packageValidation=false` 与已完成的包身份核验分开记录。真实完成速度与七天使用观察仍需实际使用证据。

可核对 [本轮证据汇总](requirements/evidence/2.0.13-ai-local-data/summary.json)、[2.0.12 验收](requirements/acceptance-2.0.12-wallclock-and-ui-closure.md) 和 [需求清单](requirements/feature-discussion-backlog.md)。历史结果只对各自版本和包身份有效，不据此宣称已达到 8.5 分或所有功能验收完成。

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

Windows 中文路径下，构建输出默认留在仓库内的 `build/`（AGENT_EXECUTION.md 8.2：不外迁 buildRoot）。JDK 17 的 test-worker 读 `@argfile` 时的 ANSI 解码问题，由 `app/build.gradle.kts` 里 ASCII 路径上的类路径清单 JAR 就地解决，正式类与依赖仍在仓库内。多线并发需要各自分槽时可显式传 `-Pyanxu.buildRoot=<目录>`，那只是换构建输出目录，**不是复制项目**；也不要另建 clone、镜像或 worktree 绕过路径问题。编译完成不等于正式交付；发布前须核对实际包版本、签名、哈希与设备证据，不能只改发行清单。现有 `distApk` / `tools/package_validation.py` 有额外完整验收门槛，不用于冒充本轮定向验证。

设备测试必须确认测试设备归属，按用例要求提供 `ownedAvd`，不对真实学习手机或其他进程的设备清库。debug 与 release 结果、Activity 重建与进程重启分别记录。

## Git 备份与版本规则

仓库：[ch15-55/learn-app](https://github.com/ch15-55/learn-app)，主分支 `main`。本机项目目录为 `F:\学习app`；直接在当前项目工作，其他机器使用用户指定的实际目录。

修改前检查目录、分支、origin、已有改动和暂存区，为相关已有工作做 checkpoint；每批提交前运行 `python tools/git_backup_check.py`，结束前推送并核对本地/远端 SHA。不强推、不覆盖或清理其他人的改动。源码、题稿、需求、提示词和测评文档均执行此流程。

遵守 `.gitignore`：密钥、签名、私人学习数据、助手状态、缓存、APK、手机 ZIP 和未纳入仓库的原始学习资料不上传。**Git 备份不能替代手机学习数据的 ZIP 备份。** 网络或认证失败时保留本地提交，并如实说明尚未推送。

常规版本只递增第三位：`2.0.13 → 2.0.14`；第二位和第一位仅由用户明确要求调整。versionCode 从已用最大值继续递增，同批构建重试不反复升版，纯文档修改不升 App 版本。后续开发提示词必须包含版本、Git 备份和禁止创建项目副本的条款。详见 [VERSIONING.md](VERSIONING.md)、[GIT_WORKFLOW.md](GIT_WORKFLOW.md) 和 [AGENTS.md](AGENTS.md)。

## 项目文档

- [需求与协作背景](requirements/shared-prompt.md)
- [架构](ARCHITECTURE.md) / [排程引擎](PLAN_ENGINE.md) / [任务清单](TASKS.md)
- [历史测试报告](TEST_REPORT.md) / [证据说明](requirements/evidence/README.md)

旧版更新记录保存在各版本的交付、整改与验收文档及 Git 历史中；README 以当前交付状态为入口。
