package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/** 1.7.11 可以离线重放的规则。不代替按钮、安装包和设备测试。 */
class Deep1711RulesTest {
    private val day = LocalDate.of(2026, 10, 19)
    private val gson = Gson()

    @Test fun finishedSectionArchivesItsPlaceAndDoesNotInventTheNextNumber() {
        val old = BookProgress("cs-118", locator = "1.1最后一页", nextExercise = "21", sectionIndex = 0, locatorSection = 0)
        val advanced = old.commitSection(0, true, 2)
        assertEquals(1, advanced.sectionIndex)
        assertEquals(1, advanced.locatorSection)
        assertEquals("", advanced.locator)
        assertEquals("", advanced.nextExercise)
        val archived = advanced.archivedSections().single()
        assertEquals(0, archived.first)
        assertEquals("1.1最后一页", archived.second)
        assertEquals("21", archived.third)
        val again = advanced.commitSection(0, true, 2, locator = "1.1最后一页", nextExercise = "21")
        assertEquals(1, again.sectionIndex)
        assertEquals("", again.locator)
        assertEquals("", again.nextExercise)
        val node = SyllabusNode("math-016", "math", "custom:math", "中值定理", "高等数学", "", "辅助函数", "配套练习", 4, "张宇", "", 16)
        val practice = StudyMaterials.assignment(node, 30, 2, advanced).practice
        assertFalse(practice.contains("从第21题"))
        assertFalse(practice.contains("从第1题"))
        assertTrue(practice.contains("从第一道未做题"))
    }

    @Test fun lastSectionKeepsItsOwnLocator() {
        val done = BookProgress("x", locator = "末页", nextExercise = "9").afterSectionCompleted(1)
        assertEquals(1, done.sectionIndex)
        assertTrue(done.sectionFinished)
        assertEquals("末页", done.locator)
        assertEquals("9", done.nextExercise)
        assertEquals("末页", done.archivedSections().single().second)
    }

