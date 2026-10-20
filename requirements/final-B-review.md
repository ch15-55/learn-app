# 研序 2.0.12 独立只读复核（B 轮）

日期：2026-10-20。复核人：独立只读复核 B 轮（不改 App 源码、不跑 Gradle、不构建、不启动/重启 AVD、不运行 adb、不启子代理）。

## 0. 审查身份与边界

| 项 | 实际值 |
|---|---|
| 冻结基线（源码） | 本机 main `4b3b02cf0b1c5e8134bcca2c76e2c558e457613f`（"fix(ui): 知识点选择器「确定」后关闭对话框；重写 W01–W05 用例的滚动与定位；新增墙钟对账与缺稿口径审计"） |
| 远端 origin/main | `fbcc65f2bc9ac6d31c5eed7c48c57862eb45970f`（**落后本地 2 个提交**：`524e2d2`、`4b3b02c` 未推送） |
| 本轮 worktree / 分支 | `F:\学习app-final-review-b` / `codex/final-review-b-20261020`（从 `4b3b02c` 建，干净） |
| 源码版本 | `app/build.gradle.kts`：`versionName = "2.0.12"` / `versionCode = 55` |
| dist 实际包 | `dist/YanXu.apk`：**2.0.11 / versionCode 54**，19,050,607 字节，SHA-256 `6fa291abce5a2f5b3444aea244c1c2817c6005c85538b4d877c57ed4330af53c`（本轮只读复核，字节与哈希与 `dist/manifest.json` 完全一致） |
| A 的候选文档 | `requirements/final-A-candidate.md` **不存在**（未提交，任何分支都没有）。按任务书不等，先以 `4b3b02c` 为冻结输入 |
| A 在途未提交改动 | `ClosureW01W05UiTest.kt`、`ui/WrongBankScreen.kt`、`ui/TaskScreen.kt`、`ui/BookProgressPanel.kt`、`ui/Components.kt`（工作区，未提交）。**我未改、未暂存、未提交它们**；仅只读查看以避免重复劳动 |
| 交付时 main 的位置 | 复核期间 main 被 A 推进到 `d2b920b`（"backup: checkpoint 上一会话未提交的错题本筛选 testTag 与 W01–W05 用例定位改动"）。**我的结论仍以 `4b3b02c` 为冻结输入**；`d2b920b` 的差异见第 9 节（一次定向候选复核） |

权重固定：学习闭环 3 / 可靠性 2.5 / AI 2 / 舒适度 1.5 / 证据 1。**我没有运行完整使用链路，不替新包打精确分，也不继承 2.0.6 的旧 5.0 分。**

---

## 1. B1：三个 UI 链路的实现 / 测试是否匹配需求

### 1.1 W01（英语任务 → 卡住 → 生词本 → 回原任务）

实现侧逐点核对，全部对得上：

- `ui/LearningExtras.kt:370-372`：`isEnglish && onOpenVocab != null` 才渲染「查看英语生词」——回调不接就不显示按钮，不会"点了无事发生"。
- `ui/TaskScreen.kt:364-374`：`StuckDialog` 的 `onOpenFormula / onOpenBookmark / onOpenVocab / onOpenHub` **四个回调全部接了真实入口**（公式速查、书签面板、生词本、工具盒 tab5），没有漏接。
- `ui/LearningExtras.kt:333`：`isEnglish = node?.subjectId == "english"`。测试用的 `english-129` 在 `app/src/main/assets/curriculum.json` 里**确实存在**且 `subjectId = "english"`（150 个节点，english 15 个），所以这条用例不会因"节点缺失"被误判成非英语。
- `ui/VocabBook.kt:55`「语境生词本」、`:58`「关闭」齐全；测试断言任务未 `finished()`、`attempts` 为空，与实现一致。

### 1.2 W04（第 45 节点可搜可选、确认后筛选真实限定）

