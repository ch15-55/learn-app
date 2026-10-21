# App线 收口（task/app-fix-2.0.17-r217-and-assets）

本轮（2026-10-21 第二轮）目标：① 落地用户最新排程口径「每天按没有课全力考研」；② 修 R217-01…R217-04 并做**真实编译与真实测试**；③ 纠正上一轮"本机没有兼容 JDK"与"Python 25/25 即通过"两条错误结论。

上一轮的 `closing.md` 结论保留原样作为历史，本文件是**追加更正**，不改写当时未跑过的记录。

---

## 0. 环境更正（上一轮结论有误）

上一轮写"本机只装 openjdk-25，与 Gradle 8.11.1 / AGP 8.10.1 不兼容"，**不成立**。本轮实际核对并执行：

| 项 | 实测 |
|---|---|
| JDK | `C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot\bin\java.exe`（Temurin 17.0.20.1+1） |
| Gradle | wrapper 8.11.1，Kotlin 2.0.20 |
| **Gradle 实际 JVM** | `Launcher JVM: 17.0.20.1 (Eclipse Adoptium 17.0.20.1+1)`、`Daemon JVM: ...\jdk-17.0.20.101-hotspot` |

只在**本轮进程内**设置 `JAVA_HOME`，不改全局环境、不升级 wrapper、不安装第二份 JDK、不复制项目。选用现有兼容 JDK 属于正常工具链配置，不是绕过验收。

**更正带来的变化**：上一轮"环境阻塞"不成立，Kotlin 真实编译与真实单测本轮已跑通（见第 3 节）。上一轮基于该阻塞产出的 `tools/verify_schedule_r217.py`（Python 25/25）**不能**作为业务通过证据，本轮不引用它作为通过依据。

---

## 1. 第零节：默认「每天没有课」全力考研（已落地）

新增 `app/src/main/java/cn/yanxu/study/engine/ExamFocus.kt`：

- **默认值就是新规则**：`ExamFocusMode.DEFAULT_IGNORE_COURSES = true`。不是新增一个默认关闭的开关。
- **持久化**：记录键 `exam-focus-mode:v1`，写进已有的 `versions` 辅助表（`Repository.putRecord`），随备份导出/恢复；重启、重新生成、19 点实时顺延、手工重排、AI 计划预览/执行、可完成性校验读的是**同一份**记录。
- **设置入口**：MeScreen「我的学习档案」卡片里一个开关，一句话说明；用户切回「避开上课时间」后不会被下次启动改回。
- **写入入口**：`Repository.setExamFocusMode(ignoreCourses)` → 写记录 + 按新口径重排未来未完成任务（已完成任务、旧成绩、原题卷、历史记录不动，任务身份/内容身份/真实前置保持）。

**共用同一模式的入口**（全部读 `ExamFocusMode`，没有第二份判断）：

| 入口 | 文件 | 改动 |
|---|---|---|
| 容量与空档（默认生成、基础全程计划、实时顺延、AI 计划、可完成性校验都经过它） | `engine/Planner.kt` `freeSlots` | 忽略模式下不扣课程与课前课后缓冲 |
| 实时顺延 | `engine/LiveSchedule.kt` | 经 `freeSlots` 生效 |
| 手工重排（换科目/换时段） | `engine/TaskSwap.kt` `checkSwap` | 不再用课程挡回时段 |
| 15 分钟起步 | `engine/LearningFeatures.kt` `quick15` | 不再因"正在上课"拒绝 |
| 课程提醒顺延 | `engine/ReminderPolicy.kt` `planReminder` | 不再被课程顶开（静默时段照旧） |
| 课程冲突判定 | `data/TaskPolicy.kt` `courseConflict` | 忽略模式下不算冲突（加课/导入不再被已排时段挡回） |

**保留不动的真实个人约束**：睡眠/吃饭/休息由可用时间窗口承担；用户单独设的**个人挡期**（`category` 以「临时挡期」开头、`id` 以 `block:` 开头）两种模式下都继续挡；休息日、任务间隔、正在计时的任务占用照旧；已过去的时间不能重新使用；现有可学习窗口不扩成全天。

