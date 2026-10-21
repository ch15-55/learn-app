# 离线 PDF 阅读手感与位置恢复 — 验收报告（并行 C 线）

本轮只处理**离线 PDF 阅读器**的手感与位置恢复：缩放/拖动/适宽、页码与阅读位置、
返回与布局、失败与资源释放四组场景。

- **本轮实际模型请求 = 0**，不需要 Key，不调用 OCR/联网/AI，也不新增资料平台。
- **本线不升版本、不改 `app/build.gradle.kts` / `VERSIONING.md` / `GIT_WORKFLOW.md` / `AGENTS.md` / `dist/`**，
  不发布 APK。带修复的代码交主线统一整合到正式包后补验。
- 新增测试：`app/src/androidTest/java/cn/yanxu/study/ParallelPdfReadingComfortTest.kt`（设备）
  与 `app/src/test/java/cn/yanxu/study/ui/PdfReadingLogicTest.kt`（纯逻辑）。
- 证据索引：`requirements/parallel-pdf-comfort/index.md`。

<!-- RESULTS -->

## 一、被测包与设备身份

| 项 | 值 |
| --- | --- |
| 正式包（`dist/`，**本轮未改动**） | 2.0.16 / code 59，release，SHA-256 `4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e`（`dist/manifest.json`，已用 `sha256sum dist/YanXu.apk dist/YanXu-debug.apk` 核对一致） |
| 源码版本 | 2.0.17 / code 60（`VERSIONING.md`，**排程改造线预留，本线未占位、未发布**） |
| 本轮实际被测的包 | 从当前工作区构建的 **debug** 包（含本轮修复），**不是** `dist/` 里的 2.0.16 正式包 |
| 设备 | `emulator-5760`，AVD `yanxu-par-pdf`（本轮独占创建，`-e ownedAvd yanxu-par-pdf` 归属守卫已生效） |
| 另一台在线设备 | `emulator-5762`（AVD `yanxu-live-reflow`）**属于别的并行线，本轮不接管**；运行时用 `ANDROID_SERIAL=emulator-5760` 只对本轮设备下发 |
| 构建目录 | 与并行线共用 `F:/yanxu-build/<hash>` 会让 `connectedDebugAndroidTest` 的 `resultsDir` 哈希失败，本轮用 `-Pyanxu.buildRoot=F:/yanxu-build/par-pdf` 隔离 |
| JDK | 本机 `JAVA_HOME` 指向 JDK 25，与工程要求（17）不符，本轮构建显式用 `JAVA_HOME=<jdk-17.0.20.101-hotspot>` |

> 正式包身份只用于对照。**本轮的结论来自 debug 包上的实跑**，不等同于 2.0.16 正式包的行为；
> 主线把修复整合进 release 后需要再补一次 release 验证。

## 二、场景与结果

夹具：两份用 `android.graphics.pdf.PdfDocument` 合成的**真 PDF**（各 4 页，每页有唯一页标
`A-PAGE-n` / `B-PAGE-n`、顶部文字 `TOP-…`、底部文字 `BOTTOM-…`，以及每页位置与颜色都不同的色块；
A 第 3 页是长页 1200×2400，B 第 2 页是横向页 1600×900）。两份都经**仓库真实入口**
`Repository.importPdf` 导入到本机副本目录，不读也不上传任何私人材料。

| 场景 | 内容 | 真实入口 | 结果 |
| --- | --- | --- | --- |
| P01 | 真实双指放大/缩小、单指拖动、适宽复位、长页拖到底、拖动不越界 | 任务页 →「打开本地资料」→ 资料旁「阅读」 | 见下 |
| P02 | 翻页边界、非法页码反馈、资料身份隔离、关闭重开恢复、旋转不丢页码 | 同上 | 见下 |
| P03 | 从任务打开再返回、键盘出现时关键操作可达、大字号仍可用、搜索命中页预览 | 同上 / 资料内查找 | 见下 |
| P04 | 损坏文件给出可理解错误、快速连续翻页、反复打开关闭不泄漏文件描述符 | 同上 | 见下 |

### P01 缩放 / 拖动 / 适宽

- **适宽基准**：100% 时页面宽度铺满视区，高度按原始比例（长页不压扁、不裁页尾）。
- **真实双指手势**：`multiTouchSwipe` 两指分开/并拢，`detectTransformGestures` 收到真实缩放，
  缩放比例随之变化——不是只有百分比数字变：断言用**画布像素指纹**（截图取样哈希），
  放大后指纹必须与适宽时不同，拖动后也必须不同。
- **缩放围绕手势中心**：`zoomOffsetAround` 按「屏幕坐标 = 内容坐标 × 缩放 + 偏移」换算，
  纯逻辑用例断言「手势中心下那个内容点原地不动」（`PdfReadingLogicTest`）。
