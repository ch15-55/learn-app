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

## 五、续做会话（2026-10-21 22:5x 接管，root session = `mvs_0f9641685ea1486a8de9d9ee9d480407`）

> 原题目线 root `mvs_ec7ff7d4c91a4e908113b4eacb20f7ff` 仍标 `started`，但状态带
> `errorCode 42212 / 已达到 Token Plan 用量上限`，无法再派工；其**既有子 Agent 仍在落盘**
> （最近写入时间 22:53）。本会话**不另开全局题目负责人**，只接手**无人认领**的批次，
> 并在下面登记自己那一段所有权；别人的行不改、不 reset、不 clean、不顺手提交。

### 本会话接手前用磁盘复算的基线（非自报）

| 维度 | 复算方式 | 实测值 |
|---|---|---|
| 分母 | `batches/phase1-read-01..25.json` + `batches/phase2-rewrite-01..50.json` 去重 | 555 份 / 3,525 题 |
| 阶段一覆盖 | 清单单元 ∩ （merged + `.part-*.json` 台账单元） | **548 / 555**（组 24 缺 4、组 25 缺 3） |
| 阶段一已合并台账 | `ledger/phase1-read-*.json`（不含 `.part-`） | 23 / 25 组 |
| 阶段二完成 | 每题台账行 `afterHash` == 磁盘现文 sha256，且 `保留` 题 `beforeHash==afterHash` | **235 / 555 单元、1,485 / 3,525 题** |
| 阶段二剩余 | 清单 555 − 上行 | **320 单元 / 2,040 题** |

复算脚本：`build/qstate/_state.py`（阶段一/二清单覆盖）、`build/qstate/_p2audit.py`（阶段二逐题哈希核对）。
两个脚本**只读**，输出带覆盖计数；临时产物只放 `build/`。

### 本会话的写入所有权（只此六行）

| 路径 | 范围 | 状态 |
|---|---|---|
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-23.part-1.json`、`…23.part-2.json` | 批次 23 第 1/2 片（5+6 份 / 70 题） | **已让出**（见 §六） |
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-28.part-1.json`、`…28.part-2.json` | 批次 28 第 1/2 片（5+6 份 / 70 题） | **已让出** |
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-29.part-1.json`、`…29.part-2.json` | 批次 29 第 1/2 片（5+6 份 / 70 题） | **已让出** |
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-30.part-1.json`、`…30.part-2.json` | 批次 30 第 1/2 片（5+6 份 / 70 题） | **已让出** |
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-24.part-1.json`、`…24.part-2.json` | 批次 24 第 1/2 片（5+6 份 / 70 题） | **已让出** |
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-25.part-1.json`、`…25.part-2.json` | 批次 25 第 1/2 片（5+6 份 / 70 题） | **已让出** |
| `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-45.part-1.json` … `…50.part-2.json` | **批次 45–50 共 6 批 / 66 份 / 420 题**（每批 2 片） | 进行中（本会话当前唯一写入范围） |
| `drafts/task-quizzes/`、`drafts/quiz-rework/` 中**批次 45 / 46 / 47 / 48 / 49 / 50 清单内的 66 份源稿** | 只改这 66 份 | 进行中 |
| `requirements/medium-plus-2026-10-21/shards/phase2-rewrite-{45,46,47,48,49,50}.part-*.json` | 分片清单（与原线 18:40 生成的同名文件**逐字一致**，实测见 `build/qstate/_shard_identity.py`） | 已核对，无覆盖 |

### 2026-10-22 06:3x 的中断与续做（重要）

上一轮派出的 10 个子 Agent 在**本会话空闲期间被运行时取消**，导致：

- 磁盘上留下 **25 份「改到一半」的源稿**（批次 23/25/28/29/30 内，共 131 题与 `HEAD` 不同），
  但**分片台账一片都没落盘** → 这部分改动**当时不可核、不可合并、不可备份**。
- 批次 28 的内容闸门当时报长度泄答超标（`h6-2026-11-13-math-012-s0-q1/q2`、`math-028-q2`）。

处置（已执行）：

