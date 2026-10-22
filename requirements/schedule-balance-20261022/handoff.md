# 交接：2026-10-22 排程均衡（按剩余工作量分配）

给中心与其他线看的交接。本线只做排程分配、工作量估算与相关测试。

## 交付

- 分支：`task/schedule-balance-20261022`（基线 `origin/main` = ed51577）
- 提交：`2865a7e`（主改动，15 个文件）+ `9f43e4e`（注释澄清）；
  远端已推送并核对 `git ls-remote` = `9f43e4e119891524c20bc468b4092109c3340316`。
- 代码：`engine/TrackWorkload.kt`（新增）、`engine/IntensiveSchedule.kt`、`engine/FoundationHorizon.kt`、
  `engine/GentlePlanner.kt`、`engine/LiveSchedule.kt`、`engine/ExamWeek.kt`、`data/BackupManager.kt`
- 测试：`app/src/test/java/cn/yanxu/study/engine/ScheduleBalanceWorkloadTest.kt`（新增，11 例），
  `FoundationHorizonTest` / `IntensiveHorizonTest` 按新口径同步断言
- 工具：`tools/verify_schedule_balance.py`（新增，先正反样本自测，再复核交付数据）
- 报告：`requirements/schedule-balance-20261022/report.md`
- 前后对照（同一输入/时钟/起点/范围/窗口）：最后一门基础 2027-03-31（未排完）→ **2026-12-13**；
  七支结束差 141 天 → 36 天；高数基础块 82 → 116 且 116 个单元全部排完（旧口径剩 7 个排不进去）；
  六支复习时间合计让出 **3062** 分钟回到还没结束的基础（七支复习合计 14822 → 13380 分钟）；
  内部未放入 7 → 0。

## 口径变更（其他线要知道的）

1. **新增任务类型 `基础续`**：同一小节的后续步可以在**同一天**接在上一块后面（当天按先后排多块），
   但数据库唯一索引是 `date+nodeId+kind`，所以续块用另一种任务类型区分。续块仍然是**基础**，
   不是二轮。判定基础轮次请用 `FoundationHorizon.isFoundationRound(kind)`，
   不要写死 `kind == "基础"`。已同步：`FoundationHorizon.filterTasks/roundMatches`、`ExamWeek`、
   `BackupManager` 的计划导入词表。
2. **单元 id 的形状**：第 0 步保留原 id（`math-008#0`），新步用 `节点#小节#步`（`math-049#0#1`）。
   旧卷、旧成绩、旧书签一律不动。
3. **单元粒度按真实工作量**（教材练习条目数题量）：旧口径一个知识点一块固定 60 分钟，
   新口径按教材真实小节目录与题量切成若干步，每步内容 ≤60 分钟、块长 ≤120 分钟。
   估算值在 `TrackSummary.estimated` 上标出来，没有可数题量的知识点标 `estimated = true`。
4. **二轮必须晚于基础**：二轮/巩固排在基础完成之后的一天，不与基础同一天。
5. **未来学习日类型按剩余工作量选**（数学组剩得多就多排数学日），同类日最多连排 2 天；
   已经开始的当天、正在计时的任务、手工安排不动。日类型通过既有的 `dayKinds` 记录持久化。

## 需要题库线接手

- 新增 **91 个单元 id** 还没有五题卷（`cs-081#0#1`、`cs-097#1#1` 之类），旧口径里没有这些 id。
- 另有 **137 个**是本轮之前就缺的卷，与本轮无关。
- 清单与数量：`python tools/verify_schedule_balance.py` 会打印"题卷覆盖"与缺卷单元清单。
- 要求与旧卷一样：五题齐全、不预写会错的题号、不借用别的单元的卷、不覆盖已有合法卷。

## 需要中心裁决/知会

- **共享工作区当前在 `task/parallel-pdf-comfort`**，且有大量他人未提交改动（AI 线、题库线、`app/build.gradle.kts`）。
  本线用**独立 Git 索引**只提交自己的文件，没有切换共享分支、没有 reset/clean、没有提交他人内容。
  `app/build.gradle.kts` 已被并行线改成 2.0.19/code62（未提交），本轮**不升版本、不碰该文件**。
- 本轮是**代码 + 测试交付**，没有新的正式包验收；不要把单测全绿当成正式包通过。
- 全量单测实测：**683 例 / 0 失败 / 0 跳过**（92 个测试类）。复算命令见报告第 4 节。
  注意：单测在共享工作区跑（同时含并行线的并发未提交改动）；本分支是 `origin/main` + 本轮 15 个文件，
  故意不含并行线 `LiveSchedule.kt` 的 4 行改动，仓库规则不允许复制项目单独编译分支树。

## 还没做的（不在本轮范围）

- 未生成新单元 id 的五题卷（题库线）。
- 未做正式包（release）验收与装机验证。
- 未改 AI 授权/撤回、PDF、题库修订生成、发行清单。
