# 2026-10-22 排程按剩余工作量分配：文件归属

本轮只改排程分配、工作量估算与相关测试/说明。不碰 AI 授权与撤回、PDF、题库修订/生成、发行清单与其他线源码。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/TrackWorkload.kt` | 本轮排程均衡 | 新增（工作量模型） |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` | 本轮排程均衡 | 改（按剩余工作量分配，保留旧固定权重入口供前后对照） |
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt` | 本轮排程均衡 | 改（单元粒度、日内多块、日型比例、摘要口径） |
| `app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt` | 本轮排程均衡 | 改（近程生成同口径） |
| `app/src/main/java/cn/yanxu/study/engine/ExamWeek.kt` | 本轮排程均衡 | 改（基础块计数含续块） |
| `app/src/main/java/cn/yanxu/study/data/BackupManager.kt` | 本轮排程均衡 | 改（计划导入允许"基础续"任务类型） |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleBalanceWorkloadTest.kt` | 本轮排程均衡 | 新增（前后对照与口径测试） |
| `app/src/test/java/cn/yanxu/study/engine/FoundationHorizonTest.kt` | 本轮排程均衡 | 改（口径变化后同步断言，见 report.md 第 3 节） |
| `app/src/test/java/cn/yanxu/study/engine/IntensiveHorizonTest.kt` | 本轮排程均衡 | 改（日类型口径变化后同步断言） |
| `tools/verify_schedule_balance.py` | 本轮排程均衡 | 新增（可复算的前后对照工具，先正反样本自测） |
| `requirements/schedule-balance-20261022/` | 本轮排程均衡 | 报告、交接、所有权表 |
| `handoff.md`（仓库根） | 其他线 | **不归本线**：根 handoff.md 是其他线未提交的共享文件，本线只读不改；本线交接写在 `requirements/schedule-balance-20261022/handoff.md` |

其他现有产品源码、题稿、PDF、发行清单与工具均只读。保留他人未提交内容，不 reset、不 clean、不覆盖、不顺手提交。
本线用独立 Git 索引在自己的 `task/schedule-balance-20261022` 分支提交，不切换共享工作区分支。
本轮**不升版本**：`app/build.gradle.kts` 已被并行线改成 2.0.19/code62（未提交），本线不碰该文件。
