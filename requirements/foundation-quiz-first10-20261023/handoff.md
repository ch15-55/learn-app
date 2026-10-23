# 2.0.23 / 66 交接（固化题稿防回归 + 首批 10 份考研基础缺卷，2026-10-23）

分支 `task/foundation-quiz-first10`。本轮承接 2.0.22 周末课闭环轮（基线 `634dcd5`），做两件事：

1. **先修工具**：报告输出隔离（`tools/rebuild_assets.py`）+ 答案/审校一致性闸门（`tools/check_quiz_review_consistency.py`），
   把「上一轮查出的答案键与审校说明冲突」变成**可复跑、能拒绝、能防回归**的检查，而不是只写在交接里。
2. **再出题**：按**固定日期、同一快照、相同范围**复算缺卷，选出首批 10 个考研基础缺卷单元，
   逐题出题（10 份 × 5 题 = **50 题**），接入运行时资产并走正常学习入口验证绑定，
   满足门禁后发布 **2.0.23 / versionCode 66**。

---

## 1. 一句话结论

工具侧两个新能力都带**正例与反例**自测并实跑通过；题稿侧 50 题的答案由**独立程序复算**（不看答案键、先算出正确解再按下标比对），
**50/50 一致**；资产接入前后**只增 50 题、已有题改动 0**；正常入口对 10 个单元**逐个领到 5 题**；
同包覆盖升级设备验收 19 份套件全绿后，**2.0.23 / 66 已正式发布**。

**材料不足的单元没有凑数**：英语两条基础线（依赖用户尚未提供的真实词表/篇目）与「第 N 讲」类泛化小节**不出题**，
因此本轮不是 10/10 全科目覆盖，而是**10 个可核实单元**（数学预备知识 8 个 + 408 两支 2 个）。

---

## 2. 开工基线核对（实查，不是抄上一轮）

| 项 | 交接声明 | 本轮实查 | 结论 |
|---|---|---|---|
| 分支 / HEAD | `task/weekend-course-closure` / `634dcd5` | 一致 | ✅ |
| origin | `https://github.com/ch15-55/learn-app.git` | 一致 | ✅ |
| 正式包 `dist/YanXu.apk` | 2.0.22/65，`6ac124ec…` | `6ac124ecc1a915a000ea356c97a72016ce33f2f4c9f9b9e2beeeb39ea2d04d28`，20,562,084 字节 | ✅ 开工时未被改动 |
| 工作区 | — | 只有**其他线**的未跟踪文件（`requirements/ai-ui-comfort/`、`comprehensive-review-20261022/`、`project-audit-20261023/`、`prompt-after-release-2.0.22-20261023/`、`prompt-review-release-2.0.22-20261023/`） | ✅ 全程未动 |
| `dist/manifest.json` 结构 | 交接写「有 `release` 块」 | **没有 `release` 块**，版本字段在顶层（`version`/`versionCode`/`bytes`/`sha256`），`history` 条目用 `version` 键 | ⚠️ 笔误，非缺陷 |

### 2.1 缺卷口径复算（固定日期、同一快照、相同范围）

口径取 `QuizVolumeCoverageTest` 的基础单元口径，快照文件 `app/build/quiz-volume-coverage-20261023/gap.json`（`from = 2026-10-22`）。
补卷前后用**同一个脚本**、**同一份快照**复算，结果写在 `build/foundation-quiz-10-20261023/gap-recompute-before.json` 与 `gap-recompute-after.json`：

| 口径 | 补卷前 | 补卷后 | 差 |
|---|---|---|---|
| 全部基础单元 | 306 | 306 | 0 |
| ├ 有卷 | 153 | **163** | +10 |
| └ 缺卷 | 153 | **143** | −10 |
| 当前已排基础单元 | 293 | 293 | 0 |
| ├ 有卷 | 146 | **156** | +10 |
| └ 缺卷 | 147 | **137** | −10 |

「全部」与「已排」两套口径**分列**，不混算：已排 293 是真正会出现在计划里的基础单元；投影全部 306 还包含
6 个「已排范围外且仍缺卷」的单元，本轮**没有**动它们。

按科目分列的缺卷（补卷前 → 补卷后）：math 70 → **62**、co 14 → **13**、net 19 → **18**；
ds 9、os 4、english-vocabulary 7、english-reading 4、linear 10、probability 10 未变。

已有卷的范围合法性逐份核对：补卷前 443 份 **非法 0**，补卷后 453 份 **非法 0**。

### 2.2 查清旧账「155」的来源（不照抄冲突的汇总）

上一轮交接与 `VERSIONING.md` 写的基础缺卷数是 **155**，本轮复算是 **153**。差 2 不是改善，是**口径差**：

