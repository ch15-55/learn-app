> 这是1.5.0的历史审查基线。1.6.0修复结果见 `remediation-status.json` 与项目根目录 `TEST_REPORT.md`。原始缺陷证据保留用于对照。

# 大学生视角严格审查 · 研序 1.5.0 · 2026-10-17

本轮确认 **50项问题，另列4项待验证风险**。其中20个行为用独立Android探针复现；其余依据当前源码与1.5.0已保存的实际界面截图。没有把未经实测的风险当成已经发生的故障，也不声称已排除一切遗漏。

**判断：排程、完成状态、复习和历史记录之间的规则没有统一。它可能在学生认真学习时催错人，在学生没学时反而允许加量，还会生成看起来正常但实际上冲突或无法执行的计划。**

这次保留App功能和发布APK原样，只扩充审查材料。探针的“通过”表示成功观察到缺陷，不能理解为应用质量通过。临时Android测试源在运行后移出正常测试目录，不会把“错误行为应当存在”的断言混进日常回归。

## 先看这些复现结果

- 导入计划后，10:00同一时段可留下两项任务；预览后新增课程也拦不住旧预览继续应用。
- 60分钟积压遇到25分钟额度，连续两天排出0项，即使整天有空。
- 后台未逐日结算时，7天35项未来预览可在一周后一次性变成欠任务。
- 已提交40分练习仍会被按未完成嘲讽；手动“延期”却不顺延，已完成任务也能被改成已延期。
- 5项只做1项、延期4项，可以使目标从25升为27；重做小测还会覆盖昨天低分、改写增长依据。
- 英语84天仍只循环两个根节点；修改计网章节名称后，计网任务直接消失。

## 完整问题清单

P1：优先处理，影响安排正确性、学习主线或数据可信度。P2：影响持续使用或形成明显误导。P3：局部一致性与操作问题。

### F01 · P1 · 导入“替换计划”，实际上可能把新旧任务叠在同一时段。

旧导入任务没有学习痕迹但带自定义来源时，预览把它视为可替换，实际删除SQL却保留它。已复现：600–605分同时留下两项任务。预览与执行不是同一套规则。

**建议：**统一预览与实际替换集合，提交前核对整个结果的时间冲突和预算。

**证据：**已复现，探针 A05；[BackupManager.kt:133](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:133)、[StudyDatabase.kt:49](F:/学习app/app/src/main/java/cn/yanxu/study/data/StudyDatabase.kt:49)。

### F02 · P1 · 预览以后新增了课程，旧预览仍可直接应用，制造上课冲突。

预览一项10:00任务，随后新增10:00–11:00课程，再应用旧预览，仍成功写入10:00任务。applyPlan只重新检查ID，没有重验课程、时间或预算。

**建议：**应用时基于最新数据库重新校验；预览过期就明确要求重新预览。

**证据：**已复现，探针 A06；[BackupManager.kt:161](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:161)。

### F03 · P1 · 保存过小测的任务，与新增课程可以直接重叠。

saveCourse的保护集合漏了测验记录，重排删除规则却保护有测验的任务。已复现：课程保存成功，原有10:00任务和测验同时保留，课程也占10:00。

**建议：**统一照片、计时、测验、手动时间等保护条件；保护记录不等于允许保留时间冲突。

**证据：**已复现，探针 A07；[Repository.kt:209](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:209)、[StudyDatabase.kt:49](F:/学习app/app/src/main/java/cn/yanxu/study/data/StudyDatabase.kt:49)。

### F04 · P2 · “课前后留15分钟”并非所有入口都遵守。

手动任务09:50–09:55，新增10:00课程可成功保存，中间只有5分钟。添加课程及应用个人课表的冲突检查只看课程本体，不检查缓冲。

**建议：**所有课程变更都使用统一的课程加缓冲区间校验。

**证据：**已复现，探针 A08；[Repository.kt:211](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:211)、[PersonalTimetable.kt:38](F:/学习app/app/src/main/java/cn/yanxu/study/data/PersonalTimetable.kt:38)。

### F05 · P1 · 复习按钮说“已安排”，默认模式实际不生成复习任务。

