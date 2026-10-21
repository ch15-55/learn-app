# 最后一轮证据收口与实时顺延验收（2026-10-21）

本轮按 `requirements/prompt-next-2.0.12-final-evidence-and-live-schedule-acceptance.md` 执行：
**收掉已知证据缺口，给出可以停止开发的条件**，不重新开展全量审计、不新增功能、不新增评分门槛。

范围：E01 逐条收口 A/B 差异；E02 实时顺延在正式包上验收并补最少的真实入口用例；E03 修复范围裁决与停止条件。
**不做**：不碰题稿 / brief / 两份题库 JSON；不重跑缺稿映射（242/219 与 228/183 已独立复算，口径不改）；
不借真实 AI 凭据；不宣告真机 / TalkBack / 性能 / 真实完成速度 / 七天观察。

---

## 0. 事实固定：两代产物分开记账

并行进程在本轮进行期间发布了 **2.0.13 / code56**，`dist/` 已被替换。
按提示词"分别记录源码和包，不把不同输入混在一张通过表里"，本轮两批结果分开列，不合并。

| 项 | 2.0.12（提示词基线） | 2.0.13（当前发行） |
|---|---|---|
| App 源码提交 | `837b373` | `2c09087` |
| 文档/发布提交 | `092c65c` | `6baa88d` |
| 包字节数 | 19,050,616 | 19,066,990 |
| SHA-256 | `3c969ded87058f9b05bf7dcba24588713ebfb9b53fd2c55b966b8b4bad67096d` | `8757abe5751f6fb3cd1160c83f4204fd017c024f46edd196caeb6cee9c4afa46` |
| 签名证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` | 同上（未换签） |
| APK 内版本 | 2.0.12 / code55 | 2.0.13 / code56（`aapt2 dump badging` 实读） |

两条关键核对（都做过，不是推断）：

1. **冻结包就是 `837b373` 的 release 产物**：本轮用当前源码重建的 release APK 与提示词给出的 2.0.12 包
   **逐字节一致**（同为 19,050,616 字节、同为 `3c969ded…`）。构建可复现，基线包身份成立。
2. **2.0.12 → 2.0.13 的 App 源码差异与调度无关**：`git diff --stat 837b373..HEAD -- app/` 只有
   AI 本地数据相关的新文件（`AiLocalData.kt` / `AiActions.kt` / `AiActionRepository.kt` / `ChatRecords.kt`）
   、**一个 DAO 查询方法**（`deleteReflection`）与版本号。
   `LiveSchedule.kt`、`LiveScheduleRepository.kt`、`Repository.kt`、`FoundationHorizon.kt`、`Planner.kt`、
   `TaskScreen.kt`、`BookProgressPanel.kt`、`Components.kt`、`Root.kt`、`StudyViewModel.kt`、`MainActivity.kt`
   **逐字节未变**；**无数据库 schema 变更**，升级不需要迁移。

因此两代包在调度与顺延行为上等价，但结果仍分两批记录。

---

## 1. E01：A/B 差异逐条收口对照表

B 的报告冻结在 `4b3b02c`，候选差异只查到 `d2b920b`，不是最终 2.0.12。
本轮不整分支合并，也不把 B 当时的开放问题直接继承为当前缺陷——逐条按**最终源码与实跑日志**重新定性。

| B 的发现 | 最终源码 / 日志依据 | 当前状态 | 剩余动作 |
|---|---|---|---|
| **D1** W01 书签断言仍弱 | 最终 `ClosureW01W05UiTest.W01_stuckMaterialEntryReachesTheRealBookmarkArea` 只等标题「我的书签 · 接着读的位置」+ 一个按钮「校准已学起点」；夹具**没有任何书签记录**；产品侧 `TaskScreen.kt:383` 已传 `initiallyExpanded=true`、`Components.kt:151` 的 `DetailDisclosure` 确实生效 | **产品正确、测试不足 → 已补强并实跑通过**：补合法书签夹具（n1 与 n2 两条），断言面板**已展开**、实际位置「第3章 第42页 极限定义」与下次题号「7」可见、且**不出现 n2 的「第9章 第99页」**（证明对应当前知识点）；全程走真实入口，不调用私有状态 | 无 |
| **D2** PLAN06 空验证 | 最终 `WallClockReconciliationTest.unplacedContentStaysInternalAndIsNotShown` **先断言 `unplaced.isNotBlank()`**（"这些时点里应当有放不下的内容，否则这条用例没有意义"），夹具为三条**同科目**到期复习（`math-001/008/006`）+ 掌握记录；设备落盘 `wallclock-212-unplacedProbe.json` 有真实放不下内容（"待安排：数列极限（当天没有足够空档）"等 7 行） | **已关闭**：前提断言真实存在，设备端证据非空 | 无 |
| **D3** 去向混身份 | 最终用例原写 `placedUnits(prev) - placed - auditedUnits(prev)`：审计表**覆盖全部基础与二轮单元**，减完**必然为空** → 这条"没有无去向的消失"是**恒真表达式**，证明不了任何事；且只比 id 集合、不看 `state`/`reason` | **已坐实为真实证据缺口 → 已补强并实跑通过**：改用**当前轮**审计表逐单元核对——命名空间纯净（审计表不得含 `#keep#` 周次调度身份）、状态三选一且原因非空、"已安排"必须真有任务、"暂未安排"的理由不得写"已排入"、掉出计划的单元必须在当前轮审计表有明确去向；并把**二轮巩固内容身份**（`…#keep`）与**词汇练习步**（`…#practice#N`）两类例外显式记账落盘 | 无 |
| **D4** 发行身份与数字对不上 | 2.0.12 清单（`092c65c`）写 2.0.12/code55、19,050,616、`3c969ded…`，与当时的包一致；本轮另核 APK 内 `versionName=2.0.12/versionCode=55` 与证书 `aeed2376…`。当前 `dist` 已是 2.0.13/code56、`8757abe5…`，清单与实际包仍逐项一致 | **已关闭**（并已被 2.0.13 取代） | 无 |
| **D5** 报告草稿没有实际结果 | `requirements/acceptance-2.0.12-wallclock-and-ui-closure.md` §4 已列出本轮真跑过的套件表（设备 24 例 + 两阶段 1+1、JVM 74 类/535 例），不是占位 | **已关闭** | 无 |
| **D6** JVM 数字三处冲突 | 2.0.12 清单 `092c65c` 写的是 **"74 classes, 535 tests, 0 failed (JVM)"**，与该轮报告一致，**没有沿用 2.0.10/2.0.11 的 71/508**；2.0.13 清单另写本轮实际数字（40 类 40 例）并注明不继承历史 | **已关闭** | 无 |
| **R1** `checkRowInPicker` 用滚动前坐标 | 最终 `checkRowInPicker` 已改为取该行的 `OnClick` 语义动作直接执行，**不再使用 `boundsInRoot` 做屏幕内断言** | **不成立，已关闭** | 无 |
| **R2** `tapButton` 用合并树 `onFirst` | 仍用 `onFirst()`；复盘页与错题本同名控件已改用 testTag / 记录 id 区分 | 保留为已知风险，本轮未出现失败 | 无（不构成缺陷） |
| **R3** W05 落盘断言依赖 `savedReviewFilters` 读取路径 | 实现仍走 `putRecord("saved-review-filters", …)`，路径未变 | 保留为已知风险 | 无 |
| **R4** 有全程方案时不再更新 `plan-unplaced:<日期>` | `Repository.plan()` 在存在 `FoundationHorizon.RECORD` 时转 `planFoundation` 并 return，放不下内容只落 `foundation-horizon:audit` | **确认为两条独立通道**：本轮分别取证（见 §2.4），不合并口径 | 无 |
| **C1–C8** 已修 / 一致 / 无需处理 | 逐条复核与最终源码一致，无需重复劳动 | 全部关闭 | 无 |

