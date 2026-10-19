# 研序 1.7.11 · 个人自用与团队协作双向深度测评

> 测评日期：2026-10-19  
> 测评对象：`F:\学习app`。测评开始时 HEAD `9e8f715`、3 个已修改文件、1 个已暂存文件、338 个未跟踪文件；测评过程中另一个进程提交了 `62dcc25`（1500 题 v3 + 123 个节点），本报告初版为 `583859d`，后续状态更新已推送；`origin/main` 已包含本报告（最终 SHA 见交付说明）。截至最后一次检查，工作区仍有 1 个已暂存文件、82 个未跟踪条目/229 个文件；并发进程仍在写入，数字会随其变化。本文同时标注这些时点，不把并发提交算作本报告成果。  
> 测评方式：源码与文档静态审计、Git/构建脚本检查、强制重跑 JVM 单测、`lintDebug`、题库结构校验、APK/dex 核对  
> 未验证：OPPO 真机、Android 16、TalkBack、大字号/横屏真实布局、通知准时性、厂商后台、手机管控实机拦截  
> 说明：本轮没有把任何“仓库快照”当作“已验证发行”；没有把旧截图当作 1.7.11 证据。

## 0. 结论先行

**个人自用：5.8 / 10。** 骨架、价值观、离线备份和排程引擎明显高于一般自用项目，但“第一次装好 → 完成第一天”这条链存在一个 P0：**新装后没有任何任务绑定五题小测**。只有用户自己到「计划 → 周安排/全程」点「更新全程基础计划」，五题才会出现。再叠加结果页丢作答、完成证据校验顺序错误、成长起点被重置，当前更像一个“很用心的半成品学习记录器”。

**团队协作：2.7 / 10。** 如果“团队协作”指多人共同开发/维护：单作者、15+ 个提交、无 CI、无 PR、无 tag、无 LICENSE；测评中另一个进程把 1500 题 v3 和 123 个节点提交成 `62dcc25`，该提交与本报告初版 `583859d` 已推送；但另有 216 个 task-quiz 题稿文件仍未跟踪，`task-id-map` 仍只覆盖 34/234。出包依赖仓库外的 keystore、baseline APK 和设备日志，新人 clone 后无法复现当前交付。如果指多人共同使用同一个 App：产品是单例用户、无账号、无联网、恢复备份整库替换，基本不具备协作能力。

**工程质量：5.4 / 10；内容与测试可信度：5.0 / 10。** 规划引擎是确定性纯 Kotlin，199 个 JVM 用例本轮全部通过，lint 0 error；但关键业务路径没有测试，题库结构合格不等于内容正确，数据层有 God class、部分写入和版本迁移隐患。需要说明：**没有发现当前设备上可复现的“不可恢复数据丢失”P0**；本文的 P0 是“核心闭环不可用”和“团队资产/交付不可复现”，不是“数据库已经损坏”。

若必须合成一个总分：按个人 50%、团队 30%、工程质量 10%、内容与测试 10% 加权，**综合 4.8 / 10**。这个分数不代表“项目很差”，而代表“作为个人工具还能用，作为团队资产还不合格”。

| 方向 | 分数 | 一句话判断 |
|---|---:|---|
| 个人自用 | **5.8 / 10** | 能每天用，但首日五题断链、结果页错、成长会回退；修 5 处可到 7.5 |
| 团队协作 | **2.7 / 10** | 目前只能一人单机维护；clone→测试→出包→交付链不闭合 |
| 工程质量 | **5.4 / 10** | 纯逻辑好、测试数量够；数据层/迁移/发布工程薄弱 |
| 内容与测试 | **5.0 / 10** | 1500 题结构好，实际只用 695 题/82 节点；抽样发现明确解析错误 |
| 综合参考 | **4.8 / 10** | 个人 50% + 团队 30% + 工程 10% + 内容 10% |

## 1. 先说做对的部分

不先列优点，后面的问题会显得像否定一切。以下都是本轮核实过的：

1. **排程是确定性纯 Kotlin**：`Planner` / `DailyPlanner` / `GentlePlanner` / `FoundationHorizon` 不依赖 Android，`PlannerTest`、`FoundationHorizonTest` 等 21 个测试类覆盖了大量边界；本轮强制重跑 **199 个用例、0 失败、0 跳过**。
2. **离线与隐私边界清楚**：Manifest 不声明 `INTERNET`；`allowBackup=false`；`data_extraction_rules.xml` 排除全部云备份/设备迁移；无障碍服务只读当前窗口包名，不读文字、不遍历控件。
3. **备份/恢复做得比多数自用项目扎实**：SHA-256 清单、路径穿越检查、单条 32MB/总量 512MB 限制、重复条目检查、恢复前安全副本、恢复预览、失败回滚。
4. **题库结构可校验**：`check_quiz_rework.py` 本轮 **150/150 节点通过、1500 题、20/50/30 难度分布**；四段式解析、选项互异、无禁用选项。
5. **学习证据分层是认真设计过的**：基础首测/应用首测/复测/错题重做/自评分开统计；没有把“完成”直接等同于“掌握”；有“30 天未复测待验证”的降级。
6. **手机管控的隐私实现与文案一致**：只取包名，三轮各 3 秒退出，重启按 boot/wall 恢复；明确写“不是不可绕过的锁机”。
7. **交互有真正的取舍**：首页“现在只做这一件”、固定底栏、完成弹窗、笔记草稿自动落盘、书签与任务推进分离。
8. **文档诚实**：`TEST_REPORT.md`、`remediation-1.7.11.md` 明确区分“跑过”和“没跑”，没有把模拟器说成真机；`dist/manifest.json` 直接写 `packageValidation: false`。
9. **工程基础不差**：Gradle wrapper 固定 8.11.1，`bootstrap.py` 带 SHA-256，`.gitignore` 覆盖密钥/手机数据/助手状态/构建产物，`git_backup_check.py` 是真实可用的暂存区闸门。
10. **功能面完整**：17 张 Room 表、150 个知识点、课表/单双周/临时安排、计时、附件、错题、复盘、考试记录、ZIP/JSON 导入导出、手机管控都在。

## 2. 个人自用深入测评

### 2.1 首装到完成第一天：真实路径与断点

按代码执行顺序：

