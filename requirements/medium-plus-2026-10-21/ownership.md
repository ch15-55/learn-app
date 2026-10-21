# 所有权表（题目线，持续更新）

> 一线一表，写明本线（题目线负责人、root session = `mvs_ec7ff7d4c91a4e908113b4eacb20f7ff`）
> 拥有哪些路径；其他线的改动不应出现在本表。
> 实际改动前核对一次本表；不在表内的不要顺手改、不要 reset、不要 clean。
> 表里的「状态」由本会话持续维护；当前 round 跑了什么、落盘什么，写在 `handoff.md`。

## 一、题目线 owner（本会话）

| 路径 | 范围 | 状态 | 说明 |
|---|---|---|---|
| `drafts/task-quizzes/**` | h6/r6 任务卷源稿（405 份 / 2,025 题） | 持续改 | 阶段二改稿主战场；任何读写都先经本线 |
| `drafts/quiz-rework/**` | 知识点 10 题稿源稿（150 份 / 1,500 题） | 持续改 | 阶段二改稿主战场 |
| `drafts/_authoring-briefs-h6/**` | 真实 h6 任务 brief（供范围依据） | 只读 | 阶段一审稿引用 |
| `drafts/_authoring-briefs/**`、其他 brief 目录 | 旧 brief | 只读 | 仅在被引用时读 |
| `requirements/medium-plus-2026-10-21/**` | 批次/台账/审计/交接材料 | 持续改 | 除 `app-line-handoff.md` 之外都是本线 |
| `build/p2digests/**` | 阶段一台账摘录（派生物） | 持续生成 | 由 `tools/extract_phase1_digest.py` 生成，可随时重算 |
| `build/p2r<NN>/**` | 阶段二改写前快照 + 临时脚本 | 临时 | 仅快照目录、不进 git；交付前清理 |
| `tools/make_phase1_prompt.py`、`make_phase2_prompt.py`、`extract_phase1_digest.py` | prompt 生成器 | 持续改 | 自测后改 |
| `tools/check_phase1_*.py`、`check_phase2_*.py`、`check_quiz_rework.py` 等 | 验收脚本 | 持续改 | 自测后改 |
| `tools/check_live_asset_defects.py` | 已知缺陷对账 | 持续改 | 与 App 资产对账状态 |

## 二、其他线（不在本表 → 不在本题线）

| 路径 | 范围 | 负责线 |
|---|---|---|
| `app/src/main/**` | Android App 源码 + 正式 assets | App 线 |
| `app/src/main/assets/task_quizzes.json` | 知识点稿生成资产 | App 线（仅在 H-0 重建时更新，**本线不得改**） |
| `app/src/main/assets/horizon_task_quizzes.json` | 任务卷生成资产 | App 线（同上） |
| `requirements/ai-ui-comfort/**` | 界面舒适度验证 | App 线 / 排程线 |
| `dist/` 下的 APK / 发行清单 | 安装包身份 | App 线 |
| `tools/finalize_*_release.py`、`tools/verify_*_release.py` | 发行/版本号/版本验证 | App 线 |
| 历史提交 `8f5635d / 23e6da0 / acd4efb` | 资产与 build/horizon 历史 | 历史 |

## 三、当前现状基线（2026-10-21 17:11 GMT+8 接管时）

### 文件 / 工作区与归属不明的改动（不动、不覆盖、不 reset）

| 路径 | 修改者不明，由另一线或更早会话遗留；本会话保留 |
|---|---|
| `app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt` | **App 线** |
| `app/src/main/java/cn/yanxu/study/ui/PdfPageDialog.kt` | **App 线** |
| `drafts/quiz-rework/cs/cs-121.json`、`math/math-007.json`、`math/math-057.json` | 题目线（可能是某次阶段二批次的前置准备，**未提交**；与本轮计划不在同一路径上） |
| `requirements/medium-plus-2026-10-21/asset-regeneration-diff.json`、`baseline-and-acceptance.md` | 题目线（属于本批交接材料的早期草案） |
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-01.json` | 题目线（与 commit 99eb4e0 同批次，工作树改动属漂移，**已确认 commit=true、树中差异自行收敛；本表不主动处理**） |

### 已被本会话**主动接管**或修正的题目线资产

| 路径 | 本会话改动 |
|---|---|
| `drafts/quiz-rework/cs/cs-128.json` | 修正 `cs-128-a3` 答案键 `[1] → [0]`（独立复算：A 发往 G 的源 MAC 是 A 自己的网卡；选项 0 = 「A 的 MAC 地址」）。节点其它已知缺陷由阶段二批次 14 一并处理 |

### 污染清理（题目线交付目录内已违反 AGENT_EXECUTION §7）

下列是来自更早 sessions 的临时产物、违反 `drafts/`、`requirements/`、`tools/` 不准放 `_dump/_qc/_tmp/_probe` 的纪律。**本会话在交付前清掉**：

- `drafts/task-quizzes/_dump_batch-01.txt` … `_dump_batch-16.txt`（共 16 个，QC 残留）
- `drafts/task-quizzes/_qc_dump.py`、`drafts/task-quizzes/_qc_scan.py`
- `drafts/_qc-dump/`

清理口径：移到 `build/_violation-cleanup/` 留档（可读，不进交付目录），不直接删。

## 四、并发与分行

- 本会话是 root（中心），可以推 `main`、可以发起子 Agent。
- 直接子 Agent 并发上限 = **4**（实测）。
- 子 Agent **不直接 push**；备份由本会话中心按 `GIT_WORKFLOW.md` 执行。
- 子 Agent **不修改本表以外的路径**；如发现必须修改，先在本表追加再接手。
