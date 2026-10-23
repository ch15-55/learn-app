# 当前可执行的设备兼容性与学习闭环核验

用户授权：开始完成当前可做的真机/模拟器兼容性、学习闭环和真实使用准备工作。当前仅有他线Android13模拟器，未连接真机。
分支：`task/device-compatibility-20261023`，起点`4bc2105`。共享检出保持原分支；自有改动以build内独立Git索引提交。

| 路径 | 负责线 | 状态 |
|---|---|---|
| `requirements/device-compatibility-20261023/` | 设备兼容核验线 | 所有权、精简证据与交接 |
| `tools/check_device_compatibility.py`、`tools/test_device_compatibility.py` | 设备兼容核验线 | 自有设备证据采集及校验，按需新增 |
| `app/src/androidTest/java/cn/yanxu/study/NavigationTest.kt` | 设备兼容核验线 | 旧测试适配软键盘与紧凑首页；不改产品行为和完成/复习断言 |
| `app/src/main/java/cn/yanxu/study/ui/Components.kt`中subjectNames、`app/src/test/java/cn/yanxu/study/SubjectNamesTest.kt` | 设备兼容核验线 | 修复模拟器截图复现的周末任务科目显示null，仅补weekend映射及对应回归 |
| `build/device-compatibility-20261023/` | 设备兼容核验线 | 本线AVD、日志、截图与临时工具，不提交 |

App源文件只改上表subjectNames范围，新增缺陷先定点核对归属再登记。其他线题稿、统计工具和发行清单不改，不使用或清理他线emulator-5782。无相关已有改动需checkpoint；不创建项目副本、clone或worktree，不启动Agent。

2026-10-24补记：NavigationTest仅在两条已收口历史线登记，当前磁盘无相关diff、无Gradle构建进程；本线接手上表测试适配。初次两倍字号失败是旧测试等待紧凑布局不显示的标题；首次常规字号失败是实体键盘环境仍弹软键盘导致点击未命中。原始失败日志保留，不改App消除测试失败。

TalkBack冒烟截图发现正式包周末任务页显示“null / 周末拓展”；Components.kt未找到其他ownership登记、无已有diff，核对是subjectNames漏掉weekend。新增映射补丁交中心集成，不改发行清单、版本号或正式APK，不把正式包验证继承给补丁。
