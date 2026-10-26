# 2026-10-26 项目检查结果（inspect-fix 线）

分支 `task/inspect-fix-20261026`，工作区 `F:\学习app`，JDK Temurin 17.0.20.101-hotspot。
本文档最初记录 11:40 的审计时点（D2–D5 待修）；同日 12:31 起 D2–D5 已由 `350e3a1` 收口，14:09 复算当前 HEAD 后更新为实际状态。审计原始时点的证据与结论保留在下方，不被后续修复覆盖。

## 当前 HEAD 实跑复算（2026-10-26 14:09，HEAD `9f74fe8`）

| 项 | 结果 | 覆盖与限制 |
|---|---|---|
| 全量 JVM 单测 | **101 份 XML / 771 例，失败 0、错误 0、跳过 0** | 读取 `build/inspect-fix-20261026/gradle2/app/test-results/testDebugUnitTest/*.xml` 复算；期望 101 类，遗漏 0 |
| lintDebug | 成功，**0 error / 48 warning / 2 hint** | 按 `lint-results-debug.xml` 的 severity 复算 |
| 发行门禁工具自测 | `test_package_validation.py` **38/38 通过** | 含新增的仓库内相对路径正例与仓库外路径反例 |
| 仓库卫生 | `check_repository_hygiene.py` 6/6 文件、遗漏 0、errors=[] | 卫生检查实跑 |

相对 11:40 审计时点：失败用例 1 → 0，用例数 760 → 771（新增测试方法），lint warning 49 → 48。**当前 HEAD 全量回归通过。**

## 缺陷清单

### D1（已修复并推送）PDF 阅读位置可恢复非有限数

`PdfReadingLogic.kt` 的 `decodeViewerState` 原先接受 `NaN`/`Infinity`/`1e1000` 文本，违反「坏记录按没有记录处理」契约。已修复：缩放与偏移任一非有限即返回 null。窄测 14/14 通过（`build/pdf-state-fix-20261026/`），全量回归中该测试文件无失败。
该修复已作为提交 `9eae298` 落在本分支并推送到 `origin/task/inspect-fix-20261026`。

### D2（已修复）日期定时炸弹测试，今天第一次变红

`Evidence1713RulesTest.legacyWordListIsNotTheRootLesson` 失败（`Evidence1713RulesTest.kt:117`）。
实测原因：测试用固定 `day=2026-10-19`、`future=day+7=2026-10-26`，而 `isRecordedVocabularyTask` 按 `task.date <= LocalDate.now()` 判定。今天正是 2026-10-26，`future` 从「未来」变成「今天」，`assertFalse(isRecordedVocabularyTask(future))` 必然失败。
该测试与生产代码 `74470e8` 同期引入，此前一直靠「future 仍在未来」侥幸通过。
**修复（`350e3a1`）**：测试改用 `LocalDate.now()` 生成当天/未来夹具，并补断言「今天可记录、未来不可记录」。**未修改产品日期规则**，没有把断言改成 true 掩盖问题——修法与本报告原建议一致。

### D3（已修复）AI 置信度可写入 NaN

`AiAnalysis.kt:60` 原用 `toDoubleOrNull()?.coerceIn(0.0, 1.0)` 兜底。实测 `coerceIn` 对 NaN 无效（NaN 与任何值比较都为 false，结果仍是 NaN）。真实 Gson 路径复现：模型返回 `{"confidence":NaN}` 或 `"confidence":"NaN"` 时，解析结果是 NaN，最终落库 `aiConfidence=NaN`，界面 `WrongBankScreen.kt:1013` 会直接显示 `NaN`。
同一函数里 `Infinity` 会被 coerceIn 收敛到 0.0（结果有限），只有 NaN 漏出。
**修复（`350e3a1`）**：`toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0,1.0) ?: 0.0`，与本报告原建议一致。

### D4（已修复）裁剪框本地化往返会丢数据

`WrongBank.kt:17` 的 `serialize()` 原用 `"%.3f".format(it)`，走默认 Locale；`parse()` 用 `split(',')`。
实测（4 个真实字段的完整往返）：en/US、en/GB、zh/CN、ja/JP、ko/KR 下正常；**de_DE、fr_FR 等逗号作小数点的 Locale 下**，序列化得到 `0,050,0,100,0,950,0,900`，按逗号切成 8 段，`parse` 直接返回 null，裁剪框丢失。
关键点：这不是「换语言后读不回来」，而是存的时候用了逗号小数点、读的时候按英文小数点切，任何 Locale 都读不回来。
影响路径是闭环的：AI 分题 `AiSplit.kt:45` 用 `serialize()` 生成 → `WrongBankScreen.kt:850` 用 `parse()` 读回 → 用户看到的是默认全图边界，而非 AI 给的框。
**修复（`350e3a1`）**：序列化固定 `Locale.US`，并保留既有点号格式（parse 失败时回退到可精确往返的 Float 文本）。

