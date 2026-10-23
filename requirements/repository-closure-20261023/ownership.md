# 仓库六项收口所有权

用户于2026-10-23授权处理文档版本、临时产物、未提交工作、规则冗余和用户验收。
分支：`task/repository-closure-20261023`，基线 `bc920e3`。未创建项目副本或worktree。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `README.md`、`AGENTS.md`、`AGENT_EXECUTION.md`、`GIT_WORKFLOW.md`、`VERSIONING.md` | 仓库收口线 | 版本统一、压缩与归档 |
| `requirements/history/` | 仓库收口线 | 原版本历史与规则背景归档 |
| `tools/check_repository_hygiene.py`、`tools/test_repository_hygiene.py` | 仓库收口线 | 版本及临时产物防回归 |
| `tools/check_user_observation.py`、`tools/test_user_observation.py` | 仓库收口线 | 真实七天证据校验 |
| `.github/workflows/repository-hygiene.yml` | 仓库收口线 | push/PR自动检查 |
| `build.gradle.kts` | 仓库收口线 | 限制显式构建路径留在仓库build内 |
| `build-second-repair.txt`、根`.parpdf-*.txt`、`build-out/` | 仓库收口线 | 用户授权移入仓库build，保留原始字节 |
| `requirements/repository-closure-20261023/` | 仓库收口线 | 归属、验收状态、检查与交接 |
| 周末课程引擎4文件、测试8文件及其`ownership.md` | 原周末实现线；收口线仅接管checkpoint | 已有工作备份，未交付 |
| `app/src/main/java/cn/yanxu/study/data/Repository.kt`、`app/src/main/java/cn/yanxu/study/engine/WeekendCourses.kt` | 收口线（MiniMax完成后） | 注册周末任务外键依赖，保护既有记录 |
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt`、`app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt`、`app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | 收口线（MiniMax完成后） | 新节点不混入考研口径，顺延遵守周末 |
| `app/src/test/java/cn/yanxu/study/engine/WeekendCoursesTest.kt`、`app/src/test/java/cn/yanxu/study/engine/LiveScheduleTest.kt`、`app/src/androidTest/java/cn/yanxu/study/RepositoryIntegrationTest.kt` | 收口线（MiniMax完成后） | 节点身份、顺延与真实持久化回归 |
| `requirements/weekend-courses-20261023/handoff.md` | 收口线（MiniMax完成后） | 修正日期差与基础缺卷分类的可复算笔误 |

归属证据：`requirements/weekend-courses-20261023/ownership.md`、工作区diff及两个同项目会话的只读状态。其他会话当前idle，无活动Gradle测试发现；本线不向其他会话发消息、不启动Agent。
周末实现新增`WeekendCourses.kt`、`WeekendCoursesTest.kt`及其余3个引擎/7个测试修改；原所有权表遗漏的路径在本表明确登记，原表不覆盖重写。用户已明确要求核对归属后checkpoint，本轮仅作未交付快照，不把它当作发布。
其他未跟踪审计文档、提示词和截图不属于本线，保留、不提交。根目录现场未发现乱码名称目录（逐个检查目录名）；`_dsh_acl_report/`为明确命名的历史ACL报告，不擅自删除或改名。
