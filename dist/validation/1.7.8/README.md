# 1.7.8 校验说明

本目录只记录这次真实执行的结果。`tools/package_validation.py` 和 `distApk` 没有跑。那个脚本还要求本版的 upgrade、reboot、visual 通过日志，这些日志不存在，没有补写。1.7.7 的校验目录保持原样。

| 项 | 值 |
|---|---|
| 文件 | `dist/YanXu.apk`，`dist/YanXu-debug.apk` 为同字节副本 |
| 字节 | 16,955,098 |
| SHA-256 | `c28089041ce4888d82c2bb9ced0219e036f85d4b0c2398bd96f270f9d42fa4f7` |
| 版本 | versionName 1.7.8，versionCode 17 |
| 调试标记 | release 清单没有 `android:debuggable` |
| 签名 | v2、v3 通过；v1 未通过校验。别名 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 `dist/validation/baseline-1.6.0.apk` 相同 |
| 单测 | 183 通过、0 失败、0 跳过。XML 时间 2026-10-18T11:02:02。含 `FoundationHorizonTest` 20 项。正式构建时该任务为 UP-TO-DATE |
| lint | 与正式包同一次构建，0 error，21 warning。报告 `E:\yanxu-build\1219722549\app\reports\lint-results-debug.html` |
| 设备 | 本版没有跑模拟器，也没有称为真机。全程页没有点过 |
| aapt | 在 ASCII 构建路径上读到 1.7.8（17）。中文 `dist` 路径会把目录名编坏，`aapt` 打不开；`dist` 文件与构建产物 SHA-256 相同 |

签名原文见 `signature.txt`。材料范围见 `requirements/foundation-scope-1.7.8.md`。逐项状态见 `requirements/remediation-1.7.8.md`。
