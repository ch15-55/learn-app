# 2026-10-22 日常使用收口交接

R1–R3 代码提交 `061fb22e6cfbf5bbed759790bb3254c669cd3cab`，父提交 `d7e411b127f75d523d34796daa2723dee3861a97`。交接提交 `565d9927ea315d4802b63fabee5f925dd342be7f`。再往前是 `7289dccfcb4be5bed99049d9acd0340ca8d559a4`（D01–D03）和 `78030e9ab61269f3d9cd74e89f2dd06a6b58b3c3`（`task/fix-closure-20261022`，含 2.0.19 产品）。分支 `task/daily-use-20261022`。C 轮的设备测试和本交接在同一次提交，父提交是 `565d992`。共享检出没有切换，仍是 `task/parallel-pdf-comfort`。R1 交接时读到的是 `095a658727ce4d18db1e22f2f52ce844f776e9fd`。C 轮写本文件时读到的是 `e2a03ca645b3f56fdd1df52d8f7cda7e4a32413c`（题目线文档）。

没有升版本，没有打新的正式包。正在安装或 `dist/YanXu.apk` 里的包仍是 2.0.19 / versionCode 62，SHA-256 `ab14147ab5cc17fedadc6380d9700b3dcee83d89c139d2d2322d2b4342e7f0b7`，来源 `48f42511c3b1e15391c16136ec45f75f29015bcc`。那个包不含 `7289dcc`，也不含 `061fb22`，也不含 C 轮测试。无新正式包。C 轮设备结果是混合工作区上的 debug，不是同包验收。

## D01–D03（上一轮，原始失败保留）

| 编号 | 原先失败 | 定性 | 最小修复 | 断言 | 证据 |
|---|---|---|---|---|---|
| D01 | `NavigationTest.onboardingTimerNavigationAndTheme` 停在「保存中…」，60 秒内看不到「学习已记录」 | 产品。完成和 `plan(recalculate=true)` 在同一次保存里。对话框要等全程重排结束。完成记录自己的事务可能已经提交 | 保存只做 `complete` 和删除草稿。成功后立刻结束对话框，再在锁外重排。重排失败不收回完成 | 未改。仍等待「学习已记录」，并核对完成状态和复习日期 | 代码在 `7289dcc`。设备没有复跑 |
| D02 | `BookEntryDeviceTest` 两例都在任务页和知识点标题出现后，等 `study-timer` 的 task 变成 `book-entry` 超时 | 产品，不是小节推进算法。夹具把计网任务放在开始日，开始日是数学日。实时顺延把没有日类型豁免的计网任务挪走 | 手工任务，以及已有作答或计时的任务，留在原日。计时服务先确认任务再写偏好 | 未改。仍要求真实按钮、任务身份、落盘游标和次日位置 | JVM：`manualOrStartedTaskStaysOnItsDayWhenDayKindDiffers` 在本轮混合工作区复跑仍通过。设备没有复跑 |
| D03 | `RestoreFailureUiDeviceTest.restoreFailureClosesConfirmShowsReasonAndAllowsReselect` 点安全副本后 30 秒内没有「恢复备份？」 | 产品。预览走 `act()`，要等启动时的重排放开操作锁 | 预览和放弃预览不占操作锁。确认当时仍走 `actResult` | 未改。仍要求失败后确认框关闭、原因可见、可以再选 | 代码在 `7289dcc`。设备没有复跑 |

这三条例没有删，没有 skip，没有把断言改成只看标题，也没有加超时。R1 提交时没有跑它们。C 轮在混合工作区 debug 上复跑了原测试，断言没有改，结果见「C 轮设备边界」。

D01 的完成仍先落盘，对话框仍先结束，重排仍在保存锁外面。本轮只把重排之后的异常收进 `settleScheduleAfterSave`。用户看到的失败句从「完成成功，排程待重试」改成「学习已保存、排程尚未更新」。这句不承诺稍后一定会补排。D02 的日类型例外没有再改。D03 的预览仍然不进操作锁；确认恢复改由协调器领取，不再用 `actResult` 包住 `restore`。

## R1 恢复预览所有权

反例：四组都用 `CompletableDeferred` 卡住顺序，跑在 `RestoreCoordinatorTest`。A 大包先选、B 小包后选且 A 迟到，选中对象是 B，A 被丢掉，两条路径字符串相同也不算同一个预览。已取消的请求迟到返回后，预览保持空，确认框不会被重新打开。A 正在恢复时，取消得到「恢复还在进行，不能取消。完成后才能重新选择。」，另一份预览完成后只丢掉那一份，A 的恢复次数是 1。恢复过程中再次 `confirm`（当作旋转后的同一次 ViewModel）不会启动第二次，`abandonUnclaimed` 也不删正在恢复的那份。

