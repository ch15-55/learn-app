# 阅读器使用问题与 OCR 边界修复

2026-10-26；分支 `task/inspect-fix-20261026`，基线 `350e3a1`，修改前归属 checkpoint `1955d55`。已测试源码交付，未发布。

## 修复的四个问题

1. **PDF 恢复旧偏移后空白**：Canvas 原先裁剪了源区域，却仍把旧越界偏移加到目标位置，整页可能画出屏幕。现在绘制使用当前视区的合法偏移，并在视区/缩放改变后回报规范化位置，保留页码与缩放。
2. **系统返回未保存阅读位置**：系统返回与“返回讲解”现在在页面就绪时都先回报当前阅读状态，再关闭；加载失败时仍允许直接返回。
3. **长标题挤掉返回按钮**：页头标题使用剩余宽度，保留返回按钮的布局空间；标题仍限制两行并省略。
4. **OCR 错误字段类型异常或假文本**：仅接收字符串 text；对象、数组、布尔、数字、null 都返回 Failure，保留有效长文本的 100,000 字符限制和换行。

## 本轮证据与复算

JDK Temurin 17.0.20.1；直接在原目录 `F:\学习app` 构建，输出 `app/build/`，无副本/worktree、无构建外迁、无并行 Agent。

- 修前设备 **3/3 例失败**：系统返回状态列表为空；旧偏移截图中心是背景色而非 PDF；长标题返回按钮不可见。原始日志 `build/reader-usability-fix-20261026/baseline-device.log`。
- 修前 OCR：**5 例中 1 例失败**，错误对象字段抛 UnsupportedOperationException。日志 `baseline-ocr-tests.log`。
- 修后构建与窄检：`gradlew.bat :app:assembleDebug :app:testDebugUnitTest --tests 'cn.yanxu.study.engine.AiOcrTest' --tests 'cn.yanxu.study.ui.PdfReadingLogicTest' --console=plain` 成功；JUnit XML **2/2 份、19/19 例，失败/错误/跳过 0、遗漏 0**，逐份核对 testcase 数与 tests 属性。日志 `fixed-build-tests.log`。
- 设备为 **API33 合成模拟器** `emulator-5782` / `yanxu-center-final-20261022`，DeviceGuard 核对归属后运行；未清库。测试创建真实合成 PDF，替换 Activity 内容直接验证 PDF 组件，**不冒充完整 App 入口覆盖**。
- 同一设备套件修后 **3/3 例通过**，原始输出 `fixed-device.log` 含 `OK (3 tests)`；附加输出 `device-coverage.log` 覆盖 **4/4 项检查**：真实 PDF 像素、合法位置回报、系统返回保存、长标题返回操作。3 个测试方法不写成 4 个设备用例。
- 同一旧偏移夹具的截图：`before-stale-offsets.png` 为整屏背景，`after-stale-offsets.png` 恢复真实 PDF 颜色；截图在本批 build 目录。像素断言读取真实 Canvas 截图，并非根据状态文字判定。
- debug APK SHA-256：`5317298169d29ef4d2c58db8aa963b391f3dff3205dc6ff955717031d12eecf8`。不是新正式包；`result.json` 保存本轮 XML 与设备结果复算数字。
- `check_repository_hygiene.py --verify-apk`：**6/6 文件、遗漏 0、errors=[]**，现有正式包摘要仍与清单一致。提交前检查实际暂存快照、差异格式与 git_backup_check。

设备复算命令（先构建并在该合成模拟器覆盖安装 debug APK 与 androidTest APK）：

```powershell
& 'F:/android-toolchain/sdk/platform-tools/adb.exe' -s emulator-5782 shell am instrument -w -r -e ownedAvd yanxu-center-final-20261022 -e class cn.yanxu.study.PdfReaderBoundaryDeviceTest cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
```

初次测试构建因 PdfDocument 不支持 use 扩展失败；测试夹具改成 try/finally 关闭资源后重新构建。失败日志 `baseline-build.log` 保留，不计为通过。

## 交接

仅提交本批两处源码、两份测试与文档；开工已有 audit-table 换行差异、未跟踪文档和截图未动。只推当前任务分支，不合 main；远端 SHA 核对见最终回执。无在飞 Agent，结束时关闭本轮启动的模拟器。

未发布、不改版本号、签名、题库或正式发行清单。本轮未执行真机、完整入口链路、全量 JVM、lint 或真实模型；不继承前轮 769 例为本轮验证。
