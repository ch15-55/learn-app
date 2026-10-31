# 已测快照交接：2e60567，候选未发布

根会话 `01a18fd1-cc35-79f2-aa91-7dc5b746dc65`；原目录 `F:\学习app`，分支 `task/reliability-20261031`，origin `https://github.com/ch15-55/learn-app.git`。基线 `ccb0f77ae8eed21e4ace4ec10dfa85e6beb2d215`。相关原有改动为空，未制造空 checkpoint；后续红例、补修和已测源码均已分批备份。仅父会话操作 Git、Gradle、模拟器；三个获准子 AI 现已完成，无在飞任务。

## 交付边界及工作树保护

用户最终决定：**“保留未归属改动，仅交付已测提交 2e60567”**。产品及最终设备测试源码均为 `2e60567c5b4990ec8d3c6c80f6aff5bf38d266a3`。本次收口只提交文档和公开合成结果，Git 中 App 源码与该提交一致；不重建、不合入后来写入。

冻结后发现 `BackupLimits.kt`、`BackupAttachments.kt`、随后 `BackupManager.kt` 的未归属修改，另有未跟踪 `BackupSafetyPolicy.kt`、本目录 `backup-protocol.md`。均保留原样、未暂存、未纳入候选；其他原有未归属文件同样保留。冻结清单 219 个输入中当前逐字相符 216 个，3 个已变化；未跟踪新文件不在原清单内。此数字是本次报告生成时的观察，不代表其他写入已停止。

默认复算器因当前源码漂移拒绝通过，此门禁保留。按用户选择，显式快照模式从 Git `2e60567` 逐一读取原始源码，与构建前冻结哈希核对，允许 Git LF/CRLF 转换；219/219、遗漏0，APK 9/9 资产逐字一致，并验证实际包、装机摘要、原 XML 和 runner 日志。它证明已测快照，不给当前工作树授予通过状态。未归属协议内的“100份PDF内部总量”、空间预检、内部标记、.part 与特殊回滚保留契约不属于此交付，不能引用为已实现。

## 本轮修改及改前反例

| 范围 | 已复现及处理 | 改前→最终 JVM 方法数 |
|---|---|---|
| A 计时 | 现有纯逻辑未复现缺陷；生产 TimerSwitch 不改，补跨午夜重复 flush 账本组合 | TimerSwitch 6/6→6/6，关联 SessionClock 6/6→6/6 |
| B 提醒 | 默认忽略学校课仍保留个人挡期；完整扫描同日课程链；14天无窗口明确 unavailable、未来复查、无伪成功文案 | 5过3失败→8/8通过 |
| C 搜索 | 原文坐标避免 Unicode 小写扩展越界；混合页标记按最近位置、排除0；实际单页 pdfId+page 优先于正文印刷页 | 初筛7过4失败/11；补优先级前11过1失败/12→12/12通过 |
| D1 容量 | 当前附件总和超过外部512MiB会阻断恢复前安全副本；仅规范私有安全档采用有限内部总量，外部保持512MiB | BackupLimits 3/3→5/5；新增2例，不回改改前分母 |
| D2 失败/取消 | 新安全档在事务失败或晚期取消时残留；唯一命名、只清本轮未提交档，原档保留 | BackupSafetyRules 2过1失败/3→3/3 |
| D3 描述损坏 | 校验清单合法时坏PDF描述被静默当无附件；备份边界严格解析及重写 | BackupAttachments 1过1失败/2→2/2 |

ReminderPlan.available 为默认值字段，不改持久化格式；小时、22:30–07:00 静默和15分钟课程缓冲保持。搜索来源身份、去重、limit 与无可靠页码时未知语义保持。历史成绩、题库和数据库格式未因本轮三线修改改变。

| 检查 | 已读/期望/遗漏 | 通过/失败/跳过 |
|---|---|---|
| 改前7类 JVM（新增主要红例） | 39/39/0，7/7类 | 30/9/0 |
| 中间7类 JVM | 41/41/0，7/7类 | 41/0/0 |
| C 补充优先级改前 | 12/12/0 | 11/1/0 |
| 最终7类 JVM | 42/42/0，7/7类 | 42/0/0 |
| 最终全量 JVM | 819/819/0，编译注解测试类107/107 | 819/0/0 |
| 改前 API33 四个定向备份回归 | 4/4/0 | 0/4/0，均为预期红例 |
| 最终 API33 | 27/27/0 | 27/0/0 |
| 最终 API36 / Android16 | 19/19/0 | 19/0/0 |

lintDebug：0错误、50警告、2提示，警告未清零。最终42与改前39不同，来自新增2条私有容量规则和1条真实来源页优先级，不混淆分母。819相比上一轮804多15个方法，不把旧804次执行计入本轮。子 AI 只复核自身 XML，未冒充自行执行 Gradle 或全量检查。

## 备份规则及设备实证

已测规则：JSON单项32MiB；附件单项200MiB；外部未压缩总量512MiB；19999附件/20002条目；PDF最多100份、3000页。私有安全档上限为 `19999 × 200MiB + 4 × 32MiB` 的有限推导值，不宣称实测多TB。摘要流式读取，完整附件、引用校验、只读预览、恢复前副本和Room事务保留。

