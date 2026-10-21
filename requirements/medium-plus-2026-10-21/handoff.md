# 题目线 handoff：基线与交接

> 跨会话、跨线交接的**唯一入口**（见 AGENT_EXECUTION §9）。
> 给出可复算数字，不写「基本完成」。

## 〇、Git 归属（2026-10-21 18:4x 更新，**先读这一节**）

本会话开工时分支是 `main`（`1d64279`）。**在本会话执行期间，App 线建了
`task/app-fix-2.0.17-r217-and-assets` 并把共享工作树切了过去**（该分支上已有 App 线的提交 `300479f`）。
因此本会话的两个题目线提交**落在 App 线的分支上，而不是 `main`**。已按「不打断共享工作树」的方式处理：

| 分支 | 远端 SHA | 说明 |
|---|---|---|
| `main` | `1d64279e60d7082138e560dac57bfddfad960483` | **未动**；仍是中心合并线，App 线归并时一并带上 |
| `task/app-fix-2.0.17-r217-and-assets` | `aa169b2bc291a5540fc069893c188c165df0b238` | App 线分支，已含本会话 2 个题目线提交（路径与 App 线**零重叠**） |
| `task/question-audit-2026-10-21` | `aa169b2bc291a5540fc069893c188c165df0b238` | **题目线自己的分支**，指向同样两个提交 |

- 本会话**没有**切换工作树（避免打断 App 线正在进行的 `app/src/**` 改动）。
- 本会话**没有**推 `main`（`main` 属中心合并线，由归并方推）。
- 两个提交只动题目线路径（`drafts/**`、`requirements/medium-plus-2026-10-21/**`、`tools/make_phase*.py`），
  与 App 线动�� `app/**`、`requirements/app-fix-r217/**` **无路径重叠**，归并时不会冲突。
- 后续题目线提交**继续落在当前工作树所在的分支**上，并同步推 `task/question-audit-2026-10-21`；
  若 App 线把工作树切回 `main`，中心需重新确认分支归属再推。

### 本会话已提交的两个 commit

| SHA | 说明 |
|---|---|
| `6c7c2f46aeadf414789d76dfe36b7ddfad960483` | `feat(阶段二): 批次 09 实质改写 70 题（重写 22 / 微修 15 / 保留 33）` |
| `aa169b2bc291a5540fc069893c188c165df0b238` | `fix(题目线): 修正 cs-128-a3 答案键并补版本号条款与交接材料` |

## 一、接管状态（2026-10-22 06:4x GMT+8 刷新，按磁盘复算）

> 数字全部来自 `python tools/medium_plus_masterlist.py --stdout` 与
> `python tools/medium_plus_ledger_status.py <phase>` 的**磁盘现文**，
> 不采信任何子 Agent 的自报标签（AGENT_EXECUTION §6）。

| 维度 | 实测值 |
|---|---|
| 总分母 | **555 份 / 3,525 题**（405 任务卷 + 150 知识点稿） |
| 阶段一已审 | **555 份 / 3,525 题（100%）——25/25 组全部完成** |
| 阶段一状态分布 | 学术通过 151 / 中等以上估计通过 1,551 / 范围待核实 3 / 待重写 1,815 / 接入阻塞 5 |
| 阶段二完成批 | **21 / 50**（batches 1–7、9–17、19、20、22、26 已通过双闸门） |
| 阶段二累计动作 | 重写 **613** / 微修 **472** / 保留 **432** |
| 阶段一→二解锁 | **555 / 555 份**源稿的阶段一结论已就位（阶段一完成后全部解锁） |

### 已修正的两个统计/工具 bug

1. `tools/medium_plus_masterlist.py` 阶段二主循环直接 `glob("phase2-rewrite-*.json")`，
   会误匹配 `.part-K.json`，且 `batches/` 下无同名分片导致 `delivered_group` 取不到期望集。
   已改为按 `batches/phase2-rewrite-*.json` 迭代 + 合并分片台账。
2. `tools/medium_plus_ledger_status.py` 同样把 `.part-K.json` / `.gap-K.json` 计入统计，
   曾把阶段一 **555 份报成 575 份、3,525 题报成 3,645 题**。
   已加过滤，现报 **555/555 份、3525/3525 题、25/25 组**。

### 本会话已提交并推送的 commit（`git ls-remote` 已核对）

