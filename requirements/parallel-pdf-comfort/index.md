# 离线 PDF 阅读手感与位置恢复 — 证据索引（并行 C 线）

| 交付物 | 路径 |
| --- | --- |
| 验收报告 | `requirements/parallel-pdf-comfort/acceptance.md` |
| 设备测试（P01–P04，13 条） | `app/src/androidTest/java/cn/yanxu/study/ParallelPdfReadingComfortTest.kt` |
| 纯逻辑单测（12 条） | `app/src/test/java/cn/yanxu/study/ui/PdfReadingLogicTest.kt` |
| 纯逻辑独立跑法 | `requirements/parallel-pdf-comfort/run-logic-test.sh` |
| 截图证据 | `requirements/parallel-pdf-comfort/evidence/` |

## 结果

| 项 | 结果 |
| --- | --- |
| 设备测试 `ParallelPdfReadingComfortTest` | **13 / 13 通过**（`OK (13 tests)`） |
| 纯逻辑 `PdfReadingLogicTest` | **12 / 12 通过**（独立脚本） |
| 主源码 / 测试源码编译 | 通过（构建里排除别线半成品测试文件，未改动对方文件） |

## 被测对象与设备

| 项 | 值 |
| --- | --- |
| 被测包 | 从当前工作区构建的 **debug** 包（含本轮修复）；**不是** `dist/` 里的 2.0.16 正式包 |
| 正式包（未改动） | 2.0.16 / code 59，SHA-256 `4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e` |
| 设备 | `emulator-5760`，AVD `yanxu-par-pdf`（本轮独占）；1080×2400，density 420，API 35，时区 GMT |
| 未接管设备 | `emulator-5762` / `emulator-5766`（属别线） |
| 构建隔离 | `-Pyanxu.buildRoot=F:/yanxu-build/par-pdf` + `-I skip-other-line.init.gradle` |
| 夹具 | 两份用 `PdfDocument` 合成的真 PDF（A/B，各 4 页；A 第 3 页长页 1200×2400，B 第 2 页横向 1600×900），文字横跨整页宽度，经 `Repository.importPdf` 导入 |
| 模型请求 | **0**，不需要 Key |

## 证据一览

| 文件 | 对应场景与状态 |
| --- | --- |
| `parpdf-onboarding-block.png` | 全新安装停在引导页的实拍（说明夹具必须先把 profile 标记为已引导才能走正式入口） |
| `p01-fitwidth.png` | P01 适宽基准：100% 时整页宽度铺满视区、高度按原始比例 |
| `p01-zoomed-in.png` | P01 真实双指放大到 400%：文字清晰（R4·A…R7·A），不是只剩网格 |
| `p01-dragged.png` | P01 单指拖动后：画面确实移动 |
| `p01-drag-clamped.png` | P01 大幅拖动到底：视区内仍有页面内容，不是整屏空白 |
| `p01-fitwidth-again.png` | P01 点「适宽」后：缩放回 100%，指纹与最初适宽时**完全一致**（旧偏移被清除） |
| `p01-longpage-top.png` / `p01-longpage-bottom.png` | P01 长页（1200×2400）从顶部拖到底部，页尾文字露出、未被裁掉 |
| `p02-a-state.png` / `p02-b-state.png` / `p02-a-restored.png` | P02 资料身份隔离：A 的状态、B 从自己第 1 页开始、切回 A 恢复 |
| `p02-last-page.png` | P02 翻到最后一页：「下一页」禁用 |
| `p02-reopened.png` | P02 关闭后重开，回到关闭前页码 |
| `p02-rebuilt.png` | P02 重建（横竖屏切换）后仍停在原页，不回首页 |
| `p03-back-to-task.png` | P03 从 PDF 返回后仍在原任务；学习记录条数与任务状态前后一致 |
| `p03-keyboard.png` | P03 页码键盘弹出时，「跳转」「返回讲解」仍可达 |
| `p03-large-font.png` | P03 系统字号 2.0 倍时，七个关键按钮都在屏内、未被压成零高 |
| `p03-landscape.png` | P03 横屏（400dp 高）下翻页与「适宽」仍可用 |
| `p03-search-hit.png` | P03 搜索命中页预览打开**真实第 2 页**，已识别文字里的命中词黄色高亮 |
| `p04-corrupt.png` | P04 损坏文件给出可理解错误且能返回，不留旧页假装成功 |
| `p04-fast-switch.png` | P04 关闭 A 后立刻打开 B，B 从自己第 1 页开始，没有错页 |
| `p04-fd.png` | P04 打开→翻两页→关闭一轮后的界面（FD 只记录未判定，见报告第六节） |