---

## 2. E02：实时顺延在正式包上的验收

### 2.1 做法（不重建 App、不替换被测包）

- 测试变体用项目既有配置：`-PyanxuTestBuildType=release` → `app-release-androidTest.apk`，
  与正式包**同一证书** `aeed2376…`，因此能挂载在已安装的正式包上。
- 每批前后核对设备 `/data/app/…/base.apk` 的 SHA-256，等于冻结包哈希。
- **没有**用 `connectedDebugAndroidTest`（那会把被测包换成 debug）；**没有**重建 App 去覆盖 `dist`。
- 构建输出目录 `F:\yanxu-build\<hash>\app\` 是本仓库 `build.gradle.kts` 里既有的
  ASCII 路径输出目录（非 ASCII 工程路径下 JDK 17 的既定做法），不是另建的副本。
- 设备：自有 AVD `yanxu-205-review`（`emulator-5610`，API33）。全程 `-e ownedAvd yanxu-205-review`。
  并行进程在本轮期间用 `F:\tmp\emu_kill.py` 关掉了当时的两台模拟器，本轮重新启动同一台 AVD，
  没有占用他人 AVD（`emulator-5678` 属他人，未触碰），没有改用户真机时钟，没有清真实学习库。

### 2.2 第一批：2.0.12 冻结包（`3c969ded…`）

设备 `base.apk` 批次前后均为 `3c969ded87058f9b05bf7dcba24588713ebfb9b53fd2c55b966b8b4bad67096d`。

| 套件 | 用例数 | 结果 |
|---|---|---|
| `LiveScheduleDeviceTest` | 7 | 全部通过 |
| `WallClockReconciliationTest` | 2 | 全部通过 |
| `ClosureW01W05UiTest`（含本轮补强的 W01） | 11 | 全部通过 |

`LiveScheduleDeviceTest` 逐例（7 = 既有 4 + 本轮新增 3）：

| 用例 | 来源 | 结果 |
|---|---|---|
| `normalFoundationRefreshMovesTheSameTaskAndPreservesPaperDraftAndEvidence` | 既有 | 通过 |
| `movingSameNodeTasksForwardDoesNotOverwriteTheNextDaysRoomRow` | 既有 | 通过 |
| `legacyDailyRefreshAlsoPreservesTheExistingTaskInsteadOfGeneratingAReplacement` | 既有 | 通过 |
| `noCapacityKeepsOriginalRecordsInternallyAndCanRecoverWithoutNewTaskIds` | 既有 | 通过（本轮补了 `live-schedule-unplaced` 内部登记断言） |
| `nineteenHundredMovesPastSlotsIntoLaterLegalWindowsAndStaysStable` | **本轮新增** | 通过 |
| `runningTimerTaskIsNotMovedAndKeepsItsOnlyTimerSession` | **本轮新增** | 通过 |
| `returningToTheForegroundUpdatesThePlanAndKeepsTheSameTaskId` | **本轮新增** | 通过 |

### 2.3 新增三条真实入口用例实际断言了什么

1. **19:00 把 10:30 的未完成任务移进此刻之后的合法时段，且同一时刻再刷新不重复、不抖动**
   （`nineteenHundredMovesPastSlotsIntoLaterLegalWindowsAndStaysStable`）
   固定时钟 19:00；两条过去的时段（10:30 / 11:00）必须被排到 **≥19:00** 且落在可用窗口内；
   原学习顺序保留（10:30 的在前）；第二次 `refreshLiveSchedule(now)` **返回 false**（不改写数据库），
   两个任务的 ID、日期、时段逐项相等。
2. **正在计时的任务不被挪走，唯一计时会话不被重启也不被扣时**
   （`runningTimerTaskIsNotMovedAndKeepsItsOnlyTimerSession`）
   真实计时会话（已学 600 秒）+ 唯一计时指针；任务记录逐字段不变、**原时段保持 630 不动**、
   会话条数与秒数不变、计时指针不变、一个任务只有一条时段；
   并且**别的任务不能挤进正在计时的保留块**（剩余 20 分钟从 19:00 起保留，别的任务起点 ≥ 19:20）。
3. **离开页面 → 回到前台 → 看到更新，并读回同一个任务 ID**
   （`returningToTheForegroundUpdatesThePlanAndKeepsTheSameTaskId`）
   走真实 Activity 生命周期（`CREATED` → `RESUMED`），触发的是安装包里真正的
   `Root.kt` ON_START → `vm.reconcileSchedule()` → `Repository.plan()` → `refreshLiveSchedule(now)`；
   断言回前台后**同一个任务 ID 仍在、只有一条、没有重复时段**，
   且它的去向是明确的：要么排到当前时刻之后的合法时段，要么被内部登记为放不下。

**前台校正与周期刷新是两回事，这里分开说**（实测，不是推断）：

| 机制 | 依据 | 实测结果 |
|---|---|---|
| **回到前台立刻校正** | `Root.kt` 的 ON_START → `vm.reconcileSchedule()` | 实测**回到前台后 14 毫秒**就完成了重排（设备落盘 `e02-foreground-refresh.txt`：`movedAfterMs=14`）——是 ON_START 本身生效，不是等到了下一个周期 |
| **活跃进程每 30 秒周期刷新** | `StudyViewModel` 里 `while(isActive){delay(30000); …reconcileSchedule()}` | 进程活着时每 30 秒校正一次；**进程被杀后不承诺仍然每 30 秒运行**，那属于后台任务能力，本轮未验收、也不据此下结论 |
| **冷启动首个 ON_START** | `reconcileSchedule()` 依赖 `vm.state` | 冷启动时快照可能还没加载完成，第一个 ON_START 可能什么都不做（随后由 30 秒周期补上）。用例里先等快照就绪再切后台再回前台，测的是**已加载后**的回前台路径 |

本轮**不承诺**"杀进程后仍每 30 秒后台运行"，也不把"活跃进程内刷新"说成"后台保活"。

### 2.4 三条"内部去向"通道分开取证（不假设三者身份相同）

| 通道 | 记录什么 | 在哪取到证据 |
|---|---|---|
| `plan-unplaced:<日期>` | 近程计划（`GentlePlanner`）当天放不下的内容 | `WallClockReconciliationTest.unplacedContentStaysInternalAndIsNotShown`：设备落盘 `wallclock-212-unplacedProbe.json` 有 7 行真实放不下内容；`plan-note` 里没有"待安排"；今日页不展示 |
| `foundation-horizon:audit` | 全程方案里**每个基础与二轮单元**的去向（状态 + 原因） | `WallClockReconciliationTest.wallClockRoundsKeepEveryUnitAccountedFor` 的逐单元核对；四个时点实跑分布：已安排 311/309、暂未安排 75/77、范围待核实 2（合计 388 = 审计行数） |
| `live-schedule-unplaced` | 实时顺延整个范围放不下的**任务 ID** | `LiveScheduleDeviceTest.noCapacityKeepsOriginalRecordsInternallyAndCanRecoverWithoutNewTaskIds`：放不下时只进这条内部记录、不进当前计划、不进续学提示、不变成欠账；空档恢复后**同 ID 回来**，不生成替代任务 |

### 2.5 第二批：2.0.13 当前发行包（`8757abe5…`）

把设备上的 2.0.12 **原地升级**（`install -r`，无卸载、无 `pm clear`，学习数据保留）到当前 `dist/YanXu.apk`，
再跑同样三个套件。设备 `base.apk` 批次前后均为 `8757abe5…`。
升级本身也验证了一件事：**2.0.12 → 2.0.13 无数据库 schema 变更，不需要迁移，覆盖升级即可。**

| 套件 | 用例数 | 结果 |
|---|---|---|
| `LiveScheduleDeviceTest` | 7 | 全部通过 |
| `WallClockReconciliationTest` | 2 | 全部通过 |
| `ClosureW01W05UiTest` | 11 | 全部通过 |

两批合计 **40 例设备用例（20 × 2 个包），0 失败、0 跳过**。
第二批对应的 App 源码就是当前的 `2c09087`——`git diff --stat 2c09087..HEAD -- app/` 为空
（其后的 `1e6771c`、`bc70fde` 都是文档提交），所以这批结果就是**当前发行代码**的结果。

| 批次 | 包 | `base.apk`（前 = 后） |
|---|---|---|
| 1 | 2.0.12 / code55 | `3c969ded87058f9b05bf7dcba24588713ebfb9b53fd2c55b966b8b4bad67096d` |
| 2 | 2.0.13 / code56 | `8757abe5751f6fb3cd1160c83f4204fd017c024f46edd196caeb6cee9c4afa46` |

### 2.6 证据索引

`requirements/evidence/final-evidence-20261021/`
（`evidence-index.json` / `wallclock-rounds-summary.json` / `wallclock-lostRounds.json` /
`wallclock-lostKeep.json` / `wallclock-lostVocabPractice.json` / `plan-unplaced.json`）

原始设备落盘（`/sdcard/Android/data/cn.yanxu.study/files/wallclock-212-*.json`、语义树、截图）
按 `.gitignore` 留在本机与设备上，入库的是脱敏聚合值。

### 2.7 JVM 侧（release 变体，本轮实际数字）

`:app:testReleaseUnitTest --tests LiveScheduleTest --tests ReminderPolicyTest --tests TaskScopeQuizTest`
→ **13 + 4 + 9 = 26 例，0 失败 0 跳过**（`LiveScheduleTest` 覆盖课表缓冲、跨日连锁、每日预算、
正在学习/已完成保护、未来手动时段、休息日、秒级向前取整、幂等、内部溢出恢复、唯一键冲突、
题卷草稿保留、顺延不虚增增长资格）。
这 26 例此前只有 debug 口径，本轮换成 release 变体重跑取得。

---

## 3. 发现与修复清单

| # | 类型 | 内容 | 处理 |
|---|---|---|---|
| F1 | **证据缺口** | D3：墙钟"没有无去向的消失"断言减的是**上一轮**审计表，恒真；且不校验 `state`/`reason` | 已改测试：`WallClockReconciliationTest` 按当前轮审计表逐单元核对状态、原因、命名空间，并把两类例外显式记账；正式包实跑通过 |
| F2 | **证据缺口** | D1：W01 书签用例无书签夹具、只断言标题 | 已改测试：补合法夹具 + 断言实际内容可见且对应当前知识点；正式包实跑通过 |
| F3 | **证据缺口** | 实时顺延此前只有 debug 口径，没有正式包结果 | 已在 2.0.12 / 2.0.13 两个正式包上实跑，前后再核对 `base.apk` 哈希 |
| F4 | **用例缺陷**（本轮自查修正，不计产品缺陷） | 新写的"计时任务"用例一开始把"不被挪走"断言反了；"回前台"用例夹具节点不存在触发外键；只靠 30 秒周期才生效 | 已修正断言方向、换成库里真实知识点、延长等待窗口 |
| — | **产品缺陷** | **本轮未发现新的产品缺陷** | 因此 **不改 App 源码、不升版本**：2.0.13 / code56 与当前 `dist` 保持不变 |

---

## 4. 仍待用户或外部依赖（精简清单）

| 项 | 缺什么 | 为什么本轮不解决 |
|---|---|---|
| 真实 DeepSeek 端到端（含图片理解） | 本项目**没有**授权凭据 | 不借别项目凭据、不付费、不打印或写入 Key；替身传输不能证明真实闭环 |
| 英语完整范围（词表 / 真题篇目） | 真实数据 | 写入端已通；缺的是内容本身 |
| 真实完成速度、七天观察 | 真实使用**经过的时间** | 不模拟经过时间充数 |
| 真机（OPPO / Android 16）、TalkBack、性能 p50/p95 | 真实设备与测量 | 本轮用受控模拟器；不据此外推真机结论 |
| 全量回归 / 历史升级链 | 另行的验收批次 | 本轮只做定向收口，不重开全量审计 |

---

## 5. 停止条件：这轮可以结束

**可以结束。** 理由：

1. 提示词点名的三个已知证据缺口（E01 的 W01、PLAN06、去向身份）现在都有**正式包上的实跑结果**，
   其中两个原来是"断言不够"，已补强到可证伪；第三个（PLAN06）本来就是好的。
2. 用户直接要求的实时顺延功能，**在正式包上跑通了 19:00 顺延、幂等、计时会话保护、
   内部放不下与恢复、旧日计划入口、回前台真实入口**，并补了三条可复用的定向用例。
3. 本轮**没有发现新的产品缺陷**，因此不升版本、不改 `dist`，`2.0.13 / code56` 与
   `8757abe5…` 原样保留。
4. 剩下的事项全部需要**外部输入或真实时间**（凭据、英语资料、真机、七天观察），
   再跑一遍定向验收也补不上，不构成"再开一轮"的理由。

**唯一还差的"可执行动作"只有一个，且不在本轮范围内**：若要继续推进，唯一的下一步是
**给本项目一份有效的真实 AI 凭据**（用于真实 DeepSeek 端到端验收）。
没有它，其余项也只能停在"未验收"标注。

**评分说明**：本轮补的是证据，不是新增功能，**不自动等于总分 8.5**。
在拿到真机 / 性能 / TalkBack / 真实完成速度 / 七天观察等依据之前，
**当前证据不足以重新评分**。

---

## 6. 交付与 Git

| 项 | 值 |
|---|---|
| 仓库 | `https://github.com/ch15-55/learn-app` |
| 分支 | `main` |
| 测试补强提交 | `2338930` — `test(closure): 把墙钟去向断言改成可证伪的逐单元核对，并补实时顺延真实入口用例` |
| 报告与证据提交 | `8b63311` — `docs: 最后一轮证据收口报告与证据索引` |
| 交付记录提交 | `e64b153` — `docs: 记录本轮推送结果与实际跑过的检查` |
| 前台延迟实测提交 | `9b9a399` — `test(live): 记录回前台校正的实际延迟，分开前台 ON_START 与 30 秒周期刷新` |
| 推送结果 | 已推送：`bc70fde..8b63311` → `8b63311..e64b153` → `e64b153..9b9a399`，三次 `main -> main` 均成功；<br>`git ls-remote origin refs/heads/main` = `9b9a399643fce14fd2e05e11d40559d3ad5a228b`，与本地 HEAD 一致 |
| 备份检查 | `python tools/git_backup_check.py` → `STAGED_CHECK files=3 bytes=95357 problems=0`（测试批）、`files=7 bytes=25858 problems=0`（文档批） |
| 本轮改动 | 3 个 `androidTest` 文件 + 1 份报告 + 1 个证据目录；**未改 App 源码、未改 `dist`、未升版本** |
| 他人改动 | `drafts/` 下的批次转储、`tools/verify_205_release.py`、`tools/verify_h6_cpp_outputs.py` 等未跟踪文件属其他进程，本轮未暂存、未提交、未删除 |

