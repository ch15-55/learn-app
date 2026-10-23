# 2026-10-23 二轮巩固抢占修复 交接

## 第三批：审计 P3（按影响清 lint）+ 缺卷口径变成可复算用例

**lint**：只改**不改变行为**的项，不做版本升级，也不碰计时落盘。

| 处理 | 条数 | 说明 |
|---|---:|---|
| UseKtx（纯语法） | 9 → 0 | `Bitmap.createScaledBitmap`→`scale`、`Bitmap.createBitmap(w,h,Config)`→`createBitmap(w,h)`、`Color.parseColor`→`toColorInt`、`canvas.save/translate/restore`→`withTranslation`、`Uri.parse`→`toUri`。逐处核过语义等价 |
| CheckResult | 1 → 0 | `AiLocalData` 里 `p.asInt` 结果无人使用；正则已限定 9 位，去掉这次多余取值，不改校验 |
| HardcodedText | 4 → 0 | 桌面小组件 4 条占位文案移入 `strings.xml`。这 4 条在运行时都被 `setTextViewText` 覆盖，只是布局占位 |
| ObsoleteSdkInt | 1 → 0 | `mipmap-anydpi-v26` → `mipmap-anydpi`（minSdk 26，v33 变体仍在） |
| MonochromeLauncherIcon | 2 → 0 | 基础图标补 `<monochrome>`，复用仓库里**已有**的 `@drawable/ic_launcher_monochrome`（v33 变体本来就在用），没有新造资源 |
| DataExtractionRules | 1 → 0 | 清单补 `android:fullBackupContent`，新增 `res/xml/backup_rules.xml` 全量排除，与既有 `data_extraction_rules.xml` 同一边界（学习数据只走应用内显式导出） |
| UnusedAttribute | 1 → 0 | 无障碍服务配置加 `tools:targetApi="31"`，声明 `isAccessibilityTool` 的生效版本 |

结果：**0 error / 68 warning / 2 hint → 0 error / 49 warning / 2 hint**。

**刻意没改的**（附理由，不当成"已清理"）：

- `ApplySharedPref` 14 条：`StudyTimerService` / `PhoneGuard` / `ScheduleAwareReminderWorker` 的 `commit()` 是刻意的——
  计时状态要在进程被杀前落盘，恢复正确性依赖它。机械换成 `apply()` 会把后台写入变成异步丢数据。
- 剩余 `UseKtx` 19 条：绝大多数就是上面这些 `SharedPreferences.edit`，同一原因。
- `GradleDependency` 12 + `AndroidGradlePluginVersion` 2：升级依赖版本属于独立变更，需另行验证与用户确认，本轮不做。

**缺卷口径变成可复算用例**：新增 `QuizVolumeCoverageTest`，用**当前实际排程范围**投影后与资产
`horizon_task_quizzes.json` 对齐，逐条写出缺口到 `app/build/quiz-volume-coverage-20261023/gap.json`
（构建目录，不进 Git），并把两个口径都打印出来，避免只挑好看的那个：

- 投影全部基础单元 **306**，已有卷 152，**缺 154**（与审计一致，也是 `verify_schedule_balance.py` 的口径）；
- 其中这一轮**真的排进计划**的 293 个，缺 148（差的 13 个是政治单元：本基线 `politicsStart=2099-01-01`，
  一轮目标 2027-03-31 前根本没开放，按台账记"内部待排"）；
- 二轮单元 **167**，已有卷 81，**缺 86**（与审计一致）。

用例把 154 / 86 写成**缺口上限门**：补一批下调一档，回退即失败。它是清点，不是验收——
不能证明已有卷的学科正确性，也不替代冻结重建回比。

**这批的实际验证**：`:app:assembleDebug` BUILD SUCCESSFUL；`:app:testDebugUnitTest`（94 类选择口径）
BUILD SUCCESSFUL，XML **94 类 / 711 例，0 失败、0 error、0 skip**；`:app:lintDebug` BUILD SUCCESSFUL，0 error / 49 warning / 2 hint。

## 第二批：审计 P2（构建目录 + 重复投影）

用户 2026-10-23 指示「全做」，本线继续处理审计 P2 的两项，均为代码侧。

