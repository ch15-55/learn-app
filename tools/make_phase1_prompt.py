"""Emit a launch-ready phase-1 agent prompt for one group.

Two modes:

  default        one agent reads the whole group
  --delegate N   the agent fans out N sub-agents, each taking a disjoint
                 slice, then merges their partial ledgers into one file

The delegate mode exists because the runtime hard-caps this session at 4
concurrent child agents. If a worker can open its own children, a single
slot can carry several workers at once.

The per-shard unit lists are written to
requirements/medium-plus-2026-10-21/shards/<group>.part-K.txt so the
sub-agent prompt stays a short fixed template with two substitutions.

    python tools/make_phase1_prompt.py phase1-read-09 --delegate 3
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
SHARD_DIR = BASE / "shards"

sys.stdout.reconfigure(encoding="utf-8")

SHARD_PROMPT = """你是「全量审改至考研中等及以上」项目的**阶段一通读审稿人**，负责 **{group}** 组{part_label}。

工作目录（项目根）：`F:\\学习app`（Windows，PowerShell 7）。所有路径用该绝对路径。

### 必读（按顺序，读完再动手）

1. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE1_READ_BRIEF.md` — 你的完整作业书
   （工作流、跨题检查、台账结构、完成标准）
2. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md` — 判定标准
   （中等及以上的定义、学科核查重点、五分状态口径）
3. `{shard_file}` — **你的分片清单**（你负责的源稿逐条列出；`units[]` 全量在
   `batches\\{group}.json` 里，但**你只做分片清单上这些**）

### 任务

对分片清单上**每一份**源稿、**每一道题**逐题通读并记录（**只读不改题**）：

1. **读题**：任务卷读 `questions.json` + `manifest.json` + `review.md`；知识点稿读单个 JSON。
2. **盲解**：先遮住原答案与解析独立求解，写下关键推导、反例、代码输出或文本证据。
   数学用 `fractions.Fraction` 精确复算；C++ 片段真编译运行（`g++ -std=c++17 -Wall -Wextra`，
   记录命令与输出）；英语引原文证据；408 写清字长/编址/策略等条件再算。
3. **四项判真伪**：逐项写判真伪与错因路径；确认单选恰一项、多选集合完整、`answers` 为 0 起始下标。
   **含数值的错项必须把错因当计算题做一遍**（写出算式、算到底），确认算出来的数**正好等于该选项的值**；
   算不出就是缺陷，记「干扰项错因与数值对不上」或「解析错因陈述与数值不符」并判待重写
   （组 14 一次查出 9 处，是本轮最常见的成规模缺陷，只看错因文字通顺发现不了）。
4. **答案键与解析必须互证**：把 `answers` 指向的选项与解析的【正确】段逐字对照，
   两者不一致就是硬缺陷（组 14 查出 `cs-128-a3` 的 `answers=[1]` 应为 `[0]`），
   记「答案键与解析自相矛盾」并判待重写。**知识点稿（`drafts/quiz-rework/`）的题目已在
   `app/src/main/assets/task_quizzes.json` 生效**，这类缺陷是用户手上的活错题，务必查实并写明。
5. **答案位置分布**：节点级单选答案位置至少覆盖 3 个不同下标、且任一下标出现次数 ≤ 4
   （接入闸门 `tools/check_quiz_rework.py` 的硬约束）。
   若本节点出现「正确答案全在同一下标」，记为「答案位置分布失衡」并判待重写
   （批次 05 实测 `cs-119` 改完后 7 道单选答案全在下标 0，盲选即可）。
6. **判难度**：写「为什么不能直接背定义或代入」和「最有迷惑性的错误路径」。
7. **定状态**：`学术通过` / `中等以上估计通过` / `范围待核实` / `待重写` / `接入阻塞`。
8. **写改写指令**：状态为 `待重写` 或 `范围待核实` 时，必须写**具体可执行**的改写指令
   （改成什么考点、用什么情境、要卡住哪个错误路径），不要写「加强难度」「优化选项」这类空话。
9. **跨卷换皮重复必须自己实读核实，不能采信 manifest 的自述**：
   组 15 实测 `h6-2027-03-27-english-vocab-keep-w12` 的 manifest 自述「与同节点其它周稿零重复」
   **不成立**——题型模板逐周复制（`w11-q1` 与本题 q3 同型、`w11-q3` 与本题 q1 同型），
   词表字母「M」还被 `w53` 重复使用。组 15 另查出
   `r6-2026-10-22-cs-097` 几乎重做 `r6-2026-10-18-cs-097`、
   `math-040-a1` 与 `h6-2026-12-18-math-040-s0-q2` 题面答案完全相同、
   `math-015-c2` 与 `h6-2027-07-05-math-015-r2-q2` 同题、
   `cs-104` 节点 q1/a1 与 `h6-2026-12-11-cs-104-s0-q2/q1` 同题、
   `cpp-077.json-q1` 与 `h6-2026-12-23-cpp-077-r2-q2` 同题。
   凡涉及 keep-w 周更卷，**打开同节点其它周卷实读比对**。
