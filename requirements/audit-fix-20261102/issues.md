# 审计轮逐项闭环（2026-11-02）

审计输入：`build/audit-20261102/审计问题清单.txt`（42 组实现问题 A01–A42，8 组验证/体验缺口 V01–V08）。
审计基线：`1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`；本轮分支 `task/audit-fix-20261102`。

## 证据口径

| 证据 | 位置 | 数字 |
|---|---|---|
| 改前基线全量 JVM | `build/audit-fix-20261102/before-full-xml/` | 108 类 / 828 例 / 通过 828 / 失败 0 / 跳过 0 / 遗漏 0 |
| 改前审计反例（迁入正式套件后首跑） | `build/audit-fix-20261102/before-audit-xml/` | 1 类 / 20 例 / 通过 9 / 失败 11 / 错误 0 / 跳过 0 / 遗漏 0 |
| 收口全量 JVM | `app/build/test-results/testDebugUnitTest/`（可用 `build/parallel-core-20261031/recount_tests.py` 复算） | 110 类 / 871 例 / 通过 871 / 失败 0 / 跳过 0 / 遗漏 0 |
| 本轮新增两类回归 | 同上 | `AuditFix20261102Test` 20/20、`AuditFix20261102RulesTest` 23/23 |

改前 11 个反例失败是**缺陷证据**，不是"测试通过"；收口 871/871 通过是本轮改动的回归结果。
未跑 lint、未构建 APK、未做设备回归、未做真机/真实 AI/OCR 验收——这些边界见文末。

## 状态含义

- **已修复**：代码已改，且有对应正式回归或既有回归覆盖，JVM 全绿。
- **证据否定**：复核后确认审计描述在当前代码不成立，保留否定理由，未改代码。
- **部分修复**：主体已改，但仍有未覆盖的分支或依赖真机/设备验证。
- **未修复**：本轮未动，理由与下一步写在条目里。

---

## 学习、题目与记录

### A01 [P1] 基础掌握门槛与界面不一致 —— 已修复
- 复核：`Planner.review` 的 state 分支 `else -> 2`，使 60% 的独立基础练习直接记"基础掌握"，而任务页写的是"基础题独立正确率至少 80%…未达标自动进入巩固"；`successfulReviews` 又只按 ≥80% 累计，内部口径不一致。既有正式测试只断言 ≥85/100 的基础成绩，没有覆盖 60–79 区间。
- 修改：`engine/Planner.kt` 基础层改为 `accuracy >= 80 -> 2`，否则落到 5（需要重新巩固），与界面承诺一致；应用层 60% 门槛保留（`Acceptance172RegressionTest.applicationSeventyIsUsableNotFailed` 依赖它）。`data/Repository.kt` 的 `guardCompletionEdit` 增加历史兼容：2.0.32 之前按旧规则记成 state 2 的历史完成，撤销/更正时不算"记录被改过"，其余字段仍逐字比对。
- 回归：`AuditFix20261102Test.control_basic80IsMastered` / `regression_basic60MustNotMeetDisplayed80Threshold`（改前 1 失败 → 改后通过）。

### A02 [P1] 混合卷总分被当作应用能力证据 —— 已修复
- 复核：`saveQuiz` 用 `any{it.isApplied()}` 决定整卷 mode 为"应用小测"，`Planner` 再用**整卷正确率**判应用达标；四道基础全对、唯一应用题错 → 整卷 80% 仍贡献一次"客观应用复测"。仓库已有卷身份/印章校验，但不按应用题子集计分，审计结论成立。
- 修改：`engine/TaskQuiz.kt` 新增 `QuizResult.appliedAccuracy()`（只统计 `isApplied()` 的题）；`engine/Planner.kt` 的应用证据（`objectiveReviewCount`、`distinctApplicationDates`、`objectiveReviews`）改用应用子集正确率，并新增 `applicationAccuracy` 参数供本次作答使用；`data/TaskQuizzes.kt` 的 `AdoptedQuiz` 带上子集正确率；`data/Repository.kt` 完成/更正时把子集正确率传给 `Planner.review`。旧记录没有卷快照时回退整卷正确率，保持既有数据语义。
- 回归：`AuditFix20261102RulesTest` 的 A02 四例（混合卷子集、混合卷不算客观应用复测、全应用卷仍算、旧记录回退）。

