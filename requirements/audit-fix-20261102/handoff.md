# 交接：审计修复轮 2026-11-02

根会话 `mvs_b34ef69d13c9455ea40d9b9a492a9c4b`；目录 `F:\学习app`；分支 `task/audit-fix-20261102`；origin `https://github.com/ch15-55/learn-app.git`。
审计基线 `1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`（与审计记录一致）。
逐项状态见[issues.md](issues.md)；路径归属见[ownership.md](ownership.md)。

## 一、可复算结果

| 检查 | 命令 | 已读/期望/遗漏 | 通过/失败/跳过 |
|---|---|---|---|
| 改前基线全量 JVM | `.\gradlew.bat :app:testDebugUnitTest --console=plain` | 108 类 / 828 例 / 遗漏 0 | 828 / 0 / 0 |
| 审计 20 例迁入正式套件后首跑（改前） | `.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.AuditFix20261102Test` | 20 / 20 / 0 | 9 / 11 / 0（11 个反例失败＝缺陷证据） |
| 收口全量 JVM | 同"改前基线全量 JVM"命令 | 110 类 / 871 例 / 遗漏 0 | 871 / 0 / 0 |
| 收口新增两类 | `--tests cn.yanxu.study.engine.AuditFix20261102Test --tests cn.yanxu.study.engine.AuditFix20261102RulesTest` | 2 类 / 43 例 / 遗漏 0 | 43 / 0 / 0 |

复算命令（只读磁盘现文，不依赖 Gradle 摘要）：

```powershell
python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest
python -X utf8 build/parallel-core-20261031/recount_tests.py build/audit-fix-20261102/before-full-xml
python -X utf8 build/parallel-core-20261031/recount_tests.py build/audit-fix-20261102/before-audit-xml
```

原始证据位置：`build/audit-fix-20261102/before-full-xml/`（改前全量 XML）、`build/audit-fix-20261102/before-audit-xml/`（改前反例 XML）、`app/build/test-results/testDebugUnitTest/`（收口全量 XML）、`app/build/reports/tests/testDebugUnitTest/index.html`（收口 HTML 报告）。临时证据只在 `build/`，不入 Git。

分母变化说明：改前 108 类 / 828 例；收口 110 类 / 871 例。新增 2 个测试类共 43 例（审计 20 例迁入 + 本轮规则 23 例）。本轮没有删改既有测试断言，既有 828 例全部仍通过。

## 二、本轮改了什么（按批次）

1. **学习证据口径**：A01 基础达标门槛统一到 80%；A02 混合卷按应用题子集计分；A03 错题重做改走统一归档规则；A04 手动自评不再冒充客观作答并补反馈回执；A05 跨日重做独立保存；A06 完成副本不再算复测/客观应用记录；A07 报告与周建议统一按"独立首测"口径。
2. **界面与筛选**：A10 考前篮子继承完整筛选；A37 周建议文案与实际执行动作一致。
3. **排程/计时/提醒**：A15 落盘失败不再清空计时恢复锚点；A16 到点提醒不再跳到明天；A18/A20 考试周系数与假期上限接入实际排程；A21 换科不得越出可学习窗口；A23 切换学期释放旧的学期结束日；A24 历史任务默认只看不自动计时；A25 步骤位图不再当作完成数量；A26 "只有15分钟"不再重复扣除已排任务预算。
4. **AI**：A27 错题 AI 取消/进程结束后不再卡在"进行中"；A29 确认与取消互斥；A30 撤回不再覆盖后来的手工编辑；A33 聊天撤回提醒走真实设置桥接；A34 多轮用量累计；A35 隐私说明覆盖工具查询回传；A36 讲题反馈绑定发起时的内容版本。
5. **数据保留/导出**：A08 参考答案真的落库；A13 生词满额明确拒绝而不是静默删除；A32 损坏聊天描述的备份被拒绝；A38 长文超限明确拒绝；A39 文字资料改为每份一行；A41 打印展开小测题面、选项与解析。

逐条的原始现象、修改路径与回归断言在 issues.md，不在这里重复。

## 三、未验边界（不得当成已通过）

