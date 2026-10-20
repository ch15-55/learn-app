# 2.0.8 验收矩阵（65 条纳入项）

日期：2026-10-20。**口径更正**：2.0.7 矩阵引用的 96 项设备结果来自 `connectedDebugAndroidTest`，那是 debug 包，不是正式包。2.0.8 起设备证据一律来自冻结的 release APK（手动 `adb install` + release 变体测试 APK + `am instrument`，批次前后核对 base.apk 哈希）。只有本轮有 release 直接证据的记“通过”；只覆盖部分路径的记“部分”；真实 AI 缺授权记“未验收（阻塞）”；其余记“未执行本轮”。6 个否决项（C26/C30/C48/C52/C54/C55）不恢复、不计入。

APK 身份：**2.0.8 / versionCode 51**，18,968,681 字节，SHA-256 `e162a04c23e62e18b2316cbd6908ff89e8a26910616047dc64805184163ca0b4`，包名 `cn.yanxu.study`，证书沿用 `aeed2376…`；设备：Android 13 / API33 `yanxu-205-review`（破坏性用例 `-e ownedAvd yanxu-205-review`）与专用 `yanxu-chat-multiselect`。

本轮新增：修掉 2.0.6→2.0.7 旧日志迁移 NPE（升级即失败），2.0.8 覆盖升级实测通过；release 上 38 例功能用例通过。

| ID | 需求 | 优先级 | 本轮实现/变更 | 验收状态 | 用例/证据 | 未完成/说明 |
|---|---|---|---|---|---|---|
| F01 | 拍照错题 AI/分类/复习 | P0 | 未改 AI 客户端；未改识题链路 | 未验收（阻塞） | 沿用 2.0.6 的 401/缺 Key 语义；本轮无新设备用例 | 无授权 Key；真实识题/分类未跑 |
| F02 | 任务耗时校准 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| F03 | 每日完成线 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| F04 | 纸书错题回访 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| F05 | 蒙对标记 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| F06 | 难度反馈 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| F07 | 学习记录搜索 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| F08 | 课表 AI 分析排程 | P0 | 新增课表写入 `timetable.add/update/remove`；真实提取未改 | 未验收（阻塞） | `AiActionNewToolsTest.courseAddUpdateAndRemoveAreRealAndUndoable` | 无授权 Key；真实课表 AI 提取未跑 |
| F09 | 进入任务自动计时与管控 | P0 | 计时工具经 `AiTimerBridge` 读回实际唯一会话与管控状态 | 通过 | **release** NavigationTest、StudyFlowDeviceTest 2 例；`RebootTimerDeviceTest` 真实 reboot（boot_count 3→4）后会话 id 与秒数一致 | 真实第三方应用拦截未测 |
| C01 | 15 分钟入口 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C02 | 中断后续学卡 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C03 | 卡住了入口 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C04 | 考试周模式 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C05 | 个人易错提醒 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C06 | 统一操作撤回 | P2 | A04：撤回绑定具体操作；两条移动撤第一条、新建同名卡按 ID、时间与分数更正独立 | 通过 | **release** AiActionConsistencyTest 12 例（含撤第一条/ID 定位/字段级/跨日期/保留 mode） | 手动页面的旧撤回入口未重测 |
| C07 | 收工仪式 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C09 | 情境化鼓励与嘲讽 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C10 | 隐私遮挡 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C11 | 我已经学过 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C12 | 每周调整建议 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C13 | 纸书练习快速记结果 | P2 | 新增 `paperresult.record`（用户明确补报/更正，保留来源） | 部分 | AiActionNewToolsTest.paperResultBasketAndRemindersLandAndUndo | 纸书结果页面未重测 |
| C14 | 计划调整前后对照 | P2 | A03：预览指纹 + from/to 一致；过期预览转 stale 重新确认 | 通过 | **release** stalePreviewIsNotExecutedAndRefreshesInstead、replanHonoursTheRequestedEndDate | 计划页对照界面未重测 |
| C15 | 换个科目学 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C16 | 整段时间保护 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C17 | 个人概念卡 | P2 | 字段级撤回；创建按实体 ID 保存 before/after | 通过 | **release** undoCreatedCardUsesItsOwnIdNotTheTitle、undoingAFieldChangeKeepsLaterEditsToOtherFields | 概念卡页面视觉未重测 |
| C18 | 阶段里程碑 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C19 | 易混错题对照 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C20 | 错题回基础材料 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C21 | 一页多题拆分 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C22 | 错题打印复习版 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C23 | 英语语境生词本 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C24 | 考前复习篮子 | P1 | 新增 `review.basket`（按 wrongId 加入/移出与日期，可撤回） | 部分 | AiActionNewToolsTest.paperResultBasketAndRemindersLandAndUndo | 复习篮子界面未重测 |
| C25 | 我来讲这道题 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C27 | C++ 逐步追踪 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C28 | 课表感知提醒 | P1 | 新增 `reminders.query/update`，走真实偏好入口并可撤回 | 部分 | AiActionNewToolsTest.paperResultBasketAndRemindersLandAndUndo | 真实提醒触发（通知/到点）未测 |
| C29 | 桌面今日卡片 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C31 | 计组计网过程图 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C32 | 英语阅读错项对照 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C33 | 拍照重复收录提示 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C34 | 教材目录建索引 | P1 | 无本轮改动（书签更正不等于建索引） | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C35 | 高数图形辅助 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C36 | 题目争议标记 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C37 | 纸质整卷计时复盘 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C38 | 拍摄质量检查 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C39 | 备份健康状态 | P2 | 新增 `backup.prepare`（交接，位置由系统选择器授权）；ZIP 往返验证 | 部分 | **release** BackupRoundTripAiStateTest；BackupEdgeCasesTest 2 例（缺附件导出明确失败、损坏包拒绝且库不变） | 取消文件选择、恢复失败与安全副本回读未测 |
| C40 | 提问卡片 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C41 | 存储空间面板 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C42 | 跨学期与假期 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C43 | 当前题目快捷追问 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C44 | 识别纠错词典 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C45 | 掌握度依据卡 | P1 | 分数更正保留原 mode 与来源，撤回不改写依据 | 部分 | AiActionConsistencyTest.scoreCorrectionKeepsOriginalMode | 掌握度依据卡界面未重测 |
| C46 | 连续拍题归档 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C47 | 首页自选快捷区 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C49 | 原题作答订正对照 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C50 | 资料页内查找 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C51 | 个人书架进度 | P2 | 无本轮改动（仅 `books.query` 只读） | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C53 | 脱敏故障报告 | P2 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C56 | 临时挡期 | P1 | 无本轮改动（课表挡期字段已可写入） | 未执行本轮 | — | 沿用 2.0.5 实现；挡期 UI 未重测 |
| C57 | 保存常用筛选 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C58 | 今日用书清单 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C59 | 休息提醒 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C60 | 主线书签与临时查阅 | P1 | `bookmark.update` 字段级撤回（sectionIndex/locator/nextExercise/passage/vocabulary） | 部分 | 实现同 C17 字段级路径；无独立设备用例 | 书签工具缺少单独设备用例；主线书签界面未重测 |
| C61 | 内置学习工具盒 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| C62 | 公式定理速查 | P1 | 无本轮改动 | 未执行本轮 | — | 沿用 2.0.5 实现 |
| F10 | 可执行的全域 AI 助手 | P0 | A01–A06；工具注册表 23 → 36；**2.0.8 修掉旧日志迁移 NPE（2.0.7 覆盖升级会整次启动失败）** | 部分 | **release** AiChatLoopDeviceTest 2、AiActionConsistencyTest 12、AiActionNewToolsTest 8、BackupRoundTripAiStateTest；LegacyLogUpgradeTest 2；真实 2.0.6→2.0.8 覆盖升级 | 真实 DeepSeek 多轮未跑；备份导出/恢复位置仍需用户授权 |