两个API均实际跑完以下7个 LargePdfBackupDeviceTest 方法，并另外跑7个既有备份回归。夹具串行生成，经 PdfRenderer 实开渲染；每API夹具正反控制14/14（正7、拒绝坏例7）。

- 32MiB−1、32MiB、32MiB+1、200MiB−1、200MiB五份PDF分别走导入→导出→只读预览→恢复，核对原/恢复SHA、页数、资料引用和学习身份，每份9/9检查；200MiB+1导入拒绝。原始逐份SHA及ID在 validation.json 和 large-pdf-results.json。
- 当前3份PDF字节数188743681、188743682、188743683，共566231046字节；每份1页。外部完整导出仍因512MiB失败且原目标保留；恢复小档时完整生成私有安全档，再实际从该安全档恢复原档。原→安全ZIP→恢复3阶段×3文件，摘要记录9/9、相同ID/字节/SHA/页数一致，学习身份读回1/1。该安全ZIP复制为外部档后仍被512MiB规则拒绝。
- 三次故意事务失败均读回 records/preferences、保留原档SHA与集合、无新安全档残留。取消覆盖 import/export/preview/restore 四阶段；restore 等到安全副本完成且新PDF复制已开始再取消，确认本轮安全档及暂存回收、原库原档不变。
- 损坏ZIP、摘要不符、缺附件、非法路径、元数据/附件/总量超限等反例保留。D3额外四种描述 `{broken`、`null`、`{}`、`[null]` 均在校验清单有效时拒绝预览，4/4，原库不变、暂存0。空引导前状态的私有安全档恢复也实跑。

本轮未注入磁盘ENOSPC或偏好回滚本身失败，不能由事务失败/取消结果扩大推断这些分支。

## 模拟器、升级、页面

本轮专用 AVD：`yanxu-parallel-core-20261031-api33`（5794/5795）及 `yanxu-parallel-core-20261031-api36`（5796/5797）；x86_64、Pixel5、2核/2048MiB/6G、SwiftShader、无快照、无音频、headless。使用私有ADB5039，不重启共享5037。屏幕480×900/160dpi，横屏900×480，动画0；数据和Wi-Fi关闭。ownedAvd 与安装摘要门禁均执行；两台已按归属关闭，私有ADB已停，quiescence.json 2/2、剩余本轮模拟器/测试/子任务0。

API33最终27次方法执行：大备份7、既有备份7、正常备份页面2、1.6字号竖屏2、1.6横屏2、PDF阅读3、升级读回2、真实进程终止读回2。API36最终19次：大备份7、既有备份7、正常备份页面2、PDF阅读3。重复方法在不同字号或状态下按执行次数计，不冒称27个不同方法。API36未补大字号/横屏。

API33准备阶段在专用合成环境安装旧正式2.0.31/74，播种两例；该准备阶段重装不冒充覆盖升级。升级段仅 `adb install -r` 至2.0.32/75，无卸载/清库；firstInstallTime前后均为设备记录 `2026-10-31 07:04:35`。任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩和缺草稿反例7/7；附件身份/字节/SHA/页数4/4。升级后与进程重启后均逐项读回。应用PID7114→force-stop后确认无进程→重启PID7187，随后独立测试进程读回，未用Activity重建代替；冷启动375/332ms仅是本次日志，不是性能样本。

API33保存9张、API36保存3张最终截图；应用必需截图6/6与2/2，共8/8，另4张系统导出选择器。已人工复看两张联系表和API33大字号横屏恢复确认原图：本次备份页文字、确认/取消按钮可见，无覆盖。文件在 device33/、device36/ 的 rel-*.png 及 ui33-sheet.jpg、ui36-sheet.jpg。未借备份页面验证计时服务、通知系统、搜索点击跳页、图片选择/AI流程或IME/TalkBack。

## APK 与源码身份

- 产品、最终设备测试源码：`2e60567c5b4990ec8d3c6c80f6aff5bf38d266a3`；测试方法集合以c85c96f的实际测试源码及编译注解类清单复算。
- 候选：`app/build/outputs/apk/release/app-release.apk`，2.0.32/75，20794039字节，SHA-256 `e6be746b4ad2bfbae73ebbd2c257f9dd9d10581d0b2c41712dbd97c436c2389e`。
- AndroidTest：SHA-256 `46f1b93b792295dc7ca116e46a19d2622362323aa71f33f247769e1ac37d0548`；每API实际已安装目标包/测试包摘要分别核对。
- 包名cn.yanxu.study，min26/target36、非debuggable，v2/v3原签名，证书SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。
- dist/YanXu.apk仍为正式2.0.31/74，SHA-256 `bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`。本轮候选未发布，无Release/Tag，APK不进Git。

改前APK实际SHA为 `ade684f607dd5a0147b994596a982d508337fc3d2d17bdc92d64ae00632fe4c4`。首次工具错误要求重建后等于旧f8摘要，身份门禁正确拒绝；复查改前生产文件未变，修为实际本地/装机摘要相等，正例与错误旧摘要反例2/2。不得把旧f8包的98次设备执行继承给此改前包或最终e6包。

