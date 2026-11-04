# 所有权登记：comprehensive-eval-20261104

日期：2026-11-04；分支：`task/comprehensive-eval-20261104`（共享检出保持 `task/ce-fix-20261103`）。

| 路径 | 负责线 | 状态 | 说明 |
|---|---|---|---|
| `requirements/comprehensive-eval-20261104/` | 本条评测线 | 自有 | 报告、findings、coverage、evidence-index、verify_report、ownership、handoff |
| `build/comprehensive-eval-20261104/` | 本条评测线 | 临时证据 | 构建/测试/设备原始日志、JSON、截图、临时脚本；不入 Git |
| `app/build/outputs/apk/release/app-release.apk` | 本条评测线（构建产物） | 可变输出 | 本轮 `--rerun-tasks` 重建；与 dist 业务条目一致 |
| `app/build/test-results/testDebugUnitTest/` | 本条评测线（测试产物） | 可变输出 | 115 XML / 938 例 |
| `app/build/reports/lint-results-debug.xml` | 本条评测线（测试产物） | 可变输出 | 61 条 |
| `app/src/main/**` | 未接管 | 只读 | 未修改 |
| `app/src/test/**`、`app/src/androidTest/**` | 未接管 | 只读 | 未修改；仅运行既有测试 |
| `app/src/main/java/cn/yanxu/study/data/BackupManager.kt` | 原验收线 | 未接管 | 工作区 M，保持原样 |
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | 原验收线 | 未接管 | 工作区 M，保持原样 |
| `app/src/main/java/cn/yanxu/study/ui/ScheduleAwareReminderWorker.kt` | 原线（ownership 缺行） | 未接管 | 工作区 M，保持原样 |
| `app/src/test/java/cn/yanxu/study/engine/AuditFix20261102Round3Test.kt` | 原验收线 | 未接管 | 工作区 M，保持原样 |
| `requirements/evidence/intensive-20261021/audit-table.json/.md` | 既有修改 | 未接管 | 运行全量 JVM 会由测试重写；JSON preserved 前后 SHA 相同，MD 运行前已是 M；不提交 |
| `requirements/acceptance-20261102/**` 及四份 Acceptance 测试 | 原验收线 | 未接管 | 未跟踪，保持原样 |
| `dist/` | 正式交付身份 | 只读 | 未修改、未重建；仍为 2.0.33/76 |

不创建 clone、镜像、worktree 或项目副本；不推 main、不改 dist、不建 Tag/Release。
