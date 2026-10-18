# 研序 1.7.8 · 全程基础计划

日期：2026-10-18。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同字节副本），versionCode 17，16,955,098 字节，release。清单无 `android:debuggable`。v2、v3 签名；v1 校验为 false。别名 `androiddebugkey`。证书 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 1.6.0 相同，可覆盖安装。

SHA-256：`c28089041ce4888d82c2bb9ced0219e036f85d4b0c2398bd96f270f9d42fa4f7`。

材料范围见 [requirements/foundation-scope-1.7.8.md](requirements/foundation-scope-1.7.8.md)。逐项状态见 [requirements/remediation-1.7.8.md](requirements/remediation-1.7.8.md)。1.7.7 及更早的段落保持当时的结论。打包成功不表示全程页已经在设备上点过，也不表示 D04、D13–D19 或 C06、C13、C14、C18、C22 已完成。

## 已执行

| 检查 | 结果 |
|---|---|
| `testDebugUnitTest` | **183 通过，0 失败，0 跳过**。20 个 XML，时间 2026-10-18T11:02:02。含 `FoundationHorizonTest` 20 项。之后的正式构建里该任务为 UP-TO-DATE；版本号改动不进入这些测试类 |
| `lintDebug` | **0 error，21 warning**。与正式包同一次构建 |
| `assembleRelease` / `aapt` / `apksigner` | 1.7.8（17）；证书与别名如上。`aapt` 读的是 `E:\yanxu-build\1219722549\app\outputs\apk\release\app-release.apk`。`dist` 两份与构建产物 SHA-256 相同 |
| 空进度全程投影 | T=2027-07-07，388 条任务（基础 171、二轮 111、二轮巩固 106）。条件写在材料说明里 |

这是 JVM 单测和正式包校验。本轮没有跑模拟器，也没有称为真机。用户已有的真机覆盖不记成这次实测。

## 未执行（不得视为通过）

- 计划页「全程」的点击、筛选、展开远周、导出后再读回。
- `planFoundation` 失败时的 Room 回滚没有单独用数据库用例观察。
- `distApk` 与 `tools/package_validation.py`。没有补 upgrade、reboot、visual 日志。
- 设备全量、横屏 1.3 倍字号、进程强杀、真输入法、准时闹钟、手势、帧时间。
- 定制五题的题目事实。本轮没有改 `task_quizzes.json`。
- `previewPlan` 仍会拒绝 id 中的 `#`。全程任务的完整读回是进度 ZIP 和进度 JSON 里的 `planTemplate`。

---

# 研序 1.7.7 · D01–D19 与任务五题绑定

日期：2026-10-18。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同字节副本），versionCode 16，16,889,564 字节，release。清单无 `android:debuggable`。v2、v3 签名；v1 校验为 false。别名 `androiddebugkey`。证书 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 1.6.0 相同，可覆盖安装。

SHA-256：`7443176536b4b41389e040845ba3f45f0b919de20a76b6e4d32122c69d61a049`。

逐项状态见 [requirements/remediation-1.7.7.md](requirements/remediation-1.7.7.md)。1.7.6 及更早的段落保持当时的结论。打包成功不表示 D01–D19 与 C 项全部修完。

## 已执行

| 检查 | 结果 |
|---|---|
| `testDebugUnitTest` | **163 通过，0 失败，0 跳过**。19 个 XML，时间 2026-10-18T09:37:12。含 `Remediation177RulesTest` 10 项。此后只改了版本号和手机管控测试的触摸时长 |
| 设备全量（emulator-5554，yanxu-test，Android 13 API 33） | **84 项：1 失败、6 跳过、77 通过**，278.267 秒，XML `2026-10-18T09:45:17`。唯一失败是 `PhoneGuardDeviceTest.physicalTouchesInterceptAndThreeTimedExitRounds`：`Exit confirmation did not open`。该 XML 已被后来的单独重跑覆盖 |
| 手机管控单独重跑（修正触摸前） | 1 失败。确认框第一次能打开，失败在「继续专注」后再开时立刻断言，没有等待。36.357 秒，XML `2026-10-18T09:50:45` |
| 手机管控单独重跑（触摸按下 80ms，重置确认改为等待） | **1 通过，0 失败**，31.558 秒，XML `2026-10-18T09:54:49`。按钮文案仍是「等待 3 秒」。这次改动只在 androidTest，不在正式包里 |
| `lintDebug` | **0 error，21 warning**。与正式包同一次构建 |
| `assembleRelease` / `aapt` / `apksigner` / `keytool` | 1.7.7（16）；证书与别名如上。`aapt` 读的是 `E:\yanxu-build\1219722549\app\outputs\apk\release\app-release.apk`。中文 dist 路径打不开 |
| `dist` | APK、别名、两个 `.sha256`、`manifest.json` 的字节和 SHA-256 一致 |

