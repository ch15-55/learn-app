# 2.0.4 深入验收探针

目标是正式包 `2.0.4 / code47`，固定 SHA-256 `3e1b8ef2f57d9e927a4c6b44728c13c6bd36c993870ae38baec8302bb08709bd`。冻结源码为 `4a08464ec9358e5c6a0aa93ce71374efec3d31d8`。不修改 App 实现、题稿、版本或发行清单。

仅使用 **yanxu-independent203-review / emulator-5566**，合成数据。每次设备操作先核对 AVD 名；测试会清合成数据库，`--stages` 还会卸载合成目标、真实覆盖升级并重启模拟器，严禁改成私人手机。所有 AI 生成使用传输替身，未使用有效密钥、没有付费调用。

## 本次运行

本地原始目录：`F:/yanxu-deep-audit-204-20261020`。

- `comprehensive`：124 次测试执行，10 失败。包含初版三项夹具错误与旧脚本失败，不能全部当产品缺陷。
- `corrected`：22 次，8 失败。修正新夹具唯一键，并核对旧脚本的同步、答案和题库假设。
- `final-probes`：14 次，9 失败；其中 8 个产品断言对应 7 类确认问题，另外一个是仍未定性的旧资料入口路径。
- `material-diagnostic`：1 次失败，停在旧首页夹具的主任务等待条件，未执行到材料点击，不能据此断言材料坏了。
- 冻结源码 JVM：445 通过、0 失败、0 跳过。

详见 `requirements/acceptance-2.0.4-deep.md`。这些是定向审计与重复执行次数，不是不同功能数量或产品失败比例。

## 复跑步骤

1. 将上述源码提交用 `git archive` 冻结到独立 ASCII 路径的 `source/`；复制本机 `local.properties`。正式包放在工作目录 `target.apk`，先核对固定哈希。不要构建 debug App 覆盖该正式包。
2. 将本目录 `*.kt` 复制至快照 `app/src/androidTest/java/cn/yanxu/study/`。用 JDK17/SDK36 编译 `:app:assembleDebugAndroidTest :app:testDebugUnitTest`。
3. 本次仅在快照修改了旧测试：`Acceptance202DeviceTest` / `Acceptance202CoreTest` 的 ownedAvd 标签改为本专用 AVD；C09 在原断言前等待所选文案加载；TaskQuizDeviceTest 按当前第5题真实答案核对，去掉硬编码“正确答案：A”。原业务断言仍保留。
4. 旧 ScheduleDeviceTest 曾增加等待、滚动和诊断，仍未完成其路径；没有将其改成通过。Deep1711RepositoryTest 的旧题库标识/范围假设未修复，不作为当前产品缺陷证据。
5. 核对 `run_review.py` 的 WORK、SDK、AVD；只调整本地路径，不改目标哈希/断言来凑通过。运行 `python tools/audit_204_deep/run_review.py --out 新的结果目录名 --stages`。输出目录必须不存在，以免覆盖原始证据。
6. 单独重跑核心边界可用 `--suite Deep204ChatTest --suite Deep204QuizTest --suite Deep204UiTest --suite Deep204CapacityTest`。容量探针可能使合成快照暂时不可读，安排最后运行；其清理只删除合成库。
7. `--stages` 的旧包为本机 `F:/yanxu-acceptance-203-20261019/target.apk`，脚本会核对其固定哈希。升级 seed 在 2.0.3 执行，verify 在覆盖安装 2.0.4 后执行；重启 seed/verify 之间执行真实模拟器 reboot。
8. 运行器记录失败而非吞掉，结束拉回安装的 base.apk 核对仍为该正式包。原始文件留本地；上传前只提取合成证据，并规范文本换行，不改测试结论。

## 版本与 Git

仓库 https://github.com/ch15-55/learn-app 。遵守根目录 `AGENTS.md`、`GIT_WORKFLOW.md`：核对分支、origin、暂存与现有改动，相关已有工作先 checkpoint；分批提交，完成推送并核对 SHA。不得强推、覆盖他人改动或上传密钥、私人学习数据、缓存、APK；交付注明分支、提交、推送结果和实际检查，失败如实写尚未推送。

遵守 `VERSIONING.md`：本轮纯测评不升版，基线 2.0.4 / code47。后续普通正式修复仅增第三位至 2.0.5，versionCode 从最大值递增；中位与首位只由用户明确要求改变。同批重试不反复升版，签名、包名和用户数据保留，未生成与核验 APK 不改发行身份。