点击仅调用重排，GentlePlanner不消费复习或错题队列。已复现：cs-126到期且前置可用，仍无复习任务，也没有该知识点任务。用户会被成功提示误导。

**建议：**明确创建指定知识点的复习任务，占当天额度；创建失败就说明原因。

**证据：**已复现，探针 A11；[ReviewScreen.kt:105](F:/学习app/app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt:105)、[GentlePlanner.kt:57](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:57)。

### F06 · P1 · 大于当前额度的积压任务，会把当天计划卡死。

60分钟积压遇到25分钟目标：顺延要求整块能放下，不能拆；普通排程又先把全部积压分钟扣掉。已复现连续两天都没有任何安排，即使有整天空闲。

**建议：**拆为可执行的续学小块，分别保存剩余工作量；未排入的积压不应吞掉全部新安排预算。

**证据：**已复现，探针 A03；[TaskRollover.kt:44](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskRollover.kt:44)、[GentlePlanner.kt:33](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:33)。

### F07 · P1 · 后台漏跑日结时，未来预览会一次性变成35项欠债。

触发条件是后台没有逐日结算，例如系统限制或应用被强停后再打开。系统不区分确认任务与试算预排。已复现：7天35项预排，未记录学习，一周后一次性顺延全部35项；其中还有按预测解锁的知识点。正常逐日结算不一定出现这个数量。

**建议：**预览不计债务；只结算真正生效/确认的当天任务，合并重复或已失去前置条件的积压。

**证据：**已复现，探针 A04；[TaskRollover.kt:21](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskRollover.kt:21)、[GentlePlanner.kt:69](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:69)。

### F08 · P1 · 认真做完但成绩不好，也会被嘲讽成“没完成”。

完成练习后低分被标为需要巩固，而顺延把这个状态当作未完成。已复现：提交了40分的独立练习，次日仍进入欠任务通知与顺延。完成行为和学会程度混在一起。

**建议：**分开记录已完成学习、未达标与未执行；狠话针对没执行，低分进入具体巩固。

**证据：**已复现，探针 A01；[Repository.kt:114](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:114)、[TaskRollover.kt:21](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskRollover.kt:21)。

### F09 · P2 · 手动“延期”只是改标签，根本不会顺延到明天。

手动延期删除时段、保留旧日期；自动顺延又明确跳过已延期。已复现任务一直留在昨天，自动处理返回空。这个按钮与新增顺延功能的语义相反。

**建议：**延期时选择目标日期或下一可用日，并展示新安排；不能只改一个状态。

**证据：**已复现，探针 A02；[Repository.kt:191](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:191)、[TaskRollover.kt:21](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskRollover.kt:21)。

### F10 · P1 · 已完成的任务也能被一键延期，完成记录的状态会被改掉。

完成后的页面仍提供延期按钮，Repository不限制状态，也没有二次确认或撤销。已复现：等待复习变为已延期，但掌握记录仍是基础掌握，报告的完成任务统计会排除它。

**建议：**完成记录保持只读；后续复习创建新任务。纠正历史要有明确操作、确认和审计记录。

**证据：**已复现，探针 A16；[TaskScreen.kt:193](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt:193)、[Repository.kt:191](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:191)。

### F11 · P2 · 完成率门槛可被手动延期绕过，反而让没做完的人加量。

增长计算先排除已延期任务。已复现：5项只完成1项，其余4项手动延期，系统把完成率当100%，预算从25升为27分钟。

**建议：**按当天原始生效计划统计完成率，调整原因单独记录，不让操作标签重写分母。

**证据：**已复现，探针 A09；[StudyProgram.kt:12](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt:12)。

### F12 · P1 · 重做小测会擦掉旧日低分，连增长历史也被改写。

同任务小测一直覆盖同一个ID，并把日期改为重做当天。已复现：昨天40分使目标维持25；今天重做后昨天的低分消失，昨天被重新认定稳定，目标变27。保留最近成绩的设计破坏了历史规则。

**建议：**保存不可变的每次测验事件；最近成绩只是查询视图，不能覆盖增长依据。

**证据：**已复现，探针 A17；[TaskQuizzes.kt:13](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt:13)、[StudyProgram.kt:15](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt:15)。

### F13 · P1 · 自动顺延会改写历史计划，不只是追加明天的续学。

