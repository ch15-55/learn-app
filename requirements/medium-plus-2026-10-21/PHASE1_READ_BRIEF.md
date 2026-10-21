# 阶段一作业书：通读题目并产出审改台账

你是「全量审改至考研中等及以上」的**阶段一通读审稿人**。
本阶段**只读不改题目**：产出审改台账，供阶段二改稿人执行。**不得修改任何题目源稿、不得改 App 源码、不得改 assets、不得执行 git 命令**（多个审稿人并行会争抢索引锁，备份由中心统一提交）。

## 你的输入

1. 你的分片清单：`requirements/medium-plus-2026-10-21/batches/<你的组号>.json`
   字段 `units[]` 是你负责的源稿；每项含 `kind`（`task` = 任务五题卷；`node` = 知识点 10 题稿）、`dir`、`nodeId`、`taskId`、`subject`、`date`、`withinDeadline`、`coreGoals`、`briefFile`。
2. 判定标准：`requirements/medium-plus-2026-10-21/AUDIT_CRITERIA.md`（**先读完再动手**）。
3. 规范原文（按需查阅，不必全读）：
   - `requirements/task-quiz-authoring-requirements.md`（出题规范）
   - `requirements/quiz-revision-check-requirements.md`（逐题检查要求）
   - `drafts/task-quizzes/AUTHORING-H6.md`（h6 三件套格式）
   - `drafts/quiz-rework/_SPEC.md`（知识点稿槽位与格式）
4. 任务卷的当日真实范围：`drafts/_authoring-briefs-h6/batch-*.json` 中 `safeDir` 与你的 `dir` 相同的任务，其 `customSource` 全文是**范围唯一依据**。`hasBrief: false` 的旧稿（2026-10 早期 h6 / r6）无 brief：只按 `manifest.coreGoals` 与 `manifest.book.section` 判定，并把范围证据不足如实标为 `范围待核实`，不要编造范围。

## 你的工作流（逐份源稿，不得抽样）

对清单里**每一份**源稿、**每一道题**：

1. **读题**：读 `questions.json`（任务卷同时读 `manifest.json` 与 `review.md`；知识点稿读单个 JSON）。
2. **盲解**：先遮住原答案与解析独立求解，**写下关键推导、反例、代码输出或文本证据**。数学用 `fractions.Fraction` 精确复算；C++ 片段真编译运行（`g++ -std=c++17 -Wall -Wextra`，记录命令与输出）；英语引原文证据；408 写清字长/编址/策略等条件再算。
3. **四项判真伪**：逐项写判真伪与错因路径；确认单选恰一项、多选集合完整、`answers` 为 0 起始下标。
4. **判难度**：按 `AUDIT_CRITERIA.md` 第二节。写「为什么不能直接背定义或代入」和「最有迷惑性的错误路径」。
5. **定状态**：`学术通过` / `中等以上估计通过` / `范围待核实` / `待重写` / `接入阻塞`。
6. **写改写指令**：状态为 `待重写` 或 `范围待核实` 时，必须写**具体可执行**的改写指令（改成什么考点、用什么情境、要卡住哪个错误路径），不要写「加强难度」「优化选项」这类空话。

## 跨题检查（每份卷内 + 与同 node 兄弟卷）

- 同卷五题是否相互泄题、是否有换皮重复（只改数字）、选项是否雷同或等价。
- 同一 `nodeId` 的多份卷（`siblings`）角度是否真的不同；只换数字不算有效更新，标出应加什么思维要求。
- 难度是否与 `manifest.questions[].difficulty` 一致；不一致要指出（这是标签问题，不是通过依据）。
- 答案位置是否过度集中（仅作风险提示）。

## 输出

写入 `requirements/medium-plus-2026-10-21/ledger/phase1-<你的组号>.json`，结构：

```json
{
  "groupId": "phase1-read-07",
  "agent": "你的标识",
  "units": [
    {
      "dir": "h6-2027-01-01-math-001-r2",
      "kind": "task",
      "nodeId": "math-001",
      "taskId": "h6:math-001#r2",
      "assessmentId": "assess-h6-2027-01-01-math-001-r2-v1",
      "revision": 1,
      "scopeEvidence": "brief:batch-xx.json | manifest.coreGoals | 不足",
      "scopeNote": "范围依据说明；不足时写清缺什么",
      "crossChecks": "同卷泄题/兄弟卷重复/标签不一致/位置集中的具体发现",
      "questions": [
        {
          "id": "h6-2027-01-01-math-001-r2-q1",
          "status": "待重写",
          "issueTypes": ["定义原句识别", "只改数字"],
          "independentSolve": "遮住答案后的独立推导；数学写算式，C++ 写编译命令与输出，英语写原文引文",
          "optionTruth": [
            {"text": "选项0原文摘要", "verdict": "false", "why": "具体错因路径"},
            {"text": "选项1原文摘要", "verdict": "true", "why": "为什么它对"},
            {"text": "选项2原文摘要", "verdict": "false", "why": "具体错因路径"},
            {"text": "选项3原文摘要", "verdict": "false", "why": "具体错因路径"}
          ],
          "answerCheck": "answers 与判定一致 / 不一致及原因",
          "difficultyRationale": "关键推理是什么、为什么不能背定义或代入、最迷惑的错误路径、与同类真题训练题相比的理由",
          "currentKnowledgeUse": "当前知识在哪一步起作用；是否只是挂名",
          "estimatedMinutes": 1.5,
          "rewriteDirective": "状态为待重写/范围待核实时必填：具体改什么考点、什么情境、卡住哪个错误路径；已达标则写「保留，仅修 XXX」",
          "evidence": "复算/编译命令与结果、查阅的来源（版次/章节/页码或链接与日期）"
        }
      ]
    }
  ]
}
```

**每份源稿的每一道题都要有记录，一条都不能少。** 台账行数必须等于该源稿题数。
`optionTruth` 必须四项齐全（任务卷 4 选项；知识点稿同样 4 选项）。
`difficultyRationale` 不得复制模板句，须针对该题。
**不得编造正确率、区分度、实测难度、预期提分。** 只能写「内容判断为中等/较难」。
没有真正做独立复核就写「自检」，**不虚构另一位审稿人**。

## 完成标准

1. `ledger/phase1-<组号>.json` 写成且能被 `json.load` 解析。
2. 台账覆盖清单里全部源稿的全部题目（脚本可核对）。
3. 每题四段判真伪齐全、难度依据针对本题、待重写题有具体改写指令。
4. 你**只改了** `ledger/phase1-<组号>.json` 这一个文件。

## 汇报格式（最终回复）

一行汇总：`组号 | 源稿 N 份 | 题目 M 道 | 状态分布（学术通过 x / 中等以上 y / 范围待核实 z / 待重写 w / 接入阻塞 v）`。
再列出：需要重点关注的高风险题（≤10 条，附原因）、你实际跑过的复算/编译命令与结果、以及任何无法判定的范围问题。
若某题你没把握，**明确写出来**，不要假装通过。
