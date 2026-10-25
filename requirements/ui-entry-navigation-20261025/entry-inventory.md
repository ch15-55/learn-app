# 入口迁移清单

原静态入口66/66，加AI通用数据菜单1/1，共67/67实际点击/返回；最终同包导航见final-navigation.log。动态任务3/3、长表单8/8和内部页面19/19另计，不将静态目录当成所有业务状态的验证。

| 原入口/实现 | 目标独立页面 | 路由 | 实测 |
|---|---|---|---|
| ProfileEditor | 目标与学习规则 | `me/profile` | 设备点击/返回通过 |
| StudyProgramEditor | 容量与排程设置 | `me/capacity` | 设备点击/返回通过 |
| MeScreen:双主线说明 | 学习主线 | `me/program` | 设备点击/返回通过 |
| MeScreen:WeekendEnvironment | 周末课环境 | `me/weekend` | 设备点击/返回通过 |
| MeScreen/TodayScreen:工具快捷区 | 学习工具 | `hub` | 设备点击/返回通过 |
| AiChatScreen | AI 助手 | `ai` | 设备点击/返回通过 |
| AiSettingsScreen | AI 与 DeepSeek 设置 | `ai-settings` | 设备点击/返回通过 |
| FocusGuardActivity | 手机管控 | `me/guard` | 设备点击/返回通过 |
| OperationHistoryDialog | 最近操作与记录 | `me/operations` | 设备点击/返回通过 |
| MeScreen:theme | 主题 | `me/theme` | 设备点击/返回通过 |
| MeScreen:reminders | 通知与提醒时间 | `me/notifications` | 设备点击/返回通过 |
| MeScreen:privacyMask | 隐私遮挡 | `me/privacy` | 设备点击/返回通过 |
| MeScreen:widgetPrivacy | 桌面卡片 | `me/widget` | 设备点击/返回通过 |
| MeScreen:roastRollover | 顺延与日结 | `me/rollover` | 设备点击/返回通过 |
| MotivationAndBreakSettings | 鼓励与狠话设置 | `me/motivation` | 设备点击/返回通过 |
| MeScreen:export | 导出完整 ZIP | `me/backup-export` | 设备点击/返回通过 |
| MeScreen:load | 恢复备份 | `me/backup-restore` | 设备点击/返回通过 |
| MeScreen:safety/held | 安全副本 | `me/safety` | 设备点击/返回通过 |
| BackupHealthSection | 备份状态 | `me/backup-health` | 设备点击/返回通过 |
| MeScreen:progress | 导出学习进度 | `me/progress-export` | 设备点击/返回通过 |
| MeScreen:importPlan/undo | 导入计划与撤回 | `me/plan-import` | 设备点击/返回通过 |
| StorageSection | 存储与附件 | `me/storage` | 设备点击/返回通过 |
| MeScreen:corrections | 识别纠错词典 | `me/corrections` | 设备点击/返回通过 |
| FaultReportSection | 问题与诊断 | `me/faults` | 设备点击/返回通过 |
| MeScreen:about | 关于研序与数据 | `me/about` | 设备点击/返回通过 |
| StudyHubScreen#0 | 搜索 | `hub/search` | 设备点击/返回通过 |
| StudyHubScreen#1 | 概念卡 | `hub/cards` | 设备点击/返回通过 |
| StudyHubScreen#2 | 书架 | `hub/books` | 设备点击/返回通过 |
| StudyHubScreen#3 | 里程碑 | `hub/milestones` | 设备点击/返回通过 |
| StudyHubScreen#4 | 今日用书 | `hub/today-books` | 设备点击/返回通过 |
| StudyHubScreen#5 | 本地学习工具 | `hub/tools` | 设备点击/返回通过 |
| StudyToolsTab:formulaOpen | 公式速查 | `tools/formulas` | 设备点击/返回通过 |
| StudyToolsTab#0 | 计算器 | `tools/calculator` | 设备点击/返回通过 |
| StudyToolsTab#1 | 进制换算 | `tools/base` | 设备点击/返回通过 |
| StudyToolsTab#2 | 单位换算 | `tools/units` | 设备点击/返回通过 |
| StudyToolsTab#3 | 高数直观图 | `tools/math` | 设备点击/返回通过 |
| StudyToolsTab#4 | C++ 追踪 | `tools/cpp` | 设备点击/返回通过 |
| StudyToolsTab#5 | 计组计网过程图 | `tools/hardware` | 设备点击/返回通过 |
| ReviewScreen#0 | 学习报告 | `review/report` | 设备点击/返回通过 |
| ReviewScreen#1 | 错题与复习 | `review/practice` | 设备点击/返回通过 |
| ReviewScreen#2 | 每日复盘 | `review/daily` | 设备点击/返回通过 |
| ReviewScreen#3 | 考试记录 | `review/exams` | 设备点击/返回通过 |
| WrongBankScreen | 错题本 | `wrong/bank` | 设备点击/返回通过 |
| WrongBankScreen:reviewOpen | 随机复习 | `wrong/random` | 设备点击/返回通过 |
| WrongAndReview:reviews | 知识点复习队列 | `review/queue` | 设备点击/返回通过 |
| VocabBookDialog | 语境生词本 | `review/vocabulary` | 设备点击/返回通过 |
| WrongAndReview:paperBatches | 纸书回访 | `review/paper` | 设备点击/返回通过 |
| WrongComparePicker | 易混错题对照 | `wrong/compare-select` | 设备点击/返回通过 |
| PlanScreen:管理操作 | 计划管理 | `plan/manage` | 设备点击/返回通过 |
| PlanScreen#1 | 知识树 | `plan/knowledge` | 设备点击/返回通过 |
| PlanScreen#2 | 学习路线 | `plan/curriculum` | 设备点击/返回通过 |
| PlanScreen#3 | 课表与时间 | `plan/timetable` | 设备点击/返回通过 |
| PlanScreen#4 | 全程计划 | `plan/horizon` | 设备点击/返回通过 |
| AvailabilityEditor | 学习窗口与休息日 | `plan/windows` | 设备点击/返回通过 |
| TimetableImportScreen | 课表导入与校正 | `plan/import` | 设备点击/返回通过 |
| PlanScreen:排程说明 | 排程口径 | `plan/rules` | 设备点击/返回通过 |
| PlanScreen:horizonPreview | 重排预览与撤回 | `plan/replan` | 设备点击/返回通过 |
| BlockTimeDialog | 临时挡期 | `plan/block` | 设备点击/返回通过 |
| ExamWeekDialog | 考试与实习周 | `plan/exam-week` | 设备点击/返回通过 |
| AcademicCalendarDialog | 学期与假期 | `plan/academic` | 设备点击/返回通过 |
| SemesterSwitchDialog | 新学期切换 | `plan/semester` | 设备点击/返回通过 |
| TodayScreen:次要面板 | 今日更多 | `today/more` | 设备点击/返回通过 |
| DailyLineCard | 今日记录与日结 | `today/progress` | 设备点击/返回通过 |
| TodayScreen:planned/target | 今日容量与安排 | `today/capacity` | 设备点击/返回通过 |
| TodayScreen:pendingWork | 续学队列 | `today/continuations` | 设备点击/返回通过 |
| TodayScreen:RolloverRecord | 顺延与待处理 | `today/rollover` | 设备点击/返回通过 |

动态页面分工见page-migration.md；导航、草稿、旋转及实际业务断言的覆盖和未验项见delivery.md。

| 补充原调用 | 目标页面 | 路由 | 实测 |
|---|---|---|---|
| AI通用备份结果按钮（原用于导出或恢复） | 数据与备份菜单，保留原7项数据操作 | `me/data` | 实际点击进入，导出与恢复均显示，返回同会话/草稿通过 |

AI六种跳转6/6实际点击并返回；使用本地工具结果夹具，未调用真实模型。