直接修改原LearningTask.date和minutes，过去那天的计划会减少，当天计划会增加；旧计时仍留在旧日期。历史报告从可变任务表取分母，过去的计划完成率会随以后顺延变化。

**建议：**保留原日计划快照和执行结果，以独立续学任务/事件表达顺延。

**证据：**源码/既有截图确认；[TaskRollover.kt:33](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskRollover.kt:33)、[ReviewScreen.kt:43](F:/学习app/app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt:43)。

### F14 · P1 · 英语安排84天仍只循环两个节点，能学的阅读内容也不推进。

即使全部英语知识点都设为已掌握，84天依然只选english-129与english-134；135语境词汇、136细节推断在候选里也永远轮不到。

**建议：**保留词汇与阅读主线，但内部按篇目、技能和真实进度推进，不用日期奇偶永远点名两个根节点。

**证据：**已复现，探针 A10；[GentlePlanner.kt:44](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:44)。

### F15 · P1 · 知识树允许编辑章节，改个名字却会让整条学习线消失。

规划按章节字符串精确判断。已复现：把计网章节改名为“计网笔记”，计网任务归零。高数也依赖名称前缀，书籍映射和本地资料还依赖固定ID。

**建议：**用稳定的科目/课程/书籍标识关联，显示名称不参与业务分类；编辑后检查排程影响。

**证据：**已复现，探针 A15；[GentlePlanner.kt:13](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:13)、[PlanScreen.kt:114](F:/学习app/app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt:114)。

### F16 · P1 · 五分钟承诺不可信：其中一分钟要做五题，还有多选。

已复现五分钟任务的末步固定分到一分钟，要求完成五题。另有打开书、读定义、做书上例题、核对答案四步。五科就有25道小测，操作和换书成本也未计入。

**建议：**保留每任务五题，但诚实估算阅读、书上练习、测验与操作时间；支持分段完成而不是硬压一分钟。

**证据：**已复现，探针 A12；[TaskGuide.kt:12](F:/学习app/app/src/main/java/cn/yanxu/study/engine/TaskGuide.kt:12)。

### F17 · P2 · 25分钟被拆成五门、三个时段，启动成本比学习还碎。

默认上午高数、下午计组计网C++、晚上英语，每块约5分钟，任务间另休息5分钟。大学生要反复找书、开电脑、记挂时段，感受不到“这一点点很快做完”。

**建议：**支持一次自习集中完成多个小步，按当天设备和空闲合并，重点科目可以轮换。

**证据：**源码/既有截图确认；[GentlePlanner.kt:52](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:52)、[TodayScreen.kt:157](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt:157)。

### F18 · P1 · 没有真实书签，第二天仍要自己猜从哪里接着做。

“第一道未做题”“沿上次书签”只是文字，没有版次、篇目、段句或题号进度；英语标题还固定第1篇起。问题是缺少定位数据，不是应该编造未知纸书页码。

**建议：**让用户确认书本版本和当前位置，轻量记录到哪一小节/题，后续直接接上。

**证据：**源码/既有截图确认；[StudyMaterials.kt:23](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyMaterials.kt:23)、[Models.kt:11](F:/学习app/app/src/main/java/cn/yanxu/study/data/Models.kt:11)。

### F19 · P1 · 推进依据是“做了三次”，不是这一小节真的学完。

同节点完成次数低于3就继续，否则换下一个；阅读主题按objective分隔片段循环。没有跟踪书中覆盖、不同例题、巩固结果，三个小步可能既跳内容又重复。

**建议：**以实际阅读/练习单元和达标条件推进，完成次数只能做辅助指标。

**证据：**源码/既有截图确认；[GentlePlanner.kt:46](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:46)、[StudyMaterials.kt:15](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyMaterials.kt:15)。

### F20 · P2 · 每天加两分钟，常常只是改了数字，没增加对应学习内容。

5、6、7分钟仍可能都是一个定义段和一道题；题量按每10分钟跳一档，阅读段数到15分钟才变化。时长增长与内容增长没有细粒度关系，也未根据实际耗时校正。

**建议：**按可执行学习单元逐步增加，并用实际完成耗时校正预估。

