# 交接：deepseek-fix-20261104

时点：2026-11-04｜分支 `task/deepseek-fix-20261104`｜基点 `3d0c3f6`｜仓库 https://github.com/ch15-55/learn-app.git

## 交付状态

本机可执行的修复、回归、设备证据和文档已完成。Git 分支/提交/远端 SHA 以最终 `git log`、`git ls-remote` 和本地 `build/deepseek-fix-20261104/root/git-final-receipt.json` 为准；本文件是**已测试候选与本地交付**的记录，不是正式发布。

- 实现提交：`882c790`（10 文件，3124 insertions）。
- 文档提交：`731ab48`（6 文件，1055 insertions）。
- 首次推送远端 `task/deepseek-fix-20261104` 为 `731ab48fe4733e25a83c2aa8797b44da6b5f5432`；本 follow-up 文档提交后的最终分支头以本地回执为准。

- 共享检出仍为 `task/ce-fix-20261103` / `3d0c3f6`；评测文档分支 `task/comprehensive-eval-20261104` / `912591e7` 是文档备份，不是 App 基线。
- C1 生产候选：`cn.yanxu.study` 2.0.33/76，**20,852,618B**，SHA-256 `615aa0855b5c3ca3bd1926f9f13b05daf95fee20e57fc2cf0808bcecfeb59e92`；非 debuggable；证书 `aeed2376…`；v2/v3 有效。
- 测试 APK：2,186,745B，SHA-256 `803c361ca062c0b960968820aae1abbf1198fc9a40c188f23c05f31f8c27ff1c`。
- API33 专用 AVD `yanxu-deepseek-fix-20261104-api33` 的装机 `base.apk` SHA 与 C1 一致；该 AVD 已停止。API36 **未启动**，不能继承上一轮。

## 结果数字

- 内容：运行时 **492 卷 / 2460 题**；归档 25 份 r6 历史卷 / 125 题；通用库 150 节点 / 1500 题；逐字重复题干 0。新增 3 份 `#keep` 卷；`math-050-c3` 已换矩阵题，`cs-114-c3` 保留。
- 当前默认计划（自然日 2026-11-04）扫描：**131 任务 / 118 绑定 / 13 词汇待记录 / 0 无题稿 / 0 范围错误**；配卷设备测试另一次 **130 / 117 / 13 / 0 / 0**；5 个 keep 任务全部五题并重开 DB 稳定。历史 2026-11-03 口径仍为 **132 / 114 / 5 / 13 / 0**。
- JVM：**116 类 / 949 例**，失败/错误/跳过/遗漏 0；116 XML 与 116 编译顶层 Test 类一一对应。
- 设备：配卷 1/1 通过；2× 字号 1/1 通过；横屏/小屏为**测试工具失败**（旋转未生效 / no Compose hierarchy），不是已证 App 缺陷；SAF material 重试 5/5 通过；覆盖安装 dist 2.0.33→C1 的 firstInstallTime 不变、装机 SHA 一致、8 类数据读回通过；旧版 2.0.25→2.0.33 因测试 APK `getVersionIndex` 缺失阻塞，未伪造。
- 性能（C1/API33/近上限，3 预热+30 正式）：搜索 30/30 p50/p95 592/624ms；保存 30/30 3651/3753ms；备份 30/30 5534/6188ms。备份峰值 Java 196,146,616B、PSS 252,383KB、`data.json` 18,344,092B；**未复现 OOM**，峰值约为 201,326,592B 的 97.4%。
- lint 本轮未重跑；旧评测 0 Error/59 Warning/2 Hint 只作历史参照，不是 C1 lint。

## 已改文件

生产/题稿：`app/src/main/assets/horizon_task_quizzes.json`、`app/src/main/assets/archive/horizon_task_quizzes_r6_archive.json`、`app/src/main/assets/task_quizzes.json`、`app/src/main/java/cn/yanxu/study/engine/TaskScopes.kt`、`app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt`、`app/build.gradle.kts`。
测试：`app/src/test/java/cn/yanxu/study/engine/DeepFix20261104RuleTest.kt`、`app/src/androidTest/java/cn/yanxu/study/DeepFix20261104QuizBindingDeviceTest.kt`、`app/src/androidTest/java/cn/yanxu/study/DeepFix20261104AdaptationDeviceTest.kt`、`app/src/androidTest/java/cn/yanxu/study/CeFix20261103JourneyDeviceTest.kt`（T-04 定位）。
文档：本目录 report/findings/coverage/evidence-index/ownership/handoff。

## 未提交保护项

他线 4 份 tracked 修改（`BackupManager.kt`、`LiveSchedule.kt`、`ScheduleAwareReminderWorker.kt`、`AuditFix20261102Round3Test.kt`）、`requirements/evidence/intensive-20261021/audit-table.json/.md`（内容与 HEAD 相同）、四份 Acceptance 未跟踪测试、`requirements/acceptance-20261102/**` 及既有未跟踪资料均未暂存、未提交、未清理。`dist/` 未改；未推 main、未建 Tag/Release。

## 残留与未验

- EV-01 基础/二轮大盘仍缺 96/102/66；13 个词汇待记录任务没有算通过。
- EV-04 正式签名轮换/迁移未执行；旧版 2.0.25 升级未完成。
- EV-05 未改 `BackupManager`（归属未接管）；完整 235 身份/坏包备份套件未在 C1 重跑。
- EV-06 横屏/小屏测试工具失败；未改生产 UI；T-06 baseline 被旧标签「编辑目标与规划规则」阻塞，9 入口未执行。
- U-01..U-09 均未验：真机/OEM、API36、真实 DeepSeek/OCR、自然通知、TalkBack、旧版升级、完整入口库存、长期收益、全库教材审定。
- 历史评测的 3 个设备失败、1 个 SAF 阻塞、14 个 setup 早退、CE-H01/R03 旧失败均保留，没有删除。

## 接手第一步

1. `git status --short`、`git branch --show-current`、`git log -3 --oneline`、`git ls-remote origin refs/heads/task/deepseek-fix-20261104`；核对本地 HEAD/远端 SHA 与 `build/deepseek-fix-20261104/root/git-final-receipt.json`。
2. 检查 `build/deepseek-fix-20261104/` 原始证据仍在；不要删除评测线 `build/comprehensive-eval-20261104/`。
3. 若要继续修复：先解决 T-06 的旧标签/baseline 和 EV-06 横屏/小屏工具问题；再决定是否接管 `BackupManager` 做 EV-05；最后再补基础/二轮大盘题稿。不要用通用题凑数或降低容量/断言标准。
