# 研序 1.7.10 整改记录

日期：2026-10-18。基线正式包是 1.7.9（versionCode 18，SHA-256 `f0f681566b3fc276cc57a7ef39d1a02a14a4160fa6353e81554975682df0e6d8`）。本轮在 `F:\学习app` 上修独立验收归并的 N01–N07。版本是 1.7.10 / versionCode 19。没有退回 18，没有改写 `requirements/foundation-scope-1.7.8.md`、`requirements/remediation-1.7.8.md`、`requirements/remediation-1.7.9.md`。

考试日仍是资料里的占位日 2027-12-25。一轮可见目标仍是 2027-03-31。排不进这一天的范围留在内部，不写进当前计划，也不标成完成。

1.7.9 已通过的任务路由、连续小步、未来前置、缺科目诊断保持原样。全书页数和词数校准仍未完成。本轮没有新写五题卷。

## 入口

计划页点「更新全程基础计划」。已经排进截止日期的任务在「全程」。首页仍是一件当天能做的事。

## N01 已有全程后不再另排一套，也不越过截止日

已经存在 `foundation-horizon:v1` 时，启动和每 30 秒的日常协调只返回，不再调用旧的周生成器。用户点「更新全程基础计划」、保存学习窗口、完成任务后的重算，走全程规则。没有全程记录时，旧的近程生成仍可用，引导里「稍后摸底」的第一周就是这条旧路径。截止日之后的刷新不追加任务。有全程记录且输入没变时，30 秒协调不改写未来任务。

另外修了次日重排：开始日之前还留着的未完成任务计入占用，不再生成同一个 id，避免整批回滚成「全程计划与已保留任务的时段冲突，原计划已保留」。词汇练习序号从已有 `#practice#N` 的最大值继续。

证据：

- 单测 `tomorrowReplanKeepsTodaysOtherTaskAndContinuesTheFinishedOne`：当天另一条未完成任务留在原日，完成的那条在次日变成后续步，两条原 id 都不再出现。`nearTermGeneratorStillCapsAt84AndFullCatalogIsCovered` 的任务日期都不晚于 2027-03-31。
- Repository 调试仪器 `legacyRefreshDoesNotAppendOrCrossTheCutoff`。这是调试包，XML 时间 2026-10-18T14:19:23（UTC），早于上面的次日占用修复，没有在修复后重跑。
- 正式包按钮：模拟器上点「更新全程基础计划」，提示「全程基础计划已更新」，卡片写「当前计划 · 一轮目标 2027-03-31」，当时排到 2027-02-18。强制停止再打开，仍是这套全程任务。正式包没有把系统日期改到 2027-04-01 去刷新。

## N02 未开始的全程预排可以改休息日

来源是全程、状态未开始、没有笔记、没有学习记录、没有手动移动的预排，可以随窗口重排。手动安排、已计时、已作答、附件、笔记和本地草稿仍保护。续学来源 `continuation` 不重排。

证据：

- 单测 `onlyUntouchedFutureGeneratedTasksAreReplaceableOrReplannable`：horizon 身份可重排；写上笔记后不可重排。
- 调试仪器 `restDayMovesFreshHorizonForecasts` 调用的是仓库保存，不是设置表单。`restDayFormAndHiddenAprilChip` 在调试包上点过「课表与时间」表单。两项都在 2026-10-18T14:19:23 那次仪器里，早于次日占用修复。
- 正式包按钮：课表与时间 → 编辑学习窗口 / 休息日 → 周3 → 这一天休息 → 保存改过的星期。提示「学习窗口已保存」。此前列表里的「2026-10-21 09:25 · 已确认 · 基础 · 45分钟」离开该日，同一内容改到 2026-10-22。

## N03 零容量时去掉可调整预排，留下有记录的任务

全程刷新在投影为空时，去掉可替换的未开始预排。有笔记或已有学习记录的任务保持未完成，不标成延期欠账。

证据：

- 调试仪器 `zeroCapacityDropsForecastsAndKeepsNotedWork`。这是 Repository 受控场景，时间同上，早于次日占用修复。
- 正式包把周一到周日都标成休息再保存时，被拒绝，提示「新窗口与已有学习记录或手动任务冲突，请先调整对应任务日期或时段」。当时设备日期是 2026-10-20，当天已有续学任务，来源是 `continuation`，不能改成休息日。保存前的保护检查先返回，库里仍只有周三 `rest-3`。正式包的设置表单没有走通全休。