### D5（已修复）裁剪框解析会吞字段并错位

`WrongBank.kt:20` 原用 `mapNotNull { it.trim().toFloatOrNull() }`：解析失败的字段被静默丢弃，剩下的重新拼位。
实测（按 token 数分类）：
- 4 段且全合法 → 接受（正常）。
- 3 段 → 拒绝；5 段全合法 → 拒绝。
- 4 段但 1 段是 `abc` → 丢弃后剩 3 段 → 拒绝（这一路原本就是安全的）。
- **5 段且其中 1 段是 `abc`** → 丢弃后剩 4 段 → **被当成合法裁剪框接受，但值已错位**（`0.050,0.100,abc,0.900,0.500` → 变成 `0.050,0.100,0.900,0.500`），边界含义被静默改写。
另 `NaN` 字段会被 `toFloatOrNull` 解析成 NaN 并通过数量检查，随后被 `CropRect` 的 `init` 区间校验挡下（这一路是安全的）。
**修复（`350e3a1`）**：先要求恰好 4 字段，再逐项解析，任何非法值整体拒绝，不丢字段后重排坐标。

## 同批次一并修掉的相关缺陷（`350e3a1`，前序会话）

| 问题 | 处置 |
| --- | --- |
| AI 分题 `questions` 非数组时抛异常 | 改为返回 Failure |
| AI 分题 `statement` 非字符串 | 跳过该题，保留其他真实有效题目 |
| 缺失/非法坐标被猜成 0 | 4 坐标均合法且边界有效才生成裁剪框，否则保留题干、留空裁剪框 |
| 三位小数使合法窄框往返变空 | 改存可精确往返的 Float 文本；AI 坐标先转换到实际 Float 精度再判面积 |

## 已确认不是问题的项

- `requirements/evidence/intensive-20261021/audit-table.{json,md}` 的工作区改动：`git diff --ignore-all-space` 为空，**只有换行符差异**（`core.autocrlf=true`），无内容变更，与 D2 失败无因果关系。
- 未跟踪的 `requirements/project-audit-20261023/`、`requirements/prompt-*/`、`requirements/startup-review-20261024/` 等目录：属于 `task/project-audit-20261023` 等其他分支的成果（`git log --all` 可见 `8f06c1a`），本线不提交、不删除、不覆盖。
- 版本身份：当前源码 2.0.30 / versionCode 73（未发布候选），正式包仍为 2.0.29 / 72；`app/build.gradle.kts`、`dist/manifest.json`、`VERSIONING.md` 三处一致，无漂移。`dist/manifest.json` 指向的仍是 2.0.29 正式包，符合「候选未发布前不改发行身份」。
- 发行门禁工具的改动方向正确：`tools/package_validation.py` 原先把 APK 复制到系统临时目录给 native SDK 工具读，现改为使用仓库内相对路径（`cwd=ROOT`），符合「不外迁副本」规则。实测 `aapt.exe dump badging dist\YanXu.apk` 从仓库根以相对路径可正常读出包身份，工具自测 38/38 通过。
- 2.0.30 候选包已构建（`app/build/outputs/apk/release/app-release.apk`，12:52），但发行证据目前只有 `dist/validation/2.0.30/` 下 1 份设备文件，`VERSIONING.md` 标为「未发布候选」——**发布尚未完成，不写成已发布**。

## 遗留观察（本轮未修，需另立批次）

1. `app/src/androidTest/java/cn/yanxu/study/TaskCardLayoutDeviceTest.kt` 有未提交改动：新增探针 `println`、用 `testTag` + `captureToImage()` 把截图写进 `app.cacheDir/task-card-layout/`。截图落到应用缓存目录而非仓库 `build/`，与「临时产物只放 `build/<批次>/`」的规则不一致；探针输出也不应进主干。该改动属于 `requirements/ui-release-20261026/` 已登记的本线范围，**由该线自行处置**，本线不提交、不改写。
2. 本地分支 `task/inspect-fix-20261026` 领先远端 4 个提交（`2b92cdb`、`dd5189b`、`74978fe`、`9f74fe8`），尚未推送；其中含 2.0.30 候选版本号、发行工具改动与历史版本归档。推送与发布由 `requirements/ui-release-20261026/` 本线统一执行。

## 边界

- 11:40 审计时点：只检查取证，未改 App 实现。
- 14:09 复算：只复算与复核，未改 App 实现；D2–D5 的代码改动来自前序会话的 `350e3a1`。
- 未做：真机、Android 16、TalkBack、真实模型调用、七天观察、2.0.30 的完整发行验收与发布。
- `build/inspect-fix-20261026/` 为本批原始日志与探针，不上传 Git。
