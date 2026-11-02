# 审计轮逐项闭环（2026-11-02）

审计输入：`build/audit-20261102/审计问题清单.txt`（42 组实现问题 A01–A42，8 组验证/体验缺口 V01–V08）。
审计基线：`1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`；本轮分支 `task/audit-fix-20261102`。

本文件分两段：**第一轮**（2026-11-02 上午，基线 `953ff1a`）、**第二轮**（同日续修与补验）与
**第三轮**（同日尾项修复与证据收口：真实调用链修复、容量契约、设备证据与覆盖升级证据链）。
每条都写清改前现象、改了什么、证据在哪、以及哪些仍属未验。

## 证据口径

| 证据 | 位置 | 数字 |
|---|---|---|
| 第一轮改前基线全量 JVM | `build/audit-fix-20261102/before-full-xml/` | 108 类 / 828 例 / 通过 828 / 失败 0 / 跳过 0 / 遗漏 0 |
| 第一轮收口全量 JVM | `app/build/test-results/testDebugUnitTest/`（第一轮跑完时） | 110 类 / 871 例 / 通过 871 / 失败 0 / 跳过 0 / 遗漏 0 |
| **第二轮收口全量 JVM** | `app/build/test-results/testDebugUnitTest/` | 111 类 / 897 例 / 通过 897 / 失败 0 / 错误 0 / 跳过 0 / 遗漏 0 |
| **第三轮收口全量 JVM** | `app/build/test-results/testDebugUnitTest/` | **113 类 / 920 例 / 通过 920 / 失败 0 / 错误 0 / 跳过 0 / 遗漏 0** |
| **第四轮收口全量 JVM** | `app/build/test-results/testDebugUnitTest/` | **114 类 / 924 例 / 通过 924 / 失败 0 / 错误 0 / 跳过 0 / 遗漏 0** |
| 第二轮新增规则回归 | `app/src/test/.../AuditFix20261102Round2Test.kt` | 26 例（纯函数与规则层） |
| **第三轮新增规则回归** | `app/src/test/.../AuditFix20261102Round3Test.kt` | **16 例**（A18 真实调用链，含 6 例改前必须失败的反例） |
| **第三轮新增容量契约** | `app/src/test/.../A39CapacityContractTest.kt` | **7 例**（资料序列化字节与备份上限的算术自洽） |
| **第四轮新增规则回归** | `app/src/test/.../AuditFix20261102Round4Test.kt` | **4 例**（A17 交接轮次判据、旧登记不得早退、槽位交替、去重判据不变） |
| 第二轮新增设备回归 | `app/src/androidTest/.../AuditFix20261102Round2DeviceTest.kt` | 8 例（Room / WorkManager / 真实 PDF 渲染 / 聊天内存态） |
| **第三轮新增设备回归** | `app/src/androidTest/.../AuditFix20261102Round3ExamWeekDeviceTest.kt`、`A39MaterialCapacityDeviceTest.kt` | **3 + 4 例**（真实 Room 排程读回 / 资料迁移与往返） |
| **第四轮新增设备回归** | `app/src/androidTest/.../AuditFix20261102Round4ReminderQueueDeviceTest.kt` | **1 例**（并发重建后队列只有一份、worker 正常结束、登记与轮次一致） |
| **第三轮覆盖升级证据链** | `build/audit-fix-20261102/device-streams/upgrade-*.txt` | 旧包播种 → 覆盖安装候选 → 逐项读回，两台模拟器各 2/2 通过 |
| **第四轮 A17 根因与改前/改后证据** | `build/audit-fix-20261102/round4/` | 改前：API36 队列丢失 + API33 worker 被自取消；改后：两台 22/22、API36 8 轮并发环 0 失败、覆盖升级两台 11/11 |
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

