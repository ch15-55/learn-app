# 研序 1.7.9 整改记录

日期：2026-10-18。基线正式包是 1.7.8（versionCode 17，SHA-256 `c28089041ce4888d82c2bb9ced0219e036f85d4b0c2398bd96f270f9d42fa4f7`）。本轮在 `F:\学习app` 上修可行性测评的 H01–H07，并把一轮可见目标定到 2027-03-31。版本是 1.7.9 / versionCode 18。没有退回 17，没有改写 `requirements/foundation-scope-1.7.8.md` 和 `requirements/remediation-1.7.8.md`。

考试日仍是资料里的占位日，本轮没有改。

材料范围仍以 1.7.8 那份说明为历史快照。本轮不把排不进 2027-03-31 的内容标成完成，也不把它们写进任务表。

## 入口

计划页点「更新全程基础计划」。已经排进截止日期的任务在「全程」。首页仍是一件当天能做的事。

## H01 带 # 的任务打不开

任务 id 可以含 `#`。导航进 `task/` 和 `quiz/` 之前用 `RouteIds` 做百分号编码，读回时解码。id 本身、历史和绑定都不改名。

证据：

- 单测 `hashInTaskIdRoundTripsThroughTheRoute`：`h6:math-008#0` 编码后不含 `#`，解码还原，`task()` / `quiz()` 前缀正确。
- 模拟器按钮：`Horizon178DeviceTest` 在 yanxu-test(AVD) - 13 上点「做5道题」，看到标题「数列极限·路由验收」和「学习任务」，没有「任务已重排」。返回后再点「开始专注」，同样没有「任务已重排」。

全程页上新续学行 `h6:math-008#0#1` 的标题点击没有导航成功。该点击已从用例里拿掉。这一行没有在设备上打开过。

## H02 做完一小步后第二天重排冲突

同一小节可以有连续小步。第 0 步仍是 `节点#小节`，后面的步是 `节点#小节#步号`。已完成的记录保留。小节游标只在勾选「本小节完成」后前进。下一步从实际题号继续。

证据：

- 单测 `finishedStepKeepsANewStepAndTheSectionCursor`：连续三次部分完成得到 `h6:m-1#0`、`h6:m-1#0#1`、`h6:m-1#0#2`。后两步材料含「第3题」「第6题」。`sectionIndex` 保持 0，`sectionFinished` 为 false。
- 模拟器按钮：同一条设备用例把最后完成题号填成 2，不勾选小节完成。库里 `nextExercise` 为 3，`sectionIndex` 为 0，`sectionFinished` 为 false。点「更新全程基础计划」后提示「全程基础计划已更新」，没有「全程计划与已保留任务的时段冲突」。原任务保持完成，未开始的续学 id 是 `h6:math-008#0#1`，材料含「第3题」。

设备上只做了一天。三天连续部分完成是单测，没有在模拟器上改日期再跑两天。

## H03 范围与工时

列出的、同时有讲解和习题的小节拆成读和练两步。列出的高数讲次拆成读和练两步。没有列出小节的合成节点仍是一步。没有编造页码。词汇没有核实过的词表、阅读没有核实过的篇目时，学习线不标完成；词汇不因此进入二轮。阅读技能单元可以进入自己的二轮，篇目缺口仍让总完成保持 false。没有为新拆的小步批量出卷。没有卷时仍是「尚未提供」。

证据是单测：`vocabularySampleDoesNotFinishTheTrack`；`nearTermGeneratorStillCapsAt84AndFullCatalogIsCovered` 里 cs-118 的基础任务数大于节数，全目录 `complete` 为 false，任务日期都不晚于 2027-03-31。设备用例没有核对范围文案，也没有打开一张五题卷。

## H04 未来保留的前置被当成已完成

占用、预计完成、实际完成分开。未完成的保留任务在它的日期和结束分钟之前，不解锁后继，也不让该线的二轮提前。投影不写书签和掌握度。

证据是单测 `futureHoldDoesNotUnlockSuccessorEarly`：手动保留在第 30 天、结束分钟 625 的前置不被重排掉；后继基础日期不早于保留日，同一天的开始分钟不早于 625；基础结束日和该线二轮都不早于保留日。设备上没有摆过一条未来保留任务。

## H05 启用的学习线被删掉仍显示完成

科目非空时，按科目要求学习线。数学要求高数、线代、概率；408 要求计组、计网、数据结构、操作系统；C++、英语词汇、英语阅读、政治各自一条。缺的学习线使 `complete` 为 false，内部原因是「启用的学习线没有基础范围」。显式关闭记录 `track-closed:{trackId}` 且描述含 `closed` 时，该线排除。已去掉「政治知识点没有形成可排的基础单元」这条误报。

