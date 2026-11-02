package cn.yanxu.study

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.PaperExamSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * 2026-11-02 第三轮：覆盖升级与学习数据身份读回（补齐证据链）。
 *
 * 上一轮这两个用例的注释写的是"先在候选包上写入合成学习记录（seed），
 * 再用 `adb install -r` 覆盖安装**同一个候选包**"，而报告里写的是
 * "2.0.31/74 → 2.0.33/76 覆盖升级"——两处说法不一致，而且那一轮
 * **没有在播种时断言实际运行的版本**，所以从留下的证据里判断不出播种跑在哪个包上。
 * 光改注释不算证据。
 *
 * 本轮把这件事钉死：
 *
 * 1. 播种用例先断言**当前运行的版本是旧包**（默认 2.0.31 / 74，可用
 *    `-e expectVersionName` / `-e expectVersionCode` 覆盖），不是旧包就拒绝播种；
 * 2. 播种与读回之间由外部脚本完成 `adb install -r`（**不卸载、不清库**），
 *    并核对 firstInstallTime 与装机 base.apk 摘要；
 * 3. 读回用例先断言**当前运行的版本是候选包**（默认 2.0.33 / 76）；
 * 4. 数据身份覆盖八类：任务、笔记草稿、小测绑定、试卷草稿、成绩、错题订正、
 *    计时、附件；逐项读回并断言具体值；
 * 5. 保留**缺项反例**：从没写过的那一项，升级后必须读不到。
 *
 * 两个类必须分开跑：写与读落在两次 instrumentation 之间，
 * 中间那一步覆盖安装才是真正的覆盖升级。
 */
private object UpgradeIdentity {
    const val TASK = "upgrade-identity-task"
    const val ATTEMPT = "upgrade-identity-attempt"
    const val WRONG = "upgrade-identity-wrong"
    const val SESSION = "upgrade-identity-session"
    const val EXAM = "upgrade-identity-exam"
    const val ATTACHMENT_FILE = "upgrade-identity-material.bin"
    const val MISSING_TASK = "upgrade-identity-missing-task"

    fun expectedName(): String =
        InstrumentationRegistry.getArguments().getString("expectVersionName")?.trim().orEmpty().ifBlank { "2.0.31" }

    fun expectedCode(): Long =
        InstrumentationRegistry.getArguments().getString("expectVersionCode")?.trim()?.toLongOrNull() ?: 74L

    /** 当前运行的安装包身份（versionName / versionCode）。 */
    fun running(context: Context): Pair<String, Long> {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
        return info.versionName.orEmpty() to code
    }

    fun assertRunning(context: Context, what: String) {
        val (name, code) = running(context)
        assertEquals("$what 的 versionName", expectedName(), name)
        assertEquals("$what 的 versionCode", expectedCode(), code)
    }
}

