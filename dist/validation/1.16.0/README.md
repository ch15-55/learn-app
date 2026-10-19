# 1.16.0 本地验收摘要

日期：2026-10-19。构建：release 1.16.0 / code 35。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554）；instrumented 另在 `yanxu-deepseek-gaps`、`yanxu-independent1716` 运行。

## 已执行

- `:app:testDebugUnitTest`：348 项通过，0 失败，0 跳过（42 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 并启动；`dumpsys` 显示 versionCode 35 / versionName 1.16.0。
- 新增 `PaperExamTest` 5 项：分值/自评、时长与分数校验、摘要不预测、默认题组、活动整卷指向。
- `PaperExamDeviceTest`：**2/3 台通过**（audit172、independent1716），验证 25/30、考试记录、任务完成、无掌握尝试、无小测绑定；`deepseek-gaps` 在运行中应用包被环境移除（signal 9，无 FATAL），记为失败。
- PDF `PrintPdfDeviceTest` 证据见 `dist/validation/1.15.0/`（3/3 通过）。

## 未通过/未执行

- 未做真实纸笔整卷流程与打印机输出；旧 `NavigationTest` 既有失败未修改、未跳过，也不计为本版通过。
- 升级/ZIP 回归、重启、TalkBack、大字号、横屏、真机、Android 16 未验证。

签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
