# 交接：审计修复轮 2026-11-02（第四轮：A17 在 Android 16 上闭环 + 候选重验与证据收口）

根会话 `mvs_aa482de5b1fd4ed3b85e4d168d53595c`（第四轮接手）；上一轮根会话 `mvs_2b46a7e03ea14e3080d6886d770b46df`。
目录 `F:\学习app`；分支 `task/audit-fix-20261102`；origin `https://github.com/ch15-55/learn-app.git`。
本轮接续基线 `026f18a6518162d6193bc00361a1e17983d5c0ea`（第三轮收口）。
第一轮基线 `1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`；第一轮收口 `953ff1a08b8045f5b42d84cb0743077611f57f7e`；
第二轮收口 `85a9e28f58040eb5859e46e61952620d649e4da0`；第三轮收口 `026f18a`。
逐项状态见 [issues.md](issues.md)；路径归属见 [ownership.md](ownership.md)。

本轮是**同日第四轮**：只做一件事 —— 把第三轮没闭环的 **A17 课表提醒队列**修好并在两台专用模拟器上闭环，
顺带按新一轮的候选口径重验全量与设备证据。**同批续修不再次升版**，版本仍是 2.0.33 / 76。

## 一、可复算结果

| 检查 | 命令 | 已读/期望/遗漏 | 通过/失败/跳过 |
|---|---|---|---|
| 全量 JVM | `.\gradlew.bat :app:testDebugUnitTest --offline --rerun-tasks` + `python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest` | **114 类 / 924 例 / 遗漏 0** | **924 / 0 / 0** |
| 本轮新增规则回归（A17） | `--tests cn.yanxu.study.engine.AuditFix20261102Round4Test` | 1 类 / 4 例 | 4 / 0 / 0 |
| lint | `.\gradlew.bat :app:lintDebug --rerun-tasks` + `python -X utf8 build/audit-fix-20261102/count_lint.py` | 46 条诊断 | **0 错误 / 44 警告 / 2 提示**（与第三轮同） |
| 仓库卫生 | `python -X utf8 tools/check_repository_hygiene.py` | 6 / 6 入口 | errors 0、missing 0 |
| 备份内容检查 | `python -X utf8 tools/git_backup_check.py` | 分批暂存实际字节 | problems 0 |

分母变化：第三轮 113 类 / 920 例 → 本轮 **114 类 / 924 例**（新增 1 个测试类、4 例）。

### 设备层（专用模拟器，私有 ADB 端口 5039；候选包 = 本轮 release 重建包）

| 设备 | AVD 名 | 用例 | 结果 |
|---|---|---|---|
| `127.0.0.1:5795`（API33 / Android 13） | `yanxu-parallel-core-20261031-api33` | `AuditFix20261102Round3ExamWeekDeviceTest` 3、`A39MaterialCapacityDeviceTest` 4、`AuditFix20261102Round2DeviceTest` 9、`AuditFix20261102Round4ReminderQueueDeviceTest` 1、`PaperExamDeviceTest` 4、`PrintPdfDeviceTest` 1 | **22 / 22 通过，失败 0** |
| `127.0.0.1:5797`（API36 / **Android 16**） | `yanxu-parallel-core-20261031-api36` | 同上 | **22 / 22 通过，失败 0** |

运行器：`python -X utf8 build/audit-fix-20261102/round4/run_device_tests.py <serial> <avdName> <ClassName> ...`
（第四轮副本只把输出目录改到 `round4/`；正反自测 `--self-test` 全部通过）。
证据文件名前缀 `device-127.0.0.1_5795-` / `device-127.0.0.1_5797-`（序列号已清洗，无冒号）。

### A17 专项证据（第四轮核心）

