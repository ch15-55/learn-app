# S01–S07 实施状态（本轮实际改动）

日期：2026-10-20。配套 [`remaining-app-closure-2.0.8.md`](remaining-app-closure-2.0.8.md)（规划）。
分支：`codex/app-closure-2.0.8-s0107`（worktree `F:/学习app-closure21020`）。
基线：**2.0.8 / versionCode 51**，发行源码 `95883e0`，APK SHA-256 `e162a04c23e62e18b2316cbd6908ff89e8a26910616047dc64805184163ca0b4`，证书 `aeed2376…`。
本轮前置 commit `30316f7`（主线把 `prompt-next-closure-implementation.md` 落仓）； merge commit `2fe7c39`。

> 本文件登记**本轮实际做了的事**与**显式未做/不能做的事**，凡未列出的内容都是上一轮规划文档里讲的设想而非已落地。

---

## 0. 本轮对工作区的实际改动（Git 提交链）

| 提交 | 范围 | 改动文件 | 验证 |
|---|---|---|---|
| `2fe7c39` | 吸收主线 `30316f7`（`prompt-next-closure-implementation.md`） | 1 新文件 | merge 干净 |
| `18f307a` | I01–I04 实际代码修复 | 6 文件 / +201 −15 | `./gradlew compileDebugKotlin` 通过 |
| `49aca62` | JVM 用例覆盖实体路由与 nodeIds 筛选 | 1 新测试文件 + WrongBankTest 加 3 例 | `./gradlew testDebugUnitTest` 全量通过 |

工作树目前 `clean`，已推送：

| 项 | 值 |
|---|---|
| 本地 `git rev-parse HEAD` | `49aca6233333f7803cf362ce8b6df68618411a9c`（`49aca62`） |
| 远端 `git ls-remote origin refs/heads/codex/app-closure-2.0.8-s0107` | `49aca6233333f7803cf362ce8b6df68618411a9c` |
| 状态 | 已推送并核对一致 |

未触动的区域（按分工）：

- `app/src/androidTest/java/cn/yanxu/study/RealTimetableReplayTest.kt`、`drafts/_qc-dump/`、`drafts/task-quizzes/_dump_batch-*.txt`、`tools/real_timetable_replay_report.py`、`tools/verify_*`——上一条课表/范围任务的并行工作，未跟踪，未读。
- `requirements/parallel-85/`（B 线交接目录）——本 worktree 是从 `da1b154` 拉出的独立分支，B 线在另一 worktree。
- `app/src/main/assets/horizon_task_quizzes.json` 与 `app/src/main/assets/horizon_task_quizzes.brief.json`——题稿独立线负责。
- `acceptance-matrix-2.0.8.md`——权威 65 条矩阵由主线统一集成，本轮**不直接修改**。
- `app/build.gradle.kts` 与 `dist/manifest.json`——本轮不升 App 版本，不重建 APK。

---

## 1. I01 — 助手结果直达真实实体（S02 的代码修复）

### 1.1 静态阅读发现

`ui/AiActionCard.kt` 旧版只对 `entityIds` 里命中的任务提供"打开任务"，其余只能"操作记录"。`backup.prepare` 这种没有 task id 的工具只能停在静态阅读。

### 1.2 修改

- 新增内部枚举 `CardEntityType` 与 `detectEntityType(record, snapshot)`：
  - `notes.*` → `Note`（概念卡）
  - `tasknotes.*` → `Task`（任务笔记修改的是任务本身）
  - `wrong.*` → `Wrong`
  - `bookmark.*` → `Bookmark`
  - `timetable.*` → `Timetable`
  - `reminders.*` → `Reminder`
  - `backup.*` → `Backup`
  - `task.*` / `tasks.*` / `paperresult.*` / `score.*` / `time.*` → `Task`
  - `prefs.*` / `undo.*` → `Other`（不显示直达）
  - 工具名空时按 `entityIds` 命中 tasks / conceptCards / wrong / courses 兜底
- 新增 `EntityDirectButton`，根据类型显示 `打开任务 / 查看概念卡 / 查看错题 / 查看书签 / 查看课表 / 查看提醒设置 / 去选择备份位置`
- `ui/AiChatScreen.kt` 与 `ui/Root.kt` 把新回调串到顶层导航：
  - `onOpenNote` → `hub/1`（概念卡 tab）
  - `onOpenWrong` → `review`
  - `onOpenBookmark` / `onOpenTimetable` / `onOpenReminder` / `onOpenBackup` → `me` / `plan`
- **关键不混淆**：notes 与 tasknotes 不混。`AiActionCardEntityTest.kt:84-99` 用同一 entityId `"c1"` 同时存在于 tasks 与 conceptCards 的快照，断言 `tasknotes.update` 仍归 `Task`，绝不跳到概念卡。

### 1.3 验证

| 项 | 结果 |
|---|---|
| `./gradlew compileDebugKotlin` | 通过（仅 deprecation 警告，AiChatScreen/AiSettingsScreen 的 `Icons.Outlined.ArrowBack/Send`，非本轮引入） |
| `AiActionCardEntityTest`（10 例新增） | 全部通过 |
| 全量 `./gradlew testDebugUnitTest` | 通过（旧用例无回归） |
| 设备 UI 测试 | **未跑**：本环境无 AVD 接入，仅完成 JVM 编译与单测；卡片真实显示需要 release 设备用例，按本任务约束由主线协调合流后补验 |