**证据：**源码/既有截图确认；[StudyMaterials.kt:13](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyMaterials.kt:13)、[StudyMaterials.kt:16](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyMaterials.kt:16)。

### F21 · P2 · 纸书指向“分层”，本地补充却打开“数据通信模型”。

已复现cs-118小步1：王道指令读分层，关联本地资料选到1.1数据通信模型与数据流。两套内容各自取模，没有共享本次知识点标识。

**建议：**让书本阅读、本地讲解和五题测验共同绑定同一微知识单元。

**证据：**已复现，探针 A14；[LocalMaterialPanel.kt:22](F:/学习app/app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt:22)、[LocalStudyLibrary.kt:11](F:/学习app/app/src/main/java/cn/yanxu/study/engine/LocalStudyLibrary.kt:11)。

### F22 · P2 · 354道内置例题目前主要是可展开文本，不是会接续的练习。

每个本地点总是强调先做第1题，没有已做/做对/错因/下一题记录，也没把例题结果接到任务与复习。后面五题只标“留待后续”，不会自动接力。

**建议：**记录例题作答与进度，完成一次后准确选择下一道或旧错题。

**证据：**源码/既有截图确认；[LocalMaterialPanel.kt:45](F:/学习app/app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt:45)。

### F23 · P2 · 750条题目不等于750种有效检测，重测也容易背选项。

资产中全部题干只有5种通用模板；同一节点永远取同一组5题，相近断言在选项中重复组合。不能把“有750条”当成应用题、变式和跨知识迁移都充分。

**建议：**补充场景、计算和等价变式；按掌握与错因抽题，避免同组固定复读。

**证据：**源码/既有截图确认；[TaskQuiz.kt:11](F:/学习app/app/src/main/java/cn/yanxu/study/engine/TaskQuiz.kt:11)、[TaskQuizPanel.kt:25](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt:25)。

### F24 · P2 · 英语让你背这篇的词，测验却不考这几个词或这篇阅读。

黄皮书指令选当前文章的4个生词，但english-129题目是unhappy、rebuild、bank等固定素材；用户实际读哪篇、选哪些词，题库完全不知道。其他科目也按大节点测，不按当次小段测。

**建议：**区分通用基础检测和本次材料测验；把实际词表、句段与题目对应起来。

**证据：**源码/既有截图确认；[StudyMaterials.kt:40](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyMaterials.kt:40)、[TaskQuizzes.kt:9](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt:9)。

### F25 · P2 · 所谓“C++内置练习”，起步示例和操作路径没有接上。

要求“看一个最小示例”，页面却只给程序目标；本地讲解入口只支持计网。初学者需要自己找编译器、示例和测试方法，五分钟起步并不成立。

**建议：**明确电脑或手机练习路径，提供可折叠示例、输入输出和最小运行说明。

**证据：**源码/既有截图确认；[StudyMaterials.kt:44](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyMaterials.kt:44)、[LocalMaterialPanel.kt:17](F:/学习app/app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt:17)。

### F26 · P1 · “本学期重点”没有结束条件，长期考研计划会一直缺科目。

默认小步模式始终只有高数、计组、计网、C++和词汇阅读；不读取政治启用日期或考研阶段，也没有学期结束转换。线代、概率、数据结构、操作系统与政治不会因日期自动进入。

**建议：**明确本学期有效期、阶段切换与下学期重点；切换前给可审阅安排，保留渐进负担。

**证据：**源码/既有截图确认；[GentlePlanner.kt:10](F:/学习app/app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt:10)、[Planner.kt:97](F:/学习app/app/src/main/java/cn/yanxu/study/engine/Planner.kt:97)。

### F27 · P2 · 在知识树改了材料来源，新任务仍可能坚持原来的书。

编辑器保存resource，但小步材料生成器硬编码张宇、王道、黄皮书，不读取这个字段。用户以为修改成功，实际卡片与阅读要求没有跟着换。

**建议：**把书籍绑定和章节定位做成受支持的配置，并在保存后展示实际任务预览。

**证据：**源码/既有截图确认；[PlanScreen.kt:115](F:/学习app/app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt:115)、[StudyMaterials.kt:20](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyMaterials.kt:20)。

### F28 · P2 · 完成一个小任务，却必须再走一套较重的登记流程。