| SHA | 说明 |
|---|---|
| `6c7c2f4` | 批次 09（重写 22 / 微修 15 / 保留 33） |
| `aa169b2` | cs-128-a3 答案键 + 版本号条款 + ownership/handoff + 缺陷对账 |
| `c469189` | 批次 10（重写 27 / 微修 31 / 保留 12） |
| `ecc6e01` | masterlist 阶段二改为按批次清单迭代 + 合并分片台账 |
| `fd373d2` | 批次 12 / 14（合计 140 题）+ `tools/phase1_gap.py` + 组 20/21 合并台账 |
| `a3461fb` | 批次 13 / 15 / 16（合计 210 题） |
| `e1ab061` | 批次 11（重写 63 / 微修 4 / 保留 3）+ math-061 密度归一化与 q2/a3 解析修正 |
| `d61ab18` | 批次 26（重写 28 / 微修 25 / 保留 17） |
| `b8cf6e3` | 组 17 全 22 份台账 + phase1_gap 闸门调用修复 |
| `7d627ea` | 组 18 全 22 份台账 |
| `fc3f3d8` | 组 22 全 22 份台账 |
| `9c5c44d` | 批次 19 + 组 19 全 22 份台账 |
| `1e8e257` | 组 23 全 22 份台账 |
| `c828209` | 批次 17（重写 52 / 微修 13 / 保留 5） |
| `c91b1df` | 批次 20（重写 44 / 微修 10 / 保留 16） |
| `abb6dc0` | 组 25 全 22 份台账 |
| `c932dd2` | 台账统计排除分片台账（555 重复计成 575 的 bug）+ 总清单刷新 |
| `a86510b` | 批次 18/21/27 源稿实质改写落盘（台账装配中） |

分支状态见第〇节；`main` 仍由中心合并线归并，本线不推。
**注意**：`task/app-fix-2.0.17-r217-and-assets` 上 App 线也在提交（`f393d4f`、`c7205bb` 等），
本线提交与 App 线提交在同一分支上先后排列，路径零重叠。

## 二、已接管并即时纠错的已知活缺陷

> 来源：`python tools/check_live_asset_defects.py` 的 KNOWN 清单（26 项）。
> 中心先核对最高优先三题（`cs-128-a3`/`math-051-a3`/`math-016-c3`）。

| 题目 ID | 源稿当前答案键 | 正式资产当前答案键 | 独立复算正确结论 | 是否需改源稿 | 修订哈希 |
|---|---|---|---|---|---|
| `cs-128-a3` | `[1]`（错） | `[1]`（错） | `[0]`「A 的 MAC 地址」 | **已改** | `bdbb5af61ac07d9db575654ec6193ccbd16d360ddfdb8b75c24c54c758ae74a0` |
| `math-051-a3` | `[1]`（对） | `[3]`（错） | `[1]`「2」（rank=2） | 否（源稿正确，资产陈旧） | —（保留 `a3.candidate` 等阶段二批次 01 处理） |
| `math-016-c3` | `[2]`（对，已在更早一轮由中心直接修过） | `[1]`（错） | `[2]`「2」（MVT 上界可取到 2） | 否（源稿正确，资产陈旧） | — |

详细交接到 App 线：`build/p2r00/known-defect-handoff.json`（本会话运行中生成）。

### 后续 23 项的处理路径

| 已确认类别 | 项目 | 阶段二批次 |
|---|---|---|
| 答案键指错 | (本表三题之外无其它由本会话核到的同类型候选) | — |
| difficulty=1 接入阻塞 | `math-030-q1/q2`、`cs-094-q1`、`cs-119-q1/q2`、`cpp-076-q1/q2` | 阶段二对应批次（math-005 批、cs-119 批、cpp-076 批等） |
| 解析错因与数值对不上 | `math-039-a3/c2/c3`、`cs-103-c2`、`cs-128-a1/c3`、`cpp-076-a1` | 阶段二对应批次 |
| 答案集存疑 / 条件不足 | `cs-119-q1`、`math-060-c2`、`math-052-q1`、`cs-113-q3` | 阶段二对应批次 |
| 难度低于中等 | `math-014-q3`、`math-064-q1`、`math-030-q1/q2` | 阶段二对应批次 |
| 长度泄答 | `math-053-a2` | 阶段二批次 03（已完成） |
| 题干未标 C++ 标准 | `cpp-076-q3` | 阶段二批次对应（cpp-076 节点） |

注：阶段二批次 03 已包含 `math-053-a2` 的长度泄答处理；当前尚未集成。

## 三、并行执行调度

