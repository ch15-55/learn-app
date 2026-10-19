# 研序 1.17.1：独立交付缺口整改记录

日期：2026-10-19。版本：**1.17.1 / versionCode 37**（由 1.17.0 / 36 递增）。基线：`main` 远端 `eb2f06a`（1.17.0/code36）；整改分支 `codex/delivery-gaps-1.17`。

独立验收对象是 **1.7.17/code26**，不是本版。本记录只处理其 11 项部分交付、3 项证据不足；不新增冻结清单条目，不恢复 C26/C30/C48/C52/C54/C55。1.7.17 的 12/11/3 数字保留在历史报告，不能当作本版数量。

## 1. 逐项结果

| ID | 1.7.17 初始判定 | 本版真实修改 | 入口/验证 | 最终状态与限制 |
|---|---|---|---|---|
| C41 存储清理 | 部分：`clearCache` 删除整个 cacheDir，未知文件和恢复暂存被删；统计在组合线程同步递归 | `StorageAudit` 改为已知目录白名单：只清超过1小时的 `capture/` 图片和超过24小时、无 `.active` 标记的 `materials/` PDF；根目录 export-/restore-/progress-/wrong- 等未知文件/目录保留。返回实际删除字节、成功数、失败数、保留数。`DataTools.StorageSection` 改为 `LaunchedEffect + Dispatchers.IO`，有加载/失败/刷新状态 | 入口：我的→存储空间。JVM `DeliveryGapTest.c41...` 覆盖旧缓存删除、未知文件保留、活跃恢复保留、活跃PDF标记保留；`LearningFeaturesTest.storage...` 更新为白名单语义。设备存储页面渲染未重新点清理（避免破坏测试库） | **代码/单元完成**；并发真实恢复+点击清理的整链路未重放；“部分失败”只在单元层验证返回值，未注入真实只读文件。 |
| C51 书架统计 | 部分：`verifiedCount = objectiveEvidence.size`，把自评算客观验证 | `NodeEvidence` 增 `guessed`；`PracticeAttempt.isObjectiveAttempt()` 与 `hasGuessMark()` 复用现有小测 JSON。书架拆为练习次数（含纸书批次）、客观作答次数、独立达标日期数、已验证知识点数；独立达标按日期去重，排除自评/提示/蒙对；`verifiedCount` 按节点 0/1。UI 写明单位 | 入口：学习工具→书架。JVM 覆盖仅自评、客观、蒙对、同日重复；C45 证据也显示蒙对 | **代码/单元完成**；书架新文案未在设备逐项截图，数值可回到原证据的 UI 路径沿用已有“打开最近任务”。 |
| F07 统一搜索 | 部分：同任务两道错题被去重成一条 | `distinctBy` 键加入 `wrongId`、`cardId`、`taskId`、标题和摘要；错题结果保留各自 id | JVM 同任务两道错题都返回；设备搜索入口沿用 1.7.17 已通过的路径，本轮未重复点 | **代码/单元完成**；中文输入法和更多记录类型未重跑设备。 |
| C20 旧题材料 | 部分：旧题可拼上另一书版当前书签 | `materialForWrong` 优先用 `WrongMeta.sourceBook/sourceEdition/sourceLocator`，否则用该题原任务的 `书籍/章节/版本/范围`；当前 `BookProgress` 只在同书同版时作候选；版本/位置缺失明确说明。`wrongCompare`、提问卡片、材料对话框统一使用 | JVM 换版不借用“乙版99页”；同书同版可用当前页；来源显示版本 | **代码/单元完成**；旧记录字段缺失时只显示已知部分，未补写历史。 |
| C01 十五分钟 | 部分：忽略当前学习窗口结束，只按下一节课算 | 可用终点取“当前窗口结束、下节课前缓冲、其他任务开始”的最早值；排除自己的 assignment；步骤分钟大于可用时间就跳过，不再把20分钟缩成5分钟；先区分“无可推进任务”和“无连续时间” | JVM 2分钟窗口拒绝、课前缓冲、推荐已有任务；原有 `LearningFeaturesTest` 适配 | **代码/单元完成**；设备“只有15分钟”入口未重新点（1.7.17 已点通过拒绝路径）。 |
| C40 题图分享 | 部分：FileProvider 未配置 files/evidence，真实点击报 Failed to find configured root | `file_paths.xml` 仅新增 `<files-path name="evidence" path="evidence/"/>`；provider 仍不导出，按 URI 临时授权。错题相机临时文件移到 `cache/capture/`，避免同一根路径问题。提问卡片优先取 ORIGINAL 角色图；旧记录无角色时明确“未分类”，不冒充原题 | 设备 `Gap1713UiTest.c40...`：真实读取保存的合成 JPEG，点击主动分享，实际出现 ChooserActivity；返回取消后错题记录不变。未向任何人发送 | **功能闭环（设备验证）**；厂商 chooser 差异未覆盖。 |
| C18 纸书里程碑 | 部分：只有 PaperResultBatch 的节点不进入“练过” | `paperBatchesForNode` 汇总 `paper-results:*`；里程碑 `practiced` 纳入纸书批次，`paperBatchCount` 单列；客观验证仍只取 objective attempts，纸书自评不改掌握/进度 | JVM 只纸书节点 `practiced=true、verified=false、paperBatchCount=1`；C51 练习数也含纸书批次 | **代码/单元完成**；设备里程碑页未用纸书夹具重走。 |
| C07 收工汇总 | 部分：跨日练习被算进传入日期 | `dayDoneSummary.practiceCount` 只计 `attempt.date == date` 且完成线内任务；有效时长仍按传入日期；空任务日/额外学习原有语义保留 | JVM 昨天+今天两条作答，今天只算1 | **代码/单元完成**；正常当日收工 UI 在 1.7.17 已通过，本版未重走。 |
| C09 收尾文案 | 部分：finish=ROAST 时收工弹窗仍固定两句 | `DayDoneDialog` 改为读取 `motivationPreferences().finish`，显示 `MotivationPanel`，复用现有文案库、换句和不重复历史；移除固定两句切换 | 设备 `Gap1713UiTest.c09...`：预置 ROAST，收工弹窗实际出现 roasts.txt 中的句子；开始/卡住路径仍复用已有偏好 | **功能闭环（设备验证）**；库耗尽/读取失败未单独注入。 |
| C53 脱敏报告 | 部分：自动错误 message 原样进入报告 | `FaultReport` 不再导出 `lastFault.message`；只导出受控 source/code、时间和 `autoMessageIncluded=false`；用户说明单独字段 `userNote`；设备/计数/偏好保持白名单 | JVM 合成 `私人笔记 /data/user/...` 不出现在报告；用户说明保留 | **代码/单元完成**；真实异常类型、AI 认证/额度异常未做真实调用。 |
| C60 资料主线 | 部分：只返回任务/文字书签，PDF 页码不恢复 | `MainlineBookmark` 增 `pdfPage`，保存时读取 `pdf-page:<node>`；`MainlineReturn` 请求记录由 `LocalMaterialPanel` 消费，复制/校验 PDF 后直接打开该页；阅读页 `.active` 标记保护 C41；临时阅读更新 `pdf-page`，不自动覆盖主线 | 设备 `Gap1713UiTest.c60...`：预置 PDF 第3页，进入任务自动打开离线 PDF 并显示第3页；返回任务。 | **功能闭环（设备验证）**；跨资料/Activity重建/进程恢复未全跑；非计网资料没有 PDF 页可恢复，仍只返回任务与书签。 |
| C19/C49 照片角色对照 | 证据不足：纸质照片题、角色关联和小屏大字号未验 | `WrongCompareDialog`/`WrongDetailDialog` 接入 `WrongMeta.tags`：ORIGINAL 默认显示；ANSWER/CORRECTION 在主动展开后显示；旧 `evidenceId` 标“未分类”；角色标签明确为原题/我的作答/参考答案/订正；两题对照保留各自身份 | 设备 `Gap1713UiTest.c19c49...`：合成原题图+订正图，默认只见原题图，展开后才见订正图。真实照片题/2倍字号未跑。 | **代码/单元+单设备验证**；1.3×/2× 字号、横屏、长图缩放未逐项验收。 |
| C61 工具辅助证据 | 证据不足：探针无法稳定进入小测，未确认漏洞 | 先修实际入口：C61 探针发现点击“开始5题小测”后弹窗被 TaskScreen 条件 item 的索引变化带走；把 `MotivationPanel`/纸书/难度项改为固定 item，保持弹窗。新增 `QuizDraft.startedAt`、全局 `tool-use`、`QuizResult.toolAssisted`；提交时若答题期间用过工具，`independence` 至少为1并写入客观结果；普通学习/旧成绩不受影响 | 设备 `Gap1713UiTest.c61...`：进入小测→选第1题→关闭→从“我的”进工具→计算1+2*3→返回继续→答完提交；实际结果 `toolAssisted=true` 且 independence≠0。JVM 验证纯规则 | **功能闭环（设备验证）**；未覆盖每个可达工具入口，也未验证重建/强杀；工具记录只按时间窗保守关联活动草稿。 |

