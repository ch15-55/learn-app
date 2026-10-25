package cn.yanxu.study.ui

/** Stable page identities. Legacy numeric tool links resolve to the same feature. */
data class EntrySpec(val route:String,val title:String,val legacy:String)
data class EntryGroup(val title:String,val routes:List<String>)

object EntryRoutes {
    val top=setOf("today","plan","review","me")
    val specs=listOf(
        EntrySpec("me/data","数据与备份","AI通用数据与备份入口"),
        EntrySpec("me/profile","目标与学习规则","ProfileEditor"),
        EntrySpec("me/capacity","容量与排程设置","StudyProgramEditor"),
        EntrySpec("me/program","学习主线","MeScreen:双主线说明"),
        EntrySpec("me/weekend","周末课环境","MeScreen:WeekendEnvironment"),
        EntrySpec("hub","学习工具","MeScreen/TodayScreen:工具快捷区"),
        EntrySpec("ai","AI 助手","AiChatScreen"),
        EntrySpec("ai-settings","AI 与 DeepSeek 设置","AiSettingsScreen"),
        EntrySpec("me/guard","手机管控","FocusGuardActivity"),
        EntrySpec("me/operations","最近操作与记录","OperationHistoryDialog"),
        EntrySpec("me/theme","主题","MeScreen:theme"),
        EntrySpec("me/notifications","通知与提醒时间","MeScreen:reminders"),
        EntrySpec("me/privacy","隐私遮挡","MeScreen:privacyMask"),
        EntrySpec("me/widget","桌面卡片","MeScreen:widgetPrivacy"),
        EntrySpec("me/rollover","顺延与日结","MeScreen:roastRollover"),
        EntrySpec("me/motivation","鼓励与狠话设置","MotivationAndBreakSettings"),
        EntrySpec("me/backup-export","导出完整 ZIP","MeScreen:export"),
        EntrySpec("me/backup-restore","恢复备份","MeScreen:load"),
        EntrySpec("me/safety","安全副本","MeScreen:safety/held"),
        EntrySpec("me/backup-health","备份状态","BackupHealthSection"),
        EntrySpec("me/progress-export","导出学习进度","MeScreen:progress"),
        EntrySpec("me/plan-import","导入计划与撤回","MeScreen:importPlan/undo"),
        EntrySpec("me/storage","存储与附件","StorageSection"),
        EntrySpec("me/corrections","识别纠错词典","MeScreen:corrections"),
        EntrySpec("me/faults","问题与诊断","FaultReportSection"),
        EntrySpec("me/about","关于研序与数据","MeScreen:about"),
        EntrySpec("hub/search","搜索","StudyHubScreen#0"),
        EntrySpec("hub/cards","概念卡","StudyHubScreen#1"),
        EntrySpec("hub/books","书架","StudyHubScreen#2"),
        EntrySpec("hub/milestones","里程碑","StudyHubScreen#3"),
        EntrySpec("hub/today-books","今日用书","StudyHubScreen#4"),
        EntrySpec("hub/tools","本地学习工具","StudyHubScreen#5"),
        EntrySpec("tools/formulas","公式速查","StudyToolsTab:formulaOpen"),
        EntrySpec("tools/calculator","计算器","StudyToolsTab#0"),
        EntrySpec("tools/base","进制换算","StudyToolsTab#1"),
        EntrySpec("tools/units","单位换算","StudyToolsTab#2"),
        EntrySpec("tools/math","高数直观图","StudyToolsTab#3"),
        EntrySpec("tools/cpp","C++ 追踪","StudyToolsTab#4"),
        EntrySpec("tools/hardware","计组计网过程图","StudyToolsTab#5"),
        EntrySpec("review/report","学习报告","ReviewScreen#0"),
        EntrySpec("review/practice","错题与复习","ReviewScreen#1"),
        EntrySpec("review/daily","每日复盘","ReviewScreen#2"),
        EntrySpec("review/exams","考试记录","ReviewScreen#3"),
        EntrySpec("wrong/bank","错题本","WrongBankScreen"),
        EntrySpec("wrong/random","随机复习","WrongBankScreen:reviewOpen"),
        EntrySpec("review/queue","知识点复习队列","WrongAndReview:reviews"),
        EntrySpec("review/vocabulary","语境生词本","VocabBookDialog"),
        EntrySpec("review/paper","纸书回访","WrongAndReview:paperBatches"),
        EntrySpec("wrong/compare-select","易混错题对照","WrongComparePicker"),
        EntrySpec("plan/manage","计划管理","PlanScreen:管理操作"),
        EntrySpec("plan/knowledge","知识树","PlanScreen#1"),
        EntrySpec("plan/curriculum","学习路线","PlanScreen#2"),
        EntrySpec("plan/timetable","课表与时间","PlanScreen#3"),
        EntrySpec("plan/horizon","全程计划","PlanScreen#4"),
        EntrySpec("plan/windows","学习窗口与休息日","AvailabilityEditor"),
        EntrySpec("plan/import","课表导入与校正","TimetableImportScreen"),
        EntrySpec("plan/rules","排程口径","PlanScreen:排程说明"),
        EntrySpec("plan/replan","重排预览与撤回","PlanScreen:horizonPreview"),
        EntrySpec("plan/block","临时挡期","BlockTimeDialog"),
        EntrySpec("plan/exam-week","考试与实习周","ExamWeekDialog"),
        EntrySpec("plan/academic","学期与假期","AcademicCalendarDialog"),
        EntrySpec("plan/semester","新学期切换","SemesterSwitchDialog"),
        EntrySpec("today/more","今日更多","TodayScreen:次要面板"),
        EntrySpec("today/progress","今日记录与日结","DailyLineCard"),
        EntrySpec("today/capacity","今日容量与安排","TodayScreen:planned/target"),
        EntrySpec("today/continuations","续学队列","TodayScreen:pendingWork"),
        EntrySpec("today/rollover","顺延与待处理","TodayScreen:RolloverRecord")
    )
    private val byRoute=specs.associateBy{it.route}
    fun spec(route:String)=requireNotNull(byRoute[route]){"Unknown page: $route"}
    private val hubs=listOf("hub/search","hub/cards","hub/books","hub/milestones","hub/today-books","hub/tools")
    fun hub(tab:Int)=hubs[tab.coerceIn(0,5)]
    fun hubIndex(route:String)=hubs.indexOf(route)
    fun restorable(route:String)=route in setOf("hub/search","hub/cards","hub/books","hub/milestones","hub/today-books","plan/knowledge","plan/horizon","plan/curriculum","review/report","wrong/bank")
    val menus=mapOf(
        "me/data" to listOf(EntryGroup("",listOf("me/backup-export","me/backup-restore","me/safety","me/backup-health","me/progress-export","me/plan-import","me/storage"))),
        "me" to listOf(
            EntryGroup("学习与规划",listOf("me/profile","me/capacity","me/program","me/weekend")),
            EntryGroup("工具与助手",listOf("hub","ai","ai-settings","me/guard","me/operations")),
            EntryGroup("显示与提醒",listOf("me/theme","me/notifications","me/privacy","me/widget","me/rollover","me/motivation")),
            EntryGroup("数据与备份",listOf("me/backup-export","me/backup-restore","me/safety","me/backup-health","me/progress-export","me/plan-import","me/storage")),
            EntryGroup("其他",listOf("me/corrections","me/faults","me/about"))
        ),
        "hub" to listOf(EntryGroup("",hubs)),
        "hub/tools" to listOf(EntryGroup("",listOf("tools/formulas","tools/calculator","tools/base","tools/units","tools/math","tools/cpp","tools/hardware"))),
        "review" to listOf(EntryGroup("",listOf("review/report","review/practice","review/daily","review/exams"))),
        "review/practice" to listOf(EntryGroup("",listOf("wrong/bank","wrong/random","review/queue","review/vocabulary","review/paper","wrong/compare-select"))),
        "plan/manage" to listOf(EntryGroup("安排",listOf("me/capacity","plan/windows","plan/timetable","plan/import","plan/block","plan/exam-week","plan/academic","plan/semester")),EntryGroup("计划",listOf("me/program","plan/knowledge","plan/curriculum","plan/horizon","plan/replan","plan/rules"))),
        "today/more" to listOf(EntryGroup("",listOf("today/progress","today/capacity","today/continuations","today/rollover","hub/today-books","hub","me/guard","me/backup-export","plan/manage")))
    )
}
