# 2026-10-22 日常使用收口交接

代码提交 `7289dccfcb4be5bed99049d9acd0340ca8d559a4`，父提交 `78030e9ab61269f3d9cd74e89f2dd06a6b58b3c3`（`task/fix-closure-20261022`，含 2.0.19 产品）。分支 `task/daily-use-20261022`。共享检出没有切换，仍是 `task/parallel-pdf-comfort` / `52a75cca24d997a5c7fa840dec5671f4c4a4eca1`。

本轮没有升版本，没有打新的正式包。正在安装或 `dist/YanXu.apk` 里的包仍是 2.0.19 / versionCode 62，SHA-256 `ab14147ab5cc17fedadc6380d9700b3dcee83d89c139d2d2322d2b4342e7f0b7`，来源 `48f42511c3b1e15391c16136ec45f75f29015bcc`。那个包不含下面三条修复。

## 问题闭环

| 编号 | 原先失败 | 定性 | 最小修复 | 断言 | 证据 |
|---|---|---|---|---|---|
| D01 | `NavigationTest.onboardingTimerNavigationAndTheme` 停在「保存中…」，60 秒内看不到「学习已记录」 | 产品。完成和 `plan(recalculate=true)` 在同一次保存里。对话框要等全程重排结束。完成记录自己的事务可能已经提交 | 保存只做 `complete` 和删除草稿。成功后立刻结束对话框，再在锁外重排。重排失败写 `schedule-retry`，提示「完成成功，排程待重试」，不收回完成 | 未改。仍等待「学习已记录」，并核对完成状态和复习日期 | 代码在 `7289dcc`。设备没有复跑 |
| D02 | `BookEntryDeviceTest` 两例都在任务页和知识点标题出现后，等 `study-timer` 的 task 变成 `book-entry` 超时 | 产品，不是小节推进算法。夹具把计网任务放在开始日，开始日是数学日。实时顺延把没有日类型豁免的计网任务挪走，进入任务时日期已不是今天，计时不会启动。计时服务还会在确认任务之前写偏好，失败时清掉偏好 | 手工任务，以及已有作答或计时的任务，留在原日。计时服务先确认任务再写偏好；新请求确认失败不清掉已有会话 | 未改。仍要求真实按钮、任务身份、落盘游标和次日位置 | JVM：`manualOrStartedTaskStaysOnItsDayWhenDayKindDiffers` 通过。同班 `userPinnedExceptionKeepsExplicitDayEvenIfDayKindDiffers` 仍通过。设备没有复跑 |
| D03 | `RestoreFailureUiDeviceTest.restoreFailureClosesConfirmShowsReasonAndAllowsReselect` 点安全副本后 30 秒内没有「恢复备份？」 | 产品。预览走 `act()`，要等启动时的重排放开操作锁。预览本身只读 ZIP | 预览和放弃预览不占操作锁。页面收集 `restorePreview`。确认仍走 `actResult`。失败后清空预览并提示原因 | 未改。仍要求失败后确认框关闭、原因可见、可以再选 | 代码在 `7289dcc`。`BackupManager.restore` 原有成功和失败都释放暂存，本轮没有改那个文件。设备没有复跑 |

操作锁本身也改了：`actResult` 的回调在锁释放之后执行，避免对话框回调里再保存时自己等自己。

没有删用例，没有 skip，没有把断言改成只看标题，也没有加超时。

## 排程前后

新算法没有进入本分支。排程线 `requirements/schedule-balance-20261022/ownership.md` 仍在改 `TrackWorkload.kt`、`IntensiveSchedule.kt`、`FoundationHorizon.kt`、`GentlePlanner.kt`、`ExamWeek.kt`、`BackupManager.kt`，没有 `handoff.md`，没有 `task/schedule-balance-20261022` 提交。这些未提交文件没有纳入 `7289dcc`，也没有覆盖。

因此没有可冻结的「同一时钟、同一进度」前后数字。下表的「新算法」列不是测量值。

| 项目 | 2.0.19 已发行算法 | 本分支 |
|---|---|---|
| 七支剩余分钟、周配额、基础结束日、二轮开始日、最早最晚差、最后完成日、内部未放入量 | 仍是 2.0.19 发行包里的实现 | 未改分配。没有新的结束日 |
| 英语每天不少于 30 分钟、数学日三支、408 日四支 | 沿用 2.0.19 | 未改 |
| 19:00 把未完成任务放进之后的合法空档 | 沿用 2.0.19。本轮只让手工任务和已开始任务不被日类型挪走 | 见 D02 的 JVM |
| 一轮目标 2027-03-31，放不下的只进内部记录 | 沿用 2.0.19 | 未改 |

