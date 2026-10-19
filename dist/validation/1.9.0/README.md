# 1.9.0 本地验收摘要

日期：2026-10-19。构建：release 1.9.0 / code 28。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554）。

## 已执行

- `:app:testDebugUnitTest`：314 项通过，0 失败，0 跳过（34 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 并启动；`dumpsys` 显示 versionCode 28 / versionName 1.9.0。
- 新增 JVM 规则：`GuessMarkerTest`（蒙对标记不改变得分、独立度降级、旧 JSON 兼容）、`ExamBasketTest`（已会排除、空池不补、仅回看）、`ReminderPolicyTest`（避课程、静默时段、只统计计划内任务）。

## 未通过/未执行

- 本版未重跑 connected instrumented；上轮 `NavigationTest` 的既有失败（期待任务类型“理解”，实际生成“基础”）未修改、未跳过，也不计为本版通过。
- 新 UI（F05 每题标记、C24 篮子弹窗、C28 提醒开关/通知）未逐项点验：AVD 被上轮 connected 测试清空后停在引导页。
- 未执行真实 DeepSeek 调用、升级/ZIP 回归、重启、TalkBack、大字号、横屏、真机、Android 16。

签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