1. 新增 `build/prompts/_addendum-midflight.md`（**临时文件，不入库**），把续做口径固定为：
   - **基线 = `git show HEAD:<路径>`**（阶段二动手前的原始稿），不是「当前磁盘」；
   - 已改过的题**不得记 `保留`**，按实际记 `微修`/`重写`，`beforeHash` 取 HEAD 版哈希；
   - **台账每完成一份源稿就增量落盘**，再被中断也不丢账；
   - 三件套必须补齐（`revision` 递增、逐题 `estimatedMinutes` 之和 == `totalEstimatedMinutes`、`review.md` 同步）。
2. 12 个子 Agent 重派：批次 **23 / 24 / 25 / 28 / 29 / 30**，每批 2 片（5+6 份），互斥源稿。
3. 阶段一已于 2026-10-21 23:1x–23:2x 由原写入者合并完组 24、25 → **阶段一 25/25 组全部完成**，
   6 个批次的阶段一摘要现均齐全（`build/p2digests/phase2-rewrite-{23,24,25,28,29,30}.json` 各 11 份 / 70 题）。

**待解锁**：批次 24 / 25 的分片（`…24.part-*.json`、`…25.part-*.json`）已切好，
但阶段一组 24 / 25 的台账尚未合并，`extract_phase1_digest.py phase2-rewrite-24|25` 当前为
「源稿 0 份 / 缺失 11」。**等阶段一组 24/25 由其原写入者合并落盘、摘要齐全后再派工**，
不在摘要为空时开写（避免无依据改写）。

### 本会话明确**不碰**的部分

| 路径 | 归属 |
|---|---|
| `ledger/phase1-read-24*.json`、`ledger/phase1-read-25*.json` | 原 root 的在飞子 Agent（组 24 补审缺口、组 25 三片） |
| `ledger/phase2-rewrite-{08,18,19,20,21,22,26,27}*.json` 及其源稿 | 同上（在飞批次） |
| `ledger/phase2-rewrite-{23,24,25,28,29,30}*.json` 及其源稿 | **原题目线已重派并实际在写**；本会话已让出（§六） |
| `app/**`、`app/src/main/assets/**`、`dist/**`、`requirements/release-2.0.18/**` | App 线 / 发行线 |
| `requirements/medium-plus-2026-10-21/app-line-handoff.md` | App 线 |
| `tools/package_validation.py`、`tools/verify_205_release.py`、`tools/release_input_hash.py` 等 | App 线（工作区已有未提交改动，非本会话） |

### 本会话的 Git 归属

- 分支：工作树当前所在分支（`task/app-fix-2.0.17-r217-and-assets`），**不新建、不切换分支**（避免打断 App 线）。
- 本会话**只提交自己那几行路径**：`git add -- <明确路径>`，禁 `git add .`。
- 推送按 `GIT_WORKFLOW.md` 执行，推送后用 `git ls-remote` 核对 SHA；失败照实写「尚未推送」。

## 六、2026-10-22 07:1x 撞车处置（批次 23/24/25/28/29/30 **已让出**）

### 事实

- 07:15 复核子会话名册时发现：原题目线 root `mvs_ec7ff7d4c91a4e908113b4eacb20f7ff`
  **已从 Token Plan 限制中恢复**，并在 **06:55–07:05 对同样这 6 个批次做了「重派」**：
  `phase2-rewrite-23 第1/2片 重派`、`25 第1/2片 重派`、`28 第1/2片 重派`、
  `29 第1/2片`、`30 第1/2片`、`24 第1片`。
- 于是两条线**同时**改写同一批源稿、同时写同一批分片台账，违反 AGENT_EXECUTION §1（一条线一个分支、
  两条线不得同时改动同一批源稿目录）与 §2（同一源稿只能一个写入者）。
- 可量化后果（实测）：批次 **23 第2片 5 题**、**25 第2片 5 题** 台账 `afterHash` 与磁盘现文不一致
  —— 两写者互相覆盖了对方的哈希。内容是否受损尚需内容闸门判定，不由本会话断言。

### 本会话处置

1. **立即停掉本会话对批次 23/24/25/28/29/30 的全部 12 个子 Agent**（`task_stop` 逐个停，已确认取消），
   不再写这 6 个批次。
