# 交接（handoff.md）

## 2026-10-22 phase2-rewrite-25 第 2/2 片（agent: phase2-worker-25p2）

- 交付：源稿 6 份 / 题目 35 道（重写 30 / 保留 5 / 微修 0）；台账 
equirements/medium-plus-2026-10-21/ledger/phase2-rewrite-25.part-2.json。
- 自检：自写脚本 uild/p2r25/check.py 读 35 / 期望 35 / 漏 0（字段齐全、optionTruthAfter 文本逐字一致、verdict 集合 == answers、afterHash == 磁盘现文、保留题前后哈希相同、manifest 难度下限与总用时一致）；反例脚本 uild/p2r25/neg.py 四种人为破坏均被抓出。官方 	ools/check_phase2_content.py phase2-rewrite-25 通过；官方 	ools/check_phase2_ledger.py phase2-rewrite-25 --ledger=...part-2.json 对本片 35 题无报错（只报 part-1 的 5 份源稿缺失，属分工正常）。
- **并发写入冲突（需中心裁决）**：本片 6 份源稿在本次会话期间被另一并发进程同时改写。实测时间线：h6-2027-01-06-cs-118-r2/questions.json 07:13:49 被改写、drafts/quiz-rework/english/english-139.json 07:18:11 被改写、h6-2026-10-30-cpp-069/questions.json 07:10:09 被改写。本片处置：cs-118-r2 保留对方 q1/q2/q3/q5（逐项复算后登记），只把与兄弟卷 w16-q4（同样 10 Mb/s、240 ms、管道装满）数值与设问完全重复的 q4 换成本会话的排队时延条件题；english-139 采纳对方 q1/q2/q3/a1/a4 改写（a2/a3/c1/c2/c3 逐字保留）；cpp-069 采纳对方五题（真编译验证通过）并仅重排选项顺序，使答案下标分散到 0/1/2/3。若中心发现另有 worker 登记了同一批源稿，请以磁盘现文为准合并，避免两套台账互相覆盖。
- 未做（按作业书边界）：未改 pp/ 与 pp/src/main/assets/（cpp-069 的活题已在 pp/src/main/assets/horizon_task_quizzes.json 中，需 App 线按本稿回写）；未执行任何 git 命令；临时脚本与快照只放 uild/p2r25/。

## 2026-10-22 phase2-rewrite-34 第 2/2 片（agent: phase2-worker-34p2）

- 交付：源稿 6 份 / 题目 35 道（重写 32 / 保留 0 / 微修 3）；台账
  requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-34.part-2.json（中心已于 08:47 合并入
  requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-34.json，官方
  tools/check_phase2_ledger.py phase2-rewrite-34 通过：11 份源稿 / 70 题，动作 重写 43 / 保留 0 / 微修 27）。
- 处置分布：cs-104-s0 微修 3（q2/q3/q5 解析重写）+ 重写 2（q1/q4 题干补条件）；net-keep-w24 五题全重写；
  english-vocab-keep-w4 五题全重写（并把自编词表由「词表 G」改名为「词表 H」，避开与 w47 同名不同内容）；
  english-137-r2 五题全重写；cpp-071 节点 10 题全重写；cpp-073-r2 五题全重写。
- 自检：build/p2r34/p2_selfcheck.py 读 35 / 期望 35 / 漏 0（长度泄答、难度下限、答案项数、位置指代、
  manifest 用时与核心目标覆盖、review.md 答案行、知识点稿四段解析与选项长度上限）；build/p2r34/p2_verify_ledger.py
  对台账正例 0 报错，反例三种人为破坏（改选项文本 / 改 verdict / 改 afterHash）均被抓出并打印条目；
  官方 tools/check_phase2_content.py phase2-rewrite-34 通过；官方 tools/check_quiz_rework.py 对 cpp-071 无报错
  （其余 C++ 节点的难度=1 报错为他人源稿，不在本片范围）；官方 tools/audit_h6_quizzes.py 全库报告 0 处题干重复、
  本片 5 份任务卷 0 处长度泄答（剩余 4 处属其他任务卷）。
