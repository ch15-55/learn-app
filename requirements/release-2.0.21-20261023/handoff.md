# 2.0.21 打包、同包验收与发布收口 交接（2026-10-23）

分支：`task/release-2-0-21`，发布提交 `6687b01485072acf09d1cfb8a1775c84cb7fb0a9`。
所有权表见同目录 `ownership.md`。本文件只记**已实测**的数字和**如实未做**的部分；
任何"通过"都能按下面给的命令复算。

---

## 1. 结论先说

- **2.0.21 已正式发布**（versionCode 64）。正式包身份从 2.0.20 / 63 切到 **2.0.21 / 64**，
  `dist/manifest.json` 与 `dist/YanXu.apk`（及 `dist/YanXu-debug.apk` 别名）都已更新，
  `dist/validation/2.0.21/` 是本轮证据。
- 正式包 SHA-256 `649f7de90c7e35abfc5de797bbefe68429e223c2d6d32cb33812b6a8df8c26e4`，
  **20404420 字节**，来源提交 `6687b01485072acf09d1cfb8a1775c84cb7fb0a9`。
- **同包验收在 Android 13 模拟器上从 2.0.20 覆盖升级到 2.0.21**：没有卸载、没有清库，
  `firstInstallTime` 升级前后都是 `2026-10-22 10:37:54`，装机 base.apk 摘要逐字核对一致。
- **这一轮先抓出过一个阻断缺陷，再修掉它才发布**：升级上来的用户原本拿不到周末拓展课
  （旧版本写下的"学习日类型"记录把周末钉成主线日）。用户拍板后按"周末优先 + 迁移纠正存量记录"修掉，
  重建候选包、重跑整套同包验收，才发布。缺陷全过程见第 5 节与 `debt.md` 第零节。
- **除了那处缺陷修复，本轮没有改排程口径**；为了让闸门与"周末拓展日"这条新规则一致，
  改了 4 处**测试**期望，逐条有反例或对照证据（见 `debt.md` 第三节）。
- **未验项明确列出**（真机 / Android 16 / TalkBack / 实际学习速度 / 七天观察 / 拓展课五题卷 /
  板卡与模型凭据），没有写"全部通过"。

---

## 2. 构建（可复算）

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
$env:ANDROID_SDK_ROOT='F:\android-toolchain\sdk'
& 'F:\学习app\gradlew.bat' -p 'F:\学习app' `
  ':app:testDebugUnitTest' ':app:lintDebug' ':app:assembleRelease' ':app:assembleReleaseAndroidTest' `
  '-Pyanxu.buildRoot=F:\学习app\build\release-2.0.21-20261023' '-PyanxuTestBuildType=release'
