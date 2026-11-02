# 审计轮逐项闭环（2026-11-02）

审计输入：`build/audit-20261102/审计问题清单.txt`（42 组实现问题 A01–A42，8 组验证/体验缺口 V01–V08）。
审计基线：`1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`；本轮分支 `task/audit-fix-20261102`。

本文件分两段：**第一轮**（2026-11-02 上午，基线 `953ff1a`）与**第二轮**（同日续修与补验）。
每条都写清改前现象、改了什么、证据在哪、以及哪些仍属未验。

## 证据口径

| 证据 | 位置 | 数字 |
|---|---|---|
| 第一轮改前基线全量 JVM | `build/audit-fix-20261102/before-full-xml/` | 108 类 / 828 例 / 通过 828 / 失败 0 / 跳过 0 / 遗漏 0 |
| 第一轮收口全量 JVM | `app/build/test-results/testDebugUnitTest/`（第一轮跑完时） | 110 类 / 871 例 / 通过 871 / 失败 0 / 跳过 0 / 遗漏 0 |
| **第二轮收口全量 JVM** | `app/build/test-results/testDebugUnitTest/` | **111 类 / 897 例 / 通过 897 / 失败 0 / 错误 0 / 跳过 0 / 遗漏 0** |
| 第二轮新增规则回归 | `app/src/test/.../AuditFix20261102Round2Test.kt` | 26 例（纯函数与规则层） |
| 第二轮新增设备回归 | `app/src/androidTest/.../AuditFix20261102Round2DeviceTest.kt` | 8 例（Room / WorkManager / 真实 PDF 渲染 / 聊天内存态） |
| 题库内容审计 | `python -X utf8 tools/audit_h6_quizzes.py` | 514 份 / 2570 题；重复题干 0 处、长度泄答 0 处、退出码 0 |
| 阶段二台账复校 | `python -X utf8 tools/check_phase2_ledger.py phase2-rewrite-16` | 源稿 11 份 / 台账 11 份 / 题目 70 道，afterHash 与磁盘现文相符 |

复算命令（只读磁盘现文，不依赖 Gradle 摘要）：

```powershell
python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest
```

改前 11 个反例失败是**缺陷证据**，不是"测试通过"；收口 897/897 通过是本轮改动的回归结果。
设备、lint、候选包与 Git 身份见 [handoff.md](handoff.md)，本文件只记实现层结论。

## 状态含义

- **已修复**：代码已改，且有对应正式回归或既有回归覆盖，JVM 全绿。
- **已修复（设备待验）**：代码已改并有 JVM 规则回归，依赖 Room/WorkManager/渲染的路径要有设备层证据才算闭环。
- **证据否定**：复核后确认审计描述在当前代码不成立，保留否定理由，未改代码。
- **部分修复**：主体已改，但仍有未覆盖的分支或依赖真机/设备验证。
- **未修复**：本轮未动，理由与下一步写在条目里。

---

## 学习、题目与记录

### A01 [P1] 基础掌握门槛与界面不一致 —— 已修复（第一轮）
- 复核：`Planner.review` 的 state 分支 `else -> 2`，使 60% 的独立基础练习直接记"基础掌握"，而任务页写的是"基础题独立正确率至少 80%…未达标自动进入巩固"；`successfulReviews` 又只按 ≥80% 累计，内部口径不一致。既有正式测试只断言 ≥85/100 的基础成绩，没有覆盖 60–79 区间。
- 修改：`engine/Planner.kt` 基础层改为 `accuracy >= 80 -> 2`，否则落到 5（需要重新巩固），与界面承诺一致；应用层 60% 门槛保留（`Acceptance172RegressionTest.applicationSeventyIsUsableNotFailed` 依赖它）。`data/Repository.kt` 的 `guardCompletionEdit` 增加历史兼容：2.0.32 之前按旧规则记成 state 2 的历史完成，撤销/更正时不算"记录被改过"，其余字段仍逐字比对。
- 回归：`AuditFix20261102Test.control_basic80IsMastered` / `regression_basic60MustNotMeetDisplayed80Threshold`（改前 1 失败 → 改后通过）。

### A02 [P1] 混合卷总分被当作应用能力证据 —— 已修复（第一轮）
- 复核：`saveQuiz` 用 `any{it.isApplied()}` 决定整卷 mode 为"应用小测"，`Planner` 再用**整卷正确率**判应用达标；四道基础全对、唯一应用题错 → 整卷 80% 仍贡献一次"客观应用复测"。仓库已有卷身份/印章校验，但不按应用题子集计分，审计结论成立。
- 修改：`engine/TaskQuiz.kt` 新增 `QuizResult.appliedAccuracy()`（只统计 `isApplied()` 的题）；`engine/Planner.kt` 的应用证据（`objectiveReviewCount`、`distinctApplicationDates`、`objectiveReviews`）改用应用子集正确率；`data/TaskQuizzes.kt` 的 `AdoptedQuiz` 带上子集正确率；`data/Repository.kt` 完成/更正时把子集正确率传给 `Planner.review`。旧记录没有卷快照时回退整卷正确率，保持既有数据语义。
- 回归：`AuditFix20261102RulesTest` 的 A02 四例。

### A03 [P1] 一个重做入口绕过统一错题归档规则 —— 已修复（数据层已闭环，UI 已接线；设备待验）
- 复核：`ReviewScreen.WrongRepracticePage` 直接写 `resolved = accuracy>=80 && independence==0`，既不记 `WrongEvent` 也不走 `evaluateWrong/archiveDecision`，绕过了用户确认的连续次数与不同日期条件。
- 修改：该页改为调用 `repo.recordWrongEvent(...)`（有快照=客观作答、无快照=自评，带唯一 attemptKey），本页不再写 `resolved`。
- 第二轮复核：其它入口（`WrongBankScreen` 详情页、随机轮次、`saveQuizRetry`）都走 `recordWrongEvent`；未发现第二个绕过点。
- 未覆盖：Room 写入路径无法 JVM 复算，设备层未实跑。

