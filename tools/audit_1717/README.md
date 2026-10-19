# 1.7.17低复杂度批次独立交付核验

只测试已交付1.7.17/code26，APK SHA-256：`b64c458011ed08c1af486e4500ecce03f463453403e263f97c2d3a383cd4aa56`。不构建正在修改的App源码，不动题稿。测试APK只编译探针，目标API为compile-only，运行逻辑来自冻结的正式APK。

`prepare.py` 只接受全新 `F:/yanxu-acceptance-1717-20261019`，复制已交付包和当前本机release编译类的API签名；后者仅供测试编译，不进入App或测试DEX。需要本机JDK17、SDK、Gradle缓存及对应API类。原始日志/安装包/控件树位于忽略目录 `_review/acceptance-1.7.17-2026-10-19/`。

前段使用本审计沿用的 `yanxu-independent1716` / `emulator-5560`，Android13/API33。另一进程后来在该设备安装code27，发现后停止写入，没有强制降级/卸载/清库；最后C39检查迁至全新 `yanxu-independent1717-delivery` / `emulator-5562`。当前运行器默认且只允许5562，不再操作被占用的5560。本轮不覆盖或清空 `yanxu-audit172` / 5554，不操作用户真机。UI探针会重建**本审计自有5562设备**的合成数据库，不能改serial移到用户手机运行。

```powershell
python tools/audit_1717/prepare.py
# 在独立工程用JDK17执行 :app:assembleDebugAndroidTest --offline。
python tools/audit_1717/run.py
# 已有完整日志时也可定点复验：
python tools/audit_1717/run.py Acceptance1717UiTest#C39_realSystemPickerReadOnlyHealthCheck
python tools/audit_1717/summarize.py
```

首次实际运行的UI完整组为17目标，之后补充C39真实系统选择器为第18目标；`summarize.py`按该次审计的实际日志覆盖关系汇总，不能直接挪用到未来不同测试组合。仓库回归取1.7.16探针中原始6项；该旧文件后来追加的其他测试不在本轮范围，也未声称原23目标全通过。

探针共41个唯一目标：17个行为/存储检查、18个UI场景、6个历史数据保护回归。失败断言保留，重复执行按class+method去重；脚本收集成功不等于测试通过，以日志及summary分类为准。C61未完成其目标路径，列自动化未决，不冒充已复现辅助证据漏洞。

2倍字号仅实测概念卡输入保存。休息提醒使用可控1500秒状态夹具，未实际等待25分钟或证明真机后台行为。C39使用MediaStore创建合成ZIP，再由真实DocumentsUI选取检查；C40只尝试打开系统分享选择器，未发送给任何人。

正式报告见 `requirements/acceptance-review-1.7.17-low-complexity.md`，共享脱敏摘要/合成截图在 `requirements/evidence/1.7.17-independent-delivery/`。不把功能闭环验收数量当成全机型、全异常或整包发布认证。

协作备份按 `GIT_WORKFLOW.md`，仓库 https://github.com/ch15-55/learn-app 。核对分支/origin/工作区，相关已有工作先checkpoint，按明确路径分批提交推送并核对SHA；不上传密钥、手机数据、APK或缓存，不强推、不覆盖他人改动。交付注明实际检查和推送结果，失败如实写尚未推送。
