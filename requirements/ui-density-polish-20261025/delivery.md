# 2.0.28 三页信息密度收尾交付

本轮做今日、计划、任务详情三页的信息密度收尾，外加桌面卡片入口导航崩溃修复。
**2026-10-25 状态：已按用户明确授权（无真机）发布为 2.0.28 正式包** —— `dist/YanXu.apk` 与 `dist/YanXu-debug.apk` 已更新为本包，发行清单已改为 2.0.28，已合入 main；**未创建 GitHub Release 或 Tag**。

## 包与源码

- 分支：`task/ui-density-polish-20261025`，仓库 https://github.com/ch15-55/learn-app.git 。
- 产品提交：`3236d0caf2af7a4260b9e79546c79c71d5412034`（本轮修复后；上一提交 `2e358f8` 是三页改动的候选快照）。
- 本地包：`build/ui-density-polish-20261025/app/outputs/apk/release/app-release.apk`，20,759,890 字节。
- SHA-256：`fedec4b17a29ccb75d71924bd5819a9105d0a23bba3ec6c31e6e6706f7f5fbdb`（装机 base.apk 实测同一摘要）。
- 改前对照包：2.0.27 基线 APK，SHA-256 `00069dc946466f8c59edf96705572130bfbd1fb99f54509339eb59b2f0767dcd`，20,759,890 字节，来源提交 `521e9a3`，装在改前采集用的 API33 模拟器上。
- 正式包落地：`dist/YanXu.apk` 与同字节兼容别名 `dist/YanXu-debug.apk` 均为 20,759,890 字节、SHA-256 `fedec4b1…`；上一正式包 2.0.26（20,694,358 字节、`8a3340d5…`）已写进发行清单的 `previousRelease` 与 `history`，其基线包 `dist/YanXu-2.0.25.apk` 保留未动。

## 改动

- 计划页：按日期分组，任务行改为紧凑形态，保留时间、科目、标题、时长与关键状态。
- 今日页：核心区不再出现备份提醒入口；「我的」里的完整 ZIP 导出入口保留且仍可用。
- 任务详情：教材正文、缺卷说明、异常处理说明折叠为可展开入口，核心学习动作、小测与计时留在首屏。
- 本轮新增修正（`Root.kt`）：桌面卡片入口的副作用原本在导航图建立前就跳转，会抛 `Navigation graph has not been set for NavController` 直接崩 App。现在把 `entry` 放进副作用 key 并在图未就绪时不跳转，图就绪后副作用自动再跑一次；不改路由表、不改导航架构、不加固定延迟。
- 新增 `PlanDensityLabelsTest`、`UiDensityDeviceTest`；本轮另修了采集路径：`waitPage` 只等 `destination` 标签会在加载态放行（改前 `today` 截图拍到的是空白加载页），现改为顶层页面等到底部导航出现；`top()`/`click()` 先等节点出现；启动 intent 显式置空桌面卡片入口；每次采集前清空本轮截图目录，使同一相位可重复采集。

## 实跑结果

下列数据对应上述同一个候选 APK，原始证据在 `build/ui-density-polish-20261025/`；没有继承旧包通过。设备为本线独占的 API33 模拟器 5590（AVD `yanxu-startup-write-fix-20261024`）。

| 检查 | 已读/期望与结果 | 原始依据 |
|---|---|---|
| JVM 选定套件 | 4/4 个 XML，22/22 用例，失败 0、错误 0、跳过 0 | app/test-results/testDebugUnitTest/ |
| lint debug | 1/1 XML，错误 0、警告 36、提示 2 | app/reports/lint-results-debug.xml |
| 改前设备采集 | 1/1 用例，36/36 张，遗漏 0 | before-device-final.log、before/ |
| 改后设备用例 | 3/3 用例，36/36 张，遗漏 0 | after-device-final.log、after/ |
| 自然进程死亡恢复 | 4/4，missing 0，活动 instrumentation 0，旧 PID 24568 → 新 PID 24874 | process-death-verified.json |
| 外部复算 | 自测 4/4 正例、7/7 反例；按磁盘现文复算全部通过 | verify_delivery.py、validation-recount.json |

22 例来自 `TaskScopeQuizTest` 9、`TaskQuizTest` 5、`FocusPolicyTest` 5、`PlanDensityLabelsTest` 3，这是本批选定的窄范围，不是全量 754 例。

