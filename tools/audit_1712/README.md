# 1.7.12 独立正式包验收

目标为已交付1.7.12/code21，SHA-256 `4199b8bf035e1fb2960bd46f7417e112148a7b9bb45e727e034c9d55827043f9`。只新增测试与报告，不改App实现。

- `prepare_acceptance.py` 建立全新 `F:/yanxu-acceptance-1712-20261019`，使用本版release编译类生成compile-only API jar，冻结正式包及源文件。要求本机对应编译类、JDK17/SDK和Gradle依赖可用；已有同名工程会拒绝覆盖。
- 原55目标从Git `596ddd7`读取，保留1.7.11独立验收说明里的夹具适配；再加入原9个边界目标、本轮6个仓库边界/正对照和4个UI目标。不修改旧测试、旧哈希或旧证据。
- `Acceptance1712RepositoryTest`检查同材料窄范围错配、当天真实词汇复习配卷、当次书签证据、应用成绩与自评分离、同题号替换卷请求及应用正对照。接口构造的风险不等同普通UI必现。
- `Acceptance1712UiTest`用清空的合成Room数据及默认内置课表，走引导两条路径，从“我的”修改增长增幅并检查起算日，另用真实词汇复习任务测试表单滚动、触摸保存和打开试卷；不是清空用户手机，也不冒充真实双版本草稿升级。
- 设备仅使用此前独立测试的 `yanxu-verify1711`/5558；Grok的5556与共享yanxu-test不清库。运行前确认归属，本组会清空自己的合成数据。
- 固定测试日期2026-10-19。覆盖方案为默认课表/窗口、起步25、日增2、上限180；原55回归可能各自使用专门夹具。引导使用设备实际时间，不能与凌晨起始投影混为同一覆盖统计。

```powershell
python tools/audit_1712/prepare_acceptance.py
# 在外部工程使用JDK17执行 :app:assembleDebugAndroidTest。
python tools/audit_1712/run_acceptance.py
python tools/audit_1712/summarize_acceptance.py
```

运行器退出成功只表示收集完成；以仪器日志的失败目标为准。汇总按每类最后一次完整日志去重，原目标没有因本轮预期变化改弱。测试APK可因新增探针变化，正式目标始终为冻结release；原始产物和分阶段记录保留 `_review/acceptance-1.7.12-2026-10-19/`，精简证据发布到 `requirements/evidence/1.7.12-independent-acceptance/`。

更改这些测试也遵守 `GIT_WORKFLOW.md`：仓库 https://github.com/ch15-55/learn-app ，先核对分支/origin/已有改动与暂存区，相关工作修改前checkpoint，分批提交、推送并核对SHA。不上传密钥、私人学习数据、缓存或APK，不强推、不覆盖他人工作；交付注明实际检查和推送状态，失败如实写尚未推送。
