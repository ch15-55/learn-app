# 2026-10-23 二轮巩固抢占修复 交接

## 第五批：审计 P2「二轮负荷 24.4%」——查清了成因，本轮**没有**改代码

先量后改。本批只做诊断，结论是：**这不是调度 bug，是内容供给不足**，
按审计明令（不能靠延长同一条巩固、重复同题、缩小容量分母提高数字），
代码侧没有诚实的改法，所以不动代码，只把可复算的证据写下来。

固定起点 2026-10-22、默认目录投影（`app/build/schedule-balance-20261022/current.json`）实测：

| 项 | 数字 |
|---|---|
| 二轮阶段天数 | 109 |
| 合法容量 / 目标 / 实排 | 76140 / 68355 / 18624 分钟（实排÷容量 **24.5%**） |
| 实排 ≤120 分钟的天数 | **69 天**（109 天里的 63%） |
| 121–240 / 241–360 / >360 分钟 | 23 / 9 / 8 天 |
| 一条都没排的天数 | 0 |
| 最满一天 | 2026-12-18，543/690 分钟，12 块 |

**机制**（读当前代码得出，与上面的分布一致）：二轮整步单元排完之后，主线每天给每支"已完成的支"
留的是**一块**巩固块（`placeForTrack(track, want, fullRound=true)`，want 在纯二轮阶段是
`max(share, MIN_ANY)`）；而 4a 段要求 `used < share`、4b 段按 `roundRemainingMinutes` 加权，
这两处都以"还没排的二轮整步分钟"为口径，二轮单元排完后权重归零，再加块就加不上去。
于是"每天每支一块 30–60 分钟巩固"就是二轮阶段的常态，69 天落在 120 分钟以内正好对应这个形态。

**为什么不能在代码里把它调高**：再往上只有两条路——把巩固块拉长或加多（审计明令禁止，
也正是第一批修掉的 755 分钟那条路），或者编出没有材料依据的二轮内容（编造）。
两条都属于"把数字做漂亮"，不做。

**真正的杠杆在内容侧**，且和第一批同一条管线：

1. 二轮单元缺 **86** 份卷（`gap.json` 的 `missingRoundTwo`），当前实际排入的 167 个二轮单元里 81 个有卷；
2. 二轮单元本身要按"这一小节真实纸书练习 + 真实错题回访"继续供给——巩固块已按 `MAX_KEEP_MINUTES=60` 封顶，
   不再靠超长块虚增；真实错题回访本来就有依据才排（`keepTarget` 优先取真实错题 > 已完成任务 > 掌握度 > 复习安排），
   用户没有真实记录时它会退回"预测依赖"并如实标注，不会假装学过。

**顺带确认修复没有压低二轮负荷**：审计基线（修复前）二轮实排 18504 分钟 / 24.3%，
修复后 18624 / 24.5%；基础 24074 → 24284（66.3% → 66.8%）。即封顶巩固**没有**把二轮做空。

## 第四批：审计 P1 第二条（缺卷）——首批一份五题卷

按清点用例给出的缺口，**先出一份**把管线打通并过完全部闸门，再按批推进。

**本批产出**：`h6:cs-081#0#1`（数据结构·算法与复杂度·2026-10-27 / 72 分钟 / 基础），
源稿 `drafts/task-quizzes/h6-2026-10-27-cs-081-0-1/{questions.json,manifest.json,review.md}`。
5 题覆盖最好/最坏/平均、复杂度增长比较、辅助空间与原地性、Θ 与 O 的区别，难度 2/2/2/3/3（无简单题）。

**两处必须显式改的门**（不是绕过）：

- `tools/rebuild_assets.py` 的任务卷闸门由 405 卷 / 2,025 题（h6 380/1,900）改为
  **406 卷 / 2,030 题（h6 381/1,905）**，并在代码里写明来源是本批新增的 cs-081#0#1；
  r6 旧日期卷 25 卷 / 125 题不动。这个闸门的作用就是让"卷数变了"必须有人显式改并说明。
- `QuizVolumeCoverageTest` 的缺口上限门由 154 下调到 **153**（见该用例提交）。

**闸门实跑结果**（全部 exit 0）：

| 闸门 | 结果 |
|---|---|
| `python tools/check_h6_difficulty_floor.py` | tasks=406、questions=2030、violations=0 |
| `python tools/test_horizon_task_identity.py` | PASS：身份 4 正例 + 8 反例，难度 4 例 |
| `python tools/rebuild_assets.py`（先 dry-run） | 差异报告：only-in-committed=0、only-in-regenerated=5、changed=0 —— 只多这 5 题，没有其他改动 |
| `python tools/rebuild_assets.py --write --yes` | 写入 horizon_task_quizzes.json 与 1.7.13 覆盖账本 |
| `python tools/verify_frozen_rebuild.py` | freeze=3525、generated=3530、missing=0、hash=0、fields=0、difficulty=0、dupes=0 |
| `python tools/test_package_validation.py` | cases=36 passed=36 failed=0 |
| `:app:testDebugUnitTest`（94 类选择口径） | XML 94 类 / 711 例，0 失败、0 error、0 skip |
| `:app:lintDebug` | BUILD SUCCESSFUL，0 error / 49 warning / 2 hint |

**诚实性边界**：

- 这一份稿的学科正确性由本轮逐题复算保证，**没有第二人审题**；`scope.fingerprint` 留空并写明原因
  （本稿从清点生成，未读取运行时任务的 customSource 全文，不能凭空编指纹）。
- 政治单元（politics-144..149）**不自动出卷**：节点资源写的是"用户选定的当年合法教材；时政与政策必须按当年大纲更新"，
  没有用户教材就只能编，属于本项目明令禁止的那类。没有教材前这 6 个单元保持缺卷并如实记账。
- 英语单元（english-129..132、140）同理：词汇范围尚未确认，编出来的题会绑定到不存在的词表。
- 其余缺口按清点报告逐批推进，**每批都要重新跑上面这张表**，不能只报"已补 N 份"。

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