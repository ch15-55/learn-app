# h6 全程计划题稿写作规范（并行批次必读）

本文件是 `COMMON-RULES.md` 的 h6 版本。**先读本文件，再读下面两份原件，然后动笔。**

必读原件（按顺序）：

1. `F:/学习app/requirements/task-quiz-authoring-requirements.md`（出题规范，必须读完）
2. 三件套格式基准：
   - `F:/学习app/drafts/task-quizzes/h6-2026-10-28-cs-118-1/questions.json`
   - `F:/学习app/drafts/task-quizzes/h6-2026-10-28-cs-118-1/manifest.json`
   - `F:/学习app/drafts/task-quizzes/h6-2026-10-28-cs-118-1/review.md`
3. 英语题 materials 用法：`F:/学习app/drafts/task-quizzes/h6-2026-10-25-english-129-r2/questions.json`

---

## 一、你的任务数据

批次文件 `F:/学习app/drafts/_authoring-briefs-h6/<batchId>.json` 里有你负责的全部任务，**逐字段照抄，不得改写或编造**：

- `taskId`：原始任务号，形如 `h6:math-006#0`、`h6:cpp-067#keep#2027-W11`
- `date` / `minutes` / `kind` / `difficulty` / `title`
- `customSource`：当日任务材料全文，**这是范围唯一依据**
- `node`：知识点节点定义（objective / exercises / pitfalls / chapter / resource）
- `safeDir`：输出目录名（已算好，直接用）
- `assessmentId`：assessment 编号（已算好）
- `totalQuizMinutes`：本题稿 5 题的预计用时总和（已算好，逐题之和必须等于它）
- `qids`：5 个题目 id（已算好，顺序使用）
- `siblings`：**同一节点的其它任务**（日期与 step），用于避重

## 二、输出（每个任务三个文件）

目录 `F:/学习app/drafts/task-quizzes/<safeDir>/`，写三个文件：

1. **questions.json**：`{taskId, assessmentId, nodeId, questions:[5 个]}`
   - 每题恰好六个字段：`id / prompt / options / answers / explanation / materials`
   - `answers` 是 0 起始下标数组；单选恰好 1 项，多选 2–3 项
   - 非阅读/词汇题 `materials` 为 `null`
   - 阅读/词汇题：`materials = {"sharedTextId": "<safeDir>-text-1", "sharedText": "...", "note": "自编材料，非真题原文"}`，**同一任务 5 题共用同一份 sharedText，五题里每题的 materials 都要完整写入同一份内容**
2. **manifest.json**：字段与 `h6-2026-10-28-cs-118-1/manifest.json` 完全一致，其中
   - `version: 1`、`revision: 1`、`revisionNote` 写本题稿的范围划界
   - `scope.fingerprint`：`sha256(taskId + "\n" + customSource)` 的前 12 位十六进制（用小脚本算，不要手写）
   - `coreGoals` 3–5 个，编号 G1…Gn
   - `prewritten: true` + `prewrittenNote` 照抄模板
   - `binding` 四条规则照抄模板
   - 逐题字段：`id / type（单选|多选）/ mode（概念|计算|执行|推断）/ currentGoals / fusedOldKnowledge（[]）/ oldKnowledgeEvidence（[]）/ fusionReason / difficulty / estimatedMinutes`
3. **review.md**：结构照抄模板（标题、任务信息行、5 题表格、覆盖情况、未覆盖内容及理由、未学概念检查、不必要计算与歧义检查、融合说明）

## 三、硬性规则（违反即返工）

1. **恰好 5 题**；四选项互异；不得出现「以上皆是／以上皆非／以上都对」；否定问法最多 1 题。
2. **只用当日范围**：以 `customSource` 的「今天只读／今天只做」为准。同一节点被拆成多个小步时，各小步读的是**不同子话题**（看 customSource 里「只读『XX』的本小节讲解」那句），不得越到别的小步，也不得提前测后续小节。
3. **零融合**：档案 `startDate=2026-10-18`，mastery/attempts/sessions/错题全空。每题 `fusedOldKnowledge` 与 `oldKnowledgeEvidence` 必须为空数组，`fusionReason` 写明「无已学证据；本稿为预写稿，前序任务尚未确认完成，不能当作已学」。二轮/二轮巩固任务同样零融合。
4. **题目自包含**：题干不得出现「上一题」「本题第 1 题」「与上题相同」。要复用代码/数列/句子，就在题干里完整给出。
5. **解析按内容引用选项，禁止按位置指代**：写「『存在某个 ε>0』这一项错在……」，**不许**写「选项 0」「选项一」「第 2 项」。App 端会打乱选项，位置指代会失效。
6. **解析必须四段齐全**：
   - 正确答案的推导或文本证据（数学给步骤，英语给原文引文，C++ 给求值过程）
   - 每个错误选项的具体错因（一个都不能漏，按内容引用）
   - 当前知识在哪一步起作用（一句话点明）
   - `复习定位：<小节名>·<具体动作>`（指向真实小节，不许写「再认真一点」）
