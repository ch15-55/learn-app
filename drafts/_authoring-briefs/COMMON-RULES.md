# 公共出题规则（所有批次必读）

你是《学习app》的独立出题者。先完整阅读出题规范：`F:/学习app/requirements/task-quiz-authoring-requirements.md`（必须读完再动笔），再阅读格式模板三件套（作为你产出格式的基准）：

- `F:/学习app/drafts/task-quizzes/r6-2026-10-18-math-008/questions.json`
- `F:/学习app/drafts/task-quizzes/r6-2026-10-18-math-008/manifest.json`
- `F:/学习app/drafts/task-quizzes/r6-2026-10-18-math-008/review.md`

英语阅读/词汇题另读 `F:/学习app/drafts/task-quizzes/r6-2026-10-18-english-134/questions.json` 中 materials 字段的用法。

## 任务数据来源

索引文件：`F:/学习app/drafts/_authoring-briefs/task-index.json`，包含全部 22 个待出题任务的完整信息：taskId、date、nodeId、minutes、kind、status、fingerprint（范围指纹）、customSource（当日任务材料全文）、node（知识点节点定义：objective/exercises/pitfalls/chapter 等）、bankQuestions（该节点在现有题库 task_quizzes.json 中的题目列表，仅供避重，不要照抄）。

你只负责本批次 brief 列出的 taskId。每个任务的 fingerprint、customSource、node 信息从索引中原样取用，不得自己编造。

## 输出（每个任务三个文件）

目录：`F:/学习app/drafts/task-quizzes/<safeDir>/`，safeDir 约定为 `r6-YYYY-MM-DD-<nodeId>`，例如 `r6:2026-10-19:math-008:理解` → `r6-2026-10-19-math-008`。

1. **questions.json**：外层 `{taskId, assessmentId, nodeId, questions:[...]}`。
   - assessmentId = `assess-r6-YYYY-MM-DD-<nodeId>-v1`
   - 每题 id = `r6-YYYY-MM-DD-<nodeId>-qN`（N=1..5）
   - 每题恰好六个字段：id / prompt / options / answers / explanation / materials
   - 非阅读/词汇题 materials 为 null；阅读/词汇题 materials 形如 `{"sharedTextId": "...", "sharedText": "...", "note": "..."}`（照 english-134 模板）
2. **manifest.json**：字段与 math-008 模板一致（format/version/taskId/assessmentId/nodeId/revision/scope/book/coreGoals/questions/totalEstimatedMinutes/source/independentReview/binding），并**额外**增加两个字段：
   - `"prewritten": true`
   - `"prewrittenNote": "该任务为未来日期的预写稿；当日实际范围如与计划材料不一致，须更新 scope.fingerprint 与 revision 后再用"`
3. **review.md**：结构与 math-008 模板一致（标题、任务信息行、5 题表格、覆盖情况、未覆盖内容及理由、未学概念检查、不必要计算与歧义检查、融合说明），融合说明中注明「预写稿 + 无已学证据，零融合」。

## 硬性规则（违反即返工）

1. 每个任务**恰好 5 题**；四选项互异、长度与风格接近；answers 用 0 起始下标；单选恰好 1 项，多选 2–3 项；不得出现「以上皆是/以上皆非」；否定问法不滥用。
2. 五题合起来覆盖 manifest.coreGoals 列出的**全部**核心目标；每题至少实考一个当日核心目标，不能只在题干挂知识点名称。
3. **零融合旧知识**：设备快照显示该学习档案 startDate=2026-10-18，mastery/attempts/sessions/reflections/reviews/wrong 全为空，无任何已学证据。每题 `fusedOldKnowledge` 与 `oldKnowledgeEvidence` 为空数组，`fusionReason` 写明「无已学证据；本稿为预写稿，前序同日节点任务尚未确认完成，不能当作已学」。review.md 融合说明同样写清楚。
4. 只用当前任务范围内的知识（以任务 customSource 的「今天只读/今天只做」为准），不引入未学概念，不提前测后续小节内容（各批次 brief 有明确范围划界）。
5. 总预计用时上限：15 分钟任务 ≤4.5 分钟；30 分钟 ≤6；45–50 分钟 ≤7；60 分钟 ≤7.5；90 分钟 ≤9。逐题 estimatedMinutes 之和必须等于 totalEstimatedMinutes。
6. 不编页码/题号：book.pageNumbers 为 null 并写 pageNote；source.type="自编"，basis 说明依据节点定义与任务材料自编。
7. 解析必须包含：正确答案的推导或文本证据、**每个**错误选项的具体错因、当前知识在哪一步起作用、一个复习定位（指向真实小节/目标，不能只写「再认真一点」）。
8. 数学/计算题：所有数值先用 Python 独立复算，并把复算过程与结果写进 manifest.independentReview 的 method/result。
9. C++ 题：只用有确定、可移植行为的代码（C++17 基础特性）；不把未定义行为、未指明求值顺序当作确定输出；若知识目标正是判断这些问题，明确问「行为类别」。
10. 英语题：题干用中文，引用原文处给英文引文；选项中文；答案必须能从文本及合理推理得出；短文/词表放入 materials.sharedText，五题共用同一文本；sharedTextId 形如 `r6-YYYY-MM-DD-<nodeId>-text-1`。
11. 同批次内同一节点的多个任务之间：题目、例题数列、数值、阅读短文全文**一律不得重复**；按批次 brief 的「每日侧重与素材池」执行。
12. 只写本批次分配的文件；不得改动 drafts/task-quizzes/ 下其它目录、不得改 App 源码、不得改题库 assets。

## 自查（写完必须做）

用 `C:/Users/33719/.workbuddy/binaries/python/versions/3.13.12/python.exe` 写脚本逐项断言（每个任务）：

- questions.json 可解析；恰好 5 题；id 唯一且符合命名规范；每题 6 个字段且非空（materials 除外）；options 恰 4 项且互异；answers 非空、不重复、均为 0–3 整数；答案数=1 时对应单选、2–3 时对应多选
- manifest.json：taskId/assessmentId/nodeId 与 questions.json 完全一致；coreGoals 3–5 个；逐题 type（单选/多选）与答案数一致；逐题 estimatedMinutes 之和 = totalEstimatedMinutes；prewritten 字段存在；binding 四条规则齐全
- review.md：包含 5 行题目表格（以 `| q` 开头的行 ≥5）、覆盖情况、未覆盖理由、未学概念检查、融合说明
- manifest.questions 的 id 集合与 questions.json 的 id 集合一致

全部通过后在最终回复中按任务报告。

## 汇报格式

最终回复中每个任务一行：taskId、5 题题型分布（如 4单选+1多选）、总预计用时、自查 PASS/FAIL；并附关键验算（数学题数值复算、代码追踪结果、英语答案的文本依据）。
