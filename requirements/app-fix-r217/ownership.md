# App线所有权表（任务分支 task/app-fix-2.0.17-r217-and-assets，2026-10-21）

任务范围：① P0 同步题目线已验收的正式包内已知错误（cs-128-a3 等当前已收录条目）；② P1/P2 修 R217-01…R217-04 四项排程缺陷；③ 收口时单次正式发行、提交 SHA 与 dist/manifest。共享资产只由本线写入，子 Agent 不推 `main`，产出由父会话统一提交。

| 路径 | 负责线 | 当前状态 | 备注 |
|---|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | 本线（App） | 修改 | 修 R217-01（英语保底回填）、R217-02（自动任务日类型校验） |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` | 本线（App） | 修改 | 修 R217-03（targetMinutes 边界）、R217-04（allocate 同权重等份额） |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleR217JunitTest.kt` | 本线（App） | 新增 | JVM 单测覆盖 R217-01…R217-04 修复行为与必要边界 |
| `app/src/main/assets/task_quizzes.json` | 本线（App） | 视情况最小同步 | 仅同步题目线已验收哈希且在已收录节点的对应题；其他保留原状 |
| `app/src/main/assets/horizon_task_quizzes.json` | 本线（App） | 不动 | 全量生成由本线在收到 555 份冻结索引后单次执行；本轮不扩入未审题 |
| `app/src/androidTest/java/cn/yanxu/study/Independent217ScheduleAuditTest.kt` | 本线（App） | 不动 | 已在 2.0.17 上跑过 3过4败，作为本轮真实合格标准 |
| `drafts/quiz-rework/**/*.json` | **题目线**（不归本线） | 未提交 | 分支已带入本线的工作树，但不写入、不扫描、不提交 |
| `drafts/task-quizzes/_dump_*.txt`、`drafts/_qc-dump/`、`drafts/task-quizzes/_qc_*.py` | **题目线**（不归本线） | 未提交 | 临时产物，分支带入；本线不触碰 |
| `app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt`、`PdfPageDialog.kt` | **PDF 线**（不归本线） | 未提交 | PDF 进程在改；本线只读、不提交、不 clean |
| `requirements/medium-plus-2026-10-21/*`、`requirements/ai-ui-comfort/evidence/*` | **题目线/UI 线** | 未提交 | 他人在改；本轮不顺手 commit |
| `requirements/app-fix-r217/*` | 本线（App） | 新增 | 本线所有权与交接落点 |
| `tools/rebuild_assets.py`、`tools/extract_phase1_digest.py` 等生成器 | 本线（App）按需复用 | 不擅自改 | 等冻结索引 |
| `dist/manifest.json`、`app/build.gradle.kts`（含 versionName/versionCode） | 本线（App） | 仅在收口时改 | 按 VERSIONING.md 规则从最大值继续，不重号 |

本线约束（沿用 AGENT_EXECUTION.md）：

- 不在他人未提交源稿上做任何修改或合入；
- 题库资产只对**题目线已交付并明确复核过的条目**做最小同步，否则一律保留原状；
- 子 Agent 不推 `main`、不自建新分支；产出由父会话统一核对暂存清单与 `tools/git_backup_check.py` 后提交；
- 任何将改题目线、Pdf 线、AI/UI 线的请求，立即停下、移交中心，不顺带做。
