# 交接：fix-closure-20261022

这是任务分支，不是 main，也不是已向所有环境宣告通过。

## 分支和推送

- 共享工作区仍停在 `task/parallel-pdf-comfort`，本线没有切换它。
- 分支 `task/fix-closure-20261022`
- 产品提交 `48f42511c3b1e15391c16136ec45f75f29015bcc`
- 发行清单提交 `56be0b8d0c4b0179e33ca5e19d8a41fe32579bc0`
- 已推送 `origin/task/fix-closure-20261022`，`git ls-remote` 为 `56be0b8d0c4b0179e33ca5e19d8a41fe32579bc0`
- 没有合并 main，没有强推。

## 正式包

- 2.0.19 / versionCode 62
- `dist/YanXu.apk` SHA-256 `ab14147ab5cc17fedadc6380d9700b3dcee83d89c139d2d2322d2b4342e7f0b7`，19132699 字节
- 证书 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 baseline-1.6.0 相同
- apksigner：v1 false，v2 true，v3 true。清单与此一致
- 上一版：2.0.18 / versionCode 61，`2e8baa4746589d3b393909892f953f2a922b76c0c75e84d83a4994507b35e667`
- 设备 `yanxu-comprehensive-20261022`（emulator-5770，Android 13）。没有动 `yanxu-live-reflow`
- 覆盖升级：`adb install -r`，firstInstallTime 前后都是 `2026-10-22 00:48:22`。播种前对调试测试留下的空库做了 `pm clear`，这次 clear 不在两个版本之间
- JVM：88 类 / 653 例 / 0 失败。lintDebug：0 errors，58 warnings
- 设备门禁计 9 套 / 15 例，原始输出都在 `dist/validation/2.0.19/`
- 装机 `base.apk` 的 SHA-256 与候选包相同

门禁把 `questionAssetsChanged` 写死为 false。三道答案键已经变，以 `dist/validation/2.0.19/provenance.json` 为准。

## 逐项

- T01：`math-016-c3` 下标 2（选项「2」），`math-051-a3` 下标 1（选项「2」），`cs-128-a3` 下标 0（「A 的 MAC 地址」）。题干和选项未改。正式资产 1500 题里这 3 题的答案已换，其余 1497 题未动。设备用例 `packagedKnownAnswerKeysAgreeWithIndependentSolutions` 在 2.0.19 上通过。只改答案键的草稿保留选择；换了题干或选项才按原提示失效。旧已提交答卷不重判。
- T02：确认前先保存完整撤回依据，40KB 只截展示。`confirmedLargeReplanCanReallyBeUndone` 在 2.0.19 上通过（2 例一起 3.214 秒）。手改后拒绝旧撤回的设备例通过。进程重启后的撤回在 JVM 的 `AiUndoBasisTest` 里，本轮没有单独再做一次设备重启套件。
- T03：用户只改第二条时，`notes.update` 不改 `audit-inject2`，合法第二条成功。设备例通过。没有 Key，没有调用 DeepSeek，不能说模型抗注入通过。
- T04：源码里的 FlowRow 已在这个 release 里。`p03` 两例在 2.0.19 上通过，包含 2 倍字号、横屏、跳转、适宽和键盘下的返回。没有再改 PDF 布局。
- T05：零任务、还没开始、进行中、收工四态。空日正文不再包含「全部完成」。
- T06：v1 只在行尾是 `: true` 时为真。同一包不追加自指历史。上一版指向 2.0.18。
- 类路径：Gradle `:app:testDebugUnitTest` 实际跑了 653 例，不再是 ClassNotFound。直接 JUnit 不是门禁。
- 大字号任务页改由 `MainActivity` 打开。2 倍字号和横屏两例通过，任务页已经画出来。
- 窗口收窄：`RealTimetableReplayTest` 3 例在 2.0.19 上通过（258 秒）。
- 五题草稿：`StudyFlowDeviceTest` 2 例通过。
- 时钟：避课测试传入 2026-10-21，默认仍是忽略课程。

## 这轮没有走通

- `BookEntryDeviceTest` 两例：任务页能看到知识点标题，15 秒内 `study-timer` 的 task 没有变成 `book-entry`。没有改推进算法。输出在 `requirements/fix-closure-20261022/validation/device-book-entry.txt`。
- `RestoreFailureUiDeviceTest.restoreFailureClosesConfirmShowsReasonAndAllowsReselect`：点安全副本后没有出现「恢复备份？」。计时拒绝那一例是通过的。
- `NavigationTest.onboardingTimerNavigationAndTheme`：确认后按钮停在「保存中…」，60 秒内没有出现「学习已记录」。没有把等待加长。

## 内容剩余

- 正式题库 `task_quizzes.json`：1500 题，difficulty 1/2/3 = 300/750/450。不是全中等及以上。
- `horizon_task_quizzes.json`：695 题都没有 difficulty。缺字段不等于全简单。
- 全中等及以上仍要题目线验收。本轮没有为发版改标签或扩入未审稿。
- 合成默认计划的「149 任务、51 份五题、85 缺稿、13 词汇待记录」本轮没有重数。不能说每个任务都已交付。
- 11:26 之后工作区里别人改的 `BackupManager.kt`、`ExamWeek.kt`、`GentlePlanner.kt`、`FoundationHorizon.kt`、`IntensiveSchedule.kt`、`TrackWorkload.kt` 晚于 10:57 的包，不在这个 APK 里，也没有进本线提交。

## 没有做

- 没有调用付费模型。
- 没有在真机、TalkBack、Android 16 上再跑。
- 没有宣告 8.5 或所有环境通过。