2. 这 6 个批次的**源稿与台账所有权全部让给原题目线**；本会话不再触碰。
3. 已用 `mavis session send` 向原题目线发出协调消息（队列项 `queue_dee47da1-…`，等待其当前回合结束），
   说明：撞车事实、已停工、**阶段二基线应取 `git show HEAD:<路径>`**（否则本会话留下的半成品会被误记为「保留」）、
   以及本会话打算接手**无人认领的批次 45–50**。
4. 本会话接手范围改为**批次 45–50**（6 批 / 66 份 / 420 题）：磁盘上无台账、无源稿改动、
   无任何子会话记录，属无人认领。已用 `tools/split_phase2_batch.py` 切 2 片/批，
   并实测**重新切分与原线 18:40 生成的同名分片文件逐字一致**（`build/qstate/_shard_identity.py`），
   因此没有覆盖别人的分片清单。

### 留在磁盘上的、本会话造成的半成品（供原题目线处置）

批次 23/25/28/29/30 内共 **25 份源稿**相对 `HEAD` 有差异（131 题），其中部分只改了一半。
这些改动**不在本会话的提交范围**里（那 6 个批次已让出），请原题目线在合并台账时
**按磁盘现文重算 `afterHash`**，并对半成品逐题复核质量后再定 `action`。

### 本会话当前唯一写入范围（批次 45–50）

| 路径 | 状态 |
|---|---|
| `ledger/phase2-rewrite-45.part-1.json` … `phase2-rewrite-50.part-2.json`（12 片） | 进行中 |
| `drafts/` 中批次 45/46/47/48/49/50 清单内的 66 份源稿 | 进行中 |
| `requirements/medium-plus-2026-10-21/ownership.md`、`handoff.md`、`master-list.md` | 本会话维护 |

## 七、2026-10-22 08:2x 两条题目线最终分工（原 root 追加）

> 本节由**原题目线 root `mvs_ec7ff7d4c91a4e908113b4eacb20f7ff`** 追加。
> 对方会话 `mvs_0f9641685ea1486a8de9d9ee9d480407`（续做会话）见 §五、§六，其 §六 已把
> 批次 23/24/25/28/29/30 让回给原线，并自接手**批次 45–50**。

| 范围 | 负责会话 | 状态 |
|---|---|---|
| 阶段二批次 **01–22** | 原 root（本会话） | 已验收入库（双闸门 exit 0） |
| 阶段二批次 **23–44** | 原 root（本会话） | 进行中 |
| 阶段二批次 **45–50** | 续做会话 `mvs_0f96…` | 进行中（**本会话不碰其源稿与分片台账，不合并、不提交**） |
| 阶段一 25 组 | 原 root（本会话） | **已完成 555/555 份、3,525/3,525 题** |

### 双写残留的处置口径（双方一致）

- 阶段二 `beforeHash` 一律取 **`git show HEAD:<路径>`**（阶段二动手前的原始稿），
  **不取「当前磁盘」**——否则会把双写留下的半成品误记为「保留」。
- 已被双写污染的题**一律不记 `保留`**，按实际记 `微修`/`重写`。
- 中心合并时 `afterHash` 一律**按磁盘现文重算**，不采信任何片段自报值。
- 受双写影响的批次（23/24/25/28/29/30）在写入者全部结束后，
  **按磁盘现文重装台账**，并对受影响 unit **逐题复核质量**后再定 `action`。

### 本会话已做的撞车处置

- 停掉本会话对 23/24/25/28/29/30 的**重派** Agent（`23 第1片 重派`、`25 第2片 重派`、`28 第2片 重派`），
  避免第二次撞车；保留**初次派发**的 Agent（它们已被观测到实际在写）。
- 批次 25、30 已合并并通过双闸门；批次 23 的 11 条哈希失配已逐条定位，待重装。
- 已通过 `mavis session send` 向续做会话发出协调消息（队列项 `queue_8642afa8-…`），
  请求确认「不再有 Agent 写这 6 批」，在确认前对 23/24/28/29 只做只读核对。