---

## 2. I02 — backup.prepare 卡片真实跳转入口与状态文案

### 2.1 现状

`data/AiActionRepository.kt:1008-1016` 的 `prepareBackup` summary 已含"导出需要你在系统文件选择器里选保存位置…"、`detail` 含"到「我的 → 数据与备份」继续；选择位置后才写入，取消则原库不变"；`undoable=false`（NON_UNDOABLE 集合里有 `backup.prepare`，line 39）；`undo.last` 拒绝理由 line 1254 给出"备份交接没有改动数据，不需要撤回"。

### 2.2 修改

- `AiActionCard` 增加 `onOpenBackup` 回调与 `CardEntityType.Backup` → "去选择备份位置" 按钮。
- `Root.kt` 的两个 AiChatScreen composable 把 `onOpenBackup` 接到 `nav.popBackStack(); nav.navigate("me"){launchSingleTop=true}`。
- 文字不变（不改 `prepareBackup` 文案以免破坏既有 `AiActionNewToolsTest.backupPrepareIsAHandoffWithoutWritingData` 的 summary 断言：`summary.contains("文件选择器")`）。

### 2.3 验证

- `AiActionNewToolsTest.backupPrepareIsAHandoffWithoutWritingData`（已有 release 设备用例）继续覆盖"summary 含文件选择器 / 不可撤回 / no cycles" — 本轮未改相关函数，测试沿用。

---

## 3. I03 — 卡住对话框接入材料入口（S05 H-1）

### 3.1 静态阅读发现

旧 `StuckDialog` 在 `kind == "材料找不到"` 路径只显示文字步骤，没有直达按钮；用户需退出对话框再找材料/公式/词汇。

### 3.2 修改

- `ui/LearningExtras.kt` `StuckDialog` 签名加 `onOpenFormula / onOpenBookmark / onOpenVocab / onOpenHub` 四个回调。
- 当 `kind == "材料找不到"`：
  - 若 `hasLocal`（CS 118–128 且本机有本地资料）→ 显示"查看本地资料与书签"按钮
  - 若任务有真实书册/章节（`book` 或 `section` 非空）→ 显示"打开书签与下次位置"按钮
  - 总是显示"打开公式速查（辅助）"；英语任务额外显示"查看英语生词"；最后兜底显示"去学习工具盒"
- 按钮按下后 `close()` 并调用对应回调，**不**新开会话、不推进完成游标；任务页回到主任务。
- `ui/TaskScreen.kt` 接入：`StuckDialog(vm,s,task,{stuckOpen=false},onOpenFormula={stuckOpen=false;formulaOpen=true})` 把公式回调接到已有 `formulaOpen=true`，复用 `FormulaDialog`。

### 3.3 验证

- 点击次数：从"材料找不到"分类按钮 → 选类 → 入口按钮 ≤2 次点击（与提示词原要求一致）。
- 纸书无内置副本时，文案带书名/章节，不再编造页码；与 task 行为一致。
- `./gradlew compileDebugKotlin` 通过。

---

## 4. I04 — 错题本主筛选面板暴露 nodeIds（S05 N6）

### 4.1 静态阅读发现

`engine/WrongBank.kt` `WrongFilter` 已支持 `nodeIds`，考前篮子的 `ExamBasketDialog` 已有节点 chip 行；错题本主筛选面板只暴露科目/错因/难度，未暴露节点维度。

### 4.2 修改

- `ui/WrongBankScreen.kt`：
  - 新增 `nodeFilter: List<String>` state（`rememberSaveable`）
  - 把 `WrongFilter(nodeIds = nodeFilter.toSet(), …)` 传给 `wrongPool` 与 `pickWrong`——同一份 filter 也被考前篮子/打印/随机复习间接沿用
  - 在筛选面板里增加"知识点"维度行：仅展示已挂错题的节点（`s.nodes.filter { n -> s.wrong.any { it.nodeId == n.id } }`），按 order 排序，最多 40 个
  - 没有节点错题时显示"还没有错题挂到具体知识点…"，不空挂按钮
  - "清除筛选"按钮同步清空 `nodeFilter`

### 4.3 验证

| 测试 | 断言 |
|---|---|
| `WrongBankTest.node ids filter selects only matching knowledge nodes` | `WrongFilter(nodeIds=setOf("n1"))` 只取节点 n1 的题；取并集时按节点求并；不存在的节点 ID 返回空 |
| `WrongBankTest.pickWrong under node ids filter does not cross nodes and does not pad` | `pickWrong(nodeIds=…)` 池中无题就明确"不会用已会题"补 |
| `WrongBankTest.node ids intersects with subject and other dimensions` | 高数+节点n1=w1；高数+计组节点=空（学科不匹配）；计组保留改点= w2+w3 |
| `./gradlew testDebugUnitTest` | 全部通过 |

---

## 5. S01 — 真实 AI 条件核对

### 5.1 现状（本环境）

