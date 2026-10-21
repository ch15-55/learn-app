# -*- coding: utf-8 -*-
"""Split one phase-2 batch into N smaller parts so each worker stays under
the runtime's per-agent token ceiling.

Why: a full batch is 11 source files / 70 questions. Measured on 2026-10-21,
workers doing 9-11 units in one turn were cut off by the Token Plan usage
limit *after* finishing the rewrites but *before* writing the ledger. Smaller
parts finish inside the budget and can be re-dispatched independently.

Writes:
  requirements/medium-plus-2026-10-21/shards/<group>.part-K.json
        unit list for part K (same shape as batches/<group>.json units[])
  build/prompts/phase2-<group>-part-K.md
        a launch-ready prompt for that part

Then each part's worker writes `ledger/<group>.part-K.json`, and the center
merges with `python tools/merge_parts.py <group>`.

Usage:
  python tools/split_phase2_batch.py phase2-rewrite-12 2
  python tools/split_phase2_batch.py phase2-rewrite-12 3 --dry-run
  python tools/split_phase2_batch.py --selftest
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
SHARDS = BASE / "shards"
PROMPTS = ROOT / "build" / "prompts"

sys.stdout.reconfigure(encoding="utf-8")


def split_units(units: list, n: int) -> list[list]:
    """Balance by question count, preserving the original order inside a part."""
    if n <= 1:
        return [list(units)]
    total = sum(int(u.get("questions") or 0) for u in units)
    target = max(1, total // n)
    parts: list[list] = []
    cur: list = []
    cur_q = 0
    for u in units:
        q = int(u.get("questions") or 0)
        if cur and cur_q >= target and len(parts) < n - 1:
            parts.append(cur)
            cur, cur_q = [], 0
        cur.append(u)
        cur_q += q
    if cur:
        parts.append(cur)
    return parts


def build_prompt(group: str, part_idx: int, total_parts: int, units: list) -> str:
    nq = sum(int(u.get("questions") or 0) for u in units)
    dirs = "\n".join(
        f"- {u.get('dir')}（{u.get('questions','?')} 题，{u.get('kind','?')}，{u.get('subject','?')}）"
        for u in units)
    return f"""你是「全量审改至考研中等及以上」项目的 **阶段二改稿人**，负责
**{group}** 的**第 {part_idx}/{total_parts} 分片**（{len(units)} 份源稿 / {nq} 道题）。

# 工作目录与硬约束
- 项目根：`F:\\学习app`（Windows，PowerShell 7）。**不要 cd**，所有路径写绝对路径。
- 你**只改**下面这 {len(units)} 份源稿（+ 你的分片台账）：
{dirs}
- **严禁**改其它组的源稿、**严禁**改 `app/`、**严禁**改 `app/src/main/assets/`、
  **严禁**改 `requirements/medium-plus-2026-10-21/ledger/{group}.json`（那个由中心合并）。
- **严禁**执行任何 git 命令（add/commit/push/reset/stash/clean/--force 都不许），
  不删任何 Git 锁文件，不覆盖他人改动。
- **严禁**创建项目副本、克隆、worktree 或临时镜像。
- 临时脚本与改写前快照写 `F:\\学习app\\build\\p2r{group[-2:]}p{part_idx}\\` 下，交付前清理。
- 本轮是题稿工作，**不升 App 版本**，不动 `app/build.gradle.kts`。

# 起步（按顺序）
1. `cd F:\\学习app && python tools/make_phase2_prompt.py {group}` —— **完整读完输出**作为作业书
   （含版本号 2.0.17/code60 条款与 Git 备份条款）。
2. `python tools/extract_phase1_digest.py {group}` —— 结果在
   `F:\\学习app\\build\\p2digests\\{group}.json`，**直接读它**取你这几份源稿每题的
   `status` / `optionTruth` / `answerCheck` / `difficultyRationale` / `currentKnowledgeUse` /
   `rewriteDirective` / `evidence`。
