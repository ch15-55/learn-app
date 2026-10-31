# A：计时切换回执（主控改前/最终相关12例均通过，生产不改，源码冻结）

所有权：仅 `app/src/main/java/cn/yanxu/study/engine/TimerSwitch.kt`、`app/src/test/java/cn/yanxu/study/engine/TimerSwitchTest.kt` 与本回执；遵守本轮 ownership。阶段1只新增本回执，没有改生产/测试源码、运行 Git/Gradle、操作模拟器或派生子 AI。

## 契约及已有覆盖

| 用户边界 | 当前依据与静态结果 | 已有测试 |
|---|---|---|
| 无效新任务不停止有效旧会话 | TimerSwitch.kt:19-24、:50-58：旧任务 Runnable 时返回 Keep | invalidTaskLeavesTheRunningSessionGrowingAcrossTwoFlushes |
| 数据读失败不能判旧任务结束 | :13-14、:51：Unchecked 不等于 Ended，仍保留旧身份 | databaseMissDoesNotStopTheRunningSession |
| 同任务重复请求不重建/清零 | requested==existing 时走 Keep；apply Keep 不改 sessionId/elapsedSeconds | legalSwitchPersistsTheOldSessionOnce 后半段 |
| 合法切换只保留一次旧时长 | :75-79 按切片 ID 替换；Begin 保留 rows、换新身份 | legalSwitchPersistsTheOldSessionOnce |
| 暂停不补空白，重开换身份 | Halt 清运行身份；非 running 的 flush 原样返回；重开 Begin freshSession | pauseKeepsTheWrittenRowAndReentryStartsANewSession |
| 跨日/重复 flush 不重复累计 | sessionSlices 按本地午夜切分；账本按切片 ID 覆盖 | SessionClockTest 6 例含跨午夜及 24h；组合账本尚缺直接检查 |

当前 `TimerSwitch.kt` 范围**未发现可复现缺陷**，不能据此说模块全部正确。现有五例足以覆盖前五条，不补同义测试或无依据容错。不为单调 elapsedSeconds 正常输入增加“逆序 flush 容错”；当前真实服务取 SystemClock.elapsedRealtime，未发现能把同会话秒数合法倒退的路径。

## 建议一条重要未覆盖组合边界（预计改前通过）

建议在 TimerSwitchTest 新增 `repeatedFlushAcrossMidnightReplacesBothDayRows`，不修改生产代码：

- Asia/Shanghai，start=2026-10-22T15:50:00Z（当晚 23:50），A/sess-a 运行。
- 先 flush 600 秒：只一行 `sess-a:2026-10-22` /600 秒；再 flush 1200 秒：两日各 600 秒。
- 再以同样的累计 1200 秒 flush，recordedAt 改变；预期仍为同两个 ID、各600、合计1200，sessionId/taskId 不变，switches=0。
- 区别于已有测试：真实 sessionSlices 与 timerBookFlush 的多日 ID 替换组合；现有测试分别验证单日增长和单次跨日切片，没有直接检查同秒重复多日写回。
- 静态推演：当前代码应满足。**未执行，未写入测试，待主控安排。**若主控认为组合已足够覆盖，可不新增。

## 越界静态线索（未复现，不修改）

`StudyTimerService.kt:75-80` 的合法 Begin 分支先 `flush(true)`，随后直接覆盖 task/session/anchor 等偏好；`:143-148` 的 flush 捕获数据库写失败，只设置 saveError/lastBeat 后 return，没有返回失败标志给 Begin。

候选触发：旧 A/sess-a 最后成功写到5秒，实际到9秒时请求合法 B；本次 `repo.dao.putSessions(entries)` 临时失败。静态路径会返回 Begin 并换成 B，新身份覆盖旧重试锚点；A 最后4秒可能无法再重试保存。预期应保留旧未落盘身份/数据，或成功持久化后才确认切换。

这属于服务保存与切换调用边界，**不在本子任务可写范围**，也不是 timerIntake 把读失败当 Ended。未注入真实数据库故障、未做服务测试，暂不记为已复现缺陷。纯逻辑 TimerBook 不调用服务数据库，不能用现有账本测试充作该问题的修复证据。交主控决定是否登记其他范围。

## 覆盖与执行边界