工作区里排程线自己的 `ScheduleBalanceWorkloadTest` 本次在混合源码上跑过：7 例，失败 0，错误 0。这不是本分支的测试，不能当成已经集成，也不能当成前后对照表。`tools/verify_schedule_balance.py` 还不存在。

## 题目覆盖

没有重审源稿，没有重建资产，没有提交 `drafts/` 或 `requirements/medium-plus-2026-10-21/`。下表是父提交 `78030e9` 里的正式资产，本分支没有改这些文件。

| 资产 | 范围 | 题 | 难度 | 本轮 |
|---|---|---|---|---|
| `task_quizzes.json` | 150 个知识点，每个 10 题 | 1500，题号无重复 | 1/2/3 = 300/750/450 | 与 2.0.19 相同。三道答案键仍是 `math-016-c3` → 2、`math-051-a3` → 1、`cs-128-a3` → 0 |
| `horizon_task_quizzes.json` | 139 卷、82 个知识点 | 695 | 695 题都没有 difficulty | 未改 |

不能写成「每个任务都有五道中等及以上的题」，也不能写成已经到 8.5。英语缺真实篇目或词表时仍沿用现有的诚实状态，本轮没有编目录或页码。

题目线最新可复算交接仍以各批已提交源稿为准。工作区里未提交的草稿和台账没有进入本分支。

## 同包证据

没有新的同包。共享工作区同时有排程线未提交源码和题目线未提交草稿，不能冻结成一个不含别人改动的安装包。没有复制项目，也没有另建工作树。

| 证据 | 结果 | 对应哪一个包 |
|---|---|---|
| `ScheduleR217JunitTest` | 12 例，失败 0，错误 0，跳过 0。含新增的日类型例外和原有的手工固定例外 | 混合工作区上的 debug 单测，用来核对将要提交的例外。XML：`build/daily-use-20261022/app/test-results/testDebugUnitTest/TEST-cn.yanxu.study.engine.ScheduleR217JunitTest.xml`。JDK Temurin 17.0.20.1 |
| `python tools/test_package_validation.py` | 34 例，失败 0。其中题库声明 4 例：true、false、缺少、非布尔。期望 4，实际 4，遗漏 0 | 门禁脚本，不对应某个 APK |
| D01、D02、D03 设备用例 | 未复跑 | 没有新的 release 包 |
| 覆盖升级、19:00 顺延设备、英语保底设备、五题提交、错题筛选、AI 撤回、PDF 大字号、ZIP | 未在新包上复跑 | 2.0.19 的历史证据只属于 `ab14147a…`，不继承 |
| 排程线 `ScheduleBalanceWorkloadTest` | 7 例通过 | 只存在于未提交工作区，不在 `7289dcc` |
| 真机、TalkBack、Android 16、真实学习速度、七天观察、本包 DeepSeek | 没有执行 | 待验。2.0.16 的 DeepSeek 证据仍只是历史 |

门禁现在会拒绝没有布尔 `provenance.questionAssetsChanged` 的发行。下一次真正打包必须带上这份声明。本轮没有生成或修订正式题库资产，若只发行这次代码，声明应是 false。2.0.19 那次答案键变动的声明仍是 true，写在 `dist/validation/2.0.19/provenance.json`，不要回写旧清单。

`git_backup_check.py` 对这次提交的暂存快照结果是 `problems=0`。它拿独立 index 和当前检出的 `52a75cc` 比较，所以文件数是 297，不是这次相对父提交的 9 个文件。相对父提交的路径就是上面闭环里的源码、测试、门禁和 `ownership.md`。

## 安装后可以怎样核对

下面是下一次正式包装上之后要看的事。现在的 2.0.19 包还没有这些修复，不要用它来验收本轮。

1. 打开今天的任务，确认标题就是这一项，计时已经开始，暂停后再回来仍是同一项。
2. 填实际题号和书签，点一次「确认并完成」。应看到「学习已记录」，返回后这项在已完成里。再点一次不应多出一条完成。
3. 纸书再保存一次书签，节号不往前跳。取消不推进。
4. 我的 → 数据与备份，点一条安全副本，应出现「恢复备份？」。取消后原任务还在。不要在计时进行中恢复。
5. 首页任务、材料和错题筛选能打开。AI 结果卡只撤回这一次操作。PDF 放大和横屏仍能读。

## 残留

- D01–D03 的设备链路还没有在含这次修复的 release 包上复跑。工作区能单独构建时再做，不要把别人的未提交文件编进去。
- 排程均衡没有集成。没有新的七支结束日。
- 题目没有新的已验收资产进入本分支。
- 没有 2.0.20 / versionCode 63。当前最大已用仍是 2.0.19 / 62。下一次产品包再占 63。
- 没有推 `main`。
