# 并行 C 线交接：AI 本地数据修改边界专项

- 线：并行 C（安全与一致性测试线） · 完成时间：2026-10-22
- 结论文件：`requirements/parallel-ai-data-boundary/results.md`
- 证据：`requirements/parallel-ai-data-boundary/evidence/`（`device-audit-test.log.txt`、`jvm-audit-test.log.txt`）
- 所有权：`requirements/parallel-ai-data-boundary/ownership.md`

## 1. 已完成到哪一步（可复算数字）

- 设备用例 `ParallelAiBoundaryAuditDeviceTest`：**15 项，实跑 15 项，通过 15 项，失败 0 项**（`OK (15 tests)`，Time 5.195s）。
- JVM 用例 `ParallelAiBoundaryAuditTest`：**12 项，实跑 12 项，通过 12 项，失败 0 项**（逐条 PASSED 记录在 `evidence/jvm-audit-test.log.txt`）。
- 合计期望 27 项、实得 27 项、通过 27 项，覆盖完整；六类边界（同名与上下文变更、局部保护与字段白名单、批量授权、预览过期与重复确认、撤回与后续修改、外部内容只是数据）**每一类都有至少 1 条正例 + 1 条负例实跑**。
- 实际改动文件仅 4 个：两个新增测试文件 + 本目录的 `ownership.md` / `results.md` / `evidence/`。**没有改任何生产代码、共享测试类、构建配置、版本号、题稿、`dist/`。**

## 2. 在飞的部分 / 当前状态

- 无在飞后台 Agent；本线本轮已收口。
- 本线自有 AVD `yanxu-aiboundary`（emulator-5766）**已在本线收口时关闭**（`adb -s emulator-5766 emu kill`），未占用也未停止其它线 AVD（`yanxu-par-pdf`、`yanxu-live-reflow` 等均为他人，仍在运行）。要复现时重新起同名 AVD 即可。
- 构建产物位置：工程自身正常输出目录 `F:\yanxu-build\743691007\app`（工程既有配置，本线未改）；本线另把两个 APK 复制到仓库内 `build/parallel-ai-slot/apk/`（`build/` 已被 .gitignore 覆盖，未进提交）。

## 3. 已知问题与未验证项

- **未连真实模型**：生成请求 0 次，无凭据、不允许付费调用。**不能**据此声称真实模型抗提示注入已验证、也不能声称 RAI 类真实复验在本轮通过。
- **残余风险 R1（需 AI 负责人决策）**：授权轮内，模型因本地内容里的注入指令发出的写调用会被执行（`notes.update` 直接落盘）；删除类仍停在预览等用户确认。最小复现已固化在 `ParallelAiBoundaryAuditDeviceTest.withinAnAuthorizedRoundTheLocalLayerCannotTellInjectedIntentApart`。本线按纪律**只提交复现与证据，不改产品**。
- **残余风险 R2（需产品/AI 决策）**：本地层只拦「点名保护」对象；用户未点名、模型顺手改的其它目标不被拦（字段有 `onlyRequestedFields` 约束，目标没有）。
- **残余风险 R3**：本轮跑在 debug 构建 + 含其它线未提交改动的工作区源码上，非 release 正式包。候选在并行变化时，旧包结论不能直接套到新包；若要用于发版，需在身份核验过的 release 包上定向复现。
- **未覆盖**：40 工具 / 15 数据类型未全覆盖（只覆盖 AI 边界相关工具）；`score.correct` 类成绩/进度重复推进未实跑；未涉及 OCR、备份全回归、性能、新功能；不涉及版本号与发版。

## 4. 下一位接手的第一步

1. 先读 `requirements/parallel-ai-data-boundary/results.md`（第 4 节是交办清单），再决定 R1/R2 是走提示词层还是执行层。
2. 若要在 release 正式包上复现：先核 `dist/manifest.json` 与实际 APK 的 SHA-256，再用同一 release 签名重建**匹配**的 androidTest 包，在身份核验过的 AVD 上跑 `ParallelAiBoundaryAuditDeviceTest`；**旧包上的结论不能直接套到新包**。
3. 若本线要关闭模拟器：`adb -s emulator-5766 emu kill`（只关本线自己的 AVD）。
4. 任何对本线两个测试文件的改动，都要保持 `build/` 之外的产物不外泄、不把临时补丁带进主干。

## 5. Git 状态

- 本线只按所有权路径提交（`requirements/parallel-ai-data-boundary/` + 两个新增测试文件），**不 `git add .`**、不提交他人暂存内容。
- 分支：沿用现场共享分支 `task/app-fix-2.0.17-r217-and-assets`（本线未新建/切换分支、未合 main）。
- 提交与推送记录：
  - 提交：`bcf9e9e55ae089408e7a3c2bf0c163aa04e7de7e` — `test(ai): add AI local-data modification boundary audit (parallel C)`（7 files, 750 insertions，只含本线所有权路径）
  - 推送：`git push origin task/app-fix-2.0.17-r217-and-assets` → `063702e..bcf9e9e`，**成功**
  - 远端核对：`git ls-remote origin refs/heads/task/app-fix-2.0.17-r217-and-assets` = `bcf9e9e55ae089408e7a3c2bf0c163aa04e7de7e`，与本地 HEAD 一致
  - 提交前检查：`python tools/git_backup_check.py` → `STAGED_CHECK files=7 bytes=51405 problems=0`；`git diff --cached --check` 无告警
  - 状态区分：以上为**工作区备份快照 + 已测试交付**；本线**未发布**任何安装包（不负责发版，`dist/` 未动）
- 注意：被测源码是**构建当时的工作区内容**（当时 HEAD `f393d4f` + 其它线未提交改动）；这些改动随后由其它线提交，本线提交为 `bcf9e9e`，**本线未在新 HEAD 上重新构建**。