这是模拟器 instrumentation。用户已有的真机覆盖不记成这次实测。设备测试会清这个 AVD 上的应用库，不是用户手机。

全量里通过、并且和本轮修复直接相关的有：`Deep177DeviceTest` 8 项（缺损副本、旧内部安全副本、五组课表与手改提示、选项重排、错题再错不重复、已完成分钟挡住静默导入、撤销不看无关日后、同一任务五题重做），书签再保存，导航（竖屏能看到「把今天，学扎实。」），导入预览与撤销，ZIP 往返，小测重做，课表加载。

## 未执行（不得视为通过）

- `distApk` 与 `tools/package_validation.py`。缺 1.7.7 的 upgrade、reboot、visual 通过日志，没有编造。
- 升级与重启两阶段用例：6 项按设计跳过。XML 被覆盖前能点名的是 `RebootTimer` 的 seed 与 verify。另外 4 项是既有的升级分阶段用例。
- 横屏且 1.3 倍字号的真实边界测量。竖屏默认字号下导航用例能看到口号，不能代替 D17。
- 笔记补充的返回再进、考试对话框的 Activity 重建、复盘点编辑的来回、休息日取消后的保存、任务编辑选 10 天后的额度，都没有按按钮重放。
- 真输入法、进程强杀、通知是否准时送达、双指手势、帧时间。
- 定制五题的题目事实。本轮没有改 `task_quizzes.json`，也没有用户题稿可装入。
- OPPO 真机与 Android 16：本轮未测。
- 全量 84 项没有在「手机管控测试触摸修正」之后再跑一遍。那次修正不进正式包。

---

# 研序 1.7.6 · 舒适度与覆盖缺口整改

日期：2026-10-18。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同字节副本），versionCode 15，16,856,794 字节，release 签名（证书 `aeed2376…`，与 1.6.0 相同，可覆盖安装）。清单无 `android:debuggable`。v2、v3 签名。

SHA-256：`7b1d3a08e103d349dc5551cdebd5b24ca28c9425560e4bc3bbdbd90ee886b94a`。

逐项状态见 [requirements/remediation-1.7.6.md](requirements/remediation-1.7.6.md)。下面只记本轮执行结果。1.7.5 及更早的段落保持当时的结论。

## 已执行

| 检查 | 结果 |
|---|---|
| `testDebugUnitTest` | **153 通过，0 失败，0 跳过**。XML 时间 2026-10-18 15:59。含 `Remediation176RulesTest` 10 项。16:03 正式包编译前又改了手机管控主题收集和书签测试点击，单测没有在那之后再跑 |
| 设备全量（emulator-5554，yanxu-test，Android 13 API 33） | **76 项：5 失败、6 跳过**，226.026 秒，XML `2026-10-18T07:51:30Z`。XML 已被后续运行覆盖 |
| 过滤复测 | 7 项中 2 项仍失败（书签再保存、手机管控）。导航、纸书完成推进、小测草稿、纸书计时、五题关闭返回通过。XML `2026-10-18T07:57:20Z`，后被覆盖 |
| 与正式包同一次构建的 3 项 | **3 通过，0 失败**，57.071 秒，XML `2026-10-18T08:03:47Z`。书签同一小节再保存不跳节；完成对话框推进下一节；手机管控三轮退出 |
| `lintDebug` | **0 error，21 warning**。报告时间 16:03:48 |
| `assembleRelease` / `aapt` / `apksigner` | 1.7.6（15）；证书与 `baseline-1.6.0.apk` 相同 |
| `dist` | APK、别名、两个 `.sha256`、`manifest.json` 的字节和 SHA-256 一致 |

