# 1.7.10 校验说明

本目录只记录这次真实执行的结果。`tools/package_validation.py` 和 `distApk` 没有跑。那个脚本还要求本版的 upgrade、reboot、visual 通过日志，这些日志不存在，没有补写。1.7.9 的校验目录保持原样。

| 项 | 值 |
|---|---|
| 文件 | `dist/YanXu.apk`，`dist/YanXu-debug.apk` 为同字节副本 |
| 字节 | 16,971,491 |
| SHA-256 | `5d96f2ee54166f33109af2c713ff608a19767039a19d2ccad649c3582c43c8da` |
| 文件时间 | 2026-10-18 22:58:26 |
| 版本 | versionName 1.7.10，versionCode 19 |
| 调试标记 | release 清单没有 `android:debuggable`。已安装包 `dumpsys` 标志没有 `DEBUGGABLE` |
| 签名 | v2、v3 通过；v1 未通过校验。别名 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 `dist/validation/baseline-1.6.0.apk` 相同 |
| 单测 | 193 通过、0 失败、0 跳过。XML 时间 2026-10-18T14:57:04 至 2026-10-18T14:57:07（UTC）。含 `FoundationHorizonTest` 30 项，时间 2026-10-18T14:57:05。目录 `F:\yanxu-build\743691007\app\test-results\testDebugUnitTest` |
| 调试仪器 | `Round1710RepositoryTest` 5 项、`Round1710UiTest` 1 项，共 6 项通过。模拟器 yanxu-test(AVD) - 13。XML 时间 2026-10-18T14:19:23（UTC）。早于次日占用修复，不覆盖那次修复 |
| 正式包走查 | 同一模拟器先卸调试包再安装这份 release。走过更新全程基础计划、重启、周三休息、部分完成、次日续学、导出，以及 290 项子集的导入。全休被受保护的续学拒绝。没有装到 OPPO |
| aapt | 在 ASCII 副本上读到 1.7.10（19）。中文 `dist` 路径会把目录名编坏，`aapt` 打不开 |
| lint | `lintVitalRelease` 在 `assembleRelease` 中通过。`lintDebug` 本轮没有跑 |

签名原文见 `signature.txt`。逐项状态见 `requirements/remediation-1.7.10.md`。