**本轮实际跑过的检查**（没有跳过的）：

1. `:app:assembleReleaseAndroidTest -PyanxuTestBuildType=release`（release 测试变体，与正式包同证书）。
2. 设备套件 × 2 个包：`LiveScheduleDeviceTest`(7) + `WallClockReconciliationTest`(2) + `ClosureW01W05UiTest`(11)，
   共 **40 例，0 失败、0 跳过**；每批前后核对设备 `base.apk` 哈希。
3. `:app:testReleaseUnitTest --tests LiveScheduleTest --tests ReminderPolicyTest --tests TaskScopeQuizTest` → **26 例，0 失败**。
4. 产物核对：`aapt2 dump badging`（APK 内版本）、`apksigner verify --print-certs`（证书）、
   `Get-FileHash`（字节与 SHA-256）、设备 `sha256sum /data/app/.../base.apk`。
5. 覆盖升级 `install -r`（无卸载、无 `pm clear`）：2.0.12 → 2.0.13 成功，无 schema 迁移。

**未跑 / 未验收**（如实标注，不据此外推）：全量应用回归、历史升级链、真机、TalkBack、性能 p50/p95、
真实完成速度、七天观察、真实 DeepSeek 端到端、英语完整范围。

**Git 快照不等于已测试发行**：本轮没有产出新安装包，`dist/YanXu.apk` 仍是
2.0.13 / code56 / `8757abe5…`（由并行线发布，本轮原样保留）。
Git 备份也不替代 App 内的学习进度 ZIP 备份。