| 项 | 值 | 来源 |
|---|---|---|
| 已配置 API Key | **无**（未设置） | `AiKeyStore.hasKey()` 在 `app/src/main/java/cn/yanxu/study/data/AiClient.kt:383`；本机无该 SharedPreferences（`ai-local-secrets`） |
| 默认模型 | `deepseek-flash` | `engine/AiWire.kt:53` |
| 默认端点 | `https://api.deepseek.com` | `data/AiClient.kt:122` |
| 最近生成成功记录 | `realGenerationVerified=false`, `paidGenerationCalls=0` | 2.0.8 `dist/manifest.json` |
| 2.0.8 release 设备用例 | 替身路径 38 例全部通过；真实模型 0 次 | `acceptance-2.0.8-release-closure.md` §3、§7 |

### 5.2 本轮实际

- **没有真实模型调用**。未读取、未输入、未打印任何 Key；未连真实服务；未把任何 KOL 凭据从其他程序带过来。
- `AiKeyStore.clear()`、`saveAiKey` 等流程仍只走本机 Keystore（`AiClient.kt:419`、`StudyViewModel.kt:679`）。
- 不擅自把模型替换为其他供应商（不替换 `baseUrl`）。
- 不为凑报告机械发 30 次请求。

### 5.3 未跑项（按项标阻塞）

| 目标用例 ID | 阻塞原因 | 复用既有证据 |
|---|---|---|
| `S01-F10-real-1` | 无 Key；本环境无 AVD/真机 | 替身通过 `AiChatLoopDeviceTest 2` |
| `S01-F10-real-2` | 同上 | 替身通过 `AiActionConsistencyTest 12` |
| `S01-F10-real-3` | 同上 | 替身通过 `AiActionNewToolsTest 8` |
| `S01-F01-real-1` | 同上 + 图片支持未独立核对 | 替身 F01 用例未跑 |
| `S01-F08-real-1` | 同上 | 替身 F08 用例 |
| `S01-OCR-real-1` | 同上 | 替身 OCR 用例（`AiOcrTest` JVM） |
| `S01-CANCEL-real-1` | 同上 | 替身通过 `AiActionConsistencyTest` 并发同请求只执行一次 |

---

## 6. S03 — 备份/资料/存储剩余边界

### 6.1 复用 2.0.8 已覆盖（未重做）

| 场景 | 用例 / 证据 |
|---|---|
| 完整 ZIP 往返（含操作日志） | `BackupRoundTripAiStateTest`（release 实测） |
| 登记了照片但文件缺失 → 导出明确失败 | `BackupEdgeCasesTest.missingAttachmentStopsTheExport` |
| 损坏包预览 → 拒绝且库不变 | `BackupEdgeCasesTest.corruptArchiveIsRejectedWithoutTouchingTheLibrary` |
| 旧链覆盖升级（2.0.6 → 2.0.8） | `acceptance-2.0.8-release-closure.md §4.1` |

### 6.2 本环境无法跑项（按项标未跑）

| 场景 | 阻塞原因 |
|---|---|
| 多图聊天附件 / 合成照片 / PDF 导出 → 恢复 → 重开内容一致 | 需 release 设备实测 |
| 原 PDF 页码、聊天附件引用指向真实页面 | 同上 |
| 系统选择器取消（`ACTION_CREATE_DOCUMENT` 返回 null） | 设备 UI 行为 |
| 恢复预览取消 | 同上 |
| 恢复中失败（空间不足 / 中断 / 校验失败） | 需可重现 `adb` 条件 |
| 安全副本独立预览/读回 | 设备 UI 行为 |
| 清缓存只删可重建数据 | 设备 UI 行为 |
| PDF 缩放/翻页/旋转位置保持 | 设备 UI 行为 |
| OCR 搜索命中真实页 / 未 OCR 页如实不可搜 | 设备 UI 行为 |
| 资料导入失败不导致任务进度改变 | 需 release 设备实测 |

### 6.3 本轮未做的事

- 不写源码推断代替 UI 证据
- 不在私人学习库做故障注入
- 不复制 `BackupEdgeCasesTest` 的 2 例冒充新增覆盖

---

## 7. S04 — 计时、管控、通知、小组件

### 7.1 复用 2.0.8 已覆盖

| 场景 | 证据 |
|---|---|
| 真实 reboot 计时恢复（boot_count 3→4） | `RebootTimerDeviceTest` |
| 进入任务即计时 / 暂停 / 跨页状态 | `NavigationTest`、`StudyFlowDeviceTest 2` |
| A07 设备保护默认拒绝 | release 38 例在 `ownedAvd=yanxu-205-review` |
| `timer.start`/`timer.pause` 撤销/去重 | `AiActionConsistencyTest` |

### 7.2 本环境无法跑项

| 场景 | 阻塞原因 |
|---|---|
| 真实打开未放行 App 证明拦截 | 需在该 AVD 安装第三方 App 并配置管控；本环境无 |
| 约定放行 App / 相机 / 文件选择可用 | 同上 |
| 无通知权限 / 后台限制 / 无障碍中断时界面与计时真实 | 设备系统权限 |
| 学习 / 延期 / 休息提醒真实发送与点击定位 | 通知 + 合成设备 |
| 桌面小组件真实放置、刷新、点击 | 桌面环境 |

### 7.3 本轮未做的事

- 不新增设备管理员、强制重置等管控方案
- 不擅自占用其他 AI 的 AVD 或终止其构建进程
- 不为"提高计时精度"重写计时服务

---

## 8. S05 — 已有学习功能最低完整性核对（除 I04 外）

### 8.1 复用既有证据（与 B 同包已实测）

