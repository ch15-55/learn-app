# 阶段一 → 阶段二 衔接说明

## 分片对应关系

- 阶段一：`requirements/medium-plus-2026-10-21/batches/phase1-read-NN.json`（25 组）
- 阶段二：`requirements/medium-plus-2026-10-21/batches/phase2-rewrite-NN.json`（50 组）

两阶段覆盖**同一批 555 份源稿 / 3,525 道题**，只是切分粒度不同（阶段一 25 组、阶段二 50 组）。
每个阶段二分片清单的 `units[].phase1Ledger` 字段标明该源稿的审读结论在哪份阶段一台账里，
**改稿人只读自己需要的台账，不必遍历全部 25 份**。

## 阶段二的前置条件

阶段二改稿依赖阶段一结论，**必须在对应阶段的台账已落盘后才能启动**。
启动前用下面两条命令核对：

```powershell
cd F:\学习app
python tools/medium_plus_ledger_status.py phase1   # 应显示 25 组全部「完成」
python tools/medium_plus_report.py phase1          # 阶段一状态分布与可接入口径
```

若某组未完成，**不要**跳过它去跑阶段二对应组——否则改稿人拿不到 `rewriteDirective`，
只能凭猜测改题，这违反本轮「按台账改写」的要求。

## 滚动波次调度（并发上限 4）

运行时的子 Agent 并发上限实测为 **4**（`SUBAGENT_CONCURRENCY_LIMIT: 4 running, limit 4`），
无法通过配置调高。因此：

- 一次最多同时跑 4 个改稿 Agent；
- 每有 1 个完成，立即用 `task` 启动下一个未启动的组，保持 4 个槽位满载；
- 全部 50 组按 `phase2-rewrite-01` … `phase2-rewrite-50` 顺序推进；
- 改稿 Agent **只写自己清单内的源稿**，不同组之间文件不重叠，因此无需互斥协调。

## 阶段二的验收

全部 50 组完成后：

```powershell
cd F:\学习app
python tools/medium_plus_report.py phase2              # 改动类型与改后状态分布
python tools/check_quiz_rework.py                      # 知识点稿结构校验（难度下限=中等）
python tools/audit_h6_quizzes.py                       # 任务卷内容级审计
python tools/audit_quiz_bank.py                        # 题库抽题不变量
```

`check_quiz_rework.py` 在本轮改造后**应当全部 150 个节点通过**（难度分布 中等7/较难3）。
若仍报 `difficulty 应为 2` 之类的错，说明该节点的 q1/q2 还停留在简单题，属于阶段二未改完。

## 边界提醒

- 改稿 Agent 不得执行任何 git 命令；备份由中心统一按 `GIT_WORKFLOW.md` 提交推送。
- 改稿 Agent 不得创建本项目或其文件的本地副本，直接在 `F:\学习app` 内读写。
- 改稿 Agent 不得改 `app/src/main/assets` 正式资产、不得构建 APK、不得改排程/计时/AI 权限等业务。
- 实质改题时 `manifest.revision` 递增、`assessmentId`/`taskId`/`nodeId`/`scope.fingerprint` 保持不变。
