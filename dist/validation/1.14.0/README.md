# 1.14.0 本地验收摘要

日期：2026-10-19。构建：release 1.14.0 / code 33。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554）。

## 已执行

- `:app:testDebugUnitTest`：339 项通过，0 失败，0 跳过（40 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 并启动；`dumpsys` 显示 versionCode 33 / versionName 1.14.0。
- 新增 `TaskSwapTest` 4 项：跨日交换、已完成/学习中/有学习记录拒绝、课程冲突、手动挪动保护。

## 未通过/未执行

- 本版未重跑 instrumented；上轮 `NavigationTest` 的既有失败未修改、未跳过，也不计为本版通过。
- 换科对话框未逐项点验；真实 DeepSeek 调用未执行。
- 升级/ZIP 回归、重启、TalkBack、大字号、横屏、真机、Android 16 未验证。

签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
