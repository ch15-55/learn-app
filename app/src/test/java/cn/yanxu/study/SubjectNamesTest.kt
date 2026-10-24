package cn.yanxu.study

import cn.yanxu.study.engine.WeekendCourses
import cn.yanxu.study.ui.subjectNames
import org.junit.Assert.assertEquals
import org.junit.Test

class SubjectNamesTest {
    @Test fun everyWeekendCourseHasItsDisplaySubject() {
        val nodes = WeekendCourses.syllabusNodes()
        assertEquals(6, nodes.size)
        nodes.forEach { node -> assertEquals(WeekendCourses.PARENT, subjectNames[node.subjectId]) }
    }
}