### A03 [P1] 一个重做入口绕过统一错题归档规则 —— 已修复（数据层已闭环，UI 已接线）
- 复核：`ReviewScreen.WrongRepracticePage` 直接写 `resolved = accuracy>=80 && independence==0`，既不记 `WrongEvent` 也不走 `evaluateWrong/archiveDecision`，绕过了用户确认的连续次数与不同日期条件；其余入口都走 `recordWrongEvent`。
- 修改：该页改为调用 `repo.recordWrongEvent(...)`（有快照=客观作答、无快照=自评，带唯一 attemptKey），本页不再写 `resolved`；是否移出复习池由统一规则判定。
- 未覆盖：Room 写入路径无法 JVM 复算，设备层未实跑，标为**待设备验证**。

### A04 [P1] 手动"答对了"被记成客观证据、复习反馈不闭合 —— 已修复（规则层）
- 复核：随机复习轮的"答对了/答错了"按钮不收任何选项，却走 `source="objective"`、独立度 0，可累计自动归档；详情页 4 个按钮无 attemptKey，连点可重复写事件；纸书自评分支的空回调不推进当前题，订正区要求"已记录"却在记录后立刻切题。
- 修改：`ui/WrongBankScreen.kt` 的轮次按钮与详情页按钮改为 `source="self"`（用户自述不冒充客观判分），详情页按"同一天同一题"一个 attemptKey 防连点；纸书自评回调也推进 `recorded`；轮次记录后不再立刻切题，确认按钮变为"下一题"；`ui/StudyViewModel.reviewWrong` 现在始终回执判定结果（不只归档时）。
- 回归：`AuditFix20261102RulesTest` 的 A04 例（自评不计入客观连续次数、客观事件照常计入）。

### A05 [P2] 跨日相同复测被防连点逻辑吞掉 —— 已修复（代码），待设备验证
- 复核：`saveQuiz` 的 `priorSame` 查该任务**全部历史**，跨日同卷同选项同独立度会直接返回旧成绩，既不写新记录也不清草稿/会话，与界面"每次作答单独保存"矛盾。
- 修改：去重限定 `it.date == today`；同日连点仍被吞，跨日重做独立保存并正常清草稿/清会话。
- 未覆盖：需要 Room 与跨日时钟，JVM 不可复算，设备层未实跑。

### A06 [P2] 完成任务副本被报告算成一次复测 —— 已修复
- 复核：完成时采用客观成绩会**另写**一条 `mode="应用小测"` 的 attempt，其 comment 不是卷快照 → `objectiveSubmittedAt()` 为 0 → 排序落到最后 → 报告的"复测"桶把它算作一次复测；`Planner.objectiveReviewCount` 也把它当客观应用记录。
- 修改：完成副本 id 统一加 `complete:` 前缀（`engine/ReportStats.kt` 新增 `COMPLETION_COPY_PREFIX` 与 `isCompletionCopy()`）；`firstObjectiveIds`/`reportBuckets`/`objectiveReviewCount`/`Planner.review` 的应用日期统计全部排除完成副本；`data/Repository.kt` 写副本时使用新前缀。
- 回归：`AuditFix20261102RulesTest` 的 A06 两例（副本不进复测桶、真实第二次小测仍算复测）。

### A07 [P2] 建议计算混合首测、重做、自评与完成副本 —— 已修复
- 复核：报告建议直接平均全部 attempt；`TimeCalibration` 的过滤条件 `it.mode !in setOf(...) || it.id.startsWith("quiz:")` 恒真（所有 quiz attempt id 都以 `quiz:` 开头，非 quiz mode 的 attempt 又被前半段放行），等于没过滤。
- 修改：`engine/ReportStats.kt` 新增 `reportBuckets()` 统一分桶口径（完成副本不入首测/复测）；`engine/TimeCalibration.kt` 改为只取"全局首测 + 独立 + 非完成副本"，basis 文案同步；`ui/ReviewScreen.kt` 的报告建议改用 `buckets.independentFirst`。
- 回归：`AuditFix20261102RulesTest` 的 A07 两例（重做/自评/完成副本不拉高建议、只有独立首测时同样命中）。

### A08 [P1] "参考答案/订正"编辑后保存没有保存该字段 —— 已修复（代码），待设备验证
- 复核：保存回调只传题干与分类，`answerEdit` 没有进入 VM 也没有进仓库，重开改动消失。
- 修改：`data/WrongBankRepository.confirmWrongClassification` 新增 `answer` 参数并写入 `meta.aiAnswer` 与错题正文 `solution`；`ui/StudyViewModel.confirmWrongClassification` 透传；`ui/WrongBankScreen.kt` 把 `answerEdit` 一起传下去。
- 未覆盖：写库路径依赖 Room，设备层未实跑。