- `ui/WrongBankScreen.kt:248`：`onConfirm = { nodeFilter = it; nodePickerOpen = false }`——**确认后关闭**（这正是 `4b3b02c` 修的真实产品缺陷，冻结基线已包含修复）。
- 节点列表 `s.nodes.filter { 有错题 }` 全量呈现，**没有 take(40)**；可搜索（`NodePickerDialog.kt:471-478` 按标题/书名/科目过滤）；空结果有明确提示「没有匹配「$query」的知识点」。
- 筛选真实生效：`engine/WrongBank.kt:131-145` 的 `WrongFilter.matches` 对 `subjectIds / nodeIds / errorTypes / personalDifficulty` 逐维度取交集，`wrongPool` 再按状态过滤——不是只改文案。
- 考前篮子的 `nodesWithWrong.take(20)`（`ui/WrongBankScreen.kt:311-324`）**不是静默截断**：同屏写明"上面只列了前 N 个；其余用下面的选择器挑"并给出完整选择器入口。

### 1.3 W05（完整规则落盘 / 清空 / 应用 / 旧格式兼容 / 真正进程重启）

- 落盘：`ui/WrongBankScreen.kt:433-443` 保存 `nodeIds / subjectIds / errorTypes / personalDifficulty / status` 完整规则（存规则，不存题目副本）。
- 旧格式兼容：`data/PersonalRecords.kt:89-193` 统一走可空 `SavedReviewFilterWire` 再补默认值，绕开了"Gson 直接读本类会把列表字段读成 null"的坑（`PersonalRecords.kt:54-56` 已写明该坑的历史来源）。
- 真正进程重启：`app/src/androidTest/.../ClosureW05RestartCheck.kt` 存在且分两阶段（`-e phase=save` → 外部 `am force-stop` + 重新拉起 → `-e phase=verify`），不把 `ActivityScenario.recreate()` 当进程重启；`requirements/acceptance-2.0.11-ui-and-english-scope.md:190` 记录该两阶段已在 release 包上跑过。

### 1.4 B1 小结

**确定问题 1 条（D1，见第 5 节）**，其余为待复现风险。W04 / W05 的实现与需求匹配，未发现漏接回调、父子双触发、数据 ID 丢失、静默截断、假保存。

---

## 2. B2：墙钟重排与内部未放入

### 2.1 四个时点不重放 —— 确认

`app/src/androidTest/.../WallClockReconciliationTest.kt:119-124` 固定同一份历史真实配置（课表 36 条 / 可用时段 21 段 / 学期起点 / 日预算 120 / 学习方案 180），**只改 `now`**，四个时点分别是 `today 09:00 / today 16:40 / today 19:30 / today+1 08:00`，时间通过 `planFoundation(from, now)` 注入，不改宿主时间、不占别人设备。✅

### 2.2 产品侧（PLAN06）修法核对 —— 成立

- 需求原文在 `requirements/app-acceptance-standard.md:41` PLAN06：「放不下的内容只内部保留，不在当前计划、提醒、欠账或缺口清单展示，也不误记完成。」
- 修法：①`GeneratedPlan` 拆出 `unplaced` 通道（`engine/Planner.kt:9-19`）；②`GentlePlanner` 把放不下的内容写进 `unplaced` 而不是 `notes`（`engine/GentlePlanner.kt:11、105-107、117`）；③`Repository.plan` 另写内部记录 `plan-unplaced:<日期>`（`data/Repository.kt:194-196`）；④今日页只展示 `plan-note` 并过滤掉"待安排："行、卡片改名「计划里的待办提示」（`ui/TodayScreen.kt:178-184`）。
- 全仓 grep 确认 `plan-note` **只有 `Repository.kt`（写）与 `TodayScreen.kt`（读）两处消费**，没有提醒 / 欠账 / 缺口清单的消费者；"不误记完成"由 `GentlePlanner` 只写记录、不写任务保证（放不下的内容不生成 `LearningTask`，也不可能被置为"已完成"）。✅

### 2.3 但设备端证据链断了一环 —— D2

`WallClockReconciliationTest` 的第二条用例 `unplacedContentStaysInternalAndIsNotShown` 在当前夹具下**必然失败**，因此 PLAN06 的设备端断言一条都没跑到（详见第 5 节 D2）。

### 2.4 "没有无去向的消失"这条断言的口径 —— D3