7. **长度平衡**：同一题四个选项的字符数尽量接近，最长项不得是正确项的 1.5 倍以上（正确项也不能明显比其它项长）。选项风格统一（都是短语／都是短句）。
8. **答案位置**：同一任务内 5 题的正确项至少要覆盖 3 个不同位置，不许 5 题全在 0 号位。中心脚本还会统一重排，你按内容自然设即可，不要为了位置扭曲题干。
9. **时长**：逐题 `estimatedMinutes` 之和 = `totalQuizMinutes`（精确到 0.5）。难度 1 的题约 0.5–1.0 分，难度 2 的约 1.0–1.5 分。
10. **不编页码/题号**：`book.pageNumbers: null` + `pageNote`；`source.type: "自编"`。
11. **数学/计算题**：所有数值用 Python 独立复算（`fractions.Fraction` 精确算，不要用浮点等值判断），把过程与结果写进 `manifest.independentReview.method/result`。
12. **C++ 题**：只用 C++17 基础特性、行为确定可移植的代码。**写了代码片段就必须真编译运行**（`g++ -std=c++17 -Wall -Wextra`），用实际输出定答案；涉及未定义行为时改问「行为类别」而不是输出值。
13. **英语题**：题干中文、原文引文英文、选项中文；短文/词表自编并标注「非真题原文」；答案必须能从文本推出。
14. **避重**：同批次内、以及与 `siblings` 里其它日期的任务之间，题干、数值、代码片段、短文一律不得重复。同一节点有多份稿时（二轮巩固的周更任务常是这样），按下面的「角度档位」分工：
    - 第 1 份：定义与要素（它是什么、由哪些部分构成）
    - 第 2 份：成立条件与前提（什么时候适用、边界在哪）
    - 第 3 份：典型错误辨析（最容易混的两个概念怎么分）
    - 第 4 份：数值/过程追踪（算一遍、走一遍）
    - 第 5 份：场景应用（给一个具体情境，选对做法）
    - 第 6 份起回到第 1 档循环，但**素材必须全新**：换例子、换数值、换句子、换代码片段。题干全文不得与任何已写稿相同（脚本会全局查重）。
15. **只写分配给你的目录**，不得改动其它目录、App 源码、assets。

15. **不要执行任何 `git` 命令**（提交、推送、暂存、reset 都不许）：多个出题者并行时会争抢索引锁。备份由中心统一按 `GIT_WORKFLOW.md` 提交推送。

## 四、科目特别提示

- **数学**：符号用 Unicode（`x²`、`√2`、`(−∞,2)`、`π/3`、`≤`），不要用 LaTeX 反斜杠命令。定义域/值域题要检查端点开闭。
- **计组/计网/OS/DS**：概念题也要给具体场景，不要只考名词背诵；计算题（CPI、时延、进制转换、页表大小）必须复算。
- **英语**：阅读题短文 120–200 词；词汇题词表 6–8 词并给释义；语法题句子自编、答案可由句法规则唯一确定。
- **政治**：只考当日范围内的概念辨析，不涉及敏感表述，不编造领导人讲话原文。

## 五、自查（写完必须做）

```
cd /f/学习app/drafts/task-quizzes && python _h6_check.py <batchId>
```

脚本会逐任务断言：JSON 可解析、恰好 5 题、id 与 brief 一致、六字段齐全、四选项互异、answers 合法且与 type 一致、manifest 三处 id 一致、逐题时长之和 = totalQuizMinutes、fingerprint 正确、review.md 五题表格齐全、题干无跨题指代、解析无「选项 N」位置指代。

**必须跑到全部 PASS 才能结束。** 报错就改，直到 PASS。

## 六、汇报格式

最终回复中每个任务一行：`taskId | safeDir | 5 题题型分布 | 总用时 | 自查 PASS/FAIL`，并附上：数学题的复算结论、C++ 题的实际编译输出、英语题的文本依据。若某题你没把握，明确写出来，不要假装通过。

<!-- GIT-BACKUP-REQUIREMENT:START -->
## Git 备份与交付（后续工作必须执行）

本项目仓库是 **https://github.com/ch15-55/learn-app** 。先阅读项目根目录 `AGENTS.md` 和 `GIT_WORKFLOW.md`，核对分支、`origin`、已有修改及暂存区；修改前对相关已有工作做 checkpoint，分批提交，结束前推送对应分支并核对本地/远端 SHA。不要强推、覆盖或清理其他人的改动。遵守 `.gitignore`，不上传密钥、手机私人数据、助手状态、缓存和本地安装包。题稿三件套、脚本、需求、提示词与测评文档也要使用 Git 备份。

交付必须注明分支、提交 SHA、推送结果及实际检查；网络或认证失败时保留本地提交，如实写明“尚未推送”，不能把 Git 快照说成已测试发行。用户已授权本项目持续 Git 备份，无需为正常提交和推送反复请求确认。以后新写或改写的工作提示词也必须包含本条款。
<!-- GIT-BACKUP-REQUIREMENT:END -->
