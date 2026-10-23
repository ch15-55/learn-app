# 2.0.21 打包、同包验收与发布收口 所有权

用户 2026-10-23 授权：把已在源码中的 2.0.21（周末六门拓展课、EXTEND 日类型、计划页「拓展」筛选、
周末任务父节点持久化与实时顺延修复）做成可安装正式包，同包验收后完成版本文档收口。

分支：`task/release-2-0-21`，基线 `5e57137`（`task/repository-closure-20261023` 尖端）。
未创建项目副本、clone、镜像或 worktree；构建输出留在仓库内 `build/release-2.0.21-20261023/`。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `requirements/release-2.0.21-20261023/` | 发版线 | 归属、交接、欠账 |
| `dist/manifest.json`、`dist/validation/2.0.21/` | 发版线 | 发布后更新发行清单与证据 |
| `VERSIONING.md`、`README.md` | 发版线 | 正式包记录与最近三版详情 |
| `requirements/history/` | 发版线 | 较早版本详情移入历史 |
| `app/src/androidTest/java/cn/yanxu/study/Upgrade221SeedTest.kt`、`Upgrade221VerifyTest.kt` | 发版线 | 2.0.20→2.0.21 覆盖升级播种与读回 |
| `app/src/androidTest/java/cn/yanxu/study/WeekendCoursesUiDeviceTest.kt` | 发版线 | 计划页「拓展」筛选的界面级验收 |
| `app/src/androidTest/java/cn/yanxu/study/QuizRetryUiDeviceTest.kt`、`TaskQuizDeviceTest.kt`、`BookEntryDeviceTest.kt` | 发版线 | 让既有设备用例适应周末规则与 App 的 30 秒重排（不改产品行为） |
| `app/src/androidTest/java/cn/yanxu/study/QuizHomeEntryProbeTest.kt` | 发版线 | 诊断探针：把当天每条任务的小测入口状态写到外部文件 |
| `app/src/androidTest/java/cn/yanxu/study/WeekendUpgradeDeviceTest.kt` | 发版线 | 日类型缺陷的设备级回归（迁移纠正 + 旧记录仍在时周末照样排拓展课） |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt`、`FoundationHorizon.kt`、`GentlePlanner.kt`、`app/src/main/java/cn/yanxu/study/data/Repository.kt` | 发版线 | 日类型缺陷修复：周末优先于持久化覆盖 + 启动迁移纠正存量记录（用户 2026-10-23 拍板） |
| `dist/validation/2.0.21/` | 发版线 | **正式包**（2.0.21 / 64）的设备证据、升级前后日类型对照与分诊元数据 |
| `app/src/test/java/cn/yanxu/study/engine/IntensiveAuditTableTest.kt` | 发版线 | 审计断言改成 2.0.21 的周末口径（原断言仍按数学日/408日判分支，已过时） |
| `requirements/evidence/intensive-20261021/audit-table.json`、`audit-table.md` | 发版线 | 该测试的**生成物**：随周末口径重生成（原内容是周末仍为数学日/408日的旧口径） |
| `build/release-2.0.21-20261023/` | 发版线 | 构建与设备证据临时产物，不入 Git |

## 不属于本线、保留不动的未跟踪内容

- `requirements/project-audit-20261023/`（审计线）
- `requirements/comprehensive-review-20261022/prompt-*.md`（测评线）
- `requirements/ai-ui-comfort/evidence/*.png`（PDF/UI 并行线草稿截图）

以上不删、不改、不提交，交中心裁决。