`tools/verify_schedule_balance.py` 的 `foundationUnits` 用「含 `#` 且不含 `#r2/#keep`」粗过滤，
实测该列表 308 条，比本快照的基础口径**多出 2 条 `weekend:<日期>#0` 拓展课父节点**
（`weekend:2026-10-31#0`、`weekend:2026-11-14#0`）。这两个是拓展课父节点，不是考研基础单元。
本轮**不**改那个工具的口径，只在交接里把差说清楚；两轮数字各自成立，不能相减说「少了 2」。

### 2.3 顺手纠正的一处 README 陈述

`README.md` 原来写「这六门课**还没有五题卷**，界面按缺卷显示」——这句在 **2.0.22 发布时就没跟着改**，
与事实矛盾（周末六门拓展课自 2.0.22 起已有 37 个单元 / 185 题的五题卷，资产里实测 `weekend` 卷 **37** 份）。
本轮把 README 一起改成当前真实状态。

---

## 3. 工具修复一：报告输出隔离（`tools/rebuild_assets.py`）

**问题**：上一轮 `tools/rebuild_assets.py` 把差异报告写到**固定路径**，重跑会**静默覆盖**上一轮的报告；
还允许把报告写到**仓库外**。旧轮报告 `build/center-final-20261022/asset-rebuild-report.json` 因此存在被覆盖的风险。

**改法**（提交 `eaf2f38`）：

| 能力 | 实现 |
|---|---|
| 显式指定 | `--report-dir <目录>` |
| 默认落点 | `build/asset-rebuild/run-<时间戳>-<pid>/`；**同一秒**重跑自动加序号（`…-1` → `…-1-2`），不覆盖前一次 |
| 拒绝覆盖 | 报告文件已存在 → `ReportPathError`，不写 |
| 拒绝仓库外 | 目录必须解析在仓库 `build/` 内 |
| 拒绝 `build/` 本身 | 报错提示另指定一个批次目录 |
| 拒绝非目录 | 目标已存在但是文件 → 报错 |
| 失败时机 | 路径**在跑生成器之前**校验；非法路径在任何写入前就失败 |

**正反自测**（`python tools/rebuild_assets.py --self-test`，10 组）：

| 类别 | 组数 | 结果 |
|---|---|---|
| 正例 | 指定 `build/` 内新目录能写出报告 | ✅ |
| 正例 | 未指定时同秒重跑得到独立目录 | ✅ `run-selftest-20552-1` → `run-selftest-20552-1-2` |
| 反例 | 目录里已有报告 → 拒绝覆盖 | ✅ 被拒 |
| 反例 | dry-run 后用同一目录写 → 被拒 | ✅ 被拒 |
| 反例 | 相对路径指到仓库外 | ✅ 被拒 |
| 反例 | 绝对仓库外路径（系统临时目录） | ✅ 被拒 |
| 反例 | 目录就是 `build/` 本身 | ✅ 被拒 |
| 反例 | 目录已存在但是个文件 | ✅ 被拒 |

**反例未被拒绝数：0**。另外自测会核对**旧轮哨兵 SHA 前后一致**（`是`），本轮开工时记下的
`build/center-final-20261022/asset-rebuild-report.json` SHA
`cacd46b87c4140f536134d0003a57c5198148438798100752de0e6c2517ffab1` **全程未被改动**。
（说明：该旧报告本身的历史内容本轮**没有**恢复或重算，只是**没有被再次覆盖**。）

真实 dry-run（`--report-dir build/foundation-quiz-10-20261023/asset-dry-run-1`）：**443 卷 / 2215 题，差异 0 / 0 / 0**。

---

## 4. 工具新增：答案/审校一致性闸门（`tools/check_quiz_review_consistency.py`）

上一轮查实了 7 处答案键错误 + 18 处审校说明（`check`）与答案不一致，但**没有任何工具能防回归**。
本轮新增这道闸门，提交 `c227766`。

### 4.1 判定的六组

| 组 | 判什么 | 覆盖 |
|---|---|---|
| G1 | 答案键合法（下标在选项范围内、无重复、非空） | 周末内容源 185 题 |
| G2 | `check` 里的「答案 [i,j]」声明与 `answers` **逐字一致** | 185 题 |
| G3 | 单元 `reviewedContentHash` 审校指纹与现文一致（改了正文没重审就报过期） | 37 单元 |
| G4 | 三件套 `questions.json` 与内容源逐字一致（渲染没跟上就报差异） | 185 题 |
| G5 | 运行时资产与内容源一致 | 185 题 |
| G6 | **全部已跟踪源稿**的答案键合法性 | `git ls-files drafts/task-quizzes` |

