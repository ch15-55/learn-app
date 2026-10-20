# 2.0.7 交付：完成 F10 与执行/撤回一致性

> **口径更正（2026-10-20 追加，原文未删）**：本文件第“六、测试与证据”里的 96 项设备结果来自 `connectedDebugAndroidTest`，安装的是 **debug** APK，不能当作正式包功能回归。正式包上重新跑过的结果、以及 2.0.6→2.0.7 升级会因旧日志迁移 NPE 而整次启动失败这一缺陷，见 `acceptance-2.0.8-release-closure.md`；2.0.7 的包已被 2.0.8 取代，本文件保留原样作为当时记录。

日期：2026-10-20。分支 `main`。基线 **2.0.6 / code49**（源码发行提交 `612fa2f`，交付文档 `f302296`）。本轮目标版本 **2.0.7 / code50**。

口径：本文件只写本轮有实际证据的结果。真实模型链路、真机、TalkBack、性能基准等没有跑到的，一律写“未验收/未执行”，不拿本地替身或工具数量冒充完成。

---

## 一、交付身份

| 项 | 值 |
|---|---|
| 源码版本（`app/build.gradle.kts`） | 2.0.7 / versionCode 50 |
| APK 内版本（`adb dumpsys`） | `cn.yanxu.study` versionCode 50 / versionName 2.0.7 |
| 包名 | `cn.yanxu.study` |
| 构建类型 | release（`assembleRelease`，内含 `lintVitalRelease`） |
| dist 文件 | `dist/YanXu.apk`（别名 `dist/YanXu-debug.apk` 指向同一份 release 包） |
| 字节数 / SHA-256 | 18,968,697 字节 / `ca91120dfca6c259e0ae64716e397e0cc97045e2f998149b7138fdb2b5555366` |
| 签名证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与 2.0.4/2.0.5/2.0.6 同一张），v2 + v3，v1 未启用 |
| 安装后 `/data/app` base.apk 哈希 | `ca91120dfca6c259e0ae64716e397e0cc97045e2f998149b7138fdb2b5555366`（与 dist 一致） |
| 数据库 schema | 未变更（沿用原库与用户数据） |

上一版 2.0.6 包：`dist/YanXu.apk` 18,919,549 字节，SHA-256 `16b5f85e6cba8e95499750e0e5266bf798654cc698d387a6fde8eaa3819e3a7c`（仅作对照，本轮会重新生成）。

设备环境：Android 13 / API33 模拟器 `yanxu-205-review`（`emulator-5610`），破坏性用例显式传 `-e ownedAvd yanxu-205-review`。

---

## 二、本轮范围

按顺序做三件事：

1. **修共享执行基础（A01–A07）**：工具结果回灌模型、原子领取与状态机、预览指纹、按记录撤回、操作日志分行、材料不能授权、设备保护默认拒绝。
2. **补齐 F10 领域缺口**：课表写入、提醒配置、备份交接、任务创建/编辑/移除、任务笔记与概念卡分开、纸书结果、复习篮子等。工具注册表从 23 项增至 **36 项**（数量取自 `AiProtocol.specs` 实际统计，不是宣传口径）。
3. **默认小测覆盖扫描**：在整个基础计划上按稳定单元扫描，输出适用数、匹配数、范围错误数和真实缺稿数。

未做：重写已通过的无关模块；补题稿（题稿/brief 正在单独复核，缺稿保留为依赖）；真实 DeepSeek 付费调用（无授权 Key）。

---

## 三、A01–A07 逐项

### A01 查询结果必须进入下一轮决策

**问题（2.0.6）**：`applyChatResult` 执行工具后只把 `ids.lastOrNull()` 挂到消息；`chatRequestMessages` 从不把本地执行结果回给模型，也没有继续循环。助手查到东西后就停住，或要求用户把工具卡内容复制回来重新问。

**本轮实现**：

