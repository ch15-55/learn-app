# 研序 1.7.4 修复记录（对应 1.7.2 全面测评 F01–F13）

日期：2026-10-18
基线：测评对象 1.7.2（code 11，`151fc9fb…`）；开发版已在 1.7.3 中修掉一部分，本轮从 1.7.3（code 12）继续，交付 **1.7.4（code 13）**。
依据：`requirements/full-student-review-1.7.2.md`、`_review/full-audit-1.7.2-2026-10-18/`。

## F01–F13 对照表

| 编号 | 1.7.2 是否存在 | 1.7.4 状态 | 实际修改 | 验证证据 | 剩余限制 |
|---|---|---|---|---|---|
| F01 学习任务重叠 | 是（17 处） | **已修复** | `Planner.freeSlots` 只扣除“任务仍在快照里”的 assignment；生成器之前只把 assignment 放进当天快照，新 task 没进，导致后续任务看不到占用。现在 `GentlePlanner` 同时把 task 和 assignment 加入 `current`，同一时段不会重复分配 | `ScheduleIntegrityTest`：满课日 3 块任务起点互异、时段长度=任务时长、相邻间隔≥15 分钟、14 天无重叠、休息日不排、时段不越出可用窗口、每日分钟≤当日预算；设备端 `ScheduleDeviceTest` 与全套 74 项设备测试通过 | 未用真实 36 条课表规则逐条重放（归档 JSON 只含生成结果，不含规则），用等价满课/晚课/休息日场景覆盖 |
| F02 锚点排除完整块 | 是 | 1.7.3 已修复 | `chooseSlot` 在全部合法空档里先找能容纳完整块的，再按锚点距离排序；放不下才缩短 | `fullBlockBeatsAnchorWhenEveningIsTooShort`（上午 90/晚间 20、预算 45→上午整块）；设备端 `subjectAnchorsAreAppliedInGentleMode` 通过 | 无 |
| F03 纸书小节跳过 | 是 | 1.7.3 修复，本轮补真实入口验证 | `BookProgress.afterSectionCompleted()` 为唯一推进规则，完成入口与书签入口共用；最后一节完成才 `sectionFinished=true`；规划器按“所有小节完成”判定节点完成 | **`BookEntryDeviceTest`**：真实点“开始专注→全部独立完成→提交学习→勾选本节完成→确认并完成”，`sectionIndex` 变 1、`sectionFinished` 仍 false，次日计划继续排 `cs-118` 的 1.2 | 旧数据没有游标依据，按 0 处理，不猜测用户进度 |
| F04 通用建议题替换知识题 | 是（52.8%） | 1.7.3 已修复 | `AppliedQuiz` 未实现节点返回空；`TaskQuizzes` 回退该知识点原题库；恢复计组 CPI、计网时延专用题 | `QuizCompositionScanTest`：150 个知识点 × 20 种子 × 5 题 = 15,000 题，题数与选项全部合法，通用建议题 0 道；`unimplementedNodesFallBackToTheirOwnQuestionBank` | 专用变式只覆盖 15 个主攻节点，其余靠原题库，不是“每个知识点都有新变式” |
| F05 连续性题错误 | 是 | 1.7.3 已修复 | 题面改为 `f(1)=2`，左极限 2、右极限 1+k，k=1；解析写明三者相等 | `continuityQuestionIsMathematicallyCorrect` 独立核对答案与解析 | 无 |
| F06 Cache 重复选项 | 是（6 组） | 1.7.3 已修复 | 行数改 4–8，干扰行号 `(line+1..3)%lines`，四个选项必异；所有参数化节点扫描 | `everyParameterizedQuestionIsSubmittableAcrossSeeds`（15 节点 × 301 种子）+ 上表 15,000 题扫描 | 题库原题内容只做格式与抽样核对，未逐题人工证明 |
| F07 state 5 显示成基础掌握 | 是 | 1.7.3 已修复 | `displayState` 只降级 3/4，state 5 原样保留 | `failedMasteryKeepsItsFailedLabel` | 无 |
| F08 应用次数/阈值混乱 | 是 | 1.7.3 修复，本轮补规则说明 | 应用证据从 `PracticeAttempt` 统计“独立、≥80、不同日期”；基础次数不计入；应用 ≥60 为会用、两次不同日期 ≥80 才熟练；自报（计算/算法/综合）与客观（应用小测/应用重做）分开并在标签标“自评” | `applicationEvidenceDoesNotBorrowBasicCounts`、`applicationSeventyIsUsableNotFailed`、`selfReportedAndObjectiveEvidenceAreDistinguished` | 旧记录没有应用次数历史，展示会按现有作答重算，不改写旧成绩 |
| F09 错题身份随种子变化 | 是 | 1.7.3 已修复 | `QuizQuestion.stableKey()` 用题干+选项+答案的 SHA-256；错题 ID `quiz-wrong:<key>`；同题再错追加 `QuizWrongAttempt` 并重新激活；不同参数变式 key 不同 | `wrongIdentityIsStableAndVariantAware`、`quizWrongSnapshotRoundTrips` | 无 |
| F10 七天欠任务负担 | 是（7 项/175 分钟/35 题） | **本轮实现** | `resumeToday(items)` 记录当日恢复上限，`allocateContinuations` 只排 N 项；首页新增“积压 N 项 · 分钟”卡片，可选“先做 1 项 / 2 项 / 全部”；其余留在待分配队列，原任务、日期、剩余量不变 | **`RecoveryDeviceTest`**：7 项欠账 → 选 2 项后今日 2 个续学、队列仍 5 项、原任务保持“已延期”且日期不变；再选全部 → 7 项、队列清空 | 未在真机通知失败场景下重跑；恢复入口只影响续学，不改目标与历史 |
| F11 首页过重 | 是 | **本轮实现** | 首屏新增“现在只做这一件”焦点卡：时间、科目、任务名、材料位置、`开始专注`、`做5道题`；完整书名/版本/材料放入“完整书名、版本与材料”展开层；列表不再重复渲染当前任务 | 设备端 `ScheduleDeviceTest` 通过“开始专注”进入任务页；`Visual170DeviceTest` 首页与完成对话框截图流程通过 | 未做真实用户可用性访谈 |
| F12 大字号/横屏首屏 | 是 | **部分实现** | 当 `fontScale≥1.25` 或可用高度 <520dp 时压缩标题字号、间距与内边距，焦点卡排在鼓励区之前 | 仅代码核对，**未在 1.3 倍字号与横屏下重新截图验证** | 未验证，不能算通过 |
| F13 PDF 阅读 | 是 | **部分实现** | 新增 缩小/放大/适宽、百分比、双指缩放与拖动；渲染宽度 1200→1600；页码写入 `pdf-page:<node>`，重开/旋转后回到上次页 | 设备端 `Visual170DeviceTest` 验证翻页与页码；缩放控件未逐一点击 | 缩放与位置记忆未做设备断言，标未验证 |

