# 所有权：fix-closure-20261022

一条路径一个负责人。本线 `task/fix-closure-20261022` 只改下表。题目线未提交的 `drafts/quiz-rework/**` 与 `drafts/task-quizzes/**` 不纳入本线提交。不切换共享工作区当前检出的 `task/parallel-pdf-comfort`。

| 路径 | 负责人 | 范围 |
| --- | --- | --- |
| requirements/fix-closure-20261022/** | fix-closure | 所有权、交接、KNOWN26 判断、发布说明 |
| VERSIONING.md | fix-closure | 只把当前状态改成 2.0.19/62 |
| dist/manifest.json | fix-closure | 门禁通过后的发行清单 |
| dist/validation/2.0.19/** | fix-closure | 本包证据，不含 APK |
| dist/*.sha256 | fix-closure | 正式包摘要 |
| app/src/main/java/cn/yanxu/study/engine/LearningFeatures.kt | fix-closure | T05 完成线文案 |
| app/src/main/java/cn/yanxu/study/ui/LearningExtras.kt | fix-closure | T05 卡片标题 |
| app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt | fix-closure | courseConflict 注入今天 |
| app/src/main/java/cn/yanxu/study/data/AiActionRepository.kt | fix-closure | T02 撤回依据与确认事务；T03 执行/确认复验 |
| app/src/main/java/cn/yanxu/study/data/AiActions.kt | fix-closure | 授权对象带上用户原话 |
| app/src/main/java/cn/yanxu/study/data/AiScope.kt | fix-closure | T03 正向目标解析 |
| app/src/main/java/cn/yanxu/study/data/AiUndoBasis.kt | fix-closure | T02 分片依据 |
| app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt | fix-closure | 答案键变更保留草稿选择 |
| app/src/main/java/cn/yanxu/study/ui/AiActionCard.kt | fix-closure | 有完整依据才显示撤回 |
| app/src/main/assets/task_quizzes.json | fix-closure | 仅三道已验收题 |
| app/src/test/java/cn/yanxu/study/engine/ScheduleExamFocusTest.kt | fix-closure | 传入夹具日期 |
| app/src/test/java/cn/yanxu/study/engine/LearningFeaturesTest.kt | fix-closure | 四态文案 |
| app/src/test/java/cn/yanxu/study/data/AiUndoBasisTest.kt | fix-closure | 分片正反例 |
| app/src/test/java/cn/yanxu/study/data/QuizDraftRefreshTest.kt | fix-closure | 草稿身份 |
| app/src/test/java/cn/yanxu/study/data/AiScopeTest.kt | fix-closure | 序号与保护分开 |
| app/src/androidTest/java/cn/yanxu/study/AiScopeDeviceTest.kt | fix-closure | 第二张按查询顺序 |
| app/src/androidTest/java/cn/yanxu/study/ParallelAiBoundaryAuditDeviceTest.kt | fix-closure | 注入写不再落盘 |
| app/src/androidTest/java/cn/yanxu/study/AiActionDeviceTest.kt | fix-closure | 撤回正反例 |
| app/src/androidTest/java/cn/yanxu/study/AiScopeDeviceTest.kt | fix-closure | 序号指向本次查询的第二条 |
| app/src/androidTest/java/cn/yanxu/study/ParallelAiBoundaryAuditDeviceTest.kt | fix-closure | 注入反例改为安全期望 |
| app/src/test/java/cn/yanxu/study/data/QuizDraftRefreshTest.kt | fix-closure | 只改答案键时保留选择 |
| app/src/androidTest/java/cn/yanxu/study/Comprehensive20261022DeviceTest.kt | fix-closure | 审计类已在工作区，本线只在断言需要时改 |
| app/build.gradle.kts | fix-closure | 中文路径测试类路径；发版时才改版本号 |
| tools/package_validation.py | fix-closure | T06 |
| tools/test_package_validation.py | fix-closure | T06 正反例 |
| tools/sync_accepted_questions.py | fix-closure | 三题增量同步与自测 |
| tools/unicode_test_classpath.py | fix-closure | 类路径正反自测 |
| app/src/main/java/cn/yanxu/study/ui/MeScreen.kt | fix-closure | 安全副本按钮带上文件时间戳 |
| app/src/androidTest/java/cn/yanxu/study/PhoneGuardDeviceTest.kt | fix-closure | 失败时记下等待和前台 |
| app/src/androidTest/java/cn/yanxu/study/RealTimetableReplayTest.kt | fix-closure | 窗口收窄按单元核对 |
| app/src/androidTest/java/cn/yanxu/study/TaskQuizBindingFixture.kt | fix-closure | 首页焦点任务选择 |
| app/src/androidTest/java/cn/yanxu/study/NavigationTest.kt | fix-closure | 引导走真实焦点任务 |
| app/src/androidTest/java/cn/yanxu/study/StudyFlowDeviceTest.kt | fix-closure | 草稿走真实焦点任务 |
| app/src/androidTest/java/cn/yanxu/study/BookEntryDeviceTest.kt | fix-closure | 先打开 book-entry 再提交 |
| app/src/androidTest/java/cn/yanxu/study/TaskLargeFont206Test.kt | fix-closure | 大字号任务页改由 MainActivity 宿主 |
| app/src/androidTest/java/cn/yanxu/study/RestoreFailureUiDeviceTest.kt | fix-closure | 按本轮副本 ID 走失败后重选 |
| app/src/test/java/cn/yanxu/study/data/ParallelAiBoundaryAuditTest.kt | fix-closure | 序号断言与设备测试一致 |

其他路径，包括 `drafts/**`、`requirements/medium-plus-2026-10-21/**`、`dist/**`（发版前），本线不改。