- 复算与编译：net-keep-w24 的 8×10⁶/10⁷=0.8 s、5×10³/2×10⁸=25 µs、8×10⁶/10⁸+2×10⁶/2×10⁸=0.09 s、
  8×10⁶/10⁹+0.01=0.018 s、5×10⁶×0.02=1×10⁵ bit=12500 B 等用 Python Fraction 精确复算；
  cpp-071 与 cpp-073-r2 的 12 段 C++ 程序用 g++ (MinGW-W64 8.1.0) -std=c++17 -Wall -Wextra 真编译真运行核对
  （脚本 build/p2r34/cpp/check_all.cpp、check073.cpp、a3_ptr.cpp、c3_variants.cpp）。
- 口径更正一处：cpp-073-r2 的核心目标 G2 原写「s[size()] 属越界」，按 C++11 起标准它合法但返回结尾空字符，
  s.at(s.size()) 才抛 std::out_of_range；已在该稿 manifest 的 G2 与 q2 解析中更正并登记。
- 并发提示（需中心知悉）：本片临时目录 build/p2r34/ 与 part-1 工人的临时目录同名，其 selfcheck.py 在 08:21
  被对方覆盖过一次；本片已把自检脚本改名为 p2_selfcheck.py、p2_verify_ledger.py（p2_merge_ledger.py 用同一份
  merge_ledger.py），快照、脚本与分段台账元数据只放 build/p2r34/ 下。本片 6 份源稿在本次会话期间未被第二写入者改动
  （文件时间戳均为本会话），未发生并发覆盖。
- 未做（按作业书边界）：未改 app/ 与 app/src/main/assets/；未执行任何 git 命令；未创建项目副本；
  未改他人源稿与他人台账分片；临时产物只放 build/p2r34/。

## phase2-rewrite-35 第 2/2 片（phase2-worker-35p2）

- 交付：源稿 6 份 / 题目 35 道（重写 24 / 微修 8 / 保留 3）；台账
  requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-35.part-2.json（units 顺序与
  requirements/medium-plus-2026-10-21/shards/phase2-rewrite-35.part-2.json 一致）。
  官方 tools/check_phase2_ledger.py phase2-rewrite-35 读本分片 35 题、动作 重写 24 / 保留 3 / 微修 8；
  其报出的 5 条「缺源稿」属 part-1 分片的 5 份源稿，不在本片范围。
- 处置分布：cs-104-s1 五题全重写；net-keep-w25 微修 2 + 重写 3；english-vocab-keep-w5 五题全重写；
  english-138-s0 微修 3 + 重写 2；知识点稿 drafts/quiz-rework/cpp/cpp-072.json 重写 4 + 微修 3 + 保留 3
  （保留的 c1/c2/c3 逐字未改，beforeHash==afterHash）；cpp-074-s0 五题全重写。
- 口径更正两处：① 阶段一建议把 cpp-072-q3 的错误项改成「数组长度可以用 const int 变量指定」不成立
  （const int n = 5; 是常量表达式，此时 int a[n]; 合法），已在解析中写明判错关键在「运行期」；
  ② 阶段一建议 cpp-072-a3 加固为「运行时报错退出，可以依赖它的返回值」，采纳时只把该误解写进错因分析，
  解析仍按「未定义行为、不保证结果」表述，未把一次访问违例当确定结论。
