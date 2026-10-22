# 下一轮实施：修复日常链路的R1–R3边界，不扩功能

继续日常修复线，实际修改、补反例并交付。本轮范围仅为恢复预览所有权、计时切换失败、异步重排异常，以及D01–D03相关回归。排程均衡、题目重写/资产生成和PDF仍归现有负责人，不另起同一批文件的写入者。

## 0. 基线与边界

先读AGENTS.md、AGENT_EXECUTION.md、VERSIONING.md、GIT_WORKFLOW.md及：

- requirements/daily-use-20261022/handoff.md
- requirements/comprehensive-review-20261022/daily-use-7289dcc-independent-review.md
- requirements/comprehensive-review-20261022/release-evidence-review-2.0.19.md

日常线为task/daily-use-20261022，已交付提交d7e411b127f75d523d34796daa2723dee3861a97，代码7289dccfcb4be5bed99049d9acd0340ca8d559a4。开工核对最新实际状态；沿用该线唯一负责人及其所有权表，不建立第二个并发修改同文件的日常线。

已发行基线仍以磁盘核验为准：目前2.0.19/code62、APK SHA-256 ab14147ab5cc17fedadc6380d9700b3dcee83d89c139d2d2322d2b4342e7f0b7，它不含7289dcc的日常修复。R1–R3来自独立源码复核，尚未设备复现；先建立可控反例，证实或推翻，再做最小修复。不能把源码风险直接汇报成三项真机故障，也不能因没有设备就宣称不存在。

保留D01完成先落盘、对话框先结束、重排稍后执行；保留D02合法手工/已有学习证据任务的日类型例外；保留D03预览不等待启动重排的操作锁。不能恢复原来的长时间“保存中…”来解决并发。

## R1：恢复预览和恢复执行必须有明确所有权

现状线索：StudyViewModel.previewBackup每次独立launch，先发后到可覆盖新选择；替换时discard(previous)。MeScreen的恢复确认框dismiss直接discardRestorePreview，restoreRunning只限制重复确认，没有保护取消/返回，且它只是页面remember。BackupManager.restore仍在读取preview.staging。

要求：

1. 使用现有ViewModel状态承载明确的预览/恢复阶段、请求代次和preview身份，避免复制两套状态。最新选择生效；迟到结果只能清理自己的stage，不取代后来选择、不重开用户已取消的确认框。
2. 确认时原子领取选定preview，恢复期间其他请求不能删除这个stage；退出或替换只处理自己拥有且尚未执行的预览。不要仅用“同一路径”代替完整的请求身份。
3. 若没有安全中途取消能力，恢复期间取消按钮/系统返回须给真实状态并阻止破坏性discard，不假装取消成功。完成/失败后正常恢复操作能力。
4. 恢复中旋转/页面重建仍保持同一执行身份与互斥状态，不能remember重置后又启动第二次restore。读取/解压取消时清理未被领取的stage，不能留下永久restore-*缓存。
5. IO/数据库失败仍保留原学习档案与附件，失败后能重新选择并恢复；不要绕过已有ZIP校验、安全副本、回滚和stage释放逻辑。

至少四组确定性反例：A大包先选、B小包后选且A迟到；已取消请求迟到返回；A恢复中取消/系统返回与另一次预览完成；恢复中旋转/重建后再次确认。用可控屏障/延迟保证交错顺序，不靠随机sleep。检查实际选中身份、恢复次数、stage生命周期和恢复后内容，不只看对话框标题。

## R2：新任务校验失败，旧计时必须继续真实运行

现状线索：StudyTimerService.onStartCommand先取消旧ticker、flush，再校验新任务；校验失败虽保留旧prefs，却无条件stopSelf，onDestroy取消scope。UI的timerTask可能仍是A，而startTimer(A)因同ID直接return。

要求：旧任务A有效且正在计时，切换到无效/已完成/已删除/已延期B失败时，A的服务、ticker、通知、会话ID与实际持久化继续一致运行，并给准确反馈；不能只保留prefs就声称旧计时没受影响。仅在确无有效旧会话、旧任务确已结束或用户主动暂停时停止。

校验和切换顺序要防新旧请求互相清状态；保持唯一会话、跨午夜分片、重启恢复和落盘失败重试原契约，不重复计时、不补记停服期间的虚假时长、不清掉已学记录。

至少三组验证：A运行→无效B→A经过至少两个实际持久化周期仍增长且会话不变；A→合法B只切换一次且A时长准确落盘；无旧会话→无效B不留下假计时/假通知。另测暂停后重进A正常，不以prefs.task或页面秒数单一断言代替LearningSession读回。

## R3：异步重排的错误处理也必须能够失败

