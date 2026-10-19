# 2.0.3 对 2.0.2 独立验收的逐项整改

日期：2026-10-19。对象：`2.0.3 / versionCode 46` release，SHA-256 `95749e21acfbe058c343dc40a224782dc3fed88701a7183b2ba9ed9d220bde11`。本表保留 R01–R21 编号，不以“64/64 完成”替代验收。

## 1. 逐项结果

| 编号 | 状态 | 真实修改 | 对应测试/证据 | 限制 |
|---|---|---|---|---|
| R01 | 已修，已设备验证 | `BackupManager` 导出/安全副本/预览/恢复增加 `pdf-materials/`，恢复时重命名并重写 PDF 记录；损坏安全副本按缺失项说明 | `Remediation203DeviceTest.pdfOriginalSurvivesBackupRestore`：导出后删除私有 PDF、恢复、逐字节比对；原 202 审计同类探针通过 | 未做真实换机；未覆盖 200MB 边界 |
| R02 | 已修，已设备验证 | `TextMaterial` 上限 500、`PdfMaterial` 上限 100，满额拒绝；移除 `takeLast(40/20)` | 41 份文字设备测试；原 202 `importingFortyFirst...` 通过 | 未实际填充到 500/100 |
| R03 | 已修，已 UI 验证 | 资料页持久列出 PDF，提供继续识别/删除；`pdfId` 保存于状态，不再临时 remember 单个对象 | `Remediation203UiTest.importedPdfCanBeReopenedFromPersistentList`；原 202 同名探针通过 | 列表最多展示 100，未做分页 |
| R04 | 已修，已 UI 验证 | OCR 使用稳定 ID `pdf-<id>-p<页>`；搜索命中携带 `sourceId`；`PdfPageDialog` 按 `sourceId` 取记录；同页重识别替换 | `repeatedOcr...` 设备/UI 测试；原 202 重复 OCR 探针通过 | 旧记录回退按 pdf+页码，仅兼容历史数据 |
| R05 | 已修，已设备验证 | `WrongMeta` 增 `aiSuggestedErrorTypes/Base/Personal/Method/KnowledgeIds/Confidence/At/State`；`applyAiAnalysis` 只存建议；`confirmWrongClassification` 由用户确认并同步 wrongId/nodeId | `Remediation203DeviceTest.aiSuggestionsPersistAndCanBeConfirmed`；原 202 Core 探针通过 | 知识点候选只从当前科目现有 ID 中选；未做同义词模糊匹配 |
| R06 | 已修，已 JVM 验证 | ICS 属性解析保留 `TZID`/`VALUE`；UTC `Z` 转用户时区；未知时区/全天/日期格式拒绝 | `Acceptance202TimetableTest` 5 项；`TimetableImportTest` | 系统时区视为用户时区；未提供手动时区选择 |
| R07 | 已修，已 JVM 验证 | 按 occurrence 展开 COUNT；BYDAY 多日、INTERVAL=2、UNTIL、EXDATE、拆分连续周 | `Acceptance202TimetableTest.count.../excluded...`；原 `TimetableImportTest` 通过 | 单事件展开上限 400 次 |
| R08 | 已修，已 JVM 验证 | 起止跨日直接列入 unsupported，不比较同日分钟 | `Acceptance202TimetableTest.crossMidnight...` | 未实现跨日拆分为两个占用 |
| R09 | 已修，已 JVM/契约验证 | `StorageAudit.clearCache` 白名单（thumbnails/thumbs/image-cache/pdf-preview-cache/preview-cache）；activeNames 保护；未知/restore/export 保留 | `Remediation203FeaturesTest.r09...`；`LearningFeaturesTest`；1717 C41 契约通过 | 没有真实缓存租约服务，只是显式 activeNames |
| R10 | 已修，已 JVM 验证 | 书架 `verifiedCount` 只统计 objective && independence==0 && accuracy>=80 | `Remediation203FeaturesTest.r10...`；原书架测试通过 | 无 |
| R11 | 已修，已 JVM 验证 | `materialForWrong` 优先 `WrongMeta.sourceBook/Edition/Locator`；仅同书同版才借用当前书签页码 | `r11WrongMaterialDoesNotBorrowAnotherEditionsPage` | 历史题若从未保存出处，只能给章节 |
| R12 | 已修，已 JVM 验证 | `SearchHit.sourceId`；错题用 `wrong:<id>` 去重；不再用标题+taskId 当身份 | `r12TwoWrongsWithSameTextHaveDistinctSearchIdentity` | 其他类型仍按原展示字段去重 |
| R13 | 已修，已 JVM/契约验证 | `dayDoneSummary` 只计 `attempt.date==date` | `r13...`；1717 C07 契约通过 | 补记日期由实际 date 字段决定 |
| R14 | 已修，已 JVM/契约验证 | `milestoneNodes` 纳入 `paper-results` 批次为 practiced/依据，不进入 verified | `r14...`；1717 C18 契约通过 | 纸书仍是自评，不冒充客观 |
| R15 | 已修，已 JVM/契约验证 | `quick15` 取窗口结束、课前 `COURSE_BUFFER`、下一安排、剩余预算的最小值 | `r15...`；1717 C01 两项契约通过 | 预算按当天已排任务计 |
| R16 | 已修，已 JVM 验证 | `FaultReport.build` 的 lastFault 只输出白名单 `code/category/at`，不加 message；source 映射函数 | `r16FaultReportNeverCopiesRawExceptionText`；原 C53 测试通过 | 原始异常仍留本机供用户单独查看 |
| R17 | 已修，已设备验证 | `importPdf` 临时 `.part`、200MB 上限、页数 1–3000、`%PDF-` 校验、发布失败清理 | `rejectedPdfDoesNotLeavePrivateFile`；原 202 同名探针通过 | 未测试 200MB 实际文件 |
| R18 | 已修，已 JVM/替身验证 | `AiWire.parse` 对 `finish_reason=length` 返回 `Fail(TRUNCATED, partial)`；OCR/分析不保存；对话标“已截断”并可重试 | `Acceptance202WireTest`；`AiConnectionAndChatTest.chatSends...` | 截断的 usage 不保留（解析失败分支） |
| R19 | 已修，已 JVM 验证 | choices 非数组/首项 null、message/content 类型、finish_reason 类型、usage 结构/负数、model 类型均结构化失败 | `Acceptance202WireTest` 5 项；`AiConnectionAndChatTest` | 未穷举所有 JSON 类型 |
| R20 | 已修，已 UI 验证 | `DayDoneDialog(vm,s,date)` 读取 `motivationPreferences().finish`，用文案库 current/next，持久去重；移除固定两句切换 | 1717 C09 通过；收工截图/文案库测试 | 文案库全部看完后停止切换 |
| R21 | 已修，已设备验证 | 分享复制到 `cache/share/`，`file_paths.xml` 只加 `share/`；不开放整个 `files/`；取消不删源 | `shareExportUriIsReadableAndSourceUnchanged`；原 1717 UI C40 通过 | 系统选择器取消后的返回由真实 UI 测试验证 |

