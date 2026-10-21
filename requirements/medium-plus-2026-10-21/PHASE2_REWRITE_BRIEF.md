# 阶段二作业书：按台账实质改写题目至中等及以上

你是「全量审改至考研中等及以上」的**阶段二改稿人**。
你的产出是**实质重写的题目**——不是建议、不是只改难度标签、不是只调选项顺序。

## 你的输入

1. 你的分片清单：`requirements/medium-plus-2026-10-21/batches/<你的组号>.json`（`units[]` 是你负责的源稿）。
2. 阶段一台账：**用清单里的 `units[].phase1LedgerPath` 直接读盘**（绝对路径，已算好，不要自己拼组号——
   阶段一是 25 组、阶段二是 50 组，两边组号并不一一对应）。
   阶段一 25 组、阶段二 50 组是**同一批源稿的两种切分**；先按 `dir` 在台账中定位你的源稿。
   台账中每个源稿的 `questions[]` 给出该题 `status` 与 `rewriteDirective`。
   > **更省事的办法**：中心已经把「你这组需要的台账记录」抽成一个小文件
   > `build/p2digests/<你的组号>.json`（按 `dir` 列好每份源稿、每道题的 `status` /
   > `optionTruth` / `answerCheck` / `difficultyRationale` / `currentKnowledgeUse` /
   > `rewriteDirective` / `evidence`，以及源稿位置）。直接读它即可；
   > 文件不存在就自己跑一次 `python tools/extract_phase1_digest.py <你的组号>` 生成。
   > **不要遍历全部 25 份阶段一台账**，也不必自己写解析脚本。
3. 判定标准：`requirements/medium-plus-2026-10-21/AUDIT_CRITERIA.md`（**先读完再动手**）。
4. 格式规范：`drafts/task-quizzes/AUTHORING-H6.md`（任务卷三件套）、`drafts/quiz-rework/_SPEC.md`（知识点稿槽位）。
   逐题检查要求：`requirements/quiz-revision-check-requirements.md`。

## 工作原则

1. **只改你清单里的源稿。** 不得改其他目录、不得改 App 源码、不得改 `app/src/main/assets`。
2. **不得执行任何 git 命令**（提交、推送、暂存、reset 都不许）：多个改稿人并行会争抢索引锁，备份由中心统一按 `GIT_WORKFLOW.md` 提交推送。
3. **不得创建本项目或其文件的任何本地副本**（不另建 clone、镜像、临时工作副本或 worktree）。直接在 `F:\学习app` 内读写。
4. 台账 `status` 为 `待重写` / `范围待核实` / `接入阻塞` 的题：**必须实质改写**。
   `学术通过` / `中等以上估计通过` 的题：**保留**，只修台账指出的必要问题（错别字、解析错因不准确、选项不等价等）。
   **不要为「修改量」破坏好题。**
5. 改写时**不能引入未学章节、未学概念、超纲内容**。难度只能来自有效推理、条件组合、方法选择、参数讨论、迁移。
6. **不得**靠长题干、长计算、偏门知识、歧义、没学过的概念制造难度。
7. **不得**把「以上皆是/皆非/都对」类选项当干扰项，不得让答案由长度或措辞暴露。

## 改写步骤（逐题）

1. **重读原题 + 台账的 `rewriteDirective`**，确认要改成什么考点、卡住哪条错误路径。
2. **独立设计新题**：先想清楚新题的正确解法与三条错误路径，再写题面。
   - 数学：用 `fractions.Fraction` 精确复算新答案与全部干扰项；符号用 Unicode。
   - 408：给足条件（字长、编址单位、Cache 初态/映射/替换/写策略、频率与指令数、bit/Byte、单程/RTT、存储转发、窗口/序号约定），算式写进解析。
   - C++：只用 C++17 基础特性、行为确定可移植；**真编译运行**（`g++ -std=c++17 -Wall -Wextra`）并把命令与输出记进证据；涉及未定义行为改问「行为类别」。
   - 英语：自编材料标「自编，非真题原文」；答案必须能从给定文本唯一推出；不考词表成员身份。
3. **写解析四段**（缺一段即返工）：
   - 正确项的推导或文本证据（数学给步骤，408 给算式，C++ 给求值/编译结论，英语给原文引文）
   - **每个**错误选项的具体错因（一个不漏），错因必须真的能推出该值
   - 当前知识在哪一步起作用（融合旧知识则说明旧知识用在哪一步）
   - `复习定位：<小节名>·<具体动作>`（指向真实小节，不许写「再认真一点」）
   - **按内容引用选项**，禁止「选项 A」「第 2 项」「选项0」等位置指代（App 会打乱选项顺序）。
4. **复算新版**：重新独立解新版，核对选项、答案、解析；检查重排选项后下标与解释仍一致。
5. **结构自检**：四选项互异、`answers` 为 0 起始下标、单选恰 1 项、多选 2–3 项、无跨题指代（上一题/本题第 N 题）、无位置指代、题干自包含。

## 机器校验会卡你的硬约束（照着做，别等被工具打回）

