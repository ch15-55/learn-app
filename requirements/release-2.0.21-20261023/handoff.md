# 2.0.21 打包、同包验收与发布收口 交接（2026-10-23）

分支：`task/release-2-0-21`，基线 `5e57137`（周末实现线尖端）。所有权表见同目录 `ownership.md`。
本文件只记**已实测**的数字和**如实未做**的部分；任何"通过"都能按下面给的命令复算。

---

## 1. 结论先说

- **正式包身份从 2.0.20 / 63 变成 2.0.21 / 64。** 候选包 SHA-256
  `ec60fe9f9a9cc7aa0a7cb9166b923a1f48db72706c39b44d8045e43d490045d6`，20404421 字节，
  来源提交 `9a3b3ed9ebcf8c186d889364db6dcf47e44b32f0`。
- **同包验收在 Android 13 模拟器上从 2.0.20 覆盖升级到 2.0.21**：没有卸载、没有清库，
  `firstInstallTime` 升级前后都是 `2026-10-22 10:37:54`。
- **本轮没有改排程算法。** 为了让闸门与"周末拓展日"这条新规则一致，改了 4 处**测试**期望，
  逐条有反例或对照证据（见 `debt.md` 第三节）。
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
  —— 20404421 字节，SHA-256 `ec60fe9f…`（发布后同字节复制到 `dist/YanXu.apk` 与 `dist/YanXu-debug.apk`）。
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

- **来源提交**：`9a3b3ed9ebcf8c186d889364db6dcf47e44b32f0`。
- **逐文件核对**：候选包的 release 输入与该提交的产品文件**213 个、0 处不一致**
  （`python tools/release_input_hash.py --verify-commit 9a3b3ed…`，换行符归一后比较）。
- **release 输入指纹（提交态）**：`b1b2e717b5d5a2d1d8a8cbe8b9e5b87c152136215caf32f56f88e412503ea1d2`（213 个文件）。
  复算：`python tools/release_input_hash.py --from-git --commit 9a3b3ed…`
- **换行符说明**：本机 `core.autocrlf=true`，工作区有 44 个文件是 CRLF 展开、Git 对象里是 LF，
  所以"工作区指纹"与"提交态指纹"两个哈希不同，但内容逐文件一致。清单里记的是**提交态**指纹，
  因为它与 `sourceCommit` 对得上。**不声称逐字节可复现**。

---

## 3. JVM 与静态闸门（实跑）

| 闸门 | 结果 |
|---|---|
| `testDebugUnitTest` | **96 个测试类 / 724 例 / 失败 0 / 错误 0 / 跳过 0**（按 `app/build/test-results/testDebugUnitTest/*.xml` 的 `tests/failures/errors/skipped` 复算） |
| `lintDebug` | **0 error / 49 warning / 2 hint**（`app/build/reports/lint-results-debug.txt`） |
| `verify_schedule_balance.py --self-test` | 全部通过：2 个正例零误报，16 个反例逐条被抓出 |
| `verify_schedule_balance.py --dir app/build/schedule-balance-20261022` | 复核通过（7 条判定全部成立）；数据是本轮 13:29 的测试跑出来的 |
| `check_h6_difficulty_floor.py --quiet` | `tasks=406 questions=2030 violations=0` |
| `test_horizon_task_identity.py` | `PASS: 4 正例 / 8 反例 / 难度 4 例` |
| `test_package_validation.py` | `cases=36 passed=36 failed=0` |
| `test_repository_hygiene.py` | `HYGIENE_SELFTEST read=9 expected=9 missing=0` |

**排程预测（本轮重算，不沿用旧日期）**：起点 2026-10-23，一轮截止 2027-03-31，计划 967 个任务、
161 天；预计基础结束 **2027-01-01**（比一轮截止早 89 天），七支未放入 0，最早与最晚相差 35 天；
拓展日 46 天、工作日 115 天；拓展日实际用于考研的只有英语保底 6315 分钟（合法容量 33120 分钟，
81% 让出——这是用户规则要求的，不是排程浪费）。

---

## 4. 同包设备验收（Android 13 / API 33 / `emulator-5782`，AVD `yanxu-center-final-20261022`）

流程（脚本 `build/release-2.0.21-20261023/run-device-release.ps1`）：

1. 装 **2.0.20 正式包**（`build\…\baseline-2.0.20.apk`，SHA `295e8490…`，装机 base.apk 摘要逐字核对一致）；
2. 用 **2.0.20 自带的测试包**跑 `Upgrade220SeedTest` 播种（任务、成绩 88、书签、草稿、五题绑定、照片、PDF）；
3. `am force-stop` 后 **`adb install -r`（不带 -d）覆盖升级**到 2.0.21 候选包；
4. 核对装机 base.apk 摘要 = `ec60fe9f…`、`firstInstallTime` 前后相同（`2026-10-22 10:37:54`）；
5. 装本包测试包，跑 16 套设备用例。

**结果**：16 套 / 39 例全绿（逐套输出文件与侧车 JSON 都在 `dist/validation/2.0.21/`）。

| 套件 | 用例数 | 套件 | 用例数 |
|---|---:|---|---:|
| WeekendCoursesDeviceTest | 4 | DailyUseRestoreRotationDeviceTest | 1 |
| WeekendCoursesUiDeviceTest | 1 | NavigationTest | 1 |
| Upgrade221VerifyTest | 1 | BookEntryDeviceTest | 2 |
| QuizRetryClosureTest | 9 | RestoreFailureUiDeviceTest | 2 |
| QuizRetryUiDeviceTest（full/seed/read 三段） | 1+1+1 | TaskQuizDeviceTest | 1 |
| DailyUseCompletionDeviceTest | 4 | ExamFocusDeviceTest | 3 |
| DailyUseTimerServiceDeviceTest | 3 | | |
| DailyUseRestoreZipDeviceTest | 4 | | |