### A09 [P2] 到期/今日新增筛选没有约束随机抽题 —— 已修复
- 复核：引擎 `wrongPool` 的 `statusOk` 只认 archived/disputed/all，`due`/`new` 落进"未会且未争议"分支，完全不看 dueDate；列表侧靠 `timedIds` 额外过滤，随机按钮走的是未过滤的池。
- 修改：`engine/WrongBank.kt` 的 `wrongPool` 接入 `due`/`new` 语义（`due` = 未会未争议且（到期或今天新增）、`new` = 今天新增），列表侧的二次过滤保留（冗余无害）。既有 `filterWrongQuestions` 的口径一致。
- 回归：`AuditFix20261102Test.control_unfilteredWrongPoolIncludesFutureQuestion` / `regression_dueRandomPoolMustExcludeFutureQuestion`（改前 1 失败 → 改后通过）。

### A10 [P2] 考前篮子没有继承界面宣称的完整筛选 —— 已修复
- 复核：对话框宣称沿用"节点/错因/难度/状态"，实际只传节点与错因，科目、个人难度、状态全部丢失。
- 修改：`engine/ExamBasket.kt` 的 `buildBasket` 增加带默认值的 `extra: WrongFilter`，与节点/错因合并（状态在 due/new/all 时继承，其余按未会处理）；`ui/WrongBankScreen.kt` 把当前筛选的其余维度真正传下去。
- 回归：`AuditFix20261102RulesTest` 的 A10 两例（继承科目与难度、不传时保持旧行为）。

### A11 [P1] 整卷能绕过专用结束流程走普通任务完成 —— 未修复
- 复核：`ui/TaskScreen.kt` 的通用"记录练习结果"提交走 `Repository.complete`，只把任务改成"等待复习"，不结束 paper-exam 会话也不写 MockExam，第一份整卷会话仍 active，可再开第二份。
- 未修复原因：整卷结束流程涉及 `engine/PaperExam.kt`、`ui/PaperExam.kt`、`data/PaperExamRepository.kt` 的会话模型改造，本轮未完成；需要在设备上确认"第二份整卷"是否真能创建。
- 下一步：先把"普通完成"与"整卷结束"汇合到一个结束入口，再补设备回归。

### A12 [P2] 整卷分值与完成方式记录不能充分反映实际 —— 未修复
- 复核：默认每组 10 分、开始/作答界面没有每组满分编辑；结束时固定 `independent=true`、`timed=true`；无有效计时时用计划时长代替实际用时。
- 未修复原因：需要同时改"每组满分"的数据模型、开始/作答界面输入与结束记录，属于整卷一轮改造，未在本轮完成。
- 下一步：随 A11 一起做，补"真实题组满分/独立程度/限时状态/实际用时"四个字段的端到端验收。

### A13 [P1] 生词满 1000 条后新增会静默删除已有最新词 —— 已修复
- 复核：`vocabEntries()` 按 `createdAt` 降序（最新在前），新词追加到**末尾**，再 `takeLast(1000)` → 被截掉的是**已有的最新词**；收藏页没有容量提示。
- 修改：`engine/VocabBook.kt` 新增 `VOCAB_BOOK_LIMIT` 与纯函数 `withAdded()`（按时间倒序保留最新 1000 条）；`data/VocabRepository.kt` 满额时**明确拒绝**并提示"生词本已满 1000 条；请先删除不再需要的词再收藏"，不再静默删除任何已有词。
- 回归：`AuditFix20261102RulesTest` 的 A13 两例。

### A14 [P2] 题库仍有解析错误和重复题干 —— 未修复
- 复核（沿用审计结论，未重新全库复算）：`h6-2027-01-25-cs-081-s0-q2` 解析写"T甲=19>T乙=9，仍是甲快"（大小关系与快慢结论相反，答案 6 本身正确）；`tools/audit_h6_quizzes.py` 报 2 对重复题干（`h6-2026-11-03-math-010-0-2-q5`↔`h6-2026-10-30-math-010-0-1-q5`、`h6-2026-12-10-math-052-r2-0-1-q4`↔`h6-2026-11-11-math-052-0-1-q5`）。
- 未修复原因：需要改 `app/src/main/assets/horizon_task_quizzes.json` 题稿并重跑题库审计与既有题库回归（`QuizVolumeCoverageTest`/`QuizCompositionScanTest` 等会按内容重算）；本轮未在题稿上动手，避免在未复算全库的情况下改内容。
- 下一步：改解析文案 + 给两对重复题换题号/删其一，然后重跑 `python tools/audit_h6_quizzes.py` 与相关 JVM 题库测试。

---

## 排程、计时与提醒

