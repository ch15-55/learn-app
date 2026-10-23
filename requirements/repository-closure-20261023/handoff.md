# 六项仓库收口交接

分支：`task/repository-closure-20261023`。用户授权处理六项问题并发送跨聊天暂停/交接消息；没有启动子Agent、创建项目副本、清库或发布新APK。

## 当前状态

| 问题 | 实际处理与证据 |
|---|---|
| 版本文档冲突 | README明确正式包2.0.20/63、大小20,366,079和SHA；AGENTS/GIT_WORKFLOW只引用VERSIONING，不再复制当前版本。源码与发行验收分别记录。 |
| 根目录临时产物 | 13份`.parpdf`日志、1份旧构建日志、`build-out/`共15个入口移入`build/repository-closure-20261023/legacy-root/`；构建目录3,682文件/91,200,712字节搬移前后计数/大小一致，14份单文件SHA-256一致。无删除数据。根目录未复现乱码目录名，不把合法中文/ACL报告目录改名。 |
| 已有未提交工作 | 核对周末课程所有权表后，13文件checkpoint `a8e04253d49de8b2867ee8831f5e156802c51f5b`，已推origin且SHA相同，标明未交付。此后MiniMax继续写入的新改动不在该快照内。 |
| 规则上下文 | AGENTS、AGENT_EXECUTION、GIT_WORKFLOW、VERSIONING从551行减至169行（69.3%）；最近三版保留，2.0.17及以前详情移入`requirements/history/version-history-through-2.0.17.md`。硬性规则保留，已读未变不反复读。 |
| 用户层面验证 | adb首次及后续检测设备0，未取得真实七天记录（0/7）；已给USB调试步骤，真实流程与数据记录方法见`user-validation.md`。未冒充已验收。 |
| 防止复发 | 新增仓库卫生检查（9例）和私有七天计时/复盘覆盖检查（8例）；push/PR工作流自动执行。Gradle显式buildRoot必须在仓库根build内。开发期升版须明确列出未发布源码版本，保留真实正式包身份，不为检查改假manifest。 |

## 实际验证

- `python tools/test_repository_hygiene.py`：正例与故意反例9/9执行、0失败。
- `python tools/test_user_observation.py`：正例与故意反例8/8执行、0失败。合成夹具只验证工具，不算真实学习日。
- `python tools/check_repository_hygiene.py --verify-apk`：读取6/6配置/文档，实际APK大小/哈希与发行清单一致；根临时入口检查无所列遗留。
- `python tools/review_release_evidence_20261022.py --output build/repository-closure-20261023/release-evidence.json`：归档XML94/94、设备证据14/14（34/34执行记录），一致性错误0、警告0。这是旧正式包归档复核，不是本次设备实跑。
- Gradle `help -Pyanxu.buildRoot=build/repository-closure-20261023/gradle`退出0；故意给`build-out`退出1且命中明确路径限制。没有在非法目录执行构建。
- 接管快照8类定向JVM共112例、4失败：FoundationHorizon的exportAndFilterKeepRoundScopeAndDependencies、restDaysStayEmptyAndMoveTheEndLater、futureHoldDoesNotUnlockSuccessorEarly，以及LongBlockRegression的longBlockPrefersSlotThatFits。测试期间源码被MiniMax继续改动，不能把这次结果当成稳定源码验收。

原始日志与搬移清单在仓库build内，不提交。正式包、源码标记版本均保持原值，本轮不升版、不更新dist身份。

## 收口前的并发协调记录（最终状态见下节）

- 两条可访问聊天已收到用户授权的暂停/交接消息，均回复没有在写周末排程、无在飞测试/Agent。它们不是实际写入源；用户确认写入源是MiniMax。
- 用户最新要求“等他干完吧”：等待MiniMax自然完成，不中断它；完成并交接后才收取新增的完整工作、做稳定检查与最终checkpoint。未知进程不擅自杀掉，也不清理其文件；其他线新增文档/截图不顺手提交。
- 已创建本聊天跟进 `minimax-app`：每10分钟检查明确完成交接，未变化安静，不以短暂无写入冒充完成；完成源码收口后暂停跟进，不归档聊天。电脑与桌面应用须保持运行。
- GitHub连接器读取工作流结果返回404，本机无gh；远端CI结果未确认，不将已添加工作流写成远端CI通过。本地工具自测17/17通过。
- 真机需要用户连接并授权USB调试；七个完整真实学习日必须经过实际时间与用户操作，不能在本轮会话即时补造。验收工具只复算App日志覆盖，不证明学习质量。
- 下一步：先确认MiniMax已完成并核对其handoff/工作区，再固定输入跑失败的四例及相关回归；连接手机后按user-validation正常入口检查。七天结束后只在build内分析真实ZIP，公开报告提交覆盖数，不上传私人数据。

最终提交SHA和推送结果以Git记录/会话交付回执为准；已推快照、已测试文档/工具、未发布App三种状态分开。

## 2026-10-23 MiniMax完成后的最终收口

- MiniMax交接已落盘，源码提交`be70f4bcfd8796476acdcd9e87e55bcbd936d2f1`已在origin/weekend任务分支；本线先将同一提交快进推送到origin/repository-closure任务分支，核对SHA一致。其完整工作已有Git备份，没有再次制造空checkpoint。
- 源码现在为2.0.21/64，正式APK仍为2.0.20/63。README与VERSIONING明确区分；本次未再升版、未构建/发布APK、未修改dist身份。
- 独立复核发现接入遗漏：六门课生成的任务使用`weekend-*`节点，但Repository此前未入库这些节点，违反LearningTask的Room外键；LiveSchedule此前也会把这类任务当成未知节点，允许移入工作日。
- 已补齐：在初始化和两种排程入口幂等注册独立周末科目与6个节点，只补缺失、不覆盖用户已改节点；原150节点题库资产不变。两条考研投影排除这些运行时节点，避免把它们记成考研缺口。实时顺延按该课程所属周六/周日寻找下次合法空档。
- 修正周末覆盖测试此前拿nodeId与trackId比较的无效过滤，实际按主线节点集合断言。新增节点外键身份/考研口径隔离、跨周末顺延回归；新增真实Repository保存与重复初始化保护用例。
- 最终定向JVM：9/9类、127例，失败0、error0、skip0。8/8本次代码与测试输入哈希前后未变；证据`build/repository-closure-20261023/final-inputs.json`、`final-results.json`和`integration-fix-tests.log`。此前112例4失败已被这次稳定范围内的通过覆盖，不把MiniMax719例继承为本次全量通过。
- `:app:compileDebugAndroidTestKotlin`成功，包含新增真实持久化用例；设备执行0次，不把编译等同Room真机验证。仍有2条既有ClosureW01W05UiTest恒真条件告警。
- 工具自测9＋8＝17/17；修改后的排程校验器正反自测通过、实际7/7支复核通过；卫生检查读取6/6文档/配置，实际正式APK大小/哈希一致。具体原始日志仅放build。
- 修正MiniMax交接两处笔误：2027-01-01距2027-03-31为89天，35天是七支结束跨度；90新增＋65原有＝155份基础缺卷，不是二轮覆盖数。本次不为修文档扩大成题库生产。
- 当前真机连接0、真实七天记录0/7；设备持久化、真实学习速度仍未验收。无破坏性设备操作、无付费模型调用。其他线未跟踪文档/截图保留且不提交。
- 等待MiniMax的原因已经结束；本次代码/文档推送并核SHA后删除`minimax-app`跟进，不归档聊天。之后有手机连接或真实学习记录时，按`user-validation.md`继续用户验收，不以短暂无报错冒充七天观察。
