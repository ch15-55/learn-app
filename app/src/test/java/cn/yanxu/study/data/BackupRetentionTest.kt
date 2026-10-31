package cn.yanxu.study.data

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class BackupRetentionTest {
    @Test fun retainedExportsAtTheSameClockInstantCannotOverwriteEachOther() {
        val dir=File("build/reliability-20261031/held-${UUID.randomUUID()}").apply{mkdirs()}
        val first=File(dir,heldExportFileName("backup","zip",1000,"first"))
        val second=File(dir,heldExportFileName("backup","zip",1000,"second"))
        try {
            first.writeText("original verified backup")
            second.writeText("next verified backup")
            assertNotEquals(first,second)
            assertEquals("original verified backup",first.readText())
            assertTrue(isHeldExport(first) && isHeldExport(second))
        } finally {first.delete();second.delete();dir.delete()}
    }

    @Test fun clockRollbackCannotPruneTheJustVerifiedBackup() {
        val dir=File("build/reliability-20261031/retention-${UUID.randomUUID()}").apply{mkdirs()}
        val files=(1..4).map{i->File(dir,"$i.zip").apply{writeText("synthetic");assertTrue(setLastModified(i*1000L))}}
        try {
            val current=files.first()
            assertTrue("Negative control must reproduce old pruning",files.sortedByDescending{it.lastModified()}.drop(3).contains(current))
            val removed=backupRetentionRemovals(files,current)
            assertEquals(listOf(files[1]),removed);assertFalse(removed.contains(current))
            assertEquals(3,files.size-removed.size)
            assertTrue(backupRetentionRemovals(files.take(2),current).isEmpty())
        } finally {files.forEach{it.delete()};dir.delete()}
    }
}
