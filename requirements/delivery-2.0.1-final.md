# 研序 2.0.1 最终交付（补丁）

日期：2026-10-19。**2.0.1 / versionCode 44**。用户已确认从 1.22.0 切换到 2.0.0；2.0.1 为常规第三位补丁，未改变第二位/第一位。

## 1. 本补丁

- 新增 **C50 照片页 OCR**：在“资料内查找 → 导入”里勾选确认后，可选一页照片发送给 DeepSeek 视觉模型，识别成可搜索文字（带 `[p1]` 页码标记）。
- 明确提示：会发送一页图片、可能产生费用；识别结果可核对；空结果不算成功。
- **仍未实现**：PDF 文本层提取、扫描 PDF 页渲染、页内高亮；因此 **C50 仍是部分实现**。
- 其余 2.0.0 功能未改；F09 设备测试代码未改，未在 2.0.1 重跑，不声称 2.0.1 instrumentation 通过。

## 2. 状态（64 条）

- **63 条完成**：前批 26 条 + 2.0.0 阶段 37 条（逐项见 [2.0.0 最终交付](delivery-2.0.0-final.md)）。
- **1 条部分实现**：C50（已支持文字资料、页码标记、照片页 AI OCR；缺 PDF/OCR 本地能力与页内高亮）。
- **0 条未实现**；6 条否决项 C26 C30 C48 C52 C54 C55 保持不做。

## 3. 验证

| 检查 | 结果 |
|---|---|
| JVM 单测 | **416 / 416 通过，0 失败，0 跳过**（58 类，XML 在 `dist/validation/2.0.1/`） |
| `assembleRelease` + `lintVitalRelease` | 通过 |
| 安装 | 2.0.1 安装到 `yanxu-audit172`；dumpsys code 44 / 2.0.1 |
| F09 | 2.0.0 上 `PhoneGuardDeviceTest` 1/1、真实重启后 `RebootTimerDeviceTest` verify 1/1；2.0.1 未重跑 |
| 未运行 | `NavigationTest` 既有失败未运行/未修改；`PrintPdfDeviceTest`、`PaperExamDeviceTest` 未在 2.0.1 重跑 |

## 4. APK

- 路径：`F:\学习app\dist\YanXu.apk`（别名 `YanXu-debug.apk`）。
- 字节：**18,673,755**。
- SHA-256：`b01e66c33d6d9a7c1d5190a895da442739925b1d7ef393b1e574f9b2ec454891`。
- 证书 SHA-256：`aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。
- versionCode 44 / versionName 2.0.1；APK 不入 Git。

## 5. 未验证/不能声称

- 真机 OPPO、Android 16、TalkBack、大字号、横屏、桌面小组件放置、升级/ZIP 全回归未验证。
- 真实 DeepSeek 付费调用未执行（包括 C50 照片 OCR）。
- C50 PDF 文本层/扫描 PDF 页内高亮未实现。

## 6. Git

- 2.0.1 代码提交：`2f5496881ad1ff00cc3f503170d298ec4c6ac1fc`。
- 发行/文档提交与远端 SHA 以最终回复为准。
