# 并行B 冻结题稿独立复核 —— 所有权表

> 依据 `AGENT_EXECUTION.md` 第 2 节。本线只改本目录内的文件，源稿、三件套、中心台账、
> 总清单、assets、App 代码、他人工具与报告全部只读。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `requirements/parallel-frozen-question-review/freeze_index.py` | 并行B（独立复核） | 本轮新增 |
| `requirements/parallel-frozen-question-review/check_batch_01_ids.py` | 并行B（独立复核） | 本轮新增 |
| `requirements/parallel-frozen-question-review/freeze-index.json` | 并行B（独立复核） | 本轮新增（生成物） |
| `requirements/parallel-frozen-question-review/batch-01-freeze.md` | 并行B（独立复核） | 本轮新增 |
| `requirements/parallel-frozen-question-review/ownership.md` | 并行B（独立复核） | 本轮新增 |
| `requirements/parallel-frozen-question-review/findings/part-1.md` | 子 Agent A（part-1，13 题） | 待交付 |
| `requirements/parallel-frozen-question-review/findings/part-2.md` | 子 Agent B（part-2，12 题） | 待交付 |
| `requirements/parallel-frozen-question-review/findings/part-3.md` | 子 Agent C（part-3，12 题） | 待交付 |
| `requirements/parallel-frozen-question-review/findings/part-4.md` | 子 Agent D（part-4，13 题） | 待交付 |
| `requirements/parallel-frozen-question-review/findings/summary.md` | 并行B（父会话） | 待交付 |
| `requirements/parallel-frozen-question-review/handoff.md` | 并行B（父会话） | 待交付 |
| `build/parallel-frozen-review/` | 子 Agent C（C++ 编译临时产物，已被 .gitignore 排除） | 临时 |

## 只读清单（不属于本线，不得修改）

- `drafts/quiz-rework/**`、`drafts/task-quizzes/**`：源稿，题目线保有唯一修改权。
- `requirements/medium-plus-2026-10-21/ledger/**`：中心台账。
- `requirements/medium-plus-2026-10-21/known-defect-handoff.json`：曾错答案键台账。
- `app/src/main/assets/**`、App 源码：App 线与发行线。
- `tools/**`：他人工具，本线不改动。

## 并发与提交

- 本线 4 个直接子 Agent 互斥题号，互不写同一文件。
- 子 Agent 不暂存、不提交、不推送；父会话统一提交。
- 父会话统一提交前运行 `python tools/git_backup_check.py`。