墙钟测试的 `lost` 判定把**任务侧身份**和**审计侧身份**放在两个命名空间里比（详见第 5 节 D3）。结果是：基础单元恒真、二轮巩固单元可能假失败，而且只看 id 集合、不看 `state/reason`，"内部记录里写了去向"与"去向理由正确"没有被分开验证。

### 2.5 其余断言 —— 齐备

- 无重复分配：同一任务最多一条时段（:134-135）。
- 不越窗：时段落在可用窗口内（:143-146）；不压课与课前课后缓冲（:148-152，`Planner.COURSE_BUFFER`）。
- 同日时段互不重叠（:155-160）。
- 学习状态保护：已完成任务重排后仍完成（:167-171）、作答记录一条不少（:172-174）、答题草稿一条不少（:175-177）。
- 预测计划与已发生事实分开：产品侧已用「（预测依赖：尚未完成）」标注（`engine/FoundationHorizon.kt:600-608`），本轮未新增欠账系统，也未把两者混成一种删除策略。✅

---

## 3. B3：缺稿映射与快照口径 —— **口径一致**

我用**独立脚本**（`requirements/evidence/final-b-20261020/check_mapping.py`，不 import 上游分析器、不改 A 的分析器与任何输出）从**原始扫描**（`_review/real-timetable-replay-2026-10-20/replay-208-lineage-{before,after}-coverage.tsv`）与**已提交映射**重算，逐项复现 `requirements/evidence/2.0.12-wallclock-and-mapping/coverage-audit.json`：

| 口径 | 延期前快照 | 延期后快照 |
|---|---|---|
| 扫描任务数 | 360（缺稿 242 / 已绑定 95 / 词汇待记录 23）✅ | 287（缺稿 228 / 已绑定 37 / 词汇待记录 22）✅ |
| 合法唯一单元 | 219 ✅ | 183 ✅ |
| 映射行数 | 219 ✅ | 183 ✅ |
| 双向覆盖 | 零遗漏（`unitsOnlyInScan=[]`、`unitsOnlyInMapping=[]`、`orphanTasks=[]`）✅ | 零遗漏 ✅ |
| affectedTasks 逐行一致 | 无 mismatch，Σ=242=缺稿数 ✅ | 无 mismatch，Σ=228=缺稿数 ✅ |
| 复用分布 | {1:216, 2:1, 10:1, 14:1} ✅ | {1:178, 3:1, 10:1, 12:2, 13:1} ✅ |
| 按科目单元 | cs100/math43/cpp28/english29/politics19 ✅ | cs102/cpp28/english29/math2/politics22 ✅ |
| 跨快照差异 | onlyInBefore 44 / onlyInAfter 8 / 覆盖数变化 4 条（cpp-080#0 14→13、cs-107#0 2→12、cs-128#0 1→10、english-143#0 10→12）✅ | 同左 ✅ |

- **跨科目借卷 0**；同一单元跨轮次出现 4 个（延期前）/ 5 个（延期后），全部是"基础 + 二轮巩固"同节点同小节、靠轮次列区分——这正是 2.0.9/2.0.10 引入的"内容身份 vs 调度身份"分层，**不是**跨轮次借卷。
- 242 与 219 **不是两个口径打架**：242 是任务口径，219 是去重后的单元口径，两者由同一份扫描得出，等式成立。228/183 来自**另一个快照**，只做差异说明，不相减判丢任务。**不需要重写文档，不需要重跑设备。**
- 唯一表述提示（非问题）：`coverage-audit.json` 里 `unitsCoveringMoreThanOneTask[].unitId` 用规范化 id（如 `cpp-080#0`），`unitIdsAppearingInSeveralUnits` 用内容 id（如 `cpp-080#0#keep`），同一批单元在两个字段拼写不同，下游按 unitId 精确匹配会对不上。建议在字段名注明是哪一种身份。

---

## 4. B4：交付证据身份一致性

### 4.1 已核对一致