现状线索：refreshScheduleAfterSave仅runCatching包住repo.plan；失败后putRecord(schedule-retry)、成功后snapshot及小组件刷新没有整体异常边界。存储异常可能同时让重排和重试标记写入失败。

要求：对异步收尾提供完整的非取消异常边界；完成记录已经提交时，后续重排、标记、快照或widget失败都不能引发未处理异常、撤回完成或让用户重复提交。重试标记和错误日志写入做best-effort，二次失败不继续抛回未处理launch；提示真实说明“学习已保存、排程尚未更新”。无法持久化重试依据时不能保证后台一定会补排。

保留CancellationException正常传播，不能用catch Throwable把取消变成成功；取消后重开仍读到已提交完成，后续调度按实际状态恢复。不要将完成和全部重排重新绑回一个锁内长操作。

至少三组验证：plan失败但重试标记成功；plan与标记写入同时失败；成功完成后取消后台重排并重新进入。按影响再覆盖snapshot/widget失败。核对完成/成绩/书签恰好一次、无未处理异常、对话框结束、恢复后重试幂等。

## 验证与交付

先跑新增有意义的窄范围测试及ScheduleR217JunitTest；保留NavigationTest、BookEntryDeviceTest、RestoreFailureUiDeviceTest的真实入口/身份/落盘断言，不删、不跳、不只改标题断言、不以延长超时凑绿。

需要注入失败/交错时优先使用已有测试接口；如需新的可测试边界应小而正式，不能把测试后门、任意文件删除或“临时先顶上”代码带入release。

有可冻结候选后，用同一个release APK跑原D01–D03与新边界，批前批后核base.apk哈希。选择包含真实可解码附件的合成备份，测试只在声明归属的独占模拟器执行，不清他人/用户设备、不接管其他AVD。

共享工作区仍混有其他线改动而不能构建准确候选时，交付代码、窄测试和精确handoff，明确“无新正式包，设备待验”，不反复空等、不混入别人未提交源码、不拿2.0.19旧包证明新修复。中心候选具备后由唯一负责人补release验收，不并发抢占版本或发行。

现有门禁题库变更标志已在日常线修过，本轮不要另写第二个补丁。说明历史2.0.19清单冲突与新候选声明，按实际资产差异填写，不通过改provenance伪造一致。可用本线独立检查器复算证据，但它不替代设备运行。

最终交付：R1–R3逐项写“反例/根因或不成立依据/实际改动/原始检查/未跑”；写清读了多少、应覆盖多少、遗漏多少，并区分模拟交错、实际设备与真实服务。更新requirements/daily-use-20261022/ownership.md和handoff.md，保留原始失败与推翻记录，不宣告全部环境通过或8.5达标。本轮不读取Key、不调用付费模型、不扩功能、不重审全部题目。

## 强制目录、版本、执行与Git条款

仓库https://github.com/ch15-55/learn-app，origin。只能在F:\学习app直接操作，其他机器用用户指定实际目录。禁止复制项目或文件到其他本地目录，禁止额外clone/镜像/临时工作副本/Git worktree/构建副本；源码留原位，构建缓存、探针和临时产物只放仓库内正常build/，不外迁buildRoot或移走他人文件。

遵守AGENT_EXECUTION.md：一条线一个task/<slug>分支，只有中心合并线推main，子Agent由父会话统一提交；本轮沿用日常线归属，开工前核对并更新requirements/<批次>/ownership.md，不抢改其他线文件或切换共享检出。用户喊停先停在飞Agent再checkpoint。新/大改工具先正反样本自测，输出覆盖数；报错先定位，不绕过。“已通过”须外部可复算，不接受台账自述替代证据；临时补丁不进主干/发行，交接落handoff.md。

遵守VERSIONING.md：开工核对真实最大版本，当前正式基线2.0.19/code62，下一候选2.0.20/code63仅由中心确认尚未占用后统一使用。常规只增第三位，第一/第二位只有用户明确要求才变；versionCode连续递增不重置。纯文档、同批重试、不发新包的分支修复不自行反复升版；历史证据保持历史版本，清单只对应真实APK。

遵守GIT_WORKFLOW.md：修改前检查目录、分支、origin、status、暂存区和最新提交，确认归属后对相关已有改动checkpoint；保留他人文件与暂存区，不git add .、不reset/clean/强推、不删除锁。按明确路径分批提交，检查实际暂存差异并运行python tools/git_backup_check.py。遵守.gitignore，不上传密钥、私人学习数据、缓存、APK及助手状态。完成推送对应分支并git ls-remote核对SHA；报告分支、提交SHA、推送结果、实际检查。失败保留本地提交并明确尚未推送，不把任务分支备份写成已合main/已发布。
