package cn.yanxu.study.ui

import org.junit.Assert.*
import org.junit.Test

class EntryRoutesTest {
    @Test fun allSixExistingToolLinksKeepTheirFeatureIdentity() {
        val expected=listOf("hub/search","hub/cards","hub/books","hub/milestones","hub/today-books","hub/tools")
        assertEquals(expected,(0..5).map(EntryRoutes::hub))
        assertEquals("hub/search",EntryRoutes.hub(-1))
        assertEquals("hub/tools",EntryRoutes.hub(99))
    }
    @Test fun everyMenuTargetExistsAndIsUniqueWithinItsParent() {
        assertEquals(EntryRoutes.specs.size,EntryRoutes.specs.map{it.route}.toSet().size)
        EntryRoutes.menus.forEach { (parent,groups)->
            val targets=groups.flatMap{it.routes}
            assertEquals(parent,targets.size,targets.toSet().size)
            targets.forEach {assertTrue(EntryRoutes.spec(it).title.isNotBlank())}
        }
    }
    @Test fun onlyFourRootDestinationsOwnTheBottomNavigation() {
        assertEquals(setOf("today","plan","review","me"),EntryRoutes.top)
        assertFalse(EntryRoutes.top.contains("hub/search"))
        assertFalse(EntryRoutes.top.contains("me/theme"))
    }
    @Test fun searchAndFiltersRestoreButEntityIdsAndEditorsDoNotReuseAnotherDraft() {
        assertTrue(EntryRoutes.restorable("plan/knowledge"))
        assertTrue(EntryRoutes.restorable("wrong/bank"))
        assertFalse(EntryRoutes.restorable("task/one"))
        assertFalse(EntryRoutes.restorable("task/two"))
        assertFalse(EntryRoutes.restorable("me/profile"))
    }
}
