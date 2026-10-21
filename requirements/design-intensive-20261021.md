# 高强度双主线排程 · 共享契约（2026-10-21）

> 本文件是本轮并行开发的唯一定义处。所有实现分支（近程生成器、全程基础计划、实时顺延、UI、测试、验收文档）
> 必须按这里的解释实现，不得各自另立一套"日结构"或"容量"口径。

## 1. 用户最新硬要求（本轮覆盖旧偏好）

- 从第一天直接采用较重强度，**不再阶梯上涨、不设轻量适应期**。
- 每天英语**实际学习时间至少 30 分钟**（不是提醒、不是打卡、不是题目标题）。
- 当天另一条主线在数学日 / 408 日之间**逐日交替**：
  - **英语＋数学日**：高数、线代、概率论与数理统计 **三支都学**。
  - **英语＋408日**：数据结构、操作系统、计组、计网 **四支都学**。
- 不能"今天只学高数、明天才学线代"；不能 408 日只排计组/计网。
- 沿用一轮基础目标 **2027-03-31**；某条线基础先结束后，在该类学习日继续排它的**二轮巩固**，
  不能因为基础完成就停止出现。
- 真实课表是硬约束：不得侵占上课、吃饭、睡眠、必要休息来制造"高强度"。

## 2. 被取消的旧规则

| 旧规则 | 位置 | 新规则 |
|---|---|---|
| `initialMinutes=25 / dailyStep=2 / ceilingMinutes=180` | `engine/StudyProgram.kt` | 三个字段只保留兼容读取，活动排程不再使用；容量封顶取消 |
| 达标后每天加量、漏学不追赶 | `engine/StudyProgram.kt` | 取消渐进，按当天真实容量排 |
| `Planner.suggestedMinutes` 的 profile 预算 / `growth` 阶梯 | `engine/Planner.kt` | 改为容量驱动的目标分钟 |
| `Planner.freeSlots` 里 `avail.any { it.rest } → 整天空` 的默认整天休息 | `engine/Planner.kt` | 用户明确标的休息日仍尊重；默认模板不得自动排除无课白天 |
| `lateTracks = setOf("linear","probability","ds","os")` 学期末才开放 | `engine/FoundationHorizon.kt` | 立即开放，从当前学习日就能排入 |
| C++ 阶段优先、整线替代 408 | `engine/DailyPlanner.kt` / `engine/FoundationHorizon.kt` / `engine/GentlePlanner.kt` | 取消；C++ 融入 408 的材料与代码练习，不作为独立主科 |
| `BlockPolicy.MAX_BLOCKS_PER_SUBJECT` 按 `subjectId` 计数 | `engine/BlockPolicy.kt` | 改为按**子学习线**计数：数学日 3 支、408 日 4 支各一块 |

## 3. 共享模块 `engine/IntensiveSchedule.kt`（已落地，其它分支直接调用，不要另写一份）

```kotlin
object IntensiveSchedule {
    const val ENGLISH_MIN_MINUTES = 30
    const val TARGET_UTILIZATION = 0.9
    const val MIN_BLOCK = 15
    const val DAY_KIND_RECORD = "intensive-day-kind:v1"
    val MATH_TRACKS = listOf("math", "linear", "probability")
    val CS_TRACKS = listOf("co", "net", "ds", "os")
    val DEMOTED_TRACKS = setOf("cpp", "politics")

    enum class DayKind(val code: String) { MATH("math"), CS("cs") }

    data class Allocation(val minutes: Map<String, Int>, val missingTracks: List<String>, val note: String)

    fun trackOf(n: SyllabusNode): String           // 子学习线；与 GentlePlanner.track / FoundationHorizon.trackId 同义
    fun inferCsTrack(n: SyllabusNode): String
    fun englishTracks(): List<String>              // english-vocabulary / english-reading
    fun tracksOf(kind: DayKind): List<String>
    fun anchor(s: StudySnapshot): LocalDate        // profile.startDate
    fun dayKind(s: StudySnapshot, date: LocalDate): DayKind
    fun dayKindOverrides(s: StudySnapshot): Map<String, String>
    fun capacityMinutes(s: StudySnapshot, date: LocalDate, notBeforeMinute: Int = 0,
                        extraOccupied: List<MinuteSlot> = emptyList()): Int
    fun targetMinutes(s: StudySnapshot, date: LocalDate, notBeforeMinute: Int = 0): Int
    fun allocate(target: Int, kind: DayKind): Allocation
}
```

关键语义：

- `capacityMinutes` 的分母 = 扣完课程、换课缓冲（`Planner.COURSE_BUFFER`）、用户挡期、已排任务、
  今天已过去分钟后的**真实可排专注分钟**。吃饭、睡眠、正常休息由用户的可用时间窗口承担，**不重复扣**。
- `targetMinutes` = 容量 × 0.9 向下取整到 5 分钟。容量 < 30 时返回 `0`，调用方必须记"不可行"原因，
  不能伪造安排。
