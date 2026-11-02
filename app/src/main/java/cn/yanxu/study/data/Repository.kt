package cn.yanxu.study.data

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.room.withTransaction
import com.google.gson.*
import cn.yanxu.study.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

class Repository(val context: Context, val db: StudyDatabase) {
    /** 本地仪器测量探针；生产为 null，不记录学习内容。时长含事务排队与全部表读取。 */
    @Volatile internal var snapshotReadObserver: ((Long) -> Unit)? = null
    internal val writeActions=kotlinx.coroutines.sync.Mutex()
    internal val scheduleWriteEpoch=java.util.concurrent.atomic.AtomicLong()
    internal fun noteScheduleWriteStarted(){scheduleWriteEpoch.incrementAndGet()}
    internal val scheduleRefresher by lazy { ScheduleRefresher(this) }
    suspend fun refreshSchedule(now:LocalDateTime=LocalDateTime.now(), rollover:Boolean=true, includePlan:Boolean=true,
                                from:LocalDate?=null, recalculate:Boolean=false,
                                clock:()->LocalDateTime={LocalDateTime.now()}, notify:(String,Int)->Boolean={_,_->false}) =
        scheduleRefresher.refresh(now,rollover,includePlan,from,recalculate,clock,notify)
    val dao = db.dao()
    val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    val evidenceDir = File(context.filesDir, "evidence").apply { mkdirs() }
    val curriculum: JsonObject by lazy { context.assets.open("curriculum.json").reader().use { JsonParser.parseReader(it).asJsonObject } }
    val quizBank: QuizBank by lazy { context.assets.open("task_quizzes.json").bufferedReader().use{QuizBank.parse(it.readText())} }
    val horizonQuizzes: HorizonQuizCatalog by lazy { context.assets.open("horizon_task_quizzes.json").bufferedReader().use{HorizonQuizCatalog.parse(it.readText())} }
    val motivation by lazy { MotivationLibrary(context) }
    val localStudyLibrary:LocalStudyLibrary by lazy { context.assets.open("local_study_materials.json").bufferedReader().use{gson.fromJson(it,LocalStudyLibrary::class.java)} }

    suspend fun initialize(includePersonalSchedule: Boolean = true) = db.withTransaction {
        migrateOversizedChatSessions()
        // A05：2.0.6 的单行操作日志拆成逐条记录；放在启动事务里，重复执行安全。
        migrateAiActionLog()
        // 2026-11-02（A39 复核）：旧聚合行必须在**受限整行读取之前**拆开。
        // 之前只在"首次写入资料"时迁移，而那次迁移本身先要读那一行 ——
        // 行大到读不动时（CursorWindow 装不下），读取先炸，迁移永远执行不到。
        migrateOversizedTextMaterials()
        if (dao.subjects().isEmpty()) {
            dao.putSubjects(listOf(Subject("math", "数学一",135),Subject("cs","408",130),Subject("cpp","C++",0),Subject("english","英语一",75),Subject("politics","政治",70)))
            dao.putNodes(curriculum.getAsJsonArray("nodes").map { gson.fromJson(it,SyllabusNode::class.java) })
            dao.put(UserProfile()); dao.put(ExamGoal())
            dao.putAvailability((1..7).flatMap { d -> listOf(StudyAvailability("$d-a",d,540,720),StudyAvailability("$d-b",d,840,1020),StudyAvailability("$d-c",d,1140,1260)) })
            if(includePersonalSchedule) {
                val preset=personalTimetable()
                val pairs=preset.getAsJsonArray("periodPairs").map{val a=it.asJsonArray;PeriodTime(a[0].asInt,a[1].asInt)}
                applyPersonalTimetable(pairs,preset["semesterStart"].asString)
            }
        } else {
            val defaults=curriculum.getAsJsonArray("nodes").map{gson.fromJson(it,SyllabusNode::class.java)}.associateBy{it.id}
            val legacy=listOf("高中数学复习资料：","高等数学教材：","线性代数教材：","概率论与数理统计教材：","数据结构教材：","计算机组成原理教材：","操作系统教材：","计算机网络教材：","合法词典、语法教材与自备英语一真题")
            if(dao.versionById("repair:legacy-materials-v2")==null) {
                dao.putNodes(dao.nodes().filter{n->defaults.containsKey(n.id) && legacy.any{n.resource.startsWith(it)}}.map{it.copy(resource=defaults.getValue(it.id).resource)})
            }
            dao.profiles().firstOrNull()?.takeIf{it.semesterStart=="2026-08-31"}?.let{dao.put(it.copy(semesterStart="2026-09-07"))}
        }
        putRecord("repair:legacy-materials-v2",true)
        if(includePersonalSchedule && dao.versionById(PERSONAL_TIMETABLE_VERSION)==null) {
            if(dao.courses().any{it.id.startsWith("personal:")}) {
                dao.putVersions(listOf(StudyPlanVersion(PERSONAL_TIMETABLE_VERSION,System.currentTimeMillis(),Planner.RULE_VERSION,"已保留你提供的课表及后续校正")))
            } else {
                val preset=personalTimetable()
                val pairs=preset.getAsJsonArray("periodPairs").map{val a=it.asJsonArray;PeriodTime(a[0].asInt,a[1].asInt)}
                val semester=preset["semesterStart"].asString
                if(!personalTimetableConflicts(snapshot(),personalCourses(pairs),semester))applyPersonalTimetable(pairs,semester)
            }
        }
        if(includePersonalSchedule && dao.versionById(StudyProgram.ID)==null) {
            val p=dao.profiles().first()
            // These two tracks are independent starting points, not inferred mastery.
            dao.putNodes(dao.nodes().filter{(it.id=="math-008" && it.prerequisites=="math-007") || (it.id=="english-134" && it.prerequisites=="english-133")}.map{it.copy(prerequisites="")})
            saveProgram(StudyProgram(startDate=maxOf(LocalDate.now(),LocalDate.parse(p.startDate)).toString()),replan=p.onboarded)
        }
        if(dao.versionById("repair:program-block-1.7.1")==null) {
            // 只记录"已提示过整块学习"。2026-10-21 起首页那个"切换到 180 分钟"入口已经撤掉：
            // 现在没有起步时长也没有 180 分钟封顶，强度按当天真实可排容量决定，不再需要用户手动切换模式。
            putRecord("repair:program-block-1.7.1",true)
        }
        if(dao.versionById("repair:wrong-merge-1.7.6")==null || dao.versionById("repair:wrong-merge-1.7.7")==null) {
            val rows=dao.wrong()
            if(dao.versionById("backup:wrong-rows-before-1.7.7")==null)putRecord("backup:wrong-rows-before-1.7.7",rows)
            val merged=mergeWrongRows(rows)
            if(merged.keep.isNotEmpty())dao.putWrong(merged.keep)
            merged.deleteIds.forEach{dao.deleteWrong(it)}
            putRecord("repair:wrong-merge-1.7.6",true)
            putRecord("repair:wrong-merge-1.7.7",true)
        }
        if(dao.versionById("repair:identity-v2")==null) {
            dao.tasks().forEach{t->
                if(dao.versionById("task-identity:${t.id}")==null)putRecord("task-identity:${t.id}",TaskIdentity(if(t.id.startsWith("r") && t.id.substringAfter(':').startsWith(t.date+":"+t.nodeId+":"))"generated" else "manual"))
            }
            putRecord("repair:identity-v2",true)
        }
        if(dao.versionById("repair:independent-tracks-v2")==null) {
            dao.putNodes(dao.nodes().filter{(it.id=="math-049" && it.prerequisites=="math-048") || (it.id=="math-057" && it.prerequisites=="math-056") || (it.id=="cs-081" && it.prerequisites=="cpp-080")}.map{it.copy(prerequisites=if(it.id=="math-057")"math-022" else "")})
            putRecord("repair:independent-tracks-v2",true)
        }
        if(dao.versionById("repair:independent-tracks-v3")==null) {
            // 2026-10-21 高强度双主线：线代、概率、数据结构、操作系统各自从本分支可学的第一节开始，
            // 不再被"必须先学完另一条线"挡住。真实前置仍然保留：
            // 行列式与随机事件需要极限与连续（math-008）；数据结构与操作系统的第一节没有更早的必需前置。
            // C++ 不再挡住数据结构，只作为 408 材料里的代码练习。
            dao.putNodes(dao.nodes().filter{
                (it.id=="math-049" && it.prerequisites!="math-008") ||
                (it.id=="math-057" && it.prerequisites!="math-008") ||
                (it.id=="cs-081" && it.prerequisites!="") ||
                (it.id=="cs-108" && it.prerequisites!="")
            }.map{ if(it.id=="math-049"||it.id=="math-057") it.copy(prerequisites="math-008") else it.copy(prerequisites="") })
            putRecord("repair:independent-tracks-v3",true)
        }
        if(dao.versionById("repair:completion-v2")==null) {
            dao.putTasks(dao.tasks().filter{t->t.status=="需要巩固" && dao.attempts().any{it.taskId==t.id && it.mode !in setOf("知识点小测","应用小测")}}.map{it.copy(status="等待复习")})
            putRecord("repair:completion-v2",true)
        }
        if(dao.versionById("repair:content-v3")==null) {
            val defaults=curriculum.getAsJsonArray("nodes").map{gson.fromJson(it,SyllabusNode::class.java)}.associateBy{it.id}
            val upgrades=context.assets.open("content-upgrade.json").reader().use{JsonParser.parseReader(it).asJsonObject}
            dao.putNodes(dao.nodes().map{n->
                val upgrade=upgrades.getAsJsonObject(n.id)
                n.copy(pitfalls=if(n.pitfalls.startsWith("先写适用条件与边界；"))defaults[n.id]?.pitfalls ?: n.pitfalls else n.pitfalls,
                    objective=if(upgrade!=null && n.objective==upgrade["oldObjective"].asString)upgrade["objective"].asString else n.objective)
            })
            putRecord("repair:content-v3",true)
        }
        ensureWeekendCourseNodes()
        // 2026-10-23（缺陷修复）：纠正旧版本写下的"学习日类型"记录。
        // 2.0.20 及更早还没有周末规则，把周六周日记成了 math / cs；
        // 升级上来后那份记录会把周末钉成主线日，六门拓展课一条都排不上。
        // 这里把周末那两条改成拓展日；工作日的类型原样保留，迁移幂等。
        repairWeekendDayKinds()
        // 2026-10-21 高强度双主线：内置默认可用时段从每天 180 分钟扩到正常作息下的整段白天与晚上，
        // 让"有充足空档"的日子真的排得满；用户自己设定的窗口与休息日原样保留。
        // 迁移幂等，每次启动执行都安全。
        if(AvailabilityTemplate.apply(dao, dao.availability())) {
            putRecord(AvailabilityTemplate.VERSION, "内置默认可用时段已升级为 v2：工作日 08:00–12:00 / 13:30–17:30 / 19:00–22:30，周末 08:30–12:00 / 13:00–17:30 / 19:00–23:00；用户自定义窗口与休息日未改动。")
        }
    }