## N04 词表未核实时，词汇小步仍排在预算内

没有核实词表时，词汇学习线不标完成，也不进入二轮。预算内仍排明确的复习步，间隔不超过 30 天。文案要求选词，不把样本记成已经背完。`actualRound` 保持 1。

证据：

- 单测 `vocabularySampleDoesNotFinishTheTrack`，以及 `nearTermGeneratorStillCapsAt84AndFullCatalogIsCovered` 里的词汇间隔。空词表、错词、补全词表、延期续学没有各做一遍设备操作。
- 正式包全程卡片：「词汇 · 实际一轮 · 0/1 · 尚未开始」，「预计基础结束 随当前计划 · 预计进入二轮 随当前计划 · 二轮任务 0 项」。这是当前安装上的一行，不是上述分支的全部证明。

## N05 先结束基础的学习线有自己的二轮

基础预计结束早于 2027-03-31、审计里已安排或已完成的学习线，`round2Placed` 大于 0。执行中的 `actualRound` 仍是 1。阅读相邻间隔不超过 30 天。预算放不进两块时，偶数天排基础、奇数天排二轮，这条规则还在。

证据：

- 单测 `earlyTracksEachGetAFirstRoundWhileLaterFoundationContinues` 覆盖目录里先结束的线，包括概率。`finishedReadingDoesNotLeaveAMonthGap` 仍限制阅读间隔。
- 正式包在周三休息保存后，滚动可见的卡片包括：高等数学二轮 2 项（基础结束 2027-02-20），线性代数 3 项，概率 2 项，计组 11 项（2026-11-17），计网 11 项，数据结构 2 项，操作系统 2 项，C++ 14 项，阅读 14 项（2026-11-10），基础学习 7 项。休息日前的第一次生成里，高等数学是 6 项、概率是 4 项。界面是当时滚到的样本。每一条线都有二轮的证明是单测。

## N06 计划导入保留基础和二轮类型

计划模板版本 2 写出 `kind`。`kind` 为 基础、二轮、二轮巩固、巩固、复习、自定义之一；轮次行存在时必须与 `kind` 一致。版本 1 的旧计划仍读成自定义。普通计划导出去掉当前方案里不该显示的全程预测。完整进度快照仍保留内部行。计划模板不含试卷。

证据：

- 单测 `planExportDropsHiddenForecastsAndKeepsFinishedRows`，以及 `DataRulesTest` 里的 `planTaskKind`：版本 1 得到自定义，类型无法识别，类型与轮次不一致。
- 调试仪器 `exportedPlanKeepsKindAndOldPlansStayCustom` 是同日协议测试，时间同上，早于次日占用修复，没有重跑。
- 正式包导出：进度 JSON 里计划模板版本 2，338 项。类型为基础 237、二轮 67、复习 8、二轮巩固 26。类型与轮次不一致 0 处。日期从 2026-10-19 到 2027-03-22，没有 2027-04-01 及以后。文件 1,185,778 字节。界面提示「学习进度已导出，不包含原始照片」。
- 正式包导入：把昨天的任务拿掉之后，预览报「前置知识未安排」。另取 290 项，前置已满足、也不占用当天两段受保护时段。预览写「将替换 337 项未开始任务，导入 290 项。学习记录会保留，可在开始学习前撤销。」点了确认。成功提示没有截到，对话框随后关闭。导入后的库有 293 条任务，即 290 条导入加上 3 条非未开始的保留。类型为基础 218、二轮 52、二轮巩固 15、复习 8，没有自定义。最晚日期 2027-03-22，2027-04 的任务数是 0。没有点「撤销最近导入的计划」。

## N07 截止日之后有笔记的旧任务留在库里，不进当前计划

日期晚于 2027-03-31、来源是全程或生成的未完成任务，不出现在首页、周安排、全程月份、路线、提醒和欠账里。有笔记也不删除、不改期、不标完成。手动来源仍可见。已经完成的历史仍可见。普通计划导出遵循同一可见范围。完整进度数据仍含内部行。

证据：