- 选定文件/片段：已读6/期望6/遗漏0；ownership、TimerSwitch、TimerSwitchTest、SessionClock、SessionClockTest 全文，StudyTimerService 仅必要调用段（29-151行及定向定位）。未扫描全仓。
- 用户6条规则：已核对6/6，遗漏0；其中第6条组合拟补。TimerSwitchTest 已读5/5方法，SessionClockTest 已读6/6方法，遗漏0。
- 本轮实际执行：0；通过/失败/跳过均**未判定**。当前主目标 TimerSwitchTest 期望5例，若获准新增后为6例；SessionClockTest 单列6例。不继承旧 XML、APK 或设备结果。
- 源码 SHA-256：TimerSwitch `63f72d2890cbcb1f6f290b29eea08d5c13544b4892545f959e7f89a6b40d680e`；TimerSwitchTest `205970be54d23a0151729ee335b1fb3e3ca2659d9a26fc7b65ffe1205b5ac42e`。
- 影响：当前只新增回执，对 D1/D2/D3 备份补修无代码影响；未触及服务/VM/DB/备份/UI。

## 阶段1建议命令与下一步（历史建议，未作为独立调用执行）

主控先安排是否新增上述一例，冻结各线源码后统一运行：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.TimerSwitchTest --tests cn.yanxu.study.engine.SessionClockTest --console=plain
```

本子 AI 不执行该命令。建议复用原五例作为改前正例；组合例预计同样通过，因此除发现实际问题外不改 TimerSwitch.kt。待主控放行再写唯一必要测试。前台服务、后台保活、进程恢复、设备写失败及真实跨日均未执行，JVM 通过也不能替代这些设备证据。

## 阶段2状态（主控明确放行后）

- 已仅在 TimerSwitchTest.kt 添加 `repeatedFlushAcrossMidnightReplacesBothDayRows` 一例，600→1200→1200 秒的跨日累计和同秒重写均有具体日期、切片秒数、总秒数、recordedAt、任务/会话身份及 switch 计数断言。
- TimerSwitch.kt 生产代码保持原样；旧五例及原断言未改。此前“建议/未写入”的描述是阶段1快照，当前新增测试已经写完。
- 当前 TimerSwitchTest 源码方法已读6/期望6/遗漏0；含 SessionClockTest 的建议主控检查为12例。实际运行仍0，预期组合例改前通过，结果待主控实跑，不记通过。
- 服务写失败线索仍仅静态观察，未越界修改。
- **A 线源码写入已暂停**，等待主控统一运行改前检查；本子 AI 未运行 Gradle/Git/模拟器。

阶段2 TimerSwitchTest SHA-256：`725a6cd1924ce9fe1a6388b386b40c156c48de3aaf494b6c7dec1558ba475902`。

## 阶段3：主控改前执行结果（本子 AI 只读复核）

主控已执行统一 JVM 改前检查，原始日志：`build/parallel-core-20261031/before-jvm.log`，XML 快照：`build/parallel-core-20261031/before-jvm-xml/`。本子 AI 另行读取该两份 XML 并核对 testcase 实际数量及 failure/error/skipped 子节点，不以 summary 标签代替结果。

| 实际类 | 已读 / 期望 / 遗漏 | 通过 / 失败 / 错误 / 跳过 |
|---|---|---|
| cn.yanxu.study.engine.TimerSwitchTest | 6 / 6 / 0 | 6 / 0 / 0 / 0 |
| cn.yanxu.study.engine.SessionClockTest | 6 / 6 / 0 | 6 / 0 / 0 / 0 |
| A 相关合计 | 12 / 12 / 0 | 12 / 0 / 0 / 0 |

新增 `repeatedFlushAcrossMidnightReplacesBothDayRows` 确实列入 TimerSwitchTest 的六个 testcase 且无失败；改前即通过，与阶段1预期一致。旧五例保留，**无需修改 TimerSwitch.kt**。

注意：原始统一 before-jvm.log 整批为39例、9失败、exit1 / Gradle BUILD FAILED；A相关12例通过不能写成整批命令通过，其他线失败由主控分别处理。下列是主控提供的实际完整改前调用，前述只含两类的命令仅为阶段1建议，**没有单独执行过**：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.TimerSwitchTest --tests cn.yanxu.study.engine.SessionClockTest --tests cn.yanxu.study.engine.ReminderPolicyTest --tests cn.yanxu.study.engine.MaterialSearchTest --tests cn.yanxu.study.data.BackupLimitsTest --tests cn.yanxu.study.data.BackupSafetyRulesTest --tests cn.yanxu.study.data.BackupAttachmentsTest --console=plain *> build/parallel-core-20261031/before-jvm.log
```

