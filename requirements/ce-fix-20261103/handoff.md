# ce-fix-20261103 进行中交接（未交付）

本轮直接执行动态补测与必要修复，不以旧报告替代本轮结果。最终report/findings/coverage/evidence-index在完成本机可执行工作后生成；此文件仅记录进度。

- 当前分支task/ce-fix-20261103，由原共享HEAD fc62a851创建；保留全部原线未提交改动，不代提交。
- 已读原报告78项及32项未执行清单、findings/handoff和验收归属；在飞原聊天为idle。旧5795/5797设备与常驻进程不使用、不停止。
- 新建本轮独占AVD yanxu-ce-fix-20261103-api33/api36，私有ADB端口5041；API33 emulator-5870已启动，API36预留5872串行启动。
- API33是全新Google APIs x86_64模拟器，设置Asia/Shanghai与2026-11-03 08:05模拟时钟；不作为自然到点通知证据。
- 正常重建前将旧可变APK/测试APK/JUnit XML/lint XML共117/117份在本轮build/root/previous-mutable-evidence.zip保留，逐项SHA索引同行；没有覆盖原round4、acceptance或报告目录。普通app/build将重新生成，不将重跑结果继承为旧候选。
- 备份/排程/配卷新测试分别由A/B/C提供，唯一本轮三个新测试文件参与C0构建。临时验证器已分别自测；主执行器自测7/7，包含正例/故意失败/缺结果/无终态/输入漂移。
- C0输入475/475，遗漏0，摘要430afb79bdcab19910216876d5eac6df5683ff1a5a213fa90906c35956b07589，基线fc62a851 + 冻结工作树差异；构建--rerun-tasks在正常app/build运行。当前还没有本轮App通过结论。
- 历史CE-H01原逐次异常在本次限定检索acceptance JSON/v06文本中未找到，现有v06-backup-near.txt仍只证30失败；不重建历史OOM原因。

已知归属限制：BackupManager/LiveSchedule与原Round3测试由acceptance ownership明确登记；ScheduleAwareReminderWorker既有去重差异未在该表补行。本线不修改/提交该差异，只将其实际字节作为既有外部输入冻结，不能称已接管其归属。当前候选是可复核的工作树输入集，不是仅checkout某个提交即可还原的纯Git候选。

阶段更新：C0构建失败（新测试BuildConfig引用错误，工具错误），日志保留；仅新测试改PackageInfo后C0b构建76/76任务实际执行成功、475输入未漂移。C0b生产APK SHA256 `5f6c053254a77ffb5007c4331384dbfa3a64a78866baebfdab16cba2380473bd`；测试APK `e8ee4133389e833a875a737036eeda8f9e8944219ac8ebf1cbad73cc759b5011`，均已装入API33专用机并核对装机SHA（生产与测试包）。

C0b实际新增：备份smoke正式1/1、235条完整身份及全部附件读回，坏ZIP/缺项/同长篡改3反例拒绝；外部从gzip/实际附件字节复算一致。排程生产3/3，32+31+3阶段原始对象外部复算一致。生产配卷仪器3项2通过1失败：冻结42任务逐ID36有卷6 no_paper，外部checker42/42读取并明确失败6；不降低strict断言。

初次adb pull中文路径工具失败，保留错误；改用专用设备exec-out tar、主机安全解包后内部143/143、外部3/3文件取回。未以工具失败判App故障；正式外部复算通过才采用备份/排程结论。主执行器新增安全tar正/反/缺项自测，当前10/10。

在飞：B编写当前日后续词汇+合法已学词表的生产反例；主代理准备C0c（只加测试）复核该机制后再决定最小修复。UI草稿已审阅纠正“恢复条件原本成立”假通过问题，后续纳入新测试包。此时没有设备测试或性能采集在飞。接手禁止把本进度当最终交付；按候选新编号冻结再运行，不把C0b结果套给后续APK。

C0c新UI工具因不存在Espresso依赖编译失败（未改生产依赖，改用已有系统BACK动作）；C0d构建76任务成功，477输入不变，两包已签名并装机核摘要。生产APK `41b080f613ca18413f55856e9926d5636c56f654b88ba7fb3daa48bd4bb63dfc`、测试APK `548be9679b1ea1b044c0d0d6bfcd320bc5e3ed26de5c3b619ce30c04754d0a2d`；两包冻结ZIP已保存。构建后实际补采完整输入清单，注明采集时点，不伪称旧构建进程内已有after清单。

