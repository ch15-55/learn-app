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

## 并发协调与剩余条件

- 两条可访问聊天已收到用户授权的暂停/交接消息，均回复没有在写周末排程、无在飞测试/Agent。它们不是实际写入源；用户确认写入源是MiniMax。
- 用户最新要求“等他干完吧”：等待MiniMax自然完成，不中断它；完成并交接后才收取新增的完整工作、做稳定检查与最终checkpoint。未知进程不擅自杀掉，也不清理其文件；其他线新增文档/截图不顺手提交。
- 已创建本聊天跟进 `minimax-app`：每10分钟检查明确完成交接，未变化安静，不以短暂无写入冒充完成；完成源码收口后暂停跟进，不归档聊天。电脑与桌面应用须保持运行。
- GitHub连接器读取工作流结果返回404，本机无gh；远端CI结果未确认，不将已添加工作流写成远端CI通过。本地工具自测17/17通过。
- 真机需要用户连接并授权USB调试；七个完整真实学习日必须经过实际时间与用户操作，不能在本轮会话即时补造。验收工具只复算App日志覆盖，不证明学习质量。
- 下一步：先确认MiniMax已完成并核对其handoff/工作区，再固定输入跑失败的四例及相关回归；连接手机后按user-validation正常入口检查。七天结束后只在build内分析真实ZIP，公开报告提交覆盖数，不上传私人数据。

最终提交SHA和推送结果以Git记录/会话交付回执为准；已推快照、已测试文档/工具、未发布App三种状态分开。
