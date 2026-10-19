# 1.7.11 独立正式包验收

本组脚本独立于本目录原有的 Grok 复测说明。目标是已交付1.7.11 / 20，SHA-256 `12f004d7ef389bc8e3321de67222e37ad09e82c8e440c13db6860ce493253222`。

- `prepare_acceptance.py` 冻结当前正式包、源码与对应release编译API，在 `F:/yanxu-acceptance-1711-20261019` 生成仅含测试的工程。要求对应的release编译类、本机SDK/JDK17与Gradle依赖已具备；现存工程不会被覆盖。
- 原55个场景从Git提交 `596ddd7`读取，在外部副本里做明确夹具适配，不修改 `tools/audit_1710/` 或旧证据。适配清单写入 `baseline.json`：真实覆盖改为正对照+无匹配稿负对照，页码变化改为真实换小节的过期场景，首测统计夹具先绑合法卷，缺卷按钮允许隐藏且显示准备状态，计时主按钮验证实际暂停。
- 新场景在 `Acceptance1711RepositoryTest.kt`、`Acceptance1711UiTest.kt`，覆盖实际内容变化、目录错配、错草稿提交、完整任务覆盖、每周词汇、旧指纹受保护草稿、满分历史回显、未知题号0题收尾、当日录词配题。
- 本轮另建 `yanxu-verify1711` / Android13 / 端口5558。不要使用或清空 Grok 留下的5556，也不要修改共享 `yanxu-test`、用户手机。测试会清空本组专用模拟器的App合成数据。
- 固定测试日2026-10-19。修改测试日、课表、预算或资产会改变排程和覆盖数量；不要复用原数字当新结果。

```powershell
python tools/audit_1711/prepare_acceptance.py
# 使用JDK17，在外部工程执行 :app:assembleDebugAndroidTest。
python tools/audit_1711/run_acceptance.py
python tools/audit_1711/summarize_acceptance.py
```

最终64个唯一场景按每类最后一份日志统计，重复运行不累计。保留旧55个场景的行为目标；不是要求未经适配的旧测试字节全部通过。新增目标断言会失败，因此运行脚本退出成功只说明收集完成，不能据此声称产品全通过。

录词场景首次坐标脚本误点了键盘/底栏遮挡下的计时入口；该超时已排除。最终场景填写真实表单后调用保存按钮的 `OnClick` 语义操作，验证实际保存、重排和绑定的数据流。它不能证明此长表单的触摸几何已验收。其他新增完成、历史入口及原界面回归有按钮操作。旧指纹场景是受控数据格式回放，不是完整的两版APK覆盖安装实测。

原始证据在 `_review/acceptance-1.7.11-2026-10-19/`（被Git排除）。共享摘要、合成数据与截图在 `requirements/evidence/1.7.11-independent-acceptance/`；解读见 `requirements/acceptance-review-1.7.11.md`。原始测试APK随补充场景更新，最终保留的是复现用测试产物，目标App始终使用同一冻结正式包。

复测修改也执行 `GIT_WORKFLOW.md`，仓库 https://github.com/ch15-55/learn-app ：核对分支、origin与现有暂存/工作区，修改前checkpoint，按批次提交，完成后推送并核对SHA；遵守 `.gitignore`，不上传密钥、私人学习数据和缓存，不强推、不覆盖其他人的工作。交付注明分支、提交SHA、推送结果和实际检查，失败如实说明。