3. 读 `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE2_REWRITE_BRIEF.md` 与
   `AUDIT_CRITERIA.md`。
4. **先拍改写前快照**再动手：`beforeHash` 的唯一来源是「动手改之前」的磁盘现文。
   把你这几份源稿的 `questions.json`（或知识点稿整文件）复制到
   `F:\\学习app\\build\\p2r{group[-2:]}p{part_idx}\\snap\\` 下；
   **验证快照保真**：对「不打算改」的题，快照题对象必须与磁盘当前值逐字一致。

# 改写要求
- 台账 `status` 为 `待重写` / `范围待核实` / `接入阻塞` → **必须实质改写**（不是改标签、不是调选项顺序）。
- `学术通过` / `中等以上估计通过` → **保留**，只修台账指出的必要问题。不要为「修改量」破坏好题。
- 难度只能来自**有效推理**（识别关键条件、选择/转换方法、整合信息、辨析边界/反例、参数讨论、
  条件组合、迁移），**不来自**长题干、长计算、偏门知识、歧义、没学过的概念。
- **每个数值型错项的错因要能算出该选项的精确值**：把错因当计算题做一遍，
  算出来的数必须**正好等于**选项上的值。算不出就是缺陷。
- **答案位置分布**：节点级单选答案下标至少覆盖 3 个不同下标、且任一下标 ≤ 4。
  出现「正确答案全在 0」就**只重排选项顺序**，不改选项内容与判真伪；重排后解析里的
  位置指代要改成按内容指代。
- **C++**：只用 C++17 基础特性，**真编译运行** `g++ -std=c++17 -Wall -Wextra`，
  记录真实命令与输出；题干标「（C++17）」；未定义行为改问「行为类别」。
- **英语**：**自编材料**并标「自编，非真题原文」；答案必须能从给定文本唯一推出；
  **不考词表成员身份**。
- **解析四段**：`【正确】`（推导/编译输出/原文引文）/ `【错项】`（**每个**错项的具体错因，一个不漏）/
  `【考点】`（当前知识在哪一步起作用）/ `【复习定位】`（指向真实小节的具体动作）。
  **按内容引用选项**，禁止「选项 A」「第 2 项」「选项0」等位置指代。
- **长度泄答**：正确项平均长 ÷ 错项平均长 ≤ **1.6**（知识点稿与任务卷同口径）。
- 任务卷三件套同步：`manifest.revision` 递增、`revisionNote` 写本轮改动；
  `assessmentId` / `taskId` / `nodeId` / `unitId` **一律不改**；`scope.fingerprint` **不动**；
  题目 `id` 不变；`manifest.questions[].difficulty` 写你**实际判定的**难度（2 或 3）；
  `manifest.totalEstimatedMinutes` 必须等于逐题 `estimatedMinutes` 之和。
- 知识点稿：字段集必须恰好是 `id, prompt, options, answers, explanation, difficulty, mode, coversCurrent`
  （外加可选 `applied`），槽位 id / `applied` 标记 / `coversCurrent` / `mode` 保持合规。

# 输出
1. 改后的源稿（只限上面这几份）。
2. **分片台账**：`F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.part-{part_idx}.json`
   顶层 `{{"groupId": "{group}", "agent": "phase2-worker-{group}-p{part_idx}", "units": [...]}}`，
   `units[]` 顺序与你负责的清单一致。每个 unit 含
   `dir` / `kind` / `nodeId` / `taskId` / `revisionBefore` / `revisionAfter`；
   每题含 `id` / `action`（`重写`|`保留`|`微修`）/ `beforeHash` / `afterHash` /
   `problemCategory` / `changeSummary` / `independentSolveAfter` / `optionTruthAfter`（四项齐全，
   标 true 的项数 == 该题实际答案数）/ `answerCheck` / `difficultyRationale` /
   `currentKnowledgeUse` / `estimatedMinutes` / `verification` / `status`。
   哈希口径：`sha256(json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8"))`。
   `beforeHash` 取自改写前快照，`afterHash` 取自当前磁盘现文；
   `action=保留` 时两者必须相同——若不同，说明那题其实被改了，按实际改标注。

