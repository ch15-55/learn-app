# C：资料搜索与页码定位回执

状态：最终 C 线 JVM 已由主控实跑 12/12 全过，失败/错误/跳过/遗漏 0；本子 AI 已只读复核原始 XML。主控另回传七类定向 42/42 和全量 819/819（107 类）通过。当前仅更新本回执，生产/测试源码保持冻结；未进行真实 OCR 或搜索 UI 真实跳转验证。

## 所有权与实际文件

- 生产文件（阶段 1/2 只读，阶段 3 最小修复）：`app/src/main/java/cn/yanxu/study/engine/MaterialSearch.kt`。
- 测试文件（阶段 2 新增 helper 与 4 方法，阶段 4 再加 1 方法，旧 7 个方法/断言保留）：`app/src/test/java/cn/yanxu/study/engine/MaterialSearchTest.kt`。
- 唯一回执：`requirements/parallel-core-20261031/receipts/C-search.md`。公共 ownership/handoff 未修改，未写共享 build。
- 阶段 2 授权：主控要求先写混合标记、回退/无/0 页、Unicode 截取、可靠 OCR 页码的测试，改前实跑和生产修复分别再由主控安排。

## 当前业务契约与静态核查

| 用户关注项 | 业务依据/现状 | 原有测试与本阶段处理 |
|---|---|---|
| 空白、中文、大小写和结果量 | `MaterialSearch.kt:26-38,72`：trim 后空白无命中；本机文字不区分大小写；limit 当前夹在 1..100。没有改成 0 条等新语义。 | 原 7 例包含空白、中文、ASCII 大小写、limit=3；极端 limit 没有实跑。不加无契约依据的 limit 测试。发现 Unicode 变长映射的真实候选崩溃输入，新增专门回归。 |
| 同资料多处命中去重 | `:34,68-72` 取首个文字命中，并按 sourceId 去重；任务笔记和任务材料是两个来源，不应仅按 taskId 合并。 | 原测试未专门断言多次出现；静态未发现需改行为，不凑生产改动或同义用例。 |
| taskId/nodeId/pdfId/来源身份 | `:52-70` 为任务、书签、错题、概念卡、文字资料分别传真实来源字段。TextMaterial 没有 nodeId，不应猜节点。 | 原测试只部分断言来源。新增无内嵌标记的真实页码元数据回归，连同 sourceId/taskId/pdfId/null nodeId 一起断言。 |
| 摘要开头、结尾、换行 | `:36-38` 原文索引前后各 40 字符、边缘夹紧、LF 转空格。 | 原测试只断言摘要包含关键词；Unicode 回归精确断言尾部、换行与 40 字符截取。普通 ASCII 开头/结尾未另实跑，不声称穷尽。 |
| 无文字层图片 | `:28,73-76` 只报告不可搜索，不猜命中；搜索引擎没有 OCR、网络或文件上传调用。 | 原 `scanned images are reported as unsearchable not guessed` 断言数量、提示和空结果。未运行；未触及 OCR/AI。 |
| 页码来源与最近有效标记 | `:42-49` 先各取一种语法最后标记，再按页码数值 max；没有筛除 0。`:69-70` 只解析文字，忽略可靠 page 元数据。 | 原测试只有单种 `[pN]` 和标记在命中后不能影响前一个页码；未覆盖混合/回退/0 页/元数据无标记。新增相关回归，等待主控改前运行。 |

## 阶段 1/2 候选、触发输入和预期（历史记录）

以下为阶段 1/2 的改前静态推演；阶段 3 已由主控实际跑出对应失败，结果和原始 XML 复核见后文。不能只凭本表静态描述称测试通过。

1. **混合标记按数值取最大而非最近位置**。例 `[p90]\n旧文字\n第 2 页\n目标`，查“目标”，应定位 2，当前 `maxOrNull()` 静态会取 90。另构造“中文 90 → 横线 2”“横线 90 → [p2]”两个格式转换，同样应为 2。
2. **0 页被当作真实位置**。单种 `[p9] → [p2]` 回退本来应为 2（当前静态正确）；无标记和只有命中后 `[p7]` 应未知。`[p7] → [p0] → 目标` 的最近有效标记仍为 7，当前静态给 0；只有“第 0 页”或 `---0---` 应未知，不能猜第 1 页。
3. **Unicode 变长小写映射破坏原文坐标**。文字为 `İ` 重复 100 次再接 `关键词\n[p7]`。大写 İ 小写后占两个 UTF-16 字符，当前 lower 文本命中索引为 200，再截原文时 start=160 大于原文长度/截取 end，静态可推出越界。应正常命中；摘要为“…”+40 个原始 İ+“关键词 [p7]”；命中后才出现的 `[p7]` 不得作为页码。
4. **明确保存的单页 OCR 页码被丢弃**。构造 `TextMaterial(id=ocr-page, taskId=task-ocr, pdfId=pdf-source, page=7, text=无页码标记但含关键词)`，应保留 page=7 和来源身份；当前仅 `pageAt()` 会返回 null。

