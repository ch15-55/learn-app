package cn.yanxu.study.engine

import org.junit.Assert.*
import org.junit.Test

class BlockProtectionTest {
    @Test fun `non splittable long reading waits for a whole block`() {
        assertFalse(BlockPolicy.fitsWholeBlock(target = 90, slot = 60, splittable = false))
        assertFalse(BlockPolicy.fitsWholeBlock(target = 45, slot = 30, splittable = false))
        assertTrue(BlockPolicy.fitsWholeBlock(target = 90, slot = 90, splittable = false))
        assertTrue(BlockPolicy.fitsWholeBlock(target = 45, slot = 50, splittable = false))
    }

    @Test fun `short content and splittable steps may use fragments`() {
        assertTrue(BlockPolicy.fitsWholeBlock(target = 30, slot = 20, splittable = false))
        assertTrue(BlockPolicy.fitsWholeBlock(target = 90, slot = 20, splittable = true))
    }

    @Test fun `custom minimum whole block is respected`() {
        assertFalse(BlockPolicy.fitsWholeBlock(target = 60, slot = 40, splittable = false, minWhole = 60))
        assertTrue(BlockPolicy.fitsWholeBlock(target = 60, slot = 60, splittable = false, minWhole = 60))
    }
}
