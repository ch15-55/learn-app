# 周末六门拓展课：真实学习与测验闭环（2026-10-23）

分支 `task/weekend-course-closure`。基线 `df19213`（承接 2.0.21 正式包 `e3166b3` / 来源提交 `6687b01`）。
本轮把周末六门拓展课从「只有排课、没有可读材料与题卷」补成**可读材料 → 合法五题卷 → 正常绑定 →
正常答题与收尾**的闭环，并让环境未确认的单元诚实地只做理论准备或模拟练习。

**没有改排程算法，没有降低任何既有断言；2.0.21 修过的日类型规则（周末优先于持久化覆盖）原样保留。**

---

## 1. 一句话结论

37 个单元**全部**有可读教学正文与配套五题卷（185 题），材料与题卷同源生成；
"缺正文不排"的规则这次真正落到了两个排课入口上（此前只写在没有调用点的 `blockedReason` 里，实际不生效）。
板卡与模型凭据未确认时，材料写明当前能做的部分、真实实操如实记为待补做，完成判据按真实状态收窄。

---

## 2. 逐课程 / 逐单元覆盖

| 课程 | 单元数 | 五题卷 | 题数 | 环境依赖 | 教学正文 | 本轮新增 |
|---|---:|---:|---:|---|---|---|
| 单片机通用基础 `mcu` | 6 | 6 | 30 | 无 | 全部有 | 上一轮已完成 |
| STM32 `stm32` | 7 | 7 | 35 | 需板卡 7 | 全部有 | 本轮 |
| FreeRTOS `freertos` | 7 | 7 | 35 | 需板卡 6 | 全部有 | 本轮 |
| 数据库 `database` | 5 | 5 | 25 | 无 | 全部有 | 本轮 |
| 编译原理 `compiler` | 6 | 6 | 30 | 无 | 全部有 | 本轮 |
| AI Agent `agent` | 6 | 6 | 30 | 需凭据 3 | 全部有 | 本轮 |
| **合计** | **37** | **37** | **185** | 板卡 13 / 凭据 3 / 无依赖 21 | 37/37 | 31 单元 |

单元身份口径：`weekend-<课程>#<小节>#0`，任务号 `h6:<单元>`，目录 `h6-weekend-<课程>-<小节>`。

### 2.1 内容源是唯一真源

```
drafts/task-quizzes/_weekend_content/<course>.json      ← 教学正文 + 5 题素材（真源）
   │  _weekend_render.py --write                          ← 渲染三件套
   ├─→ drafts/task-quizzes/h6-weekend-<course>-<n>/{questions,manifest,review}.json
   │  _weekend_apply_kotlin.py                           ← 写入 App 材料正文
   └─→ app/.../engine/WeekendCourses.kt（Section.content）
```

App 材料正文与题卷范围**逐字同源**：`_weekend_emit_kotlin.py --check` 报「内容源单元数=37 不一致项=0」。
这样就不会出现"材料讲的是 A、题卷考的是 B"。

---

## 3. 检查与负例（全部实跑，附已读/期望数）

| 检查 | 命令 | 结果 |
|---|---|---|
| 题稿结构闸门 | `python drafts/task-quizzes/_weekend_render.py --check` | 37 单元全 PASS；故意反例 12 条**全部被拒**（未被拒绝数 0）；三件套不同步数 0 |
| 跨红线审校 | `build/weekend-course-closure-20261023/review-content.py` | 结构/红线问题 **0**；提示 12 条（见 §6） |
| Kotlin 写入工具自测 | `python drafts/task-quizzes/_weekend_apply_kotlin.py --self-test` | 正例 1 条通过；反例 **5 条逐条被拒**（篡改正文、未知课程、收尾括号缩进被吃、sections 语句头被改坏、Section 缩进被吃） |
| 内容源 ↔ Kotlin 双向校验 | `python drafts/task-quizzes/_weekend_emit_kotlin.py --check` | 37 单元 / 不一致项 **0** |
| 资产卷数闸门自测 | `python tools/rebuild_assets.py --self-test` | 正例放行；反例 4 条逐条被拒（未被拒绝数 0） |
| 资产重建 | `python tools/rebuild_assets.py --write --yes` | 443 卷 / 2215 题；与旧资产比 **只多 155 题**（31 份新卷 × 5 题），已有卷改动 **0** |
| JVM 单测 | `gradlew :app:testDebugUnitTest` | **96 个测试类 / 728 例 / 失败 0 / 错误 0 / 跳过 0**（上一轮 725 例，本轮 +3） |
| lint | `gradlew :app:lintDebug` | **0 error / 49 warning / 2 hint** |

### 3.1 资产构成

```
horizon_task_quizzes.json  443 卷 / 2215 题
  h6  418 卷 / 2090 题   = 考研主线 381 卷（钉死）+ 周末拓展 37 卷
  r6   25 卷 /  125 题   = 旧日期卷（钉死）
```

