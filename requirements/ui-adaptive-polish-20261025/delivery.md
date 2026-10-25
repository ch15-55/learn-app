# 2.0.29 界面适配优化候选交付

**2026-10-25 状态：清单内实现与模拟器验收已完成，已测试候选，未发布。** 分支 `task/ui-adaptive-polish-20261025`；正式版仍为 2.0.28/code71，未合 main、未覆盖 `dist/YanXu.apk`、未创建 GitHub Release 或 Tag。

## 1. 完成范围

本轮只改布局、样式、文案和导航呈现，保留既有路由、回调、草稿恢复、自动计时、题库、排程、数据与备份语义。

- **今日**：压缩品牌与日期页头；焦点区显示完整任务名和本步动作；学习清单上移，正常竖屏可同时看到当前任务和至少一项后续任务；「今日更多」入口保留。
- **计划**：合并并压缩页头和任务行，保留时间、标题、时长、异常时长、当前时段、缺卷及完成状态；横屏 + 1.6 倍字号下首屏可读到任务标题与内容。
- **任务详情**：长标题可滚动完整阅读；计时状态与主要学习动作前移；教材材料和辅助说明按需展开；提示条为底部主操作让位，共享页预留系统导航区边距。
- **功能入口**：计划管理中的学习主线、知识树、学习路线、全程计划补充实际用途说明，入口仍点击后进入对应页面。
- **适配**：底部导航不再随系统字号额外放大；浅色/深色、正常/1.6 倍字号、竖屏/横屏、空态、全部完成、计时、长标题、菜单与真实键盘状态均纳入截图复核。

## 2. 修改文件

产品代码：

- `app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt`
- `app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt`
- `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt`
- `app/src/main/java/cn/yanxu/study/ui/Root.kt`
- `app/src/main/java/cn/yanxu/study/ui/Components.kt`
- `app/build.gradle.kts`：仅本批一次升为 2.0.29/code72。

测试与文档：

- `app/src/androidTest/java/cn/yanxu/study/UiAdaptiveDeviceTest.kt`
- `app/src/test/java/cn/yanxu/study/ui/PlanDensityLabelsTest.kt`
- `README.md`、`VERSIONING.md`
- `requirements/ui-adaptive-polish-20261025/` 下归属、改前问题、交接与本交付记录。

## 3. 候选包与源码

- 冻结包：`build/ui-adaptive-polish-20261025/YanXu-2.0.29-candidate.apk`。
- 大小：20,759,894 字节。
- SHA-256：`0460e7bf58018a7002b09d134b5c1410a05bdff5ca92498dc6d21d25691f4bf4`；与构建输出及装机 base.apk 摘要一致。
- 产品来源：`a7ce95f3`。后续 `0d91f17f` 只修正设备测试的 IME 可见性等待，不作为产品 APK 的构建来源。
- aapt2 实测：package `cn.yanxu.study`、versionName `2.0.29`、versionCode `72`、targetSdk `36`；构建配置 minSdk `26`、release 不可调试。
- apksigner 实测：v2/v3 签名有效；证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与正式 2.0.28 相同，未生成或替换密钥。
- 改前对照：正式 2.0.28/code71，SHA-256 `fedec4b17a29ccb75d71924bd5819a9105d0a23bba3ec6c31e6e6706f7f5fbdb`。该正式包及其 dist 文件未改。

## 4. 最终同包验收

设备只有 API33 模拟器 `emulator-5782`（AVD `yanxu-center-final-20261022`），不是真机。所有设备结果均来自合成档案，不接触私人学习数据。

