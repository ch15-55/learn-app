# App线 任务交接（task/app-fix-2.0.17-r217-and-assets，2026-10-21）

起点：

- 仓库 HEAD：`1d64279`（已在 `task/app-fix-2.0.17-r217-and-assets` 上分出，本线分支与 `origin/main` 同步差 0）。
- 正式包基线：2.0.17 / versionCode 60，APK SHA-256 `edc710a1de5f17ff739e20eae2e8e8e6c9b2e7540979d19d2fc596f8a942f352`（来自 `requirements/evidence/independent-2.0.17-20261021/summary.json`）。
- 已复现的失败：`Independent217ScheduleAuditTest` 7 例（6 在 `device-output.txt` + 1 在 `weights-device-output.txt`），基线 3 过 4 败，对应 R217-01（英语晚间空档）、R217-02（数学自动任务进 408 日）、R217-03（30 分钟容量只排 25 分钟英语）、R217-04（CO/Net 同权重得 152/51 分钟）。
- 工作区已有他人未提交改动：Pdf 线在改 `PdfMaterialDialog.kt`、`PdfPageDialog.kt`；题目线在改 `drafts/quiz-rework/{cs/cs-121,math/math-007,math/math-057}.json` 与 `requirements/medium-plus-2026-10-21/*`；另有 _dump/_qc 等临时产物。本线只保留可见、不顺手改、不提交、不 clean。

目标：本分支内完成 P0 题目已验收错误最小同步 + P1/P2 四项排程修复 + 单次正式收口；分支最终推送到 `origin/task/app-fix-2.0.17-r217-and-assets`；中心合并线由用户授权后合入 `main`。本轮不替题目线重审 3,525 题。

第一步：

1. 在本分支内完成 `IntensiveSchedule` 的 `allocate` 与 `targetMinutes` 修复并补 JVM 单测，跑 `gradle :app:testClasspath` 相关单测；
2. 在 `LiveSchedule.reflow` 加「日类型校验」与「无依赖后续任务回填到当前合法空档」的策略，保持已持久化 408 日的洁度、已固定手改任务、已完成/已作答数据与正在计时会话不被重启；
3. 等题目线就第一条已验收条目回传（题目身份、源路径、修订哈希、答案与复算依据），本线做**仅一次**的最小同步；不再扩入未审/未验收题；
4. 在稳定工作区做发行构建，核对源码版本、APK 内版本、安装包别名、发行清单、SHA-256 与签名一致；
5. 推送分支到 origin 并用 `git ls-remote` 核对 SHA，把交付写进 `requirements/app-fix-r217/closing.md`。

阻塞与边界：

- 题目线还没交齐 555 份冻结索引前，本线**只**做题目错误最小同步；不跑 `tools/rebuild_assets.py` 的全量写入模式，以免扩入未审题；
- 4 项排程的设备测试要尽量在 JVM 单测中复现并加固定时钟；emulator 上的 7 例本分支不重建；
- 与 PDF 线的 `PdfMaterialDialog.kt`、`PdfPageDialog.kt` 当前未提交修改有关，构建/测试不影响本线是否能跑，但合并到 `main` 时协调该线的最终收口。
