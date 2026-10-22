# 2026-10-22 日常使用收口：文件归属

本轮只修三条日常链路、发行门禁里「题库是否变动」的真实记录，以及为纸书计时服务的最小顺延例外。不重做排程分配，不改题稿目录。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt` | 本轮日常收口 | 改（完成先落盘，再后台重排） |
| `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt` | 本轮日常收口 | 改（对话框回调在锁外；恢复预览不占操作锁） |
| `app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt` | 本轮日常收口 | 改（先确认任务再写入计时身份） |
| `app/src/main/java/cn/yanxu/study/ui/MeScreen.kt` | 本轮日常收口 | 改（安全副本预览走上面的入口） |
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | 本轮日常收口 | 只加手工任务/已有作答不因日类型被挪走；保留工作区里已有的基础续块顺序 |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleR217JunitTest.kt` | 本轮日常收口 | 加一条手工任务留在指定日的正例 |
| `tools/package_validation.py` | 本轮日常收口 | 改（questionAssetsChanged 读 provenance，不再写死 false） |
| `tools/test_package_validation.py` | 本轮日常收口 | 加真/假/缺声明三个门禁样本 |
| `requirements/daily-use-20261022/` | 本轮日常收口 | 所有权、交接、证据 |

不改、不提交：`FoundationHorizon.kt`、`IntensiveSchedule.kt`、`TrackWorkload.kt`、`GentlePlanner.kt`、`ExamWeek.kt`、`BackupManager.kt`、`drafts/**`、`requirements/medium-plus-2026-10-21/**`。这些仍是排程线或题目线的未交工作。

提交落在 `task/daily-use-20261022`，父提交是 `task/fix-closure-20261022` 的 `78030e9`（含 2.0.19 产品）。`LiveSchedule.kt` 提交里只加日类型例外，工作区里排程线的基础续块顺序留在工作区，不进这次提交。共享检出仍停在 `task/parallel-pdf-comfort`，没有切换。
