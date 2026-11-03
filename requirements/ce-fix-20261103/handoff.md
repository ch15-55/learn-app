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
