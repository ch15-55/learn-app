package cn.yanxu.study.data

import cn.yanxu.study.engine.Planner
import java.time.LocalDate

/**
 * 备份/恢复与计划导入共用的数据校验。
 *
 * 独立成对象是为了让"长任务能否恢复"这类规则可以直接被正式回归测试调用，
 * 而不是靠反射去够私有方法。规则本身不依赖 Android Context。
 */
object BackupRules {
    /** 仅应用私有 before-restore 使用：尚未建库/尚未完成引导也是必须保留的真实状态。 */
    fun validateSafety(s: StudySnapshot) {
        if(s==StudySnapshot())return
        validate(s.copy(profiles=s.profiles.map{it.copy(onboarded=true)}))
    }

    fun validate(s: StudySnapshot) {
        Planner.validateGraph(s.nodes)
        require(s.profiles.size == 1 && s.goals.size == 1 && s.profile.onboarded){"备份缺少已建立的学习档案"}
        LocalDate.parse(s.profile.startDate); LocalDate.parse(s.profile.semesterStart); LocalDate.parse(s.goal.examDate)
        require(s.profile.dailyMinutes in 20..600)
        fun <T> unique(items: List<T>, key: (T) -> String) { require(items.map(key).distinct().size == items.size) { "备份ID重复" } }
        unique(s.subjects) { it.id }; unique(s.nodes) { it.id }; unique(s.tasks) { it.id }; unique(s.images) { it.id }; unique(s.sessions) { it.id }
        unique(s.attempts) { it.id }; unique(s.wrong) { it.id }; unique(s.assignments) { it.id }; unique(s.reviews) { it.nodeId }; unique(s.mastery) { it.nodeId }
        val tasks = s.tasks.map { it.id }.toSet(); val nodes = s.nodes.map { it.id }.toSet(); val subjects = s.subjects.map { it.id }.toSet(); val images = s.images.map { it.id }.toSet()
        s.nodes.forEach { require(it.subjectId in subjects && it.prerequisites.split(',').filter { p -> p.isNotBlank() }.all { p -> p in nodes }) }
        s.tasks.forEach { require(it.nodeId in nodes && TaskLimits.valid(it.minutes) && it.difficulty in 1..3); LocalDate.parse(it.date) }
        require(s.tasks.map { Triple(it.date, it.nodeId, it.kind) }.distinct().size == s.tasks.size)
        s.assignments.forEach { require(it.taskId in tasks && it.startMinute in 0..1439 && it.endMinute in 1..1440 && it.endMinute > it.startMinute); LocalDate.parse(it.date) }
        s.images.forEach { require(it.taskId in tasks && Regex("[A-Za-z0-9_.-]{1,100}").matches(it.fileName) && !it.fileName.contains("..")) }
        s.sessions.forEach { require(it.taskId in tasks && it.seconds in 0..86400); LocalDate.parse(it.date) }
        s.attempts.forEach { require(it.taskId in tasks && it.nodeId in nodes && it.accuracy in 0..100 && it.independence in 0..3) }
        s.wrong.forEach { require(it.taskId in tasks && it.nodeId in nodes && (it.evidenceId == null || it.evidenceId in images)); LocalDate.parse(it.dueDate) }
        s.reviews.forEach { require(it.nodeId in nodes && it.stage >= 0); LocalDate.parse(it.dueDate) }
        s.mastery.forEach { require(it.nodeId in nodes && it.state in 0..5 && it.accuracy in 0..100) }
        s.courses.forEach { require(it.startMinute >= 0 && it.endMinute <= 1440 && it.startMinute < it.endMinute && it.parity in 0..2 && (it.attachment.isEmpty() || (Regex("[A-Za-z0-9_.-]{1,100}").matches(it.attachment) && !it.attachment.contains("..")))) }
        s.availability.forEach { require(it.dayOfWeek in 1..7 && it.startMinute >= 0 && it.endMinute <= 1440 && it.startMinute < it.endMinute) }
        // 2026-11-02（A32）：聊天行必须能完整解析。
        // 解析不了的会话行或消息行在重组时会被整行跳过，附件也跟着漏掉；
        // 这种备份必须被拒绝，不能"看起来成功"却丢掉附件或消息。
        s.versions.filter { it.id.startsWith("chat-session:") }.forEach {
            require(s.record<ChatSession>(it.id) != null) { "备份里的聊天会话记录已损坏：${it.id}" }
        }
        s.versions.filter { it.id.startsWith("chat-msg:") }.forEach {
            require(s.record<ChatMessageRow>(it.id)?.message != null) { "备份里的聊天消息记录已损坏：${it.id}" }
        }
        val pdfs=s.pdfBackupMaterials()
        require(pdfs.size<=PdfLimits.MAX_MATERIALS){"PDF 资料数量超限"}
        unique(pdfs){it.id};unique(pdfs){it.fileName}
        pdfs.forEach{require(BackupPaths.isSafeEntry(BackupPaths.pdf(it.fileName)) && it.fileName !in setOf(".","..") && it.pageCount in 1..PdfLimits.MAX_PAGES){"PDF 引用或页数不合法"}}
    }
}