> 截图由设备测试在运行中抓取（`uiAutomation.takeScreenshot`），落在应用外部目录
> `Android/data/cn.yanxu.study/files/parpdf/`；本索引里的副本是本轮整理时取回的那一批，
> 均为**合成数据**，不含任何私人材料。

## 本轮真实修复（摘要）

| 编号 | 位置 | 问题 | 修复 |
| --- | --- | --- | --- |
| D1 | `ui/PdfMaterialDialog.kt` | `RGB_565` 传给 `PdfRenderer.render()` 实测抛 `Unsupported pixel format`，PDF 完全渲染不出来 | 改回 `ARGB_8888` |
| D2 | `ui/PdfPageDialog.kt` | 同上，命中页预览也打不开 | 同 D1 |
| D3 | `ui/PdfMaterialDialog.kt` | 缩放偏移无边界钳制，可拖成整屏空白 | 新增 `clampOffset` |
| D4 | `ui/PdfMaterialDialog.kt` | 缩放围绕手势中心的换算与布局耦合 | 抽出 `zoomOffsetAround` 纯函数 |
| D5 | `ui/PdfMaterialDialog.kt` | 「适宽」与放大态是两套互斥布局 | 统一为单一视区模型：100% 即适宽 |
| D6 | `ui/PdfMaterialDialog.kt` | 越界页码按**请求页**回报，污染阅读进度 | 先规范化再回报 |
| D7 | `ui/PdfMaterialDialog.kt` | 非法页码静默忽略 | 新增 `parsePageInput`，四类错误各有文案 |
| D8 | `ui/PdfMaterialDialog.kt` | 描述符异常路径不关闭 | `finally` 兜底，重复关闭不掩盖真实错误 |
| D9 | `ui/PdfMaterialDialog.kt` | 旧位图不回收 | 换页时回收不再显示的那张 |
| D10 | `ui/PdfMaterialDialog.kt` | 迟到渲染结果可能覆盖当前页/资料 | 结果同时校验页码与文件路径 |
| D11 | `ui/PdfMaterialDialog.kt` / `ui/LocalMaterialPanel.kt` | 阅读状态不按资料身份隔离 | 引入 `PdfViewerState` + `materialId` |
| D12 | `ui/LocalMaterialPanel.kt` | 位置只按节点存一份，不同资料会串 | 位置键含资料身份；内置原资料保留旧键 |
| D13 | `ui/LocalMaterialPanel.kt` | 打开中的资料用 `remember`，重建后丢失 | 打开目标用 `rememberSaveable` 一次写入 |
| D14 | `ui/PdfPageDialog.kt` | 渲染失败静默无提示 | 改成 `Loading/Ready/Failed` 三态，失败给中文原因 |
| D15 | `ui/PdfPageDialog.kt` | 命中页与文字资料页码可能不一致 | 新增 `resolveHitPage` |
| D16 | `ui/PdfMaterialDialog.kt` | 键盘弹出时控件被挡；2 倍字号下按钮被挤成零高 | `imePadding()` + 控件区改 `FlowRow` 自动换行 |
| D17 | `ui/PdfMaterialDialog.kt` | 整页按 zoom 直接放大，4 倍时绘制目标 4064×5420，超过常见 GPU 纹理上限（**预防性改动，本轮未复现故障**） | 只绘制视区可见的一块，目标尺寸恒 ≤ 视区 |
| D18 | `ui/PdfMaterialDialog.kt` / `ui/LocalMaterialPanel.kt` | 关闭阅读器时位置可能还没落盘 | 「返回讲解」先交出当前视区再关闭，调用方当场写盘 |

完整说明见 `acceptance.md` 的「发现并修复的缺陷」「一次误判」与「给主线的小型交接清单」。

## 本轮纪律

- 实际模型请求 **0**；不需要 Key。
- **不升版、不改** `VERSIONING.md` / `GIT_WORKFLOW.md` / `AGENTS.md` / `app/build.gradle.kts` / `dist/`；
  不发布 APK。带修复的包交主线统一整合到正式包后补验。
- 未覆盖任何他人未提交改动；别线编译不过的测试文件是在**本轮构建脚本里排除**，未移动/修改对方文件。
- 只使用本轮独占设备 `emulator-5760`（AVD `yanxu-par-pdf`）。
- 调查期加的日志与位图落盘**已全部删除**。
