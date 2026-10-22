# 题目线交接 · 续做会话（批次 45–50）

> 交接线：root session `mvs_0f9641685ea1486a8de9d9ee9d480407`（标题「续做题目线增量审改剩余批次」）。
> 另一条题目线：原 root `mvs_ec7ff7d4c91a4e908113b4eacb20f7ff`，负责批次 01–44。
> 分工依据：`ownership.md` §五（续做会话接手范围）、§六（撞车处置）、§七（最终分工，原 root 追加）。
> 本文只写**可复算的数字**；工具产物一律放 `build/`（已 gitignore），不入库。

## 一、本会话的范围

| 项 | 值 |
|---|---|
| 写入范围 | 阶段二**批次 45 / 46 / 47 / 48 / 49 / 50**（6 批） |
| 规模 | **66 份源稿 / 420 题**（每批 11 份 / 70 题） |
| 分片 | 每批 2 片，共 12 片（`shards/phase2-rewrite-45..50.part-{1,2}.json`） |
| 不碰 | 批次 01–44、阶段一 25 组台账、`app/**`、`app/src/main/assets/**`、`dist/**`、发行脚本 |

分片清单与原线 18:40 生成的同名文件**逐字一致**（实测：`build/qstate/_shard_identity.py`，
批次 41/45/46/47/48/49/50 全部“逐字一致=True”），因此重新切分没有覆盖别人的分片。

## 二、接手时的基线（全部由脚本从磁盘复算，非自报）

| 维度 | 复算脚本（只读） | 接手时实测 |
|---|---|---|
| 分母 | `batches/phase1-read-01..25.json` + `batches/phase2-rewrite-01..50.json` | 555 份 / 3,525 题 |
| 阶段一 | `build/qstate/_state.py` | 548/555 份覆盖（组 24 缺 4、组 25 缺 3）→ 随后由原线合并完成 **25/25 组** |
| 阶段二 | `build/qstate/_p2audit.py`（逐题 `afterHash` 对磁盘现文） | **235/555 单元、1,485/3,525 题** 台账行哈希一致 |

复算口径：台账每题行 `afterHash` == 磁盘现文 `sha256(json.dumps(q, ensure_ascii=False, sort_keys=True))`，
且 `action=保留` 的题 `beforeHash == afterHash`；单元完成 = 清单内每题都有有效台账行。

## 三、撞车与让出（批次 23/24/25/28/29/30）

- 事实：07:15 复核子会话名册发现原线已恢复，并在 06:55–07:05 对**同样这 6 个批次**做了「重派」；
  两线同时改同一批源稿与同一批分片台账（违反 AGENT_EXECUTION §1/§2）。
- 处置：本会话用 `task_stop` 逐个取消自己这 12 个 worker（12 条均返回 canceled），
  **这 6 个批次全部让给原线**，本会话此后只读。
- 可见后果（实测）：批次 23 第2片、25 第2片各 5 题台账 `afterHash` 与磁盘现文不一致（两写者互相覆盖）。
  原线已在处置（批次 23 的 11 条失配逐条定位）。
- 本会话在磁盘留下的半成品：**25 份源稿 / 131 题与 HEAD 不同**（批次 23/25/28/29/30 内）。
  **不提交、不再改**，由原线按磁盘现文重装台账并逐题复核。
- 双方一致的残留口径（已写进 `ownership.md` §七）：`beforeHash` 取 `git show HEAD:<路径>`；
  被双写污染的题不记 `保留`；合并时 `afterHash` 按磁盘现文重算。

## 四、工具（本会话新增，均在 `build/`，不入库）

| 脚本 | 作用 | 自测/用法 |
|---|---|---|
| `build/qstate/_state.py` | 阶段一/二清单覆盖复算 | `python build/qstate/_state.py` |
| `build/qstate/_p2audit.py` | 阶段二逐题哈希核对（读/期望/漏） | `python build/qstate/_p2audit.py` |
| `build/qstate/_merge_ready.py` | 判断批次是否齐备并自动合并 + 跑双闸门 | `python build/qstate/_merge_ready.py` |
| `build/qstate/_shard_worklist.py` | 给 worker 的**紧凑作业单**（省 token） | `python build/qstate/_shard_worklist.py <group> <k>` |
| `build/qstate/_shard_identity.py` | 验证重新切分与原分片逐字一致 | `python build/qstate/_shard_identity.py` |
| `build/qstate/_batch_paths.py` | 输出某批次**显式路径清单**（供 `git add`） | `python build/qstate/_batch_paths.py <group>` |
| `build/qstate/_defect_release_handoff.py` | 26 条已知缺陷逐题复算并出交接 | `python build/qstate/_defect_release_handoff.py` |
| `build/prompts/_addendum-midflight.md` | 中断恢复口径：HEAD 基线 / 台账增量落盘 / 三件套补齐 | 随 worker prompt 一起发 |

