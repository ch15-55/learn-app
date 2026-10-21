# -*- coding: utf-8 -*-
"""把一个阶段组切成 N 个分片，生成「父 Agent 拆分与汇总」提示词。

目的：运行时对**直接**子 Agent 的并发有硬上限（本机实测 4）。
父 Agent 若能派出自己的子 Agent（孙 Agent），就能把并发放大到 N 倍；
若不能，提示词里已内置「自己通读全部」的兜底分支，不会因此卡住。

用法：
    python tools/make_delegate_prompt.py phase1-read-18 --delegate=4
    python tools/make_delegate_prompt.py phase2-rewrite-08 --delegate=3

产物：
    requirements/medium-plus-2026-10-21/shards/<group>.part-K.txt   （人读分片清单）
    requirements/medium-plus-2026-10-21/shards/<group>.part-K.json  （机器可读分片清单）
    stdout：父 Agent 提示词
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
BATCHES = BASE / "batches"
SHARDS = BASE / "shards"

sys.stdout.reconfigure(encoding="utf-8")

SUB_PROMPT = """你是「全量审改至考研中等及以上」项目的**{phase_name}**，负责 **{group}** 组的第 {index} 分片
（{n_units} 份源稿 / {n_questions} 道题）。

工作目录（项目根）：`F:\\学习app`（Windows，PowerShell 7）。所有路径用该绝对路径。

### 你的分片清单
`F:\\学习app\\requirements\\medium-plus-2026-10-21\\shards\\{group}.part-{index}.json`
（里面是你负责的源稿，逐条带 `phase1LedgerPath` 绝对路径）

### 必读（按顺序）
{read_list}

### 任务
对你分片里**每一份**源稿、**每一道题**{task_verb}：
{steps}

### 你的台账
写入 `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.part-{index}.json`
（**只写这一个文件**，不要写组台账 `{group}.json`，那是父 Agent 合并后的产物）。

结构见作业书；`groupId` 写 `{group}`，`agent` 写 `part-{index}`。
**增量写盘**：每审完/改完一份源稿就写回，不要攒到最后。

### 硬性禁止
- **只改你分片里的源稿**，不得改其它组的文件，不得改 App 源码，不得改 `app/src/main/assets` 正式资产，不得构建 APK。
- **不得执行任何 git 命令**（提交/推送/暂存/reset/stash/clean/--force 都不许）。备份由中心统一按 `GIT_WORKFLOW.md` 执行。
- **不得创建本项目或其中文件的任何本地副本**（不另建 clone/镜像/临时副本/worktree）。
- 除你的分片台账外不新建文件；临时脚本与快照写在 `build\\` 下并自行清理（**只删你自己产生的那批**）。
- **保留原有行尾**（CRLF 或 LF 按原样）。
- 不上传密钥、私人学习数据、缓存或本地构建产物。
- 版本号：本轮是**题稿工作，不升 App 版本**（见 `VERSIONING.md`）。
- **不得编造正确率、区分度、实测难度、预期提分**；只能写「内容判断为中等/较难」。没有真正做独立复核就写「自检」，**不虚构另一位审稿人**。

