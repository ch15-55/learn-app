# 1.7.12 校验说明

本目录只记录这次真实执行的结果。`tools/package_validation.py` 没有跑。1.7.10 和 1.7.11 的校验目录保持原样。

| 项 | 值 |
|---|---|
| 文件 | `dist/YanXu.apk`，`dist/YanXu-debug.apk` 为同字节副本 |
| 字节 | 17,695,214 |
| SHA-256 | `4199b8bf035e1fb2960bd46f7417e112148a7b9bb45e727e034c9d55827043f9` |
| 文件时间 | 2026-10-19 11:56:39 |
| 版本 | versionName 1.7.12，versionCode 21 |
| 调试标记 | `dumpsys` 的 `pkgFlags` 没有 `DEBUGGABLE` |
| 签名 | v2、v3 通过；v1 未通过校验。别名沿用构建脚本里的 `androiddebugkey`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 1.7.11 相同 |
| 单测 | 204 通过、0 失败、0 跳过。目录 `F:\yanxu-build\743691007\app\test-results\testDebugUnitTest`。XML 时间 2026-10-19 11:54。发生在 versionCode 改成 21 之前 |
| 仪器 | 这一轮没有跑 |
| 正式包安装 | 在 `yanxu-audit172` 端口 5556 上从 versionCode 20 执行 `adb install -r`，没有清数据。拉回的 `base.apk` 哈希与上面相同。`MainActivity` 回到前台，这一段 logcat 没有 FATAL。没有走按钮 |
| aapt | 在 ASCII 副本上读到 1.7.12（21）。中文 `dist` 路径会把目录名编坏，`aapt` 打不开 |
| lint | `lintVitalRelease` 在 `assembleRelease` 中通过。`lintDebug` 本轮没有跑 |

签名原文见 `signature.txt`。逐项状态见 `requirements/evidence/1.7.12-status-matrix.md`。