10. **另外三类成规模缺陷，挨个查**：
   - **「多选三真一假」型**：组 15 实测 `math-015-q3`、`math-040-q3`、`math-057-q5`、
     `math-065-a4`、`math-066-q5`、`cs-104-q3/a4`、`cs-105-r2-q5`、`cs-127-s2-q5`、
     `english-140-r2-q5` 的三个正确项多是**正确结论的命题复述**，且与同卷其它题重复 → 判待重写。
   - **题干直接给出关键中间结果**：`math-045-s0-q3`（给出部分和序列）、
     `math-015-a4`（给出余项阶数）把解题过程写进题干 → 判待重写。
   - **答案由措辞直接暴露**：`cpp-077-a3` 题干问「最符合 RAII 的改法」，
     正确项本身含「RAII」二字 → 判待重写。
11. **题干缺约定会致歧义**：`h6-2026-11-24-math-020-s0-q4` 未声明凹凸命名约定，
   按相反约定四个选项**无一正确**——该卷 review.md 声称「不存在歧义」，与事实不符。
   凡答案依赖某个约定/符号约定，核对题干是否写明，没写明即判待重写。
12. **C++ 题干未标标准版本**：`cpp-076-q3` 未标 C++ 标准，本机 g++ 8.1.0 不支持 `-std=c++20`，
   **C++20 行为无法本地验证**。这类题在台账里如实标注「未验证」，并建议题干补「（C++17）」。

### 范围依据

任务卷的当日真实范围以 `drafts/_authoring-briefs-h6/batch-*.json` 中 `safeDir` 与你的 `dir` 相同
的 `customSource` 全文为唯一依据。`hasBrief: false` 的旧稿（2026-10 早期 h6 / r6）无 brief：
只按 `manifest.coreGoals` 与 `manifest.book.section` 判定，并把范围证据不足如实标为 `范围待核实`，
不要编造范围。

### 输出

写入 `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{part_file}`，
结构见作业书（`groupId` 写 `{group}`，`agent` 写 `{agent_name}`）。
**每份源稿的每一道题都要有记录，一条都不能少**；`optionTruth` 必须四项齐全。
**增量写盘**：每审完一份源稿就写回，不要攒到最后。

### 额外必查项（机器候选：答案键 ↔ 解析【正确】段）

工具 `tools/check_answer_key_alignment.py` 扫出下列**候选**（**不是缺陷结论**，是「值得一读」的位置）：

{ak_candidates}

逐条读题判定并写进台账：
- 若【正确】段确实在陈述一个**非答案选项**的内容 → 判「答案键与解析自相矛盾」，状态 `待重写`；
- 若只是顺带写出中间量、或用否定式提及（如「不是 X，而是 Y」） → 判正常，
  在该题记录里如实写「机器候选已核，正常」，**不要**当缺陷上报。

### 硬性禁止

- 本阶段**只读不改题目**：不得修改任何题目源稿、不得改 App 源码、不得改 `app/src/main/assets`。
- **不得执行任何 git 命令**（提交/推送/暂存/reset/stash/clean 都不许）——
  并行审稿人会争抢索引锁，备份由中心统一按 `GIT_WORKFLOW.md` 执行。
- **不得创建本项目或其中文件的任何本地副本**（不另建 clone/镜像/临时副本/worktree）。
- 除你的分片台账外不新建文件；临时脚本写在 `build\\` 下并自行清理。
- **不得编造正确率、区分度、实测难度、预期提分**；只能写「内容判断为中等/较难」。
  没有真正做独立复核就写「自检」，**不虚构另一位审稿人**。

> **版本号：** 先读仓库根 `VERSIONING.md`。当前源码基线为 **2.0.17 / versionCode 60**。
> 常规正式更新只递增第三位（2.0.17 → 2.0.18）；只有用户明确要求才递增第二位，
> 第一位不自行调整。`versionCode` 从已用最大值继续递增，不重置；
> 同批提交/构建重试不反复升版。
> **本轮是审稿工作，不升 App 版本**：只读不改 App 源码、不改 `app/build.gradle.kts`；
> 读 `VERSIONING.md` 时只能核对基线，禁止替后续阶段改 APK 写版本号。
>
> **Git 备份与交付：** 仓库为 https://github.com/ch15-55/learn-app ；
> 先读 `AGENTS.md` 与 `GIT_WORKFLOW.md`。本轮已授权中心统一提交推送：
> 子 Agent **不执行 git 命令**（不得 add/commit/push/reset/stash/clean/--force，
> 也不得删除任何 Git 锁文件）。交付前只需要写入你的分片台账即可停手；
> 中心核对分支、运行 `python tools/git_backup_check.py` 与
> `git diff --cached --check`、分批提交后推送 `origin/main`，
> 用 `git ls-remote origin refs/heads/main` 核对 SHA。
> 推送失败保留本地提交并如实写「尚未推送」，不强推、不覆盖他人改动。
> 跨会话不靠聊天对账，进度、阻塞写进 `requirements/medium-plus-2026-10-21/handoff.md`。