- `StudyViewModel` 聊天发送处加入**有界循环**：`while (round < AiProtocol.MAX_ROUNDS)`（MAX_ROUNDS = 3），每轮把 `AiActions.toolResultMessage(records)` 作为 user 消息追加进 `chatRequestMessages`，再发下一次请求；单条回复最多解析 `MAX_CALLS = 6` 个操作。
- 结果回灌是有界的：每条记录正文裁剪到 1200 字、整段 6000 字，只回“工具 + 状态 + 摘要 + 必要详情”，不把整库塞进上下文。
- 状态标签明确区分成功 / 待确认 / 失败 / 数据已变化；待确认和失败在回给模型的文本里显式写“不能说已经完成”。
- 无进展（本轮全是 PREVIEW 或 FAILED）立即停止并写 `loopNote`；达到轮数上限仍残留未执行操作时，如实提示“后面还有操作没有执行，请分批继续”，不静默丢掉。
- 消息结构改为 `ChatMessage.actionIds: List<String>`，气泡按 `actionIds` **逐条**渲染结果卡，不再只展示最后一个；`actionId` 保留最后一条供旧路径使用。
- 保留单次明确小修改直接执行，没有退回“所有操作都要确认”。

**验证**：`AiChatLoopDeviceTest`（设备，传输层为受控替身，其余走产品同一条路径）覆盖“查询→唯一定位→改→读回→撤回”、一条回复多个操作均可见并分别撤回；`AiActionConsistencyTest` 覆盖并发同请求只执行一次。

**残留**：真实模型（DeepSeek）多轮回灌未跑——无授权 Key，见第八节。

### A02 幂等、业务写入与记录一致

**问题**：`runAiAction` 在事务外查 requestId、事务外写记录；并发同请求会重复执行；“数据已变但卡片显示失败，重试再执行一次”。

**本轮实现**：

- **原子领取**：进入事务后先 `dao.deleteVersion("ai-claim:$requestId")` 取 SQLite 写锁，再 `aiActionByRequest(requestId)` 查重。此前四个并发协程会同时读到“无记录”，修完只有一个能领到执行权。
- 执行前先写 `status = RUNNING`（`pending` → `running`），纯数据库写入与成功记录在同一事务；外部效果（计时、文件）走持久状态幂等，不把“启动了一个异步函数”当成已生效。
- 状态机：`pending / running / stale / preview / failed / cancelled / reverted / done`，重开 App 可查；结果卡按状态显示，不支持撤回的操作显示“这次操作不支持撤回”而不是给一个点了没用的按钮。
- 记录按 `ai-action:<id>` 分行存、`ai-action-req:<requestId>` 做幂等键、`ai-action-index` 只放 200 条摘要索引；撤回所需数据不因列表截断而丢失。

**验证**：`AiActionConsistencyTest`（并发同请求只执行一次、跨会话同 requestId 不碰撞、执行后中断可查）、`AiActionDeviceTest` 8 项沿用通过。

### A03 确认绑定用户看过的差异

**问题**：`confirmAiAction` 重新读 before 后直接 dispatch，没有比较预览时的版本；`task.replan` 接受 `to` 但执行用 `replanForward(from)`，可能越过用户确认的范围。

**本轮实现**：

- 预览（`Preview`）保存摘要、详情、before、实体 id 集合与失败标记；确认时重新计算差异并比对实体集与范围，不一致则转为 `stale`，要求重新确认，不执行用户没看过的更大范围。
- `from` / `to` 在查询、预览和写入三处一致传递，不再出现“收了参数却忽略”。
- 用户确认只绑定本批对象与本批动作，不是全局无限授权；`task.replan`、`notes.delete`、`tasks.remove`、`timetable.remove` 等破坏性动作仍走 `confirm = true`。

**验证**：`AiActionConsistencyTest` 中预览后手改数据再确认的用例；`AiActionDeviceTest` 预览/确认/撤回链路。

### A04 撤回绑定具体操作

**问题**：`undoTaskMove()` / `undoReplan()` 依赖共享撤回槽位；`notes.create` 的 after 靠“同标题查找”；字段级撤回走整对象序列化相等。

**本轮实现**：

- 撤回按记录 id 定位，两次移动后撤第一条只影响第一条；无法安全撤回时说明具体冲突，不偷偷撤最后一批。
- `notes.create` 用本次创建的实体 id 存 before/after，不靠标题查找，避免错撤旧卡。
- **字段级撤回**：`notes.update` → `undoConceptCardFieldEdit`（只回滚本次改的 `title / explanation / example / confusion / nodeId`），`bookmark.update` → `undoBookmarkFieldEdit`（`sectionIndex / locator / nextExercise / passage / vocabulary`）。后续手动改了别的字段，本次撤回仍然可用；本次没改的字段不被覆盖；冲突字段拒绝并给出具体提示。
- `time.correct` 按“任务 + 日期 + 受影响的会话”限定，撤回不清零该任务其他日期的会话；`score.correct` 保留原 mode 与更正来源，不统一改写为“基础”。
- 提醒类操作撤回经 `AiSettingsBridge` 走真实持久化入口写回（更新后 `delay(250)` 读回校验），不是只改内存。