根因：源码里成立，设备上没有复现，所以不能写成三项真机故障。`previewBackup` 每次自己 `launch`，后到的结果盖过新选择，并用路径不同来 `discard` 上一份。`MeScreen` 的取消直接 `discardRestorePreview`。`restoreRunning` 只是页面 `remember`，重建后可以再启动一次 `restore`。

实际改动：`RestoreCoordinator` 放在 ViewModel 里，记阶段、代次和预览对象。最新一次选择生效。迟到结果只丢自己的暂存。确认时原子领取；恢复中的取消不删这块暂存。恢复函数返回之后才释放领取到的那份。页面销毁时只丢还没开始恢复的预览，清理走独立的 IO，避免 `viewModelScope` 已经取消导致删不掉。`BackupManager` 没有改。

原始检查：上述 4 组，加上失败后可以再选、读取取消后回到空闲、就绪预览只交给调用方一次。`RestoreCoordinatorTest` 7 例，失败 0，错误 0，跳过 0。

当时未跑：真 ZIP、安全副本、数据库回滚、附件是否还在、设备旋转、确认框。读取取消时删目录的动作在 `BackupManager.preview` 的 catch 里，这 7 例没有执行那个函数；测试只在 `load` 里模拟「取消则删掉未返回的暂存」。恢复失败后「原档案还在」沿用 `BackupManager.restore` 里已有的未提交回滚，这 7 例没有复跑。C 轮用真实 ZIP 补了设备，见「C 轮设备边界」。

## R2 无效切换必须留下旧计时

反例：`TimerSwitchTest` 用正式 `sessionSlices` 写 `LearningSession`，再读回行。A 运行后切到无效 B，A 再经过两次落盘，会话仍是 `sess-a:2026-10-22`，秒数从 9 增到 21。A 切到合法 B 只发生一次，A 的 40 秒还在，B 另有 15 秒。没有旧会话时无效 B 不产生行，运行标志是关的。暂停后再进 A，旧的 25 秒还在，新会话是另一行 8 秒，中间用 100 秒去刷也不会补进停掉的那段。

根因：源码里成立，没有跑真实前台服务。`onStartCommand` 先取消旧 ticker 并 flush，再校验新任务；校验失败会 `stopSelf`，`onDestroy` 取消协程。界面上的任务号可能仍是 A，而 `startTimer(A)` 因同一 ID 直接返回，服务已经停了。

实际改动：服务先调用 `timerIntake`，再决定是否取消 ticker。新任务无效时，旧任务仍可运行，或这次没能证明它已结束，就保持旧会话、旧 ticker 和提示「没能切换到这项任务，当前计时继续」。只有没有旧会话、旧任务已经结束，或用户自己暂停，才停止。暂停会先 flush 已经走完的时长。已完成、已删除、已延期在 `taskCheck` 里都变成 `Ended`。

原始检查：`TimerSwitchTest` 5 例，失败 0，错误 0，跳过 0。读的是 `LearningSession` 行，不是 `prefs.task`，也不是页面秒数。

当时未跑：真实 `StudyTimerService`、通知、Room 里的任务状态。测试把已完成/已删除/已延期直接传成 `Ended`，没有打开数据库。`startForeground` 仍在判定之前调用；停止时会 `stopForeground`。有没有闪过一条通知，JVM 看不到。跨午夜和重启恢复沿用原来的 `sessionSlices` / `timerResume`，这 5 例没有重跑 `SessionClockTest`。C 轮补了真实服务，见「C 轮设备边界」。跨午夜和重启仍未跑。

## R3 异步重排必须能够失败

反例：`ScheduleFinishTest`。`plan` 失败且重试标记成功，结果是 `Pending(true)`，快照和小组件没有被调用。`plan` 和标记一起失败，结果是 `Pending(false)`，异常没有逃出函数。成功的 `plan` 之后取消刷新，`CancellationException` 继续抛出，外部持有的完成次数仍是 1；再次进入可以完成重排，标记次数仍是 0。快照失败或小组件失败时结果是 `Updated`，不把已经做成的重排说成没更新。`Error` 不会被收成成功。