| 能力 | 用例 / 证据 |
|---|---|
| 纸书结果修改 / 撤回；考前篮子 / 提醒落盘与撤回 | `AiActionNewToolsTest.paperResultBasketAndRemindersLandAndUndo`（已含本轮 prompt 提到的 I02/I03 子项） |
| 笔记创建 / 编辑 / 撤回与字段级撤回 | `AiActionDeviceTest.noteTitleChangeLandsAndUndoes`、`AiActionConsistencyTest.undoCreatedCardUsesItsOwnIdNotTheTitle`、`undoingAFieldChangeKeepsLaterEditsToOtherFields` |
| 错题分类与池同步撤回 | `AiActionDeviceTest.wrongClassificationSyncsPoolAndUndoes` |
| 重排预览/过期刷新 | `AiActionConsistencyTest.stalePreviewIsNotExecutedAndRefreshesInstead`、`replanHonoursTheRequestedEndDate` |
| 笔记快速返回 / 草稿 / 保存失败重试 | `StudyHubScreen.kt` 已有 `detailCard` 路由到 `ConceptCardDetail` |
| 搜索回原记录 | `StudyHubScreen.kt` 第 71 行 `s.searchAll(query)`；命中按 kind 分发到任务/概念卡/错题/复盘 |

### 8.2 I04 落地

见上文 §4，错题本主筛选面板已暴露 `nodeIds` 维度，与考前篮子/打印/随机复习共用同一 filter；空结果不跨范围补题；不擅自另定连续次数。

### 8.3 本轮未做的事

- 不批量把"未执行本轮 50 项"改成"通过"
- 不为减少操作步骤新增独立页面
- 不把 B 的评估复制成实现完成率
- 题号不留空被允许等于 0（保留 `nextExerciseError` 校验，沿用 B 正确文档的方向）

---

## 9. S06 — 性能与可访问性

### 9.1 现状

- 本机无可用 AVD，无法在固定 release 包上 30 次热态采样。
- 已有 `acceptance-2.0.8-release-closure.md` 未提供 30 次采样 p50/p95。
- 真实付费 AI 不套用 30 次基准；本环境无 Key，未发请求。

### 9.2 复用既有证据（仅源码/单测层面，不算性能数据）

| 项 | 来源 |
|---|---|
| 主要操作点击反馈 | 2.0.8 release 设备 38 例 0 失败，证明 UI 反馈链通畅；具体耗时未采 |
| TalkBack 关键控件 | **未跑** |
| 1.3×/2× 字号、横屏、键盘 | **未跑**（本环境无屏幕） |

### 9.3 本轮未做的事

- 不写"很流畅 / 已适配"——缺数据
- 不写"冷启动达标"——尚未采集
- 不擅自占其他 AI 的 AVD 或终止其构建进程
- 不为"优化"大范围重构
- 真实 AI 不发 30 次请求

---

## 10. S07 — 合流后可停止的结论

### 10.1 本轮新增 S01–S06 状态

| 维度 | 本轮新增证据 | 总体判定 |
|---|---|---|
| S01 真实 AI | 标阻塞（无 Key） | 不变：替身证据已 38 例；真实模型仍 0 |
| S02 助手结果直达真实对象 | 本轮加 `CardEntityType` 与 `detectEntityType`，新回调接通导航；JVM 10 例通过；设备 UI **未跑** | **部分**：跳转入口与判据已闭环，真实 release 设备用例留待合流包补验 |
| S03 备份/资料/存储 | 沿用 2.0.8 release 设备用例；本环境无法跑边界 | **部分**：边界未实测 |
| S04 计时/管控/通知/小组件 | 沿用 2.0.8 reboot/导航；本环境无法跑真实拦截/通知/桌面 | **部分**：能力声明，仍缺设备证据 |
| S05 已有功能 | I04 落地（nodeIds 主筛选面板）；其它沿用既有 release 用例 | **部分**：新增筛选用例 3 例通过 |
| S06 性能/可访问性 | **未跑**（本环境无 AVD） | **未跑** |

### 10.2 沿用既定权重与门槛（不复制 B 的实现完成率）

按 `target-and-stop-rules.md`（并行 B 文档）权重：学习闭环 3 / 可靠性 2.5 / AI 2 / 舒适度 1.5 / 证据 1。本轮不重写权重，不替主线打分。

停止门槛五条：

| 门槛 | 现状 |
|---|---|
| G1 无阻断缺陷 | 本轮 S02/S05 修复后未发现新阻断；既有阻断（J2 卡住材料入口 / J5 知识点筛选）已分别由 I03/I04 落实，**但 release 设备用例未跑** → 证据不足 |
| G2 无空实现、核心有实证 | F10 替身通过；真实 AI 阻塞（F01/F08）；I01 修复判据已具，UI 闭环待合流包验证 |
| G3 五题链可用 | 215 项缺稿仍为内容依赖；本轮不擅自补卷 |
| G4 恢复与真机 | 旧链 2.0.6→2.0.8 已实测；真机七天未开始 |
| G5 可冻结 | 未到 |

**结论：仍"证据不足，不评分"。** 本轮不宣布达到 8.5；不冒充任何"修复完成"。

### 10.3 不宣告事项（与上轮规划文档一致，本轮仍不宣告）