lint 警告 36 = 2.0.27 基线报告的 35 + 1 条仓库级 `AndroidGradlePluginVersion`（gradle 包装器版本提示）。逐条比对基线报告（`build/ui-entry-navigation-20261025/app/reports/lint-results-debug.xml`）与本次报告，唯一差异就是这一条；本批改动的五个文件里没有新增任何告警（`Root.kt` 的 UseKtx、`TaskScreen.kt`/`TodayScreen.kt` 的 ConfigurationScreenWidthHeight 都是基线就有的旧告警）。上一轮记的「35 警告」与基线报告一致，本批的 36 不是新增产品告警。

改后 3 个设备用例：采集三页（正常/异常/材料展开/异常说明展开/空计划）、计划任务进入既有详情并返回重建后保持状态、今日页无核心备份入口且「我的」原入口可用、导出 ZIP 保留本批 6 条任务与草稿（`checksums.json`、`preferences.json` 齐备）、不改动学习数据。改前只跑采集用例；另两个功能用例在 2.0.27 基线上本就应该失败（基线今日页仍有导出入口、详情页没有折叠区），这一点在 before-device-v3.log 里如实保留。

自然进程恢复在独立 App 里读回已保存笔记，回 HOME 并核对包 PID 后 kill -9：24568→24874，页面、草稿恢复且 APK 同 SHA；系统 activity 完整 dump 无活动 instrumentation，测试进程已清空。

## 截图

原始 PNG：改前 `before/` 36/36，改后 `after/` 36/36，均在本批 build 目录；两轮各独立解码 36/36，同名配对 36/36 尺寸一致。

改前来源是设备上真正的 2.0.27 基线包（装机摘要实测 `00069dc9…`），改后来源是本批候选包（装机摘要实测 `fedec4b1…`），不是同一界面冒充改前。

前后使用同一份合成夹具字节：`density-fixture-full.json`、`density-fixture-empty.json`（SHA-256 记在 `fixture-sha256.json`，2/2 核对）。两轮采集前把设备时钟拨到同一瞬间（2026-10-25 09:30:00 CST，auto_time 关闭），因此改前改后的状态栏分钟、排程时段（如第一项 09:31–09:56、第二项 10:01–10:11）完全一致，画面差异只来自产品改动。采集用的是合成档案，不含私人学习数据；采集后已还原设备自动对时与时区。

覆盖 36 张 = 6 种模式（浅/深 × 正常/1.6 倍字号 × 竖屏/横屏）× 6 类页面（今日、计划首屏、计划后续日期、正常任务、异常任务）＋材料展开、异常说明展开各 2 张 ＋计划空状态 2 张。

人工逐张看过改后图（联系表在 `after-qa/`，原图在 `after/`）：

- 计划页密度确实下降：正常字号竖屏同屏可见任务卡由改前约 1 张变成改后 4 张；深色 + 1.6 倍字号仍可见 3 张。日期分组、任务状态（未开始／已完成／本节暂无五题题稿）与进入详情的箭头都清楚，长标题按行截断后箭头仍可点。
- 今日页：焦点任务「现在只做这一件」在最上，改前位于核心区的「导出完整 ZIP」已不在今日页；「学习清单」标题与首批条目进入首屏，改前它们在首屏之外。
- 任务详情：本步动作、缺卷与异常提示（红色「时长少于15分钟」）保留在首屏，「教材与材料详情」与「任务情况与处理说明」为带箭头的可展开入口，「本步小测」与「开始 5 题小测」「开始专注」直接可见；展开后正文与缺卷说明、范围说明照旧完整。
- 长标题、大字号、深色、横屏下未发现遮挡或溢出，横屏时底栏与标题都完整可见。

已知且未改的问题：横屏 + 1.6 倍字号下，计划页首屏只有标题区、任务行需要滚动才能看到，底栏高度按字号放大是 2.0.27 既有行为（改前改后两张横屏大字号图基本一致，见 `before/light-large-land-plan.png` 与 `after/light-large-land-plan.png`）。底栏是全站共享布局，改它超出三页范围，本批不动，按欠账处理。

## 复算与工具边界

JDK 17（Adoptium 17.0.20），offline 依赖已就绪，`-Pyanxu.buildRoot=build/ui-density-polish-20261025`、`-PyanxuTestBuildType=release`，buildRoot 与 project-cache 都在本批 build 内，未外迁、未建副本。

```powershell
python tools/check_repository_hygiene.py
python tools/git_backup_check.py
python build/ui-density-polish-20261025/verify_delivery.py --self-test
python build/ui-density-polish-20261025/verify_delivery.py
python build/ui-density-polish-20261025/verify_delivery.py --sheets before
python build/ui-density-polish-20261025/verify_delivery.py --sheets after
```

