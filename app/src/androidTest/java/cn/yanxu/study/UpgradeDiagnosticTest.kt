package cn.yanxu.study

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yanxu.study.data.Repository
import cn.yanxu.study.data.StudyDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * 诊断用：在设备上对“升级前留下的真实库”调用一次 initialize，
 * 把失败堆栈原样写到外部目录，避免只看一句被映射过的中文提示猜原因。
 */
@RunWith(AndroidJUnit4::class)
class UpgradeDiagnosticTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun initializeOnSeededDatabase() {
        val out = StringBuilder()
        val db = Room.databaseBuilder(context, StudyDatabase::class.java, "yanxu.db").build()
        val repo = Repository(context, db)
        val result = runCatching { runBlocking { repo.initialize() } }
        if (result.isSuccess) {
            out.appendLine("initialize OK")
        } else {
            val sw = StringWriter()
            result.exceptionOrNull()!!.printStackTrace(PrintWriter(sw))
            out.appendLine("initialize FAILED")
            out.appendLine(sw.toString())
        }
        db.close()
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        File(dir, "upgrade-diagnostic.txt").writeText(out.toString())
    }
}