- `dist/YanXu.apk`：19,050,607 字节 / SHA-256 `6fa291ab…0af53c` —— 与 `dist/manifest.json` **完全一致**；manifest 写 `version 2.0.11 / versionCode 54 / buildType release / debuggable false`，签名 `aeed2376…6f3c61ec9`。
- 2.0.11 设备数字自洽：manifest `releaseDevice 21 / releaseDeviceFailed 3` ↔ 报告"UI 套件 10 例（7 通过 3 失败）+ 重放与 Deep177 11 例" = 21 例、3 例失败，一致。
- 2.0.11 的 3 例失败（W04 节点选择器 / W05 保存筛选 / W01 英语生词）在 `dist/manifest.json` 与 `requirements/acceptance-2.0.11-ui-and-english-scope.md` 中记录一致，且**没有被删、没有跳过、没有放宽断言**。

### 4.2 冲突与缺口（详见第 5 节 D4 / D5 / D6）

- 报告草稿把 `dist/YanXu.apk` 说成 2.0.12 / code55 —— 实际是 2.0.11 / code54。
- 草稿 §4「实测结果」指向 §5 的表格，但 §5 里**没有任何表格、日志路径或数字**。
- JVM 单测数字三处互相冲突：2.0.10 与 2.0.11 的 manifest 都写 `71 classes, 508 tests`；2.0.11 报告写 `73 类 522 例`（并称 2.0.10 为 `73 类 518 例`）；报告自身的算式 `518 + 9 + 4 − 1 = 530 ≠ 522`。
- A 在途 `requirements/acceptance-2.0.12-wallclock-and-ui-closure.md` 仍是**未跟踪草稿**，不能作为新包已通过的依据。

### 4.3 必须保留的未验收项（不能算通过）

| 项 | 状态 |
|---|---|
| 真实 AI | W02/W03 走的是用例自建的**本地替身传输**（`ClosureW01W05UiTest.kt:550-557、658-665`），**不算真实 AI 通过**；真实模型调用仍无授权 Key |
| 英语两条基础线 | 写入端已通（`saveVocabularyScope / saveReadingScope / clearEnglishScope`）且 `scopeKnown` 已结构化校验，但**用户的完整词表与真题篇目清单仍缺**（manifest `englishScope.userInputStillMissing = true`），覆盖不能算通过 |
| 题稿 | 每任务一份 5 题的缺稿任务（242 / 228）尚未出齐；本轮只交映射与口径，不交题 |
| 真实速度 / 七天观察 | 未做，不快进 |
| 原 S03–S06 | `requirements/closure/evidence-index.md`：S03 附件恢复 / 选择器取消 / 恢复失败 / OCR **未跑**；S04 reboot 计时与第三方应用拦截**部分未跑**；S05 的 J2（卡住对话框）、J5（错题知识点筛选）**本轮纳入待补**；S06 性能 / 可访问性**全部未跑** |

### 4.4 打分

未实际运行完整使用链路，**不替新包打精确分**。按固定权重能给的判断是：学习闭环与可靠性的**代码层**证据齐、证据层仍有缺口（PLAN06 设备端断言未成立、2.0.12 无实际日志与实际包）；AI 维度因无授权 Key 维持未验收；舒适度与证据维度本轮无新增实测。

---

## 5. 问题清单（严格分三类）

### 5.1 确定问题（冻结源码 / 已有证据足以证明；交 A 修，B 不改代码）

**D1｜W01「到达真实书签区」的断言只匹配对话框标题，书签区内容默认折叠——冻结基线上这条用例会假绿**
- 位置：`app/src/androidTest/.../ClosureW01W05UiTest.kt:441`（`waitText("我的书签 · 接着读的位置")`）；`app/src/main/.../ui/TaskScreen.kt:378-383`；`app/src/main/.../ui/BookProgressPanel.kt`（`DetailDisclosure("我的书签 · 接着读的位置")`）；`app/src/main/.../ui/Components.kt`（`DetailDisclosure` 默认 `expanded=false`）。
- 反例：卡住对话框点「打开书签与下次位置」→ 弹出标题为「我的书签 · 接着读的位置」的 AlertDialog，其内部书签面板是**默认折叠**的 `DetailDisclosure`，屏幕上只有一行标题，**"接着读的位置"的字段并没有展开可见**。而断言只匹配那行标题文字 → **一个空壳对话框也能让用例通过**。用例注释写的是"页面上的'我的书签 · 接着读的位置'真的出现在屏幕上"，实际只验证了标题存在。
- 用户影响：从卡住入口进书签的用户，看不到任何书签内容，却以为已经打开了书签区。
- 最小建议：A 已在工作区用 `initiallyExpanded=true` 修好了产品侧（`TaskScreen.kt` / `BookProgressPanel.kt` / `Components.kt` 的在途改动），**请把断言同步加强**：除了标题，再断言折叠区已展开后的实际内容（例如「当前小节」或"接着读的位置"字段行可见），否则修完仍然假绿。