    suspend fun snapshot(): StudySnapshot {
        val observer=snapshotReadObserver
        val start=if(observer!=null)System.nanoTime() else 0L
        val result=db.withTransaction {
            StudySnapshot(dao.profiles(),dao.goals(),dao.subjects(),dao.nodes(),dao.tasks(),dao.assignments(),dao.sessions(),dao.images(),dao.attempts(),dao.wrong(),dao.reviews(),dao.mastery(),dao.courses(),dao.availability(),dao.reflections(),dao.exams(),dao.versions())
        }
        observer?.invoke(System.nanoTime()-start)
        return result
    }

    /**
     * 周末拓展课的环境就绪状态（板卡/工程、模型凭据）。
     *
     * 存在既有的 `versions` 辅助表里，随备份导出；不新建表。
     * 只有用户确认或已执行证据才能把它改成"就绪"——App 不替用户猜。
     */
    suspend fun setWeekendEnvironment(state: WeekendEnvironment.State) {
        putRecord(WeekendEnvironment.RECORD, state.toMap())
    }

    suspend fun weekendEnvironment(): WeekendEnvironment.State =
        WeekendEnvironment.State.fromMap(snapshot().record<Map<String, String>>(WeekendEnvironment.RECORD).orEmpty())

    /**
     * 旧版本把整段会话写进一个版本行；行过大时连全库快照都读不出来。
     * 这里先用 SQL 分片流式读出内容，拆成每条消息一行：不清库、不卸载、不丢历史，重复执行幂等。
     *
     * R05：先写完整消息行，最后才替换元数据行。旧行在被替换前一直是完整的原样内容，
     * 因此任何一步中断都只会留下“消息行已写、元数据仍是旧整段”的可重试状态，
     * 不会出现“元数据已清空、消息只写了一半”的静默截断。
     */
    private suspend fun migrateOversizedChatSessions() {
        val oversized = dao.versionSizes("chat-session:%").filter { it.len > ChatLimits.LEGACY_ROW_CHARS }
        for (row in oversized) {
            val text = readVersionText(row.id) ?: continue
            val session = runCatching { Gson().fromJson(text, ChatSession::class.java) }.getOrNull() ?: continue
            if (session.messages.isEmpty())continue
            val now = System.currentTimeMillis()
            session.messages.forEachIndexed { index, message ->
                dao.putVersions(listOf(StudyPlanVersion("chat-msg:${session.id}:${message.id}", now, Planner.RULE_VERSION, gson.toJson(ChatMessageRow(index, message)))))
            }
            // 最后一步才是替换元数据；在此之前旧行仍完整。
            dao.putVersions(listOf(StudyPlanVersion("chat-session:${session.id}", now, Planner.RULE_VERSION, gson.toJson(session.copy(messages = emptyList(), updatedAt = now)))))
        }
    }

    /** 分片读出整行文本：每片都远小于 CursorWindow，超大行也能完整恢复。 */
    private suspend fun readVersionText(id: String): String? {
        val builder = StringBuilder()
        val chunk = 128 * 1024
        var start = 1
        while (true) {
            val slice = dao.versionSlice(id, start, chunk) ?: break
            if (slice.isEmpty())break
            builder.append(slice)
            if (slice.length < chunk)break
            start += slice.length
        }
        return builder.toString().ifEmpty { null }
    }