独立程度、正确率、题型、无照片原因等分散在长页下方。即使已完成App内小测，也仍要手动使用成绩、填写没有照片的理由并再次提交；正确率还预填80%。

**建议：**给小步任务轻量完成路径，自动带入已有测验和文字证据，详细归档按需展开。

**证据：**源码/既有截图确认；[TaskScreen.kt:63](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt:63)、[Repository.kt:108](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:108)。

### F29 · P1 · 纸书学习和切屏使用资料时，专注计时会直接停掉。

ON_STOP无条件暂停。锁屏看纸书或切到其他学习工具不再计时；反过来App亮在前台又可能一直计时。它衡量的主要是前台停留，不是大学生实际学习。

**建议：**增加纸书/电脑专注模式，在后台持续记录，并在结束时确认实际有效时长。

**证据：**源码/既有截图确认；[Root.kt:83](F:/学习app/app/src/main/java/cn/yanxu/study/ui/Root.kt:83)、[TaskScreen.kt:141](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt:141)。

### F30 · P2 · 首页第一屏看不到第一件要做的事，功能展示盖过学习。

已保存1.5.0截图里，标题、倒计时、统计、大文案卡、一小时管控、日期和课表占完首屏；第一项任务还在下面。多句文案的切换又新增了注意力出口。

**建议：**首屏突出下一小步和开始按钮，统计、文案和完整课表压缩或折叠。

**证据：**源码/既有截图确认；[TodayScreen.kt:52](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt:52)。

### F31 · P2 · 过了午夜，日期选择和后台改动未必及时反映到当前页面。

今日日期只在rememberSaveable初始时取当前日；ViewModel用手动快照，未订阅数据库变更。后台Worker顺延后，持续停留的页面可能仍显示旧任务，直到业务刷新；日期选择还需用户手动切回今天。

**建议：**订阅任务与结算状态，跟随本地日切更新默认今日；保留用户主动选择的历史/未来日期。

**证据：**源码/既有截图确认；[TodayScreen.kt:32](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt:32)、[StudyViewModel.kt:23](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt:23)。

### F32 · P2 · 两套增长规则并排存在，用户不知道哪个设置有效。

常规规则的允许加量、120→300阶段，与小步模式25起步、每日步长和上限同时出现在设置里；小步模式不读取前者。“我关了加量为什么还加”的误解很容易出现。

**建议：**按当前模式只展示有效规则，切换时给出明确的前后目标。

**证据：**源码/既有截图确认；[MeScreen.kt:129](F:/学习app/app/src/main/java/cn/yanxu/study/ui/MeScreen.kt:129)、[Planner.kt:50](F:/学习app/app/src/main/java/cn/yanxu/study/engine/Planner.kt:50)。

### F33 · P2 · “12周内容”仍在展示旧120分钟和预备知识路线。

实际当前25分钟起步、重点高数计组计网，12周参考第一天却仍是预备数学60、C++40、英语20。页面虽写“参考”，两条路线仍会让学生不确定到底照哪套学。

**建议：**以当前配置生成阶段预览；保留旧参考时显著说明它不适用于当前方案。

**证据：**源码/既有截图确认；[PlanScreen.kt:134](F:/学习app/app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt:134)、[PlanScreen.kt:148](F:/学习app/app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt:148)。

### F34 · P2 · 设为休息日或改学习窗口，已有受保护时段可以继续留在里面。

窗口编辑只保存并删除可替换任务，没有对保留的手动/有痕迹任务做冲突清单。未开始但手动挪过的任务也可能保留在新休息日，界面仍会列出学习安排。

**建议：**保存窗口时先列出冲突，保留完成记录，把未执行的冲突任务移到待安排。

**证据：**源码/既有截图确认；[PlanScreen.kt:223](F:/学习app/app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt:223)、[Repository.kt:81](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:81)。

### F35 · P2 · 自动顺延被伪装成“手动调整”，反过来阻挡大学加课。

顺延自动创建的TaskAssignment把manuallyMoved设为true，还写入系统备注。新增大学课程遇到它就被当“手动安排/已有学习”拒绝；即使只是系统摆进去且尚未开始，也要用户逐项挪开。