### A17 [P1] 课表提醒队列重建与去重状态可能脱节 —— 已修复（第四轮闭环：Android 16 上转绿）
- 复核（第三轮留下的问题）：启动 `schedule` 用 REPLACE 取消原未来任务；即时 worker 算出相同 nextAt 时 `scheduleAt` 因字符串相等直接 return，新未来任务没被创建；改提醒小时只重建普通提醒；恢复备份的 `resyncSchedules` 未重建课表提醒。
- 第二轮修改：
  - **去重键改成"已排且仍有效"**：`engine/ReminderPolicy.kt` 新增 `scheduleReminderAlreadyScheduled(registeredAt, registeredToken, currentToken, at)`——时刻相同**且**登记属于当前这一轮排队才早退。`ui/ScheduleAwareReminderWorker.kt` 的偏好里新增 `queueToken`/`nextToken`：`schedule()` 换轮次时清掉登记，`scheduleAt()` 先判据再排队、排队成功后才写登记。
  - **改小时也重建课表队列**：`ui/StudyViewModel.kt` 新增 `rebuildReminderQueues()`，提醒小时或开关变化后按最终偏好重建**两个**队列；AI 桥接的顺序也改成先落小时再落课表开关。
  - **恢复备份也重建**：`data/BackupManager.kt` 的 `resyncSchedules` 增 `ScheduleAwareReminderWorker.schedule(...)`。
  - **启动路径**：`ui/StudyViewModel.kt` 的 `openLibrary` 无论开关都走一次 `schedule`，关闭时把上一轮排队与登记一起清掉。
- **第四轮复核：真因不是"REPLACE 取消自己"这一个，而是两件事叠在一起**（原始证据在 `build/audit-fix-20261102/round4/`）：
  1. **worker 与它排下的"下一次提醒"共用同一个 unique work 身份**，而 WorkManager 的官方语义是
     `ExistingWorkPolicy.REPLACE` 会**取消并删除**同名未完成的工作（正在执行的 worker 自己也不例外）。
     设备 logcat 实证：改前 worker 每次交接都被自己的 enqueue 取消
     （`CancelWorkRunnable.forNameInline` ← `EnqueueRunnable.enqueueWorkWithPrerequisites`），
     worker 永远报不出 SUCCESS —— "交接"这一步把自己杀了。
  2. **去重登记会活过它所描述的那份任务**：改前 worker 在交接时读的是**当时的**排队轮次，
     而 `enqueueUniqueWork` 是异步的，**重建（启动/改小时/开关/AI 设置/恢复备份）与交接会交错**：
     重建先换轮次并取消旧任务，旧 worker 随后读到新轮次、给那份**已经被取消掉**的任务写下"已排"登记；
     下一轮看到这个登记就早退，**当天的课表提醒再也不会排上** —— 队列里 0 个待执行任务。
- 第四轮修改（`ui/ScheduleAwareReminderWorker.kt`、`engine/ReminderPolicy.kt`）：
  - **两个槽位交替**：`schedule-aware-reminder` 与 `schedule-aware-reminder-next`。
    worker 永远把"下一次提醒"挂到**另一个**槽位（`otherReminderSlot`），REPLACE 只作用在空闲的那个槽位上，
    取消不到正在执行的 worker 自己；任何时刻只有一个槽位挂着待执行的提醒，槽位交替推进。
  - **排队轮次在入队时写进 inputData**：worker 交接前用 `reminderHandoffAllowed(workerRound, currentRound)` 核对，
    这一轮被重建作废就**直接退出**（由重建排的那一份负责排下一次），旧 worker 不再写登记、也不会多排一份未来提醒。
  - **登记写的是 worker 自己那一轮的轮次**：旧轮次的登记永远不可能让新一轮早退。
  - **队列的读改写串行化**（`queueLock`）：重建与交接不会交错出"刚取消又被写回登记"。
  - **重建要清掉另一个槽位**：改前只 REPLACE 一个身份，另一个身份里的待执行提醒会留下 → 会产生两份未来提醒；现在两个槽位一起清。
  - **提醒小时不再靠猜**：`schedule(context, enabled, hour)` 的 `hour` 以前是**死参数**（worker 自己从 DataStore 读），
    现在写进 inputData，worker 用入队时那一轮的小时；DataStore 仍作为没有 inputData 时的兜底（覆盖升级路径）。
  - 队列里所有工作统一打 tag `yanxu-schedule-reminder`，便于整体读回真实队列状态。
