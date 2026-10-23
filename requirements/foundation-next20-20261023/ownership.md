# 本轮归属（统一基础缺卷口径 + 续补 20 份基础卷，2026-10-24）

基线提交 `9d39a087c26108fa388a96c224699e8795681e50`（分支 `task/foundation-quiz-first10`）。
正式版仍是 **2.0.23 / versionCode 66**；本轮未满足发行门禁前不改发行身份。

## 我负责的路径

| 路径 | 负责线 | 状态 |
|---|---|---|
| `app/src/test/java/cn/yanxu/study/engine/FoundationUnitClassification.kt`（新增） | 本线（统计口径） | 基础单元分类协议 |
| `app/src/test/java/cn/yanxu/study/engine/FoundationUnitClassificationTest.kt`（新增） | 本线 | 上项的正反例自测 |
| `app/src/test/java/cn/yanxu/study/engine/ScheduleBalanceWorkloadTest.kt` | 本线 | `foundationUnits` 改用权威台账 + 分类；新增集合对账用例 |
| `app/src/test/java/cn/yanxu/study/engine/QuizVolumeCoverageTest.kt` | 本线 | 落盘完整基础单元集合，供集合差核对；不改既有判定 |
| `tools/verify_schedule_balance.py` | 本线 | 新增两工具单元集合对账 + 自测反例 |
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

## 开工状态

- 分支 `task/foundation-quiz-first10`，起点 `9d39a08`，工作区无他人已跟踪改动。
- 临时脚本与证据只进 `build/foundation-next20-20261023/`。
