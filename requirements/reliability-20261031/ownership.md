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
- `ParallelBackupCancelUiDeviceTest.kt`：本线，同步当前独立备份/安全副本页面入口；系统选择器与返回采用有界实际等待，保留取消后全部身份/暂存断言。
- `AiUiComfortDeviceTest.kt`：本线，明确请求横竖屏并等待真实字号/方向配置，防止仅写旋转设置却把竖屏截图误称横屏。
- `app/src/main/java/cn/yanxu/study/ui/AiChatScreen.kt`：本线，API36 实际截图发现横屏 IME 遮挡后，按真实可用高度局部压缩固定区；测试读取原生 IME 边界并检查完整触摸区。
- `drafts/task-quizzes/h6-2026-10-31-english-129-s0/`：本线，公开可靠知识来源的词根概念首步五题，非教材原题、不捏造页码。
- `drafts/task-quizzes/h6-2026-10-22-math-001-s0/{manifest.json,questions.json,review.md}`：本线，修正当前范围已发现的 q2 端点选项错误，保留其他题与历史成绩。
- `tools/rebuild_assets.py`、`requirements/evidence/1.7.13-quiz-coverage.json`：本线，来源新增一卷/五题后的精确数量闸门及生成账本；不动既有 intensive-20261021 他人审计表。
- `drafts/task-quizzes/h6-2026-10-27-cs-097-s0/{manifest.json,questions.json,review.md}`：本线，当前七天内 q4 与未来卷题干重复，补具体兼容接口情境，保持判分和历史快照。
- `.github/workflows/repository-hygiene.yml`、`app/build.gradle.kts`：本线，CI 与一次候选升版。
- `ARCHITECTURE.md`、`README.md`、`VERSIONING.md`、`requirements/reliability-20261031/`：本线，候选状态与证据交接。
- `build/reliability-20261031/`、正常模块 build：本线，临时工具/日志/合成夹具/APK；不上传。

## 2026-10-31 D1/D2/D3 补修批次（同一分支续作）

参考检查点 `ccb0f77`，实际基线为已提交的 `83b636e`（本分支本地已提交、未推送）。本批次只处理 D1/D2/D3、
旧内部副本摘要校验文档与新候选证据；不扩题库、UI、排程、性能，剩余六份来源不足小测继续缺卷。

- `app/src/main/java/cn/yanxu/study/data/BackupManager.kt`：本线，D1 内部容量例外与空间预检、D2 失败/取消保留有效副本并立即收敛。
- `app/src/main/java/cn/yanxu/study/data/BackupSafetyPolicy.kt`：本线，本应用当前命名副本的识别与收敛范围（旧格式副本不由应用删除）。
- `app/src/main/java/cn/yanxu/study/data/BackupLimits.kt`、`BackupAttachments.kt`：本线，容量常量、`.part` 标记与 D3 严格解析。
- `app/src/main/java/cn/yanxu/study/ui/MeScreen.kt`：本线，恢复入口按副本序号排序展示，不再按文件时间猜最新一份。
- `app/src/androidTest/java/cn/yanxu/study/BackupBoundaryDeviceTest.kt`：本线（新建），D1/D2/D3 边界反例。
- `app/src/androidTest/java/cn/yanxu/study/LargePdfBackupDeviceTest.kt`：本线，D2 失败/取消断言改为"保留有效副本 + 当场收敛"。
- `app/src/test/java/cn/yanxu/study/data/BackupSafetyPolicyTest.kt`：本线，收敛范围纯逻辑反例。
- `requirements/parallel-core-20261031/backup-protocol.md`、`ARCHITECTURE.md`：本线，先冻结协议再改实现，D2 留存语义与实现一致。
- `build/parallel-core-20261031/run_round2_matrix.ps1`：本线，设备矩阵脚本（空间预检 + 受影响回归类），临时工具不上传。

保护开工既有的 `requirements/evidence/intensive-20261021/audit-table.*` 修改和全部既有未跟踪文件，不暂存、不清理、不提交。

保护开工既有的 `requirements/evidence/intensive-20261021/audit-table.*` 修改和全部既有未跟踪文件，不暂存、不清理、不提交。旧 `dist/` 正式包不覆盖。本轮无真实档案、真实模型、费用及 API Key 读取授权；仅合成数据、假传输、自有 AVD。正式包仍按 VERSIONING 原记录，本轮仅交付候选。