**为什么加「紧凑作业单」与「增量落盘」**：本会话的 worker 出现过两类中断——
① 在读题阶段被批量终止（`status=succeeded` 但零产出）；② 写到一半被终止、丢台账。
改成「每完成一份源稿就重写一次分片台账」后，被中断时的已完成部分**仍可被中心复算与合并**。

## 五、已知缺陷 → 发行线交接（已交付）

`requirements/medium-plus-2026-10-21/known-defect-release-handoff.{json,md}`
（覆盖 **26/26** 条候选，逐题比对「源稿现文 / HEAD 基线 / 正式资产」，带 sha256）：

- **16 条**：源稿已修好、正式资产仍是旧版 → 需**按当前源稿重建资产**；其中 7 条资产答案键与源稿不符
  （`math-052-q1` 资产 `[0]` vs 源稿 `[3]`、`math-051-a3` 资产 `[3]` vs 源稿 `[1]`、
  `math-016-c3` 资产 `[1]` vs 源稿 `[2]`、`cs-116-a2` 资产 `[1]` vs 源稿 `[0]`、
  `math-064-q1` 资产 `[3]` vs 源稿 `[1]`、`cs-128-a3` 资产 `[1]` vs 源稿 `[0]`、
  `math-014-q3` 资产 `[0,1,2]` vs 源稿 `[0,3]`）。
- **7 条**：源稿与资产两处**均未复现** → 候选已过期，**不删 ID 清零**，也不用脚本 exit 0 当语义正确。
- **2 条在源稿里仍然存在**：`cpp-076-q1`、`cpp-076-q2` 难度仍为 1（接入阻塞），
  `cpp-076` 属批次 39（由原线负责），排期时必须**实质改写**而不是改标签。

本会话**不动** `app/src/main/assets/`；重建由发行线按上表的源稿哈希回读核对。

## 六、本会话交付进度（截至本文件最后一次更新）

分支：`task/parallel-pdf-comfort`（现场分支，原线共享分支；提交前须复核 HEAD 与远端）。
所有推送均用 `git ls-remote` 核对过远端 SHA。

| 批次 | 份数 | 题数 | 台账动作 | 双闸门 | commit / 推送 |
|---|---|---|---|---|---|
| 45 | 11 | 70 | 重写 48 / 微修 3 / 保留 19 | exit 0 / exit 0 | `7787d04`（远端 SHA 一致） |
| 46 | 11 | 70 | 重写 53 / 微修 9 / 保留 8 | exit 0 / exit 0 | `9194ab0`（远端 SHA 一致） |
| 47 | 11 | 70 | 重写 57 / 微修 8 / 保留 5 | exit 0 / exit 0 | `1a7d31d`（远端 SHA 一致） |
| 48 | 11 | 70 | 重写 47 / 微修 3 / 保留 20 | exit 0 / exit 0 | `4e33dce`（远端 SHA 一致） |
| 49 | 11 | 70 | 重写 59 / 微修 4 / 保留 7 | exit 0 / exit 0 | `b3a18fb`（远端 SHA 一致） |
| 50 | 11 | 70 | 重写 56 / 微修 4 / 保留 10 | exit 0 / exit 0 | `605cc2e`（远端 SHA 一致） |

追加提交：`1a675f4` 修正批次 46 台账 24 条与事实矛盾的 status 标签（action=重写且哈希已变却仍写「待重写」），
并用 `tools/medium_plus_masterlist.py` 刷新总清单。

### 6.1 全量题目闸门（`python build/qstate/_run_all_gates.py`，一次跑完 50 批双闸门）

- **通过 42 / 50**，未过 **8 批**：31、33、37、40、41、42、43、44
- 这 8 批**全部属原线范围（01–44）**，本会话不写它们的源稿与台账；
  失败形态两类：① 无正式组台账（`ledger/phase2-rewrite-NN.json` 缺失，仅有分片台账）；
  ② content 闸门报「难度下限：difficulty=1（简单题已废止，下限 2）」。
- 本会话负责的 **45–50 六批全部双闸门通过**（ledger exit 0 / content exit 0）。
- 复算口径：台账每题行 `afterHash` == 磁盘现文 `sha256(json.dumps(q, ensure_ascii=False, sort_keys=True))`，
  且 `action=保留` 的题 `beforeHash == afterHash`；单元完成 = 清单内每题都有有效台账行。