**D2｜`WallClockReconciliationTest` 第二条用例在当前夹具下必然失败，PLAN06 的设备端断言一条都没跑到**
- 位置：`app/src/androidTest/.../WallClockReconciliationTest.kt:209`（`assertTrue("这一轮应当有放不下的内容，否则这条用例没有意义", unplaced.isNotBlank())`）。
- 论证：`unplaced` 的**唯一**来源是 `GentlePlanner` 里 dueCandidates 分支（`engine/GentlePlanner.kt:103-108`）；`dueCandidates` 由 `s.reviews` 与 `s.wrong` 决定（`GentlePlanner.kt:36-37、43`）。本用例 `setUp` 执行 `app.database.clearAllTables()`，之后只播种课表 / 学期起点 / 档期 / 学习方案，**没有任何到期复习或到期错题**——`saveProgram(…, replan=false)` 只写一条 version（`data/StudyProgramSettings.kt:6-10`），`initialize` 不写 reviews，`applyPersonalTimetable` 在 `onboarded=false` 时也不排计划（`data/PersonalTimetable.kt:55`）。→ `dueCandidates` 为空 → `unplaced` 为空串 → 第一个断言失败。
- 反例（对照）：同需求的 JVM 用例 `app/src/test/.../LongBlockRegressionTest.kt:73-79` **播了** `reviews=listOf(ReviewSchedule("cs-097", day.toString()))`，所以它能过；设备用例缺的正是这条夹具。另外，"新学排不下"（`add()` 返回 0）走的是另一个分支（`GentlePlanner.kt:111-115`），结果被丢弃、不进 `unplaced`，所以只播新学也产生不出"放不下"内容。
- 连带影响：这条用例后面的断言（可展示说明不含"待安排"、内部记录无重复条目、今日页不出现「今天放不下的复习」与「待安排：」）**都在第一个断言之后，一条都没执行过**。A 草稿 §2.2「验证」行写的"设备端用例断言：…今日页不出现…"目前**没有成立过的执行记录**。
- 最小建议：在 `setUp` 里补一条到期复习并让当天额度被占满（照抄 `LongBlockRegressionTest` 的夹具），把"必须存在放不下内容"与"放不下内容不外泄"拆成两条断言；或者把断言改成"若有放不下内容则逐条校验不外泄"，并用另一条独立用例保证夹具里确实有放不下内容。

**D3｜"没有无去向的消失"这条断言用了两套身份命名空间，对基础单元恒真、对二轮巩固单元可能假失败**
- 位置：`app/src/androidTest/.../WallClockReconciliationTest.kt:164`：`val lost = placedUnits(previousSnapshot) - placed - auditedUnits(previousSnapshot)`。
- 论证：
  - `auditedUnits`（:103-104）取审计记录 `FoundationHorizon.AUDIT` 里所有 `ScopeRow.id`；而审计行**只由 foundation（基础）单元**生成（`engine/FoundationHorizon.kt:504-516`：`foundation.map { ScopeRow(unit.id, …) }`），二轮与二轮巩固单元**根本不在审计里**。
  - `placedUnits`（:90-96）取任务侧身份：基础任务 = task-identity 的 parentId = `单元` 字段 = `UnitSpec.id`（如 `cs-107#0`）；二轮巩固任务的 `单元` 字段是**内容身份** `<节点>#<小节>#keep`（`FoundationHorizon.kt:591、618、665`），与审计行里的**调度身份**（`UnitSpec.id` / `keepId` = `<track>#keep#<年>-W<周>`，`FoundationHorizon.kt:750-754`）不是同一个命名空间。
  - 后果一：基础单元上一轮在计划里 → 它必然出现在**上一轮**审计行里（审计覆盖全部基础单元，含"暂未安排"状态）→ 被减掉 → **这条断言对基础单元永远不会触发**。
  - 后果二：二轮 / 二轮巩固单元上一轮在计划里、这一轮没排上 → 它们不在任何审计行里 → 直接被算成"无去向的消失" → **误报**。
  - 后果三：测试只比对 id 集合，**不看 `ScopeRow.state` / `reason`**，所以"内部记录里写了去向"与"去向的理由正确"没有被分开验证。
