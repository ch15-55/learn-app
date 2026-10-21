# 2.0.18 整合发行批次 所有权表（2026-10-21 晚）

本轮是**整合发行**：把已提交的 R217 排程口径（`330de06`…`77f2d22`）与 PDF 舒适阅读（`8c395b1`）合到一个可发布的正式包，补真实设备验收与发行门禁证据。**不再新增功能，不再重写方案**；除非真实复验发现具体缺陷，否则不改已修好的排程。

## 本轮登记（只改这些）

| 路径 | 负责线 | 状态 | 备注 |
|---|---|---|---|
| `tools/release_input_hash.py` | 本轮（发行） | 新增 | 构建输入指纹：release / unit / device 三组文件数 + 组合 sha256，可复算 |
| `tools/package_validation.py` | 本轮（发行） | 修改 | 最小适配本轮真实证据模型（variant、设备、分阶段证据、APK 哈希核对）；不删断言、不伪造输出 |
| `tools/test_package_validation.py` | 本轮（发行） | 新增 | 发行门禁自测：一个合格例 + 缺证据/错哈希反例 |
| `app/src/androidTest/java/cn/yanxu/study/ExamFocusProcessRestartTest.kt` | 本轮（发行） | 新增 | 真正进程重启下的口径持久化（阶段一/二/三，宿主机 force-stop） |
| `app/src/androidTest/java/cn/yanxu/study/Upgrade218SeedTest.kt` | 本轮（发行） | 新增 | 在 2.0.17 正式包上播种真实数据（只用 2.0.17 已有 API） |
| `app/src/androidTest/java/cn/yanxu/study/Upgrade218VerifyTest.kt` | 本轮（发行） | 新增 | 升到 2.0.18 后读回同一份数据，核连续性与包身份 |
| `app/src/main/java/cn/yanxu/study/ui/AiChatScreen.kt` | 本轮（发行） | 修改 | **必要缺陷修复**（非新功能）：`lintDebug` 报 `StateFlowValueCalledInComposition`（组合期直接读 `vm.state.value`），改为 `collectAsStateWithLifecycle()` 收集；这是发行门禁 lint 0 error 的硬前置 |
| `requirements/release-2.0.18/*` | 本轮（发行） | 新增 | 本批次的收口记录与交接 |
| `dist/manifest.json`、`dist/YanXu.apk.sha256`、`dist/YanXu-debug.apk.sha256`、`dist/validation/2.0.18/**` | 本轮（发行） | 收口时改 | 只在门禁全绿后更新；APK 本体不进 Git |

## 不归本轮（只读，不提交）

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/androidTest/java/cn/yanxu/study/ParallelPdfReadingComfortTest.kt` | PDF 线 | **未提交、仍在改**（本轮构建时该文件处于中间态） |
| `app/src/main/java/cn/yanxu/study/ui/Pdf*.kt`、`ui/LocalMaterialPanel.kt` | PDF 线 | 已随 `8c395b1` 提交 |
| `drafts/**`、`requirements/medium-plus-2026-10-21/**`、`requirements/ai-ui-comfort/**` | 题目线 / UI 线 | 未提交，本轮不提交、不暂存、不移走、不覆盖 |
| `app/src/main/java/cn/yanxu/study/engine/**`、`data/**`、`ui/**`（R217 与 PDF 已提交部分） | R217 / PDF 线 | 本轮**不改**，只验证 |

## 本轮约束

- 只在 `F:\学习app` 工作；不复制项目、不新建 clone / worktree / 构建副本；临时产物只放 `build/`。
- 版本号：**2.0.18 / versionCode 61 已占号**，同批重建、补验不再升版。
- 发行门禁：`tools/package_validation.py` 的硬门禁缺真实证据时**保持旧 dist**，只留候选与具体失败，不写"已发布"。
- `dist/` 本地发行不等于 GitHub Release，也不等于对外分发。
