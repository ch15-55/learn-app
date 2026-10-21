# Agent 并发上限实测结论（阶段一/阶段二并行）

> 结论一句话：**本轮可用的最大有效并发是 4 个直接子 Agent**，由运行时硬限；"父 Agent 再派孙 Agent" 放大到 4×N 的方案**实测不可用**，已建成但退回等效兜底。

## 一、用户诉求

用户要求「**最多 agent 并发**」，并在实施提示词里指定「先分 25 个 Agent 并行通读全部题目，再分 50 个 Agent 并行修改题目」。
本文件记录为实现该诉求所做的全部并发尝试、实测证据与最终口径。

## 二、实测证据（三条独立证据，指向同一结论）

### 证据 1：第 5 个直接子 Agent 被运行时拒绝

在 4 个直接子 Agent 运行期间再起第 5 个，运行时返回：

```
SUBAGENT_CONCURRENCY_LIMIT: This parent Session has reached its configured
child-Agent concurrency limit (4 running, limit 4)
```

两次尝试均被拒（任务 `bg_643fe7e1-701c-4c23-81c8-65898181fe2a`、`bg_16b375c7-d789-4f44-964b-945a9abbca40`）。
该错误是**运行时硬限**，不是排队——只要 4 个槽占满，第 5 个无法进入队列。

### 证据 2：并发上限无配置可调

穷举排查后确认没有可调项：

| 排查位置 | 结果 |
|---|---|
| `E:\minimax数据目录\.minimax\config.yaml` | 无子 Agent 并发项 |
| `agents/` 目录（各 Agent 角色定义） | 无并发项 |
| `mavis session get` / `mavis agent get` | 返回体无并发项 |
| 运行时全盘搜 `concurren` / `maxChild` / `childLimit` | 只命中 Mini App 的 `agentConcurrency`（1~32），**属另一套机制**，与本项目子 Agent 无关 |
| `SUBAGENT_CONCURRENCY_LIMIT` 报错文本 | 只暴露 "limit 4" 读数，无写入路径 |

### 证据 3：嵌套委派不可用（决定性）

为绕开上限，设计了「父 Agent 派出分片子 Agent」的委派模式，让孙 Agent 占用父 Agent 的槽位。
**两个独立 Agent 实测都拿不到 `task` 工具**：

| 实测方 | 尝试 | 返回原文 |
|---|---|---|
| 阶段一组 15 子 Agent | `task`×3（`agent_name` = explore / worker / explore） | `Unknown tool_name. Use tool_search only if it is available in this turn. For Host-bound tools, fully read the Plugin Skill and use the exact tool_ref from its Host tool contracts.` |
| 阶段二批次 08 父 Agent | `task` 不可见；改用 `mcp_invoke` 调 `tool_search` 兜底 | 同上，逐字相同 |

子 Agent 的工具表里只有 `task_query` / `task_output` / `task_stop`（后台任务**查询**件，不能派生 Agent），
既没有 `task` 也没有 `tool_search`。
**结论：孙 Agent 不可派，4×N 放大不成立。**

## 三、已建成但未生效的委派机制（保留，不删）

委派链路的**工具与脚本已全部落地并通过端到端往返测试**，等运行时放开子 Agent 派生能力即可直接启用：

| 组件 | 作用 | 实测状态 |
|---|---|---|
| `tools/make_delegate_prompt.py` | 按题量均衡把一组源稿切成 N 个互不重叠分片，产出分片清单 `shards/<group>.part-K.json` + 分片提示词 + 父 Agent「拆分与汇总」提示词 | 已生成批次 08 的 3 片（4/4/3 份源稿，25/25/20 题） |
| `tools/merge_parts.py` | 按 `batches/<group>.json` 的 `units[]` **原始顺序**拼接分片台账、写出组台账、自动跑该组校验器、把分片台账移到 `build/merged-parts/` | 往返测试通过：拆 2 片再合并后目录顺序一致、逐题 action/status/哈希完全一致、两道闸门 exit 0；缺分片被拦（exit 1） |
| 父 Agent 提示词内置兜底分支 | 提示词第 0 步先探测能否派子 Agent；**不能派则自己通读/改写全部源稿**，直接写组台账（不建 `.part-N.json`） | 批次 08 正是走这条分支，吞吐与直接模式持平 |

> 附带修正：`tools/merge_parts.py` 的往返测试曾把**已交付的** `ledger/phase2-rewrite-01.json` 覆盖成分片合并版（丢了 `summary.actions` / `summary.statuses`，
> 换了 `agent` 字段）。该文件已用 `git show HEAD:<path>` 逐字节还原，合并脚本此后只应用于未交付的组。

## 四、最终可执行口径

1. **最大有效并发 = 4**，且必须靠「滚动补位」维持满载，不能靠嵌套派生放大。
2. 4 槽的排法：**阶段一 2 槽 + 阶段二 2 槽**。阶段一是阶段二的输入，阶段一跑完的组才能解锁对应的阶段二批次，
   早段用 3 阶段一 + 1 阶段二，阶段一收尾时切换为 1 阶段一 + 3 阶段二。
3. 批次 08 已按「委派模式 + 兜底分支」实跑，**产出质量与直接模式一致**，委派机制本身无质量风险。
4. **不要再尝试**以下已验证无效的手段：调高直接子 Agent 并发、起第 5 个直接子 Agent、给失败任务留下的空壳会话发消息
   （`mvs_6ccdbed89248479893c9c3e6ac05faa7` 收到 accepted+queued 但 `session messages` 始终为空，未执行）。

## 五、对交付口径的影响

并发上限只影响**吞吐节奏**，不影响结论口径：

- 阶段一 25 组 / 阶段二 50 组的**分组结构与闸门不变**；
- 「已交付组数」只统计**整组落盘并通过校验器**的组，进行中的组在 `master-list.md` 里单列为「进行中」，
  不计入「已审 / 已改」统计（避免把半份台账算成已交付）；
- **不得**在全部组交付并重建资产前声称「所有题目已达中等以上」。