验收阶段会跑 `tools/check_quiz_rework.py`（知识点稿）、`tools/audit_h6_quizzes.py`（任务卷）、
`tools/audit_quiz_bank.py`（抽题不变量）。下面是它们**逐条比对**的具体阈值。

### 知识点稿（`drafts/quiz-rework/<subject>/<nodeId>.json`）

| 项 | 硬性要求 |
|---|---|
| 题数 | 恰好 10，槽位顺序固定 `q1 q2 q3 a1 a2 a3 a4 c1 c2 c3` |
| 难度 | `q1 q2 q3 a1 a2 a3 a4` = **2**；`c1 c2 c3` = **3**。分布必须正好 **中等 7 / 较难 3 / 简单 0** |
| 字段集 | 每题字段**恰好**是 `id, prompt, options, answers, explanation, difficulty, mode, coversCurrent`（外加可选 `applied`）。**多加一个字段就 FAIL** |
| `id` | 必须是 `<nodeId>-<槽位名>`，如 `math-001-q1` |
| `applied` | `a1 a2 a3 a4` 必须 `applied: true`；**其余槽位不得**标 `applied: true` |
| 单选/多选 | `q3` 与 `a4` 是多选（2–3 个正确项）；其余 8 题单选恰 1 项 |
| `mode` | 只能是 `概念` / `计算` / `执行` / `推断` 四者之一 |
| `coversCurrent` | 必须 `true` |
| `explanation` | 必须同时含 `【正确】` `【错项】` `【考点】` `【复习定位】` 四个小标题，且总长 **≥ 80 字符**，不得含位置指代 |
| 选项长度 | `max(len)/min(len) ≤ 2.2` |
| 节点级答案分布 | 单选正确项**至少覆盖 3 个不同下标**，且**任一下标出现 ≤ 4 次** |

### 任务卷（`drafts/task-quizzes/<任务目录>/`）

| 项 | 硬性要求 |
|---|---|
| 题数 | 恰好 5；题号在全库**不得重复**（`build_horizon_quizzes.py` 会按题号去重，重复即整卷被排除） |
| 选项 | 4 个**互异**非空选项，不得出现「以上皆是/皆非/都对」 |
| `answers` | 0 起始下标，不越界、不重复；单选 1 项，多选 2–3 项 |
| 跨任务 | 题干**不得与其他任务完全相同**（全库唯一） |
| 长度泄答 | 正确项平均长度 ÷ 错项平均长度 **≤ 1.6**（`tools/check_phase2_content.py` 的 `LENGTH_RATIO_MAX`，知识点稿与任务卷同口径；更早的 `audit_h6_quizzes.py` 对任务卷用 1.9，**一律取更严的 1.6**）。改写时把长短选项配平，别让正确项明显更长 |
| `explanation` | 非空；不得把答案写成与选项字面不一致的表述；不得含位置指代 |
| 三件套 | `questions.json` / `manifest.json` / `review.md` 同步；`manifest.revision` 递增，`revisionNote` 写本轮改动 |

**`manifest.questions[].difficulty` 只接受 2 或 3**（1 = 简单，已废止）。
难度是**你对该题内容的实际判定**，不是「先填 2 再想办法凑」——校验器只查取值，学术质量由本轮台账与复核负责。

## 身份与元数据更新（实质改动时必须做）

- 任务卷三件套（`questions.json` / `manifest.json` / `review.md`）必须**同步更新**。
- 题干、选项、答案或考查目标**实质改变**时：`manifest.revision` 递增（1 → 2），`revisionNote` 写明本轮改动范围。
- `assessmentId` **保持不变**（同一份卷的演进，不新建卷）；`taskId` / `nodeId` / `unitId` **一律不改**。
- `scope.fingerprint` 是**任务范围**指纹（taskId + customSource），**改题不改范围时不要动它**。
- 题目 id 保持不变（同一份卷的同一道题，便于历史作答对照）。
- `manifest.questions[].difficulty` 改成**你实际判定的难度**（2 = 中等，3 = 较难）；不要为通过检查而乱填。
- `manifest.questions[].estimatedMinutes` 按**真实推理量**估计（区分答题 / 核对解析 / 订正）；没有试测就写估计值，不要假造秒数。
- `manifest.independentReview` 写你**本轮真实做过的**复算/编译/引证方法与结果；`unverifiedFacts` 保留真正未核实的事实。
- `review.md` 按现有格式更新：5 题表格、覆盖情况、未覆盖内容及理由、未学概念检查、不必要计算与歧义检查、融合说明。
- 知识点稿（`drafts/quiz-rework/<subject>/<nodeId>.json`）：题面改动后 `difficulty` 不得低于 2，槽位 id / `applied` 标记 / `coversCurrent` / `mode` 保持合规。

### 考点迁移时的范围与指纹规则（两处任务粒度冲突卷专用）

有两卷台账里的 `issueTypes` 含 **「任务粒度冲突」**：
`h6-2027-01-19-cpp-keep-w3`（5 题全压在入门级编译/输出）与
`h6-2027-07-03-politics-146-s0`（当日只读仅一段 4 要素）。
台账给的改写方向是**把考点迁到同一学习线里已学过、但更撑得住中等题的内容**。