### A04 [P1] 手动"答对了"被记成客观证据、复习反馈不闭合 —— 已修复（规则层）
- 复核：随机复习轮的"答对了/答错了"按钮不收任何选项，却走 `source="objective"`、独立度 0，可累计自动归档；详情页 4 个按钮无 attemptKey，连点可重复写事件；纸书自评分支的空回调不推进当前题，订正区要求"已记录"却在记录后立刻切题。
- 修改：`ui/WrongBankScreen.kt` 的轮次按钮与详情页按钮改为 `source="self"`，详情页按"同一天同一题"一个 attemptKey 防连点；纸书自评回调也推进 `recorded`；轮次记录后不再立刻切题；`ui/StudyViewModel.reviewWrong` 现在始终回执判定结果。
- 回归：`AuditFix20261102RulesTest` 的 A04 例。
- 第二轮复核：未发现第二个把自评当客观证据的入口。

### A05 [P2] 跨日相同复测被防连点逻辑吞掉 —— 已修复（第二轮改去重口径）
- 第一轮改法只把去重限定到 `it.date == today`；**第二轮复核发现仍有同类遗漏**：去重键仍是"同一天 + 同卷 + 同答案 + 同独立程度"这条**内容键**，所以"同一天真正重新作答"（答案与独立程度与上一次完全相同）仍会被吞，而且早退发生在写 attempt 之前，草稿、`quiz-assistance`、`quiz-session` 一并残留；`quiz-assistance` 残留还会让下一次真实独立作答被强制降级为辅助作答。
- 第二轮修改：改成按**一次作答会话的身份**判定。
  - `data/TaskPolicy.kt` 的 `QuizDraft` 增 `sessionId`；`engine/TaskQuiz.kt` 的 `QuizResult` 增 `sessionId`（落在 attempt 备注快照里）。
  - `data/TaskQuizzes.kt` 的 `saveQuiz` 增 `sessionId` 参数：带会话身份时，同一会话内连点提交返回已有成绩（同一次连点幂等）；不同会话一律是新作答，**同日重做与跨日重做都独立保存**并清草稿/清会话。没有会话身份的旧记录退回旧口径，保持兼容。
  - `ui/TaskQuizPanel.kt`：会话身份随草稿持久化；「重新独立作答」开**新会话**，因此即使答案与独立程度完全相同，这一次也是新的作答。
- 回归：设备层 `AuditFix20261102Round2DeviceTest.quizDedupUsesAnswerSessionIdentity`（重复点击 1 条、同日重做 2 条、两次会话身份不同）。

### A06 [P2] 完成任务副本被报告算成一次复测 —— 已修复（第二轮补升级前兼容）
- 第一轮改法：完成副本 id 加 `complete:` 前缀，`isCompletionCopy()` 排除。**第二轮复核发现升级前数据识别不到**：2.0.32 之前写下的完成副本 id 是**裸 UUID**，仍进复测桶、仍被 `Planner.objectiveReviewCount` 计入、仍能虚高掌握等级。
- 第二轮修改：`engine/ReportStats.kt` 新增 `List<PracticeAttempt>.completionCopyIds()`——用**可信的采用成绩标记**兼容识别：备注里有"采用客观成绩：<attemptId>"，且被引用的那次确实是真实小测（备注是 QuizResult 快照）。`firstObjectiveIds()`、`reportBuckets()`、`engine/Planner.kt` 的 `objectiveReviewCount` 与 `Planner.review` 的应用证据、`engine/TimeCalibration.kt` 的建议口径全部改用这一集合。
- 保护：真实小测与重做 attempt 的备注是快照或空，不会带该标记；用户自己写"采用客观成绩：…"的自评副本本来就不该算复测，方向是排除而非误伤。
- 回归：`AuditFix20261102Round2Test.regression_oldBareUuidCompletionCopyIsNotCountedAsRetake` / `control_realAttemptsAreNotTreatedAsCompletionCopies`。

### A07 [P2] 建议计算混合首测、重做、自评与完成副本 —— 已修复（第一轮）
- 复核：报告建议直接平均全部 attempt；`TimeCalibration` 的过滤条件 `it.mode !in setOf(...) || it.id.startsWith("quiz:")` 恒真。
- 修改：`engine/ReportStats.kt` 新增 `reportBuckets()` 统一分桶口径；`engine/TimeCalibration.kt` 改为只取"全局首测 + 独立 + 非完成副本"，basis 文案同步；`ui/ReviewScreen.kt` 的报告建议改用 `buckets.independentFirst`。
- 回归：`AuditFix20261102RulesTest` 的 A07 两例。