- 回归：
  - 规则层 `app/src/test/.../AuditFix20261102Round4Test.kt`（4 例）：交接轮次判据、旧 worker 不得写"已排"登记、槽位交替、原有去重判据不变。
  - 设备层 `AuditFix20261102Round2DeviceTest.scheduleReminderQueueSurvivesRebuildAndDedup`（原用例加严）：
    除"重建后只能有一个待执行任务"外，新增 **"跑过的 worker 必须正常结束（SUCCEEDED），不能被自己的交接取消掉"**
    与 **"去重登记的轮次必须等于当前排队轮次"** 两条断言。用例只引用改前就存在的公开符号，
    所以**同一份测试包**既能跑改后的候选，也能装到改前的包上取"改前失败"证据。
  - 设备层 `AuditFix20261102Round4ReminderQueueDeviceTest.reminderQueueSurvivesConcurrentRebuild`（1 例）：连续 5 次重建（并发重建）后队列里仍只有一份待执行提醒、worker 正常结束、登记与当前轮次一致；关闭后不残留、也不留"已排"的假登记。
- 改前/改后（同一份测试包、同一台设备）：
  - **改前 + API36**：`重建后只能有一个待执行的课表提醒任务 expected:<1> but was:<0>`（`round4/before-fix-api36-a17.txt`）。
  - **改前 + API33**：队列条数断言通过，但 **"跑过的 worker 必须正常结束"失败**（`round4/before-fix-api33-a17.txt`）——
    即 API33 上丢的是"worker 被自己取消"，不是队列条数；这条正是原来被当成"已通过"的部分。
  - **改后**：API33 / API36 各 6 个测试类 / 22 例全过；API36 上"连续 8 轮不清数据连跑"复现环 **0 失败**（改前同环 8 轮里失败 3 轮）。
- 边界：**A17 在 Android 16 模拟器上闭环**。仍未验：真机与 OEM 的后台策略/权限弹窗、跨天真实到点投递、
  厂商省电策略下的实际送达时间、长期多日的提醒连续性（见 V01/V08）。


### A18 [P1] 考试/实习周减量模式未接入活动排程 —— 部分修复（第三轮补齐三处真实调用链）
- 第一轮改法把系数乘在**当天总目标**上，复核已指出偏差："合同写的是期间调低**新学**目标，复习、错题和已保留任务不动；本轮在当天总量层打折，未在份额层把复习与新学分开，复习块可能被一并压缩。"
- 第二轮修改（改到份额层）：
  - `engine/IntensiveSchedule.kt` 的 `targetMinutes` **不再**乘考试周系数（假期每日上限仍是当天硬上限）。
  - 新增 `Allocation.withExamFactor(factor, protectedTracks)`：受保护的支（复习/巩固/错题）份额**不打折**，其余新学份额按系数缩减，英语保底不低于 30 分钟。
  - `engine/FoundationHorizon.kt`（全程）在 `reviewTracks` 已知后套用该份额口径；`engine/GentlePlanner.kt`（近程）把"基础小节都做完、今天只做复习/巩固"的支列为受保护。
  - `engine/LiveSchedule.kt`（实时顺延）：预算按考试周缩减，但**复习/错题类任务用不减量的预算**，不让它们因为减量被挤到别的日子。
  - 逐步恢复沿用 `engine/ExamWeek.kt` 的 0.35 → 0.6 → 0.8 → 1.0；顺带把 `examAdjustedMinutes` 的截断改成四舍五入（0.35 在二进制里是 0.34999999999999997…，180×0.35 直接 toInt() 会少一分钟）。
