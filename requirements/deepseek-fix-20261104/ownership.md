# 所有权登记：deepseek-fix-20261104

日期：2026-11-04（Asia/Shanghai）；分支：`task/deepseek-fix-20261104`；基点 `3d0c3f6edd99265582aede127bef7279e6704f9e`（共享检出 `task/ce-fix-20261103`）。

## 开工核对

- 共享检出分支 `task/ce-fix-20261103`，HEAD 与 origin 均为 `3d0c3f6edd99265582aede127bef7279e6704f9e`，暂存空。
- 评测文档分支 `task/comprehensive-eval-20261104` 本地/远端均为 `912591e787fb6f5fc55b9947b0dd999727c4e4ad`；其 3 个提交只是文档备份，不是含完整修复的 App 基线，未合并。
- 工作区 25 项为：他线 4 份 tracked 修改（`BackupManager.kt`、`LiveSchedule.kt`、`ScheduleAwareReminderWorker.kt`、`AuditFix20261102Round3Test.kt`）、`audit-table.json/.md`（工作区 blob 与 HEAD 完全一致，仅是 CRLF 状态噪音）、四份 Acceptance 未跟踪测试及既有未跟踪资料。
- 他线文件最后写入均为 2026-11-02；本机无 java/gradle 构建进程。`emulator-5794`/`5796` 为他线 AVD（`yanxu-parallel-core-20261031-api33/api36`），本轮不占用、不停止、不清理。
- 本轮未发现归属明确的既有自有改动，故没有修改前 checkpoint；不制造空提交。

## 路径归属

| 路径/资源 | 负责线 | 状态 | 说明 |
|---|---|---|---|
| `requirements/deepseek-fix-20261104/**` | 本轮主代理 | 自有 | 报告、findings、coverage、evidence-index、ownership、handoff |
| `build/deepseek-fix-20261104/**` | 本轮主代理 | 临时证据 | 冻结输入、构建/测试/设备原始日志、临时工具；不入 Git |
| `app/src/main/assets/horizon_task_quizzes.json` | 本轮主代理 | 本轮修改 | EV-01 补 3 份当前计划缺卷；EV-02 迁出 25 份不可达 `r6:` 历史卷 |
| `app/src/main/assets/horizon_task_quizzes_r6_archive.json` | 本轮主代理 | 本轮新增 | EV-02 历史卷归档，保留原 taskId/unitId/题面身份，不被运行时加载 |
| `app/src/main/assets/task_quizzes.json` | 本轮主代理 | 本轮修改 | EV-03 重写 `math-050-c3`，保留 `cs-114-c3` |
| `app/src/main/java/cn/yanxu/study/engine/TaskScopes.kt` | 本轮主代理 | 本轮修改 | 统一默认计划 `二轮` 与全程计划 `二轮巩固` 对同一 `#keep` 内容单元的轮次身份 |
| `app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt` | 本轮主代理 | 本轮修改 | EV-07 新建/换绑时生成稳定选项排列；已有 binding 与历史快照不重写 |
| `app/build.gradle.kts` | 本轮主代理 | 本轮修改 | EV-04 移除签名口令硬编码、缺配置显式失败；T-07 仅在显式传参时转发证据根路径 |
| `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt` | 本轮主代理 | 未修改 | 复核后 LazyColumn 与底部操作栏为同列上下布局，非覆盖；仅在设备测试发现滚到末端仍被遮挡时再改 |
| `app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt` | 本轮主代理 | 未修改 | 同上；小屏筛选行以真实滚动/点击复核 |
| `app/src/test/java/cn/yanxu/study/engine/DeepFix20261104RuleTest.kt` | 本轮主代理 | 本轮新增 | 内容/轮次/配卷/选项排列的纯 JVM 回归 |
| `app/src/androidTest/java/cn/yanxu/study/DeepFix20261104QuizBindingDeviceTest.kt` | 本轮主代理 | 本轮新增 | 5 项当前计划任务走生产配卷入口并读回；错节点/错轮次反例 |
| `app/src/androidTest/java/cn/yanxu/study/DeepFix20261104AdaptationDeviceTest.kt` | 本轮主代理 | 本轮新增 | 2× 字号/横屏/小屏滚动末端与真实可点击 |
| `app/src/androidTest/java/cn/yanxu/study/CeFix20261103JourneyDeviceTest.kt` | 本轮主代理 | 本轮测试修复 | T-04 DocumentsUI 在无 roots_list 祖先时按 documentsui 包限定定位 Downloads 行；业务断言不变 |
| 专用 AVD `yanxu-deepseek-fix-20261104-api33` / `-api36` | 本轮主代理 | 本轮独占 | 新建并串行使用；不碰他线 5794/5796 |

## 保护范围（未接管）

| 路径 | 原归属 | 本线处理 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/data/BackupManager.kt` | acceptance-20261102 | 只读归因；未明确接管，不改 |
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | acceptance-20261102 | 只读；不改 |
| `app/src/main/java/cn/yanxu/study/ui/ScheduleAwareReminderWorker.kt` | 原线（ownership 缺行） | 只读；不改 |
| `app/src/test/java/cn/yanxu/study/engine/AuditFix20261102Round3Test.kt` | acceptance-20261102 | 只读；不改 |
| `requirements/evidence/intensive-20261021/audit-table.json/.md` | 既有修改 | 实际字节与 HEAD 相同；本轮测试用 `-Dyanxu.evidenceRoot` 重定向，不重写 |
| `requirements/acceptance-20261102/**`、四份 Acceptance 未跟踪测试 | 原验收线 | 不暂存、不提交、不清理 |
| `requirements/comprehensive-eval-20261104/**`、`build/comprehensive-eval-20261104/**` | 评测线 | 只读引用；原证据不覆盖、不删除 |
| `dist/**` | 正式交付身份 | 只读；本轮不改 dist、不建 Tag/Release、不推 main |

## 最终状态（2026-11-04 20:05）

- 本轮自有生产修改：`horizon_task_quizzes.json`（+3 keep、-25 r6）、归档新文件、`task_quizzes.json`（math-050-c3）、`TaskScopes.kt`、`TaskQuizzes.kt`、`app/build.gradle.kts`、`CeFix20261103JourneyDeviceTest.kt`（T-04 定位）及三份新 JVM/设备测试。
- C1 生产候选 20,852,618B / `615aa0855b5c3ca3bd1926f9f13b05daf95fee20e57fc2cf0808bcecfeb59e92`；最终测试 APK 2,186,745B / `803c361ca062c0b960968820aae1abbf1198fc9a40c188f23c05f31f8c27ff1c`。
- 未接管：`BackupManager.kt`、`LiveSchedule.kt`、`ScheduleAwareReminderWorker.kt`、`AuditFix20261102Round3Test.kt`、`audit-table.*`、四份 Acceptance 未跟踪测试；未暂存、未提交、未清理。
- 本轮 AVD `yanxu-deepseek-fix-20261104-api33` 已停止；他线 5794/5796 与 DevEco 模拟器未动。无后台构建/设备任务在飞。
- 不推 main、不改 dist、不建 Tag/Release；C1 只是待交付候选。

## 纪律

- 一条根任务线一条分支；构建、播种、设备测试、性能采集由主代理串行执行；不建 clone/worktree/项目副本，不外迁 buildRoot。
- 临时产物只进 `build/deepseek-fix-20261104/`；新工具先做正例、故意反例、缺项自测。
- 不代提交他线内容；需要触达未接管文件时先停并报告。
- 用户喊停先停本轮后台任务，再 checkpoint，半成品标未交付。
