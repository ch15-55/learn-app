# 本轮所有权

本轮主线由 mavis 接手续作（codex 已完成图片链路主体与授权线改造后额度中断）。
分支 `task/ai-image-reliability-20261027`；基线 `b4ed0cc`。

- app/src/main/java/cn/yanxu/study/engine/AiWire.kt、data/AiClient.kt 和相关测试：主线（codex 已改，主线续审）
- app/src/main/java/cn/yanxu/study/ui/AiChatScreen.kt、StudyViewModel.kt 及相关测试：主线（codex 已改，主线续审）
- app/src/main/java/cn/yanxu/study/ui/MaterialSearchDialog.kt、TimetableImportScreen.kt 及相关测试：图片入口线（codex 已改，主线续审）
- app/src/main/java/cn/yanxu/study/data/AiActions.kt、app/src/test/ 与 app/src/androidTest/ 中相关权限测试：授权线（codex 已改，主线修复裸动词回退）
- app/src/main/java/cn/yanxu/study/data/AiScope.kt：主线，同名对象解析（codex 已改）
- app/src/main/java/cn/yanxu/study/data/ChatRecords.kt、engine/AiAnalysis.kt、ui/AiSettingsScreen.kt：主线，图片规则与错误提示
- app/build.gradle.kts、VERSIONING.md、README.md：主线，未发布源码版本标记
- app/src/test/java/cn/yanxu/study/data/AiImageFlowTest.kt：图片链路测试线（codex 已建，主线扩充聊天与错误分支）
- app/src/androidTest/java/cn/yanxu/study/AiImageReliabilityDeviceTest.kt：主线，本轮新建设备用例
- app/src/androidTest/java/cn/yanxu/study/AiChatLoopDeviceTest.kt：聊天测试线（codex 已改）
- requirements/ai-image-reliability-20261027/：主线，交接与所有权

各线只改本行；共享文件的修改由主线处理。其他工作区改动归属不明，保持原样。
不属于本轮、未改动、未提交：`requirements/evidence/intensive-20261021/audit-table.*`、
`requirements/ai-ui-comfort/`、`requirements/project-audit-20261023/`、
`requirements/prompt-*2026102[3-7]/`、`requirements/startup-review-20261024/`、
`requirements/comprehensive-review-20261022/prompt-*` 等未跟踪目录。
- app/src/main/java/cn/yanxu/study/ui/AiActionCard.kt、app/src/androidTest/java/cn/yanxu/study/AiUiComfortDeviceTest.kt：主线，接手者已有界面适配与测试；续审中
- 续作授权线：AiActions.kt、AiScopeTest.kt、ParallelAiBoundaryAuditDeviceTest.kt，修复材料名词误授写入并加反例
- 续作界面线：AiChatScreen.kt、AiUiComfortDeviceTest.kt，修复浮层抢点击及窄屏可用性
- app/src/androidTest/java/cn/yanxu/study/AiImageConsentDeviceTest.kt：图片确认测试线，合成图片与假传输
- app/src/main/java/cn/yanxu/study/data/AiActionRepository.kt：授权线，带材料时校验工具领域和动作与用户原话一致