### A15 [P1] 保存失败后暂停/换任务仍清空或覆盖恢复锚点 —— 已修复（代码），待设备验证
- 复核：`flush()` 写库失败只置 `saveError` 并保留会话，但 `TimerIntake.Halt` 随后无条件 `prefs.clear()`（还把 `saveError` 重置 false），`TimerIntake.Begin` 随后无条件换新会话 → 未落盘时长失去恢复依据。
- 修改：`ui/StudyTimerService.kt` 的 `flush` 改为返回落盘是否成功；Halt 在失败时**保留**会话与锚点并提示"本次学习时长还没保存成功，会话已保留，恢复后会继续重试"；Begin 在失败时不换新会话并提示"上一段学习时长还没保存成功，仍保留原会话"。
- 未覆盖：依赖 SharedPreferences/Room 与 Service 生命周期，设备层未实跑。

### A16 [P1] 课表提醒到点重算后跳到明天 —— 已修复
- 复核：`planReminder` 用 `!candidate.isAfter(now)` 判断是否跳到次日，worker 正好在 19:00 执行时当天候选被跳过，delay>1 分钟 → 重排到明天。
- 修改：`engine/ReminderPolicy.kt` 增加 `dueGraceMinutes`（默认 30 分钟）：到点后仍在宽限期内就算"今天这一次"，不再跳到明天；新增 `strictlyFuture` 供 worker 排**下一次**时使用。`ui/ScheduleAwareReminderWorker.kt` 两处"排下一次"改为 `strictlyFuture = true`，避免原地打转。
- 回归：`AuditFix20261102Test.control_reminderJustBeforeDueStaysToday` / `regression_workerAtDueMustNotRescheduleTomorrow`（改前 1 失败 → 改后通过）。

### A17 [P1] 课表提醒队列重建与去重状态可能脱节 —— 未修复
- 复核：启动 `schedule` 用 REPLACE 取消原未来任务；即时 worker 算出相同 nextAt 时 `scheduleAt` 因字符串相等直接 return，新未来任务没被创建；改提醒小时只重建普通提醒；恢复备份的 `resyncSchedules` 未重建课表提醒。
- 未修复原因：需要 WorkManager 集成复现与"去重键失效"的可测设计（`scheduleAt` 的字符串早退语义），本轮未完成。
- 下一步：把去重键改成"已排且仍存在"才跳过，并让改小时/恢复备份都重建课表提醒队列，再补设备层 WorkManager 断言。

### A18 [P1] 考试/实习周减量模式未接入活动排程 —— 已修复
- 复核：`examFactor`/`examAdjustedMinutes` 在生产链路从未被调用；两条生成路径的目标分钟只来自 `IntensiveSchedule.targetMinutes`（容量 × 90%），开启考试周后重新生成与普通日同量。
- 修改：`engine/IntensiveSchedule.targetMinutes` 接入考试周系数（`examAdjustedMinutes(base, s.examFactor(date))`），近程与全程两条生成路径共用这一处。两个生成器都用"目标 − 已排分钟"计算剩余，所以已排与已完成的任务不会被删，只会少排新内容。
- 口径偏差（据实记录）：合同写的是"期间调低新学目标，复习、错题和已保留任务不动"；本轮在**当天总量**层打折，未在份额层把复习与新学分开，复习块可能被一并压缩。这一点未在设备上核对。
- 回归：`AuditFix20261102Test.control_normalScheduleIsNonemptyAndWithinCapacity` / `regression_examWeekMustReduceGeneratedNewLearning`（改前 1 失败 → 改后通过）。

### A19 [P2] 考试周预览读取旧配置 —— 已修复
- 复核：`examPreview(mode)` 收了 mode 形参却只用于算日期区间，比例因子走 `examFactor(day)` → 读快照里**已保存**的 mode；首次开启时快照里没有该记录，预览每天都显示"正常"。
- 修改：`engine/ExamWeek.kt` 抽出 `examFactorOf(mode, date)`，`examFactor(date)` 保持读快照的旧入口；`examPreview` 改用正在预览的 mode。
- 回归：`AuditFix20261102Test.control_savedExamModeHas35PercentFactor` / `regression_previewMustUseModeBeingPreviewed`（改前 1 失败 → 改后通过）。

### A20 [P1] 假期上限没有限制新生成的未来计划 —— 已修复
- 复核：`holidayAdjustedMinutes` 只在预览和实时顺延里用，生成器仍按普通容量排；假期 30 分钟上限下仍生成 400 分钟。
- 修改：`engine/IntensiveSchedule.targetMinutes` 在考试周系数之后再接假期上限（`holidayAdjustedMinutes(..., s.inHoliday(date), s.academicCalendar()?.holidayMinutes)`），两条生成路径同时生效。
- 回归：`AuditFix20261102Test.regression_holidayCapMustApplyToNewGeneration`（改前 1 失败 → 改后通过）。

