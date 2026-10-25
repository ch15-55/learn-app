# 三页信息密度收尾交接

本批只做三页（今日/计划/任务详情）信息密度收尾。分支 `task/ui-density-polish-20261025`，版本固定 2.0.28 / versionCode 71，本批只升过一次；正式 2.0.26、dist 与发行清单未动，仍未发布。

## 已完成

产品代码（相对 2.0.27 基线 521e9a3）：计划页改为日期分组 + 紧凑任务行（保留时间、科目、标题、时长与关键状态）；今日页移出核心区的备份提醒入口（“我的”里的完整 ZIP 导出入口保留）；任务详情折叠教材正文、缺卷说明与异常处理说明（保留学习动作、小测与计时）；新增 `PlanDensityLabelsTest` 与 `UiDensityDeviceTest`。

本轮接手后补做的两件事：

1. **验证工具修复**（`app/src/androidTest/.../UiDensityDeviceTest.kt` + `build/ui-density-polish-20261025/run-density-instrument.ps1`）：原 `waitPage` 只等 `destination:<route>` 标签，而该标签在加载态也存在，于是改前 `today` 截图拍到的是空白加载页（不是真实界面）。现在顶层页面额外等 `bottom-navigation` 出现（它只在快照加载完成后出现），`top()`/`click()` 改为先等节点出现再操作；启动 intent 显式把 `EXTRA_WIDGET_TASK` 置空；每次采集前清空本轮截图目录，使同一相位可重复采集。
2. **产品侧最小修正**（`app/src/main/java/cn/yanxu/study/ui/Root.kt`）：桌面卡片入口的 `LaunchedEffect` 在导航图建立前就 `nav.navigate(...)`，会抛 `Navigation graph has not been set for NavController` 直接崩 App。现在把 `entry` 放进副作用 key 并在 `entry == null` 时不跳转，图就绪后副作用自动再跑一次。不改导航架构、不加固定延迟。

## 两次历史失败（保留，不改写）

- `before-device-v1.log`：合成夹具引用不存在的节点，触发 `FOREIGN KEY constraint failed`。
- `before-device-v2.log`：冷启动路径命中旧 Root 的 `Navigation graph has not been set`，崩溃堆栈指向 `Root.kt:106`（桌面卡片入口跳转）。
- `before-device-v3.log`：本轮复跑时设备上仍装着上一条线的旧测试包（缺 `UiDensityDeviceTest`），报 `ClassNotFoundException`；换成本线测试包后复跑，截图采集本身通过，但另外两个功能用例在 2.0.27 基线本就应该失败（基线“今日”仍有导出入口、详情页没有折叠区），这两个用例只在改后跑。

根因（已用设备证据定位）：`MainActivity` 持久的 intent 上可能残留 `EXTRA_WIDGET_TASK`；Activity 重建时 `onCreate` 重新读到这个残留值，而重建时 ViewModel 保留、快照已在首帧就绪，于是桌面卡片副作用在导航图建立前就跳转。同理，改前 `today` 截图是加载态。两处都已修，修复后同一台设备连续复跑通过。

## 当前状态（未发布候选）

- 改前截图 36/36，来源是真实 2.0.27 基线包（SHA-256 `00069dc9…`，装在改前采集用的 API33 模拟器上），采集用例 1/1。改前改后采集都在模拟器完成，不是真机验证。
- 改后截图 36/36，来源是本批候选 APK（SHA-256 `fedec4b1…`），采集 + 计划进入详情 + 导出 3/3。
- 前后用同一份合成夹具字节（`density-fixture-full.json` / `density-fixture-empty.json`，哈希见 `fixture-sha256.json`），两轮采集前把设备时钟拨到同一瞬间（2026-10-25 09:30:00 CST），只让产品差异留在画面里。
- 其余实跑数见 [delivery.md](delivery.md)。

## 发布前验收轮（2026-10-25，续同一分支，未发布）

本轮只做文档口径修正、全量 JVM 回归与真机验收准备；**未改任何产品代码**，候选 APK 未重建，摘要未变。

### 全量 JVM 回归（本轮实跑）

命令（JDK 17.0.20.101-hotspot，offline，buildRoot 与 project-cache 都在本批 build 内）：

```powershell
.\gradlew.bat --offline --no-daemon --console=plain `
  '-Pyanxu.buildRoot=build/ui-density-polish-20261025' `
  '--project-cache-dir=build/ui-density-polish-20261025/gradle-cache' `
  :app:cleanTestDebugUnitTest :app:testDebugUnitTest