- **第三轮复核：三处仍然是静态断接**（这一轮用真实调用链反例钉死，不是靠读代码）：
  1. **全程生成（FoundationHorizon）**：第一次分配用了系数，但"余量二次分配"重新拿**全部剩余分钟**分一遍 —— 减掉的新学被自己填回去。
  2. **近程生成（GentlePlanner）**：只保护"基础剩余量为 0"的整条支；**混合支**（支里还有新学、同时有到期复习/错题）整支打折，支里的复习被一起压缩。实测：线性代数支的到期复习在考试周**整条消失**（0 条）。
  3. **实时顺延（LiveSchedule）**：只有 `kind == "复习"` 用不减量的预算，"二轮巩固"等实际复习类任务仍进减量预算；已排分钟也未按任务性质分开记账。
- 第三轮修改：
  - **新增 `engine/ExamLoadPolicy.kt`（唯一分类口径）**：先判**任务性质**（复习/回顾/二轮/二轮巩固/巩固/错题 = 复习族；基础/基础续/理解/例题/练习/补基础 = 新学族），再判**这条任务是不是已经在做或被保留**（已有作答/计时、挂着未订正错题、用户手工建的、用户手动安排的保留时段）。分不出来的类型按"不动"处理。
  - **全程生成**：新增**当天新学总额度**（正常日等于当天剩余容量，任何路径都碰不到它；考试周按系数缩减），每一份新学分钟都要从这一份额度里扣 —— 追加、补位、兜底都绕不过它；余量二次分配只用**当天分配里还没用完的份额**，不再拿全部剩余容量重分一遍。英语不计入这一份（每天 ≥30 分钟是产品底线，英语保底已在份额层钉住）。
  - **近程生成**：`Allocation.withExamFactor` 增加**支内保留额度** —— 混合支里"到期复习/错题要占的那一份"不打折，其余新学部分才缩减；考试周期间每一支的份额上限钉死在它减量后的份额上，"内容已排完的支剩下的份额"不再平摊给新学支。
  - **实时顺延**：按统一分类取不减量预算；当天已排分钟按**新学/复习分开记账**，复习块不再消费新学被减掉的那份额度。
- 回归（`app/src/test/java/cn/yanxu/study/engine/AuditFix20261102Round3Test.kt`，16 例）：覆盖**近程生成 / 全程生成 / 实时顺延**三条路径 × **数学日 / 408 日 / 周末拓展日**三种日型 × 纯新学、纯复习、混合新学与复习、二轮巩固、已有学习记录与手动时段、余量回填、恢复期、假期上限叠加等场景；断言任务身份（id）、类型（kind）、分钟数与时段（assignment 起止）。
- **反向自测（改前必须失败）**：把三处修复临时退回后，15 例里 **6 例失败**，都是真实生产路径反例：
  - `regression_nearTermMixedBranchKeepsItsDueReviewWhileNewLearningIsReduced`："考试周到期复习不能被打没（改前这里是 0 条）" expected 1 but was 0；
  - `regression_horizonNewLearningStaysUnderTheExamWeekAllowance`："2026-10-20 新学 220 分钟不得超过额度 151"；
  - `regression_horizonSecondDistributionDoesNotRefillTheReducedNewLearning`："考试周区间的新学总量必须少于正常日：3824 vs 3756"；
  - `regression_liveReflowKeepsConsolidationOnAReducedDay`："二轮巩固不减量，必须留在当天" expected 2026-10-19 but was 2026-10-21；
  - `regression_liveReflowKeepsTaskWithOpenWrongQuestionOnAReducedDay`（同上）；
  - `regression_liveReflowKeepsTaskWithLearningRecordAndManualSlot`："已有计时记录的任务不减量" expected 2026-10-19 but was 2026-10-20。
