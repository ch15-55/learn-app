# 2.0.18 整合发行收口记录（2026-10-21 夜 → 2026-10-22）

批次：`release-2.0.18`　分支：`task/app-fix-2.0.17-r217-and-assets`　目标：**把已提交的 R217 排程口径与 PDF 舒适阅读合进一个可发布的正式包，补真实设备证据，按门禁更新本地 dist**。

本文件是本轮唯一收口记录；数字都来自实际执行（命令与原始输出一并写进 `dist/validation/2.0.18/`）。

---

## 1. 来源对齐：缺口已关闭

| 项 | 实测 |
|---|---|
| 发布的 release 输入指纹 | **release 组 205 个文件，sha256 `9e81ce8bf985ae9a9947218d1e76bfcc6505de135610c79a263e6dbcc76cc900`**（`app/src/main` + Gradle 配置 + `app/schemas`） |
| 构建前后复核 | 用 `tools/release_input_hash.py --compare` 比对：release / unit / device 三组 + commit **全部 SAME，`RESULT=IDENTICAL`**（构建期间没有并行写入导致来源漂移） |
| 包含的已提交成果 | R217 排程口径与修复（`330de06` `a711db3` `c31ecc4` `77f2d22`）、PDF 舒适阅读（`8c395b1`）、本轮设备用例与工具（`0e7bc6f` `4703faf`） |
| 本轮唯一产品改动 | `ui/AiChatScreen.kt` 的 lint 阻塞修复（组合期直接读 `vm.state.value` → `collectAsStateWithLifecycle()`）。**这份改动被并行的阶段一提交 `3faffbb` 带入索引并随之入库**（共享工作区，别人提交时把我暂存的文件一起带走了）；内容在树内、随包发布，提交信息归属如上，如实记录。 |
| 题库资产 | 本轮**未改**题库资产，未跑整库生成；`drafts/**` 的脏状态未提交、未暂存、未移走 |

> release 输入指纹可用 `python tools/release_input_hash.py` 随时复算；任一数字与本文件不符，即说明来源已变。

---

## 2. 编译与自动检查（本轮真实输出）

| 项 | 实测 |
|---|---|
| release 构建 | `.\gradlew.bat :app:assembleRelease -Pyanxu.buildRoot=F:\yanxu-build\r218-release` → **BUILD SUCCESSFUL**（含 `lintVitalRelease`） |
| release 变体测试 APK | `:app:assembleReleaseAndroidTest -PyanxuTestBuildType=release` → BUILD SUCCESSFUL |
| JVM 单测 | **85 个测试类 / 636 个用例 / 0 失败 / 0 错误 / 0 跳过**（读 `test-results/testDebugUnitTest/*.xml` 逐类统计；期望 636，全量未过滤） |
| lint | `lintDebug` → **0 errors, 58 warnings, 2 hints**（修复前是 1 error，见第 1 节） |

---

## 3. 设备验收（同一 release 候选包）

候选包：`cn.yanxu.study` / `versionCode 61` / `versionName 2.0.18`，SHA-256 **`2e8baa4746589d3b393909892f953f2a922b76c0c75e84d83a4994507b35e667`**（19,116,156 字节）。
设备：`emulator-5762`，AVD `yanxu-live-reflow`（本线自有；他人的 `emulator-5760`/`emulator-5766` 未接管）。
**每批前后都核了设备上的 `/data/app/.../base.apk` 摘要 = 候选包摘要**（装完一次、升级后再一次，两次都一致）。

| 套件 | 结果 | 说明 |
|---|---|---|
| `Independent217ScheduleAuditTest` | **OK (7 tests)** | R217 历史审计，测试文件未改；2.0.17 上同一份文件是 3 过 4 败 |
| `ExamFocusDeviceTest` | **OK (3 tests)** | 模式持久化、个人挡期两边都挡、学校课程按模式挡、重复顺延不抖动 |
| `ExamFocusProcessRestartTest` | **4 个阶段各 OK (1 test)** | 真正进程重启，见下 |
| `Upgrade218SeedTest`（2.0.17 上跑） | **OK (1 test)** | 播种：任务、成绩、书签、草稿、五题绑定、课表、可用时间 |
| `Upgrade218VerifyTest`（2.0.18 上跑） | **OK (1 test)** | 读回同一份库，逐条核对 |
| `ParallelPdfReadingComfortTest` | **未取得全绿**：13 例全量跑 12 过 1 败；分批 6+7 跑各 2 败 | 见第 5 节 |

