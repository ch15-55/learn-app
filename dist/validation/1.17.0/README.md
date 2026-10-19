# 1.17.0 本地验收摘要

日期：2026-10-19。构建：release 1.17.0 / code 36。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554）。

## 已执行

- `:app:testDebugUnitTest`：354 项通过，0 失败，0 跳过（43 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 并启动；`dumpsys` 显示 versionCode 36 / versionName 1.17.0。
- 新增 `MathVisualsTest` 6 项：固定函数值、解析切线、割线趋近、黎曼和对照已知积分、无定义点拒绝、显示窗口有限。

## 未通过/未执行

- 本版未新跑 instrumented；高数图 UI 未设备走查。
- 旧 `NavigationTest` 既有失败未修改、未跳过，也不计为本版通过。
- 升级/ZIP 回归、重启、TalkBack、大字号、横屏、真机、Android 16 未验证。

签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