- 设备层（`app/src/androidTest/java/cn/yanxu/study/AuditFix20261102Round3ExamWeekDeviceTest.kt`，3 例）：在**候选 Release 包**上走真实数据库 —— 生成 → 落库 → 从 Room 读回 → 逐项核对身份/类型/分钟/时段，并核对减量后的新学额度与实时顺延的复习保护。
  - 结果：API33 **3/3 通过**、API36 **3/3 通过**；整轮设备回归 API33 **21/21**、API36 **20/21**（失败的那条是 A17，见上）。
- 边界：**仍是部分修复**。本轮闭环的是"排程引擎的份额口径"这一层；真机上的减量体感、连续多日的考试周实际排程、以及减量对用户负担的影响仍未验（V01、V08）。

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

### A39 [P1] 全部文字/OCR 资料挤在一个 JSON 数据库行 —— 部分修复（第三轮补容量契约）
- 第一轮改法改成每份一行，但**复核发现迁移时机仍有同类遗漏**：迁移只在"首次写入"时触发，而那次迁移本身**先要读那一行**；旧行大到 CursorWindow 装不下时，读取先炸（历史上同表同因见 `requirements/acceptance-2.0.4-deep.md`），迁移永远执行不到。另外新旧行同 id 时读的是旧聚合行，迁移还会用旧内容覆盖新分行。
- 第二轮修改：
  - `data/Repository.kt` 增 `migrateOversizedTextMaterials()`：**启动期**在 `initialize()` 里、任何受限整行读取之前执行。顺序与聊天行一致：先用 SQL 取长度（只读长度不读内容），只对"大到整行读不动"的行动手；内容用分片读出；写入顺序是"先写每份一行、最后才删旧聚合行"，任何一步中断都只留下"新行已写、旧整段仍在"的可重试状态；重复执行幂等。
  - `data/TextMaterial.kt` 的 `textMaterials()` 合并改为**分行优先**（同 id 时分行是后来写的）；写入时的拆行迁移不再用旧聚合内容覆盖已写好的新行。
  - `TextMaterialLimits.LEGACY_ROW_CHARS = 300_000` 作为触发阈值。
- **第三轮复核：迁移机制本身没问题，缺的是"允许保存多少资料"的容量契约**，而且现状与备份上限不自洽：
  - 资料正文全部进备份的 `data.json`，而 `data.json` 的单项上限是 `BackupLimits.MAX_METADATA_BYTES` = 32MiB；
  - 改前的额度是"500 份 × 每份 20 万字"，**实测**最坏可达 500 × 1.2MB ≈ 572MiB，**远超 32MiB 的 data.json 上限与 512MiB 的备份总量上限** —— 合法档案存得进去、备份不出去；
  - 实测 20 份 × 20 万汉字的资料片段已是 11MiB，500 份 ≈ 286MiB；一次性构造 500 份会直接 `OutOfMemoryError`（导出时的内存边界）。
- 第三轮修改（**明确的容量方案**，不是放宽上限）：
  - `TextMaterialLimits.MAX_RECORD_BYTES = 1.25MiB`（1,310,720 字节）：单份资料的序列化字节上限。取值来自**实测**而不是照搬聊天的 512KB 护栏（资料的正文上限是 20 万字，聊天是 1.2 万字，量级不同）：20 万字的最坏样本是 1,200,105 字节（控制字符与 `<>&='` 被转义成 6 字节的 `\u00XX`），上限取在它之上、且远小于 CursorWindow 的 2MiB —— 单行一定读得动。
  - `TextMaterialLimits.MAX_TOTAL_BYTES = 16MiB`：全部资料的序列化字节总量上限。取 `data.json` 上限的一半，另一半留给任务、聊天、错题、课表等其它元数据 —— **允许保存的资料总量与备份上限因此自洽**：合法档案的 `data.json` 一定放得进备份。
  - `StudySnapshot.textMaterialBytes()`：量的是 `versions` 里那一行的**真实存储字节**（旧聚合行一并计入），不是按字符数估。
  - 保存路径按上面两条明确拒绝，**不截断正文、不丢附件、不动已有资料**；用户可见的份数上限（500）与字符上限（20 万字）**不变**。
  - 字符上限内的**任何**合法样本都保证放得下单份字节上限（与 `ChatCapacityTest` 的口径一致，不靠挑样本规避）。
