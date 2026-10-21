# 最终交付说明：研序题库「全量审改至考研中等及以上」

> 本文件是本轮的**总交付索引**：做了什么、怎么验收、交付物在哪、还剩什么没做。
> 文中所有数字都来自落盘台账与工具实跑输出，**不是估计**。
> 本文件随工作推进刷新，最后一次刷新时间见文末。

## 一、任务与口径

| 项 | 内容 |
|---|---|
| 目标 | 所有作为考核、训练或小测使用的题，**新通过题的难度下限为「中等」**；覆盖旧的「20% 简单」与「轻起步允许简单题」规则 |
| 审核分母 | **555 份源稿 / 3,525 题**（任务五题卷 405 份/2,025 题 + 知识点 10 题稿 150 份/1,500 题） |
| 不计入分母 | 打包资产（产物）、摸底题 4 道、原生资料例题 354 道（开放式形态） |
| 执行方式 | 分 **25** 个通读组 + **50** 个改写组，逐题实质审 / 实质改 |
| 难度定义 | 来自**有效推理**（识别关键条件、选择/转换方法、整合信息、辨析边界/反例、参数讨论、条件组合、迁移），**不来自**长题干、长计算、偏门知识、歧义、未学概念 |
| 学术诚实 | 无考生样本 → 只写「内容判断为中等/较难」「专家估计」；**不编**正确率、区分度、实测难度、预期提分；只自检就说自检，**不虚构第二位审稿人** |

## 二、交付物索引

| 类别 | 位置 |
|---|---|
| 逐题审读台账（阶段一） | `requirements/medium-plus-2026-10-21/ledger/phase1-read-NN.json`（25 组） |
| 逐题改写台账（阶段二） | `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-NN.json`（50 组） |
| 分片清单 | `requirements/medium-plus-2026-10-21/batches/phase1-read-NN.json`（25）、`phase2-rewrite-NN.json`（50） |
| 分层总清单 | `requirements/medium-plus-2026-10-21/master-list.md`（含阶段一进度、状态分布、知识点分布、待处理条目、缺陷频次、阶段二进度） |
| 判定标准 | `requirements/medium-plus-2026-10-21/AUDIT_CRITERIA.md` |
| 阶段一/二作业书 | `PHASE1_READ_BRIEF.md`、`PHASE2_REWRITE_BRIEF.md`、`PHASE2_AGENT_PROMPT_TEMPLATE.md` |
| 中期报告 | `requirements/medium-plus-2026-10-21/phase1-progress-report.md` |
| 验收基线与判据 | `requirements/medium-plus-2026-10-21/baseline-and-acceptance.md` |
| **App 线交接单** | `requirements/medium-plus-2026-10-21/app-line-handoff.md`（H-0 ~ H-8） |
| 打包缺口裁定 | `packaging-gap-ruling.md`、`published-difference-ruling.md` |
| 模板侧裁定 | `template-entry-review.md`、`diagnostics-and-material-examples-ruling.md` |
| 机器闸门与工具 | `tools/`（见下节） |

## 三、规则与生成链的改动

| 改动 | 位置 | 说明 |
|---|---|---|
| 废止「20% 简单」配额 | `drafts/quiz-rework/_SPEC.md`、`tools/check_quiz_rework.py`、`tools/audit_quiz_bank.py` | q1/q2 保留编号与结构，**难度下限提为 2**；节点分布断言改为 `{1:0, 2:7, 3:3}` |
| 取题器 5 题唯一性修复 | `app/src/main/java/cn/yanxu/study/engine/TaskQuiz.kt` | 修同题重复抽取；新增 `QuizBankMediumPlusTest`（6 项全过） |
| 应用题取值修复 | `app/src/main/java/cn/yanxu/study/engine/AppliedQuiz.kt` | 修 cs-126 慢启动轮数、cs-105 流水线加速比；新增 `AppliedQuizMediumPlusTest`（15 节点 × 200 种子全过） |
| 打包缺口量化 | `tools/diff_generated_assets.py` | 只读工具：拦截 `Path.write_text`，让生成器在内存里跑完逐题比对，**正式 assets 一字未动** |
| 资产重建入口 | `tools/rebuild_assets.py` | **默认 dry-run**，先出差异报告；`--write --yes` 才落盘；落盘前自检 150 节点 / 1500 题 / 380 卷 / 1900 题 |

## 四、机器闸门（阶段二两道缺一不可）

| 闸门 | 管什么 | 不跑它会漏掉什么 |
|---|---|---|
| `tools/check_phase2_ledger.py` | 台账与文件是否对得上：`afterHash`、判真伪与答案一致、越界拦截 | 「改了题面但台账还在说旧话」 |
| `tools/check_phase2_content.py` | 内容本身合不合规：长度泄答 >1.6、难度下限、答案项数、解析四段 | 「台账自洽但题目本身是简单题或长度泄答」 |

