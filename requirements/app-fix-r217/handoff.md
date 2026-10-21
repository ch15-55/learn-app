# App线 任务交接（task/app-fix-2.0.17-r217-and-assets，2026-10-21 第三轮收口）

## 起点与现状（可复算数字）

- 分支：`task/app-fix-2.0.17-r217-and-assets`；本轮提交 `330de06 feat(R217): 默认按没有课全力考研 + 真实编译修排程缺陷`（29 个文件），已推送并用 `git ls-remote` 核对过远端 SHA 一致。
- 远端：`origin = https://github.com/ch15-55/learn-app.git`。
- **本机 JDK 17 可用**：`C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`；Gradle 8.11.1 实际运行在 Temurin 17.0.20.1 上。上一轮"只有 openjdk-25、环境阻塞"的结论**不成立**，已在 `closing.md` 追加更正。
- 已落地：第零节排程模式（默认「每天没有课」）、R217-01…R217-04 修复、上一轮 JUnit 文件的首次真实编译与修正、升版到 **2.0.18 / versionCode 61**。
- 本轮实测：
  - JVM 单测 `.\gradlew.bat :app:testDebugUnitTest` → **636 用例 / 85 个测试类 / 0 失败 / 0 跳过**（按 XML 逐类统计，收口提交后复跑复核过；更早记的"637 / 86 类"多算了已删除的临时诊断类 `TmpDiag`，见 `closing.md` 第 4 节的计数更正）。
  - 设备测试（`emulator-5762` / AVD `yanxu-live-reflow`）→ **OK (10 tests)**：`Independent217ScheduleAuditTest` 7 例（2.0.17 上 3 过 4 败 → 本轮 7/7 全过，**测试文件未改**）+ 本线新增 `ExamFocusDeviceTest` 3 例。
  - 正式包 `:app:assembleRelease` → `BUILD SUCCESSFUL`；候选包 `cn.yanxu.study` / `versionCode 61` / `versionName 2.0.18`，SHA-256 `7c4ee33f…c8699`，证书与已发布的 `dist/YanXu.apk`（2.0.17）**同一把**，`zipalign` 通过、release 不可调试、2.0.17 → 2.0.18 **不卸载可覆盖升级**。

## 已完成到哪一步

1. **第零节口径**（新增 `engine/ExamFocus.kt`）：默认忽略课程占用、记录键 `exam-focus-mode:v1` 写进 `versions` 辅助表、设置页可切回、默认生成/全程计划/实时顺延/手工重排/AI 计划/可完成性校验共用同一份记录；个人挡期、休息日、可用时间窗口、任务间隔、计时占用照旧。
2. **R217 修复**：配额泛型编译错误（真实）、日类型校验位置、英语游标风险、独立任务回填、只在下界日类型兼容时放置、分配只在有内容的支之间分。
3. **测试**：`ScheduleExamFocusTest`（新，13 例）、`ScheduleR217JunitTest` 增 3 例反例、10 个旧课程避让夹具显式钉旧模式（断言未改、未删）、设备侧 `ExamFocusDeviceTest`（新，3 例）。
4. **发行准备**：`app/build.gradle.kts` 升到 2.0.18 / code 61，`VERSIONING.md` 同步；候选包已核验，**`dist/` 未动**。

## 在飞的部分与当前状态

- **PDF 线那 4 个文件已能编译**（全量单测绿即证明），本线全程只读、未改、未提交、未 revert：仍由 PDF 线自己提交收口。
- 题目线：555 份题稿审改在另一条线上跑，`drafts/**` 与 `requirements/medium-plus-2026-10-21/**` 的未提交改动不归本线；本轮**没有**收到已验收题目的哈希，资产未同步。

## 已知问题与未验证项

- **真机未验**：本轮只有模拟器（`emulator-5762`）。
- **杀进程重启未单独验**：「重开 App 仍生效」用新建 Repository 重新读库模拟。
- **候选包含 PDF 线未提交改动**：本轮不允许复制项目/worktree，候选包是在当前工作区构建的，源码 = `330de06` + PDF 线未提交改动。**中心发布前应重出一版并复核摘要**。
- **`dist/` 未更新**：正式发布要走 `tools/package_validation.py` 的发行仪式（先落 `dist/validation/2.0.18/verified-release.sha256` 并装机验证，再收单测/lint/设备证据，最后写发行清单），这是中心的收口动作。
- **环境坑（会复发）**：`F:\yanxu-build` 下别的线会并发构建并**清理该目录里的产物**——本轮出现过 APK 构建完即被删、`connectedAndroidTest` 结果 XML 被同 buildRoot 的并发任务覆盖。本线改用独立 buildRoot `F:\yanxu-build\r217-device` 并把 APK 立刻复制到仓库 `build/r217/`；设备用例改为手动 instrumentation，只装到本线模拟器。

## 下一位接手的第一步

1. 先确认 PDF 线是否已提交收口：`git status --porcelain app/src/main/java/cn/yanxu/study/ui`；若仍有未提交改动，**发布候选包必须重出一版**并复核 SHA-256。
2. 复跑全量 JVM 单测：`.\gradlew.bat :app:testDebugUnitTest --console=plain --no-daemon`（本轮进程内设 `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`），期望 636 / 0 失败。
3. 复跑设备 10 例（命令见 `closing.md` 第 8 节），**用本线自有 AVD**（`yanxu-live-reflow`），`ownedAvd` 参数必须与 AVD 名一致；不要接管他人的 `emulator-5760`。
4. 发行：`dist/validation/2.0.18/` 落地 `verified-release.sha256` → 装机验证 → 跑 `tools/package_validation.py` → 写 `dist/manifest.json`。
5. 交接纪律：进度、阻塞、口径变更继续写进本文件，不要靠聊天对账；汇报"全部通过"必须带读了多少/期望多少/覆盖是否完整，并区分**工作区备份快照 / 已测试交付 / 已发布**。