## 2. 额外实现风险

| 风险 | 处理 | 验证 |
|---|---|---|
| OCR 请求期间切页/删除/重识别/迟到响应 | 捕获 pdfId、page、requestId；回调比较 requestId；删除资料后不写回；同页稳定 ID 替换 | 代码审查 + `repeatedOcr` 设备/UI；真实延迟响应未用有效 Key 验证 |
| 大图/PDF 读取、渲染、压缩在主线程 | 统一 `withContext(Dispatchers.IO)`；限制 24MB 读图、200MB PDF、2000/1600px 缩放、页图 1000×5000、及时 recycle；OCR 可取消 | 设备 UI 大页/两页 PDF 路径；未做内存峰值仪器测量 |
| 版本文档矛盾 | 更新 `VERSIONING.md`、`AGENTS.md`、`GIT_WORKFLOW.md`、`README.md` 为 2.0.3/code46；删除“暂缓启用 2.0.0”旧条款；历史报告不改写 | 文档检索 |
| 隐私文案矛盾 | 设置页/我的页改为“仅主动使用对应 AI 功能时发送选中内容”，明确不是完全不上传、也不是全部自动上传；密钥不进入聊天上下文 | 截图/文案 |

## 3. AI 专项状态

| 能力 | 实现 | 替身/JVM | 设备 UI | 真实 API |
|---|---|---|---|---|
| 文字对话/连续追问 | 多轮 messages、历史会话、草稿、停止/重试、失败状态 | 通过：角色/前文/新会话隔离/当前问题不丢 | 通过：两轮消息、401 失败与重试、历史/重开/草稿恢复 | 待有效 Key |
| 拍题分类 | 复用错题分析；建议落盘与确认 | 通过：建议字段/确认 | 通过：设备测试确认落盘 | 待有效 Key |
| 课表提取 | 复用 `extractTimetable` + 本地 validate/apply/undo | 通过：现有本地校验 | 未在 2.0.3 新增真实 AI 课表 UI 录制 | 待有效 Key |
| 分题 C21 | 复用 `extractSplitQuestions`；仍预览校正 | 通过：既有测试 | 既有路径保留 | 待有效 Key |
| 讲题 C25 | 复用 `evaluateExplanation`；不给完整答案 | 通过：既有测试 | 既有路径保留 | 待有效 Key |
| 目录 C34 | 复用 `extractToc`；页码人工校正 | 通过：既有测试 | 既有路径保留 | 待有效 Key |
| 追问 C43 | 复用 `askFollowUp`，绑定 wrongId | 通过：既有测试 | 错题页入口保留，新增多轮入口 | 待有效 Key |
| OCR C50 | 复用 `ocrPage`；固定页码与同页版本 | 通过：R04/R18 | 通过：重开列表/重复 OCR | 待有效 Key |