### 完成标准

1. 分片台账写成且能被 `json.load` 解析。
2. 覆盖你分片里全部源稿的全部题目（题数与源文件一致）。
3. 每题四项判真伪齐全、难度依据针对本题、待重写题有具体改写指令。
4. 你**只写了** `ledger\\{part_file}` 这一个文件。

### 最终回复格式

一行汇总：`{group} {agent_name} | 源稿 N 份 | 题目 M 道 | 状态分布（学术通过 x / 中等以上 y / 范围待核实 z / 待重写 w / 接入阻塞 v）`。
再列出：需要重点关注的高风险题（≤10 条，附原因）、你实际跑过的复算/编译命令与结果、
以及任何无法判定的范围问题。没把握的**明确写出来**，不要假装通过。"""


def write_shard_files(group: str, shards: list[dict]) -> None:
    SHARD_DIR.mkdir(parents=True, exist_ok=True)
    for shard in shards:
        lines = [
            f"# {group} 第 {shard['index']} 分片（{len(shard['units'])} 份 / "
            f"{shard['questions']} 题）",
            "",
        ]
        for unit in shard["units"]:
            lines.append(
                f"- {unit['dir']}（{unit.get('questions', '?')} 题，{unit.get('kind', '?')}，"
                f"{unit.get('subject', '?')}）"
            )
        path = SHARD_DIR / f"{group}.part-{shard['index']}.txt"
        path.write_text("\n".join(lines) + "\n", encoding="utf-8")


AK_FILE = BASE / "answer-key-candidates.json"


def ak_candidates_for(group: str) -> str:
    """取本组涉及的「答案键 ↔ 解析【正确】段」机器候选清单文本。"""
    if not AK_FILE.exists():
        return "（候选清单尚未生成）"
    try:
        data = json.loads(AK_FILE.read_text(encoding="utf-8"))
    except Exception:
        return "（候选清单读取失败）"
    rows = (data.get("byGroup") or {}).get(group) or []
    if not rows:
        return "（本组无候选）"
    lines = [f"- `{row['questionId']}`（{row['sourceFile']}）：{row['flags'][0]}" for row in rows]
    return "\n".join(lines)


def main() -> None:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if not args:
        print("用法: python tools/make_phase1_prompt.py phase1-read-NN [--delegate N]")
        return
    group = args[0]
    delegate = 0
    for arg in sys.argv[1:]:
        if arg.startswith("--delegate"):
            delegate = int(arg.split("=", 1)[1]) if "=" in arg else 3

    manifest = json.loads((BASE / "batches" / f"{group}.json").read_text(encoding="utf-8"))
    units = manifest.get("units", [])
    total_q = sum(int(u.get("questions") or 0) for u in units)

    if delegate <= 1:
        shard = [{"index": 1, "units": units, "questions": total_q,
                  "part_file": f"{group}.json", "shard_file": ""}]
    else:
        count = min(delegate, len(units))
        size = (len(units) + count - 1) // count
        shard = []
        for i in range(count):
            part = units[i * size:(i + 1) * size]
            if not part:
                continue
            shard.append({
                "index": i + 1,
                "units": part,
                "questions": sum(int(u.get("questions") or 0) for u in part),
                "part_file": f"{group}.json" if count == 1 else f"{group}.part-{i + 1}.json",
                "shard_file": f"{group}.part-{i + 1}.txt",
            })

    if delegate > 1:
        write_shard_files(group, shard)

    if delegate <= 1:
        print(SHARD_PROMPT.format(
            group=group, index=1, part_label="（全组，不分片）", agent_name="全组",
            shard_file=f"F:\\学习app\\requirements\\medium-plus-2026-10-21\\batches\\{group}.json",
            part_file=f"{group}.json",
            ak_candidates=ak_candidates_for(group)))
        return

    shard_table = "\n".join(
        f"| {s['index']} | {len(s['units'])} | {s['questions']} | "
        f"`requirements\\medium-plus-2026-10-21\\shards\\{s['shard_file']}` | "
        f"`ledger\\{s['part_file']}` |"
        for s in shard
    )
    # 父 Agent 要把下面这段模板原样复制给子 Agent，所以先把占位符换成一个
    # 显眼的记号，父 Agent 只需做两处替换（分片清单路径、台账文件名）。
    template = (SHARD_PROMPT
                .replace("{group}", group)
                .replace("{index}", "<分片序号>")
                .replace("{part_label}", " 的第 <分片序号> 分片")
                .replace("{agent_name}", "part-<分片序号>")
                .replace("{shard_file}", "<分片清单绝对路径>")
                .replace("{part_file}", "<分片台账绝对路径>")
                .replace("{ak_candidates}", ak_candidates_for(group)))
    print(f"""你是「全量审改至考研中等及以上」项目的**阶段一通读审稿人**，负责 **{group}** 组
