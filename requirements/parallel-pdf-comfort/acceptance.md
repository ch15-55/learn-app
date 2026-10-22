# 离线 PDF 阅读手感与位置恢复 — 验收报告（并行 C 线）

本轮只处理**离线 PDF 阅读器**的手感与位置恢复：缩放/拖动/适宽、页码与阅读位置、
返回与布局、失败与资源释放四组场景。

- **本轮实际模型请求 = 0**，不需要 Key，不调用 OCR/联网/AI，也不新增资料平台。
- **本线不升版本、不改 `app/build.gradle.kts` / `VERSIONING.md` / `GIT_WORKFLOW.md` / `AGENTS.md` / `dist/`**，
  不发布 APK。带修复的代码交主线统一整合到正式包后补验。
- 新增测试：`app/src/androidTest/java/cn/yanxu/study/ParallelPdfReadingComfortTest.kt`（设备，13 条）
  与 `app/src/test/java/cn/yanxu/study/ui/PdfReadingLogicTest.kt`（纯逻辑，12 条）。
- 证据索引：`requirements/parallel-pdf-comfort/index.md`；截图在 `requirements/parallel-pdf-comfort/evidence/`。

## 一、被测包与设备身份

| 项 | 值 |
| --- | --- |
| 正式包（`dist/`，**本轮未改动**） | 2.0.16 / code 59，release，SHA-256 `4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e`（`dist/manifest.json`，已用 `sha256sum dist/YanXu.apk dist/YanXu-debug.apk` 核对一致） |
| 源码版本 | 2.0.17 / code 60（`VERSIONING.md`，**排程改造线预留，本线未占位、未发布**） |
| 本轮实际被测的包 | 从当前工作区构建的 **debug** 包（含本轮修复），**不是** `dist/` 里的 2.0.16 正式包 |
| 设备 | `emulator-5760`，AVD `yanxu-par-pdf`（本轮独占，`-e ownedAvd yanxu-par-pdf` 归属守卫已生效）；1080×2400，density 420，Android 15（API 35），设备时区 GMT |
| 其他在线设备 | `emulator-5762` / `emulator-5766` 属别的并行线，**本轮未接管** |
| 构建目录 | 共用 `F:/yanxu-build/<hash>` 会让 `connectedDebugAndroidTest` 的 `resultsDir` 哈希失败，本轮用 `-Pyanxu.buildRoot=F:/yanxu-build/par-pdf` 隔离 |
| 源集隔离 | 别线 `ParallelAiBoundaryAuditDeviceTest.kt` 是半成品、编译不过；用 `-I skip-other-line.init.gradle` 只在本轮构建里排除它，**没有改动对方文件** |
| JDK | 本机 `JAVA_HOME` 指向 JDK 25，工程要求 17，构建显式用 `JAVA_HOME=<jdk-17.0.20.101-hotspot>` |
| 设备内存 | 本线 AVD 原为 1536M，`system_server` 的 activity 服务在连续重跑后丢失（`Service activity: not found`），已把 `hw.ramSize` 调到 3072M、`vm.heapSize` 512M 后稳定 |

> 正式包身份只用于对照。**本轮结论来自 debug 包上的实跑**，不等同于 2.0.16 正式包的行为；
> 主线把修复整合进 release 后需要再补一次 release 验证。

## 二、结果

**设备测试 `ParallelPdfReadingComfortTest`：13 / 13 通过**（`OK (13 tests)`，
`am instrument -w -r -e class cn.yanxu.study.ParallelPdfReadingComfortTest`）。
**纯逻辑 `PdfReadingLogicTest`：12 / 12 通过**（独立脚本，见第五节说明）。

夹具：两份用 `android.graphics.pdf.PdfDocument` 合成的**真 PDF**（各 4 页，每页有唯一页标
`A-PAGE-n` / `B-PAGE-n`、顶部 `TOP-…`、底部 `BOTTOM-…`，文字**横跨整页宽度**，
另有每页位置与颜色都不同的色块；A 第 3 页是长页 1200×2400，B 第 2 页是横向页 1600×900）。
两份都经**仓库真实入口** `Repository.importPdf` 导入，不读也不上传任何私人材料。

### P01 缩放 / 拖动 / 适宽（`p01-*`，4 条）

| 用例 | 断言 | 结果 |
| --- | --- | --- |
| 真实双指缩放与单指拖动改变页面内容且适宽复位 | 双指张开后缩放 > 100% 且**画布像素指纹变化**；单指拖动后指纹再变；点「适宽」回到 100% 且指纹**与最初完全一致** | 通过 |
| 拖动不能把页面拖出视区变成整屏空白 | 连续 14 次大幅上拖后画面稳定（不再随手移动），视区底部仍有深色内容 | 通过 |
| 长页可以拖到底部不被裁掉页尾 | 跳到第 3 页（1200×2400）记指纹 → 拖到底 → 指纹变化 + 视区底部 22% 出现页尾文字 | 通过 |

