# -*- coding: utf-8 -*-
"""Handle phase-1 groups that are *partly* reviewed: cover only the gap.

A group can be in three shapes on disk:

  A. only `ledger/<group>.json`                        -> already whole
  B. only `ledger/<group>.part-K.json`                 -> split, not merged
  C. `ledger/<group>.json` (partial) + part ledgers   -> mixed

Shape C is what groups 17/18 look like: an older center-side ledger covers
most of the group, and the rest still has to be reviewed.  `merge_parts.py`
cannot handle it, because it rebuilds the group ledger from the part ledgers
alone and would drop everything the old ledger already holds.

This tool therefore works on the *gap* between what is on disk and what the
batch manifest demands:

  split <group> <n>   find the uncovered sources, cut them into n shards,
                      write `shards/<group>.gap-K.json` and a prompt
  merge <group>       merge the group ledger + the gap ledgers into
                      `ledger/<group>.json`, then run the phase-1 gate

Usage:
  python tools/phase1_gap.py split phase1-read-17 1
  python tools/phase1_gap.py merge phase1-read-17
  python tools/phase1_gap.py --selftest
"""
from __future__ import annotations

import json
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
LEDGER = BASE / "ledger"
SHARDS = BASE / "shards"
BATCHES = BASE / "batches"
PROMPTS = ROOT / "build" / "prompts"
PARTS_OUT = ROOT / "build" / "merged-parts"

sys.stdout.reconfigure(encoding="utf-8")
PY = sys.executable


def read_json(p: Path):
    try:
        return json.loads(p.read_text("utf-8"))
    except Exception:  # noqa: BLE001
        return None


def unit_dirs(path: Path) -> list[str]:
    data = read_json(path)
    if not data:
        return []
    units = data.get("units", []) if isinstance(data, dict) else data
    return [u.get("dir") for u in units if isinstance(u, dict) and u.get("dir")]


def covered_dirs(group: str) -> set[str]:
    """Every source already covered by any ledger on disk for this group."""
    out: set[str] = set()
    for p in sorted(LEDGER.glob(f"{group}*.json")):
        out |= set(unit_dirs(p))
    return out


def split_units(units: list[dict], n: int) -> list[list[dict]]:
    """Round-robin by question count so no shard gets a heavy load."""
    if n < 1:
        raise ValueError("n must be >= 1")
    buckets: list[list[dict]] = [[] for _ in range(n)]
    load = [0] * n
    for u in sorted(units, key=lambda x: -int(x.get("questions") or 0)):
        i = load.index(min(load))
        buckets[i].append(u)
        load[i] += int(u.get("questions") or 0)
    for b in buckets:
        b.sort(key=lambda x: units.index(x))
    return [b for b in buckets if b]


