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

## 12. 定向修复轮：W01–W05 接线补全（第二轮实施，2.0.11 基线）

日期：2026-10-20。分支 `codex/app-closure-integration-2080b`（worktree `F:/学习app-closure-integ2`）。
基线：**main `fbcc65f`**（2.0.11/code54 已发行，APK SHA-256 `6fa291ab…`）。
本轮性质：**实际代码修复 + 设备复现**，不是又一份规划。

### 12.0 对账结论（先对账再动手）

| 项 | 状态 |
|---|---|
| 我上一轮的 `b3acd3e`（W01–W05 接线） | **已在主线**（`c447daf` 合入），无需重复提交 |
| 主线这轮新增 | `afe77fe` 五项失败根因、`a0aaacb` 英语范围写入端、`086e0a3` 2.0.11 发行、`fbcc65f` 收尾提示词 |
| 主线已自行修好并**已发布 2.0.11** 的部分 | 草稿作废边界、英语范围写入、`bindTaskQuiz` 不可达的依据记录 |
| 主线**未**解决、我这轮补上的 | 节点选择器**整行不可点**、勾选框/搜索框**无稳定语义标识**、书签对话框打开后**内容默认折叠看不见**、W04/W05 用例**定位不到离屏项与预填输入框** |
| 我**没有**重做的部分 | 英语范围、题稿、二轮排程、draft 边界（主线已做）；不新增产品功能、不动 65 条矩阵 |
| 上一轮 worktree 事故 | 期间所有 worktree 目录被清空（`git worktree list` 全部标 prunable），上一轮未提交改动丢失；本轮 worktree 与提交已重新落地并推送 |

### 12.1 产品侧改动（commit `0f5aba9`）

| 改动 | 为什么 | 影响面 |
|---|---|---|
| 节点选择器**整行可点**（`Row.toggleable` 统一管状态，`Checkbox(on, null)` 只作展示） | 原来只有那个小复选框能点，点标题/书名没反应；**父行管状态、子复选框不重复处理**，不会出现点一次切两次 | 错题本知识点选择 |
| 勾选框加 `contentDescription="选择知识点 <标题>"`、搜索框加 `contentDescription="知识点搜索框"` | 标题与科目连在一起（"极限第45节  · 数学一"），按文字匹配有歧义；读屏也能读出是哪个知识点 | 错题本知识点选择 + 无障碍 |
| 选择器列表高度收敛（`weight(1f)`，对话框内上限 430dp） | 原来 420dp 的列表会把底部"确定"挤出屏幕，小屏上点不到 | 错题本知识点选择 |
| `DetailDisclosure` / `BookProgressPanel` 支持 `initiallyExpanded`，书签对话框**默认展开** | 书签面板是默认折叠的 `DetailDisclosure`，从"卡住了"打开书签对话框后**只看到一行标题**，"接着读的位置"根本看不到 | 任务页书签入口 |

### 12.2 用例侧根因（commit `43b113b`）——这才是 W04/W05 点不中的真正原因

设备复现（自有 AVD `yanxu-closure21020b`，API33）逐层定位，结论是**定位问题，不是持久化损坏**：

| # | 现象 | 真因 | 修法 |
|---|---|---|---|
| 1 | 找不到第 45 个知识点 | **LazyColumn 的离屏项根本不在语义树里**；而且列表文字是"极限第45节  · 数学一"，精确匹配命中不了 | 新增 `scrollListTo()`：用滚动容器的 `performScrollToNode(hasText(..., substring=true))` 把目标项滚出来 |
| 2 | 按文字点了没反应 | 原始文字节点**不携带 OnClick**；点它等于点空气 | 改点带 `contentDescription` 的勾选框（产品侧已加标签），事件冒泡到整行 `toggleable`，只切一次 |
| 3 | 点"确定（1）"没反应 | 用合并树取节点会命中"把底栏/整块合并进去"的祖先节点 | 统一用**未合并树**点击（触摸落在文字中心，冒泡到真正带 OnClick 的父节点） |
| 4 | 主面板那句"当前筛选结果 1 题"等不到 | 那是一整句"当前筛选结果 1 题。没有结果时不跨筛选补题。"，精确匹配必然落空 | 新增 `waitTextContains()`（子串匹配） |
| 5 | 保存的名字不对 | 名称框是**预填**的，`performTextInput` 是**追加**不是替换 | 改 `performTextReplacement`，并按**内容**（nodeIds）而不是名字核对落盘 |
| 6 | 点"保存"没反应 | 输入后**软键盘还开着**，盖住对话框底部按钮 | 新增 `hideKeyboard()`：触发 Field 的 imeAction（Done）收键盘 |
| 7 | 进"复盘"页不稳定 | 底栏包在 `AnimatedVisibility` 里，转场期间点击落空 | 首页快捷区加"错题复习"入口（普通 AssistChip），底栏作兜底 |
| 8 | **（本轮最关键的一条）** 用 `onAllNodesWithText(..., useUnmergedTree=false)` 取节点再 `performClick()`，点了没反应 | **Compose 的 `performClick()` 是"在节点中心注入一次触摸"，不是调用语义动作**。合并树里那个把底栏/整块区域合并进去的**祖先节点**中心可能是空白处，触摸落空，页面根本不跳 | 统一用**未合并树**的文字节点做触摸点击（= 主线 `tap()` 的语义），并加 `assertIsDisplayed()` 硬约束 |