    /**
     * 2026-11-02（A39 复核）：旧的文字资料聚合行在**启动期**拆成每份一行。
     *
     * 顺序与聊天行一致：先用 SQL 取长度（不读内容），只对"大到整行读不动"的行动手；
     * 内容用分片读出，写入顺序是"先写每份一行、最后才删旧聚合行"，
     * 所以任何一步中断都只会留下"新行已写、旧整段仍在"的可重试状态，
     * 不会出现"旧行已删、内容只写了一半"的静默截断。重复执行幂等。
     */
    private suspend fun migrateOversizedTextMaterials() {
        val row = dao.versionSizes(LEGACY_TEXT_MATERIALS).firstOrNull() ?: return
        if (row.len <= TextMaterialLimits.LEGACY_ROW_CHARS) return
        val text = readVersionText(row.id) ?: return
        val items = runCatching { Gson().fromJson(text, Array<TextMaterial>::class.java)?.toList() }.getOrNull() ?: return
        if (items.isEmpty()) return
        val now = System.currentTimeMillis()
        items.forEach { item ->
            // 已经有分行的不覆盖：分行是后来写的，比旧聚合行新。
            if (dao.versionById("$TEXT_MATERIAL_PREFIX${item.id}") != null) return@forEach
            dao.putVersions(listOf(StudyPlanVersion("$TEXT_MATERIAL_PREFIX${item.id}", now, Planner.RULE_VERSION, gson.toJson(item))))
        }
        // 最后一步才删旧聚合行。
        dao.deleteVersion(LEGACY_TEXT_MATERIALS)
    }

    private suspend fun ensureWeekendCourseNodes() {
        val existing = dao.nodes().map { it.id }.toSet()
        val missing = WeekendCourses.syllabusNodes().filterNot { it.id in existing }
        if (missing.isEmpty()) return
        if (dao.subjects().none { it.id == WeekendCourses.SUBJECT_ID }) {
            dao.putSubjects(listOf(Subject(WeekendCourses.SUBJECT_ID, WeekendCourses.PARENT, 0)))
        }
        dao.putNodes(missing)
    }

    /**
     * 2026-10-23（缺陷修复）：把旧版本写下的"学习日类型"记录里**周末那两条**纠正成拓展日。
     *
     * 2.0.20 及更早还没有周末规则，周六周日被记成 math / cs；升级上来后，
     * `IntensiveSchedule.dayKindWith` / `FoundationHorizon.kindOf` 会优先读这份记录，
     * 周末就被钉成主线日，六门拓展课一条都排不上。
     * 这里把周末的条目改写成 `extend`（而不是删掉）：记录从此与真实日类型一致，
     * 工作日的条目原样保留。幂等——已经是拓展日或没有这类记录时不写。
     */
    private suspend fun repairWeekendDayKinds() {
        val saved = snapshot().record<Map<String, String>>(IntensiveSchedule.DAY_KIND_RECORD).orEmpty()
        if (saved.isEmpty()) return
        val extend = IntensiveSchedule.DayKind.EXTEND.code
        val fixed = saved.mapValues { (dateText, code) ->
            val date = runCatching { LocalDate.parse(dateText) }.getOrNull()
            if (date != null && WeekendCourses.isWeekend(date) && code != extend) extend else code
        }
        if (fixed != saved) putRecord(IntensiveSchedule.DAY_KIND_RECORD, fixed)
    }

    suspend fun plan(from: LocalDate, days: Int = 7, recalculate: Boolean = false, now: LocalDateTime = LocalDateTime.now()) = db.withTransaction {
        ensureWeekendCourseNodes()
        // 已有全程方案时，日常刷新不再调用近程生成器另补一套基础任务，也不越过一轮截止日。
        if(snapshot().versions.any{it.id==FoundationHorizon.RECORD}){
            if(recalculate)planFoundation(from,now)
            else {
                val kept=snapshot().tasks
                migrateLegacyQuizBindings(kept)
                // 日常打开和恢复后不改任务，但已经有合法卷的范围要补上绑定。
                bindScheduledQuizzes(kept.filter{!it.finished() && it.status!="已延期"})
            }
            refreshLiveSchedule(now)
            return@withTransaction
        }
        // Resolve missed slots without replacing their tasks before considering legacy-plan repair.
        refreshLiveSchedule(now)
        val before=snapshot()
        val today=now.toLocalDate()
        val minute=if(from==today)((now.hour*60+now.minute+4)/5*5).coerceAtMost(1440) else 0
        val generatedTasks=before.tasks.filter{before.identity(it).origin=="generated" && it.date>=from.toString()}
        fun untouched(t:LearningTask)=before.replannable(t,from)
        // 超出真实可排容量才是缺陷（会撞课或越窗）；低于 90% 是"还可以再充实"，
        // 不是必须重排的理由——否则每次打开首页都会触发一次全量重排。
        val overBudget=generatedTasks.filter{it.status!="已延期"}.groupBy{it.date}.any{(date,tasks)->
            tasks.any{untouched(it)} && tasks.sumOf{it.minutes}>IntensiveSchedule.grossCapacityMinutes(before,LocalDate.parse(date))
        }
        val needsRepair=overBudget || generatedTasks.any{t->untouched(t) && (!t.id.startsWith("r${Planner.RULE_VERSION}:") ||
            (t.date==today.toString() && (before.assignments.any{it.taskId==t.id && it.startMinute<now.hour*60+now.minute} ||
                before.nodes.find{it.id==t.nodeId}?.let{!Planner.prerequisitesMet(it,before.mastery)}==true)))}
        val horizon=if(recalculate || needsRepair)maxOf(days,generatedTasks.maxOfOrNull{ChronoUnit.DAYS.between(from,LocalDate.parse(it.date)).toInt()+1} ?: days).coerceAtMost(84) else days
        if (recalculate || needsRepair) {
            val replaced=before.tasks.filter{before.replannable(it,from)}
            removeCommitments(replaced);replaced.forEach{dao.deleteTask(it.id)}
        }
        if(recalculate) {
            val current=snapshot()
            current.tasks.filter{it.date>=from.toString() && current.identity(it).origin=="continuation" && current.replaceable(it,from)}.forEach{t->
                val a=current.assignments.find{it.taskId==t.id}
                if(a!=null && Planner.freeSlots(current.copy(assignments=current.assignments.filterNot{it.taskId==t.id}),LocalDate.parse(t.date)).none{a.startMinute>=it.start && a.endMinute<=it.end}) {
                    enqueueContinuation(t,LocalDate.parse(t.date))
                    putRecord("task-identity:${t.id}",current.identity(t).copy(origin="superseded"))
                }
            }
        }
        allocateContinuations(from,minute)
        val s = snapshot()
        val generated = Planner.generate(s, from, horizon, minute, today)
        dao.putTasks(generated.tasks); dao.putAssignments(generated.assignments)
        putRecord("plan-note:$from",generated.notes.joinToString("\n"))
        // 放不下的内容只在内部保留：不进计划页、提醒、欠账或缺口清单（PLAN06）。
        // 同一天多次 plan 覆盖同一条记录，不会累加重复条目。
        putRecord("plan-unplaced:$from",generated.unplaced.joinToString("\n"))
        // 不可行原因同样只进内部审计：前台不展示缺口清单。
        putRecord("plan-infeasible:$from",generated.infeasible.joinToString("\n"))
        // 学习日类型持久化：重开 App、19 点重排、重新生成时，同一天不会突然变成另一类。
        if(generated.dayKinds.isNotEmpty())putDayKinds(generated.dayKinds)
        else persistDayKindsFor(generated.tasks.map{it.date})
        generated.tasks.forEach{putRecord("task-identity:${it.id}",TaskIdentity("generated",step=StudyMaterials.fields(it.customSource)["小步序号"]?.toIntOrNull() ?: 1))}
        migrateLegacyQuizBindings(snapshot().tasks)
        // R01：不仅给这次新生成的任务补卷，也要给存量未完成任务补上；
        // 2.0.5 升上来的当天任务没有 task-quiz 记录，只靠“新生成”会一直缺卷。
        val openTasks=snapshot().tasks.filter{!it.finished() && it.status!="已延期" && it.date>=from.toString()}
        bindScheduledQuizzes((generated.tasks+openTasks).distinctBy{it.id})
        refreshLiveSchedule(now)
        if(from==today)confirmDay(today)
    }