这是模拟器 instrumentation。用户已有的真机覆盖不记成这次实测。

## 未执行（不得视为通过）

- `distApk` 与 `tools/package_validation.py`。缺 1.7.6 的 upgrade、reboot、visual 通过日志，没有编造。
- 升级与重启两阶段用例：6 项按设计跳过。
- 安全副本再恢复、课表校正后重开再应用、导入撤销后日结、额度变化、保存失败重试、笔记立即返回、复盘强杀、大字号与真横屏、键盘遮挡、通知权限三种返回。
- 最终包没有重跑完整 76 项。
- OPPO 真机与 Android 16：本轮未测。
- 没有帧时间数据，不写性能已优化。

---

# 研序1.7.5 · 1.7.4 使用与操作测评修复

日期：2026-10-18。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同文件副本），versionCode 14，16,807,645 字节，release 签名（与 1.7.0 同一证书，可覆盖安装）。

SHA256：`343f58807f1e8cb93b892f1f202760cdbecef03e54d162a833210d34a69dfccf`。

逐项对照见 [requirements/remediation-1.7.5.md](requirements/remediation-1.7.5.md)。

## 已执行

| 检查 | 结果 |
|---|---|
| `testDebugUnitTest` | **98 项通过，0 失败** |
| `connectedDebugAndroidTest`（yanxu-test AVD，Android 13 API33） | **81 项：75 通过、0 失败、6 跳过** |
| 设备验证的修复 | 删除续学归还欠账、恢复上限持久、PDF 按钮目标、整行勾选、英语分册不串 |
| `assembleRelease` / `aapt2` / `apksigner` | 通过；1.7.5（14）；证书 `aeed2376…` |
| `dist` 一致性 | APK、别名、`.sha256`、`manifest.json` 一致 |

## 未执行（不得视为通过）

- 横屏 1.3 倍字号（缺口2）、H01 来源返回、PDF 双指缩放与位置记忆的设备断言。
- “当前附件缺失后恢复”“WorkManager 实际队列”的设备测试。
- lint 未重跑；OPPO 真机与 Android 16 未由本轮独立复跑。

---
# 研序1.7.4 · 1.7.2 全面测评 F01–F13

日期：2026-10-18。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同文件副本），versionCode 13，16,807,639 字节，release 签名（与 1.7.0 同一证书，可覆盖安装）。

SHA256：`66b5a321bb1606d7bc05ad837d62980a8df2af7d5be4f948dfcdc7a3daffb446`。

逐项对照见 [requirements/remediation-1.7.4.md](requirements/remediation-1.7.4.md)。

## 已执行

| 检查 | 结果 |
|---|---|
| `testDebugUnitTest` | **93 项通过，0 失败** |
| `connectedDebugAndroidTest`（yanxu-test AVD，Android 13 API33） | **80 项：74 通过、0 失败、6 跳过**（升级/重启分阶段测试按设计跳过） |
| 排程不变量 | 满课日任务起点互异、相邻间隔≥15 分钟、14 天无重叠、休息日不排、每日不超预算 |
| 小测扫描 | 150 个知识点 × 20 种子 = 15,000 题，题数/选项合法，通用建议题 0 |
| 纸书入口 | 真实“确认并完成”后 `sectionIndex` 0→1，次日继续排 1.2 |
| 恢复节奏 | 7 项欠账选 2 项：今日 2 项、队列剩 5 项、原任务与日期不变 |
| `assembleRelease` | 通过 |
| `aapt2` / `apksigner` | 1.7.4（13）；证书 `aeed2376…` |
| `dist` 一致性 | APK、别名、两个 `.sha256`、`manifest.json` 哈希一致 |

## 未执行（不得视为通过）

- F12 大字号/横屏、F13 PDF 缩放的设备验证：未做。
- OPPO 真机、Android 16 运行时：未测试。
- 升级与重启两阶段测试：跳过。
- lint：未重跑。
- 真实 36 条课表规则的逐条重放：用等价场景覆盖，未逐条重放。