此时：

- **当日范围不变**（`customSource` 仍写"今天只读什么"），所以 **`scope.fingerprint` 不动**；
- 迁的是**考点**，不是**任务范围**——`nodeId` / `unitId` / `taskId` 一律不动；
- 迁过去的内容必须**确实已学**（同一学习线前面的讲次），不得引入当天未读的新章节；
  若某个考点找不到已学落点，就**如实标为「范围待核实」并写清卡在哪**，
  **不要**靠降低难度或编造超纲内容来凑满 5 题；
- `manifest.revisionNote` 里要写明"考点由 X 迁到 Y（同一学习线已学内容）"，
  `review.md` 的"未覆盖内容及理由"一节同步说明。

## 输出

1. 改写后的源稿文件（原地更新，严格在清单范围内）。
2. 改改台账：`requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-<NN>.json`
   （组号就是清单里的组号，例如批次 07 → `phase2-rewrite-07.json`；**不要写成 `phase2-07.json`**）：

```json
{
  "groupId": "phase2-rewrite-07",
  "agent": "你的标识",
  "units": [
    {
      "dir": "h6-2027-01-01-math-001-r2",
      "kind": "task",
      "nodeId": "math-001",
      "taskId": "h6:math-001#r2",
      "revisionBefore": 1,
      "revisionAfter": 2,
      "questions": [
        {
          "id": "h6-2027-01-01-math-001-r2-q1",
          "action": "重写 | 保留 | 微修",
          "beforeHash": "改前该题对象的 sha256（见下方哈希口径）",
          "afterHash": "改后该题对象的 sha256（改完写盘后再算）",
          "problemCategory": "沿用阶段一台账该题的 issueTypes（用词更细，如「任务粒度冲突」「干扰项荒谬」「同卷重复」「答案由长度暴露」）；台账未列时用下表之一：定义原句识别 | 公式直接代入 | 明显无关干扰项 | 只改数字 | 背过词成员判断 | 泛泛学习建议 | 答案由长度暴露 | 学术错误 | 范围越界 | 其他",
          "changeSummary": "改了什么：考点、情境、卡住的错误路径",
          "independentSolveAfter": "新版独立推导/编译输出/原文证据",
          "optionTruthAfter": [{"text": "...", "verdict": "true", "why": "..."}, {"text": "...", "verdict": "false", "why": "..."}, {"text": "...", "verdict": "false", "why": "..."}, {"text": "...", "verdict": "false", "why": "..."}],
          "answerCheck": "answers 与判定一致 / 不一致及原因",
          "difficultyRationale": "新版关键推理、为什么不能背定义或代入、最迷惑的错误路径",
          "currentKnowledgeUse": "当前知识在哪一步起作用",
          "estimatedMinutes": 1.5,
          "verification": "实际运行的命令与结果（复算/编译/查阅来源）",
          "status": "学术通过 | 中等以上估计通过 | 范围待核实 | 待重写 | 接入阻塞"
        }
      ]
    }
  ]
}
```

3. **新写一份题**时如实标注「自编」，不得冒充纸书原题或真题。

### 哈希口径（验收工具会逐题比对，必须一致）

`beforeHash` / `afterHash` 都是**该题对象本身**的 sha256，不是整个文件：

```python
import hashlib, json
payload = json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
hashlib.sha256(payload.encode("utf-8")).hexdigest()
```

- `beforeHash`：**动手改之前**对题对象算一次，存下来；
- `afterHash`：**写盘之后**对磁盘上现在的题对象算一次，存下来；
- `action = 保留` 时两者必须相同；
- 验收工具 `tools/check_phase2_ledger.py <你的组号>` 会把台账里的 `afterHash`
  与磁盘现文重算值逐题比对，**对不上就判"声称已改但文件没落"**。

## 完成标准

1. 台账中 `待重写` / `范围待核实` / `接入阻塞` 的题**全部**已实质改写或如实标为仍待处理。
2. 改写的题**实际达到中等及以上**，且难度依据针对该题。
3. 三件套同步、结构自检通过、JSON 可解析。
4. 你**只改了**清单内的源稿 + 你的 `phase2-rewrite-<组号>.json` 台账。
5. **台账自检通过**：

   ```powershell
   python tools/check_phase2_ledger.py <你的组号>
   ```

   这一步会逐题核对：清单里的源稿是否都在台账中、源稿里的题是否都在台账中、
   字段是否齐全、`optionTruthAfter` 标 true 的项数是否等于该题实际答案数、
   `afterHash` 是否等于磁盘现文重算值。**它不检查学术质量，只检查你说的话和文件对不对得上。**
   必须 exit 0 才算完成；有问题按提示改台账或改文件，直到通过。

## 汇报格式（最终回复）

一行汇总：`组号 | 源稿 N 份 | 题目 M 道 | 重写 x | 保留 y | 微修 z | 仍待处理 w`。
再附：数学题复算结论、C++ 题实际编译输出、英语题文本依据、以及任何你无法达标的题（明确写出，不要假装通过）。
