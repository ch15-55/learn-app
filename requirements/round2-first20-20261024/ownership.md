# 本轮归属（round2-first20-20261024，2026-10-24）

本轮根会话：`task/round2-first20-20261024`。
基点：`origin/task/foundation-next20b-20261024` @ `2405fea8b923003215416a5d6d0ca65947820b5b`
（该提交已推送，含本轮复算所用的 493 卷资产）。
本轮**不推 main**、不建副本 / 镜像 / worktree、不外迁 buildRoot。

本轮范围：**只交独立题稿**（20 份五题卷的三件套）。按用户指示，
**不接管基础补卷、App 运行时资产接入与发行**：不改 `app/**`、不改运行时资产、
不改生成器常量、不改版本号、不改 README、不改 dist。资产由中心统一接入。

## 一、我在本轮负责并可以改动的路径

| 路径 | 负责线 | 范围 |
|---|---|---|
| `requirements/round2-first20-20261024/` | 本轮 | 归属、交接、欠账、选取与复算说明 |
| `drafts/task-quizzes/h6-2026-12-04-math-050-r2-0-1/` | 本轮 | 二轮缺卷第 1 份三件套 |
| `drafts/task-quizzes/h6-2026-12-07-math-057-r2-0-1/` | 本轮 | 第 2 份 |
| `drafts/task-quizzes/h6-2026-12-10-math-052-r2-0-1/` | 本轮 | 第 3 份 |
| `drafts/task-quizzes/h6-2026-12-10-math-058-r2-0-1/` | 本轮 | 第 4 份 |
| `drafts/task-quizzes/h6-2026-12-17-math-060-r2-0-1/` | 本轮 | 第 5 份 |
| `drafts/task-quizzes/h6-2026-12-23-math-062-r2-0-1/` | 本轮 | 第 6 份 |
| `drafts/task-quizzes/h6-2027-01-01-math-065-r2-0-1/` | 本轮 | 第 7 份 |
| `drafts/task-quizzes/h6-2027-01-05-cs-097-r2-1-0/` | 本轮 | 第 8 份 |
| `drafts/task-quizzes/h6-2027-01-06-math-001-r2-0-1/` | 本轮 | 第 9 份 |
| `drafts/task-quizzes/h6-2027-01-07-cs-083-r2-0-1/` | 本轮 | 第 10 份 |
| `drafts/task-quizzes/h6-2027-01-07-cs-098-r2-1-0/` | 本轮 | 第 11 份 |
| `drafts/task-quizzes/h6-2027-01-07-cs-118-r2-1-0/` | 本轮 | 第 12 份 |
| `drafts/task-quizzes/h6-2027-01-08-math-002-r2-0-1/` | 本轮 | 第 13 份 |
| `drafts/task-quizzes/h6-2027-01-11-cs-100-r2-1-0/` | 本轮 | 第 14 份 |
| `drafts/task-quizzes/h6-2027-01-11-cs-119-r2-1-0/` | 本轮 | 第 15 份 |
| `drafts/task-quizzes/h6-2027-01-12-math-004-r2-0-1/` | 本轮 | 第 16 份 |
| `drafts/task-quizzes/h6-2027-01-13-cs-100-r2-2-0/` | 本轮 | 第 17 份 |
| `drafts/task-quizzes/h6-2027-01-13-cs-119-r2-2-0/` | 本轮 | 第 18 份 |
| `drafts/task-quizzes/h6-2027-01-14-math-005-r2-0-1/` | 本轮 | 第 19 份 |
| `drafts/task-quizzes/h6-2027-01-15-cs-103-r2-1-0/` | 本轮 | 第 20 份 |
| `build/round2-first20-20261024/` | 本轮 | 临时产物、复算脚本、投影导出；**不进 Git**（`.gitignore` 的 `**/build/`） |

## 二、**不属于**本轮、不得提交/回退/隐藏的既有改动

工作区当前有**别的线**的未跟踪文件。本轮只做「核实归属与提交状态」，不接管、不改写、不回退、不提交。

| 路径 | 归属线 | 本轮处理 |
|---|---|---|
| `requirements/ai-ui-comfort/evidence/*.png` | AI / UI 线 | 未跟踪，不动、不提交 |
| `requirements/comprehensive-review-20261022/prompt-*.md` | 综合复核线 | 未跟踪，不动、不提交 |
| `requirements/project-audit-20261023/` | 审计线 | 未跟踪，不动、不提交 |
| `requirements/startup-review-20261024/` | 启动复核线 | 未跟踪，不动、不提交 |
| `requirements/prompt-*/`（4 个目录） | 提示词线 | 未跟踪，不动、不提交 |
| `requirements/foundation-next20b-20261024/debt.md`、`handoff.md` | 基础续补 20 份线（`task/foundation-next20b-20261024`） | 未跟踪，**该线仍在作业**，不提交、不改写 |
| `app/src/main/assets/horizon_task_quizzes.json` 等运行时资产 | 中心 / 基础续补 20 份线 | 本轮**不改**：题稿接入由中心统一做 |
| `app/build.gradle.kts`、`VERSIONING.md`、`README.md`、`dist/` | 中心 / 发行线 | 本轮**不改**：本线不自行升版、不发版 |
| `app/**` 下的源码与测试 | 其他线 | 本轮**不改**（用户明确要求） |
| 已验收的 555 份冻结稿、旧台账、他人题稿 | 各线 | **不改写、不覆盖、不顺手提交** |

## 三、共享检出的处理

- 共享检出当前停在 `task/foundation-next20b-20261024` @ `f8bc9ec`（该分支比它的远端多 6 个未推送提交，
  且 `handoff.md` §6/§7/§8 仍是「待回填」，说明该线仍在作业）。
- 按 `AGENT_EXECUTION.md` §1「不在别的线作业时切共享检出分支」，本轮**不切分支、不建副本/worktree**。
- 本轮提交用**独立 Git 索引**（`build/round2-first20-20261024/commit_round2.py`）：
  临时索引 → `read-tree` 基点 → 只 add 本轮路径 → `write-tree` → `commit-tree` → `update-ref`
  挂到 `refs/heads/task/round2-first20-20261024`。
  共享检出的 HEAD、共享索引、工作区文件内容**都不动**。
  脚本内置「本次提交只含请求路径」的核对，越界即退出码 3。

## 四、口径说明

- 「二轮单元 167 / 缺 86」是**旧基线**。本轮用**当前权威投影 + 当前资产**独立复算，
  复算结果仍是 167 / 缺 86，且与 App 今天生成的 `gap.json` **集合完全相等**（差集 0 / 0）。
  复算与对账脚本见 `build/round2-first20-20261024/recompute_round2_gap.py`，
  投影端到端对账见 `build/round2-first20-20261024/crosscheck_projection.py`。
- 本轮**不接管资产接入**：这 20 份稿写完后，缺卷数要等中心把稿接进资产才会降。
  在此之前，`QuizVolumeCoverageTest` 的二轮缺卷上限门仍是 86，**本轮不动它**（本线不改 `app/**`）。
- 本轮**不升版本**：题稿未接入 App，按 `VERSIONING.md` 常驻规则不升 App 版本。
- 选题用「同节点出现两次」的单元（`cs-100` 两节、`cs-119` 两节）**逐份独立命题**，
  在小节层面锚定差异，不套用同一份稿；理由与逐节差异写在 `handoff.md`。
