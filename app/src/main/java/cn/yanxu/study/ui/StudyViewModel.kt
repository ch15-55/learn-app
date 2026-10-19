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
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

val android.content.Context.settings by preferencesDataStore("settings")

@OptIn(kotlinx.coroutines.FlowPreview::class)
class StudyViewModel(application: Application) : AndroidViewModel(application) {
    val repo=(application as YanXuApp).repository
    val backups=BackupManager(repo)
    val today=MutableStateFlow(LocalDate.now().toString())
    val state=MutableStateFlow<StudySnapshot?>(null)
    val busy=MutableStateFlow(false)
    val message=MutableStateFlow<String?>(null)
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
    private val actions=Mutex()

    init {
        viewModelScope.launch {repo.db.invalidationTracker.createFlow("LearningTask","TaskAssignment","PracticeAttempt","LearningSession","StudyPlanVersion","CourseSchedule","StudyAvailability","MockExam","SyllabusNode","MasteryRecord","ReviewSchedule","WrongQuestion","EvidenceImage","UserProfile","ExamGoal","DailyReflection").debounce(200).collect{state.value=withContext(Dispatchers.IO){repo.snapshot()}}}
        viewModelScope.launch {while(isActive){delay(30000);today.value=LocalDate.now().toString();reconcileSchedule()}}
        val savedTimer=application.getSharedPreferences("study-timer",0)
        if(savedTimer.getString("task",null)!=null)runCatching{androidx.core.content.ContextCompat.startForegroundService(application,android.content.Intent(application,StudyTimerService::class.java))}
        openLibrary()
    }

