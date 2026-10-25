# UI入口导航改造归属

用户同意先合入2.0.26再开发；2026-10-25远端main已快进至2b76d63bbc92799c5d57def914e169186dcab089，包含正式来源573e004。
分支task/ui-entry-navigation-20261025，从origin/main同一提交创建；产品和暂存区开工无改动。
他线未跟踪文档/截图保留，不提交、不清理。App显示其他本项目聊天idle/notLoaded后才切分支。

| 路径 | 唯一写入者 | 状态 |
|---|---|---|
| app/src/main/java/cn/yanxu/study/ui/Root.kt、RouteIds.kt、新导航/入口/详情组件 | 本中心线 | 导航与兼容映射 |
| app/src/main/java/cn/yanxu/study/ui/MeScreen.kt、StudyHubScreen.kt、ReviewScreen.kt | 本中心线 | 菜单与独立页面 |
| app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt、PlanScreen.kt、TaskScreen.kt、WrongBankScreen.kt及其直接界面子组件 | 本中心线 | 保留主流程，迁移次要入口 |
| app/src/main/java/cn/yanxu/study/ui/StudyProgramEditor.kt及确需迁移的现有长表单组件 | 本中心线 | 页面化，保留保存契约 |
| app/src/test/、app/src/androidTest/中导航/受影响Compose测试 | 本中心线 | 逐入口、返回与持久化验收 |
| app/build.gradle.kts、VERSIONING.md、README.md | 本中心线 | 仅一次新候选身份；保留2.0.26正式包 |
| requirements/ui-entry-navigation-20261025/ | 本中心线 | 入口清单、交接与验证边界 |
| build/ui-entry-navigation-20261025/ | 本中心线 | 构建、cache、截图、临时工具，不入Git |

直接原目录工作，不复制项目/不建worktree；JDK17；只使用已归属AVD5590/5592，其他AVD不操作。
不修改排程、DAO、schema、JSON、计时/草稿/AI/备份业务语义；复杂长表单用页面，小型确认保留Dialog。
2.0.26正式dist/与清单不覆盖。本轮先完成源码候选和同包测试，按五批提交、推送并核远端SHA。

本线上述路径工作已完成；候选包、实跑覆盖和未验边界见delivery.md。产品冻结521e9a3，截图测试冻结99d7a4c；后续文档提交仅收口交付记录，不改变APK来源。