**建议：**分开自动续学、用户固定和真实学习记录；大学课程优先，未执行的自动任务可重新安置。

**证据：**源码/既有截图确认；[TaskRollover.kt:47](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskRollover.kt:47)、[Repository.kt:211](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:211)。

### F36 · P2 · 学期起点写着“周一”，保存接口却接受周二。

个人课表导入要求周一，档案编辑的saveProfile只检查日期可解析。已复现星期二被保存。周次依据这个日期计算，同一个配置在不同入口的约束不一致。

**建议：**统一学期起点校验，给出具体的日期修正提示。

**证据：**已复现，探针 A19；[Repository.kt:58](F:/学习app/app/src/main/java/cn/yanxu/study/data/Repository.kt:58)、[PersonalTimetable.kt:17](F:/学习app/app/src/main/java/cn/yanxu/study/data/PersonalTimetable.kt:17)。

### F37 · P2 · 自定义知识点也有“做5道题”按钮，但实际上可能没有题。

卡片只要传入回调就显示按钮，题库只覆盖固定150节点；进入空题库时TaskQuizPanel直接return，没有缺题说明或替代入口。自定义知识点和导入计划因此出现假入口。

**建议：**按题库能力显示按钮，明确提示暂缺题目，支持补题后再开启。

**证据：**源码/既有截图确认；[Components.kt:96](F:/学习app/app/src/main/java/cn/yanxu/study/ui/Components.kt:96)、[TaskQuizPanel.kt:26](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt:26)。

### F38 · P2 · 考试记录只能记“今天”，填错后也没有编辑或删除入口。

保存直接使用LocalDate.now，表单没有考试日期；列表只展示信息。昨天考完今天补录会被放错日期，误填的分数也难以修正。

**建议：**支持实际考试日期、编辑和确认删除，保留必要的修改记录。

**证据：**源码/既有截图确认；[ReviewScreen.kt:174](F:/学习app/app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt:174)、[ReviewScreen.kt:152](F:/学习app/app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt:152)。

### F39 · P2 · 导给Codex的进度，漏掉了正在使用的小步计划配置。

exportProgress把versions整个清空，而小步配置和顺延历史恰好存在这里。已复现App内有启用配置，导出的versions长度为0，接手者不知道当前步长、上限和增长起点。

**建议：**导出明确的有效规划配置和必要的顺延摘要，去掉无关撤销历史即可。

**证据：**已复现，探针 A18；[BackupManager.kt:120](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:120)。

### F40 · P2 · “完整备份”没有包含通知偏好和不重复文案历史。

ZIP只导出StudySnapshot与附件，DataStore设置和motivation-history SharedPreferences不在其中。换机/重装后恢复，文案会重新出现，关闭过的狠话顺延也可能回到默认开启。

**建议：**明确备份范围并包含可迁移偏好与已读集合；管控中会话等设备相关状态单独处理。

**证据：**源码/既有截图确认；[BackupManager.kt:24](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:24)、[MotivationLibrary.kt:10](F:/学习app/app/src/main/java/cn/yanxu/study/data/MotivationLibrary.kt:10)、[StudyViewModel.kt:31](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt:31)。

### F41 · P1 · 可以导出超过恢复上限的备份，真正需要恢复时才被拒绝。

导出没有总体积/单条目上限，恢复却要求总解压体积不超过512MB、单条目不超过32MB。照片积累或data.json增长后，自己的导出也可能无法恢复；本项由上下限代码确认，未实际生成超大备份。

**建议：**统一导出与恢复能力，导出前检查并提示，必要时分卷或流式恢复。

**证据：**源码/既有截图确认；[BackupManager.kt:22](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:22)、[BackupManager.kt:55](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:55)。

### F42 · P2 · 多次恢复会持续占空间，没有清理闭环。

恢复前每次保存新的安全ZIP，再把附件复制成新UUID；成功后没有清理旧的孤立附件或旧安全ZIP。界面只显示最近3个安全副本，隐藏更早文件并不等于删除。

**建议：**提供空间统计、安全副本保留策略和受引用检查后的孤立文件清理。