周末卷清点：37 份，每份**恰好 5 题**，kind 统一登记为「基础」
（内容范围解析 `TaskScopes.roundOf` 只认 基础/二轮/二轮巩固，而目录匹配要求 `paper.kind` 与范围轮次一致；
App 里的轮次字段仍写「拓展」，`kindNote` 已在 manifest 里写明这个口径差）。

### 3.2 设备级验收

见 §5。

---

## 4. 产品侧改动

| 位置 | 改动 |
|---|---|
| `engine/WeekendCourses.kt` | 37 个单元全部带上 `content`（教学正文）；需板卡/凭据的单元另带 `prepared` / `preparedDone`。新增 `hasReadableContent(section)` 作为「缺正文不排」的唯一判定口径 |
| `engine/FoundationHorizon.kt` | `placeWeekendCourse` 里加缺正文闸门；`weekendPending()` 改成只看待排的**有正文**小节（否则全程投影会以为后面还有课而白跑） |
| `engine/GentlePlanner.kt` | 同一闸门加在近程逐日排课入口 |
| `engine/WeekendEnvironment.kt` | 环境就绪状态（板卡/工程、工具链、模型凭据）只能由用户确认改变，App 不推断 |
| `engine/StudyMaterials.kt`、`ui/TaskScreen.kt` | 材料里显示「教学正文」「当前可做」「环境状态」 |
| `ui/MeScreen.kt`、`ui/StudyViewModel.kt`、`data/Repository.kt` | 「我的」页新增「周末拓展课环境」录入与读写 |
| `app/build.gradle.kts` | 源码身份 **2.0.22 / versionCode 65**（未发布源码） |

### 4.1 修掉的一个真问题：`blockedReason` 是死代码

上一轮把"缺正文不排"写进了 `WeekendCourses.blockedReason`，但这个方法**全仓没有任何调用点**——
规则其实从未生效。设备测试 `unitsWithoutReadableContentAreNotScheduledButOnesWithContentAre`
当场抓到：31 个没正文的单元照样被排进计划。

本轮把判定收到 `hasReadableContent()` 一处，两个排课入口都走它；`blockedReason` 也改用同一口径，
不再出现两套规则。

### 4.2 2.0.22 / 65 的升版依据

本轮有 App 可见变更（37 段教学正文进 App、排课闸门、版本号），按 `VERSIONING.md` 的常驻规则
只递增第三位，versionCode 从已用最大值 64 递增到 65，不重置。`VERSIONING.md` 的「当前状态」已改为
2.0.22 / 65，并写明这是**未发布源码**；`README.md` 加了 `未发布源码：2.0.22 / versionCode 65` 标记。
**正式包身份仍是 2.0.21 / 64**，`dist/manifest.json` 与 `dist/YanXu.apk` 未动。

---

## 5. 设备验收（Android 13 / API 33 / `emulator-5782`，AVD `yanxu-center-final-20261022`）

流程照抄 2.0.21 发布轮的既定做法（脚本 `build/weekend-course-closure-20261023/run-device-acceptance.ps1`）：

1. 装**已发布的 2.0.21 正式包**（SHA-256 `649f7de9…`，`build/release-2.0.21-20261023/validation-2.0.21/installed-base.apk`）
   与它的测试包，跑 `Upgrade220SeedTest` 播种夹具（任务、完成态、成绩 88、书签、草稿、五题绑定、照片、PDF）；
2. 启动 2.0.21 让它自己写记录，`force-stop`；
3. **`adb install -r`（不带 `-d`）覆盖升级**到本轮候选包；
4. 核对：装机 `base.apk` 摘要 = `b254ae7b…`（与候选包逐字一致）、
   `firstInstallTime` 前后**相同**（`2026-10-22 10:37:54`）——**没有 uninstall、没有 pm clear**；
5. 启动候选包（迁移在 `initialize()` 里跑），装候选测试包；
6. 跑升级读回 + 全部设备套件。

**结果：19 套 / 50 例，失败 0。**

| 套件 | 用例 | 套件 | 用例 |
|---|---:|---|---:|
| WeekendCourseQuizClosureDeviceTest（本轮新增断言） | 5 | DailyUseRestoreRotationDeviceTest | 1 |
| WeekendEnvironmentDeviceTest（新增） | 4 | DailyUseTimerServiceDeviceTest | 3 |
| WeekendCoursesDeviceTest | 4 | DailyUseRestoreZipDeviceTest | 4 |
| WeekendCoursesUiDeviceTest | 1 | BookEntryDeviceTest | 2 |
| WeekendUpgradeDeviceTest | 2 | NavigationTest | 1 |
| Upgrade221VerifyTest（升级读回） | 1 | RestoreFailureUiDeviceTest | 2 |
| QuizRetryClosureTest | 9 | TaskQuizDeviceTest | 1 |
| QuizRetryUiDeviceTest（full / seed / read 三段） | 1+1+1 | ExamFocusDeviceTest | 3 |
| DailyUseCompletionDeviceTest | 4 | | |

