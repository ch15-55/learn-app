# 1.11.0 本地验收摘要

日期：2026-10-19。构建：release 1.11.0 / code 30。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554）。

## 已执行

- `:app:testDebugUnitTest`：322 项通过，0 失败，0 跳过（36 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 并启动；`dumpsys` 显示 versionCode 30 / versionName 1.11.0。
- `dumpsys appwidget` 已列出 `TodayWidgetProvider`（见 `widget-provider.txt`）。
- 新增 `WidgetTodayTest` 5 项：最早任务、计时任务优先、隐私遮挡、计划外任务不显示、空日不编造。

## 未通过/未执行

- 未把小组件放到桌面，RemoteViews 实际渲染与点击未验证；Provider 注册不等于桌面已通过。
- 本版未重跑 instrumented；上轮 `NavigationTest` 的既有失败未修改、未跳过，也不计为本版通过。
- 未执行真实 DeepSeek 调用、升级/ZIP 回归、重启、TalkBack、大字号、横屏、真机、Android 16。

签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