```

- **JDK**：Temurin 17.0.20.1（`$env:JAVA_HOME` 必须指向它；本机默认的 JDK 25 会让 Kotlin DSL 报
  `IllegalArgumentException: 25.0.1`）。
- **构建输出目录**：`F:\学习app\build\release-2.0.21-20261023\`（在仓库内，未外迁 buildRoot）。
- **APK**：`build\release-2.0.21-20261023\app\outputs\apk\release\app-release.apk`
  —— 20404420 字节，SHA-256 `649f7de9…`（发布后同字节复制到 `dist/YanXu.apk` 与 `dist/YanXu-debug.apk`）。
- **测试包**：`app\outputs\apk\androidTest\release\app-release-androidTest.apk`（针对 release 变体编译）。

### 包身份核对（`build-tools/35.0.0`）

| 项 | 实测 |
|---|---|
| 包名 / 版本 | `cn.yanxu.study` / versionCode `64` / versionName `2.0.21` |
| 可调试 | 否（`aapt badging` 里没有 `application-debuggable`） |
| 签名 | v1 = false，v2 = true，v3 = true |
| 证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与 2.0.20、baseline-1.6.0 相同 → 覆盖升级保住学习数据） |
| zipalign | `-c -P 16 4` 通过 |

### 来源与输入指纹

- **来源提交**：`6687b01485072acf09d1cfb8a1775c84cb7fb0a9`（含本轮的日类型缺陷修复）。
- **逐文件核对**：候选包的 release 输入与该提交的产品文件**213 个、0 处不一致**
  （`python tools/release_input_hash.py --verify-commit 6687b01…`，换行符归一后比较）。
- **release 输入指纹（提交态）**：`ade46d87ae07c198db0af5baa0de6a2bbd393f9ff928f61ff3899259bdba9746`（213 个文件）。
  复算：`python tools/release_input_hash.py --from-git --commit 6687b01…`
- **换行符说明**：本机 `core.autocrlf=true`，工作区有 44 个文件是 CRLF 展开、Git 对象里是 LF，
  所以"工作区指纹"与"提交态指纹"两个哈希不同，但**内容逐文件一致**。
  清单里记的是**提交态**指纹（与 `sourceCommit` 对得上）。**不声称逐字节可复现**。

---

## 3. JVM 与静态闸门（实跑）

| 闸门 | 结果 |
|---|---|
| `testDebugUnitTest` | **96 个测试类 / 725 例 / 失败 0 / 错误 0 / 跳过 0**（按 `app/build/test-results/testDebugUnitTest/*.xml` 的 `tests/failures/errors/skipped` 复算） |
| `lintDebug` | **0 error / 49 warning / 2 hint** |
| `verify_schedule_balance.py --self-test` | 全部通过：2 个正例零误报，16 个反例逐条被抓出 |
| `verify_schedule_balance.py --dir app/build/schedule-balance-20261022` | 复核通过（7 条判定全部成立）；数据是本轮测试跑出来的 |
| `check_h6_difficulty_floor.py --quiet` | `tasks=406 questions=2030 violations=0` |
| `test_horizon_task_identity.py` | `PASS: 4 正例 / 8 反例 / 难度 4 例` |
| `test_package_validation.py` | `cases=36 passed=36 failed=0` |
| `test_repository_hygiene.py` | `HYGIENE_SELFTEST read=9 expected=9 missing=0` |
| `package_validation.py`（发行门禁） | `ok: true, problems: []` |

**排程预测（本轮重算，不沿用旧日期）**：起点 2026-10-23，一轮截止 2027-03-31，计划 967 个任务、
161 天；预计基础结束 **2027-01-01**（比一轮截止早 89 天），七支未放入 0，最早与最晚相差 35 天；
拓展日 46 天、工作日 115 天；拓展日实际用于考研的只有英语保底 6315 分钟（合法容量 33120 分钟，
81% 让出——这是用户规则要求的，不是排程浪费）。

---

## 4. 同包设备验收（Android 13 / API 33 / `emulator-5782`，AVD `yanxu-center-final-20261022`）

流程（脚本 `build/release-2.0.21-20261023/run-device-release2.ps1`）：

1. 装 **2.0.20 正式包**（`build\…\baseline-2.0.20.apk`，SHA `295e8490…`，装机 base.apk 摘要逐字核对一致）；
2. 用 **2.0.20 自带的测试包**跑 `Upgrade220SeedTest` 播种（任务、成绩 88、书签、草稿、五题绑定、照片、PDF）；
3. **启动 2.0.20 的 App**，让它自己写下旧的"学习日类型"记录（周末 = math / cs）——这是升级场景的真实前提；
4. `am force-stop` 后 **`adb install -r`（不带 -d）覆盖升级**到 2.0.21 候选包；
5. 核对装机 base.apk 摘要 = `649f7de9…`、`firstInstallTime` 前后相同（`2026-10-22 10:37:54`）；
6. 启动 2.0.21（迁移在 `initialize()` 里跑），再直读真实 App 库核对日类型与周末任务；
7. 跑 17 套设备用例。

**结果**：**17 套 / 41 例全绿，0 失败，0 分诊**。逐套输出与侧车 JSON 都在 `dist/validation/2.0.21/`。

| 套件 | 用例数 | 套件 | 用例数 |
|---|---:|---|---:|
| WeekendUpgradeDeviceTest（本轮缺陷回归） | 2 | DailyUseRestoreRotationDeviceTest | 1 |
| WeekendCoursesDeviceTest | 4 | NavigationTest | 1 |
| WeekendCoursesUiDeviceTest | 1 | BookEntryDeviceTest | 2 |
| Upgrade221VerifyTest | 1 | RestoreFailureUiDeviceTest | 2 |
| QuizRetryClosureTest | 9 | TaskQuizDeviceTest | 1 |
| QuizRetryUiDeviceTest（full / seed / read 三段） | 1+1+1 | ExamFocusDeviceTest | 3 |
| DailyUseCompletionDeviceTest | 4 | DailyUseTimerServiceDeviceTest | 3 |
| DailyUseRestoreZipDeviceTest | 4 | | |

### 五项手动核对

| 要核对的 | 怎么核的 | 结果 |
|---|---|---|
| 周六周日出现拓展课 | 真实 App 库直读：10-24 = **3 条 `weekend-*` 拓展 + 2 英语、0 主线**，10-25 同样；界面「周安排」页显示「2026-10-24 · 学习 · 拓展 · 60 分钟 · 单片机通用基础 · 09:00–10:00」 | **通过** |
| 工作日考研主线不被周末回填 | 同一份库里 10-23 = 9 条数学主线、10-26 = 12 条 408 主线、10-27 = 9 条数学主线；周末两条 0 主线 | **通过** |
| 计划页「拓展」筛选 | `WeekendCoursesUiDeviceTest`（真实界面：芯片存在 → 点它 → 列表只剩拓展行、基础行消失）+ 手动 UI 树与截图（`manual-ui/m04-horizon.png`、`m05-horizon-extension.png`） | **通过** |
| 19 点实时顺延在课程周末仍生效 | `WeekendCoursesDeviceTest.nineteenHundredReflowStillWorksOnACourseWeekend`：周六 19:00 调 `refreshLiveSchedule`，任务不丢、父节点仍在库、没有被挪到工作日 | **通过** |
| 旧学习记录完整 | `Upgrade221VerifyTest`：升级后逐条读回任务、完成态、成绩 88、书签、草稿、五题绑定、照片可解码、PDF 1 页；周末六门课父节点补齐且没动旧记录 | **通过**（覆盖升级不卸载、不清库，firstInstallTime 前后一致） |

### 覆盖升级读回（`dist/validation/2.0.21/upgrade.json`）

- from 2.0.20 / 63，SHA `295e8490…`；to 2.0.21 / 64，SHA `649f7de9…`
- `installCommand`：`adb -s emulator-5782 install -r`（**没有 uninstall**）
- `firstInstallTimeBefore == firstInstallTimeAfter == 2026-10-22 10:37:54`
- dataChecks 9 条全部 `passed: true`
- 进程重启段（read）的 PID 取自本次运行的 events 缓冲区：seed 段进程 16730 → read 段新进程 16945，不是占位值

---

## 5. 这一轮踩到的三件事（都留了证据，不是口头结论）

### 5.0 阻断缺陷：升级用户拿不到周末拓展课（已修，已复验）

在**真实界面**上做最后一项手动核对时发现：从 2.0.20 覆盖升级后，「周安排」页 2026-10-24 显示的是
「408 · 理解 · 王道《2027年操作系统考研复习指导》· 处理机调度」，**六门拓展课一条都没有**。

直读模拟器上的真实 App 库，`intensive-day-kind:v1` 记录是
`{"2026-10-24":"cs","2026-10-25":"math",…}`：**旧版本写下的周末主线日类型盖过了 2.0.21 的周末规则**。
把这行删掉再重启 App，立刻变成 `{"2026-10-24":"extend","2026-10-25":"extend"}`，
周六 3 条、周日 3 条 `weekend-*` 拓展任务，考研主线一条不剩。

**修法（用户拍板走 A+B）**：

- A（周末优先于持久化覆盖）：`IntensiveSchedule.dayKindWith` 与 `FoundationHorizon.kindOf`
  都先判周末；`GentlePlanner` 的相邻两日类型交换不再牵动周末。工作日的已持久化类型照旧优先。
- B（迁移纠正存量记录）：`Repository.initialize()` 把旧记录里周末那两条改写成 `extend`，幂等；
  工作日条目原样保留。

**复验（同一台 Android 13 模拟器、同一套流程）**：

| 阶段 | 日类型记录 | 10-24 / 10-25 的任务 |
|---|---|---|
| 升级前（2.0.20 自己写的） | 10-24 = `cs`，10-25 = `math` | 10-24：cs-081/082/097/108/118/119 等 408 主线；10-25：math-001/051/052/053/060/061/062 等主线；**拓展课 0 条** |
| 升级后（2.0.21 修复版） | 10-24 = `extend`，10-25 = `extend` | 10-24：**3 条拓展课** + 2 英语，主线 0 条；10-25：**3 条拓展课** + 2 英语，主线 0 条 |

证据文件：`dist/validation/2.0.21/daykind-before-upgrade.txt`、`daykind-after-upgrade.txt`；
回归用例：JVM `legacyWeekendDayKindRecordDoesNotSuppressExtensionCourses`、
设备 `WeekendUpgradeDeviceTest`（2 例：迁移纠正记录 + 库里仍留旧记录时周末照样排拓展课）。

### 5.1 旧的审计断言与周末规则冲突

`IntensiveAuditTableTest` 原来只认数学日 / 408 日，2026-10-24（周六）被判成"408 日"并要求
co/net/ds/os 四支齐全 → 必然失败。改为按日类型分派，拓展日改判"有拓展课、无考研主线"。
**故意反例自测**：临时让周末不排拓展课，测试按预期报错「2026-10-24 是拓展日，却没有拓展课程块」，
随后已还原产品源码（`app/src/main` 与提交态逐文件 0 处不一致）。

### 5.2 设备用例之间的相互影响（已收敛为稳定写法）

第一轮里 3 条测验类用例在"紧邻其它套件连跑"时不稳定：它们假设"做5道题"入口在首页首屏，
且在 App 每 30 秒自动重排之前就去挑任务。探针实测：当天 11 条任务里 8 条配好五题，
入口**首屏 0 个、滚动后 1 个**——功能正常，是用例写法脆弱。改法：先等入口真的出现再挑任务，
入口在首屏之下就滚动到它，取任务时容忍一次重排。改完后 17 套 41 例在同一轮里全绿。

---

## 6. 版本与文档收口

- `VERSIONING.md`：当前状态改为 2.0.21 / 64 的正式包记录（真实 SHA、字节数、来源提交、输入指纹、
  上一版 2.0.20 / 63 的 SHA、升级前后周末对照）；按"只保留最近三版"把 **2.0.18 详情移入**
  `requirements/history/version-history-2.0.18.md`。
- `README.md`：当前版本段、字节数、SHA-256、验证表与"周末六门拓展课"的真实状态
  （**已进正式包，但 37 个单元缺五题卷**）。
- `dist/manifest.json`：由 `tools/package_validation.py` 门禁在全部证据齐备后写出
  （`ok: true, problems: []`；含 history 合并，不丢旧历史）。
- `dist/YanXu.apk` 与 `dist/YanXu-debug.apk`：同字节的正式包（本机本地交付，**不入 Git**）。

---

## 7. 未验项与欠账

见同目录 `debt.md`。摘要：真机、Android 16、TalkBack、实际学习速度、七天观察、真实模型、性能 p50/p95
**本轮都没有跑**；拓展课 37 个单元缺五题卷、基础仍缺 155 份（题库线）；板卡与模型凭据未确认、未做硬开关。

---

## 8. 接手第一步

1. 读本文件与 `ownership.md`、`debt.md`；确认 `git branch --show-current` 是 `task/release-2-0-21`。
2. 要复跑设备验收：模拟器用 `yanxu-center-final-20261022`（`emulator-5782`），**不要**用别的 AVD；
   先 `subst Y: F:\学习app\build\release-2.0.21-20261023`（中文路径下 SDK 工具读不了 APK），
   再跑 `build\release-2.0.21-20261023\run-device-release2.ps1`。
   测验类套件对"与其它套件相邻"敏感，单独跑更稳。
3. 要出下一版：版本号按 `VERSIONING.md` 的常驻规则递增，**同批构建重试不反复升版**；
   题库缺卷仍按题库线走，不要在发版轮里出题。
4. 动排程算法前先看 `debt.md` 第五节：本轮为对齐新规则改了 4 处测试期望，别把它们当成"产品就是这么设计的"；
   第零节的日类型缺陷已修，**不要再把"周末优先于持久化覆盖"改回去**。