**构建目录**：`build.gradle.kts` 过去在「Windows + 中文根路径」时默认把整个 buildRoot
挪到盘根 `yanxu-build/<路径哈希>`，与 AGENT_EXECUTION.md 8.2 冲突。现在默认留在仓库内
`build/`；`-Pyanxu.buildRoot=<目录>` 仍然可用，供多线并发各自分槽（换输出目录，不是复制项目）。
中文路径引起的 JDK 17 test-worker `@argfile` ANSI 解码问题，由 `app/build.gradle.kts`
里既有的 ASCII 类路径清单 JAR（`asciiTransportJar`，Class-Path 用百分号编码的 file URI）解决，
它只在 `%LOCALAPPDATA%\yanxu-unicode-classpath` 放一个清单 JAR，不搬运任何源码或产物目录。
README 对应说明已同步改写。

**重复投影**：`Repository.planFoundation` 在事务里投影两次——清理前快照的预检只用来判断
「会不会一条任务都排不出来」，另一次是续学占用后的真正投影。预检那份在正常路径上整份被丢掉，
却跑的是完整程投影。现在给 `FoundationHorizon.project` 增加 `probeOnly`：排进第一条任务就停。
判定口径没变——空计划分支本来就没有"第一条"，`probeOnly` 在那种情况下会跑完整程，
summary 与 audit 与全程逐字段一致；非空分支调用方本来就不读这份结果。
用例 `probeProjectionAgreesWithFullProjection` 锁住这两条性质。
**本项没有新的界面耗时测量**：改动前后的耗时都未在本轮实测，审计记录的 1.4 秒量级是它的依据，不是本轮结论。

**这批的实际验证**（不传 `-Pyanxu.buildRoot`，即验证新默认）：

| 检查 | 结果 |
|---|---|
| `:app:testDebugUnitTest`（93 类选择口径） | BUILD SUCCESSFUL；XML **93 类 / 709 例，0 失败、0 error、0 skip**（比上一批多的 1 例是 probeOnly 用例） |
| `:app:lintDebug` | BUILD SUCCESSFUL；**0 error、68 warning、2 hint**（UseKtx 28、ApplySharedPref 14、GradleDependency 12、HardcodedText 4、AndroidGradlePluginVersion 2、MonochromeLauncherIcon 2、CheckResult 1、DataExtractionRules 1、ObsoleteSdkInt 1、UnusedAttribute 1） |
| 构建输出位置 | 报告落在仓库内 `app/build/`（`app/build/test-results/testDebugUnitTest` 存在） |

一次中间结果要如实记下：早先一轮 lint 报了 3 个 `SuspiciousIndentation` error，
那一轮 Gradle 运行期间本线正在改 `FoundationHorizon.kt`，读到的是半改状态；
重跑后为 0 error。这 3 条不是产品缺陷，也不是"修好了"，是并发编辑造成的假阳性。

## 做了什么（第一批：审计 P1 排程）

修 2026-10-23 审计的 P1「二轮巩固抢占剩余预算，阻断其他支的基础学习」，只动排程引擎与其测试。

- `FoundationHorizon.MAX_KEEP_MINUTES = 60`（新）：二轮巩固不再跟着 `want` 走。
  成因是主线里已完成的支拿到的是**当天剩余全部容量**（"放得下整步就排，放不下就巩固"），
  而巩固没有可估的内容，落地时 `minutes = want` → 2026-10-22、10-23 各生成一条 755 分钟的计组巩固。
- `placeForTrack` 的巩固分支改为 `min(want, MAX_KEEP_MINUTES)`；整步二轮仍按自己的 `blockMinutes` 排，
  放不下仍如实留待排，不裁短、不记成已覆盖。
- `placeUnit` 增加 `coerceAtMost(TrackWorkload.MAX_UNIT_MINUTES)`：单任务 120 分钟是
  `TaskLimits.MAX` 这个全局不变量，编辑、平移、导入、恢复都按它校验，排程自己生成的任务也不得越过。
  整步单元的 `blockMinutes` 本来就封顶在 120，不会被这条裁短。
- 新增用例 `finishedRoundTwoConsolidationCannotSwallowTheDayOrStarveAnotherTrack`：
  断言巩固块 ≤ `MAX_KEEP_MINUTES`、**所有**任务 ≤ 单任务上限、计网 24 节基础全部排入、
  且计网基础一直排到计组开始巩固之后。
- `coRound2RunsWhileNetStaysOnFoundation` 的 24 期望值**未降**，仍按原口径断言。

## 复现与验证

环境：Windows、Temurin JDK 17.0.20、Gradle wrapper 8.11.1；构建输出留在仓库内
`-Pyanxu.buildRoot=F:\学习app\build\fix-round2-20261023\gradle`，未新建任何副本。

