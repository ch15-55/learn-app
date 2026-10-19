# 1.7.10 独立测评复现

这些文件是测评工具，不修改 App 实现。测试中包含对产品预期的断言；失败用于指出问题，不能把整个流程退出成功当成所有测试通过。

- 目标正式包：1.7.10 / 19，SHA-256 `5d96f2ee54166f33109af2c713ff608a19767039a19d2ccad649c3582c43c8da`。
- `prepare.py` 从当前本机 `dist/YanXu.apk` 和 release Kotlin 类生成外部测试工程 `F:/yanxu-audit-1710-20261019`，并冻结源码。必须确认这些类对应上述包；只有 APK 是最终运行目标。工程已存在时拒绝覆盖。
- 需要本机 JDK 17、Android SDK、已缓存 Gradle 依赖及目标包的匹配 release 编译类。Git 不保存 APK、构建缓存和私有本机配置，克隆后不能假设这些前提自动具备。
- 只使用专用 `yanxu-audit172` 模拟器、端口 5556、Android 13。运行前核对设备，备好旧模拟器数据。测试会重置该测试设备的 App 数据，**不要改为用户手机或共享的 yanxu-test**。
- 固定测试日 2026-10-19；原报告测试窗口与摘要中的起点一致。更换测试日时，任务日期和计划统计会改变。

```powershell
python tools/audit_1710/prepare.py
# 在外部工程执行 :app:assembleDebugAndroidTest，构建的是测试 APK。
python tools/audit_1710/run.py
python tools/audit_1710/inspect_drafts.py
python tools/audit_1710/summarize.py
```

`inspect_drafts.py` 读取原审计冻结的 `frozen-drafts`。原始题稿快照与原始仪器日志保存在 `_review/deep-audit-1.7.10-2026-10-19`，被 Git 排除。首次题稿冻结是本轮显式文件复制操作；脚本不会把正在写入的题稿误当成固定快照，也不会改写题目。没有原始快照时，应另建有明确日期和哈希的新快照再评估，不能伪造原报告数字。

以前独立测评的三个类保留 179 命名，是在本版正式包上重跑的回归检查。最终 55 项来自各类的最终一次结果，重复运行不累计。新问题的仓库层场景与真实按钮场景分别说明，不把直接调用接口写成用户已点过。

可共享摘要和四张合成测试截图在 `requirements/evidence/1.7.10-deep-audit/`。完整解读见 `requirements/deep-review-1.7.10-2026-10-19.md`。

复测修改也按 `GIT_WORKFLOW.md` 备份，仓库为 https://github.com/ch15-55/learn-app ：先核对分支、origin 和已有/暂存改动，修改前 checkpoint；分批提交，完成后推送并核对 SHA。遵守 `.gitignore`，不上传密钥、私人学习数据、缓存及本地安装包，不强推或覆盖其他人的工作。交付写明分支、SHA、推送结果与实际检查；失败如实说明。