- 回归：`app/src/test/java/cn/yanxu/study/data/A39CapacityContractTest.kt`（7 例，钉住实测字节数、样本保证、与备份上限的算术关系）；房间级证据 `app/src/androidTest/java/cn/yanxu/study/A39MaterialCapacityDeviceTest.kt`（4 例：超大旧聚合行的启动期迁移逐字节一致、中断重试且同行优先、导出/预览/恢复往返、总额度在真实保存路径上生效）。
- 边界：**仍是部分修复**。本轮补的是"资料总量与备份上限自洽"这一层；资料搜索与 OCR 的**分位耗时与内存**仍未测（V06），大量资料下的启动迁移耗时也未测。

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
| V01 真机与长期使用 | 未验 | 本轮无真机、无厂商后台策略、无连续多日计时/提醒、无低电量/重启/权限撤销端到端验收。**Android 16 模拟器（API36，AVD `yanxu-parallel-core-20261031-api36`）已跑本轮所列用例**，所以未验的是**真机与 OEM 行为**（厂商后台杀进程、系统级权限弹窗、厂商 ROM 的省电策略、多设备同步），不是"Android 16 未验"。模拟器与 JVM 结果不扩大为上述结论。 |
| V02 真实 AI/OCR | 未验 | 未用真实教材、手写公式、课表测识别准确率、取消后服务端状态与费用；未发生真实模型调用与费用。A31 的授权边界用**假模型 + 真实执行层**验证，不能当成真实模型行为结论。 |
| V03 真实任务覆盖 | 未验 | 沿用审计结论：历史固定七天合成样本 36/42 份有效小测、6 项缺卷；不代表当前用户档案覆盖率。 |
| V04 学科内容 | 部分 | A14 的解析错误与 2 对重复题干已修并复跑内容审计（0 重复）；**全库学科审定、教材版本与定位核实仍未做**。 |
| V05 无障碍 | 未验 | 完整 TalkBack 朗读、焦点顺序、读题作答与恢复流程未实测。 |
| V06 大档案性能 | 未验 | A39 本轮补的是**容量契约**（实测字节数、单份/总量上限、与备份 32MiB 上限的算术自洽），不是性能：**分位耗时与内存仍未测**，只测出"一次性构造 500 份最大资料会 OutOfMemoryError"这一条边界。资料搜索、OCR 命中耗时、启动迁移耗时都未测。 |
| V07 设备外保护 | 不适用（产品改进） | 已有校验、安全副本与手动 ZIP；设备外新副本依赖用户主动导出，ZIP 为普通未加密包。可选加密与便捷设备外备份是产品改进，不是"没有备份"。**本轮未实施**。 |
| V08 使用与学习收益 | 未验 | 复习优先级、纯随机模式、真实使用负担与跨日迁移表现仍需真实使用观察。A18 减量在真机上对**用户负担**的影响也未观察。 |

## 工具问题与 App 缺陷的区分（第三轮）

本轮有几处"看起来像 App 有问题、其实是验收工具的问题"，必须分开记，否则会把工具缺陷算到产品头上（或反过来）。

