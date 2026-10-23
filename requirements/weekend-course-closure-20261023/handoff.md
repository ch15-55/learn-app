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
| JVM 单测 | `gradlew :app:testDebugUnitTest` | **96 个测试类 / 727 例 / 失败 0 / 错误 0 / 跳过 0**（上一轮 725 例，本轮 +2） |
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

## 5. 设备验收（待填：见文末「设备验收结果」）

设备：Android 13 模拟器 `emulator-5782`（AVD `yanxu-center-final-20261022`），
release 变体候选包 + release 变体测试包，**覆盖安装**，没有卸载、没有清库。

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