## 4. 9 个未归因测试

| 项 | 处理 | 结果 |
|---|---|---|
| RepositoryIntegration 4 项（书签夹具） | 补 `locator="P2"` 与合法 nextExercise | 4/4 通过 |
| BookEntry 重复保存 | 等待实际“书签已保存”提示，不再等旧固定文案 | 通过 |
| TaskQuiz 旧任务入口 | 改用主卡“做5道题”；提交后从复盘页“用于本次自评”进入结果 | 通过 |
| Navigation 旧 kind/标题 | 用当天真实任务与 `focusHeading` 短标题；补纸书 locator | 通过 |
| 错题对照文字选择器 | 先等选择器标题，横向入口用可点击语义 | 通过 |
| 工具辅助小测续答 C61 | 定位“继续答题”后真实点击仍未打开续答对话框；已保留 `c61-after-resume` 证据 | **未通过，保留失败** |

1717 UI 总计 18 项：17 通过，1 未通过（C61）。未删除断言或跳过宣称全绿。

## 5. 复跑命令与环境

- JVM：`./gradlew :app:testDebugUnitTest`（JDK17，63 类，445 项）。
- 设备：`emulator-5564` / `yanxu-independent1717-delivery`，Android 13/API33；安装 2.0.3 release 与 instrumentation APK。
- `am instrument -w -r -e ownedAvd yanxu-independent1717-delivery -e class <class> ...`
- 关键日志与截图：`dist/validation/2.0.3/`。
- 没有把 debug 构建结果写成 release 通过；文中的设备通过项均在 release 上执行。

## 6. 不作为通过的内容

- 没有有效 DeepSeek Key 的真实生成、OCR、分类、课表、分题、目录、讲题、追问。
- C61 工具辅助小测续答仍失败。
- 真机 OPPO/Android 16/TalkBack/横屏全量/小组件放置未新增。
- 未用费用估算替代真实账单；本轮只有 401 认证请求，无生成调用。