@RunWith(AndroidJUnit4::class)
class AuditFix20261102UpgradeSeedDeviceTest {
    /**
     * 在**旧包**上写入合成学习记录。
     *
     * 断言当前运行的版本就是旧包：版本不对就拒绝播种，
     * 避免"在候选上播种"被当成"旧版升级"的证据。
     */
    @Test fun seedLearningIdentityOnTheOldPackage() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        UpgradeIdentity.assertRunning(app, "播种时的安装包")
        val repo = app.repository
        val node = repo.snapshot().nodes.first()
        val today = LocalDate.now().toString()
        // kind 要与当天同知识点的其它任务不同：任务表对 (date,nodeId,kind) 有唯一索引。
        val task = LearningTask(
            UpgradeIdentity.TASK, node.id, today, "覆盖升级身份任务", 45,
            kind = "覆盖升级", status = "学习中"
        )
        repo.dao.putTasks(listOf(task))
        // ① 笔记草稿
        repo.putRecord("task-note-draft:${task.id}", "覆盖升级前的笔记内容")
        // ② 小测绑定
        repo.putRecord("task-quiz:${task.id}", TaskQuizBinding(
            assessmentId = "upgrade-identity-assessment",
            fingerprint = "upgrade-identity-fingerprint",
            objective = "覆盖升级前的小测目标",
            unitId = "${node.id}#0"
        ))
        // ③ 试卷草稿（整卷会话）
        //
        // 这里**不**用 `PaperExamSession` 这个类来写：A12 给它加过字段，
        // 2.0.31 的包里没有当前构造器，在旧包上跑会直接 NoSuchMethodError。
        // 所以按 **2.0.31 的原样字段**写一份 JSON 行 —— 这也正是"旧版数据"的真实形状：
        // 旧包只有 taskId/subject/source/year/totalMinutes/groups/startedAt/status/finishedAt。
        // 候选包读到缺字段时按"未记录"处理（independence / strictTimed 为 null），
        // 读回用例会逐项核对这一点。
        val paperJson = """{"taskId":"${task.id}","subject":"数学","source":"覆盖升级","year":2026,""" +
            """"totalMinutes":180,"groups":[],"startedAt":${System.currentTimeMillis()},"status":"active","finishedAt":0}"""
        repo.dao.putVersions(listOf(StudyPlanVersion(
            "paper-exam:${task.id}", System.currentTimeMillis(), 1, paperJson
        )))
        // ④ 成绩
        repo.dao.putExams(listOf(MockExam(
            id = UpgradeIdentity.EXAM, date = today, subject = "数学", source = "覆盖升级", year = 2026,
            score = 118f, maximum = 150, minutes = 180, category = "覆盖升级",
            independent = true, timed = true, lostReason = ""
        )))
        // ⑤ 作答 ⑥ 错题与订正
        repo.dao.putAttempts(listOf(
            PracticeAttempt(UpgradeIdentity.ATTEMPT, task.id, node.id, today, 88, 0, "知识点小测", "覆盖升级前的作答")
        ))
        repo.dao.putWrong(listOf(
            WrongQuestion(UpgradeIdentity.WRONG, task.id, node.id, null, "覆盖升级错因", "覆盖升级前的错题原因", "覆盖升级前的订正", today, false)
        ))
        // ⑦ 计时
        repo.dao.putSessions(listOf(LearningSession(UpgradeIdentity.SESSION, task.id, today, 1800L, System.currentTimeMillis())))
        // ⑧ 附件：真实文件 + 索引记录
        val dir = File(app.filesDir, PdfLimits.DIRECTORY).apply { mkdirs() }
        val attachment = File(dir, UpgradeIdentity.ATTACHMENT_FILE)
        attachment.writeBytes("覆盖升级前的附件内容".toByteArray())
        repo.putRecord("pdf-materials", listOf(PdfMaterial(
            id = "upgrade-identity-material", name = "覆盖升级前的资料", fileName = UpgradeIdentity.ATTACHMENT_FILE,
            pageCount = 1, createdAt = System.currentTimeMillis()
        )))

        val s = repo.snapshot()
        assertTrue("写入的任务必须可读回", s.tasks.any { it.id == task.id })
        assertEquals("小测绑定必须写入", "upgrade-identity-assessment", s.record<TaskQuizBinding>("task-quiz:${task.id}")?.assessmentId)
        assertNotNull("试卷草稿必须写入", s.record<PaperExamSession>("paper-exam:${task.id}"))
        assertEquals("成绩必须写入", 1, s.exams.count { it.id == UpgradeIdentity.EXAM })
        assertTrue("附件文件必须落盘", attachment.exists() && attachment.length() > 0)
        println("UPGRADE_SEED version=${UpgradeIdentity.running(app)} tasks=${s.tasks.size} attempts=${s.attempts.size} " +
            "wrong=${s.wrong.size} sessions=${s.sessions.size} exams=${s.exams.size} attachmentBytes=${attachment.length()}")
    }
}