# 闸门
```powershell
cd F:\\学习app
python tools/check_phase2_ledger.py {group}
python tools/check_phase2_content.py {group}
```
这两条会检查**整组**（含别的分片）。你这一分片相关的报错必须归零；
属于**别的分片**的报错如实说明「不属本分片」即可。
`check_phase2_ledger.py` 若因分片台账不在 `ledger/{group}.json` 而读不到，
用等价自检代替：写临时脚本逐题比对 `afterHash` 与磁盘现文重算值、
`optionTruthAfter` 的 true 数与磁盘 `answers` 长度，输出**读了多少条、期望多少条、漏了多少条**。

# 收尾
- 通过后删除你的快照目录（`build/` 下，git 已 ignore）。
- **不要** `git add` / `git commit`。
- 最终回复一行：`{group} 第 {part_idx}/{total_parts} 分片 | 源稿 {len(units)} 份 | 题目 {nq} 道 |
  重写 x | 保留 y | 微修 z | 仍待处理 w`，再附数学复算结论、C++ 真实编译输出、英语文本依据、
  以及你无法达标的题（明确写出，不要假装通过）。

不要做清单以外的额外动作。完成后停。
"""


def selftest() -> int:
    units = [{"dir": f"u{i}", "questions": 5 if i % 2 == 0 else 10,
              "kind": "task", "subject": "math"} for i in range(11)]
    parts = split_units(units, 2)
    ok = len(parts) == 2
    ok = ok and sum(len(p) for p in parts) == 11
    flat = [u["dir"] for p in parts for u in p]
    ok = ok and flat == [u["dir"] for u in units]          # 顺序不变
    ok = ok and all(p for p in parts)                      # 无空片
    q = [sum(u["questions"] for u in p) for p in parts]
    print(f"[自测] 分片数={len(parts)} 覆盖={len(flat)}/11 题量分布={q} 顺序保持={flat == [u['dir'] for u in units]}")
    # 反例：n=1 应原样返回
    one = split_units(units, 1)
    ok = ok and len(one) == 1 and len(one[0]) == 11
    print(f"[自测] 反例 n=1 -> {len(one)} 片 / {len(one[0])} 份")
    # 反例：n 大于份数时不应产生空片
    many = split_units(units, 20)
    ok = ok and all(p for p in many)
    print(f"[自测] 反例 n=20 -> {len(many)} 片，全部非空={all(p for p in many)}")
    return 0 if ok else 1


def main() -> int:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if "--selftest" in sys.argv:
        return selftest()
    if not args:
        print(__doc__)
        return 2
    group = args[0]
    n = int(args[1]) if len(args) > 1 else 2
    dry = "--dry-run" in sys.argv

    man = json.loads((BASE / "batches" / f"{group}.json").read_text("utf-8"))
    units = man.get("units", [])
    parts = split_units(units, n)
    SHARDS.mkdir(parents=True, exist_ok=True)
    PROMPTS.mkdir(parents=True, exist_ok=True)

    print(f"{group}: {len(units)} 份 / {sum(int(u.get('questions') or 0) for u in units)} 题 -> {len(parts)} 分片")
    for i, part in enumerate(parts, 1):
        q = sum(int(u.get("questions") or 0) for u in part)
        print(f"  part-{i}: {len(part)} 份 / {q} 题")
        if not dry:
            (SHARDS / f"{group}.part-{i}.json").write_text(
                json.dumps(part, ensure_ascii=False, indent=1), encoding="utf-8")
            (PROMPTS / f"phase2-{group}-part-{i}.md").write_text(
                build_prompt(group, i, len(parts), part), encoding="utf-8")
    if not dry:
        print(f"已写出分片清单 shards/{group}.part-*.json 与提示词 build/prompts/phase2-{group}-part-*.md")
    return 0


if __name__ == "__main__":
    sys.exit(main())
