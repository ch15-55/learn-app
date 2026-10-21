# 证据索引：恢复失败界面、发行来源与真实 AI 最小收口（2026-10-21）

报告：[`../../acceptance-integration-restore-ui-and-real-ai.md`](../../acceptance-integration-restore-ui-and-real-ai.md)。
本索引只列**本轮实际产生**的证据；没有对应原始输出的结论不在这里。

## 1. 冻结输入

| 项 | 值 |
|---|---|
| 仓库 / 分支 | `https://github.com/ch15-55/learn-app` · `main` |
| 工作目录 | `F:\学习app`（未建副本、未建 worktree、未换分支） |
| 修复前正式包 | `dist/YanXu.apk` · 2.0.15 / code 58 · SHA-256 `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` · 19,083,396 字节 |
| 本轮正式包 | `dist/YanXu.apk` · **2.0.16 / code 59** · SHA-256 `4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e` · 19,083,394 字节 |
| 证书 SHA-256（两者一致） | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` |
| 产品源码提交 | `a39607ed1e814bec9d29107587d1b8ac8db429e6`（D2 修复 + 版本号 2.0.16/code 59） |
| 设备 | 本轮自建 AVD `yanxu-int-restore` · API 33 · `ranchu` · `sdk_gphone64_x86_64` · 端口 5690 |
| 未接管 | `emulator-5610`（`yanxu-205-review`）——属于别的进程，全程未 stop / install / 清库 |
| JDK | `C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`（17.0.20.1）；系统 `JAVA_HOME` 指向 JDK 25，构建时按调用覆盖 |
| 构建输出目录 | `F:\yanxu-build\int-restore-ui`（项目既有输出目录，未另建副本） |
| 本轮产品改动 | `ui/MeScreen.kt`（恢复确认改走 `actResult` + 重复点击保护 + 前置条件分离）、`app/build.gradle.kts`（版本号） |
| 本轮测试 | `RestoreFailureUiDeviceTest.kt`（新增）、`RestoreUpgradeContinuityDeviceTest.kt`（新增） |

设备 base.apk SHA-256 逐次核验：升级前 = `b14d89c5…a8775fe`（与 dist 一致）；升级后 = `4dfa899a…58a4e`（与本地产物一致）。

## 2. 原始运行输出

| 文件 | 阶段 | 被测包 | 结果 | 说明 |
|---|---|---|---|---|
| `before-fix-d2-ui.txt` | 修复前 | 2.0.15 + D2 修复**未生效**（`MeScreen.kt` 临时还原成旧写法） | 2 例：0 过 2 败 | **D2 的原始失败证据**：确认框不关闭、失败原因不可理解、重复点击真的启动了第二次恢复（出现「这次恢复预览已经失效」） |
| `after-fix-2.0.16-device.txt` | 修复后 | **已发行 2.0.16** | **11/11 通过**（`OK (11 tests)`） | `RestoreFailureUiDeviceTest` 2 + `ParallelBackupCancelUiDeviceTest` 2 + `ParallelBackupRecoveryDeviceTest` 7 |

原始输出目录：`requirements/evidence/integration-restore-ui-20261021/`。

## 3. 用例 → 场景映射（修复后，跑在 2.0.16 正式包上）

| 用例 | 场景 | 结果 |
|---|---|---|
| `RestoreFailureUiDeviceTest.restoreFailureClosesConfirmShowsReasonAndAllowsReselect` | 受控恢复失败 → 确认框关闭 / 失败原因 / 「重新选择备份」/ 不显示「备份已恢复」/ 忙碌结束 / 领域值与附件不变 / 暂存已释放 / 重复点击不启动第二次恢复 / **重新选择后成功恢复** | 通过 |
| `RestoreFailureUiDeviceTest.timerNotPausedKeepsPreviewValidAndDoesNotStartRestore` | 「计时未暂停」前置拒绝：确认框保留、预览仍有效、不生成安全副本、领域值不变；暂停后同一预览完成恢复 | 通过 |
| `ParallelBackupCancelUiDeviceTest.b02SystemCreateDocumentCancelLeavesLibraryUnchanged` | 真实系统创建文档选择器取消 | 通过 |
| `ParallelBackupCancelUiDeviceTest.b02RestorePreviewCancelFromUiLeavesLibraryUnchanged` | 真实 UI 恢复预览取消 | 通过 |
| `ParallelBackupRecoveryDeviceTest`（7 例） | B01 完整往返 / B02 丢弃预览 / B03 六种坏包拒绝 / B04 受控失败后暂存释放 / B05 安全副本可撤回 / B05 缺损副本如实标注 / B06 凭据排除与临时文件收尾 | 通过 |
| `RestoreUpgradeContinuityDeviceTest#seedStateOnOldPackage` | 在**已发行 2.0.15** 上写入本轮合成夹具并存快照 | 通过 |
| `RestoreUpgradeContinuityDeviceTest#verifyStateAfterInPlaceUpgrade` | 在**2.0.16** 上逐项读回同一夹具（内容级比对 + 附件可用性） | 通过 |

## 4. 覆盖边界（未跑 / 未覆盖，如实记录）

| 项 | 状态 |
|---|---|
| 真实 DeepSeek 回合（RAI01 / RAI02 两条原始自然指令） | **未跑**（本轮无可安全提供的凭据；生成请求 0 次、token 0、账单未读取 → 费用未知） |
| 真实识图、真实题图/课表/PDF 全流程 | 未跑 |
| 全量应用回归 / 全 UI 点击旅程 | 未跑 |
| 单元测试 | 本轮未跑（AI 实现未改动；2.0.15 的 39 项不继承为本包验证） |
| `tools/package_validation.py` 完整历史发布门禁 | 未跑（改用 aapt2 badging / apksigner / zipalign / 安装后 base.apk 摘要独立核验） |
| 断电 / 杀进程 / 磁盘写满导致的中断 | **未覆盖**（只覆盖受控 I/O 异常） |
| 一般缓存清理功能（`StorageAudit.clearCache`） | 未跑 |
| 物理设备 / TalkBack / 性能分位 | 未跑 |
| 换机、跨版本迁移、超大附件体量 | 未跑 |
| 历史升级链（多种历史版本连跳） | 未跑（只覆盖 2.0.15 → 2.0.16 一条合成夹具链） |

## 5. 本轮不主张

用例通过数不替代全 App 验收结论；不宣告 8.5 或全部需求完成；不改权威 65 条矩阵；
不把 2.0.15 的 9 项历史设备用例算作 2.0.16 的验证；不宣称 2.0.15 是干净构建或可复现。
