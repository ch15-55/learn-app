# 2.0.7 证据索引

日期：2026-10-20。全部在本机 `F:\学习app`、`main` 分支上生成。

| 文件 | 内容 | 结果 |
|---|---|---|
| `unit-207.log` | `./gradlew :app:cleanTest :app:testDebugUnitTest` 的 Gradle 输出 | BUILD SUCCESSFUL；XML 汇总 66 类 / 473 例，0 失败 0 错误 0 跳过（原始 XML 在构建目录 `test-results/testDebugUnitTest`，未入库） |
| `device-207-batch.log` | 13 个仓库/设备套件一批：`AiActionConsistencyTest`、`AiActionNewToolsTest`、`AiChatLoopDeviceTest`、`DefaultQuizCoverageScanTest`、`Deep1711RepositoryTest`、`DefaultPlanQuizBindingTest`、`QuizIndependenceBoundsTest`、`ChatSplitMigrationTest`、`BackupRoundTripAiStateTest`、`Regression204BoundaryTest`、`Regression204QuizEvidenceTest`、`TaskQuizDeviceTest`、`RepositoryIntegrationTest` | `Starting 71 tests on yanxu-205-review(AVD) - 13`，`Finished 71 tests`，0 失败 0 跳过 |
| `device-207-ui.log` | 逐套件独立进程：`AiActionDeviceTest` 8、`ChatMultiAttachmentTest` 4（失败，设备归属不符）、`NavigationTest` 1、`StudyFlowDeviceTest` 2、`Visual170DeviceTest` 1、`Regression204UiTest` 4、`Round1710UiTest` 1、`TaskLargeFont206Test` 2、`Remediation203UiTest` 2 | 除 `ChatMultiAttachmentTest` 外全部通过；该套件失败原因是要求 AVD 名为 `yanxu-chat-multiselect`，不是产品缺陷 |
| `device-207-chat.log` | `ChatMultiAttachmentTest` 在专用 AVD `yanxu-chat-multiselect`（`emulator-5620`）重跑 | `Starting 4 tests` / `Finished 4 tests`，BUILD SUCCESSFUL |
| `quiz-coverage-207.txt` | `DefaultQuizCoverageScanTest` 输出的默认计划五题覆盖扫描 | 适用 56、已绑定 19、真实缺稿 37、范围错误 0、无范围 0、待重配 0 |
| `build-release-207.log` | `./gradlew :app:assembleRelease` | BUILD SUCCESSFUL（含 `lintVitalRelease`），产物 18,968,697 字节 |
| `screens/` | 设备截图（若有） | 本轮未单独截屏，目录为空时不入库 |

产物身份：`dist/YanXu.apk`，SHA-256 `ca91120dfca6c259e0ae64716e397e0cc97045e2f998149b7138fdb2b5555366`，安装后 `/data/app/.../base.apk` 哈希与之一致，签名证书沿用 `aeed2376…6f3c61ec9`。

设备：`emulator-5610` / `yanxu-205-review`（Android 13 / API33，破坏性用例传 `-e ownedAvd yanxu-205-review`）；`emulator-5620` / `yanxu-chat-multiselect` 仅用于聊天多图套件。

未入库：APK 本体（`.gitignore` 忽略 `dist/*.apk`）、完整数据库、设备原始 logcat、构建目录 XML。
