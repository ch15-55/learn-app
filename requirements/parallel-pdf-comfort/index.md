# 离线 PDF 阅读手感与位置恢复 — 证据索引（并行 C 线）

| 交付物 | 路径 |
| --- | --- |
| 验收报告 | `requirements/parallel-pdf-comfort/acceptance.md` |
| 设备测试（P01–P04） | `app/src/androidTest/java/cn/yanxu/study/ParallelPdfReadingComfortTest.kt` |
| 纯逻辑单测 | `app/src/test/java/cn/yanxu/study/ui/PdfReadingLogicTest.kt` |
| 纯逻辑独立跑法 | `requirements/parallel-pdf-comfort/run-logic-test.sh` |
| 截图证据 | `requirements/parallel-pdf-comfort/evidence/` |

## 被测对象与设备

| 项 | 值 |
| --- | --- |
| 被测包 | 从当前工作区构建的 **debug** 包（含本轮修复）；**不是** `dist/` 里的 2.0.16 正式包 |
| 正式包（未改动） | 2.0.16 / code 59，SHA-256 `4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e` |
| 设备 | `emulator-5760`，AVD `yanxu-par-pdf`（本轮独占） |
| 未接管设备 | `emulator-5762`（AVD `yanxu-live-reflow`，属别线；运行时用 `ANDROID_SERIAL` 限定） |
| 夹具 | 两份用 `PdfDocument` 合成的真 PDF（A/B，各 4 页；A 第 3 页长页，B 第 2 页横向页），经 `Repository.importPdf` 导入 |
| 模型请求 | **0**，不需要 Key |

## 证据一览

| 文件 | 对应场景与状态 |
| --- | --- |
| `parpdf-onboarding-block.png` | 全新安装时停在引导页的实拍（说明本轮夹具必须先把 profile 标记为已引导才能走正式入口） |
| `p01-fitwidth.png` | P01 适宽基准：100% 时整页宽度铺满视区 |
| `p01-zoomed-in.png` | P01 真实双指放大后：缩放 > 100%，画面像素指纹与适宽时不同 |
| `p01-dragged.png` | P01 单指拖动后：画面确实移动 |
| `p01-fitwidth-again.png` | P01 点「适宽」后：缩放回到 100%，指纹与最初适宽时**完全一致**（旧偏移被清除） |
| `p01-drag-clamped.png` | P01 大幅拖动后：视区内仍有页面内容，不是整屏空白 |
| `p01-longpage-top.png` / `p01-longpage-bottom.png` | P01 长页（1200×2400）拖到底部，页尾未被裁掉 |
| `p02-last-page.png` | P02 翻到最后一页：「下一页」禁用 |
| `p02-a-state.png` | P02 A 翻到第 3 页并放大后的状态 |
| `p02-b-state.png` | P02 打开 B：B 从自己的第 1 页、100% 缩放开始（未继承 A） |
| `p02-a-restored.png` | P02 切回 A：恢复 A 的第 3 页与缩放 |
| `p02-reopened.png` / `p02-landscape.png` | P02 关闭重开恢复页码；旋转后不丢视区 |
| `p03-back-to-task.png` | P03 从 PDF 返回后仍在原资料位置，不新增学习记录、不改任务状态 |
| `p03-keyboard.png` | P03 页码键盘弹出时，「跳转」「返回讲解」仍可达 |
| `p03-large-font.png` | P03 系统字号 2.0 倍时翻页与复位按钮仍在屏内可用 |
| `p03-search-hit.png` | P03 搜索命中页预览打开真实命中页并高亮已识别文字 |
| `p04-corrupt.png` | P04 损坏文件给出可理解错误且能返回 |
| `p04-fast-switch.png` | P04 快速连续翻页后关闭、立刻打开另一份资料，没有错页 |
| `p04-fd.png` | P04 反复打开关闭后文件描述符不持续增长 |

> 截图由设备测试在运行中抓取（`uiAutomation.takeScreenshot`），落在应用外部目录
> `Android/data/cn.yanxu.study/files/parpdf/`；本索引里的副本是本轮整理时取回的那一批，
> 均为**合成数据**，不含任何私人材料。

## 本轮真实修复（摘要）

| 编号 | 位置 | 问题 | 修复 |
| --- | --- | --- | --- |
| D1 | `ui/PdfMaterialDialog.kt` | `RGB_565` 传给 `PdfRenderer.render()` 实测抛 `Unsupported pixel format`，PDF 渲染不出来 | 改回 `ARGB_8888` |
| D2 | `ui/PdfPageDialog.kt` | 同上，命中页预览也打不开 | 同 D1 |
| D3 | `ui/PdfMaterialDialog.kt` | 缩放偏移无边界钳制，可拖成整屏空白 | 新增 `clampOffset` |
| D4 | `ui/PdfMaterialDialog.kt` | 缩放围绕手势中心的换算与布局耦合 | 抽出 `zoomOffsetAround` 纯函数 |
| D5 | `ui/PdfMaterialDialog.kt` | 「适宽」与放大态是两套互斥布局 | 统一为单一布局 + `graphicsLayer` |
| D6 | `ui/PdfMaterialDialog.kt` | 越界页码按**请求页**回报，污染阅读进度 | 先规范化再回报 |
| D7 | `ui/PdfMaterialDialog.kt` | 非法页码静默忽略 | 新增 `parsePageInput`，四类错误各有明确文案 |
| D8 | `ui/PdfMaterialDialog.kt` | 描述符异常路径不关闭 | `finally` 兜底 |
| D9 | `ui/PdfMaterialDialog.kt` | 旧位图不回收 | 换页时回收不再显示的那张 |
| D10 | `ui/PdfMaterialDialog.kt` | 迟到渲染结果可能覆盖当前页 | 结果同时校验页码与文件路径 |
| D11 | `ui/PdfMaterialDialog.kt` / `ui/LocalMaterialPanel.kt` | 阅读状态不按资料身份隔离 | 引入 `PdfViewerState` + `materialId` |
| D12 | `ui/LocalMaterialPanel.kt` | 位置只按节点存一份 | 位置键含资料身份；旧按知识点入口保留 |
| D13 | `ui/LocalMaterialPanel.kt` | 打开中的资料用 `remember`，旋转后丢失 | 打开目标用 `rememberSaveable` 一次写入 |
| D14 | `ui/PdfPageDialog.kt` | 渲染失败静默无提示 | 改成三态，失败给中文原因 |
| D15 | `ui/PdfPageDialog.kt` | 命中页与文字资料页码可能不一致 | 新增 `resolveHitPage` |
| D16 | `ui/PdfMaterialDialog.kt` | 键盘弹出时控件可能被挡 | 根布局加 `imePadding()` |
| D17 | `ui/PdfMaterialDialog.kt` / `ui/LocalMaterialPanel.kt` | 关闭阅读器时位置可能还没落盘 | 关闭时立刻交出视区并当场写盘 |

完整说明见 `acceptance.md` 的「发现并修复的缺陷」与「给主线的小型交接清单」。

## 本轮纪律

- 实际模型请求 **0**；不需要 Key。
- **不升版、不改** `VERSIONING.md` / `GIT_WORKFLOW.md` / `AGENTS.md` / `app/build.gradle.kts` / `dist/`；
  不发布 APK。带修复的包交主线统一整合到正式包后补验。
- 未覆盖任何他人未提交改动；编译受阻时是临时移出他人文件、编译后立即放回。
- 只使用本轮独占设备 `emulator-5760`（AVD `yanxu-par-pdf`）。