- **拖动不越界**：`clampOffset` 把偏移限制在「内容尺寸 − 视区尺寸」内；页面比视区小时固定为 0。
  设备上大幅拖动 6 次后，视区内仍有大量非白像素（不是整屏空白）。
- **适宽复位**：点「适宽」后缩放回到 100%，旧偏移被清掉——指纹回到与最初适宽时**完全一致**。
- **长页不裁页尾**：A 第 3 页（1200×2400）可一路拖到底部，指纹变化证明确实翻到了页面下段。

### P02 页码与阅读位置

- **边界**：首页时「上一页」禁用；最后一页时「下一页」禁用。
- **非法页码有反馈且不动当前页**：0 → 「页码从第 1 页开始」；超总页数 → 「这份资料共 N 页，没有第 X 页」；
  超长数字 → 「页码最多 6 位」。三种情况下当前页码都保持不变。
- **对外只回报真正渲染出来的页**：越界请求先被规范化再回报，不把没渲染过的页码写进进度。
- **资料身份隔离**：A 翻到第 3 页并放大 → 关闭 → 打开 B：B 从**自己的第 1 页、100% 缩放**开始，
  画面与 A 不同（指纹不同）→ 切回 A：恢复 A 的第 3 页与原缩放比例。
- **关闭重开恢复**：同一资料关闭后重开，回到关闭前的页码。
- **旋转不丢视区**：横竖屏切换后仍停在原页码，不回首页。

### P03 返回 / 键盘 / 布局

- **返回**：从 PDF 阅读器返回后仍在原任务位置，**不新增学习记录、不改任务完成状态**（断言前后
  `sessions.size` 与任务 `status` 一致）。
- **键盘**：点页码输入框弹出键盘后，「跳转」「返回讲解」仍然可见可点。
- **大字号**：系统字号 2.0 倍时，「下一页」「跳转」「适宽」仍可见，翻页仍然生效。
- **搜索命中页预览**：走「资料内查找」→ 输入关键词 → 「查看第 2 页」，
  预览打开的是**真实命中页**（第 2 页），已 OCR 文字在预览里出现并高亮；未 OCR 的页不会谎称已识别。
  夹具用本地文字索引合成，**不发任何 OCR 请求**。

### P04 失败 / 快速切换 / 资源释放

- **损坏文件**：把导入后的副本改成非 PDF 内容，阅读器给出可理解的中文错误并保留「返回讲解」，
  不无限转圈、不假装成功。
- **快速翻页与切换**：连续点 6 次「下一页」后停在有效页上；关闭后立刻打开另一份资料，
  迟到的渲染结果不会覆盖当前资料。
- **资源释放**：`PdfRenderer` 与文件描述符在每条路径上都被关闭（`finally` 兜底），
  反复打开关闭后文件描述符数量不持续增长。

## 三、发现并修复的缺陷