- **未跑 lint**：本轮没有执行 `:app:lintDebug`，警告数未复算。
- **未构建 APK**：没有 `assembleRelease`，**没有候选包身份**（无大小/摘要/签名/装机摘要）；`dist/` 未动，正式包仍是 2.0.31/74。
- **未跑设备回归**：androidTest 一条未跑。A03/A05/A08/A15/A17/A24/A27/A29/A30/A33/A39 明确需要设备层复核。
- **未做真机/真实 AI/OCR/长期观察/性能分位/无障碍实测**（V01、V02、V05、V06）。
- **未改题稿**：A14 的解析错误与 2 对重复题干未修，全库学科审定未做（V04）。
- **未完成修复**：A11、A12、A14、A17、A22、A28、A31、A40、A42 —— 理由与下一步在 issues.md 对应条目。
- **口径偏差（据实记录）**：A18 在"当天总量"层打折，未在份额层把复习与新学分开，考试周当天的复习块可能被一并压缩，设备层未核对。
- **A29 交错未实跑**：取消改成事务内读改写，但"确认已提交、取消后到"的真实交错没有用可控挂起点复现。
- 模拟器、合成环境的结果都不扩大为真机结论；本轮连模拟器都没有启动。

## 四、在飞任务

无。4 个只读定位子代理全部已结束；主会话无后台构建或设备任务。

## 五、工作树保护

未归属的既有改动一律保留原样，未暂存、未提交、未清理：`requirements/evidence/intensive-20261021/audit-table.{json,md}`、
`requirements/ai-ui-comfort/evidence/*.png`、`requirements/comprehensive-review-20261022/**`、`requirements/prompt-*/**`、
`requirements/startup-review-20261024/**`、`requirements/reliability-20261031/receipts/**`。
未建 clone、镜像、worktree 或本地副本；构建输出留在仓库 `build/` 与 `app/build/`。

## 六、接手第一步

1. 核对分支与远端：`git branch --show-current`、`git remote -v`、`git log -3 --oneline`，确认 `task/audit-fix-20261102` 与远端 SHA 一致（推送结果见提交说明与 `git ls-remote`）。
2. 复算 JVM 数字：
   `python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest`
   期望 `classes=110 read=871 passed=871 failed=0 skipped=0 omitted=0`。
3. 若要补设备证据：先跑 `python tools/check_repository_hygiene.py` 与 `python tools/git_backup_check.py`，再按上一轮的 AVD 规范起专用模拟器，
   优先复核 issues.md 里标为"待设备验证"的条目（A15/A27/A29 优先，它们直接关系到学习时长与 AI 撤回的正确性）。
4. 若要继续修复剩余项，从 A11（整卷结束流程）入手，它连带 A12；随后 A22（撤回换科快照）与 A40（PDF 删除补偿）都需要配套设备故障注入。

## 七、Git 备份

本轮提交只推任务分支，未推 main、未创建 Tag/Release、未改 `dist/`。

| 项 | 值 |
|---|---|
| 分支 | `task/audit-fix-20261102`（origin 同名分支已建立跟踪） |
| 基线 | `1a70851cbca9b3bcf0de6d8150116257fc7bbbb5` |
| 收口 HEAD | `cf097c2257f651198d7847ba4ff29c537f54bdb9` |
| 远端 SHA | `git ls-remote origin refs/heads/task/audit-fix-20261102` → `cf097c2257f651198d7847ba4ff29c537f54bdb9`（与本地一致） |
| 提交批次 | 4 批：学习证据口径 / 排程计时提醒 / AI / 资料容量+回归+版本文档 |
| 仓库检查 | `python tools/check_repository_hygiene.py` → errors 0、missing 0；`python tools/git_backup_check.py` → problems 0 |
| 构建环境 | JDK Temurin 17.0.20.1、Gradle 8.11.1（wrapper） |

机器可读副本：`build/audit-fix-20261102/git-final-identity.json`（临时证据，不入 Git）。

Git 备份不等于已测试交付，更不等于已发布；学习数据的设备外备份仍需用户主动导出。