G6 的范围从周末内容源扩到**全部已跟踪源稿**，所以本轮新增的 10 份新稿也进闸门。

### 4.2 这道闸门**不能**做什么（写明边界）

- **不**用 `answers` 去生成 `check`，也**不**反过来复制；两边是**独立来源**，闸门只判「字面相等」。
- **不**判学科正确性。外部学科事实不能靠正则「证明」——那只能靠逐题推导（本轮见 §6.2）。
- G3 只判「指纹是否过期」，**不**判「审校结论对不对」。

### 4.3 自测（`--self-test`，受控夹具）

正例 2（正常单选 / 正常多选）放行；反例 **9 条逐条被拒**：

答案与 `check` 不符、漏选、声明多选、**无可解析声明**、`check` 为空字符串、声明下标越界、声明里有重复下标、
`answers` 下标越界、`answers` 有重复下标；另加 G3 指纹过期、G4 三件套答案陈旧。

输出末行：**「自测全部通过：正例放行，反例逐条被拒」**。

### 4.4 用**上一轮真实冲突**做端到端夹具

只测人造夹具不足以证明闸门抓得住真问题。`build/foundation-quiz-10-20261023/count_answer_fixes.py fixture`
把提交 `339b492` 之前的 **7 处答案键**与 **18 处 `check` 文本**还原到 `build/…/fixture-content/` 的**副本**里
（正式题稿**未被污染**），跑闸门：G2 抓到 **9 处**冲突、G3 报 **9 个**单元指纹过期，退出码 0。

### 4.5 存量回归与审校指纹登记

- 存量周末 37 单元 / 185 题：G1–G5 **已读 185 / 失败 0 / 未覆盖 0**；
  G6 首次覆盖 443 稿 / 2215 题 **0 失败**；资产写入后 G6 为 **453 稿 / 2265 题 / 0 失败**。
  （复跑输出留证：`build/foundation-quiz-10-20261023/gate-final-run.txt`）
- 审校指纹登记在**内容源**（`reviewedContentHash` + `reviewedContentHashNote`，每单元 2 行，共 74 行新增、0 删除）。
  登记前先用 `git log c01bd39..HEAD -- drafts/task-quizzes/_weekend_content/` 为空，核实内容源自出包提交起未改动。
- 指纹**不**写进渲染出的三件套：渲染器只读已知字段，加字段不改变产物，避免扰动已复核的 37 份卷。

---

## 5. 明细统计纠正上一轮的汇总

上一轮不同文件里的汇总数字互相冲突（VERSIONING/提交说明写「5 处」，handoff §3.1 表 6 行）。
本轮按 `git show 339b492` 的**逐条明细**统一去重分类重算，脚本 `build/foundation-quiz-10-20261023/count_answer_fixes.py count`：

| 类别 | 上一轮实改条数 | 说明 |
|---|---|---|
| 答案键 | **7 处** | 不是 5 处，也不是 6 行 |
| `check` 文本 | **18 处** | = 答案声明对齐 16（7 处伴随答案键改动 + 9 处纯声明对齐）+ 措辞/算式订正 2 |
| 教学正文 | **3 处** | `freertos#1`、`mcu#0`、`stm32#2` |

**7 处答案键逐条**：`freertos#4 q3 [1]→[0]`、`freertos#6 q2 [3]→[0]`、`freertos#6 q3 [1]→[0]`、
`mcu#0 q1 [0,2]→[0,1,2]`、`mcu#0 q3 [1,3]→[0,1,3]`、`mcu#0 q5 [0,3]→[0,2,3]`、`mcu#5 q1 [0,3]→[0,2,3]`。

**2 处纯措辞/算式订正**（答案键没动）：`compiler#2 q1` 左递归表述（E 与 T 都左递归、F 不是）、
`mcu#1 q2` 位运算算式订正 `0x31` → `0x11`（`(0x30 & ~0x31) | 0x01 | (1 << 4) = 0x11`）。

逐条明细留证：`build/foundation-quiz-10-20261023/answer-fixes-detail.txt`。

---

## 6. 选题与出题

### 6.1 10 个单元是怎么选的（不凑科目、不跳前置）

`build/foundation-quiz-10-20261023/select_candidates.py` 在**同一快照、同一范围**下筛。

**选题时**（补卷前，已排基础缺卷 147 条）：排除 **72** 条 → 可用 **75** 个 → 按 `taskDate` **严格最早**取前 10。
**补卷后复跑**（已排基础缺卷 137 条）：排除同样是 **72** 条 → 可用 **65** 个；
本轮取走的就是那 10 个最早的，剩下的最靠前是 `math-006#0#1`（2026-10-28）、`cs-097#0#1`（2026-10-29）。

排除的 72 条按原因归类（脚本实际输出）：

