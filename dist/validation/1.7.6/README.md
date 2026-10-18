# 1.7.6 校验说明

本目录只记录这次真实执行的结果。`tools/package_validation.py` 和 `distApk` 没有跑。那个脚本还要求本版的 upgrade、reboot、visual 通过日志，这些日志不存在，没有补写。

| 项 | 值 |
|---|---|
| 文件 | `dist/YanXu.apk`，`dist/YanXu-debug.apk` 为同字节副本 |
| 字节 | 16,856,794 |
| SHA-256 | `7b1d3a08e103d349dc5551cdebd5b24ca28c9425560e4bc3bbdbd90ee886b94a` |
| 版本 | versionName 1.7.6，versionCode 15（manifest 里 `0xf`） |
| 调试标记 | release 清单没有 `android:debuggable` |
| 签名 | v2、v3 通过；v1 未使用。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 `dist/validation/baseline-1.6.0.apk` 相同 |
| 单测 | 153 通过、0 失败。XML 时间 2026-10-18 15:59。此后只改了手机管控的主题 Flow 记忆和书签设备测试的点击方式，正式包在 16:03 重新编译 |
| lint | 2026-10-18 16:03:48，0 error，21 warning |
| 设备 | emulator-5554，AVD yanxu-test，Android 13 API 33 |

签名原文见 `signature.txt`。逐项状态见 `requirements/remediation-1.7.6.md`。