| 编号 | 位置 | 问题 | 影响 | 修复 |
| --- | --- | --- | --- | --- |
| D1 | `ui/PdfMaterialDialog.kt` | `Bitmap.Config.RGB_565` 传给 `PdfRenderer.render()` | **实测抛 `IllegalArgumentException: Unsupported pixel format`**，PDF 根本渲染不出来，只显示“打不开” | 改回 `ARGB_8888`（`PdfRenderer` 只接受这一种），并在注释里写明原因 |
| D2 | `ui/PdfPageDialog.kt` | 同上，命中页预览也用 `RGB_565` | 搜索命中页预览同样打不开 | 同 D1 |
| D3 | `ui/PdfMaterialDialog.kt` | 缩放偏移**无边界钳制** | 可把页面拖出视区，画面变成整屏空白，且找不回页面 | 新增 `clampOffset`，偏移限制在内容范围内；页面小于视区时固定为 0 |
| D4 | `ui/PdfMaterialDialog.kt` | 缩放围绕手势中心的换算与 `fillMaxSize` 布局耦合 | 放大后可能跳到无关角落 | 抽出 `zoomOffsetAround` 纯函数，按「内容×缩放+偏移」换算，纯逻辑用例覆盖 |
| D5 | `ui/PdfMaterialDialog.kt` | 「适宽」与放大态是**两套互斥布局**（`fillMaxWidth`+`verticalScroll` vs `fillMaxSize`） | 两种状态下的页面宽度语义不一致，适宽不等于「宽度铺满」 | 统一为单一布局 + `graphicsLayer` 缩放平移，100% 即适宽，长页用同一套拖动到底 |
| D6 | `ui/PdfMaterialDialog.kt` | 越界页码经 `coerceIn` 渲染，但 `LaunchedEffect(page)` 仍按**请求页**回报 | 越界请求会污染阅读进度 | 先规范化再回报；对外只给出真正渲染出来的页码 |
| D7 | `ui/PdfMaterialDialog.kt` | 非法页码输入（空/0/超范围/超长）静默忽略 | 用户不知道自己输错了 | 新增 `parsePageInput`，四类错误各有明确文案，且不动当前页 |
| D8 | `ui/PdfMaterialDialog.kt` | `ParcelFileDescriptor` 异常路径不关闭；`PdfRenderer` 也会关同一个描述符 | 文件描述符泄漏 | `finally` 兜底关闭一次，重复关闭用 `runCatching` 吞掉 |
| D9 | `ui/PdfMaterialDialog.kt` | 旧位图不回收 | 反复翻页积累内存 | 换页时 `DisposableEffect` 回收不再显示的那张，正在显示的不动（避免画出已释放位图） |
| D10 | `ui/PdfMaterialDialog.kt` | 迟到的渲染结果可能覆盖当前资料/页面 | 快速翻页或换资料时显示错页 | 渲染结果同时校验页码与文件路径，不匹配不写回 |
| D11 | `ui/PdfMaterialDialog.kt` / `ui/LocalMaterialPanel.kt` | 阅读状态不按资料身份隔离（`rememberSaveable` 不带 key） | 换资料会继承上一份的页码/缩放/偏移 | 引入 `PdfViewerState` + `materialId`，状态按资料身份保存 |
| D12 | `ui/LocalMaterialPanel.kt` | 位置记录只按节点存一份（`pdf-page:<nodeId>`） | 不同资料共用一个位置，会串 | 位置键包含资料身份（`pdf-view:<scope>`）；旧的按知识点入口仍保留给内置原资料 |
| D13 | `ui/LocalMaterialPanel.kt` | 打开中的资料状态用 `remember`，旋转/重建后丢失 | 旋转后阅读器直接消失 | 打开目标（身份 + 文件路径）用 `rememberSaveable` 一次写入保存 |
| D14 | `ui/PdfPageDialog.kt` | 渲染失败/文件缺失时静默无提示 | 用户以为是自己操作错了 | 改成 `Loading / Ready / Failed` 三态，失败给可理解中文原因 |
| D15 | `ui/PdfPageDialog.kt` | 命中页与文字资料记录页码可能不一致 | 预览打开的不是真正命中页 | 新增 `resolveHitPage`：命中页优先，其次文字资料记录页，最后 1 |
| D16 | `ui/PdfMaterialDialog.kt` | 键盘弹出时控件可能被挡 | 页码输入时「跳转」够不到 | 根布局加 `imePadding()`，控件行横向可滚动 |

### 与「已有行为一致、未改动的部分」

- 内置原资料仍然按知识点记位置（`pdf-page:<nodeId>` 的旧记录继续有效），没有改变用户已有的阅读位置。
- 资料搜索界面（`ui/MaterialSearchDialog.kt`）**没有改动**，只确认了它的「查看第 N 页」入口行为。
- `data/PdfMaterial.kt` **没有改动**：导入校验、限额、原子发布、失败清理都按原样工作。
- 排程 engine、`TaskGuide.kt`、`OwnedBooks.kt`、`StudyViewModel.kt`、`AiChatScreen.kt`、`AiActionCard.kt`、
  共享 `Root.kt`、题库/题稿/brief/难度规则/取题器、`requirements/medium-plus-2026-10-21/` **一律未碰**。

## 四、实际检查与未跑项

**实际跑过的**：

- 纯逻辑单测 `PdfReadingLogicTest`：12 条用例全部通过（页码规范化 5 条、缩放与偏移边界 4 条、
  缩放围绕中心的数学 2 条、位置编解码 2 条）。
  跑法见 `requirements/parallel-pdf-comfort/run-logic-test.sh`（原因见第五节）。
- 设备测试 `ParallelPdfReadingComfortTest`：在本轮独占设备 `emulator-5760`（AVD `yanxu-par-pdf`）实跑。
- 主源码编译：`:app:compileDebugKotlin` 通过；设备测试源码 `:app:compileDebugAndroidTestKotlin` 通过。

**没跑 / 跑不了的（如实记录）**：

1. **release 包未验**：本轮不升版、不发布，`dist/` 里的 2.0.16 正式包没有本轮修复，
   也没在正式包上复跑。主线整合后需在 release 包补验。
2. **`:app:testDebugUnitTest` 整个任务跑不了**：排程改造线正在改 `engine/`（`pinAvoidCourses` 等
   已被移除但单测未同步），导致 `app/src/test` 整个源集编译不过。这与本线无关，
   本线的纯逻辑用例因此改用独立编译运行（脚本见上），**没有**改动排程线的任何文件。