def build_prompt(group: str, k: int, total: int, units: list[dict]) -> str:
    nq = sum(int(u.get("questions") or 0) for u in units)
    dirs = "\n".join(
        f"- {u.get('dir')}（{u.get('questions','?')} 题，{u.get('kind','?')}，{u.get('subject','?')}）"
        for u in units)
    return f"""你是「全量审改至考研中等及以上」项目的 **阶段一通读审稿人**，负责
**{group}** 的**补审分片 gap-{k}/{total}**（{len(units)} 份源稿 / {nq} 道题）。

这一组是**部分已审**：其余源稿的阶段一台账已在 `ledger\\{group}.json` 里，
你只负责下面这几份**尚未被审过**的源稿。

# 工作目录与硬约束
- 项目根：`F:\\学习app`（Windows，PowerShell 7）。**不要 cd**，所有路径写绝对路径。
- 你负责的源稿（**只审不改**）：
{dirs}
- **严禁**修改任何题目源稿、**严禁**改 `app/`、**严禁**改 `app/src/main/assets/`、
  **严禁**改 `requirements\\medium-plus-2026-10-21\\ledger\\{group}.json`（中心统一合并）。
- **严禁**执行任何 git 命令（add/commit/push/reset/stash/clean/--force 都不许），
  不删任何 Git 锁文件，不覆盖他人改动。
- **严禁**创建项目副本。临时脚本写 `F:\\学习app\\build\\p1r{group[-2:]}gap{k}\\` 下。
- 本阶段**只读不改题**；本轮是审稿工作，**不升 App 版本**，不动 `app/build.gradle.kts`。

# 必读（按顺序）
1. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE1_READ_BRIEF.md`（作业书：工作流、跨题检查、台账结构、完成标准）
2. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md`（中等及以上的定义、学科核查、五分状态口径）
3. 你的分片清单：`F:\\学习app\\requirements\\medium-plus-2026-10-21\\shards\\{group}.gap-{k}.json`
4. 同组已审部分的格式参照（照抄结构与措辞粒度）：
   `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.json`
5. 该组已有的机器候选清单（**是候选，不是结论**，逐条读题判定）：
   `F:\\学习app\\requirements\\medium-plus-2026-10-21\\answer-key-candidates.json` 里 `byGroup["{group}"]`

# 每题必做
1. **盲解**：遮住原答案与解析独立求解，写下关键推导/反例/代码输出/文本证据。
   - 数学用 `fractions.Fraction` 精确复算；C++ 真编译运行（`g++ -std=c++17 -Wall -Wextra`）并记录命令与输出；
   - 英语引原文证据；408 写清字长/编址/缓存策略/频率指令数/bit-Byte/单程-RTT/存储转发/窗口序号。
2. **四项判真伪**：每项写判真伪与错因路径；确认单选恰一项、多选集合完整、`answers` 为 0 起始下标。
   - **含数值的错项必须把错因当计算题做一遍**，确认算出来的数**正好等于**该选项上的值；
     算不出就是缺陷，记「干扰项错因与数值对不上」或「解析错因陈述与数值不符」并判待重写。
3. **答案键与解析【正确】段必须互证**：不一致记「答案键与解析自相矛盾」判待重写。
   `drafts/quiz-rework/` 的题**已经进** `app/src/main/assets/task_quizzes.json`，
   是用户手上的活错题，务必查实并写明。
4. **答案位置分布**：节点级单选答案位置至少覆盖 3 个不同下标、且任一下标 ≤ 4。
   出现「正确答案全在同一下标」记「答案位置分布失衡」判待重写（盲选即可答对 = 题白给）。
5. **判难度**：写「为什么不能直接背定义或代入」和「最有迷惑性的错误路径」，须针对本题，不得复制模板句。
6. **定状态**：`学术通过` / `中等以上估计通过` / `范围待核实` / `待重写` / `接入阻塞`。
7. **写改写指令**：状态 `待重写` / `范围待核实` 时写**具体可执行**指令
   （改成什么考点、什么情境、卡住哪个错误路径），不许写「加强难度」「优化选项」这类空话。
8. **跨卷换皮重复**：凡涉及 keep-w 周更卷，**打开同节点其它周卷实读比对**，不采信 manifest 自述；
   同 `nodeId` 多卷角度是否真的不同。
9. **三类成规模缺陷要盯**：「多选三真一假」型（同一结论的三次命题复述 + 一条荒谬错项）、
   题干直接给出关键中间结果、答案由措辞直接暴露（正确项自带答案关键词）。
10. **题干缺约定会致歧义**：凡答案依赖某约定/符号约定，核对题干是否写明，没写明即判待重写。
11. **C++ 题干未标标准版本**：本机 `g++ 8.1.0` 不支持 `-std=c++20`，C++20 行为无法本地验证；
    如实标「未验证」，建议题干补「（C++17）」。

# 范围依据
任务卷的当日真实范围以 `drafts/_authoring-briefs-h6/batch-*.json` 中 `safeDir` = 你的 `dir`
的 `customSource` 全文为唯一依据。`hasBrief: false` 的旧稿（2026-10 早期 h6 / r6）无 brief：
只按 `manifest.coreGoals` 与 `manifest.book.section` 判定，把范围证据不足如实标为 `范围待核实`，
**不要编造范围**。

# 输出
写入 `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.gap-{k}.json`，
结构与 `ledger\\{group}.json` **完全一致**：
顶层 `{{"groupId": "{group}", "agent": "phase1-worker-{group}-gap{k}", "units": [...]}}`，
`units[]` 只含你负责的这几份，**顺序与你的分片清单一致**。
每个 unit 含：`dir` / `kind` / `nodeId` / `taskId` / `assessmentId` / `revision` /
`scopeEvidence` / `scopeNote` / `crossChecks` / `questions[]`。
每题含：`id` / `status` / `issueTypes` / `independentSolve` / `optionTruth`（**四项齐全**）/
`answerCheck` / `difficultyRationale` / `currentKnowledgeUse` / `estimatedMinutes` /
`rewriteDirective` / `evidence`。
**增量写盘**：每审完一份源稿就写回，别攒到最后。
**不得编造正确率、区分度、实测难度、预期提分**；只能写「内容判断为中等/较难」。
没有真正做独立复核就写「自检」，**不虚构另一位审稿人**。

# 自检
写临时脚本逐 unit 核对「台账题数 == 源稿实际题数」「`optionTruth` 四项齐全」
「`status` 用词合法」「非通过状态有 `issueTypes`」，输出**读了多少条、期望多少条、漏了多少条**的覆盖计数。
中心合并后还会跑 `python tools/check_phase1_ledger.py {group}`，你这一分片相关的报错必须归零。

# 收尾
- **不要** `git add` / `git commit`。
- 最终回复一行：`{group} gap-{k}/{total} | 源稿 {len(units)} 份 | 题目 {nq} 道 |
  状态分布（学术通过 x / 中等以上 y / 范围待核实 z / 待重写 w / 接入阻塞 v） | 覆盖 读/期望/漏`，
  再附：≤10 条高风险题（附原因）、你实际跑过的复算/编译命令与结果、无法判定的范围问题。
  没把握的**明确写出来**，不要假装通过。

不要做清单以外的额外动作。完成后停。
"""