根因：源码里成立。原先只有 `repo.plan` 包在 `runCatching` 里。`putRecord(schedule-retry)`、快照和小组件在这个边界外面，存储异常可以同时让重排和重试标记失败，并变成未处理异常。

实际改动：`settleScheduleAfterSave` 包住 plan、标记、快照、小组件。取消继续向外抛。完成记录不在这个函数里，也没有把 `plan` 放回完成对话框的那次保存。提示是「学习已保存、排程尚未更新」。`Pending(false)` 表示这次没写下重试标记，不能据此保证后台还会补排。

原始检查：`ScheduleFinishTest` 6 例，失败 0，错误 0，跳过 0。

当时未跑：真实 `repo.plan`、对话框、数据库里的完成/成绩/书签。测试里的「恰好一次」是函数外面的计数器，不是表读回。C 轮用真实确认入口读了表，见「C 轮设备边界」。注入的 plan 失败不是把整个 `repo.plan` 再跑一遍。

## 覆盖计数

| 项 | 应覆盖 | 实跑 | 遗漏 |
|---|---|---|---|
| R1 四组交错 | 4 | JVM 7。设备 ZIP 4，旋转 1 | JVM 是模拟对象。设备见 C 节，不是这 7 例的重复计数 |
| R2 三组加暂停 | 4 | JVM 5。设备服务 3 | JVM 不打开数据库。设备见 C 节。重启和跨午夜没有跑 |
| R3 三组，外加快照/小组件 | 5 | JVM 6。设备完成 4 | JVM 的「恰好一次」是函数外计数。设备读的是表。小组件失败是另一次调用 |
| D01–D03 设备类 | 3 个类、5 例 | 4 通过，1 失败 | 断言没有改。失败是重选没点到预览，见 C 节 |
| `ScheduleR217JunitTest` | 原有 12 例复跑 | 12，失败 0，错误 0，跳过 0 | 仍是混合工作区上的 debug 单测。C 轮没有再跑 |

## 同包证据

没有新的同包。共享工作区仍有其他线未提交源码，不能冻结成一个不含别人改动的安装包。没有用 2.0.19 的旧包证明这次修复。没有复制项目，也没有另建工作树。

| 证据 | 结果 | 对应哪一个包 |
|---|---|---|
| `RestoreCoordinatorTest` | 7 例，失败 0，错误 0，跳过 0 | 混合工作区上的 debug 单测。XML：`build/daily-use-20261022/app/test-results/testDebugUnitTest/TEST-cn.yanxu.study.ui.RestoreCoordinatorTest.xml` |
| `TimerSwitchTest` | 5 例，失败 0，错误 0，跳过 0 | 同上目录的 `TEST-cn.yanxu.study.engine.TimerSwitchTest.xml` |
| `ScheduleFinishTest` | 6 例，失败 0，错误 0，跳过 0 | 同上目录的 `TEST-cn.yanxu.study.ui.ScheduleFinishTest.xml` |
| `ScheduleR217JunitTest` | 12 例，失败 0，错误 0，跳过 0 | 同上目录的 `TEST-cn.yanxu.study.engine.ScheduleR217JunitTest.xml`。JDK Temurin 17 |
| 四个新设备类 | 12 例通过，失败 0 | 混合工作区 debug。日志 `build/daily-use-20261022/instrument-c6.txt`。不是 2.0.19，也不是同包 |
| D01、D02、D03 设备用例 | 5 例里 4 通过，1 失败 | 同上目录 `instrument-c-rerun.txt`。没有新的 release 包 |
| 真机、TalkBack、Android 16、真实学习速度、force-stop | 没有执行 | 未验。Activity recreate 不能当成 force-stop |

`git_backup_check.py` 对这次代码提交的暂存快照是 `problems=0`。它拿独立 index 和当前检出的 `095a658` 比较，所以文件数是 358，不是这次相对父提交的 10 个文件。相对 `d7e411b` 的路径就是上面新增的三个生产文件、三个测试、三处原文件和 `ownership.md`。

## 2.0.19 清单冲突

`requirements/comprehensive-review-20261022/release-evidence-review-2.0.19.md` 记的是历史包：`dist/manifest.json` 顶层 `questionAssetsChanged=false`，同文件 `provenance.questionAssetsChanged=true`，`dist/validation/2.0.19/provenance.json` 也是 true，并列出 3 道答案键。这个冲突留在 2.0.19 的清单里，本轮没有回写，也没有改 provenance 去抹平。

