package cn.yanxu.study.engine

import cn.yanxu.study.data.AvailabilityTemplate
import cn.yanxu.study.data.ExamGoal
import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.SyllabusNode
import cn.yanxu.study.data.UserProfile
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/**
 * 2026-10-23：周末拓展课程（单片机 / STM32 / FreeRTOS / 数据库 / 编译原理 / AI Agent）。
 *
 * 用户要求："周内正常排考研，周末排这些课程。" 这组用例按**真实日历**核对那条边界：
 *
 * 1. 周六、周日是拓展日，工作日仍是数学日 / 408 日；
 * 2. 周末不叠加原来的数学 / 408 主线配额，也不被考研主线回填；
 * 3. 六门课在代表周里 6/6 覆盖，且各自落在模板时段、分钟数正好；
 * 4. 周末英语保底不变；
 * 5. 前置没真完成时不排课，也不伪造"已完成"；
 * 6. 板卡 / 凭据类内容在材料里写明依赖，不假装做过硬件实验或真实模型调用。
 */
class WeekendCoursesTest {
    @Test fun runtimeNodesCoverTaskParentsWithoutBecomingExamGaps() {
        val runtime = WeekendCourses.syllabusNodes()
        assertEquals(6, runtime.size)
        assertEquals(WeekendCourses.courses.map { it.nodeId }.toSet(), runtime.map { it.id }.toSet())
        assertTrue(runtime.all { it.subjectId == WeekendCourses.SUBJECT_ID })
        val original = snapshot(saturday)
        val withNodes = original.copy(nodes = original.nodes + runtime)
        val projection = project(saturday, withNodes)
        assertTrue(projection.tasks.all { t -> withNodes.nodes.any { it.id == t.nodeId } })
        assertEquals(project(saturday, original).summary, projection.summary)
    }

    private val gson = Gson()

    /** 2026-10-24 是周六。用它当起点，周末模板才是真实日历里的周六周日。 */
    private val saturday = LocalDate.of(2026, 10, 24)

    private fun nodes(): List<SyllabusNode> {
        val assets = File(requireNotNull(System.getProperty("yanxu.assets")))
        return JsonParser.parseString(File(assets, "curriculum.json").readText()).asJsonObject
            .getAsJsonArray("nodes").map { gson.fromJson(it, SyllabusNode::class.java) }
    }

    /** 默认窗口：一整天可排。个人挡期场景用别的夹具单独判定。 */
    private fun snapshot(from: LocalDate, availability: List<cn.yanxu.study.data.StudyAvailability> = AvailabilityTemplate.defaults()) =
        StudySnapshot(
            profiles = listOf(
                UserProfile(
                    startDate = from.toString(), dailyMinutes = 600, onboarded = true,
                    semesterStart = "2026-09-07", politicsStart = "2099-01-01"
                )
            ),
            goals = listOf(ExamGoal(examDate = "2027-12-25", provisional = true)),
            nodes = nodes(), availability = availability
        )

    private fun project(from: LocalDate, s: StudySnapshot = snapshot(from)) = FoundationHorizon.project(s, from)

    private fun weekendTasks(p: FoundationProjection) = p.tasks.filter { it.kind == WeekendCourses.KIND }

    // ---------- 1) 日类型边界 ----------