另有阶段一闸门 `tools/check_phase1_ledger.py`（覆盖、字段、状态合法、学术诚实扫描）、
接入层闸门 `tools/check_quiz_rework.py`（150 节点结构与难度分布）、
任务卷难度闸门 `tools/check_h6_difficulty_floor.py`、
以及本轮新增的两个**复核辅助**工具：

| 工具 | 作用 | 性质 |
|---|---|---|
| `tools/check_live_asset_defects.py` | 把已查实的缺陷与正式资产逐条对账，列出**此刻就在用户手上生效**的活缺陷 | 只读 |
| `tools/check_answer_key_alignment.py` + `tools/make_answer_key_candidates.py` | 扫「非答案选项文本逐字出现在【正确】段」的**候选**，按分片注入两阶段提示词 | 只读，**是候选不是结论**（子串碰撞与中间量会误报，真正的语义矛盾反而扫不出） |

## 五、验收

```powershell
python tools/run_acceptance.py          # V-1~V-13 汇总表（跳过 Gradle 夹具）
python tools/run_acceptance.py --full   # 连 V-4 两个 Kotlin 夹具一起跑
```

## 六、App 线交接（详见 app-line-handoff.md）

| 项 | 内容 | 优先级 |
|---|---|---|
| **H-0** | 重建打包资产：现装 139/380 卷，**1,205 题从未上线**；重建必须排在阶段二之后 | P0 |
| **H-0.1** | 25 项缺陷**此刻已在正式资产中生效**（含 2 道答案键指错，App 直接判错） | P0 |
| H-1 / H-2 | 重建后的复跑与账本同步 | P1 |
| H-3 | 历史作答不得用新题面重判 | P1 |
| H-4 / H-5 | 模板侧两项未改（超本轮授权，已给精确行号） | P2 |
| H-6 | 「应用题」标记体系当前空转 | P2 |
| H-7 | 两处卷级任务粒度冲突（按「迁考点不迁范围」处理） | P2 |
| H-8 | 摸底题与原生资料例题不在改写范围 | P3 |

**待用户拍板**：重建后 App 任务卷从 139 一次变 380（题量约 2.7 倍），
一次性全量上线还是分批灰度？见 `packaging-gap-ruling.md` 第 6.1 节。

## 七、本轮发现的系统性发现

1. **阶段一的改写指令本身会算错**——实测 5 例（2 例来自批次 04、3 例来自批次 05），
   共同形态是「写得像对、算一遍就穿」。故每个阶段二批次必须独立复算，
   且更正**不回灌**阶段一台账。
2. **干扰项错因「写得像但走不通」是成规模缺陷类别**——组 14 一次查出 9 处
   （解析错因陈述与数值不符 4 / 干扰项错因与数值对不上 3 / 不可复算 2），
   中心复算又在 `cs-118-c2` 抓到第 10 处。已固化为「把每个数值型错项当计算题做一遍」。
3. **答案位置分布也是接入级硬约束**——`cs-119` 改完后 7 道单选答案全在下标 0，
   盲选即可；闸门报「正确项位置过于集中」。已固化为「只重排选项、不改判真伪」的处置口径。
4. **活缺陷与「待上线缺陷」是两回事**——知识点稿的题目已在正式资产里，
   源稿一改就必须重建资产，否则等于把缺陷原样重建回去。

## 八、尚未完成 / 待核实（如实列出）

- 阶段一剩余组、阶段二剩余组：**见 master-list.md 与本文件末尾的实时口径**。
- `cpp-076-q3` 题面未标注 C++ 标准，本机 g++ 8.1.0 不支持 `-std=c++20`，
  **C++20 行为未能本地验证**；建议题干补「（C++17）」把语义钉死。
- `h6-2027-06-26-english-reading-keep-w25-q4/q5` 的句法双解未取得一手语法参考定论。
- 打包资产重建（H-0）**本轮未执行**，须在阶段二完成后执行。
- 本轮是题稿/规则/工具/文档工作，**不升 App 版本**（基线 2.0.14 / versionCode 57）。

## 九、并发说明（与用户原始指令的唯一偏差）

用户要求「先分 25 个 Agent 并行通读，再分 50 个 Agent 并行修改」。
实测本机对**直接子 Agent 的并发有硬上限 4**，
且嵌套委派经实测不产生并行（详见 `phase1-progress-report.md` 第一节）。
因此实际执行是：**保持 25/50 的分组结构，用 4 槽滚动跑完全部组**——
分组、提示词、交付物口径与并行方案完全一致，只是同���运行的 Agent 数为 4 而非 25/50。
