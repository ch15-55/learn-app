package cn.yanxu.study.ui

import android.app.Application
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.yanxu.study.YanXuApp
import cn.yanxu.study.data.*
import cn.yanxu.study.engine.rethrowIfCancelled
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
    val theme=application.settings.data.map { it[stringPreferencesKey("theme")] ?: "system" }.stateIn(viewModelScope,SharingStarted.Eagerly,"system")
    val reminders=application.settings.data.map { it[booleanPreferencesKey("reminders")] ?: false }.stateIn(viewModelScope,SharingStarted.Eagerly,false)
    val reminderHour=application.settings.data.map { it[intPreferencesKey("reminderHour")] ?: 19 }.stateIn(viewModelScope,SharingStarted.Eagerly,19)
    val roastNotifications=application.settings.data.map{it[booleanPreferencesKey("roastNotifications")] ?: true}.stateIn(viewModelScope,SharingStarted.Eagerly,true)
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
            finally { busy.value=false }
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
    fun startTimer(task:LearningTask) {
        if(LocalDate.parse(task.date)>LocalDate.now() || task.finished() || task.status=="已延期"){message.value="请打开今天尚未完成的任务";return}
        val previous=timerTask.value
        if(previous!=null && previous!=task.id){
            val name=state.value?.tasks?.find{it.id==previous}?.title ?: "上一项"
            message.value="已保存「$name」的计时，现在开始「${task.title}」"
        }
        androidx.core.content.ContextCompat.startForegroundService(getApplication(),android.content.Intent(getApplication(),StudyTimerService::class.java).putExtra("task",task.id))
    }
    fun pauseTimer(){
        val previous=timerTask.value
        val name=state.value?.tasks?.find{it.id==previous}?.title
        if(name!=null)message.value="已暂停「$name」的计时"
        getApplication<Application>().startService(android.content.Intent(getApplication(),StudyTimerService::class.java).setAction("stop"))
    }
}