### A08 [P1] "参考答案/订正"编辑后保存没有保存该字段 —— 已修复（第二轮改为独立保存）
- 第一轮改法只补了参数透传，**第二轮复核发现上一轮改法本身不成立**：保存时把用户文本**直接写进 `WrongQuestion.solution`**，而小测错题的 `solution` 存的是 `yanxu-wrong-v1:` 快照（题干、选项、正确答案、解析、历次作答）。用户一改答案，**原快照被销毁**：打印不再展开选项、重做退化成滑条自评、归档口径（`wrongNotedOn`/`mergeWrongRows`）一起退化。另一条覆盖路径 `updateWrongMeta` 用 `aiAnswer` 覆盖 `solution`，同样会毁快照。还有"清空订正"被 `takeIf{it.isNotBlank()}` 静默吃掉。
- 第二轮修改：
  - `data/WrongBankRecords.kt` 的 `WrongMeta` 增 `userAnswer`——**用户自己的订正独立保存**，与 AI 答案、与题面快照三者分开。
  - `data/WrongBankRepository.confirmWrongClassification`：用户订正写进 `meta.userAnswer`（空串=真的清空）；只有**没有题面快照**的错题才把订正写回 `solution`；`aiAnswer` 回到 AI 自己的字段，改题干时一并作废。
  - `data/WrongBankRepository.updateWrongMeta`：不再用 AI 答案覆盖 `solution`。
  - `engine/WrongBank.kt` 新增 `StudySnapshot.wrongCorrectionText(wrong, meta)` 统一取法；`engine/PrintSheet.kt`（打印答案区）、`ui/ReviewExtras.kt`（详情）、`ui/WrongBankScreen.kt`（编辑框初值与 AI 结论区）、`ui/StudyViewModel.kt`（追问与分享文本）都改用它。
- 回归：`AuditFix20261102Round2Test.control_userAnswerIsIndependentFromQuestionBody`；设备层另有整卷/错题相关用例。

### A09 [P2] 到期/今日新增筛选没有约束随机抽题 —— 已修复（第一轮）
- 复核：引擎 `wrongPool` 的 `statusOk` 只认 archived/disputed/all，`due`/`new` 落进"未会且未争议"分支，完全不看 dueDate；列表侧靠 `timedIds` 额外过滤，随机按钮走的是未过滤的池。
- 修改：`engine/WrongBank.kt` 的 `wrongPool` 接入 `due`/`new` 语义，列表侧的二次过滤保留（冗余无害）。
- 回归：`AuditFix20261102Test.control_unfilteredWrongPoolIncludesFutureQuestion` / `regression_dueRandomPoolMustExcludeFutureQuestion`。

### A10 [P2] 考前篮子没有继承界面宣称的完整筛选 —— 已修复（第一轮）
- 复核：对话框宣称沿用"节点/错因/难度/状态"，实际只传节点与错因。
- 修改：`engine/ExamBasket.kt` 的 `buildBasket` 增加带默认值的 `extra: WrongFilter`，与节点/错因合并；`ui/WrongBankScreen.kt` 把当前筛选的其余维度真正传下去。
- 回归：`AuditFix20261102RulesTest` 的 A10 两例。

### A11 [P1] 整卷能绕过专用结束流程走普通任务完成 —— 已修复（第二轮）
- 复核：`ui/TaskScreen.kt` 的通用"记录练习结果"提交走 `Repository.complete`，只把任务改成"等待复习"，不结束 paper-exam 会话也不写 MockExam，第一份整卷会话仍 active，可再开第二份。
- 第二轮修改：
  - **仓库层拦住**：`data/Repository.kt` 的 `complete` 增判据——任务是"整卷"或该任务还有 active 的整卷会话时直接拒绝，理由指向"结束整卷并保存"。界面上任何普通完成入口都绕不过。
  - **界面统一**：`ui/TaskScreen.kt` 对整卷任务不再显示普通完成表单，改为指向整卷面板的"结束整卷并保存"。
  - **一致提交**：`data/PaperExamRepository.kt` 的 `finishPaperExam` 把任务状态、会话状态与考试记录写在**同一个事务**里，三者不会各写一半。
  - **幂等**：会话已结束时再次提交返回原来那份考试记录，不再写第二份。
  - **活动会话正确释放**：只有当活动指针指向本份整卷时才删指针；`engine/PaperExam.kt` 的 `activePaperExamTaskId()` 改为"指针 + 会话自身状态"双判据——指针被清掉但会话仍是 active 时同样挡住第二份。
- 回归：`AuditFix20261102Round2Test.activePaperExamFoundEvenWithoutPointer` / `paperExamFinishOnFinishedSessionIsIdempotent`；设备层 `PaperExamDeviceTest.wholeExamCannotBeFinishedByGenericCompletion` / `repeatedWholeExamFinishIsIdempotent`。

### A12 [P2] 整卷分值与完成方式记录不能充分反映实际 —— 已修复（第二轮）
- 复核：默认每组 10 分、开始/作答界面没有每组满分编辑；结束时固定 `independent=true`、`timed=true`；无有效计时时用计划时长代替实际用时。
- 第二轮修改：
  - **真实题组满分**：`ui/PaperExam.kt` 的开始界面加"每组满分"，作答界面每组可改满分；`engine/PaperExam.kt` 的 `paperExamGroupWithMaximum` 保证新满分小于已记得分时该组得分清零（分数不再适配新满分，也不留越界分数）。
  - **独立程度**：`PaperExamSession.independence`（0–3，与任务完成表单同一口径），结束界面由用户如实选择；`MockExam.independent` 由它派生。
  - **限时状态**：`PaperExamSession.strictTimed`，结束界面可选"严格限时/未严格限时"，写入 `MockExam.timed`。
  - **实际用时**：`engine/PaperExam.kt` 的 `paperExamActualSeconds(savedSeconds, liveSeconds, groupSeconds)` 只认真实计时（已落库的学习会话 + 尚未落盘的当前计时 + 逐组记录），三者都取最大避免重复累加；**没有实际计时就是 0 分钟**，记录里写明"本次没有实际计时记录"，不再拿计划时长顶替。`ui/StudyViewModel.kt` 在暂停计时前先读出未落盘的那一段。
  - 兼容：新增字段都是可空的，旧整卷记录读成"未记录"，不被猜成 true/false；原题面快照不被覆盖。