    @Test fun saturdayAndSundayAreExtensionDaysAndWeekdaysAreNot() {
        val s = snapshot(saturday)
        listOf(
            saturday to DayOfWeek.SATURDAY,
            saturday.plusDays(1) to DayOfWeek.SUNDAY,
            saturday.plusDays(2) to DayOfWeek.MONDAY,
            saturday.plusDays(3) to DayOfWeek.TUESDAY,
            saturday.plusDays(4) to DayOfWeek.WEDNESDAY,
            saturday.plusDays(5) to DayOfWeek.THURSDAY,
            saturday.plusDays(6) to DayOfWeek.FRIDAY
        ).forEach { (date, expected) ->
            assertEquals("日期 $date 的星期", expected, date.dayOfWeek)
            val kind = IntensiveSchedule.dayKind(s, date)
            if (expected == DayOfWeek.SATURDAY || expected == DayOfWeek.SUNDAY) {
                assertEquals("$date 应该是拓展日", IntensiveSchedule.DayKind.EXTEND, kind)
            } else {
                assertTrue("$date 是工作日，应该是数学日或408日，实际 $kind", kind in setOf(IntensiveSchedule.DayKind.MATH, IntensiveSchedule.DayKind.CS))
            }
        }
        // 旧版本（2.0.20 及更早）写下的日类型记录（周末=cs）**不再压住周末规则**：
        // 2026-10-23 缺陷修复——升级上来的用户如果留着那份记录，周末会被钉成主线日，
        // 六门拓展课一条都排不上。现在周末优先。
        val legacy = mapOf(saturday.toString() to "cs")
        assertEquals(IntensiveSchedule.DayKind.EXTEND, IntensiveSchedule.dayKindWith(legacy, saturday, saturday))
        assertEquals(IntensiveSchedule.DayKind.EXTEND, IntensiveSchedule.dayKindWith(legacy, saturday, saturday.plusDays(1)))
        // 工作日仍然按已持久化的类型走：这条覆盖只对工作日有效，不能被这次修复顺手废掉。
        val wednesday = saturday.plusDays(2)
        assertEquals(
            "工作日的已持久化类型仍然优先",
            IntensiveSchedule.DayKind.CS,
            IntensiveSchedule.dayKindWith(mapOf(wednesday.toString() to "cs"), saturday, wednesday)
        )
    }

    /**
     * 缺陷修复的回归：带着旧版本留下的"周末=math/cs"记录做全程投影，
     * 周末仍然要排六门拓展课，且不能出现考研主线基础块。
     */
    @Test fun legacyWeekendDayKindRecordDoesNotSuppressExtensionCourses() {
        val legacy = mapOf(
            saturday.toString() to "cs",
            saturday.plusDays(1).toString() to "math"
        )
        val original = snapshot(saturday)
        val withLegacy = original.copy(
            versions = original.versions + cn.yanxu.study.data.StudyPlanVersion(
                IntensiveSchedule.DAY_KIND_RECORD, 0, Planner.RULE_VERSION,
                gson.toJson(legacy)
            )
        )
        val projection = project(saturday, withLegacy)
        val weekend = weekendTasks(projection)
        assertTrue("带着旧记录时周末也应当排到拓展课，实际 ${weekend.map { it.id }}", weekend.isNotEmpty())
        val mainTracks = IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS
        val mainNodeIds = nodes().filter { IntensiveSchedule.trackOf(it) in mainTracks }.map { it.id }.toSet()
        val weekendDates = weekend.map { it.date }.toSet()
        weekendDates.forEach { dateText ->
            val sameDayMain = projection.tasks.filter {
                it.date == dateText && FoundationHorizon.isFoundationRound(it.kind) && it.nodeId in mainNodeIds
            }
            assertTrue("$dateText 仍有考研主线基础块 ${sameDayMain.map { it.id }}", sameDayMain.isEmpty())
        }
    }

    // ---------- 2) 周末不叠加考研主线，也不被主线回填 ----------