主控另维护 `build/parallel-core-20261031/commands.json` 与公共交接，本子 AI 不改这些公共文件。

已核实证据文件（2份XML+1份日志）已读3/期望3/遗漏0。checkpoint 0299708 已推并核远 SHA 是主控报告；本子 AI 未运行 Git，不另声称独立核远。

这些是 JVM 纯逻辑证据，跨日是固定时间输入的账本测试；没有启动前台服务或真实跨午夜等待。服务数据库失败、后台保活、通知、Activity/进程恢复均未由 A 线执行；上文 StudyTimerService 的静态线索保留为未实跑观察项，不修改服务、不声称已修复。

当前源码与回执写入已暂停，等待主控收口；本次只更新本回执，没有运行 Gradle/Git/设备或派生任务。

## 最终结果（仅父会话执行构建与测试）

主控报告最终定向 **42/42**、全量 JVM **819/819（107类）** 均通过。A 子 AI 没有重跑任务，只读取本线两份最终 XML 与两份构建日志的结尾：

- `build/parallel-core-20261031/final-targeted-xml/TEST-cn.yanxu.study.engine.TimerSwitchTest.xml`
- `build/parallel-core-20261031/final-targeted-xml/TEST-cn.yanxu.study.engine.SessionClockTest.xml`
- `build/parallel-core-20261031/final-targeted-jvm.log`（BUILD SUCCESSFUL）
- `build/parallel-core-20261031/final-build.log`（BUILD SUCCESSFUL）

| 本线纯逻辑检查 | 改前已读/期望/遗漏 | 最终已读/期望/遗漏 | 最终通过/失败/错误/跳过 |
|---|---|---|---|
| TimerSwitchTest | 6/6/0 | 6/6/0 | 6/0/0/0 |
| SessionClockTest | 6/6/0 | 6/6/0 | 6/0/0/0 |
| A 相关合计 | 12/12/0 | 12/12/0 | 12/0/0/0 |

A 子 AI 对两份最终 XML 实际枚举 testcase，并检查 failure/error/skipped 子节点；新增跨日重复 flush 例仍包含在 TimerSwitchTest 六例内。最终选定证据读取4/期望4/遗漏0；其中日志只读结尾，不声称 A 子 AI 独立复核了全量107份 XML。42/42 和819/819为父会话的全局复算结论，以主控交接与统一结果为准。

父会话实际最终定向命令（与改前同七类，未把 A 两类拆出另跑）：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.TimerSwitchTest --tests cn.yanxu.study.engine.SessionClockTest --tests cn.yanxu.study.engine.ReminderPolicyTest --tests cn.yanxu.study.engine.MaterialSearchTest --tests cn.yanxu.study.data.BackupLimitsTest --tests cn.yanxu.study.data.BackupSafetyRulesTest --tests cn.yanxu.study.data.BackupAttachmentsTest --console=plain *> build/parallel-core-20261031/final-targeted-jvm.log
```

父会话给出的全量任务参数为 `:app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release --console=plain`，原始输出为 `final-build.log`；A 子 AI 未执行这些命令，也未启动/操作模拟器或使用 Git。

本线最终修改仍只有一条必要的跨日账本组合测试和本回执。TimerSwitch.kt 生产代码保持不改，旧五例及断言保留；没有为了制造缺陷增加容错或改业务预期。上述证据只证明固定输入下的 JVM 决策/账本结果，**不是前台服务、后台保活、通知、进程恢复或真实跨日设备证据**。StudyTimerService 的写失败切换线索仍不由这12例覆盖，不据此声称已实跑或修复服务。

全部生产源码已冻结，主控正在采集自己的 API33 新包证据。A 线仅完成本回执更新后暂停，不将父会话在飞设备工作写成已经通过；最终交付由父会话统一汇报。
