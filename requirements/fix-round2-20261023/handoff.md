# 2026-10-23 二轮巩固抢占修复 交接

## 做了什么

修 2026-10-23 审计的 P1「二轮巩固抢占剩余预算，阻断其他支的基础学习」，只动排程引擎与其测试。

- `FoundationHorizon.MAX_KEEP_MINUTES = 60`（新）：二轮巩固不再跟着 `want` 走。
  成因是主线里已完成的支拿到的是**当天剩余全部容量**（"放得下整步就排，放不下就巩固"），
  而巩固没有可估的内容，落地时 `minutes = want` → 2026-10-22、10-23 各生成一条 755 分钟的计组巩固。
- `placeForTrack` 的巩固分支改为 `min(want, MAX_KEEP_MINUTES)`；整步二轮仍按自己的 `blockMinutes` 排，
  放不下仍如实留待排，不裁短、不记成已覆盖。
- `placeUnit` 增加 `coerceAtMost(TrackWorkload.MAX_UNIT_MINUTES)`：单任务 120 分钟是
  `TaskLimits.MAX` 这个全局不变量，编辑、平移、导入、恢复都按它校验，排程自己生成的任务也不得越过。
  整步单元的 `blockMinutes` 本来就封顶在 120，不会被这条裁短。
- 新增用例 `finishedRoundTwoConsolidationCannotSwallowTheDayOrStarveAnotherTrack`：
  断言巩固块 ≤ `MAX_KEEP_MINUTES`、**所有**任务 ≤ 单任务上限、计网 24 节基础全部排入、
  且计网基础一直排到计组开始巩固之后。
- `coRound2RunsWhileNetStaysOnFoundation` 的 24 期望值**未降**，仍按原口径断言。

## 复现与验证

环境：Windows、Temurin JDK 17.0.20、Gradle wrapper 8.11.1；构建输出留在仓库内
`-Pyanxu.buildRoot=F:\学习app\build\fix-round2-20261023\gradle`，未新建任何副本。

| 检查 | 结果 | 覆盖 |
|---|---|---|
| 修复前最小复现 | 失败：`expected:<24> but was:<12>`（`FoundationHorizonTest.kt:92`） | 与审计同一条用例；日志 `build/fix-round2-20261023/repro-before.txt` |
| 修复后 `FoundationHorizonTest` | XML：32 例，0 失败，0 error，0 skip | 该类全部用例 |
| 修复后全量 JVM 回归 | XML：**93 类 / 708 例，0 失败、0 error、0 skip**，gradle exit 0 | 选自 `app/src/test` 含 `@Test` 的 94 个 Kotlin 文件，排除 `IntensiveAuditTableTest`（会重写别线受管证据）；比审计那次多的 1 例即新增用例。清单见 `build/fix-round2-20261023/selected-classes.txt`，逐类 XML 同目录 |
| 守恒闸门自测 | `python tools/verify_schedule_balance.py --self-test` exit 0（1 正例零误报、15/15 反例被捕获） | 工具自测，不等于全部排程正确 |
| 固定目录投影复核 | `verify_schedule_balance.py --dir app/build/schedule-balance-20261022` exit 0，七支 7/7 | 起点 2026-10-22、截止 2027-03-31 的可复算测试输入 |

修复后固定目录投影（`app/build/schedule-balance-20261022/current.json`）：计划任务 1094、
总分钟 42908、基础任务 293、七支内部未放入 0、预计基础结束 2026-12-12、最早/最晚结束相差 29 天、
`complete=false`（英语范围仍未确认，与审计同一原因）。
阶段利用率：基础 24284/36330 = 66.8%（审计 24074 / 66.3%），二轮 18624/76140 = 24.4%（审计 18504 / 24.3%）。
**这不代表二轮负荷问题已解决**：审计 P2 的低负荷仍在，只是不再靠超长假任务虚增。

## 没有做的事

- 未改配卷缺口：工具复核仍是基础单元 306 个、已有卷 152 个、**缺 154 个五题卷**，
  其中本轮新增的单元 id 91 个。审计 P1 第二条（配卷覆盖）原样未动。
- 未改二轮实质内容与真实错题回访（P2）、未改构建目录口径与 `Repository.planFoundation`
  双投影开销（P2）、未清理 lint（P3）、未补设备覆盖。
- 未跑真机、模拟器、安装与清库；本机 adb 设备为 0。UI、计时、TalkBack、真实 AI 均未新验。
- 未改版本号与发行清单，未构建、未发布任何 APK。
- 未把"边界夹具"的现象冒充默认目录异常，也未把本轮 JVM 通过写成设备验收通过。

## 交接与工作方式

- 分支 `task/fix-round2-20261023`，基线 `457b0ad`。第一条提交是开工前工作区里已有的
  center-closure 未提交改动的 checkpoint（不是本线产出，未 reset/clean/覆盖）；
  第二条提交同时含该线尚未提交的 `FoundationHorizon.kt`/`FoundationHorizonTest.kt` 改动与本线修复，
  按 hunk 可分辨，未伪装成两份可独立回退的改动。
- 本线只写 `requirements/fix-round2-20261023/`；未改动其他会话的未跟踪文件
  （`.parpdf-*.txt`、`requirements/ai-ui-comfort/evidence/*.png`、
  `requirements/comprehensive-review-20261022/prompt-*.md`、`requirements/project-audit-20261023/`）。
- 构建与日志留在 `build/fix-round2-20261023/`，未进 Git。`app/build/schedule-balance-20261022/`
  是 `ScheduleBalanceWorkloadTest` 自己重写的构建目录，`.gitignore` 已覆盖。
- 复算入口：

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
.\gradlew.bat :app:testDebugUnitTest --tests 'cn.yanxu.study.engine.FoundationHorizonTest' --console=plain '-Pyanxu.buildRoot=F:\学习app\build\fix-round2-20261023\gradle'
pwsh -NoProfile -File 'F:\学习app\build\fix-round2-20261023\run-sweep.ps1'   # 93 类回归并按 XML 复算
$env:PYTHONIOENCODING='utf-8'; python tools/verify_schedule_balance.py --self-test
$env:PYTHONIOENCODING='utf-8'; python tools/verify_schedule_balance.py --dir app/build/schedule-balance-20261022
```

## 下一步（按优先级）

1. P1 配卷缺口 154 个五题卷：按当前实际排程范围补齐，身份和轮次不同的卷不能借用。
2. P2 二轮负荷 24.4%：先有材料范围的练习与真实错题回访，不靠延长同一巩固任务、重复同题或缩小容量分母。
3. P2 构建目录与重复投影计算；P3 lint 与设备覆盖。