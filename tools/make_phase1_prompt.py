"""Emit a launch-ready phase-1 agent prompt for one group.

Two modes:

  default        one agent reads the whole group
  --delegate N   the agent fans out N sub-agents, each taking a disjoint
                 slice, then merges their partial ledgers into one file

The delegate mode exists because the runtime hard-caps this session at 4
concurrent child agents. If a worker can open its own children, a single
slot can carry several workers at once.

    python tools/make_phase1_prompt.py phase1-read-09
    python tools/make_phase1_prompt.py phase1-read-09 --delegate 3
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"

sys.stdout.reconfigure(encoding="utf-8")

SHARD_INSTRUCTIONS = """你是「全量审改至考研中等及以上」项目的**阶段一通读审稿人**，负责 **{group}** 组的第 {index} 分片。

工作目录（项目根）：`F:\\学习app`（Windows，PowerShell 7）。所有路径用该绝对路径。

### 必读（按顺序，读完再动手）

1. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE1_READ_BRIEF.md` — 你的完整作业书
   （工作流、跨题检查、台账结构、完成标准）
2. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md` — 判定标准
   （中等及以上的定义、学科核查重点、五分状态口径）
3. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\batches\\{group}.json` — 你的分片清单
   （`units[]` 是全部源稿；**你只做下面列出的这 {count} 份**）

### 你的分片（{count} 份源稿 / {questions} 道题）

{units}

### 任务

对上面**每一份**源稿、**每一道题**逐题通读并记录（**只读不改题**）：

1. **读题**：任务卷读 `questions.json` + `manifest.json` + `review.md`；知识点稿读单个 JSON。
2. **盲解**：先遮住原答案与解析独立求解，写下关键推导、反例、代码输出或文本证据。
   数学用 `fractions.Fraction` 精确复算；C++ 片段真编译运行（`g++ -std=c++17 -Wall -Wextra`，
   记录命令与输出）；英语引原文证据；408 写清字长/编址/策略等条件再算。
3. **四项判真伪**：逐项写判真伪与错因路径；确认单选恰一项、多选集合完整、`answers` 为 0 起始下标。
4. **判难度**：写「为什么不能直接背定义或代入」和「最有迷惑性的错误路径」。
5. **定状态**：`学术通过` / `中等以上估计通过` / `范围待核实` / `待重写` / `接入阻塞`。
6. **写改写指令**：状态为 `待重写` 或 `范围待核实` 时，必须写**具体可执行**的改写指令
   （改成什么考点、用什么情境、要卡住哪个错误路径），不要写「加强难度」「优化选项」这类空话。

### 范围依据

任务卷的当日真实范围以 `drafts/_authoring-briefs-h6/batch-*.json` 中 `safeDir` 与你的 `dir` 相同
的 `customSource` 全文为唯一依据。`hasBrief: false` 的旧稿（2026-10 早期 h6 / r6）无 brief：
只按 `manifest.coreGoals` 与 `manifest.book.section` 判定，并把范围证据不足如实标为 `范围待核实`，
不要编造范围。

### 输出

写入 `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{part_file}`，
结构见作业书（`groupId` 写 `{group}`，`agent` 写 `part-{index}`）。
**每份源稿的每一道题都要有记录，一条都不能少**；`optionTruth` 必须四项齐全。
**增量写盘**：每审完一份源稿就写回，不要攒到最后。

### 硬性禁止

- 本阶段**只读不改题目**：不得修改任何题目源稿、不得改 App 源码、不得改 `app/src/main/assets`。
- **不得执行任何 git 命令**（提交/推送/暂存/reset/stash/clean 都不许）——
  并行审稿人会争抢索引锁，备份由中心统一按 `GIT_WORKFLOW.md` 执行。
- **不得创建本项目或其中文件的任何本地副本**（不另建 clone/镜像/临时副本/worktree）。
- 除你的分片台账外不新建文件；临时脚本写在 `build\\` 下并自行清理。
- **不得编造正确率、区分度、实测难度、预期提分**；只能写「内容判断为中等/较难」。
  没有真正做独立复核就写「自检」，**不虚构另一位审稿人**。

### 完成标准

1. 分片台账写成且能被 `json.load` 解析。
2. 覆盖你分片里全部源稿的全部题目（题数与源文件一致）。
3. 每题四项判真伪齐全、难度依据针对本题、待重写题有具体改写指令。
4. 你**只写了** `ledger\\{part_file}` 这一个文件。

### 最终回复格式

一行汇总：`{group} part-{index} | 源稿 {count} 份 | 题目 {questions} 道 | 状态分布（学术通过 x / 中等以上 y / 范围待核实 z / 待重写 w / 接入阻塞 v）`。
再列出：需要重点关注的高风险题（≤10 条，附原因）、你实际跑过的复算/编译命令与结果、
以及任何无法判定的范围问题。没把握的**明确写出来**，不要假装通过。"""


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
        shard = [{"index": 1, "units": units, "part_file": f"{group}.json", "final": True}]
    else:
        count = min(delegate, len(units))
        size = (len(units) + count - 1) // count
        shard = []
        for i in range(count):
            part = units[i * size:(i + 1) * size]
            if not part:
                continue
            part_file = f"{group}.json" if count == 1 else f"{group}.part-{i + 1}.json"
            shard.append({"index": i + 1, "units": part, "part_file": part_file, "final": count == 1})

    blocks = []
    for s in shard:
        unit_lines = "\n".join(
            f'- {u["dir"]}（{u.get("questions", "?")} 题，{u.get("kind", "?")}，{u.get("subject", "?")}）'
            for u in s["units"]
        )
        blocks.append(SHARD_INSTRUCTIONS.format(
            group=group, index=s["index"], count=len(s["units"]),
            questions=sum(int(u.get("questions") or 0) for u in s["units"]),
            units=unit_lines, part_file=s["part_file"],
        ))

    if delegate <= 1:
        print(blocks[0])
        return

    # 委派模式：父 Agent 只做拆分、派发、合并、自检，不亲自通读。
    plan = "\n\n".join(
        f"#### 分片 {s['index']}（{len(s['units'])} 份 / "
        f"{sum(int(u.get('questions') or 0) for u in s['units'])} 题）→ 写入 `ledger\\{s['part_file']}`\n\n"
        f"```\n{blocks[i]}\n```"
        for i, s in enumerate(shard)
    )
    part_files = "、".join(f"`ledger\\{s['part_file']}`" for s in shard)
    print(f"""你是「全量审改至考研中等及以上」项目的**阶段一通读审稿人**，负责 **{group}** 组
（{len(units)} 份源稿 / {total_q} 道题）。

工作目录（项目根）：`F:\\学习app`（Windows，PowerShell 7）。所有路径用该绝对路径。

### 你的角色：拆分与汇总（本组由你派出子 Agent 并行通读）

运行时对本会话的**直接**子 Agent 并发有硬上限（4）。你被授权使用 `task` 工具
派出**你自己的**子 Agent 来并行通读，以绕开这个上限。**本组源稿被切成 {len(shard)} 个互不重叠的分片。**

### 执行步骤

1. 先读作业书：`F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE1_READ_BRIEF.md`
   与 `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md`。
2. 用 `task` 工具启动 **{len(shard)} 个子 Agent**，`agent_name` 用 `worker`，`run_in_background` 用 `true`，
   每个子 Agent 的 prompt 用下面对应的分片提示词**原文**（不要改写、不要精简）。
   子 Agent 之间**不得**互相等待，**全部并行启动**。
3. 子 Agent 各自写自己的分片台账：{part_files}。
   你**不亲自通读**任何源稿，也不写分片内容。
4. 全部子 Agent 完成后，把 {len(shard)} 个分片文件合并成
   `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.json`：
   - `groupId` 写 `{group}`，`agent` 写你的标识；
   - `units` 数组按分片清单 `units[]` 的**原始顺序**拼接（用 `dir` 对齐，不要按文件顺序硬拼）；
   - 合并后每个源稿的 `questions[]` 条数必须等于该源稿的题数。
5. 自检，必须全部通过：

   ```powershell
   python tools/check_phase1_ledger.py {group}
   ```

   它会核对：清单里的每一份源稿都在台账中、题数与源文件一致、必填字段齐全、
   `optionTruth` 四项齐全、`status` 用词合法、非通过状态必须写出 `issueTypes`、
   以及是否存在编造的正确率/区分度/实测难度/预期提分。**必须 exit 0**。
6. 通过后**删除**分片临时文件（只删你自己这 {len(shard)} 个分片文件，不要碰别人的）。
7. **不要执行任何 git 命令**——备份由中心统一按 `GIT_WORKFLOW.md` 执行。
   不得强推、不得覆盖他人改动、不得删除任何 Git 锁文件。
8. **不得创建本项目或其中文件的任何本地副本**；不得修改任何题目源稿、App 源码或
   `app/src/main/assets`；不得构建 APK。

### 分片提示词（原文复制给子 Agent）

{plan}

### 最终回复格式

一行汇总：`{group} | 源稿 {len(units)} 份 | 题目 {total_q} 道 | 状态分布（学术通过 x / 中等以上 y / 范围待核实 z / 待重写 w / 接入阻塞 v） | 自检 exit=0`。
再附：子 Agent 实际完成情况、你实际跑过的检查与结果、以及任何你无法判定的范围问题。""")


if __name__ == "__main__":
    main()