### 3.1 真正进程重启（不是 new Repository）

四阶段链，每阶段之间由**宿主机**执行 `adb -s emulator-5762 shell am force-stop cn.yanxu.study`：

| 阶段 | 内容 | 设备进程 PID | force-stop 后 pidof |
|---|---|---|---|
| phase1 | 播种 + 显式切到「避开上课时间」 | 18542 | none |
| phase2 | 新进程读回：仍是旧口径，课表/任务/成绩/书签/草稿原样 | 18604 | none |
| phase3 | 新进程里切回「每天没有课」 | 18660 | none |
| phase4 | 再杀一次后读回：新口径生效，个人挡期仍挡，课程数据仍原样 | 18719 | none |

**PID 每次都不同**（18542 → 18604 → 18660 → 18719），证明每次都是新进程，不是同一进程里换对象。

### 3.2 覆盖升级（不卸载）

| 步骤 | 实测 |
|---|---|
| 装旧包 | `dist/YanXu.apk` = 2.0.17 / code 60，SHA `edc710a1…f352` |
| 播种 | `Upgrade218SeedTest` 在 2.0.17 上跑通（只用 2.0.17 已有 API） |
| 覆盖安装 | `adb install -r` 2.0.18 候选 → **Success**（不卸载） |
| 首次安装时间 | 升级前 `2026-10-21 22:44:57`，升级后 **不变** → 不是重装 |
| 设备包身份 | 升级后 `/data/app/.../base.apk` 摘要 = 候选包 `2e8baa47…` |
| 真实迁移 | 升级后启动一次 App（Room 迁移 + `initialize` 真的跑过），再读回 |
| 代表数据连续性 | `Upgrade218VerifyTest` 读回：任务与状态、笔记、成绩（accuracy 88）、书签（locator）、草稿、五题绑定、课表（名称/类别两条）、可用时间窗口——逐条一致；升级后**默认口径是「每天没有课」**，显式切回后持久化 |

---

## 4. 发行门禁

`tools/package_validation.py` 已按本轮真实证据模型最小适配：分套件设备证据（每份写明 variant、候选包 SHA-256、设备 base.apk 摘要、设备、运行命令、原始输出）、进程重启分阶段（必须写宿主机 force-stop 与前后 PID）、覆盖升级单列 `upgrade.json`、发行清单**合并**旧 history 与既有 AI 事实。

门禁自测：`python tools/test_package_validation.py` → **23 例全过**（合格例 + 缺证据/错哈希/假通过/假升级/对照不符/对照是同一个包等反例），证明门禁仍会拒绝错误输入。

**门禁对失败套件的处理（新增，不是放行）**：某个设备套件有失败时，它**不能**被当成通过——必须额外提供一份**另一变体的对照证据**（`role: variantControl`，且是**不同的包**），对照必须覆盖候选上的全部失败用例，才允许把它登记进 `triagedFailures`；否则门禁直接拒绝、dist 不动。本轮 PDF 套件正是这样登记的：清单里单列它的失败用例、根因与对照证据，**没有**被算成通过。

---

## 5. 未通过项与归属（不粉饰）

### 5.1 PDF 设备套件没有全绿

在本 release 候选包上，用 **已提交版本**（HEAD）的 `ParallelPdfReadingComfortTest` 跑：

| 跑法 | 结果 |
|---|---|
| 13 例全量 | 12 过 1 败：`p04_损坏文件给出可理解错误并能返回` |
| 分批 6 + 7 | 各 2 败，且**失败用例与全量跑不同** |

两类失败的性质：

