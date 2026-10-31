# B 提醒规则回执（最终：定向8/8原XML已核，系统送达未验）

所有者：/root/reminder。仅可写 ReminderPolicy.kt、ReminderPolicyTest.kt 和本回执；阶段1仅写回执；阶段2经主控授权仅修改 ReminderPolicyTest.kt，生产 ReminderPolicy.kt 未改，没有运行 Gradle/Git、没有启动或操作设备、没有写共享 build、没有派生子 AI。公共 ownership/handoff 未动。

## 当前契约与原覆盖

- 首选小时钳制 0..23；首选时间不严格晚于 now（含相等）则取次日。默认静默区间 22:30..次日07:00，首选时间在静默区间时移到对应07:00。文案/默认小时不在本线改动范围。
- 课程避让按实际 courseActiveOn，课程前后15分钟缓冲；策略注释称“最多看14天”。ExamFocus 默认忽略学校课程，但其 occupies 契约和既有规划测试明确个人挡期在两种模式均保留。
- tasks 仅取目标日、非完成/等待复习/延期并满足 shownInCurrentPlan；due 为到目标日已到期的真实 reviews 行。空任务/复习则 hasContent=false 且 message为空，不制造待排欠账。
- ReminderPolicyTest 原有4个用例：首选已过取次日、单课+缓冲、默认跨午夜静默、任务/到期复习文案。4/4方法已读，尚未运行。ScheduleExamFocusTest 的提醒模式对照验证学校课程可忽略，并未覆盖个人挡期提醒。
- 原统计测试的 hidden 任务日期在2027-06，与目标日2026-10-20不同；因此该测试不能独立证明同日内部未排任务会被过滤。生产代码调用 shownInCurrentPlan 的静态逻辑正确，尚未发现此处真实缺陷。

## 候选缺陷（静态推导，待主控改前实跑）

### B1：14次阻挡被当成14天

位置 ReminderPolicy.kt:48-61。repeat(14) 每次仅跳过首个 blocker，不是按天计数，课程列表顺序会影响是否耗尽14步后仍落在缓冲内。

触发：避开课程模式，now=2026-10-19T07:00，preferredHour=8；15门周一课程，i=0..14，start=465+i*15，end=480+i*15，firstWeek=1，lastWeek=16。课程实体均为合法正时长；时间从07:45连续至11:30，缓冲联合区间至11:45。

依据现有避让契约预期：同日11:45、shifted=true，且不落在任何课程±15分钟内。当前代码静态逐步结果：11:30，仍落在末课缓冲内。没有实跑，不能写“已复现”。

拟新增 `reminderFollowsAllBufferedCoursesWithinOneDay`：构造上述15门课程，直接 assertEquals(2026-10-19T11:45, plan.at)，并逐课断言 plan.at 不处于 [start-15,end+15)。这不是与单课测试同义；它覆盖迭代上限截断。

### B2：忽略学校课程时把个人挡期一并跳过

位置 ReminderPolicy.kt:50；依据 ExamFocus.kt:38-45 的 occupies 契约、ScheduleExamFocusTest 的个人挡期规划对照，以及本策略“真实占用照旧”的注释。repeat(0) 完全跳过 courses（个人挡期与学校课共表）。

触发：默认/显式忽略学校课模式；now=2026-10-19T18:00，preferredHour=19；同日学校课19:00..22:00，个人挡期 block:personal 19:00..20:00（category=临时挡期，exactDate=2026-10-19）。

预期：20:15（个人挡期及现有15分钟缓冲仍挡；学校课不将其顶到22:15）。当前代码静态结果：19:00。尚未实跑。

拟新增 `ignoringSchoolCoursesStillAvoidsPersonalBlocks`：在 snapshot(...).pinIgnoreCourses() 上断言上述20:15、shifted=true，并确认学校课程保持原数据、不被删除。普通课忽略行为复用既有 ScheduleExamFocusTest，无须重复同义用例。

## 重要未覆盖边界/待主控决策

1. 同日内部未排任务统计：建议新增一个控制用例，目标日同时有普通当前任务、完成任务、内部 live-schedule-unplaced 任务（相同日期且无assignment）；期望只计普通任务。加入一条已到期与一条未来 review，期望 due=1；空档案已有 hasContent=false 原例可复用。此处预期当前代码通过，不按缺陷处理。
2. 自定义不跨午夜静默参数：函数公开 quietStartMinute/quietEndMinute，但仅找到 Worker 用默认值。当前 quiet 用 overnight 的 OR；例如12:00..13:00会被当作几乎全天。是否支持同日静默区间属于尚未确认契约，本线不自行扩需求/修改默认规则，不建议先把此例当强制红测。
3. 14天始终无合法提醒时间时，没有明确失败/不排策略；现函数非空返回 ReminderPlan，不能擅自改变为 nullable、抛错或无内容。建议主控决定边界。B1可在“同日实际存在合法时刻”的明确契约内先复现；修复必须保持搜索有界，不能机械改为无限while。