- 用户影响：这条断言目前**证明不了**"没有无去向的消失"，却可能在合法的跨周重排上误报；两难都会让 A 难以判断该信哪边。
- 最小建议：把"去向"判定改成对**当前轮**审计行断言 `state == "暂未安排"` 且 `reason` 非空，并把任务侧与审计侧统一到内容身份（`<节点>#<小节>#keep`）；二轮 / 二轮巩固单元另按 `keepContentId` 口径比对。

**D4｜发行清单与 2.0.12 报告草稿把 `dist/YanXu.apk` 说成 2.0.12 / code55，实际包仍是 2.0.11 / code54**
- 证据：只读复核 `dist/YanXu.apk` → 19,050,607 字节、SHA-256 `6fa291abce5a2f5b3444aea244c1c2817c6005c85538b4d877c57ed4330af53c`，与 `dist/manifest.json` 的 `version 2.0.11 / versionCode 54` 完全一致；而 `requirements/acceptance-2.0.12-wallclock-and-ui-closure.md:167` 写"正式包：`dist/YanXu.apk`（版本 2.0.12 / code55）"。
- 定性：**不是"旧包坏了"，而是"还没出新包"**。按 `VERSIONING.md` 第 6 条，不能只改 manifest 把旧包写成新版本。
- 最小建议：出新包并核验（字节 / 哈希 / APK 内 versionCode / 签名）后再把这一行改成事实；在此之前报告只写"尚无 2.0.12 正式包"。

**D5｜2.0.12 报告草稿的"实测结果"没有实际结果**
- 证据：草稿 §4 写「实测结果（2.0.12 正式包，AVD `yanxu-205-review` / API33）……见第 5 节表格（数字取自本轮实际日志）」，但 §5「交付记录」只有 4 行，**没有任何表格、日志路径或数字**。
- 定性：按任务书口径记「**待 A 补实际结果**」——是缺证据，不据此判定虚报。
- 最小建议：出包后把 JVM 单测、设备套件（含 `WallClockReconciliationTest`）的实际数字与日志路径写进 §4/§5。

**D6｜JVM 单测数字三处互相冲突**
| 来源 | 数字 |
|---|---|
| `dist/manifest.json` @ 2.0.10（`f6212af`） | `71 classes, 508 tests, 0 failed, 0 skipped (JVM)` |
| `dist/manifest.json` @ 2.0.11（`086e0a3`、`fbcc65f`） | `71 classes, 508 tests, 0 failed, 0 skipped (JVM)`（**与 2.0.10 完全相同**） |
| `requirements/acceptance-2.0.11-ui-and-english-scope.md` §6 | `73 类 522 例，0 失败`（并称 2.0.10 为 `73 类 518 例`；新增 `EnglishScopeRecordTest` 9 例 + `QuizDraftCompatTest` 4 例、替换 1 例旧断言） |
| 报告自身算式 | `518 + 9 + 4 − 1 = 530 ≠ 522` |
- 定性：我不跑 Gradle，**不判定哪个数字为准**。但"2.0.10 与 2.0.11 的 manifest 数字完全相同、而该轮确实新增了 13 个用例"这两点指向 **manifest 的单测数字是从 2.0.10 沿用的**。
- 最小建议：2.0.12 的清单用**本轮实际跑出来的数字**，不要沿用 71/508；同时把 2.0.11 那条沿用问题在下一版清单里改正（历史报告保留历史身份，不批量替换）。

### 5.2 待复现风险（说明猜测与验证办法，不包装成产品失败，不用于扣分）

