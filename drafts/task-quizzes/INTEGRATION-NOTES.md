# 接入说明：任务五题小测题稿 → App 题库

本文件记录 `drafts/task-quizzes/<safeDir>/` 三件套题稿与 App 侧（`cn.yanxu.study`）之间的对接约定、
已验证的字段差异与导入方必须处理的三个问题。适用于 r6 计划（25 个任务，2026-10-18 至 10-24）与
h6 全程计划首批（9 个任务，2026-10-25 至 10-31），共 34 个任务 / 170 题。

## 1. 题稿三件套与用途

| 文件 | 内容 | 是否进 App |
|---|---|---|
| `questions.json` | 5 题的题干、四选项、0 起始答案下标、逐项解析 | 是（转换后进题库） |
| `manifest.json` | 范围指纹、核心目标、逐题元数据（type/mode/目标/用时）、独立复算记录、绑定规则 | 否（导入方使用） |
| `review.md` | 人工审核表：覆盖情况、未覆盖理由、未学概念检查、歧义检查、融合说明 | 否（审核留档） |

目录名 `safeDir` 只用字母、数字、连字符；原始 taskId 保持原样（含 `:` 与 `#`，如
`h6:english-vocabulary#keep#2026-W44`）。映射表见同目录 `task-id-map.json`（version 3，34 条）。

## 2. 已验证的字段差异（必须处理）

### 2.1 `materials` 不在 App 的题目模型里

- App 模型（`app/src/main/java/cn/yanxu/study/engine/TaskQuiz.kt:5`）：
  `QuizQuestion(id, prompt, options, answers, explanation, applied=null, coversCurrent=null)`。
- 资产格式（`app/src/main/assets/task_quizzes.json`，`yanxu-quiz-bank` v2）中每题只有 5 个字段：
  `id / prompt / options / answers / explanation`。
- 题稿中英语阅读/词汇题（english-134、english-129、english-130）每题带 `materials.sharedText`
  （五题共用同一文本，`sharedTextId` 形如 `<safeDir>-text-1`）。**Gson 解析会静默丢弃未知字段**，
  直接导入会把共享短文/词表丢掉，题干里「词表 A 中……」「精读句1……」的引用随之失效。
- 处理方式（任选其一，需在导入脚本中固定）：
  1. 把 `sharedText` 原文附在该任务第一题的 prompt 之后（或每题的 prompt 之前），题干引用保持不变；
  2. 在题库资产中增加可选的 `sharedText` 字段并同步扩展 `QuizQuestion`（需改 App 代码与 `validate()`）。
- 非英语题 `materials` 均为 `null`，导入时直接忽略即可。

### 2.2 `isApplied()` 的 ID 字符串判断漏掉 `-q1…-q5`

- 实现（`TaskQuiz.kt:8`）：
  `fun isApplied() = applied ?: (id.contains(":applied:") || id.endsWith("-a1"))`。
- 本批题目 ID 一律是 `<safeDir>-q1` … `<safeDir>-q5`：不含 `:applied:`、不以 `-a1` 结尾，
  因此**所有题目都会被判为「非应用题」**，包括全部计算题与 C++ 代码追踪题。
- 连带影响：`data/TaskQuizzes.kt:96` 的
  `val mode = if (result.questions.any { it.isApplied() }) "应用小测" else "知识点小测"`
  会把每个任务都标成「知识点小测」；`ui/ReviewScreen.kt:208` 的重做标签也会全部显示「基础重做」。
  这正是出题规范 §9「不要依赖 ID 字符串猜应用题」所警告的情况。
- manifest 中有逐题 `mode`（概念 / 计算 / 执行 / 推断）可作权威分类，但现有 App 代码不读 manifest。
- 处理方式（任选其一）：
  1. 导入时按 manifest 的 `mode` 显式写 `applied`：`计算/执行` → `true`，`概念/推断` → `false`（推荐，零改 App）；
  2. 扩展 `QuizQuestion` 增加 `mode` 字段并让 `isApplied()` 优先读它（需改 App 代码与单测
     `QuizIdentityTest` / `Remediation177RulesTest`）。

### 2.3 选项打乱与答案下标

- `answers` 是 0 起始下标，指向 `options` 当前快照；manifest `binding.optionShuffleRule` 要求接入方
  打乱选项时保存快照与选择身份，并按快照换算下标。
- 题稿解析与 review.md **全部按选项内容指代**（「……这一项」），不含位置指代，打乱后不会错指。
- `QuizQuestion.stableKey()`（`TaskQuiz.kt:13`）用「题干 + 排序后选项文本 + 正确选项文本」取 SHA-256，
  与选项顺序无关，打乱后仍可正确去重；不要改用 ID 或下标做身份。

## 3. 导入前必须校验的不变量

与 `QuizQuestion.validate()`（`TaskQuiz.kt:10`）一致，另有题稿层附加规则：

- 每题恰好 4 个选项且互异；prompt、explanation 非空；answers 非空、不重复、均在 0–3。
- 单选题恰好 1 个答案，多选题 2–3 个；每个任务至少 3 道单选。
- manifest 与 questions.json 的 `taskId / assessmentId / nodeId` 完全一致；`assessmentId = assess-<safeDir>-v1`。
- 逐题 `estimatedMinutes` 之和 = `totalEstimatedMinutes`；上限：15 分钟任务 ≤4.5、30 ≤6、60 ≤7、90 ≤9。
- 五题合起来覆盖 manifest `coreGoals` 的全部目标；每题 `currentGoals` 非空。
- 同节点不得出现跨天重复题干（脚本 `_validate_all.py` 已检查）。

## 4. 预写稿与修订语义

- `prewritten: true` + `prewrittenNote`：未来日期任务的预写稿；当日实际范围与计划材料不一致时，
  必须重算 `scope.fingerprint` 并提升 `revision` 后再用，不得静默复用。
- `scope.fingerprint = sha256(taskId + "\n" + customSource 全文)[:12]`（与 `_authoring-briefs/task-index.json`
  及 h6 计划文件一致；`_validate_all.py` 会重算复核）。
- `binding` 四条规则：retake（重做为新 attempt，仍用原 5 题）、optionShuffle（见 §2.3）、
  revision（仅改时间不另写；材料/小节/目标变了才更新指纹与修订号）、history（纠正事实错误保留修订关系）。

## 5. 题库资产的现有约定（导入时对齐）

- 资产为 `yanxu-quiz-bank` v2：`{format, version, description, nodes:{nodeId:[QuizQuestion]}}`；
  每节点题目数 ≥5 且多选 ≥2、单选 ≥3（`QuizBank.validate()`）。
- 现有资产的 explanation 用「误区：…；应为：…」逐项格式；本批题稿用自然语言逐项分析，
  内容规则相同（每个错误选项都有具体错因），导入时无需改写，但若要做格式统一可在此步转换。
- 旧资产的题号后缀为 `-qN` / `-aN` / `-rN`（基础/应用/复核）；本批题稿只用 `-qN`，
  与 §2.2 的 `applied` 处理方式配合后才能正确分类。