> **并发口径已变更**：见 `agent-concurrency-ruling.md` 第〇节。当前运行时**不设直接子 Agent 并发硬限**
> （`child_task_limit = 9007199254740991`），实测已同时跑起 **24 个**子 Agent 全部被接受，
> **未修改任何权限或配置**。真正的瓶颈是**每个 Agent 各自的 Token Plan 单轮用量上限**。
> 因此现行排法是：**把每份子任务切小 → 大量并行 → 中心统一合并**。

### 已建成的切分与合并机制

| 工具 | 作用 | 自测 |
|---|---|---|
| `tools/split_phase2_batch.py` | 阶段二批次按题量均衡切 N 片，产出 `shards/<group>.part-K.json` + `build/prompts/phase2-*.md` | `--selftest`：正例（切分覆盖完整/顺序不变/无空片）+ 反例（`n=1` 原样、`n>份数` 仍全非空） |
| `tools/split_phase1_group.py` | 阶段一整组按题量均衡切 N 片 | 同上 |
| `tools/merge_parts.py`（既有） | 按 `batches/<group>.json` 原始顺序合并分片台账、写出组台账、自动跑该组双闸门 | 既有工具 |
| `tools/merge_phase2_pieces.py`（新增） | 中心侧合并：按清单顺序拼片段、**afterHash 一律按磁盘现文重算**、套用补丁、校验「保留题 hash 必须相同」 | 已实跑 |
| `tools/check_piece_hashes.py`（新增） | 独立核对片段/补丁的 `afterHash` 与磁盘现文，输出覆盖计数 | 已实跑 |
| `tools/repair_manifests.py`（新增） | 修「`unverifiedFacts` 块被重复写导致 manifest 不可解析」的损坏 | `--selftest` 正例+反例通过 |
| `tools/audit_batches.py`（新增） | 逐批核对「源稿改没改 / 台账有没有 / JSON 是否损坏」 | 已实跑 |
| `tools/fix_cs128_a3.py`（新增） | 保留原字节、只改一个字段地修答案键（避免整文件重写造成格式漂移） | 已实跑 |
| `tools/make_defect_handoff.py`（新增） | 生成 26 行「源稿 vs 正式资产」对账 JSON | 已实跑 |
| `tools/phase1_gap.py`（新增） | 处理「整组台账 + 缺口」形态：按磁盘现文算出未覆盖源稿、切 gap 分片、合并整组台账 + gap 台账并跑闸门 | `--selftest` 正例（覆盖完整/顺序不变）+ 反例（`n=0` 正确报错） |
| `tools/merge_phase1_overlap.py`（新增） | 处理「整组台账与 gap 台账重叠」：按「后者为准」去重合并，缺源稿必须报出 | `--selftest` 正例（重叠取后者）+ 反例（缺失检测） |
| `tools/medium_plus_masterlist.py`（改） | 阶段二改为按 `batches/phase2-rewrite-*.json` 迭代 + 合并 `.part-K.json`；此前直接 glob `ledger/` 会误匹配分片 | 已实跑 |
| `tools/medium_plus_ledger_status.py`（改） | 统计时排除 `.part-K.json` / `.gap-K.json`，修正 555 份被重复计成 575 份 | 已实跑 |

### 第一轮（4 槽位）— 全部结束

| 槽 | 任务 | 结束原因 | 落盘结果 |
|---|---|---|---|
| 1 | `phase2-rewrite-09` | 完成（收尾撞用量上限） | 11 份源稿全改、台账全写；**双闸门 exit 0**；已提交 `6c7c2f4` |
| 2 | `phase2-rewrite-10` | 用量上限 | 11 份源稿**全改完**，台账未写；快照在 `build/p2r10/` |
| 3 | `phase2-rewrite-11` | 用量上限 | 9 份改完、2 份没动；快照与 `_u*.py` 在 `build/p2r11/` |
| 4 | `phase1-read-18` | 用量上限 | 7 份 / 35 题落盘，剩 15 份 |

### 第二轮（4 槽位）— 结束

| 槽 | 任务 | 结果 |
|---|---|---|
| 1 | `phase2-rewrite-11` 收尾（2 卷） | **成功**。双闸门 exit 0。额外查修两处硬伤：英语卷 q5 `answers=[1,2]` 与自己解析的判定相反（正确 `[0,1]`）、q3 长度泄答 2.18。片段 `build/p2r11b/ledger-part-b.json`（2 unit / 10 题） |
| 2 | `phase2-rewrite-10` 闸门 4 项修复 | 内容闸门**已 exit 0**（长度泄答 0 / 难度达标 / 答案项数合法 / 四段齐全 / 用时对齐）；补丁 `build/p2r10b/ledger-patch.json`（8 条） |
| 3 | `phase2-rewrite-10` 台账装配 | 片段 `build/p2r10b/ledger-part-a.json`（11 unit / 70 题） |
| 4 | `phase1-read-18` 续审 15 份 | 进行中 |

