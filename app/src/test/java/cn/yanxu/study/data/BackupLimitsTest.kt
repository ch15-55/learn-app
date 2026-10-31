package cn.yanxu.study.data

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class BackupLimitsTest {
    @Test fun inclusiveMetadataAndAttachmentBoundaries() {
        for(name in listOf("data.json","preferences.json","checksums.json")) {
            for(n in listOf(BackupLimits.MAX_METADATA_BYTES-1,BackupLimits.MAX_METADATA_BYTES))BackupLimits.checkEntry(name,n)
            assertThrows(IllegalArgumentException::class.java){BackupLimits.checkEntry(name,BackupLimits.MAX_METADATA_BYTES+1)}
        }
        for(name in listOf("pdf-materials/a.pdf","chat-files/a.png","evidence/a.jpg")) {
            for(n in listOf(32L*1024*1024-1,32L*1024*1024,32L*1024*1024+1,BackupLimits.MAX_ATTACHMENT_BYTES-1,BackupLimits.MAX_ATTACHMENT_BYTES))BackupLimits.checkEntry(name,n)
            assertThrows(IllegalArgumentException::class.java){BackupLimits.checkEntry(name,BackupLimits.MAX_ATTACHMENT_BYTES+1)}
        }
        assertEquals(BackupLimits.MAX_ATTACHMENT_BYTES,PdfLimits.MAX_PDF_BYTES)
    }

    @Test fun aggregateBoundaryIsInclusiveAndIndependentOfCompression() {
        BackupLimits.checkTotal(BackupLimits.MAX_TOTAL_BYTES-1)
        BackupLimits.checkTotal(BackupLimits.MAX_TOTAL_BYTES)
        assertThrows(IllegalArgumentException::class.java){BackupLimits.checkTotal(BackupLimits.MAX_TOTAL_BYTES+1)}
        assertThrows(IllegalArgumentException::class.java){BackupLimits.checkTotal(-1)}
    }

    @Test fun privateSafetyAllowsCurrentLargeStateWithoutChangingTheExternalContract() {
        val legalCurrent=3L*180*1024*1024+6
        assertThrows(IllegalArgumentException::class.java){BackupLimits.checkTotal(legalCurrent)}
        BackupLimits.checkTotal(legalCurrent,privateSafety=true)
        assertEquals(512L*1024*1024,BackupLimits.MAX_TOTAL_BYTES)
        // 内部上限必须能由公开常量复算，且等于导入侧可达的合法档案规模加元数据余量。
        assertEquals(PdfLimits.MAX_MATERIALS*BackupLimits.MAX_ATTACHMENT_BYTES+4*BackupLimits.MAX_METADATA_BYTES,BackupLimits.MAX_SAFETY_TOTAL_BYTES)
        assertEquals(100L*200*1024*1024+4L*32*1024*1024,BackupLimits.MAX_SAFETY_TOTAL_BYTES)
    }

    @Test fun privateSafetyStillHasFiniteTotalAndUnchangedIndividualLimits() {
        BackupLimits.checkTotal(BackupLimits.MAX_SAFETY_TOTAL_BYTES,privateSafety=true)
        assertThrows(IllegalArgumentException::class.java){BackupLimits.checkTotal(BackupLimits.MAX_SAFETY_TOTAL_BYTES+1,privateSafety=true)}
        assertThrows(IllegalArgumentException::class.java){BackupLimits.checkTotal(-1,privateSafety=true)}
        assertThrows(IllegalArgumentException::class.java){BackupLimits.checkEntry("pdf-materials/a.pdf",BackupLimits.MAX_ATTACHMENT_BYTES+1)}
        assertThrows(IllegalArgumentException::class.java){BackupLimits.checkEntry("data.json",BackupLimits.MAX_METADATA_BYTES+1)}
    }

    @Test fun spaceShortageIsRejectedBeforeAnyReplacementAndSaysWhichSideIsShort() {
        BackupLimits.checkFreeSpace(100L,100L)
        BackupLimits.checkFreeSpace(100L,101L)
        val error=assertThrows(IllegalArgumentException::class.java){BackupLimits.checkFreeSpace(200L,100L)}
        val message=error.message.orEmpty()
        assertTrue("Message must state space is short: $message",message.contains("空间不足"))
        assertTrue("Message must state the required side: $message",message.contains("需要"))
        assertTrue("Message must state the available side: $message",message.contains("可用"))
        assertTrue("Message must state the original data is untouched: $message",message.contains("原档案没有改动"))
    }

    @Test fun streamingDigestHasPositiveNegativeAndCancellationControls() {
        val dir=File("build/reliability-20261031/unit").apply{mkdirs()}
        val file=File(dir,"digest.bin")
        try {
            val data=ByteArray(192*1024+7){(it%251).toByte()}
            file.writeBytes(data)
            val expected=MessageDigest.getInstance("SHA-256").digest(data).joinToString(""){"%02x".format(it)}
            var chunks=0
            assertEquals(expected,BackupLimits.sha256(file){chunks++})
            assertTrue(chunks>3)
            file.appendBytes(byteArrayOf(1))
            assertNotEquals(expected,BackupLimits.sha256(file))
            assertThrows(java.util.concurrent.CancellationException::class.java){BackupLimits.sha256(file){throw java.util.concurrent.CancellationException("synthetic cancel")}}
        } finally {file.delete()}
    }
}