| 检查 | 结果 | 覆盖 |
|---|---|---|
| 修复前最小复现 | 失败：`expected:<24> but was:<12>`（`FoundationHorizonTest.kt:92`） | 与审计同一条用例；日志 `build/fix-round2-20261023/repro-before.txt` |
| 修复后 `FoundationHorizonTest` | XML：32 例，0 失败，0 error，0 skip | 该类全部用例 |
| 修复后全量 JVM 回归 | XML：**93 类 / 708 例，0 失败、0 error、0 skip**，gradle exit 0 | 选自 `app/src/test` 含 `@Test` 的 94 个 Kotlin 文件，排除 `IntensiveAuditTableTest`（会重写别线受管证据）；比审计那次多的 1 例即新增用例。清单见 `build/fix-round2-20261023/selected-classes.txt`，逐类 XML 同目录 |
| 守恒闸门自测 | `python tools/verify_schedule_balance.py --self-test` exit 0（1 正例零误报、15/15 反例被捕获） | 工具自测，不等于全部排程正确 |
| 固定目录投影复核 | `verify_schedule_balance.py --dir app/build/schedule-balance-20261022` exit 0，七支 7/7 | 起点 2026-10-22、截止 2027-03-31 的可复算测试输入 |

修复后固定目录投影（`app/build/schedule-balance-20261022/current.json`）：计划任务 1094、
总分钟 42908、基础任务 293、七支内部未放入 0、预计基础结束 2026-12-12、最早/最晚结束相差 29 天、
`complete=false`（英语范围仍未确认，与审计同一原因）。
阶段利用率：基础 24284/36330 = 66.8%（审计 24074 / 66.3%），二轮 18624/76140 = 24.4%（审计 18504 / 24.3%）。
**这不代表二轮负荷问题已解决**：审计 P2 的低负荷仍在，只是不再靠超长假任务虚增。

## 没有做的事

- 未改配卷缺口：工具复核仍是基础单元 306 个、已有卷 152 个、**缺 154 个五题卷**，
  其中本轮新增的单元 id 91 个。审计 P1 第二条（配卷覆盖）原样未动。
- 未改二轮实质内容与真实错题回访（P2）、未改构建目录口径与 `Repository.planFoundation`
  双投影开销（P2）、未清理 lint（P3）、未补设备覆盖。
- 未跑真机、模拟器、安装与清库；本机 adb 设备为 0。UI、计时、TalkBack、真实 AI 均未新验。
- 未改版本号与发行清单，未构建、未发布任何 APK。
- 未把"边界夹具"的现象冒充默认目录异常，也未把本轮 JVM 通过写成设备验收通过。

## 交接与工作方式

- 分支 `task/fix-round2-20261023`，基线 `457b0ad`。第一条提交是开工前工作区里已有的
  center-closure 未提交改动的 checkpoint（不是本线产出，未 reset/clean/覆盖）；
  第二条提交同时含该线尚未提交的 `FoundationHorizon.kt`/`FoundationHorizonTest.kt` 改动与本线修复，
  按 hunk 可分辨，未伪装成两份可独立回退的改动。
- 本线只写 `requirements/fix-round2-20261023/`；未改动其他会话的未跟踪文件
  （`.parpdf-*.txt`、`requirements/ai-ui-comfort/evidence/*.png`、
  `requirements/comprehensive-review-20261022/prompt-*.md`、`requirements/project-audit-20261023/`）。
- 构建与日志留在 `build/fix-round2-20261023/`，未进 Git。`app/build/schedule-balance-20261022/`
  是 `ScheduleBalanceWorkloadTest` 自己重写的构建目录，`.gitignore` 已覆盖。
- 复算入口：

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
.\gradlew.bat :app:testDebugUnitTest --tests 'cn.yanxu.study.engine.FoundationHorizonTest' --console=plain '-Pyanxu.buildRoot=F:\学习app\build\fix-round2-20261023\gradle'
pwsh -NoProfile -File 'F:\学习app\build\fix-round2-20261023\run-sweep.ps1'   # 93 类回归并按 XML 复算
$env:PYTHONIOENCODING='utf-8'; python tools/verify_schedule_balance.py --self-test
$env:PYTHONIOENCODING='utf-8'; python tools/verify_schedule_balance.py --dir app/build/schedule-balance-20261022
```

## 下一步（按优先级）

1. P1 配卷缺口 154 个五题卷：按当前实际排程范围补齐，身份和轮次不同的卷不能借用。
2. P2 二轮负荷 24.4%：先有材料范围的练习与真实错题回访，不靠延长同一巩固任务、重复同题或缩小容量分母。
3. P2 构建目录与重复投影计算；P3 lint 与设备覆盖。