### 五项手动核对

| 要核对的 | 怎么核的 | 结果 |
|---|---|---|
| 周六周日出现拓展课 | `WeekendCoursesDeviceTest`（真实引擎 + 真实资产，块长=模板、时段落在当天、学习线标注正确）+ 审计表 `2026-10-24/25` 两行显示"拓展日" | 通过 |
| 工作日考研主线不被周末回填 | 同上：全程计划里主线基础块**没有一条**落在周六周日；工作日有主线 | 通过 |
| 计划页「拓展」筛选 | `WeekendCoursesUiDeviceTest`（真实界面：芯片存在 → 点它 → 列表只剩拓展行、基础行消失）+ 手动截图与 UI 树 | 通过 |
| 19 点实时顺延在课程周末仍生效 | `WeekendCoursesDeviceTest.nineteenHundredReflowStillWorksOnACourseWeekend`：周六 19:00 调 `refreshLiveSchedule`，任务不丢、父节点仍在库、没有被挪到工作日 | 通过 |
| 旧学习记录完整 | `Upgrade221VerifyTest`：升级后逐条读回任务、完成态、成绩 88、书签、草稿、五题绑定、照片可解码、PDF 1 页；周末六门课父节点补齐且没动旧记录 | 通过 |

手动界面核对（真实 App + uiautomator UI 树 + 截图）留证在
`build/release-2.0.21-20261023/manual-ui/`，安装包级证据在 `dist/validation/2.0.21/`。

### 覆盖升级读回（`upgrade.json`）

- from 2.0.20 / 63，SHA `295e8490…`；to 2.0.21 / 64，SHA `ec60fe9f…`
- `installCommand`：`adb -s emulator-5782 install -r <candidate>`（**没有 uninstall**）
- `firstInstallTimeBefore == firstInstallTimeAfter == 2026-10-22 10:37:54`
- dataChecks 8 条全部 `passed: true`

---

## 5. 这轮踩到的三件事（都留了证据，不是口头结论）

### 5.1 旧的审计断言与周末规则冲突

`IntensiveAuditTableTest` 原来只认数学日 / 408 日，2026-10-24（周六）被判成"408 日"并要求
co/net/ds/os 四支齐全 → 必然失败。改为按日类型分派，拓展日改判"有拓展课、无考研主线"。
**故意反例自测**：临时让周末不排拓展课，测试按预期报错「2026-10-24 是拓展日，却没有拓展课程块」，
随后已还原产品源码（`app/src/main` 与提交态逐文件 0 处不一致）。

### 5.2 「做5道题」按钮不在首屏 + 用例与 App 的 30 秒自动重排赛跑

诊断探针（`QuizHomeEntryProbeTest`，把当天每条任务的小测入口状态写进外部文件）实测：
当天 11 条任务里 8 条 `entry=answer`（五题绑定正常），**「做5道题」按钮首屏 0 个、滚动后 1 个**。
→ 功能正常，是用例写法脆弱。两处修法：入口在首屏之下就滚动到它；取任务前先等入口真的出现
（它只有配好五题才渲染），并且容忍 App 每 30 秒一次的重排（重排瞬间快照里的绑定会换掉）。

**这条失败不是 2.0.21 引入的**：同一条用例在 **2.0.20 正式包上以同样方式失败**
（对照证据 `dist/validation/2.0.21/control-quiz-ui.txt`，同为
「做5道题」找不到、同一用例名），2.0.20 的对照包里 `BookEntryDeviceTest` 也失败（是另一条用例）。

### 5.3 设备用例之间会互相影响

同一批里 4 条测验类用例在"紧邻其它套件连跑"时不稳定（3 次失败、单独跑通过）。失败原件保留在
`dist/validation/2.0.21/flaky-*.txt`，重跑通过的结果是 `device-e-ui.txt` / `device-e-seed.txt` /
`device-e-read.txt` / `device-quiz-paper.txt`。
**这不是"重跑蒙混过关"**：根因写在 5.2（App 的 30 秒自动重排 + Compose 线程竞争），
对照证据证明它与 2.0.21 无关；但也**不能**说这一批套件在任意顺序下都稳定。

---

## 6. 版本与文档收口

- `VERSIONING.md`：当前状态改为 2.0.21 / 64 的正式包记录（真实 SHA、字节数、来源提交、上一版 2.0.20 / 63 的 SHA）；
  按"只保留最近三版"把 **2.0.18 详情移入** `requirements/history/version-history-2.0.18.md`。
- `README.md`：当前版本段、字节数、SHA-256、验证表与"周末六门拓展课"的真实状态（**已进正式包，但 37 个单元缺五题卷**）。
- `dist/manifest.json`：由 `tools/package_validation.py` 门禁在**全部证据齐备后**写出（含 history 合并，不丢旧历史）。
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
   再跑 `build\release-2.0.21-20261023\run-device-release.ps1`。
   测验类套件对"与其它套件相邻"敏感，单独跑更稳。
3. 要出下一版：版本号按 `VERSIONING.md` 的常驻规则递增，**同批构建重试不反复升版**；
   题库缺卷仍按题库线走，不要在发版轮里出题。
4. 动排程算法前先看 `debt.md` 第五节：本轮为对齐新规则改了 4 处测试期望，别把它们当成"产品就是这么设计的"。