- 缩放围绕手势中心：`zoomOffsetAround` 按「屏幕坐标 = 内容坐标 × 缩放 + 偏移」换算，
  纯逻辑用例断言「手势中心下那个内容点原地不动」。
- 偏移边界：`clampOffset` 把偏移限制在「内容尺寸 − 视区尺寸」内，页面比视区小时固定为 0。
  **实测值**：400% 时 `offsetY = -3740.67`，正好等于 `-(1354.67×4 − 1678)`。
- 指纹用 `captureToImage()` 直接截视区节点后逐点取样，**不是**只看百分比数字。

### P02 页码与阅读位置（`p02-*`，4 条）

- **边界**：首页时「上一页」禁用、末页时「下一页」禁用（`assertIsNotEnabled`）。
- **非法页码有反馈且不动当前页**：0 → 「页码从第 1 页开始」；超总页数 → 「这份资料共 N 页，没有第 X 页」；
  超长数字 → 「页码最多 6 位」。三种情况下页码不变。
- **只回报真正渲染出来的页**：越界请求先被规范化再回报。
- **资料身份隔离**：A 翻到第 3 页并放大 → 关 A 开 B：B 从自己的第 1 页、100% 开始（指纹与 A 不同）→
  切回 A：回到 A 的第 3 页与原缩放。
- **关闭重开恢复 / 重建不丢视区**：关掉再开回到关闭前页码；横竖屏重建后仍停在原页（不回首页）。

### P03 返回 / 键盘 / 布局（`p03-*`，4 条）

- **返回**：从阅读器返回后仍在原任务，**学习记录条数与任务状态前后一致**（不重开计时、不改完成状态）。
- **键盘**：点页码输入框弹出键盘后，「跳转」「返回讲解」仍可见可点（`imePadding` + 可换行控件区）。
- **2 倍字号 + 横屏**：真实 `settings put system font_scale 2.0` 与 `user_rotation 1`；
  七个关键按钮（上一页/下一页/跳转/放大/缩小/适宽/返回讲解）都存在、在屏内、高度 > 0；
  翻页与「适宽」复位仍然生效。
- **搜索命中页预览**：走「搜索记录」→「资料内查找」→ 输入关键词 → 命中 1 处 →「查看第 2 页」
  → 预览打开**真实第 2 页**（`A-PAGE-2` / `TOP-A-2` / `BOTTOM-A-2`），已识别文字里的命中词**黄色高亮**，
  并明确标注「页图只用于核对位置；OCR 可能出错」。文字索引是本地合成夹具（`savePdfPageText`），
  **不发任何 OCR 请求**。

### P04 失败 / 快速切换 / 资源释放（`p04-*`，2 条）

- **损坏文件**：把导入后的副本改成非 PDF，阅读器给出可理解中文错误（「这份资料打不开…」）并保留「返回讲解」，
  不无限转圈，且**不显示任何“原PDF第”页面**（不留旧页假装成功）。
- **快速连续翻页与切换**：连点 6 次「下一页」后停在有效页；稳定后间隔 1.2 秒两次取指纹**完全一致**
  （迟到的渲染不覆盖当前页）；关掉 A 后再打开 B，B 从自己的第 1 页开始。

## 三、发现并修复的缺陷