**验证**：`AiActionConsistencyTest.undoingAFieldChangeKeepsLaterEditsToOtherFields`（改 A 字段→手动改 B 字段→撤回 A，B 保留）、时间/分数更正独立撤回用例。

### A05 操作日志不再变成新的大行风险

**问题**：2.0.6 把最近 200 条记录连 before/after 塞进同一个 `ai-actions` JSON 行，长笔记和预览快照累积会重演 D01 类单行读取问题。

**本轮实现**：

- 记录改为**按操作分行**：`ai-action:<id>` 单条、`ai-action-req:<requestId>` 幂等键、`ai-action-index` 只存 200 条摘要（`INDEX_LIMIT = 200`）。
- 字节有界：单记录 96 KB、分片 40 KB、详情 4000 字；查询分页/裁剪。
- 迁移：`Repository.initialize` 在 `migrateOversizedChatSessions()` 之后调用 `AiActionRepository.migrateAiActionLog()`，把 2.0.6 的单行 `ai-actions` 拆成新结构并补幂等键与索引，然后删除旧键。旧记录、ZIP 恢复和重启保持可读。

**验证**：`ChatSplitMigrationTest`（老结构迁移后可读）、`BackupRoundTripAiStateTest`（ZIP 往返后操作状态与撤回状态仍在）、`Deep1711RepositoryTest`。

### A06 结构合法不等于得到授权

**问题**：`AiActions.kt` 原注释认为“协议块来自模型而非材料正文”就能阻止材料指令，这不成立——模型完全可能被材料诱导输出合法操作块。

**本轮实现**：

- 新增 `AiAuthPolicy.of(text, hasMaterials)`：从**用户原话**推导本轮授权。命中“只总结/只看/别改”等只读短语且去掉否定式后没有写动词，本轮即 `readOnly`，执行层拒绝任何写工具并给出理由；材料存在不提升权限，只作为提示写入 `AiAuth.hasMaterials`。
- 只读场景零写入：`AiChatLoopDeviceTest` 的用例断言“只总结这份材料”后数据库没有任何业务行变化。
- 正常明确修改不增加无意义确认；删除/覆盖/外发与批量改动仍走预览授权。
- 工具结果回灌文本不包含 Key、原图与 ZIP 内容。

**验证**：`AiChatLoopDeviceTest` 只读材料注入零写入用例；`AiProtocolTest` 只读授权与有界结果断言。

### A07 设备保护恢复为默认拒绝

**问题**：`DeviceGuard.requireOwnedEmulator()` 没传 `ownedAvd` 时只校验“确实是模拟器”就返回，后续用例可能清空别人正在用的模拟器。

**本轮实现**：

- **默认拒绝**：缺参数、空值、不以 `yanxu-` 开头，直接在清库前 `assertTrue` 失败，不再“是模拟器就放行”。
- 身份核验：`ownedAvd` 必须等于 `ro.boot.qemu.avd_name`；额外校验 `ro.kernel.qemu == "1"` 与 `Build.FINGERPRINT` 含 `generic / emulator / sdk_gphone / dev-keys`。
- 所有含 `clearAllTables` 的破坏性测试统一插入该保护（本轮为 15 个既有测试文件补了调用）；非破坏性检查不加无关限制。

**验证**：本轮全部破坏性设备用例在 `emulator-5610` + `-e ownedAvd yanxu-205-review` 下通过；`AiChatLoopDeviceTest`、`Deep1711RepositoryTest` 等在缺少参数时会先失败而不是清库。

---

## 四、F10 领域补齐（工具注册表 23 → 36）

数量取自 `AiProtocol.specs` 实际统计。本轮新增 13 项：`tasks.create / tasks.update / tasks.remove`、`timetable.add / timetable.update / timetable.remove`、`reminders.query / reminders.update`、`tasknotes.query / tasknotes.update`、`paperresult.record`、`review.basket`、`backup.prepare`。