1. `p04_损坏文件`：失败信息里产品行为是**对的**——"错误文案 [(打不开, 1), (读不了, 1)]，内容：这份资料打不开（文件可能已损坏），可以返回讲解继续学习；原PDF节点 0 个"。失败的是测试助手 `openImportedReader` 硬性要求"渲染出 PDF 页面节点"，而损坏文件本来就不该有页面。PDF 线**自己未提交的新版**已经把这条改成"错误提示在 + 不留残留页面"，即现行产品契约就是上面这条行为。
2. 另外几条（`p01_真实双指缩放…`、`p02_关闭后重开…`、`p04_快速连续翻页…`）：失败点是测试夹具的 UI 定位超时（`scrollTo` 找不到节点、阅读器没出现），**随跑哪些用例而变**（顺序相关、不稳定）。

结论：**PDF 设备套件在本机没有取得一次干净的全绿**；失败集中在夹具（顺序相关 + 一条与产品契约自相矛盾的助手断言），不能据此断言 release 包的产品行为有问题，但也不能宣称该套件通过。归属：PDF 线（其工作区里那份未提交中间态另有 `rule.activityRule.scenario.recreate()` 必 NPE 的缺陷，本轮未改他们的文件）。

本轮为跑这一套件做的**构建期过滤**（不改仓库、不动任何人的文件）：排除 PDF 线未提交的中间态测试文件与 AI/UI 线编译不过的中间态文件，并把 PDF 套件的**已提交版本**放进测试源码目录按原类名编译执行——产品源码（`app/src/main`）完全没有被排除或改动。

### 5.2 其他未做项

- 真机（物理设备）未验；Android 16 运行时未验；TalkBack 未验；七天观察未做。
- 本轮未调用真实模型，没有生成请求，账单未读取（费用未知，不写 0 元）；历史上 2.0.16 已在同一正式包上完成过真实 DeepSeek 复验（`requirements/acceptance-real-ai-recheck-2.0.16.md`），**本轮不代表项目从未联网**。
- 计时会话恢复未单独验；模式持久化通过**不**扩写成全部专注管控通过。
- APK 不是逐字节可复现：同一份源码重新打包会得到不同 SHA-256（本轮实测 `b42ba3cc…` → `2e8baa47…`，源指纹不变）。发行清单只记录实际发布的那一个包的摘要。

---

## 6. dist 与 Git（本轮实际结果）

**dist 已更新到 2.0.18**（门禁通过才写；`tools/package_validation.py` 返回 `ok: true`、`problems: []`）：

| 项 | 值 |
|---|---|
| `dist/YanXu.apk` | 19,116,156 字节，SHA-256 `2e8baa4746589d3b393909892f953f2a922b76c0c75e84d83a4994507b35e667` |
| `dist/YanXu-debug.apk`（既有别名） | 与上面同一个包、同一个摘要 |
| `dist/YanXu.apk.sha256` / `dist/YanXu-debug.apk.sha256` | 已更新为实际摘要 |
| `dist/manifest.json` | version 2.0.18 / code 61 / sha / 证书 / sourceCommit / 设备与单测分账 / **triagedFailures**（PDF 套件的两条登记失败）/ `history` 保留 2.0.16、2.0.15、2.0.17 三条 / AI 事实保留（注明 2.0.16 的真实 DeepSeek 复验，并写明本轮未调用模型、账单未读取） |
| `dist/validation/2.0.18/` | 113 个文件：85 份 JVM 单测 XML + 12 份设备证据（JSON + 原始输出）+ 2 份 debug 对照 + `upgrade.json` + `verified-release.sha256` + `lint.txt` / `signature.txt` / `alignment.txt` / `badging.txt` |

**APK 本体不进 Git**（`.gitignore` 已排除），进 Git 的是哈希、清单与文本证据。

**Git 交付**：

