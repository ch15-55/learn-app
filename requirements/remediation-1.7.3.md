# 研序 1.7.3 修复记录（对应 1.7.2 验收审查 8 类问题）

日期：2026-10-18
基线：1.7.2（versionCode 11）→ 交付：**1.7.3（versionCode 12）**
依据：`requirements/acceptance-review-1.7.2.md`、`_review/audit-1.7.2-2026-10-18/`
说明：审查中的掌握度两项（#4 显示、#6 次数/阈值）在本提示词里合并描述，下表按原报告编号逐项给出处理结果。

---

## 逐项处理表

| # | 审查问题 | 实际修改 | 验证 |
|---|---|---|---|
| 1 | 保底题把知识检测换成学习方法问答 | `AppliedQuiz` 未实现节点改为返回空列表；`TaskQuizzes` 回退到该知识点原题库（5 题）；恢复 `cs-097` CPI 与 `cs-118` 时延专用生成器，不再用通用建议题 | `unimplementedNodesFallBackToTheirOwnQuestionBank`：`math-014` 返回空→回退原题库且题干含"求导"；`cs-097`/`cs-118` 提示词分别含 CPI/时延且互不相同；组合结果 5 题可校验 |
| 2 | 连续性题没有正确选项 | 题面改为 `f(1)=2`、右极限 `1+k`，k=1 才连续；解析写明"左极限、函数值、右极限三者相等" | `continuityQuestionIsMathematicallyCorrect`：独立核对 f(1)=2、答案 1、解析含 f(1) |
| 3 | Cache 重复选项导致小测不能提交 | 行数改为 4–8；干扰行号取 `(line+1..3)%lines`，四个选项必然互异；所有参数化节点统一检查 | `everyParameterizedQuestionIsSubmittableAcrossSeeds`：15 个节点 × 301 个种子，逐题 `validate()`、选项唯一、答案下标合法；`combine()` 验证五题组合可提交 |
| 4 | “需要重新巩固”显示成“基础掌握” | `displayState` 只对 3/4 做证据降级，state 5 原样保留 | `failedMasteryKeepsItsFailedLabel`：state=5 显示 5，标签含“需要重新巩固” |
| 5 | 普通完成入口不推进纸书小节、还可能跳过节点余下内容 | 新增 `BookProgress.afterSectionCompleted(sectionCount)`，完成入口与书签入口共用；`sectionIndex` 越过末节才 `sectionFinished=true`；规划器改为“最后一节也完成”才算整个知识点完成；完成/未完成分别处理下一节定位与书签归属 | `completingFirstSectionStillSchedulesTheNextSection`：1.1 完成→继续排 `cs-118`（1.2），不跳到 `cs-119`；1.2 完成→进 `cs-119`。设备端 `NavigationTest`/`TaskQuizDeviceTest` 走真实完成与测验路径 |
| 6 | 应用达标次数混用基础次数；70% 被判失败；自报与客观不分 | 应用证据改为从 `PracticeAttempt` 按节点统计“独立、≥80、不同日期”的应试题；基础达标不再计入；应用 ≥60 即“会用”，≥80 且两次不同日期才“熟练”；客观（应用小测/应用重做）与自报（计算/算法/综合）分开统计并在标签标注“自评” | `applicationEvidenceDoesNotBorrowBasicCounts`（2 次基础+1 次应用→3；再隔日应用→4）、`applicationSeventyIsUsableNotFailed`（70%→3）、`selfReportedAndObjectiveEvidenceAreDistinguished`（自报带“自评”，有客观记录后不带） |
| 7 | 锚点前的大空档被排除 | `chooseSlot` 在**全部**合法时段中先找能容纳完整块的时段，再按锚点距离排序；锚点在时段内则从锚点开始，否则从时段起点开始；放不下才退到最长时段 | `fullBlockBeatsAnchorWhenEveningIsTooShort`（上午 90/晚间 20、预算 45→排上午）；设备端 `subjectAnchorsAreAppliedInGentleMode` 通过 |
| 8 | 同题重测重复入队 | 错题身份改为题目内容哈希 `stableKey`（题干+选项+答案），与种子/轮次无关；同题再错追加 `QuizWrongAttempt` 并重新激活，不新建条目；参数不同的变式哈希不同 | `wrongIdentityIsStableAndVariantAware`（同内容不同 ID → 同 key；参数化变式 key 不同）；`quizWrongSnapshotRoundTrips` 保留原题与每次作答 |

## 关键实现

- **题目回退**：`AppliedQuiz` 只对已核验的 15 个节点返回专用题；其余返回空，调用方回退原题库。移除“学习方法建议题”。
- **纸书推进**：`afterSectionCompleted` 是唯一推进规则，Repository（完成入口）与 BookProgressPanel（书签入口）共用；规划器的完成条件是 `sectionFinished && sectionIndex >= 总节数-1`。
- **应用证据**：`Planner.review(..., attempts)` 从作答记录统计不同日期的应用达标，不再依赖基础连续次数；`displayState/stateLabel/needsVerification` 使用同一份数据。
- **错题身份**：`QuizQuestion.stableKey()` 对内容做 SHA-256 前 8 字节；错题 ID 为 `quiz-wrong:<key>`。

## 验证

| 项 | 结果 |
|---|---|
| `testDebugUnitTest` | **87 项通过，0 失败**（1.7.2 的 77 项 + `Acceptance172RegressionTest` 10 项） |
| 设备测试 `connectedDebugAndroidTest` | **72 项执行、0 失败**，6 项分阶段测试（升级/重启）按设计跳过；共 78 项 |
| 设备覆盖的流程 | 引导→今日→计时（NavigationTest）、五题小测作答/评分/恢复（TaskQuizDeviceTest）、ZIP 导出→预览→恢复（RepositoryIntegrationTest）、30 分钟拆两块与时段锚点（SecondRemediationDeviceTest） |
| 构建 | `assembleRelease` 通过；`aapt2` 版本 1.7.3（12） |
| 签名 | 证书 SHA-256 `aeed2376…`，与 1.7.0/1.7.1/1.7.2 相同，可覆盖安装 |
| 产物 | `dist/YanXu.apk` 16,791,257 字节，SHA-256 `e2a7918ab8723572d94a348546b07277959b636cd9f6bfc5c4e619597912da84` |
| dist 一致性 | APK、`YanXu-debug.apk`、两个 `.sha256`、`manifest.json` 哈希一致 |

## 未执行 / 剩余风险

- OPPO 真机与 Android 16 运行时**未测试**（`oppoPhysicalDeviceTested=false`、`android16RuntimeTested=false`）。
- 升级与重启两类分阶段测试（Upgrade170/UpgradeContinuity/RebootTimer）本轮跳过，需两阶段设备脚本分别执行。
- lint 未重跑，沿用 1.7.0 的 0 error / 33 warning（`lint.rerunForThisBuild=false`）。
- 英语仍只有 2 篇自编短文；黄皮书真题的年份/篇号/题号/错因记录未建立，属内容工作。
- 纸书“1.1 完成→1.2”由纯规则与设备端完成路径共同验证；**真实纸书页数**仍以用户书签为准，不推测。
