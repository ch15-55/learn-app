package cn.yanxu.study.data

import org.junit.Assert.*
import org.junit.Test

/**
 * 可用时间模板 v2 的迁移回归。
 *
 * 关注四件事：
 * 1. 旧方案内置播种的短窗口（每天 180 分钟）被新模板替换，每天的可排时间明显变大；
 * 2. 用户自己设定的行（学习窗口、休息日）原样保留，不被删、不被改时段；
 * 3. 迁移幂等：重复执行结果相同，不产生重复行；
 * 4. 迁移不触碰其它天的用户行。
 */
class AvailabilityTemplateTest {

    /** 旧方案内置播种的默认行：`1-a`…`7-c`，每天 09:00–12:00 / 14:00–17:00 / 19:00–21:00。 */
    private fun legacyRows(): List<StudyAvailability> = (1..7).flatMap { day ->
        listOf(
            StudyAvailability("$day-a", day, 540, 720),
            StudyAvailability("$day-b", day, 840, 1020),
            StudyAvailability("$day-c", day, 1140, 1260)
        )
    }

    private fun userRows(): List<StudyAvailability> = listOf(
        StudyAvailability("window-3-0", 3, 600, 660),
        StudyAvailability("rest-6", 6, 0, 1440, true)
    )

    @Test fun `旧播种行被新模板替换，每天的可排时间明显大于 180 分钟`() {
        val migrated = AvailabilityTemplate.migrate(legacyRows())

        // 旧的短窗口行全部换掉。
        assertTrue("旧模板行不该继续存在", migrated.none { AvailabilityTemplate.isLegacySeeded(it.id) })
        assertEquals(21, migrated.size)
        assertTrue(migrated.all { AvailabilityTemplate.isTemplate(it.id) })

        // 每天的真实可排时间明显大于旧的 180 分钟。
        for (day in 1..7) {
            val minutes = AvailabilityTemplate.mergedMinutes(migrated, day)
            assertTrue("周$day 只有 $minutes 分钟，仍被旧上限卡住", minutes > AvailabilityTemplate.LEGACY_DAILY_MINUTES)
            assertTrue("周$day 的 $minutes 分钟仍然太少", minutes >= 600)
        }
    }

    @Test fun `只增不减：新的可用时间完整覆盖旧窗口`() {
        val migrated = AvailabilityTemplate.migrate(legacyRows())
        for (legacy in legacyRows()) {
            val covering = migrated.filter { it.dayOfWeek == legacy.dayOfWeek }
                .any { it.startMinute <= legacy.startMinute && it.endMinute >= legacy.endMinute }
            assertTrue("周${legacy.dayOfWeek} 的 ${legacy.id} 没有被新窗口覆盖", covering)
        }
    }

    @Test fun `用户自定义行原样保留，不被删除也不被改时段`() {
        val migrated = AvailabilityTemplate.migrate(legacyRows() + userRows())

        assertTrue("用户的学习窗口被改动了", migrated.contains(StudyAvailability("window-3-0", 3, 600, 660)))
        assertTrue("用户的休息日被改动了", migrated.contains(StudyAvailability("rest-6", 6, 0, 1440, true)))

        // 用户自己设的窗口与新模板可以并存，引擎会合并相邻/重叠窗口。
        val day3 = migrated.filter { it.dayOfWeek == 3 }
        assertTrue(day3.any { it.id == "window-3-0" })
        assertTrue("同一天应当还有新模板的行", day3.any { AvailabilityTemplate.isTemplate(it.id) })

        // 休息日当天仍然不排学习。
        assertEquals(0, AvailabilityTemplate.mergedMinutes(migrated, 6))
    }

    @Test fun `迁移幂等：连续调用两次结果相同，不产生重复行`() {
        val once = AvailabilityTemplate.migrate(legacyRows() + userRows())
        val twice = AvailabilityTemplate.migrate(once)
        val thrice = AvailabilityTemplate.migrate(twice)

        assertEquals(once, twice)
        assertEquals(twice, thrice)
        assertEquals("出现了重复行", once.size, once.map { it.id }.distinct().size)
        assertEquals(once, AvailabilityTemplate.migrate(legacyRows() + userRows()))
    }

    @Test fun `迁移不触碰其它天的用户行`() {
        val extra = listOf(
            StudyAvailability("window-5-2", 5, 1200, 1230),
            StudyAvailability("rest-2", 2, 0, 1440, true)
        )
        val migrated = AvailabilityTemplate.migrate(legacyRows() + userRows() + extra)

        extra.forEach { row ->
            assertTrue("周${row.dayOfWeek} 的 ${row.id} 被改动了", migrated.contains(row))
        }
        // 其它天的用户行既没被删，也没被换成别的时段。
        assertEquals(1, migrated.count { it.id == "window-5-2" })
        assertEquals(1, migrated.count { it.id == "rest-2" })
        assertEquals(1, migrated.count { it.id == "window-3-0" })
        assertEquals(1, migrated.count { it.id == "rest-6" })
    }

    @Test fun `默认模板不替用户决定休息日`() {
        assertTrue("默认模板不该带整天休息的行", AvailabilityTemplate.defaults().none { it.rest })
        assertTrue(AvailabilityTemplate.defaults().all { it.dayOfWeek in 1..7 && it.startMinute < it.endMinute })
    }

    @Test fun `用户自己管理的某一天不会被自动补进默认模板`() {
        val onlyUser = listOf(StudyAvailability("window-1-0", 1, 420, 1200))
        assertEquals(onlyUser, AvailabilityTemplate.migrate(onlyUser))
    }

    @Test fun `空的可用时段不会被凭空塞进一套时间`() {
        assertTrue(AvailabilityTemplate.migrate(emptyList()).isEmpty())
    }
}
