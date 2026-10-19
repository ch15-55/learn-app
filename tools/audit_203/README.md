# 2.0.3 独立复核

结果：445 项 JVM 通过；设备 45 项，39 通过、6 失败。详细结论见 `requirements/acceptance-2.0.3-independent-followup.md`。

本地工作目录为 `F:/yanxu-acceptance-203-20261019`，从 `8512dce` 的源码冻结得到 source，目标为该发行的原始 release，SHA-256 固定在 run_review.py。不要在别人正在修改的 checkout 中编译，不安装自行构建的 debug App 替换正式包。

运行环境为新建的 Android33/google_apis/x86_64/Pixel6 AVD：**yanxu-independent203-review / emulator-5566**。测试会清合成数据库，严禁改成私人真机或其他开发者占用的模拟器。

复跑：

1. 用 git archive 冻结所列源码至独立 source 目录，放置本机 local.properties；原始 release 保存为工作目录 target.apk，先核对哈希。
2. 将本目录 Chat203BoundaryTest.kt 拷入快照 app/src/androidTest/java/cn/yanxu/study/。快照内 Acceptance202DeviceTest/Acceptance202CoreTest 的 ownedAvd 期望只改成上述新 AVD 名，不更改业务断言。
3. 使用 JDK17/SDK36，在快照运行 `gradlew.bat --continue :app:testDebugUnitTest :app:assembleDebugAndroidTest`，确认新增 6 项已编译。只安装 instrumentation APK，与原始 release 签名匹配。
4. 专属 AVD 装好原始 target.apk 后，从原项目执行 `python tools/audit_203/run_review.py`。运行器每次操作前核对 AVD 身份，保存各类结果，拉回 base.apk 复核哈希，收集合成证据。存在断言失败时返回 1，不把 adb 返回 0 当作测试通过。
5. Chat203BoundaryTest 的重试场景通过反射仅替换 ViewModel 的 lazy 客户端为本地传输替身，捕获请求 messages；不接触用户真实 Key、不会发出收费生成请求。

原始日志与 APK 不进 Git。公开精简证据只包含合成材料。遵守 `AGENTS.md`、`GIT_WORKFLOW.md`、`VERSIONING.md`；仓库 https://github.com/ch15-55/learn-app ，检查分支/origin/暂存归属，相关已有修改先 checkpoint，分批提交，结束前推送并核对 SHA。不强推，不覆盖别人改动，不提交密钥、私人学习数据、缓存或 APK；交付说明实际检查及提交/推送结果。审计不升版，后续普通发行只递增第三位，第二位仅由用户明确要求调整。
