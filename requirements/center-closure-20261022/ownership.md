# 2026-10-22 中心收口：文件归属（中心合并线）

本会话为中心合并负责人（`task/center-closure-20261022`，基线 `e2a03ca` = `task/question-audit-2026-10-21` 尖端）。
本线**只集成已提交、可核对的内容**，并直接实施 A/B/E 三项修复与验收；其他线的已提交成果按真实提交合并，不整份覆盖对方文件。

## 唯一写入者（按提示词要求点名）

| 路径 | 唯一写入者 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | **中心**（本线接管排程线遗留） | 本轮接管并纳入 A 的修复范围 |
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt` | **中心**（本线接管排程线） | A：工时守恒 |
| `app/src/main/java/cn/yanxu/study/engine/TrackWorkload.kt` | **中心**（本线接管排程线） | 只在模型口径需要时改 |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` / `GentlePlanner.kt` / `ExamWeek.kt` / `engine/TaskGuide.kt` | **中心**（本线接管排程线） | 随 A 联动 |
| `app/src/main/java/cn/yanxu/study/data/BackupManager.kt` | **中心**（本线接管排程线；日常线明确不改此文件） | 保留基础续导入与恢复安全边界 |
| `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt` | **中心**（本线接管日常线遗留） | E：判分/错题闭环接线 + 保留 R3 测试缝 |
| `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt` | **中心**（日常线已提交内容保留） | E：小测提交与重做 UI |
| `app/src/main/java/cn/yanxu/study/ui/RestoreCoordinator.kt` / `ScheduleFinish.kt` / `StudyTimerService.kt` / `engine/TimerSwitch.kt` / `ui/MeScreen.kt` | **中心**（日常线已提交内容只读保留） | 除非 E 必须改动，否则不碰 |
| `app/src/main/assets/task_quizzes.json` | **中心**（题目线只读） | 本轮不改，除非 D 明确产出已验收资产 |
| `dist/**`（`manifest.json`、`*.sha256`、`validation/`） | **中心** | 本轮**不重建包、不改清单**（无设备、无新 release） |
| `tools/verify_schedule_balance.py` | **中心** | A4：补逐单元守恒闸门与自测 |
| `app/src/androidTest/**/DailyUse*DeviceTest.kt` | **中心**（接管日常线未提交内容） | C：无设备，只保证编译与用例完整性 |
| `tools/comprehensive_review_20261022.py`、`review_release_evidence_20261022.py`、`test_review_release_evidence_20261022.py`、`verify_205_release.py`、`verify_h6_cpp_outputs.py` | **其他线（测评/fix-closure），中心只做保全提交** | 原样保全，不修改、不据此下结论 |
| `requirements/evidence/intensive-20261021/audit-table.{json,md}` | **其他线**，中心只做保全提交 | 原样保全 |
| 仓库根 `handoff.md` | **其他线**，中心只做保全提交 | 原样保全 |
| 仓库根 `.parpdf-*.txt`（14 个未跟踪临时探针） | **PDF 并行线** | **不属于中心**，不删不改、不提交；提示词违反「临时产物只放 build/」，交原负责人清理 |
| `drafts/**`、`requirements/medium-plus-2026-10-21/**` | 题目线 | 只读 |

## 纪律

- 本线只改上表中「中心」行；其他行的改动一律不 reset、不 clean、不覆盖。
- 合并 `task/schedule-balance-20261022`、`task/daily-use-20261022`、`task/fix-closure-20261022`、
  `task/comprehensive-review-20261022` 时按**实际合并 diff** 核对共享文件，不整份选一方覆盖另一方。
- 临时产物只放 `build/center-closure-20261022/`。
- 不升版本：本轮最大已用仍为 2.0.19 / versionCode 62，`2.0.20 / 63` 只有中心在真正出包时才确认占用。