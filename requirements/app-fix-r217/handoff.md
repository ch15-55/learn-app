# App线 任务交接（task/app-fix-2.0.17-r217-and-assets，2026-10-21 第二轮）

## 起点与现状（可复算数字）

- 分支：`task/app-fix-2.0.17-r217-and-assets`，起点 HEAD `300479f`（`docs: prioritize exam schedule without course occupancy`）。
- 远端：`origin = https://github.com/ch15-55/learn-app.git`。
- **本机 JDK 17 可用**：`C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`；Gradle 8.11.1 实际运行在 Temurin 17.0.20.1 上。上一轮"只有 openjdk25、环境阻塞"的结论**不成立**，已在 `closing.md` 追加更正。
- 本轮已落地：第零节排程模式（默认「每天没有课」）、R217-01…R217-04 修复、上一轮 JUnit 文件的首次真实编译与修正。
- 本轮实测：`.\gradlew.bat :app:testDebugUnitTest` → **636 tests completed**（详见 `closing.md` 第 4 节的逐条结果）。

## 已完成到哪一步

1. **第零节口径**（新增 `engine/ExamFocus.kt`）：默认忽略课程占用、记录键 `exam-focus-mode:v1` 写进 `versions` 辅助表、设置页可切回、默认生成/全程计划/实时顺延/手工重排/AI 计划/可完成性校验共用同一份记录；个人挡期、休息日、可用时间窗口、任务间隔、计时占用照旧。
2. **R217 修复**：配额泛型编译错误（真实）、日类型校验位置、英语游标风险、独立任务回填、只在下界日类型兼容时放置、分配只在有内容的支之间分。
3. **测试**：`ScheduleExamFocusTest`（新，11 例）、`ScheduleR217JunitTest` 增 3 例反例、10 个旧课程避让夹具显式钉旧模式（断言未改、未删）。

## 在飞的部分与当前状态

- **PDF 线正在改的 4 个文件阻塞整包编译**（本线无权改）：
  `app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt`、`ui/PdfReadingLogic.kt`（新增未跟踪，内容与前者重复 → Redeclaration）、`ui/PdfPageDialog.kt`、`ui/LocalMaterialPanel.kt`。
  观察到的错误：`Redeclaration`、`Unresolved reference 'PDF_MIN_ZOOM' / 'PDF_MAX_ZOOM' / 'pdfViewerStatesSaver' / 'PdfMaterialDialog'`。
  该线在 18:43–18:48 之间持续写这几个文件，**看起来是提取纯逻辑做单测的中间态**。
- 题目线：555 份题稿审改在另一条线上跑，`drafts/**` 与 `requirements/medium-plus-2026-10-21/**` 的未提交改动不归本线；本轮**没有**收到已验收题目的哈希，资产未同步。

## 已知问题与未验证项

- `Independent217ScheduleAuditTest`（7 例，2.0.17 上 3 过 4 败）**本轮未跑**：需要能构建的 APK + 本线自有模拟器，被上述 PDF 线中间态挡住。文件未改。
- 设备上「切模式→重启仍生效」「手动挡期仍挡」「重复刷新不抖动」未做设备验证。
- 未构建 release APK、未升版：当前仍 2.0.17 / code 60，dist 未动。

## 下一位接手的第一步

1. 先看 PDF 线那 4 个文件是否已收口：`git status --porcelain app/src/main/java/cn/yanxu/study/ui`；`PdfReadingLogic.kt` 若已跟踪且与 `PdfMaterialDialog.kt` 不再重复，直接跑
   `.\gradlew.bat :app:testDebugUnitTest`（本轮进程内设 `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`）。
2. 若 PDF 线仍未收口：不要 revert 他们的文件。本线可只提交**引擎与测试**部分，但**"App 全量构建通过"这一条在 PDF 线收口前不能写**。
3. PDF 线收口后：① 跑 `:app:testDebugUnitTest` 全量；② 跑 `:app:connectedDebugAndroidTest`（本线自有模拟器，如 `yanxu-live-reflow`）复跑 `Independent217ScheduleAuditTest` 七例，**失败用例原样保留，不删不跳不改期望**；③ 补一条设备侧的模式切换验证；④ 按 `VERSIONING.md` 升到 2.0.18 / code 61 并出 release 包，发行前后核 base.apk 与候选包 SHA-256、签名与包名一致。
5. 交接纪律：进度、阻塞、口径变更继续写进本文件，不要靠聊天对账；汇报"全部通过"必须带读了多少/期望多少/覆盖是否完整，并区分**工作区备份快照 / 已测试交付 / 已发布**。
