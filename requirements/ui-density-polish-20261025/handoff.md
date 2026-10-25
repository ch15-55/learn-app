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

- 改前截图 36/36，来源是真机 2.0.27 基线 APK（SHA-256 `00069dc9…`），采集用例 1/1。
- 改后截图 36/36，来源是本批候选 APK（SHA-256 `fedec4b1…`），采集 + 计划进入详情 + 导出 3/3。
- 前后用同一份合成夹具字节（`density-fixture-full.json` / `density-fixture-empty.json`，哈希见 `fixture-sha256.json`），两轮采集前把设备时钟拨到同一瞬间（2026-10-25 09:30:00 CST），只让产品差异留在画面里。
- 其余实跑数见 [delivery.md](delivery.md)。

## 已知问题 / 未验项

- 横屏 + 1.6 倍字号下，计划页首屏只有标题区、任务行需滚动才能看到；底栏高度按字号放大（`80*fontScale`dp）是 2.0.27 既有行为，改前改后画面基本一致，本批未改（属全站底栏布局，超出三页范围）。
- 真机、Android 16、TalkBack、真实模型调用、七天观察未验；本轮只在本线独占的 API33 模拟器 5590（AVD `yanxu-startup-write-fix-20261024`）上验证。
- 模拟器秒数不外推真机，不报 p50/p95。

## 接手第一步

1. 看 `build/ui-density-polish-20261025/validation-recount.json`：由 `verify_delivery.py` 按磁盘现文复算，不是台账自述。
2. 复算命令：`python build/ui-density-polish-20261025/verify_delivery.py`；只复算不改文件。
3. 需要重跑设备用例时，用 `build/ui-density-polish-20261025/run-density-instrument.ps1`（先跑 `-SelfTest`），并确认设备上是本轮候选 APK；改前相位必须先把 2.0.27 基线装回设备。
4. 采集前后记得 `build/ui-density-polish-20261025/capture-clock.ps1 -Action Restore` 还原设备自动对时与时区。
