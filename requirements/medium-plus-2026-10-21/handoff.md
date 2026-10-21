# 题目线 handoff：基线与交接

> 跨会话、跨线交接的**唯一入口**（见 AGENT_EXECUTION §9）。
> 给出可复算数字，不写「基本完成」。

## 一、接管状态（2026-10-21 17:11 GMT+8）

| 维度 | 实测值 | 与 master-list.md 的差异 |
|---|---|---|
| 总分母 | **555 份 / 3,525 题**（405 任务卷 + 150 知识点稿） | 一致 |
| 阶段一已审 | **357 份 / 2,265 题**（64%） | 一致 |
| 阶段一完成组 | **16 / 25**（groups 1–16 全完成，group 17 部分 17/22 份 / 110 题，groups 18–25 未开始） | `master-list.md` 写 16 组落盘，本表多记 group 17 的 17 份（不计入统计） |
| 阶段二完成批 | **7 / 50**（batches 1–7 全完成，batch 8 部分 9/11 份 / 60 题，batches 9–50 未开始） | 一致 |
| 总修改源稿 | **stage-1 已读 357 + stage-1 partial 17 + stage-2 已改 91 + stage-2 partial 60** | — |

注：阶段二批 8 的 9 个完成单元对应的 11 份源稿里 11 道题 = `12-2+1`……按 ledger 实算为准。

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

直接子 Agent 并发上限 = 4。滚动保持 4 个槽位满载。

### 本轮首启（4 槽位）

| 槽 | 任务 | 源稿 / 题数 | 阻塞前项 | 备注 |
|---|---|---:|---|---|
| 1 | `phase2-rewrite-09` | 11 / 70 | 阶段一已审完 | 首批已发 digest |
| 2 | `phase2-rewrite-10` | 11 / 70 | 同上 | 同上 |
| 3 | `phase2-rewrite-11` | 11 / 70 | 同上 | 同上 |
| 4 | `phase1-read-18` | 22 / 140 | 无 | 只读 |

### 滚第二批（按依赖分先后）

- 已解锁阶段二（阶段一已审完）：batches **9–16** 与 **26–41** 共 24 + 8 = 不，直接可见的批次
- 待阶段一解锁：batches **17–25** 与 **42–50** 共 18 批——等阶段一 groups 17–25 落盘

实际本会话发起的子 Agent 不强依赖阶段的某些批次尚未完成。在 4 槽位空出后立即续派下一未起批。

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