- 回归：`AuditFix20261102Round2Test.regression_noRealTimingMustNotBorrowPlannedMinutes` / `paperExamFinishRecordsRealMaximumIndependenceTimedAndMinutes` / `paperExamFinishUsesRealElapsedMinutes` / `paperExamGroupMaximumNeverKeepsOutOfRangeScore`；设备层 `PaperExamDeviceTest.wholeExamRecordsRealMaximumIndependenceTimedAndActualMinutes`。

### A13 [P1] 生词满 1000 条后新增会静默删除已有最新词 —— 已修复（第一轮）
- 复核：`vocabEntries()` 按 `createdAt` 降序（最新在前），新词追加到**末尾**，再 `takeLast(1000)` → 被截掉的是**已有的最新词**。
- 修改：`engine/VocabBook.kt` 新增 `VOCAB_BOOK_LIMIT` 与纯函数 `withAdded()`；`data/VocabRepository.kt` 满额时**明确拒绝**并提示，不再静默删除任何已有词。
- 回归：`AuditFix20261102RulesTest` 的 A13 两例。

### A14 [P2] 题库仍有解析错误和重复题干 —— 已修复（第二轮）
- 复核（沿用审计结论并实跑复算）：`python -X utf8 tools/audit_h6_quizzes.py` 读 514 份 / 2570 题，改前报 2 对重复题干、`h6-2027-01-25-cs-081-s0-q2` 解析写"T甲=19>T乙=9，仍是甲快"（执行次数是甲多、乙少，此时反而是乙更快，结论与数值相反）。
- 第二轮修改（题稿、清单、审核记录、运行时资产四处同步）：
  - `drafts/task-quizzes/h6-2027-01-25-cs-081-s0` 的 q2 解析纠正为"执行次数是甲多、乙少，此时反而是乙更快"；题干、选项、答案、难度不变。
  - `drafts/task-quizzes/h6-2026-11-03-math-010-0-2` 的 q5 **实质改写**为"下列四个求极限的做法中，按所写步骤替换后结论确实成立的有"（改考 arcsin x/x、(1−cos x)/x²、(√(1+x)−1)/x 的替换步骤与"同阶即可在加减法中替换"这一错误判断），答案由 [0,1,2] 改为 [0,1]，难度仍 3、多选、知识点范围不变。
  - `drafts/task-quizzes/h6-2026-12-10-math-052-r2-0-1` 的 q4 **实质改写**为"R³ 中一组具体向量的秩、基与极大无关组判断"，答案由 [0,1,3] 改为 [0,2,3]，难度仍 3、多选、知识点范围不变。
  - 不是换题号、换标签或删题凑过审计：两份卷仍是唯一五题，题干、选项、答案、解析都换了实体。
  - 清单的 `revision`/`revisionNote`/`independentReview.method` 与 `review.md` 的对应行同步更新；阶段二台账 `phase2-rewrite-16.json` 的 afterHash 按磁盘现文重算、选项结论同步改正。
  - 运行时资产由 `python -X utf8 tools/build_horizon_quizzes.py` 从题稿重建（papers=514，excluded={}），覆盖证据 `requirements/evidence/1.7.13-quiz-coverage.json` 同步。
- 复跑：`tools/audit_h6_quizzes.py` 退出码 0（重复题干 0 处、长度泄答 0 处）；`tools/check_phase2_ledger.py phase2-rewrite-16` 通过。
- 边界：全库学科审定仍未做（V04）。

---

## 排程、计时与提醒

### A15 [P1] 保存失败后暂停/换任务仍清空或覆盖恢复锚点 —— 已修复（第一轮，设备待验）
- 复核：`flush()` 写库失败只置 `saveError` 并保留会话，但 `TimerIntake.Halt` 随后无条件 `prefs.clear()`（还把 `saveError` 重置 false），`TimerIntake.Begin` 随后无条件换新会话。
- 修改：`ui/StudyTimerService.kt` 的 `flush` 返回落盘是否成功；Halt 失败时**保留**会话与锚点并提示；Begin 失败时不换新会话并提示。
- 未覆盖：依赖 SharedPreferences/Room 与 Service 生命周期，设备层未实跑。

### A16 [P1] 课表提醒到点重算后跳到明天 —— 已修复（第一轮）
- 复核：`planReminder` 用 `!candidate.isAfter(now)` 判断是否跳到次日，worker 正好在 19:00 执行时当天候选被跳过。
- 修改：`engine/ReminderPolicy.kt` 增加 `dueGraceMinutes`（默认 30 分钟）与 `strictlyFuture`；`ui/ScheduleAwareReminderWorker.kt` 两处"排下一次"改为 `strictlyFuture = true`。
- 回归：`AuditFix20261102Test.control_reminderJustBeforeDueStaysToday` / `regression_workerAtDueMustNotRescheduleTomorrow`。

### A17 [P1] 课表提醒队列重建与去重状态可能脱节 —— 已修复（第二轮）
- 复核：启动 `schedule` 用 REPLACE 取消原未来任务；即时 worker 算出相同 nextAt 时 `scheduleAt` 因字符串相等直接 return，新未来任务没被创建；改提醒小时只重建普通提醒；恢复备份的 `resyncSchedules` 未重建课表提醒。
- 第二轮修改：
  - **去重键改成"已排且仍有效"**：`engine/ReminderPolicy.kt` 新增 `scheduleReminderAlreadyScheduled(registeredAt, registeredToken, currentToken, at)`——时刻相同**且**登记属于当前这一轮排队才早退。`ui/ScheduleAwareReminderWorker.kt` 的偏好里新增 `queueToken`/`nextToken`：`schedule()` 换轮次时清掉登记，`scheduleAt()` 先判据再排队、排队成功后才写登记。
  - **改小时也重建课表队列**：`ui/StudyViewModel.kt` 新增 `rebuildReminderQueues()`，提醒小时或开关变化后按最终偏好重建**两个**队列；AI 桥接的顺序也改成先落小时再落课表开关。
  - **恢复备份也重建**：`data/BackupManager.kt` 的 `resyncSchedules` 增 `ScheduleAwareReminderWorker.schedule(...)`。
  - **启动路径**：`ui/StudyViewModel.kt` 的 `openLibrary` 无论开关都走一次 `schedule`，关闭时把上一轮排队与登记一起清掉。