| 编号 | 位置 | 问题 | 影响 | 修复 |
| --- | --- | --- | --- | --- |
| D1 | `ui/PdfMaterialDialog.kt` | `Bitmap.Config.RGB_565` 传给 `PdfRenderer.render()` | **实测抛 `IllegalArgumentException: Unsupported pixel format`**，PDF 完全渲染不出来，只显示“打不开” | 改回 `ARGB_8888`（`PdfRenderer` 只接受这一种），注释写明原因 |
| D2 | `ui/PdfPageDialog.kt` | 同上，命中页预览也用 `RGB_565` | 搜索命中页预览同样打不开 | 同 D1 |
| D3 | `ui/PdfMaterialDialog.kt` | 缩放偏移**无边界钳制** | 可把页面拖出视区变成整屏空白，且找不回页面 | 新增 `clampOffset`，偏移限制在内容范围内；页面小于视区时固定为 0 |
| D4 | `ui/PdfMaterialDialog.kt` | 缩放围绕手势中心的换算与 `fillMaxSize` 布局耦合 | 放大后可能跳到无关角落 | 抽出 `zoomOffsetAround` 纯函数，按「内容×缩放+偏移」换算 |
| D5 | `ui/PdfMaterialDialog.kt` | 「适宽」与放大态是**两套互斥布局**（`fillMaxWidth`+`verticalScroll` vs `fillMaxSize`） | 两种状态的页面宽度语义不一致，适宽不等于「宽度铺满」 | 统一为单一视区模型：100% 即适宽，长页用同一套拖动到底 |
| D6 | `ui/PdfMaterialDialog.kt` | 越界页码经 `coerceIn` 渲染，但回报仍按**请求页** | 越界请求污染阅读进度 | 先规范化再回报；对外只给真正渲染出来的页码 |
| D7 | `ui/PdfMaterialDialog.kt` | 非法页码输入（空/0/超范围/超长）静默忽略 | 用户不知道自己输错了 | 新增 `parsePageInput`，四类错误各有明确文案，且不动当前页 |
| D8 | `ui/PdfMaterialDialog.kt` | `ParcelFileDescriptor` 异常路径不关闭；`PdfRenderer` 也会关同一个描述符 | 文件描述符泄漏 | `finally` 兜底关闭一次，重复关闭用 `runCatching` 吞掉 |
| D9 | `ui/PdfMaterialDialog.kt` | 旧位图不回收 | 反复翻页积累内存 | `DisposableEffect` 回收不再显示的那张，正在显示的不动 |
| D10 | `ui/PdfMaterialDialog.kt` | 迟到的渲染结果可能覆盖当前资料/页面 | 快速翻页或换资料时显示错页 | 结果同时校验页码与文件路径，不匹配不写回 |
| D11 | `ui/PdfMaterialDialog.kt` / `ui/LocalMaterialPanel.kt` | 阅读状态不按资料身份隔离 | 换资料会继承上一份的页码/缩放/偏移 | 引入 `PdfViewerState` + `materialId`，状态按资料身份保存 |
| D12 | `ui/LocalMaterialPanel.kt` | 位置记录只按节点存一份（`pdf-page:<nodeId>`） | 不同资料共用一个位置，会串 | 位置键包含资料身份（`pdf-view:<scope>`）；内置原资料保留旧键 |
| D13 | `ui/LocalMaterialPanel.kt` | 打开中的资料状态用 `remember`，重建后丢失 | 旋转后阅读器直接消失 | 打开目标（身份 + 文件路径）用 `rememberSaveable` 保存 |
| D14 | `ui/PdfPageDialog.kt` | 渲染失败/文件缺失时静默无提示 | 用户以为是自己操作错了 | 改成 `Loading / Ready / Failed` 三态，失败给可理解中文原因 |
| D15 | `ui/PdfPageDialog.kt` | 命中页与文字资料记录页码可能不一致 | 预览打开的不是真正命中页 | `resolveHitPage`：命中页优先，其次文字资料记录页，最后 1 |
| D16 | `ui/PdfMaterialDialog.kt` | 键盘弹出时控件可能被挡；大字号下控件被挤成竖排 | 页码输入时「跳转」够不到 | 根布局 `imePadding()`；控件区改 `FlowRow`（2 倍字号下自动换行，按钮不再被压成零高） |
| D17 | `ui/PdfMaterialDialog.kt` | 整页按 `zoom` 直接放大绘制 | 4 倍时绘制目标达 4064×5420，超过常见 GPU 纹理上限，是潜在隐患 | 改为**只绘制视区可见的一块**（源矩形按倍率换算，目标尺寸恒 ≤ 视区） |
| D18 | `ui/PdfMaterialDialog.kt` / `ui/LocalMaterialPanel.kt` | 关闭阅读器时当前视区可能还没落盘 | “刚翻到某页就退出”会丢阅读位置 | 「返回讲解」先 `onStateChanged(view)` 再 `close()`；调用方在 `openTarget==null` 时当场写盘 |

> **D17 的定性**：这是**预防性改动**，不是修复已证实的现场故障。
> 本轮没有在该设备上复现“超大绘制目标导致渲染异常”，改为裁剪绘制是为了让 4 倍放大不依赖 GPU 上限。
> 主线若想保持最小改动，可以只保留 D1–D16，D17 单独评估。

## 四、一次误判（如实记录，避免主线被误导）

调查“4 倍放大后页面上只剩网格线、文字整片消失”时，一度怀疑是 `graphicsLayer` 缩放或 GPU 纹理上限。
实际根因是**夹具设计**：合成页面的文字只画在左侧 x=70 起，双指缩放围绕视区中心后
`offsetX` 变成 -1480，视区落在页面中部，那里本来就只有网格线。