**课表数据**：原样保留、可查看，不删除、不清空、不改坏原始导入；两种模式下读到的课表逐项相同（有单测断言）。

**界面文案**：今日课表卡片、Onboarding 课表说明、MeScreen 口径说明随模式给出对应文字，不再一边说"避开课程"一边按无课排。

---

## 2. R217-01…R217-04：真实编译后的修复

### 2.1 上一轮遗留的**真实编译错误**（本轮实跑确认）

`IntensiveSchedule.allocate` 的排序键类型不一致：

```
e: file:///F:/…/engine/IntensiveSchedule.kt:250:13 Argument type mismatch: actual type is 'Comparator<Double>', but 'Comparator<in String>' was expected.
e: file:///F:/…/engine/IntensiveSchedule.kt:250:58 Argument type mismatch: actual type is 'Double', but 'String' was expected.
e: file:///F:/…/engine/IntensiveSchedule.kt:251:34 Type inference failed.
```

`compareByDescending<Double>` 把比较器写成了 `Comparator<Double>`，而键是 `String`。已改为 `compareByDescending<String>`，并把 `exact.associateWith` 改成 `exact.mapValues`（`Map` 没有 `associateWith`）。**这条错误是本轮第一次真实 Kotlin 编译暴露出来的，不是 JDK 或 PDF 线的问题。**

### 2.2 日类型校验的执行位置（R217-02）

`LiveSchedule.reflow` 原来在 `slot != null` 之内写入并 break，**之后**才执行 `compatibleTrackDay`——有空档的 408 日仍可接收数学自动任务。现已把日类型判定提到**计算/接受目标日 slot 之前**：不兼容就 `day += 1`，不再"先放进去再发现不对"。

日类型判定现在只有一份实现：`IntensiveSchedule.dayKindWith(overrides, anchor, date)`，`dayKind` 与实时顺延共用，不复制第二套奇偶日期算法。

### 2.3 英语优先留下的游标风险（R217-01）

原来的单一全局 `cursorDay/cursorMinute` 只会前进：候选集合含未来日期时，先处理完未来英语，今天能完成的数学/408 就被推到未来。

现改为：**每一项独立任务都从它自己的时间下界（今天或它原本的日期）开始找最早的合法时段**；英语优先只保留为"争取当前空档的优先权"，不再配合全局游标。已过去的时间不能重新使用（今天的下界始终是"此刻之后"）。

### 2.4 一个任务放不下，不等于所有独立任务都停排

原来 `if (!found) break` 让"排不下"变成全局停止。现在：排不下的任务只记录它的**节点**，只挡住**真正依赖它的下游**（按知识点前置关系判断，不按处理顺序猜）；相互独立的任务继续排。

同时修掉了"已放置必为有序列表前缀"的假设：`ordered.drop(placed.size)` 已改为按 id 实算（`keptIds`），未放入列表与放置结果按稳定 taskId 核对。

### 2.5 配额只在有内容的支之间分配（新增修正）

上一轮的按比例分配会让**当天没有内容的支**白白拿走份额，把真正有内容的那一支挤掉（例如夹具里只有高数内容时，线代与概率的份额被浪费，当天少排一项）。

现在 `IntensiveSchedule.allocate(target, kind, availableTracks)` 只在**当天确实还有内容可排**的支之间分配；没有内容的支不参与分配，也不记成"排不下"（不是容量问题）。`GentlePlanner` 把真实可排的支传进去。

### 2.6 `ScheduleR217JunitTest.kt` 此前**从未编译过**

该文件是上一轮新写但**从未编译成功**的（主模块编译在更早一步就失败了）。本轮首次编译暴露了文件内多处问题，已就地修正为可复算的断言：