- `dayKind` 优先读持久化记录 `intensive-day-kind:v1`（生成阶段交换过相邻日类型时写入），
  否则按锚点逐日交替：锚点当天 = 数学日。
- `allocate` 先给英语保底 30（目标 ≥180 给 45、≥300 给 60），其余按权重分给当天的分支：
  数学日 高数 3 : 线代 2 : 概率 2；408 日 计组 2.5 : 计网 2.5 : 数据结构 2 : 操作系统 2。
  分不到一个完整内容块（< 15 分钟）的分支进 `missingTracks`，由调用方写内部原因。

## 4. 日结构顺序（所有生成器一致）

1. **英语先行**：先保底 30 分钟实质学习（词汇 + 阅读都要有实质安排），小测与订正计入英语预算。
2. **主线条目齐全**：数学日给高数/线代/概率各至少一个可执行内容块；408 日给数据结构/操作系统/计组/计网各至少一个。
   识别按**子学习线**，不按 `subjectId`。
3. **再分配余量**：把剩余容量给这些分支的下一小节、对应练习与错题巩固；每支内部连续推进，不反复从第一章开始。
   基础未完成的优先推进；已完成基础的分支继续排它的**二轮**任务。
4. **块长**：以 45–90 分钟的连续可完成块为主，按真实空档调整；
   不能用大量"看一眼/读两段"的碎片凑数量，也不能把任务时长虚增而书目题量不变。
   每块包含：实际阅读/例题 + 练习 + 该任务 5 题小测 + 必要核对订正。
   - **块数取"刚好装完这一支"的最少块数**（每支当天最多 `BlockPolicy.MAX_BLOCKS_PER_TRACK` 块）：
     同样的分钟数装进更少更整的块里，块间休息与碎片都更少；块数多反而排不满。
   - **同一支的份额封顶按 3 块长块算**（3 × 90 = 270 分钟），避免某一支独占当天份额。
   - **同一天同一知识点最多三块，任务类型按「理解 → 例题 → 练习」轮换**：
     数据库对 (日期, 知识点, 类型) 建了唯一索引，类型重复会被直接拒绝，块就白排了。
   - **落点贴着可用空档的一端**（离该学习线习惯时段更近的那一端），不压在习惯时段的锚点上：
     压在锚点会把空档切成前后两段，头尾各留一截装不下整块的碎片。
5. **休息单独占时**：块与块之间按 `Planner.BREAK_MINUTES` 留休息，休息不计入专注分钟，也不能把一天排超。
   块前的休息与前一块的休息是同一段时间（不重复扣），所以每两个相邻块之间实际多消耗 5 分钟。

## 5. 诚实性规则（不允许伪造）

- 当天放不下完整分支组合时：在**内部**记录精确原因与去向（`GeneratedPlan.unplaced` / 审计表），
  **前台只展示真实排进去的任务**，不展示欠账/缺口列表，不误记完成。
- 放不下的原因必须落到这四类之一，不能笼统写"时间不足"：
  **当天总容量不足**（剩余空档连一个 ≥15 分钟的整块都放不下）、
  **块长约束**（这一块按真实空档被缩短，或剩余空档碎成装不下整块的几段）、
  **内容已排完**（这一支当天没有新的可学内容）、
  **块数上限**（这一支已排满当天允许的块数）。
- 满容量日仍未达到 90% 时，审计必须解释是真正的块长/前置约束还是排程缺陷，不能简单写"时间不足"。
- 已到很晚、突发挡期、全天课程挤满时，时间不可能凭空产生：先保英语 30 分钟与各分支的可行组合。

## 6. 目录、版本与 Git（每个分支都必须遵守）

- **禁止本地项目副本**：直接在 `F:\学习app` 操作；不复制项目、不建克隆/镜像/临时工作副本/worktree。
- **版本号**：当前基线 **2.0.16 / versionCode 59**；本轮确实改 App 之后才升 **2.0.17 / code 60**，
  只递增第三位。versionCode 从已用最大值继续递增，不重置；不与并行发行重号。
  纯文档/提示词工作不升 App 版本。
- **Git**：仓库 `https://github.com/ch15-55/learn-app`，分支 `main`。
  **本轮所有分支一律不要执行任何 git 命令**（`add`/`commit`/`push`/`checkout`/`stash`/`reset`），
  由集成者统一提交，避免共享目录索引锁冲突。也不要用 `git checkout --` 覆盖别人的文件。
- **不碰别人的文件**：`app/src/androidTest/java/cn/yanxu/study/AiUiComfortDeviceTest.kt` 属于并行助手 UI 工作线，
  `drafts/`、`requirements/ai-ui-comfort/`、`requirements/medium-plus-2026-10-21/` 属于并行题稿线，
  **一律不要修改、不要删除、不要提交**。
- 不上传密钥、私人学习数据、缓存、本地安装包；不把私人课表写进 Git。
- 保护 `app/src/main/assets/` 现有题库资产，本轮不改题稿、不临时拼卷。
