# 1.15.0 本地验收摘要

日期：2026-10-19。构建：release 1.15.0 / code 34。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554），instrumented 另在 `yanxu-deepseek-gaps`、`yanxu-independent1716` 运行。

## 已执行

- `:app:testDebugUnitTest`：343 项通过，0 失败，0 跳过（41 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 并启动；`dumpsys` 显示 versionCode 34 / versionName 1.15.0。
- **`PrintPdfDeviceTest` 在 3 台 API33 模拟器通过**：生成 PDF ≥2 页、首页渲染非空白（XML 在本目录）。
- 新增 `PrintSheetTest` 4 项：8 题上限与顺序、题目/答案分离、缺订正不编造、裁剪与来源。

## 未通过/未执行

- 未做真实打印机/纸张输出；旧 `NavigationTest` 既有失败未修改、未跳过，也不计为本版通过。
- 升级/ZIP 回归、重启、TalkBack、大字号、横屏、真机、Android 16 未验证。

签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
