package cn.yanxu.study.data

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class BackupAttachmentsTest {
    @Test fun corruptPdfRecordsFailBeforeAnyReferenceRewrite() {
        for(raw in listOf("{broken", "null", "{}", "[null]")) {
            val row=StudyPlanVersion("pdf-materials",1,1,raw)
            assertThrows("Must not keep invalid raw metadata: $raw",IllegalArgumentException::class.java) {
                rewritePdfRecords(listOf(row),mapOf("pdf-materials/old.pdf" to "new.pdf"),emptySet())
            }
        }
    }

    @Test fun validPdfRewritePreservesIdentityAndOnlyOmitsExplicitlyListedFiles() {
        val materials=listOf(PdfMaterial("keep","保留","old.pdf",2),PdfMaterial("omit","原先缺损","missing.pdf",1))
        val unrelated=StudyPlanVersion("task-note-draft:t",1,1,"original study draft")
        val row=StudyPlanVersion("pdf-materials",1,1,Gson().toJson(materials))
        val result=rewritePdfRecords(listOf(row,unrelated),mapOf("pdf-materials/old.pdf" to "new.pdf"),setOf("pdf-materials/missing.pdf"))
        assertEquals(unrelated,result.last())
        val restored=Gson().fromJson(result.first().description,Array<PdfMaterial>::class.java).toList()
        assertEquals(listOf(materials.first().copy(fileName="new.pdf")),restored)
        assertEquals(listOf(unrelated),rewritePdfRecords(listOf(unrelated),emptyMap(),emptySet()))
    }
}
