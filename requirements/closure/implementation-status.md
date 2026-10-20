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

## 12. 引用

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