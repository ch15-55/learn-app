# 周末六门课真实学习与测验闭环 所有权（2026-10-23）

分支：`task/weekend-course-closure`，基线 `df19213`（承接 2.0.21 正式包 `e3166b3` / 来源提交 `6687b01`）。
本轮把周末六门拓展课从"只有排课、没有可读材料与题卷"补成**可读材料 → 合法五题卷 → 正常绑定 →
正常答题与收尾**的闭环，并让环境未确认的单元诚实地只做理论准备或模拟练习。
**保护 2.0.21 已修的日类型规则（周末优先于持久化覆盖）不动，不降低任何现有断言。**

| 路径 | 负责线 | 状态 |
|---|---|---|
| `requirements/weekend-course-closure-20261023/` | 周末课闭环线 | 覆盖表、交接、欠账 |
| `app/src/main/java/cn/yanxu/study/engine/WeekendCourses.kt` | 周末课闭环线 | 单元教学正文、环境依赖与完成判据 |
| `app/src/main/java/cn/yanxu/study/engine/WeekendEnvironment.kt`（新增） | 周末课闭环线 | 环境就绪状态的持久化与读取（复用 `versions` 辅助表） |
| `app/src/main/java/cn/yanxu/study/data/Repository.kt` | 周末课闭环线 | 环境状态读写入口（只加周末课相关，不动其它迁移） |
| `drafts/task-quizzes/h6-weekend-*/`（37 份三件套） | 周末课闭环线 | 每单元一份五题卷 |
| `drafts/task-quizzes/_weekend_content/*.json` | 周末课闭环线 | 37 个单元的**内容源**（教学正文 + 5 题素材），唯一真源 |
| `drafts/task-quizzes/AUTHORING-WEEKEND.md`（新增） | 周末课闭环线 | 周末内容源写作规范（字段、正文写法、解析四段式、诚实红线） |
| `drafts/task-quizzes/_weekend_render.py`、`_weekend_emit_kotlin.py`、`_weekend_apply_kotlin.py` | 周末课闭环线 | 渲染 / 双向校验 / 写入 Kotlin 三件工具（含正反例自测） |
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt`、`engine/GentlePlanner.kt` | 周末课闭环线 | 排课入口的「缺正文不排」闸门（只加这一条，不改排程算法） |
| `app/src/main/assets/horizon_task_quizzes.json` | 周末课闭环线 | 由 `tools/rebuild_assets.py` 重建生成，不手改 |
| `requirements/evidence/1.7.13-quiz-coverage.json`、`1.7.13-applied-review.json` | 周末课闭环线 | 由题库生成器重建生成，不手改 |
| `app/src/test/.../WeekendCoursesTest.kt`、`app/src/androidTest/.../Weekend*Test.kt` | 周末课闭环线 | 单元/卷/绑定的正例与故意反例 |
| `app/build.gradle.kts`（版本号） | 周末课闭环线 | 本轮源码身份 2.0.22 / 65（未发布；正式包仍是 2.0.21 / 64） |
| `tools/`（本轮新增的核对脚本） | 周末课闭环线 | 覆盖统计与反例夹具，只放 build 目录里的临时产物 |

## 不属于本线、保留不动

- `requirements/project-audit-20261023/`、`requirements/comprehensive-review-20261022/prompt-*.md`、
  `requirements/ai-ui-comfort/evidence/*.png`：其他线的未跟踪文件，不改、不删、不提交。
- 2.0.21 发布轮已提交的 `requirements/release-2.0.21-20261023/`：不改历史记录；本轮结论写在本目录。
- 考研主线的题稿与缺卷（基础 155 份）：属题库生产线，本轮只复算并交接，不扩大成全库改题。

## 并行出题分工（本轮）

五个子 Agent 各写**一个**课程的内容源，文件互不重叠；子 Agent 不建分支、不提交、不推送，
由本线统一审校、渲染、提交与推送。

| 子 Agent | 唯一交付文件 | 单元数 |
|---|---|---|
| A | `drafts/task-quizzes/_weekend_content/stm32.json` | 7 |
| B | `drafts/task-quizzes/_weekend_content/freertos.json` | 7 |
| C | `drafts/task-quizzes/_weekend_content/database.json` | 5 |
| D | `drafts/task-quizzes/_weekend_content/compiler.json` | 6 |
| E | `drafts/task-quizzes/_weekend_content/agent.json` | 6 |

开工暂存区干净，无相关已有工作需要 checkpoint；未创建副本/worktree。