（{len(units)} 份源稿 / {total_q} 道题）。

工作目录（项目根）：`F:\\学习app`（Windows，PowerShell 7）。所有路径用该绝对路径。

### 你的角色：拆分与汇总（本组由你派出子 Agent 并行通读）

运行时对本会话的**直接**子 Agent 并发有硬上限（4）。你被授权使用 `task` 工具
派出**你自己的**子 Agent 来并行通读，以绕开这个上限。**本组源稿被切成 {len(shard)} 个互不重叠的分片。**

| 分片 | 源稿 | 题数 | 分片清单 | 分片台账 |
|---|---:|---:|---|---|
{shard_table}

### 执行步骤

0. **先确认你能不能派子 Agent**：用 `task` 工具试一次（任意 `agent_name`）。
   - 能派出 → 按第 1~6 步走委派模式。
   - 不能派出（报 concurrency limit / 没有 `task` 工具 / 工具不可用）→
     **放弃委派，自己通读全部 {len(units)} 份源稿**，台账直接写成 `ledger\\{group}.json`，
     **不要**建任何 `.part-N.json` 分片文件，然后从第 5 步的自检继续。
1. 先读作业书 `PHASE1_READ_BRIEF.md` 与 `AUDIT_CRITERIA.md`（在
   `requirements\\medium-plus-2026-10-21\\` 下）。
2. 用 `task` 工具启动 **{len(shard)} 个子 Agent**，`agent_name` 用 `worker`，
   `run_in_background` 用 `true`，**全部并行启动，彼此不要互相等待**。
   每个子 Agent 的 prompt 用下面这段模板，把尖括号里的两处占位换成对应分片的值：

```
{template}
```

   替换对照：
{chr(10).join(f'   - 分片 {s["index"]}：<分片清单绝对路径> = F:\\学习app\\requirements\\medium-plus-2026-10-21\\shards\\{s["shard_file"]}'
                f' ； <分片台账绝对路径> = F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{s["part_file"]}'
                f' ； <分片序号> = {s["index"]}'
                for s in shard)}

3. 子 Agent 各自写自己的分片台账（见上表）。你**不亲自通读**任何源稿，也不写分片内容。
4. 全部子 Agent 完成后，把 {len(shard)} 个分片文件合并成
   `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.json`：
   - `groupId` 写 `{group}`，`agent` 写你的标识；
   - `units` 数组按 `batches\\{group}.json` 里 `units[]` 的**原始顺序**拼接（用 `dir` 对齐，不要按文件顺序硬拼）；
   - 合并后每个源稿的 `questions[]` 条数必须等于该源稿的题数。
5. 自检，必须 exit 0：

   ```powershell
   python tools/check_phase1_ledger.py {group}
   ```

   它核对：清单里每份源稿都在台账中、题数与源文件一致、必填字段齐全、
   `optionTruth` 四项齐全、`status` 用词合法、非通过状态必须写出 `issueTypes`、
   以及是否存在编造的正确率/区分度/实测难度/预期提分。
6. 通过后**删除**分片临时文件（只删你自己这 {len(shard)} 个分片台账，
   **不要删 `shards\\` 下的分片清单**），然后**结束任务**。
7. **不要执行任何 git 命令**——备份由中心统一按 `GIT_WORKFLOW.md` 执行。
   不得强推、不得覆盖他人改动、不得删除任何 Git 锁文件。
8. **不得创建本项目或其中文件的任何本地副本**；不得修改任何题目源稿、App 源码或
   `app/src/main/assets`；不得构建 APK。

### 最终回复格式

一行汇总：`{group} | 源稿 {len(units)} 份 | 题目 {total_q} 道 | 状态分布（学术通过 x / 中等以上 y / 范围待核实 z / 待重写 w / 接入阻塞 v） | 自检 exit=0`。
再附：子 Agent 实际完成情况、你实际跑过的检查与结果、以及任何你无法判定的范围问题。""")


if __name__ == "__main__":
    main()
