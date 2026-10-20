# 去重表与写入边界

日期：2026-10-20。基线：`main` 已提交 `b86b6f9`（文档头），2.0.6 发行源码 `612fa2f`，APK `16b5f8…e3a7c` / code49。

## 1. 工作区现状（B 开工前核对）

`F:\学习app` 的 `main` 有 A 的未提交改动，B **未读取后修改、未暂存、未 stash、未重置**：

```
 M app/src/main/java/cn/yanxu/study/data/AiActionRepository.kt
 M app/src/main/java/cn/yanxu/study/data/AiActions.kt
 M app/src/main/java/cn/yanxu/study/data/ChatRecords.kt
 M app/src/main/java/cn/yanxu/study/data/Repository.kt
 M app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt
 M requirements/prompt-next-2.0.7-ai-completion-and-integrity.md
?? drafts/_qc-dump/、（题稿 dump 与 QC 脚本若干）
?? tools/verify_205_release.py、tools/verify_h6_cpp_outputs.py
```

这些属于 A 或既有题稿流程。B 的隔离工作树：`F:\学习app-parallel85`，分支 `codex/parallel-85-20261020`，从 `b86b6f9` 建立；未占用 `F:\学习app-codex*` 等其他任务工作树，未使用 `yanxu-205-review` 模拟器。

## 2. 去重表

| A 的任务 | 已有交付物/证据 | B 的新增工作 | B 的输入依赖 | 为何不重复 |
|---|---|---|---|---|
| A01 工具结果进入下一轮决策 | 2.0.6 `delivery` §6、`AiActionDeviceTest` 8 项 | 只在 `final-85-assessment.md` 判定"AI 执行"维度时引用；不写探针 | A 的实际结果与真模型证据 | B 不实现、不重测执行层 |
| A02 幂等/写入/记录一致 | 同上；`requestId` 幂等用例 | 检查"数据已变但卡片显示失败"类证据是否覆盖，列入证据缺口 | A 的失败注入结果 | 同一执行层，B 不另写实现 |
| A03 预览绑定差异 | `task.replan` 预览→确认→撤回设备用例 | 只核对"用户看过的差异"是否有截图/状态证据 | A 的用例输出 | 不重复造预览 |
| A04 撤回绑定具体操作 | 字段级撤回、两次移动/重排用例 | 只在"数据可靠"维度引用；不跑撤回套件 | A 的用例 | 不重复 |
| A05 操作日志分行/有界 | 2.0.6 仍为 200 条 JSON 行（A 正在改） | 记录"日志有界未完成"作为数据可靠扣分项 | A 的最终实现 | B 不改存储 |
| A06 材料不能变成指令 | 提示词 + 执行层白名单 | 只在门槛 G2 引用；要求"仅总结材料"的真实模型证据 | A 的真模型调用 | B 不发付费请求 |
| F10 全域接入 | 23 工具、覆盖矩阵、3 条闭环 | 列出未接入域（课表写入/提醒时间/备份写入/任务删除）对日常的影响 | `ai-action-assistant-requirements.md` §3 | B 不接 API、不加工具 |
| 小测范围/绑定/carry | `TaskScopes`、`TaskScopeQuizTest` 9、`DefaultPlanQuizBindingTest` 4 | **消费覆盖结果**，算真实周 21 项任务的"有卷/无卷"，给出学生影响 | 题卷资产 + 真实计划 | B 不改算法、不补卷 |
| 设备归属保护 | `DeviceGuard.requireOwnedEmulator()` 修复 | 不使用其模拟器；B 若需交互另建 AVD | — | 设备隔离 |
| 版本/正式包/dist/65 条矩阵 | 2.0.6 manifest、矩阵、发行报告 | 只写独立评估与交接，不改这些文件 | 现有包身份 | B 不发布、不升版 |
| UI/字号/横屏/资料入口 | R02–R04/R07 + 截图 | 只看"组合旅程"的操作成本，不重测按钮 | 已有截图/用例 | 避免同批套件重跑 |

结论：**未发现 A 已开始 B 的同一工作**；B 不新增实现任务，不建立第二个排程/撤回/执行层。

## 3. B 允许写入（实际使用）

```
requirements/parallel-85/                     评分规则、周审计、旅程、证据索引、观察清单、终评、交接
requirements/evidence/parallel-85/20261020-b/ 聚合证据（无课名、无姓名、无院校、无原始课表）
tools/parallel_85/audit_study_week.py         只读对账分析器
```

未修改：App 业务源码、测试/资源、题稿与两份题库 JSON、Gradle、版本文件、`dist`、主线提示词、65 条矩阵、A 的未提交文件。

## 4. 合并方式

B 的分支只提交文档、聚合证据与只读分析器；**不自动合并到 main**，不覆盖 A 的发行或矩阵。主线在正常集成窗口审阅后合入，再用其最终包补必要旅程。B 的文档不构成发行依据，也不代表功能已验收。
