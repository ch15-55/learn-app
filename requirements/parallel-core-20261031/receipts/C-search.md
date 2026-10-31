# C：资料搜索与页码定位回执

状态：阶段 2 测试已写，生产源码未改；等待主控统一运行改前测试。没有运行 Gradle、Git、打包、模拟器或真实 OCR/AI，没有把静态推演当实跑。

## 所有权与实际文件

- 生产文件（本阶段只读）：`app/src/main/java/cn/yanxu/study/engine/MaterialSearch.kt`。
- 测试文件（仅新增 fixture helper 和 4 个回归方法，旧 7 个方法/断言保留）：`app/src/test/java/cn/yanxu/study/engine/MaterialSearchTest.kt`。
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

## 候选缺陷、触发输入和预期

以下是代码静态推演，**尚未实跑复现**。

1. **混合标记按数值取最大而非最近位置**。例 `[p90]\n旧文字\n第 2 页\n目标`，查“目标”，应定位 2，当前 `maxOrNull()` 静态会取 90。另构造“中文 90 → 横线 2”“横线 90 → [p2]”两个格式转换，同样应为 2。
2. **0 页被当作真实位置**。单种 `[p9] → [p2]` 回退本来应为 2（当前静态正确）；无标记和只有命中后 `[p7]` 应未知。`[p7] → [p0] → 目标` 的最近有效标记仍为 7，当前静态给 0；只有“第 0 页”或 `---0---` 应未知，不能猜第 1 页。
3. **Unicode 变长小写映射破坏原文坐标**。文字为 `İ` 重复 100 次再接 `关键词\n[p7]`。大写 İ 小写后占两个 UTF-16 字符，当前 lower 文本命中索引为 200，再截原文时 start=160 大于原文长度/截取 end，静态可推出越界。应正常命中；摘要为“…”+40 个原始 İ+“关键词 [p7]”；命中后才出现的 `[p7]` 不得作为页码。
4. **明确保存的单页 OCR 页码被丢弃**。构造 `TextMaterial(id=ocr-page, taskId=task-ocr, pdfId=pdf-source, page=7, text=无页码标记但含关键词)`，应保留 page=7 和来源身份；当前仅 `pageAt()` 会返回 null。

第 4 项依据来自必要的只读调用链：

- `data/TextMaterial.kt:14-16` 将 page 定义为真实 PDF OCR 页码，无页码的粘贴资料为 0。
- `data/TextMaterial.kt:59-68` 的 `savePdfPageText` 原样传入 OCR text，同时保存已知 pdfId/page，没有保证添加 `[pN]`。
- `ui/StudyViewModel.kt:566-569` 直接转发 pdfId/page/name/text。
- `ui/MaterialSearchDialog.kt:195-208` 允许校正文稿，保存 PDF 分支直接传 ocrDraft；`:256-267` 依赖 hit.page/pdfId 决定定位/带页入口。因此这不是为了测试凭空引入元数据。

若正文页码与可靠元数据冲突，建议主控明确以已保存的真实单页位置优先；本阶段只加无标记用例，未擅自写冲突预期或修改行为。

## 新增测试和预计改前结果

| 新增方法 | 明确检查 | 预计改前状态（非实测） |
|---|---|---|
| `mixedMarkersChooseNearestPrecedingPosition` | 3 个不同标记格式的 90→2 转换 | 第一行即预期失败；失败后不能称 3 行均已执行。 |
| `pageResetsAndAbsentOrInvalidMarkersStayHonest` | 同格式回退、无标记、后置标记、三种 0 页，共 6 行 | 前 3 行预计通过，第 4 行 `[p0]` 预期失败，其后 2 行改前预计不会执行。 |
| `unicodeCaseMappingKeepsOriginalTextCoordinates` | 原始坐标摘要、换行和后置标记未知 | 预计在生成摘要时抛越界；尚未运行。 |
| `explicitPdfPageMetadataPreservesSourceIdentityWithoutMarker` | 真实 page=7、sourceId、taskId、pdfId、不猜 nodeId | 来源断言预计正确，最后 page 断言预期失败；尚未运行。 |

旧 7 个 JUnit 方法未改。预计本类共 11 个 JUnit 方法：旧 7 绿、新 4 红，仅为待验证预测。新表内共有 11 个输入行/情境，但改前失败会中断部分循环，不得把方法数、输入行数或静态阅读数相互冒充。

## 覆盖数与未执行

- 必要文件/片段已读 6 / 期望 6 / 遗漏 0：本轮 ownership、搜索源码、完整搜索测试、TextMaterial 定义/保存/读取、MaterialSearchDialog 相关保存/结果分支、StudyViewModel 直接转发。
- 用户 6 项关注已逐项核查 6 / 6 / 0；原 7 个测试方法已读 7 / 7 / 0。
- 本阶段新增方法静态核对 4 / 4 / 0；生产文件修改 0，范围外文件修改 0。
- 实际执行测试 0 / 期望主控执行 11 / 未执行 11。当前通过 0、失败 0、跳过 0 是“未运行”，不是通过结论。
- 未执行 Gradle、模拟器、打包、安装、真实服务、UI 定位/权限/进程恢复；纯逻辑即使通过也不代表阅读器打开、OCR 或设备流程通过。
- 不影响主控 D1/D2/D3 的备份文件、容量契约、数据库或数据恢复。未发现需要越界修改才能解决上述搜索候选的情况；必要调用文件只读。

## 主控应执行

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.MaterialSearchTest --console=plain
```

主控先确认相关源码写入暂停，再运行改前，保留原始 JUnit XML/日志；确认预期失败后才准生产修复。当前本线源码/测试写入已暂停，等待改前结果和阶段 3 授权。
