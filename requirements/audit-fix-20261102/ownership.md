# 本轮协作归属：audit-fix-20261102（第二轮续修与补验 → 第三轮尾项修复与证据收口）

分支 `task/audit-fix-20261102`，第一轮基线 `1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`（审计轮基线），
第一轮收口 `953ff1a08b8045f5b42d84cb0743077611f57f7e`，
第二轮收口 `85a9e28f58040eb5859e46e61952620d649e4da0`，第二轮推送收口 `cbde65253bf3d56e8a30f25f6f479b379054b352`。
父会话（唯一提交/构建/设备操作方）：mavis 根会话 `mvs_2b46a7e03ea14e3080d6886d770b46df`（第三轮接续）。

## 路径归属（第三轮：尾项修复与证据收口）

| 路径 / 目录 | 负责线 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/ExamLoadPolicy.kt` | 主会话 | 第三轮新建（考试周减量的唯一分类口径） |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` | 主会话 | 第三轮已改（`withExamFactor` 支持支内保留额度） |
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt` | 主会话 | 第三轮已改（当天新学总额度 + 余量二次分配只取未用完的份额） |
| `app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt` | 主会话 | 第三轮已改（混合支复习/错题保留额度 + 份额上限） |
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | 主会话 | 第三轮已改（统一任务分类 + 新学/复习分开记账） |
| `app/src/main/java/cn/yanxu/study/data/TextMaterial.kt` | 主会话 | 第三轮已改（单份字节上限 + 总量上限 + 实际存储字节统计） |
| `app/src/test/java/cn/yanxu/study/engine/AuditFix20261102Round3Test.kt` | 主会话 | 第三轮新建（15 例 A18 真实调用链回归） |
| `app/src/test/java/cn/yanxu/study/data/A39CapacityContractTest.kt` | 主会话 | 第三轮新建（7 例资料容量契约） |
| `app/src/androidTest/java/cn/yanxu/study/AuditFix20261102Round3ExamWeekDeviceTest.kt` | 主会话 | 第三轮新建（3 例真实 Room 排程读回） |
| `app/src/androidTest/java/cn/yanxu/study/A39MaterialCapacityDeviceTest.kt` | 主会话 | 第三轮新建（4 例资料迁移/往返/额度） |
| `app/src/androidTest/java/cn/yanxu/study/AuditFix20261102UpgradeDeviceTest.kt` | 主会话 | 第三轮已改（版本断言 + 八类数据身份 + 缺项反例） |
| `requirements/audit-fix-20261102/**` | 主会话 | 第三轮已改（issues / handoff / ownership） |
| `VERSIONING.md` | 主会话 | 第三轮已改（状态与计数口径） |
| `build/audit-fix-20261102/**` | 主会话 | 临时证据与一次性脚本（不入 Git） |

## 第二轮路径归属（历史，保留备查）

第二轮（第一轮之后的同日续修与补验）改过：`PaperExam.kt`、`PaperExamRepository.kt`、`ui/PaperExam.kt`、
`ui/TaskScreen.kt`（A11/A12）、`ReminderPolicy.kt`、`ScheduleAwareReminderWorker.kt`、`StudyViewModel.kt`、
`BackupManager.kt`（A17）、`TaskSwap.kt`、`TaskSwapRepository.kt`（A22）、`AiActions.kt`、
`AiActionRepository.kt`、`AiUndoBasis.kt`（A30/A31）、`ReportStats.kt`、`Planner.kt`、`TimeCalibration.kt`（A06）、
`WrongBankRecords.kt`、`WrongBankRepository.kt`、`WrongBank.kt`、`PrintSheet.kt`、`PrintPdf.kt`（A08/A42）、
`PdfMaterial.kt`（A40）、`TextMaterial.kt`、`Repository.kt`（A39）、`IntensiveSchedule.kt`、`ExamWeek.kt`、
`FoundationHorizon.kt`、`GentlePlanner.kt`、`LiveSchedule.kt`（A18）、`Explain.kt`、`ExplanationRepository.kt`、
`ui/ExplainDialog.kt`（A36）、`ui/ReviewExtras.kt`、`ui/WrongBankScreen.kt`（A08）、`TaskQuiz.kt`、`TaskPolicy.kt`、
`TaskQuizzes.kt`、`ui/TaskQuizPanel.kt`（A05）、题稿与运行时资产（A14）等，均由同一主会话完成。

## 只读子代理

第二轮派出 6 个只读定位/复核代理（提醒调度、聊天缓存、AI 授权、PDF 删除与打印、A05/A06/A08 复核、
A30/A36/A39 复核），只读不改文件、不建分支、不推 main；
其结论只作为定位依据，代码改动与提交全部由父会话完成。代理全部已结束，无在飞任务。
第三轮未派子代理：改动集中在排程份额口径与容量契约，按"同文件写入串行"由父会话直接完成。

## 保护范围

- 未归属的既有改动（`requirements/evidence/intensive-20261021/audit-table.*`、`requirements/ai-ui-comfort/evidence/*.png`、
  `requirements/comprehensive-review-20261022/**`、`requirements/prompt-*/**`、`requirements/project-audit-20261023/`、
  `requirements/startup-review-20261024/**`、`requirements/reliability-20261031/receipts/**`）一律保留原样，未暂存、未提交、未清理。
- 未建 clone、镜像、worktree 或本地副本；构建输出留在仓库 `build/` 与 `app/build/`。
