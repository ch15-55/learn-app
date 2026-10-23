# 本轮归属（首批 10 份考研基础缺卷 + 工具收口，2026-10-23）

基线提交 `634dcd5`（分支 `task/weekend-course-closure`），本轮分支 `task/foundation-quiz-first10`。
正式版仍是 **2.0.22 / versionCode 65**，本轮未改发行身份前不改。

## 我负责的路径

| 路径 | 负责线 | 状态 |
|---|---|---|
| `tools/rebuild_assets.py` | 本线（题库资产工具） | 修报告输出隔离，不改资产写入语义 |
| `tools/check_quiz_review_consistency.py`（新增） | 本线 | 答案 / 审校说明一致性闸门 |
| `tools/finalize_223_release.py`（新增） | 本线（发行收口） | 按本轮实测产物写 `dist/manifest.json`，与 `tools/finalize_222_release.py` 同一套口径 |
| `app/src/test/java/cn/yanxu/study/engine/QuizVolumeCoverageTest.kt` | 本线（清点工具） | 只**新增**一个导出真实 scope 输入的用例，不改既有两个用例的判定 |
| `app/src/test/java/cn/yanxu/study/engine/QuizVolumeCoverageTest.kt` 的 `knownMissingFoundation` | 本线 | 补一批卷后下调一档，写明来源 |
| `drafts/task-quizzes/h6-2026-10-22-math-001-s0/` 等本轮新增的 10 个源稿目录 | 本线（题库资产） | 新建 |
| `app/src/main/assets/horizon_task_quizzes.json` | 本线 | 由 `tools/rebuild_assets.py` 重建生成，不手改 |
| `app/src/main/assets/task_quizzes.json` | 本线 | 同上，由生成器产出 |
| `requirements/evidence/1.7.13-quiz-coverage.json` | 本线 | 同上，由生成器产出 |
| `requirements/foundation-quiz-first10-20261023/` | 本线 | 本轮 ownership / handoff / debt / 复核表 |
| `dist/manifest.json`、`dist/validation/2.0.23/`、`VERSIONING.md`、`README.md` | 本线（仅在本轮满足发行门禁后） | 达到门禁才动，否则保留已测试源码与候选 |

## 不是我的（不改、不删、不提交）

- `requirements/ai-ui-comfort/`（含 evidence/*.png）、`requirements/comprehensive-review-20261022/`、
  `requirements/project-audit-20261023/`、`requirements/prompt-after-release-2.0.22-20261023/`、
  `requirements/prompt-review-release-2.0.22-20261023/`：其他线的未跟踪文件，全程不动。
- `requirements/release-2.0.22-20261023/`、`requirements/weekend-course-closure-20261023/` 等已入库的历史记录：
  不改写。本轮结论只写在本目录。
- 周末 37 份题稿 `drafts/task-quizzes/_weekend_content/*.json` 与 37 份 `h6-weekend-*` 三件套：
  上一轮已逐题复核并交付，本轮**不做无差别重写**；只有新闸门在存量 185 题上抓到**新实错**时才局部改，
  且必须单独登记原因与差异。
- `tools/` 下与本轮无关的既有工具：不改行为。

## 实现说明

- `tools/check_quiz_review_consistency.py` 的正反例自测放在同一个工具的 `--self-test` 子命令里
  （受控夹具，随工具走），不另开 `tools/test_*.py`；原因是夹具要直接调用闸门内部的判定函数，
  拆成独立文件就得把内部接口公开成产品 API，代价大于收益。

## 开工状态

- 分支 `task/foundation-quiz-first10`，起点 `634dcd5`，工作区无他人已跟踪改动。
- 临时脚本与证据只进 `build/foundation-quiz-10-20261023/`。