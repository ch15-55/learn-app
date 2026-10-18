# 1.7.7 校验说明

本目录只记录这次真实执行的结果。`tools/package_validation.py` 和 `distApk` 没有跑。那个脚本还要求本版的 upgrade、reboot、visual 通过日志，这些日志不存在，没有补写。

| 项 | 值 |
|---|---|
| 文件 | `dist/YanXu.apk`，`dist/YanXu-debug.apk` 为同字节副本 |
| 字节 | 16,889,564 |
| SHA-256 | `7443176536b4b41389e040845ba3f45f0b919de20a76b6e4d32122c69d61a049` |
| 版本 | versionName 1.7.7，versionCode 16 |
| 调试标记 | release 清单没有 `android:debuggable` |
| 签名 | v2、v3 通过；v1 未通过校验。别名 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 `dist/validation/baseline-1.6.0.apk` 相同 |
| 单测 | 163 通过、0 失败、0 跳过。XML 时间 2026-10-18T09:37:12。此后只改了 versionCode/versionName，以及手机管控设备测试的触摸时长。这两处不进入被单测覆盖的产品类 |
| lint | 与正式包同一次构建，0 error，21 warning。报告 `E:\yanxu-build\1219722549\app\reports\lint-results-debug.html` |
| 设备 | emulator-5554，AVD yanxu-test，Android 13 API 33。全量 84 项里 1 项失败（手机管控）；修正测试触摸后单独重跑该条通过。详见整改记录 |
| aapt | 在 ASCII 构建路径上读到 1.7.7（16）。中文 `dist` 路径会把目录名编坏，`aapt` 打不开；`dist` 文件与构建产物 SHA-256 相同 |

签名原文见 `signature.txt`。逐项状态见 `requirements/remediation-1.7.7.md`。
