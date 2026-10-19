# 2.0.2 独立验收探针

结论见 `requirements/acceptance-2.0.2-independent.md`，机器结果见 `requirements/evidence/acceptance-2.0.2/summary.json`。断言表达产品承诺，失败刻意保留，不能改成迎合当前实现的断言。

## 隔离与对象

只对冻结的 **2.0.2/code45 release** 执行；SHA-256 为 `30db7b4d5b505c144a1608c7777c17549636a5680b826ee511762eb42ed8ca32`。本地工作目录 `F:/yanxu-acceptance-202-20261019`，工具中的绝对路径是本次审计配置。

运行器只允许 `emulator-5564` 的 **yanxu-independent1717-delivery** AVD。测试会清空合成数据库、设置合成学习资料；禁止换成私人手机或其他人的模拟器。每次变更操作前核对 AVD 身份，不删除他人锁或数据。

## 重建步骤

1. 保留上述 SHA 的原始 APK 为工作目录 `target.apk`。按审计冻结提交 `9af5922` 用 git archive 导出 `app/`、`gradle/`、Gradle wrapper、根 build/settings/gradle.properties 到独立 `source/`，复制本机 local.properties。不覆盖已存在目录，不从活动开发区拷贝半写入的源码。
2. 将本目录 `Acceptance202DeviceTest.kt`、`Acceptance202CoreTest.kt` 拷入该快照 `app/src/androidTest/java/cn/yanxu/study/`；将两份 `Acceptance202*Test.kt` JVM 文件（Wire、Timetable）拷到 `app/src/test/java/cn/yanxu/study/engine/`。另复制 `tools/audit_1717/Acceptance1717ContractTest.kt` 和 `Acceptance1717UiTest.kt` 到快照 androidTest 目录。
3. 使用项目要求的 JDK17/SDK36，在快照运行 `gradlew.bat --continue :app:testDebugUnitTest :app:assembleDebugAndroidTest`。新增边界存在真实失败时构建返回非零；不要据此声称通过，也不要省略测试。只安装 instrumentation APK，**不要安装快照 debug App**。确认测试签名可测试原 release。
4. 专属 AVD 启动并装好 target.apk 后，从原项目执行 `python tools/audit_202/run_device.py`。它核对 AVD 身份，逐类执行并保存日志，最后拉回安装的 base.apk 校验哈希。
5. 执行 `python tools/audit_202/run_device.py --reboot-timer`，显式运行 seed 单个方法、真实 reboot、verify 单个方法；不能只在同一次开机里运行两阶段。该命令会重新安装测试 APK，不更换目标 release。
6. 从专属 AVD 拉回本次合成证据至工作目录 `device-files/`，运行 `python tools/audit_202/summarize.py` 生成精简报告。当前脚本还引用此次 Gradle 日志文件名，复跑时需对应保存或明确调整；不能把缺证据当作通过。

本次追加及收紧 Core 断言时重建过测试 APK；目标 APK 哈希始终相同。机器摘要里的测试 APK 哈希对应最后一次编译。运行器遇到实际断言失败会返回非零，即使 adb 自身返回 0；失败是本次报告的一部分。

## Git 与版本

本仓库为 https://github.com/ch15-55/learn-app 。遵守根目录 `AGENTS.md`、`GIT_WORKFLOW.md`、`VERSIONING.md`：检查分支、origin、工作区及暂存归属，相关已有修改先 checkpoint；分批提交，推送后核对远端 SHA。不强推，不覆盖他人改动；遵守 .gitignore，不上传密钥、私人学习数据、助手状态、APK 或原始审计缓存。交付写明实际检查、分支、提交和推送结果；失败如实记录。审计不升 App 版本，后续常规更新只递增第三位，第二位只由用户明确授权调整。