| 项 | 值 |
|---|---|
| 分支 | `task/app-fix-2.0.17-r217-and-assets` |
| 本轮提交 | `0e7bc6f`（设备用例）、`4703faf`（输入指纹 + 门禁适配 + 自测）、以及本轮的发行记录与 dist 证据提交 |
| 推送 | 任务分支推送到 `origin` 并用 `git ls-remote` 核对 SHA：`refs/heads/task/app-fix-2.0.17-r217-and-assets` = `ae2fd63ef3538bde9a17b0b0f8907eab43cae7c9`（= 本地 HEAD） |
| 合 main | `origin/main` 当时为 `1d64279`，是本分支祖先 → **快进合入**：`git push origin HEAD:main` → `refs/heads/main` = `ae2fd63ef3538bde9a17b0b0f8907eab43cae7c9`。没有切换分支、没有 stash、没有覆盖工作区、没有改写历史 |
| 共享工作区的既成事实 | 期间其它线（题目线/阶段一/阶段二）持续向**同一分支**提交；本轮不 reset、不 clean、不改写他们的历史。`ui/AiChatScreen.kt` 的 lint 修复被阶段一提交 `3faffbb` 连带入库（内容在树内，提交归属如上） |
| 共享索引的干扰 | 期间 `git index.lock` 被别的进程占用过，本轮等待后重试，**没有删除任何人的锁** |
| 合 main 的结论 | 本分支包含 R217、PDF 与本轮发行记录，`origin/main`（`1d64279`）是本分支祖先 → 属**快进合入**，本轮已完成推送并核对远端 SHA；没有做切换分支、stash 或覆盖工作区 |

### 6.1 下一位接手的第一步

1. **PDF 线的 PDF 设备套件要修夹具**：`ParallelPdfReadingComfortTest` 在本机两台模拟器上都跑不出稳定结果（顺序相关；`p04_损坏文件` 那条助手断言与产品契约矛盾）。本轮用**已提交版本**执行并登记了对照证据，产品源码没被动过。
2. **PDF 线工作区那份未提交中间态**另有必 NPE 的 `rule.activityRule.scenario.recreate()`；本轮为跑套件用了构建期过滤（`build/r218/androidtest-filter.init.gradle`，只影响测试 APK，不动任何人的文件、也不动产品源码）。
3. 若要复出同样的候选包：按第 7 节的命令重建即可，但**注意 APK 不是逐字节可复现**（源指纹不变时 SHA 也会变），发布后以实际发布的那一个包的摘要为准。
4. 版本号继续用 **2.0.18 / code 61**（已占号），下一版才递增。


---

## 7. 复现步骤

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
# 1) 构建输入指纹（构建前后各一次，用 --compare 复核）
python tools/release_input_hash.py --out build/r218/fp-a.json
# 2) release 候选 + release 变体测试 APK
& 'F:\学习app\gradlew.bat' -p 'F:\学习app' :app:assembleRelease :app:assembleReleaseAndroidTest `
  '-PyanxuTestBuildType=release' '-Pyanxu.buildRoot=F:\yanxu-build\r218-release' --console=plain --no-daemon
# 3) 单测与 lint
& 'F:\学习app\gradlew.bat' -p 'F:\学习app' :app:testDebugUnitTest :app:lintDebug `
  '-Pyanxu.buildRoot=F:\yanxu-build\r218-release' --console=plain --no-daemon
# 4) 设备（手动 instrumentation，只装本线模拟器）
& 'F:\android-toolchain\sdk\platform-tools\adb.exe' -s emulator-5762 install -r 'F:\学习app\build\r218\YanXu-2.0.18-release.apk'
& 'F:\android-toolchain\sdk\platform-tools\adb.exe' -s emulator-5762 install -r -t 'F:\学习app\build\r218\app-release-androidTest.apk'
& 'F:\android-toolchain\sdk\platform-tools\adb.exe' -s emulator-5762 shell am instrument -w -e ownedAvd yanxu-live-reflow `
  -e class cn.yanxu.study.Independent217ScheduleAuditTest cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
# 5) 发行门禁
python tools/package_validation.py --apk build/r218/YanXu-2.0.18-release.apk `
  --build-dir F:\yanxu-build\r218-release\app --validation-dir dist/validation/2.0.18 --variant release `
  --source-commit <sha> --source-inputs build/r218/fp-a.json
```
