# App 线交接单：研序题库「全量审改至考研中等及以上」

> 本文件是**唯一**交接入口，把散在 `packaging-gap-ruling.md`、
> `published-difference-ruling.md`、`template-entry-review.md`、
> `diagnostics-and-material-examples-ruling.md` 里的交接项合并、去重、按执行顺序编号。
> **每一项都写明：现在是什么状态、要做哪一步、怎么算做完、没做会怎样。**
> 本轮**未执行**其中任何一项的"执行动作"（受提示词约束：不覆盖正式 assets、不构建 APK），
> 但执行所需的工具、命令与验收标准都已就位。

---

## 零、先看这三条

1. **本轮最大的发现是 H-0**：App 现在只装了 380 份任务卷里的 **139 份**。
   剩下 241 卷已写完、已终检，但从未进过打包资产。
2. **H-0 不能先做**。24 处长度泄答有 17 处在从未上线的卷里，阶段一又已在这些卷里
   查出多处学术缺陷；先重建等于把 241 卷缺陷一次性推给用户。
   **必须先完成阶段二改写，再重建。**
3. **H-0 有一处需要产品拍板**：重建后 App 的任务卷从 139 卷一次变 380 卷（题量约 2.7 倍）。
   一次性全量，还是分批灰度？见 H-0 的"待拍板"一节。

---

## 一、交接项清单

| 编号 | 事项 | 优先级 | 本轮状态 | 执行者 |
|---|---|---|---|---|
| **H-0** | 重建打包资产，补上从未上线的 241 卷 | **P0** | 未执行（**必须等阶段二完成**） | 接入/发行阶段 |
| H-1 | 重建后复跑内容审计与抽题不变量 | P0 | 未执行（随 H-0） | 接入/发行阶段 |
| H-2 | 重建后同步两份覆盖账本 | P0 | 未执行（随 H-0） | 接入/发行阶段 |
| H-3 | 历史作答不得用新题面重判 | P0 | 待接入阶段确认 | App 接入层 |
| H-4 | 词汇题模板改为语境推理 | P1 | **未改，已交接**（超本轮授权） | App 线 |
| H-5 | 英语语境题补足 | P1 | **未改，已交接**（超本轮授权） | App 线 |
| H-6 | 「应用题」标记体系当前空转 | P2 | 已记录，未处理 | App 线 |
| H-7 | 两处卷级任务粒度冲突 | P2 | 阶段二改写中处理 | 阶段二 |
| H-8 | 摸底题与原生资料例题不在改写范围 | P3 | 已裁定保留原样 | 无需动作 |

---

## 二、H-0：重建打包资产（**P0，最高优先级**）

### 现状（实测，非估计）

| 资产 | 已提交 | 重新生成 | 差异 |
|---|---|---|---|
| `task_quizzes.json`（知识点 150 节点 / 1,500 题） | 1,500 | 1,500 | **0**，链健康 |
| `horizon_task_quizzes.json`（任务卷） | 695 题 / 139 卷 | 1,900 题 / 380 卷 | **1,205 题从未上线** + 3 题内容陈旧 |

`app/src/main/java/cn/yanxu/study/data/Repository.kt:25` 直接读这份资产，
所以运行中的 App **只抽得到 139 份任务卷**。

缺失 241 卷按知识点分布：cs 91、english 67、cpp 47、co 10、net 10、os 9、politics 7。

### 根因（已定位到提交）

| 提交 | 日期 | 做了什么 | 当时源稿数 | 资产卷数 |
|---|---|---|---|---|
| `8f5635d` | 2026-10-19 | 修正 math-001-r2 区间解析 | 164（139 h6） | **139**（695 题）✅ 与源稿一致 |
| `23e6da0` | 2026-10-19 | 补入 205 任务 / 1,025 题，注释写"全库 380 任务 1900 题终检 PASS" | **380** | 未重建 ❌ |
| `acd4efb` | 2026-10-19 | 质检修正 3 处答案与解析矛盾 | 380 | 未重建 ❌ |

`git log -- app/src/main/assets/horizon_task_quizzes.json` 只有三条记录，
`23e6da0` 与 `acd4efb` 都没碰过资产文件。

**三处"源稿 vs 打包"差异（`published-difference-ruling.md` 详载）就是同一个症状**，
不是孤立错误：源稿正确、打包陈旧，源稿不改回。

### 执行动作

```powershell
# 前置条件：阶段二 50 组全部完成，且 V-1~V-12 验收通过
python tools/build_horizon_quizzes.py       # 写资产 + requirements/evidence/1.7.13-quiz-coverage.json
python tools/diff_generated_assets.py       # 复验：两个资产都应报 changed=0
```

### 验收标准

- `diff_generated_assets.py` 报 `horizon_task_quizzes.json` **changed=0**、
  `only-in-regenerated=0`，且 `committed=1900 / regenerated=1900`；
- `task_quizzes.json` 同样 changed=0；
- 三处已知差异随之消失：
  - `h6-2027-03-19-math-007-r2-q2` 的 `answers` 为 `[0]`（源稿正确，打包曾是 `[3]`）；
  - `h6-2027-06-07-probability-keep-w23-q5` 题干含 70%/30%（打包曾留 60%/40% 旧稿）；
  - `h6-2027-07-07-probability-keep-w27-q2` 题干为 B₁/B₂/B₃ 完备事件组版本。

### 待拍板：一次性全量 vs 分批灰度

重建后任务卷 139 → 380，题量约 2.7 倍。两种走法：

- **一次性全量**：实现最简单；首次打开计划页的体量变化最大。
- **分批灰度**：先放量一部分（例如按知识点或按周次），观察题目表现再铺开；
  需要额外一版权限/白名单配置。

**在明确之前，本项按"一次性全量"准备命令，但不执行。**

