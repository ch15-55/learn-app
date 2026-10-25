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
