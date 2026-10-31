package cn.yanxu.study

import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import cn.yanxu.study.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** 与 Release228UpgradeDeviceTest 的六类逐身份检查配合；旧正式包上只调用旧有 API。 */
class ReliabilityUpgradeDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<YanXuApp>()
    private fun hash(file:File):String {
        val md=MessageDigest.getInstance("SHA-256")
        file.inputStream().use{input->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;md.update(b,0,n)}}
        return md.digest().joinToString(""){"%02x".format(it)}
    }
    private fun pages(file:File)=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use{fd->PdfRenderer(fd).use{it.pageCount}}
    private val expected get()=File(app.filesDir,"reliability-upgrade-pdf.json")

    @Test fun seedAttachmentOnPreviousRelease()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator();require(!expected.exists())
        val source=File(app.cacheDir,"reliability-upgrade-source.pdf")
        try {
            LargePdfBackupDeviceTest().pdf(source,33L*1024*1024+1)
            assertEquals(1,pages(source))
            val material=app.repository.importPdf(Uri.fromFile(source),"升级合成附件")
            expected.writeText(app.repository.gson.toJson(mapOf("material" to material,"sha256" to hash(source),"bytes" to source.length())))
            println("UPGRADE_PDF_SEED id=${material.id} bytes=${source.length()} sha256=${hash(source)} pages=1 read=1 expected=1 omitted=0")
        } finally {source.delete()}
    }

    @Test fun verifyAttachmentAfterUpgradeOrProcessRestart()=runBlocking(Dispatchers.IO) {
        DeviceGuard.requireOwnedEmulator()
        val raw=com.google.gson.JsonParser.parseString(expected.readText()).asJsonObject
        val material=app.repository.gson.fromJson(raw.getAsJsonObject("material"),PdfMaterial::class.java)
        val actual=app.repository.snapshot().pdfMaterials().single{it.id==material.id}
        assertEquals(material,actual)
        val file=File(app.filesDir,"pdf-materials/${actual.fileName}")
        assertEquals(raw.get("bytes").asLong,file.length());assertEquals(raw.get("sha256").asString,hash(file));assertEquals(1,pages(file))
        println("UPGRADE_PDF_VERIFY id=${actual.id} sha256=${hash(file)} read=4 expected=4 omitted=0 pid=${android.os.Process.myPid()}")
    }
}
