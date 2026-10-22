# 2026-10-22 日常使用收口：文件归属

日常线只有一条：`task/daily-use-20261022`。先收口 D01–D03，再补 R1–R3 的边界。不重做排程分配，不改题稿目录，不另开第二条日常线。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt` | 日常收口 | 已交：完成先落盘，再后台重排 |
| `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt` | 日常收口 | 已交预览不占操作锁。本轮改由 `RestoreCoordinator` 持有预览阶段；完成之后的重排走 `settleScheduleAfterSave` |
| `app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt` | 日常收口 | 已交先确认再写入。本轮先调用 `timerIntake`，无效新任务不再停掉仍有效的旧会话 |
| `app/src/main/java/cn/yanxu/study/ui/MeScreen.kt` | 日常收口 | 确认框的取消和确认交给 ViewModel，不再用页面上的 `remember` 记恢复中 |
| `app/src/main/java/cn/yanxu/study/ui/RestoreCoordinator.kt` | 日常收口 | 新增。预览代次、领取和恢复中的互斥 |
| `app/src/main/java/cn/yanxu/study/ui/ScheduleFinish.kt` | 日常收口 | 新增。完成已经落盘之后的重排、重试标记、快照和小组件边界 |
| `app/src/main/java/cn/yanxu/study/engine/TimerSwitch.kt` | 日常收口 | 新增。计时切换决定和 `sessionSlices` 账本 |
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | 日常收口 | 已交：只加手工任务/已有作答不因日类型被挪走。本轮不改 |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleR217JunitTest.kt` | 日常收口 | 已交日类型例外。本轮只复跑，不改断言 |
| `app/src/test/java/cn/yanxu/study/ui/RestoreCoordinatorTest.kt` | 日常收口 | 新增。预览交错反例 |
| `app/src/test/java/cn/yanxu/study/ui/ScheduleFinishTest.kt` | 日常收口 | 新增。重排失败和取消边界 |
| `app/src/test/java/cn/yanxu/study/engine/TimerSwitchTest.kt` | 日常收口 | 新增。用 `LearningSession` 读回计时切换 |
| `tools/package_validation.py` | 日常收口 | 已交。本轮不改 |
| `tools/test_package_validation.py` | 日常收口 | 已交。本轮不改 |
| `requirements/daily-use-20261022/` | 日常收口 | 所有权、交接、证据 |

不改、不提交：`FoundationHorizon.kt`、`IntensiveSchedule.kt`、`TrackWorkload.kt`、`GentlePlanner.kt`、`ExamWeek.kt`、`BackupManager.kt`、`drafts/**`、`requirements/medium-plus-2026-10-21/**`。这些仍是排程线或题目线的未交工作。

第一次提交的父提交是 `task/fix-closure-20261022` 的 `78030e9`（含 2.0.19 产品）。`LiveSchedule.kt` 那次提交只加日类型例外，工作区里排程线的基础续块顺序留在工作区。R1–R3 接着 `d7e411b`，不把排程线未提交源码带进来。共享检出仍停在 `task/parallel-pdf-comfort`，没有切换。