C0d/API33新增实际失败：VC01当前2026-11-03后续词义任务，记录5对合成已学词后生产binder仍0题；VC02首步静态binding完全未变，但仅录入词表/语境句（book/edition/section未变）后view stale/no_paper，0题。这是两个已证生产规则问题，不是将fresh无词/未来无卷机械转绿。原JSON、Room和instrument保留在本轮C0d/api33/pull-01。新边界记录CE-F02（概念卷因无关词表失效）。

首轮真实UI已实际填写5页引导并生成计划、profile落库；随后系统通知授权框遮住Compose，工具立即报No compose hierarchies。原截图已人工读取确认是正常系统授权框，不计App缺陷；将在工具中操作真实“Allow/允许”并等待App层，不新增依赖、不用数据层调用冒充UI。

修复阶段：仅TaskQuizzes.kt增加显式当前日词义后续步识别，并使严格首步概念卷范围身份排除无关词表/语境句；旧身份只在当前完整范围哈希可核实且合法5题/单元一致时兼容，不猜测失去的书目或旧词表。新增13条纯规则测试；第一次窄回归42项中1项新夹具遗漏coversCurrent，保留原失败后纠正夹具，第二次42/42通过。必要全量JVM从原始XML独立读115类938用例，失败/错误/跳过0；lint 59 Warning+2 Hint、0 Error。旧audit-table两文件摘要前后相同，证据重定向只改输出路径不改断言。最终测试源码增补实际系统授权、基于计时taskId选任务、小屏字号/键盘取消旅程；即将冻结C1，仍未交付。

C1：478输入冻结c2c32042…，76/76任务--rerun-tasks成功；生产APK7b907e6fb2f1b9a1f9ac6f0104cba49063e534ac2aecd2a660b130928cc26381（20843525B），测试APK6621978b22a9ef4bf5184ed92dade2c0dc8a06ec5a058851a068ad5708533cb5（2175510B），API33均装机摘要匹配。连续词汇2/2、排程3/3（外部66/66阶段）、配卷3项2过1失败（fresh42仍36/42，严格checker退出1）。备份正式30/30及预热3/3，235完整身份、4引用/3份独立附件逐字节和3坏包拒绝均由外部原始复算，遗漏0；正式export p50/p95 1126/2828ms、restore2142/6050ms，不含全身份工具段。日志/全部raw见C1/api33/pull-01。C1排程默认settings为空、顺延策略默认开启，与C0b备份seed关闭策略不同，不作两者性能比较。

C1 UI首轮真实建档/保存计划后，工具focus-task-title在合并树读不到而未合并树存在；原始60文件已独立取回，截图人工查看正常首页，判工具定位错误，不计App缺陷。C1未执行的其余14方法保留为未执行，不转绿。另4题旧binding边界缺before原始对象，外部复算按执行错误，正在仅补工具取证。主代理新pull_ui初版异常类型/模块常量引用两次工具报错，未传数据/未产生App结论；修正后正/反/缺项自测3/3、实际取回60/60，原对话错误无本地stderr原档，不伪造旧日志。

C2仅修改3份自有Android测试：unmerged标题定位、4题Room实际before对象、词汇6范围的显式日期/任务参数；生产/构建配置禁止变化。build_test_candidate.py自测4/4，比较C1所有输入，只有声明的3测试允许变化；只构建assembleReleaseAndroidTest --rerun-tasks，前后必须保持C1生产APK精确SHA。C1备份与排程结果保留其原test APK身份，不重贴C2标签。C2新增32方法执行计划已事前登记，含两个API逐#1..#6的独立日期/合成已学词fixture；这是模拟规则验证，不是真连续学习，不把单批词表当多日已学。C2 UI使用新档案C2-JOURNEY-33，正常屏建档后小屏/1.4字号/离线完成其余旅程，普通进程死亡另留HOME/am kill/PID。尚未交付。

截至2026-11-04 07:20仍进行中（未交付）：C2测试诊断字符串缺${...}导致编译失败39任务，原日志保留；只改测试字符串后C2b46/46测试APK重建成功，生产APK保持C1精确字节。C2b默认2/2、9边界/严格42及六范围实测；首轮UI在重做反馈等待超时，原始Room已存80/100，工具全局滚动会触及Dialog背后LazyColumn，C2c只把查询/滚动限定活跃Dialog并等待实际重做保存。C2c重做反馈/独立复测已通过，但确认完成60s超时：合法0题/书签、无completion、无fault，未证点击到达按钮，不能据此计App缺陷。C2d只加强指针边界稳定500ms、单行书签通过真实IME Done后记录原生键盘隐藏再单击确认；没有改生产代码或旧断言。