| 原因 | 条数 |
|---|---|
| 小节名泛化（「第 N 讲」），锁不到具体考点 | **61** |
| 依赖用户尚未提供的真实词表/篇目（`english-vocabulary` / `english-reading`） | **11** |

因此 linear / probability / ds / os 的最早可核实单元排在 2026-10-30 之后，**不在首批**。
这是「按真实排程顺序补卷」的结果，不是遗漏。

**10 个单元的完整身份**（日期/分钟/章节/书目全部取自投影 `customSource`，不手写）：

| # | 单元 | taskId | 目录 | 日期 | 分钟 | 章节 | 书目 | 题数 | 指纹 |
|---|---|---|---|---|---|---|---|---|---|
| 1 | `math-001#0` | `h6:math-001#0` | `h6-2026-10-22-math-001-s0` | 2026-10-22 | 63 | 数学预备知识 → 实数、区间与绝对值 | 张宇《基础30讲·高等数学分册》配套《零基础通关讲义》 | 5 | `ce70d4d1e6bf` |
| 2 | `math-001#0#1` | `h6:math-001#0#1` | `h6-2026-10-22-math-001-0-1` | 2026-10-22 | 63 | 同上 | 同上 | 5 | `903a4250f2f1` |
| 3 | `math-001#0#2` | `h6:math-001#0#2` | `h6-2026-10-23-math-001-0-2` | 2026-10-23 | 63 | 同上 | 同上 | 5 | `6557dd9bb5f6` |
| 4 | `math-002#0` | `h6:math-002#0` | `h6-2026-10-23-math-002-s0` | 2026-10-23 | 79 | 数学预备知识 → 代数与分式运算 | 同上 | 5 | `6536d3d1bbf2` |
| 5 | `math-002#0#1` | `h6:math-002#0#1` | `h6-2026-10-23-math-002-0-1` | 2026-10-23 | 78 | 同上 | 同上 | 5 | `2a32680c11be` |
| 6 | `math-003#0#1` | `h6:math-003#0#1` | `h6-2026-10-23-math-003-0-1` | 2026-10-23 | 66 | 数学预备知识 → 函数与图像 | 同上 | 5 | `950d2fc22c77` |
| 7 | `math-004#0#1` | `h6:math-004#0#1` | `h6-2026-10-26-math-004-0-1` | 2026-10-26 | 78 | 数学预备知识 → 指数与对数 | 同上 | 5 | `a8fd58b26513` |
| 8 | `math-005#0#1` | `h6:math-005#0#1` | `h6-2026-10-26-math-005-0-1` | 2026-10-26 | 78 | 数学预备知识 → 三角函数与恒等变换 | 同上 | 5 | `bc3a79b30a6b` |
| 9 | `cs-097#0` | `h6:cs-097#0` | `h6-2026-10-27-cs-097-s0` | 2026-10-27 | 55 | 计算机组成原理 → 1.2 系统层次结构 | 王道《2027年计算机组成原理考研复习指导》 | 5 | `6b327a313f6a` |
| 10 | `cs-118#0` | `h6:cs-118#0` | `h6-2026-10-27-cs-118-s0` | 2026-10-27 | 65 | 计算机网络 → 1.1 计算机网络概述 | 王道《2027年计算机网络考研复习指导》 | 5 | `672a802154a6` |

**合计 10 份 / 50 题**（`build/foundation-quiz-10-20261023/show_batch_identity.py` 逐份读盘复核）。

**`math-001#0` / `#0#1` / `#0#2` 三份都出**：它们是同一小节的三个不同任务步骤，各自需要独立五题卷，
且步骤范围不同（第 1/3 步只读定义、第 2/3 步做例题习题、第 3/3 步做 9 题并逐项解释），所以题目**按步分设计**，不是同一套题换皮。

**`cs-097#0` 只考层次结构**，不提前考 CPI/时钟/性能（属 `cs-097#1`，已有稿）；
**`cs-118#0` 只考 1.1 概述的时延与分组交换**，不提前考分层协议（属 `cs-118#1`）。

### 6.2 独立正确性证据（不看答案键）

`build/foundation-quiz-10-20261023/recompute_new_questions.py` **不读题稿里的答案键**：
先用程序独立算出每题正确解，再按下标与题稿比对。结果：**已跑 50 题，不一致 0 题**，
输出逐题 `复算 [x] == 题稿 [x]`（留证 `recompute-report.txt`）。

`build/foundation-quiz-10-20261023/quality_check.py` 质量闸门首轮**抓到 12 处真实问题**
（选项长度比超 1.6 共 6 处、解析未引用正确项共 6 处），经 `patch_quality.py`（13 条）与
`patch_quality2.py`（2 条）修正后复跑：**问题 0 条**（留证 `quality-report.txt`）。