### 完成标准
{finish}
"""


def split_units(units: list[dict], n: int) -> list[list[dict]]:
    """按题量均衡切成 n 份（题量大的先分，保证各份题量接近）。"""
    n = max(1, min(n, len(units)))
    ordered = sorted(units, key=lambda u: -int(u.get("questions") or 0))
    buckets: list[list[dict]] = [[] for _ in range(n)]
    loads = [0] * n
    for u in ordered:
        i = loads.index(min(loads))
        buckets[i].append(u)
        loads[i] += int(u.get("questions") or 0)
    # 恢复成 batches 里的原始顺序
    pos = {u.get("dir"): i for i, u in enumerate(units)}
    for b in buckets:
        b.sort(key=lambda u: pos.get(u.get("dir"), 0))
    return buckets


def main() -> None:
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if not args:
        print("用法: python tools/make_delegate_prompt.py <group> [--delegate=N]")
        return
    group = args[0]
    delegate = 0
    for a in sys.argv[1:]:
        if a.startswith("--delegate"):
            delegate = int(a.split("=", 1)[1]) if "=" in a else 3
    if delegate <= 0:
        delegate = 3

    manifest = json.loads((BATCHES / f"{group}.json").read_text(encoding="utf-8"))
    units = manifest.get("units", [])
    if not units:
        print("分组清单为空：%s" % group)
        return
    phase = "phase1" if group.startswith("phase1") else "phase2"
    phase_name = "阶段一通读审稿人" if phase == "phase1" else "阶段二改稿人"
    total_q = sum(int(u.get("questions") or 0) for u in units)

    buckets = split_units(units, delegate)
    SHARDS.mkdir(parents=True, exist_ok=True)
    rows = []
    for i, b in enumerate(buckets, 1):
        q = sum(int(u.get("questions") or 0) for u in b)
        jp = SHARDS / f"{group}.part-{i}.json"
        jp.write_text(json.dumps(b, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        tp = SHARDS / f"{group}.part-{i}.txt"
        tp.write_text(
            "# %s 第 %d 分片（%d 份 / %d 题）\n\n" % (group, i, len(b), q)
            + "\n".join("- %s（%s 题，%s）" % (u.get("dir"), u.get("questions"), u.get("kind"))
                        for u in b) + "\n",
            encoding="utf-8")
        rows.append((i, b, q))

    if phase == "phase1":
        read_list = ("1. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE1_READ_BRIEF.md` — 完整作业书\n"
                     "2. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md` — 判定标准")
        task_verb = "逐题通读并记录（**只读不改题**）"
        steps = ("1. **读题**：任务卷读 `questions.json` + `manifest.json` + `review.md`；知识点稿读单个 JSON。\n"
                 "2. **盲解**：先遮住原答案与解析独立求解，写下关键推导、反例、代码输出或文本证据。"
                 "数学用 `fractions.Fraction` 精确复算；C++ 片段真编译运行（`g++ -std=c++17 -Wall -Wextra`）；"
                 "英语引原文证据；408 写清字长/编址/策略等条件再算。\n"
                 "3. **四项判真伪**：逐项写判真伪与错因路径；含数值的错项**把错因当计算题做一遍**，"
                 "确认算出来的数正好等于该选项的值。\n"
                 "4. **答案键与解析互证**：`answers` 指向的选项与解析【正确】段不一致就是硬缺陷。\n"
                 "5. **答案位置分布**：节点级单选答案位置至少覆盖 3 个下标、任一下标 ≤ 4 次。\n"
                 "6. **判难度**、**定状态**（学术通过/中等以上估计通过/范围待核实/待重写/接入阻塞）、"
                 "**写具体可执行的改写指令**。\n"
                 "   范围依据：任务卷以 `drafts/_authoring-briefs-h6/batch-*.json` 中 `safeDir` 相同的 "
                 "`customSource` 全文为唯一依据；无 brief 的旧稿只按 `manifest.coreGoals` 与 "
                 "`manifest.book.section` 判定，证据不足就标「范围待核实」，不要编造范围。")
        finish = ("1. 分片台账写成且能被 `json.load` 解析。\n"
                  "2. 覆盖你分片里全部源稿的全部题目（题数与源文件一致）。\n"
                  "3. 每题四项判真伪齐全、难度依据针对本题、待重写题有具体改写指令。\n"
                  "4. 你**只写了** `ledger\\{group}.part-{index}.json` 这一个文件。\n"
                  "5. 交卷前跑 `python tools/check_phase1_ledger.py {group}` 并 exit 0。")
        merge_cmd = f"python tools/merge_parts.py {group}"
    else:
        read_list = ("1. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE2_REWRITE_BRIEF.md` — 完整作业书\n"
                     "2. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md` — 判定标准\n"
                     "3. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE2_AGENT_PROMPT_TEMPLATE.md` — 备份与交付条款")
        task_verb = "执行改写"
        steps = ("- 台账 `status` 为 `待重写` / `范围待核实` / `接入阻塞` → **必须实质改写**；\n"
                 "- `学术通过` / `中等以上估计通过` → **保留**，只修台账指出的必要问题，不要为「修改量」破坏好题。\n"
                 "- **动手改之前先拍「改写前」快照**（把源稿原样复制到 `build\\p2rNN\\snap\\`），"
                 "从快照算 `beforeHash`、从磁盘现文算 `afterHash`；对「不打算改」的题，快照必须与磁盘逐字一致。\n"
                 "- 难度只能来自**有效推理**，不来自长题干、长计算、偏门知识、歧义、未学概念；"
                 "**不许只把 difficulty 从 1 改成 2**。\n"
                 "- 任务卷：难度写在 `manifest.questions[].difficulty`，`questions.json` 里不放 difficulty/mode；"
                 "`manifest.revision` 1→2 且 `review.md` 的「修订号」与之一致。")
        finish = ("1. `待重写`/`范围待核实`/`接入阻塞` 的题**全部**已实质改写，或如实标为仍待处理。\n"
                  "2. 改写的题**实际达到中等及以上**。\n"
                  "3. 三件套同步、JSON 可解析。\n"
                  "4. 你**只改了**分片内的源稿 + 你的分片台账。\n"
                  "5. 交卷前跑 `python tools/check_phase2_ledger.py {group}` 与 "
                  "`python tools/check_phase2_content.py {group}`（后者按分片过滤时用 `--paths`），"
                  "并确认 `python tools/check_quiz_rework.py` 的输出里不再出现你改过的节点。")
        merge_cmd = f"python tools/merge_parts.py {group}"

    sub_prompts = []
    for i, b, q in rows:
        sub_prompts.append(SUB_PROMPT.format(
            phase_name=phase_name, group=group, index=i,
            n_units=len(b), n_questions=q, read_list=read_list,
            task_verb=task_verb, steps=steps, finish=finish))

    table = "\n".join(
        "| %d | %d | %d | `shards\\%s.part-%d.json` | `ledger\\%s.part-%d.json` |"
        % (i, len(b), q, group, i, group, i) for i, b, q in rows)

    print(f"""你是「全量审改至考研中等及以上」项目的**{phase_name}**，负责 **{group}** 组