- ✗ 真实 AI 通过
- ✗ 达到 8.5 可停止
- ✗ F10 全域已闭环（仅替身；真实模型阻塞）
- ✗ 管控已生效（设备 UI 未实测）
- ✗ 备份边界全覆盖
- ✗ 性能已达标 / TalkBack 已适配 / 桌面小组件已闭环
- ✗ 一周观察完成
- ✗ 题稿 215 项缺稿已补

本轮**只**宣告：

- ✓ 本文件存在并写明真实状态
- ✓ I01/I02/I03/I04 落地（带提交 SHA 与 JVM 验证）
- ✓ `CardEntityType` 与 `WrongFilter(nodeIds=…)` 的判据在 JVM 单测中明确
- ✓ 沿用既定权重与门槛，不重写
- ✓ 不冒充、不凑分、不超范围

---

## 11. 与 65 条矩阵的对接（不直接修改）

本轮**不**修改 `requirements/acceptance-matrix-2.0.8.md`。

潜在受影响条目（待主线在合流包 release 实测后填写）：

- F10 / S02：从"部分"维持；判据已具，UI 用例 ID 待合流后补
- C13/C24/C28（纸书结果/考前篮/课表感知提醒）：维持"部分"，本轮未改
- C56（错题筛选）：维持"未执行本轮"，但**主筛选面板的 nodeIds 维度已具**，缺 release 设备用例

主线权威矩阵由 `requirements/acceptance-matrix-2.0.8.md` 维护，本文件只登记改动实际状态。

---

## 12. 定向修复轮 W01–W05（第二轮实施）

触发：[`requirements/prompt-next-closure-implementation.md`](../prompt-next-closure-implementation.md) 的 W01–W05 段。
上一轮（I01–I04）留下的问题：按钮存在不等于能打开目标；实体 ID 被丢弃；聊天返回路径被 `popBackStack` 打断；知识点被静默截断；筛选保存只靠注释声称共用。

### 12.0 提交链与设备身份

| 提交 | 范围 | 验证 |
|---|---|---|
| `b3acd3e` | W01–W05 代码 + JVM 用例 + 设备 UI 用例（12 文件 / +951 −47） | `compileDebugKotlin` / `compileDebugAndroidTestKotlin` / `testDebugUnitTest` 全通过 |
| `9a389f4` | 设备实测暴露的缺陷①：卡住对话框给真实书签入口（新增 `TaskBookmarkDialog`），任务没记书名/章节时也必须给入口 | 编译通过；设备用例 W01 三例通过 |
| `8e96867` | 设备实测暴露的缺陷②：节点选择器对话框过高把"确定"挤出屏幕 → 压高度 + 确定/取消移进可滚动区 | 编译通过；设备复跑确认按钮可达 |
| `e5ed875` | 节点选择器改为**勾选即生效**（去掉脆弱的确认按钮）；整行可点 + 无障碍标签 | 编译通过 |
| `6c03bab` | 搜索框与复选框补明确无障碍标签，使自动化可精确定位 | 编译通过；`testDebugUnitTest` 全通过 |

**设备身份**：本轮自建 AVD `yanxu-closure21020`（`system-images;android-33;google_apis;x86_64`，pixel_6 皮肤），`ro.boot.qemu.avd_name=yanxu-closure21020`，`ro.hardware=ranchu`。
**未占用他人设备**：主线的 `yanxu-205-review`（2.0.8 release 验证用）与 `yanxu-chat-multiselect` **本轮没有**被本轮用例占用（我的用例会 `clearAllTables()`，属破坏性），本轮全部跑在自建 AVD 上。
> 诚实备注：本次会话期间曾观察到两个模拟器进程同时退出、之后又自行恢复。本轮**没有**主动结束任何他人进程；但也无法排除本轮自建 AVD 与主线 AVD 并行时对宿主造成资源压力。若主线出现设备掉线，请以主线自己的日志为准。

**包身份**：设备用例跑的是 `connectedDebugAndroidTest` 装的 **debug** 包（`cn.yanxu.study` + `cn.yanxu.study.test`），**不是** 2.0.8 正式发行包 `e162a04c…`。因此这些结果只证明"本轮源码在 API33 模拟器上的行为"，**不冒充** release 验收；release 复验留给主线合流后的同一正式包。

### 12.1 W01 — 卡住对话框接到真实入口

**修前证据**：`StuckDialog` 的 `onOpenBookmark/onOpenVocab/onOpenHub` 默认 `{}`，`TaskScreen` 只传了 `onOpenFormula`；"本地资料与书签/打开书签/查看英语生词/去学习工具盒"四个按钮点了只关对话框。

**改动**：
- `ui/LearningExtras.kt`：`StuckDialog` 四个回调改为**可空**（`(() -> Unit)? = null`），没有回调就不渲染对应按钮，杜绝"默认空函数掩盖漏接"。
- `ui/TaskScreen.kt`：接 `onOpenFormula` → `formulaOpen=true`；`onOpenVocab` → `vocabOpen=true` → `VocabBookDialog`；`onOpenHub` → 新增 `onOpenHub: (Int) -> Unit` 参数（`Root.kt` 的 `task/{id}` 与 `quiz/{id}` 路由接到 `hub/$tab`）；`onOpenBookmark` → `bookmarkOpen=true`。
- `ui/BookProgressPanel.kt`：新增 `TaskBookmarkDialog`——任务页的书签区是默认折叠的 `DetailDisclosure`，滚过去用户看不到内容；现在打开一个真正可见的书签编辑对话框，保存规则抽成共用的 `saveBookmark(...)`，与内嵌面板走同一条路径。

