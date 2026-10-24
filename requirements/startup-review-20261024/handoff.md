# 交接：启动性能核验（2026-10-24）

> 本轮只核验、不改产品、不升版、不发包。被测对象是**正式包 2.0.24 / versionCode 67**。

## 1. 本轮做了什么（一句话）

把「打开 App 后页面已经出现，但提交类按钮长期不可点」这件事查成了**可复算的数字**：
不是主线程卡顿，是**启动那一次全局工作要做 3~9 分钟**，
耗时集中在**计划台账表 `StudyPlanVersion` 被反复整表读回**（每写一行前整表读一次判重），
而这段工作整段被全局 `busy` 包住，`提交测验` 等按钮的 `enabled` 都带 `!busy`。
另外查出**回前台与每 30 秒轮询会重复做同一份排程**，且那一遍不置 `busy`，
于是表现为「按钮能点、按下去没反应」。

完整报告：`requirements/startup-review-20261024/report.md`（含调用链、行号、修复位置）。

## 2. 已完成、可复算的数字

| 项 | 数字 | 复算入口 |
|---|---|---|
| 被测包身份 | SHA-256 `4615871e…5b3b12d`，2.0.24 / code 67，20,603,954 字节；**设备端装机 base.apk 逐字节一致** | `build/startup-review-20261024/apk-identity-verification.txt`（另见 `dist/manifest.json`） |
| 合成档案规模 | `LearningTask` **965** 行；`StudyPlanVersion` **2117 行 / 2,942,438 字节**（`task-quiz:*` 297 行 / 1,694,562 字节；`replan-undo` 1 行 / 949,581 字节；`quiz-miss:*` 771 行） | 设备端 `sqlite3` 查询语句见 report §3.2 |
| 首帧（平台侧） | 再次启动 **682~1584 ms**（p50 968 ms）；回前台 **151~212 ms** | `build/startup-review-20261024/amstart-*.txt`（`am start -W` 的 `TotalTime`） |
| 真正可操作（busy 落回 false） | 再次启动 n=6（完整 3 / 删失 3）：**min 34,501 / p50 69,996 / max 190,845 ms**，删失轮 **>420 s**，首轮事后观测约 **524 s**；**p95 = N/M（完整样本<5）** | `blackbox-warm-*.csv` + `summarize.py` / `make-results-table.py` |
| 首屏出现 vs 可操作 | 首屏 34.5~>420 s，可操作同段；**首帧 <2 s 就画出来了** | 同上 |
| 回前台 | 全局 busy **0/214 采样出现**（按钮一直可点）；后台排程结束后点 = **65,255 / 126,922 / 135,660 ms**（p50 126,922 ms） | `blackbox-foreground-*.csv` |
| 首装对照（空库、0 任务） | 全局 busy **0/70 采样出现**，界面立即可操作 | `blackbox-fresh-*.csv` |
| 等待期草稿 | 点「部分借助提示」后 **420 s（7 分钟）草稿仍未落库** | `behavior-final-*.txt` |
| 等待期计时 | `lastBeat` 两次推进之间**卡 40~48 s**；`LearningSession` 行数 7 分钟内不变（3→3） | `behavior-final-*.txt` + 设备端 `sqlite3` |
| 热点函数 | `StudyDao_Impl.versions`（`SELECT * FROM StudyPlanVersion` 整表扫描），调用链 `bindScheduledQuizzes → noteQuizMiss → putRecord → versions()` | `diag-*/threads-*.txt`、`trace-live.txt`、`trace-queue.txt`（含完整 Kotlin 栈） |
| 单线程累计 CPU | 启动期 ≈ **96.9 s**；回前台后台排程期 ≈ **257.8 s**（`schedstat`，`utm` 197.78 s） | 同上 trace 文件头部 |
| 源码同一性 | 2.0.24 提交 `45fbc32` 与本轮尖端 `f8bc9ec` 的启动链 9 个文件**逐字相同** | `build/startup-review-20261024/source-identity-2.0.24-vs-head.txt` |

## 3. 在飞任务

- 无。本轮的全部测量已结束（见 §7 未验项）。

## 4. 已知问题 / 未验项（不当作结论）

- **真机未测**：全部数字来自 API 33 模拟器（独占 AVD `yanxu-startup-review-20261024`，4 核 / 1536M / headless）。
  绝对秒数含模拟器开销；热点函数与平方级结构由代码 + 线程栈共同指认。
- **Android 16 / 大字号 / 横屏未重复跑**（按任务要求）。
- **2.0.25 候选包未参与任何测量**（候选包 SHA-256 `b3a2ca13…`，未安装）。
- **「旧计算覆盖后续操作」只有代码级判定，未在设备复现**：`StudyViewModel.kt:84` 的
  invalidation 收集器与 `:123/:155/:169` 的赋值之间**没有任何快照新旧比较**，
  旧快照可以覆盖新状态（赋值都在主线程，所以不是可见性问题，是缺少新旧判定）。
- **修复方案未实施、未验证收益**：本轮按要求只报告不改代码，report §5 的四个方案都没有实测数字。
- 设备级五题小测的「提交测验」按钮**没能在界面上点完**（控件在折叠面板里，滚动定位不稳），
  提交路径改用同一把锁上的**草稿保存**做等价探针。
