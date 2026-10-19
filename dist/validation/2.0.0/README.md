# 2.0.0 本地验收摘要

日期：2026-10-19。构建：release 2.0.0 / versionCode 43。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554）。

## 已执行

- `:app:testDebugUnitTest`：413 项通过，0 失败，0 跳过（57 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 并启动；`dumpsys` 显示 versionCode 43 / versionName 2.0.0。
- **F09 真实设备验收**：
  - `PhoneGuardDeviceTest` 1/1 通过：无障碍服务启用、物理点击、Chrome 拦截、Home/设置拦截、三次计时退出确认与取消重置。
  - `RebootTimerDeviceTest` seed 1/1、真实模拟器重启后 verify 1/1 通过：计时会话总秒数保留、重启后计时清空、无残留任务。
  - 原始命令与结果见 `instrumented-f09.txt`。
- 新增 `MaterialSearchTest` 页码标记用例（C50 补强）已包含在 413 项内。

## 未通过/未执行

- `NavigationTest` 既有失败未运行，未修改、未跳过，不计为通过。
- `PrintPdfDeviceTest`、`PaperExamDeviceTest` 未在 2.0.0 重跑。
- C50 仍缺 PDF 文本层提取/OCR 与页内高亮，保持部分实现。
- 真机 OPPO、Android 16 运行时、TalkBack、大字号、横屏、桌面小组件放置、旧版本升级/ZIP 全回归未验证。

签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