    /**
     * 学习日类型（数学日 / 408 日）持久化。
     *
     * 键是日期，值是 "math" / "cs"。旧记录里没有这个字段时按锚点逐日交替推导，不需要迁移；
     * 写入后重开 App、19 点重排、重新生成都读到同一份类型，同一天不会突然变成另一类。
     */
    private suspend fun putDayKinds(kinds: Map<String, String>) {
        val current = snapshot().record<Map<String, String>>(IntensiveSchedule.DAY_KIND_RECORD).orEmpty()
        val merged = current + kinds
        if (merged != current) putRecord(IntensiveSchedule.DAY_KIND_RECORD, merged)
    }

    /** 按确定性规则把已排日期的学习日类型写进记录。 */
    private suspend fun persistDayKindsFor(dates: List<String>) {
        val s = snapshot()
        val kinds = dates.filter { it.isNotBlank() }.distinct().associateWith { d ->
            IntensiveSchedule.dayKind(s, LocalDate.parse(d)).code
        }
        if (kinds.isNotEmpty()) putDayKinds(kinds)
    }

    /** 近程 plan() 仍最多 84 天。全程计划只从这里进入，失败时事务回滚，旧任务还在。 */
    suspend fun planFoundation(from: LocalDate, now: LocalDateTime = LocalDateTime.now()) = db.withTransaction {
        ensureWeekendCourseNodes()
        val today=now.toLocalDate()
        val minute=if(from==today)((now.hour*60+now.minute+4)/5*5).coerceAtMost(1440) else 0
        val before=snapshot()
        val beforeTasks=before.tasks.filter{it.date>=from.toString()}
        val beforeAssignments=before.assignments.filter{it.date>=from.toString()}
        // 预检只用来回答"会不会一条任务都排不出来"。非空时这份结果整份丢掉，
        // 所以用 probeOnly：排进第一条就停，不再白跑一遍全程投影（真实目录约 1.4 秒）。
        // 空计划分支必须拿到完整 summary/audit，probeOnly 在那种情况下本来就会跑完全程。
        val probe=FoundationHorizon.project(before,from,minute,probeOnly=true)
        val previous=before.record<FoundationSummary>(FoundationHorizon.RECORD)
        if(probe.tasks.isEmpty() && !probe.summary.complete){
            val drop=before.tasks.filter{FoundationHorizon.replaces(before,it,from)}
            removeCommitments(drop)
            drop.forEach{dao.deleteTask(it.id)}
            putRecord(FoundationHorizon.RECORD,probe.summary.copy(previousEnd=previous?.foundationEnd ?: "",changedTasks=drop.size))
            putRecord(FoundationHorizon.AUDIT,probe.audit)
            putRecord("replan-undo",ReplanBackup(from.toString(),beforeTasks,beforeAssignments,emptyList()))
            if(from==today)confirmDay(today)
            return@withTransaction
        }
        val drop=before.tasks.filter{FoundationHorizon.replaces(before,it,from)}
        removeCommitments(drop)
        drop.forEach{dao.deleteTask(it.id)}
        allocateContinuations(from,minute)
        val mid=snapshot()
        val projected=FoundationHorizon.project(mid,from,minute)
        if(projected.tasks.isEmpty() && !projected.summary.complete) error("续学占用后全程计划排不出基础任务，原计划已保留")
        val protectedIds=mid.tasks.map{it.id}.toSet()
        val protectedKeys=mid.tasks.filter{it.status!="已延期"}.map{Triple(it.date,it.nodeId,it.kind)}.toSet()
        var memory=mid
        val accepted=mutableListOf<LearningTask>()
        val acceptedSlots=mutableListOf<TaskAssignment>()
        val keptIds=mutableSetOf<String>()
        projected.tasks.sortedBy{it.date}.forEach { t->
            // 同一道任务已经留下学习记录时保留原任务，不算排不下。别的任务占了时段才回滚。
            if(t.id in protectedIds){keptIds+=t.id;return@forEach}
            if(Triple(t.date,t.nodeId,t.kind) in protectedKeys)return@forEach
            val a=projected.assignments.find{it.taskId==t.id} ?: return@forEach
            val free=Planner.freeSlots(memory,LocalDate.parse(t.date))
            if(free.none{a.startMinute>=it.start && a.endMinute<=it.end})return@forEach
            accepted+=t
            acceptedSlots+=a
            memory=memory.copy(tasks=memory.tasks+t,assignments=memory.assignments+a)
        }
        if(accepted.size+keptIds.size!=projected.tasks.size) error("全程计划与已保留任务的时段冲突，原计划已保留")
        dao.putTasks(accepted);dao.putAssignments(acceptedSlots)
        accepted.forEach { t->
            val unit=FoundationHorizon.sourceField(t.customSource,"单元").ifBlank{t.id.removePrefix("h6:")}
            val parts=unit.split('#')
            // 2.0.10：二轮巩固单元是 <节点>#<小节>#keep，第三段不是步号；按第 1 步记，不把「keep」当成 0 步。
            val step=if(unit.contains("#keep"))1 else (parts.getOrNull(2)?.toIntOrNull() ?: parts.getOrNull(1)?.toIntOrNull() ?: 1)
            putRecord("task-identity:${t.id}",TaskIdentity(FoundationHorizon.ORIGIN,unit,step))
        }
        val old=before.tasks.filter{before.identity(it).origin==FoundationHorizon.ORIGIN}.associateBy{it.id}
        val changed=accepted.count{t->val o=old[t.id];o==null || o.date!=t.date || o.kind!=t.kind || o.customSource!=t.customSource}+drop.count{t->accepted.none{it.id==t.id}}
        putRecord(FoundationHorizon.RECORD,projected.summary.copy(previousEnd=previous?.foundationEnd ?: "",changedTasks=changed))
        putRecord(FoundationHorizon.AUDIT,projected.audit)
        // 学习日类型持久化：全程计划在生成阶段交换过相邻日类型时，把结果一起写下来，
        // 重开 App、19 点重排、重新生成时同一天不会突然变成另一类。
        if(projected.dayKinds.isNotEmpty())putDayKinds(projected.dayKinds)
        else persistDayKindsFor(accepted.map { it.date })
        migrateLegacyQuizBindings(snapshot().tasks)
        bindScheduledQuizzes(accepted)
        putRecord("replan-undo",ReplanBackup(from.toString(),beforeTasks,beforeAssignments,accepted.map{it.id}))
        if(from==today)confirmDay(today)
    }