`build/foundation-quiz-10-20261023/verify_manuscripts.py` 核对**磁盘三件套 / 题库 / 真实投影**三者一致：**问题 0 条**。

### 6.3 未核实的教材信息一律不写进题面

- 10 份 manifest 的 `book.pageNumbers` **全部为 `null`**，`book.verified` 全部为 `false`。
- 习题题号、教材版次、章节划分**未核实**，题面与解析**一律不引用页码或题号**。
- `cs-118#0` 的小节名里带「讲解p1–8，习题p9起」，这是**课程目录里的计划文字**，
  本轮在 `unverifiedFacts` 与 `review.md` 里**明确标注页码未核实**，题面不引用。
- 10 份源稿都是**自编题稿**，不冒充教材原题或历年真题。

### 6.4 审校指纹与旧稿不可比（查清了原因，不装作算错）

`build/foundation-quiz-10-20261023/verify_fingerprint.py` 反算 **145 份既有源稿**指纹：**0 复现、145 不一致**。

原因查清：`scope.fingerprint` 是写稿时按**当时那次投影**的 `customSource` 算的，
其日期/时长此后**已变**（例如 `cs-097#1` 由 26 分钟 / 2026-10-26 变为 55 分钟 / 2026-10-29），
所以旧值**本来就不可复现**——这是事实，不是算法错。

本轮按既有协议 `sha256(taskId + "\n" + 投影 customSource 全文)[:12]` 计算，并在 `fingerprintNote` 里写明
与旧稿不可比的原因。运行时 `HorizonQuizCatalog.match` 只按 unitId/nodeId/kind/taskId 匹配，**不读** `sourceFingerprint`，
所以该字段**不影响绑定**（§8 实测证实）。

`TaskScopes.roundOf` 只把「提高/真题/模考」判为二轮，`基础续` 一律归入「基础」，
所以本轮新稿 `taskKind` 一律登记「基础」。

---

## 7. 接入运行时资产

`tools/rebuild_assets.py` 的期望值同步上调并**写明来源**：
`EXAM_H6_PAPERS` 381 → **391**、`EXAM_H6_QUESTIONS` 1905 → **1955**（= 391 × 5，本轮新增 10 单元 × 5 题）。

**先 dry-run 再写入**，顺序不能反：

| 步骤 | 结果 |
|---|---|
| `git add` 新增源稿（`build_horizon_quizzes.py` 用 `git ls-files` 取已跟踪源稿，**没先 add 就取不到**） | 10 个目录入库 |
| dry-run（`asset-dry-run-2`） | `papers=453`；task 150 节点 / 1500 题；`only-in-committed=0`、`only-in-regenerated=50`、**`changed=0`** |
| 正式写入（`asset-write`） | `horizon_task_quizzes.json` **453 卷 / 2265 题**（h6 428 卷 / 2140 题，r6 25 卷 / 125 题）；`task_quizzes.json` 150 节点 / 1500 题 |

**已有题改动 0**：写入报告 `build/foundation-quiz-10-20261023/asset-write/asset-rebuild-report.json` 里
`horizon.changed = []`、`onlyInCommitted = []`，只有 50 条 `onlyInRegenerated`（全是本轮新题 id）。
`task_quizzes.json` 的 `changed = []`。

---

## 8. 正常入口绑定核对（不是只看资产里有卷）

新增用例 `QuizVolumeCoverageTest.firstBatchTenUnitsBindThroughTheNormalMatchPath`
走**真实三步**：投影 → `TaskScopes.of` → `catalog.match`。实跑输出：

```
[绑定] math-001#0   → h6:math-001#0（基础，5 题）
[绑定] math-001#0#1 → h6:math-001#0#1（基础，5 题）
[绑定] math-001#0#2 → h6:math-001#0#2（基础，5 题）
[绑定] math-002#0   → h6:math-002#0（基础，5 题）
[绑定] math-002#0#1 → h6:math-002#0#1（基础，5 题）
[绑定] math-003#0#1 → h6:math-003#0#1（基础，5 题）
[绑定] math-004#0#1 → h6:math-004#0#1（基础，5 题）
[绑定] math-005#0#1 → h6:math-005#0#1（基础，5 题）
[绑定] cs-097#0    → h6:cs-097#0（基础，5 题）
[绑定] cs-118#0    → h6:cs-118#0（基础，5 题）
[绑定] 虚构身份 math-999#0 被拒绝
```

**10/10 逐个领到 5 题**，虚构身份被拒。资产侧一致性：`资产卷数=453，unitId 为空=0，非五题=0，重复 unitId=0`。

---