本轮没有改题库资产，没有改 `package_validation.py`。下一次若只发行这次日常代码，声明应按实际差异写成 false。没有新包，所以没有新的清单可复算。已有检查器不能代替设备运行。

## 排程和题目

排程均衡、题目重写和 PDF 仍归现有负责人。本轮没有改 `LiveSchedule.kt`、`BackupManager.kt`、`FoundationHorizon.kt`、`IntensiveSchedule.kt`、`TrackWorkload.kt`、`GentlePlanner.kt`、`ExamWeek.kt`，也没有提交 `drafts/**`。工作区里这些文件若仍是脏的，不在 `061fb22` 里。

正式资产仍是父提交 `78030e9` 的数字：`task_quizzes.json` 1500 题，难度 1/2/3 = 300/750/450；`horizon_task_quizzes.json` 695 题且没有 difficulty。不能写成每个任务都有五道中等及以上的题，也不能写成已经到 8.5。

## 安装后可以怎样核对

下面是下一次正式包装上之后要看的事。现在的 2.0.19 包还没有这些修复。

1. 打开今天的任务，确认标题就是这一项，计时已经开始。再点一项已完成或已删除的任务，原来的计时还应在走，并看到「没能切换到这项任务，当前计时继续」。
2. 填实际题号和书签，点一次「确认并完成」。应看到「学习已记录」。若排程失败，应看到「学习已保存、排程尚未更新」，这项仍在已完成里，再点一次不应多出一条完成。
3. 我的 → 数据与备份，先选一个大备份再马上选一个小备份，确认框应是后选的那份。取消后原任务还在。恢复进行中按返回，应说明还不能取消，并且不会清掉正在用的暂存。

## C 轮设备边界

这一轮没有重写 `RestoreCoordinator`、`TimerSwitch`、`ScheduleFinish`。生产上只在 `StudyViewModel` 加了五个测试注入：`restoreBeforeRun`、`schedulePlanOverride`、`scheduleRetryOverride`、`scheduleStateOverride`、`scheduleWidgetOverride`。生产保持 null，确认仍调用 `backups.restore`，重排仍调用 `repo.plan`、重试标记、快照和小组件。`BackupManager`、`LiveSchedule`、`MeScreen`、`NavigationTest`、`BookEntryDeviceTest`、`RestoreFailureUiDeviceTest` 都没有改。

设备是 `emulator-5770`，AVD `yanxu-comprehensive-20261022`。安装的是本槽 `build/daily-use-20261022` 的 debug 与 androidTest。编译的是共享工作区当时的脏树，里面还有排程线和题目线未提交的文件。这是接线检查，不是发行候选，也不能用来证明 2.0.19。没有卸载，没有清库。两次仪器运行之间才 force-stop。测试里的「重开」是 `ActivityScenario.recreate()`，读的是同一个进程里的 `app.repository`。这不是 force-stop，也不是新建 Repository。

`instrument-c.txt` 到 `instrument-c5.txt` 是夹具和点击方式没配对时的失败日志，不能当成通过。通过的四个新类只认 `instrument-c6.txt`：Time 158.947，`OK (12 tests)`。旧三类只认 `instrument-c-rerun.txt`：Time 165.309，Tests run 5，Failures 1。

| 类 | 方法数 | 结果 | 读到了什么 |
|---|---|---|---|
| `DailyUseRestoreZipDeviceTest` | 4 | 通过 | 真实 `BackupManager` 导出、预览、恢复。合成 ZIP、PDF、JPEG。A 先选、B 后选且 A 迟到，迟到的暂存被丢掉。取消后迟到结果不重开确认框。恢复中取消或另一次预览不删正在用的暂存。失败后原数据库和附件还在，可以再选 |
| `DailyUseRestoreRotationDeviceTest` | 1 | 通过 | 真实返回键 `KEYCODE_BACK` 在恢复中得到「不能取消」，暂存还在。另一次预览出现过自己的暂存，结束后只剩被领取的那份。recreate 之后再点确认不会第二次恢复。放开门闩后恢复次数仍是 1，库里是状态 B，题图能解码 |
| `DailyUseTimerServiceDeviceTest` | 3 | 通过 | 真实前台服务和任务表。无效 B（已完成、已删除、已延期）留下 A 的会话 ID，秒数跨过两次实际落盘还在涨。合法 B 只切一次。暂停后再进不把停掉的间隔加进任一行。通知 id 3。界面秒数和库相差不超过一个落盘周期 |
| `DailyUseCompletionDeviceTest` | 4 | 通过 | 点确认后，成绩、完成、书签各一条。注入的 plan 失败和重试标记写入失败之后，学习记录仍在，没有未处理异常，recreate 能读回。快照失败、小组件失败不写成排程未更新。`CancellationException` 不写 `schedule-retry` |
| `NavigationTest` | 1 | 通过 | 原断言。看到「学习已记录」，没有改成只看标题 |
| `BookEntryDeviceTest` | 2 | 通过 | 原断言。任务身份、落盘游标、次日位置 |
| `RestoreFailureUiDeviceTest.timerNotPausedKeepsPreviewValidAndDoesNotStartRestore` | 1 | 通过 | 原断言 |
| `RestoreFailureUiDeviceTest.restoreFailureClosesConfirmShowsReasonAndAllowsReselect` | 1 | 失败 | 第 337 行重选最初那份安全副本时，30 秒内没有「恢复备份？」。见下面。没有改断言 |

