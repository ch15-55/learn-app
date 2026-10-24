# 交互手感核查（2026-10-24）

## 已确认的问题与修复

| 优先级 | 用户遇到的表现 | 原因与本轮修改 |
|---|---|---|
| P1 | 只有一个待办，却在“未完成”里看到“没有任务” | 焦点任务在筛选前、渲染时被两次排除。仅“全部”视图去重；未完成清单包含当前任务 |
| P1 | 点“填结果”后落到笔记、延期、主线等尾部，正确率和独立程度反而在屏幕外 | 快捷按钮滚向最后一项，但最后是主线卡。把主线卡放在收尾前，结果表单作为最后一项，从表单标题开始 |
| P2 | 切换筛选后结果实际在屏幕下方，还得再翻 | 保留清单标题稳定key，点击切换时把清单开头滚进视口；不改变筛选断言来掩盖问题 |
| P2 | 看单片机/STM32代码时无法长按取出示例 | 教学正文原来是普通Text。增加SelectionContainer，支持按系统方式选中文字、复制；不改教学内容 |
| P2 | 状态重复为“未开始 · 待安排 · 未开始” | 对阶段、时段、状态去掉相同文本，保留不同状态（如已完成/等待复习）的区别 |
| P1 | 前台仍提示“少排620分钟”，把排不下缺口抛给用户 | 移除该提示，遵守AGENTS要求；排程、可排容量及内部数据不改 |

源文件仅TodayScreen.kt、TaskScreen.kt和Components.kt的TaskCard文案，未改排程、计时、判分、题稿、版本或正式dist。当前共享检出还有其他线未完成改动，不代提；本线沿用task/device-compatibility-20261023、以build内独立索引提交。

## 对照方法

新增UsabilityFlowDeviceTest，只有三个合成页面操作用例：真实点击填结果→表单标题与首个独立选项可见；真实点击未完成→没有假空态且当前任务可见；长按正文→Ctrl+C→剪贴板内容来自该正文。断言在修复前后保持一致。

使用本线专用API33模拟器yanxu-compat-20261023-api33，端口5790。清表前DeviceGuard核对显式ownedAvd/QEMU；不连接或清理其他线emulator-5782，不涉及真机私人记录。测试从实际MainActivity取得ViewModel，用标准MaterialTheme和safeDrawing安全区隔离挂载生产TodayScreen/TaskScreen，并使用唯一任务快照；这是生产页面的合成交互验收，不代表全局主题视觉验收或真实学习速度。

正式2.0.23包SHA`ee30cacd563c1073c13d28890129e58c54820db64e7bcbd35ba575947d38bf62`上，初次3/3失败。补齐夹具安全区后before-final再次实读3/3、3失败，分别对应复制超时、结果表单不显示、假空态。已保存截图和原始日志，不把它们计入后续通过数。

对照测试APK固定为`c3a13fe4f1b05c2491f53d5f1932f71672e58a023c79eabc7790c8df54cdc5c0`。修订产品候选复用同一测试APK；不为了变绿修改这三个断言。首个候选after-normal实读3例、2过1失败，截图证实任务已回来但在屏幕下方；据此新增筛选定位，再复验。

## 构建及归属边界

JDK17.0.20；Gradle输出只在build/usability-20261024/baseline-build，本线project cache同在build。最初只构建测试APK成功。后来同时assembleRelease/assembleReleaseAndroidTest时，其他线正在写Next20FoundationQuizUiDeviceTest，第147行QuizDraft等未解析，测试包重编失败；未改/排除其代码、未声称全仓编译通过。后续仅构建本轮必要的产品候选，继续复用已成功编译且哈希固定的体验测试APK跑相同用例。

候选是当前共享工作区2.0.24/67（包含其他线资产/计时线程修复及本线UI补丁），不是本线分支的干净提交构建。release_input_hash分别复算构建前后的分组文件数与指纹，不把工作区输入冒充Git提交态。早期核心候选构建期间device组因他线写测试变化，工具如实返回CHANGED；当时产品release组214文件稳定，用例采用已固定测试APK，并未宣称整套测试源码稳定。最后文案候选构建前后release/unit/device三组均IDENTICAL，仍不据此声称当前整套AndroidTest已编译通过。正式dist与版本文件由其他线负责，本线不修改、不发版。

## 最终验证与包身份

| 被测包 | 检查 | 结果 |
|---|---|---|
| 核心交互候选d12cdbb9… | 3项正常字号+1项完整App导航+3项两倍字号 | 7/7，无失败；完整导航耗时262.74秒 |
| 最后文案候选8b25f4a9… | 正常字号3项、两倍字号3项（相同测试APK/断言） | 6/6，无失败/跳过；没有把旧候选导航继承成该包完整导航已跑 |

最后候选APK仅在build/usability-20261024/baseline-build/app/outputs/apk/release/app-release.apk，20,603,956字节，SHA-256为`8b25f4a9e5c233eb0bfce4ea2efbd3d3a52f6b69a52ce21cb435d84631fc5ef5`。每次实跑前后都直接读装机base.apk，摘要相同；测试APK前后均为上述c3a13fe4…固定身份。未改dist，不对外发布该候选。

最后候选产品输入214文件，构建前后指纹均`4fc7d137cf3900212a8860af174e4d3d51a290c66aff776151187d695d3c7f83`，最后assembleRelease/lintVitalRelease成功。这里只运行必要设备回归，没有重跑整套JVM或完整lint，不继承旧结果。

按原始状态码和逐例身份独立复算：本轮8/8份日志、22/22次执行、遗漏0；保留7次历史失败（初次夹具3、最终对照3、中间筛选未进视口1），最终包采信6次成功。详情与原始日志SHA见evidence.json；汇总本身不是原始证据。复算读取rows.log，核SHA后用check_output(raw.decode('utf-8'),casesExpected)及独立正则`^INSTRUMENTATION_STATUS_CODE:\s*(-?\d+)\s*$`数终态0/-1/-2/-3/-4，核对casesRead/failedCases；只汇总selectedForFinalApk行才是最终6次。

截图均在build/usability-20261024：before-final/{results,filter,copy}.png为2.0.23对照；polish-normal-final/filter.png及polish-font2-final/{results,filter,copy}.png为最后候选。已实际查看结果落点、任务可见、状态去重、缺口文案移除与原生复制菜单。截图有Android剪贴板浮层，内容来自本轮合成夹具；页面夹具使用标准色板，并不代表正式App全局主题/状态栏视觉验收。

## Git、资源与未验项

核心修复已分批推送：2aeb94dd0bfc9ba6219b0c91712d0d7e7cdef00f（正常/大字号及导航7次）；文案清理和本页为后续收口批。最终分支头以git rev-parse task/device-compatibility-20261023和git ls-remote origin refs/heads/task/device-compatibility-20261023核SHA，回执给实际值。共享检出的源码仍保留本线改动，但都在本线任务分支备份；中心集成时不要当作未知改动或代提其他线文件。

资源收尾仅恢复并关闭本线5790模拟器；保留build内证据/候选和自有Q:AVD别名，未停止5782或清理他人锁/缓存。无额外clone、worktree或后台Agent。

备份快照与上述测试范围已交付，**没有正式发版**。真机、真实学习速度/七天观察、完整TalkBack、API36本轮补丁均未验。完整导航的262.74秒包含建计划、收尾重排与测试等待，不能当作点击响应p50/p95，也不能直接归因本次改动；建计划与重排的独立响应时间仍应另采样。首页说明/鼓励卡的信息密度仍高，本轮没有大改页面结构；不声称全App所有手感问题已消失。