- 回归：设备层 `AuditFix20261102Round2DeviceTest.scheduleReminderQueueSurvivesRebuildAndDedup`（重建后恰好 1 个待执行任务、同一时刻重复排程不产生第二份、关闭后队列清空）；JVM 层 `AuditFix20261102Round2Test.regression_reminderDedupNeedsSameQueueToken`。

### A18 [P1] 考试/实习周减量模式未接入活动排程 —— 已修复（第二轮纠正口径偏差）
- 第一轮改法把系数乘在**当天总目标**上，复核已指出偏差："合同写的是期间调低**新学**目标，复习、错题和已保留任务不动；本轮在当天总量层打折，未在份额层把复习与新学分开，复习块可能被一并压缩。"
- 第二轮修改（改到份额层）：
  - `engine/IntensiveSchedule.kt` 的 `targetMinutes` **不再**乘考试周系数（假期每日上限仍是当天硬上限）。
  - 新增 `Allocation.withExamFactor(factor, protectedTracks)`：受保护的支（复习/巩固/错题）份额**不打折**，其余新学份额按系数缩减，英语保底不低于 30 分钟。
  - `engine/FoundationHorizon.kt`（全程）在 `reviewTracks` 已知后套用该份额口径；`engine/GentlePlanner.kt`（近程）把"基础小节都做完、今天只做复习/巩固"的支列为受保护。
  - `engine/LiveSchedule.kt`（实时顺延）：预算按考试周缩减，但**复习/错题类任务用不减量的预算**，不让它们因为减量被挤到别的日子。
  - 逐步恢复沿用 `engine/ExamWeek.kt` 的 0.35 → 0.6 → 0.8 → 1.0；顺带把 `examAdjustedMinutes` 的截断改成四舍五入（0.35 在二进制里是 0.34999999999999997…，180×0.35 直接 toInt() 会少一分钟）。
- 回归：`AuditFix20261102Round2Test.regression_examWeekOnlyReducesNewLearningShares` / `control_examWeekRecoveryRestoresNewLearningGradually` / `control_examWeekDoesNotShrinkTheDayTargetItself`（含近程生成路径）；第一轮的 `regression_examWeekMustReduceGeneratedNewLearning` 仍绿。
- 边界：设备层未实跑三种日型的真实排程结果。

### A19 [P2] 考试周预览读取旧配置 —— 已修复（第一轮）
- 修改：`engine/ExamWeek.kt` 抽出 `examFactorOf(mode, date)`，`examPreview` 改用正在预览的 mode。

### A20 [P1] 假期上限没有限制新生成的未来计划 —— 已修复（第一轮）
- 修改：`engine/IntensiveSchedule.targetMinutes` 接假期上限，两条生成路径同时生效。

### A21 [P2] 交换任务可越出可学习窗口 —— 已修复（第一轮）
- 修改：`engine/TaskSwap.kt` 增加 `outsideAvailability`，换后整段必须落在当天某个可用窗口内。

### A22 [P2] 撤回换科没有检查后续移动与新冲突 —— 已修复（第二轮）
- 复核：`data/TaskSwapRepository.undoSwap` 只检查状态未开始就恢复旧时段，不比较当前状态与交换后快照，会覆盖后来手动调整、或与新排入的任务重叠。
- 第二轮修改：
  - `engine/TaskSwap.kt` 的 `SwapUndo` 增**交换后快照**（`afterADate/afterAStart/afterAEnd/afterB*`）；`data/TaskSwapRepository.swapTasks` 交换时落这份快照。
  - 新增 `StudySnapshot.checkSwapUndo(undo)`：① 当前状态必须逐项等于交换后快照，否则拒绝并说明"又被改过"；② 恢复旧时段要重新检查课程、个人挡期、当天其它任务与可学习窗口（`slotConflictReason`）；③ **旧记录没有交换后快照时保守处理**：拒绝撤回并说明，不盲写旧快照。
  - `data/TaskSwapRepository.undoSwap` 按该判据执行；被拒绝时保留"swap-last"，用户稍后可以重试。
- 回归：`AuditFix20261102Round2Test.control_swapUndoAllowedWhenNothingChanged` / `regression_swapUndoMustNotOverrideLaterManualChange` / `regression_swapUndoMustNotCreateOverlapWithNewTask` / `swapUndoWithoutAfterSnapshotIsRejectedConservatively`；设备层 `AuditFix20261102Round2DeviceTest.swapUndoRefusesToOverrideLaterManualChange`。

### A23 [P2] 新学期仍受旧学期结束日期限制 —— 已修复（第一轮）
- 修改：`engine/SemesterSwitch.kt` 抽出 `academicCalendarAfterSwitch`；`data/SemesterSwitchRepository.kt` 切换时写回日历并随撤回还原。

### A24 [P2] 查看历史未完成任务仍可能自动计时并开启管控 —— 已修复（第一轮，设备待验）
- 修改：`ui/StudyViewModel.enterTaskForStudy(task, explicit=false)` 对非当天的任务不再自动计时/管控；`startTimer` 同步加 `explicit` 语义。