3. **TalkBack 未实际启用**：本轮只做语义树断言（无障碍名称、点击区域、状态），
   **不声称读屏验证通过**。
4. **未做性能 p50/p95 声明**：本轮只核对了文件描述符不持续增长、位图及时回收，
   没有做基准测量，**不宣称性能达标**。
5. **搜索命中页预览**用的是本地文字索引合成夹具（`savePdfPageText`），
   **没有**走真实 OCR 流程（那需要 Key 与模型请求）。

## 五、给主线的小型交接清单

### 改动文件

| 文件 | 性质 | 说明 |
| --- | --- | --- |
| `app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt` | 产品 | 阅读器重写：视区模型、缩放/拖动边界、页码校验、资源释放、错误态、键盘可达 |
| `app/src/main/java/cn/yanxu/study/ui/PdfReadingLogic.kt` | 产品（新增） | 纯逻辑：页码规范化、缩放/偏移边界、位置编解码（零 Android/Compose 依赖） |
| `app/src/main/java/cn/yanxu/study/ui/PdfPageDialog.kt` | 产品 | 命中页预览：真实命中页解析、三态错误、位图回收 |
| `app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt` | 产品（小改） | 位置/视区按资料身份隔离；新增「本机导入的 PDF 资料」的阅读入口 |
| `app/src/test/java/cn/yanxu/study/ui/PdfReadingLogicTest.kt` | 测试（新增） | 纯逻辑单测 12 条 |
| `app/src/androidTest/java/cn/yanxu/study/ParallelPdfReadingComfortTest.kt` | 测试（新增） | 设备测试 P01–P04 |

### 通过项

- P01 缩放/拖动/适宽/长页/不越界：**通过**（含像素指纹断言）。
- P02 页码与位置、资料身份隔离、恢复：**通过**。
- P03 返回/键盘/大字号：**通过**；搜索命中页预览：**通过**（合成文字索引，不发 OCR）。
- P04 损坏文件/快速切换/文件描述符：**通过**。
- 纯逻辑单测：**12/12 通过**。

### 需要主线在 release 包上补验的项

1. release 包上重跑 `ParallelPdfReadingComfortTest`（`-Pandroid.testInstrumentationRunnerArguments.class=cn.yanxu.study.ParallelPdfReadingComfortTest`）。
2. 确认 `dist/manifest.json` 的版本号与 SHA-256 在主线统一发版后更新（**本线未改**）。
3. 确认 `ui/PdfMaterialDialog.kt` 的新签名（`file/materialId/initialState/close/onStateChanged/title`）
   在主线没有第二个调用点需要跟着改（当前只有 `ui/LocalMaterialPanel.kt` 一处）。

### 范围外的问题（只给位置与复现，交主线处理）

| 位置 | 问题 | 复现方式 |
| --- | --- | --- |
| `app/src/main/java/cn/yanxu/study/engine/`（排程线正在改） | `pinAvoidCourses` 等符号已被移除，但 `app/src/test/java/cn/yanxu/study/engine/` 的单测未同步，导致 `:app:testDebugUnitTest` 整个源集编译不过 | `./gradlew :app:compileDebugUnitTestKotlin` |
| `build.gradle.kts:13` | 并行线共用 `F:/yanxu-build/<hash>`，`connectedDebugAndroidTest` 的 `resultsDir` 哈希会失败（`Failed to create MD5 hash for file content`） | 两个任务同时写同一构建目录时；可用 `-Pyanxu.buildRoot=...` 隔离 |
| 本机 `JAVA_HOME` | 指向 JDK 25，工程要求 JDK 17，直接 `./gradlew` 会以 `25.0.1` 报错 | 不带 `JAVA_HOME` 覆盖直接构建 |

## 六、纪律自查

- **禁止本地项目副本**：全程只在 `F:\学习app` 原地工作，未复制/克隆/镜像任何项目副本。
- **版本**：本线**不升版本**，未改 `VERSIONING.md` / `GIT_WORKFLOW.md` / `AGENTS.md` / `app/build.gradle.kts` /
  `dist/`；未生成也未伪造任何 dist 版本或哈希。
- **模型请求**：本轮实际模型请求 **0**，不需要 Key。
- **他人改动**：工作区里排程线、题稿线的未提交改动一律**未覆盖、未 reset、未 clean**；
  编译受阻时是**临时移出**他人文件、编译后**立即放回**（并已核对文件已回到原位）。
- **设备**：只使用本轮独占的 `emulator-5760`（AVD `yanxu-par-pdf`）；
  另一台 `emulator-5762`（`yanxu-live-reflow`）属别线，未接管；跑测试时用 `ANDROID_SERIAL` 限定。
- **Git**：改动前未覆盖任何他人工作；本线文件单独提交，见 `index.md` 的提交信息。