## 原始证据与复算命令

临时工具、日志和探针均在 `build/parallel-core-20261031/`，正常模块XML/报告在 app/build；只上传精简合成结果及文档，不上传APK、ZIP、数据库、密钥或签名材料。

| 证据 | 位置 |
|---|---|
| 改前JVM/红例 | before-jvm.log、before-jvm-xml/、supplemental-c-before-xml/ |
| 中间/最终定向 | after-targeted-41-xml/、final-targeted-jvm.log、final-targeted-xml/ |
| 最终构建/全量/lint | final-build.log；app/build/test-results/testDebugUnitTest/；app/build/reports/lint-results-debug.xml |
| 设备补充日志构建 | device-evidence-build.log；仅补AndroidTest完整SHA日志，不改产品APK |
| 改前设备/安装身份 | before-device33.log、before-device33-logcat.log、before-inputs.json、before-installed-sha.txt |
| 最终设备 | final33-*.log、final36-*.log及各自-logcat.log、装机sha文件；device33/、device36/ |
| 升级/进程 | upgrade-driver33.log、upgrade-old/new-package33.txt、upgrade-old/new-sha33.txt、process33.txt |
| 输入/签名 | final-inputs.json、final-badging.txt、final-signature.txt、source-byte-drift.json |
| 机器复算 | check_evidence.py、report.py、final-snapshot-recompute.log、各selftest文件 |
| 归属与关闭 | run_matrix.ps1、run_upgrade.ps1、stop33/36-ownership.json、quiescence.json |

主控实际改前和最终定向命令相同（分母随新增方法明确另列）：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.TimerSwitchTest --tests cn.yanxu.study.engine.SessionClockTest --tests cn.yanxu.study.engine.ReminderPolicyTest --tests cn.yanxu.study.engine.MaterialSearchTest --tests cn.yanxu.study.data.BackupLimitsTest --tests cn.yanxu.study.data.BackupSafetyRulesTest --tests cn.yanxu.study.data.BackupAttachmentsTest --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release --console=plain
.\gradlew.bat :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release --console=plain
python build/parallel-core-20261031/report.py --self-test
python build/parallel-core-20261031/report.py --snapshot-ref 2e60567c5b4990ec8d3c6c80f6aff5bf38d266a3
```

设备runner参数与配置在 run_matrix.ps1（Api33/Api36）和 run_upgrade.ps1；原执行命令另记 commands.json。证据检查器正反自测4/4；快照聚合器自测4/4（摘要错配拒绝、不同容量源码不能冒充行尾差异）；设备/升级归属工具各2/2。通过依据原XML、实际Git字节、装机摘要、runner和SHA记录，不只相信本文件或validation.json标签。

## 上一轮范围的历史身份

以下仅复核历史报告，未在本次补修重新执行：[上一轮交接](../reliability-20261031/handoff.md)及其validation.json、`build/reliability-20261031/`原始样本。

- 七天固定2026-10-31至11-06、42个任务ID不变，35有效/7缺→36有效/6缺；无法确认范围保留缺卷，不代表真实用户档案覆盖率。每任务一份五题；全库审计仍失败（范围外2对旧重复题干），不能写全库内容审核通过。
- 性能每档3预热+10正式，保存为actResult至已发布回调、另看700ms失效窗。20条辅助记录：保存中位30.709→35.672ms，独立snapshot 21.142→6.574ms，观察窗读取20→10；3000条：306.847→106.002ms，334.298→81.465ms，21→10。中间V5曾回退40.254/578.427ms，保留负结果；仅证明固定负载重复读取减少，未证明稳定端到端提速、不报p95或提速比例。这些不是2e候选的新性能测量。
- CI已接入 `:app:testDebugUnitTest :app:lintDebug`，不依赖私有学习数据、签名或API Key；本地本次已执行并有报告，远端Actions运行未观测，不能称远端CI通过。AI假传输与42任务UI等上一包结果不继承为e6新包通过。

## 失败、未验与接手第一步

本轮改前预期失败9个JVM、补充1个JVM、4个设备；修后相关0失败。仍有50个lint警告。越界静态线索：StudyTimerService合法切换在flush写失败后可能替换旧身份，ScheduleAwareReminderWorker到点可能重排次日；均未复现、未修改，不写成已修复。未验真机/厂商后台、真实AI或OCR、真实用户档案、通知投递与权限、计时服务后台/进程恢复、搜索点击实际跳页、TalkBack、ENOSPC和偏好回滚故障、远端CI。不读取真实API Key，不发生真实模型调用或费用。

在飞任务0。接手先核对任务分支最新文档提交、已测源2e及APK摘要，按显式快照命令复算；工作树未归属写入须由其所有者单独处理和验证，不能将此候选包重标为其构建结果。本轮收口只备份Git任务分支，local/remote SHA最终核对记录在 build/parallel-core-20261031/git-final-identity.json；Git备份不替代学习数据ZIP。未推main，未正式发布。