### A21 [P2] 交换任务可越出可学习窗口 —— 已修复
- 复核：`checkSwap` 只避开其它任务、课程与 24:00，不校验整段是否落在当天的可用时间窗口内；60 分钟任务换到 11:30 的 30 分钟时段后变成 11:30–12:30，越过 12:00 窗口仍 ok=true。
- 修改：`engine/TaskSwap.kt` 增加 `outsideAvailability`：换后整段必须落在当天某个可用窗口内，否则拒绝（"交换后会落到当天可学习时段之外"）。当天没有声明窗口时不拦（无法判定），既有不设可用时间的旧用例行为不变。
- 回归：`AuditFix20261102Test.regression_swapMustRemainInsideAvailability`（改前 1 失败 → 改后通过）。

### A22 [P2] 撤回换科没有检查后续移动与新冲突 —— 未修复
- 复核：`data/TaskSwapRepository.undoSwap` 只检查状态未开始就恢复旧时段，不比较当前状态与交换后快照，会覆盖后来手动调整或新排入的任务。
- 未修复原因：需要"交换后快照"的持久化与冲突比对，改动涉及撤销语义与既有设备用例；本轮未完成。
- 下一步：交换时落一份 after 快照，撤回前逐项比对当前状态，冲突则拒绝并说明。

### A23 [P2] 新学期仍受旧学期结束日期限制 —— 已修复
- 复核：`switchSemester` 只更新 `profile.semesterStart` 与旧常规课程，不动 `academic-calendar` 的旧 `semesterEnd`；`courseActiveOn` 先判 `semesterEnded`，于是新学期的普通课程不再占用时间。
- 修改：`engine/SemesterSwitch.kt` 新增纯函数 `academicCalendarAfterSwitch`：旧结束日早于新学期开始时作废（清空），否则保持不动；`data/SemesterSwitchRepository.kt` 切换时写回日历并把它存进 `SemesterSwitchBackup`，撤回时一并还原。学期开始前的历史按周次自然不生效。
- 回归：`AuditFix20261102RulesTest` 的 A23 两例。

### A24 [P2] 查看历史未完成任务仍可能自动计时并开启管控 —— 已修复（代码），待设备验证
- 复核：`TaskScreen` 的 `LaunchedEffect` 默认调 `enterTaskForStudy`，而 VM 只拒绝未来日期，历史未完成任务一打开就开始计时并联动管控，与"历史只查看"的说明相反；Root 的今日限制只保护了 widget 入口。
- 修改：`ui/StudyViewModel.enterTaskForStudy(task, explicit=false)` 对非当天的任务不再自动计时/管控；`startTimer` 同步加 `explicit` 语义（未来任务仍拒绝）。任务页主按钮与聊天计时桥接传 `explicit=true`，用户主动点"开始学习"仍可开始历史任务。
- 未覆盖：设备层未实跑。

### A25 [P2] 续学卡把步骤位图当作完成数量 —— 已修复
- 复核：`taskNextStep` 用 `t.steps >= 5` 判定"收尾"，而 `steps` 是步骤**位图**；只完成第 1、3 步（0b00101）会被判成全部完成。
- 修改：`engine/Resume.kt` 按位图找第一个未完成的步骤（固定五步），全完成才提示"收尾并记录这次结果"。
- 回归：`AuditFix20261102Test.control_noStepsResumeStartsFirstStep` / `regression_stepBitmaskMustNotMeanAllStepsFinished`（改前 1 失败 → 改后通过）。

### A26 [P2] "只有15分钟"重复扣除已有任务预算 —— 已修复
- 复核：`quick15` 把当天全部已排分钟扣作 `budgetLeft`，再用它限制推进**已经排进计划**的任务；任务占满预算时返回"今日预算只剩 0 分钟"，不推荐任何一步。
- 修改：`engine/LearningFeatures.kt` 先选任务，再计算可用时间：推进已排任务时把它自己的分钟加回（只让"计划外"的新增时间受预算限制），并把"没有可推进任务"的判定提前。
- 回归：`AuditFix20261102Test.control_quick15CanAdvanceExistingTask` / `regression_quick15MustNotChargeExistingTaskBudgetAgain`（改前 1 失败 → 改后通过）。

---

## AI、授权与恢复