### A25 [P2] 续学卡把步骤位图当作完成数量 —— 已修复（第一轮）
- 修改：`engine/Resume.kt` 按位图找第一个未完成的步骤。

### A26 [P2] "只有15分钟"重复扣除已有任务预算 —— 已修复（第一轮）
- 修改：`engine/LearningFeatures.kt` 先选任务再算可用时间，推进已排任务时把它自己的分钟加回。

---

## AI、授权与恢复

### A27 [P1] 错题 AI 取消/进程结束后 RUNNING 可能无法恢复 —— 已修复（第一轮，设备待验）
- 修改：`engine/AiAnalysis.kt` 新增 `AiRequestMachine.cancel()`、`recoverAbandoned()` 与 `STALE_RUNNING_MS`；`ui/StudyViewModel.kt` 的取消分支改用 `NonCancellable+Dispatchers.IO` 落盘；启动时新增 `recoverAbandonedWrongAi()`。
- 第二轮复核：错题侧与聊天侧的恢复入口都在，未发现第二个"卡在进行中"的入口。

### A28 [P1] 恢复/删除后旧聊天缓存可复活并重新落盘 —— 已修复（第二轮）
- 复核：`confirmRestore` 只刷新普通 state，不清聊天缓存；`refreshChats` 把磁盘不存在的内存会话继续 keep，随后草稿保存可能把已删会话写回；另有"刷新读旧快照→删除完成→刷新回写"的竞态。
- 第二轮修改（`ui/StudyViewModel.kt` 引入**聊天代次**）：
  - `chatEpoch`（单调递增）、`chatDeleted`（删除墓碑）、`chatSessionEpoch`（每个会话的创建代次）。
  - `refreshChats()`：读盘前后都比对代次——期间发生恢复或删除就整轮丢弃（这一条同时堵住"刷新读旧快照→删除完成→刷新回写"）；合并时**已删除的会话有墓碑不再回来**，只保留"这一代之内新建"的会话（并发新建的合法会话不被整体覆盖抹掉）。
  - `deleteChat()`：留墓碑 + 递增代次，迟到的刷新、草稿落盘与 AI 回复都不能把它写回来。
  - `saveChatDraft()`：落盘前比代次并查墓碑；恢复前的草稿不会写回恢复后的会话。
  - `applyChatResult()` / `markChatCancelled()`：请求发起时记代次，写回前比对——恢复或删除期间到达的回复一律丢弃。
  - `confirmRestore()` 成功后调 `resetChatCacheAfterRestore()`：代次 +1、在飞请求与草稿任务取消、内存列表清空、墓碑清空（恢复后的库是唯一真源），再刷新一次。
- 回归：设备层 `AuditFix20261102Round2DeviceTest.deletedChatIsNotResurrectedByRefreshOrDraft`（删除后刷新不复活、草稿不写回、恢复后内存列表清空且旧草稿不落盘）。

### A29 [P1] 确认/取消竞态能覆盖已执行状态 —— 已修复（第一轮，设备待验）
- 修改：`data/AiActionRepository.cancelAiAction` 改为 `db.withTransaction` 内的读改写；新增 `data/AiActions.AiActionTerminal`。
- 第二轮复核：确认事务与取消读改写在同一事务内交错，未发现第二个"读旧快照整条覆盖"的入口。

### A30 [P1] 部分 AI 撤回会覆盖后来的手工编辑 —— 已修复（第二轮补真实设置口径）
- 第一轮改法给三处加了"当前值未变"判据，但复核发现**提醒分支只修了一半**：`undoAiAction` 的"当前值"读的是 `ai-reminder-*` 镜像，而镜像只有 AI 路径会写 —— 用户手动改真实设置不会更新镜像，于是"AI 改提醒 → 用户手改 → 撤回"仍会把用户的手改覆盖回旧值。另外 `timetable.add` 的撤回分支没有任何判据，AI 加课后用户改名再撤回，课程连同用户的修改被整条删掉。
- 第二轮修改：
  - `data/AiActionRepository.kt` 的提醒分支：判据的"当前值"改为**真实设置桥接**（`settings.reminderHour()` 等），没有桥接时才回落到镜像。
  - `timetable.add` 的撤回分支：先比较当前课程与 `after` 快照，改过就拒绝。
  - `data/AiUndoBasis.kt` 的 `undoUnchanged`：**缺 after 的旧记录改为保守策略**（拒绝撤回），不再放行；`canUndoAiAction` 的旧记录分支同步要求 after 非空（撤回依据分片齐备的记录不受影响）。
- 回归：`AuditFix20261102Round2Test.control_undoWithoutComparableSnapshotIsRefused`；第一轮 `AuditFix20261102RulesTest` 的 A30 例已按新口径更新（原先断言"缺 after 放行"）。

### A31 [P1] 普通文字轮的跨领域写入缺少执行层限制 —— 已修复（第二轮）
- 复核：`permitsMaterialWrite` 无材料时直接放行，领域判定整段不执行；领域与动作的映射只存在于这个函数内部，执行层拿不到"用户要求改哪个领域"。
- 第二轮修改：
  - `data/AiActions.kt` 新增 `object AiDomains`：领域关键词词表、**写工具的领域归属**（`writeDomainOf`）、用户原话点名的领域（`requestedDomains`）。
  - 新增 `AiAuthPolicy.permitsDomainWrite(call, auth)`：查询工具不受影响；用户**点名了领域**时，只能改这些领域；没点名时不新增限制（只读判定、对象限制、确认与撤回规则照旧）。
  - `data/AiActionRepository.kt` 的 `authorize` 增一道领域关卡，拒绝理由说清"用户点名的是什么、模型想改什么"。
  - 材料轮继续用更严的口径（同一条子句必须同时点名领域与动作），两轮口径共享同一份词表，不再各写一份。
