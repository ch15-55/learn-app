# 研序1.7.14：App自身可靠性修复

日期：2026-10-19。按用户最新要求，题目第一版正由另一AI复核，本轮不接入、不生成、不修改题稿或两个题库asset；只修App自身问题。

本轮基于1.7.13继续。其提交`74470e8`及[状态矩阵](evidence/1.7.13-status-matrix.md)已经实现多处功能，但不能把这些代码和单测视作所有按钮流程已验收。本轮只验证以下明确范围。

## 实际修改

| 问题 | 修改 | 验证与边界 |
|---|---|---|
| 备份把未知大小当空文件 | 原先`statSize=-1`、空描述符或读取异常都转成0，随后可能以`wt`打开旧内容。现在只读一字节核对：真正EOF才允许写新空文档；非空/不可读/未知保留旧文件，新备份暂存在应用内并提示另选新文件。取消操作继续抛出取消。 | 单测覆盖未知、空、含0字节、读取异常、关闭资源和取消。设备验证附件缺失时不破坏旧文件，以及正常文件原子替换后可回读；未在厂商SAF提供方上验证。 |
| 补记时间分两次提交 | 原界面先把该日旧记录清零，再单独写新值。改为`Repository.correctSessionTime`一个Room事务，校验任务/日期/数值后一起写入；按钮执行时再次核对该任务计时已暂停。 | 设备验证重复修正不累加、只改目标日期/任务、可归零、未来日期/越界/任务消失不改旧值；注入SQLite写入失败后全部旧值回滚。 |
| 活着的计时服务也因心跳间隔丢时长 | 原先每次flush都用60秒心跳间隔判进程中断，同一服务锁屏休眠后也可能丢掉正常时间。现在只在服务恢复的首轮核对不确定间隔，同一服务后续按单调时钟计时；重启或无效锚点仍拒绝。 | 单测覆盖同一服务长间隔继续计时、进程恢复长间隔不补算、重启/锚点非法拒绝；未做真实锁屏休眠、强杀或重启设备流程。 |

恢复进程的默认心跳检查仍保留；不能确认文件为空时直接拒绝覆盖，并给出重新导出的操作提示。

## 构建与检查

- 版本：**1.7.14 / code23**。源代码修复提交：`d61c010580bee7754a056a597377d8e3fe18ea39`。
- 正式APK：17,746,981字节，SHA-256 `96af9342bbf72d60d6ec752d77e77b2f7c984d9b24cc22eaf47f1f457e0339eb`。`YanXu.apk`与兼容别名字节一致；证书仍为`aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。
- **31项针对性JVM检查通过**：`AppReliability1714Test`6项、`Evidence1713RulesTest`19项、`SessionClockTest`6项；不是全量JVM或旧74目标验收。
- **5项设备检查通过**：`AppReliability1714DeviceTest`，在本组独立`yanxu-verify1711`/5558、Android13/API33上对实际release执行。测试用各自临时Room数据库，未清用户手机或Grok的5556。
- `assembleRelease`及其`lintVitalRelease`通过，未重跑全量`lintDebug`。覆盖安装后拉回`base.apk`，哈希与新正式包相同；MainActivity冷启动成功，不把启动当完整界面验收。
- 初次设备夹具有两处错误：第二任务违反日期/知识点/类型唯一键；备份档案未标完成引导。修夹具后重跑5项全部通过，没有改弱产品断言；原日志留本地。
- 包内两个题目asset与工作区构建输入字节一致，未触发出题、生成或成稿接入。第一版题稿的复核状态与本包交付分开。

精简证据：[summary.json](evidence/1.7.14-app-reliability/summary.json)、[设备日志](evidence/1.7.14-app-reliability/device-tests.txt)、[签名核对](../dist/validation/1.7.14/signature.txt)。原始构建日志、初次夹具失败、旧正式包与拉回包保留在本机`_review/app-reliability-1.7.14/`，不进入Git。

复现核心检查：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.AppReliability1714Test --tests cn.yanxu.study.engine.Evidence1713RulesTest --tests cn.yanxu.study.engine.SessionClockTest :app:assembleRelease :app:assembleDebugAndroidTest
# 在归属明确的专用模拟器，安装同源release与测试APK后：
adb -s emulator-5558 shell am instrument -w -e class cn.yanxu.study.AppReliability1714DeviceTest cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
```

## 仍需继续验证的App流程

下一步优先实际走完成/撤销/更正、计时中断与跨日、导出失败重试和恢复、弹窗旋转/返回的界面链路。当前3处修复不代表其余App问题全部解决；真机、Android16、TalkBack、通知准时性、真实两阶段升级/重启和全量74目标均未新增验证。以前真机覆盖保留，不能算成本版通过。

按`GIT_WORKFLOW.md`分批提交、推送到 https://github.com/ch15-55/learn-app 并核对远端SHA。源码修复与发行记录分开提交，不把未审完题稿或本地APK上传；本轮最终提交和推送结果在交付说明核对。