- 自检：build/p2r35/work/check_shard.py 覆盖「读 35 / 期望 35 / 漏 0」「源稿 读 6 / 期望 6 / 漏 0」，
  字段齐全、选项逐字一致、答案集合、保留题哈希、afterHash 重算全部通过；反例（改选项文本 / 改 verdict /
  改 afterHash）三处均被抓出并打印条目；check_quotes.py 对两份改动源稿 0 处未逐字引用；
  官方 tools/check_quiz_rework.py 对 cpp-072 无 FAIL（其余 C++ 节点的难度=1 报错为他人源稿）；
  官方 tools/check_h6_difficulty_floor.py 对 cpp-074-s0 0 违规（难度分布 {2:4, 3:1}）；
  官方 tools/check_phase2_content.py 对本片 2 份改动源稿 0 problem。
- 复算与编译：g++ (MinGW-W64 8.1.0) -std=c++17 -Wall -Wextra 真编译真运行 12 段程序
  （build/p2r35/work/cpp/verify.log）：cpp-072 的 a[4]=0、步长 2 求和=7、五种逆序循环条件（n=5/6）、
  空指针解引用进程返回码 3221225477、sizeof 比值=30 5、三次逆序=4 5 6 7 1 2 3、原地去重=4 4、
  指向数组的指针=4 3；cpp-074-s0 的 x 与 *p 同显=7 7、读改写=13、q 复制 p 后=9 9。
  越界读取 a[5] 只记「编译通过（rc=0、无诊断）、本次运行偶然打印 0 属未定义行为的一次表现」，未当结论。
- 并发提示：本片临时目录 build/p2r35/ 与快照 build/p2r35/snap/ 仅本片使用；未改他人源稿与他人台账分片，
  未动中心台账 ledger/phase2-rewrite-35.json；未改 app/ 与 app/src/main/assets/；未执行任何 git 命令；
  未创建项目副本；临时产物只放 build/p2r35/。

- 合并状态补记（10:09 后）：中心已用 phase2-rewrite-35.part-1.json + phase2-rewrite-35.part-2.json 合并出
  requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-35.json（summary.mergedFrom 列明两个分片），
  合并后中心清掉了被消费的分片文件；本片已按同一口径重建 requirements/medium-plus-2026-10-21/ledger/
  phase2-rewrite-35.part-2.json，并与中心台账逐单元逐字段比对为 0 处差异（build/p2r35/work/part_vs_central.txt）。
  官方 tools/check_phase2_ledger.py phase2-rewrite-35 现为：源稿 11 份 / 台账 11 份 / 题目 70 道，
  动作 重写 59 / 保留 3 / 微修 8，「字段齐全、判真伪与答案一致、afterHash 与磁盘现文相符」通过。

## phase2-rewrite-24 第 1/2 片（phase2-worker-24p1）

- 交付：源稿 5 份 / 题目 35 道（重写 31 / 微修 0 / 保留 4）；台账
  requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-24.part-1.json（units 顺序与
  requirements/medium-plus-2026-10-21/shards/phase2-rewrite-24.part-1.json 一致；unit 字段按作业书补了 subject）。
- 处置分布：h6-2026-11-08-math-010-s0 重写 5；drafts/quiz-rework/math/math-024.json 重写 8 / 保留 2
  （c1、c2 逐字未改，beforeHash==afterHash）；h6-2027-06-24-linear-keep-w25 重写 5；
  h6-2027-02-20-cs-083-r2 重写 4 / 保留 1（q3 逐字未改）；drafts/quiz-rework/cs/cs-088.json 重写 9 / 保留 1（a1 逐字未改）。
  三份任务卷的 manifest.revision 均 1→2，questions.json / manifest.json / review.md 三件套同步。
- 学术修正一处：cs-088-c2 原题题干写「根为第 1 层」，而答案与解析按边深口径写成「层次为 2」，口径自相矛盾
  （根为第 1 层时权 7 在第 3 层）。本轮把正确项改为「68 与 3」，并把层号来源写进解析。