- 第一轮 busy 窗口（>420 s）与第二轮（191 s）差很多：差异来自**是否刚跑完一次全程重排**
  （首轮紧跟在 `planFoundation` 之后，台账里多出 `replan-undo` 等记录，写入更多）。

## 5. 接手第一步（建议顺序）

1. **先做 report §5 的方案 A**（纯读改动、语义零变化、收益最大）：
   - `app/src/main/java/cn/yanxu/study/data/StudyDatabase.kt:27` 增 `versionById(id)`（只取一行）；
   - `app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt:63-66` `putRecord` 改成按 id 查再比 description；
   - `app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt:62` `record<T>` 改成按 id 建索引查。
   - 注意：依赖 `versions` 全表顺序的调用点（`data/TaskPolicy.kt:16` 的 `RolloverRecord.all`、
     `data/TaskRollover.kt` 的回执口径）要一并核对。
2. 改完**用本轮同一套黑盒脚本复测**（同一台独占模拟器、同一份合成档案）：
   `build/startup-review-20261024/measure-startup2.ps1` + `summarize.py`，
   对比「首屏出现 / 真正可操作 / 后台排程结束」三个时间点。
3. 再考虑 report §5 的方案 C（消除 rollover+plan 重复执行）与方案 B（首屏与排程解耦）。
4. 方案 B 有并发风险（提交与 `planFoundation` 的删/建任务并发），**必须**配套「写操作 await 排程完成」。

## 6. 协作与备份状态

- 分支：`task/startup-review-20261024`
- 分支尖端：**以 `git ls-remote origin refs/heads/task/startup-review-20261024` 为准**（本交接自身会再动一次，
  所以这里不写死会自我指涉的 SHA；首个「核验报告」提交固定为 `6571e447bcff50d17895acdff0094d681aa9e416`，
  父提交 `45fbc32394db0ba0e8d0556202b6a8676c499ed7`）。
- 推送结果：`git push origin task/startup-review-20261024` → **新分支已建立**，两次推送均为快进
  （`6571e44..3f90584`），**未强推**；推送后 `git ls-remote` 的 SHA 与本地一致。
- 本提交相对父提交只含 3 个文件（`git diff-tree` 实测）：
  `requirements/startup-review-20261024/{ownership.md,handoff.md,report.md}`（新增）。
- **基线选择**：本分支基于**正式版提交 `45fbc32`**（= 被测包 2.0.24 的来源提交），
  与 2.0.25 候选线互不依赖；合并时只新增 `requirements/startup-review-20261024/` 目录。
  报告引用的启动链行号在 `45fbc32` 与候选线尖端 `f8bc9ec` **逐字相同**（IDENTICAL ×9，见 §2）。
- **共享检出未切分支**：开工时检出在 `task/foundation-next20b-20261024`（其他线在用，且有未提交改动）。
  按 `AGENT_EXECUTION.md`「不在别的线作业时切共享检出分支」，本轮的提交用**独立临时索引**
  （`build/startup-review-20261024/tmp-index`）+ `git commit-tree` 落在本线分支上，
  **不动共享检出的 HEAD、不 reset、不清理**；工作区里其他线的改动全程未碰。
- **检查结果（如实）**：
  - `python tools/git_backup_check.py` → `STAGED_CHECK files=3 bytes=35209 problems=0`（exit 0）。
    为让它看到的是「本线暂存快照」而不是共享检出的 HEAD 差异，检查在
    `GIT_DIR=build/startup-review-20261024/scratch-git`（HEAD 指向 `45fbc32`）+ 同一临时索引下运行。
  - `python tools/check_repository_hygiene.py` → **exit 1**，
    `errors: ["source version differs from VERSIONING.md"]`。
    **归属核对**：共享检出的 `app/build.gradle.kts` 是 `versionCode = 68 / versionName = "2.0.25"`
    （他线提交 `762db82` 的 2.0.25 候选升版），而 `VERSIONING.md` 仍写 `## 当前状态：2.0.24 / versionCode 67`
    —— 这是**其他线的在制品状态**，与本轮三个文档无关（改 `VERSIONING.md` 属于发行线，不在本轮范围，故不动）。
  - `git diff --cached --check`（相对基线）→ exit 0，无空白问题。
- 本轮**没有**改动产品源码、资产、发行文件、版本号；只新增上述 3 个文档。
- 临时产物（原始采样、线程栈、测量脚本、构建槽位、临时索引）全在 `build/startup-review-20261024/`
  （被 `.gitignore` 的 `**/build/` 排除，不入库）。
- 提示其他线：这三个文档文件在共享检出的工作区里仍显示为**未跟踪**（因为共享 HEAD 不含它们）。
  内容与本分支上的一致，**请不要重复提交或清理**。

## 7. 交付状态（如实区分）

- **工作区备份快照**：3 个文档已提交并推送到 `task/startup-review-20261024`（SHA `6571e44`）。
- **已测试交付**：本轮只有**测量与报告**，没有产品改动，因此**没有可交付的 App 变更**；
  报告里的所有数字都带采样文件、采样时间戳与包哈希，可按 §7 复算。
- **已发布**：**无**。本轮不升版、不发包，`dist/`、`VERSIONING.md`、`app/build.gradle.kts` 未动。