### A27 [P1] 错题 AI 取消/进程结束后 RUNNING 可能无法恢复 —— 已修复（代码），待设备验证
- 复核：取消分支在**已取消的协程**里用普通 `withContext(IO)` 落盘，父 Job 已取消 → 块内代码根本不执行 → 磁盘停在 RUNNING；进程被杀时 `finally` 也不执行。`begin` 对 RUNNING 一律拒绝、按钮又一直显示"取消"，于是该错题永久无法再发起分析。
- 修改：`engine/AiAnalysis.kt` 新增 `AiRequestMachine.cancel()`、`recoverAbandoned()` 与 `STALE_RUNNING_MS`（10 分钟，陈旧的 RUNNING 允许重发，刚发起的仍去重）；`ui/StudyViewModel` 的取消分支改用 `NonCancellable+Dispatchers.IO` 落盘，`finally` 的刷新同样用 `NonCancellable`；启动时新增 `recoverAbandonedWrongAi()` 把残留 RUNNING 回收成"结果未知"，交用户确认后再重发（聊天侧已有同机制，错题侧此前缺失）。
- 回归：`AuditFix20261102RulesTest` 的 A27 三例（取消终态、重启回收、陈旧/新鲜的去重区别）。
- 未覆盖：`NonCancellable` 真正生效需要设备层断言取消后 `status==CANCELLED`。

### A28 [P1] 恢复/删除后旧聊天缓存可复活并重新落盘 —— 未修复
- 复核：`confirmRestore` 只刷新普通 state，不清聊天缓存；`refreshChats` 把磁盘不存在的内存会话继续 keep，随后草稿保存可能把已删会话写回；另有"刷新读旧快照→删除完成→刷新回写"的竞态。
- 未修复原因：恢复与删除后的聊天缓存失效需要跨 `StudyViewModel`/`BackupManager` 的状态机改造，且必须实跑恢复流程核对附件与草稿；本轮未完成。
- 下一步：恢复与删除成功时显式丢弃内存中的聊天会话与草稿，并让 `refreshChats` 以磁盘为准合并。

### A29 [P1] 确认/取消竞态能覆盖已执行状态 —— 已修复（代码），待设备验证
- 复核：`cancelAiAction` 在事务外读 PREVIEW、在事务外写 CANCELLED；确认事务若在中间提交 DONE，取消会用旧快照整条覆盖 → 数据已改却显示"没有改动任何数据"，`before/after/undoable` 与撤回入口一并丢失。
- 修改：`data/AiActionRepository.cancelAiAction` 改为 `db.withTransaction` 内的读改写；新增纯对象 `data/AiActions.AiActionTerminal`（`cancellable` / `cancelIfPending`）作为判定来源，已执行的操作原样返回、不写。
- 未覆盖：真实交错需要可控挂起点与设备层复现；本轮未加 `beforeCommit` 挂起参数，交错未实跑。

### A30 [P1] 部分 AI 撤回会覆盖后来的手工编辑 —— 已修复（代码），待设备验证
- 复核：`review.basket`、`paperresult.record`、`reminders.update` 三个分支整份写回 `before`，没有比较当前值与 `after`；同文件其它分支已有 `unchanged` 检查，保护未统一。
- 修改：三处按既有 `unchanged` 模板加判据；判据抽成顶层可测函数 `data/AiUndoBasis.undoUnchanged(after, current)`（`after` 为空仍放行，保持既有语义）。提醒分支的"当前值"与 `beforeOf/afterOf` 同口径读 `ai-reminder-*` 镜像。
- 回归：`AuditFix20261102RulesTest` 的 A30 一例（判据本身）；三个分支的落库效果依赖 Room，设备层未实跑。

### A31 [P1] 普通文字轮的跨领域写入缺少执行层限制 —— 未修复
- 复核：`permitsMaterialWrite` 无材料时直接允许，`grant` 未解析到对象限制时不收窄领域，用户只要求改生词释义时模型发出的 `reminders.update` 仍可能通过执行层。
- 未修复原因：需要执行层"请求领域 × 授权领域"的强约束与可测注入点（假模型/假工具），改动集中在 `data/AiActions.kt`、`data/AiScope.kt`、`data/AiActionRepository.kt` 的授权判定；本轮未完成，也未证明模型实际误调用。
- 下一步：把用户请求解析出的领域与对象范围作为执行层硬约束，未在请求范围内的一律拒绝并给出原因。

### A32 [P1] 聊天坏描述没有被完整备份规则拒绝 —— 已修复（规则层）
- 复核：`chat-msg:*` 行损坏时通用 `record` 返回 null，聊天重组整行跳过、附件枚举随之漏掉；`BackupRules.validate` 不检查聊天行，损坏备份被接受。
- 修改：`data/BackupRules.validate` 增加：所有 `chat-session:*` 必须能解析为 `ChatSession`，所有 `chat-msg:*` 必须能解析出非空 `message`，否则整份备份被拒。
- 回归：`AuditFix20261102Test.control_validChatBackupEnumeratesAttachment` / `regression_backupMustRejectCorruptChatDescription`（改前 1 失败 → 改后通过）。
- 边界：完整 ZIP 导出/恢复流程未在设备上实跑，这里只证明规则层结果。

