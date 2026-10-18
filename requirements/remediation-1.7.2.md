# 研序 1.7.2 修复记录（对应 1.7.1 审查 12 项）

日期：2026-10-18
基线：1.7.1（versionCode 10）→ 交付：**1.7.2（versionCode 11）**
依据：`requirements/student-usability-audit-1.7.1.md`、`_review/audit-1.7.1-2026-10-18/`（8 项定向探针）
原则：探针只用于确认缺陷存在；本轮的正式回归测试全部改写为验证正确行为。

---

## 逐项处理表

| # | 审查问题 | 实际修改 | 验证 |
|---|---|---|---|
| 1 | 长任务备份恢复失败（`minutes in 5..60`） | 新增 `TaskLimits`（5–120）；`BackupManager` 恢复校验与导入校验、`Repository.moveTask`、`TaskScreen` 编辑提示统一使用；校验逻辑抽到 `BackupRules`，可直接测试 | `longTasksSurviveBackupValidation`（生成 90/180 计划 → 校验通过；1 分钟仍拒绝）、`taskLimitsAreSharedByEveryEntryPoint` |
| 2 | 新学挤掉到期复习 | `GentlePlanner` 改为两段：先全部到期复习（含错题），再新学；放不下的写入 `GeneratedPlan.notes`，首页显示"今天放不下的复习 + 原因"，任务保留在到期队列 | `dueReviewsGetBudgetBeforeNewLearning`（90 分钟下数学、计组到期项都排入）、`smallBudgetLeavesDueReviewPendingWithReason` |
| 3 | 有大空档仍选小空档 | `chooseSlot` 先找能容纳目标块的时段，按锚点距离择优；放不下才退到最长可用时段 | `longBlockPrefersSlotThatFits`（上午 20 分钟 + 下午 4 小时 → 数学 ≥60 分钟） |
| 4 | 同科块数只数本次生成 | `perSubject` 用当天已有任务（手动/自动/续学，排除已延期）初始化 | `existingBlocksCountTowardSubjectLimit`（已有两块数学 → 不再生成第三块，其他科目照常） |
| 5 | 纸书章节随完成次数跳走 | `BookProgress` 增加 `sectionIndex`（小节游标）与 `locatorSection`（书签所属小节）；`completedUnits` 只做统计；确认小节完成后才推进；旧小节书签不再冒充当前位置 | `unfinishedBookSectionKeepsItsLocation`（1.1 p4 + 未完成 → 不出现 1.2；确认完成 → 1.2） |
| 6 | 90 分钟只拉长计时 | 书籍任务改为按真实工作量分配：打开 2 分钟、阅读 35%、练习剩余、订正 15%、五题小测固定 5–7 分钟；`StudyMaterials` 题量改为随时长缩放（上限 16 道） | `longBookBlockSpendsTimeOnPracticeNotQuiz`（90 分钟：小测 5–7、练习 ≥30、总和 90） |
| 7 | "熟练应用"没有应用证据 | `Planner.review` 只有计算/算法/综合题（含历史应用分）才能到 3/4；`displayState/stateLabel/needsVerification` 对无证据记录降显示、30 天未复测标"待验证"；前置解锁逻辑不变，旧记录不删不改 | `masteryNeedsApplicationEvidence`、`independenceRequiredForMastery`、`repeatsIncreaseAndFailureResetsInterval` |
| 8 | 题库重复、英语固定短文 | `AppliedQuiz` 从 4 个节点扩到 12 个（高数 5、408 7）+ 未建模节点的保底应用题；`ReadingQuiz` 的 `english-135` 增加第二语篇与第二套题，按种子轮换，其余阅读按"节点+种子"取语篇 | `appliedQuizCoversMainSubjectsWithCalculations`、`englishContextQuizVariesBySeed`、`originalReadingTestsCoverEvidenceInferenceAndAttitude` |
| 9 | 小测错题不进入重做队列 | `saveQuiz` 为每道错题创建 `WrongQuestion`（ID 由任务+题目确定，重测不重复），保存原题/选项/答案/作答快照（`yanxu-wrong-v1:`）；错题卡片显示原题但隐藏答案，重做对话框用选项作答、保存后才显示解析 | `quizWrongSnapshotRoundTrips`；UI 路径人工走查（见"未执行"） |
| 10 | 升级迁移覆盖用户选择 | 删除静默改写 `25/+2/180` 的迁移；改为首页可见的"切换到 180 分钟"卡片，用户点了才改；保留「我的 → 小步学习」25/120/180/240 的手动切换 | 代码核对：`Repository.initialize` 只写标记，不写 `StudyProgram`；人工走查见下 |
| 11 | 验证记录不足 | 新增 `LongBlockRegressionTest`（12 项）；更新 `TEST_REPORT.md`；版本号 1.7.1→1.7.2；`dist` 元数据同步 | 本轮 77 项单测全部通过 |
| 12 | 旧测试结果冒充新版本 | `dist/manifest.json` 增加 `unitRerunForThisBuild: true`、`androidRerunForThisBuild: false`、`lint.rerunForThisBuild: false`；旧设备测试数字不再当作本版结论 | 见 TEST_REPORT 1.7.2 节 |

---

## 关键实现说明

### 长任务合法范围只留一处

```kotlin
object TaskLimits { const val MIN = 5; const val MAX = 120; fun valid(m:Int)=m in MIN..MAX }
```

自动生成、恢复、导入、平移、改名统一走它；历史 15/25/60 分钟任务仍然合法。

### 到期复习的预算顺序

```
先：所有到期复习（按到期日排序），每项按科目目标块长
后：剩余预算排新学（≥90 时数学优先，否则按天轮换）
记录：放不下的复习写入 notes → 首页卡片 → 仍留在到期队列
```

### 掌握标签的证据链

| 状态 | 条件 |
|---|---|
| 2 记住 | 识别/基础小测连续达标 |
| 3 会用 | 计算/算法/综合题 ≥60%，且有应用证据 |
| 4 熟练 | 应用层 ≥80% 且至少两个不同日期达标 |
| 显示 | 无应用证据的 3/4 一律显示为 2；30 天未复测显示"待验证" |

---

## 未执行与剩余风险

1. **没有跑设备测试、视觉测试与 lint**：本轮只运行 JVM 单测与 `assembleRelease`。`dist/manifest.json` 已标明 `androidRerunForThisBuild=false`、`lint.rerunForThisBuild=false`。
2. **ZIP 完整往返未在设备上执行**：恢复校验函数已被正式测试覆盖，但"导出 → 预览 → 恢复"的 Android 侧流程（SAF、文件写入）需要在设备上再验一次。
3. **OPPO 后台通知、Android 16 运行时**仍未测试（`oppoPhysicalDeviceTested=false`、`android16RuntimeTested=false`）。
4. **英语只有 2 篇自编短文**：`english-135` 已轮换两个语篇，其余阅读按节点+种子分配；黄皮书真题的年份/篇号/题号/错因记录尚未建立，属于内容工作。
5. **小测错题的重做 UI** 只做了逻辑与静态检查，未在模拟器上点过一遍。
6. **升级切换**只保证不再静默写库，是否点击切换由用户决定；旧版本已迁移成 180 的用户，可在「我的 → 小步学习」改回 25。
