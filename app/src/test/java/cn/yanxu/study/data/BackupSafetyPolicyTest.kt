package cn.yanxu.study.data

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * 安全副本的命名、序号与留存策略（协议 §3）。
 * 纯逻辑，不依赖 Android：可直接由外部脚本按磁盘现文复算。
 */
class BackupSafetyPolicyTest {
    private fun copy(name: String, sequence: Long) = BackupSafetyPolicy.Copy(File("/tmp/$name"), sequence)

    @Test fun ownedNamesCarryAMonotonicSequenceAndUniqueSuffix() {
        val name=BackupSafetyPolicy.fileName(7L,1750000000000L,"11111111-2222-3333-4444-555555555555")
        assertEquals("before-restore-s7-1750000000000-11111111-2222-3333-4444-555555555555.zip",name)
        assertEquals(7L,BackupSafetyPolicy.sequenceOf(name))
        assertTrue(name.startsWith("before-restore-"));assertTrue(name.endsWith(".zip"))
    }

    @Test fun sameMillisecondNamesNeverCollide() {
        val first=BackupSafetyPolicy.fileName(1L,1750000000000L,"11111111-2222-3333-4444-555555555555")
        val second=BackupSafetyPolicy.fileName(2L,1750000000000L,"99999999-8888-7777-6666-555555555555")
        assertNotEquals(first,second)
    }

    @Test fun legacyNamesWithoutSequenceAreNotTreatedAsOwned() {
        assertNull(BackupSafetyPolicy.sequenceOf("before-restore-1750000000000.zip"))
        assertNull(BackupSafetyPolicy.sequenceOf("before-restore-s7-1750000000000.zip.part"))
        assertNull(BackupSafetyPolicy.sequenceOf("backup.zip"))
    }

    @Test fun retentionKeepsTheCurrentCopyEvenWhenItsClockIsWorse() {
        // 本轮副本序号最新，但文件时间被时钟回拨改旧，仍必须保留。
        val copies=listOf(copy("a.zip",1),copy("b.zip",2),copy("c.zip",3),copy("d.zip",4))
        val current=copies.last().file
        val kept=BackupSafetyPolicy.selectRetained(copies,current)
        assertEquals(3,kept.size)
        assertTrue("Current copy must survive retention",kept.any{it.file==current})
        assertTrue(kept.map{it.sequence}.containsAll(listOf(4L,3L,2L)))
    }

    @Test fun retentionConvergesToTheDocumentedLimitWithoutDeletingPriorCopiesSilently() {
        val copies=(1..7).map{copy("$it.zip",it.toLong())}
        val kept=BackupSafetyPolicy.selectRetained(copies,copies.last().file)
        assertEquals(BackupSafetyPolicy.MAX_COPIES,kept.size)
        assertEquals(listOf(7L,6L,5L),kept.map{it.sequence})
    }

    @Test fun retentionWithoutCurrentStillConverges() {
        val copies=(1..5).map{copy("$it.zip",it.toLong())}
        val kept=BackupSafetyPolicy.selectRetained(copies,null)
        assertEquals(BackupSafetyPolicy.MAX_COPIES,kept.size)
        assertEquals(listOf(5L,4L,3L),kept.map{it.sequence})
    }

    @Test fun retentionNeverReturnsMoreThanTheLimit() {
        val copies=listOf(copy("only.zip",1))
        assertEquals(1,BackupSafetyPolicy.selectRetained(copies,copies.first().file).size)
        assertEquals(0,BackupSafetyPolicy.selectRetained(emptyList(),null).size)
    }

    @Test fun ownedCopiesExcludeLegacyAndUnfinishedProducts() {
        // 收敛只针对本应用当前命名（带序号）的副本：旧格式副本与未完成产物都不参与。
        val files=listOf(
            File("/tmp/before-restore-s3-1750000000000-11111111-2222-3333-4444-555555555555.zip"),
            File("/tmp/before-restore-s4-1750000000000-99999999-8888-7777-6666-555555555555.zip"),
            File("/tmp/before-restore-1750000000000.zip"),
            File("/tmp/before-restore-s5-1750000000000-33333333-3333-3333-3333-333333333333.zip.part")
        )
        val owned=BackupSafetyPolicy.ownedCopies(files)
        assertEquals(listOf(3L,4L),owned.map{it.sequence})
    }
}