### A33 [P2] 聊天撤回提醒没有调用真实设置桥接 —— 已修复（代码），待设备验证
- 复核：聊天里的 `undo.last` 调 `undoAiAction` 时不传 settings，`reminders.update` 只改辅助镜像，真实 DataStore/Worker 没动，却把原操作标成已撤回。
- 修改：`data/AiActionRepository.undoLast` 增加 `settings` 参数并透传；`dispatch` 的 `undo.last` 分支改为 `undoLast(args, settings)`。
- 未覆盖：真实提醒设置与 Worker 的回读需要设备层验证。

### A34 [P2] 多轮 AI 仅保存最后一轮用量 —— 已修复
- 复核：`result` 是单一可变变量，第 2 轮起覆盖前一轮，`applyChatResult` 只写最后一轮的 tokens。
- 修改：`data/AiClient.kt` 新增纯函数 `totalUsage(rounds)`（失败轮不计、截断轮计入）；`ui/StudyViewModel` 收集每一轮的 `AiChatResult` 并把累计用量写回消息。
- 回归：`AuditFix20261102RulesTest` 的 A34 两例。

### A35 [P2] AI 隐私说明未覆盖工具查询后的自动回传 —— 已修复（文案）
- 复核：设置页写"仅在你主动使用 AI 时，**选中的**文字和图片才发送至 DeepSeek"，但模型发出查询工具后，本地查询结果摘要会经 `toolResultMessage` 自动进入下一次请求并上传，用户并未"选中"过这些内容。工具注册表本身仍限制能力，未证明发生越权或泄露。
- 修改：`ui/AiSettingsScreen.kt` 的隐私说明改为覆盖真实行为：调用本机查询工具时该次查询结果摘要会随下一次请求发送，查询范围以工具清单为准，不读密钥/签名/系统配置。
- 未覆盖：实际发送范围未做抓包核对。

### A36 [P2] AI 反馈与正在编辑的内容版本绑定不足 —— 已修复（代码），待设备验证
- 复核：`ExplainDialog` 发起请求后解释文本仍可编辑，回调保存时读的是**当前**编辑框，旧反馈会被绑到新解释上；`confirmWrongClassification` 改题干不递增 `aiRevision`、不清旧分析，界面可能继续展示旧结论（指纹能拒绝迟到结果写入，所以不能断言旧响应一定写库）。
- 修改：`ui/ExplainDialog.kt` 在发起时快照题干与解释，回调不再读当前编辑框；`data/WrongBankRepository.confirmWrongClassification` 与 `updateWrongMeta` 同一口径——题干变了就递增 `aiRevision` 并清掉旧的分析字段（`aiIssue/aiBasis/aiHint/aiSteps/aiAnswer/aiNeeds`）。
- 未覆盖：`ExplanationRecord` 仍不记题干指纹/版本，落库层"题干变了就拒收旧反馈"未实现；设备层未实跑。

---

## 资料、导出与交互

### A37 [P2] 周建议与确认后的执行动作脱节 —— 已修复（文案口径）
- 复核：建议动作写"把同类任务估计上调 10 分钟""本周优先排错题复习与基础章节"，但确认按钮只调用 `plan(recalculate=true)`，承诺的两件事都没做。
- 修改：`engine/TimeCalibration.weeklySuggestion` 的可选动作统一为**唯一真实动作**——"按当天真实空档重排未开始的任务"，并明确写出本次不改任务时长、不保证错题或基础排在前面；预览文案本就与实际一致，未改。
- 未覆盖：未实现"上调 10 分钟"这一产品承诺本身；若要保留该能力，需要单独一轮并配设备验收。

### A38 [P2] 长文字资料保存会静默截断 —— 已修复
- 复核：`saveTextMaterial` 用 `text.take(MAX_TEXT_CHARS)` 截断，回调仍按成功清空输入，后半段不可检索。
- 修改：`data/TextMaterial.kt` 超限时**明确拒绝**并提示"文字资料超过 200000 字上限；请分段落保存或删减后再保存，不会静默丢掉后半段"。资料名/书名的 80 字短截断保留（那是显示名，与正文丢失区别处理）。

### A39 [P1] 全部文字/OCR 资料挤在一个 JSON 数据库行 —— 已修复（代码），待设备验证
- 复核：最多 500 份 × 每份 20 万字统一 `putRecord` 到 `text-materials` 一行，通用 `putRecord` 没有聊天行那样的序列化字节保护/拆分，snapshot 又全表读取。审计未复现崩溃，本轮按静态风险处理。
- 修改：`data/TextMaterial.kt` 改为**每份资料一行**（`text-material:<id>`），旧聚合行仍可读，首次写入时自动拆行并删除聚合行；`textMaterials()` 合并两处来源并按 id 去重；删除时同步清理对应行。
- 未覆盖：容量与内存上限的真实阈值未实测；备份/恢复对新分行的处理未在设备上验证（备份按版本表全量导出，理论上随行拆分一起走，但未实测）。