    /** C14：撤回上一次全程重排。只要未来任务已有学习记录/手改就拒绝，不覆盖真实进度。 */
    suspend fun undoReplan(): String = db.withTransaction {
        val s=snapshot()
        val backup=s.record<ReplanBackup>("replan-undo") ?: error("没有可撤回的重排")
        val from=LocalDate.parse(backup.from)
        val future=s.tasks.filter{it.date>=backup.from}
        require(future.all{s.replaceable(it,from)}){"未来任务已有学习记录或手改，不能撤回；重排前的内容没有被覆盖"}
        future.forEach{dao.deleteAssignment(it.id);dao.deleteTask(it.id)}
        dao.putTasks(backup.tasks)
        dao.putAssignments(backup.assignments)
        dao.deleteVersion("replan-undo")
        appendOperation("replan-undo",backup.from,"撤回上一次全程重排，恢复 ${backup.tasks.size} 项")
        "已撤回上一次重排；已有学习记录和手改内容没有被覆盖。"
    }

    suspend fun replanForward(from: LocalDate, now: LocalDateTime = LocalDateTime.now()) {
        if(snapshot().versions.any{it.id==FoundationHorizon.RECORD})planFoundation(from,now)
        else plan(from,recalculate=true,now=now)
    }

    /**
     * 第零节：写入排程口径（默认忽略课程占用，可切回避开上课时间）。
     *
     * 记录写进已有的 `versions` 辅助表，随备份导出；默认生成、基础全程计划、实时顺延、
     * 手工重排、AI 计划与可完成性校验读的是同一份，所以不会出现首页按无课排、确认时又被课程拦回去。
     * 切换后立即按新口径重排未来未完成任务：已完成任务、旧成绩、原题卷与历史记录不动，
     * 任务身份、内容身份与真实前置保持原样。
     */
    suspend fun setExamFocusMode(ignoreCourses: Boolean,replan:Boolean=true) = db.withTransaction {
        val s = snapshot()
        putRecord(ExamFocusMode.RECORD, ExamFocus(ignoreCourses))
        if (replan && s.profile.onboarded) replanForward(maxOf(LocalDate.now(), LocalDate.parse(s.profile.startDate)))
        ExamFocusMode.description(ignoreCourses)
    }

    suspend fun saveProfile(p: UserProfile, goal: ExamGoal, diagnostic: Map<String,Int> = emptyMap()) = db.withTransaction {
        require(p.dailyMinutes in 20..600)
        LocalDate.parse(p.startDate); require(LocalDate.parse(p.semesterStart).dayOfWeek.value==1){"学期第1周请填写周一日期"}; LocalDate.parse(p.politicsStart); LocalDate.parse(goal.examDate)
        require(goal.math in 0..150 && goal.cs in 0..150 && goal.english in 0..100 && goal.politics in 0..100)
        val intervals=p.reviewIntervals.split(',').map { it.trim().toInt() }
        require(intervals.isNotEmpty() && intervals.all { it in 1..365 } && intervals.zipWithNext().all { it.first < it.second })
        dao.put(p); dao.put(goal)
        diagnostic.forEach { (id,independent) ->
            require(dao.nodes().any { it.id==id })
            dao.putMastery(listOf(MasteryRecord(id,if(independent==0)2 else 5,if(independent==0)80 else 0,independent,p.startDate,0,"摸底自评，尚需后续独立练习验证")))
            dao.putReviews(listOf(ReviewSchedule(id,LocalDate.parse(p.startDate).plusDays(1).toString())))
        }
    }

    suspend fun complete(task: LearningTask, accuracy: Int, independence: Int, waiver: String, mode: String, note: String, bookUpdate:BookProgress?=null) = db.withTransaction {
        val s=snapshot()
        val node=s.nodes.first { it.id==task.nodeId }
        val current=s.tasks.first { it.id==task.id }
        require(!current.finished()) { "这项任务已经提交，请通过复习任务记录下一次练习。" }
        require(current.status!="已延期"){"这项任务已经顺延，请返回今日清单打开对应续学任务"}
        // 2026-11-02（A11）：整卷只能走专用结束流程。普通完成不会结束整卷会话，
        // 也不会写考试记录，还会让第一份整卷会话一直 active —— 用户能再开第二份。
        // 这里在仓库层拦住，界面上的任何普通完成入口都绕不过。
        val paperSession=s.record<cn.yanxu.study.engine.PaperExamSession>("paper-exam:${task.id}")
        require(current.kind!="整卷" && paperSession?.status!="active") {
            "这份整卷请用「结束整卷并保存」提交；普通完成会绕过整卷的计分、独立程度、限时状态和实际用时。"
        }
        require(Planner.prerequisitesMet(node,s.mastery)) { "请先完成前置知识或在知识树中确认已掌握。" }
        val locatedNow=bookUpdate?.locator?.isNotBlank()==true || s.progress(task.nodeId).locator.isNotBlank()
        require(s.images.any { it.taskId==task.id } || s.attempts.any{it.taskId==task.id && it.mode in setOf("知识点小测","应用小测")} || locatedNow || waiver.isNotBlank()) { "请提交学习证据，或说明没有照片的原因。" }
        val date=LocalDate.now()
        require(LocalDate.parse(task.date)<=date) { "未来任务可预览，请调整到实际学习日期后再提交。" }
        val binding=s.record<TaskQuizBinding>("task-quiz:${task.id}")
        val bindingCurrent=binding!=null && binding.fingerprint==quizScopeFingerprint(current,s.progress(task.nodeId)) && binding.questions.legalPaper()
        val adopted=adoptObjectiveEvidence(mode,accuracy,independence,bindingCurrent,binding?.questions.orEmpty(),
            s.attempts.filter{it.taskId==task.id}.mapNotNull{attempt->quizResult(attempt)?.let{attempt.id to it}})
        val reviewAccuracy=adopted?.accuracy ?: accuracy
        val reviewIndependence=adopted?.independence ?: independence
        val recordedMode=if(adopted!=null)"应用小测" else mode
        // 2026-11-02（A02）：混合卷的应用证据按**应用题子集**算，不能用整卷总分代替。
        val reviewApplicationAccuracy=adopted?.appliedAccuracy ?: reviewAccuracy
        // 2026-11-02（A06）：完成副本用独立前缀标记，它不是另一次作答，
        // 报告与统计里不能被当成一次复测或一次客观应用记录。
        val attemptId="complete:${UUID.randomUUID()}"
        val storedNote=if(adopted==null)note else listOf(note,"采用客观成绩：${adopted.attemptId}").filter{it.isNotBlank()}.joinToString("\n")
        val completionAttempt=PracticeAttempt(attemptId,task.id,task.nodeId,date.toString(),reviewAccuracy,reviewIndependence,recordedMode,storedNote)
        val result=Planner.review(s.mastery.find { it.nodeId==task.nodeId },task.nodeId,date,reviewAccuracy,reviewIndependence,s.profile.reviewIntervals.split(',').map{it.trim().toInt()},recordedMode,s.attempts+completionAttempt,reviewApplicationAccuracy)
        val saved=s.progress(task.nodeId)
        val priorAttemptIds=s.attempts.filter{it.nodeId==task.nodeId}.map{it.id}.toList()
        if(bookUpdate!=null){
            require(bookUpdate.nodeId==task.nodeId && bookUpdate.locator.isNotBlank()){"请确认实际书签与下一题"}
            require(nextExerciseError(bookUpdate.nextExercise)==null){nextExerciseError(bookUpdate.nextExercise) ?: "请确认实际书签与下一题"}
        }
        require(!current.customSource.startsWith("书籍：") || node.subjectId=="cpp" || current.kind=="复习" || bookUpdate!=null){"请确认本次实际完成到哪一题，再保存学习结果"}
        val sectionCount=cn.yanxu.study.engine.OwnedBooks.sectionCount(task.nodeId)
        val base=if(bookUpdate==null) saved else saved.commitSection(bookUpdate.sectionIndex,bookUpdate.sectionFinished,sectionCount,bookUpdate.book,bookUpdate.edition,bookUpdate.locator,bookUpdate.nextExercise,bookUpdate.vocabulary,bookUpdate.passage)
        val stored=base.copy(completedUnits=saved.completedUnits+1)
        val touchedCursor=node.subjectId=="english" && bookUpdate!=null
        val touchedVocabulary=node.id=="english-129"
        val hadProgress=s.versions.any{it.id=="book-progress:${task.nodeId}"}
        val hadCursor=s.versions.any{it.id=="book-cursor:english"}
        val hadVocabulary=s.versions.any{it.id=="vocabulary-history"}
        val previousVocabulary=if(hadVocabulary)s.record<List<String>>("vocabulary-history") else null
        val writtenVocabulary=if(touchedVocabulary)(previousVocabulary.orEmpty()+stored.wordPairs().map{it.first.lowercase()}).distinct() else null
        putRecord("completion-undo:${task.id}",CompletionUndo(
            task.id,task.nodeId,attemptId,date.toString(),current.status,current.evidenceWaiver,current.note,
            s.mastery.find{it.nodeId==task.nodeId},s.reviews.find{it.nodeId==task.nodeId},
            if(hadProgress)saved else null,stored,
            if(hadCursor)s.record<BookProgress>("book-cursor:english") else null,if(touchedCursor)stored else null,
            previousVocabulary,writtenVocabulary,touchedCursor,touchedVocabulary,priorAttemptIds
        ))
        dao.putAttempts(listOf(completionAttempt))
        dao.putMastery(listOf(result.mastery)); dao.putReviews(listOf(result.review))
        putRecord("book-progress:${task.nodeId}",stored)
        if(touchedCursor)putRecord("book-cursor:english",stored)
        if(touchedVocabulary)putRecord("vocabulary-history",writtenVocabulary.orEmpty())
        dao.putTasks(listOf(current.copy(status="等待复习",evidenceWaiver=waiver,note=note)))
        appendCompletionAudit(task.id,attemptId,"完成",if(adopted==null)"自评" else "采用客观成绩：${adopted.attemptId}")
        appendOperation("completion",task.id,"完成任务，准确率 $accuracy%，独立度 $independence")
    }