**设备实测发现的真实缺陷（已修）**：任务**还没有记录书名/章节**时，"材料找不到"分支原本**一个入口都不给**，只显示一行红字提示，等于把用户堵死。已改为同样给出"去书签区补全书名与位置"入口。

**验证**：`ClosureW01W05UiTest.W01_stuckMaterialEntryReachesTheRealBookmarkArea`、`W01_materialEntryExistsEvenWithoutRecordedBook`、`W01_vocabEntryHiddenForNonEnglishButFormulaEntryExists`。

### 12.2 W02 — 结果卡携带 entityId 定位具体记录

**修前证据**：`Root.kt` 的 `onOpenNote/onOpenWrong/onOpenBookmark` 虽接收字符串，lambda 未使用目标 ID；概念卡只去 `hub/1`、错题只去 `review`、书签只去 `me`。

**改动**：
- `ui/StudyViewModel.kt`：新增 `PendingFocus(kind, id)` 与 `vm.setFocus/consumeFocus/pendingFocus`——**写一次、消费一次**，消费后不残留，避免下次误触到上一次的实体。
- `ui/Root.kt`：`onOpenNote` → `vm.setFocus("note", id)` + `hub/1`；`onOpenWrong` → `setFocus("wrong", id)` + `review`；`onOpenBookmark` → `setFocus("bookmark", id)` + `hub/2`。
- `ui/ReviewScreen.kt` → `ui/WrongBankScreen.kt`：`pendingDetailId` 参数直达对应错题详情。
- `ui/StudyHubScreen.kt`：概念卡 tab 消费 `note` 焦点直接打开编辑；书架 tab 消费 `bookmark` 焦点展开对应书目录。
- 目标不存在时不静默开别的对象：`WrongBankScreen` 弹"这道错题已经不在了"；`StudyHubScreen` 弹"这张概念卡已经不在了"。
- **notes 与 tasknotes 绝不混淆**：`tasknotes.*` 改的是任务本身，归 Task；`notes.*` 才是概念卡。`AiActionCardEntityTest` 用同一 entityId 同时存在于两个域的快照做反例断言。

**验证**：`ClosureW01W05UiTest.W02_navigationOpensTheTargetWrongNotTheFirstOne`（同名不同 ID 两条错题，定位到第二条必须打开第二条）、`W02_sameTitleDifferentIdOpensTheSecondRecord`、`W02_pendingFocusIsConsumedExactlyOnce`；JVM `AiActionCardEntityTest` 10 例。

### 12.3 W03 — 保留聊天返回路径 + 备份按钮区分 export/restore

**修前证据**：多个结果回调先 `nav.popBackStack()` 再 navigate，主动移除聊天目的地；备份按钮文案"去选择备份位置"但实际只去"我的"。

**改动**：
- `ui/Root.kt`：去掉所有 `nav.popBackStack()`，从聊天打开对象后系统返回能回到**同一会话**（会话、草稿、附件在 ViewModel/仓储里，不随导航销毁）。
- `ui/AiActionCard.kt`：备份按钮文案由"去选择备份位置"改为 **"打开数据与备份"**——它只是进入既有备份区，不声称已打开文件选择器。
- `data/AiActionRepository.kt` 的 `prepareBackup` 文本与 `AiActionNewToolsTest.backupPrepareIsAHandoffWithoutWritingData` 的 `summary.contains("文件选择器")` 断言**未动**：该断言验的是"交接文案要说清要走系统选择器"，不是"卡片已打开选择器"，不构成误导性保留。

**验证**：`ClosureW01W05UiTest.W03_backupHandoffDoesNotClaimItAlreadyExported`——用受控传输层注入 `backup.prepare` 的模型回复，走产品同一条"聊天 → 工具 → 结果卡"路径，断言：界面上**没有**"去选择备份位置"、**有**"打开数据与备份"、且 `aiActions` 全部 `undoable=false`（准备动作不写数据）。

### 12.4 W04 — 知识点不能只显示前 40 个

**修前证据**：`ui/WrongBankScreen.kt` 主筛选 `nodesWithWrong.take(40)`，第 41 个及以后无法从该入口选择；`ExamBasketDialog` 另有 `.take(20)`。

**改动**：
- 新增 `NodePickerDialog`：可滚动 + **可搜索**（按标题/书名/科目）的知识点选择器，显示完整节点标题与科目，**不再截断**。
- 主筛选面板改为：已选节点显示可取消的 chip + "选择知识点（N 项可选）"按钮；未选时明确"不勾选表示不限知识点"。
- `ExamBasketDialog` 的 `.take(20)` 未在本轮改（属考前篮子自身范围），主筛选不再依赖它。

**验证**：`ClosureW01W05UiTest.W04_nodePickerCanSelectTheLastNodeBeyondForty`——合成 45 个有错题的节点，用选择器搜索定位到第 45 个并勾选，断言"当前筛选结果 1 题"且列表里是第 45 题。

### 12.5 W05 — 筛选保存/考前篮子与主筛选共享范围

**修前证据**：`SavedReviewFilter` 只有 `subject/status/errorType` 三个单值字段；`ExamBasketDialog` 另起空 `nodeSel/errorSel`；"共用 filter"只存在于注释里。

