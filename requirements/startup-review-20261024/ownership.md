# 本轮归属（启动性能核验，2026-10-24）

基线：仓库 `https://github.com/ch15-55/learn-app.git`，本机 `F:\学习app`。
本轮分支：`task/startup-review-20261024`（起点 `48b440e`，即 2.0.25 候选线当时的尖端）。
本轮**只做核验与报告**：不改产品代码、不升版、不发包、不动发行文件。

## 我负责的路径

| 路径 | 负责线 | 状态 |
|---|---|---|
| `requirements/startup-review-20261024/ownership.md`（新增） | 本线（启动性能核验） | 本轮归属登记 |
| `requirements/startup-review-20261024/handoff.md`（新增） | 本线 | 交接：可复算数字、在飞任务、未验项、接手第一步 |
| `requirements/startup-review-20261024/report.md`（新增） | 本线 | 精简报告：真实原因、调用链、耗时来源、最小修复位置 |
| `build/startup-review-20261024/`（不入库） | 本线 | 原始日志、测量脚本、构建槽位、诊断取证 |

## 明确不碰的（不改、不删、不提交、不 reset）

- `app/src/main/java/cn/yanxu/study/**`：**产品源码一行不改**（含 `ui/StudyViewModel.kt`、`data/Repository.kt`、
  `data/TaskRollover.kt`、`data/TaskQuizzes.kt`、`ui/TaskQuizPanel.kt`、`ui/TaskTimerService.kt`、
  `ui/Root.kt`、`ui/TodayScreen.kt`、`ui/TaskScreen.kt`、`ui/Components.kt`）。本轮只读、只引用行号。
- `app/src/androidTest/java/cn/yanxu/study/StartupBusyProfileDeviceTest.kt`：**另一条线提交的测量用例**
  （提交 `48b440e`）。本轮**只运行、不修改、不提交**它。
- `app/src/main/assets/**`：资产不改、不重建。
- `dist/**`、`VERSIONING.md`、`README.md`、`app/build.gradle.kts`：**发行身份与版本不动**（本轮不升版、不发包）。
- `tools/finalize_release.py`、`tools/test_finalize_release.py`、
  `requirements/foundation-next20b-20261024/ownership.md`、
  `requirements/foundation-next20-20261023/handoff.md`、`requirements/foundation-next20-20261023/debt.md`：
  其他线当前未提交的改动，**不提交、不 reset、不清理**。
- `requirements/ai-ui-comfort/`、`requirements/comprehensive-review-20261022/`、
  `requirements/project-audit-20261023/`、`requirements/prompt-*/`：其他线未跟踪文件，全程不动。

## 包身份口径（本轮硬约束）

| 角色 | 文件 | SHA-256 | 说明 |
|---|---|---|---|
| **被测应用（正式包）** | `dist/YanXu.apk` | `4615871e3cff494d35bdfeb88d4ab6777f09aa909c2472b503f1e29f05b3b12d` | 2.0.24 / versionCode 67，`VERSIONING.md` 记载的正式包；20,603,954 字节 |
| 测量夹具（仪器） | `build/startup-review-20261024/slot-release/app/outputs/apk/androidTest/release/app-release-androidTest.apk` | `68f332bb64af1f8c2612f39ff1c80885e3c101c0a8aecb0efa15b8e42b78bc53` | 只含测量代码，不含产品逻辑；与正式包同签名（证书 `aeed2376…`） |

- 2.0.25 候选包（`build/foundation-next20b-20261024/.../app-release.apk`，SHA-256 `b3a2ca13…`）**未安装、未参与任何测量**。
- 运行时证据只来自上表第一行；源码引用同时给出「2.0.24 提交 `45fbc32`」与「本轮尖端」两处行号，并附差异核对结论。

## 设备归属

- 本轮独占模拟器：AVD `yanxu-startup-review-20261024`（Android 13 / API 33 / google_apis x86_64，4 核、1536M），
  串口 `emulator-5588`，端口 5588。
- 破坏性操作（清库播种）只发生在这台自己创建的 AVD 上。
- `emulator-5782`（`yanxu-center-final-20261022`）是其他线的设备，本轮**不安装、不清库、不复用**。

## 开工状态

- 开工时检出分支：`task/foundation-next20b-20261024`（其他线），工作区有其他线未提交改动 → 本轮**不切分支、不 reset**。
- 本轮的提交通过独立临时索引落在 `task/startup-review-20261024` 上（不动共享检出的 HEAD），原因见 `handoff.md`。
- 临时产物只进 `build/startup-review-20261024/`（已被 `.gitignore` 的 `**/build/` 排除，不入库）。
