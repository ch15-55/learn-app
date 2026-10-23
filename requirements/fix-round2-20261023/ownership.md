# 2026-10-23 二轮巩固抢占修复 所有权

分支：`task/fix-round2-20261023`，基线 `457b0ad`（共享检出当前在 `task/center-closure-20261022`）。
本线只处理 2026-10-23 审计的 P1「二轮巩固抢占剩余预算」，不扩到配卷、二轮负荷、构建目录与 lint。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt` | 本线（排程修复） | 已改：巩固块封顶 + 单任务上限 + `probeOnly` 预检 |
| `app/src/test/java/cn/yanxu/study/engine/FoundationHorizonTest.kt` | 本线 | 已加 2 条用例；保留 24 的期望值，未降标 |
| `app/src/main/java/cn/yanxu/study/data/Repository.kt` | 本线（只改预检调用点） | `planFoundation` 预检改用 `probeOnly` |
| `build.gradle.kts` | 本线（构建路径口径） | 默认 buildRoot 收回仓库内；保留 `-Pyanxu.buildRoot` |
| `README.md` | 本线 | 同步构建输出口径 |
| `requirements/fix-round2-20261023/ownership.md` | 本线 | 本文件 |
| `requirements/fix-round2-20261023/handoff.md` | 本线 | 交接 |
| `build/fix-round2-20261023/` | 本线 | 临时产物，不提交 |

## 开工前的现场

开工时工作区已有 center-closure 线的未提交修改（`FoundationHorizon.kt`、`TrackWorkload.kt`、
`FoundationHorizonTest.kt`、`requirements/center-closure-20261022/ownership.md`、
`requirements/comprehensive-review-20261022/handoff.md`、`requirements/evidence/intensive-20261021/audit-table.*`）。
这些不是本线产出，本线不 reset、不 clean、不覆盖，按 `GIT_WORKFLOW.md` 先做 checkpoint 提交。
`FoundationHorizon.kt` 与 `FoundationHorizonTest.kt` 因为本线修复就在同一个文件里，
这两处的 checkpoint 与修复合并在同一次提交中，按 hunk 可分辨，不伪装成两份可独立回退的改动。

题稿、题卷资产、版本号、发行清单、设备与 UI 入口本线一律不改；无连接设备，不做真机与安装验收。

## 回归口径

与 2026-10-23 审计一致：选取 `app/src/test` 中含 `@Test` 的 Kotlin 类，排除
`IntensiveAuditTableTest`（它会重写别的线受管证据 `requirements/evidence/intensive-20261021/audit-table.*`）。
通过与否只按 testDebugUnitTest 的 XML 复算，不采信自报标签。