### 5.1 覆盖升级读回

- from 2.0.21 / 64，SHA `649f7de9…` → to 2.0.22 候选 / 65，SHA `b254ae7b…`
- `installCommand`：`adb -s emulator-5782 install -r`（**没有 uninstall**）
- `firstInstallTimeBefore == firstInstallTimeAfter == 2026-10-22 10:37:54`
- `Upgrade221VerifyTest` 绿：升级前已完成任务与完成态、成绩 88、书签、草稿、五题绑定、
  照片可解码、PDF 1 页全部读回；周末六门课父节点补齐且**没动**既有记录。

> **一处需要说明的失败与定位**：把候选包装上设备后直接跑全部套件时，`Upgrade221VerifyTest` 报
> "升级前的已完成任务必须还在"。这不是数据丢失——那条用例读的是**真实 App 库**里
> `Upgrade220SeedTest` 播下的夹具，而本轮会话**没有**先跑播种（上一轮发布时播过，
> 库后来被清掉了）。按发布轮的既定流程补上"装 2.0.21 → 播种 → 覆盖升级"这一段之后，
> 同一条用例在同一个候选包上通过（见上）。**没有**为了让用例变绿而改断言。

### 5.2 本轮新增的设备级断言

- `WeekendCourseQuizClosureDeviceTest`（5 例）：绑自己卷 → 五题作答 100 分并读回 →
  缺卷如实记 `NO_PAPER` 且借不到别的卷（用目录里注定没有卷的合成身份 `weekend-mcu#99#0`，
  因为 37 个单元现在**都有卷**，"挑一个碰巧没卷的单元"会随题库补齐而失效）→
  篡改单元身份拿不到别单元的卷 → **排进计划的每个周末单元都绑上自己的五题卷，一条不缺**。
- `WeekendEnvironmentDeviceTest`（4 例）：什么都没确认 → 状态"未确认"、材料写明当前可做的部分、
  判据只算准备与五题；用户确认就绪 → 材料换成"已确认就绪"、判据才包含真实实操；
  状态存 `versions` 辅助表、重开库后不丢；**目录里每个单元都有正文**、排进来的每个单元都带教学正文。

### 5.3 包身份（候选，未发布）

| 项 | 值 |
|---|---|
| 版本 | 2.0.22 / versionCode 65（**未发布源码**） |
| SHA-256 | `b254ae7bd25e06ca9bc0cf886f3a1197f5834dafcb77716a55f5a78e0910d64b` |
| 字节数 | 20,561,240 |
| 装机 base.apk 摘要 | 与候选包逐字一致 |
| 来源提交 | `585c126`（`task/weekend-course-closure`）；当前 HEAD `d344f91` 只多了本交接文档，**release 输入指纹与出包时逐字相同** |
| release 输入指纹 | `c5ba8e22b764915c39937d5d5df6b83afa3df93951ab2100433f8e2a72fcf823`（214 个文件）；unit `25ccc27c2ef1404008390af440c64e3a3436a9069d0f44ec2bc055cb07cdcbe4`（97）；device `f2b9efe00c7014a4b451ba3bcdb68eb9904acebeae94bdba04457e259267b16d`（92） |
| 构建 | JDK 17.0.20.101-hotspot；`gradlew :app:assembleRelease :app:assembleReleaseAndroidTest -Pyanxu.buildRoot=F:\学习app\build\weekend-course-closure-20261023 -PyanxuTestBuildType=release` |

> **正式包身份没有切换**：`dist/manifest.json` 与 `dist/YanXu.apk` 仍是 2.0.21 / 64
> （SHA `649f7de9…`）。上表是**候选包**，不是正式包。
> 另注：release 打包**不是逐字节可复现**的——同一份源码两次打包字节数差 4 字节，
> 所以"设备验收过的包"必须以本表记录的 SHA 为准，不能拿另一次构建的 SHA 顶替。

---

## 6. 已知偏差与未验项

见同目录 `debt.md`。

---

## 7. 交接：接手第一步

1. `cd F:\学习app && git checkout task/weekend-course-closure`（若在别的机器）
2. `python drafts/task-quizzes/_weekend_render.py --check` —— 应看到 37 行 PASS、反例未被拒绝数 0
3. `python drafts/task-quizzes/_weekend_emit_kotlin.py --check` —— 应看到「不一致项=0」
4. 若要出下一个版本：源码已是 2.0.22 / 65，按 `GIT_WORKFLOW.md` 分批提交 → 构建 → 同包验收 →
   更新 `dist/manifest.json` 与 `VERSIONING.md` / `README.md`。**本轮没有切换正式包身份。**
