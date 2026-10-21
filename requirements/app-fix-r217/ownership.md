# App线所有权表（任务分支 task/app-fix-2.0.17-r217-and-assets，2026-10-21）

任务范围：① 用户 2026-10-21 最新排程口径「每天按没有课全力考研」（忽略课程占用的排程模式，全链路共用并持久化）；② P1/P2 修 R217-01…R217-04 四项排程缺陷并做真实编译/设备验证；③ 旧课程避让用例显式钉在「避开上课时间」模式下继续验证。共享资产只由本线写入，子 Agent 不推 `main`，产出由父会话统一提交。

## 2026-10-21 17:5x 更新（第二轮，第零节口径变更）

用户最新指令要求改的是**共用排程口径**，必然落到上一轮未登记的共享路径。按 AGENT_EXECUTION.md §2，先在本表登记再改；本表未登记给他线的行仍然不动。

| 路径 | 负责线 | 当前状态 | 备注 |
|---|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/ExamFocus.kt` | 本线（App） | **新增** | 第零节模式定义：记录键、默认忽略课程、个人挡期例外 |
| `app/src/main/java/cn/yanxu/study/engine/Planner.kt` | 本线（App） | 修改 | 仅改 `freeSlots` 的课程扣减分支（个人挡期仍挡） |
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | 本线（App） | 修改 | R217-01/02：日类型校验位置、独立任务回填、不再用全局游标锁死 |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` | 本线（App） | 修改 | R217-03/04：`allocate` 泛型编译错误、targetMinutes 边界 |
| `app/src/main/java/cn/yanxu/study/engine/TaskSwap.kt` | 本线（App） | 修改 | 手工重排与排程共用同一模式 |
| `app/src/main/java/cn/yanxu/study/engine/LearningFeatures.kt` | 本线（App） | 修改 | 仅 `quick15` 的「正在上课」判定与课前缓冲 |
| `app/src/main/java/cn/yanxu/study/engine/ReminderPolicy.kt` | 本线（App） | 修改 | 仅课程避让提醒的顺延判定 |
| `app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt` | 本线（App） | 修改 | 仅 `courseConflict` 的模式判定 |
| `app/src/main/java/cn/yanxu/study/data/Repository.kt` | 本线（App） | 修改 | 仅新增 `setExamFocusMode` 写入口，不动既有排程事务 |
| `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt`、`ui/MeScreen.kt` | 本线（App） | 修改 | 仅新增模式开关入口，不改既有设置项 |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleR217JunitTest.kt` | 本线（App） | 修改 | R217-01…04 单测 + 新增反例 |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleExamFocusTest.kt` | 本线（App） | **新增** | 第零节两种模式的对照断言 |
| `app/src/androidTest/java/cn/yanxu/study/ExamFocusDeviceTest.kt` | 本线（App） | **新增** | 第零节设备侧补验：模式持久化（重开仍生效）、个人挡期照挡、重复刷新不抖动。只用内存 Room，不碰已装 App 数据 |
| `app/src/test/java/**`（既有课程避让用例） | 本线（App） | 修改 | 只做一件事：把旧课程避让夹具**显式钉在避开上课模式**，不改断言、不删测试 |

## 仍不归本线（沿用上一轮登记，规则不变）

| 路径 | 负责线 | 当前状态 | 备注 |
|---|---|---|---|
| `app/src/androidTest/java/cn/yanxu/study/Independent217ScheduleAuditTest.kt` | 本线（App） | 不动 | 7 例在 2.0.17 上 3过4败，作为本轮真实合格标准；不在测试文件里改期望 |
| `app/src/main/assets/task_quizzes.json` | 本线（App） | 视情况最小同步 | 仅同步题目线已验收哈希且在已收录节点的对应题 |
| `app/src/main/assets/horizon_task_quizzes.json` | 本线（App） | 不动 | 全量生成等 555 份冻结索引后单次执行 |
| `app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt`、`PdfPageDialog.kt` | **PDF 线**（不归本线） | 未提交·已能编译 | 本线只读、不提交、不 clean、不 revert、不改期望；18:53 后该线收口，全量单测绿即证明四个文件可编译。**候选包含这四个文件的未提交改动**，见 `closing.md` 第 6 节来源说明 |
| `drafts/quiz-rework/**/*.json`、`drafts/task-quizzes/**` | **题目线**（不归本线） | 未提交 | 分支已带入工作树；本线不写入、不扫描、不提交 |
| `drafts/**/_dump_*.txt`、`_qc-dump/`、`_qc_*.py` | **题目线**（不归本线） | 未提交 | 临时产物，本线不触碰 |
| `requirements/medium-plus-2026-10-21/*`、`requirements/ai-ui-comfort/evidence/*` | **题目线/UI 线** | 未提交 | 他人在改；本轮不顺手 commit |
| `requirements/app-fix-r217/*` | 本线（App） | 新增 | 本线所有权与交接落点 |
| `VERSIONING.md` | 本线（App） | 修改 | 仅在顶部加 2.0.18 / versionCode 61 的当前状态与条目，2.0.17 原状态全文保留 |
| `dist/manifest.json`、`app/build.gradle.kts` | 本线（App） | 本轮仅改版本号 | `app/build.gradle.kts` 已升到 **2.0.18 / versionCode 61**（VERSIONING.md 允许的收口改动）；`dist/manifest.json` 与 `dist/YanXu.apk` **未动**，正式发布走 `tools/package_validation.py`，由中心执行 |

本线约束（沿用 AGENT_EXECUTION.md）：

- 不在他人未提交源稿上做任何修改或合入；本轮新增一条：**不得为了让本线编译通过而 revert 或改写 PDF 线的两份中间态文件**；
- 题库资产只对题目线已交付并明确复核过的条目做最小同步，否则一律保留原状；
- 子 Agent 不推 `main`、不自建新分支；产出由父会话统一核对暂存清单与 `tools/git_backup_check.py` 后提交；
- 任何将改题目线、Pdf 线、AI/UI 线的请求，立即停下、移交中心，不顺带做。
