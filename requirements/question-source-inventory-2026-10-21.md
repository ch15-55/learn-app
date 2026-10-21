# 题目来源盘点（2026-10-21）

本轮只定位文件、读取结构、统计并记录哈希，没有修改题目或评价每题难度。基线为 `1e6771c`，App 当前交付 2.0.13/code56。结构化来源路径、题稿身份、三件套哈希与来源分层见 [机器清单](evidence/question-source-inventory-2026-10-21.json)。

## 正式题库和可编辑源稿

| 位置 | 当前数量 | 作用 |
|---|---:|---|
| `app/src/main/assets/task_quizzes.json` | 150 节点、1,500 题 | App 内置知识点题库，生成产物 |
| `drafts/quiz-rework/<科目>/<nodeId>.json` | 150 文件、1,500 题 | 上述知识点题库的优先源稿；逐题正文签名全部对上 |
| `app/src/main/assets/horizon_task_quizzes.json` | 139 份五题卷、695 题 | App 已打包任务卷；不等于所有任务已有卷 |
| `drafts/task-quizzes/*/questions.json`（直接子目录） | 405 份、2,025 题 | 任务五题源稿；380 份 h6、25 份旧 r6，每份都有 manifest/review；是否仍适配当前计划须另查 |
| `app/src/main/assets/curriculum.json` 的 `diagnostics` | 4 题 | 摸底题，不能遗漏 |
| `app/src/main/assets/local_study_materials.json` 的 `points[].examples[]` | 59 个知识点、354 道例题 | App 原生资料例题，和选择题卷分开计数 |

知识点源稿和已打包副本的现有标签均为：简单 300、中等 750、困难 450。**标签不是实测难度。** 任务题稿的 questions 通常无 difficulty 字段，manifest 的 2,025 条标签为：简单 1,093、中等 914、困难 18；已打包任务卷的题目本体同样无难度标签。不能因此漏审，也不能只补标签当作升级。

四层选择题记录合计出现 5,720 次；按题干、选项顺序、答案集合和解析计算，得到 3,528 种内容签名。这个数只用于识别精确副本，**不表示 3,528 个独立考点、真实有效题或难度达标题**，更不能将源稿和产物相加宣称新增题数。

## 三处源稿与已打包内容不一致

已打包的 695 题中，692 题与当前任务源稿的正文签名一致。以下 3 题须先独立求解和核对生成来源，不能默认哪一份正确：

| 题号 | 当前差异 |
|---|---|
| `h6-2027-03-19-math-007-r2-q2` | answers 不一致 |
| `h6-2027-06-07-probability-keep-w23-q5` | prompt 不一致 |
| `h6-2027-07-07-probability-keep-w27-q2` | prompt、options、explanation 不一致 |

精确来源见机器清单的 `publishedHorizonContentDifferences`。后两份属于截止日之后的既有稿，不得因盘点而排入当期计划。

## 程序生成题与讲解入口

- `engine/AppliedQuiz.kt`：参数化计算/应用题，不能只审某个随机种子的输出。
- `engine/ReadingQuiz.kt`：自编阅读和语境补测；关联解析在 `engine/ReadingEvidence.kt`。
- `data/TaskQuizzes.kt`：真实词表出题、少量词条时的出题及任务卷绑定。
- `engine/CppExamples.kt`：14 个节点的 C++ 教学示例；需区分讲解和承担考核的练习。
- `engine/TaskQuiz.kt`：题型模型、结构校验与旧知识点取题逻辑。
- `engine/HorizonQuizzes.kt`：任务卷加载、范围和身份校验。

以上 Kotlin 路径均位于 `app/src/main/java/cn/yanxu/study/` 下。随机模板不能按种子数量计算为独立题数。

生成/质检入口：`tools/generate_quizzes.py`、`tools/build_horizon_quizzes.py`、`tools/check_quiz_rework.py`、`tools/audit_quiz_bank.py`、`tools/audit_quiz_deep.py`、`tools/audit_h6_quizzes.py`。生成输入还包括 `requirements/quiz-facts.txt`、`requirements/applied-quiz-cases.txt`。`tools/watch_h6_quizzes.py`、`tools/intake_h6_snapshot.py` 及 40 份 authoring brief JSON 也须核对，以免旧内容被重新生成覆盖。

摸底题生成源为 `tools/generate_curriculum.py`；原生资料例题的生成入口为 `tools/build_local_materials.py`。`tools/update_learning_content.py` 还会改写课程资产。不能只改生成后的 JSON 而遗漏这些上游入口。

**已确认的静态接入冲突：** 旧 `_SPEC.md` 与 `check_quiz_rework.py` 强制简单题配额；`QuizBank.questions(seed != 0)` 取 2 多选 + 1 简单单选 + 2 困难题，全部改为中等以上后可能只返回 4 题，且困难题和多选集合可重合。必须作为接入阻塞交接，不能偷偷保留简单题或放宽五题唯一性校验。

## 历史副本与参考资料

- `drafts/task-quizzes/_backup_pre_rotate/`：25 份旧副本；`_backup_pre_rotate_h6/`：9 份旧副本。共 34 份/170 题，均未跟踪，不计为当前源稿，也不修改或提交它们。
- `drafts/_qc-dump/`、`_dump_batch-*.txt` 是质检导出；测试夹具、设备导出和个人错题记录不是正式作者源稿，不批量替换。
- 原始 `学习资料/` 中有 53 个 JSON、513 张 JPG、2 个 PDF、5 个 PPTX。JSON 结构识别到编译原理例题 229 条、融合题 23 条；计网例题 354 条、选择题 34 条、融合题组 30 组/子问 174 条。这些数字是来源内的结构计数，包含与 App 的重复，不相加为独立题量；非目标考试内容不能强行进入当前任务。
- App 另有 `network-original.pdf`；原 PDF、JPG、PPTX 只作参考，本轮没有逐页 OCR，也没有证明其每一题都已枚举或难度达标。
- 用户另提供的 `c++learntest` 原目录存在，含 6 个 `.cpp` 源文件。只作 C++ 资料参考，不复制其中的二进制、IDE 缓存、数据库或整目录到项目。

## 下一步

将 [全量中等以上审改提示词](prompt-upgrade-all-questions-to-medium-plus.md) 交给负责题目的 AI。此清单完成的是来源盘点；学术正确性、考研难度、当前任务适配、可接入状态必须分别验收，不能从哈希或现有 review 标签推导。