## 越界只读发现（不修改）

ScheduleAwareReminderWorker.kt:37-40 在实际执行时重新调用严格未来的 planReminder(now,hour)。例如既已排到19:00，Worker于19:00:01执行，则会得到次日19:00，delay>60000后只续排而不走通知。该推导依赖 Worker 调用语义，未做系统通知或设备验证，不能写“通知已坏/已修复”。Worker被用户明确排除在子任务允许修改范围，交主控裁定，不改其文件、不通过改变策略的既有时间预期掩盖。

## 已读/期望/遗漏

- 本线核心文件全文2/2/0：ReminderPolicy.kt、ReminderPolicyTest.kt。
- 所有权1/1/0：requirements/parallel-core-20261031/ownership.md。
- 必要辅助7/7/0（均只读指定节选，不声称全文/全仓覆盖）：ExamFocus.kt、AcademicCalendar.kt、Models.kt（课程/复习实体）、TaskPolicy.kt（shownInCurrentPlan）、ExamFocusTestSupport.kt、ScheduleExamFocusTest.kt（模式与个人挡期/提醒对照）、ScheduleAwareReminderWorker.kt（调用与续排）。
- 原有定向测试方法已读4/4/0；本次执行0，运行通过/失败/跳过均无结果，B1/B2尚未复现。

## 主控命令与下一步

确认测试阶段授权后，仅在指定 ReminderPolicyTest.kt 写 B1/B2 和必要同日统计控制，停止写入；主控统一执行：

`./gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.ReminderPolicyTest --console=plain`

再核对真实JUnit XML的已读/期望/遗漏、改前具体失败输入和结果，确认缺陷后才放行最小生产修复。改后可同时窄跑 ReminderPolicyTest 和 ScheduleExamFocusTest 保证旧课程模式不回退。没有当前测试、lint、构建、通知、权限、后台策略或设备验证结论；纯逻辑不代表系统送达。

## 阶段2：测试已写入，源码写入暂停

仅新增 `reminderFollowsAllBufferedCoursesWithinOneDay` 和 `ignoringSchoolCoursesStillAvoidsPersonalBlocks` 两个用例，原4例及断言均保留。第一例15段实际课程链逐课核对缓冲，第二例无模式记录使用真实默认值并保留课程数据；不复刻实现或改变业务预期。

测试文件现在6个用例，改前静态预计原4通过、新2失败（11:30 vs11:45；19:00 vs20:15），这不是实际结果。主控尚未跑，本线测试执行0，未声称通过。新增用例已写2/期望2/遗漏0；两个生产/测试源码文件本线停止写入，等待主控改前结果。

另已向主控提议组合正例 `courseBufferEnteringQuietHoursMovesToNextMorning`：now=2026-10-19T21:00，首选22点，课程21:45–22:20，22:35缓冲末端落入默认静默，按现契约预期次日07:00且晚于now。原例未覆盖这条组合分支，静态预计通过，尚待主控确认后才写入。14天全占用情况依然不擅自设新语义。

## 阶段2补充：主控明确耗尽策略，8例待统一改前测试

主控已确认：最多查14个日期；14日均无可用时段时给严格未来的复查时间，reason明确14天未找到、message为空，不伪称仍冲突的候选已避开。任务/到期复习计数仍按真实目标日期，不改默认时间/静默/Worker。该处置来自主控，不是子 AI 自行扩充产品语义。

新增 `courseBufferEnteringQuietHoursMovesToNextMorning`（晚课缓冲22:35进入静默→次日07:00，旧码预计绿）及 `fullFourteenDayWindowReturnsARecheckWithoutReminderMessage`（七个星期日程07:00–22:30、已有到期review，旧码预计红）。耗尽用例只用现有 at/reason/message 接口，不引用新字段，不强行规定未获授权的复查具体分钟。

本线阶段2累计新增4个测试，文件共8例；旧码静态预计5绿3红，实际仍未运行。写入4/期望4/遗漏0，生产源码未改；两个源码/测试文件现在停止写入，等待主控统一改前结果。