| 项 | 证据文件 | 结果 |
|---|---|---|
| **改前**（HEAD 生产代码 + 本轮测试包）API36 | `round4/before-fix-api36-a17.txt` | **失败**：`重建后只能有一个待执行的课表提醒任务 expected:<1> but was:<0>` |
| **改前** API33 | `round4/before-fix-api33-a17.txt` | **失败**：`跑过的课表提醒 worker 必须正常结束，不能被自己的交接取消掉`（队列条数断言通过） |
| 改前复现环（API36，不清数据连跑 8 轮） | `round4/accum-api36-logcat.txt` 等 | **8 轮里失败 3 轮**（第 5/7/8 轮） |
| 改前根因日志 | `round4/accum-api36-logcat.txt` | `CancelWorkRunnable.forNameInline` ← `EnqueueRunnable.enqueueWorkWithPrerequisites`：worker 被自己的 enqueue 取消 |
| **改后** API36 复现环（同上 8 轮） | `round4/after-fix-api36-loop1..8.txt`、`after-fix-api36-loop-logcat.txt` | **8 轮全部通过，失败 0** |
| 改后 worker 终态 | `round4/after-fix-api36-loop-logcat.txt` | `Worker result SUCCESS` 16 次；剩余取消全部来自**重建**（`cancelUniqueWork`/REPLACE 取消旧轮次），不再有交接自取消 |

> 改前/改后用的是**同一份测试包**（`round4/app-release-androidTest.apk`），只换被测的 App 包，
> 所以两条结论可以直接对照。改前的 App 包是 HEAD 生产代码单独重建的 `round4/app-release-before-fix.apk`。

### 覆盖升级证据链（第四轮重跑，旧包播种 → 覆盖安装候选 → 逐项读回）

脚本：`build/audit-fix-20261102/round4/run_upgrade_evidence.py`；报告：`round4/device-streams/upgrade-*.txt`。

| 步骤 | 断言 | API33 | API36 |
|---|---|---|---|
| 1 | `install -r -d` 旧包后，运行版本必须是 **2.0.31 / 74** | 通过 | 通过 |
| 2 | 旧包装机 base.apk 摘要 = `bf11e8fc…`（正式包 2.0.31） | 通过 | 通过 |
| 3 | **播种用例跑在旧包上**（用例内自断言版本），1/1 通过 | 通过 | 通过 |
| 4 | 播种后仍是旧包 | 通过 | 通过 |
| 5 | `install -r` 候选包（**不卸载、不清库**）后版本必须是 **2.0.33 / 76** | 通过 | 通过 |
| 6 | `firstInstallTime` 不变 | 通过 | 通过 |
| 7 | 装机 base.apk 摘要 = 候选包 SHA-256 | 通过 | 通过 |
| 8 | **读回用例跑在候选包上**（用例内自断言版本），1/1 通过 | 通过 | 通过 |

**核对失败项 0 / 11**（两台相同）。数据身份读回覆盖**八类**：任务、笔记草稿、小测绑定、试卷草稿、成绩、作答、错题订正、计时、附件文件；
并保留**缺项反例**（从没写过的那一项必须读不到）。
读回实测行（logcat `System.out`）：
- API36：`UPGRADE_READBACK version=(2.0.33, 76) tasks=1 attempts=1 wrong=1 sessions=1 exams=1 attachmentBytes=30`
- API33：`UPGRADE_READBACK version=(2.0.33, 76) tasks=2 attempts=1 wrong=2 sessions=1 exams=1 attachmentBytes=30`
  （API33 多出的 1 条任务/错题是该设备上其它用例留下的数据；用例断言的是"覆盖升级身份"那几条的具体值。）

旧包播种与环境准备**不计入候选包通过分母**。

## 二、候选包身份（已测，未发布）

