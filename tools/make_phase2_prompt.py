"""Emit a launch-ready phase-2 agent prompt for one group.

The detailed rules live on disk (PHASE2_REWRITE_BRIEF.md, AUDIT_CRITERIA.md,
PHASE2_AGENT_PROMPT_TEMPLATE.md); this only assembles the group-specific part
so every launch says the same thing.

    python tools/make_phase2_prompt.py phase2-rewrite-07
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"

sys.stdout.reconfigure(encoding="utf-8")


def ak_candidates_for(group: str) -> str:
    """取本组涉及的「答案键 ↔ 解析【正确】段」机器候选清单文本。"""
    f = BASE / "answer-key-candidates.json"
    if not f.exists():
        return "（候选清单尚未生成）"
    try:
        data = json.loads(f.read_text(encoding="utf-8"))
    except Exception:
        return "（候选清单读取失败）"
    rows = (data.get("byGroup") or {}).get(group) or []
    if not rows:
        return "（本组无候选）"
    return "\n".join(f"- `{r['questionId']}`（{r['sourceFile']}）：{r['flags'][0]}" for r in rows)


def main() -> None:
    if len(sys.argv) < 2:
        print("用法: python tools/make_phase2_prompt.py phase2-rewrite-NN")
        return
    group = sys.argv[1]
    manifest = json.loads((BASE / "batches" / f"{group}.json").read_text(encoding="utf-8"))
    units = manifest.get("units", [])
    questions = sum(int(u.get("questions") or 0) for u in units)
    ledgers = sorted({u.get("phase1LedgerFile", "") for u in units if u.get("phase1LedgerFile")})
    ak_candidates = ak_candidates_for(group)

    # 预生成阶段一摘录：省掉每个 worker 自己写解析脚本的那几分钟
    digest = ROOT / "build" / "p2digests" / f"{group}.json"
    if not digest.exists():
        try:
            import subprocess
            subprocess.run(
                [sys.executable, str(ROOT / "tools" / "extract_phase1_digest.py"), group],
                cwd=str(ROOT), capture_output=True, timeout=120, check=False)
        except Exception:  # noqa: BLE001
            pass

    print(f"""你是「全量审改至考研中等及以上」项目的**阶段二改稿人**，负责 **{group}** 组。

工作目录（项目根）：`F:\\学习app`（Windows，PowerShell 7）。所有路径用该绝对路径。

### 必读（按顺序，读完再动手）

1. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE2_REWRITE_BRIEF.md` — 你的完整作业书
   （改写步骤、解析四段、身份更新、哈希口径、机器校验硬约束、输出格式）
2. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\AUDIT_CRITERIA.md` — 判定标准
   （中等及以上的定义、学科核查重点、五分状态口径）
3. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\PHASE2_AGENT_PROMPT_TEMPLATE.md` — 备份与交付条款、
   硬性禁止、完成标准
4. `F:\\学习app\\requirements\\medium-plus-2026-10-21\\batches\\{group}.json` — 你的分片清单
   （`units[]` 是你负责的源稿，每项带 `phase1LedgerPath` 绝对路径）

### 你的分片（{len(units)} 份源稿 / {questions} 道题）

{chr(10).join(f'- {u["dir"]}（{u.get("questions", "?")} 题，{u.get("kind", "?")}）' for u in units)}

阶段一台账：{("、".join(ledgers))}。

**用中心已生成好的摘录文件，不要自己写解析脚本去啃台账**：
`F:\\学习app\\build\\p2digests\\{group}.json`（若不存在，自己跑一次
`python tools/extract_phase1_digest.py {group}` 生成）。
它按 `dir` 列好你这组每一份源稿的每一道题，含 `status`、`optionTruth`（四项判真伪与错因）、
`answerCheck`、`difficultyRationale`、`currentKnowledgeUse`、`rewriteDirective`、`evidence`，
外加每份源稿的 `scopeNote` / `crossChecks` 和 `sourcePath`（源稿位置）。
**读台账原件只在你需要核对原文措辞时才做**——不要遍历全部 25 份台账。

### 你的任务

**第一步（动手改之前必须做）：先拍「改写前」快照。**
台账要写 `beforeHash`——它必须等于**你动手改之前**那个题对象的 sha256。
如果你先改了文件再想 `beforeHash`，就取不到了（不能执行 git 命令去翻历史）。
做法：先把本组每份源稿的 `questions.json` 原样复制到 `build\\` 下你自己的目录
（例如 `build\\p2rNN\\snap\\`，NN 换成你的批次号），作为改写前快照；之后从快照算 `beforeHash`，
从磁盘现文算 `afterHash`。**改写前先验证快照保真**：对「不打算改」的题，
快照里的题对象必须与磁盘当前值逐字一致。
节点稿（`drafts/quiz-rework/*.json`）直接复制整个文件即可。

对你清单里**每一份源稿的每一道题**执行改写：

- 台账 `status` 为 `待重写` / `范围待核实` / `接入阻塞` → **必须实质改写**（不是改标签、不是调选项顺序）。
- 台账 `status` 为 `学术通过` / `中等以上估计通过` → **保留**，只修台账指出的必要问题。
  **不要为「修改量」破坏好题。**

难度只能来自**有效推理**（识别关键条件、选择/转换方法、整合信息、辨析边界/反例、参数讨论、
条件组合、迁移），**不来自**长题干、长计算、偏门知识、歧义或没学过的概念。
**不许只把难度标签从 1 改成 2**：若内容经复核确实已达中等以上，才可只改标签，
并在 `changeSummary` 写明理由。

### 前批实测经验（必须遵守）

1. **阶段一的 `rewriteDirective` 可能本身算错**。批次 04 实测两例：一例建议的
   「定义域恰为 (1,3)」在数学上不成立（首一二次式真数>0 的解集恒为根外两段开射线）；
   一例建议的反函数表达式分母符号写反。
   所以：**以你自己的独立复算为准**。发现阶段一指令有误时按正确结果写题，
   并在台账 `changeSummary` / `changeNote` 里如实写明「阶段一建议不成立，已按复算更正」，
   **但不得回头改阶段一台账**（阶段一是独立的一轮审稿，更正不回灌审计记录）。
2. **每道题都要有独立复算证据**：数学题用 `fractions.Fraction` 复算正确答案与每个错项；
   C++ 题实际编译运行取证（`g++ -std=c++17`，记录真实输出）；
   英语题**必须自编材料**，并在 `materials.note` 与 `review.md` 标注「自编，非真题原文」，
   不得仿造真题文章。
3. **答案位置分布必须合规**（接入闸门 `tools/check_quiz_rework.py` 的硬约束）：
   **节点级单选答案位置至少覆盖 3 个不同下标，且任一下标出现次数 ≤ 4**。
   批次 05 实测反例：`cs-119` 改完后 7 道单选的正确答案全在下标 0，
   闸门报「正确项位置过于集中 {{0: 7, 1: 0, 2: 0, 3: 1}}」——
   考生盲选第一个就能答对，等于题白给。
   处置：**只重排选项顺序，不改选项内容与判真伪**；重排后解析里若写了
   「第一项/第二项」这类位置指代，必须改成**按内容指代**；
   台账的 `afterHash`、`optionTruthAfter` 顺序、`changeSummary` 都要同步。
   改完必须让 `python tools/check_quiz_rework.py` 的输出里**不再出现你改过的节点**。
4. **每个错项的错因必须能反推出该错项的数值**：把错因写成算式并**算到底**，
   确认算出来的数正好等于该选项的值。批次 04 交付后中心独立复算发现一处反例：
   `cs-118-c2` 的「84 s」原写作「把 10 MB 当成 10⁸ bit 再按 10 Mbps 计算」，
   而该路径实际只得到 **10 s**，推不出 84 s——错因写得再像真的，只要算式走不通就是缺陷。
   自查方式：对每个数值型错项，**把它当计算题做一遍**，看能不能得到选项上的那个数；
   得不到就必须改错因（改成真正能得出该值的错误路径），或改选项值使二者一致。
5. **「多选三真一假」是缺陷高发题型**（阶段一组 15 实测成规模出现）：
   `math-015-q3`、`math-040-q3`、`math-057-q5`、`math-065-a4`、`math-066-q5`、
   `cs-104-q3/a4`、`cs-105-r2-q5`、`cs-127-s2-q5`、`english-140-r2-q5` 的三个正确项
   多是**正确结论的命题复述**，且与同卷其它题重复。改写时把多选改成**互斥的判断集合**
   （同一维度的不同取值、或不同条件下的不同结论），不要「三条都对 + 一条荒谬」。
6. **manifest 的自述不可信，跨卷换皮重复要自己实读核实**：组 15 实测
   `h6-2027-03-27-english-vocab-keep-w12` 的 manifest 自述「与同节点其它周稿零重复」**不成立**
   （题型模板逐周复制；词表字母「M」还被 `w53` 重复使用）。
   凡涉及 keep-w 周更卷，**必须打开同节点其它周卷实读比对**，不能采信 manifest 声明。
   组 15 另查出 `r6-2026-10-22-cs-097` 几乎重做 `r6-2026-10-18-cs-097`、
   `math-040-a1` 与 `h6-2026-12-18-math-040-s0-q2` 题面答案完全相同。
7. **题干不得直接给出关键中间结果**：`math-045-s0-q3`（题干给出部分和序列）、
   `math-015-a4`（题干给出余项阶数）把解题过程写进了题干，判别力被削弱。
8. **答案不得由措辞直接暴露**：`cpp-077-a3` 题干问「最符合 RAII 的改法」，
   而正确项本身含「RAII」二字——读题即可作答。改写时正确项措辞不得自带答案关键词。
9. **题干需要约定时必须写明**：组 15 实测 `h6-2026-11-24-math-020-s0-q4` 未声明凹凸命名约定，
   按相反约定四个选项**无一正确**（该卷 review.md 声称「不存在歧义」，与事实不符）。
   改写这类题时在题干里显式写死约定，并同步修正 review.md 的结论。
10. **C++ 题干必须标标准版本**：`cpp-076-q3` 未标 C++ 标准，本机 g++ 8.1.0 不支持 `-std=c++20`，
   **C++20 行为无法本地验证**。改写这类题时在题干补「（C++17）」。

### 额外必查项（机器候选：答案键 ↔ 解析【正确】段）
工具 `tools/check_answer_key_alignment.py` 扫出下列**候选**（**不是缺陷结论**，是「值得一读」的位置）：

{ak_candidates}

逐条读题判定：
- 若【正确】段确实在陈述一个**非答案选项**的内容 → 这是「答案键与解析自相矛盾」的硬缺陷，
  必须修正答案键并按内容重写【正确】/【错项】两段；
- 若只是顺带写出中间量、或用否定式提及（如「不是 X，而是 Y」） → 判正常，**不要**改题。
3. **「保留」也要过内容闸门**：阶段一判「学术通过」的题里同样可能有长度泄答
   （批次 03 实测 `math-053-a2` 长度比 2.00）。这类题做**选项措辞配平**即可，
   答案与解析推理不变，台账标「微修」并写明理由。

### 硬性禁止（摘要，细则见模板）

- 只改上面列出的源稿 + 你的台账 `requirements\\medium-plus-2026-10-21\\ledger\\{group}.json`；
  不得改其他目录、不得改 App 源码、不得改 `app/src/main/assets` 正式资产、不得构建 APK。
- **不得执行任何 git 命令**（提交/推送/暂存/reset/stash/clean/--force 都不许）——
  并行改稿人会争抢索引锁，备份由中心统一按 `GIT_WORKFLOW.md` 执行。
  不得删除任何 Git 锁文件，不得覆盖他人的改动。
- **不得创建本项目或其中文件的任何本地副本**（不另建 clone/镜像/临时副本/worktree），
  直接在 `F:\\学习app` 内读写。
- 不得新建除你的台账以外的文件；临时脚本与改写前快照写在 `build\\` 下并自行清理。
- **保留原有行尾**（CRLF 或 LF，按文件原样）：读原文件的字节特征再照写，
  改写时不要把整份文件的行尾统一成另一种。
- 不上传密钥、私人学习数据、缓存或本地构建产物。

> **版本号：** 先读仓库根 `VERSIONING.md`。当前源码基线为 **2.0.17 / versionCode 60**。
> 常规正式更新只递增第三位（2.0.17 → 2.0.18）；只有用户明确要求才递增第二位，
> 第一位不自行调整。`versionCode` 从已用最大值继续递增，不重置；
> 同批提交/构建重试不反复升版。
> **本轮是题稿工作，不升 App 版本**：未集成、纯题稿/纯文档工作不增 versionCode；
> 题稿修订写进源稿 + 台账即可，不动 `app/build.gradle.kts`。
> 沿用签名和包名，保护学习数据；未生成、未核验新 APK 时，
> **不伪造 `dist/manifest.json` 的版本或 APK 哈希**。
>
> **Git 备份与交付：** 仓库为 https://github.com/ch15-55/learn-app ；
> 先读 `AGENTS.md` 与 `GIT_WORKFLOW.md`。本轮已授权中心统一提交推送：
> 子 Agent **不执行 git 命令**（不得 add/commit/push/reset/stash/clean/--force，
> 也不得删除任何 Git 锁文件）。交付前先读对应阶段的 brief 与
> `AUDIT_CRITERIA.md`，写源稿 + 台账即可停手；
> 中心核对分支、运行 `python tools/git_backup_check.py` 与
> `git diff --cached --check`、分批提交后推送 `origin/main`，
> 用 `git ls-remote origin refs/heads/main` 核对 SHA。
> 推送失败保留本地提交并如实写「尚未推送」，不强推、不覆盖他人改动、不复写他人暂存。
> 中心向 App 线的交接走 `requirements/medium-plus-2026-10-21/handoff.md` 与
> `requirements/medium-plus-2026-10-21/app-line-handoff.md`，不靠聊天对账。

### 完成标准

1. 台账中 `待重写` / `范围待核实` / `接入阻塞` 的题**全部**已实质改写，或如实标为仍待处理。
2. 改写的题**实际达到中等及以上**，难度依据针对该题。
3. 三件套同步、结构自检通过、JSON 可解析。
4. 你**只改了**清单内的源稿 + 你的台账文件。
5. **台账自检必须通过**：

   ```powershell
   python tools/check_phase2_ledger.py {group}
   ```

   这一步逐题核对：清单源稿与台账是否双向齐全、必填字段是否齐、
   `optionTruthAfter` 标 true 的项数是否等于该题实际答案数、
   `afterHash` 是否等于磁盘现文重算值。**它不检查学术质量，只检查你说的话和文件对不对得上。**
   必须 exit 0 才算完成；有问题按提示改台账或改文件，直到通过。

6. **内容自检也必须通过**（与第 5 条互补：那条查「台账与文件对不对得上」，
   这条查「内容本身合不合规」）：

   ```powershell
   python tools/check_phase2_content.py {group}
   ```

   它逐题检查四件事：**长度泄答**（正确项平均长 ÷ 错项平均长 > 1.6，
   读者可能靠长度猜答案）、**难度下限**（知识点稿看题对象的 `difficulty`，
   任务卷看 `manifest.questions[].difficulty`，都不得为 1）、
   **答案项数**（多选 2~3 项、其余单选恰 1 项）、
   **解析四段**（知识点稿须含 `【正确】`/`【错项】`/`【考点】`/`【复习定位】` 且总长 ≥80 字符）。
   必须 exit 0 才算完成；有问题就改文件（改完记得同步台账的 `afterHash`）再重跑。

### 最终回复格式

一行汇总：`{group} | 源稿 {len(units)} 份 | 题目 {questions} 道 | 重写 x | 保留 y | 微修 z | 仍待处理 w`。
再附：数学题复算结论、C++ 题实际编译输出、英语题文本依据、
以及任何你无法达标的题（明确写出，不要假装通过）。
不要声称"已提交/已推送"——git 由中心统一执行。""")


if __name__ == "__main__":
    main()