第 4 项依据来自必要的只读调用链：

- `data/TextMaterial.kt:14-16` 将 page 定义为真实 PDF OCR 页码，无页码的粘贴资料为 0。
- `data/TextMaterial.kt:59-68` 的 `savePdfPageText` 原样传入 OCR text，同时保存已知 pdfId/page，没有保证添加 `[pN]`。
- `ui/StudyViewModel.kt:566-569` 直接转发 pdfId/page/name/text。
- `ui/MaterialSearchDialog.kt:195-208` 允许校正文稿，保存 PDF 分支直接传 ocrDraft；`:256-267` 依赖 hit.page/pdfId 决定定位/带页入口。因此这不是为了测试凭空引入元数据。

阶段 3 先依主控“真实 TextMaterial.page 回退”修复无标记路径；当时未新增冲突断言，保留旧标记优先级。阶段 4 主控复核真实字段定义后明确：pdfId 非空且 page>0 的实际单页来源必须优先于 OCR 正文中的印刷页/引用标记。正文标记与元数据的冲突现已被授权为必要边界，先加红例再修，见后文。

## 阶段 2 新增测试和预计改前结果（历史记录）

| 新增方法 | 明确检查 | 预计改前状态（非实测） |
|---|---|---|
| `mixedMarkersChooseNearestPrecedingPosition` | 3 个不同标记格式的 90→2 转换 | 第一行即预期失败；失败后不能称 3 行均已执行。 |
| `pageResetsAndAbsentOrInvalidMarkersStayHonest` | 同格式回退、无标记、后置标记、三种 0 页，共 6 行 | 前 3 行预计通过，第 4 行 `[p0]` 预期失败，其后 2 行改前预计不会执行。 |
| `unicodeCaseMappingKeepsOriginalTextCoordinates` | 原始坐标摘要、换行和后置标记未知 | 预计在生成摘要时抛越界；尚未运行。 |
| `explicitPdfPageMetadataPreservesSourceIdentityWithoutMarker` | 真实 page=7、sourceId、taskId、pdfId、不猜 nodeId | 来源断言预计正确，最后 page 断言预期失败；尚未运行。 |

旧 7 个 JUnit 方法未改。预计本类共 11 个 JUnit 方法：旧 7 绿、新 4 红，仅为待验证预测。新表内共有 11 个输入行/情境，但改前失败会中断部分循环，不得把方法数、输入行数或静态阅读数相互冒充。

## 阶段 1/2 静态覆盖与未执行（历史记录）

- 必要文件/片段已读 6 / 期望 6 / 遗漏 0：本轮 ownership、搜索源码、完整搜索测试、TextMaterial 定义/保存/读取、MaterialSearchDialog 相关保存/结果分支、StudyViewModel 直接转发。
- 用户 6 项关注已逐项核查 6 / 6 / 0；原 7 个测试方法已读 7 / 7 / 0。
- 本阶段新增方法静态核对 4 / 4 / 0；生产文件修改 0，范围外文件修改 0。
- 阶段 2 截至新增测试写完时，本子 AI 执行 0 / 期望主控执行 11 / 未执行 11；阶段 3 主控已完成改前，见下文。子 AI 自己没有运行 Gradle，不能把改前结果冒充改后通过。
- 未执行 Gradle、模拟器、打包、安装、真实服务、UI 定位/权限/进程恢复；纯逻辑即使通过也不代表阅读器打开、OCR 或设备流程通过。
- 不影响主控 D1/D2/D3 的备份文件、容量契约、数据库或数据恢复。未发现需要越界修改才能解决上述搜索候选的情况；必要调用文件只读。