## 2. 回归与原12项

- 原 12 项中受影响：C51/C18/C41/C40/C60/C09/C13/C17/C39/C45/C47/C57/C58/C59。设备本轮重跑 C09、C40、C19/C49、C60、C61 五组；C41/C51/C18/C20/C07/C53/C01/F07 以 JVM 窄回归为主。
- 未重跑原 6 项历史事务回归（同日撤销/更正、后续保护、低应用分与高自评、同ID换卷、备份再导出恢复）；未重跑 1.7.17 的 12 项完整 UI 组合、C39 真实系统选择器、C13/C17 设备往返。旧通过证据保留，但不冒充本版重新通过。
- 未改题稿、brief、`task_quizzes.json`、`horizon_task_quizzes.json` 或出题脚本；设备夹具使用合成五题。

## 3. 检查与构建

| 检查 | 结果 |
|---|---|
| `:app:compileDebugKotlin` | 通过 |
| 全量 JVM 单测 | **366 / 366 通过，0 失败，0 跳过**（44 个测试类；新增 `DeliveryGapTest` 12 项） |
| 设备 UI 窄测 | `Gap1713UiTest` **5/5 通过**：C09、C40、C19/C49、C60、C61 |
| 设备 | 新建 `yanxu-deepseek-gaps` / emulator-5562，Android13/API33；未操作 5554/5560 或其他人的数据 |
| `:app:assembleRelease` | 结果与安装包身份见第5节；`lintVitalRelease` 随构建 |
| 未执行 | 完整十组、所有字号/横屏/TalkBack、真机、升级/重启、真实 DeepSeek 调用、C41 真实恢复并发、C60 跨资料/进程恢复、C61 所有工具入口 |

