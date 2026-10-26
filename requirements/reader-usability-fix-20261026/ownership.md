# 本轮归属

沿用根会话分支 `task/inspect-fix-20261026`，基线 `350e3a1`；仓库 `https://github.com/ch15-55/learn-app.git`，目录 `F:\学习app`。已核对分支、origin、status、空暂存区及最近提交，规则文件未变。相关源码无已有改动，不制造空 checkpoint。

| 路径 | 负责线 | 状态/范围 |
| --- | --- | --- |
| app/src/main/java/cn/yanxu/study/ui/PdfMaterialDialog.kt | 本线 | 旧偏移视区适配、返回保存与长标题布局 |
| app/src/main/java/cn/yanxu/study/engine/AiOcr.kt | 本线 | OCR 返回字段类型校验 |
| app/src/androidTest/java/cn/yanxu/study/PdfReaderBoundaryDeviceTest.kt | 本线 | 合成 PDF 的组件像素与返回操作验证 |
| app/src/test/java/cn/yanxu/study/engine/AiOcrTest.kt | 本线 | 错误字段及有效长文本边界 |
| requirements/reader-usability-fix-20261026/ | 本线 | 归属、交付与证据口径 |
| build/reader-usability-fix-20261026/ | 本线 | 原始日志、截图及临时产物，不上传 |

既有 audit-table 换行差异与未跟踪文档、截图保留且不提交。无并行 Agent；不切分支、不创建副本/worktree。使用已有合成模拟器 `yanxu-center-final-20261022`，测试前核对归属，不清库，不把组件测试冒充完整应用入口验证。本批不发布，不改版本、签名、题库或正式包。