### 不做会怎样

用户永远抽不到 241 份已写好的任务卷；已修好的 3 道错题（其中 `math-007-r2-q2`
的答案在 App 里是错的）继续错下去。

---

## 三、H-1 / H-2：重建后的复跑与账本同步

| 项 | 命令 | 期望 |
|---|---|---|
| H-1 内容审计 | `python tools/audit_h6_quizzes.py` | 长度泄答 **0 处**；跨任务题干重复 0 处；结构/指代问题 0 处 |
| H-1 抽题不变量 | `python tools/audit_quiz_bank.py` | 无 `has-easy` 违规；每卷 5 个不同题号、3 单选 + 2 多选 |
| H-1 知识点稿结构 | `python tools/check_quiz_rework.py` | 150 节点全部通过；难度分布 中等 7 / 较难 3 |
| H-1 Kotlin 夹具 | `gradlew :app:testDebugUnitTest --tests '*QuizBankMediumPlusTest' --tests '*AppliedQuizMediumPlusTest'` | 全通过（构建须用 `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`，默认 JDK 25 会失败） |
| H-2 账本同步 | `requirements/evidence/1.7.12-quiz-coverage.json`、`1.7.13-quiz-coverage.json` | 由 `build_horizon_quizzes.py` 一并重写；`usablePapers` 应为 **380**、`questions` 为 **1900**（现为 139 / 695） |

---

## 四、H-3：历史作答不得用新题面重判

- 241 卷从未上线，用户**没有**这批题的历史作答，不存在重判问题。
- 但已上线的 139 卷里，有 7 道带长度泄答的题、3 道答案陈旧的题，
  其**旧成绩对应旧题面**。重建后 App 不得用新题面/新答案回算历史成绩。
- 需要在接入验收中单独确认"新旧题面对应关系"如何处理（本轮未实现，不在本轮授权内）。

---

## 五、H-4 / H-5：模板侧两项未改（超本轮授权，如实交接）

| 项 | 位置 | 问题 | 验收标准 |
|---|---|---|---|
| H-4 | `app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt` 的 `vocabularyQuestions` / `shortVocabulary` | 5 题中最多 1 题（填空分支）达中等，其余属"背过词的成员判断" | 每题须能定位文本证据（用户真实原句）或可核实的搭配关系；"释义是哪个"式成员判断不得作为主检测 |
| H-5 | `app/src/main/java/cn/yanxu/study/engine/ReadingQuiz.kt` 的 `word(1)` / `word(2)` | 纯词义识别题不达标 | 5 题中纯词义识别题不超过 1 题 |

**为什么本轮没改**：两项都需要真实材料，或需要改动用户学习记录的读取路径
（读用户真实原句），超出本轮授权。本轮不假装完成。

---

## 六、H-6：「应用题」标记体系当前空转（P2）

实测：

- 380 份 h6 源稿中 `applied=true` 的题目 **0 道**；
- 已提交的 `horizon_task_quizzes.json` 中 `applied=true` 的题目也是 **0 道**；
- `requirements/evidence/1.7.13-applied-review.json` 的 `items` 为 **空**。

生成器规则是 `accepted_applied(...) or question.applied`，两侧都是空集，
所以**重建资产不会丢任何 `applied` 标记**（无回归风险），
但"应用题"这个概念在任务卷体系里目前是**空转**的。

若要在 App 里展示"应用检测"证据，需要先补侧车账本
（`1.7.13-applied-review.json`）的录入流程。这属于既有状态，不在本轮改动范围。

---

## 七、H-7：两处卷级任务粒度冲突（P2，阶段二处理中）

| 卷 | 冲突 |
|---|---|
| `h6-2027-01-19-cpp-keep-w3` | 5 题全压在入门级"编译/输出"，manifest difficulty 全为已废止的 1，当日范围撑不起 5 道中等题 |
| `h6-2027-07-03-politics-146-s0` | 当日只读仅"理论形成的历史条件"1 段＝4 个要素，同样撑不起 5 道不重复的中等题 |

处理口径（已写进 `PHASE2_REWRITE_BRIEF.md`）：**迁考点，不迁范围**——
把考点迁到同一学习线里已学过、但更撑得住中等题的内容；
`customSource` 与 `scope.fingerprint` 都不动，`nodeId`/`unitId`/`taskId` 都不动；
找不到已学落点就如实标"范围待核实"并写清卡点，
**不得靠降难度或编造超纲内容凑满 5 题**。

---

## 八、H-8：摸底题与原生资料例题不在改写范围（P3，已裁定保留）

| 对象 | 数量 | 判定 |
|---|---|---|
| 摸底题（`curriculum.json` 的 diagnostics） | 4 道 | 无 options/answers，开放式诊断题，**不适用选择题难度口径**，保留原样 |
| 原生资料例题（`local_study_materials.json`） | 354 道 | 纸书原题简答题（有 solution/score/page），改写会销毁原书参考；已核对 `build_local_materials.py` 只写该资产、与 `generate_quizzes.py` 生成链不交叉，**不进入选择题判分**，保留原样 |
| `CppExamples.kt` 的 14 个节点示例 | 14 | 教学讲解，不进入 `QuizQuestion`、不参与判分，**不属承担考核的练习**，不要求升级 |

---

## 九、版本与发布口径

- 本轮是**题稿、规则、工具与文档工作**，按 `VERSIONING.md` 第 3 条**不升 App 版本**。
- 交接执行时若需要重新构建 APK，先核对 `VERSIONING.md` 的当前基线
  （本轮写作时为 2.0.14 / versionCode 57），
  常规正式更新只递增第三位，versionCode 从已用最大值继续递增。
- 构建须用 `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`。
- **未生成、核验新 APK 时，不得只改 manifest 把旧包写成新版本。**
