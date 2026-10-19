package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TimetableImportTest {
    private val semester = LocalDate.parse("2026-09-07")
    private val periods = listOf(
        PeriodTime(480, 600), PeriodTime(600, 720), PeriodTime(840, 960), PeriodTime(960, 1080), PeriodTime(1140, 1260)
    )

    @Test fun `ics parses weekly and biweekly recurrence`() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:高等数学
            DTSTART:20260907T080000
            DTEND:20260907T094000
            RRULE:FREQ=WEEKLY;INTERVAL=2;COUNT=8
            LOCATION:教1-101
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val parsed = TimetableParser.parse(ics, semester)
        assertEquals("ics", parsed.format)
        assertEquals(1, parsed.courses.size)
        val c = parsed.courses.single()
        assertEquals("高等数学", c.name)
        assertEquals(1, c.dayOfWeek)
        assertEquals(480, c.startMinute)
        assertEquals(580, c.endMinute)
        assertEquals(1, c.firstWeek)
        assertEquals(15, c.lastWeek)
        assertEquals(1, c.parity)
        assertTrue(c.location.contains("教1-101"))
    }

    @Test fun `ics multi-day rule creates one row per weekday`() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:英语
            DTSTART:20260907T140000
            DTEND:20260907T154000
            RRULE:FREQ=WEEKLY;BYDAY=MO,WE;UNTIL=20261220T000000Z
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val parsed = TimetableParser.parse(ics, semester)
        assertEquals(listOf(1, 3), parsed.courses.map { it.dayOfWeek }.sorted())
        assertTrue(parsed.warnings.any { it.contains("多天") })
    }

    @Test fun `chinese lines parse period ranges weeks and parity`() {
        val text = """
            高等数学 周一 第1-2节 1-16周 教1-101
            大学英语 星期三 第3-4节 2-18周(双)
            计算机网络 周五 08:00-09:40 1-16周
        """.trimIndent()
        val parsed = TimetableParser.parse(text, semester, periods)
        assertEquals(3, parsed.courses.size)
        val math = parsed.courses.first { it.name.contains("高等数学") }
        assertEquals(1, math.dayOfWeek)
        assertEquals(480, math.startMinute)
        assertEquals(720, math.endMinute)
        assertEquals(16, math.lastWeek)
        val english = parsed.courses.first { it.name.contains("英语") }
        assertEquals(3, english.dayOfWeek)
        assertEquals(2, english.parity)
        assertEquals(2, english.firstWeek)
        val network = parsed.courses.first { it.name.contains("计算机网络") }
        assertEquals(480, network.startMinute)
        assertEquals(580, network.endMinute)
    }

    @Test fun `missing weeks defaults are stated not hidden`() {
        val parsed = TimetableParser.parse("物理 周二 第1-2节", semester, periods)
        assertEquals(1, parsed.courses.size)
        assertEquals(20, parsed.courses.single().lastWeek)
        assertTrue(parsed.warnings.any { it.contains("没有周次") })
    }

    @Test fun `missing period table refuses to invent times`() {
        val parsed = TimetableParser.parse("物理 周二 第1-2节 1-16周", semester, null)
        assertTrue(parsed.courses.isEmpty())
        assertTrue(parsed.warnings.any { it.contains("缺少可用时间") })
    }

    @Test fun `validation blocks overlap and bad semester start`() {
        val a = ParsedCourse("高数", 1, 480, 600, 1, 16)
        val b = ParsedCourse("线代", 1, 540, 660, 1, 16)
        val issues = validateTimetable(listOf(a, b), semester, periods)
        assertTrue(issues.any { it.level == "blocking" && it.message.contains("重叠") })
        val tuesday = validateTimetable(listOf(a), LocalDate.parse("2026-09-08"), periods)
        assertTrue(tuesday.any { it.level == "blocking" && it.message.contains("星期一") })
    }

    @Test fun `non-overlapping courses on same day pass`() {
        val a = ParsedCourse("高数", 1, 480, 600, 1, 16)
        val b = ParsedCourse("线代", 1, 600, 720, 1, 16)
        assertTrue(validateTimetable(listOf(a, b), semester, periods).none { it.level == "blocking" })
    }

    @Test fun `preview reports affected future untouched tasks only`() {
        val today = LocalDate.parse("2026-10-19")
        val task = LearningTask("t1", "n1", "2026-10-20", "任务", 60, status = "未开始")
        val done = LearningTask("t2", "n1", "2026-10-20", "已完成", 60, status = "已完成")
        val s = StudySnapshot(
            profiles = listOf(UserProfile(semesterStart = "2026-09-07")),
            nodes = listOf(SyllabusNode("n1", "math", "", "极限", "", "", "", "", 0, "", "", 1)),
            tasks = listOf(task, done),
            assignments = listOf(TaskAssignment("a1", "t1", "2026-10-20", 570, 630), TaskAssignment("a2", "t2", "2026-10-20", 570, 630)),
            courses = listOf(CourseSchedule("personal:old", "旧课", 2, 480, 600))
        )
        val preview = s.previewTimetable(listOf(ParsedCourse("新课", 2, 540, 660, 1, 16)), LocalDate.parse("2026-09-07"), periods, today)
        assertEquals(1, preview.replaced)
        assertEquals(1, preview.affectedTasks)
        assertTrue(preview.canApply)
    }

    @Test fun `ai parse drops invalid rows and keeps the rest`() {
        val raw = """{"courses":[
            {"name":"高数","day_of_week":1,"start":"08:00","end":"09:40","first_week":1,"last_week":16,"parity":0,"location":"A101"},
            {"name":"坏行","day_of_week":9,"start":"08:00","end":"09:40","first_week":1,"last_week":16}
        ],"missing":["第3周是否放假未说明"]}"""
        val parsed = AiTimetablePrompt.parse(raw, semester)
        assertEquals(1, parsed.courses.size)
        assertEquals("高数", parsed.courses.single().name)
        assertTrue(parsed.warnings.any { it.contains("坏行") })
        assertTrue(parsed.missing.any { it.contains("放假") })
    }
}
