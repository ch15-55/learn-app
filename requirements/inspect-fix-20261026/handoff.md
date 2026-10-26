# 桌面卡片连续点击修复

2026-10-26；分支 `task/inspect-fix-20261026`；基线 `f50a2e8`。这是已测试的源码修复，未发布；正式 APK、版本号、签名与发行清单未改。无 Agent 派工。

## 问题与修复

`YanXuRoot` 的 `widgetConsumed` 在整个 Activity 生命周期内只会从 false 变成 true。首次卡片跳转后，`MainActivity.onNewIntent` 收到的后续请求被旧标记拦住；即使点击不同任务也不能导航。

消费标记现在按请求任务重置；导航成功后通过回调清空 Activity 的待处理请求，并移除 Intent 中的旧任务参数。后续同任务点击能重新进入，不重开计时会话；新任务能切换，页面重建不重放旧入口。保留导航图就绪检查与既有任务计时策略。

## 本轮验证

- JDK：Temurin 17.0.20.1；直接在原仓库构建，输出 `app/build/`，无副本、worktree 或 buildRoot 外迁。
- `gradlew.bat :app:assembleDebug :app:testDebugUnitTest --tests 'cn.yanxu.study.ui.*' --console=plain` 成功。JUnit XML 独立读取 **6/6 类、41/41 例，失败/错误/跳过 0，遗漏 0**；逐份核对 testcase 数与 XML tests 数一致。原始日志 `build/inspect-fix-20261026/fixed-build-tests.log`。
- `gradlew.bat :app:assembleDebugAndroidTest --console=plain` 成功，日志 `build/inspect-fix-20261026/final-test-build.log`。
- API33 合成模拟器 `emulator-5782`，AVD `yanxu-center-final-20261022`；DeviceGuard 核对归属后才准备独立合成数据。未操作真机或私人档案。
- 新增设备用例 **1/1 通过**，原始输出含 `OK (1 test)`；断言覆盖 **5/5、遗漏 0**：同任务重进、不同任务切换、同任务计时会话保持、笔记页重建不跳回、两项任务身份保持。原始日志 `build/inspect-fix-20261026/final-device.log`、`final-coverage.log`。这是 1 个设备用例中的 5 项检查，不写成 5 个设备用例。
- 测试对象为 debug APK，SHA-256 `bf763953c4eb2b6a178304559378860352838aaa90531d39e61b1ee749e2d55e`；不是新正式包。
- `python tools/test_repository_hygiene.py` **9/9**；`python tools/test_user_observation.py` **8/8**。
- `python tools/check_repository_hygiene.py --verify-apk`：**6/6 文件，遗漏 0，errors=[]**，现有正式 APK 与清单摘要一致。

设备复算命令（先构建、在该合成模拟器覆盖安装 debug APK 与 androidTest APK）：

```powershell
& 'F:/android-toolchain/sdk/platform-tools/adb.exe' -s emulator-5782 shell am instrument -w -r -e ownedAvd yanxu-center-final-20261022 -e class cn.yanxu.study.WidgetNavigationDeviceTest cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
```

旧代码负例已实跑：`baseline-device-rebuilt.log` 在返回首页、再次点击同任务卡片后的 `waitPage("task/{id}")` 超时，首次打开与计时正常；该失败位置在后续夹具修改之前的公共流程内。

早期调试失败未计为通过：首次测试 APK 未含新类；随后补齐懒列表滚动定位，并为合成档案预先保存学习主线，避免启动初始化重排删除未开始的第二项任务。日志分别保留在 `baseline-device.log`、`fixed-device.log`、`fixed-device-lazy.log`。最初裸跑 `package_validation.py --check-only` 因缺必要参数退出，未作为门禁通过；本轮不发版，不复用历史发行验收。

## 交接

改动仅为两处产品源码、新设备测试与本批文档。开工前已有 audit-table 修改和其他未跟踪文档、截图均未改写、清理或提交。修改前归属 checkpoint 为 `75a405b`。推送与远端 SHA 核验见本轮最终回执；只推任务分支，不合 main。

无在飞 Agent。真机、Android16、正式 release 包回归及全量测试未执行；不据此宣称全项目无问题。接手可直接复算上述窄检；如需发布，再按 VERSIONING.md 与发行门禁执行。