- 单测 `planExportDropsHiddenForecastsAndKeepsFinishedRows`。`DataRulesTest` 里，截止日后的 horizon 任务 `shownInCurrentPlan` 为 false；改成已完成后为 true；没有全程身份的未来任务为 true。
- 调试仪器 `notedTaskAfterCutoffStaysStoredAndHidden`，以及 `restDayFormAndHiddenAprilChip` 里全程页没有「2027-04」。这是调试包上造的一条带笔记的 2027-04-02。正式包没有再造这条记录。
- 正式包当时露出的月份芯片是「全部」「2026-10」「2026-11」「2026-12」「2027-01」。芯片是横排，界面工具只读到屏幕里的这些。导出最晚到 2027-03-22，所以二月和三月的任务在数据里。没有看到 2027-04。导出和导入后的库里，2027-04 的任务数都是 0。

## 正式包上走完的关键步骤

设备是模拟器 yanxu-test(AVD) - 13（`emulator-5554`，Android 13）。先卸掉调试包，再安装下面这份 release。没有动 OPPO 手机。设备时区 Asia/Shanghai，自动时间关闭。走查时设备日期先设为 2026-10-19 09:10，部分完成后设为 2026-10-20 09:10。主机日期仍是 2026-10-18。

走过的步骤：引导里滑到「稍后摸底」；更新全程基础计划；强制停止再打开；周三休息保存成功；计组「1.2 系统层次结构」第 1 步部分完成，最后题号填 2，不勾选小节完成，无照片说明填 `paper`。提示「学习已记录，下一步从实际书签继续」。没有出现时段冲突。

次日从全程打开续学行。日期 2026-10-20，60 分钟，未开始。正文是沿书签继续「1.2 系统层次结构」，练习从第 3 题起只做 8 道。页面写「这道任务还没有定制小测」。没有「任务已重排」。当天首页先显示的是另一科 10:20 的任务，这条续学在 15:50，是从全程打开的。

更早一版未交付的正式包（SHA-256 `0dd093674b1b1777668050b5628e2f0960c38e07a1d76a7397150c67e91f4f60`，16,971,488 字节）在同一步部分完成时提示时段冲突。交付字节是修过占用之后的包。

## 单测与设备

`:app:testDebugUnitTest`：**193 通过，0 失败，0 跳过**。XML 时间 2026-10-18T14:57:04 至 2026-10-18T14:57:07（UTC）。其中 `FoundationHorizonTest` 30 项，时间 2026-10-18T14:57:05。目录 `F:\yanxu-build\743691007\app\test-results\testDebugUnitTest`。这些是 JVM 单测，包含次日占用修复。

`:app:connectedDebugAndroidTest` 跑了 `Round1710RepositoryTest` 5 项和 `Round1710UiTest` 1 项：**6 通过，0 失败，0 跳过**。XML 时间 2026-10-18T14:19:23（UTC），时长约 284 秒。设备是同一台模拟器。跑的是调试仪器包，早于次日占用修复，不覆盖那次修复。

`assembleRelease` 含 `lintVitalRelease`，构建成功。本轮没有单独跑 `lintDebug`，没有新的 warning 计数。没有重跑以往那 19 项界面回归。

## 产物

`dist/YanXu.apk`。`dist/YanXu-debug.apk` 是同字节副本。16,971,491 字节。SHA-256 `5d96f2ee54166f33109af2c713ff608a19767039a19d2ccad649c3582c43c8da`。release。`aapt dump xmltree` 的清单没有 `android:debuggable`。已安装包的 `dumpsys` 标志是 `HAS_CODE ALLOW_CLEAR_USER_DATA`，没有 `DEBUGGABLE`。versionCode 19，versionName 1.7.10。文件时间 2026-10-18 22:58:26。

apksigner：v1 false，v2 true，v3 true。别名 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 1.6.0 和 1.7.9 相同，可覆盖安装。

`aapt dump badging` 在 ASCII 副本上读到 versionCode 19、versionName 1.7.10、minSdk 26、targetSdk 36、compileSdk 36。中文 `dist` 路径不拿去给 `aapt` 打开。`dist` 两份文件 SHA-256 相同。

`distApk` 和 `tools/package_validation.py` 没有跑。正式包装在这台模拟器上，没有装到手机。

## Git

功能源码已经在提交 `76cab3d`（`backup: snapshot current YanXu workspace and quiz drafts`）里。本记录、`README.md` 的 1.7.10 条目、`dist/manifest.json` 和 `dist/validation/1.7.10/` 随文档提交备份。Git 快照不是测试通过的证明。分支、推送结果和核对过的 SHA 写在当次交付说明里。
