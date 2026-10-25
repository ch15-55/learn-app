# UI信息密度收尾归属

基线99f4728b5c21d9b64af4e32ebf136db0a7a7ebb3，origin与远端一致；本线task/ui-density-polish-20261025。开工产品与暂存区无改动，无需空checkpoint；既有他线未跟踪文档/图片保留。其他本项目会话均notLoaded，无共享检出作业后才切分支。未发现2.0.28/code71已用，本批仅升一次；正式26及dist保留。

| 路径 | 写入者 | 范围 |
|---|---|---|
| app/src/main/java/cn/yanxu/study/ui/PlanScreen.kt | 本线 | 日期分组与紧凑任务行，保留范围/排序/拖动/详情回调 |
| app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt | 本线 | 移出核心区的导出入口，复用现有次级入口 |
| app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt | 本线 | 核心动作直达，正文/异常说明折叠 |
| app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt | 本线 | 仅缺卷说明的紧凑呈现，保持匹配/判分/完成契约 |
| app/src/main/java/cn/yanxu/study/ui/Root.kt | 本线 | 本轮新增：桌面卡片入口在导航图建立前不再跳转（原会抛 Navigation graph has not been set 崩溃）；不改路由表与导航架构 |
| app/src/androidTest/及app/src/test/相关密度测试 | 本线 | 夹具、真实UI路径、截图、导出、恢复验收；本轮新增：页面等待等真实内容、启动 intent 置空桌面卡片入口、同一相位可重复采集 |
| app/build.gradle.kts、VERSIONING.md、README.md | 本线 | 单次2.0.28/code71候选身份，非发布 |
| requirements/ui-density-polish-20261025/ | 本线 | 归属、交付与交接 |
| build/ui-density-polish-20261025/ | 本线 | 全部临时工具/原始证据/构建，不入Git |

原目录作业，不建副本或worktree；不动其他页面、导航架构、引擎、数据库、题库、AI或ZIP格式。不派子Agent。设备仅本线已归属5590/5592（AVD `yanxu-startup-write-fix-20261024`），清合成夹具前验证AVD名。本轮临时借用上一条线构建目录里的 2.0.27 基线 APK（`build/ui-entry-navigation-20261025/.../app-release.apk`，SHA-256 `00069dc9…`）作为改前对照包，只读取不修改。

## 2026-10-25 发布前验收轮（同一 task 分支继续）

开工核对：目录 `F:\学习app`，分支 `task/ui-density-polish-20261025`，origin `https://github.com/ch15-55/learn-app.git`，HEAD `d116dbedc926205c1af39029ecf39c6577f60b80`（与接手时一致），暂存区空、无已跟踪改动；仅他线未跟踪文档/图片（ai-ui-comfort、comprehensive-review、project-audit、prompt-*、startup-review 等）原样保留，不提交不清理。候选 APK 磁盘复核：20,759,890 字节、SHA-256 `fedec4b17a29ccb75d71924bd5819a9105d0a23bba3ec6c31e6e6706f7f5fbdb`，与记录一致。版本固定 2.0.28 / versionCode 71，不再升版。

| 路径 | 写入者 | 范围 |
|---|---|---|
| requirements/ui-density-polish-20261025/handoff.md | 本线 | 本轮补记全量 JVM 复算与真机部分未执行的事实；修正"真机 2.0.27 基线包"口径为"真实 2.0.27 基线包" |
| requirements/ui-density-polish-20261025/delivery.md | 本线 | 仅修正改前对照包设备属性表述（模拟器） |
| requirements/ui-density-polish-20261025/device-acceptance.md | 本线 | 新增：真机验收记录（无真机→明确未执行） |
| requirements/ui-density-polish-20261025/release-acceptance.md | 本线 | 新增：发布前验收结论与未验清单 |
| VERSIONING.md | 本线 | 当前状态"尚未交付"改"已测试未发布候选"；按本轮 XML 更新全量 JVM 数字 |
| build/ui-density-polish-20261025/recount_full_jvm.py 及原始日志 | 本线 | 全量 JVM 复算工具与证据，不入Git |

本轮不改产品代码（除发现真机缺陷才最小修复并重建复验）；不合 main、不发布、不覆盖 dist 与正式 2.0.26；不建副本/clone/worktree，不外迁 buildRoot；不派子Agent。

真机部分结论：`adb devices -l` 仅返回 emulator-5590 / 5592 / 5782（均 `sdk_gphone64_x86_64`），Windows PnP 亦无 ADB 接口的真机（仅蓝牙耳机与通用 USB Composite，VID_18D1/04E8/2717 等厂商 VID 均无）。按验收规程「没有真机时明确停止真机部分，不得用模拟器替代并声称完成」，本轮真机安装、备份、冒烟全部未执行。