## 4. 数据与边界

- 新增字段全部在现有 `StudyPlanVersion` 辅助记录/`QuizDraft`/`QuizResult` JSON，随 ZIP；没有新建数据库表、没有清库、没有改 taskId。
- C41 只清已知缓存；不改原图、待导出备份、安全副本、数据库、未知文件。
- C51/C18 只改派生统计，不重评分历史、不补写蒙对、不伪造 PracticeAttempt。
- C20 新增字段兼容旧记录；缺失版本/位置只显示缺失。
- C40 只开放 evidence 子目录的临时 URI；provider 仍 `exported=false`；分享由用户主动打开 chooser。
- C61 的辅助事件只影响当前活动草稿的提交，不回溯污染历史；工具结果本身不写成绩。

## 5. 发行身份

- 版本：1.17.1 / code 37。
- APK：`F:\学习app-codex17\dist\YanXu.apk`，18,454,510 字节，SHA-256 `fee65fb23055ca95b7dff12654143474294f2f7a0a8f6452ec29c5234338312c`；`YanXu-debug.apk` 为同一字节别名。
- 证书：`androiddebugkey`，SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与 1.6.0–1.17.0 相同）。
- 安装核对：release 安装到隔离 `yanxu-deepseek-gaps` / emulator-5562；`dumpsys` 显示 versionCode 37 / versionName 1.17.1，启动无 FATAL。UI 五组探针运行的是同一 AVD 上的 debug 构建，不冒充 release 全量验收。
- 源码提交：`d9184c314ee27eff2e8085baccb129a1da603e48`；`dist/manifest.json` 的 `sourceCommit` 指向该提交。
- 分支：`codex/delivery-gaps-1.17`；推送后核对远端 SHA。当前工作区其他人的在途改动未被带入本提交。