    @Test fun weekendsCarryNoMainLineAndWeekdaysCarryNoExtension() {
        val p = project(saturday)
        val weekend = weekendTasks(p)
        assertTrue("代表周里应该真的排到拓展课", weekend.isNotEmpty())

        val weekendDates = weekend.map { it.date }.toSet()
        weekend.forEach {
            val date = LocalDate.parse(it.date)
            assertTrue("${it.id} 排在 $date，不是周末", date.dayOfWeek in listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
        }
        // 周末不应再出现数学 / 408 的基础块（英语保底不算主线，它是周末要保留的）
        val mainTracks = IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS
        val mainNodeIds = nodes().filter { IntensiveSchedule.trackOf(it) in mainTracks }.map { it.id }.toSet()
        weekendDates.forEach { dateText ->
            val sameDayMain = p.tasks.filter {
                it.date == dateText && FoundationHorizon.isFoundationRound(it.kind) && it.nodeId in mainNodeIds
            }
            assertTrue("$dateText 仍有考研主线基础块 ${sameDayMain.map { it.id }}", sameDayMain.isEmpty())
        }
        // 工作日不应出现拓展课
        p.tasks.filterNot { it.date in weekendDates }.forEach {
            assertTrue("${it.id} 是${it.date}的考研主线任务，不该是拓展类型", it.kind != WeekendCourses.KIND)
        }
    }

    // ---------- 3) 代表周 6/6 覆盖、时段与分钟数 ----------

    @Test fun representativeWeekCoversSixCoursesWithExactTemplateMinutes() {
        val p = project(saturday)
        val weekEnd = saturday.plusDays(6)
        val firstWeek = p.tasks.filter {
            val date = LocalDate.parse(it.date)
            it.kind == WeekendCourses.KIND && !date.isAfter(weekEnd)
        }
        val covered = firstWeek.map { FoundationHorizon.sourceField(it.customSource, "学习线") }.toSet()
        assertEquals(
            "代表周应覆盖六门课，实际 ${covered.sorted()}",
            WeekendCourses.courses.map { it.id }.toSet(),
            covered
        )
        WeekendCourses.courses.forEach { course ->
            val tasks = firstWeek.filter { it.nodeId == course.nodeId }
            assertEquals("${course.name} 在代表周应排一段", 1, tasks.size)
            val task = tasks.single()
            assertEquals("${course.name} 的专注时间应等于模板", course.minutes, task.minutes)
            val slot = p.assignments.first { it.taskId == task.id }
            // 块长必须等于模板；起始时段默认落在模板窗口内，若被个人挡期/午休切开则按合法空档顺延，
            // 并在材料里写明顺延原因——不悄悄改时间，也不压缩内容。
            assertEquals("${course.name} 块长应等于模板", course.minutes, slot.endMinute - slot.startMinute)
            val inTemplate = slot.startMinute >= course.startMinute && slot.endMinute <= course.endMinute
            if (!inTemplate) {
                assertTrue(
                    "${course.name} 顺延后必须在材料里写明原因：\n${task.customSource}",
                    task.customSource.contains("时段说明：")
                )
                println("[顺延] ${course.name} 模板 ${course.startMinute}-${course.endMinute} 放不下，实际 ${slot.startMinute}-${slot.endMinute}")
            }
            assertEquals("${course.name} 的学习线标注", course.id, FoundationHorizon.sourceField(task.customSource, "学习线"))
            assertTrue("${course.name} 材料应写明完成判据", task.customSource.contains("完成判据："))
            assertTrue("${course.name} 材料应写明单元身份", task.customSource.contains("单元：${course.unitId(0)}"))
        }
    }

    // ---------- 4) 周末英语保底不变 ----------

    @Test fun weekendsKeepEnglishFloor() {
        val p = project(saturday)
        listOf(saturday, saturday.plusDays(1)).forEach { date ->
            val english = p.tasks.filter { it.date == date.toString() && it.nodeId.startsWith("english-") }
            val minutes = english.sumOf { it.minutes }
            assertTrue("$date 英语只有 $minutes 分钟，应至少 ${IntensiveSchedule.ENGLISH_MIN_MINUTES}", minutes >= IntensiveSchedule.ENGLISH_MIN_MINUTES)
        }
    }

    // ---------- 5) 前置没真完成时不排，也不伪造 ----------

    @Test fun stm32AfterMcuIsLabelledAsPredictedDependencyAndNeverFaked() {
        // 第一周：STM32 的第一节依赖单片机第 1 节"真完成"。这一周它还没完成，
        // 所以要么不排，要么排了也必须标成预测依赖——绝不能说成"前置已完成"。
        val first = project(saturday)
        val firstWeekEnd = saturday.plusDays(6)
        val stm32Week1 = first.tasks.filter { it.nodeId == "weekend-stm32" && LocalDate.parse(it.date) <= firstWeekEnd }
        stm32Week1.forEach {
            assertTrue(
                "${it.id} 在前置未真完成时排了，必须写明预测依赖：\n${it.customSource}",
                it.customSource.contains("预测依赖")
            )
            assertFalse("${it.id} 不能声称前置已完成", it.customSource.contains("前置已完成"))
            assertTrue("${it.id} 应写明课程前置", it.customSource.contains("课程前置"))
        }
        // 单片机那一份也不能反过来声称已经学完后续内容。
        first.tasks.filter { it.nodeId == "weekend-mcu" }.forEach {
            assertFalse("单片机任务不能写成前置已完成", it.customSource.contains("前置已完成"))
        }

        // 把单片机第一节真的做完（状态=已完成），下一周 STM32 的依赖就变成真依赖，不再标预测。
        val mcuTask = first.tasks.first { it.nodeId == "weekend-mcu" }
        val done = mcuTask.copy(status = "已完成")
        val nextSaturday = saturday.plusDays(7)
        val second = project(nextSaturday, snapshot(nextSaturday).copy(tasks = listOf(done)))
        val stm32Week2 = second.tasks.filter { it.nodeId == "weekend-stm32" }
        assertTrue("单片机第 1 节真完成后，第二周应该排 STM32", stm32Week2.isNotEmpty())
        // 第一节（weekend-stm32#0#0）的前置此时是真完成，不能再标预测依赖；
        // 后面几节的前置还没完成，标预测依赖是对的，这里只核对第一节。
        val firstSection = stm32Week2.filter { it.id == "h6:weekend-stm32#0#0" }
        assertTrue("第二周应排到 STM32 第一节", firstSection.isNotEmpty())
        firstSection.forEach {
            assertFalse("前置真完成后不应再标预测依赖：\n${it.customSource}", it.customSource.contains("预测依赖"))
        }
    }

    // ---------- 6) 板卡 / 凭据类内容必须写明依赖 ----------

    @Test fun boardAndCredentialSectionsDeclareTheirDependency() {
        assertTrue(WeekendCourses.courses.count { c -> c.sections.any { it.needsBoard } } >= 1)
        assertTrue(WeekendCourses.courses.any { c -> c.sections.any { it.needsCredentials } })
        // 还没推进到那些段落时，材料里不能出现"已做过硬件实验"这种话。
        val p = project(saturday)
        weekendTasks(p).forEach {
            assertFalse("${it.id} 声称做过硬件实验", it.customSource.contains("已完成硬件实验"))
            assertFalse("${it.id} 声称做过真实模型调用", it.customSource.contains("真实模型调用已完成"))
        }
    }

    // ---------- 7) 身份稳定且互不合并 ----------

    @Test fun sixCoursesKeepDistinctStableIdentities() {
        val p = project(saturday)
        val ids = weekendTasks(p).map { it.id }
        assertEquals("拓展任务身份不能重复", ids.size, ids.distinct().size)
        val tracks = weekendTasks(p).map { FoundationHorizon.sourceField(it.customSource, "学习线") }.toSet()
        assertEquals("六门课必须是六条独立学习线", 6, tracks.size)
        tracks.forEach { assertFalse("不能映射成考研主线：$it", it in IntensiveSchedule.MATH_TRACKS + IntensiveSchedule.CS_TRACKS) }
        assertEquals("不能把拓展课挂到408学习线上", 0, weekendTasks(p).count { it.nodeId in IntensiveSchedule.CS_TRACKS })
        assertTrue("周六应该至少排到单片机", weekendTasks(p).any { it.nodeId == "weekend-mcu" })
    }

    // ---------- 8) 题卷绑定身份：缺卷如实，不借用别的卷 ----------

    @Test fun weekendUnitsBindByOwnIdentityAndAreNotFaked() {
        val s = snapshot(saturday)
        val p = FoundationHorizon.project(s, saturday)
        val assets = File(requireNotNull(System.getProperty("yanxu.assets")), "horizon_task_quizzes.json")
        val catalogText = assets.readText()
        val catalog = JsonParser.parseString(catalogText).asJsonObject.getAsJsonArray("papers")
            .map { it.asJsonObject.get("unitId").asString }.toSet()
        val catalogObj = HorizonQuizCatalog.parse(catalogText)
        val weekend = weekendTasks(p)
        assertTrue("代表周应有拓展任务可核对", weekend.isNotEmpty())
        weekend.forEach { task ->
            val unit = FoundationHorizon.sourceField(task.customSource, "单元")
            assertEquals("任务号必须与申报单元一致：${task.id}", "h6:$unit", task.id)
            val scope = TaskScopes.of(s, task)
            assertNotNull("${task.id} 应当能解析出自己的范围", scope)
            assertEquals("范围单元必须与申报单元一致", unit, scope!!.unitId)
            assertEquals("范围知识点必须是本门课自己的身份", task.nodeId, scope.nodeId)
            // 2026-10-23：一门课现在有多个小节、每个小节一份卷（weekend-mcu#0#0 与
            // weekend-mcu#1#0 节点前缀相同、单元不同），所以"同节点不同单元"不算借卷。
            // 真正要防的是**匹配到别的单元的卷**：按 App 自己的匹配口径，匹配结果必须
            // 就是它自己申报的那个单元；库里没有这一份时如实缺卷，不回退去借别的单元。
            val matched = catalogObj.match(scope, task)
            // 真正要防的是**匹配到别的单元的卷**：匹配不到就如实缺卷，不回退去借别的单元。
            assertTrue("${task.id} 不能匹配到别的单元的卷", matched == null || matched.unitId == unit)
            if (unit in catalog) {
                assertNotNull("${task.id} 库里已有自己的卷，就应当匹配上", matched)
                assertEquals("${task.id} 匹配到的必须是它自己的卷", unit, matched!!.unitId)
            }
            // 也不能解析到**别的课程**的卷：课程前缀必须还是自己这一门。
            val otherCourse = catalog.any { other ->
                other != unit && scope.nodeId == other.substringBefore('#') &&
                    other.substringBefore('#') != task.nodeId
            }
            assertFalse("${task.id} 不该解析到别的课程的卷", otherCourse)
        }
    }

    // ---------- 9) 缺正文不排：缺材料仅内部保留 ----------

    @Test fun materialCarriesTheFullTeachingTextOfEveryScheduledUnit() {
        val p = project(saturday)
        val weekend = weekendTasks(p)
        assertTrue("代表周应当有拓展任务", weekend.isNotEmpty())
        weekend.forEach { task ->
            val unit = FoundationHorizon.sourceField(task.customSource, "单元")
            val parts = unit.removePrefix(WeekendCourses.NODE_PREFIX).split("#")
            val course = WeekendCourses.byId[parts.getOrNull(0).orEmpty()]
            val section = course?.sections?.getOrNull(parts.getOrNull(1)?.toIntOrNull() ?: -1)
            assertNotNull("单元 $unit 应当能对回目录里的小节", section)
            assertTrue(
                "材料必须带完整教学正文，不能只有标题：$unit",
                task.customSource.contains(section!!.content)
            )
            assertTrue("材料应写明今天只读的目标：$unit", task.customSource.contains(section.objective))
        }
    }

    @Test fun everyCatalogUnitHasReadableContent() {
        val missing = WeekendCourses.courses.flatMap { course ->
            course.sections.withIndex()
                .filter { (_, section) -> !WeekendCourses.hasReadableContent(section) }
                .map { (i, _) -> "${course.id}#$i" }
        }
        assertTrue("周末单元必须都有可读教学正文；缺正文的单元：$missing", missing.isEmpty())
    }

    @Test fun aSectionWithoutReadableContentCountsAsMissingMaterialButAnUnconfirmedBoardDoesNot() {
        val blank = WeekendCourses.Section("空正文", "目标", "练习", "判据")
        assertFalse("没有正文的单元不算有可读材料", WeekendCourses.hasReadableContent(blank))
        assertTrue("写上正文才算有可读材料", WeekendCourses.hasReadableContent(blank.copy(content = "一段可读正文")))
        // 板卡/凭据没确认时**仍然**有真实可学的正文与题卷，照排，只是完成判据收窄。
        assertTrue(
            "板卡未确认不等于缺材料",
            WeekendCourses.hasReadableContent(blank.copy(content = "一段可读正文", needsBoard = true))
        )
        assertTrue(
            "凭据未确认不等于缺材料",
            WeekendCourses.hasReadableContent(blank.copy(content = "一段可读正文", needsCredentials = true))
        )
    }
}