### 第三轮（24 槽位）— 进行中

覆盖：批次 11 前 9 份台账装配、批次 12/13/14/15/16 各两片、阶段一组 19/20 各两片、组 21 三片。

### 第四轮 — 进行中

- 阶段一：组 17/18 补审缺口（gap-1）、组 22 三片、组 23 三片、组 19 第 1 片。
- 阶段二：批次 17 两片、18 两片、19 两片、26 两片；批次 27 两片（已派）。
- 中心自办：批次 11 收尾修复（math-061-q3 密度未归一化、q2 方向写反、a3 错项指向不存在的选项）。

**实际在飞峰值**：本轮曾同时在飞 **19 个**子 Agent，其中 12–16 个为可确认存活的区间；
超出部分历史上出现「status=succeeded 但源稿零改动」的静默终止。
判定必须以磁盘复算为准（`tools/audit_batches.py`）。

### ⚠ 两条新暴露的纪律问题（已修正）

1. **台账片段可能过期于源稿**：批次 11 的 `build/p2r11b/ledger-part-b.json` 是并发写入**之前**
   生成的，其 `optionTruthAfter` 的选项文本与 `verdict` 集合与磁盘现文已不同
   （cpp-keep-w15 的 5 题里 4 题不一致）。
   修正口径：**台账装配必须等该批所有源稿写入者全部结束后再做**；
   中心合并前先跑 `tools/check_piece_hashes.py`，并额外做「选项文本逐字 + verdict 集合 == 磁盘 answers」核对。
2. **同批次片段不得重复覆盖同一源稿**：`merge_phase2_pieces.py` 会拒绝「源稿在多个片段中重复」。
   批次 11 由三段合并时，旧的 part-a 里的 math-061 必须先剔除，再由新片段接管
   （脚本 `build/p2r11c/_mk_b11_merged.py` 完成，合并后双闸门 exit 0）。

### ⚠ 本轮暴露的一条纪律问题（已修正）

批次 10 我**同时**派了「台账装配」和「闸门修复」两个 worker，两者都写批次 10 的源稿——
**违反了 AGENT_EXECUTION §2「同一源稿同时只有一个写入者」**。后果已量化：
台账片段里 **21/70** 条 `afterHash` 被另一个 worker 的后续写入覆盖，
补丁自身也有 **2/8** 条在写完 patch 后又被改。
**未造成内容损坏**（内容闸门 exit 0 证明磁盘终态合规），因为中心合并时
`afterHash` 一律**按磁盘现文重算**，不采信片段自报值。
**修正后的口径**：同一批次的「改源稿」与「算哈希」不得同时派；
台账装配必须等该批所有源稿写入者**全部结束后**再做。

## 四、worker 接收的 prompt 模板

- 阶段二：直接用 `python tools/make_phase2_prompt.py phase2-rewrite-NN` 现成生成（prompt 内部版本号已实测校准到 2.0.17/code60，具体见 `make_phase2_prompt.py` 内嵌条款；备份条款亦包含 `GIT_WORKFLOW.md`）。
- 阶段一：直接用 `python tools/make_phase1_prompt.py phase1-read-NN` 同样现成生成。

子 Agent 不会触碰 Git 索引；它写源稿 + 台账即停。中心做：
1. `python tools/check_phase1_ledger.py <g>` / `check_phase2_ledger.py <g>` / `check_phase2_content.py <g>` 闸门
2. 跑通后 `python tools/git_backup_check.py`
3. `git add` 仅本批明确文件、`git diff --cached --check`、`git commit -m "<本次改动>"`（按 `GIT_WORKFLOW.md` 单行模板）
4. `git push origin main`，`git ls-remote origin refs/heads/main` 核对 SHA
5. 写本 handoff 末段「本批 commit SHA / SHA-remote / 状态」

## 五、本轮首批预期产出

- 阶段二批 09/10/11：11 份源稿 × 3 = 33 份已实质改写；台账带 hash 落地、`check_phase2_ledger.py` exit 0。
- 阶段一组 18：22 份源稿只读台账带 `optionTruth` 四项；`check_phase1_ledger.py` exit 0。
- 4 批闸门通过后由中心分 1–2 个 commit 提交，分别对应阶段二（多批合并）+ 阶段一（多组合并）。
- 不强推；推送失败照实写「尚未推送」。
