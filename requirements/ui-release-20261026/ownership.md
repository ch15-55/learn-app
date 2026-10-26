# 本轮归属与发行授权

用户要求查找并修复界面问题，并推出下一轮 APK。沿用根会话 `task/inspect-fix-20261026`，基线 `86494be`；目录 `F:\学习app`，origin `https://github.com/ch15-55/learn-app.git`。已核对目录、分支、远端、status、空暂存区和最近提交，规则文件未变。本轮直接在原目录构建，无副本/worktree、无 Agent 派工。

| 路径 | 负责线 | 状态/范围 |
| --- | --- | --- |
| app/src/main/java/cn/yanxu/study/ui/Components.kt | 本线 | 大字号窄屏任务卡标题与时长布局 |
| app/src/androidTest/java/cn/yanxu/study/TaskCardLayoutDeviceTest.kt | 本线 | 时长可见性与文本布局、截图 |
| app/build.gradle.kts、VERSIONING.md、README.md | 本线 | 单次递增候选版本与发行身份 |
| tools/package_validation.py、tools/test_package_validation.py | 本线 | 原目录相对路径调用 SDK，取消仓库外 APK 临时副本；路径正反自测 |
| requirements/history/version-history-2.0.25.md、version-history-2.0.26.md、version-history-2.0.27.md | 本线 | 依 VERSIONING 常驻规则归档旧版本详情 |
| requirements/ui-release-20261026/ | 本线 | 归属、验收、交接与来源 |
| build/ui-release-20261026/ | 本线 | 工具、原始日志与截图，正常模块输出另在 app/build/ |
| dist/YanXu.apk、YanXu-debug.apk、对应 sha256、manifest.json、validation/2.0.30/ | 本线 | 用户授权的下一轮正式 APK 与精简公开证据；APK 不上传 Git |

开工已有 audit-table 换行差异与未跟踪文档、截图保留，不改写、清理或提交。相关源码无已有未提交改动，不制造空 checkpoint。只使用归属已确认的 API33 合成模拟器，不接触真机或私人档案。正式包核对包名、版本、大小、摘要、签名、装机与升级数据证据，失败保留日志，不冒充通过。

原模拟器已升级到 code73，系统拒绝降回 code72。保留其数据，不卸载、不清库；关闭后改用已有闲置合成 AVD `yanxu-upgrade-a-20261025`（port5784）重跑旧包对照与完整覆盖升级。本线启动后先核对 AVD 身份。