（{len(units)} 份源稿 / {total_q} 道题）。

工作目录（项目根）：`F:\\学习app`（Windows，PowerShell 7）。所有路径用该绝对路径。

### 你的角色：拆分与汇总（本组由你派出子 Agent 并行作业）

运行时对**直接**子 Agent 的并发有硬上限（本机实测 4）。你被授权使用 `task` 工具
派出**你自己的**子 Agent 来并行作业，以绕开这个上限。**本组源稿被切成 {len(rows)} 个互不重叠的分片。**

| 分片 | 源稿 | 题数 | 分片清单 | 分片台账 |
|---|---:|---:|---|---|
{table}

### 执行步骤

0. **先确认你能不能派子 Agent**：用 `task` 工具试一次（`agent_name` 用 `worker`，`run_in_background=true`）。
   - 能派出 → 按第 1~4 步走委派模式。
   - 不能派出（报 concurrency limit / 没有 `task` 工具）→
     **放弃委派，自己通读/改写全部 {len(units)} 份源稿**，台账直接写成
     `F:\\学习app\\requirements\\medium-plus-2026-10-21\\ledger\\{group}.json`，
     **不要**建任何 `.part-N.json` 分片文件，然后从第 5 步的自检继续。
1. 先读作业书与判定标准（路径见下面每个子 Agent 的「必读」）。
2. 用 `task` 工具启动 **{len(rows)} 个子 Agent**，`agent_name` 用 `worker`，
   `run_in_background` 用 `true`，**全部并行启动，彼此不要互相等待**。
   每个子 Agent 的 prompt 用下面第 {rows[0][0]} 段模板，把 `<分片序号>` 换成对应分片的序号：
{sub_prompts[0]}

   各分片对应的分片序号与清单路径：
{chr(10).join("   - 分片 %d：`shards\\%s.part-%d.json`，台账 `ledger\\%s.part-%d.json`" % (i, group, i, group, i) for i, b, q in rows)}

3. 子 Agent 各自写自己的分片台账。你**不亲自通读/改写**任何源稿，也不写分片内容。
4. 全部子 Agent 完成后，**用脚本合并**（不要手工拼 JSON）：
   ```
   {merge_cmd}
   ```
   该脚本会按 `batches\\{group}.json` 里 `units[]` 的**原始顺序**拼接分片台账、
   写出 `ledger\\{group}.json`，并自动跑该组的校验器。
5. 确认合并结果：源稿数与题数与清单一致、校验器 exit 0。
6. 清理自己产生的临时文件（只删你这一轮创建的）。

### 最终回复格式
一行汇总：`{group} | 源稿 N 份 | 题目 M 道 | 重写 x | 保留 y | 微修 z | 仍待处理 w`（阶段一则写状态分布）。
再附：实际跑过的复算/编译命令与结果、无法达标的题（明确写出）。
不要声称"已提交/已推送"——git 由中心统一执行。""")


if __name__ == "__main__":
    main()