| 领域 | 工具 | 入口 / 业务方法 | 持久化 | 撤回 | 本轮证据 |
|---|---|---|---|---|---|
| 任务创建/编辑/移除 | `tasks.create` `tasks.update` `tasks.remove` | 走与计划页一致的校验（时长 `TaskLimits`、起始分钟 0..1439） | 任务与排期表 | `tasks.remove` 先预览，优先可恢复归档，保留成绩/计时/错题引用 | `AiActionNewToolsTest` |
| 课表写入 | `timetable.add` `timetable.update` `timetable.remove` | 复用课表业务接口与冲突校验，周次/单双周/精确日期均可传 | 课表与挡期表 | 新增/编辑/删除分别按记录撤回 | `AiActionNewToolsTest` |
| 提醒配置 | `reminders.query` `reminders.update` | 走真实偏好入口（`AiSettingsBridge`），不因“在 SharedPreferences 里”而跳过 | 偏好持久化 | 撤回时写回并读回校验（`reminders.value` / `roastRollover.value`） | `AiActionNewToolsTest` |
| 备份交接 | `backup.prepare` | 只做准备/检查，位置由用户在系统文件选择器授权；不把 ZIP 上传给模型 | 不落业务库 | 取消后原库保持 | `AiActionNewToolsTest` + `BackupRoundTripAiStateTest` |
| 任务笔记（与概念卡分开） | `tasknotes.query` `tasknotes.update` | 按 `taskId` 定位用户任务笔记/草稿，长度 4000 字上限 | 任务笔记 | 按记录撤回 | `AiChatLoopDeviceTest`、`AiActionNewToolsTest` |
| 概念卡 | `notes.query` `notes.create` `notes.update` `notes.delete` | 按实体 id 定位，字段级撤回 | 概念卡 | 字段级 | `AiActionConsistencyTest` |
| 纸书练习/成绩 | `paperresult.record` `score.correct` | 用户明确补报/更正才写，保留原始证据与来源；不自动代答 | 成绩与记录 | 独立撤回，保留原 mode 与来源 | `AiActionConsistencyTest`、`AiActionNewToolsTest` |
| 复习篮子 | `review.basket` | 按 `wrongId` 加入/移出与日期 | 复习篮子 | 按记录撤回 | `AiActionNewToolsTest` |
| 计时 | `timer.start` `timer.pause` | 经 `AiTimerBridge` 读回实际唯一会话与管控状态，服务未成功前不说“已开始” | 会话 | 状态可见 | `AiChatLoopDeviceTest` |
| 书架/书签 | `bookmark.update` | 字段级更正，不改历史 | 书签 | 字段级 | `AiActionConsistencyTest` |
| 查询域 | `tasks.query` `timetable.query` `wrong.query` `notes.query` `books.query` `records.query` `prefs.query` `backup.status` | `limit` 1..50 有界 | 只读 | — | `AiProtocolTest` |

**未接入/部分接入**：真实 AI 端到端调用这些工具（缺 Key）；`backup.prepare` 只做到准备与交接，真正的导出/恢复位置仍由用户在系统选择器完成（禁止任意路径不等于不能接，但也不越权代用户选路径）；书架资料引用、学习报告等仍以查询为主。

---

## 五、默认小测覆盖扫描（不把缺稿说成已交付）

扫描范围：实际基础计划、默认日计划、重排/延期/carry 续学、二轮。输出见 `requirements/evidence/2.0.7-ai-completion/quiz-coverage-207.txt`。

| 指标 | 数 |
|---|---|
| 适用任务总数 | 56 |
| 已绑定五题 | 19 |
| 本节无题稿（真实缺稿） | 37 |
| 范围变化待重新配 | 0 |
| 无范围 | 0 |
| 词汇待记录 | 0 |
| 范围错误 | 0 |

结论：**范围解析本身没有错误**（0 范围错误、0 无范围、0 待重配），缺的是内容——37 个任务所在单元没有题稿。题稿/brief 正在单独复核，本轮不擅自补卷、不并题、不凑五道，缺稿如实保留为依赖。此前“至少一个默认任务有五题”的设备断言不能证明“每任务五题”，本轮已改为全量扫描输出。

---

## 六、测试与证据

| 项 | 结果 |
|---|---|
| JVM 单元测试 | 66 类 / **473 例**，0 失败 0 错误 0 跳过（`cleanTest` 后重跑） |
| 设备仓库批次（13 类一批） | **71 例**通过，0 失败 0 跳过（`emulator-5610`，API33） |
| UI 与既有 AI 套件（逐套件独立进程） | `AiActionDeviceTest` 8、`NavigationTest` 1、`StudyFlowDeviceTest` 2、`Visual170DeviceTest` 1、`Regression204UiTest` 4、`Round1710UiTest` 1、`TaskLargeFont206Test` 2、`Remediation203UiTest` 2，全部通过 |
| `ChatMultiAttachmentTest` | 4 例，在专用 AVD `yanxu-chat-multiselect`（`emulator-5620`）上通过 |
| 合计设备用例 | **96 例通过，0 失败 0 跳过** |
| 真实 DeepSeek 链路 | 未跑（无授权 Key） |