完成测试里，小组件失败不是同一次按钮。按钮那次注入的是快照失败；快照会先抛，到不了小组件。小组件失败是随后另一次 `refreshScheduleAfterSave`，plan 用空的成功 lambda。`SCHEDULE_PENDING_NOTICE` 只在 `ScheduleFinish.Pending` 或外层非取消异常时出现，不单独说明重试标记写没写上。`Pending(false)` 只表示这次没写下重试标记。

计时和旋转夹具必须用不同的 `kind`。`LearningTask` 对 `(date, nodeId, kind)` 有唯一索引，同一种类会挤成一行，后面的 id 根本不在表里。缺行时服务走 `Ended`，和「已完成、已删除、已延期」是同一条留下旧会话的路径。计时测试在 setUp 里核对四行都在，避免这种假通过。

### 旧恢复测试的重选失败

同一次测试里，第一次点 `originalSafetyId` 已经打开「恢复备份？」，并走到故意注入的题图目录不可写、失败文案、确认框关闭、暂存释放、领域值和附件不变。这些断言在第 337 行之前都过去了。所以这不是 D03 那种「预览要等启动重排放开操作锁」。

失败时的语义树：被点的按钮是 `恢复前安全副本：2026-10-22T08:02:09 · 1792656129733`，位置 y=1919–2067。列表视口底边和导航栏顶边都是 2067。列表还能再滚 100。30 秒后 `last-fault` 仍是「恢复备份 / 无法读写文件，请检查文件是否存在、访问权限和设备剩余空间 / 2026-10-22T08:02:11」。这个时间对得上较新的那份安全副本 `1792656131723`，对不上被点的那份。`previewBackup` 若失败，会把 source 写成「恢复预览」。source 没变，说明这次点击没有跑到 `preview`。

失败文案由 `Root.kt` 的 `SnackbarHost` 画在底栏上方。测试在「恢复失败」一出现就继续点；`showSnackbar` 这时还没返回。Compose 1.8 的 `performClick` 是真实触摸。点在被条幅盖住的底行上，按钮 lambda 不会执行。失败确认返回之后协调器是 `IDLE`。这次没有证明协调器把第二次预览丢掉。没有点击瞬间的截图。没有改这条旧测试，也没有改 `MeScreen` 来挪按钮。

### 仍属边界、没有在设备上再证明的点

- `abandonUnclaimed` 用 `tryLock`。锁拿不到时，一份还停在就绪的暂存可能不被丢掉。
- 恢复进行中新开的预览，即使在恢复结束之后才加载完，也会被丢掉，因为确认的 `finally` 已经把代次加一。
- `startForeground` 仍在无效切换的判定之前。通知可能闪一下。JVM 和这次设备测试都没有把「闪一下」当成失败。
- 真机、Android 16、TalkBack、真实学习速度、force-stop 后重开，都没有跑。

## 残留

- 无新正式包。上面的设备结果不能当成同包验收，也不能当成 2.0.19 的结果。
- `restoreFailureClosesConfirmShowsReasonAndAllowsReselect` 的重选仍失败。原因是点击没有进预览，不是协调器把第二次预览丢掉。测试没有改。
- 排程均衡没有集成。题目没有新的已验收资产。本会话不是中心，没有改这两条线的文件。
- 没有 2.0.20 / versionCode 63。当前最大已用仍是 2.0.19 / 62。
- 没有推 `main`。没有宣称全部环境通过，也没有宣称 8.5。
