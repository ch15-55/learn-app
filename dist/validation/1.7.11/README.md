# 1.7.11 校验说明

本目录只记录这次真实执行的结果。`tools/package_validation.py` 没有跑。1.7.10 的校验目录和深度测评证据保持原样。

| 项 | 值 |
|---|---|
| 文件 | `dist/YanXu.apk`，`dist/YanXu-debug.apk` 为同字节副本 |
| 字节 | 17,339,974 |
| SHA-256 | `12f004d7ef389bc8e3321de67222e37ad09e82c8e440c13db6860ce493253222` |
| 文件时间 | 2026-10-19 10:29:08 |
| 版本 | versionName 1.7.11，versionCode 20 |
| 调试标记 | release 清单没有 `android:debuggable` |
| 签名 | v2、v3 通过；v1 未通过校验。别名 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 `dist/validation/baseline-1.6.0.apk` 相同 |
| 单测 | 199 通过、0 失败、0 跳过。目录 `F:\yanxu-build\743691007\app\test-results\testDebugUnitTest` |
| 调试仪器 | `Deep1711RepositoryTest` 5 项通过、0 失败、0 跳过。模拟器 yanxu-audit172(AVD) - 13，端口 5556。XML 时间 2026-10-19T02:27:08（UTC）。这是调试包，不是本正式包 |
| 正式包安装 | 同一份 release 装上 `yanxu-audit172` 端口 5556。`dumpsys` 为 versionName 1.7.11、versionCode 20，`pkgFlags` 没有 `DEBUGGABLE`。`MainActivity` 能启动，logcat 这一段没有 FATAL。没有走按钮路径 |
| aapt | 在 ASCII 副本上读到 1.7.11（20）。中文 `dist` 路径会把目录名编坏，`aapt` 打不开 |
| lint | `lintVitalRelease` 在 `assembleRelease` 中通过。`lintDebug` 本轮没有跑 |

签名原文见 `signature.txt`。逐项状态见 `requirements/remediation-1.7.11.md`。