| 项 | 值 |
|---|---|
| 候选来源 | 工作树 = 本轮改动（提交见"Git 备份"）；`--rerun-tasks` 强制重建，76 个任务全部重新执行 |
| release APK | `round4/app-release-candidate.apk`（= `app/build/outputs/apk/release/app-release.apk`），**20,843,519 字节**，SHA-256 **`3a037bca461a419fe416ab13a141d539735cd1ed12c390a9d0d2496862ffd9a0`** |
| release 测试 APK | `round4/app-release-androidTest.apk`，**2,024,503 字节**，SHA-256 `a566d9624047ee7244047dd7d94f1f7d67a6b683a313146332c123010084f627` |
| 包名与版本 | `cn.yanxu.study`，versionName `2.0.33`，versionCode `76`，minSdk 26 / targetSdk 36，**非 debuggable**（aapt2 badging 无 `application-debuggable`） |
| 签名 | apksigner 实测 v2、v3 有效；证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与正式包 2.0.31 同一张证书，未换密钥） |
| 装机摘要 | 两台模拟器 `pm path` 拉出的 base.apk 摘要 = 候选包 SHA-256 ✓（覆盖升级第 7 步） |
| 正式包 | **未动**：`dist/YanXu.apk` 仍是 2.0.31/74（SHA-256 `bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`） |

**这不是正式发布**：未改 `dist/`、未创建 Release/Tag、未推 main。

> **候选包大小与上一轮不同的原因（已查清，不是内容缺失）**：第三轮候选 20,843,523 字节、本轮 20,843,519 字节。
> 逐条比对两个 APK：条目清单**完全相同**（206 条），未压缩内容只有 dex 的 140 字节差异；
> 差值来自 **zipalign 的 16KB 页对齐填充**（本地头 extra 字段 74,975 → 60,451 字节）随 dex 字节偏移变化而变。
> 两个包的 `zipalign -c -P 16 -v 4` 都通过。本轮候选用 `--rerun-tasks` 重建（76 个任务全部执行），
> 不是增量产物。

## 三、本轮改了什么（A17 修复）

1. **两个槽位交替**（`ui/ScheduleAwareReminderWorker.kt` + `engine/ReminderPolicy.kt`）
   - 新身份 `schedule-aware-reminder-next`；worker 永远把"下一次提醒"挂到**另一个**槽位（`otherReminderSlot`）。
   - `ExistingWorkPolicy.REPLACE` 只作用在空闲的那个槽位上，**取消不到正在执行的 worker 自己**；
     改前 worker 每次交接都被自己的 enqueue 取消、永远报不出 SUCCESS。
   - 任何时刻只有一个槽位挂着待执行的提醒；重建时两个槽位一起清，不会留下两份未来提醒。
2. **排队轮次在入队时写进 inputData**
   - worker 交接前用 `reminderHandoffAllowed(workerRound, currentRound)` 核对；
     这一轮被重建作废就**直接退出**（由重建排的那一份负责排下一次）。
   - 去重登记写的是 **worker 自己那一轮**的轮次，旧轮次的登记永远不可能让新一轮早退。
3. **队列的读改写串行化**（`queueLock`）：重建与交接不会交错出"刚取消又被写回登记"。
4. **提醒小时不再靠猜**：`schedule(context, enabled, hour)` 的 `hour` 以前是**死参数**（worker 自己从 DataStore 读），
   现在写进 inputData，worker 用入队时那一轮的小时；DataStore 仍作兜底（覆盖升级路径）。
5. **队列统一打 tag** `yanxu-schedule-reminder`，便于整体读回真实队列状态。
6. 设备用例加严：除"重建后只能有一个待执行任务"外，新增"跑过的 worker 必须正常结束（SUCCEEDED）"
   与"去重登记的轮次必须等于当前排队轮次"两条断言；新增并发重建用例。

**根因（一句话）**：worker 与"下一次提醒"共用同一个 unique work 身份，REPLACE 的官方语义会取消正在执行的 worker 自己；
同时排队轮次是在**交接那一刻**读的，`enqueueUniqueWork` 异步 ⇒ 重建与交接交错时，旧 worker 会给一份**已被重建取消**的任务
写下"已排"登记，下一轮据此早退 ⇒ **当天的课表提醒静默丢失、队列为空**。

## 四、未验与未闭环（不得当成已通过）

- **A17 已在 Android 16 模拟器上闭环**，但仍未验：**真机与 OEM**（厂商后台杀进程、厂商 ROM 省电策略、系统级权限弹窗）、
  **跨天真实到点投递**（模拟器上验证的是"排得对不对、丢不丢"，不是"系统会不会准时送达"）、
  连续多日的提醒链是否长期不断。