证据是单测 `enabledPoliticsWithoutNodesIsNotComplete`。用例里为数学科目补了线代和概率节点，否则只关政治仍会因这两条线未配置而不完成。设备上没有删过政治节点再看界面。

## H06 二轮间隔过长

每条线按距上次任务的天数决定欠期。间隔 14 天及以上时，先为二轮留最多 30 分钟，再排新的基础。一天只放一块非基础任务。选哪一条按欠期，不按日期轮转科目。预算一次放不进两块 15 分钟时，偶数天排基础，奇数天排二轮。

证据是单测：`finishedReadingDoesNotLeaveAMonthGap`（40 分钟预算，英语阅读相邻间隔不超过 30 天，日期都不晚于 2027-03-31）；`round2DoesNotStarveFoundationOrExceedBudget`（默认 25 分钟，计网基础继续，计组在自己的基础结束之后出现二轮）。设备上没有观察二轮间隔。

## H07 导出的全程计划不能预览

计划 id 允许字母、数字、`:`、`_`、`#`、`-`，长度 1–120。预览把非法字符报成「任务ID含有非法字符」，重复 id 报成「任务ID冲突」。时间冲突仍是「时间冲突或超出可学习时段」。`h6:` 且材料里有单元时，导入记为 horizon，便于以后替换未开始的预测。已有学习记录的任务仍按原冲突规则保留。

证据是单测 `planIdErrorsDistinguishIllegalDuplicateAndAcceptHash`。设备上没有把一份导出的全程模板再预览或导入。

## 一轮目标 2027-03-31

新排出的任务日期不超过 2027-03-31。排不进截止日期的范围留在内部审计记录，不写成任务，不进通知，不进今日欠账，界面不列清单。未排完时计划页写「当前计划 · 一轮目标 2027-03-31」，不写全科已排完。工厂默认政治起点 2027-07-01 若晚于一轮目标，改用学期结束日（不晚于一轮目标时）或方案开始日；已经写进资料的自定义政治日期保持原值。考试日不改。

证据：

- 单测全目录投影的任务日期都不晚于 2027-03-31，`complete` 为 false。
- 模拟器重排后，未开始的 horizon 任务日期都不晚于 `ROUND_ONE_END`。`FoundationSummary.examNote` 含 2027-03-31，`complete` 为 false。

## 单测与设备

`:app:testDebugUnitTest`：**190 通过，0 失败，0 跳过**。XML 时间 2026-10-18T12:27:58（UTC），目录 `F:\yanxu-build\743691007\app\test-results\testDebugUnitTest`。其中 `FoundationHorizonTest` 27 项。这些是 JVM 单测。

`:app:connectedDebugAndroidTest` 只跑 `Horizon178DeviceTest`：**1 通过，0 失败**。XML 时间 2026-10-18T12:47:21（UTC），时长约 62 秒。设备是模拟器 yanxu-test(AVD) - 13（`emulator-5554`，Android 13）。报告 `F:\yanxu-build\743691007\app\reports\androidTests\connected\debug\cn.yanxu.study.Horizon178DeviceTest.html`。跑的是调试仪器包，不是下面的正式包。

本轮没有重跑以往那 19 项界面回归，没有在设备上做三天续学，没有在设备上打开续学行，没有在设备上预览导入全程模板，没有装到 OPPO。

## 产物

`dist/YanXu.apk`。`dist/YanXu-debug.apk` 是同字节副本。16,955,101 字节。SHA-256 `f0f681566b3fc276cc57a7ef39d1a02a14a4160fa6353e81554975682df0e6d8`。release。`aapt dump xmltree` 的清单没有 `android:debuggable`。versionCode 18，versionName 1.7.9。构建时间 2026-10-18 20:51:05。

apksigner：v1 false，v2 true，v3 true。别名 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 1.6.0 和 1.7.8 相同，可覆盖安装。

`aapt dump badging` 在 `F:\yanxu-build\743691007\app\outputs\apk\release\app-release.apk` 上读到 versionCode 18、versionName 1.7.9、minSdk 26、targetSdk 36、compileSdk 36。`dist` 两份文件与该构建产物 SHA-256 相同。中文 dist 路径不拿去给 `aapt` 打开。

`assembleRelease` 含 `lintVitalRelease`，构建成功。本轮没有单独跑 `lintDebug`，没有新的 warning 计数。

`distApk` 和 `tools/package_validation.py` 没有跑。正式包没有装回模拟器，也没有装到手机。