## 9. 测试结果（本轮实跑，按原始输出重算）

### 9.1 JVM

`gradlew :app:testDebugUnitTest :app:lintDebug -Pyanxu.buildRoot=build/foundation-quiz-10-20261023 --rerun` 成功。
按 **96 份 JUnit XML** 重算：**96 个测试类 / 730 例 / 失败 0 / 错误 0 / 跳过 0**（上一轮 728 例，本轮 +2 来自新增的两个 `QuizVolumeCoverageTest` 用例）。

### 9.2 lint

按 `lint-results-debug.xml` 的 `severity` 字段重算：**error 0 / warning 49 / hint 2**（合计 51 条）。
按问题类型：`UseKtx` 19、`ApplySharedPref` 14、`GradleDependency` 12、`AndroidGradlePluginVersion` 2、
`ConfigurationScreenWidthHeight` 2、`AutoboxingStateCreation` 2。
（本仓库 lint 的 severity 取值是 `Error`/`Warning`/**`Hint`**，不是 `Information`；本轮据此修正了收口工具的读数。）

### 9.3 改写了一个因补卷而失效的既有用例

`TaskScopeQuizTest.newSectionRejectsTheOldPaper` 原先依赖「某节有卷、另一节没卷」这个前提；
本轮给 `cs-118#0` 补卷后该前提消失，用例失败（`expected null, but was: HorizonQuizPaper(... cs-118#0 ...)`）。

提交 `93a61c5` **改写**该用例：不再依赖会被合法补卷消灭的前提，改为直接断言身份不变量——
`cs-118#0` 只领 `cs-118#0`、`cs-118#1` 只领 `cs-118#1`、`assessmentId` 必须随节变化，
另加步长维度不借卷断言。**保留并加强**原测试意图，不降低覆盖。复跑 9 例 / 0 失败。

### 9.4 设备验收（Android 13 / API 33 / `emulator-5782`，AVD `yanxu-center-final-20261022`）

流程（`build/foundation-quiz-10-20261023/run-device-acceptance-223.ps1`，与 2.0.22 那轮同一条既定做法，只换起点终点）：

1. 装**已发布的 2.0.22 正式包**（SHA `6ac124ec…`）与它自带的测试包，跑 `Upgrade220SeedTest` 播种夹具（`seed ok=True`）；
2. 启动 2.0.22 让它自己写记录，`force-stop`；
3. **`adb install -r`（不带 `-d`）覆盖升级**到本轮候选包（`install candidate: Success`）；
4. 核对装机 `base.apk` 摘要与 `firstInstallTime`；
5. 启动候选包（迁移在 `initialize()` 里跑），装候选测试包；
6. 跑 `Upgrade223VerifyTest` 与全部设备套件。

**结果：19 份套件、50 例，失败 0。**
套件数与用例数都从每份 instrumentation 原始输出里的 `OK (N tests)` **逐份读出来重算**，不是抄上一轮的数。

| 核对项 | 结果 |
|---|---|
| 装机 base.apk 摘要 | `ee30cacd…8bf62`，**与候选包逐字一致** |
| `firstInstallTime` | 升级前后都是 `2026-10-22 10:37:54` → **没有 uninstall、没有 pm clear** |
| 升级读回 `Upgrade223VerifyTest` | 绿：升级前的已完成任务与完成态、手工记录、成绩 88、书签、草稿、照片解码、PDF 1 页、周末六门课父节点 6 个全部读回，**既有记录未被迁移改动** |
| 本批 10 份卷在**装机资产**里 | 可用：5 题、kind=基础、`taskId = h6:<单元>`、`coversCurrent=true`、答案下标合法 |

套件清单（逐份原始输出在 `dist/validation/2.0.23/`）：

```
Upgrade223VerifyTest(1)                 WeekendCourseQuizClosureDeviceTest(5)
WeekendEnvironmentDeviceTest(4)        WeekendCoursesDeviceTest(4)
WeekendCoursesUiDeviceTest(1)          WeekendUpgradeDeviceTest(2)
DailyUseCompletionDeviceTest(4)        DailyUseRestoreRotationDeviceTest(1)
DailyUseTimerServiceDeviceTest(3)      DailyUseRestoreZipDeviceTest(4)
BookEntryDeviceTest(2)                 NavigationTest(1)
RestoreFailureUiDeviceTest(2)          QuizRetryClosureTest(9)
TaskQuizDeviceTest(1)                  ExamFocusDeviceTest(3)
QuizRetryUiDeviceTest@full/@seed/@read(1+1+1)
```

---

## 10. 发布身份与 Git

### 10.1 正式包

| 项 | 值 |
|---|---|
| 版本 | 2.0.23 / versionCode 66 |
| SHA-256 | `ee30cacd563c1073c13d28890129e58c54820db64e7bcbd35ba575947d38bf62` |
| 字节数 | 20,578,569 |
| 来源提交 | `10b86ada43def795f48fa969e93496d9197473d4` |
| release 输入指纹（**出包输入**，出包提交与 HEAD 一致） | `71f7757bc1b661b87ec4e0e97ab585d27a8c343803ccc00d965b597c3fdbc047`（214 个文件） |
| unit 输入指纹（HEAD） | `bbd545a3cabc97731745e77f3af2b236635a3ea2edb96823bb0f92077383f14a`（97 个文件） |
| device 输入指纹（HEAD，**实跑的那份测试包**） | `2d125deaf93661ee7f257052f3c1771544851235c4be72d4846caffed0611c7f`（93 个文件） |
| 构建 | JDK 17.0.20.101-hotspot；`gradlew :app:assembleRelease :app:assembleReleaseAndroidTest -Pyanxu.buildRoot=build/foundation-quiz-10-20261023 -PyanxuTestBuildType=release` |

`release_input_hash.py --verify-commit 10b86ada` → **checked 214 / mismatchCount 0**，
`--from-git` 时 `dirtyProductCount = 0`（构建时产品文件相对提交**无未提交改动**）。
后续两次**只改测试**的提交后，`--verify-commit HEAD` 仍 **checked 214 / mismatch 0**。

**三组指纹在出包提交与 HEAD 之间的差异要说清楚**（`--from-git --commit <sha>` 逐组对比）：

| 组 | 出包提交 `10b86ada` | HEAD（`e6c1052`） | 差的原因 |
|---|---|---|---|
| release | 214 / `71f7757b…` | 214 / `71f7757b…` | **完全一致** —— 这就是 App APK 的构建输入 |
| unit | 97 / `1d4a3f97…` | 97 / `bbd545a3…` | `93a61c5` 改写了 `TaskScopeQuizTest`（JVM 测试，不进 APK） |
| device | 92 / `4c92aea5…` | 93 / `2d125dea…` | `e6c1052` 新增 `Upgrade223VerifyTest.kt`（androidTest 源码） |

device 组多出的那 1 个文件不是问题：**候选测试包在 `e6c1052` 之后重出过一次**，
装机跑的测试包确实含 `Upgrade223VerifyTest`（设备上 `Upgrade223VerifyTest` 套件实跑为绿可证），
所以 `dist/manifest.json` 的 `sourceInputs` 记的是 **HEAD 这组**（93 文件），与实际跑过的测试包一致。
（`tools/release_input_hash.py --commit X` **不带** `--from-git` 时算的是**工作区文件**，
只有 `--from-git --commit X` 才是**提交态**；本轮一开始用错了参数，已按提交态重算。）

`dist/YanXu.apk` 与别名 `dist/YanXu-debug.apk` **同字节**；
`dist/manifest.json` 已更新为 2.0.23 / 66，`previousRelease` 记的是 2.0.22 / 65 的真实 SHA `6ac124ec…`，
`history` 追加了 2.0.22 条目；`dist/validation/2.0.23/` 存了包身份、签名、输入指纹、96 份 JUnit XML 与 19 份设备原始输出。

`VERSIONING.md` 与 `README.md` 已改成 2.0.23 / 66 的真实状态。

### 10.2 Git

分支 `task/foundation-quiz-first10`（中心合并线之外的普通任务分支，**没有**推 main）。

| 提交 | 内容 |
|---|---|
| `eaf2f38` | tools: rebuild_assets 差异报告输出隔离，非法路径写入前失败，拒绝覆盖旧轮报告 |
| `c227766` | tools(题稿闸门): check 声明答案/答案键合法/审校指纹/三件套与资产一致；37 单元登记审校内容指纹 |
| `b039836` | feat(题库): 补首批 10 份考研基础缺卷（50 题），资产 443→453 卷 / 2215→2265 题，已有题改动 0 |
| `5d72c8e` | test(题库): 新增 scope 入参导出与首批 10 单元正常入口绑定核对用例 |
| `10b86ad` | release(2.0.23): 升版 2.0.23 / versionCode 66（50 题进入运行时资产）—— **这一版就是出包的来源提交** |
| `93a61c5` | test(题库): 补卷后 cs-118 夹具前提失效，改为直接断言不跨节借卷这条不变量 |
| `e6c1052` | test(设备): 新增 2.0.22→2.0.23 覆盖升级读回用例，含本批 10 份卷在装机资产里的可用性核对 |
| `1106024` | tools(发行): 新增 2.0.23 收口工具，按实测产物写 `dist/manifest.json` |
| `6bb3583` | release(2.0.23): 发行清单与验证证据切到 2.0.23 / versionCode 66 |
| `148e79f` | docs(2.0.23): VERSIONING/README 切到 2.0.23/66，补交接、欠账与 2.0.20 历史归档 |

> `1106024` / `6bb3583` / `148e79f` 只动 `tools/`、`dist/`、`requirements/` 与根文档，
> **release 输入指纹（214 个文件）未变**（`--verify-commit HEAD` → checked 214 / mismatchCount 0），
> 出包来源提交仍是 `10b86ad`。

推送结果与分支头 SHA 见 §10.3。

### 10.3 推送

推送结果：`git push origin task/foundation-quiz-first10` → **`[new branch] task/foundation-quiz-first10 -> task/foundation-quiz-first10`** 成功；
推送后 `git rev-parse HEAD` 与 `git ls-remote origin refs/heads/task/foundation-quiz-first10` **逐字一致**。

**分支头以 `git ls-remote origin refs/heads/task/foundation-quiz-first10` 为准**，
每次推送后都用 `git rev-parse HEAD` 与它逐字比对，一致才算 GitHub 备份完成。

本文件这一句是在最后一次提交里补进去的，所以它本身**不写死分支头的 SHA**（否则会自我指涉）；
要看当前分支头，请直接跑上面那条 `git ls-remote`。

提交前每批都跑了 `git diff --cached --check`、`python tools/check_repository_hygiene.py`
与 `python tools/git_backup_check.py`。

**没有动别人的东西**：工作区里 `requirements/ai-ui-comfort/`、`requirements/comprehensive-review-20261022/`、
`requirements/project-audit-20261023/`、`requirements/prompt-after-release-2.0.22-20261023/`、
`requirements/prompt-review-release-2.0.22-20261023/` 这些**其他线的未跟踪文件全程未改、未删、未提交**；
没有 reset / clean / 强推；没有建副本或 worktree；构建输出只在仓库内的 `build/foundation-quiz-10-20261023/`。

---

## 11. 未验 / 未做（不写「全部通过」）

| 项 | 状态 |
|---|---|
| 真机 | **未验**（只在 Android 13 模拟器上跑） |
| Android 16 runtime | **未验** |
| TalkBack | **未验** |
| 实际学习速度 | **未验**（题目估算用时 6.0–8.0 分钟/份，是估计值不是实测） |
| 连续七天观察 | **未验** |
| 真实模型调用 | **没有调用**（本轮只改题库与工具，没有生成请求；账单未读取，费用未知，**不写 0 元**） |
| 真实板卡实验 | **没有做** |
| 教材版次 / 页码 / 习题题号 | **未核实**，题面与解析一律不引用（`pageNumbers` 全为 `null`） |
| 英语两条基础线缺卷 | **本轮未出题**（依赖用户尚未提供的真实词表/篇目） |
| 61 个「第 N 讲」泛化小节 | **不出题**（锁不到具体考点） |
| linear / probability / ds / os | **不在首批**（按 `taskDate` 严格最早排序，它们的最早可核实单元排在 2026-10-30 之后） |

「全部通过」只覆盖本轮**实跑**的范围：50 题的程序独立复算、96 类 730 例 JVM 用例、lint、
19 份设备套件 50 例、覆盖升级读回、资产差异核对、正常入口 10/10 绑定。

### 11.1 本轮自己留下的欠账

- `build/asset-rebuild/` 下有 2 个早期失败自测产生的目录（`run-20261023-101010-1`、`run-20261023-101010-1-2`）。
  它们在 gitignored 的 `build/` 内，**不影响交付**；删除命令被安全策略拒绝，**未清理**，如实登记在此。
- 旧轮报告 `build/center-final-20261022/asset-rebuild-report.json` 本轮**未被覆盖**，但其**历史内容没有恢复或重算**。

---

## 12. 接手第一步

1. 读 `VERSIONING.md`「当前状态」与本文件 §2 的基线核对；
2. 跑 `python tools/check_quiz_review_consistency.py` 与 `python tools/check_quiz_review_consistency.py --self-test`，
   确认 G1–G6 仍 0 失败（新增题稿时这一步是硬门槛）；
3. 补卷时**先** `python build/foundation-quiz-10-20261023/select_candidates.py` 看下一个可核实的缺卷单元，
   **再** `python tools/rebuild_assets.py --report-dir build/<批次>/asset-dry-run`（**dry-run 先于 `--write`**），
   确认 `changed = 0` 才写入；
4. 出题后跑 `recompute_new_questions.py`（不看答案键的独立复算）与 `quality_check.py`；
5. 版本、发行清单与 Git 按 `GIT_WORKFLOW.md` 与 `VERSIONING.md` 常驻规则走。