---

# 研序1.7.3 · 1.7.2 验收审查 8 类问题修复

日期：2026-10-18。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同文件副本），versionCode 12，16,791,257 字节，release 签名（与 1.7.0 同一证书，可覆盖安装）。

SHA256：`e2a7918ab8723572d94a348546b07277959b636cd9f6bfc5c4e619597912da84`。

逐项修复见 [requirements/remediation-1.7.3.md](requirements/remediation-1.7.3.md)。

## 已执行

| 检查 | 结果 |
|---|---|
| `testDebugUnitTest` | **87 项通过，0 失败**（新增 `Acceptance172RegressionTest`：知识题回退、数学正确性、参数合法性、掌握状态、纸书推进、完整时段、错题身份） |
| `connectedDebugAndroidTest`（yanxu-test AVD，Android 13 API33） | **78 项：72 通过、0 失败、6 跳过**（升级/重启分阶段测试按设计跳过） |
| 设备覆盖流程 | 引导→今日→计时；五题小测作答与恢复；ZIP 导出→预览→恢复；30 分钟拆两块；英语时段锚点 |
| `assembleRelease` | 通过 |
| `aapt2` | `versionCode='12' versionName='1.7.3'` |
| `apksigner` | 证书 `aeed2376…`，与历史版本相同 |
| `dist` 一致性 | APK、别名、两个 `.sha256`、`manifest.json` 哈希一致 |

## 未执行（不得视为通过）

- OPPO 真机、Android 16 运行时：未测试。
- 升级（Upgrade170/UpgradeContinuity）与重启（RebootTimer）分阶段测试：本轮跳过，需要两阶段脚本。
- lint：未重跑，沿用 1.7.0 的 0 error / 33 warning。
- 英语第二语篇之外的真实真题录入：未做（内容工作）。

---

# 研序1.7.2 · 1.7.1 审查 12 项修复

日期：2026-10-18。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同文件副本），versionCode 11，16,774,880 字节，release 签名（与 1.7.0 同一证书，可覆盖安装）。

SHA256：`151fc9fbbde5ffba3cb55a777c9bbffb8ce68f2ba624f40ca617788b13b05f80`。

逐项修复见 [requirements/remediation-1.7.2.md](requirements/remediation-1.7.2.md)。

## 已执行

| 检查 | 结果 |
|---|---|
| `testDebugUnitTest` | **77 项通过，0 失败**（1.7.1 的 65 项 + 新增 `LongBlockRegressionTest` 12 项） |
| 新增回归 | 长任务恢复校验、时长规则、到期复习优先、完整时段、既有任务计数、碎片预算提示、纸书小节游标、90 分钟工作量分配、掌握证据、英语语篇轮换、错题快照、应用题覆盖 |
| `assembleRelease` | 通过 |
| `aapt2 dump badging` | `versionCode='11' versionName='1.7.2'` |
| `apksigner verify --print-certs` | 证书 SHA-256 `aeed2376…`，与 1.7.0/1.7.1 相同 |
| `dist` 一致性 | APK、`YanXu-debug.apk`、两个 `.sha256`、`manifest.json` 哈希一致 |

## 未执行（不得视为通过）

- 设备集成测试、视觉测试、升级/重启两阶段测试：**本轮未运行**，`dist/manifest.json` 标明 `androidRerunForThisBuild=false`。
- lint：**未重跑**，沿用 1.7.0 的 0 error / 33 warning（`lint.rerunForThisBuild=false`）。
- ZIP 完整往返（导出→预览→恢复）：未在设备上执行；恢复校验函数已被单测覆盖。
- OPPO 真机通知、Android 16 运行时：仍未测试。
- 小测错题的重做 UI、首页"切换到 180 分钟"卡片：只做代码与静态核对，未在模拟器上点过。

---

# 研序1.7.1 · 块长策略改动记录

日期：2026-10-17。产物 `dist/YanXu.apk`（`YanXu-debug.apk` 为同文件副本），versionCode 10，16,758,161 字节，release 签名（与 1.7.0 同一证书，可覆盖安装）。