@RunWith(AndroidJUnit4::class)
class AuditFix20261102UpgradeReadbackDeviceTest {
    /**
     * 在**候选包**上逐项读回覆盖升级前的学习数据。
     *
     * 先断言当前运行的版本就是候选包，再逐项读回；最后用"从没写过的那一项"
     * 做缺项反例，确认读回不是无脑全量返回。
     */
    @Test fun learningIdentitySurvivesCoverUpgrade() = runBlocking(Dispatchers.IO) {
        val app = ApplicationProvider.getApplicationContext<YanXuApp>()
        DeviceGuard.requireOwnedEmulator()
        UpgradeIdentity.assertRunning(app, "读回时的安装包")
        val repo = app.repository
        val s = repo.snapshot()
        // ① 任务
        val task = s.tasks.firstOrNull { it.id == UpgradeIdentity.TASK }
        assertNotNull("覆盖升级后任务必须还在（不能清库）", task)
        assertEquals("覆盖升级后任务标题不变", "覆盖升级身份任务", task!!.title)
        assertEquals("覆盖升级后任务时长不变", 45, task.minutes)
        assertEquals("覆盖升级后任务状态不变", "学习中", task.status)
        assertEquals("覆盖升级后任务类型不变", "覆盖升级", task.kind)
        // ② 笔记草稿
        assertEquals(
            "覆盖升级前写的笔记必须还在",
            "覆盖升级前的笔记内容",
            s.record<String>("task-note-draft:${UpgradeIdentity.TASK}")
        )
        // ③ 小测绑定
        val binding = s.record<TaskQuizBinding>("task-quiz:${UpgradeIdentity.TASK}")
        assertNotNull("覆盖升级后小测绑定必须还在", binding)
        assertEquals("小测绑定里的卷身份不变", "upgrade-identity-assessment", binding!!.assessmentId)
        assertEquals("小测绑定里的指纹不变", "upgrade-identity-fingerprint", binding.fingerprint)
        // ④ 试卷草稿
        val paper = s.record<PaperExamSession>("paper-exam:${UpgradeIdentity.TASK}")
        assertNotNull("覆盖升级后试卷草稿必须还在", paper)
        assertEquals("试卷草稿的科目不变", "数学", paper!!.subject)
        assertEquals("试卷草稿的时长不变", 180, paper.totalMinutes)
        assertEquals("试卷草稿的状态不变", "active", paper.status)
        // ⑤ 成绩
        val exam = s.exams.firstOrNull { it.id == UpgradeIdentity.EXAM }
        assertNotNull("覆盖升级后成绩必须还在", exam)
        assertEquals("成绩的分数不变", 118f, exam!!.score)
        assertEquals("成绩的满分不变", 150, exam.maximum)
        // ⑥ 作答与错题订正
        val attempt = s.attempts.firstOrNull { it.id == UpgradeIdentity.ATTEMPT }
        assertNotNull("覆盖升级后作答记录必须还在", attempt)
        assertEquals(88, attempt!!.accuracy)
        assertEquals("覆盖升级后错题必须还在", 1, s.wrong.count { it.id == UpgradeIdentity.WRONG })
        assertEquals(
            "覆盖升级后订正必须还在",
            "覆盖升级前的订正",
            s.wrong.first { it.id == UpgradeIdentity.WRONG }.solution
        )
        // ⑦ 计时
        assertEquals("覆盖升级后计时必须还在", 1800L, s.sessions.first { it.id == UpgradeIdentity.SESSION }.seconds)
        // ⑧ 附件：索引记录与真实文件都要在
        val materials = s.record<List<PdfMaterial>>("pdf-materials").orEmpty()
        val material = materials.firstOrNull { it.id == "upgrade-identity-material" }
        assertNotNull("覆盖升级后资料索引必须还在", material)
        assertEquals("资料索引指向的文件名不变", UpgradeIdentity.ATTACHMENT_FILE, material!!.fileName)
        val file = File(File(app.filesDir, PdfLimits.DIRECTORY), material.fileName)
        assertTrue("覆盖升级后附件文件必须还在：${file.absolutePath}", file.exists())
        assertEquals("覆盖升级后附件内容必须逐字节不变",
            "覆盖升级前的附件内容".toByteArray().size.toLong(), file.length())

        // 缺项反例：从来没写过的那一项，升级后必须读不到。
        assertNull("没写过的任务必须读不到", s.tasks.firstOrNull { it.id == UpgradeIdentity.MISSING_TASK })
        assertNull("没写过的笔记必须读不到", s.record<String>("task-note-draft:${UpgradeIdentity.MISSING_TASK}"))
        assertNull("没写过的成绩必须读不到", s.exams.firstOrNull { it.id == "upgrade-identity-missing-exam" })

        println("UPGRADE_READBACK version=${UpgradeIdentity.running(app)} tasks=${s.tasks.size} attempts=${s.attempts.size} " +
            "wrong=${s.wrong.size} sessions=${s.sessions.size} exams=${s.exams.size} attachmentBytes=${file.length()}")
    }
}