`verify_delivery.py` 的复算口径：设备日志逐用例进度点必须恰好等于期望用例数且全为通过、同时核对 `OK (n tests)`；JVM 只认 4 个指定套件的 XML；lint 认 0 错误且本批改动文件无新增告警；前后截图各 36 张、逐张解码、同名尺寸一致；夹具 2/2 摘要核对；候选 APK 摘要与装机包一致；正式 2.0.26 摘要不变；进程恢复 JSON 读 4/4、旧新 PID 不同、活动 instrumentation 为 0。工具改动后先跑正例与故意反例自测（4/4 正例、7/7 反例）才用于交付数据。

`run-density-instrument.ps1` 与 `capture-clock.ps1` 是本轮新写的采集工具，均带正反自测（前者 6/6 正例、5/5 反例，后者 2/2 正例、7/7 反例），输出带已读/期望/遗漏计数。

## 未验项

**真机、Android 16、TalkBack、真实模型调用、七天观察、同档案性能测量、覆盖升级 A/B/C 三路径均未执行**；本包全部设备证据都来自 API33 模拟器，模拟器秒数不外推真机，不报 p50/p95。语音、真实笔纸学习、跨设备同步与线上后台任务未覆盖。
**真机未验是用户知悉并明确接受的发布风险**（见 [release-acceptance.md](release-acceptance.md) §0），不写成已验证。

## 2026-10-25 发布前验收与发行补记（已发布，未改产品代码）

**用户决定**：没有真机，不再等待真机验收，直接把候选更新为正式 APK，并授权合 main、推 main；不建 GitHub Release 或 Tag。

- 候选包未重建：20,759,890 字节、SHA-256 `fedec4b17a29ccb75d71924bd5819a9105d0a23bba3ec6c31e6e6706f7f5fbdb`，开工、构建后与发行收口后三次按磁盘复核一致。
- 全量 JVM（`:app:cleanTestDebugUnitTest :app:testDebugUnitTest`，JDK 17，offline）：`BUILD SUCCESSFUL in 3m 47s`；
  按本轮 JUnit XML 独立复算为 **101 个测试类 / 757 例，失败 0、错误 0、跳过 0**，XML 内部不一致 0，
  编译产物中 101 个含 `@Test` 的类全部有对应 XML、遗漏 0。上文"JVM 选定套件 4/4 个 XML、22/22 用例"是交付轮的窄范围记录，保留不改；**本轮全量总数以 757 为准**，不沿用上一轮 754 例。
- lint：产品代码未改、未重建，沿用同包报告并按磁盘现文重新复算，仍为错误 0、警告 36、提示 2。
- 冻结核验：aapt2 实测 `cn.yanxu.study` / 2.0.28 / 71 / minSdk26 / targetSdk36 / 无 debuggable；apksigner 实测 v2、v3 有效，证书 SHA-256 `aeed2376…` 与正式 2.0.26 逐字一致，未生成或替换密钥。
- 覆盖升级（API33 模拟器 emulator-5590，**不是真机**）：正式 2.0.26 → 本包，`adb install -r` 不卸载/不清库；firstInstallTime 前后均为 `2026-10-25 10:23:13`；装机 base.apk 摘要与本包逐字一致；6 类可识别数据逐项一致并含 1 个故意反例；冷启动/今日/计划/详情/返回/重进全部可达；桌面卡片冷启动无 `Navigation graph has not been set`、无 FATAL EXCEPTION；计数 13/13、遗漏 0。
- 发行门禁 `tools/package_validation.py --check-only`：**ok=true、problems=0**。
- 发行文件：`dist/YanXu.apk`、`dist/YanXu-debug.apk` 与两个 `.sha256` 侧车更新为本包；`dist/manifest.json` 改为 version 2.0.28 / versionCode 71、`previousRelease` 2.0.26 / 69（`8a3340d5…`）、`sourceCommit` `3236d0c…`、`evidence` 指向 `dist/validation/2.0.28/`；2.0.25 基线包保留未动。
- 口径修正：本文件与 handoff.md 中改前对照包的表述已明确为"真实 2.0.27 基线包"，改前改后采集均在 API33 模拟器完成，**不构成真机验证**。

结论与未验清单见 [release-acceptance.md](release-acceptance.md)。

## Git

- 分支 `task/ui-density-polish-20261025`，产品提交 `3236d0c`，发行相关提交见本目录 handoff.md 记录。
- 远端 origin `https://github.com/ch15-55/learn-app.git`；推送后核对本地 HEAD 与远端 SHA 一致才算 GitHub 备份完成。
- 本轮经用户授权把该分支合入 `main` 并推送 main；**未创建 GitHub Release 或 Tag**。
- 状态区分：**已作为本地正式 APK 交付**（dist 与发行清单已更新）；**Git 备份 = 见上述提交与推送结果**；**已发布 = 仅指合入 main，未做 Release/Tag**。
