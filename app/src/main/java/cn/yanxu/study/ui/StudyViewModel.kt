package cn.yanxu.study.ui

import android.app.Application
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.yanxu.study.YanXuApp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * 聊天结果携带的实体定位请求，写一次、消费一次。消费页（ReviewScreen/StudyHubScreen）
 * 在进入时检查 vm.pendingFocus，匹配到目标即定位，否则当作未设置。
 */
data class PendingFocus(val kind: String, val id: String)

val android.content.Context.settings by preferencesDataStore("settings")

@OptIn(kotlinx.coroutines.FlowPreview::class)
class StudyViewModel(application: Application) : AndroidViewModel(application) {
    val repo=(application as YanXuApp).repository
    val backups=BackupManager(repo)
    val today=MutableStateFlow(LocalDate.now().toString())
    val state=MutableStateFlow<StudySnapshot?>(null)
    /**
     * W02：聊天助手操作结果携带的实体 ID，导航到对应详情页后由详情页消费。
     * 跨页面状态：写一次、读一次即清，避免误触到下次操作。
     * kind ∈ "note" / "wrong" / "bookmark" / "tasknote"。
     */
    private val _pendingFocus = MutableStateFlow<PendingFocus?>(null)
    val pendingFocus: StateFlow<PendingFocus?> = _pendingFocus
    fun setFocus(kind: String, id: String) { _pendingFocus.value = PendingFocus(kind, id) }
    fun consumeFocus(): PendingFocus? {
        val v = _pendingFocus.value
        _pendingFocus.value = null
        return v
    }
    val busy=MutableStateFlow(false)
    val message=MutableStateFlow<String?>(null)
    /** 恢复失败写在备份列表里。不用底栏条幅，避免挡住「重新选择安全副本」。 */
    val restoreFailureNote=MutableStateFlow<String?>(null)
    /** 恢复预览只存在这里。读 ZIP 不占操作锁，避免和启动重排互相卡住。 */
    private val restoreCleanup=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    /** 页面销毁时 viewModelScope 已经取消，暂存删除必须走这条还活着的清理。 */
    private fun releasePreview(preview:RestorePreview){ restoreCleanup.launch { runCatching { backups.discard(preview) } } }
    private val restoreCoordinator=RestoreCoordinator<RestorePreview>{ releasePreview(it) }
    val restorePreview=restoreCoordinator.preview
    val restorePhase=restoreCoordinator.phase
    /**
     * 仪器测试用来卡住恢复或让排程收尾失败。生产保持 null：
     * 确认仍调用 backups.restore，重排仍调用 repo.plan、重试标记、快照和小组件。
     */
    @Volatile internal var restoreBeforeRun: (suspend () -> Unit)? = null
    @Volatile internal var schedulePlanOverride: (suspend () -> Unit)? = null
    @Volatile internal var scheduleRetryOverride: (suspend () -> Unit)? = null
    @Volatile internal var scheduleStateOverride: (suspend () -> Unit)? = null
    @Volatile internal var scheduleWidgetOverride: (() -> Unit)? = null
    val startupError=MutableStateFlow<String?>(null)
    val timerTask=StudyTimerService.task
    val timerSeconds=StudyTimerService.seconds
    val timerSaveError=StudyTimerService.saveError
    val theme=application.settings.data.map { it[stringPreferencesKey("theme")] ?: "system" }.stateIn(viewModelScope,SharingStarted.Eagerly,"system")
    val reminders=application.settings.data.map { it[booleanPreferencesKey("reminders")] ?: false }.stateIn(viewModelScope,SharingStarted.Eagerly,false)
    val reminderHour=application.settings.data.map { it[intPreferencesKey("reminderHour")] ?: 19 }.stateIn(viewModelScope,SharingStarted.Eagerly,19)
    val roastNotifications=application.settings.data.map{it[booleanPreferencesKey("roastNotifications")] ?: true}.stateIn(viewModelScope,SharingStarted.Eagerly,true)
    val scheduleReminders=application.settings.data.map{it[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)] ?: false}.stateIn(viewModelScope,SharingStarted.Eagerly,false)
    /** C29：桌面卡片遮挡标题与材料。 */
    val widgetPrivacy=application.settings.data.map{it[booleanPreferencesKey("widgetPrivacy")] ?: false}.stateIn(viewModelScope,SharingStarted.Eagerly,false)
    /** C10：学习报告/首页状态/个性话术遮挡。 */
    val privacyMask=application.settings.data.map{it[booleanPreferencesKey("privacyMask")] ?: false}.stateIn(viewModelScope,SharingStarted.Eagerly,false)
    val rolloverMinute=application.settings.data.map{it[intPreferencesKey("rolloverMinute")] ?: 420}.stateIn(viewModelScope,SharingStarted.Eagerly,420)
    val roastRollover=application.settings.data.map{it[booleanPreferencesKey(TaskRolloverWorker.KEY)] ?: true}.stateIn(viewModelScope,SharingStarted.Eagerly,true)
    private val actions=repo.writeActions
    private var libraryReady=false
    private val libraryOpenedAt=android.os.SystemClock.elapsedRealtime()
    private val stateRefreshRequests=Channel<Unit>(Channel.CONFLATED)
    private val stateRefreshWaiters=mutableListOf<CompletableDeferred<Unit>>()
    val scheduleUpdating=MutableStateFlow(false)
    val scheduleError=MutableStateFlow<String?>(null)
    val draftPersistence=MutableStateFlow<String?>(null)
    private val scheduleRequests=Channel<Unit>(Channel.CONFLATED)
    private var pendingFullReplan=false
    private var pendingFullFrom:LocalDate?=null

    /**
     * 2026-11-02（A28）：聊天代次与删除墓碑。
     *
     * 声明必须**在 init 块之前**：init 里就会调 refreshChats()，而它要读聊天代次；
     * Kotlin 按声明顺序初始化字段，晚声明就是 null。
     *
     * 恢复备份会整库替换，删除会话会移除整份记录 —— 这两种情况下"在飞"的迟到结果
     * 都不能再写回去。异步动作开始时记下当时的代次，写回前再比一次；代次变了就丢弃。
     */
    private val chatEpoch=java.util.concurrent.atomic.AtomicLong(0L)
    private val chatDeleted: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** 每个会话是在哪一代创建的：用来区分"并发新建的合法会话"和"恢复前遗留的旧会话"。 */
    private val chatSessionEpoch: MutableMap<String, Long> = java.util.concurrent.ConcurrentHashMap()

    private fun chatEpochNow():Long=chatEpoch.get()

    init {
        // 主动保存与 Room 通知在同一 25ms 窗口合并。读取中到达的新请求留到下一轮，
        // 不用时间戳猜“已经读过”，也不丢弃后续提交；保存回调等待包含本次请求的快照。
        viewModelScope.launch {
            for(request in stateRefreshRequests) {
                delay(25)
                while(stateRefreshRequests.tryReceive().isSuccess) { }
                val waiting=stateRefreshWaiters.toList()
                stateRefreshWaiters.clear()
                try {
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
                    waiting.forEach{it.complete(Unit)}
                } catch(e:CancellationException) {
                    waiting.forEach{it.cancel(e)}
                    throw e
                } catch(e:Exception) {
                    waiting.forEach{it.completeExceptionally(e)}
                    message.value=inputError(e)
                }
            }
        }
        viewModelScope.launch {repo.db.invalidationTracker.createFlow("LearningTask","TaskAssignment","PracticeAttempt","LearningSession","StudyPlanVersion","CourseSchedule","StudyAvailability","MockExam","SyllabusNode","MasteryRecord","ReviewSchedule","WrongQuestion","EvidenceImage","UserProfile","ExamGoal","DailyReflection").collect{if(libraryReady)stateRefreshRequests.trySend(Unit)}}
        viewModelScope.launch { for(request in scheduleRequests)supervisorScope { launch {runScheduleRequest()}.join() } }
        viewModelScope.launch {while(isActive){delay(30000);today.value=LocalDate.now().toString();reconcileSchedule()}}
        val savedTimer=application.getSharedPreferences("study-timer",0)
        if(savedTimer.getString("task",null)!=null)runCatching{androidx.core.content.ContextCompat.startForegroundService(application,android.content.Intent(application,StudyTimerService::class.java))}
        viewModelScope.launch {
            StudyTimerService.switchError.collect { text ->
                if(!text.isNullOrBlank()){
                    message.value=text
                    if(StudyTimerService.switchError.value==text) StudyTimerService.switchError.value=null
                }
            }
        }
        openLibrary()
        refreshChats()
        recoverAbandonedWrongAi()
    }

    /**
     * 2026-11-02（A27）：进程被杀后，错题 AI 的状态可能永久停在"进行中"。
     * 启动时把这类陈旧状态回收成"结果未知"，用户确认后才能重新发起；
     * 聊天侧已有同样机制（refreshChats），错题侧此前缺失。
     */
    private fun recoverAbandonedWrongAi() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val abandoned = withContext(Dispatchers.IO) {
                val snap = repo.snapshot()
                snap.versions.filter { it.id.startsWith("wrong-ai:") }
                    .mapNotNull { version ->
                        val state = snap.record<AiRequestState>(version.id) ?: return@mapNotNull null
                        val recovered = AiRequestMachine.recoverAbandoned(state, now) ?: return@mapNotNull null
                        version.id to recovered
                    }
            }
            if (abandoned.isEmpty()) return@launch
            withContext(Dispatchers.IO) {
                abandoned.forEach { (id, state) -> runCatching { repo.saveAiState(state) } }
            }
            runCatching { reloadState() }
        }
    }

    fun openLibrary() {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                startupError.value=null
                try {
                    val app=getApplication<YanXuApp>()
                    // 2026-10-24：state 是界面直接观察的状态，赋值留在主线程，快照仍在 IO 线程算。
                    // 跨线程写会把重组也带到写线程上（设备 Compose 用例里直接抛
                    // CalledFromWrongThreadException，界面不再更新）。
                    withContext(Dispatchers.IO) {
                        repo.initialize()
                        val enabled=TaskRolloverWorker.enabled(app)
                        TaskRolloverWorker.schedule(app,enabled)
                        // 2026-11-02（A40）：重试上次没删完的 PDF 原件。
                        // 进程在"事务已提交、文件还没删"之间被杀时，文件成了没有索引的孤立文件；
                        // 这里只删数据库里已经不再引用的那些。
                        runCatching{repo.retryPendingPdfDeletes()}
                        val prefs=app.settings.data.first()
                        // 2026-11-02（A17）：启动时课表提醒队列按当前偏好重建。
                        // 关闭时也要走一次，把上一轮留下的排队和去重登记一起清掉。
                        ScheduleAwareReminderWorker.schedule(
                            app,
                            prefs[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)]==true,
                            prefs[intPreferencesKey("reminderHour")] ?: 19
                        )
                    }
                    libraryReady=true
                    reloadState()
                    android.util.Log.i("YanXuStartup","libraryReadyAtMs=${android.os.SystemClock.elapsedRealtime()} libraryWorkMs=${android.os.SystemClock.elapsedRealtime()-libraryOpenedAt} tasks=${state.value?.tasks?.size}")
                    scheduleRequests.trySend(Unit)
                } catch(e: CancellationException) { throw e }
                catch(e: Exception) { startupError.value=inputError(e); recordFault(e,"打开学习库") }
                finally { busy.value=false }
            }
        }
    }

    /** C53：只留一条最近错误摘要。数据库本身失败时静默放弃，不吞掉调用方原本的异常反馈。 */
    private suspend fun recordFault(e: Exception, source: String) {
        if(!libraryReady)return
        runCatching {
            withContext(Dispatchers.IO) {
                repo.putRecord("last-fault", FaultEntry(inputError(e), source, java.time.LocalDateTime.now().toString().take(19)))
            }
        }
    }

    /**
     * 2026-10-24：界面直接观察的状态统一在主线程写。
     *
     * 快照仍在 IO 线程算，只有赋值回到主线程。跨线程写会把「等下一帧」的那次重组
     * 一起带到写线程上：设备 Compose 用例里直接抛 CalledFromWrongThreadException，
     * 界面不再更新（表现为「提交测验后一直等不到复盘页」）。生产环境的重组由主线程
     * 的帧时钟接手，不一定崩，但跨线程写 Compose 状态本身就是错的。
     */
    private suspend fun reloadState() {
        val ready=withContext(Dispatchers.Main.immediate){
            CompletableDeferred<Unit>().also{stateRefreshWaiters+=it;stateRefreshRequests.trySend(Unit)}
        }
        ready.await()
    }

    fun act(success: String?=null, block: suspend ()->Unit) {
        repo.noteScheduleWriteStarted()
        viewModelScope.launch {
          actions.withLock {
            busy.value=true
            // 2026-10-24：state 回到主线程再写（见 openLibrary 里的说明）。
            try { check(libraryReady){"学习库尚未打开，请重试"}; withContext(Dispatchers.IO) { block() }; reloadState(); if(success!=null)message.value=success }
            catch(e: Exception) { if(e is CancellationException)throw e;message.value=inputError(e);recordFault(e,"保存操作") }
            finally { busy.value=false; TodayWidgetProvider.refresh(getApplication()) }
          }
        }
    }
    /**
     * 失败把原因交回调用方，便于对话框恢复按钮并保留输入。成功时 error 为 null。
     * 回调在操作锁释放之后执行，调用方可以再发起下一次保存，不会自己等自己。
     */
    fun actResult(block: suspend ()->Unit, onDone: (String?)->Unit) {
        repo.noteScheduleWriteStarted()
        viewModelScope.launch {
            val error=actions.withLock {
                busy.value=true
                try { check(libraryReady){"学习库尚未打开，请重试"}; withContext(Dispatchers.IO){ block() }; reloadState(); null }
                catch(e: CancellationException){ throw e }
                catch(e: Exception){ recordFault(e,"对话框保存"); inputError(e) }
                finally { busy.value=false }
            }
            onDone(error)
        }
    }
    /** 学习记录已经落盘之后再重排。重排或标记失败都不收回完成，也不把异常抛出这个协程。 */
    fun refreshScheduleAfterSave()=refreshScheduleAfterSave(LocalDate.now().plusDays(1))
    fun refreshScheduleAfterSave(from:LocalDate) {
        pendingFullReplan=true
        pendingFullFrom=listOfNotNull(pendingFullFrom,from).minOrNull()
        scheduleRequests.trySend(Unit)
    }
    private var scheduleNeedsFullReplan=false
    private var failedFullFrom:LocalDate?=null
    private suspend fun runScheduleRequest() {
        if(!libraryReady)return
        val retry=withContext(Dispatchers.IO){repo.dao.versionById("schedule-retry")?.let { runCatching { LocalDate.parse(repo.gson.fromJson(it.description,String::class.java)) }.getOrNull() }}
        val full=pendingFullReplan || scheduleNeedsFullReplan || retry!=null
        val from=listOfNotNull(pendingFullFrom,failedFullFrom,retry).minOrNull() ?: LocalDate.now().plusDays(1)
        pendingFullReplan=false
        pendingFullFrom=null
        scheduleUpdating.value=true
        scheduleError.value=null
        var stale=false
        try {
            if(full) {
                val outcome=withContext(Dispatchers.IO) {
                    settleScheduleAfterSave(
                        plan={ if(schedulePlanOverride!=null)schedulePlanOverride!!.invoke() else {
                            stale=repo.refreshSchedule(rollover=false,from=from,recalculate=true)==ScheduleRefreshResult.STALE
                        } },
                        markRetry={ scheduleRetryOverride?.invoke() ?: repo.putRecord("schedule-retry",from.toString()) },
                        refreshState={ scheduleStateOverride?.invoke() ?: reloadState() },
                        refreshWidget={ scheduleWidgetOverride?.invoke() ?: TodayWidgetProvider.refresh(getApplication()) },
                    )
                }
                scheduleNeedsFullReplan=outcome is ScheduleFinish.Pending
                failedFullFrom=if(scheduleNeedsFullReplan)from else null
                if(scheduleNeedsFullReplan){scheduleError.value=SCHEDULE_PENDING_NOTICE;message.value=SCHEDULE_PENDING_NOTICE}
            } else {
                val result=withContext(Dispatchers.IO){TaskRolloverWorker.reconcile(getApplication(),repo,includePlan=true)}
                stale=result==ScheduleRefreshResult.STALE
                reloadState()
                TodayWidgetProvider.refresh(getApplication())
            }
            if(stale){pendingFullReplan=pendingFullReplan || full;if(full)pendingFullFrom=listOfNotNull(pendingFullFrom,from).minOrNull();scheduleRequests.trySend(Unit)}
        } catch(e:CancellationException){
            if(full){scheduleNeedsFullReplan=true;failedFullFrom=from}
            throw e
        }
        catch(e:Exception){
            scheduleNeedsFullReplan=scheduleNeedsFullReplan || full
            if(full)failedFullFrom=from
            scheduleError.value=if(full)SCHEDULE_PENDING_NOTICE else "学习安排尚未更新，可以重试"
            recordFault(e,"后台更新学习安排")
        } finally {scheduleUpdating.value=false}
    }
    /** 只读 ZIP。不进操作锁，启动时的重排不会挡住「恢复备份？」 */
    fun previewBackup(uri: android.net.Uri) {
        restoreFailureNote.value=null
        viewModelScope.launch {
            try {
                restoreCoordinator.select { withContext(Dispatchers.IO){ backups.preview(uri) } }
            } catch(e: CancellationException) {
                throw e
            } catch(e: Exception) {
                message.value=inputError(e)
                launch { runCatching { recordFault(e, "恢复预览") } }
            }
        }
    }
    fun dismissRestorePreview() {
        viewModelScope.launch {
            when(val decision=restoreCoordinator.cancel()){
                is RestoreCoordinator.Cancel.Drop -> releasePreview(decision.preview)
                is RestoreCoordinator.Cancel.Blocked -> message.value=decision.message
                is RestoreCoordinator.Cancel.Closed -> Unit
            }
        }
    }
    /** 领取当前预览再恢复。恢复中再次调用不会启动第二次，也不会删掉正在用的暂存。 */
    fun confirmRestore() {
        repo.noteScheduleWriteStarted()
        viewModelScope.launch {
            if(timerTask.value!=null && restoreCoordinator.phase.value==RestoreCoordinator.Phase.READY){
                message.value="请先暂停学习计时再恢复；暂停后可以直接再点确认。"
                return@launch
            }
            val outcome=restoreCoordinator.confirm { preview ->
                actions.withLock {
                    busy.value=true
                    try {
                        withContext(Dispatchers.IO){ restoreBeforeRun?.invoke(); backups.restore(preview) }
                        libraryReady=true
                        reloadState()
                    } finally { busy.value=false }
                }
            }
            when(outcome){
                is RestoreCoordinator.Confirm.Done -> {
                    restoreFailureNote.value=null
                    // 2026-11-02（A28）：恢复换了整库。聊天缓存、草稿和在飞请求全部作废 ——
                    // 否则恢复前的会话会重新出现在列表里，草稿保存还会把它们写回磁盘，
                    // 恢复时被清掉的附件也会变成悬空引用。
                    resetChatCacheAfterRestore()
                    message.value="备份已恢复"
                }
                is RestoreCoordinator.Confirm.Failed -> {
                    val reason=inputError(outcome.error).trim().trimEnd('。')
                    restoreFailureNote.value="恢复失败：$reason。请重新选择备份后再恢复。"
                    launch { runCatching { recordFault(outcome.error, "恢复备份") } }
                }
                is RestoreCoordinator.Confirm.Ignored -> if(restoreCoordinator.phase.value==RestoreCoordinator.Phase.RESTORING){
                    message.value="恢复还在进行，不能再次确认。"
                }
            }
        }
    }
    override fun onCleared() {
        restoreCoordinator.abandonUnclaimed()
        super.onCleared()
    }
    private val draftEpoch=mutableMapOf<String,Int>()
    fun currentDraftEpoch(key:String)=draftEpoch[key] ?: 0
    fun bumpDraftEpoch(key:String):Int { val next=(draftEpoch[key] ?: 0)+1; draftEpoch[key]=next; return next }
    /** 空字符串也是用户修改。epoch 不一致时放弃，避免提交后的延迟保存把草稿写回来。 */
    fun flushText(key:String,epoch:Int,value:String,deleteIfEqual:String?=null) {
        repo.noteScheduleWriteStarted()
        viewModelScope.launch {
            actions.withLock {
                if(!libraryReady || (draftEpoch[key] ?: 0)!=epoch)return@withLock
                draftPersistence.value="正在保存草稿"
                runCatching { withContext(Dispatchers.IO) {
                    if(deleteIfEqual!=null && value==deleteIfEqual){ if(repo.dao.versionById(key)!=null)repo.dao.deleteVersion(key) }
                    else repo.putRecord(key,value)
                }; reloadState(); draftPersistence.value="草稿已保存" }.onFailure { error ->
                    error.rethrowIfCancelled()
                    draftPersistence.value="草稿保存失败，请重试"
                    message.value="草稿保存失败，请检查存储空间"
                }
            }
        }
    }
    /** epoch 不一致时放弃。提交前先抬高 epoch，迟到的保存不能把已封存的草稿写回来。空选择也是有效修改。 */
    fun saveQuizDraft(id:String,draft:QuizDraft,epoch:Int){repo.noteScheduleWriteStarted();viewModelScope.launch{actions.withLock{
        if(!libraryReady || (draftEpoch["quiz-draft:$id"] ?: 0)!=epoch)return@withLock
        draftPersistence.value="正在保存草稿"
        runCatching{withContext(Dispatchers.IO){repo.db.withTransaction{
            repo.putRecord("quiz-draft:$id",draft)
            if(!draft.active)repo.dao.deleteVersion("quiz-assistance:$id")
        }};reloadState();draftPersistence.value="草稿已保存"}.onFailure{error->
            error.rethrowIfCancelled()
            draftPersistence.value="草稿保存失败，请重试"
            message.value="答题草稿保存失败，请检查存储空间"
        }
    }}}
    fun refresh()=act { }
    /** D05：打开作答即登记小测会话身份，与是否已选答案无关；辅助证据不再只依赖可能未落盘的草稿。 */
    fun registerQuizSession(taskId:String){if(!libraryReady)return;repo.noteScheduleWriteStarted();viewModelScope.launch{actions.withLock{runCatching{withContext(Dispatchers.IO){repo.openQuizSession(taskId)}}}}}
    fun reconcileSchedule() {
        today.value=LocalDate.now().toString()
        if(!libraryReady || state.value?.profile?.onboarded!=true)return
        scheduleRequests.trySend(Unit)
    }
    fun setTheme(value: String)=act { getApplication<Application>().settings.edit { it[stringPreferencesKey("theme")]=value } }
    fun setRoastRollover(enabled:Boolean)=act {
        getApplication<Application>().settings.edit{it[booleanPreferencesKey(TaskRolloverWorker.KEY)]=enabled}
        TaskRolloverWorker.schedule(getApplication(),enabled)
    }
    fun setRolloverPreferences(notify:Boolean,minute:Int)=act {
        require(minute in 0..420){"日结时间请设置在00:00–07:00"}
        getApplication<Application>().settings.edit{it[booleanPreferencesKey("roastNotifications")]=notify;it[intPreferencesKey("rolloverMinute")]=minute}
        TaskRolloverWorker.schedule(getApplication(),TaskRolloverWorker.enabled(getApplication()))
    }
    /**
     * 2026-11-02（A17）：提醒小时或开关变化后，**两个队列都要按最终偏好重建**。
     * 之前只重建普通提醒：改完小时后课表提醒仍按旧小时排；
     * 恢复备份时也只有普通提醒被重建，课表提醒直接不排。
     */
    private suspend fun rebuildReminderQueues() {
        val app = getApplication<Application>()
        val prefs = app.settings.data.first()
        val hour = prefs[intPreferencesKey("reminderHour")] ?: 19
        ReminderWorker.schedule(app, prefs[booleanPreferencesKey("reminders")] ?: false, hour)
        ScheduleAwareReminderWorker.schedule(app, prefs[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)] ?: false, hour)
    }
    fun setReminders(enabled: Boolean,hour: Int)=act {
        require(hour in 0..23)
        getApplication<Application>().settings.edit { it[booleanPreferencesKey("reminders")]=enabled; it[intPreferencesKey("reminderHour")]=hour }
        rebuildReminderQueues()
    }
    fun setScheduleReminders(enabled:Boolean)=act {
        getApplication<Application>().settings.edit{it[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)]=enabled}
        rebuildReminderQueues()
    }
    /** 第零节：切换排程口径（默认忽略课程占用）。写完立刻按新口径重排未来未完成任务。 */
    fun setExamFocusMode(ignoreCourses:Boolean)=act {
        val text=repo.setExamFocusMode(ignoreCourses,replan=false)
        withContext(Dispatchers.Main.immediate){message.value=text;refreshScheduleAfterSave(LocalDate.now())}
    }
    fun setWidgetPrivacy(enabled:Boolean)=act("桌面卡片已${if(enabled)"遮挡标题" else "显示标题"}") {
        getApplication<Application>().settings.edit{it[booleanPreferencesKey("widgetPrivacy")]=enabled}
        TodayWidgetProvider.refresh(getApplication())
    }
    /** 周末课环境就绪状态：只有用户确认或已执行证据才能改成"就绪"。 */
    fun setWeekendEnvironment(state: WeekendEnvironment.State)=act("已记录周末课环境状态") {
        repo.setWeekendEnvironment(state)
    }
    fun setPrivacyMask(enabled:Boolean)=act("隐私遮挡已${if(enabled)"开启" else "关闭"}") {
        getApplication<Application>().settings.edit{it[booleanPreferencesKey("privacyMask")]=enabled}
        TodayWidgetProvider.refresh(getApplication())
    }
    fun startTimer(task:LearningTask,explicit:Boolean=false) {
        if(!libraryReady){message.value="学习库尚未打开，请重试";return}
        // 2026-11-02（A24）：未来任务不能开始；历史任务只有用户明确点"开始学习"时才允许，
        // 打开页面这类自动进入不替用户开始计时。
        val day=runCatching{LocalDate.parse(task.date)}.getOrNull()
        val today=LocalDate.now()
        val future=day==null || day.isAfter(today)
        val historical=day!=null && day.isBefore(today)
        if(future || (!explicit&&historical) || task.finished() || task.status=="已延期"){message.value="请打开今天尚未完成的任务";return}
        // 重复进入同一任务不重开会话、不重置已学时长；服务端也用互斥锁串行化。
        if(timerTask.value==task.id)return
        repo.noteScheduleWriteStarted()
        val previous=timerTask.value
        if(previous!=null){
            val name=state.value?.tasks?.find{it.id==previous}?.title ?: "上一项"
            message.value="已保存「$name」的计时，现在开始「${task.title}」"
        }
        androidx.core.content.ContextCompat.startForegroundService(getApplication(),android.content.Intent(getApplication(),StudyTimerService::class.java).putExtra("task",task.id))
        TodayWidgetProvider.refresh(getApplication())
    }

    /**
     * F09 统一学习入口：任务标题、继续、开始专注、桌面卡片等进入今天可执行任务时，
     * 都自动开始或接续计时；已授权无障碍时按约定联动一小时手机管控，未授权保持真实状态，
     * 由任务页状态条提供真实提示与系统设置入口。历史、未来、已完成或已延期任务不计时、不管控。
     */
    fun enterTaskForStudy(task:LearningTask,explicit:Boolean=false) {
        // 2026-11-02（A24）：历史任务默认只查看，不自动计时、不开启管控。
        // 用户明确点"开始学习"（explicit=true）时仍可主动开始。
        val day=runCatching{LocalDate.parse(task.date)}.getOrNull()
        if(day==null||day!=LocalDate.now()){ if(!explicit)return }
        if(task.finished() || task.status=="已延期")return
        val resuming=timerTask.value==task.id
        startTimer(task,explicit)
        linkStudyGuard(resuming)
    }

    private fun linkStudyGuard(resuming:Boolean) {
        val guard=(getApplication() as YanXuApp).phoneGuard
        if(!guard.enabled() || guard.remaining()>0)return
        if(guard.start(messaging=true,fromStudy=true) && !resuming)message.value="已开始这一小时的专注；管控与计时同时生效"
    }

    fun pauseTimer(){
        repo.noteScheduleWriteStarted()
        val previous=timerTask.value
        val name=state.value?.tasks?.find{it.id==previous}?.title
        val guard=(getApplication() as YanXuApp).phoneGuard
        // 学习计时暂停时结束联动管控，不留无人管理的一小时；手动从管控页开启的不受影响。
        val stoppedLinkedGuard=guard.remaining()>0 && guard.linkedToStudy()
        if(stoppedLinkedGuard)guard.stop()
        if(name!=null)message.value="已暂停「$name」的计时"+if(stoppedLinkedGuard)"，联动管控也已结束" else ""
        getApplication<Application>().startService(android.content.Intent(getApplication(),StudyTimerService::class.java).setAction("stop"))
        TodayWidgetProvider.refresh(getApplication())
    }

    // ---- F01：拍题与错题写入。先落本地，再谈联网。 ----
    fun attachRole(taskId:String,uri:android.net.Uri,role:String,caption:String="",correction:Boolean=false,onSaved:(String,PhotoQuality?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val result=withContext(Dispatchers.IO) {
                        val id=repo.attach(taskId,uri,caption,correction)
                        val snap=repo.snapshot()
                        id to snap.record<PhotoQuality>("image-quality:$id")
                    }
                    reloadState()
                    onSaved(result.first,result.second)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"保存错题图片")
                } finally { busy.value=false }
            }
        }
    }

    fun persistCaptureDraft(draft:CaptureQueueDraft) {
        viewModelScope.launch { withContext(Dispatchers.IO){repo.saveCaptureQueueDraft(draft)} }
    }
    fun saveCaptureQueue(task:LearningTask,groups:List<List<ImageRole>>,sourceBook:String,sharedMaterial:String,onSaved:(List<String>)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val ids=withContext(Dispatchers.IO){repo.addWrongGroups(task,groups,sourceBook=sourceBook,sharedMaterial=sharedMaterial)}
                    withContext(Dispatchers.IO){repo.clearCaptureQueueDraft()}
                    reloadState()
                    onSaved(ids)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"连续拍题归档")
                } finally { busy.value=false }
            }
        }
    }

    fun saveCaptureQueueGroups(groups:List<CaptureGroup>,sharedMaterial:String,onSaved:(List<String>)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val ids=withContext(Dispatchers.IO){repo.addWrongQueueGroups(groups,sharedMaterial=sharedMaterial)}
                    withContext(Dispatchers.IO){repo.clearCaptureQueueDraft()}
                    reloadState()
                    onSaved(ids)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"连续拍题归档")
                } finally { busy.value=false }
            }
        }
    }

    val aiOcrBusy=MutableStateFlow(false)
    private var aiOcrJob:Job?=null
    fun ocrPage(bytes:ByteArray,onDone:(AiOcrResult)->Unit) {
        if(aiOcrBusy.value){message.value="上一次识别还在进行中";return}
        aiOcrBusy.value=true
        aiOcrJob=viewModelScope.launch {
            try {
                val result=withContext(Dispatchers.IO){
                    val mime=AiWire.detectImageMime(bytes) ?: return@withContext AiOcrResult.Failure("图片格式不支持，请选择 JPEG、PNG、GIF 或 WebP；原图仍保留")
                    val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                    if(bounds.outWidth<=0 || bounds.outHeight<=0) return@withContext AiOcrResult.Failure("图片无法解码，请重新选择；原图仍保留")
                    if(maxOf(bounds.outWidth,bounds.outHeight)>8192) return@withContext AiOcrResult.Failure("图片边长超过 8192 像素，请缩小后重试；原图仍保留")
                    aiService.ocrPage(AiWireImage(mime,bytes))
                }
                onDone(result)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                onDone(AiOcrResult.Failure(inputError(e)));recordFault(e,"资料OCR")
            } finally { aiOcrBusy.value=false;aiOcrJob=null }
        }
    }
    fun cancelOcr(){aiOcrJob?.cancel();aiOcrBusy.value=false;message.value="已取消等待；服务端是否已执行/计费无法确认"}

    fun importPdf(uri:android.net.Uri,name:String,onDone:(PdfMaterial)->Unit) {
        viewModelScope.launch {
            try {
                val material=withContext(Dispatchers.IO){repo.importPdf(uri,name)}
                reloadState()
                message.value="PDF 已导入本机；需要逐页 OCR 后才能搜索"
                onDone(material)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                message.value=inputError(e);recordFault(e,"导入PDF")
            }
        }
    }

    /** 2026-11-02（A40）：删除的提示由仓库层给出 —— 文件暂时删不掉时会说明会重试。 */
    fun deletePdfMaterial(id:String)=act{
        val text=withContext(Dispatchers.IO){repo.deletePdfMaterial(id)}
        message.value=text
    }

    fun saveTextMaterial(name:String,text:String,taskId:String,book:String,pdfId:String="",page:Int=0,onDone:()->Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO){repo.saveTextMaterial(name,text,taskId,book,pdfId,page)}
                reloadState()
                message.value="文字资料已保存；只做本地文字查找，不做 OCR"
                onDone()
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                message.value=inputError(e);recordFault(e,"保存文字资料")
            }
        }
    }

    /** R04：同页重识别用稳定记录 ID 替换旧版本；迟到响应不会写成别的页。 */
    fun savePdfPageText(pdfId:String,page:Int,name:String,text:String,onDone:(String?)->Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO){repo.savePdfPageText(pdfId,page,name,text)}
                reloadState()
                message.value="第 $page 页 OCR 已保存；同页重识别会替换旧版本"
                onDone(null)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                val message=inputError(e);recordFault(e,"保存文字资料");onDone(message)
            }
        }
    }
    fun deleteTextMaterial(id:String)=act("文字资料已删除"){repo.deleteTextMaterial(id)}

    fun undoTaskMove() = act("已撤回任务移动") { repo.undoTaskMove() }

    fun captureWrong(
        task:LearningTask,statement:String,original:String,roles:List<ImageRole>,
        baseDifficulty:Int,personalDifficulty:Int,errorTypes:List<String>,method:String,
        correction:String,sourceType:String,sourceBook:String,sourceLocator:String,
        onSaved:(WrongCaptureResult)->Unit
    ) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val result=withContext(Dispatchers.IO) {
                        repo.addWrongFromCapture(
                            task,statement,original,roles,baseDifficulty,personalDifficulty,errorTypes,method,
                            sourceType=sourceType,sourceBook=sourceBook,sourceLocator=sourceLocator,correction=correction
                        )
                    }
                    reloadState()
                    onSaved(result)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"保存错题")
                } finally { busy.value=false }
            }
        }
    }

    fun captureWrongBatch(
        task:LearningTask,questions:List<SplitQuestionInput>,roles:List<ImageRole>,
        baseDifficulty:Int,personalDifficulty:Int,errorTypes:List<String>,method:String,
        correction:String,sourceType:String,sourceBook:String,sharedMaterial:String="",
        onSaved:(List<String>)->Unit
    ) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val ids=withContext(Dispatchers.IO) {
                        repo.addWrongBatch(task,questions,roles,baseDifficulty,personalDifficulty,errorTypes,method,sourceType,sourceBook,correction,sharedMaterial)
                    }
                    reloadState()
                    onSaved(ids)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"保存多题错题")
                } finally { busy.value=false }
            }
        }
    }

    fun swapTasks(a:LearningTask,b:LearningTask,onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    val text=withContext(Dispatchers.IO){repo.swapTasks(a,b)}
                    message.value=text; null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"换科");inputError(e)
                } finally { busy.value=false }
                reloadState()
                onDone(error)
            }
        }
    }

    fun undoSwap(onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    val text=withContext(Dispatchers.IO){repo.undoSwap()}
                    message.value=text; null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"撤回换科");inputError(e)
                } finally { busy.value=false }
                reloadState()
                onDone(error)
            }
        }
    }

    fun startPaperExam(subject:String,source:String,year:Int,minutes:Int,groups:List<cn.yanxu.study.engine.PaperExamGroup>,onTaskId:(String)->Unit) {
        if(timerTask.value!=null){message.value="先暂停当前计时，再开始整卷";return}
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val task=withContext(Dispatchers.IO){repo.createPaperExamTask(subject,source,year,minutes,groups)}
                    reloadState()
                    enterTaskForStudy(task)
                    onTaskId(task.id)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"开始整卷")
                } finally { busy.value=false }
            }
        }
    }
    fun updatePaperExamGroup(taskId:String,index:Int,score:Int?=null,maximum:Int?=null,elapsedSeconds:Long?=null,selfScored:Boolean?=null) {
        act { repo.updatePaperExamGroup(taskId,index,score,maximum,elapsedSeconds,selfScored) }
    }
    fun finishPaperExam(taskId:String,reason:String,independence:Int,strictTimed:Boolean,onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    // 2026-11-02（A12）：暂停是异步的，落盘前先把"还没写进库的那一段计时"读出来。
                    val live=livePaperSeconds(taskId)
                    pauseTimer()
                    withContext(Dispatchers.IO){repo.finishPaperExam(taskId,emptyMap(),emptyMap(),reason,independence,strictTimed,live)}
                    message.value="整卷记录已保存；没有生成预测分或备用小测"
                    null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"结束整卷");inputError(e)
                } finally { busy.value=false }
                reloadState()
                onDone(error)
            }
        }
    }

    /** 当前计时是否正跑在这份整卷上；是就把还没落盘的秒数读出来。 */
    private fun livePaperSeconds(taskId:String):Long =
        if(StudyTimerService.task.value==taskId) StudyTimerService.seconds.value else 0L

    fun saveAndFinishPaperExam(taskId:String,scores:Map<Int,Int>,maxima:Map<Int,Int>,reason:String,independence:Int,strictTimed:Boolean,onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    val live=livePaperSeconds(taskId)
                    pauseTimer()
                    withContext(Dispatchers.IO){repo.finishPaperExam(taskId,scores,maxima,reason,independence,strictTimed,live)}
                    message.value="整卷记录已保存；没有生成预测分或备用小测"
                    null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"结束整卷");inputError(e)
                } finally { busy.value=false }
                reloadState()
                onDone(error)
            }
        }
    }

    fun explainWrong(statement:String,explanation:String,onDone:(AiExplainResult)->Unit) {
        if(explanation.isBlank()){onDone(AiExplainResult.Failure("先用自己的话写一两句，再请 AI 指出遗漏"));return}
        viewModelScope.launch {
            try {
                val result=withContext(Dispatchers.IO){aiService.evaluateExplanation(statement,explanation)}
                onDone(result)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                onDone(AiExplainResult.Failure(inputError(e)));recordFault(e,"讲题反馈")
            }
        }
    }

    /** 2026-11-02（A36 复核）：[fingerprint] 是发起请求时的题干指纹，迟到反馈会被拒绝。 */
    fun saveExplanation(wrongId:String,explanation:String,feedback:String,ok:Boolean,fingerprint:String="") {
        act("讲题记录已保存；不记客观正确或掌握") { repo.saveExplanation(wrongId,explanation,feedback,ok,fingerprint) }
    }

    fun paperRevisit(batch:PaperResultBatch,onReady:(List<String>)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val ids=withContext(Dispatchers.IO){
                        val created=repo.convertPaperWrongs(batch)
                        val all=repo.paperBatchWrongIds(batch)
                        if(created>0)message.value="已把 $created 个题号转入同一错题本"
                        all
                    }
                    reloadState()
                    onReady(ids)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"纸书回访")
                } finally { busy.value=false }
            }
        }
    }

    fun reviewWrong(
        wrongId:String,correct:Boolean,usedHint:Boolean=false,sawAnswer:Boolean=false,guessed:Boolean=false,
        source:String="objective",attemptKey:String="",onDone:(ArchiveDecision)->Unit={}
    ) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                try {
                    val decision=withContext(Dispatchers.IO){repo.recordWrongEvent(wrongId,correct,usedHint,sawAnswer,guessed,independence=if(source=="self")2 else 0,source=source,attemptKey=attemptKey)}
                    reloadState()
                    // 2026-11-02（A04）：反馈要闭合——不只归档时才有回执。
                    // 未计入、未达规则、已重复记录都要让用户看到这一次的结论。
                    if(decision.reason.isNotBlank())message.value=decision.reason
                    onDone(decision)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"记录错题复习")
                    onDone(ArchiveDecision(false,inputError(e)))
                } finally { busy.value=false }
            }
        }
    }

    // ---- F08：课表导入。AI 只提取，规则校验与应用都在本地。 ----
    val aiTimetableBusy=MutableStateFlow(false)
    fun aiExtractTimetable(text:String,image:AiWireImage?,semesterStart:String,periods:List<PeriodTime>?,onDone:(AiTimetableResult)->Unit) {
        if(aiTimetableBusy.value){message.value="上一次课表识别还在进行中";return}
        aiTimetableBusy.value=true
        viewModelScope.launch {
            try {
                val result=withContext(Dispatchers.IO){
                    aiService.extractTimetable(AiTimetableInput(text,listOfNotNull(image),semesterStart,periods))
                }
                onDone(result)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                onDone(AiTimetableResult.Failure(AiErrors.UNKNOWN,inputError(e)));recordFault(e,"课表识别")
            } finally { aiTimetableBusy.value=false }
        }
    }
    // ---- C21：AI 只给分题草稿，必须预览校正后保存。 ----
    val aiSplitBusy=MutableStateFlow(false)
    fun aiSplitQuestions(images:List<AiWireImage>,subject:String,book:String,onDone:(AiSplitResult)->Unit) {
        if(aiSplitBusy.value){message.value="上一次分题还在进行中";return}
        viewModelScope.launch {
            aiSplitBusy.value=true
            try {
                val result=withContext(Dispatchers.IO){aiService.extractSplitQuestions(images,subject,book)}
                onDone(result)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                onDone(AiSplitResult.Failure(inputError(e)));recordFault(e,"AI分题")
            } finally { aiSplitBusy.value=false }
        }
    }

    // ---- C34：目录只提取，页码由用户核实后再保存。 ----
    val aiTocBusy=MutableStateFlow(false)
    fun aiExtractToc(images:List<AiWireImage>,book:String,edition:String,onDone:(AiTocResult)->Unit) {
        if(aiTocBusy.value){message.value="上一次目录识别还在进行中";return}
        viewModelScope.launch {
            aiTocBusy.value=true
            try {
                val result=withContext(Dispatchers.IO){aiService.extractToc(AiTocInput(images,book,edition))}
                onDone(result)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                onDone(AiTocResult.Failure(inputError(e)));recordFault(e,"目录识别")
            } finally { aiTocBusy.value=false }
        }
    }
    fun applyTimetable(imported:List<ParsedCourse>,semesterStart:String,fingerprint:String,onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    withContext(Dispatchers.IO){repo.applyTimetableImport(imported,semesterStart,fingerprint)}
                    null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"应用课表");inputError(e)
                } finally { busy.value=false }
                reloadState()
                onDone(error)
            }
        }
    }
    fun undoTimetable(onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    val text=withContext(Dispatchers.IO){repo.undoTimetableImport()}
                    message.value=text; null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"撤回课表");inputError(e)
                } finally { busy.value=false }
                reloadState()
                onDone(error)
            }
        }
    }

    // ---- F01：AI 分析。密钥只在本地加密保存，不进入学习备份或日志。 ----
    val followBusy=MutableStateFlow<Set<String>>(emptySet())
    /** C43：只带当前题目必要上下文；失败保留问题与本地记录，不自动重发。 */
    fun askFollowUp(wrongId:String,kind:String,question:String,onDone:(String?)->Unit) {
        if(followBusy.value.contains(wrongId))return
        if(question.isBlank()){message.value="先写下要问的问题";onDone("问题为空");return}
        followBusy.value=followBusy.value+wrongId
        viewModelScope.launch {
            try {
                val context=withContext(Dispatchers.IO){
                    val s=repo.snapshot()
                    val wrong=s.wrong.firstOrNull{it.id==wrongId} ?: error("这道错题已不在记录里")
                    val meta=s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
                    Triple(s,wrong,meta)
                }
                val (s,wrong,meta)=context
                val fp=statementFingerprint(meta.statement,meta.roles(ImageRoles.ORIGINAL)+meta.roles(ImageRoles.CORRECTION),meta.aiRevision)
                val result=withContext(Dispatchers.IO){
                    aiService.askFollowUp(AiFollowUpInput(
                        statement=meta.statement.ifBlank{wrong.reason}, correction=s.wrongCorrectionText(wrong,meta),
                        aiIssue=meta.aiIssue, aiBasis=meta.aiBasis, kind=kind, question=question
                    ))
                }
                val record=when(result){
                    is AiFollowUpResult.Success -> cn.yanxu.study.engine.FollowUpRecord(
                        id=UUID.randomUUID().toString(),kind=kind,question=question,answer=result.answer,
                        fingerprint=fp,inputTokens=result.inputTokens,outputTokens=result.outputTokens,model=result.model
                    )
                    is AiFollowUpResult.Failure -> cn.yanxu.study.engine.FollowUpRecord(
                        id=UUID.randomUUID().toString(),kind=kind,question=question,answer="",
                        fingerprint=fp,status="failed",error=result.message
                    )
                }
                withContext(Dispatchers.IO){repo.saveFollowUp(wrongId,record)}
                reloadState()
                if(result is AiFollowUpResult.Failure){message.value=result.message;onDone(result.message)}else onDone(null)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                message.value=inputError(e);recordFault(e,"题目追问");onDone(inputError(e))
            } finally { followBusy.value=followBusy.value-wrongId }
        }
    }

    val aiBusy=MutableStateFlow<Set<String>>(emptySet())
    private val aiKeys=AiKeyStore(application)
    private val aiJobs=mutableMapOf<String,Job>()
    private val aiService by lazy { DeepSeekService(keyProvider={aiKeys.get()}) }

    fun saveAiKey(key:String){act("密钥已保存在本机加密存储；不会进入学习备份"){require(aiKeys.save(key)){"无法写入本机安全存储，密钥未保存"}}}
    fun clearAiKey(){act("已移除本机保存的密钥"){aiKeys.clear()}}

    /** 用户主动发起才上传：先把范围说清楚，再调用；进行中/未知结果不重复发送。 */
    fun analyzeWrong(
        wrongId:String,
        wantFullAnswer:Boolean,
        userWork:String="",
        statementOverride:String?=null,
        correctionOverride:String?=null,
        includeImages:Boolean=true
    ) {
        if(aiBusy.value.contains(wrongId)){message.value="这次分析还在进行中，不会重复发送";return}
        // 在协程启动前占位，避免首次读库挂起时快速双击创建第二个请求。
        aiBusy.value=aiBusy.value+wrongId
        aiJobs[wrongId]=viewModelScope.launch {
            val begin=runCatching {
                withContext(Dispatchers.IO){
                    val s=repo.snapshot()
                    val wrong=s.wrong.firstOrNull{it.id==wrongId} ?: error("这道错题已不在记录里")
                    val meta=s.wrongMeta(wrongId) ?: s.synthesizedWrongMeta(wrong)
                    val stmt=statementOverride ?: meta.statement
                    val roles=meta.roles(ImageRoles.ORIGINAL)+meta.roles(ImageRoles.CORRECTION)
                    val fp=statementFingerprint(stmt,roles,meta.aiRevision)
                    val previous=s.aiRequest(wrongId)
                    val state=AiRequestMachine.begin(previous,wrongId,UUID.randomUUID().toString(),fp,meta.aiRevision,System.currentTimeMillis())
                        ?: error(if(previous?.status==AiRequestState.UNKNOWN)"上次请求结果未知，服务端可能已执行。请先确认状态再决定是否重发。" else "这次分析还在进行中，不会重复发送")
                    repo.saveAiState(state)
                    Triple(state,meta,s)
                }
            }.getOrElse{e->
                aiBusy.value=aiBusy.value-wrongId
                aiJobs.remove(wrongId)
                if(e is CancellationException)throw e
                message.value=inputError(e);return@launch
            }
            val (request,meta,snap)=begin
            try {
                val images=try {
                    if(includeImages)withContext(Dispatchers.IO){repo.aiImagesForWrong(meta)}else emptyList()
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    // 图片读不了就不发请求：原图和原记录都不动，但要让用户知道为什么没发出去。
                    message.value=inputError(e)
                    withContext(Dispatchers.IO){repo.saveAiState(AiRequestMachine.failure(request,AiErrors.BAD_REQUEST,inputError(e),System.currentTimeMillis()))}
                    return@launch
                }
                val node=snap.nodes.find{it.id==meta.nodeId}
                val subject=snap.subjects.find{it.id==node?.subjectId}?.name ?: node?.subjectId.orEmpty()
                val input=AiWrongInput(
                    subject=subject, chapter=node?.chapter.orEmpty(), nodeTitle=node?.title.orEmpty(),
                    statement=statementOverride ?: meta.statement,
                    correction=correctionOverride ?: "",
                    userWork=userWork, images=images, wantFullAnswer=wantFullAnswer,
                    knowledgeCandidates=snap.nodes.filter { it.subjectId == node?.subjectId }.take(40).map { it.id to it.title }
                )
                val result=withContext(Dispatchers.IO){aiService.analyze(input)}
                withContext(Dispatchers.IO){
                    val current=repo.snapshot()
                    val currentMeta=current.wrongMeta(wrongId)
                    val currentFp=currentMeta?.let{statementFingerprint(it.statement,it.roles(ImageRoles.ORIGINAL)+it.roles(ImageRoles.CORRECTION),it.aiRevision)}
                    when {
                        currentMeta==null -> repo.saveAiState(request.copy(status=AiRequestState.CANCELLED,errorMessage="这道错题已不在记录里，响应未保存"))
                        currentFp!=request.fingerprint -> repo.saveAiState(request.copy(status=AiRequestState.CANCELLED,errorMessage="题干或图片在这次请求期间改过，旧响应未覆盖新内容"))
                        result is AiServiceResult.Success -> {
                            val applied=repo.applyAiAnalysis(wrongId,request,result.analysis)
                            if(applied)repo.putRecord("ai-last-generation",AiGenerationRecord(true,result.model,System.currentTimeMillis()))
                            repo.saveAiState(
                                if(applied)AiRequestMachine.success(request,result.inputTokens,result.outputTokens,result.model,System.currentTimeMillis())
                                else request.copy(status=AiRequestState.CANCELLED,errorMessage="题目版本已变化，旧响应未保存")
                            )
                        }
                        result is AiServiceResult.Failure -> repo.saveAiState(AiRequestMachine.failure(request,result.kind,result.message,System.currentTimeMillis()))
                    }
                }
            } catch(e: CancellationException) {
                // 2026-11-02（A27）：父协程已取消，普通 withContext 会在进入块之前就抛取消，
                // 落盘根本不会执行 → 状态永远停在"进行中"，这道题再也发不起分析。
                // 必须用 NonCancellable 完成这一次落盘。
                withContext(NonCancellable+Dispatchers.IO){runCatching{repo.saveAiState(AiRequestMachine.cancel(request,System.currentTimeMillis()))}}
                throw e
            } catch(e: Exception) {
                withContext(Dispatchers.IO){runCatching{repo.saveAiState(AiRequestMachine.failure(request,AiErrors.UNKNOWN,inputError(e),System.currentTimeMillis()))}}
                recordFault(e,"AI分析")
            } finally {
                aiBusy.value=aiBusy.value-wrongId
                aiJobs.remove(wrongId)
                runCatching{withContext(NonCancellable){reloadState()}}
            }
        }
    }

    fun cancelAi(wrongId:String){aiJobs[wrongId]?.cancel();message.value="已取消这次分析；本地原稿仍在"}

    /** R05：AI 建议与用户确认分开；这里只在用户点“保存更正/采用建议”时写实际分类。 */
    fun confirmWrongClassification(wrongId:String,nodeId:String?,errorTypes:List<String>,base:Int,personal:Int,method:String,statement:String?=null,answer:String?=null,onDone:()->Unit={}) {
        act("分类已确认；筛选和复习会使用这次保存的分类") {
            // 2026-11-02（A08）：参考答案/订正也要一起保存，不能只传题干与分类。
            repo.confirmWrongClassification(wrongId,nodeId,errorTypes,base,personal,method,statement,answer)
            withContext(Dispatchers.Main){onDone()}
        }
    }

    /** 用户确认“结果未知”的请求不再重发，才允许下一次主动请求。 */
    fun acknowledgeUnknownAi(wrongId:String){act {
        val s=repo.snapshot();val state=s.aiRequest(wrongId) ?: return@act
        require(state.status==AiRequestState.UNKNOWN){"当前不是未知结果状态"}
        repo.saveAiState(state.copy(status=AiRequestState.FAILED,errorMessage="用户已确认上次结果未知，之后可手动重发"))
    }}

    // ---- 全局 AI 设置与多轮对话 ----
    val aiTest=MutableStateFlow<AiTestUiState>(AiTestUiState.Idle)
    val chatSessions=MutableStateFlow<List<ChatSession>>(emptyList())
    val chatBusy=MutableStateFlow<Set<String>>(emptySet())
    val chatAttachmentBusy=MutableStateFlow<Set<String>>(emptySet())
    private val chatJobs=mutableMapOf<String,Job>()
    private val chatDraftJobs=mutableMapOf<String,Job>()
    private val aiCredentialMutex=Mutex()
    /** D02：所有会话落盘串行化；回复完成只合并它自己的那条消息，不再整份旧会话盖掉较新的草稿。 */
    private val chatMutex=Mutex()
    /**
     * 会话列表（chatSessions）的写入串行化。
     *
     * 聊天页进入时 refreshChats 与 newChat 会同时启动：refreshChats 用的是一次可能**早于**
     * newChat 提交的库读取，若整体覆盖列表就会把刚建的会话抹掉，用户第一条消息随即收到
     * "会话已不存在，请新建对话"。锁只包住列表写入，不包住库读取，读取仍然并行。
     */
    private val chatListMutex=Mutex()

    /**
     * 2026-11-02（A28）：恢复成功后把聊天内存状态整块作废。
     * 代次 +1 让所有在飞结果与草稿落盘自动失效；内存列表清空，恢复后的库是唯一真源；
     * 删除墓碑一并清掉 —— 恢复后的库就是删除的最终状态。
     *
     * 可见性放宽到 internal：设备层用例要能直接触发它，核对恢复后的内存状态。
     */
    internal suspend fun resetChatCacheAfterRestore(){
        chatEpoch.incrementAndGet()
        chatJobs.keys.toList().forEach{ chatJobs.remove(it)?.cancel() }
        chatDraftJobs.keys.toList().forEach{ chatDraftJobs.remove(it)?.cancel() }
        chatBusy.value=emptySet()
        chatDeleted.clear()
        chatSessionEpoch.clear()
        chatListMutex.withLock{ chatSessions.value=emptyList() }
        refreshChats()
    }

    fun hasAiKey()=aiKeys.hasKey()
    fun isCurrentAiCredential(id:String)=id.isNotBlank() && id==aiKeys.credentialId() && hasAiKey()

    private suspend fun invalidateAiVerification(){
        aiTest.value=AiTestUiState.Idle
        withContext(Dispatchers.IO){
            repo.db.withTransaction{
                repo.putRecord("ai-last-connection",AiConnectionRecord(false))
                repo.putRecord("ai-last-generation",AiGenerationRecord(false))
            }
        }
    }

    /** 保存失败时把输入留在对话框里，不先关闭再显示假成功。 */
    fun saveAiKeyChecked(key:String,onDone:(String?)->Unit){
        viewModelScope.launch {
            val error=try{
                aiCredentialMutex.withLock{
                    withContext(Dispatchers.IO){require(aiKeys.save(key)){"无法写入本机安全存储，密钥未保存"}}
                    invalidateAiVerification()
                }
                null
            }catch(e:Exception){
                if(e is CancellationException)throw e
                recordFault(e,"保存操作");inputError(e)
            }
            if(error==null){message.value="密钥已保存到本机加密存储；不会进入学习 ZIP、日志或 Git"}
            onDone(error)
        }
    }

    fun removeAiKey(onDone:(String?)->Unit={}){
        viewModelScope.launch {
            val error=try{aiCredentialMutex.withLock{
                withContext(Dispatchers.IO){aiKeys.clear()}
                invalidateAiVerification()
            };null}catch(e:Exception){
                if(e is CancellationException)throw e
                inputError(e)
            }
            aiTest.value=AiTestUiState.Idle
            if(error==null)message.value="已移除本机保存的密钥；历史会话和题目仍保留"
            onDone(error)
        }
    }

    /** 认证测试走 GET /models，不调用生成接口，因此不会产生生成费用。 */
    fun testAiConnection(){
        if(aiTest.value is AiTestUiState.Running)return
        if(!aiKeys.hasKey()){aiTest.value=AiTestUiState.Failed(AiErrors.AUTH,"还没有配置 API 密钥");return}
        val credentialId=aiKeys.credentialId()
        aiTest.value=AiTestUiState.Running
        viewModelScope.launch {
            val result=try{withContext(Dispatchers.IO){aiService.testConnection()}}catch(e:Exception){
                if(e is CancellationException)throw e
                AiConnectionResult.Failure(AiErrors.UNKNOWN,inputError(e))
            }
            val state=when(result){
                is AiConnectionResult.NotConfigured -> AiTestUiState.Failed(AiErrors.AUTH,"还没有配置 API 密钥")
                is AiConnectionResult.Success -> AiTestUiState.Ok(result.models,result.selectedModelAvailable,System.currentTimeMillis())
                is AiConnectionResult.Failure -> AiTestUiState.Failed(result.kind,result.message)
            }
            aiCredentialMutex.withLock{
            if(!isCurrentAiCredential(credentialId))return@launch
            aiTest.value=state
            runCatching{withContext(Dispatchers.IO){
                repo.putRecord("ai-last-connection",AiConnectionRecord(
                    ok=state is AiTestUiState.Ok,
                    kind=if(state is AiTestUiState.Failed)state.kind else "",
                    message=if(state is AiTestUiState.Failed)state.message else "",
                    model=AiWire.DEFAULT_MODEL,
                    models=if(state is AiTestUiState.Ok)state.models else emptyList(),
                    credentialId=credentialId
                ))
            }}
            }
        }
    }

    fun refreshChats(){
        viewModelScope.launch{
            // 2026-11-02（A28）：这一轮读到的必须是"当前这一代"的库。
            val epoch=chatEpochNow()
            val snap=withContext(Dispatchers.IO){repo.snapshot()}
            // 读取期间发生过恢复：这一轮拿到的是恢复前的旧快照，直接丢弃。
            // 拿它合并会把恢复前的会话重新放进列表，还会把旧内容写回磁盘。
            if(chatEpochNow()!=epoch)return@launch
            val list=snap.chatSessions()
            // 进程重建后，上次停在“等待中”的消息不会永远卡住发送；标记为可重试，不冒充服务端已取消。
            val repaired=list.map{session->
                if(chatBusy.value.contains(session.id) || session.running==null)session
                else session.copy(
                    messages=session.messages.map{
                        if(it.role==ChatMessage.ASSISTANT && it.status==ChatMessage.RUNNING)
                            it.copy(status=ChatMessage.FAILED,errorKind=AiErrors.UNKNOWN,error="应用重启或会话已离开，未收到这次回复；服务端可能已执行并计费。请检查操作记录后再决定是否重试。",
                                actionIds=(it.actionIds+snap.aiActions().filter { action -> action.sessionId==session.id && action.messageId==it.id }.map { action -> action.id }).distinct())
                        else it
                    },
                    lastError="应用重启或会话已离开，未收到这次回复；服务端可能已执行并计费。请检查操作记录后再决定是否重试。"
                )
            }
            // 2026-11-02（A28）：已删除的会话不再被"修复"写回磁盘。
            repaired.filterIndexed{i,s->s!=list[i] && s.id !in chatDeleted}.forEach{s->
                runCatching{chatMutex.withLock{withContext(Dispatchers.IO){repo.saveChatSession(s)}}}
            }
            chatListMutex.withLock{
                // 2026-11-02（A28）：已删除的会话有墓碑，迟到的刷新不能把它带回来。
                val live=repaired.filter{it.id !in chatDeleted}
                // 这次读取可能早于并发新建的会话提交：整体覆盖会把刚建的会话整个抹掉。
                // 只保留"这一代之内新建"的会话；恢复前遗留、库里已经没有的旧会话必须丢掉。
                val keep=chatSessions.value.filter{session->
                    live.none{it.id==session.id} &&
                        session.id !in chatDeleted &&
                        (chatSessionEpoch[session.id] ?: 0L) >= epoch
                }
                chatSessions.value=(live+keep).sortedByDescending{it.updatedAt}
            }
        }
    }

    fun newChat(context:ChatContext?,onReady:(String)->Unit,onError:(String)->Unit={}){
        viewModelScope.launch{
            try{
                val session=withContext(Dispatchers.IO){repo.newChatSession(context)}
                chatListMutex.withLock{
                    // 2026-11-02（A28）：记下这是哪一代新建的，刷新时才能把它和恢复前的旧会话分开。
                    chatSessionEpoch[session.id]=chatEpochNow()
                    chatSessions.value=listOf(session)+chatSessions.value.filter{it.id!=session.id}
                    onReady(session.id)
                }
            }catch(e:Exception){
                if(e is CancellationException)throw e
                onError(inputError(e))
            }
        }
    }

    fun deleteChat(sessionId:String){
        chatJobs.remove(sessionId)?.cancel()
        chatDraftJobs.remove(sessionId)?.cancel()
        // 2026-11-02（A28）：删除留下墓碑。迟到的刷新结果、迟到的草稿落盘、
        // 迟到的 AI 回复都不能再把这个会话写回来。
        chatDeleted.add(sessionId)
        chatSessionEpoch.remove(sessionId)
        chatEpoch.incrementAndGet()
        viewModelScope.launch{
            runCatching{chatMutex.withLock{withContext(Dispatchers.IO){repo.deleteChatSession(sessionId)}}}
            chatListMutex.withLock{chatSessions.value=chatSessions.value.filterNot{it.id==sessionId}}
        }
    }

    /** 草稿写本地：先即时更新内存，再防抖落盘；发送时会取消未完成的草稿写入。 */
    fun clearChatContext(sessionId:String){
        val current=chatSessions.value.find{it.id==sessionId} ?: return
        val updated=current.copy(context=null)
        updateLocalChat(updated)
        viewModelScope.launch{runCatching{chatMutex.withLock{withContext(Dispatchers.IO){repo.saveChatSession(updated)}}}}
    }

    fun saveChatDraft(sessionId:String,text:String){
        // 2026-11-02（A28）：已删除的会话不再接收草稿，也不该被写回磁盘。
        if(sessionId in chatDeleted)return
        val current=chatSessions.value.find{it.id==sessionId} ?: return
        if(text.length>ChatLimits.MAX_DRAFT_CHARS){message.value="草稿最多 ${ChatLimits.MAX_DRAFT_CHARS} 字，请分段输入";return}
        val updated=current.copy(draft=text)
        updateLocalChat(updated)
        chatDraftJobs[sessionId]?.cancel()
        // 2026-11-02（A28）：草稿落盘记下当前代次。期间发生过恢复或删除，这一笔就作废，
        // 不能把恢复前的草稿写回恢复后的会话。
        val epoch=chatEpochNow()
        chatDraftJobs[sessionId]=viewModelScope.launch{
            delay(400)
            if(chatEpochNow()!=epoch || sessionId in chatDeleted)return@launch
            val latest=chatSessions.value.find{it.id==sessionId} ?: return@launch
            runCatching{chatMutex.withLock{withContext(Dispatchers.IO){repo.saveChatSession(latest)}}}
        }
    }

    fun addChatAttachment(sessionId:String,uri:android.net.Uri,onError:(String)->Unit={}){
        addChatAttachments(sessionId,listOf(uri),onError)
    }

    fun addChatAttachments(sessionId:String,uris:List<android.net.Uri>,onError:(String)->Unit={}){
        val selected=uris.distinct()
        if(selected.isEmpty())return
        if(sessionId in chatAttachmentBusy.value){onError("图片正在添加，请稍候");return}
        if(chatSessions.value.none{it.id==sessionId}){onError("会话已不存在，请新建对话");return}
        chatAttachmentBusy.value=chatAttachmentBusy.value+sessionId
        viewModelScope.launch{
            val failures=mutableListOf<String>()
            var added=0
            try{
                for((index,uri) in selected.withIndex()){
                    ensureActive()
                    val current=chatSessions.value.find{it.id==sessionId}
                    if(current==null){failures+="原会话已删除，没有添加到其他对话";break}
                    if(current.draftAttachments.size>=ChatLimits.MAX_ATTACHMENTS){
                        failures+="一条消息最多 ${ChatLimits.MAX_ATTACHMENTS} 张图，另有 ${selected.size-index} 张未添加"
                        break
                    }
                    var prepared:ChatAttachment?=null
                    try{
                        prepared=withContext(Dispatchers.IO){repo.prepareChatAttachment(uri)}
                        val attachment=prepared
                        chatMutex.withLock{
                            val latest=chatSessions.value.find{it.id==sessionId} ?: error("原会话已删除")
                            require(latest.running==null && sessionId !in chatBusy.value){"回复进行中，请结束后再添加图片"}
                            require(latest.draftAttachments.size<ChatLimits.MAX_ATTACHMENTS){"一条消息最多 ${ChatLimits.MAX_ATTACHMENTS} 张图"}
                            val updated=latest.copy(draftAttachments=latest.draftAttachments+attachment)
                            // 先合并到本地状态，导入期间新输入的文字不再被旧快照覆盖。
                            updateLocalChat(updated)
                            try{
                                withContext(Dispatchers.IO){repo.saveChatSession(updated)}
                            }catch(e:Exception){
                                chatSessions.value.find{it.id==sessionId}?.let{now->
                                    updateLocalChat(now.copy(draftAttachments=now.draftAttachments.filterNot{it.id==attachment.id}))
                                }
                                throw e
                            }
                        }
                        prepared=null
                        added++
                    }catch(e:Exception){
                        if(e is CancellationException)throw e
                        failures+=inputError(e)
                        recordFault(e,"添加附图")
                    }finally{
                        prepared?.let{attachment->withContext(NonCancellable+Dispatchers.IO){
                            // 事务可能在取消前已提交，只有确定无引用才删除受控副本。
                            runCatching{if(attachment.fileName !in repo.snapshot().chatAttachmentNames())
                                java.io.File(java.io.File(repo.context.filesDir,"chat-files"),attachment.fileName).delete()}
                        }}
                    }
                }
                if(failures.isNotEmpty())onError("已添加 $added 张。${failures.distinct().joinToString("；")}")
            }finally{
                chatAttachmentBusy.value=chatAttachmentBusy.value-sessionId
            }
        }
    }

    fun removeChatAttachment(sessionId:String,attachmentId:String){
        if(sessionId in chatAttachmentBusy.value){message.value="图片正在添加，请完成后再移除";return}
        val current=chatSessions.value.find{it.id==sessionId} ?: return
        val attachment=current.draftAttachments.find{it.id==attachmentId}
        val updated=current.copy(draftAttachments=current.draftAttachments.filterNot{it.id==attachmentId})
        updateLocalChat(updated)
        viewModelScope.launch{
            chatMutex.withLock{withContext(Dispatchers.IO){repo.saveChatSession(updated)}}
            attachment?.let{a->
                val stillUsed=repo.snapshot().chatAttachmentNames().contains(a.fileName)
                if(!stillUsed)runCatching{java.io.File(java.io.File(repo.context.filesDir,"chat-files"),a.fileName).delete()}
            }
        }
    }

    fun sendChat(sessionId:String,text:String,onAccepted:()->Unit={},onError:(String)->Unit={}){
        if(sessionId in chatAttachmentBusy.value){onError("图片正在添加，请完成后再发送");return}
        if(chatBusy.value.contains(sessionId)){onError("这次回复还在进行中，重复点击不会再次发送");return}
        val session=chatSessions.value.find{it.id==sessionId} ?: run{onError("会话已不存在，请新建对话");return}
        if(session.running!=null){onError("这次回复还在进行中，重复点击不会再次发送");return}
        if(session.messages.size+2>ChatLimits.MAX_MESSAGES){onError("会话已达消息上限，请新建对话；历史记录仍保留");return}
        val images=session.draftAttachments.take(ChatLimits.MAX_SEND_IMAGES)
        if(text.trim().length>ChatLimits.MAX_MESSAGE_CHARS){onError("这次问题超过 ${ChatLimits.MAX_MESSAGE_CHARS} 字上限，请拆成几条；没有静默截断或丢弃");return}
        if(images.size<session.draftAttachments.size){onError("一条消息最多 ${ChatLimits.MAX_SEND_IMAGES} 张图；请先移除多余图片");return}
        val content=text.trim()
        if(content.isBlank() && images.isEmpty()){onError("先输入问题，或选择一张图片");return}
        val userText=content.ifBlank{if(images.size==1)"请分析这张图片，指出题目要点；先不要直接给完整答案。" else "请结合这些图片分析题目，指出要点；先不要直接给完整答案。"}
        chatDraftJobs.remove(sessionId)?.cancel()
        // 同步占位，快速双击不会在协程启动前重复发起收费请求。
        chatBusy.value=chatBusy.value+sessionId
        viewModelScope.launch{
            val now=System.currentTimeMillis()
            val user=ChatMessage(UUID.randomUUID().toString(),ChatMessage.USER,userText,at=now,attachments=images)
            val assistant=ChatMessage(UUID.randomUUID().toString(),ChatMessage.ASSISTANT,"",ChatMessage.RUNNING,at=now+1)
            val title=if(session.title=="新对话")session.titleFrom(userText,images.isNotEmpty()) else session.title
            val updated=session.copy(
                title=title,
                messages=session.messages+user+assistant,
                draft="",draftAttachments=emptyList(),lastError=""
            )
            try{chatMutex.withLock{withContext(Dispatchers.IO){repo.saveChatSession(updated)}}}catch(e:Exception){
                if(e is CancellationException)throw e
                chatBusy.value=chatBusy.value-sessionId
                onError(inputError(e));return@launch
            }
            updateLocalChat(updated)
            onAccepted()
            startChatRequest(updated,assistant.id,images,user.id)
        }
    }

    /** 重试沿用原 user 消息，不重复插入问题，也不串到别的会话。 */
    fun retryChat(sessionId:String,assistantId:String,onError:(String)->Unit={}){
        if(chatBusy.value.contains(sessionId)){onError("这次回复还在进行中，重复点击不会再次发送");return}
        val session=chatSessions.value.find{it.id==sessionId} ?: return
        val index=session.messages.indexOfFirst{it.id==assistantId}
        if(index<=0)return
        val previous=session.messages[index]
        if(previous.actionIds.isNotEmpty() || previous.actionId.isNotBlank()){
            onError("这次回复已有操作记录，请先查看操作卡；如需继续请发送新问题，避免重复执行")
            return
        }
        val previousUser=session.messages.take(index).lastOrNull{it.role==ChatMessage.USER} ?: run{onError("找不到原问题，不能重试");return}
        val updated=session.copy(
            messages=session.messages.map{ if(it.id==assistantId)it.copy(text="",status=ChatMessage.RUNNING,error="",errorKind="",retryOf=previousUser.id) else it },
            lastError=""
        )
        chatBusy.value=chatBusy.value+sessionId
        viewModelScope.launch{
            try{chatMutex.withLock{withContext(Dispatchers.IO){repo.saveChatSession(updated)}}}catch(e:Exception){
                if(e is CancellationException)throw e
                chatBusy.value=chatBusy.value-sessionId
                onError(inputError(e));return@launch
            }
            updateLocalChat(updated)
            startChatRequest(updated,assistantId,previousUser.attachments.take(ChatLimits.MAX_SEND_IMAGES),previousUser.id)
        }
    }

    fun stopChat(sessionId:String){
        chatJobs[sessionId]?.cancel()
        viewModelScope.launch{
            val session=chatSessions.value.find{it.id==sessionId} ?: return@launch
            val updated=session.copy(messages=session.messages.map{
                if(it.role==ChatMessage.ASSISTANT && it.status==ChatMessage.RUNNING)
                    it.copy(status=ChatMessage.CANCELLED,errorKind=AiErrors.CANCELLED,error=AiErrors.message(AiErrors.CANCELLED))
                else it
            },lastError=AiErrors.message(AiErrors.CANCELLED))
            runCatching{chatMutex.withLock{withContext(Dispatchers.IO){repo.saveChatSession(updated)}}}
            updateLocalChat(updated)
        }
    }

    private fun startChatRequest(session:ChatSession,assistantId:String,images:List<ChatAttachment>,requestUserId:String){
        val sessionId=session.id
        val credentialId=aiKeys.credentialId()
        // 2026-11-02（A28）：请求开始时记下当前代次。期间发生恢复或删除，这次回复就不再写回。
        val epoch=chatEpochNow()
        chatJobs[sessionId]?.cancel()
        val job=viewModelScope.launch{
            chatBusy.value=chatBusy.value+sessionId
            try{
                val snap=withContext(Dispatchers.IO){repo.snapshot()}
                val latest=snap.chatSession(sessionId) ?: return@launch
                val targetIndex=session.messages.indexOfFirst{it.id==requestUserId && it.role==ChatMessage.USER}
                require(targetIndex>=0){"找不到原问题，未发送请求"}
                // 只冻结原问题及其之前的历史；后续消息仍完整保存在本机。
                val base=session.copy(context=latest.context,messages=session.messages.take(targetIndex+1))
                val (wire,truncatedContext)=snap.chatRequestMessages(base)
                val loaded=withContext(Dispatchers.IO){
                    images.mapNotNull{a->
                        val file=java.io.File(java.io.File(repo.context.filesDir,"chat-files"),a.fileName)
                        if(!file.isFile || file.length()>ChatLimits.MAX_ATTACHMENT_BYTES)null
                        else{
                            val bytes=file.readBytes()
                            // 官方协议按文件内容判定格式，不看声明的 MIME；这里同样以内容为准。
                            val mime=AiWire.detectImageMime(bytes)
                            if(mime==null)null else AiWireImage(mime,bytes)
                        }
                    }
                }
                if(loaded.size!=images.size)error("会话图片已不在本机或格式无法识别，未发送请求；原文字仍保留")
                val outgoing=if(loaded.isEmpty())wire else wire.toMutableList().also{list->
                    val index=list.indexOfLast{it.role=="user"}
                    if(index>=0)list[index]=list[index].copy(images=loaded)
                }
                // A01：模型→合法工具→本地结果→模型继续。轮数与调用数都有上限；
                // 最终文本仍由模型给出，但每个工具的真实结果都回传给下一轮，不能只展示查询卡就停。
                val userText=session.messages.firstOrNull{it.id==requestUserId}?.text.orEmpty()
                val auth=AiAuthPolicy.of(userText, hasMaterials = images.isNotEmpty() || latest.context!=null)
                var wireLoop=outgoing
                var result=withContext(Dispatchers.IO){aiService.chatConversation(wireLoop)}
                var round=0
                // 2026-11-02（A34）：一次提问可能走多轮（模型→工具→模型）。
                // 每一轮实际发出的请求都要计入用量，不能只留最后一轮。
                val usageRounds=mutableListOf<AiChatResult>()
                usageRounds+=result
                val actionIds=mutableListOf<String>()
                var loopNote=""
                // RAI02：纯参数校验失败时，至多让模型按合法参数重做一次；不重复已成功的写入。
                var corrected=false
                while(result is AiChatResult.Success && !result.truncated && round<AiProtocol.MAX_ROUNDS){
                    val calls=AiProtocol.extract(result.text)
                    if(calls.isEmpty())break
                    val records=withContext(Dispatchers.IO){
                        calls.mapIndexed{index,call->
                            repo.runAiAction(call,sessionId,assistantId,index,auth,timer=aiTimerBridge,settings=aiSettingsBridge,round=round)
                        }
                    }
                    actionIds+=records.map{it.id}
                    // 先落盘操作卡，再发续答；进程中断或续答失败时仍能查看和撤回。
                    chatMutex.withLock { withContext(Dispatchers.IO) {
                        val current=repo.snapshot().chatSession(sessionId)
                        if(current!=null) repo.saveChatSession(current.copy(messages=current.messages.map {
                            if(it.id==assistantId) it.copy(actionId=actionIds.last(),actionIds=actionIds.distinct()) else it
                        }))
                    } }
                    // 没有进展就停下：全部失败或全部在等确认时，再问模型也不会改变本地状态。
                    if(records.all{it.status==AiActionRecord.FAILED || it.status==AiActionRecord.PREVIEW}){
                        // 授权拒绝、等待确认、写入失败或状态不确定都不重试；只有“参数不合法且没有任何写入”才纠正一次。
                        val paramFailure=records.all{it.status==AiActionRecord.FAILED && it.reason==AiActionRejection.INVALID_ARGS}
                        if(paramFailure&&!corrected){
                            corrected=true
                        }else{
                            val why=records.firstOrNull{it.status==AiActionRecord.FAILED}?.detail?.take(120).orEmpty()
                            loopNote=when{
                                records.all{it.status==AiActionRecord.PREVIEW}->"\n\n（操作在等你确认，确认后才会写入。）"
                                records.any{it.status==AiActionRecord.PREVIEW}&&why.isNotBlank()->"\n\n（有的操作在等你确认，有的没有执行成功：$why）"
                                why.isNotBlank()->"\n\n（操作没有执行成功，已停止继续调用：$why）"
                                else->"\n\n（操作没有执行成功，已停止继续调用。）"
                            }
                            break
                        }
                    }
                    wireLoop=wireLoop+
                        AiWireMessage("assistant",result.text)+
                        AiWireMessage("user",toolResultMessage(records))
                    round++
                    reloadState()
                    result=withContext(Dispatchers.IO){aiService.chatConversation(wireLoop)}
                    usageRounds+=result
                    if(result is AiChatResult.Success && AiProtocol.extract(result.text).isNotEmpty() && round>=AiProtocol.MAX_ROUNDS){
                        loopNote="\n\n（本轮已达到最多 ${AiProtocol.MAX_ROUNDS} 轮操作；后面还有操作没有执行，请分批继续。）"
                    }
                }
                val (totalIn,totalOut)=totalUsage(usageRounds)
                val finalResult=when(result){
                    is AiChatResult.Success -> (if(loopNote.isBlank())result else result.copy(text=result.text+loopNote)).copy(inputTokens=totalIn,outputTokens=totalOut)
                    else -> result
                }
                applyChatResult(sessionId,assistantId,finalResult,truncatedContext,credentialId,actionIds,epoch)
            }catch(e:CancellationException){
                markChatCancelled(sessionId,assistantId,epoch)
            }catch(e:Exception){
                if(e is CancellationException)throw e
                applyChatResult(sessionId,assistantId,AiChatResult.Failure(AiErrors.UNKNOWN,inputError(e)),false,epoch=epoch)
                recordFault(e,"AI分析")
            }finally{
                chatBusy.value=chatBusy.value-sessionId
                chatJobs.remove(sessionId)
            }
        }
        chatJobs[sessionId]=job
    }

    /**
     * 2026-11-02（A28）：把一次回复落盘。
     *
     * [epoch] 是请求发起时的聊天代次：期间发生过恢复或删除，这次结果已经没有意义，
     * 写回去就会让恢复前的内容重现、或把已删除的会话复活。代次对不上就直接丢弃。
     */
    private suspend fun applyChatResult(sessionId:String,assistantId:String,result:AiChatResult,contextTrimmed:Boolean,credentialId:String="",actionIds:List<String> = emptyList(),epoch:Long = chatEpochNow()){
        chatMutex.withLock{
            if(chatEpochNow()!=epoch || sessionId in chatDeleted)return@withLock
            val latest=withContext(Dispatchers.IO){repo.snapshot().chatSession(sessionId)} ?: return@withLock
            val message=latest.messages.find{it.id==assistantId} ?: return@withLock
            if(message.status!=ChatMessage.RUNNING)return@withLock
            val now=System.currentTimeMillis()
            val updatedMessage=when(result){
                is AiChatResult.Success -> message.copy(
                    text=result.text,
                    status=if(result.truncated)ChatMessage.TRUNCATED else ChatMessage.DONE,
                    model=result.model,usageIn=result.inputTokens,usageOut=result.outputTokens,
                    errorKind=if(result.truncated)AiErrors.TRUNCATED else "",
                    error=if(result.truncated)AiErrors.message(AiErrors.TRUNCATED) else ""
                )
                is AiChatResult.Failure -> message.copy(
                    text=result.partial,
                    status=if(result.kind==AiErrors.CANCELLED)ChatMessage.CANCELLED else ChatMessage.FAILED,
                    errorKind=result.kind,
                    error=result.message+(if(result.maybeCharged)" 服务端可能已执行并计费。" else "")+
                        (if(contextTrimmed)" 已按长度上限保留最近的关键前文。" else "")
                )
            }
            // D02：草稿、附件与上下文以内存里较新的用户编辑为准；这次回复只落自己的那条消息，
            // 不把读取落盘间隙里的旧会话状态整份写回。
            val memory=chatSessions.value.find{it.id==sessionId}
            val merged=latest.copy(
                draft=memory?.draft ?: latest.draft,
                draftAttachments=memory?.draftAttachments ?: latest.draftAttachments,
                context=memory?.context ?: latest.context
            )
            var updated=merged.copy(
                messages=merged.messages.map{if(it.id==assistantId)updatedMessage else it},
                lastError=updatedMessage.error
            )
            // A01：一条回复涉及的所有操作都要挂在这条消息上，不只展示最后一个。
            if(actionIds.isNotEmpty()){
                updated=updated.copy(messages=updated.messages.map{
                    if(it.id==assistantId)it.copy(actionId=actionIds.last(),actionIds=actionIds.distinct()) else it
                })
            }
            withContext(Dispatchers.IO){
                repo.saveChatSession(updated)
                if(result is AiChatResult.Success && !result.truncated)repo.recordActiveQuizAssistance("AI 对话")
            }
            if(result is AiChatResult.Success)aiCredentialMutex.withLock{
                if(isCurrentAiCredential(credentialId))withContext(Dispatchers.IO){
                    repo.putRecord("ai-last-generation",AiGenerationRecord(
                        ok=!result.truncated,model=result.model,kind=if(result.truncated)AiErrors.TRUNCATED else "",credentialId=credentialId
                    ))
                }
            }
            updateLocalChat(updated)
        }
    }

    /** F10：聊天里的计时操作复用唯一计时入口，不新开一套状态。 */
    private val aiTimerBridge=object:AiTimerBridge{
        override fun currentTaskId():String?=timerTask.value
        override suspend fun start(taskId:String):String{
            val task=state.value?.tasks?.firstOrNull{it.id==taskId} ?: error("任务已调整，请重新打开")
            withContext(Dispatchers.Main){enterTaskForStudy(task,true)}
            return "已开始计时：${task.title}"
        }
        override suspend fun pause():String{
            withContext(Dispatchers.Main){pauseTimer()}
            return "已暂停当前计时"
        }
    }

    /** A02：提醒设置走真实入口（DataStore + Worker），写完短暂等待再读回。 */
    private val aiSettingsBridge=object:AiSettingsBridge{
        override fun reminderHour():Int=reminderHour.value
        override fun remindersEnabled():Boolean=reminders.value
        override fun scheduleReminders():Boolean=scheduleReminders.value
        override fun rolloverNotify():Boolean=roastRollover.value
        override suspend fun update(hour:Int?,reminders:Boolean?,schedule:Boolean?,rollover:Boolean?):String{
            if(rollover!=null)setRoastRollover(rollover)
            // 2026-11-02（A17）：先落小时再落课表开关。两个入口都会按最终偏好重建两个队列，
            // 顺序颠倒会让课表提醒按旧小时排一次。
            if(reminders!=null||hour!=null)setReminders(reminders ?: this@StudyViewModel.reminders.value, hour ?: reminderHour.value)
            if(schedule!=null)setScheduleReminders(schedule)
            delay(250)
            return "已更新提醒：每日提醒${if(this@StudyViewModel.reminders.value) "开" else "关"} ${reminderHour.value} 点 · 课表提醒${if(scheduleReminders.value) "开" else "关"} · 日结狠话${if(roastRollover.value) "开" else "关"}"
        }
    }

    /** 用户点“确认执行”：把预览批次真正写入，并用执行后的快照刷新页面。 */
    fun confirmAiAction(id:String,onDone:(String)->Unit={}){
        viewModelScope.launch{
            val text=try{
                withContext(Dispatchers.IO){repo.confirmAiAction(id,aiTimerBridge,aiSettingsBridge).summary}.also{
                    reloadState()
                }
            }catch(e:Exception){
                if(e is CancellationException)throw e
                "没有执行成功：${inputError(e)}"
            }
            onDone(text)
        }
    }

    fun cancelAiAction(id:String,onDone:(String)->Unit={}){
        viewModelScope.launch{
            val text=try{withContext(Dispatchers.IO){repo.cancelAiAction(id).summary}}catch(e:Exception){
                if(e is CancellationException)throw e
                inputError(e)
            }
            onDone(text)
        }
    }

    /** 撤回助手操作：逐项比较后续编辑，必要时由仓库层拒绝并说明原因。 */
    fun undoAiAction(id:String,onDone:(String)->Unit={}){
        viewModelScope.launch{
            val text=try{
                withContext(Dispatchers.IO){repo.undoAiAction(id,"用户点了撤回",aiSettingsBridge)}.also{
                    reloadState()
                }
            }catch(e:Exception){
                if(e is CancellationException)throw e
                "没有撤回：${inputError(e)}"
            }
            onDone(text)
        }
    }

    private suspend fun markChatCancelled(sessionId:String,assistantId:String,epoch:Long = chatEpochNow()){
        // 2026-11-02（A28）：恢复或删除之后，这次取消标记同样不能写回旧会话。
        if(sessionId in chatDeleted)return
        if(chatEpochNow()!=epoch)return
        runCatching{chatMutex.withLock{
            val latest=withContext(Dispatchers.IO){repo.snapshot().chatSession(sessionId)} ?: return@withLock
            val memory=chatSessions.value.find{it.id==sessionId}
            val merged=latest.copy(
                draft=memory?.draft ?: latest.draft,
                draftAttachments=memory?.draftAttachments ?: latest.draftAttachments,
                context=memory?.context ?: latest.context
            )
            val updated=merged.copy(messages=merged.messages.map{
                if(it.id==assistantId && it.status==ChatMessage.RUNNING)
                    it.copy(status=ChatMessage.CANCELLED,errorKind=AiErrors.CANCELLED,error=AiErrors.message(AiErrors.CANCELLED))
                else it
            })
            withContext(Dispatchers.IO){repo.saveChatSession(updated)}
            updateLocalChat(updated)
        }}
    }

    private fun updateLocalChat(session:ChatSession){
        // 2026-11-02（A28）：已删除的会话不再回到列表里，迟到的更新不能把它复活。
        if(session.id in chatDeleted)return
        chatSessions.value=(listOf(session)+chatSessions.value.filterNot{it.id==session.id}).sortedByDescending{it.updatedAt}
    }

    private fun ChatSession.titleFrom(text:String,hasImage:Boolean):String{
        val clean=text.lineSequence().firstOrNull()?.trim().orEmpty()
        return clean.take(24).ifBlank{ if(hasImage)"图片对话" else "新对话" }
    }

    /** 只带用户主动打开/选择的对象；普通聊天不带任何后台资料。 */
    fun chatContext(type:String,id:String,page:Int=0):ChatContext?{
        val s=state.value ?: return null
        return when(type){
            "task"->{
                val task=s.tasks.find{it.id==id} ?: return null
                val node=s.nodes.find{it.id==task.nodeId}
                ChatContext("task",id,task.title,
                    excerpt=buildString{
                        appendLine("任务：${task.title}（${task.date}，${task.minutes}分钟）")
                        if(node!=null)appendLine("知识点：${node.title} / ${node.chapter}")
                        if(task.customSource.isNotBlank())appendLine("材料：${task.customSource.take(2500)}")
                        if(task.note.isNotBlank())appendLine("我的笔记：${task.note.take(1500)}")
                    },sourceLabel="任务 · ${task.title}")
            }
            "wrong"->{
                val wrong=s.wrong.find{it.id==id} ?: return null
                val meta=s.wrongMeta(id) ?: s.synthesizedWrongMeta(wrong)
                val node=s.nodes.find{it.id==wrong.nodeId}
                ChatContext("wrong",id,meta.statement.ifBlank{node?.title ?: "错题"},
                    excerpt=buildString{
                        if(node!=null)appendLine("知识点：${node.title}")
                        appendLine("题目：${meta.statement.ifBlank{wrong.reason}.take(2500)}")
                        if(s.wrongCorrectionText(wrong,meta).isNotBlank())appendLine("订正：${s.wrongCorrectionText(wrong,meta).take(1200)}")
                        if(meta.aiIssue.isNotBlank())appendLine("已有分析：${meta.aiIssue.take(800)}")
                    },sourceLabel="错题 · ${node?.title ?: "未分类"}")
            }
            "pdf"->{
                val pdf=s.pdfMaterials().find{it.id==id} ?: return null
                val target=page.coerceAtLeast(if(page==0)1 else page)
                val material=s.textMaterials().firstOrNull{it.pdfId==id && (it.page==target || it.text.trimStart().startsWith("[p$target]"))}
                ChatContext("pdf",id,pdf.name,
                    excerpt=material?.text.orEmpty().take(3000),page=target,
                    sourceLabel="${pdf.name} · 第 $target 页")
            }
            "text"->{
                val material=s.textMaterials().find{it.id==id} ?: return null
                ChatContext("text",id,material.name,excerpt=material.text.take(3000),page=material.page.takeIf{it>0},
                    sourceLabel="资料 · ${material.name}")
            }
            else->null
        }
    }
}

sealed class AiTestUiState {
    object Idle : AiTestUiState()
    object Running : AiTestUiState()
    data class Ok(val models:List<String>,val selectedModelAvailable:Boolean,val at:Long) : AiTestUiState()
    data class Failed(val kind:String,val message:String) : AiTestUiState()
}