    private suspend fun appendCompletionAudit(taskId:String,attemptId:String,action:String,reason:String) {
        val log=snapshot().record<List<CompletionAuditEntry>>("completion-audit").orEmpty()
        putRecord("completion-audit",log+CompletionAuditEntry(taskId,attemptId,action,reason,LocalDate.now().toString()))
    }

    private fun guardCompletionEdit(saved:CompletionUndo,snap:StudySnapshot) {
        val finished=snap.tasks.filter{it.nodeId==saved.nodeId && it.finished()}.map{it.id to it.date}
        require(!completionUndoBlocked(saved.nodeId,saved.taskId,saved.attemptId,saved.completedOn,snap.attempts,finished,saved.priorAttemptIds.toSet())){"这项之后已有新的学习记录，没有改动这次完成。"}
        val attempt=snap.attempts.firstOrNull{it.id==saved.attemptId} ?: error("这次完成记录已经不在")
        val intervals=snap.profile.reviewIntervals.split(',').map{it.trim().toInt()}
        // 2026-11-02（A02）：完成副本采用客观成绩时，应用证据同样按那次小测的应用题子集算。
        val applicationAccuracy=attempt.adoptedAttemptId()
            ?.let{ id -> snap.attempts.firstOrNull{it.id==id} }
            ?.let{ Planner.applicationAccuracyOf(it) }
            ?: attempt.accuracy
        val expected=Planner.review(saved.previousMastery,saved.nodeId,LocalDate.parse(attempt.date),attempt.accuracy,attempt.independence,intervals,attempt.mode,snap.attempts,applicationAccuracy)
        require(masteryCompatible(snap.mastery.find{it.nodeId==saved.nodeId},expected.mastery) && snap.reviews.find{it.nodeId==saved.nodeId}==expected.review){"掌握或复习安排在这次完成之后又变过，没有改动。"}
        val progress=if(snap.versions.any{it.id=="book-progress:${saved.nodeId}"})snap.progress(saved.nodeId) else null
        require(progress==saved.writtenProgress){"书签在这次完成之后又变过，没有改动。"}
        if(saved.touchedCursor)require(snap.record<BookProgress>("book-cursor:english")==saved.writtenCursor){"英语书签在这次完成之后又变过，没有改动。"}
        if(saved.touchedVocabulary)require(snap.record<List<String>>("vocabulary-history")==saved.writtenVocabulary){"词表记录在这次完成之后又变过，没有改动。"}
    }

    /**
     * 2026-11-02（A01）：2.0.32 之前，60–79% 的基础练习记作"基础掌握"（state 2）；
     * 新规则按界面承诺把这些记作"需要重新巩固"（state 5）。
     * 撤销/更正这类**历史完成**时按旧值兼容，不当成记录被改过；
     * 除 state 以外的每个字段仍必须逐字一致。
     */
    private fun masteryCompatible(stored:MasteryRecord?,expected:MasteryRecord):Boolean {
        if(stored==expected)return true
        if(stored==null)return false
        val legacyPair=(stored.state==2&&expected.state==5)||(stored.state==5&&expected.state==2)
        return legacyPair && stored.copy(state=expected.state)==expected
    }

    /** 收回这次完成对掌握、复习、书签和统计的影响。小测原卷、照片和更早的记录保留。 */
    suspend fun undoCompletion(taskId:String,reason:String) = db.withTransaction {
        require(reason.isNotBlank()){"请写下撤销原因"}
        val snap=snapshot()
        val saved=snap.record<CompletionUndo>("completion-undo:$taskId") ?: error("这次完成没有可撤销的记录")
        guardCompletionEdit(saved,snap)
        dao.deleteAttempt(saved.attemptId)
        if(saved.previousMastery!=null)dao.putMastery(listOf(saved.previousMastery)) else dao.deleteMastery(saved.nodeId)
        if(saved.previousReview!=null)dao.putReviews(listOf(saved.previousReview)) else dao.deleteReview(saved.nodeId)
        if(saved.previousProgress!=null)putRecord("book-progress:${saved.nodeId}",saved.previousProgress) else dao.deleteVersion("book-progress:${saved.nodeId}")
        if(saved.touchedCursor){
            if(saved.previousCursor!=null)putRecord("book-cursor:english",saved.previousCursor) else dao.deleteVersion("book-cursor:english")
        }
        if(saved.touchedVocabulary){
            if(saved.previousVocabulary!=null)putRecord("vocabulary-history",saved.previousVocabulary) else dao.deleteVersion("vocabulary-history")
        }
        val task=snap.tasks.first{it.id==taskId}
        dao.putTasks(listOf(task.copy(status=saved.previousStatus,evidenceWaiver=saved.previousWaiver,note=saved.previousNote)))
        dao.deleteVersion("completion-undo:$taskId")
        appendCompletionAudit(taskId,saved.attemptId,"撤销",reason)
        appendOperation("completion-undo",taskId,"撤销这次完成：$reason")
    }