| 现象 | 归属 | 证据与处理 |
|---|---|---|
| 打印 PDF 的"裁切"误判：`PdfRenderer` 渲染到 ARGB 位图上，**未绘制处是透明不是白色**，用"亮度 < 600"判"有墨"会把整页空白算成有墨 | **验收工具问题**（不是 App 缺陷） | 判据改成先看 `alpha > 32` 再看亮度（`AuditFix20261102Round2DeviceTest` 的 A42 用例已按此写）。App 的分页与绘制逻辑本身没有被改。 |
| 设备日志落进 NTFS 命名数据流（文件名带 `:`） | **验收工具问题** | `run_device_tests.py` 原来把 `127.0.0.1:5795` 直接拼进文件名 → `device-127.0.0.1:5795-X.txt` 变成 `device-127.0.0.1` 的命名流。已统一清洗成 `127.0.0.1_5795`；既有 12 条命名流已按字节数与 SHA-256 核对无损提取到 `build/audit-fix-20261102/device-streams/`，**原件保留**。 |
| Gradle 增量构建在本机会漏改动：`compileReleaseKotlin` 已重编，`dexBuilderRelease`/`assembleReleaseAndroidTest` 却仍报 `UP-TO-DATE`，产出**不含最新改动的 APK** | **构建工具问题**（不是 App 缺陷） | 本轮实测两次。处理：交付前**必须核对 APK 的 SHA-256 与构建时间**；必要时用 `--rerun-tasks` 强制重建。本轮候选包 `6cf9aad6…` 就是这样强制重建出来的。 |
| 设备夹具里残留的"考试周"记录让"正常日"也按减量排 | **验收夹具问题** | 数据库是共用的，上一轮留下的 `exam-week-mode` 记录让两次生成都是减量后的计划，看起来像"减量没生效"。设备用例改为：生成正常日之前先删该记录。 |
| 混合支的到期复习在考试周**整条消失** | **App 缺陷**（已修） | 见 A18：`protectedTracks` 判据与混合支整支打折。 |
| 受保护支判据绕道"剩余分钟 ≤ 0" | **口径澄清**（不是缺陷） | 改成直接看"没有待排的新内容单元"。两者在当前估算口径下等价（估算最小为 1），改后不依赖工作量估算、更贴近意图。设备上"考试周与正常日排出同样计划"的真因是**数据库残留的考试周记录**（夹具问题，见上一行），不是这条判据。 |
| 资料总量与备份上限不自洽（合法档案备份不出去） | **App 缺陷**（已修） | 见 A39：实测 500 份 × 20 万字最坏 ≈ 572MiB，超过 32MiB 的 `data.json` 上限。 |
| 课表提醒 worker 在交接时被自己的 enqueue 取消（`CancelWorkRunnable.forNameInline` ← `EnqueueRunnable`） | **App 缺陷**（已修） | 见 A17：worker 与"下一次提醒"共用同一个 unique work 身份，而 `ExistingWorkPolicy.REPLACE` 的官方语义是取消并删除同名未完成的工作（含正在执行的自己）。改前 worker 永远报不出 SUCCESS。 |
| 去重登记"已排"指向一份**已经被重建取消掉**的任务，下一轮据此早退 → 队列空、当天提醒静默丢失 | **App 缺陷**（已修） | 见 A17：`enqueueUniqueWork` 异步，重建与交接交错；worker 交接时读的是"当时的"轮次。改后轮次在入队时写进 inputData，交接前核对。 |
| A17 在 API33 上"通过"、API36 上失败，看起来像平台差异 | **不是平台差异，是断言覆盖不足** | 同一份测试包装到改前的包上：API33 队列条数断言通过但"worker 必须正常结束"失败，API36 连队列条数都失败 —— 两个 API 各有一半问题，之前只看到其中一半。 |

---

## 本轮未跑 / 未验的项目（不声称通过）

- **lint**：第二轮已跑（结果见 handoff.md）；第一轮未跑。
- **候选 APK**：第二轮已构建（来源提交、摘要、签名见 handoff.md）；第一轮未构建。
- **设备回归**：第二轮在专用模拟器（API33 / API36）上跑；真机未跑。
- **真机、真实 AI/OCR、真实用户档案、七天观察、性能分位**：未做。
- **Git 备份**：见 `handoff.md` 的分支/SHA 记录；Git 备份不等于已测试交付，更不等于已发布。
