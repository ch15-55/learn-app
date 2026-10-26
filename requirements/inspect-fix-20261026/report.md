# 2026-10-26 项目检查结果（inspect-fix 线）

分支 `task/inspect-fix-20261026`，基线 `2b6660e`，工作区 `F:\学习app`，JDK Temurin 17.0.20.101-hotspot。
本轮只做检查与取证，未改 App 实现；未构建 APK、未发布、未推 main。

## 实跑覆盖

| 项 | 结果 | 覆盖与限制 |
|---|---|---|
| 全量 JVM 单测 | **101 份 XML / 760 例，失败 1、错误 0、跳过 0** | 读取 `build/inspect-fix-20261026/gradle/app/test-results/testDebugUnitTest/*.xml` 复算；期望 101 类，遗漏 0 |
| lintDebug | 成功，**0 error / 49 warning / 2 hint** | 按 `lint-results-debug.xml` 的 severity 复算 |
| 行为探针 | JVM 实跑 2 个自写探针 | `build/inspect-fix-20261026/probe/`，正例反例均在同一脚本内 |
| 仓库卫生 | `check_repository_hygiene.py` 6/6 文件、遗漏 0、errors=[] | `git_backup_check.py` 暂存 0 文件 0 问题（本轮未暂存） |

## 缺陷清单

### D1（已修复并推送）PDF 阅读位置可恢复非有限数

`PdfReadingLogic.kt` 的 `decodeViewerState` 原先接受 `NaN`/`Infinity`/`1e1000` 文本，违反「坏记录按没有记录处理」契约。已修复：缩放与偏移任一非有限即返回 null。窄测 14/14 通过（`build/pdf-state-fix-20261026/`），全量 760 例中该测试文件无失败。
该修复已作为提交 `9eae298` 落在本分支并推送到 `origin/task/inspect-fix-20261026`（本地与远端 SHA 一致）。

### D2（待修）日期定时炸弹测试，今天第一次变红

`Evidence1713RulesTest.legacyWordListIsNotTheRootLesson` 失败（`Evidence1713RulesTest.kt:117`）。
实测原因：测试用固定 `day=2026-10-19`、`future=day+7=2026-10-26`，而 `isRecordedVocabularyTask` 按 `task.date <= LocalDate.now()` 判定。今天正是 2026-10-26，`future` 从「未来」变成「今天」，`assertFalse(isRecordedVocabularyTask(future))` 必然失败。
该测试与生产代码 `74470e8` 同期引入，此前一直靠「future 仍在未来」侥幸通过。
修法：测试改用相对当前时间的基准（或给生产函数注入可测的「今天」），不能把断言改成 true 来掩盖。

### D3（待修）AI 置信度可写入 NaN

`AiAnalysis.kt:60` 用 `toDoubleOrNull()?.coerceIn(0.0, 1.0)` 兜底。实测 `coerceIn` 对 NaN 无效（NaN 与任何值比较都为 false，结果仍是 NaN）。真实 Gson 路径复现：模型返回 `{"confidence":NaN}` 或 `"confidence":"NaN"` 时，解析结果是 NaN，最终落库 `aiConfidence=NaN`，界面 `WrongBankScreen.kt:1013` 会直接显示 `NaN`。
同一函数里 `Infinity` 会被 coerceIn 收敛到 0.0（结果有限），只有 NaN 漏出。
修法：`toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0,1.0) ?: 0.0`。

### D4（待修）裁剪框本地化往返会丢数据

`WrongBank.kt:17` 的 `serialize()` 用 `"%.3f".format(it)`，走默认 Locale；`parse()` 用 `split(',')`。
实测（4 个真实字段的完整往返）：en/US、en/GB、zh/CN、ja/JP、ko/KR 下正常；**de_DE、fr_FR 等逗号作小数点的 Locale 下**，序列化得到 `0,050,0,100,0,950,0,900`，按逗号切成 8 段，`parse` 直接返回 null，裁剪框丢失。
注意这不是「换语言后读不回来」那么简单：同一个字符串在 zh_CN 存、任何 Locale 读都失败——`parse` 依赖英文小数点，而 `serialize` 不固定 Locale。
影响路径是闭环的：AI 分题 `AiSplit.kt:45` 用 `serialize()` 生成 → `WrongBankScreen.kt:850` 用 `parse()` 读回 → 用户看到的是默认全图边界，而非 AI 给的框。
修法：序列化固定 `Locale.US`，或在 parse 端不依赖逗号切分。

### D5（待修）裁剪框解析会吞字段并错位

`WrongBank.kt:20` 用 `mapNotNull { it.trim().toFloatOrNull() }`：解析失败的字段被静默丢弃，剩下的重新拼位。
实测（按 token 数分类）：
- 4 段且全合法 → 接受（正常）。
- 3 段 → 拒绝；5 段全合法 → 拒绝。
- 4 段但 1 段是 `abc` → 丢弃后剩 3 段 → 拒绝（这一路是安全的）。
- **5 段且其中 1 段是 `abc`** → 丢弃后剩 4 段 → **被当成合法裁剪框接受，但值已错位**（`0.050,0.100,abc,0.900,0.500` → 变成 `0.050,0.100,0.900,0.500`），边界含义被静默改写。
另 `NaN` 字段会被 `toFloatOrNull` 解析成 NaN 并通过数量检查，随后被 `CropRect` 的 `init` 区间校验挡下（这一路是安全的）。
修法：按数量严格校验，任何一段解析失败即整体拒绝。

## 已确认不是问题的项

- `requirements/evidence/intensive-20261021/audit-table.{json,md}` 的工作区改动：`git diff --ignore-all-space` 为空，**只有换行符差异**（`core.autocrlf=true`），无内容变更，与本次失败无因果关系。
- 未跟踪的 `requirements/project-audit-20261023/`、`requirements/prompt-*/`、`requirements/startup-review-20261024/` 等目录：属于 `task/project-audit-20261023` 等其他分支的成果（`git log --all` 可见 `8f06c1a`），本线不提交、不删除、不覆盖。
- 版本身份：`app/build.gradle.kts` versionName 2.0.29 / versionCode 72，与 `dist/manifest.json` 及 `VERSIONING.md` 一致，无漂移。
- 在途 PDF 修复未引入回归：760 例中仅 D2 一例失败，且失败文件不在本线改动范围。

## 边界

本轮未做：真机、模拟器、APK 打包、发布、lint 修复、上述 D2–D5 的代码改动。
`build/inspect-fix-20261026/` 为本批原始日志与探针，不上传 Git。