    /** 更正这次完成的分数，并从完成前的掌握重新计算。不新开一次完成，也不改小测原卷。 */
    suspend fun correctCompletion(taskId:String,accuracy:Int,independence:Int,mode:String,reason:String) = db.withTransaction {
        require(reason.isNotBlank()){"请写下更正原因"}
        require(accuracy in 0..100 && independence in 0..3){"请填写这次更正的正确率和独立程度"}
        val snap=snapshot()
        val saved=snap.record<CompletionUndo>("completion-undo:$taskId") ?: error("这次完成没有可更正的记录")
        guardCompletionEdit(saved,snap)
        val binding=snap.record<TaskQuizBinding>("task-quiz:$taskId")
        val bindingCurrent=binding!=null && binding.fingerprint==quizScopeFingerprint(snap.tasks.first{it.id==taskId},snap.progress(saved.nodeId)) && binding.questions.legalPaper()
        val adopted=adoptObjectiveEvidence(mode,accuracy,independence,bindingCurrent,binding?.questions.orEmpty(),
            snap.attempts.filter{it.taskId==taskId}.mapNotNull{attempt->quizResult(attempt)?.let{attempt.id to it}})
        val reviewAccuracy=adopted?.accuracy ?: accuracy
        val reviewIndependence=adopted?.independence ?: independence
        val recordedMode=if(adopted!=null)"应用小测" else mode
        // 2026-11-02（A02）：更正时同样按应用题子集算应用证据。
        val reviewApplicationAccuracy=adopted?.appliedAccuracy ?: reviewAccuracy
        val previous=snap.attempts.first{it.id==saved.attemptId}
        val updated=previous.copy(accuracy=reviewAccuracy,independence=reviewIndependence,mode=recordedMode,comment=listOf(reason,if(adopted==null)"" else "采用客观成绩：${adopted.attemptId}").filter{it.isNotBlank()}.joinToString("\n"))
        val attempts=snap.attempts.map{if(it.id==saved.attemptId)updated else it}
        val intervals=snap.profile.reviewIntervals.split(',').map{it.trim().toInt()}
        val result=Planner.review(saved.previousMastery,saved.nodeId,LocalDate.parse(previous.date),reviewAccuracy,reviewIndependence,intervals,recordedMode,attempts,reviewApplicationAccuracy)
        dao.putAttempts(listOf(updated))
        dao.putMastery(listOf(result.mastery)); dao.putReviews(listOf(result.review))
        appendCompletionAudit(taskId,saved.attemptId,"更正",reason)
        appendOperation("completion-correct",taskId,"更正完成记录：$reason")
    }

    /** 写入前的短投影。确认前不改任务。 */
    suspend fun previewShift(from: LocalDate, now: LocalDateTime = LocalDateTime.now()): String {
        val before=snapshot()
        val today=now.toLocalDate()
        val minute=if(from==today)((now.hour*60+now.minute+4)/5*5).coerceAtMost(1440) else 0
        val projected=if(before.versions.any{it.id==FoundationHorizon.RECORD})FoundationHorizon.project(before,from,minute).tasks
        else {
            val kept=before.tasks.filter{!before.replannable(it,from)}
            val memory=before.copy(tasks=kept,assignments=before.assignments.filter{a->kept.any{it.id==a.taskId}})
            Planner.generate(memory,from,7,minute,today).tasks
        }
        val current=before.tasks.filter{it.date>=from.toString() && !it.finished() && it.status!="已延期"}
        return "这是写入前的投影，确认后才会改未开始的任务。已有学习记录保留。\n"+replanDiffText(current,projected.filter{it.date>=from.toString()})
    }

    suspend fun toggleStep(taskId: String,step: Int) = db.withTransaction {
        require(step in 0..4)
        val current=dao.tasks().first{it.id==taskId}
        dao.putTasks(listOf(current.copy(steps=current.steps xor (1 shl step))))
    }

    suspend fun saveSession(task: LearningTask, id: String, seconds: Long, day: LocalDate = LocalDate.now()) {
        require(seconds in 0..86400)
        require(!day.isAfter(LocalDate.now())){"补记不能写成未来日期"}
        dao.putSessions(listOf(LearningSession(id,task.id,day.toString(),seconds,System.currentTimeMillis())))
    }

    /** 只有上次排程失败留下的标记才重试。没有标记时不改任务。失败会把标记放回去。 */
    suspend fun retryFailedSchedule(now: LocalDate = LocalDate.now()): String {
        val from=db.withTransaction {
            val marked=snapshot().record<String>("schedule-retry") ?: return@withTransaction null
            dao.deleteVersion("schedule-retry")
            runCatching{LocalDate.parse(marked)}.getOrDefault(now.plusDays(1))
        } ?: return "already-settled"
        try { plan(from, recalculate=true) }
        catch(e: Exception) {
            if(e is kotlinx.coroutines.CancellationException) throw e
            putRecord("schedule-retry", from.toString())
            throw e
        }
        return "retried"
    }

    /** 清零旧分段与写入修正值必须一起成功，失败时保留原记录。 */
    suspend fun correctSessionTime(taskId:String, seconds:Long, day:LocalDate) = db.withTransaction {
        require(seconds in 0..86400){"有效时间应在0–1440分钟内"}
        require(!day.isAfter(LocalDate.now())){"补记不能写成未来日期"}
        require(dao.tasks().any{it.id==taskId}){"任务已调整，请重新打开"}
        val id="manual:$taskId:$day"
        val old=dao.sessions().filter{it.taskId==taskId && it.date==day.toString() && it.id!=id}
        dao.putSessions(old.map{it.copy(seconds=0)}+LearningSession(id,taskId,day.toString(),seconds,System.currentTimeMillis()))
    }