最终C2d输入478/478、遗漏0，摘要85e7562ceaa0286fc22fa8728d24c2e7d16446340a478b6b6ea7456b93e867cb；测试APK SHA dde0f3e91d97e7c33bb7ad795e32599e24f09381494548fc77f3b98d9fb304bb。生产APK仍C1 7b907e6fb2f1b9a1f9ac6f0104cba49063e534ac2aecd2a660b130928cc26381；所有test-only构建均比较完整输入，仅3份自有Android测试可变化，并核生产APK前后不变。C2d46/46 --rerun-tasks成功，生产/测试包已分别装机核SHA。

为不混用不同测试APK，最终两个API都用C2d同一对APK重跑核心及各3预热+30正式备份；原C1 30成功不重贴最终身份，所有旧失败/成功保留。API33最终9方法8过1失败（fresh42仍36可用/6 vocab_waiting，严格退出1），默认配卷7独立检查通过、六范围6/6各5题、排程3/3和66/66阶段、9边界均外部读取实际raw复算。正式备份30/30与预热3/3，每次230行DB+偏好+4附件引用=235稳定身份、3份独立文件逐字节一致；33 ZIP的198条entry/165个manifest SHA、3坏包输入及before/after235身份均外部独立核对。最终API33 export p50/p95 559/617ms、restore1039/1167ms；全链含工具7004/7616ms；Java采样最大196588040B/PSS247662KB，native正式均报告0属指标限制，不称真实零分配或OOM。API36还未执行。

主机睡眠事件在00:42/00:54/03:54，之前C1备份13–24分钟系列已结束；没有把睡眠当自然跨日/性能结果。06:38启用仅本轮的ES_SYSTEM_REQUIRED临时请求，PID见build/root/keep-awake.pid（初始29108），不改电源计划，结束需写keep-awake.stop并确认清除。C2c安装前实际时区UTC原因未证；所有新系列显式auto_time=0/auto_time_zone=0、Asia/Shanghai及受控11-03，原快照不改写；C1备份native前后和Java均实际Asia/Shanghai。原验收聊天07:00 readonly wait复核notLoaded/latestTurn completed，无接管其差异/设备。

最终C2d UI（同C2d-JOURNEY-33）：真实建档、计划、首项计时和2题草稿已通过；普通进程死亡19024→消失→19149（HOME/am kill，stopped=false，无force-stop）后，首测80、用户订正、错题重做100、独立复测100、确认完成/报告已全部通过。Done控制成功只证明该实际路径可保存，不倒推旧超时的IME吞点击根因。纸卷开始/8+7+9分与暂停已通过，ui_remaining.py正在依次普通进程死亡→交卷24/30→资料SAF备份恢复→小屏键盘取消；失败即停并保留现场。实际环境360x640逻辑屏、字体1.4、离线，非真人理解/长期收益。

补充14个既有测试（本机零外部费用、假模型/数据层/PDF/隐私）已parent预登记supplement-execution-plan.json，源码7文件与C2d冻结一致，Guard另由子分析确认；必须在UI原始证据冻结后按组执行，清主库的仅此独占合成AVD，ParallelPdf最后。长题PDF/假密钥ZIP在cache，默认files/external取回会漏，必须另取实际文件。不得凭方法名写真实服务/实际重启/完整隐私通过；部分旧测试无业务原值落盘，报告注明只有设备断言、host可复算执行协议。

全库结构审计当前3JSON+WeekendCourses.kt：4/4输入、514/514卷、4070/4070题，0结构失败/错误/遗漏；工具早期optional字段误判保留，修正依据生产契约，自测9/9。9/9实际源assets=冻结输入=生产APKentry；注册表源码单列。通用备用库math-050（矩阵与逆矩阵）的FIFO题与cs-114相同是已证资产范围矛盾；当前生产未找到创建该通用题绑定入口，历史绑定/恢复可达性未验，暂为范围风险，不算已复现教学缺陷，不改题库。教材分层审题仍0，不由结构通过推出全库正确。

在飞归属：API33 emulator-5870/privateADB5041、本轮ui_remaining.py及临时防睡眠助手；API36 yanxu-ce-fix-20261103-api36/5872仍未启动。A/B仅host原始复算，不构建设备；C未再执行。所有普通构建已结束，Source/测试输入继续冻结；原线三生产文件和Round3/4个Acceptance测试保持原样未代提交。接手先看C2d/api33/ui-remaining-sequence.json与api33-ui-remaining.log实际终态；未到终态不能标完成。之后完成14补测、API36同包独立系列、最终lint/计数/正式文档/Git核SHA。所有旧计划和C0/C2工具编译失败、UI工具失败均保留，不填造跳过结果。
