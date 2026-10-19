# 研序 2.0.2 最终交付（C50 PDF 页 OCR 完成）

日期：2026-10-19。**2.0.2 / versionCode 45**。用户确认从 1.22.0 切换到 2.0.0；2.0.1/2.0.2 为第三位补丁。

## 1. 本补丁完成 C50

- 导入本机 PDF 副本后，可选择页并**明确确认**后发送一页图片给 DeepSeek 视觉模型 OCR。
- OCR 文字按 `[pN]` 页码保存为可搜索文字；搜索命中显示资料名、上下文、页码。
- 点“查看第 N 页”打开渲染页图 + OCR 文字，命中词在 OCR 文字中高亮。
- 未 OCR 的页明确标“不可搜索”；空 OCR 不算成功；OCR 可能出错，不把未识别内容当原文。
- 不做本地 OCR/PDF 文本层提取；依赖显式 AI 请求，费用/能力提示已写明。

## 2. 状态（64 条）

- **64 条全部完成**（26 条前批 + 38 条本阶段）。
- **0 条部分实现；0 条未实现**。
- 6 条否决项 C26 C30 C48 C52 C54 C55 保持不做。
- 逐项清单见 [2.0.0 最终交付](delivery-2.0.0-final.md) 的 64 条表；本补丁将其中唯一的 C50 从“部分”更新为“完成”。

## 3. 验证

| 检查 | 结果 |
|---|---|
| JVM 单测 | **417 / 417 通过，0 失败，0 跳过**（58 类，XML 在 `dist/validation/2.0.2/`） |
| `assembleRelease` + `lintVitalRelease` | 通过 |
| 安装 | 2.0.2 安装到 `yanxu-audit172`；dumpsys code 45 / 2.0.2 |
| F09 | 2.0.0 上 `PhoneGuardDeviceTest` 1/1、真实重启后 `RebootTimerDeviceTest` verify 1/1；F09 代码未变，2.0.2 未重跑 |
| C50 | 代码/搜索/页码跳转路径完成；真实 DeepSeek OCR 和真实 PDF 未执行 |
| 未运行 | `NavigationTest` 既有失败未运行/未修改；`PrintPdfDeviceTest`、`PaperExamDeviceTest` 未在 2.0.2 重跑 |

## 4. APK

- 路径：`F:\学习app\dist\YanXu.apk`（别名 `YanXu-debug.apk`）。
- 字节：**18,690,134**。
- SHA-256：`30db7b4d5b505c144a1608c7777c17549636a5680b826ee511762eb42ed8ca32`。
- 证书 SHA-256：`aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。
- versionCode 45 / versionName 2.0.2；APK 不入 Git。

## 5. 未验证/不能声称

- 真实 DeepSeek 付费调用（F01/F08/C21/C25/C34/C43/C50 OCR）未执行。
- 真机 OPPO、Android 16、TalkBack、大字号、横屏、桌面小组件放置、升级/ZIP 全回归未验证。
- C50 的本地 OCR/PDF 文本层提取未实现；只走显式 AI 页 OCR。
- 历史 instrumented 套件未全部在 2.0.2 重跑；`NavigationTest` 既有失败不计通过。

## 6. Git

- 2.0.2 代码提交：`a1ed56bb4be5014847dfe4ad0144efd68a7e0853`。
- 发行/文档提交与远端 SHA 以最终回复为准。