**R1｜`checkRowInPicker` 的"复选框必须在屏幕内"断言用的是滚动前的坐标**
- `ClosureW01W05UiTest.kt:329-341`：先 `checkBoxOf(it)` 取到节点（此时抓到 `boundsInRoot`），**之后**才 `scrollIntoView`，然后用**旧的** `check.boundsInRoot` 做屏幕内断言。`SemanticsNode.boundsInRoot` 是抓取时的快照。
- 什么时候会真出问题：搜索后目标行不是列表首行（当前用法是搜索到唯一一行，行在顶部，所以现用法不会触发）。
- 验证办法：构造一个搜索后仍有若干行、目标不在首行的场景；或把断言挪到滚动之后重新取节点。

**R2｜`tapButton` 用合并树 `onFirst().performClick()`，同名文案可能点错**
- `ClosureW01W05UiTest.kt:209-227`。当前 W01–W05 里最接近的一处是 W04/W05 的科目 chip「数学一」与错题本列表里的同名节点标题同屏。
- 验证办法：断点上打印该文案的候选节点数与 bounds，确认 `onFirst` 命中的是可点的 chip。

**R3｜W05 的"落盘规则"断言依赖 `snapshot().savedReviewFilters()` 这条读取路径**
- `data/PersonalRecords.kt:181-193` 走 `SavedReviewFilterWire`；若将来保存路径绕开 `putRecord("saved-review-filters", …)`，断言会假绿。当前实现确实走 `putRecord`（`ui/WrongBankScreen.kt:444`），成立。
- 验证办法：改一次保存实现后重跑这一条。

**R4｜`Repository.plan` 在已有全程方案时不再更新 `plan-unplaced:<日期>`**
- `data/Repository.kt:150-161`：一旦存在 `FoundationHorizon.RECORD`，`plan()` 直接转 `planFoundation` 并 return，此后放不下内容只落在 `foundation-horizon:audit` 这一个通道上。
- 这不是缺陷（两条通道各自成立），但**做统一口径审计时必须分别取**，不能只查 `plan-unplaced`。
- 验证办法：在有全程方案的库上同时读两个键。

### 5.3 已修 / 一致 / 无需处理（避免 A 重复劳动）

- **C1｜知识点选择器「确定」不关闭**：已由 `4b3b02c` 修（`ui/WrongBankScreen.kt:248`），并由 W05 用例断言"确认后选择器应当关闭"（`ClosureW01W05UiTest.kt:805-809`）守住。**A 不必再查这一条。**
- **C2｜W04 静默 take(40)**：主面板已改为可搜索全量选择器；考前篮子的 `take(20)` 是显式预览并附完整入口，不是静默截断。**不需要再改。**
- **C3｜W05 进程重启证据**：两阶段用例 `ClosureW05RestartCheck` 已存在且在 2.0.11 的 release 包上跑过（`requirements/acceptance-2.0.11-ui-and-english-scope.md:190`）。**不需要再造一套。**
- **C4｜旧格式筛选记录读成 null 的坑**：已由 `SavedReviewFilterWire` 统一规避。**不需要再补迁移。**
- **C5｜PLAN06 产品侧修法**：`GeneratedPlan.unplaced` 与 `notes` 分流、内部记录独立、今日页过滤"待安排："、全仓无其他消费者。**产品侧不需要再改；缺的只是设备端夹具（见 D2）。**
- **C6｜缺稿口径 242/219 与 228/183**：我独立复算逐项一致，**不需要重写文档，也不需要重跑设备**。
- **C7｜2.0.11 的 3 例 UI 失败记录**：manifest 与 2.0.11 报告一致，且未删未跳过未放宽。**历史身份保留，不必回改。**
- **C8｜A 在途未提交的 5 个文件改动**：我已只读查看（`WrongBankScreen` 整行 `toggleable` + 复选框 contentDescription、`BookProgressPanel`/`Components` 的 `initiallyExpanded`、`TaskScreen` 传参、`ClosureW01W05UiTest` 配套调整），方向与 D1 一致，**没有发现父子双触发**（复选框 onCheckedChange 传 `null` 变成纯展示，点击冒泡到行的 `toggleable`，只切一次）。**我没有改动这些文件，也没有把它们提交进我的分支。**

---

## 6. 未验证范围（本轮没做、也不该由 B 做的）

