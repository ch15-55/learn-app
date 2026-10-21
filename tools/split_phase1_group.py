# -*- coding: utf-8 -*-
"""Split one phase-1 review group into N smaller parts.

Same motivation as split_phase2_batch.py: a full phase-1 group is 22 source
files / 140 questions, and measured on 2026-10-21 a worker doing 7 units in
one turn was cut off by the runtime token ceiling. Smaller parts finish
inside the budget.

Writes:
  requirements/medium-plus-2026-10-21/shards/<group>.part-K.json
        unit list for part K (array, same shape as batches/<group>.json units[])
  build/prompts/phase1-<group>-part-K.md
        a launch-ready prompt for that part

Each part's worker writes `ledger/<group>.part-K.json`; the center merges with
`python tools/merge_parts.py <group>`.

Usage:
  python tools/split_phase1_group.py phase1-read-19 2
  python tools/split_phase1_group.py phase1-read-19 2 --dry-run
  python tools/split_phase1_group.py --selftest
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

sys.path.insert(0, str(ROOT / "tools"))
from split_phase2_batch import split_units  # noqa: E402  (shared balancing)


def build_prompt(group: str, part_idx: int, total_parts: int, units: list) -> str:
    nq = sum(int(u.get("questions") or 0) for u in units)
    dirs = "\n".join(
        f"- {u.get('dir')}（{u.get('questions','?')} 题，{u.get('kind','?')}，{u.get('subject','?')}）"
        for u in units)
    return f"""你是「全量审改至考研中等及以上」项目的 **阶段一通读审稿人**，负责
**{group}** 的**第 {part_idx}/{total_parts} 分片**（{len(units)} 份源稿 / {nq} 道题）。

# 工作目录与硬约束
- 项目根：`F:\\学习app`（Windows，PowerShell 7）。**不要 cd**，所有路径写绝对路径。
- 你负责的源稿（**只审不改**）：
{dirs}
- **严禁**修改任何题目源稿、**严禁**改 `app/`、**严禁**改 `app/src/main/assets/`、
  **严禁**改 `requirements/medium-plus-2026-10-21/ledger/{group}.json`（中心统一合并）。
- **严禁**执行任何 git 命令（add/commit/push/reset/stash/clean/--force 都不许），
  不删任何 Git 锁文件，不覆盖他人改动。
- **严禁**创建项目副本。临时脚本写 `F:\\学习app\\build\\p1r{group[-2:]}p{part_idx}\\` 下。
- 本阶段**只读不改题**；本轮是审稿工作，**不升 App 版本**，不动 `app/build.gradle.kts`。

# 必读（按顺序）
1. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE1_READ_BRIEF.md`（作业书：工作流、跨题检查、台账结构、完成标准）
2. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md`（中等及以上的定义、学科核查、五分状态口径）
3. 你的分片清单：`F:\\学习app\\requirements\\medium-plus-2026-10-21\\shards\\{group}.part-{part_idx}.json`
4. 已完成分片的格式参照（照抄结构与措辞粒度）：
   `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\phase1-read-18.json`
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
写入 `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.part-{part_idx}.json`，
结构与 `ledger\\phase1-read-18.json` **完全一致**：
顶层 `{{"groupId": "{group}", "agent": "phase1-worker-{group}-p{part_idx}", "units": [...]}}`，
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
```powershell
cd F:\\学习app
python tools/check_phase1_ledger.py {group}
```
它检查**整组**（含别的分片）。你这一分片相关的报错必须归零；
属于**别的分片**的报错如实说明「不属本分片」即可。
若它因分片台账不在 `ledger\\{group}.json` 而读不到，
用等价自检代替：写临时脚本逐 unit 核对「台账题数 == 源稿实际题数」「`optionTruth` 四项齐全」
「`status` 用词合法」「非通过状态有 `issueTypes`」，输出**读了多少条、期望多少条、漏了多少条**的覆盖计数。

# 收尾
- **不要** `git add` / `git commit`。
- 最终回复一行：`{group} 第 {part_idx}/{total_parts} 分片 | 源稿 {len(units)} 份 | 题目 {nq} 道 |
  状态分布（学术通过 x / 中等以上 y / 范围待核实 z / 待重写 w / 接入阻塞 v） | 覆盖 读/期望/漏`，
  再附：≤10 条高风险题（附原因）、你实际跑过的复算/编译命令与结果、无法判定的范围问题。
  没把握的**明确写出来**，不要假装通过。

不要做清单以外的额外动作。完成后停。
"""


def selftest() -> int:
    units = [{"dir": f"u{i}", "questions": 5 if i % 2 == 0 else 10,
              "kind": "task", "subject": "math"} for i in range(22)]
    parts = split_units(units, 2)
    ok = len(parts) == 2
    ok = ok and sum(len(p) for p in parts) == 22
    flat = [u["dir"] for p in parts for u in p]
    ok = ok and flat == [u["dir"] for u in units]
    ok = ok and all(p for p in parts)
    q = [sum(u["questions"] for u in p) for p in parts]
    print(f"[自测] 22 份 -> {len(parts)} 分片，题量分布={q}，顺序保持={flat == [u['dir'] for u in units]}")
    many = split_units(units, 30)
    ok = ok and all(p for p in many) and sum(len(p) for p in many) == 22
    print(f"[自测] 反例 n=30 -> {len(many)} 片，全部非空且覆盖完整")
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
            (PROMPTS / f"phase1-{group}-part-{i}.md").write_text(
                build_prompt(group, i, len(parts), part), encoding="utf-8")
    if not dry:
        print(f"已写出 shards/{group}.part-*.json 与 build/prompts/phase1-{group}-part-*.md")
    return 0


if __name__ == "__main__":
    sys.exit(main())