    @Test fun pageTurnDoesNotChangeScopeButSectionVocabularyAndArticleDo() {
        val task = LearningTask(
            "h6:math-016#0", "math-016", day.toString(), "中值定理", 30, "基础",
            customSource = "书籍：张宇\n今天只读：从书签第3页继续\n今天只做：从第4题起\n单元：math-016#0\n小节：辅助函数\n目标：构造辅助函数"
        )
        val base = BookProgress("math-016", locator = "第3页", nextExercise = "4", sectionIndex = 0, locatorSection = 0)
        assertEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(task, base.copy(locator = "第4页", nextExercise = "8")))
        assertNotEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(task, base.copy(sectionIndex = 1)))
        assertNotEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(task, base.copy(vocabulary = "a=b")))
        assertNotEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(task, base.copy(passage = "另一篇文章")))
        val moved = task.copy(date = day.plusDays(3).toString())
        assertEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(moved, base))
        val other = task.copy(customSource = task.customSource.replace("单元：math-016#0", "单元：math-016#1"))
        assertNotEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(other, base))
        assertTrue(stableQuizScope(task.customSource).contains("今天只读"))
        assertTrue(stableQuizScope(task.customSource).contains("单元：math-016#0"))
        val turned = task.copy(customSource = task.customSource.replace("第3页", "第9页").replace("第4题", "第12题"))
        assertEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(turned, base))
        val switched = task.copy(customSource = task.customSource.replace("从书签第3页继续", "只辨别拉格朗日中值定理的端点差商").replace("从第4题起", "拉格朗日端点差商判断"))
        assertNotEquals(quizScopeFingerprint(task, base), quizScopeFingerprint(switched, base))
    }

    @Test fun unknownExerciseNumberIsBlankAndZeroIsNotAQuestion() {
        assertNull(nextExerciseError(""))
        assertNull(nextExerciseError("21"))
        assertNotNull(nextExerciseError("0"))
        assertNotNull(nextExerciseError("-3"))
        assertNotNull(nextExerciseError("1.5"))
        assertNotNull(nextExerciseError("100000"))
    }

    @Test fun legacyFingerprintUsesTheOldMaterialAndLocator() {
        val task = LearningTask("h6:cs-118#0", "cs-118", day.toString(), "旧卷", 25, customSource = "书籍：王道\n单元：cs-118#0")
        val progress = BookProgress(task.nodeId, locator = "1.1实际原书签")
        val raw = listOf(task.nodeId, task.customSource, progress.book, progress.edition, progress.sectionIndex.toString(), progress.locator, progress.vocabulary, progress.passage).joinToString("\u0001")
        val expected = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)).take(8).joinToString("") { "%02x".format(it) }
        assertEquals(expected, legacyQuizFingerprint(task, progress))
        assertNotEquals(expected, quizScopeFingerprint(task, progress))
    }

    @Test fun anotherBookOrGoalCannotReuseTheSameUnit() {
        val node = SyllabusNode("math-016", "math", "chapter-2", "中值定理", "高数", "math-015", "定理条件与辅助函数构造", "练习", 5, "张宇", "", 16)
        val same = LearningTask("h6:math-016#0", "math-016", day.toString(), "卷", 30, "基础", customSource = "书籍：${OwnedBooks.book("math-016")}\n目标：定理条件与辅助函数构造\n单元：math-016#0")
        val other = same.copy(customSource = "书籍：另一份自备材料\n目标：本次只读拉格朗日定理的端点差商，不学罗尔和辅助函数\n单元：math-016#0")
        assertTrue(quizMaterialMatches(same, node))
        assertFalse(quizMaterialMatches(other, node))
        assertTrue(quizMaterialMatches(same.copy(customSource = "单元：math-016#0"), node))
    }

    @Test fun catalogMatchesUnitNodeAndKindAndRejectsAStranger() {
        val file = listOf(
            File("src/main/assets/horizon_task_quizzes.json"),
            File("app/src/main/assets/horizon_task_quizzes.json")
        ).first { it.isFile }
        val catalog = HorizonQuizCatalog.parse(file.readText())
        assertTrue(catalog.papers.size >= 100)
        val paper = catalog.papers.first { it.taskId == "h6:math-016#0" }
        assertEquals(5, paper.questions.size)
        assertTrue(paper.questions[3].explanation.contains("f(x)≡1"))
        assertTrue(paper.questions.all { it.coversCurrent == true })
        val task = LearningTask(paper.taskId, paper.nodeId, day.toString(), "卷", 30, paper.kind, customSource = "单元：${paper.unitId}")
        assertEquals(paper.assessmentId, catalog.match(task)?.assessmentId)
        assertNull(catalog.match(task.copy(kind = "二轮")))
        assertNull(catalog.match(task.copy(nodeId = "math-999", customSource = "单元：missing#0")))
        assertNull(catalog.match(task.copy(id = "carry:abc")))
        val bank = QuizBank.parse(listOf(File("src/main/assets/task_quizzes.json"), File("app/src/main/assets/task_quizzes.json")).first { it.isFile }.readText())
        assertTrue(catalog.papers.flatMap { it.questions }.none { question -> bank.nodes.values.flatten().any { it.id == question.id } })
    }

    @Test fun recordedWordsAreReviewedAndNewWordsStayUnlearnedUntilRecorded() {
        val node = SyllabusNode("english-129", "english", "english", "词汇", "英语", "", "词汇", "词表", 4, "词汇", "", 1)
        val windows = (1..7).map { StudyAvailability("win-$it", it, 8 * 60, 22 * 60) }
        fun project(versions: List<StudyPlanVersion>) = FoundationHorizon.project(StudySnapshot(
            profiles = listOf(UserProfile(startDate = day.toString(), dailyMinutes = 40, onboarded = true, semesterStart = "2026-09-07", politicsStart = "2099-01-01")),
            goals = listOf(ExamGoal(examDate = "2027-12-25", provisional = true)),
            nodes = listOf(node),
            availability = windows,
            versions = versions
        ), day)
        val empty = project(emptyList()).tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-vocabulary" && it.kind == "复习" }
        assertTrue(empty.any { it.customSource.contains("不把它们记成已经背完") })
        assertTrue(empty.none { it.customSource.contains("只复习已经记录的这些词") })
        assertTrue(empty.all { it.minutes >= 15 })
        val recorded = StudyPlanVersion("book-progress:english-129", 0, 6, gson.toJson(BookProgress("english-129", vocabulary = "meticulous=细致的\nambiguous=含糊的")))
        val known = project(listOf(recorded)).tasks.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-vocabulary" && it.kind == "复习" }
        assertTrue(known.any { it.customSource.contains("meticulous") && it.customSource.contains("ambiguous") && it.customSource.contains("只复习已经记录的这些词") && it.customSource.contains("没有新的真实记录就不增加已学词数") })
        assertTrue(known.none { it.customSource.contains("已经背完") })
        val dates = known.map { LocalDate.parse(it.date) }.distinct().sorted()
        dates.zipWithNext().forEach { (a, b) -> assertTrue("$a -> $b", ChronoUnit.DAYS.between(a, b) <= 10) }
        val paper = vocabularyQuestions(known.first().id, 0, BookProgress("english-129", vocabulary = "meticulous=细致的\nambiguous=含糊的"), Random(3))
        assertEquals(5, paper.size)
        paper.forEach { it.validate() }
        assertEquals(5, paper.map { it.id }.distinct().size)
        val correct = paper.flatMap { q -> q.answers.map { q.options[it] } }
        assertTrue(correct.all { it == "meticulous" || it == "ambiguous" || it == "细致的" || it == "含糊的" })
        assertTrue(vocabularyQuestions("none", 0, BookProgress("english-129"), Random(1)).isEmpty())
    }

    @Test fun bundledTimetableKeepsWeeklyVocabularyAndMatchesRealPapers() {
        val nodes = JsonParser.parseReader(asset("curriculum.json").reader()).asJsonObject.getAsJsonArray("nodes").map { gson.fromJson(it, SyllabusNode::class.java) }
        val preset = JsonParser.parseReader(asset("personal_timetable.json").reader()).asJsonObject
        val periods = preset.getAsJsonArray("periodPairs").map { val row = it.asJsonArray; PeriodTime(row[0].asInt, row[1].asInt) }
        val courses = personalCourseRows(preset, periods)
        val windows = (1..7).map { StudyAvailability("win-$it", it, 8 * 60, 22 * 60) }
        val snap = StudySnapshot(
            profiles = listOf(UserProfile(startDate = day.toString(), dailyMinutes = 180, onboarded = true, semesterStart = "2026-09-07", politicsStart = "2027-07-01")),
            goals = listOf(ExamGoal(examDate = "2027-12-25", provisional = true)),
            nodes = nodes,
            courses = courses,
            availability = windows
        )
        val projected = FoundationHorizon.project(snap, day)
        val visible = projected.tasks.filter { it.date <= FoundationHorizon.ROUND_ONE_END }
        assertTrue(visible.none { it.date > FoundationHorizon.ROUND_ONE_END })
        assertTrue(visible.all { it.minutes >= 15 })
        val vocab = visible.filter { FoundationHorizon.sourceField(it.customSource, "学习线") == "english-vocabulary" && it.kind == "复习" }
        val dates = vocab.map { LocalDate.parse(it.date) }.distinct().sorted()
        val maxGap = dates.zipWithNext().maxOfOrNull { (a, b) -> ChronoUnit.DAYS.between(a, b) } ?: 999
        val catalog = HorizonQuizCatalog.parse(asset("horizon_task_quizzes.json").readText())
        val matched = visible.filter { catalog.match(it) != null }
        val stranger = LearningTask("h6:not-in-catalog#0", "not-in-catalog", day.toString(), "无卷", 30, "基础", customSource = "单元：not-in-catalog#0")
        assertNull(catalog.match(stranger))
        val light = FoundationHorizon.project(snap.copy(profiles = listOf(snap.profile.copy(dailyMinutes = 25))), day)
        val lightVocab = light.tasks.filter { it.date <= FoundationHorizon.ROUND_ONE_END && FoundationHorizon.sourceField(it.customSource, "学习线") == "english-vocabulary" && it.kind == "复习" }
        val lightDates = lightVocab.map { LocalDate.parse(it.date) }.distinct().sorted()
        val lightGap = lightDates.zipWithNext().maxOfOrNull { (a, b) -> ChronoUnit.DAYS.between(a, b) } ?: 999
        assertTrue("visible=${visible.size} matched=${matched.size} vocab=${vocab.size} minutes=${vocab.sumOf { it.minutes }} maxGap=$maxGap light=${lightVocab.size}/$lightGap", vocab.size > 8 && maxGap <= 10 && matched.isNotEmpty() && lightVocab.size > 8 && lightGap <= 10 && lightVocab.all { it.minutes >= 15 })
        assertTrue(matched.all { catalog.match(it)!!.questions.size == 5 && catalog.match(it)!!.questions.all { q -> q.coversCurrent == true } })
    }

    @Test fun vocabularyCorrectAnswerIsNotPinnedToOptionA() {
        val progress = BookProgress("english-129", vocabulary = "alpha=第一\nbeta=第二\ngamma=第三\ndelta=第四\nepsilon=第五")
        val first = vocabularyQuestions("task", 0, progress, Random(7))
        val again = vocabularyQuestions("task", 0, progress, Random(7))
        assertEquals(first.map { it.options to it.answers }, again.map { it.options to it.answers })
        assertTrue(first.any { it.answers != listOf(0) })
        assertTrue(first.none { it.prompt.contains("哪些词出现") })
        first.forEach { q ->
            q.validate()
            assertEquals(4, q.options.distinct().size)
            val picked = q.answers.map { q.options[it] }
            assertTrue(picked.any { it == "第一" || it == "第二" || it == "第三" || it == "第四" || it == "第五" || it.startsWith("alpha") || it == "alpha" || it == "beta" || it == "gamma" || it == "delta" || it == "epsilon" })
        }
    }

    @Test fun namedQuestionCorrectionsAreInThePackagedCatalog() {
        val catalog = HorizonQuizCatalog.parse(asset("horizon_task_quizzes.json").readText())
        fun q(id: String) = catalog.papers.flatMap { it.questions }.first { it.id == id }
        val interval = q("h6-2027-01-01-math-001-r2-q1")
        assertFalse(interval.explanation.contains("多出边界外的整段"))
        assertTrue(interval.explanation.contains("只多两个端点"))
        val bound = q("h6-2027-01-01-math-001-r2-q2")
        assertFalse(bound.explanation.contains("3+5+5=14"))
        assertTrue(bound.explanation.contains("3+5+5=13"))
        val distance = q("h6-2027-01-01-math-001-r2-q3")
        assertTrue(distance.explanation.contains("(-1,1)") || distance.explanation.contains("(−1,1)"))
        assertFalse(distance.explanation.contains("得到的是 |x|<1 的解"))
        val clock = q("h6-2026-10-26-cs-097-1-q2")
        assertFalse(clock.explanation.contains("频率多了一个数量级"))
        assertTrue(clock.explanation.contains("4 倍"))
        val matrix = q("h6-2027-01-26-math-050-s0-q4")
        assertFalse(matrix.explanation.contains("BA 的形状"))
        assertTrue(matrix.explanation.contains("3×3"))
        val layer = q("h6-2026-10-28-cs-118-1-q1")
        assertFalse(layer.options[0].contains("每一层给上层"))
        assertTrue(layer.options[layer.answers.single()].contains("物理层不再加首部"))
        val words = q("h6-2026-10-25-english-129-r2-q5")
        assertTrue(words.options.none { it.contains("先遮住释义") })
        assertTrue(words.options.any { it.contains("export") })
    }

    private fun asset(name: String) = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.isFile }
}