- 复算（全部按磁盘现文重算，非引用阶段一结论）：sympy 复算 math-010（4 个比值极限）、math-024（2 个积分 +
  循环型分部积分）、math-049 四个行列式（−1 / 318 / λ⁴−3λ²+1 的 4 实根 / 三步操作后元素 4 值 −3 / 四阶 −24）；
  哈夫曼用 Python 枚举全部合并序列（build/p2r24/scripts/compute_u5c.py）确认 {2,2,3,5}→23、{4,5,6,7}→44、
  {1..8}→102、{2,3,4,5,6,7}→68、{3,3,4,4,10}→52、{3,3,4,4,20}→62、6/8 等概率平均码长 8/3 与 3，
  并逐条复现 24/25/27、46–53、103/105/108、71 等干扰项的真实合并路径。
- 自检：build/p2r24/scripts/check_shard.py 输出「读 35 / 期望 35 / 漏 0」，源稿集合与顺序、题 id、选项逐字、
  答案集合、afterHash、保留纪律全部通过；反例（改一个选项文本 / 改一个 verdict / 改一个 afterHash）三处均被抓出并打印条目。
- 官方校验：tools/check_phase2_ledger.py phase2-rewrite-24 → 源稿 11 份 / 题目 70 道，动作 重写 60 / 保留 10 / 微修 0，通过；
  tools/check_phase2_content.py phase2-rewrite-24 → 长度泄答 0、难度下限达标、答案项数合法、解析四段齐全、任务卷总用时对齐，通过；
  tools/audit_h6_quizzes.py → 本片 3 份任务卷 0 处位置指代、0 处长度泄答（余下 2 处长度泄答属他卷既有）；
  tools/check_quiz_rework.py → 本片知识点稿 cs-088、math-024 无 FAIL（其余节点报错为他人源稿既有）。
- 并发提示：临时脚本与快照只放 build/p2r24/；未改 app/ 与 app/src/main/assets/（接入层资产未同步，需 App 线另行重建）；
  未执行任何 git 命令；未创建项目副本；未改他人源稿与他人台账分片；未动中心台账 ledger/phase2-rewrite-24.json。
  本片分片台账与中心已合并稿逐单元逐字段比对为 0 处差异（仅分片侧多一个作业书要求的 subject 字段）。
## 2026-10-22 排程均衡（按剩余真实工作量分配）

- 交付：分支 `task/schedule-balance-20261022`，提交 `2865a7e`（基线 `origin/main` = ed51577）；代码在 `engine/TrackWorkload.kt`（新增）、`IntensiveSchedule.kt`、`FoundationHorizon.kt`、`GentlePlanner.kt`、`LiveSchedule.kt`、`ExamWeek.kt`、`TaskGuide.kt`、`data/BackupManager.kt`；测试 `ScheduleBalanceWorkloadTest.kt`（新增 11 例）；工具 `tools/verify_schedule_balance.py`；报告 `requirements/schedule-balance-20261022/report.md`。
- 前后对照（同一输入/时钟/起点/范围/窗口）：最后一门基础 2027-03-31（未排完）→ **2026-12-13**；七支结束差 141 天 → 36 天；高数基础块 82 → 116 且 116 个单元全部排完（旧口径剩 7 个排不进去）；六支复习时间合计让出 3062 分钟回到还没结束的基础（七支复习合计 14822 → 13380 分钟）；内部未放入 7 → 0。
- 自检：全量单测 665 例 / 0 失败（89 个测试类）；`python tools/verify_schedule_balance.py --self-test` 1 正例 + 7 反例逐条通过，`python tools/verify_schedule_balance.py` 复核 7 条判定全成立。
- **需要题库线接手**：新增 91 个单元 id（如 `cs-081#0#1`）还没有五题卷（另有 137 个是本轮之前就缺的）；清单见 `python tools/verify_schedule_balance.py` 输出。
- 口径变更：新增任务类型 `基础续`（同一小节后续步排同一天，续块仍是基础，判定用 `FoundationHorizon.isFoundationRound`）；第 0 步保留原 id，新步用 `节点#小节#步`；二轮必须排在基础完成之后的一天；未来学习日类型按剩余工作量选。
- 未做（不在本轮范围）：未生成新单元 id 的五题卷、未做正式包验收、未改 AI 授权/撤回、PDF、题库修订生成、发行清单。
- 共享工作区仍在 `task/parallel-pdf-comfort` 且有他人未提交改动；本线用独立 Git 索引只提交自己的文件，没有切换分支、没有 reset/clean、没有提交他人内容。
## 2026-10-23 周末六门拓展课（周内考研，周末排拓展）