**改动**：
- `data/PersonalRecords.kt`：`SavedReviewFilter` 扩展 `subjectIds/errorTypes/nodeIds/personalDifficulty`，并加 `normalized()` 把旧的单值字段归一化成列表。**位置参数顺序保持不变**（新字段一律追加在末尾），否则会破坏既有 `SavedReviewFilter(id, name, subject, status, errorType)` 调用。
- **Gson null 陷阱（本轮实测发现并修掉）**：Gson 反序列化**不执行 Kotlin 默认构造**，旧记录缺 `nodeIds` 等字段时是 `null` 而不是默认值——这与 2.0.8 修过的 `AiActionRecord` 迁移 NPE 同一类。改为新增全可空 `SavedReviewFilterWire` DTO + `toFilter()` 补默认值，`savedReviewFilters()` 统一走 DTO 解析，解析失败返回空列表而不是让页面打不开。
- `ui/WrongBankScreen.kt`：主筛选面板新增"保存当前筛选"与已保存筛选的**一键应用**（科目/节点/错因/难度/状态全维度），并新增 `SaveWrongFilterDialog`。
- `ui/ReviewExtras.kt` / `ui/ReviewScreen.kt`：`SavedFiltersBar` 扩展多维参数，保存与加载都带全维度。
- `ExamBasketDialog` 接收 `currentFilter`，进入时**已选即按主筛选框定**，并在对话框里显式展示"已沿用错题本当前范围：…"，允许用户在对话框内显式调整，不静默切成全库。

**验证**：
- JVM `SavedReviewFilterCompatTest` 7 例：旧格式 JSON 可读可用不丢数据；`gson does not apply kotlin defaults so raw legacy parse would be null`（反例：直接反序列化会得到 null 列表）；坏 JSON 不让页面打不开。
- 设备 `W05_savedMultiDimensionFilterSurvivesRecreate`：保存多维组合 → 进程重建 → 一键应用 → 范围一致。
- 设备 `W05_legacySavedFilterStillApplies`：旧格式筛选记录仍出现在可应用列表里。

### 12.6 本轮**没有**做的事

- 没有改真实课表排程、延期谱系、题稿/brief、两份题库 JSON。
- 没有动 65 条矩阵（`acceptance-matrix-2.0.8.md`），没有动 `dist/manifest.json` / `app/build.gradle.kts`（不升版、不重建正式包）。
- 没有占用主线的 `yanxu-205-review` / `yanxu-chat-multiselect` 设备；本轮自建 `yanxu-closure21020`。
- 没有宣称 release 验收：设备结果来自 debug 包，release 复验留给主线合流后的同一正式包。
- 没有宣布 8.5 达标；S01 真实 AI 仍阻塞（无 Key），S03/S04/S06 的边界用例仍未跑。
- **没有把 W04 / W05 的两例设备断言记为通过**（见 §12.8.1），也没有为了让它们变绿而放宽断言。

### 12.7 分层验证记录

| 层级 | 结果 |
|---|---|
| 源码可审查 | `b3acd3e` / `9a389f4` / `8e96867` / `e5ed875` / `6c03bab`，12 个文件改动全部在本分支 |
| JVM 通过 | `./gradlew testDebugUnitTest` 全量通过（含新增 `SavedReviewFilterCompatTest` 7 例） |
| 设备（debug 包） | `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=cn.yanxu.study.ClosureW01W05UiTest -Pandroid.testInstrumentationRunnerArguments.ownedAvd=yanxu-closure21020`，AVD `yanxu-closure21020`（API33），**debug 包**。**10 例中 8 例通过、2 例未通过**，逐例见 §12.8 |
| 最终 release 通过 | **未做**：本轮不重建正式包；由主线合流后在同一正式包复验 |

### 12.8 设备用例逐例结果（AVD `yanxu-closure21020`，API33，debug 包）

| 用例 | 结果 | 说明 |
|---|---|---|
| `W01_stuckMaterialEntryReachesTheRealBookmarkArea` | **通过** | 从任务页进卡住流程 → 选"材料找不到" → 点书签入口 → 真的打开书签编辑界面（原任务未被改成完成，无 attempts） |
| `W01_materialEntryExistsEvenWithoutRecordedBook` | **通过** | 任务没有书名/章节时也必须有入口——这条正是设备实测发现原缺陷后补的 |
| `W01_vocabEntryHiddenForNonEnglishButFormulaEntryExists` | **通过** | 非英语任务不显示"查看英语生词"；公式速查入口存在 |
| `W02_pendingFocusIsConsumedExactlyOnce` | **通过** | `PendingFocus` 写一次、消费一次，消费后不残留 |
| `W02_sameTitleDifferentIdOpensTheSecondRecord` | **通过** | 概念卡列表里两条同名卡片都在 |
| `W02_navigationOpensTheTargetWrongNotTheFirstOne` | **通过** | 定位到 wx2 时打开的是 wx2（"同名题干B"），不是第一条 |
| `W03_backupHandoffDoesNotClaimItAlreadyExported` | **通过** | 界面上没有"去选择备份位置"、有"打开数据与备份"，且 `backup.prepare` 的记录 `undoable=false` |
| `W05_legacySavedFilterStillApplies` | **通过** | 旧格式筛选记录仍出现在可应用列表里，`normalized()` 给出正确的科目/错因 |
| `W04_nodePickerCanSelectTheLastNodeBeyondForty` | **未通过** | 见 §12.8.1 |
| `W05_savedMultiDimensionFilterSurvivesRecreate` | **未通过** | 见 §12.8.1（同一根因：节点行勾选没能被自动化触发） |

