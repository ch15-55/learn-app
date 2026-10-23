package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/**
 * 高强度双主线的日结构回归（2026-10-21）。
 *
 * 全部从真实引擎入口 [Planner.generate] 生成，不手工插任务：
 * - 每天英语实际学习 ≥30 分钟，数学日三支齐全、408 日四支齐全，日类型逐日交替且可重放；
 * - 旧方案"只排 180 分钟"和"25 分钟起步"确实退出了；
 * - 容量不足的日子给内部原因，不伪称全覆盖，也不把缺口塞进前台说明；
 * - 无课程碰撞、无时段重叠、无越窗，块与块之间留休息。
 */
class IntensiveDayStructureTest {
    private val day = LocalDate.of(2026, 10, 19)
    private val assets = File(requireNotNull(System.getProperty("yanxu.assets")))
    private val gson = Gson()

    private fun curriculum(): List<SyllabusNode> =
        JsonParser.parseString(File(assets, "curriculum.json").readText()).asJsonObject.getAsJsonArray("nodes")
            .map { gson.fromJson(it, SyllabusNode::class.java) }

    private fun sample(
        startDate: String = day.toString(),
        availability: List<StudyAvailability> = (1..7).flatMap { d ->
            listOf(
                StudyAvailability("$d-a", d, 540, 720),
                StudyAvailability("$d-b", d, 840, 1020),
                StudyAvailability("$d-c", d, 1140, 1260)
            )
        },
        program: StudyProgram = StudyProgram(startDate = startDate)
    ): StudySnapshot {
        val nodes = curriculum()
        return StudySnapshot(
            profiles = listOf(UserProfile(startDate = startDate, onboarded = true, dailyMinutes = 120)),
            goals = listOf(ExamGoal()),
            nodes = nodes,
            availability = availability,
            versions = listOf(StudyPlanVersion(StudyProgram.ID, 0, Planner.RULE_VERSION, gson.toJson(program)))
        ).pinAvoidCourses() // 2026-10-21 第零节：旧的课程避让回归，显式钉在「避开上课时间」模式。
    }

    /** 任务落在哪条子学习线：材料里申报的「学习线」，不是 subjectId。 */
    private fun branch(task: LearningTask): String = FoundationHorizon.sourceField(task.customSource, "学习线")

    private fun englishMinutes(tasks: List<LearningTask>): Int =
        tasks.filter { branch(it).startsWith("english") }.sumOf { it.minutes }