- 交付：分支 `task/weekend-courses-20261023`（从 `task/fix-round2-20261023` 切出，审计线停在 `b7e6fcb`）。
  代码：`engine/WeekendCourses.kt`（新增）、`IntensiveSchedule.kt`、`FoundationHorizon.kt`、`GentlePlanner.kt`、`ui/PlanScreen.kt`；
  测试：`WeekendCoursesTest.kt`（新增 8 例）+ 4 个既有测试类夹具；工具：`tools/verify_schedule_balance.py` 第 6 条判定；
  文档：`requirements/weekend-courses-20261023/{ownership,handoff}.md`、`VERSIONING.md`。
- 排期：周六 单片机 60 / STM32 90 / FreeRTOS 90，周日 数据库 90 / 编译原理 90 / AI Agent 90；
  37 个小节全部排入计划，第一堂 2026-10-24、最后一堂 2026-12-19。
- 自检（可复算，非自报）：JVM 95 个测试类 / 719 例 / 失败 0 / error 0 / skipped 0，按 `app/build/test-results/testDebugUnitTest/*.xml` 复算；
  lint 0 error / 49 warning / 2 hint；`verify_schedule_balance.py --self-test` 2 正例 + 16 反例全过；
  `--dir app/build/schedule-balance-20261022` 7 条判定全成立；`check_h6_difficulty_floor` 406 卷 / 2030 题 / 0 违规。
- 考研主线预测（本轮重算，未沿用旧日期）：预计基础结束 **2027-01-01**，早于一轮截止 2027-03-31 共 35 天，七支内部未放入 0；
  七支最早 11-27（线代）最晚 2027-01-01（高数），相差 35 天。逐日复算：拓展日 46 天、合法容量 33120 分钟里只给考研 6315 分钟
  （英语保底），周末让出 26805 分钟；工作日利用率 0.469，基础阶段 0.564、二轮阶段 0.248（与审计记录的 24.5% 同量级，未虚增）。
- 口径变更：① 新增第三种日类型 `EXTEND`（周六周日），旧的 `math`/`cs` 日类型记录仍合法、不迁移；
  ② 六门课用独立身份空间 `weekend-<课程>`，不进 `curriculum.json` 的 150 节点闸门；
  ③ 拓展课任务轮次写「拓展」（与任务类型一致），计划页轮次筛选同步加这一项；
  ④ `verify_schedule_balance.py` 第 6 条由"复习分钟总数不增加"改为"二轮窗口内日均复习投入强度不增加"，
  并新增第二个正例证明不是放宽（原反例仍被抓出）。
- 未做（如实记账）：37 个拓展单元没有五题卷（缺卷如实显示，不借用别的课程卷）；基础卷仍缺 155 份、二轮卷仍缺 65 份；
  STM32/FreeRTOS 需要真实板卡与工程、AI Agent 需要真实模型凭据（材料写明依赖，未做硬开关，本轮未购买任何东西、未调付费模型）；
  本机 adb 设备 0，未做真机验收、未构建 APK、未发布、未改 `dist/manifest.json`；
  未做"周末让出净影响"的单独对照投影（旧预测 1094 任务 / 2026-12-12 出自改动前的引擎，不是同一次口径）。
- 版本：源码 2.0.21 / versionCode 64（接入 App 的用户可见变更，只递增第三位）；正式包仍是 2.0.20 / 63。