def cmd_split(group: str, n: int) -> int:
    man = read_json(BATCHES / f"{group}.json")
    if not man:
        print("找不到批次清单：%s" % (BATCHES / f"{group}.json"))
        return 2
    units = man.get("units", [])
    have = covered_dirs(group)
    gap = [u for u in units if u.get("dir") not in have]
    print(f"{group}: 清单 {len(units)} 份，已覆盖 {len(have)} 份，缺口 {len(gap)} 份 "
          f"({sum(int(u.get('questions') or 0) for u in gap)} 题)")
    if not gap:
        print("没有缺口，无需拆分")
        return 0
    parts = split_units(gap, n)
    SHARDS.mkdir(parents=True, exist_ok=True)
    PROMPTS.mkdir(parents=True, exist_ok=True)
    for i, part in enumerate(parts, 1):
        q = sum(int(u.get("questions") or 0) for u in part)
        print(f"  gap-{i}: {len(part)} 份 / {q} 题")
        (SHARDS / f"{group}.gap-{i}.json").write_text(
            json.dumps(part, ensure_ascii=False, indent=1), encoding="utf-8")
        (PROMPTS / f"phase1-{group}-gap-{i}.md").write_text(
            build_prompt(group, i, len(parts), part), encoding="utf-8")
    print("已写出 shards/%s.gap-*.json 与 build/prompts/phase1-%s-gap-*.md" % (group, group))
    return 0


def cmd_merge(group: str) -> int:
    man = read_json(BATCHES / f"{group}.json")
    if not man:
        print("找不到批次清单")
        return 2
    order = [u.get("dir") for u in man.get("units", [])]

    units: dict[str, dict] = {}
    dup: list[str] = []
    for p in sorted(LEDGER.glob(f"{group}*.json")):
        if p.name == f"{group}.json" and not any(
                x.name.startswith(f"{group}.gap-") for x in LEDGER.glob(f"{group}*.json")):
            # whole-group ledger alone, nothing to merge
            pass
        data = read_json(p)
        if not data:
            print("!! 台账读取失败：%s" % p.name)
            return 1
        for u in data.get("units", []):
            d = u.get("dir")
            if not d:
                continue
            if d in units:
                dup.append(f"{d}（{p.name}）")
                continue
            units[d] = u
    if dup:
        print("!! 源稿在多个台账中重复，先解决：")
        for d in dup:
            print("   -", d)
        return 1
    missing = [d for d in order if d not in units]
    if missing:
        print("!! 以下源稿无台账覆盖：")
        for m in missing:
            print("   -", m)
        return 1
    extra = [d for d in units if d not in order]
    if extra:
        print("!! 台账里有清单外的源稿：", extra)
        return 1

    out = {
        "groupId": group,
        "agent": "phase1-worker（中心合并：整组台账 + 补审分片）",
        "phase": 1,
        "units": [units[d] for d in order],
    }
    (LEDGER / f"{group}.json").write_text(
        json.dumps(out, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    nq = sum(len(u.get("questions", [])) for u in out["units"])
    print(f"已合并 -> ledger\\{group}.json：{len(order)} 份源稿 / {nq} 道题")

    dest = PARTS_OUT / group
    dest.mkdir(parents=True, exist_ok=True)
    for p in sorted(LEDGER.glob(f"{group}.gap-*.json")):
        shutil.move(str(p), str(dest / p.name))
    print("补审分片台账已移到 %s" % dest.relative_to(ROOT))

    r = subprocess.run([PY, "tools/check_phase1_ledger.py", group], cwd=str(ROOT),
                       capture_output=True, text=True, encoding="utf-8", errors="replace")
    print((r.stdout or "") + (r.stderr or ""))
    print("exit =", r.returncode)
    return r.returncode


def selftest() -> int:
    ok = True
    units = [{"dir": f"u{i}", "questions": 5 if i % 2 == 0 else 10,
              "kind": "task", "subject": "math"} for i in range(6)]
    p = split_units(units, 3)
    ok = ok and len(p) == 3 and all(p)
    ok = ok and sorted(u["dir"] for b in p for u in b) == sorted(u["dir"] for u in units)
    print(f"[自测] 6 份 -> {len(p)} 片，覆盖完整={ok}")
    p2 = split_units(units, 1)
    ok = ok and len(p2) == 1 and len(p2[0]) == 6
    print(f"[自测] 6 份 -> 1 片，份数={len(p2[0])}")
    p3 = split_units(units, 30)
    ok = ok and sum(len(b) for b in p3) == 6 and all(p3)
    print(f"[自测] 反例 n=30 -> {len(p3)} 片，全部非空且覆盖完整")
    try:
        split_units(units, 0)
        print("[自测] 反例 n=0 未报错 —— 失败")
        ok = False
    except ValueError:
        print("[自测] 反例 n=0 正确报错")
    return 0 if ok else 1


def main() -> int:
    if "--selftest" in sys.argv:
        return selftest()
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(args) < 2:
        print(__doc__)
        return 2
    cmd, group = args[0], args[1]
    if cmd == "split":
        n = int(args[2]) if len(args) > 2 else 1
        return cmd_split(group, n)
    if cmd == "merge":
        return cmd_merge(group)
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main())