    @Test fun fourteenDaysKeepEnglishThirtyAndBothMainLines() {
        val s = sample()
        val plan = Planner.generate(s, day, 14)
        assertEquals("应该排满 14 天", 14, plan.dayKinds.size)
        plan.dayKinds.forEach { (date, code) ->
            val tasks = plan.tasks.filter { it.date == date }
            val branches = tasks.map { branch(it) }.toSet()
            // 2026-10-23：周末是拓展日，考研主线的"这一组分支都要排"不适用于它；
            // 拓展日另有合同（WeekendCoursesTest）。这里只在工作日核对主线分支。
            val expected = when (code) {
                "math" -> listOf("math", "linear", "probability")
                "cs" -> listOf("co", "net", "ds", "os")
                else -> emptyList()
            }
            if (code == "extend") {
                assertTrue("$date 是拓展日，却没有拓展课程块", tasks.any { it.kind == WeekendCourses.KIND })
            }
            expected.forEach { assertTrue("$date 的$code 日没有 $it 分支的内容块", it in branches) }
            val english = englishMinutes(tasks)
            assertTrue("$date 英语只有 $english 分钟", english >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
        }
        // 工作日内学习日类型逐日交替；周末固定是拓展日，不参与这条交替。
        val weekdayKinds = plan.dayKinds.filterKeys { date ->
            val day = LocalDate.parse(date)
            day.dayOfWeek.value < 6
        }.values.toList()
        weekdayKinds.zipWithNext().forEach { (a, b) ->
            if (a != "extend" && b != "extend") assertNotEquals("工作日学习日类型没有逐日交替：$a/$b", a, b)
        }
        // 同一快照算两次结果一致
        val again = Planner.generate(s, day, 14)
        assertEquals(plan.dayKinds, again.dayKinds)
        assertEquals(plan.tasks, again.tasks)
        assertEquals(plan.assignments, again.assignments)
    }

    @Test fun aWideOpenDayGoesBeyondTheOldOneHundredEightyCap() {
        val s = sample(availability = (1..7).map { StudyAvailability("wide", it, 420, 1380) })
        val plan = Planner.generate(s, day, 1)
        val focus = plan.tasks.sumOf { it.minutes }
        assertTrue("只排了 $focus 分钟，仍被旧封顶 180 分钟挡住", focus > 180)
        assertTrue("空档很宽时应该用满大部分容量", focus > 300)
    }

    @Test fun theFirstDayIsAlreadyHeavy() {
        val plan = Planner.generate(sample(), day, 1)
        val focus = plan.tasks.sumOf { it.minutes }
        assertTrue("第一天只有 $focus 分钟，还是旧的 25 分钟起步", focus > 25)
        assertTrue("第一天应直接是重负荷", focus >= 120)
    }

    @Test fun aCrampedDayKeepsAnHonestInternalReason() {
        val s = sample(availability = listOf(StudyAvailability("tiny", day.dayOfWeek.value, 1080, 1110)))
        val plan = Planner.generate(s, day, 1)
        assertTrue("容量不足的日子必须给出内部原因", plan.infeasible.isNotEmpty() || plan.unplaced.isNotEmpty())
        assertTrue("内部原因要说明是容量不足", plan.infeasible.any { it.contains("容量") })
        assertTrue("缺口不能混进前台说明", plan.notes.none { it.contains("待安排") })
        assertTrue("不能把排不下的内容伪称成已排", plan.tasks.sumOf { it.minutes } <= 30)
    }

    @Test fun noCourseCollisionNoOverlapAndNoWindowEscape() {
        val s = sample().copy(courses = listOf(CourseSchedule("c", "课程", day.dayOfWeek.value, 600, 720)))
        val plan = Planner.generate(s, day, 3)
        plan.assignments.filter { it.date == day.toString() }.forEach {
            assertTrue("撞上了课程或换课缓冲：${it.startMinute}-${it.endMinute}", it.endMinute <= 585 || it.startMinute >= 735)
        }
        plan.assignments.groupBy { it.date }.values.forEach { slots ->
            slots.sortedBy { it.startMinute }.zipWithNext().forEach {
                assertTrue(
                    "任务之间没有留休息：${it.first.endMinute}->${it.second.startMinute}",
                    it.second.startMinute - it.first.endMinute >= Planner.BREAK_MINUTES
                )
            }
        }
        plan.assignments.forEach { a ->
            val windows = s.availability.filter { it.dayOfWeek == LocalDate.parse(a.date).dayOfWeek.value }
            assertTrue(
                "任务越出了可用窗口：${a.startMinute}-${a.endMinute}",
                windows.any { a.startMinute >= it.startMinute && a.endMinute <= it.endMinute }
            )
        }
    }

    @Test fun restoringOldProgramSettingsDoesNotRestartAtTwentyFiveMinutes() {
        val old = StudyProgram(startDate = day.toString(), initialMinutes = 25, dailyStep = 2, ceilingMinutes = 180)
        val s = sample(program = old)
        val plan = Planner.generate(s, day, 3)
        val first = plan.tasks.filter { it.date == day.toString() }
        assertTrue("旧配置下第一天仍然只有 ${first.sumOf { it.minutes }} 分钟", first.sumOf { it.minutes } > 25)
        assertTrue("旧配置下不该再出现 25 分钟起步的任务", first.none { it.minutes == 25 })
        assertTrue("旧配置下三天不应被 180 分钟封顶", plan.tasks.sumOf { it.minutes } > 180)
    }

    @Test fun aFinishedBranchKeepsAppearingAsSecondRound() {
        val base = sample()
        // 线代（math-049..056）基础已完成：数学日仍要排它的二轮巩固。
        val finished = (49..56).map { number ->
            val id = "math-%03d".format(number)
            StudyPlanVersion("book-progress:$id", 1, Planner.RULE_VERSION, gson.toJson(BookProgress(id, sectionIndex = 1, sectionFinished = true)))
        }
        val s = base.copy(versions = base.versions + finished)
        val plan = Planner.generate(s, day, 2)
        val second = plan.tasks.filter { it.kind == "二轮" }
        assertTrue("线代基础完成后仍要在数学日排二轮", second.isNotEmpty())
        assertTrue("二轮应落在已完成的线代上", second.any { it.nodeId == "math-049" })
        assertTrue("二轮的范围身份应是 <节点>#<小节>#keep", second.any { it.customSource.contains("单元：math-049#0#keep") })
        assertTrue("二轮要写明轮次", second.any { it.customSource.contains("轮次：二轮") })
    }

    @Test fun anAdjacentDayCanBeSwappedAndTheResultIsRecorded() {
        val start = day.minusDays(1).toString()
        val availability = listOf(
            StudyAvailability("sat", day.dayOfWeek.value, 540, 640),
            StudyAvailability("sun", day.plusDays(1).dayOfWeek.value, 540, 1260)
        )
        val s = sample(startDate = start, availability = availability)
        val plan = Planner.generate(s, day, 2)
        assertEquals("放不下的那天应换成数学日", "math", plan.dayKinds[day.toString()])
        assertEquals("相邻那天应换成 408 日", "cs", plan.dayKinds[day.plusDays(1).toString()])
        assertEquals("两条主线仍然均衡", 1, plan.dayKinds.values.count { it == "math" })
        assertEquals("两条主线仍然均衡", 1, plan.dayKinds.values.count { it == "cs" })
    }

    @Test fun everyBlockNamesTheBookChapterAndTheFiveQuestionQuiz() {
        val plan = Planner.generate(sample(), day, 3)
        assertTrue("应该有任务", plan.tasks.isNotEmpty())
        plan.tasks.forEach { t ->
            val fields = StudyMaterials.fields(t.customSource)
            assertTrue("材料缺书名：${t.id}", fields["书籍"]?.isNotBlank() == true)
            assertTrue("材料缺章节：${t.id}", fields["章节"]?.isNotBlank() == true)
            assertTrue("材料缺今天只读：${t.id}", fields["今天只读"]?.isNotBlank() == true)
            assertTrue("材料缺今天只做：${t.id}", fields["今天只做"]?.isNotBlank() == true)
            assertTrue("块内没有 5 题小测：${t.id}", t.customSource.contains("5题小测"))
            assertTrue("任务应写明学习线：${t.id}", branch(t).isNotBlank())
        }
    }
}
