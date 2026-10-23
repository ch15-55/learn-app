# 2026-10-23 周末拓展课程 所有权

分支：`task/weekend-courses-20261023`（2026-10-23 从 `task/fix-round2-20261023` 切出；
审计修复线已停在 `b7e6fcb`，两条线不再同分支推进）。
来源：用户 2026-10-23 的实施提示词「周内考研，周末六门拓展课程」。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/WeekendCourses.kt` | 本线（新增） | 六门课的身份、模板时段、前置骨架与资料口径 |
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt` | 本线 | `EXTEND` 日类型分支、周末整步放置、进度游标、余量与政治开关 |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` | 本线 | 新增 `DayKind.EXTEND`、周末判定、`tracksOf` 与固定权重分支 |
| `app/src/test/java/cn/yanxu/study/engine/WeekendCoursesTest.kt` | 本线（新增） | 8 条验收用例 |
| `app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt` | 本线 | 轮次筛选补「拓展」，周末任务能按轮次筛出来 |
| `app/src/test/java/cn/yanxu/study/engine/FoundationHorizonTest.kt` | 本线 | 夹具改周一、休息日按日类型分别判定、主线非基础轮次排除拓展任务 |
| `app/src/test/java/cn/yanxu/study/engine/LongBlockRegressionTest.kt` | 本线 | 夹具窗口挂到生成当天（周一） |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleBalanceWorkloadTest.kt` | 本线 | 拓展日覆盖口径 + 逐周末台账落盘 |
| `requirements/weekend-courses-20261023/handoff.md` | 本线 | 交接与验收数字 |
| `build/fix-round2-20261023/`、`app/build/**` | 本线 | 临时产物，不提交 |

## 本线明确没有动的

- `app/src/main/assets/curriculum.json` 及其 150 节点 / 1,500 题知识点库与冻结索引：
  六门拓展课有独立身份空间（`weekend-<课程>`），不进考研知识点库，因此不动它，也不动它的闸门。
- 既有 405 份任务卷与题稿：拓展课本轮**没有出题**，缺卷如实记账，不批量改写旧题。
- 版本号与发行清单、`dist/`、设备与安装：未构建、未发布、未跑真机。
- 其他会话的未跟踪文件（`.parpdf-*.txt`、`requirements/ai-ui-comfort/evidence/*.png`、
  `requirements/comprehensive-review-20261022/prompt-*.md`、`requirements/project-audit-20261023/`）：
  未提交、未删除。

## 依赖与口径

- 一轮目标仍是 **2027-03-31**；周末改排拓展课后考研可用天数减少，预测由同一次投影重算，
  没有沿用旧日期。
- 「Agent」按 AI 软件 Agent 开发理解，与操作系统的一般代理概念区分。
- 不擅自购买开发板、教材、服务或调用付费模型；题卷与环境依赖都在材料里如实标注。