SHA256：`2a04acb7c963ae713038022dd274121b93e3e27e3c0ab119c75db2af3f05a715`。

## 改了什么

| 项 | 改动 | 位置 |
|---|---|---|
| 块长策略 | 新增 `BlockPolicy`：数学 90、408 60、英语/C++ 45、政治/复习 30，单任务上限 120 | `app/src/main/java/cn/yanxu/study/engine/BlockPolicy.kt` |
| 分配逻辑 | 由"第一个科目最多 60 分钟 + 剩余均分"改为按科目目标块长分配；同一科目一天最多两块；预算 ≥90 时优先数学并给后续科目留 45 分钟 | `GentlePlanner.kt` |
| 单块轮换 | 预算 <90 分钟时不强制数学优先，仍按天轮换（避免 30–89 分钟的日子天天数学） | `GentlePlanner.kt` |
| 引导默认 | 起步默认 25 → 180 分钟，文案改为"数学 90 + 408 60 + 英语 30" | `Onboarding.kt` |
| 升级迁移 | 旧默认组合（25 / +2 / 180）首次启动自动升到 180 / 600 并重排；手动改过的不动 | `data/Repository.kt` |
| 规则版本 | `RULE_VERSION` 5 → 6，强制重建旧预排 | `Planner.kt` |
| 版本号 | 1.7.0(9) → 1.7.1(10) | `app/build.gradle.kts` |

## 验证

- `testDebugUnitTest`：**65 项通过，0 失败**（原 64 项 + 新增 `fullBudgetGivesOneLongBlockPerSubject`）。
- 新增断言：180 分钟预算下数学至少 60 分钟、总数不超预算、每块 ≥15 分钟、同一科目 ≤2 块、一天 ≥2 科。
- `assembleRelease` 通过；`aapt2` 确认 versionCode 10 / versionName 1.7.1；`apksigner` 证书 SHA-256 与 1.7.0 相同。
- `dist/`：APK、`YanXu-debug.apk` 别名、两个 `.sha256` 与 `manifest.json` 已同步为同一文件（哈希一致）。

## 未发版的数据修正（不影响已装 APK）

`curriculum.json` 的 12 周参考表有覆盖度缺陷：生成器用 `min(seq, len-1)` 线性取节点，列表用完后一直取最后一个——英语从第 4 周起固定 `english-143`，408 从第 9 周第 6 天起固定 `cs-128`，数学从第 10 周第 3 天起固定 `math-066`，最后两周的"计划"其实只有 3 个不同节点。

已用 `tools/fix_week_coverage.py` 在 84 天区间上均匀铺开，重排 389 个任务；校验：12 周 / 84 天 / 420 个任务 / 每周 13 个不同节点，`tools/verify_curriculum.py` PASS。

**这张表 App 不读取**（代码里没有任何 `weeks` 引用，"学习路线"页渲染的是数据库里的真实任务），所以这次的 1.7.1 APK 不受影响，也没有为它单独出包；下次构建会带上。

---

## 未执行

- 仪器测试、真实设备（OPPO / Android 16）运行、lint、`tools/package_validation.py` 正式打包——后者需要 1.7.1 的设备与 lint 产物目录，本轮没有生成；`manifest.json` 中 `tests.androidRerunForThisBuild=false` 标明了这一点。

---

# 研序1.7.0 验证报告

日期：2026-10-17。最终产物`dist/YanXu.apk`，versionCode 9，16,758,161字节，关闭调试的自用Release。旧链接`dist/YanXu-debug.apk`与它字节相同。

SHA256：`f4262d9fdf80da917fa873066544135e982cb6773ba6bafe34a52f0e9b6a46bf`。

## 已执行

