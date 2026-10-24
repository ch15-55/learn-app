# 中心性能修复与集成归属

分支 `task/startup-write-fix-20261024`，起点 `ce42d3c3ba53baccc48944e641654e001b7bc761`（正式 2.0.25/code68）。
2026-10-24 核对：产品工作区与暂存区均无改动；其他线只剩未跟踪交接、题稿、提示词与截图，不代提交。
App 工具显示共享检出的其他聊天均 idle；原产品归属线已发行交接，用户本次授权中心接管以下路径。无相关未提交产品改动，不制造空 checkpoint。

| 路径 | 唯一写入者 | 状态 |
|---|---|---|
| app/src/main/java/cn/yanxu/study/data/StudyDatabase.kt | 本中心线 | 主键读取，保持 schema |
| app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt | 本中心线 | 幂等目标写入 |
| app/src/main/java/cn/yanxu/study/data/Repository.kt | 本中心线 | 启动/排程入口 |
| app/src/main/java/cn/yanxu/study/data/TaskRollover.kt | 本中心线 | 顺延幂等 |
| app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt | 本中心线 | 写入响应与请求合并 |
| app/src/main/java/cn/yanxu/study/data/ScheduleRefresh.kt | 本中心线 | 同输入重排去重 |
| app/src/main/java/cn/yanxu/study/data/Models.kt | 本中心线 | 快照内索引 |
| app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt | 本中心线 | 缺卷状态无变化不重写时间戳 |
| app/src/main/java/cn/yanxu/study/data/ScheduleActions.kt | 本中心线 | 窗口先保存后后台排程 |
| app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt | 本中心线 | 窗口保存入口 |
| app/src/main/java/cn/yanxu/study/ui/TaskRolloverWorker.kt | 本中心线 | 后台排程入口 |
| app/src/main/java/cn/yanxu/study/ui/Root.kt | 本中心线 | 后台更新状态 |
| app/src/test/**、app/src/androidTest/** 的本轮新增/受影响测试 | 本中心线 | 验证实际数据库与反例 |
| requirements/startup-write-fix-20261024/ | 本中心线 | 证据、交接 |
| build/startup-write-fix-20261024/ | 本中心线 | 临时产物与日志，不入 Git |
| 本轮二轮资产、生成器及覆盖测试 | 本中心线 | 性能稳定后串行接入 |
| app/build.gradle.kts、VERSIONING.md、README.md、dist/ | 本中心线 | 候选冻结后按实际验收更新；保留 2.0.25 |

本轮独占新 AVD `yanxu-startup-write-fix-20261024`，端口 5590，API33/x86_64、4 核、1536 MB、Asia/Shanghai。其他 AVD 不操作。
直接在当前仓库构建，不创建副本/worktree；Temurin17，构建和 cache 均在本轮 build/ 下。
不改原线题稿；接入时核对提交态。未调用模型、不读密钥或私人档案。