1. `StudyViewModel.init` 调 `repo.initialize()`，静默写入 150 个知识点、默认档案、默认学习窗口，并自动应用内置的 20 门课/36 条周次规则（`Repository.initialize`，[Repository.kt](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L28-L57)）。用户没有“确认课表”这一步。
2. 引导 5 步：预填“上海交通大学 / 电子信息 / 2027-12-25 / 今天”，默认 180 分钟。校验只有一句通用错误。
3. 第 2 页基础自评只影响引导文案，不写掌握度；第 4 页摸底只有 4 题（数学 2、C++ 1、英语 1），可以跳过。
4. 点「建立我的学习计划」走 `repo.plan`（[Onboarding.kt](../app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L86-L90)），**只生成近程任务，不绑定五题**。
5. 回到今日，焦点卡显示「现在只做这一件」，旁边是「小测还在准备」。
6. 点「开始专注」会**同时启动计时并立即进入任务页**（[TodayScreen.kt](../app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt#L75-L81)）。
7. 任务页小测区显示「这道任务还没有定制小测」；步骤可勾选；完成时若没有照片、没有小测成绩、没有既有书签、也没有填隐藏的“无照片说明”，会被 `Repository.complete` 拒绝（[Repository.kt](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L230)）。

**结论：第一天能“开始”，不能“做五题”；能“提交”，但很容易被证据校验挡住。** 这是个人自用最严重的两个问题。

### 2.2 P0：新装后五题链路是断的

这不是“题不够”，是“绑定逻辑只在另一条路径上”：

- `onboarding` 调 `repo.plan`（[Onboarding.kt:86-90](../app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L86-L90)）。
- `Repository.plan` 从生成到写库都没有调用 `bindScheduledQuizzes`（[Repository.kt:108-148](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L108-L148)）。
- 全仓库只有 `planFoundation` 末尾调用了一次绑定（[Repository.kt:200](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L200)）。
- `taskQuiz` 没有绑定就返回空，`quizEntry` 返回 `preparing`（[TaskQuizzes.kt:205-219](../app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt#L205-L219)）。
- 首页和任务卡只在 `quizEntry == "answer"` 时显示「做5道题」（[Components.kt:120-125](../app/src/main/java/cn/yanxu/study/ui/Components.kt#L120-L125)）。

因此，**新装、重装、换手机恢复后，第一天的五题都不可用**；只有用户自己到「计划 → 周安排」或「计划 → 全程」点「更新全程基础计划」（[PlanScreen.kt:46](../app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt#L46)、[PlanScreen.kt:181](../app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt#L181)），才会走 `planFoundation` 并把题卷绑上。这个按钮不在引导里，也不在首页的空状态提示里。

**影响**：产品最核心的“每任务 5 题”承诺在首日不成立；用户会认为“题库还没做完”，而不是“我没点某个按钮”。这是 P0，不是 P2。

**建议**：在 `plan` 生成当天任务后对当天任务调用 `bindScheduledQuizzes`，或让 onboarding 保存后直接调用一次 `planFoundation`；同时在焦点卡「小测还在准备」旁给一个直达「生成题卷」的按钮。

### 2.3 P1：做完五题后，结果页把对的题判错

- 提交时 `saveQuiz` 写入成绩，然后把草稿清空（[TaskQuizzes.kt:148](../app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt#L148)）。
- `TaskQuizPanel` 的 `selections` 只在 `bank.size != 5` 时使用 `historyMask`，正常有卷时初始化为全 0（[TaskQuizPanel.kt:33-34](../app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt#L33-L34)）。
- 结果页用 `selections[page]` 判断对错（[TaskQuizPanel.kt:136](../app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt#L136)）。

所以提交后，头部显示“答对 X / 5”，逐题却全部显示「把这一处再弄清楚」；`saved.selections` 明明在数据库里，却没有用于回看。用户无法知道自己哪一项选错，错题本的即时反馈也失真。

**建议**：`reviewing && saved != null` 时始终用 `saved.selections` 渲染；把 `historyMask` 作为唯一来源。

### 2.4 P1：完成证据校验不认刚填的书签

`Repository.complete` 在应用 `bookUpdate` 之前检查证据：

```kotlin
require(s.images.any { ... } || s.attempts.any { ... } ||
        s.progress(task.nodeId).locator.isNotBlank() || waiver.isNotBlank())
```

（[Repository.kt:230](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L230)）

`FinishTaskDialog` 让用户填「下次接着读的章节/页码」，但这个值只进入 `bookUpdate`，没有进入上面的 `s.progress`；`TaskScreen` 的“无照片说明”又藏在「补充纸质学习记录（可选）」折叠里（[TaskScreen.kt:219](../app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt#L219)）。用户刚填完书签点提交，却被告知“请提交学习证据，或说明没有照片的原因”。

**建议**：把 `bookUpdate?.locator` 纳入证据判断；提交失败时自动展开并聚焦“无照片说明”，不要只说一句话。

### 2.5 P1：改一次小步设置，成长进度清零

`StudyProgramEditor` 保存时无条件把 `startDate` 写成今天：

```kotlin
vm.repo.saveProgram(previous.copy(enabled=enabled, startDate=LocalDate.now().toString(), ...))
```

（[StudyProgramEditor.kt:33](../app/src/main/java/cn/yanxu/study/ui/StudyProgramEditor.kt#L33)）

而 `StudyProgram.minutes` 的“达标天数”是从 `startDate` 往后数的（[StudyProgram.kt:10-20](../app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt#L10-L20)）。用户连续学了两周、目标从 180 涨到 208，只想把“每天加 2 分钟”改成 1 分钟，保存后目标回落到 180，之前积累的达标天数全部作废。

**建议**：保留 `previous.startDate`；只有用户明确“重新开始”时才改。

### 2.6 P1：默认 180 分钟，成长永远不会发生

引导默认 `minutes="180"`（[Onboarding.kt:25](../app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L25)），保存时 `ceilingMinutes=maxOf(180, minutes.toInt())`（[Onboarding.kt:88](../app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L88)）。默认 180 → ceiling 180 → `minOf(ceiling, initial+step*...)` 永远是 180。

同页却写“稳定后每天加约 2 分钟”（[Onboarding.kt:50](../app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L50)）。照推荐设置的人，这个卖点永不生效，而且系统不会解释。

**建议**：默认路径给 ceiling 留增长空间（如 `max(240, minutes+60)`），或明确写“当前上限=起步，需手动提高”。

### 2.7 P1：三条时间锚点互不一致，改考试日期不改计划终点

- 默认考试日：`2027-12-25`（[Models.kt:6](../app/src/main/java/cn/yanxu/study/data/Models.kt#L6)）。
- 一轮截止日：硬编码 `2027-03-31`（[FoundationHorizon.kt:65](../app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt#L65)），循环也只到这一天（[FoundationHorizon.kt:245](../app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt#L245)、[:270](../app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt#L270)）。
- 引导文案：教材按“2026 年 12 月这场考试”适用（[Onboarding.kt:45](../app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L45)）。

如果真实考试是 2026-12，倒计时会多出约一年，全程计划排到考试之后；如果真实考试是 2027-12，教材年份又对不上。用户在「我的」改 `examDate` 只改倒计时和 `Planner.phase`，不改变 `ROUND_ONE_END`（[MeScreen.kt:179-180](../app/src/main/java/cn/yanxu/study/ui/MeScreen.kt#L179-L180)）。`FoundationHorizon` 只会用 `examNote` 提醒“比考试晚”，不会停止排课（[FoundationHorizon.kt:505-515](../app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt#L505-L515)）。

**建议**：把一轮截止日改为档案字段；改考试日期时询问“是否按新日期重排”或明确写死“本计划固定排到 2027-03-31，不随考试日变化”。

### 2.8 P1：五题覆盖只有 97/370，68 个知识点没有 horizon 卷

来自 `requirements/evidence/1.7.11-plan-match.json` 与 `1.7.11-quiz-coverage.json`：

- 已入库的 horizon 题卷：**139 卷 / 695 题，只覆盖 82/150 个知识点**。
- 用内置课表和 180 分钟预算投影到 2027-03-31：可见任务 **370**，目录能对上的只有 **97**（26%）。
- 对不上的是：基础 157、复习 23、二轮 59、二轮巩固 34。
- **68 个知识点没有 horizon 卷**；其中政治 7、C++ 13、英语 13、CS 35。
- `bindScheduledQuizzes` 在 `catalog.match` 找不到卷时直接跳过，不回退到 1500 题主库（[TaskQuizzes.kt:253-254](../app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt#L253-L254)）。

更讽刺的是：`task_quizzes.json` 的 1500 题覆盖全部 150 个节点，但 `Repository.quizBank` 在主流程中**从未被调用**（[Repository.kt:23](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L23)）。它和 `AppliedQuiz.kt` 基本是“测试/遗留资产”，不是实际出题来源。

**影响**：即使修好首装绑定，仍有约三分之二的可见任务会显示“小测还在准备”。这不是“题目质量”问题，是“没有题可做”。

### 2.9 P1：应用小测不会把掌握度推到“会用/熟练”

`TaskQuizPanel` 的「用于本次自评」只回传正确率和独立性（[TaskQuizPanel.kt:97](../app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt#L97)），`TaskScreen` 完成时固定用 `mode="基础"`（[TaskScreen.kt:123](../app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt#L123)）。`Planner.review` 里 `application = objective || selfApplied`，`mode="基础"` 时 `appSuccess=false`，状态最多到 2（[Planner.kt:125-148](../app/src/main/java/cn/yanxu/study/engine/Planner.kt#L125-L148)）。

而 `saveQuiz` 明明把 `mode` 记成了「应用小测」（[TaskQuizzes.kt:133](../app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt#L133)）。结果是：用户做完应用小测 100 分，完成时掌握度仍可能停在“基础掌握”；应用证据没有把状态推到 3/4。这与 README/整改记录宣称的“应用层证据”不一致。

**建议**：`onUseScore` 增加 `mode`，或在 `complete` 时从 `latest.mode` 推导；至少让应用小测的客观证据参与状态计算。

### 2.10 P1：完成与重排分两个事务，失败会“已完成但报错”

`TaskScreen` 的完成回调先 `repo.complete`（内部一个事务），再 `repo.plan(tomorrow, recalculate=true)`（另一个事务）（[TaskScreen.kt:270-274](../app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt#L270-L274)）。

如果 `complete` 已提交、`plan` 抛错（例如全程计划排不出、时段冲突），UI 会显示错误并允许重试；但重试时 `complete` 会报“这项任务已经提交”。用户看到“失败”，数据库里却已经成功；既不能重试，也没有撤销。

**建议**：把完成与次日重排放进同一个事务，或把重排失败降级为“完成成功、排程失败，请手动更新计划”，不要回滚 UI 状态。

### 2.11 P1：纸书任务填“未做（0）”会被拒绝

`afterSectionCompleted` 在非最后一节时把 `nextExercise` 清空（[TaskPolicy.kt:51](../app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt#L51)）。下一节 `FinishTaskDialog` 让用户“未做填 0”（[FinishTaskDialog.kt:29](../app/src/main/java/cn/yanxu/study/ui/FinishTaskDialog.kt#L29)），但 `Repository.complete` 要求 `bookUpdate.nextExercise > 0`（[Repository.kt:237](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L237)）。

于是：上一节完成后，下一节如果没做练习、如实填 0，会收到“请确认实际书签与下一题”；用户被迫填一个假题号，或先开书签面板填一个数。这直接损害“如实记录”的设计。

**建议**：区分“本节未做题”和“下一题编号未知”；0 应合法，只有空字符串/负数才拒绝。

### 2.12 P1：错题当天看不到

小测错题的 `dueDate` 是明天（[Repository.kt:310](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L310)），而「复盘 → 错题与复习」默认筛选“到期”（[ReviewScreen.kt:135](../app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt#L135)）。当天做完小测去复盘，默认列表是空的；用户会以为错题没记上。

**建议**：默认显示“今天新增 + 到期”，或在小测结果页给“刚错的 3 题”入口。

### 2.13 P1：断更几天，计划会“静默前移”

`rollOverdue` 把过去未完成、未确认、无学习痕迹的预排当 `expired` 直接删除（[TaskRollover.kt:100-110](../app/src/main/java/cn/yanxu/study/data/TaskRollover.kt#L100-L110)）；只有 `confirmDay` 过或已有学习痕迹的任务才会变成欠账。`Repository.plan` 只在 `from == today` 时 `confirmDay`（[Repository.kt:147](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L147)）。

所以生病/出差几天不打开 App，回来发现计划像什么都没发生一样往前走了；没有“跳过了哪几天、欠了什么”的可见记录。关闭自动顺延时，欠账也只在原日期可见，没有汇总页。

**建议**：即使不自动续学，也生成一条“已跳过 N 天、X 项”的可见记录；首页给欠账汇总。

### 2.14 其他个人自用问题（P2）

| 编号 | 问题 | 证据 | 影响 |
|---|---|---|---|
| P2-01 | 未来开始日期下，首页“开始专注”必失败并跳编辑框 | [TodayScreen.kt:35,75-81](../app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt#L75-L81)、[StudyViewModel.kt:112](../app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt#L112) | “我明天开始”是常见选择，第一天就受挫 |
| P2-02 | 手机管控允许列表不含相机/相册选择器/DocumentsUI | [FocusPolicy.kt:13-19](../app/src/main/java/cn/yanxu/study/guard/FocusPolicy.kt#L13-L19) | 管控中拍照、选图、恢复备份会被弹回 |
| P2-03 | 计时按锚点补记，强停/进程被杀后把中断时间算学习 | [StudyTimerService.kt:57-63](../app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt#L57-L63) | “有效分钟”可能虚高 |
| P2-04 | “全部”续学提示与实际分配不符 | [TodayScreen.kt:162-165](../app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt#L162-L165)、[TaskRollover.kt:48,86-88](../app/src/main/java/cn/yanxu/study/data/TaskRollover.kt#L48) | 用户以为欠账全接回，实际还剩 |
| P2-05 | 拖动改期失败提示“勾选临时超额”，拖动路径没有该勾选 | [PlanScreen.kt:62-67](../app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt#L62-L67)、[Repository.kt:327](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L327) | 知道错了却无处改 |
| P2-06 | 状态文案自相矛盾 | [Components.kt:108-109](../app/src/main/java/cn/yanxu/study/ui/Components.kt#L108-L109) | 出现“专注中 · … · 未开始” |
| P2-07 | 通知点开可能新建 MainActivity | [AndroidManifest.xml:19](../app/src/main/AndroidManifest.xml#L19) 无 `launchMode`；[TaskRolloverWorker.kt:49](../app/src/main/java/cn/yanxu/study/ui/TaskRolloverWorker.kt#L49) | 两套导航栈/重复实例 |
| P2-08 | 计划/复盘页没有计时指示 | [Root.kt:80](../app/src/main/java/cn/yanxu/study/ui/Root.kt#L80)、[TodayScreen.kt:206](../app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt#L206) | 计时可能在后台被遗忘 |
| P2-09 | 大字号适配只做了今日页 | [TodayScreen.kt:58-60](../app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt#L58-L60) | 任务/测验/计划页 2× 字号可能截断 |
| P2-10 | 缺趋势/搜索/手动任务/批量/跨设备/Widget | 全局；`ReportStats` 只有分类函数 | 长期使用后无法回答“是否进步” |
| P2-11 | 备份手动、ZIP 明文、7 天才提醒一次 | [TodayScreen.kt:95-100](../app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt#L95-L100) | 丢手机/换机风险 |
| P2-12 | 引导不能把考试日标为“已确认” | [Onboarding.kt:74,87-88](../app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L74) 未传 `provisional` | 用户填了真实日期仍显示“预计” |
| P2-13 | 首装自动套用作者课表，没有确认 | [Repository.kt:34-38](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L34-L38) | 课表不符时前几天时间窗被挤占 |
| P2-14 | 本地资料 390KB JSON 在组合线程解析；PDF 页 1600×3200 位图 | [LocalMaterialPanel.kt:22](../app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt#L22)、[PdfMaterialDialog.kt:46-50](../app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt#L46-L50) | 首帧卡顿/低端机 OOM 风险 |
| P2-15 | 每 30 秒 `reconcileSchedule` + `repo.plan` | [StudyViewModel.kt:39,89-95](../app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt#L39) | 后台耗电、无效 DB 写 |
| P2-16 | “更新全程基础计划”无差异预览/确认 | [PlanScreen.kt:46,181](../app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt#L181) | 一次误触改变未来几个月 |
| P2-17 | 任务页旋转/进程重建丢完成弹窗、错题弹窗、编辑表单 | [TaskScreen.kt:57-68,331-334](../app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt#L57-L68) | 输入重填 |
| P2-18 | 嵌套 TaskScreen 的系统返回直接退出路由 | [TaskScreen.kt:48,119](../app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt#L48) | 不能回到上一个“查看上次记录” |
| P2-19 | 当天小测错题默认筛选看不到 | [ReviewScreen.kt:135](../app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt#L135) | 误以为错题没记上 |
| P2-20 | “补记时间”一律写到今天 | [TaskScreen.kt:180-183](../app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt#L180-L183) | 补录昨天会污染今天统计 |
| P2-21 | 复盘重做多写操作未包事务 | [ReviewScreen.kt:212-214](../app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt#L212-L214) | 中途失败会留下半套状态 |
| P2-22 | 全程计划按默认 `politicsStart` 会在学期末提前打开政治 | [FoundationHorizon.kt:635-639](../app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt#L635-L639)；`FoundationHorizonTest` 也断言了“早于开始日” | 与用户看到的“政治 7 月 1 日开始”不一致 |

### 2.15 工程与数据层补充（本轮新发现）

- **启动失败无恢复路径**：`StudyViewModel.act` 捕获异常后只设置 snackbar，不写 `state`；`Root` 在 `state == null` 时永远显示 `CircularProgressIndicator`。坏 profile 日期、assets 解析失败、`plan()` 冲突都会把用户锁在加载页，且没有“重试/导出/修复”入口（[StudyViewModel.kt:42,48-52](../app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt#L42)、[Root.kt:90](../app/src/main/java/cn/yanxu/study/ui/Root.kt#L90)）。
- **confirmed-day 悬空 id**：`confirmDay` 的过滤条件保留“任务不存在”的旧 id（[TaskPolicy.kt:120-124](../app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt#L120-L124)），而 `StudyProgram.minutes` 用 `ids.size` 做分母（[StudyProgram.kt:12-17](../app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt#L12-L17)）。删任务/移动任务后，旧 id 会稀释当天完成率，导致“明明完成了却不加时长”。
- **词汇题正确项恒 A**：`vocabularyQuestions` 的 `meaning()` 构造选项后不 shuffle，答案固定为 `listOf(0)`（[TaskQuizzes.kt:21-23](../app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt#L21-L23)）；5 题里有 2–3 题可蒙 A。
- **备份导出直接截断目标文件**：`openOutputStream(uri,"wt")` 在写 ZIP 前就截断旧备份；磁盘满/附件读取失败/进程被杀会留下坏 ZIP，原备份已丢（[BackupManager.kt:64-71](../app/src/main/java/cn/yanxu/study/data/BackupManager.kt#L64-L71)）。
- **restore 不是字节级还原**：恢复事务里调用 `repo.initialize(includePersonalSchedule=false)`，会重跑内容修复、错误合并、学期修正等（[BackupManager.kt:210-214](../app/src/main/java/cn/yanxu/study/data/BackupManager.kt#L210-L214)、[Repository.kt:39-101](../app/src/main/java/cn/yanxu/study/data/Repository.kt#L39-L101)）。恢复一份旧备份可能不是“原样恢复”，而是“恢复后再迁移”。
- **dead code/assets**：`QuizBank`/`AppliedQuiz`/`ReadingQuiz`/`Repository.quizBank`/`track-closed` 无运行时调用，`task_quizzes.json` 1.95MB 仍打包；这是 APK 体积、双题库漂移和认知负担。
- **计时 flush 无异常处理**：任务被并发删除/恢复时 `putSessions` 的 FK 失败会让 ticker 协程静默终止，前台通知还在，但不再保存时间（[StudyTimerService.kt:57-72](../app/src/main/java/cn/yanxu/study/ui/StudyTimerService.kt#L57-L72)）。

## 3. 团队协作深入测评

先区分两件事，否则“团队协作”会被混为一谈：

- **A. 多人共同使用这个 App**：单考生、单设备、离线。当前产品基本不支持。
- **B. 多人共同开发/维护这个项目**：Git 仓库、文档、题库、构建、发布。当前只支持一人单线。

### 3.1 产品层：多人共同使用（1/10）

| 问题 | 证据 | 影响 |
|---|---|---|
| 单例用户/目标 | `UserProfile(id=1)`、`ExamGoal(id=1)`（[Models.kt:5-6](../app/src/main/java/cn/yanxu/study/data/Models.kt#L5-L6)） | 同一设备无法区分两个人；换人只能清数据 |
| 无账号/角色/多租户 | 全仓库无登录、无 `userId`、无服务端 | 无法做学习小组、家长/老师查看、分工 |
| 无联网/同步 | Manifest 无 `INTERNET`；README 明确离线优先 | 不能跨设备、不能实时共享 |
| 备份恢复整库替换 | `restore` 清空 17 张表再写入（[BackupManager.kt:208-215](../app/src/main/java/cn/yanxu/study/data/BackupManager.kt#L208-L215)） | 两个人的进度不能合并；只能覆盖 |
| 计划导入只替换未来任务 | `previewPlan`/`applyPlan` 只替换可替换任务，不合并两套计划（[BackupManager.kt:285-305](../app/src/main/java/cn/yanxu/study/data/BackupManager.kt#L285-L305)） | 团队共用一份计划只能手工拼 |
| 首装自动写入作者课表/目标 | `initialize` 自动套用 `personal_timetable.json`；默认学校“上海交通大学” | 其他成员看到的是作者的身份与课表 |

**结论**：如果团队协作指“几个人一起用这个 App 学习”，当前产品不是“弱”，是“没有这个模型”。要支持，需要新增账号/本地多档案/同步/冲突解决，等于一次产品重构；不要在当前离线单用户架构上硬加。

### 3.2 开发层：Git、构建、测试、发布

#### P0：测评开始时 82% 新题库未跟踪；本地提交已推送，但仍有大量题稿未跟踪

**测评开始时**：`git status` 为 198 个 `??` 条目、3 个 ` M`、1 个 `M `；`git ls-files --others` 338 个文件；`drafts/quiz-rework` 磁盘 150 个节点，Git 只跟踪 28 个（27 节点 + `_SPEC.md`），**123 个节点未跟踪**；`task_quizzes.json`、`TaskQuiz.kt`、`TaskQuizTest.kt` 均未提交。

**测评过程中（约 11:00）**：另一个进程提交了 `62dcc25`，把 1500 题 v3 和 123 个节点入库；随后本报告 `583859d` 一并推送，后续状态更新也已推送，`origin/main` 当前包含本报告。但当前仍有：

- 70+ 个 h6 task-quiz 目录（216+ 个文件）未跟踪，未进入 `horizon_task_quizzes.json`；
- 4 个 `tools/audit_1711` 文件未跟踪；
- `drafts/task-quizzes` 的 `task-id-map.json` 仍只覆盖 34/234。

任何人执行 `git clean -fd`、换电脑、磁盘故障，仍会丢 70 个 task-quiz 目录和 4 个验收脚本；`62dcc25` 虽已推送，远端仍缺这 70 个目录对应的题稿。更糟的是，`build_horizon_quizzes.py` 只读 `git ls-files`（[build_horizon_quizzes.py:27-34](../tools/build_horizon_quizzes.py#L27-L34)），未跟踪的 70 个 task-quiz 目录永远不会进入 App；而 `generate_quizzes.py` 读磁盘 `rglob`（[generate_quizzes.py:12-24](../tools/generate_quizzes.py#L12-L24)），新克隆者跑一次生成会把未跟踪节点静默回退成模板题并覆盖 asset。

**结论**：`62dcc25` 已推送，这解决了“1500 题 v3 只在本地”的问题；但 216+ 个 task-quiz 文件仍需入库或明确排除，否则“远端重建出的题库与作者机器上的不是同一份”。

#### P0：clone → 出包不可复现

- 签名 keystore 在仓库外：`YANXU_KEYSTORE` 或 `~/.codex/yanxu-signing/yanxu.keystore`（[app/build.gradle.kts:21](../app/build.gradle.kts#L21)）；缺失时 `assembleRelease` 失败。
- 签名口令硬编码：`storePassword="android"`、`keyAlias="androiddebugkey"`、`keyPassword="android"`（[app/build.gradle.kts:22](../app/build.gradle.kts#L22)）。
- `package_validation.py` 还需要：
  - `dist/validation/baseline-1.6.0.apk`（被 `.gitignore` 的 `**/*.apk` 排除，仓库里没有）；
  - `dist/validation/<version>/verified-release.sha256` 预置；
  - `device-tests.txt`、`device-tests-Visual170DeviceTest.txt`、`upgrade-seed/verify`、`reboot-seed/verify` 五份设备日志（[package_validation.py:21-40](../tools/package_validation.py#L21-L40)）。
- 1.7.11 自己就记录 `packageValidation: false`（[dist/manifest.json](../dist/manifest.json)），说明这条链没有闭合。

结果：**新协作者即使有 JDK/SDK，也无法从 clone 复现 `dist/YanXu.apk` 的签名与校验**。这对个人项目可以接受，对团队是 P0。

#### P0：没有 CI、PR、分支保护、tag、LICENSE

- 15+ 个提交（测评开始时 12 个；测评中并发提交 `62dcc25`；报告初版 `583859d` + 后续状态更新）、2 天、单作者、全直线 `main`，无 merge commit、无 tag（`git log`/`git shortlog`/`git branch -a`）。
- 无 `.github/`、无 CODEOWNERS、无 issue/PR 模板、无 release workflow。
- 无 LICENSE/COPYING；仓库默认“保留所有权利”，2-5 人协作没有法律授权基础。
- `GIT_WORKFLOW.md` 写的是“直接 push origin 当前分支”；第二个人 main 落后就是 non-fast-forward，流程只给“fetch 后人工处理冲突”，没有任务分支/PR 约定。

**现在拉第二个人进来，第一天会遇到三连击：跑不起来、不知道哪份文档是真的、他的题稿进不了 App。**

#### P1：文档与证据不可移植

- 根目录 14 份 md/txt 混放：`deepseek.md`（审 1.5.0）、`deepseek-2.md`、`build-second-repair.txt`（原始终端日志）、`CHANGELOG-1.7.1.md`、`OPTIMIZATION.md`、`USABILITY_REPORT.md`。
- `requirements/` 58 份，`drafts/` 下 8 份规范/报告；没有 `docs/INDEX.md` 或 current/superseded 标记。
- 352 份 Markdown 中，149 处 `F:/` 或 `E:/` 绝对路径链接；`_review/` 被 `.gitignore` 排除，远端拿不到原始证据。`requirements/evidence/README.md` 自己也承认“远端克隆不会自动取得这些文件”。
- 文档矛盾：
  - README 说 1650 题；实际工作区 1500、HEAD 1623、运行时 695。
  - `TASKS.md` 说 18 张关系表；README 说 17；实际 17 个 `@Entity`。
  - `TEST_REPORT.md` 顶部仍是 1.7.8，当前交付 1.7.11。
  - `ROADMAP.md` 标题仍是 1.7.0。
  - `shared-prompt.md` 日期停在 2026-10-16。
  - `app/schemas/.../2.json` 导出 DB version=2，代码 `StudyDatabase` 是 version=1，且没有 Migration。

#### P1：题稿索引与版本状态不可回答

- `drafts/task-quizzes/task-id-map.json` 只有 34 条映射（note 自述），磁盘有 234 个唯一 taskId → 200 个目录无映射。
- 同一 node 最多 7 个日期目录（`math-008` 7 份、`cs-097` 6 份、`english-134` 5 份）；版本靠目录名 `-r2`，没有 reviewer、status、revisionOf 字段。
- 139 份入 App 的卷里，只有 5 份有学科级复核备注，其余是“结构合格，未逐题做学科验收”（[build_horizon_quizzes.py:18-27](../tools/build_horizon_quizzes.py#L18-L27)）。

#### P1：发布/版本治理

- 版本号手写在 `app/build.gradle.kts:14-15`、`dist/manifest.json`、README、各 remediation 文档；无 tag、无 release note、无版本递增脚本。
- `dist/YanXu.apk` 被 `.gitignore` 排除；clone 后不能直接安装；README 说的“当前 1.7.11 自用 Release”只在作者机器上成立。
- 更严重：本次 APK 构建于 10:29，`task_quizzes.json`/`TaskQuiz.kt` 在 10:46 又被修改；APK 内是 1623 题的旧 asset，工作区是 1500 题的新 asset。`dist/manifest.json` 与源码不是同一份。即使这 1500 题当前不被主流程使用，这也是“交付物 != 源码”的发布完整性问题。

#### P1：测试门禁不足

- 本轮强制重跑：**199 个 JVM 用例、0 失败**；lint **0 error / 34 warning**；`check_quiz_rework` **150/150**。这些是真实通过，不应否定。
- 但 `app/src/androidTest` 有 20 个类/96 个用例，最新 1.7.11 只跑了 **5 个**（`Deep1711RepositoryTest`）；14 个类用 `Assume`，在真机上会跳过。
- 最关键的路径没有测试：首装是否绑题、结果页是否用 `saved.selections`、完成证据是否认新书签、改小步设置是否保留 startDate、应用小测是否推进掌握度、所有可见任务是否都有卷。
- `Deep1711RulesTest` 的覆盖断言只要求 `matched.isNotEmpty()`，100 个任务只有 1 个有卷也能过；UI 测试大量用 `TaskQuizBindingFixture` 假卷，证明“能显示 5 题”，不证明真实题卷正确。
- 仓库里 `app/build/test-results` 还残留 1 个 `ClassNotFoundException` 的旧 XML；它是构建重定向导致的本地残留，不是本轮 199 用例的结果，但会误导协作者。`app/build` 被忽略，不能作为交付证据。

#### P1：法律与隐私

- 无 LICENSE，公开仓库默认保留所有权利。
- `requirements/shared-prompt.md` 含真实本科学校、专业排名、目标院校/备选院校；`personal_timetable.json` 含真实教室号（A-405、信远 I-221）和学校域名；`Models.kt` 默认学校“上海交通大学”。
- `app/src/main/assets/network-original.pdf` 是 5MB 的出版社原 PDF，随仓库分发有版权风险。
- 这些对“个人私有仓库”是隐私，对“公开/团队仓库”是 P1 合规问题。

#### P2：工程卫生

- 无 `.gitattributes`，Windows 换行会产生噪音；无 LFS，5MB PDF、46 张截图、2MB 生成 JSON 都在普通 blob。
- 脚本硬编码 `F:/android-toolchain/sdk`、`C:/Program Files/...jdk-17.0.20.101-hotspot`、`F:/yanxu-build/743691007`、`emulator-5554`、AVD 名 `yanxu-test`；macOS/Linux 无法复用。
- 无 `local.properties.example`、无 CONTRIBUTING、无新人清单；`GIT_WORKFLOW` 的“换电脑”只写“按 README 配置 JDK/SDK”。
- `git_backup_check.py` 只检查已暂存文件，不扫描未跟踪/工作区；对当前 229 个未跟踪文件完全不可见。

### 3.3 三人团队最优先的 8 项改造

1. **补入库**：`62dcc25` 已推送；把 70 个 task-quiz 目录（216 文件）和 4 个 `tools/audit_1711` 文件入库或明确排除；在生成脚本开头加“工作区脏则拒绝生成”。这是 0.5 天、收益最高的动作。
2. **建 CI**：`testDebugUnitTest` + `check_quiz_rework.py` + `git_backup_check.py` + JSON 校验 + “重新生成 asset 后 git diff 为空”。CI 是分支保护的前提。
3. **让出包可复现**：`local.properties.example`；签名改为 `YANXU_KEYSTORE` 必填、缺省只出 debug；`package_validation.py` 参数化 SDK/build-dir/baseline；设备脚本去掉固定端口/AVD。
4. **分支保护 + 最小评审**：main 禁直推，`feat/*`/`quiz/*` 分支，PR 模板写“改了什么/证据/未验证项”，CODEOWNERS 按 app/drafts/requirements 分派。
5. **补 LICENSE + CONTRIBUTING**：明确代码/题稿/教材PDF的授权边界；写清 JDK/SDK/keystore 三步、单测命令、题稿三件套流程。
6. **文档收拢**：`docs/INDEX.md` 标 current/superseded；根目录一次性审查稿移入 archive；修 149 处绝对路径；同步 1650/1500/1623、18/17 表、TEST_REPORT/ROADMAP。
7. **题稿状态机**：`task-id-map` 从 manifest 自动生成覆盖 234/234；manifest 增 `status/reviewer/revisionOf`；review.md 加复核人/日期/范围；同 node 重复出卷 CI 报警。
8. **版本与产物治理**：版本号单点来源；发布打 tag + release note；生成 asset 由 CI 校验可重建；删除/解释 schema 2；加 `.gitattributes`。

## 4. 内容与测试专项

### 4.1 题库规模到底是多少

同一套内容存在四个口径：

| 口径 | 数量 | 用途 |
|---|---:|---|
| 工作区 `task_quizzes.json` | 1500 题 / 150 节点 / 每节点 10 题 | 结构最新，但主流程未使用 |
| HEAD `task_quizzes.json` | 1623 题 / 150 节点 / 10-11 题 | `dist/YanXu.apk` 实际打包的版本 |
| `horizon_task_quizzes.json` | 139 卷 / 695 题 / 82 节点 | **运行时真正使用的任务卷** |
| README/元数据描述 | “1650 题、150 道应用题” | 与实际 1500/600 或 1623/108 都不符 |

`task_quizzes.json` 顶部描述仍写 1650 道（[task_quizzes.json](../app/src/main/assets/task_quizzes.json#L4)），实际 `applied:true` 是 600，不是 150。版本号仍是 2，尽管内部称“v3 改造”。

### 4.2 抽样发现的明确内容错误

本轮抽样 32 题，答案键大多正确，但已绑定卷中存在可复现的解析/表述错误：

| 题号 | 问题 | 影响 |
|---|---|---|
| `h6-2027-01-01-math-001-r2-q1` | 解析说把 `[1,3]` 改成 `(1,3)` 会“多出边界外的整段”；实际只是去掉两个端点 | 学生学到错误的集合关系 |
| `h6-2027-01-01-math-001-r2-q2` | 解析写“`3+5+5=14`”，算术错误；推导也不能得到 `x≤7` | 错项解释不可信 |
| `h6-2027-01-01-math-001-r2-q3` | 解析说 `(0,2)` 是 `|x|<1` 的解；`|x|<1` 是 `(-1,1)` | 中心点/半径讲错 |
| `h6-2026-10-26-cs-097-1-q2` | 2GHz 相比 500MHz 是 4 倍，不是“多一个数量级” | 量级概念错误 |
| `h6-2027-01-26-math-050-s0-q4` | 解析说错项“算的是 BA 的形状”；BA 是 3×3，选项是 2×2 | 矩阵维度讲错 |
| `h6-2026-10-28-cs-118-1-q1` | 答案说“每一层”加首部；物理层只传比特，不加首部 | 封装层次过宽 |
| `h6-2026-10-25-english-129-r2-q5` | 考“先遮住释义”等学习习惯，不需要词汇/词性/词根 | 不能证明当前词汇知识 |

这些问题**全部能通过结构校验**：5 题、4 个不同选项、答案下标合法、解析非空。`check_quiz_rework.py` 是结构闸门，不是学科闸门。

### 4.3 测试可信度

| 指标 | 数值 |
|---|---:|
| JVM 测试类 | 21 |
| JVM 用例 | 199（本轮 0 失败） |
| JVM 断言 | 812 |
| androidTest 类 | 20 + 1 fixture |
| androidTest 用例 | 96 |
| androidTest 断言 | 392 |
| 最新版本实际跑的 androidTest | 5 |
| 使用 `Assume` 的 androidTest 类 | 14 |
| `unitTests.isReturnDefaultValues` | true |

**最强的测试**：`FoundationHorizonTest` 30 项、`PlannerTest` 21 项、`DailyScheduleTest` 11 项、`QuizIdentityTest` 9 项；排程不变量、书签推进、题目标识、复习间隔都有覆盖。

**最危险的空白**：

1. 首装是否绑题（P0）。
2. 结果页是否使用 `saved.selections`（P1）。
3. 完成证据是否认刚填的 `bookUpdate.locator`（P1）。
4. 改小步设置是否保留 `startDate`（P1）。
5. 应用小测是否推进掌握度（P1）。
6. 所有可见任务是否都有 5 题（只断言“至少一份”）。
7. 资产/题稿/catalog 是否同步（70 份未导入、70 个目录未跟踪、描述漂移都不会报错）。
8. UI 测试大量用假卷，真实题卷错误不会被发现。

### 4.4 评分

- 题库内容质量：**6/10**（结构 9，事实/解析 6，覆盖/绑定 4）。
- 测试可信度：**4/10**（数量够，关键风险没守住）。
- 内容与测试加权：**5.0/10**。

## 5. 全部问题清单（按严重度）

> P0 = 直接让核心闭环不可用/团队交付不可复现；P1 = 高概率造成错误记录、信任损失或协作阻塞；P2 = 明显的体验/维护/质量问题。  
> 这是“显著问题”清单，不包含纯风格偏好。

### P0

| ID | 问题 | 证据 | 影响 |
|---|---|---|---|
| P0-01 | 新装后没有任务绑定五题 | `Onboarding`→`plan`；`bindScheduledQuizzes` 只在 `planFoundation` | 首日“做五题”不可用；只有手动点“更新全程基础计划”才修好 |
| P0-02 | 测评开始时 123/150 题库节点未跟踪；测评中提交并推送 `62dcc25`，但另有 70+ 个 task-quiz 目录未跟踪 | 测评开始：`git status` 198 `??`、338 文件；最后检查：82 条目、229 文件；`origin/main` 已到 583859d | 换机/clean/磁盘故障即丢未跟踪题稿/脚本；远端题稿仍不完整 |
| P0-03 | 出包依赖仓库外 keystore、baseline APK、设备日志 | `app/build.gradle.kts:21`；`package_validation.py:21-40`；`.gitignore:32` | clone 后无法复现 Release |
| P0-04 | 无 CI / PR / 分支保护 / tag / LICENSE | 无 `.github`；15+ 提交单作者直线 main；无 `LICENSE` | 多人并行无闸门；法律上无授权 |
| P0-05 | 生成脚本读磁盘 vs 读 Git 索引不一致 | `generate_quizzes.py:12` 用 `rglob`；`build_horizon_quizzes.py:27-34` 用 `git ls-files` | 新克隆者重生成会覆盖 70 个未跟踪题稿；这些题永远进不了 App |

### P1

| ID | 问题 | 证据 | 影响 |
|---|---|---|---|
| P1-01 | 结果页丢失本次选择，正确题被判错 | `TaskQuizPanel.kt:33-34,136`；`TaskQuizzes.kt:148` | 每次看结果都得到错误反馈 |
| P1-02 | 完成证据不认刚填的书签 | `Repository.kt:230,237`；`FinishTaskDialog.kt:43`；`TaskScreen.kt:219` | 第一天提交被卡 |
| P1-03 | 改小步设置重置成长起点 | `StudyProgramEditor.kt:33`；`StudyProgram.kt:10-20` | 达标天数清零、目标回落 |
| P1-04 | 默认 180 分钟导致成长永不发生 | `Onboarding.kt:25,50,88` | 卖点失效 |
| P1-05 | 考试日/一轮截止日/教材年份三处不一致；改考试日不改计划终点 | `Models.kt:6`；`FoundationHorizon.kt:65,245,270,505-515`；`Onboarding.kt:45` | 倒计时/计划可能错一年 |
| P1-06 | 五题覆盖 97/370；68 个知识点无 horizon 卷；1500 题主库未使用 | `1.7.11-plan-match.json`；`TaskQuizzes.kt:253-254`；`Repository.kt:23` | 约 2/3 可见任务无题 |
| P1-07 | 应用小测不推进掌握度 | `TaskQuizPanel.kt:97`；`TaskScreen.kt:123`；`Planner.kt:125-148` | 客观应用证据形同虚设 |
| P1-08 | 完成与次日重排分事务，失败后“已完成却报错” | `TaskScreen.kt:270-274`；`Repository.complete`/`plan` | 用户无法重试/撤销 |
| P1-09 | 完成/成绩不可撤销，统计无法修正 | `Repository.complete`；无编辑 attempt UI | 误填一次永久污染掌握/复习 |
| P1-10 | 纸书下一节填 0 被拒绝 | `TaskPolicy.kt:51`；`FinishTaskDialog.kt:43`；`Repository.kt:237` | 被迫填假题号 |
| P1-11 | 错题到期日是明天，当天复盘默认看不到 | `Repository.kt:310`；`ReviewScreen.kt:135` | 以为错题没记上 |
| P1-12 | 断更几天静默删除预排，无欠账汇总 | `TaskRollover.kt:100-110,124-129`；`Repository.kt:147` | 计划凭空前移，信任受损 |
| P1-13 | 题库元数据 1650/150 与实际 1500/600 不符；版本号仍 2 | `task_quizzes.json:4`；抽样统计 | 内容不可复现 |
| P1-14 | 已绑定卷存在 7 处解析/范围错误 | 上表 7 个题号 | 学生学到错推导 |
| P1-15 | 测试没有守住核心风险；最新只跑 5 个 androidTest | 199 unit/96 android；`Deep1711RulesTest` 弱断言；`TaskQuizBindingFixture` 假卷 | 缺陷可在“测试通过”下存在 |
| P1-16 | 签名口令硬编码；release 依赖个人证书 | `app/build.gradle.kts:22` | 公开仓库暴露口令；换机断升级链 |
| P1-17 | 真实个人信息 + 5MB 出版社 PDF 入仓 | `shared-prompt.md`；`personal_timetable.json`；`network-original.pdf` | 隐私/版权风险 |
| P1-18 | schema 2 与代码 version 1 不一致，无 Migration | `StudyDatabase.kt:70`；`app/schemas/.../2.json` | 未来升级/恢复可能崩 |
| P1-19 | `task-id-map` 34/234；同 node 多版本无状态 | `task-id-map.json:4`；目录统计 | 无法回答“哪份是当前卷” |
| P1-20 | 文档矛盾/过期；149 处绝对路径链接 | README/TASKS/TEST_REPORT/ROADMAP；352 md 统计 | 新人无法定位真相 |
| P1-21 | APK 与源码不一致（10:29 构建，11:00 本地提交 1500 题 v3） | `dist/manifest.json` builtAt；APK 内 1623 题；`62dcc25` 为 1500 题 | 交付物不等于当前源码 |
| P1-22 | 启动初始化失败会永久停在加载页 | `StudyViewModel.kt:42,48-52`；`Root.kt:90` | 坏 profile/assets/计划冲突时没有重试、导出或修复入口 |
| P1-23 | 词汇题正确项恒为 A，选项不打乱 | `TaskQuizzes.kt:21-23,29-32` | 5 题里 2–3 题可蒙 A，违背“实际考查” |
| P1-24 | 词汇题在 horizon 卷中全为 `applied:false`，138/139 只有 1 道多选 | 抽样统计；`horizon_task_quizzes.json` | 没有“应用小测”证据，3 单选+2 多选口径不成立 |

### P2

| ID | 问题 | 证据 |
|---|---|---|
| P2-01 | 未来开始日首页主按钮必失败 | `TodayScreen.kt:75-81`；`StudyViewModel.kt:112` |
| P2-02 | 手机管控挡相机/相册/DocumentsUI | `FocusPolicy.kt:13-19` |
| P2-03 | 计时把进程中断时间算学习 | `StudyTimerService.kt:57-63` |
| P2-04 | “全部”续学提示与实际不符 | `TodayScreen.kt:162-165`；`TaskRollover.kt:48` |
| P2-05 | 拖动失败提示不存在的“临时超额”勾选 | `PlanScreen.kt:62-67`；`Repository.kt:327` |
| P2-06 | 状态文案矛盾 | `Components.kt:108-109` |
| P2-07 | 通知点开可能新建 Activity | `AndroidManifest.xml:19`；`TaskRolloverWorker.kt:49` |
| P2-08 | 非今日页无计时指示 | `Root.kt:80`；`TodayScreen.kt:206` |
| P2-09 | 大字号只适配今日页 | `TodayScreen.kt:58-60` |
| P2-10 | 缺趋势/搜索/手动任务/批量/跨设备/Widget | 全局 |
| P2-11 | 备份手动、ZIP 明文、7 天提醒 | `TodayScreen.kt:95-100` |
| P2-12 | 引导不能把考试日标为已确认 | `Onboarding.kt:74,87-88` |
| P2-13 | 首装自动套作者课表 | `Repository.kt:34-38` |
| P2-14 | 390KB JSON 主线程解析；PDF 大位图 | `LocalMaterialPanel.kt:22`；`PdfMaterialDialog.kt:46-50` |
| P2-15 | 30 秒重排循环 | `StudyViewModel.kt:39,89-95` |
| P2-16 | 全程重排无差异预览 | `PlanScreen.kt:46,181` |
| P2-17 | 旋转/重建丢弹窗和表单 | `TaskScreen.kt:57-68,331-334` |
| P2-18 | 嵌套任务返回直接退出路由 | `TaskScreen.kt:48,119` |
| P2-19 | 当天错题默认筛选看不到 | `ReviewScreen.kt:135` |
| P2-20 | 补记时间一律写今天 | `TaskScreen.kt:180-183` |
| P2-21 | 复盘重做多写未包事务 | `ReviewScreen.kt:212-214` |
| P2-22 | 默认政治开始日被提前到学期末 | `FoundationHorizon.kt:635-639` |
| P2-23 | 题库选择排除 a1–a3 中等应用题 | `QuizBank.questions` graded 分支 |
| P2-24 | 正确答案为最长项 802/1200，位置线索偏强 | 抽样统计 |
| P2-26 | `unitTests.isReturnDefaultValues=true` | `app/build.gradle.kts:37` |
| P2-27 | Hardcoded 中文 UI 字符串，无 strings.xml/i18n | 369 处 `Text("` |
| P2-28 | 无 minify/ProGuard；APK 17MB | `app/build.gradle.kts` 未启用 minify |
| P2-29 | `git_backup_check.py` 只查暂存区 | `git_backup_check.py:19-35` |
| P2-30 | 无 `.gitattributes`/LFS；5MB PDF、46 截图 | `git ls-files` 统计 |
| P2-31 | confirmed-day 保留已删除任务 id，稀释完成率/成长 | `TaskPolicy.kt:120-124`；`StudyProgram.kt:12-17` |
| P2-32 | 备份导出直接截断目标 Uri，失败会毁掉旧备份 | `BackupManager.kt:64-71` |
| P2-33 | restore 在事务内重跑 `initialize()` 修复，不是字节级还原 | `BackupManager.kt:210-214`；`Repository.kt:39-101` |
| P2-34 | 死代码/死资产：`QuizBank`/`AppliedQuiz`/`ReadingQuiz` 无运行时调用 | `Repository.kt:23`；全项目 grep |
| P2-35 | `mergedWrongResolved` 忽略无日期的未解决行 | `TaskQuizzes.kt:84-91` |
| P2-36 | `TaskRolloverWorker` 对任何异常无限 `Result.retry()` | `TaskRolloverWorker.kt:25` |
| P2-37 | 通知未发出也消耗狠话文案 | `TaskRollover.kt:119-122` |
| P2-38 | 删除课程不删附件；相机缓存失败残留 | `PlanScreen.kt:279`；`Repository.kt:340-353,375` |
| P2-39 | BackupRules 不校验 politicsStart/reviewIntervals/task.status 等 | `BackupRules.kt:13-34` |
| P2-40 | 计划导入唯一键只查“自定义”，确认后才被 SQLite 拒绝 | `BackupManager.kt:276`；`Models.kt:10` |
| P2-41 | 图片附件内存峰值高，OOM 不在 `catch(Exception)` | `Repository.kt:273-293,369-380` |
| P2-42 | 计时 flush 无异常处理，任务被删后 ticker 静默终止 | `StudyTimerService.kt:57-72` |
| P2-43 | `readBounded` 在 `read()==0` 时可能死循环 | `BoundedInput.kt:7-15` |
| P2-44 | `saveNode` 不校验 subjectId/count/order | `Repository.kt:355-359` |
| P2-45 | 无依赖锁定/校验和；buildDir 随绝对路径 hash 变化 | `build.gradle.kts:11-18`；`libs.versions.toml` |

## 6. 修复路线（按投入产出）

### 第一阶段：1–2 天，先恢复“个人每天能用”

1. **首装绑题**：在 `plan` 生成当天任务后调用 `bindScheduledQuizzes`，或 onboarding 保存后直接 `planFoundation`；焦点卡加“生成题卷”直达。
2. **结果页用 `saved.selections`**：修 `TaskQuizPanel` 的 `selections` 初始化；回归测试加一条“提交后逐题对错与头部一致”。
3. **证据顺序**：`Repository.complete` 认 `bookUpdate.locator`；失败时展开“无照片说明”。
4. **成长起点**：`StudyProgramEditor` 保留 `previous.startDate`；onboarding 默认 ceiling 留增长空间。
5. **纸书 0 题号**：允许 0，只拒绝空/负数；补一条“上一节完成后下一节填 0”的测试。

### 第二阶段：3–5 天，恢复内容与计划可信度

6. **补 68 个知识点的任务卷**，或给 `task_quizzes` 明确的兜底策略；至少让每个已排任务有 5 题。
7. **修 7 处已确认解析错误**；对 139 份绑定卷做一次独立复算。
8. **统一时间锚点**：一轮截止日改为档案字段，或明确写死；改考试日期时提示“计划终点不变”。
9. **完成+重排同事务**，或把重排失败降级为“完成成功、排程失败”。
10. **错题当天可见**：结果页给“刚错的题”，复盘默认“今天新增+到期”。

### 第三阶段：1–2 周，团队可协作

11. `62dcc25` 已推送；继续入库 216+ 个 task-quiz 文件 + 4 个 tools；生成脚本加脏工作区门禁；CI 跑 test + quiz check + JSON 校验。
12. 参数化构建/出包；`local.properties.example`；签名改为环境变量必填；baseline 走 LFS 或外部获取说明。
13. main 分支保护 + PR 模板 + CODEOWNERS + LICENSE + CONTRIBUTING。
14. `docs/INDEX.md`；修 149 处绝对路径；同步 1650/1500/1623、18/17、TEST_REPORT/ROADMAP。
15. 题稿 manifest 增 `status/reviewer/revisionOf`；`task-id-map` 自动生成 234/234。

### 第四阶段：产品决策，不是修 bug

16. 是否支持多人使用？如果要，必须新增账号/多档案/同步/冲突解决；当前离线单用户架构不适合硬加。
17. 是否继续维护 1500 题主库？如果主流程只用 horizon 卷，应删除或明确标为“备用题库”，不要让 README 继续用 1650 宣传。
18. 是否公开发布？如果要，先处理 LICENSE、出版社 PDF、个人信息、签名密钥与 Play 政策。

## 7. 评分明细

### 个人自用（权重）

| 维度 | 权重 | 分数 | 理由 |
|---|---:|---:|---|
| 首次上手 | 10% | 6 | 引导顺，但默认 180 无成长、课表静默套用、首日无五题 |
| 日常效率 | 15% | 6 | 焦点卡/固定底栏好；暂停语义、切任务静默计时、清单在首屏下 |
| 学习闭环 | 20% | 5 | 首日断题、结果页错、应用证据不推进掌握、完成不可撤销 |
| 计划可信度 | 15% | 6 | 排程引擎强；日期锚点、静默跳过、全程重排无预览 |
| 内容覆盖 | 15% | 4 | 97/370 匹配、68 节点无卷、1500 题未用 |
| 数据安全 | 10% | 8 | ZIP/SHA/路径/安全副本强；手动、明文、7 天提醒 |
| 交互与可访问 | 10% | 5 | 大字号只今日页、旋转丢表单、状态词矛盾 |
| 情感/激励 | 5% | 7.5 | 100+100 文案、去重、价值观一致 |
| **加权** | **100%** | **5.8** | |

### 团队协作（权重）

| 维度 | 权重 | 分数 | 理由 |
|---|---:|---:|---|
| Git 卫生/分支 | 15% | 3 | 12 提交单作者直线 main；无 tag/PR/保护 |
| 构建/发布可复现 | 20% | 2 | keystore/baseline/设备日志在仓库外 |
| CI/测试门禁 | 15% | 3 | 无 CI；最新只跑 5 个 androidTest |
| 文档/知识管理 | 15% | 3 | 58+14 份无索引；149 绝对链接；多处矛盾 |
| 内容协作 | 15% | 5 | 题稿规范可执行；索引 34/234、70 份未导入、70 个目录未跟踪 |
| 许可/合规 | 10% | 2 | 无 LICENSE；个人信息；出版社 PDF |
| 产品多用户 | 10% | 1 | 单例用户、无账号/联网/合并 |
| **加权** | **100%** | **2.7** | |

### 工程质量与内容/测试

| 维度 | 分数 | 主要依据 |
|---|---:|---|
| 工程质量 | 5.4 | 纯引擎/测试好；Repository 382 行、FoundationHorizon 802 行、部分事务、迁移隐患、发布工程弱 |
| 内容质量 | 6.0 | 结构强；覆盖 82/150；7 处已确认解析错误；元数据漂移 |
| 测试可信度 | 4.0 | 295 用例/1204 断言，但关键风险无有效断言，UI 用假卷 |
| 内容与测试加权 | 5.0 | |

## 8. 本轮实际执行与未验证

**实际执行**

- `:app:testDebugUnitTest --rerun-tasks`：**199 tests, 0 failures, 0 skipped**（21 个 XML，构建目录 `F:/yanxu-build/743691007`）。
- `:app:lintDebug`：**0 error, 34 warning**；主要是 `GradleDependency` 12、`UseKtx` 11、`ApplySharedPref` 6、`AndroidGradlePluginVersion` 2、`DataExtractionRules` 1、`UnusedAttribute` 1。
- `python tools/check_quiz_rework.py`：**150/150 节点，1500 题，简单 300 / 中等 750 / 困难 450**。
- APK 核对：`dist/YanXu.apk` 内 `task_quizzes.json` 为 1623 题；工作区为 1500 题；APK 内 DB `RoomOpenDelegate(version=1, identityHash=9a59dc...)`，与源码 `StudyDatabase version=1` 一致；schema 2 不在 APK 内，但仓库里存在。
- Git：测评开始 HEAD `9e8f715`，`origin/main` 同 SHA；测评过程中本地新增 `62dcc25`，本报告 `583859d` + 后续状态更新，均已推送，`origin/main` 包含本报告；最后检查时工作区有 1 个已暂存文件、229 个未跟踪文件（82 个状态条目）。

**未验证（不得当作通过）**

- OPPO 真机、Android 16、TalkBack、1.3×/2× 字号、真实横屏、键盘遮挡。
- 通知是否准时、WorkManager 厂商后台、重启后的计时/管控恢复。
- 手机管控期间相机/相册/DocumentsUI 的实际拦截（按允许列表推断，未真机）。
- PDF 双指缩放/拖动、5MB PDF 首次打开耗时、低端机 OOM。
- 进程强杀后计时补记的实际幅度。
- `dist/screenshots/polish-*`、`today.png` 等旧截图与 1.7.11 的一致性；它们不能作为本轮界面证据。
- `package_validation.py` 未运行；`dist/manifest.json` 自述 `packageValidation: false`。

## 9. 一句话总结

**研序已经有一套值得保留的“学习操作系统”骨架：确定性排程、离线隐私、诚实证据、备份校验和大量边界测试。但它现在还不是一个可以托付的每日工具，更不是一个可以交给团队的项目资产。** 先把首装五题、结果页、证据顺序、成长起点这四处修好，个人自用可以从 5.8 到 7.5；再把 197 个未跟踪文件、CI、可复现出包、LICENSE 和文档索引补上，团队协作才能从 2.7 到 5 以上。