### A40 [P1] PDF 删除的文件操作不随数据库事务回滚 —— 未修复
- 复核：`deletePdfMaterial` 在 Room 事务里先改记录、删除物理文件、再写操作日志；事务回滚时数据库引用可能恢复而文件字节无法回滚 → 记录存在但文件丢失。审计未复现，属静态风险。
- 未修复原因：修复需要"先删文件、失败可补偿"的删除顺序改造，并配取消/日志写失败/进程终止的故障注入；本轮未完成，也没有删除真实资料做验证。
- 下一步：把删除拆成"标记待删 → 事务提交后删文件 → 失败留待重试"，并补设备层故障注入。

### A41 [P2] 小测错题打印直接输出内部 JSON —— 已修复
- 复核：小测错题的 `solution` 存 `yanxu-wrong-v1:` 快照，`printSheet` 把它当答案正文；题面只取 prompt，未展开选择题选项。
- 修改：`engine/PrintSheet.kt` 解析快照：题面按 `A./B./C./D.` 展开选项，答案页输出"正确答案：…（选项内容）+ 解析"，不再输出内部 JSON；普通订正文本行为不变。
- 回归：`AuditFix20261102Test.control_plainWrongAnswerPrintsAsText` / `regression_quizWrongPrintMustNotExposeSerializedSnapshot`（改前 1 失败 → 改后通过）。
- 边界：实际 PDF 渲染未在设备上验证。

### A42 [P2] 长题干/长解析打印未按实际文本高度分页 —— 未修复
- 复核：`data/PrintPdf.kt` 只按 60/70 的固定预估高度决定换页，绘制用完整 `StaticLayout` 直接画，缺少文本行分段与跨页绘制；长题干可被画到页外裁切。
- 未修复原因：需要按 `StaticLayout` 的真实行高做跨页切分并重绘，属绘图层改造，且必须设备渲染复验；本轮未完成。
- 下一步：按实际布局高度切分文本行并跨页续绘，再用真实 PDF 渲染核对。

---

## 验证/体验缺口（V01–V08）

| 编号 | 状态 | 本轮处理 |
|---|---|---|
| V01 真机与长期使用 | 未验 | 本轮无真机、无厂商后台策略、无连续多日计时/提醒、无低电量/重启/权限撤销端到端验收。模拟器与 JVM 结果不扩大为上述结论。 |
| V02 真实 AI/OCR | 未验 | 未用真实教材、手写公式、课表测识别准确率、校正耗时、回答质量、延迟、取消后服务端状态与费用；未发生真实模型调用与费用。 |
| V03 真实任务覆盖 | 未验 | 沿用审计结论：历史固定七天合成样本 36/42 份有效小测、6 项缺卷；不代表当前用户档案覆盖率，也未用通用题替代缺卷。 |
| V04 学科内容 | 未验 | 未完成全库学科审定、教材版本与定位核实；A14 的题稿修订也未做（见上）。 |
| V05 无障碍 | 未验 | 完整 TalkBack 朗读、焦点顺序、读题作答与恢复流程未实测；本轮改动的自评按钮文案与"下一题"流程需要 TalkBack 复核。 |
| V06 大档案性能 | 未验 | snapshot 读取多张全表及全部辅助记录的问题未做端到端提速测量；A39 的分行改动未配性能测量，长档案启动/搜索/保存的分位耗时与内存仍需测量。 |
| V07 设备外保护 | 不适用（产品改进） | 已有校验、安全副本与手动 ZIP；设备外新副本依赖用户主动导出，ZIP 为普通未加密包。可选加密与便捷设备外备份是产品改进，不是"没有备份"。 |
| V08 使用与学习收益 | 未验 | 复习优先级、纯随机模式、真实使用负担与跨日迁移表现仍需真实使用观察；本轮未把体验判断写成用户研究结论。 |

---

## 本轮未跑的项目（不声称通过）

- `lintDebug`：未运行。
- `assembleRelease` / `assembleReleaseAndroidTest`：未构建，未产出候选 APK。
- 设备回归（androidTest）：未运行；A03/A05/A08/A15/A17/A24/A27/A29/A30/A33/A39 需要设备层复核。
- 真机、真实 AI/OCR、真实用户档案、七天观察、性能分位：未做。
- Git 备份：见 `handoff.md` 的分支/SHA 记录；Git 备份不等于已测试交付，更不等于已发布。