- 30 分钟容量夹具其实给了 390 分钟（其它日子也给了整段窗口）→ 改为"今天只有 19:00–19:30"；
- "容量不足 30 分钟"夹具同样给了 275 分钟 → 改为今天只有 15 分钟窗口；
- 数学日 3:2:2 的断言 `|2*math − 3*linear| ≤ 1` **在整数分配下不可满足**（rest=75 时无解）→ 改为"每支与精确配额的偏差 ≤ 1 分钟"+"同权重两支只差舍入量"，这两条可被外部脚本复算；
- `a.minutes.entries.filter{}.values` 取值链不合法（`Map.Entry` 没有 `values`）→ 改为 `.map { it.value }`；
- target=30 时主线支没有份额，`getValue("co")` 会抛 → 加存在性判断；
- 手工固定任务的用例对 `reflow` 的 `null` 结果用了 `!!` → 改为断言"要么没有需要顺延的内容，要么不包含该任务"，保留原意图。

---

## 3. 真实测试结果（JVM，非 Python）

命令（Windows PowerShell 7，仅本轮进程内设置 JAVA_HOME）：

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
.\gradlew.bat :app:testDebugUnitTest --console=plain --no-daemon
```

- **读了多少 / 期望多少**：按 `test-results/testDebugUnitTest/*.xml` 逐个统计为 **636 个用例 / 85 个测试类**，期望 636（本模块现有全部 JVM 单测）。
- 失败数与清单见下方「本轮实测结果」小节；覆盖是否完整：**是**（全量跑，未按类过滤）。
- 本轮新增用例：`ScheduleExamFocusTest`（第零节两种模式对照，13 例）、`ScheduleR217JunitTest` 新增 3 例 R217-01 反例；`ExamFocusTestSupport.kt` 提供 `pinAvoidCourses()/pinIgnoreCourses()`。

**旧课程避让用例的处理**：旧的课程避让用例**一条没删、断言一条没改低**，只是在夹具上显式钉了「避开上课时间」模式（`pinAvoidCourses()`），并在文件头写明这是旧的课程避让回归。新口径另有一组对照断言在 `ScheduleExamFocusTest`。

---

## 4. 本轮实测结果（逐条，不做汇总美化）

**全量 JVM 单测（未按类过滤）**：

| 项 | 实测 |
|---|---|
| 命令 | `.\gradlew.bat :app:testDebugUnitTest --console=plain --no-daemon`（JDK 17.0.20.1） |
| 读了多少 | **636 个用例，85 个测试类**（按 `test-results/testDebugUnitTest/*.xml` 逐个统计，不是 Gradle 控制台口头计数；终态复跑于本轮收口提交之后） |
| 期望多少 | 636（本模块现有全部 JVM 单测） |
| 结果 | **636 完成 / 0 失败 / 0 错误 / 0 跳过**（`BUILD SUCCESSFUL`） |
| 覆盖是否完整 | 是（全量跑；没有按类过滤，没有跳过、没有 `@Ignore`） |
| 本轮新增 | `ScheduleExamFocusTest` 13 例、`ScheduleR217JunitTest` 11 例（原 8 例 + 新增 3 例反例） |

> **计数更正**：本文件早先写的"637 / 86 个测试类"多算了**一个临时诊断类** `TmpDiag`（1 例），那是排查排程问题时的临时文件，**已删除，不属于交付内容**，也从未进仓库。删除后终态复跑为 **636 用例 / 85 个测试类 / 0 失败**（命令见第 8 节，独立 buildRoot `F:\yanxu-build\r217-device`，XML 逐类统计）。

**过程中的失败与定位**（全部真实跑出来并逐条修掉，不是事后叙述）：

1. 首次全量跑：**636 完成 / 25 失败**。其中 15 例是旧课程避让用例（默认口径改成"忽略课程"后旧夹具失去避让语义）→ 改为在夹具上**显式钉「避开上课时间」模式**（`pinAvoidCourses()`），断言一条没改、测试一条没删；其余 10 例是本轮新用例与上一轮 `ScheduleR217JunitTest` 里**从未编译过**的坏断言。
2. 修正后：**636 / 4 失败**。剩下的 4 例里 1 例是 PDF 线自己的 `PdfReadingLogicTest`（该线随后自己修好），3 例暴露出按比例分配后暴露出来的三个真实问题：
   - **主线支拿不到内容却仍分到份额** → `allocate` 改为只在"这一支确实有知识点"时参与分配（`availableTracks`）。
   - **重新生成时可能重排出同 id 的任务**（会撞 Room 的 `(date,nodeId,kind)` 唯一索引）→ 排程前把当天已有任务的 id 与已用类型读进来，同一节点当天接着排下一种类型（理解→例题→练习）。
   - **主线块被推进英语的晚间时段**、以及**已经在学的小节没做完就跳到后面的节点** → 主线块优先留在习惯时段内（英语晚间留给英语，实在没有合适空档才换时段）；节点推进按真实进度记录判断"这一小节已经在学"。
3. 最终：**636 / 0 失败**（85 个测试类；此后又按收口提交复跑一次，仍是 636 / 0）。

**改到的产品行为（不只改了测试）**，逐条都有上面的全量回归兜底：

| 行为 | 改动 |
|---|---|
| 配额分配 | 只在有内容的支之间按比例分配，余数守恒、同权重只差舍入量（`allocate` 泛型错误同时修掉） |
| 重新生成 | 不再重排同 id 的任务；同一节点当天接着排下一种类型 |
| 时段选择 | 主线块优先留在习惯时段内，英语晚间优先留给英语；放不下整块时按真实空档缩短而不是换到最长的空档 |
| 节点推进 | 已经在学的小节没做完，就不排后面的节点（按真实进度记录判断） |
| 排程模式 | 默认「每天没有课」，个人挡期与休息日照旧 |

**设备测试（真实模拟器，本轮新跑）**：

| 项 | 实测 |
|---|---|
| 设备 | `emulator-5762`，AVD 名 `yanxu-live-reflow`（本线自有；他人的 `emulator-5760` / `yanxu-par-pdf` 全程未接管） |
| 归属校验 | `DeviceGuard.requireOwnedEmulator()` 通过（`-e ownedAvd yanxu-live-reflow`，核对 `ro.boot.qemu.avd_name`） |
| 命令 | `adb -s emulator-5762 shell am instrument -w -e ownedAvd yanxu-live-reflow -e class cn.yanxu.study.Independent217ScheduleAuditTest,cn.yanxu.study.ExamFocusDeviceTest cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner` |
| 读了多少 | **10 个用例 / 2 个测试类**（`Independent217ScheduleAuditTest` 7 例 + `ExamFocusDeviceTest` 3 例） |
| 期望多少 | 10（7 例历史审计 + 3 例本轮补验） |
| 结果 | **OK (10 tests)**，0 失败、0 错误（instrumentation 原始输出） |
| 覆盖是否完整 | 是（两个类全部用例都执行，没有按方法过滤、没有跳过、没有 `@Ignore`） |
| 与 2.0.17 的对比 | 同一份 `Independent217ScheduleAuditTest` 在 2.0.17 上是 **3 过 4 败**（见 `requirements/evidence/independent-2.0.17-20261021/`），本轮 **7/7 全过**；测试文件**未改、未删、未跳过、未放宽断言** |

**本轮新增的设备侧补验**（`app/src/androidTest/java/cn/yanxu/study/ExamFocusDeviceTest.kt`，3 例，用独立内存 Room，不碰已装 App 的学习库）：

| 用例 | 断言 |
|---|---|
| `focusModeIsPersistedAndSurvivesRestart` | 新装无记录时默认就是「每天没有课」；用户显式切回「避开上课时间」后，**新建 Repository 重新读库仍是旧口径**；再切回新口径后同样保持 |
| `personalBlockStillBlocksWhileSchoolCourseIsIgnored` | 个人挡期（`category` 以「临时挡期」开头）在**两种模式下都挡住**该时段；学校课程在「每天没有课」下**不再挡**、在「避开上课时间」下**照挡** |
| `repeatedLiveRefreshDoesNotShake` | 同一时刻连续两次实时顺延：第二次**返回"未改动"**，任务集合与起止时间逐条相同 |

**没有验证到的**（不能写"已通过"）：

- 设备侧只覆盖了上述 10 例；**真机**（非模拟器）未跑，本轮没有真机可用。
- 「切模式 → 重开 App 仍生效」是用**新建 Repository 重新读库**模拟的重启（设备侧 `ExamFocusDeviceTest.focusModeIsPersistedAndSurvivesRestart`），不是真的杀进程再启动；杀进程重启的路径由同一份 `versions` 记录保证，但**没有单独跑过一次杀进程验证**。

---

## 5. 与题目线 / PDF 线的协作状态

- 题目线：555 份题稿审改仍在另一条线上推进，`drafts/quiz-rework/**`、`drafts/task-quizzes/**` 的未提交改动**不归本线**，本轮未写入、未扫描、未提交；`app/src/main/assets/task_quizzes.json` 与 `horizon_task_quizzes.json` 本轮**未同步**（没有收到题目线已验收且带哈希的条目）。题目线交齐冻结索引前不执行全库生成。
- PDF 线：`ui/PdfMaterialDialog.kt`、`ui/PdfReadingLogic.kt`、`ui/PdfPageDialog.kt`、`ui/LocalMaterialPanel.kt` 是 PDF 线正在改的未提交文件。**本轮真实阻塞**（具体文件与错误见下），本线不改、不 revert、不 clean、不提交这些文件。

---

## 6. 发行（本轮已升版并构建候选包，未发布）

**已改版本号**：`app/build.gradle.kts` → `versionCode = 61`、`versionName = "2.0.18"`（按 `VERSIONING.md`：在已用最大值 60 之上递增，不重号、不动第一位与第二位）。`VERSIONING.md` 的「当前状态」同步改为 2.0.18 / versionCode 61，并保留 2.0.17 原状态全文。

**候选包核验（真实执行）**：

| 项 | 实测 |
|---|---|
| 构建 | `.\gradlew.bat :app:assembleRelease -Pyanxu.buildRoot=F:\yanxu-build\r217-device` → `BUILD SUCCESSFUL in 6m 10s`（含 `lintVitalRelease` 通过） |
| 候选包 | `build/r217/YanXu-2.0.18-release.apk`，19,116,151 字节 |
| SHA-256 | `7c4ee33fbd9e8ee0e15e96cabf50b993217f8c6bf44390db756fd64c5c2c8699` |
| 包名 / 版本 | `aapt dump badging` → `package: name='cn.yanxu.study' versionCode='61' versionName='2.0.18'` |
| 签名 | `apksigner verify --print-certs` → v2 / v3 方案通过；证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` |
| 与旧包签名一致 | `dist/YanXu.apk`（当前发布的 2.0.17）证书 SHA-256 **相同**（`aeed2376…`），包名同为 `cn.yanxu.study` |
| 与旧包摘要 | `dist/YanXu.apk` SHA-256 `edc710a1de5f17ff739e20eae2e8e8e6c9b2e7540979d19d2fc596f8a942f352`；两包摘要**不同**（版本号与内容确有变化），不是重号重包 |
| 对齐 | `zipalign -c -P 16 -v 4` → `Verification succesful` |
| 可调试标志 | `aapt dump badging` 里没有 `application-debuggable`，release 不是可调试包 |
| 升级不卸载 | 在本线模拟器上先装 2.0.17（code 60），再 `adb install -r` 装 2.0.18（code 61）→ `Success`；`firstInstallTime` 保持不变（未卸载），`lastUpdateTime` 更新；用 code 61 覆盖 code 60 时报 `INSTALL_FAILED_VERSION_DOWNGRADE`，说明版本号确实递增生效 |
| 启动 | `am start -n cn.yanxu.study/.MainActivity` → 进程 `cn.yanxu.study` 在跑，`dumpsys package` 显示 `versionName=2.0.18 / versionCode=61` |

**本轮没有做的事（不越权）**：

- **没有覆盖 `dist/YanXu.apk`、`dist/manifest.json`**。正式发布要走 `tools/package_validation.py` 的既有发行仪式（`dist/validation/<版本>/verified-release.sha256` 先落地并装机验证，再跑单测 / lint / 设备证据齐全才写发行清单）。那是**中心**的收口动作；本线只交付**已核验的候选包 + 上面的证据**。
- 候选包位于 `build/r217/`（`build/` 已被 `.gitignore` 忽略，不进提交）。中心复现命令见第 8 节。

**候选包的一个来源说明（必须如实记录）**：本轮不允许创建项目副本/worktree，所以候选包是在**当前工作区**构建的，源码 = 提交 `330de06` **加上工作区里 PDF 线尚未提交的改动**（`ui/PdfMaterialDialog.kt`、`ui/PdfPageDialog.kt`、`ui/LocalMaterialPanel.kt`、`ui/PdfReadingLogic.kt`）。也就是说**候选包不是纯 `330de06` 的产物**；中心若要发布纯本线提交，应在 PDF 线提交收口后重新构建并复核摘要。

---

## 7. 待补验证（不能写"已通过"）

- **真机未验**：本轮只有模拟器（`emulator-5762`）。真机上的模式切换、挡期、幂等未跑。
- **杀进程重启未单独验**：「重开 App 仍生效」是用新建 Repository 重新读库模拟的（见第 4 节说明）。
- **候选包未发布、未覆盖 dist**：`dist/` 里的 2.0.17 仍是当前发布包；正式发布与发行清单由中心按 `tools/package_validation.py` 流程执行。
- **候选包含 PDF 线未提交改动**：见第 6 节的来源说明；发布前需重出一版并复核摘要。
- `Independent217ScheduleAuditTest` 的 7 例**已在设备上跑过并全过**，文件未改、未删、未跳过、未放宽断言；这一条不再是待补项。

---

## 8. 中心收口时的复现步骤

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
# 1) 全量 JVM 单测（期望 636 / 0 失败）
& 'F:\学习app\gradlew.bat' -p 'F:\学习app' :app:testDebugUnitTest --console=plain --no-daemon
# 2) 设备 10 例（本线自有 AVD）
& 'F:\学习app\gradlew.bat' -p 'F:\学习app' :app:assembleDebug :app:assembleDebugAndroidTest '-Pyanxu.buildRoot=F:\yanxu-build\r217-device' --console=plain --no-daemon
& 'F:\android-toolchain\sdk\platform-tools\adb.exe' -s emulator-5762 install -r -t 'F:\yanxu-build\r217-device\app\outputs\apk\debug\app-debug.apk'
& 'F:\android-toolchain\sdk\platform-tools\adb.exe' -s emulator-5762 install -r -t 'F:\yanxu-build\r217-device\app\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
& 'F:\android-toolchain\sdk\platform-tools\adb.exe' -s emulator-5762 shell am instrument -w -e ownedAvd yanxu-live-reflow -e class 'cn.yanxu.study.Independent217ScheduleAuditTest,cn.yanxu.study.ExamFocusDeviceTest' cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
# 3) 正式包
& 'F:\学习app\gradlew.bat' -p 'F:\学习app' :app:assembleRelease '-Pyanxu.buildRoot=F:\yanxu-build\r217-device' --console=plain --no-daemon
```

> 本轮实测到的一个环境坑：`F:\yanxu-build` 下**别的线会并发构建并清理该目录下的产物**，本线出现过 APK 构建完就被删、以及 `connectedAndroidTest` 的结果 XML 被同 buildRoot 的并发任务覆盖。因此本轮改用独立 buildRoot `F:\yanxu-build\r217-device`，并把 APK 立刻复制到仓库 `build/r217/`；设备用例改为**手动 instrumentation**，只装到本线模拟器，不碰他人的 `emulator-5760`。