- 回归：`AuditFix20261102Round2Test.regression_vocabOnlyRequestRejectsReminderUpdate`（"只改生词释义"时合法格式的 reminders.update 被拒、同领域写入照常）/ `control_multiDomainRequestAllowsBothDomains` / `control_requestWithoutNamedDomainKeepsOldRules` / `control_queryToolsAreNotDomainBlocked`；设备层 `AuditFix20261102Round2DeviceTest.vocabOnlyRequestRejectsReminderUpdateAtExecutionLayer`（假模型 + 真实执行层：拒绝原因必须是授权层，明确授权时同一调用要放行）。

### A32 [P1] 聊天坏描述没有被完整备份规则拒绝 —— 已修复（第一轮，规则层）
- 修改：`data/BackupRules.validate` 增聊天行校验。第二轮复核：导出/恢复链路不变，规则层仍能挡住损坏备份。

### A33 [P2] 聊天撤回提醒没有调用真实设置桥接 —— 已修复（第一轮，设备待验）
- 修改：`data/AiActionRepository.undoLast` 增 `settings` 参数并透传。第二轮复核：撤回入口与 A30 的提醒分支是同一条真实桥接路径。

### A34 [P2] 多轮 AI 仅保存最后一轮用量 —— 已修复（第一轮）
- 修改：`data/AiClient.kt` 新增 `totalUsage(rounds)`；`ui/StudyViewModel` 累计每一轮。

### A35 [P2] AI 隐私说明未覆盖工具查询后的自动回传 —— 已修复（第一轮，文案）
- 修改：`ui/AiSettingsScreen.kt` 的隐私说明改为覆盖真实行为。

### A36 [P2] AI 反馈与正在编辑的内容版本绑定不足 —— 已修复（第二轮补落库版本保护）
- 第一轮改法只做了"请求快照"（回调不读当前编辑框），**复核发现落库层仍缺版本保护**：`ExplanationRecord` 没有题干指纹/修订号，`saveExplanation` 不校验对象存在性与版本，迟到反馈照样落库并当成"上次讲题"；错题被删后还会留下孤儿记录。另外上一轮声称的"同一口径"不成立：`updateWrongMeta` 不清旧分析字段，`confirmWrongClassification` 不清 `aiAnswer`。
- 第二轮修改：
  - `engine/Explain.kt` 的 `ExplanationRecord` 增 `statementFingerprint` 与 `revision`（旧记录缺这两个字段，按"旧版本"处理）。
  - `data/ExplanationRepository.kt` 的 `saveExplanation` 增 `fingerprint` 参数：错题已不在 → 不写孤儿记录；指纹对不上（题干或配图改过）→ 拒绝落库并说明；记录里带上当前指纹与 `aiRevision`。
  - `ui/ExplainDialog.kt` 在发起请求时算指纹并随回调传递；`ui/StudyViewModel.saveExplanation` 透传。
  - `data/WrongBankRepository.confirmWrongClassification` 改题干时一并作废 `aiAnswer`（原来只清一部分分析字段）。
- 回归：设备层 `AuditFix20261102Round2DeviceTest.lateExplainFeedbackIsRejectedAfterStatementChanged`（改题干后迟到反馈被拒且不落库、指纹对上时正常写入、对象删除后不留孤儿记录）；JVM 层 `AuditFix20261102Round2Test.control_explanationRecordCarriesStatementVersion`。

---

## 资料、导出与交互

### A37 [P2] 周建议与确认后的执行动作脱节 —— 已修复（第一轮，文案口径）
- 修改：`engine/TimeCalibration.weeklySuggestion` 的可选动作统一为唯一真实动作——"按当天真实空档重排未开始的任务"，并写明不改任务时长、不保证错题或基础排在前面。未实现"上调 10 分钟"本身，理由保留在条目里。

### A38 [P2] 长文字资料保存会静默截断 —— 已修复（第一轮）
- 修改：`data/TextMaterial.kt` 超限时**明确拒绝**并提示，不静默丢掉后半段。

### A39 [P1] 全部文字/OCR 资料挤在一个 JSON 数据库行 —— 已修复（第二轮补迁移时机）
- 第一轮改法改成每份一行，但**复核发现迁移时机仍有同类遗漏**：迁移只在"首次写入"时触发，而那次迁移本身**先要读那一行**；旧行大到 CursorWindow 装不下时，读取先炸（历史上同表同因见 `requirements/acceptance-2.0.4-deep.md`），迁移永远执行不到。另外新旧行同 id 时读的是旧聚合行，迁移还会用旧内容覆盖新分行。
- 第二轮修改：
  - `data/Repository.kt` 增 `migrateOversizedTextMaterials()`：**启动期**在 `initialize()` 里、任何受限整行读取之前执行。顺序与聊天行一致：先用 SQL 取长度（只读长度不读内容），只对"大到整行读不动"的行动手；内容用分片读出；写入顺序是"先写每份一行、最后才删旧聚合行"，任何一步中断都只留下"新行已写、旧整段仍在"的可重试状态；重复执行幂等。
  - `data/TextMaterial.kt` 的 `textMaterials()` 合并改为**分行优先**（同 id 时分行是后来写的）；写入时的拆行迁移不再用旧聚合内容覆盖已写好的新行。
  - `TextMaterialLimits.LEGACY_ROW_CHARS = 300_000` 作为触发阈值。
- 边界：单份资料一行仍可达 600–800KB（超聊天行 512KB 护栏），本轮未加资料行的写前字节上限；备份 `data.json` 的 32MiB 上限不因分行而放宽。