    suspend fun attach(taskId: String, uri: Uri, caption: String, correction: Boolean, asCode: Boolean = false): String = withContext(Dispatchers.IO) {
        val id=UUID.randomUUID().toString()
        val name="$id.${if(asCode)"txt" else "jpg"}"
        val output=File(evidenceDir,name)
        var quality: PhotoQuality? = null
        try {
            if(asCode) {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    val bytes=input.readBounded(2*1024*1024+1)
                    require(bytes.size<=2*1024*1024) { "代码文件不能超过2MB" }; output.writeBytes(bytes)
                }
            } else {
                val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,bounds) }
                require(bounds.outWidth>0 && bounds.outHeight>0) { "无法读取此图片" }
                var sample=1
                while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2400) sample*=2
                val bitmap=context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample }) } ?: error("图片解码失败")
                val orientation=context.contentResolver.openInputStream(uri)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL) }
                val matrix=Matrix().apply {
                    when(orientation) {
                        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f,1f)
                        ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                        ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f,-1f)
                        ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f,1f) }
                        ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                        ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f,1f) }
                        ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
                    }
                }
                val rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true)
                output.outputStream().use { rotated.compress(Bitmap.CompressFormat.JPEG,85,it) }
                quality=runCatching{analyzePhoto(rotated)}.getOrNull()
                if(rotated!==bitmap) rotated.recycle(); bitmap.recycle()
            }
            val sha=runCatching{MessageDigest.getInstance("SHA-256").digest(output.readBytes()).joinToString(""){"%02x".format(it)}}.getOrNull()
            db.withTransaction {
                val task=dao.tasks().first { it.id==taskId }
                dao.putImages(listOf(EvidenceImage(id,taskId,name,System.currentTimeMillis(),caption,correction,mime=if(asCode)"text/plain" else "image/jpeg")))
                if(sha!=null)putRecord("image-sha:$id",sha)
                if(quality!=null)putRecord("image-quality:$id",quality)
                if(task.status !in listOf("已完成","等待复习","需要巩固","已延期")) dao.putTasks(listOf(task.copy(status="已提交证据")))
            }
        } catch(e: Exception) { output.delete(); throw e }
        id
    }

    suspend fun removeImage(image: EvidenceImage) = withContext(Dispatchers.IO) {
        dao.deleteImage(image.id)
        if(dao.images().none { it.fileName==image.fileName }) File(evidenceDir,image.fileName).delete()
    }

    suspend fun addWrong(task: LearningTask, image: EvidenceImage?, type: String, reason: String, solution: String) = db.withTransaction {
        require(reason.isNotBlank()) { "请记录出错原因" }
        val due=LocalDate.now().plusDays(1).toString()
        val id=UUID.randomUUID().toString()
        dao.putWrong(listOf(WrongQuestion(id,task.id,task.nodeId,image?.id,type,reason,solution,due)))
        putRecord("wrong-noted:$id",LocalDate.now().toString())
        if(image!=null) dao.putImages(listOf(image.copy(hasError=true)))
        dao.putReviews(listOf(ReviewSchedule(task.nodeId,due)))
    }

    suspend fun moveTask(task: LearningTask, day: LocalDate, start: Int, minutes: Int, title: String, note: String, source: String, allowOver: Boolean=false) = db.withTransaction {
        val current=dao.tasks().firstOrNull{it.id==task.id} ?: error("任务已调整，请重新打开")
        require(snapshot().canMove(current)){"已有学习记录，请保留原记录并创建续学任务"}
        val oldAssignment=snapshot().assignments.firstOrNull{it.taskId==task.id}
        require(TaskLimits.valid(minutes) && start in 0..1439 && start+minutes<=1440 && title.isNotBlank()){ "请输入有效时间、标题和${TaskLimits.MIN}–${TaskLimits.MAX}分钟时长" }
        val s=snapshot().let { it.copy(assignments=it.assignments.filterNot { a -> a.taskId==task.id }) }
        require(Planner.freeSlots(s,day).any { start>=it.start && start+minutes<=it.end }) { "时段与课程、任务或不可学习时间冲突" }
        require(s.tasks.none { it.id!=task.id && it.nodeId==task.nodeId && it.kind==task.kind && it.date==day.toString() }) { "该日已有相同知识点任务" }
        val others=s.tasks.filter{it.date==day.toString() && it.id!=task.id && it.status!="已延期"}.distinctBy{it.id}.sumOf{it.minutes}
        val before=s.tasks.filter{it.date==day.toString() && it.status!="已延期"}.distinctBy{it.id}.sumOf{it.minutes}
        val after=others+minutes
        val budget=Planner.suggestedMinutes(s,day)
        if(!allowOver && after>before)require(after<=budget){"$day 全天已有 $others 分钟，再改为 $minutes 分钟会超过额度 $budget。勾选临时超额后才会保存。"}
        dao.putTasks(listOf(current.copy(date=day.toString(),minutes=minutes,title=title,note=note,customSource=source)))
        dao.putAssignments(listOf(TaskAssignment(task.id,task.id,day.toString(),start,start+minutes,true)))
        putRecord("task-move-undo",TaskMoveUndo(current,oldAssignment))
        appendOperation("task-move",task.id,"移动 ${current.date} → $day ${start/60}:${(start%60).toString().padStart(2,'0')}，$minutes 分钟")
    }

    /** C06：撤回最近一次任务移动；已有学习记录或任务已变化时拒绝。 */
    suspend fun undoTaskMove(): String = db.withTransaction {
        val s=snapshot()
        val backup=s.record<TaskMoveUndo>("task-move-undo") ?: error("没有可撤回的任务移动")
        val current=s.tasks.firstOrNull{it.id==backup.task.id} ?: error("任务已不在当前计划")
        require(s.canMove(current)){"这项任务已有学习记录，不能撤回移动；请保留当前记录"}
        dao.deleteAssignment(current.id)
        dao.putTasks(listOf(backup.task))
        backup.assignment?.let{dao.putAssignments(listOf(it))}
        dao.deleteVersion("task-move-undo")
        appendOperation("task-move-undo",current.id,"撤回移动，恢复 ${backup.task.date} 原时段")
        "已撤回任务移动；学习记录未被覆盖。"
    }

    suspend fun defer(task: LearningTask) = db.withTransaction {
        val current=dao.tasks().firstOrNull{it.id==task.id} ?: error("任务已调整，请重新打开")
        require(!current.finished() && current.status!="已延期"){"已完成或已延期的任务不能再次延期"}
        val due=maxOf(LocalDate.now(),LocalDate.parse(current.date)).plusDays(1)
        enqueueContinuation(current,due)
        replanForward(due)
    }

    suspend fun deleteUnstarted(task: LearningTask) = db.withTransaction {
        val s=snapshot();val current=s.tasks.first{it.id==task.id}
        require(current.status=="未开始" && !s.hasWork(current)) { "已有学习记录，请使用延期以保留历史" }
        // 删除一个预排时段不应顺带免除原来的学习内容：把这块承接的剩余量还给父任务队列。
        val carried=s.record<Int>("continuation-work:${task.id}")
        val parent=s.identity(current).parentId.takeIf{it.isNotBlank()}
        if(carried!=null && carried>0 && parent!=null){
            s.record<PendingWork>("pending-work:$parent")?.let{work->
                putRecord("pending-work:$parent",work.copy(remainingMinutes=work.remainingMinutes+carried))
            }
            dao.versions().filter{it.id=="continuation-work:${task.id}"}.forEach{dao.deleteVersion(it.id)}
        }
        dao.deleteTask(task.id)
    }

    suspend fun saveNode(node: SyllabusNode) = db.withTransaction {
        require(node.title.isNotBlank() && node.objective.isNotBlank() && node.exercises.isNotBlank() && node.syllabusYear in 2020..2100)
        Planner.validateGraph(dao.nodes().filterNot{it.id==node.id}+node)
        dao.putNodes(listOf(node))
    }

    suspend fun saveCourse(course: CourseSchedule,replan:Boolean=true) = db.withTransaction {
        val s=snapshot()
        require(course.dayOfWeek in 1..7 && course.startMinute in 0..1439 && course.endMinute in 1..1440 && course.startMinute<course.endMinute){"请检查课程星期和上下课时间"}
        require(!s.courseConflict(course)){"与已有学习记录或手动安排的课前后15分钟缓冲冲突，请先调整任务"}
        dao.putCourses(listOf(course))
        if(replan && s.profile.onboarded)replanForward(maxOf(LocalDate.now(),LocalDate.parse(s.profile.startDate)))
    }

    suspend fun importCourseImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val bytes=context.contentResolver.openInputStream(uri)!!.use { it.readBounded(16*1024*1024+1) }
        require(bytes.size<=16*1024*1024) { "截图不能超过16MB" }
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth>0 && bounds.outHeight>0) { "无法读取截图" }
        val file=File(evidenceDir,"course-${UUID.randomUUID()}.img")
        var sample=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2400)sample*=2
        val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample}) ?: error("无法读取截图")
        file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.JPEG,85,it)};bitmap.recycle();file.name
    }
}