- 证据：把 `PdfRenderer` 渲染出的位图导出（1200×1600）后，文字完整；
  100% 适宽截图里文字也完整。
- 修复：夹具改成文字**横跨整页宽度**（每 300px 一列，页尾文字同样铺开），
  之后 4 倍放大的截图（`p01-zoomed-in.png`）文字清晰可见。

**所以“4 倍文字消失”不是产品缺陷**，报告中不计入缺陷表。

## 五、测试方法上的 6 条修正（实跑中逐条踩出来）

1. **测试数据必须在 Activity 启动之前写好**。`ViewModel.state` 只在 `reconcileSchedule()` 里更新；
   `scenario.recreate()` 会保留 ViewModel，重建后仍是旧快照。若在 `@Before` 里写任务再 `recreate`，
   首页永远看不到它。现在任务在 `@BeforeClass`（compose rule 之前）写入。
2. **测试进程与应用进程的默认时区可能不同**。测试进程的 `LocalDate.now()` 跟着宿主走，
   应用用设备系统时区；夜里跑会差一天。现在用 `date +%Y-%m-%d` 从设备 shell 取“今天”。
3. **跨午夜要重新落日期**。整轮跑十几分钟，任务日期是 `@BeforeClass` 写死的；
   跨过 00:00 后任务变成“昨天”，首页看不到（表现为“点了任务但没进任务页”）。
   现在每个用例前比较 `deviceToday()`，不同就重新写一遍任务。
4. **直接写仓库不会让界面自动刷新**。导入 PDF 后立刻开面板，看到的是旧资料（点开报“文件不在本机”）。
   现在调用应用自己的 `reconcileSchedule()`，并**等界面快照追上数据库**（资料 + 文字索引都算）；
   而且这个刷新只能在**打开面板之前**做——面板打开后再刷新会重排任务、把面板重建掉。
5. **不要用整屏截图 + `boundsInRoot` 取样**。对话框是独立 window，
   `boundsInRoot` 与屏幕坐标之间有固定 inset（实测约 133px），取样会错位。现在用 `captureToImage()`。
6. **翻页瞬间 `pageLabel()` 不能抛异常**。点“下一页”后阅读器会短暂回到渲染中，画布节点暂时不存在；
   原来的 `onFirst().fetchSemanticsNode()` 直接抛错，使 `waitUntil` 失去等待意义。改为返回空串 / -1。

另外两条工程纪律：

- **资料名必须全局唯一**（带时间戳）。每个用例都叫 `合成资料A-0` 时，面板上会同时出现
  “刚导入的”和“快照里还没刷掉的同名旧资料”，测试可能点到已被清理的那份。
- **别只认“标题文本存在”就点**。首页“还差”列表里也有任务标题，但那是纯文字、点不动。
  现在只认 `hasText + hasClickAction` 的可点击任务卡，否则退到「计划」页。

## 六、实际检查与未跑项

**实际跑过的**：

- 设备测试 13 条：**13/13 通过**（上面第二节，逐条列了断言方式）。
- 纯逻辑 12 条：**12/12 通过**。跑法见 `requirements/parallel-pdf-comfort/run-logic-test.sh`。
- 主源码 `:app:compileDebugKotlin`、测试源码 `:app:compileDebugAndroidTestKotlin` 均通过（隔离别线半成品文件）。

**没跑 / 跑不了的（如实记录）**：

1. **release 包未验**：本轮不升版、不发布，`dist/` 里的 2.0.16 没有本轮修复，也没在正式包上复跑。
2. **`:app:testDebugUnitTest` 整个任务跑不了**：排程线正在改 `engine/`（`pinAvoidCourses` 等已被移除但单测未同步），
   `app/src/test` 整个源集编译不过。与本线无关；本线纯逻辑改用独立脚本编译运行，**没有**改动排程线文件。
3. **文件描述符“不泄漏”没有定量验证**：测试与产品同进程，`/proc/self/fd` 里包含测试框架自身
   （截图用的 ImageReader 等）开销。单轮“打开→翻两页→关闭”实测 155 → 198，
   **无法把产品泄漏与框架缓冲分开**，所以本轮只记录不断言。
   已确认的是关闭路径确实执行（`PdfRenderer.use` + `finally`）与位图回收后继续翻页不崩溃。
   **多轮斜率测量未做**。
4. **TalkBack 未实际启用**：只做了语义树断言（无障碍名称、可点击、可用状态），**不声称读屏验证通过**。
5. **未做性能 p50/p95 声明**：没有基准测量，**不宣称性能达标**。
6. **搜索命中页预览**用的是本地文字索引合成夹具（`savePdfPageText`），**没有**走真实 OCR（那需要 Key 与模型请求）。