`ChatMultiAttachmentTest` 属于并行线的“聊天最多六张图”用例（提交 `b3a3725`），硬校验 AVD 名必须为 `yanxu-chat-multiselect`。首次在 `yanxu-205-review` 上 4 例全失败，原因是设备归属不符（`expected yanxu-chat-multiselect but was yanxu-205-review`），不是产品缺陷；换到专用 AVD 后 4/4 通过。这里如实记录“先失败后通过”，没有把首次失败藏起来。

本轮新增/改动的测试：`AiActionConsistencyTest`、`AiActionNewToolsTest`、`AiChatLoopDeviceTest`、`DefaultQuizCoverageScanTest`、`AiProtocolTest`（+4 例）、`DeviceGuard`（默认拒绝）、`AiActionDeviceTest`（记录存储与并发断言更新）。

证据目录：`requirements/evidence/2.0.7-ai-completion/`
- `quiz-coverage-207.txt` 默认小测覆盖扫描
- `unit-207.log` JVM 测试日志
- `device-207-batch.log` 设备仓库批次日志
- `device-207-ui.log` UI 套件日志
- `device-207-chat.log` 聊天多图套件日志（专用 AVD）
- `build-release-207.log` release 构建日志

APK、完整数据库与敏感原始日志留在忽略目录，不入库。

---

## 七、未验收 / 遗留（分开写，不混为“完成”）

1. **真实 AI 阻塞**：DeepSeek 真实多轮“查→改→读回→撤回”、F01 拍照识题、F08 课表 AI 提取、图像理解与 OCR 均未跑。本轮只用了受控替身与本地数据，付费调用次数为 0。
2. **题稿缺口**：37 个任务所在单元无题稿，保留为依赖。
3. **真机 / TalkBack / 桌面小组件 / 性能 p50/p95**：本轮未跑，沿用历史结果与版本场景核对，不造通过。
4. **升级与重启**：本轮未做 2.0.6 → 2.0.7 的真实覆盖升级与计时重启 seed→动作→verify（未执行，不算通过）。
5. **ZIP 边界**：照片/PDF/附件引用、损坏包、缺附件、取消与失败恢复未逐项补测，只验证了操作日志分行后的老结构迁移与新 ZIP 往返。
6. **`backup.prepare`** 只做交接，不代用户选择导出/恢复位置。
7. **F02–F07 等 55 条**沿用 2.0.5/2.0.6 实现，本轮未逐项设备复测，矩阵中记为“未执行本轮”。

---

## 八、Git 与产物

- 分支：`main`，远端 `https://github.com/ch15-55/learn-app`
- 提交（分批）：
  - `9c4941c` feat(ai): 源码、版本号与 `VERSIONING.md`（A01–A06 + F10 新领域，23 → 36 工具）
  - `225a6aa` test: 设备保护默认拒绝、四个新设备套件、`AiProtocolTest` 扩充
  - `f8dd719` docs: 交付文档、65 条矩阵、证据目录、`dist/manifest.json`
- 提交前均执行 `python tools/git_backup_check.py`，三次均为 `problems=0`
- 推送：`b37cb11..f8dd719  main -> main`，成功
- 本地 `git rev-parse HEAD` = `f8dd719f9870c3aaf32886e13ef76ebd1e092f1c`
- 远端 `git ls-remote origin refs/heads/main` = `f8dd719f9870c3aaf32886e13ef76ebd1e092f1c`（一致）
- 随后一次“补记提交与推送结果”的文档提交同样推送成功，之后本地 HEAD 与远端再次核对一致
- 未纳入他人改动：`drafts/_qc-dump/`、`drafts/task-quizzes/_dump_batch-*.txt`、`drafts/task-quizzes/_qc_dump.py`、`drafts/task-quizzes/_qc_scan.py`、`tools/verify_205_release.py`、`tools/verify_h6_cpp_outputs.py` 保持未跟踪，未暂存、未清理
- APK 本体按 `.gitignore`（`dist/*.apk`）不入库；`dist/*.apk.sha256` 与 `dist/manifest.json` 记录真实哈希
- Git 快照不等于已通过验收，也不代替手机学习数据备份
