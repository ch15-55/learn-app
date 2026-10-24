# 本轮归属（统一基础缺卷口径 + 续补 20 份基础卷，2026-10-24）

基线提交 `9d39a087c26108fa388a96c224699e8795681e50`（分支 `task/foundation-quiz-first10`）。
正式版仍是 **2.0.23 / versionCode 66**；本轮未满足发行门禁前不改发行身份。

## 我负责的路径

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/test/java/cn/yanxu/study/engine/FoundationUnitClassification.kt`（新增） | 本线（统计口径） | 基础单元分类协议 |
| `app/src/test/java/cn/yanxu/study/engine/FoundationUnitClassificationTest.kt`（新增） | 本线 | 上项的正反例自测 |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleBalanceWorkloadTest.kt` | 本线 | `foundationUnits` 改用权威台账 + 分类；新增集合对账用例 |
| `app/src/test/java/cn/yanxu/study/engine/QuizVolumeCoverageTest.kt` | 本线 | 落盘完整基础单元集合，供集合差核对；20 个新单元的正常入口绑定用例 |
| `app/src/test/java/cn/yanxu/study/engine/TaskScopeQuizTest.kt` | 本线 | 补卷后失效的前提改写成不依赖缺口的等价判定 |
| `app/src/androidTest/java/cn/yanxu/study/Next20FoundationQuizClosureDeviceTest.kt`（新增） | 本线（设备级学习路径） | 20 个单元的生成→持久化→取 5 题→提交→错题→重开读回 |
| `app/src/androidTest/java/cn/yanxu/study/Next20FoundationQuizUiDeviceTest.kt`（新增） | 本线 | 界面上用资产里那五题作答、提交、看解析、重开读回成绩 |
| `app/src/androidTest/java/cn/yanxu/study/Upgrade224VerifyTest.kt`（新增） | 本线 | 2.0.23→2.0.24 覆盖升级后的读回 + 20 份新卷在装机资产里可用 |
| `app/src/androidTest/java/cn/yanxu/study/QuizRetryUiDeviceTest.kt` | 本线（改既有用例） | 只改**用例健壮性**：断言前先滚出来、点击后补 `waitForIdle()`；断言内容一条没放宽 |
| `app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt` | 本线（设备验收暴露的既有缺陷） | Compose 观察到的计时状态改回主线程写；不改变计时口径与落盘逻辑 |
| `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt` | 本线（同上） | `state` 的赋值从 IO 块里挪到主线程；快照仍在 IO 线程算，行为不变 |
| `tools/verify_schedule_balance.py` | 本线 | 新增两工具单元集合对账 + 自测反例 |
| `tools/finalize_224_release.py`（新增） | 本线（发行） | 2.0.24 发行清单收口，与 2.0.23 那份同一套口径 |
| `drafts/task-quizzes/h6-2026-10-2*-*/` 等本轮新增的 20 个源稿目录 | 本线（题库资产） | 新建 |
| `app/src/main/assets/horizon_task_quizzes.json` | 本线 | 由 `tools/rebuild_assets.py` 重建生成，不手改 |
| `app/src/main/assets/task_quizzes.json` | 本线 | 同上，由生成器产出 |
| `requirements/evidence/1.7.13-quiz-coverage.json` | 本线 | 同上，由生成器产出 |
| `requirements/foundation-next20-20261023/` | 本线 | 本轮 ownership / handoff / debt / 单元清单 |
| `dist/manifest.json`、`dist/validation/2.0.24/`、`VERSIONING.md`、`README.md` | 本线（仅在本轮满足发行门禁后） | 达到门禁才动，否则保留已测试源码与候选 |

## 不是我的（不改、不删、不提交）

- `requirements/ai-ui-comfort/`（含 evidence/*.png）、`requirements/comprehensive-review-20261022/`、
  `requirements/project-audit-20261023/`、`requirements/prompt-after-release-2.0.22-20261023/`、
  `requirements/prompt-review-release-2.0.22-20261023/`、
  `requirements/prompt-foundation-next20-20261023/`：其他线的未跟踪文件，全程不动。
- `requirements/release-2.0.23-20261023/`…等已入库的历史记录：不改写。本轮结论只写在本目录。
- 周末 37 份题稿 `drafts/task-quizzes/_weekend_content/*.json` 与 37 份 `h6-weekend-*` 三件套：
  上一轮已逐题复核并交付，本轮**不做无差别重写**；只有新闸门在存量上抓到**新实错**时才局部改，
  且必须单独登记原因与差异。
- `tools/` 下与本轮无关的既有工具：不改行为。
- `app/src/main/java/cn/yanxu/study/ui/Components.kt`、`app/src/androidTest/java/cn/yanxu/study/NavigationTest.kt`、
  `app/src/test/java/cn/yanxu/study/SubjectNamesTest.kt`、`app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt`、
  `app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt`、`app/src/androidTest/java/cn/yanxu/study/UsabilityFlowDeviceTest.kt`、
  `tools/check_device_compatibility.py`、`tools/test_device_compatibility.py`、
  `requirements/device-compatibility-20261023/`、`requirements/device-evidence-hardening-20261024/`、
  `requirements/usability-20261024/`：其他线的未提交改动，**不提交、不 reset、不清理**。
  注意：这些改动**都被构建进了候选包**（构建时工作区带着它们），
  发行清单与交接里如实登记这条差异，不写「0 差异」。

## 开工状态

- 分支 `task/foundation-quiz-first10`，起点 `9d39a08`，工作区无他人已跟踪改动。
- 临时脚本与证据只进 `build/foundation-next20-20261023/`。

## 2026-10-24 追加登记（设备验收阶段新增的归属）

| 路径 | 负责线 | 状态 |
|---|---|---|
| `build/foundation-next20-20261023/run-device-acceptance-224.ps1` | 本线 | 2.0.23 播种 → 覆盖升级 → 读回 → 全套件 |
| `build/foundation-next20-20261023/run-quizretry-ab.ps1` | 本线 | 跨版本受控 A/B：判定 QuizRetryUi 失败是否本轮引入 |
| `build/foundation-next20-20261023/run-baseline-223-check.ps1` | 本线 | 已发布 2.0.23 上的同一条用例对照 |
| `build/foundation-next20-20261023/run-spot-check.ps1` | 本线 | 定点复跑：只验本轮改动的两处用例 |
| `build/foundation-next20-20261023/read_results.py` | 本线 | 按 JUnit XML / lint XML 重算数字 + APK 摘要 |
| `build/foundation-next20-20261023/validation-2.0.24/` | 本线 | 设备验收原始输出（逐份 .txt） |
| `app/src/androidTest/java/cn/yanxu/study/Next20QuizSubmitDiagnosisTest.kt` | 本线 | **一次性诊断探针，取证后已删除**，不留在主干 |