计数：未验收（阻塞） 2、未执行本轮 50、通过 5、部分 8；合计 65。与 2.0.7 相比条目状态没有扩大——本轮把证据从 debug 换成 release，并多修了一个升级阻塞缺陷，但没有新增“通过”条目。

## 附：本轮 A01–A07 与小测覆盖（不计入 65 条）

| 项 | 内容 | 状态 | 证据 |
|---|---|---|---|
| A01 | 查询结果进入下一轮决策，一条回复多操作均可见 | 通过（本地替身路径） | AiChatLoopDeviceTest.queryResultFeedsTheNextCallAndBothOperationsAreVisible |
| A02 | 原子领取、状态机、幂等 | 通过 | AiActionConsistencyTest.concurrentSameRequestExecutesOnce、sameShortRequestIdInTwoSessionsStaysSeparate、recordLogIsSplitAndBoundedButOldIdsStayReadable |
| A03 | 预览指纹与 from/to 一致 | 通过 | stalePreviewIsNotExecutedAndRefreshesInstead、replanHonoursTheRequestedEndDate |
| A04 | 撤回绑定具体操作、字段级、时间/分数独立 | 通过 | undoingTheFirstOfTwoMovesDoesNotTouchTheSecond、undoCreatedCardUsesItsOwnIdNotTheTitle、timeCorrectionOnOneDayDoesNotClearAnotherDay、scoreCorrectionKeepsOriginalMode |
| A05 | 操作日志分行与旧记录迁移 | 通过 | recordLogIsSplitAndBoundedButOldIdsStayReadable、legacySingleRowLogMigratesOnStartup、ChatSplitMigrationTest、BackupRoundTripAiStateTest |
| A06 | 材料指令不能授权、只读零写入 | 通过（本地替身路径） | AiActionNewToolsTest.readOnlyAuthorizationBlocksWritesButAllowsQueries、AiChatLoopDeviceTest.readOnlyRequestNeverExecutesWriteTools |
| A07 | 设备保护默认拒绝 | 通过 | DeviceGuard 默认拒绝；本轮全部破坏性用例在 `ownedAvd=yanxu-205-review` 下通过 |
| 小测覆盖扫描 | 适用 56 任务 / 已绑定 19 / 真实缺稿 37 / 范围错误 0 | 已执行，缺稿保留为依赖 | evidence/2.0.7-ai-completion/quiz-coverage-207.txt |

说明：A01–A07 与 F10 新领域的详细实现、限制和证据见 `delivery-2.0.7-ai-completion.md`；F02（任务耗时校准）仍为耗时校准项，本轮未测。