- **A18 仍是部分修复**：本轮没有动排程引擎；真机上的减量体感、连续多日考试周的实际排程仍未验（V01、V08）。
- **真机与 OEM**：未验（Android 16 **模拟器**已覆盖本轮所列用例）。
- **真实 AI/OCR**：未验（V02）。A31 仍只用**假模型 + 真实执行层**。
- **性能分位**：未测（V06）。本轮只测出"一次性构造 500 份最大资料会 `OutOfMemoryError`"这一条边界（沿用上一轮）。
- **学科内容**：全库审定与教材定位仍未做（V04）。
- **无障碍**：TalkBack 等未实测（V05）。
- **设备外保护（V07）**：仍是未实施的产品改进。
- 模拟器、合成环境的结果**不扩大为真机或真实服务结论**。

## 五、在飞任务

无。构建与设备任务全部结束；未派子代理。

## 六、工作树保护

未归属的既有改动一律保留原样，未暂存、未提交、未清理：
`requirements/evidence/intensive-20261021/audit-table.{json,md}`、
`requirements/ai-ui-comfort/evidence/*.png`、`requirements/comprehensive-review-20261022/**`、
`requirements/prompt-*/**`、`requirements/project-audit-20261023/`、`requirements/startup-review-20261024/**`、
`requirements/reliability-20261031/receipts/**`。
未建 clone、镜像、worktree 或本地副本；构建输出留在仓库 `build/` 与 `app/build/`。

## 七、Git 备份

| 项 | 值 |
|---|---|
| 分支 | `task/audit-fix-20261102` |
| 本轮提交 | `02763bb` 生产代码（A17 两槽位 + 轮次交接）→ `80051ac` 测试（4 例规则回归 + 加严设备用例 + 并发重建设备用例）→ `bd2bc48` 文档口径（issues / handoff / ownership / VERSIONING） |
| 收口 HEAD | 本轮最后一个提交；交接文件在该提交里更新一次，故以 `git log -1` 为准 |
| 远端 SHA | `git ls-remote origin refs/heads/task/audit-fix-20261102` 与本地 HEAD 一致（推送后核对） |
| 仓库检查 | `tools/check_repository_hygiene.py` errors 0 / missing 0；`tools/git_backup_check.py` problems 0（分批暂存实际字节） |
| 构建环境 | JDK Temurin 17.0.20.101-hotspot（显式覆盖 JAVA_HOME）、Gradle 8.11.1（wrapper）、Windows 11 |
| 设备环境 | 私有 ADB 端口 5039；API33 `yanxu-parallel-core-20261031-api33`（127.0.0.1:5795）、API36 `yanxu-parallel-core-20261031-api36`（127.0.0.1:5797）；本轮两台均为 `adb root`，设备时钟曾临时拨到 07:58 做对照实验，**已还原** |

Git 备份不等于已测试交付，更不等于已发布；学习数据的设备外备份仍需用户主动导出。

## 八、接手第一步

1. `git status --short` 与 `git log -3 --oneline`：确认本轮提交都在，且未归属改动仍原样未提交。
2. 复算 JVM：`python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest`，期望 `classes=114 read=924 passed=924 failed=0 skipped=0 omitted=0`。
3. 复算 lint：`python -X utf8 build/audit-fix-20261102/count_lint.py`，期望 `errors 0 / 44 warnings / 2 hints`。
4. 要补设备证据：先 `python -X utf8 tools/check_repository_hygiene.py` 与 `python -X utf8 tools/git_backup_check.py`；
   再用 `build/audit-fix-20261102/round4/run_device_tests.py` 在**归属名匹配**的模拟器上跑；**不要在真实手机上跑破坏性用例**。
   重建包时必须 `--rerun-tasks` 并核对 APK 的 SHA-256（见"候选包身份"）。
5. 若要继续修剩余项：**A18 的真机体感与长期观察**（V01/V08）优先，其次 A17 的**跨天真实到点投递**与真机/OEM 行为。
