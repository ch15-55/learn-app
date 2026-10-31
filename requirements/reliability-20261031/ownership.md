# 本轮所有权

根会话 `01a18fd1-cc35-79f2-aa91-7dc5b746dc65`；串行；分支 `task/reliability-20261031`；基线 `4487046`。
已读取 RTK、AGENTS、AGENT_EXECUTION、GIT_WORKFLOW、VERSIONING。2026-10-31 开工：暂存区为空，无本轮相关已有修改，不制造空 checkpoint。同目录其他聊天 idle，无构建/模拟器进程。

- `app/src/main/java/cn/yanxu/study/data/BackupManager.kt`、`BackupAttachments.kt`、`PdfMaterial.kt`、备份容量工具：本线，修复与验证。
- `app/src/main/java/cn/yanxu/study/data/BackupRules.kt`：本线，恢复 PDF 引用数量与身份校验。
- `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt`、`data/Repository.kt`：本线，测量后最小刷新优化。
- `app/src/main/java/cn/yanxu/study/engine/` 小测绑定/覆盖逻辑、`app/src/main/assets/` 本轮缺卷资产：本线，按冻结七天合成档案核对后精确限定。
- `app/src/test/`、`app/src/androidTest/` 本轮相关测试：本线，容量/小测/性能/升级/AI/适配验证。
- 新增 `BackupSafetyRulesTest.kt`、`AiPhotoPickerDeviceTest.kt`、`ReliabilityUpgradeDeviceTest.kt`：本线，空目标安全副本、真实系统选图与附件升级身份。
- `ParallelBackupRecoveryDeviceTest.kt`：本线，将安全副本定位从文件时间改为本次新增身份，拒绝时钟回拨时误选旧副本。
- `.github/workflows/repository-hygiene.yml`、`app/build.gradle.kts`：本线，CI 与一次候选升版。
- `ARCHITECTURE.md`、`README.md`、`VERSIONING.md`、`requirements/reliability-20261031/`：本线，候选状态与证据交接。
- `build/reliability-20261031/`、正常模块 build：本线，临时工具/日志/合成夹具/APK；不上传。

保护开工既有的 `requirements/evidence/intensive-20261021/audit-table.*` 修改和全部既有未跟踪文件，不暂存、不清理、不提交。旧 `dist/` 正式包不覆盖。本轮无真实档案、真实模型、费用及 API Key 读取授权；仅合成数据、假传输、自有 AVD。正式包仍按 VERSIONING 原记录，本轮仅交付候选。
