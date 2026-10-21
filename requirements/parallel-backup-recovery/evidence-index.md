# 并行 B 线证据索引（备份恢复边界验收）

报告：[`backup-recovery-parallel-b-2026-10-21.md`](backup-recovery-parallel-b-2026-10-21.md)。
本索引只列**本轮实际产生**的证据；没有对应原始输出的结论不在这里。

## 1. 冻结输入

| 项 | 值 |
|---|---|
| 仓库 / 分支 | `https://github.com/ch15-55/learn-app` · `main` |
| 工作目录 | `F:\学习app`（未建副本、未建 worktree、未换分支） |
| 发行包（批次 1/1b/2） | `dist/YanXu.apk` · 2.0.14 / code 57 · SHA-256 `bcb798d15cc078dcb2b350466c8b1211f251de6ff073e464d5b90683bb7916cf` |
| 发行包（批次 4） | `dist/YanXu.apk` · 2.0.15 / code 58 · SHA-256 `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` |
| 证书 SHA-256（两者一致） | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` |
| 批次 3 本地包（**未发布**） | `F:\yanxu-build\743691007\app\outputs\apk\release\app-release.apk` · 2.0.15 / code 58 · SHA-256 `fcfdbbd7878d2091a8512f9894f44912eec484d41760d07a4629163aa45b8ec9` |
| 测试变体 | release 变体 androidTest（`-PyanxuTestBuildType=release`），与被测包同一签名证书 |
| 设备 | 自建合成 AVD `yanxu-par-b-backup` · API 33 · `ranchu` · `google/sdk_gphone64_x86_64/emu64x:13/TE1A.240213.009/12342917:userdebug/dev-keys` · 端口 5580 |
| 未接管 | `yanxu-205-review`（emulator-5610，运行中，全程未碰） |
| JDK | `F:\android-toolchain\jdk`（17.0.20.1）；系统 `JAVA_HOME` 指向 JDK 25，Gradle 8.11 的 Kotlin DSL 不支持，构建时按调用覆盖 |
| 构建输出目录 | `F:\yanxu-build\743691007`（项目既有输出目录，未另建副本） |
| 本轮改动 | `BackupManager.kt`（产品）、两个 `ParallelBackup*Test.kt`（测试）、本目录（文档） |

设备 base.apk SHA-256 在每批前后都核验：批次 1/1b/2 = `bcb798d1…`，批次 3 = `fcfdbbd7…`，批次 4 = `b14d89c5…`（前后一致）。

## 2. 原始运行输出

| 文件 | 批次 | 被测包 | 结果 | 说明 |
|---|---|---|---|---|
| `evidence/batch1-repo-layer-release-2.0.14.txt` | 1 | 2.0.14 | 7 例：2 过 5 败 | **首轮**，含 4 条夹具错误与 1 个真缺陷 D1；作为发现过程留档 |
| `evidence/batch1-ui-release-2.0.14-first-attempt.txt` | 1 | 2.0.14 | 2 例：0 过 2 败 | **首轮**，失败原因是测试框架（Compose 语义树未注册 / 列表项未合成），**不是**产品缺陷 |
| `evidence/batch1b-ui-release-2.0.14-passed.txt` | 1b | 2.0.14 | **2/2 通过** | 真实系统选择器取消 + 真实恢复预览取消 |
| `evidence/batch2-repo-release-2.0.14.txt` | 2 | 2.0.14 | 7 例：**6 过 1 败** | 修好夹具后重跑；唯一失败 = D1「恢复失败后预览暂存必须释放」 |
| `evidence/batch3-repo-local-release-2.0.15.txt` | 3 | 本地自建 release | **7/7 通过** | 含 D1 修复的本地包；**不是发行包** |
| `evidence/batch3-ui-local-release-2.0.15.txt` | 3 | 本地自建 release | **2/2 通过** | 同上 |
| `evidence/batch4-repo-published-2.0.15.txt` | 4 | **已发行 2.0.15** | **7/7 通过** | D1 修复在已发行包上的直接复验 |
| `evidence/batch4-ui-published-2.0.15.txt` | 4 | **已发行 2.0.15** | **2/2 通过** | 同上 |

全部 9 个用例在批次 4（已发行 2.0.15）上通过，合计 **9/9**。

## 3. 用例 → 场景映射

| 用例 ID | 入口类型 | 场景 | 批次 2（2.0.14） | 批次 4（2.0.15） |
|---|---|---|---|---|
| `b01FullRoundTripKeepsDomainValuesAndRealAttachments` | 仓库层（导出→预览→恢复→关库重开） | 领域值 + 三类附件 SHA + 照片可解码 + PDF 可打开 | 通过 | 通过 |
| `b02DiscardingPreviewLeavesLibraryUnchangedAndReleasesStaging` | 仓库层（`discard`） | 丢弃预览不改库、不留半成品 | 通过 | 通过 |
| `b02SystemCreateDocumentCancelLeavesLibraryUnchanged` | **真实 UI + 真实系统选择器** | DocumentsUI 前台→按返回取消 | 通过（批次 1b） | 通过 |
| `b02RestorePreviewCancelFromUiLeavesLibraryUnchanged` | **真实 UI**（安全副本按钮→确认框→取消） | 恢复预览取消不改库、释放暂存 | 通过（批次 1b） | 通过 |
| `b03InvalidPackagesAreRejectedWithoutTouchingTheLibrary` | 仓库层（构造 6 种坏包） | 缺附件/截断/篡改/清单缺条/导出缺附件/缺损标记+篡改 | 通过 | 通过 |
| `b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen` | **故障注入**（目录不可写→受控 I/O 失败） | 库/附件完整 + 重开可读 + 暂存释放 | **失败（D1）** | 通过 |
| `b05SafetyCopyCanBeRestoredBackToStateA` | 仓库层（真实安全副本） | A↔B 双向撤回 + 只读预览不改当前库 | 通过 | 通过 |
| `b05IncompleteSafetyCopyIsMarkedAndNotFakedAsComplete` | 仓库层（缺损安全副本） | 缺损标记 + 如实呈现限制 + 不伪造附件 | 通过 | 通过 |
| `b06CredentialsStayOutOfZipAndTempFilesAreReleased` | 仓库层（运行时哨兵值） | 密钥不入 ZIP/清单/偏好 + 临时文件收尾 | 通过 | 通过 |

## 4. 覆盖边界（未跑 / 未覆盖，如实记录）

| 项 | 状态 |
|---|---|
| 断电 / 杀进程 / 磁盘写满导致的中断 | **未覆盖**（只覆盖受控 I/O 异常） |
| 一般缓存清理功能（`StorageAudit.clearCache`） | **未跑**（本报告不宣称它通过） |
| PDF 阅读器 / OCR / 性能 | 不在本轮范围 |
| 真实手机 | 未跑（全程合成 AVD） |
| 换机、跨版本迁移、超大附件体量 | 未跑 |
| 真实模型请求 | **0 次** |

## 5. 本轮不主张

用例通过数不替代备份安全结论；不宣告 8.5 或全部需求完成；未改权威 65 条矩阵、
`dist/`、`VERSIONING.md`、`GIT_WORKFLOW.md`、`app/build.gradle.kts`。
