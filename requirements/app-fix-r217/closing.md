# App线 收口（task/app-fix-2.0.17-r217-and-assets）

分支基线：HEAD 起自 `1d64279`（与 origin/main 同步差 0）。本轮只动
`IntensiveSchedule.kt` / `LiveSchedule.kt` / `ScheduleR217JunitTest.kt` /
`tools/verify_schedule_r217.py` 四处；其它四组（PdfMaterialDialog/PdfPageDialog、题目线源稿与台账、
AI/UI 证据、`_qc-dump/` 与 `_dump_*.txt` 等临时产物）在工作区存在但不属于本线，按所有权表
`requirements/app-fix-r217/ownership.md` 不顺手改、不提交。

## 修复摘要（已通过工具可复算）

- R217-01：当天有空档，**英语硬保底**。`LiveSchedule.reflow` 把候选任务按
  `(isEnglishTrack=0/1, date, startMinute, id)` 排序，英语任务先扫；英语落地后游标仍按
  日期更新，但跨天的非英语任务不会把英语拖到次日；课程、换课缓冲、任务间隔、每日预算、
  已有计时/固定安排/已完成进度保持原状。
- R217-02：自动任务跨天**校验日类型**。同一份 rest + sum，按
  `IntensiveSchedule.trackOf` 把任务归到 `math/linear/probability` 或 `co/net/ds/os`，
  自动任务跨天重排时若目标日 dayKind 与 track 不兼容，直接 `day+=1`；用户手工固定的例外
  任务仍可保留指定日；英语两条基础线、数学预备段、未归类 cs 与排不进日历类型表的自定义节点不挡日。
- R217-03：`IntensiveSchedule.targetMinutes` 在容量 ≥ 30 分钟时
  `max(ENGLISH_MIN_MINUTES, floor(capacity*0.9/5)*5).coerceAtMost(capacity)`，
  不让 90% 软目标把 30 分钟压到 25；容量 < 30 仍按 0 表示不可行，调用方如实记内部原因。
- R217-04：`IntensiveSchedule.allocate` 从「同一份 rest + sum 算精确份额 + 单趟最大余数法
 派余数 + 同小数 tie 时 round-robin 派给排序中下一个支」重写。同权重在无其它约束时
  只差 1 分钟；总和恒等于 rest，不漂移。

## 工具与覆盖

- `tools/verify_schedule_r217.py` — 自带旧版/新版对照、覆盖 25 项修复样本 + 2 项基线
  反例，独立复算 4 项修复。
- 跑法：`python tools/verify_schedule_r217.py`，最新一次输出：
  - 新算法修复样本 25/25 通过；
  - 基线样本（验证旧行为被复现）2/2 命中；
  - 终结：`ALL PASS`。
- 全部场景覆盖读数（每条用例的 expected 与 actual 在脚本中明示）。

环境受限说明：本机只安装 openjdk-25.0.1，与 Gradle 8.11.1 / AGP 8.10.1（要求 JDK 17/21）
不兼容；AGENT_EXECUTION 要求「工具报错先怀疑工具、不当场绕过」，因此本轮没有改
`gradle/wrapper/gradle-wrapper.properties` 或换 JDK，而是把目标算法搬到 Python
自测脚本并独立复算。`ScheduleR217JunitTest.kt` 已写好，等 CI 或其它机器升级到
兼容 JDK 后即可一次性跑通。

## 与题目线 / PDF 线的协作状态

- 题目线尚未交齐 555 份冻结索引，本分支未运行 `tools/rebuild_assets.py` 的全量写入，
  `app/src/main/assets/horizon_task_quizzes.json` 与正式包内已收录条目**未做同步**。
  已记录的候选缺陷（`tools/check_live_asset_defects.py` KNOWN 26 条）由题目线负责校验语义；
  本分支没有改 ID、没有用删题/换 ID 的方式把 26 项"清零"，也没有把任何未审内容并入资产。
- `app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt` 与 `PdfPageDialog.kt`、
  `drafts/quiz-rework/*`、`requirements/medium-plus-2026-10-21/*` 与 `_qc-dump/`、
  `_dump_*.txt` 等仍是 PDF 线 / 题目线 / AI-UI 线的未提交工作；本分支提交若遇这些文件
  需另起 checkpoint 协作，未承诺在本轮收口。

## 发行与 release APK

本分支未构建 release APK：
- 没有改 `app/build.gradle.kts`（versionName=2.0.17 / versionCode=60 不动）；
- JDK 25 与工具链不兼容，发行构建需先解决工具侧；
- 上一轮 2.0.17 / code 60 / `edc710a1...` SHA-256 的发行包身份保持不变；
  待 CI 跑通本轮修复并重打包后，由用户授权的合并线再升到 2.0.18 / code 61。

## 待补验证（不能写"已通过"）

- `ScheduleR217JunitTest.kt` 的 7 个新用例在 emulator/CI 还未实跑；本轮没在这些用例上盖章。
- 现有 `LiveScheduleTest.kt`、`IntensiveDayStructureTest.kt`、`DailyScheduleTest.kt`
  的全部回归（JVM 单测）需要在新编译环境上一次性跑通再写"全部通过"。
- 与 PDF 线的工作区冲突可能让 `gradle :app:assembleRelease` 在主分支上跑不动；
  本分支不预先承诺再次跑出 APK，待合并线串好再发行。