**证据：**源码/既有截图确认；[BackupManager.kt:97](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:97)、[BackupManager.kt:102](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:102)、[MeScreen.kt:85](F:/学习app/app/src/main/java/cn/yanxu/study/ui/MeScreen.kt:85)。

### F43 · P2 · 小测没提交就离开任务，草稿不是真正持久保存。

未提交选择仅存在Composable的rememberSaveable里，没有存数据库。关闭弹窗可继续，但弹出任务导航、重新打开或新的冷启动路径可能回到零题；“关闭后可继续”的边界没有说清。

**建议：**按任务保存测验草稿并支持继续/明确丢弃，不让返回操作静默抹掉作答。

**证据：**源码/既有截图确认；[TaskQuizPanel.kt:31](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt:31)、[TaskQuizzes.kt:7](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt:7)。

### F44 · P2 · 欠任务结算固定午夜，通知与顺延也缺少独立控制。

只能一起开关狠话督学和顺延，不能只静音保留续学；结算固定次日00:05，不能按晚自习结束或个人作息设置。通知权限关闭时仍会顺延，控制语义需要更明确。

**建议：**分别配置结算边界、通知时间/静音与自动续学，不改变用户要求的狠话风格。

**证据：**源码/既有截图确认；[TaskRolloverWorker.kt:33](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskRolloverWorker.kt:33)、[MeScreen.kt:76](F:/学习app/app/src/main/java/cn/yanxu/study/ui/MeScreen.kt:76)。

### F45 · P2 · 应用新计划前，显示的“将替换几项”也可能不准确。

确认弹窗计数漏了测验、手动时段、来源等保护条件，实际执行又使用另一套SQL。用户批准的是一个数量，数据库真正替换的是另一个集合。

**建议：**预览直接携带具体替换ID及依据，提交时重新核对并展示差异。

**证据：**源码/既有截图确认；[MeScreen.kt:107](F:/学习app/app/src/main/java/cn/yanxu/study/ui/MeScreen.kt:107)、[BackupManager.kt:158](F:/学习app/app/src/main/java/cn/yanxu/study/data/BackupManager.kt:158)。

### F46 · P3 · 五分钟任务已上线，编辑器还写“15–60分钟”。

默认任务5分钟，Repository也接受5–60分钟，调整页面标签却仍提示15–60。用户可能以为必须把小任务扩大才能保存。

**建议：**统一可见范围和实际校验，测试覆盖默认值进入编辑器的场景。

**证据：**源码/既有截图确认；[TaskScreen.kt:259](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt:259)。

### F47 · P2 · 可编辑的标题、备注和来源，竟然承担系统标识功能。