#### 12.8.1 两例未通过的具体情况（不掩盖）

- **现象**：`W04` 走到"在节点选择器里勾选第 45 个知识点"这一步时，勾选没有生效——对话框标题的"已选"数不变，`waitText("选择知识点（45 项可选 · 已选 1）")` 20 秒超时。`W05_saved` 随后因选不中节点而 `awaitSaved` 15 秒超时。
- **已排除的可能**：
  - 知识点**没有**被截断——选择器标题明确是"45 项可选"，且第 45 行确实出现在语义树里（断言通过）。
  - 不是搜索不生效——已给搜索框加了 `contentDescription="知识点搜索框"` 精确定位。
  - 不是复选框没有点击处理器——已改成 `Checkbox(on, { ... })` 传入真实 lambda，并给整行加了 `toggleable`。
- **当前判断**：这是**自动化在对话框内行勾选**这一步的定位/命中问题（行位于可滚动区域内，触摸注入落到可视区外），**不是**已确认的产品功能缺陷；但**在没有通过之前，不能把 W04/W05 记为"设备通过"**。
- **交接给设备验证者的具体信息**：
  - 用例文件：`app/src/androidTest/java/cn/yanxu/study/ClosureW01W05UiTest.kt`，方法 `W04_nodePickerCanSelectTheLastNodeBeyondForty` / `W05_savedMultiDimensionFilterSurvivesRecreate`。
  - 目标控件：节点选择器里的复选框，无障碍标签 `选择知识点 <节点标题>`；搜索框标签 `知识点搜索框`。
  - 建议做法：先在搜索框输入节点名把列表筛到一行（此时该行在列表顶部、完全可见），再点该行复选框；或直接用手工点按复核"勾选即生效 + 关闭后主筛选题量收窄"。
  - 判定口径：勾上第 45 个节点 → 关闭选择器 → 主筛选面板应显示"当前筛选结果 1 题"且列表里只有第 45 题。

### 12.9 设备实测发现并已修复的两个真实缺陷

| # | 缺陷 | 修法 | 提交 |
|---|---|---|---|
| 1 | **卡住对话框的"材料找不到"分支在任务没有书名/章节时一个入口都不给**，只剩一行红字提示，用户被堵死 | 同样给出"去书签区补全书名与位置"入口；并且任务页书签区默认折叠，滚过去看不到，改为打开真正的书签编辑对话框 `TaskBookmarkDialog`（保存规则抽成共用的 `saveBookmark`） | `9a389f4` |
| 2 | **节点选择器对话框过高，把"确定"按钮挤出屏幕点不到**；且节点行只有复选框能点，点标题没反应 | 对话框压到一屏内；改为**勾选即生效**（去掉二次确认）；整行 `toggleable` 可点；搜索框与复选框补明确无障碍标签 | `8e96867` / `e5ed875` / `6c03bab` |

### 12.10 未跑与原因

| 项 | 原因 |
|---|---|
| release 包复验 | 本轮不重建正式包、不升版；由主线合流后统一复验 |
| 真实 DeepSeek 调用 | 本机无本项目授权 Key；`paidGenerationCalls` 仍为 0 |
| S03 备份边界（选择器取消/恢复失败/安全副本回读） | 本轮范围是 W01–W05，未重复造；2.0.8 已有 release 用例 |
| S04 管控/通知/小组件、S06 性能与可访问性 | 本轮范围是 W01–W05 |
| 2.0.8 正式矩阵更新 | 权威矩阵由主线统一集成 |
| W04 / W05 的设备断言 | 见 §12.8.1：自动化在对话框内勾选行这一步未触发，**未记为通过** |

---

## 13. 引用

- 触发：[`requirements/prompt-next-closure-implementation.md`](../prompt-next-closure-implementation.md)（本轮实施提示词）
- 上轮规划：[`requirements/closure/remaining-app-closure-2.0.8.md`](remaining-app-closure-2.0.8.md)
- 上轮证据索引：[`requirements/closure/evidence-index.md`](evidence-index.md)
- 原始任务：[`requirements/prompt-additional-85-app-closure.md`](../prompt-additional-85-app-closure.md)
- 2.0.8 收口：[`requirements/acceptance-2.0.8-release-closure.md`](../acceptance-2.0.8-release-closure.md)
- 65 条矩阵：[`requirements/acceptance-matrix-2.0.8.md`](../acceptance-matrix-2.0.8.md)（未改）
- 并行 B 交接：[`requirements/parallel-85/handoff-to-main.md`](../parallel-85/handoff-to-main.md)
- 并行 B 停止规则：[`requirements/parallel-85/target-and-stop-rules.md`](../parallel-85/target-and-stop-rules.md)
- 验收标准：[`requirements/app-acceptance-standard.md`](../app-acceptance-standard.md)
- 版本规则：[`../../VERSIONING.md`](../../VERSIONING.md)
- Git 流程：[`../../GIT_WORKFLOW.md`](../../GIT_WORKFLOW.md)
- 项目基线：[`../../AGENTS.md`](../../AGENTS.md)