## 阶段 2 时的主控定向建议（历史记录）

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.MaterialSearchTest --console=plain
```

主控先确认相关源码写入暂停，再运行改前，保留原始 JUnit XML/日志；确认预期失败后才准生产修复。当前本线生产修复及测试写入已全部暂停，等待主控统一改后检查；旧测试断言未改。


## 阶段 3：改前证据与最小生产修复

主控授权时提供 checkpoint `0299708` 已提交/推送核 SHA，本子 AI 未操作 Git。主控实跑的原始 XML 为 `build/parallel-core-20261031/before-jvm-xml/TEST-cn.yanxu.study.engine.MaterialSearchTest.xml`，本子 AI 只读解析并核对：已读 testcase 11 / XML 声明 11 / 遗漏 0，实际通过 7、失败 4、跳过 0；失败方法精确对应新增四例。

- 混合标记：第一行预期 2，实际 90。
- 回退/无/无效标记组合：第 4 行预期 7，实际 0；在该断言失败后剩余两行未执行，不伪称改前全表已跑。
- Unicode：原文截取越界 `begin 160, end 108, length 108`。
- 单页元数据：预期页 7，实际 null；来源身份旧断言未失败。

实际生产修改仅在 `MaterialSearch.kt`：

1. 两处查找改用原文 `indexOf(q, ignoreCase=true)`，不再把 lower 后的变长索引用于原文截取或页码前缀。
2. 三种既有标记语法和 1..4 位数字范围不变；各语法取最后一个正页码匹配，再按匹配在原文中的起点选最近者。0 排除，不按页码数值取最大，不猜新页码格式。
3. 无合法文字标记时回退到 `TextMaterial.page.takeIf { it > 0 }`；仍无可靠依据则 null。sourceId/taskId/nodeId/pdfId 参数、去重、limit、搜索范围、提示文案保持原值和含义，没有 OCR/网络/上传调用。

测试文件和旧断言在阶段 3 没有改动。没有修改 PDF、阅读器、导入、OCR、AI、资产、数据库、VM 或备份文件；主控 D1/D2/D3 可独立继续。

本阶段读回生产文件 1/1、原始改前 XML 1/1，遗漏 0；只写自有生产文件 1 份和本回执 1 份。改后检查 **未执行**：主控应在所有源码写入暂停后运行上方定向命令，依据新的 JUnit XML 记录 11 个方法和循环实际覆盖。不能把本次写完或改前 7/4 结果称为改后通过。


## 阶段 4：真实 PDF 单页位置优先级（仅新增测试）

主控回传三条线改后合计 41/41 通过，其中本类 11/11；本子 AI 只读复核当前 `app/build/test-results/testDebugUnitTest/TEST-cn.yanxu.study.engine.MaterialSearchTest.xml`，实际已读 testcase 11 / 声明 11 / 遗漏 0，失败/跳过 0。该结果只覆盖新增本方法之前的 11 例，不冒充本阶段 12 例通过。

处置依据：TextMaterial.page 在保存 PDF OCR 单页文字时是已知的真实 PDF 页码；正文可能含印刷页或引用中的 `[p2]`/“第2页”，不应把实际 PDF 第 7 页的搜索跳转改为第 2 页。这是主控依据原字段定义确认的业务优先级，不是通过猜内容推断页码。

仅新增 `explicitPdfPageMetadataWinsOverBodyPageMarkers` 一个方法，旧断言不动，包含三行：

1. pdfId=`pdf-source`、savedPage=7、正文 `[p2]\n关键词` → 预期 7。
2. 同一真实页来源，正文 `第2页\n关键词` → 预期 7。
3. pdfId 有值但 savedPage=0，正文 `[p90]\n旧文字\n第 2 页\n关键词` → 预期仍为最近合法标记 2，不把 0 当成来源页。

当前生产还是阶段 3 的 marker 优先规则。预计本类 12 个 JUnit 方法中，既有 11 过、新增 1 红；新增方法第一行红后，后两行改前预计未执行，不能宣称三行都已跑。此为预计，等待主控实际结果。

本阶段只写自有测试文件和回执，生产文件修改 0，范围外修改 0。新增方法静态核查 1/1，三行输入核查 3/3，遗漏 0；实际执行由主控安排，本子 AI 未运行。全部源码写入暂停；主控先跑本类 12 例并保存原始 XML，确认新增 1 例红后才放行优先级一行修复。


## 阶段 5：优先级改前实证与最小修复

主控回传新增边界已实跑 12/12：11 通过、1 失败、跳过/遗漏 0；原始 XML 和测试源码引用 c85c96f 已由主控复算并推送核 SHA。本子 AI 未使用 Git；只读复核归档 `build/parallel-core-20261031/supplemental-c-before-xml/TEST-cn.yanxu.study.engine.MaterialSearchTest.xml` 的 12 个 testcase，唯一失败为 `explicitPdfPageMetadataWinsOverBodyPageMarkers`，第一行 expected 7、actual 2。新增方法在第一行失败后剩余两行没有执行；它们须在改后绿色结果下才算完整覆盖。

首次尝试读取标准 app/build JUnit 路径时因该文件已归档而 FileNotFoundError，未执行任何源文件写入；复查确认标准路径不存在，再按本轮路径定位上面的 supplemental-c-before-xml 并实际解析 12 例后继续，没有把缺失 XML 当通过。

生产仅改 `MaterialSearch.kt` 的一个 page 表达式，优先级为：

1. pdfId 非空且 page>0 时，使用已保存的实际 PDF 单页位置。
2. 否则使用命中之前最近的正页码文字标记，语法和范围沿用阶段 3。
3. 没有合法标记时才使用其它已有正 page 来源字段；仍无依据则 null。

不改变原文坐标查找、来源 ID、去重、limit、文案或任何旧测试断言，不 OCR、不上传，不改范围外文件。本阶段已复核 XML 12/12、遗漏 0；修改位置 1/1，生产仅一处优先级表达式。全部源码写入暂停，等待主控统一最终编译/测试。**改后尚未执行**，不得把写完或改前 11/1 当作新增边界已通过。


## 最终实际结果（仅文档收口，源码冻结）

本子 AI 只读复核 `build/parallel-core-20261031/final-targeted-xml/TEST-cn.yanxu.study.engine.MaterialSearchTest.xml`：实际 testcase **12 / XML 声明 12 / 遗漏 0**，唯一方法名 12/12，失败 0、错误 0、跳过 0。旧 7 方法及本轮新增 5 方法均有原始绿色结果。`explicitPdfPageMetadataWinsOverBodyPageMarkers` 方法通过，测试中两种正文页标记及 page=0 控制的三行 forEach 已完整到末尾；这是 1 个 JUnit 方法内的 3 个输入，不冒称 3 个独立 JUnit 例。

主控整体回传：最终七类定向 **42/42**、全量 **819/819（107 类）**，失败/跳过/遗漏均 0。该整体数由主控汇总；本子 AI 只独立复核 C 线 12 例，不把其它线或全量的回传数冒称自己全部重读/执行。

实际父执行命令如下（定向命令由主控确认沿用 before，且 `commands.json` 的 beforeJvm/afterTargetedJvm 原文一致、7 个 --tests；未由本子 AI 另跑）：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.TimerSwitchTest --tests cn.yanxu.study.engine.SessionClockTest --tests cn.yanxu.study.engine.ReminderPolicyTest --tests cn.yanxu.study.engine.MaterialSearchTest --tests cn.yanxu.study.data.BackupLimitsTest --tests cn.yanxu.study.data.BackupSafetyRulesTest --tests cn.yanxu.study.data.BackupAttachmentsTest --console=plain
```

定向 stdout/stderr：`build/parallel-core-20261031/final-targeted-jvm.log`；实际原始 XML 为 final-targeted-xml/ 下对应文件。

主控全量/构建命令（主控回传原文）：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release --console=plain
```

日志：`build/parallel-core-20261031/final-build.log`。JVM、lint、release 打包与设备流程分别看主控最终交接，不能凭 C 线 JVM 绿色把其它证据合并。

最终改动保持：原文坐标的大小写不敏感搜索；按原文位置选最近正页码 marker；可靠 pdfId+正 page 来源优先；缺少可靠来源和 marker 时未知。source/task/pdf/node 身份、去重、limit 和图片不可搜文案未变；没有网络/OCR/上传调用。

未验：真实 OCR 识别、真实 PDF 阅读器页面跳转、搜索页面点击/导航、设备级 UI 或进程恢复、真机。主控正在新候选 API33 做备份验证，该工作与 C 线 JVM 证据独立；本回执不借它声称搜索 UI 已通过。C 线没有在飞构建/设备作业，没有后续源码写入；后续动作由主控按实际授权统一处理。