## 七、给主线的小型交接清单

### 改动文件

| 文件 | 性质 | 说明 |
| --- | --- | --- |
| `app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt` | 产品 | 阅读器重写：视区模型、缩放/拖动边界、页码校验、资源释放、错误态、键盘与大字布局、可见区裁剪绘制 |
| `app/src/main/java/cn/yanxu/study/ui/PdfReadingLogic.kt` | 产品（新增） | 纯逻辑：页码规范化、缩放/偏移边界、位置编解码（零 Android/Compose 依赖） |
| `app/src/main/java/cn/yanxu/study/ui/PdfPageDialog.kt` | 产品 | 命中页预览：真实命中页解析、三态错误、位图回收 |
| `app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt` | 产品（小改） | 位置/视区按资料身份隔离；新增「本机导入的 PDF 资料」的阅读入口 |
| `app/src/test/java/cn/yanxu/study/ui/PdfReadingLogicTest.kt` | 测试（新增） | 纯逻辑单测 12 条 |
| `app/src/androidTest/java/cn/yanxu/study/ParallelPdfReadingComfortTest.kt` | 测试（新增） | 设备测试 P01–P04 共 13 条 |

### 需要主线在 release 包上补验的项

1. release 包上重跑 `ParallelPdfReadingComfortTest`（`-Pandroid.testInstrumentationRunnerArguments.class=cn.yanxu.study.ParallelPdfReadingComfortTest`）。
2. 确认 `dist/manifest.json` 的版本号与 SHA-256 在主线统一发版后更新（**本线未改**）。
3. 确认 `PdfMaterialDialog` 的新签名（`file/materialId/initialState/close/onStateChanged/title`）
   在主线没有第二个调用点需要跟着改（当前只有 `LocalMaterialPanel.kt` 一处）。
4. 若主线不想承担 D17 的改动面，可以回退成 `Image` + `graphicsLayer` 缩放：
   本轮已验证那条路径在 100% 与 400% 都能正确出图，“4 倍文字消失”是夹具问题。
   D1–D16 与 D17 互相独立。

### 范围外的问题（只给位置与复现，交主线处理）

| 位置 | 问题 | 复现方式 |
| --- | --- | --- |
| `app/src/main/java/cn/yanxu/study/engine/`（排程线正在改） | `pinAvoidCourses` 等符号已被移除，但 `app/src/test/java/cn/yanxu/study/engine/` 的单测未同步，导致 `:app:testDebugUnitTest` 整个源集编译不过 | `./gradlew :app:compileDebugUnitTestKotlin` |
| `build.gradle.kts:13` | 并行线共用 `F:/yanxu-build/<hash>`，`connectedDebugAndroidTest` 的 `resultsDir` 哈希会失败 | 两个任务同时写同一构建目录时；可用 `-Pyanxu.buildRoot=...` 隔离 |
| 本机 `JAVA_HOME` | 指向 JDK 25，工程要求 JDK 17，直接 `./gradlew` 会以 `25.0.1` 报错 | 不带 `JAVA_HOME` 覆盖直接构建 |
| 本线 AVD `yanxu-par-pdf` | 原 1536M 内存下连续重跑会让 `system_server` 的 activity 服务丢失（`Service activity: not found`，`am instrument` 报 `IActivityManager` NPE） | 长时间连续跑设备测试；已把该 AVD 调到 3072M |

## 八、纪律自查

- **禁止本地项目副本**：全程只在 `F:\学习app` 原地工作，未复制/克隆/镜像任何项目副本。
- **版本**：本线**不升版本**，未改 `VERSIONING.md` / `GIT_WORKFLOW.md` / `AGENTS.md` / `app/build.gradle.kts` /
  `dist/`；未生成也未伪造任何 dist 版本或哈希。
- **模型请求**：本轮实际模型请求 **0**，不需要 Key。
- **他人改动**：排程线、题稿线的未提交改动一律**未覆盖、未 reset、未 clean**；
  别线编译不过的测试文件是**在本轮构建脚本里排除**，没有移动或修改对方文件。
- **设备**：只使用本轮独占的 `emulator-5760`（AVD `yanxu-par-pdf`）；其他在线设备属别线，未接管。
- **临时诊断代码**：调查期间在 `PdfMaterialDialog.kt` 里加过手势/提交日志与位图落盘，
  **已全部删除**（当前文件不含 `Log.d`、不含诊断落盘）。
- **Git**：本线文件单独提交，见 `index.md` 的提交信息。
