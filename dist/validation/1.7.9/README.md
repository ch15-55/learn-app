# 1.7.9 校验说明

本目录只记录这次真实执行的结果。`tools/package_validation.py` 和 `distApk` 没有跑。那个脚本还要求本版的 upgrade、reboot、visual 通过日志，这些日志不存在，没有补写。1.7.8 的校验目录保持原样。

| 项 | 值 |
|---|---|
| 文件 | `dist/YanXu.apk`，`dist/YanXu-debug.apk` 为同字节副本 |
| 字节 | 16,955,101 |
| SHA-256 | `f0f681566b3fc276cc57a7ef39d1a02a14a4160fa6353e81554975682df0e6d8` |
| 版本 | versionName 1.7.9，versionCode 18 |
| 调试标记 | release 清单没有 `android:debuggable` |
| 签名 | v2、v3 通过；v1 未通过校验。别名 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 `dist/validation/baseline-1.6.0.apk` 相同 |
| 单测 | 190 通过、0 失败、0 跳过。XML 时间 2026-10-18T12:27:58（UTC）。含 `FoundationHorizonTest` 27 项。目录 `F:\yanxu-build\743691007\app\test-results\testDebugUnitTest` |
| 设备 | 只跑了 `Horizon178DeviceTest` 1 项，通过。模拟器 yanxu-test(AVD) - 13。XML 时间 2026-10-18T12:47:21（UTC）。跑的是调试仪器包，不是这份正式包 |
| aapt | 在 ASCII 构建路径上读到 1.7.9（18）。中文 `dist` 路径会把目录名编坏，`aapt` 打不开；`dist` 文件与构建产物 SHA-256 相同 |

签名原文见 `signature.txt`。逐项状态见 `requirements/remediation-1.7.9.md`。