### A40 [P1] PDF 删除的文件操作不随数据库事务回滚 —— 已修复（第二轮）
- 复核：`data/PdfMaterial.kt` 的 `deletePdfMaterial` 整体在一个 `db.withTransaction` 内，顺序是"改记录 → 删物理文件 → 写操作日志"；`File.delete()` 不可回滚，`runCatching` 还吞掉了删除失败；`appendOperation` 写失败或协程被取消都会让事务回滚，记录恢复而文件已删。
- 第二轮修改（**先提交事务、再删文件**，并留待删清单重试）：
  - 事务内只做三件事：移除记录、写 `pdf-pending-delete` 待删清单、写操作日志，一起提交。
  - 事务**提交之后**才删物理文件——这时数据库已经不引用它，删了不会留下悬空引用。
  - 文件删不掉（被占用等）就留在待删清单里，下次启动 `retryPendingPdfDeletes()` 重试；删成功再从清单里去掉（幂等）。
  - 待删清单带 id 与文件名，备份/恢复一起走；重试时跳过**仍被数据库引用**的文件，不会误删同名新资料。
- 回归：设备层 `AuditFix20261102Round2DeviceTest.pdfDeleteKeepsFileWhenDeleteFailsAndRetriesLater`（用同名非空目录制造"删不掉"，验证清单保留、障碍移除后重试删干净）与 `pdfDeleteCancelledKeepsReferencedFile`（取消删除时"记录还在就必须有原件"）。

### A41 [P2] 小测错题打印直接输出内部 JSON —— 已修复（第一轮）
- 修改：`engine/PrintSheet.kt` 解析快照，题面按 A./B./C./D. 展开选项，答案页输出"正确答案：…（选项内容）+ 解析"。第二轮复核：新增的用户订正独立保存后，打印答案区改为"有用户订正就用用户订正，没有才回落到快照的正确答案+解析"。

### A42 [P2] 长题干/长解析打印未按实际文本高度分页 —— 已修复（第二轮）
- 复核：`data/PrintPdf.kt` 只按 60/70 的固定预估高度决定换页，`draw` 用完整 `StaticLayout` 直接画，长题干与长解析会被画到页外裁切；图片路径一直用真实高度换页。
- 第二轮修改：
  - `engine/PrintSheet.kt` 新增纯函数 `planTextPages(lineTops, lineBottoms, firstCapacity, nextCapacity)`：按**真实行高**把文本切成若干页，每页给出要画的行区间与占用高度；一行都放不下时整行落到下一页，单行高于整页也照样画，不静默丢内容。
  - `data/PrintPdf.kt` 的 `draw` 改为按该切分逐页绘制：整段 `StaticLayout` 用 `clipRect` 裁到本页的行区间后绘制，页码画在页眉、页脚下沿留白。
  - 去掉两处固定预估换页（题头 60pt、答案 70pt），改由真实行高决定。
- 回归：JVM 层 `AuditFix20261102Round2Test.regression_longTextSplitsAcrossPagesWithoutLosingLines` / `control_paginationKeepsEveryLineExactlyOnce` / `regression_singleOversizedLineIsStillDrawn`；设备层 `AuditFix20261102Round2DeviceTest.longStatementPrintsAcrossPagesWithoutClipping`（真实生成 PDF → `PdfRenderer` 渲染**每一页** → 断言每页非空白、每页页脚下沿留白区无内容）。

---

## 验证/体验缺口（V01–V08）

| 编号 | 状态 | 处理 |
|---|---|---|
| V01 真机与长期使用 | 未验 | 本轮无真机、无厂商后台策略、无连续多日计时/提醒、无低电量/重启/权限撤销端到端验收。模拟器与 JVM 结果不扩大为上述结论。 |
| V02 真实 AI/OCR | 未验 | 未用真实教材、手写公式、课表测识别准确率、取消后服务端状态与费用；未发生真实模型调用与费用。A31 的授权边界用**假模型 + 真实执行层**验证，不能当成真实模型行为结论。 |
| V03 真实任务覆盖 | 未验 | 沿用审计结论：历史固定七天合成样本 36/42 份有效小测、6 项缺卷；不代表当前用户档案覆盖率。 |
| V04 学科内容 | 部分 | A14 的解析错误与 2 对重复题干已修并复跑内容审计（0 重复）；**全库学科审定、教材版本与定位核实仍未做**。 |
| V05 无障碍 | 未验 | 完整 TalkBack 朗读、焦点顺序、读题作答与恢复流程未实测。 |
| V06 大档案性能 | 未验 | A39 的迁移时机已修（启动期、分片读、幂等），但**分位耗时与内存未测量**；备份 `data.json` 32MiB 上限未放宽。 |
| V07 设备外保护 | 不适用（产品改进） | 已有校验、安全副本与手动 ZIP；设备外新副本依赖用户主动导出，ZIP 为普通未加密包。可选加密与便捷设备外备份是产品改进，不是"没有备份"。**本轮未实施**。 |
| V08 使用与学习收益 | 未验 | 复习优先级、纯随机模式、真实使用负担与跨日迁移表现仍需真实使用观察。 |

---

## 本轮未跑 / 未验的项目（不声称通过）

- **lint**：第二轮已跑（结果见 handoff.md）；第一轮未跑。
- **候选 APK**：第二轮已构建（来源提交、摘要、签名见 handoff.md）；第一轮未构建。
- **设备回归**：第二轮在专用模拟器（API33 / API36）上跑；真机未跑。
- **真机、真实 AI/OCR、真实用户档案、七天观察、性能分位**：未做。
- **Git 备份**：见 `handoff.md` 的分支/SHA 记录；Git 备份不等于已测试交付，更不等于已发布。
