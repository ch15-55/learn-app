# 本轮归属

基线 main 294c7f9（正式 2.0.28/code71），origin=https://github.com/ch15-55/learn-app.git。目录 F:\学习app；暂存与已跟踪改动均空，无相关已有工作，不制造空 checkpoint。其他会话 idle/notLoaded，无并行作业；不派 Agent。已有未跟踪图片/文档归他线，原样保留。

分支 task/ui-adaptive-polish-20261025；版本 2.0.29/code72。用户已明确授权更新正式 APK 并合入 main；本线负责发行收口，其他线未跟踪文件不动。

|路径|负责线|状态/范围|
|---|---|---|
|app/src/main/java/cn/yanxu/study/ui/Root.kt、EntryNavigation.kt、Components.kt|本线|底栏、共享页头、展示组件，仅布局|
|app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt、PlanScreen.kt、TaskScreen.kt|本线|三页密度、文案、主次操作|
|app/src/androidTest/java/cn/yanxu/study/UiAdaptiveDeviceTest.kt|本线|合成档案、截图、导航恢复与无副作用验证|
|app/src/test/java/cn/yanxu/study/ui/PlanDensityLabelsTest.kt|本线|状态文案窄检|
|app/build.gradle.kts、VERSIONING.md、README.md|本线|单次版本与正式状态|
|requirements/ui-adaptive-polish-20261025/|本线|归属、问题、交付、交接、发行验收|
|build/ui-adaptive-polish-20261025/|本线|临时工具、原始截图和日志，不上传|
|dist/YanXu.apk、YanXu-debug.apk、manifest.json、validation/2.0.29/|本线|用户授权的正式包、清单与精简公开证据；APK 不上传 Git|

模拟器 emulator-5782，AVD yanxu-center-final-20261022；只在确认无 instrumentation 且已为合成测试的该模拟器执行测试。无真机；不接触私人档案。直接原目录读写、正常 build 目录构建，不创建副本/worktree；包名、签名、学习语义不变。
