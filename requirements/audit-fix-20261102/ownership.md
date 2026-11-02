# 本轮协作归属：audit-fix-20261102

分支 `task/audit-fix-20261102`，基线 `1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`（审计轮基线，工作区与审计记录一致）。
父会话（唯一提交/构建/设备操作方）：mavis 根会话 `mvs_b34ef69d13c9455ea40d9b9a492a9c4b`。

## 路径归属

| 路径 / 目录 | 负责线 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/Planner.kt` | 主会话 | 本轮已改（A01/A02/A06） |
| `app/src/main/java/cn/yanxu/study/engine/TaskQuiz.kt` | 主会话 | 本轮已改（A02） |
| `app/src/main/java/cn/yanxu/study/engine/ReportStats.kt` | 主会话 | 本轮已改（A06/A07） |
| `app/src/main/java/cn/yanxu/study/engine/WrongBank.kt` | 主会话 | 本轮已改（A09） |
| `app/src/main/java/cn/yanxu/study/engine/ReminderPolicy.kt` | 主会话 | 本轮已改（A16） |
| `app/src/main/java/cn/yanxu/study/engine/ExamWeek.kt` | 主会话 | 本轮已改（A19） |
| `app/src/main/java/cn/yanxu/study/engine/TaskSwap.kt` | 主会话 | 本轮已改（A21） |
| `app/src/main/java/cn/yanxu/study/engine/Resume.kt` | 主会话 | 本轮已改（A25） |
| `app/src/main/java/cn/yanxu/study/engine/LearningFeatures.kt` | 主会话 | 本轮已改（A26） |
| `app/src/main/java/cn/yanxu/study/engine/PrintSheet.kt` | 主会话 | 本轮已改（A41） |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` | 主会话 | 本轮已改（A18/A20） |
| `app/src/main/java/cn/yanxu/study/engine/TimeCalibration.kt` | 主会话 | 本轮已改（A07/A37） |
| `app/src/main/java/cn/yanxu/study/engine/ExamBasket.kt` | 主会话 | 本轮已改（A10） |
| `app/src/main/java/cn/yanxu/study/engine/VocabBook.kt` | 主会话 | 本轮已改（A13） |
| `app/src/main/java/cn/yanxu/study/engine/AiAnalysis.kt` | 主会话 | 本轮已改（A27） |
| `app/src/main/java/cn/yanxu/study/engine/SemesterSwitch.kt` | 主会话 | 本轮已改（A23） |
| `app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt` | 主会话 | 本轮已改（A02/A05） |
| `app/src/main/java/cn/yanxu/study/data/Repository.kt` | 主会话 | 本轮已改（A02/A06） |
| `app/src/main/java/cn/yanxu/study/data/BackupRules.kt` | 主会话 | 本轮已改（A32） |
| `app/src/main/java/cn/yanxu/study/data/VocabRepository.kt` | 主会话 | 本轮已改（A13） |
| `app/src/main/java/cn/yanxu/study/data/TextMaterial.kt` | 主会话 | 本轮已改（A38/A39） |
| `app/src/main/java/cn/yanxu/study/data/WrongBankRepository.kt` | 主会话 | 本轮已改（A03/A08/A36） |
| `app/src/main/java/cn/yanxu/study/data/AiActionRepository.kt` | 主会话 | 本轮已改（A29/A30/A33） |
| `app/src/main/java/cn/yanxu/study/data/AiActions.kt` | 主会话 | 本轮已改（A29） |
| `app/src/main/java/cn/yanxu/study/data/AiUndoBasis.kt` | 主会话 | 本轮已改（A30） |
| `app/src/main/java/cn/yanxu/study/data/AiClient.kt` | 主会话 | 本轮已改（A34） |
| `app/src/main/java/cn/yanxu/study/data/SemesterSwitchRepository.kt` | 主会话 | 本轮已改（A23） |
| `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt` | 主会话 | 本轮已改（A04/A15/A24/A27/A29/A34） |
| `app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt` | 主会话 | 本轮已改（A15） |
| `app/src/main/java/cn/yanxu/study/ui/ScheduleAwareReminderWorker.kt` | 主会话 | 本轮已改（A16） |
| `app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt` | 主会话 | 本轮已改（A03/A06/A07） |
| `app/src/main/java/cn/yanxu/study/ui/WrongBankScreen.kt` | 主会话 | 本轮已改（A04/A08/A10） |
| `app/src/main/java/cn/yanxu/study/ui/ExplainDialog.kt` | 主会话 | 本轮已改（A36） |
| `app/src/main/java/cn/yanxu/study/ui/AiSettingsScreen.kt` | 主会话 | 本轮已改（A35） |
| `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt` | 主会话 | 本轮已改（A24） |
| `app/src/test/java/cn/yanxu/study/engine/AuditFix20261102Test.kt` | 主会话 | 本轮新建（审计 20 例迁入） |
| `app/src/test/java/cn/yanxu/study/engine/AuditFix20261102RulesTest.kt` | 主会话 | 本轮新建（本轮修复规则回归） |
| `requirements/audit-fix-20261102/**` | 主会话 | 本轮新建（issues / handoff / ownership） |
| `build/audit-fix-20261102/**` | 主会话 | 临时证据（不入 Git） |

## 只读子代理

本轮派出 4 个只读定位代理（学习证据 / 排程计时 / AI / 数据保留打印），只读不改文件、不建分支、不推 main；
其结论只作为定位依据，代码改动与提交全部由父会话完成。代理全部已结束，无在飞任务。

## 保护范围

- 未归属的既有改动（`requirements/evidence/intensive-20261021/audit-table.*`、`requirements/ai-ui-comfort/evidence/*.png`、
  `requirements/comprehensive-review-20261022/**`、`requirements/prompt-*/**`、`requirements/startup-review-20261024/**`、
  `requirements/reliability-20261031/receipts/**`）一律保留原样，未暂存、未提交、未清理。
- 未建 clone、镜像、worktree 或本地副本；构建输出留在仓库 `build/` 与 `app/build/`。