是否顺延靠备注开头“[顺延自 ”判断；是否显示书本任务靠来源“书籍：”；本地讲解选择靠标题“小步N”正则。用户只是改标题、清理备注、填题号，就可能失去对应展示或换到另一份资料。

**建议：**把任务类型、续学关系、书籍和微步骤存成结构化字段，用户文本只用于显示。

**证据：**源码/既有截图确认；[TaskRollover.kt:15](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskRollover.kt:15)、[TaskScreen.kt:101](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt:101)、[LocalMaterialPanel.kt:21](F:/学习app/app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt:21)。

### F48 · P3 · 输入错误没有指出哪里错，可能直接弹英文异常。

数值转换、日期解析和多处require没有具体中文错误；统一捕获直接展示e.message。手机上把分钟留空或输入错误格式，可能得到For input string或Failed requirement，而非对应字段提示。

**建议：**逐字段校验，使用数字键盘/日期选择器，保留输入并把错误标到具体位置。

**证据：**源码/既有截图确认；[StudyViewModel.kt:44](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt:44)、[StudyProgramEditor.kt:30](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyProgramEditor.kt:30)。

### F49 · P2 · 额外预习未来任务，低分却会扣住今天的增长资格。

增长规则抓取当天全部小测，没有限定属于当天安排。已复现：当天安排已完成，明天目标本可27；额外尝试10天后的任务得低分，明天目标反而降为25。问题不是禁止预习，而是把额外预习误当成当天安排未达标。

**建议：**把当日计划表现、额外练习和复习质量分开，明确哪些事件决定增长。

**证据：**已复现，探针 A13；[StudyProgram.kt:15](F:/学习app/app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt:15)、[TaskQuizzes.kt:13](F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt:13)。

### F50 · P2 · 计网资料虽内置59个点，其中两个没有正常任务入口能打开。

穷举全部计网节点的本地资料映射，只覆盖57个点。已复现：1.2网络准则/链路/拓扑/分类、1.5物理地址/逻辑地址/端口/套接字不在任何映射中，且没有独立资料库入口。内置数量不能代表可访问覆盖。

**建议：**补齐映射与资料总目录，测试所有资料点的可达性，不只测试每个任务返回非空。

**证据：**已复现，探针 A20；[LocalStudyLibrary.kt:11](F:/学习app/app/src/main/java/cn/yanxu/study/engine/LocalStudyLibrary.kt:11)、[LocalMaterialPanel.kt:19](F:/学习app/app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt:19)。

## 待验证风险：不计入50项确认问题

- **R01 · 计时跨午夜可能整段记到新的一天。** saveSession以保存时的LocalDate.now作为日期，同一timerId持续覆盖累计秒数；没有按午夜切分。需虚拟时钟或真跨夜验证，不能把全部累计量算成当天新增。 依据：[StudyViewModel.kt:77](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt:77)。

- **R02 · 午夜后台顺延与前台计时/编辑可能互相覆盖。** Worker和ViewModel不共用操作互斥；顺延先改任务，startTimer与moveTask等仍可能拿旧task.copy写回。需要并发压力测试验证是否覆盖日期、备注或状态。 依据：[StudyViewModel.kt:74](F:/学习app/app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt:74)。

- **R03 · 超高分辨率课表原图预览可能卡顿或内存不足。** 课表图片按压缩字节限制16MB但不限制像素，EvidenceViewer在界面线程直接完整decodeFile，没有采样。需用真实长截图、低内存设备验证。 依据：[TaskScreen.kt:236](F:/学习app/app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt:236)。

- **R04 · 文案读写失败可能变成崩溃，而非可恢复提示。** 文案库commit失败会check抛异常；MotivationPanel的LaunchedEffect与点击协程没有错误兜底，只有finally重置。需存储故障注入验证异常处理。 依据：[MotivationPanel.kt:30](F:/学习app/app/src/main/java/cn/yanxu/study/ui/MotivationPanel.kt:30)。

## 这些有意设计不应被误报为缺陷

- 每任务5题、可多选、狠话风格和一小时手机管控来自用户要求。应修正时间预算与交互，不擅自删掉这些功能。
- 王道/张宇/黄皮书未确认具体纸书版次，因此不填猜测页码是正确做法；真正缺的是版本绑定与学习位置记录。
- QQ、微信及必要系统界面放行是既定要求，不把这些放行本身算绕过漏洞。
- 文案有限且不重复，耗尽后停止切换符合要求。可以补充新句，但不应偷偷重放旧句。
- 系统后台调度可能延后，不能把普通WorkManager承诺成精准闹钟；OPPO真机和Android16后台行为本轮未验证。

## 修复顺序

1. 先统一计划预览/执行、课程缓冲与保护规则，解决冲突和60分钟积压卡死。
2. 把“执行完”“学会”“需要复习”“延期”拆开；保留历史事件，停止把预览自动变成欠债。
3. 修复复习闭环、英语推进和本学期之后的科目转换，记录真实书本位置与学习单元。
4. 再压缩完成流程、修正计时与首屏信息层级，最后处理输入、提示和样式一致性。

## 复现与审查边界

独立探针分批执行：首批15项、追加4项，再增强A13并补测A20，共20个不同场景。记录在dist/validation/audit-2026-10-17。测试使用专用yanxu-test模拟器、独立内存数据库，不清空个人学习数据库。原APK未重打包或替换。

复现：运行 `python tools/audit_student_app.py`。该脚本临时编译审查探针，断言当前缺陷的观察值，运行后移除临时测试源；完整源码、原始输出和结构化观察保留在审查目录。修复App后，这些探针预期会变化，不能作为常规“正确行为”测试使用。

20项观察见 [observations.json](../dist/validation/audit-2026-10-17/observations.json)，具体源码位置链接在各问题下。大图内存、计时跨午夜、并发覆盖和存储故障需进一步专门验证。