## 阶段3：主控改前结果与必要修复

主控回传：ReminderPolicyTest 改前实跑已读8/期望8/遗漏0，5通过/3失败/0跳过，恰为15段课程链、默认个人挡期、14日耗尽三个新增反例。主控 checkpoint 0299708 已推并核 SHA。本子 AI 没有独立运行 Gradle，不把主控回传冒充自己的实跑；原始日志/外部复算由主控归档。

仅修改 ReminderPolicy.kt，测试8例及旧/新断言均未动：

- 占用先用 ExamFocusMode.occupies 筛选，学校课程仍可忽略，个人挡期继续生效。
- 从初次首选/静默调整后的候选日期起，最多14个日期；每日生效占用按开始时间排序、单向推进，15段同日链不再被14次上限截断。默认小时钳制、22:30–07:00和前后15分钟保留。
- ReminderPlan 增加 available=true 默认派生字段（不入数据库）；耗尽返回 available=false，at为严格未来的复查时间，reason明确14天未找到，message为空。任务及真实到期复习统计原谓词未变，hasContent仍反映计数，不用伪造零计数掩盖不可用。
- 普通未顺延/静默/课程分支原措辞保留；个人挡期确实推进时理由注明个人挡期，耗尽不声称冲突候选已避开。

当下只是实现完成，改后执行0，8例是否通过待主控统一测试；静态预计8通过/0失败，不当成验证。源码写入已暂停，不运行构建/Git/模拟器；Worker/系统权限/后台策略均未改未验。

主控应运行：`./gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.ReminderPolicyTest --tests cn.yanxu.study.engine.ScheduleExamFocusTest --console=plain`。第一类核对8/8/0及3个反例变绿，第二类保留旧/新课程口径对照。阶段3修改文件1/允许生产文件1/越界0；回执是唯一额外文档。

## 最终验证（主控执行，本线原始XML独立核对）

本线未运行 Gradle/Git/设备，生产与测试文件保持暂停。主控完成最终定向和全量构建后，本线只读核对两份原始 XML：

- `build/parallel-core-20261031/final-targeted-xml/TEST-cn.yanxu.study.engine.ReminderPolicyTest.xml`：8个唯一 testcase，XML声明8；8通过、失败0、错误0、跳过0，已读8/期望8/遗漏0。
- `app/build/test-results/testDebugUnitTest/TEST-cn.yanxu.study.engine.ReminderPolicyTest.xml`：同8个测试身份、8通过、失败/错误/跳过0，已读8/期望8/遗漏0。上述独立读取范围仅 B 的两个XML，不把它写成独立复算全库819例。
- 新增4个测试均在实际 testcase 清单：15段同日课程链、默认模式个人挡期、课程缓冲进入静默跨日、14日无空档复查且空文案。原4个用例及断言保留。主控回传改前5过3失败，改后本线已核8过0失败，失败→通过恰为三个真实边界。

主控执行的最终七类定向命令（来自本轮 commands.json，与主控回传一致；本线未执行）：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.TimerSwitchTest --tests cn.yanxu.study.engine.SessionClockTest --tests cn.yanxu.study.engine.ReminderPolicyTest --tests cn.yanxu.study.engine.MaterialSearchTest --tests cn.yanxu.study.data.BackupLimitsTest --tests cn.yanxu.study.data.BackupSafetyRulesTest --tests cn.yanxu.study.data.BackupAttachmentsTest --console=plain
```

原始主控日志：`build/parallel-core-20261031/final-targeted-jvm.log`；主控汇总42/42、0失败/跳过/遗漏。该全局42计数由主控负责，本线独立核对的是自身8例。

主控全量命令：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release --console=plain
```

`build/parallel-core-20261031/final-build.log` 末尾已读到 BUILD SUCCESSFUL；主控汇总107类、819/819、0失败/跳过/遗漏。构建成功与该全局用例汇总分开记录；不把结果扩大成系统通知/权限/厂商后台已验。

最终修改路径限定 ReminderPolicy.kt、ReminderPolicyTest.kt、本回执3/允许3/越界0；只读核心2文件及阶段1登记的7个辅助节选与ownership共10/期望10/遗漏0。源码写入继续暂停。Worker的静态续排风险保留为越界未修线索；默认小时、静默规则、统计谓词、Worker/通知权限没有改动。纯逻辑JVM通过不代表前台/后台调度、系统通知送达、权限拒绝或厂商后台策略验证。主控正执行的新包API33备份采证不属于本线的提醒设备证据，不能挪用。