1. 未运行任何 Gradle 任务（单测 / lint / assemble），未构建 APK。
2. 未启动或重启任何 AVD，未执行 adb，未安装任何包。
3. 未运行完整使用链路，因此**不替新包打精确分**。
4. 未读 `_review/` 原始审计产物以外的设备私有数据；只读了脱敏聚合与语义树快照文件清单。
5. 未收到 A 的候选文档 `requirements/final-A-candidate.md`，未对 A 的候选差异做复核。**收到后只需对受影响差异复核一次**，不必重开一轮。
6. 未复核题稿三件套内容本身（本轮只核映射口径，不审题）。

## 7. 后续仅需 A 补的证据 / 动作（最小集合）

1. 出 2.0.12 正式包，核对字节 / SHA-256 / APK 内 versionCode=55 / 签名，并把**实际**身份写进 `dist/manifest.json` 与报告（D4）。
2. 报告 §4/§5 填**实际**日志与数字：JVM 单测类数/例数、UI 套件每例结果、`WallClockReconciliationTest` 两条用例的结果（D5、D6）。
3. 修 `WallClockReconciliationTest` 的夹具（补到期复习）并重跑该套件，让 PLAN06 的设备端断言真的执行过（D2）。
4. 把墙钟用例的"去向"判定改成对当前轮审计行断言 `state/reason`，任务侧与审计侧统一身份（D3）。
5. 把 W01 的书签区断言从"标题存在"加强到"折叠区已展开且内容可见"（D1）。
6. 保持 S03–S06、AI 授权、英语资料、题稿缺口的未验收标注，不要在本轮悄悄抹掉。

## 8. Git 交付

- 分支：`codex/final-review-b-20261020`（worktree `F:\学习app-final-review-b`）
- 本报告：`requirements/final-B-review.md`；本轮小证据：`requirements/evidence/final-b-20261020/check_mapping.py`、`requirements/evidence/final-b-20261020/final-b-mapping-check.json`（脱敏聚合值）
- 冻结基线：`4b3b02cf0b1c5e8134bcca2c76e2c558e457613f`；**不合并 main、不代 A 发版、不占 2.0.12/code55 或后续号、不生成或覆盖 dist**
- 推送结果与远端 SHA 见本节末尾的实际执行记录（以 `git ls-remote` 核对为准）
- 本报告是文件快照，**不代表设备验收，也不代表用户学习数据备份**

## 9. 候选差异复核（一次，定向）

复核期间 main 从 `4b3b02c` 前进到 `d2b920b`（A 的 checkpoint 提交）。按任务书"收到候选只复核一次受影响差异"，我对 `4b3b02c → d2b920b` 做了一次定向复核：

| 项 | 结果 |
|---|---|
| 变更范围 | 仅 `ClosureW01W05UiTest.kt`（+83/−23）与 `ui/WrongBankScreen.kt`（+13/−4）：错题本筛选行加 `testTag` / 复选框 `contentDescription`、整行 `toggleable`、用例定位调整 |
| 候选文档 | **仍未提交** `requirements/final-A-candidate.md` |
| D1（W01 书签区断言只匹配标题） | **仍开放**：`d2b920b` 的 W01 断言仍是 `waitText("我的书签 · 接着读的位置")`，只匹配对话框标题；产品侧 `initiallyExpanded` 修复**仍未提交**（仍在 A 的工作区） |
| D2（墙钟夹具导致设备端断言未执行） | **仍开放**：`d2b920b` 未触及 `WallClockReconciliationTest.kt` |
| D3（"无去向的消失"的身份口径） | **仍开放**：同上 |
| D4 / D5 / D6（包身份、实测结果、单测数字） | **仍开放**：草稿与清单未更新，`dist` 仍为 2.0.11 / code54 |
| R1（`checkRowInPicker` 用滚动前坐标） | **仍开放**：`checkRowInPicker` 未改动，仍是"先取节点 → 后滚动 → 用旧坐标断言" |

结论：**`d2b920b` 不改变本报告的任何结论**。我未据此重开一轮审查，也未跟随 main 继续滚动；本分支仍只包含 B 轮自己的报告与小证据。