    fun openLibrary() {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                startupError.value=null
                try {
                    val app=getApplication<YanXuApp>()
                    withContext(Dispatchers.IO) {
                        repo.initialize()
                        val enabled=TaskRolloverWorker.enabled(app)
                        TaskRolloverWorker.schedule(app,enabled)
                        TaskRolloverWorker.reconcile(app,repo)
                        val prefs=app.settings.data.first()
                        if(prefs[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)]==true){
                            ScheduleAwareReminderWorker.schedule(app,true,prefs[intPreferencesKey("reminderHour")] ?: 19)
                        }
                        val s=repo.snapshot()
                        if(s.profile.onboarded)repo.plan(maxOf(LocalDate.now(),LocalDate.parse(s.profile.startDate)))
                        state.value=repo.snapshot()
                    }
                } catch(e: CancellationException) { throw e }
                catch(e: Exception) { startupError.value=inputError(e); recordFault(e,"打开学习库") }
                finally { busy.value=false }
            }
        }
    }

    /** C53：只留一条最近错误摘要。数据库本身失败时静默放弃，不吞掉调用方原本的异常反馈。 */
    private suspend fun recordFault(e: Exception, source: String) {
        runCatching {
            withContext(Dispatchers.IO) {
                repo.putRecord("last-fault", FaultEntry(inputError(e), source, java.time.LocalDateTime.now().toString().take(19)))
            }
        }
    }

    fun act(success: String?=null, block: suspend ()->Unit) {
        viewModelScope.launch {
          actions.withLock {
            busy.value=true
            try { withContext(Dispatchers.IO) { block(); state.value=repo.snapshot() }; if(success!=null)message.value=success }
            catch(e: Exception) { if(e is CancellationException)throw e;message.value=inputError(e);recordFault(e,"保存操作") }
            finally { busy.value=false; TodayWidgetProvider.refresh(getApplication()) }
          }
        }
    }
    /** 失败把原因交回调用方，便于对话框恢复按钮并保留输入。成功时 error 为 null。 */
    fun actResult(block: suspend ()->Unit, onDone: (String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try { withContext(Dispatchers.IO){ block(); state.value=repo.snapshot() }; null }
                catch(e: CancellationException){ throw e }
                catch(e: Exception){ recordFault(e,"对话框保存"); inputError(e) }
                finally { busy.value=false }
                onDone(error)
            }
        }
    }
    private val draftEpoch=mutableMapOf<String,Int>()
    fun currentDraftEpoch(key:String)=draftEpoch[key] ?: 0
    fun bumpDraftEpoch(key:String):Int { val next=(draftEpoch[key] ?: 0)+1; draftEpoch[key]=next; return next }
    /** 空字符串也是用户修改。epoch 不一致时放弃，避免提交后的延迟保存把草稿写回来。 */
    fun flushText(key:String,epoch:Int,value:String,deleteIfEqual:String?=null) {
        viewModelScope.launch {
            actions.withLock {
                if((draftEpoch[key] ?: 0)!=epoch)return@withLock
                runCatching { withContext(Dispatchers.IO) {
                    if(deleteIfEqual!=null && value==deleteIfEqual){ if(repo.dao.versions().any{it.id==key})repo.dao.deleteVersion(key) }
                    else repo.putRecord(key,value)
                    state.value=repo.snapshot()
                } }.onFailure { error ->
                    error.rethrowIfCancelled()
                    message.value="草稿保存失败，请检查存储空间"
                }
            }
        }
    }
    /** epoch 不一致时放弃。提交前先抬高 epoch，迟到的保存不能把已封存的草稿写回来。空选择也是有效修改。 */
    fun saveQuizDraft(id:String,draft:QuizDraft,epoch:Int){viewModelScope.launch{actions.withLock{
        if((draftEpoch["quiz-draft:$id"] ?: 0)!=epoch)return@withLock
        runCatching{withContext(Dispatchers.IO){repo.db.withTransaction{repo.putRecord("quiz-draft:$id",draft)};state.value=repo.snapshot()}}.onFailure{error->
            error.rethrowIfCancelled()
            message.value="答题草稿保存失败，请检查存储空间"
        }
    }}}
    fun refresh()=act { }
    fun reconcileSchedule() {
        val snapshot=state.value ?: return
        if(snapshot.profile.onboarded && timerTask.value==null)act {
            TaskRolloverWorker.reconcile(getApplication(),repo)
            repo.plan(maxOf(LocalDate.now(),LocalDate.parse(snapshot.profile.startDate)))
        }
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
    fun setReminders(enabled: Boolean,hour: Int)=act {
        require(hour in 0..23)
        getApplication<Application>().settings.edit { it[booleanPreferencesKey("reminders")]=enabled; it[intPreferencesKey("reminderHour")]=hour }
        ReminderWorker.schedule(getApplication(),enabled,hour)
    }
    fun setScheduleReminders(enabled:Boolean)=act {
        getApplication<Application>().settings.edit{it[booleanPreferencesKey(ScheduleAwareReminderWorker.KEY)]=enabled}
        ScheduleAwareReminderWorker.schedule(getApplication(),enabled,reminderHour.value)
    }
    fun setWidgetPrivacy(enabled:Boolean)=act("桌面卡片已${if(enabled)"遮挡标题" else "显示标题"}") {
        getApplication<Application>().settings.edit{it[booleanPreferencesKey("widgetPrivacy")]=enabled}
        TodayWidgetProvider.refresh(getApplication())
    }
    fun setPrivacyMask(enabled:Boolean)=act("隐私遮挡已${if(enabled)"开启" else "关闭"}") {
        getApplication<Application>().settings.edit{it[booleanPreferencesKey("privacyMask")]=enabled}
        TodayWidgetProvider.refresh(getApplication())
    }
    fun startTimer(task:LearningTask) {
        if(LocalDate.parse(task.date)>LocalDate.now() || task.finished() || task.status=="已延期"){message.value="请打开今天尚未完成的任务";return}
        // 重复进入同一任务不重开会话、不重置已学时长；服务端也用互斥锁串行化。
        if(timerTask.value==task.id)return
        val previous=timerTask.value
        if(previous!=null){
            val name=state.value?.tasks?.find{it.id==previous}?.title ?: "上一项"
            message.value="已保存「$name」的计时，现在开始「${task.title}」"
        }
        androidx.core.content.ContextCompat.startForegroundService(getApplication(),android.content.Intent(getApplication(),StudyTimerService::class.java).putExtra("task",task.id))
        TodayWidgetProvider.refresh(getApplication())
    }
    fun pauseTimer(){
        val previous=timerTask.value
        val name=state.value?.tasks?.find{it.id==previous}?.title
        if(name!=null)message.value="已暂停「$name」的计时"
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
                    onSaved(ids)
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    message.value=inputError(e);recordFault(e,"连续拍题归档")
                } finally { busy.value=false }
            }
        }
    }

    val aiOcrBusy=MutableStateFlow(false)
    fun ocrPage(bytes:ByteArray,onDone:(AiOcrResult)->Unit) {
        if(aiOcrBusy.value){message.value="上一次识别还在进行中";return}
        viewModelScope.launch {
            aiOcrBusy.value=true
            try {
                val result=withContext(Dispatchers.IO){aiService.ocrPage(AiWireImage("image/jpeg",bytes))}
                onDone(result)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                onDone(AiOcrResult.Failure(inputError(e)));recordFault(e,"资料OCR")
            } finally { aiOcrBusy.value=false }
        }
    }

    fun importPdf(uri:android.net.Uri,name:String,onDone:(PdfMaterial)->Unit) {
        viewModelScope.launch {
            try {
                val material=withContext(Dispatchers.IO){repo.importPdf(uri,name)}
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
                message.value="PDF 已导入本机；需要逐页 OCR 后才能搜索"
                onDone(material)
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                message.value=inputError(e);recordFault(e,"导入PDF")
            }
        }
    }

    fun saveTextMaterial(name:String,text:String,taskId:String,book:String,pdfId:String="",onDone:()->Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO){repo.saveTextMaterial(name,text,taskId,book,pdfId)}
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
                message.value="文字资料已保存；只做本地文字查找，不做 OCR"
                onDone()
            } catch(e: Exception) {
                if(e is CancellationException)throw e
                message.value=inputError(e);recordFault(e,"保存文字资料")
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
                    startTimer(task)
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
    fun finishPaperExam(taskId:String,reason:String,onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    pauseTimer()
                    withContext(Dispatchers.IO){repo.finishPaperExam(taskId,reason)}
                    message.value="整卷记录已保存；没有生成预测分或备用小测"
                    null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"结束整卷");inputError(e)
                } finally { busy.value=false }
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
                onDone(error)
            }
        }
    }

    fun saveAndFinishPaperExam(taskId:String,scores:Map<Int,Int>,reason:String,onDone:(String?)->Unit) {
        viewModelScope.launch {
            actions.withLock {
                busy.value=true
                val error=try {
                    withContext(Dispatchers.IO){
                        scores.forEach { (index, score) -> repo.updatePaperExamGroup(taskId, index, score = score) }
                    }
                    pauseTimer()
                    withContext(Dispatchers.IO){repo.finishPaperExam(taskId,reason)}
                    message.value="整卷记录已保存；没有生成预测分或备用小测"
                    null
                } catch(e: Exception) {
                    if(e is CancellationException)throw e
                    recordFault(e,"结束整卷");inputError(e)
                } finally { busy.value=false }
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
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

    fun saveExplanation(wrongId:String,explanation:String,feedback:String,ok:Boolean) {
        act("讲题记录已保存；不记客观正确或掌握") { repo.saveExplanation(wrongId,explanation,feedback,ok) }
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                    state.value=withContext(Dispatchers.IO){repo.snapshot()}
                    if(decision.archive)message.value=decision.reason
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
        viewModelScope.launch {
            aiTimetableBusy.value=true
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
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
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
                        statement=meta.statement.ifBlank{wrong.reason}, correction=wrong.solution,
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
                state.value=withContext(Dispatchers.IO){repo.snapshot()}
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

    fun hasAiKey()=aiKeys.hasKey()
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
        aiJobs[wrongId]?.cancel()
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
            }.getOrElse{e->message.value=inputError(e);return@launch}
            val (request,meta,snap)=begin
            aiBusy.value=aiBusy.value+wrongId
            try {
                val images=if(includeImages)withContext(Dispatchers.IO){repo.aiImagesForWrong(meta)}else emptyList()
                val node=snap.nodes.find{it.id==meta.nodeId}
                val subject=snap.subjects.find{it.id==node?.subjectId}?.name ?: node?.subjectId.orEmpty()
                val input=AiWrongInput(
                    subject=subject, chapter=node?.chapter.orEmpty(), nodeTitle=node?.title.orEmpty(),
                    statement=statementOverride ?: meta.statement,
                    correction=correctionOverride ?: "",
                    userWork=userWork, images=images, wantFullAnswer=wantFullAnswer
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
                            repo.saveAiState(
                                if(applied)AiRequestMachine.success(request,result.inputTokens,result.outputTokens,result.model,System.currentTimeMillis())
                                else request.copy(status=AiRequestState.CANCELLED,errorMessage="题目版本已变化，旧响应未保存")
                            )
                        }
                        result is AiServiceResult.Failure -> repo.saveAiState(AiRequestMachine.failure(request,result.kind,result.message,System.currentTimeMillis()))
                    }
                }
            } catch(e: CancellationException) {
                withContext(Dispatchers.IO){runCatching{repo.saveAiState(request.copy(status=AiRequestState.CANCELLED,errorMessage=AiErrors.message(AiErrors.CANCELLED),finishedAt=System.currentTimeMillis()))}}
                throw e
            } catch(e: Exception) {
                withContext(Dispatchers.IO){runCatching{repo.saveAiState(AiRequestMachine.failure(request,AiErrors.UNKNOWN,inputError(e),System.currentTimeMillis()))}}
                recordFault(e,"AI分析")
            } finally {
                aiBusy.value=aiBusy.value-wrongId
                aiJobs.remove(wrongId)
                runCatching{state.value=withContext(Dispatchers.IO){repo.snapshot()}}
            }
        }
    }

    fun cancelAi(wrongId:String){aiJobs[wrongId]?.cancel();message.value="已取消这次分析；本地原稿仍在"}

    /** 用户确认“结果未知”的请求不再重发，才允许下一次主动请求。 */
    fun acknowledgeUnknownAi(wrongId:String){act {
        val s=repo.snapshot();val state=s.aiRequest(wrongId) ?: return@act
        require(state.status==AiRequestState.UNKNOWN){"当前不是未知结果状态"}
        repo.saveAiState(state.copy(status=AiRequestState.FAILED,errorMessage="用户已确认上次结果未知，之后可手动重发"))
    }}
}