### 6.2 阶段二全局复算（`python build/qstate/_p2audit.py`，逐题 `afterHash` 对磁盘现文）

- 单元级：完成 **509 / 555**、部分 0、无效 46
- 题级：期望 **3,525 题**，台账行哈希一致 **3,230**，不一致 **0**，无台账行 **295**

### 6.3 已知事故（必须如实记录）

**中心脚本 bug 破坏了批次 47 的 4 份台账碎片**：中心自写的
`build/qstate/_normalize_piece_schema.py` 在写回时把**最后一个文件的全部内容写进了每一个碎片**，
导致 47 批的 `politics-147` / `cs-121-r2` / `english-vocab-keep-w24` / `cpp-067-r2` 四份碎片内容被
同一份 `cpp-080-s0` 台账行覆盖。

- **源稿未受损**：47 批 5 份源稿的题面/解析/三件套改动仍完整在磁盘（已逐份核对 `git diff --numstat`）。
- **处置**：不靠脚本硬编叙述字段，改为
  ① 中心用 `build/qstate/_rebuild_piece_base.py` 从「HEAD 基线 + 磁盘现文」**机械重建**基座
  （`id`/`action`/`beforeHash`/`afterHash`/`optionTruthAfter`/`estimatedMinutes` 全部脚本可算，
  哈希算法直接 import `tools/check_phase2_ledger.py` 的 `question_hash`，不会漂移）；
  ② 7 个叙述字段由 worker **逐题独立复核后实写**（独立解答、答案核对、难度理由、验证方式）。
- 事故暴露的通用缺陷已修：脚本写回改为**逐文件独立保存**；新增自测
  `build/qstate/_selftest_normalize_piece_schema.py`（4 条样本，正例 + 不可映射反例，全通过）。
- **教训**：批量规范化脚本必须先自测、必须逐文件写回，且输出必须带覆盖计数。

### 6.4 中心侧新增工具（均在 `build/`，不入库）

| 脚本 | 作用 | 自测 |
|---|---|---|
| `build/qstate/_normalize_piece_schema.py` | 台账碎片 schema 规范化（status 白名单 / optionTruthAfter 结构） | `_selftest_normalize_piece_schema.py` 4 样本通过 |
| `build/qstate/_fix_piece_dirs.py` | 按题 ID 前缀修正碎片错填的 `dir` | 从文件名推出批次组 |
| `build/qstate/_rebuild_piece_base.py` | 从 HEAD 基线 + 磁盘现文机械重建台账基座 | 哈希直接 import 闸门实现 |
| `build/qstate/_batch_paths.py` | 输出批次显式路径清单（供 `git add`） | — |
| `build/qstate/_run_all_gates.py` | 一次跑完 50 批双闸门并汇总通过/未过 | 只调既有闸门脚本 |

## 七、本会话收口状态

- 批次 **45–50 六批全部完成**：66 份源稿 / 420 题，双闸门逐批 exit 0 / exit 0，
  逐批提交推送且 `git ls-remote` 核对过远端 SHA。
- 全量题目闸门（50 批一次跑完）：**通过 42 / 50**；未过的 8 批（31/33/37/40–44）属原线范围，
  本会话已把失败形态与复算数字写进本文件第六节，并已用 `mavis session send` 告知原线。
- 本会话**未改** `app/**`、`app/src/main/assets/**`、`dist/**`、发行脚本、版本号，
  也未碰批次 01–44 的源稿与台账。
- 本会话全部工具产物在 `build/`（已 gitignore），不入库。

## 八、下一位接手的第一步

1. `python build/qstate/_run_all_gates.py` —— 一次跑完 50 批双闸门，看通过/未过汇总。
2. 对还没齐的批次，看 `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-4X.part-K.json`
   的**已写份数**，只补缺的那几份；分片清单在 `shards/phase2-rewrite-4X.part-K.json`。
3. 合并通过的批次，用 `python build/qstate/_batch_paths.py <group>` 拿到**显式路径**，
   `git add -- <逐条路径>`（不要 `git add .`），跑 `python tools/git_backup_check.py`，
   再提交推送并用 `git ls-remote` 核对 SHA。
4. 若 worker 又在读题阶段被批量终止：**重派同一分片**，并保留「台账每完成一份就落盘」的要求。
5. 若再遇台账碎片 schema 不一致：先用 `build/qstate/_normalize_piece_schema.py --dry-run` 看影响面，
   再写盘；写盘后必须复跑 `check_piece_hashes.py` 与两个闸门。

