# PDF 阅读位置恢复修复

2026-10-26；沿用 `task/inspect-fix-20261026`，基线 `2b6660e`。修改前归属 checkpoint：`91d1559`。

## 问题与改动

`toFloatOrNull()` 会接受 `NaN`、正负无穷大，以及溢出为无穷大的数字文本。旧 `decodeViewerState` 把它们恢复成缩放或偏移，违背“坏记录按没有记录处理”的契约；下游 PDF Canvas 可能无法正常绘制。

恢复入口增加有限数检查：任一缩放或偏移无效时返回 null，沿用调用方原有默认阅读位置。有限缩放仍限制在 1–4 倍，合法页码与偏移保持原值。

## 本轮验证

命令：`gradlew.bat :app:testDebugUnitTest --tests 'cn.yanxu.study.ui.PdfReadingLogicTest' --console=plain`。JDK Temurin 17.0.20.1；直接在 `F:\学习app` 构建，输出 `app/build/`，无副本/worktree。

- 修前：14 例中 1 例失败；新增反例遍历 3 个字段 × 5 类非有限/溢出文本。原始日志 `build/pdf-state-fix-20261026/baseline-tests.log`。
- 修后：JUnit XML **1/1 份、14/14 例，失败/错误/跳过 0，遗漏 0**；独立核对 XML testcase 数、tests 属性及测试源文件的 `@Test` 数均为 14。原始日志 `fixed-tests.log`，结果 `result.json`，均在本批 build 目录。
- 新增断言覆盖 **15/15 种无效记录拒绝、2/2 种有限缩放边界正常恢复**；它们属于两个 JVM 测试方法，不冒充设备用例。
- `python tools/check_repository_hygiene.py`：**6/6 文件、遗漏 0、errors=[]**；提交前另检查实际暂存快照与差异格式。

## 交接

已测试源码修复，未发布；正式 APK、版本号、签名与发行清单未改。本批只改 PDF 纯逻辑、对应测试和本批文档。不继承上一批设备验证；本批未运行真机、模拟器、完整套件或 APK 打包。

开工已有 audit-table 修改与未跟踪文档、截图未动。无在飞 Agent、无新模拟器。只推任务分支，远端 SHA 核验见最终回执；不合 main。接手可用上述命令复算本批行为。