```

结果 `BUILD SUCCESSFUL in 3m 47s`，原始日志 `build/ui-density-polish-20261025/jvm-full-regression.log`。

复算工具 `build/ui-density-polish-20261025/recount_full_jvm.py`（按磁盘现文重算，不看 Gradle 汇总），
输出 `jvm-full-recount.json`。工具自测 3/3 通过（1 个正例 + 2 个故意反例：属性撒谎的 XML、含失败用例的 XML）。

| 项 | 已读 | 期望 | 遗漏 |
|---|---|---|---|
| JUnit XML 文件 | 101 | 101 | 0 |
| 测试类 | 101 | 101 | 0 |
| 用例 | 757 | 757 | 0 |
| 失败 | 0 | — | — |
| 错误 | 0 | — | — |
| 跳过 | 0 | — | — |
| 编译产物中含 `@Test` 的类 | 101 | 101 | 0 |

两条独立交叉核对：

1. **XML 内部一致性**：101 个 XML 的 `tests`/`failures`/`errors`/`skipped` 属性与文件内实际 `<testcase>`/`<failure>`/`<error>`/`<skipped>` 元素逐个吻合，**内部不一致文件 0**。
2. **编译产物覆盖**：`app/tmp/kotlin-classes/debugUnitTest` 下 225 个 class 文件中，引用 `Lorg/junit/Test;` 的有 101 个，**这 101 个全部在 XML 中出现，遗漏 0**。

源码侧对照：`app/src/test` 共 103 个 `.kt` 文件，其中 `ExamFocusTestSupport.kt` 与
`FoundationUnitClassification.kt` 不含 `@Test`（辅助/分类文件，非测试类），其余 101 个与 XML 的测试类一一对应。

**本轮总数 757 例以本轮 XML 为准**，未沿用上一轮 754 例的数字。

### lint

产品代码未改、未重建，沿用同包报告并**按磁盘现文重新复算**：`build/ui-density-polish-20261025/app/reports/lint-results-debug.xml`
共 38 条 → 错误 0、警告 36、提示 2。与交付轮记录一致。

### 真机部分：未执行

`adb devices -l` 只返回 `emulator-5590` / `emulator-5592` / `emulator-5782`（均 `model:sdk_gphone64_x86_64`、`device:emu64x`），
Windows PnP 侧也没有任何手机厂商 VID 的 USB 设备。按验收规程「没有真机时明确停止真机部分，不得用模拟器替代并声称完成」，
**真机备份、`adb install -r` 覆盖安装、签名/包名核对、启动与恢复、今日/计划/详情冒烟、桌面卡片入口、小测展示全部未执行**。
逐条清单与判据见 [device-acceptance.md](device-acceptance.md)。本轮没有安装任何包到任何设备，也没有读取或导出真实学习数据。

### 本轮两次构建失败（工具原因，已修，保留记录）

1. `JAVA_HOME` 指向 JDK 25.0.1，Gradle 8.11.1 Kotlin DSL 直接失败（`IllegalArgumentException: 25.0.1`）。改用
   `C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`。
2. PowerShell 未加引号时把 `-Pyanxu.buildRoot=…` 拆成 `-Pyanxu` + `.buildRoot=…`，报 `Task '.buildRoot=…' not found`。
   改为 `'-Pyanxu.buildRoot=…'` 单引号整串传入（与仓库既有做法一致）。

两次都是构建未开始，不是测试失败。

## 已知问题 / 未验项

- 横屏 + 1.6 倍字号下，计划页首屏只有标题区、任务行需滚动才能看到；底栏高度按字号放大（`80*fontScale`dp）是 2.0.27 既有行为，改前改后画面基本一致，本批未改（属全站底栏布局，超出三页范围）。
- 真机、Android 16、TalkBack、真实模型调用、七天观察未验；交付轮只在本线独占的 API33 模拟器 5590（AVD `yanxu-startup-write-fix-20261024`）上验证，**发布前验收轮因无真机未执行真机部分**。
- 模拟器秒数不外推真机，不报 p50/p95。
- 「真实提交与完成写入」「修改学习时长或排程」在本候选上仍未验证：无真机，且未获用户提供的可写测试任务。

## 接手第一步

1. 看 `build/ui-density-polish-20261025/jvm-full-recount.json`：由 `recount_full_jvm.py` 按磁盘现文复算，不是台账自述。
2. 复算命令：`python build/ui-density-polish-20261025/recount_full_jvm.py`；只复算不改文件。
3. 需要重跑全量 JVM 时用上面的完整命令；**注意 JDK 17 与单引号包住 `-Pyanxu.buildRoot`**。
4. 真机到位后按 [device-acceptance.md](device-acceptance.md) §4 的步骤执行，序列号与私人数据不入 Git。
5. 需要重跑设备用例时，用 `build/ui-density-polish-20261025/run-density-instrument.ps1`（先跑 `-SelfTest`），并确认设备上是本轮候选 APK；改前相位必须先把 2.0.27 基线装回设备。
6. 采集前后记得 `build/ui-density-polish-20261025/capture-clock.ps1 -Action Restore` 还原设备自动对时与时区。