| 检查 | 结果 |
|---|---|
| `:app:testDebugUnitTest` | 64项通过，包含9项新增引擎/题库/版本定位/跨启动时钟测试 |
| 对实际Release运行Android回归 | 65项通过；原46项及19项新增第二轮问题回归 |
| `Visual170DeviceTest` | 1项通过：首页、材料指令、实际题号确认弹窗、原生PDF与翻页；保存并人工查看截图 |
| 原1.6.0 APK→1.7.0 Release覆盖安装 | 两阶段各1项通过；目标、已完成任务、附件、笔记、计时、测验、书签和手动任务保留 |
| 实际重启yanxu-test模拟器 | 两阶段各1项通过；旧计时停止、上次落盘时长不变、不计关机间隔 |
| `:app:lintDebug` | 0错误、33警告；完整日志保留 |
| `apksigner verify --verbose --print-certs` | v2/v3签名有效，与1.6.0同一证书 |
| `zipalign -c -P 16 -v 4` | 对齐通过 |
| 交付完整性 | 最终APK与设备中实际验证APK的SHA256一致；主文件、兼容副本、校验文件和manifest统一生成 |

运行环境为专用yanxu-test模拟器、Android13/API33。回归直接对签名后的Release APK运行，不以Debug APK结果冒充Release验证。Java单元测试使用Debug编译变体。

## 重点覆盖

- 全部完成确认日后再次打开，未激活未来预览不进入欠账；旧数据兜底不误把后续预览激活。
- 延期原任务补附件不复活；短尾积压不膨胀，至少15分钟块包含小测；碎片时间不复制同一未完成续学，后段不抢在前段之前安排。
- 通知失败后补发，成功后去重，切换自动顺延模式不重复催同一任务。
- 完成纸书任务必须确认实际位置及题号；使用第4题等真实书签，不把计划题量当成实际完成量。
- 复习前置薄弱时优先安排可执行前置；最新文章游标能传到已有词汇节点。
- 已勾步骤与答题草稿进入首段续学；全选A的位掩码为1，确实构成学习痕迹。
- 未来任务只向原日期之后顺延；错误偏好类型恢复前拒绝，原设置不被破坏。
- 30分钟预算容纳高数和另一科；数学白天、英语晚上等锚点在小步模式生效，继续避开课表与休息。
- 150个节点各有应用题、具体易错点；英语自编短文检测细节/推断/态度/语境；14个C++节点各有相应示例。
- 计网PDF实际可被PdfRenderer打开，59个资料点页码范围均未越界；UI可显示原页并翻页。
- 同次开机单调计时、跨午夜切片及跨开机身份核对；更大新uptime仍不能和旧boot混算。

## 证据

全部日志在`dist/validation/1.7.0/`：`build.txt`、`device-tests.txt`、`device-tests-Visual170DeviceTest.txt`、`upgrade-seed.txt`、`upgrade-verify.txt`、`reboot-seed.txt`、`reboot-verify.txt`、7份JUnit XML、`lint.txt`、`signature.txt`、`alignment.txt`及实际安装包指纹。

实际截图：[首页](dist/screenshots/1.7.0/home.png)、[材料](dist/screenshots/1.7.0/book.png)、[完成书签](dist/screenshots/1.7.0/completion.png)、[原PDF](dist/screenshots/1.7.0/pdf.png)。

首次回归发现普通旧任务转续学仍只给小测约1分钟，已修复后重跑。另一次文案UI测试因复用已读历史而耗尽100句，现隔离并恢复测试历史；不重置真实用户的已读记录。新增截图测试修正了懒列表滚动与页码假设，并等待真实绘制帧后截图。原始失败日志保留，未伪装成全程一次通过。

## 边界

- 未测试OPPO真机后台、Android16运行时及真实连续隔夜调度；系统WorkManager不保证准点通知。
- 实际重启验证发生在模拟器；新uptime大于旧anchor的跨boot分支另由确定性单元测试覆盖。
- 目录核对不等于官方大纲核验；纸书全文未提供，未伪造张宇/黄皮书页码，也未把未来年度大纲标为已核。
- 英语阅读补测为自编，不冒称黄皮书原题；应用题为基础检测，未声称覆盖全部真题难度或具备自动数学批改能力。
- 1.7.0沿用私人原安装证书支持覆盖，密钥保存到工作区外；换构建电脑仍须安全保留密钥，换手机须迁移外部ZIP备份。

两份审查逐条处理见`requirements/remediation-1.7.0.md`。1.6.0报告已保存在`dist/validation/1.6.0/test-report.md`，旧审查及原始探针仍保留。