## 额外修复

- 小测模式：含应用题的整卷标为“应用小测”，`TaskQuizPanel`/`TaskScreen`/`Repository`/`StudyProgram` 统一识别“知识点小测/应用小测”，否则提交后结果页不出现。
- 设备测试：全新安装的通知授权会挡住 Compose 断言，相关测试在启动前先授予 `POST_NOTIFICATIONS`；`ScheduleDeviceTest` 改为在 `@Before` 启动 Activity。

## 验证汇总

| 项 | 结果 |
|---|---|
| `testDebugUnitTest` | **93 项通过，0 失败** |
| `connectedDebugAndroidTest`（Android 13 API33 / yanxu-test） | **74 项通过，0 失败，6 项分阶段测试跳过**（共 80 项） |
| 设备覆盖 | 引导→今日→计时、五题小测提交/恢复、ZIP 往返、纸书完成入口推进、七天欠账恢复、时段锚点、PDF 翻页 |
| 构建 | `assembleRelease` 通过，`aapt2`：1.7.4（13） |
| 签名 | `aeed2376…`，与 1.7.0–1.7.3 相同 |
| 产物 | 16,807,639 字节，SHA-256 `66b5a321bb1606d7bc05ad837d62980a8df2af7d5be4f948dfcdc7a3daffb446` |

## 未验收

- OPPO/ColorOS 真机、Android 16 运行时、TalkBack 未测。
- 升级与重启两阶段测试本轮跳过（`upgradeStages=0`、`rebootStages=0`）。
- F12 大字号/横屏与 F13 缩放未做设备验证。
- lint 未重跑。
- 真实课表 36 条规则的逐条重放未执行，使用等价场景覆盖。