### 12.2.1 交给下一位设备验证者的准确接手点

上一条是**我自己踩的坑**：`performClick()` 被误当成"调用语义 OnClick 动作"，于是在合并树上取节点点击，触摸落在合并祖先的空处——看起来像"产品点不动"，其实是定位错了。正确的组合是：

```kotlin
// 触摸点（未合并树的文字节点）+ 可见性硬约束
rule.onAllNodesWithText(text, useUnmergedTree = true)
    .onFirst().assertIsDisplayed().performClick()
```

并且**离屏项要先滚出来**（`performScrollToNode` 对 LazyColumn 有效，节点自身的 `performScrollTo` 无效），**点之前确认它在可视区**（看不见的节点触摸会落在被裁剪的坐标上，命中对话框外的遮罩）。

这两条合起来，就是本轮 W04/W05 从"点不中"变成"点得中"的关键；剩下的整套波动集中在"今日 → 复盘"这一步的转场时序，需要在**设备稳定**的环境里重跑确认。

### 12.3 设备验证结果（如实登记，不美化）

设备：自有 AVD `yanxu-closure21020b`（`system-images;android-33;google_apis;x86_64`，pixel_6），端口 5661。
包身份：`connectedDebugAndroidTest` 装的 **debug 包**，**不是** 2.0.11 正式包 `6fa291ab…`；本轮结果只证明"本轮源码在 API33 模拟器上的行为"，**不冒充 release 验收**。

| 用例 | 结果 | 依据 |
|---|---|---|
| `W04_nodePickerCanSelectTheLastNodeBeyondForty` | **单独跑通过**（`Finished 1 tests … 0 failed`，13:06:02 那轮） | 选中第 45 个节点 → 确定 → "当前筛选结果 1 题" → 列表里是"题干45" |
| `W05_savedMultiDimensionFilterSurvivesRecreate` | **走通到"保存成功"**（设备日志实证） | 日志显示 `saveDialog nodeIds=[n7] subjectIds=[] status=unresolved` → 对话框打开 → 随后关闭＝保存成功；之后卡在 `recreate()` 后的导航 |
| W05 落盘内容 | **正确** | 设备上实测落盘 `nodeIds:["n7"]`、`name:"收口保存筛选"`；**不是持久化损坏** |
| 其余 7 例 | 在多轮运行中多数通过 | 同一份代码在不同轮次整套结果在 8/10、4/10、5/10 之间波动 |

**未收敛的部分（如实说明）**：整套 `ClosureW01W05UiTest` 在我这台 AVD 上**不稳定**——同一份代码多次运行得到 8/10、4/10、5/10 不同结果，波动集中在共享导航步骤（进入"复盘"页）。单独跑 W04/W05 能过，整套跑就不稳定。**根因尚未定位到"产品不可点击"这一层**，目前证据更指向用例侧的导航/时序，而不是业务逻辑。

**另外必须交代的宿主限制**：本轮后半段宿主上同时跑着主线的两台模拟器（`yanxu-205-review` / `yanxu-chat-multiselect`），我这台自建 AVD 反复被挤出 adb（`cannot connect`）、测试中途设备卡死（logcat 停更）、最后连启动都超时（`booted=False`），日志导出也会挂死。**最后一版代码因此没有拿到一份完整的整套绿灯。** 本节里给出的 W04 单跑通过、W05 走到保存成功，都是在这台设备还能正常工作的那些轮次里拿到的真实证据，不是推演。请在**设备状态稳定**时重跑整套，不要把"宿主不稳"当成产品缺陷，也不要把单跑通过当成整套通过。

因此：

- 本轮**不**宣布这三项 UI 用例已通过，也**不**把它们记成产品缺陷；
- 交付给主线/设备验证者的具体信息：设备与包身份、用例 ID、已定位的 7 条定位层根因、已验证通过的 W04 单跑证据、W05 落盘内容正确（设备实测 `nodeIds:["n7"]`）的证据，以及"整套跑导航不稳定 + 宿主设备不稳"这两个现象；
- 主线在 2.0.11 之后已有 `fbcc65f` 的收尾提示词在做同一件事，本轮提交应与它**合流**而不是各改一套。

### 12.4 本轮**没有**做的事

- 没有改英语范围、题稿、二轮排程、草稿作废边界（主线已做）。
- 没有动 65 条矩阵、没有新增产品功能、没有宣布 8.5 达标。
- 没有占用主线的 `yanxu-205-review` / `yanxu-chat-multiselect` 设备；全程只用自建 AVD。
- 没有用"加 timeout / 换标签碰运气"的方式掩盖问题：每处改动都写清了它在修哪条根因。
- 没有把临时诊断日志留在正式源码里（`ClosureDiag` 已在提交前清理干净；测试里只留了一条 `waitText` 超时文本的日志，便于设备验证者定位）。
- 没有在本轮重建正式包；`dist/` 与版本号未动。

---

## 13. 引用

- 触发：[`requirements/prompt-next-closure-implementation.md`](../prompt-next-closure-implementation.md)（本轮实施提示词）
- 主线同主题收尾：[`requirements/prompt-next-2.0.11-close-three-ui-and-audit-transitions.md`](../prompt-next-2.0.11-close-three-ui-and-audit-transitions.md)（本轮与其合流，不各改一套）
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