| 检查 | 已读/期望与结果 | 原始依据（均在本批 build 目录） |
|---|---|---|
| 选定 JVM | 5/5 个 XML，27/27 例；失败 0、错误 0、跳过 0 | `app/build/test-results/testDebugUnitTest/`、`final-jvm-lint.log` |
| lint debug | 1/1 XML；0 错误、36 警告、2 提示 | `app/build/reports/lint-results-debug.xml` |
| 改前采集 | 1/1 用例，64/64 张 | `before-device.log`、`before/` |
| 改后采集 | 1/1 用例，64/64 张 | `after-device.log`、`after/` |
| 导航、菜单、重建与草稿 | 1/1；四个底部页面、四个功能入口可达，重建及草稿恢复，学习数据不变 | `after-nav-device.log` |
| 计划进入详情与状态保持 | 1/1；详情、返回、重建和计划滚动位置保持 | `after-plan-device.log` |
| 导出入口与学习数据 | 1/1；原入口可用，ZIP 保留学习数据 | `after-export-device.log` |
| 真实 IME 补验 | 改前 1/1、改后 1/1；真实 IME inset 且 `mInputShown=true` | `before-ime-device.log`、`after-ime-device.log` |
| 改前补充采集 | 1/1 | `before-grid-and-old-extras.log` |
| 截图与夹具复算 | 前后各 64/64，64 对同名同尺寸；2/2 合成夹具字节一致 | `validation.json`、`verify.py` |

27 例来自 `PlanDensityLabelsTest`、`EntryRoutesTest`、`TaskScopeQuizTest`、`TaskQuizTest`、`FocusPolicyTest` 五个选定套件，**不是全量 757 例**。`final-jvm-lint.log` 记录 `BUILD SUCCESSFUL in 30s`；最终 `verify.py` 已重新按磁盘现文复算通过。

采集工具自测：`run_capture.py` 正例 1/1、故意反例 4/4；`verify.py` 正例 2/2、故意反例 2/2。改前另跑真实键盘和补充采集，不能把这些计数合并冒充不同功能的全量设备回归。

## 5. 截图对照与人工复核

原始 PNG：改前 `before/` 64 张、改后 `after/` 64 张；联系表分别为 `before-qa/` 和 `after-qa/`，各 16 张，已逐张查看全部改前与改后图。

每轮 64 张包括：

- 48 张基础组合：浅色/深色 × 正常/1.6 倍字号 × 竖屏/横屏 × 今日、计划、正常任务、异常任务、今日更多、计划管理。
- 16 张补充状态：浅色正常字号与深色大字号两种模式下的功能入口、长标题、计时、任务计时、键盘、空今日、空计划、全部完成。

两轮均把设备时钟设为 2026-10-25 09:30:00，并使用字节一致的两份合成夹具；装机包摘要分别核对为真实 2.0.28 与 2.0.29，不是同一界面冒充前后对照。采集后恢复自动对时、自动时区与字号设置。

复核结论：正常竖屏今日页能同时看到当前与后续任务；横屏大字号计划页不再只有页头；底栏高度受控；任务主操作位于 Snackbar 与系统导航区之上；长标题、深浅色、空态、全部完成、计时、菜单及键盘状态可用，未发现新的明显文字重叠或主按钮裁切。Snackbar 仍会暂时遮住更低处的次要内容，但不再遮住主操作，符合本轮避让目标。键盘截图可见真实 IME、输入框和已保存草稿状态。

## 6. 失败与修复记录

初次采集和测试定位失败不计为通过，原始日志保留在本批 build 目录。已处理的问题包括：顶层路由等待不匹配、暂停/启动计时竞态、空态误选未来开课日、字号或方向切换时 Compose 树暂空、合并语义误选部分露出卡片、书签路由把具体 ID 当模式等待，以及键盘截图未明确等待 IME 可见。

系统导航栏边距修正后重新构建并重验候选，没有沿用修正前截图结论；最终缺少 `after-nav-device.log` 的复算失败已通过实际补跑对应用例解决，而非跳过检查。

## 7. 未验范围与交付边界

**真机、Android 16、TalkBack、真实 AI、七天观察均未验。** 本轮未跑全量 JVM、未做发行门禁或正式发布验收；模拟器结果不外推真机，不报性能分位或实际学习效果。

Git 只推送 `task/ui-adaptive-polish-20261025`，不推 main。原始截图、日志、工具和冻结 APK 位于 `build/ui-adaptive-polish-20261025/`，按仓库规则不上传；他线未跟踪文件保持原样。
