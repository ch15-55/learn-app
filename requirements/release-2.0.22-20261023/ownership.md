# 2.0.22 / 65 发布收口轮 所有权（2026-10-23）

分支：`task/weekend-course-closure`，基线 `f9ddb5e`（承接 2.0.21 正式包 `e3166b3` / 来源提交 `6687b01`）。
本轮做**独立复核 + 必要修正 + 同包发布**：独立复核周末六门拓展课 37 单元 / 185 题，
查实后改回唯一真源，重渲三件套、写回 Kotlin、重建资产，在同一 **2.0.22 / versionCode 65** 批次
重建候选并做同包验收，正式发布。

**沿用 2.0.21 已修的日类型规则（周末优先于持久化覆盖）不动；不降低任何既有断言。**

| 路径 | 负责线 | 状态 |
|---|---|---|
| `requirements/release-2.0.22-20261023/` | 2.0.22 发布收口线 | 交接、逐单元复核表、欠账 |
| `drafts/task-quizzes/_weekend_content/*.json`（8 份） | 2.0.22 发布收口线 | 37 单元内容源（唯一真源），本轮按查实问题局部修正 |
| `drafts/task-quizzes/h6-weekend-*/`（37 份三件套） | 2.0.22 发布收口线 | 由内容源重新渲染生成，不手改 |
| `app/src/main/java/cn/yanxu/study/engine/WeekendCourses.kt` | 2.0.22 发布收口线 | 由 `_weekend_apply_kotlin.py` 写入，本轮随正文修正同步 |
| `app/src/main/assets/horizon_task_quizzes.json` | 2.0.22 发布收口线 | 由 `tools/rebuild_assets.py` 重建生成，不手改 |
| `requirements/evidence/1.7.13-quiz-coverage.json` | 2.0.22 发布收口线 | 由题库生成器重建生成，不手改 |
| `dist/YanXu.apk`、`dist/YanXu-debug.apk`、`dist/manifest.json` | 2.0.22 发布收口线 | 本轮同包验收通过后才更新为 2.0.22 / 65 |
| `VERSIONING.md`、`README.md` | 2.0.22 发布收口线 | 当前状态与发行说明 |
| `build/weekend-course-closure-20261023/review-r2/` | 2.0.22 发布收口线 | 本轮独立复核脚本与证据（临时产物，不入库） |

## 不属于本线、保留不动

- `requirements/project-audit-20261023/`、`requirements/comprehensive-review-20261022/prompt-*.md`、
  `requirements/ai-ui-comfort/evidence/*.png`、`requirements/prompt-review-release-2.0.22-20261023/`：
  其他线的未跟踪文件，不改、不删、不提交。
- 2.0.21 发布轮已提交的 `requirements/release-2.0.21-20261023/`：不改历史记录；
  本轮结论写在本目录，`dist/manifest.json` 的 history 只追加不重写。
- 考研主线的题稿与缺卷（基础 155 份）：属题库生产线，本轮只复算并交接，不扩大成全库改题。
- `tools/` 下的既有发布工具：只按仓库既有流程调用，不改工具行为
  （`tools/rebuild_assets.py` 把差异报告写到旧轮 `build/center-final-20261022/` 是既有行为，本轮记录在欠账里）。

## 开工状态

开工时暂存区干净、工作区只有其他线的未跟踪文件；本线相关文件无已有改动需要 checkpoint。
未创建副本/worktree，未切分支。
