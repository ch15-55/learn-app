# 1.7.16独立App验收

冻结目标为正式1.7.16/code25，SHA-256 `f68c1e5e6024175b09d8bda10c71fce6048449e3cc7292f4fd17202617346eb6`。仅新增独立测试、报告和合成证据；题稿与App实现不改。

`prepare_acceptance.py`建立全新`F:/yanxu-acceptance-1716-20261019`，用对应release编译类生成compile-only API jar，并冻结源码/正式包。依赖本机JDK17、SDK、Gradle缓存与对应release类，已有同名工程拒绝覆盖。

设备另建`yanxu-independent1716`/5560，Android13 API33；没有重用或清空Grok正在使用的5558，也没有改5556、用户手机。仅在新AVD上使用合成数据。

- 现有`AppReliability1714DeviceTest`5项、`AppReliability1715DeviceTest`5项、`Horizon178DeviceTest`1项作回归，共11项。
- 新仓库6项：同日较早记录与最新撤销/更正、真正后续记录保护、应用分数与自评分离、同题号替换卷、备份暂存→实际再导出→恢复。
- 新UI6项：完成→撤销按钮，笔记输入/清空/离开/重建，完成弹窗输入重建，真实系统选择器再导出及其旋转重建，一分钟熄屏计时后暂停。
- 系统选择器用真实DocumentsUI/Downloads，辅助功能节点点击保存；不是FileProvider协议用例冒充系统选择器。旋转分支必须检查宿主Activity身份变化。
- 真实屏幕熄灭65秒只证明模拟器该场景，不证明手机深睡、强杀或重启。

```powershell
python tools/audit_1716/prepare_acceptance.py
# 在外部工程使用JDK17执行 :app:assembleDebugAndroidTest。
python tools/audit_1716/run_acceptance.py
# 可定点复测：python tools/audit_1716/run_acceptance.py Acceptance1716UiTest#methodName
python tools/audit_1716/summarize_acceptance.py
```

汇总23个唯一目标，按class+method去重。修正自动化后可以单独重测失败方法，最终日志覆盖原方法结果，不把重跑凑成新目标。运行器退出成功仅表示收集完成，以摘要中失败目标为准。

初始UI夹具未标纸书任务却找纸书字段，后补合法材料；合并卡片中心误点计时按钮，后改未合并标题文字节点；完成后先等事务/排程及界面快照落定再点撤销。系统选择器打开时不强迫ActivityScenario.recreate等待前台恢复，而使用实际旋转并验证宿主重建；读交互窗口避免只看到键盘。上述诊断不计产品失败。

原始证据和测试APK版本在`_review/acceptance-1.7.16-2026-10-19/`；可共享摘要在`requirements/evidence/1.7.16-independent-acceptance/`。本轮没有题稿覆盖验收、全量74目标、全量lint、OPPO/Android16/TalkBack/完整升级重启验收。

维护这些测试也遵守`GIT_WORKFLOW.md`：仓库 https://github.com/ch15-55/learn-app ，先检查分支/origin/已有改动及暂存，相关工作修改前checkpoint，分批提交并推送核对SHA；不上传密钥、私人数据、缓存或APK，不强推、不覆盖他人工作。交付注明实际检查和推送状态，失败如实写尚未推送。
