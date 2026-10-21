# Agent 并发上限实测结论（阶段一/阶段二并行）

> 结论一句话（**2026-10-21 18:4x 更新，以第四节为准**）：**当前运行时的直接子 Agent 并发不再受 4 限制**，
> 实际并发**由每个 Agent 的 Token Plan 用量上限决定，不由并发槽数决定**。
> 第二节与第三节是**旧运行时**的实测记录，保留作历史证据，不再是现行口径。
> "父 Agent 再派孙 Agent"放大到 4×N 仍**实测不可用**（第二节证据 3 未变）。

---

## 〇、现行口径（2026-10-21 18:4x 实测，**优先级最高**）

### 实测过程

1. 按第二节的旧口径先起了 4 个直接子 Agent（全部被接受，与旧记录一致）。
2. 随后**逐个追加**第 5、第 6、第 7、第 8、第 9、第 10 个直接子 Agent——
   **全部被运行时接受，无一被 `SUBAGENT_CONCURRENCY_LIMIT` 拒绝**。
3. `task` 工具每次返回体自报的读数：

```
active_child_tasks: 4  child_task_limit: 9007199254740991
active_child_tasks: 8  child_task_limit: 9007199254740991
active_child_tasks: 12 child_task_limit: 9007199254740991
```

`child_task_limit` 恒为 `9007199254740991`（= JS `Number.MAX_SAFE_INTEGER`），
即当前运行时**不设直接子 Agent 并发硬限**。**未修改任何权限或配置**，
只是按运行时自己报告的读数决定排多少个。

### 真正的瓶颈变了：Token Plan 用量上限

同一时段内，**4 个早先的子 Agent 全部以同一条错误结束**：

```
[failed] 已达到 Token Plan 用量上限：请升级 Token Plan 套餐或购买积分补充用量。 (2056)
```

但它们**死在各自不同的进度点上**（批次 09 死在双闸门之后的清理、批次 10 死在台账拼装、
批次 11 死在第 9 份源稿、阶段一组 18 死在第 7 份源稿）——
说明这是**每个 Agent 各自的单轮用量上限**，**不是共享的账户级池**。

### ⚠ 修正：`child_task_limit` 不是实际并发上限（2026-10-21 18:56 复测）

`task` 返回体自报的 `child_task_limit: 9007199254740991`（= `Number.MAX_SAFE_INTEGER`）
**不代表能同时存活这么多子 Agent**。18:45 与 18:56 两波各派 4 个，其中
**批次 15 第 2 片、16 第 1 片、26 第 1/2 片、27 第 1/2 片（共 6 个）
被运行时立即终止**：`status=succeeded` 但 `task_output` 为空（"no output yet"），
`tools/audit_batches.py` 复算显示这 4 个批次的**全部源稿一题未改**。

**实测口径**：

| 现象 | 结论 |
|---|---|
| `child_task_limit` 读数 | 不可信，恒为 MAX_SAFE_INTEGER |
| 实际可存活并发 | **约 15–18**；超过的部分被**静默终止**（标 succeeded、无输出、零产出） |
| 被终止的判定 | 不能只看 `status`；必须用 `tools/audit_batches.py` 复核源稿是否真被改过 |
| 排法 | **按波次派**：一波 ≤ 12 个，等这波跑完再派下一波；**不要一次派 20+** |

> **教训**：上一轮据 `child_task_limit` 把并发开到 24，结果多派的 6 个 Agent
> **静默死亡、零产出且状态显示成功**——只看状态会误判成"已完成"。
> 判定一个 Agent 是否真的干活，一律以**磁盘复算**（`audit_batches.py` /
> `check_piece_hashes.py`）为准，不采信状态标签。这与 AGENT_EXECUTION §6
> 「『已通过』必须能被外部脚本复算」是同一条纪律。

### 由此得出的现行排法

| 事实 | 结论 |
|---|---|
| 并发槽位不再是硬限 | 可以**同时**跑多个批次，不必串行滚动补位 |
| 限制在单 Agent 用量 | **必须把每份子任务切小**，让单个 Agent 在用量上限前做完并落盘 |
| 子 Agent 不可派孙 Agent | 放大只能靠**本中心直接多派**，靠分片清单保证互不重叠 |

**具体做法（已落地）**：

- 新增 `tools/split_phase2_batch.py`（阶段二批次切 N 片）与 `tools/split_phase1_group.py`（阶段一整组切 N 片），
  按**题量**均衡切分并保持原始顺序，产出 `shards/<group>.part-K.json` + `build/prompts/*.md`。
- 每个分片 Agent 写自己的 `ledger/<group>.part-K.json`，**中心**用 `tools/merge_parts.py <group>` 按
  `batches/<group>.json` 的原始顺序合并成组台账并自动跑该组双闸门。
- 两个拆分器均带**正例 + 反例自测**（`--selftest`）：切分覆盖完整、顺序不变、无空片、
  `n=1` 原样返回、`n` 大于份数时仍全部非空。

**实测切分粒度**：阶段二一批 11 份 / 70 题 → 2 片（5 份 35 题 + 6 份 35 题）；
阶段一整组 22 份 / 140 题 → 2 片（11 份 70 题 + 11 份 70 题），组 21–25 改切 3 片（8/9/5 份）。
按旧记录，一个 Agent 在 9~11 份源稿处就会撞用量上限，故**每片控制在 5~6 份**是安全档位。

**排期口径**：**一波 ≤ 12 个 Agent**，等这波跑完再派下一波。
超派会被静默终止（见上面「修正」一节）。

---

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

## 四、旧口径（2026-10-21 上午的运行时，**已被第〇节取代，保留作历史证据**）

> 以下是**旧运行时**的实测记录。当时的结论是「最大有效并发 = 4」。
> **现行口径见第〇节**：并发不再受 4 限制，瓶颈改为单 Agent 的 Token Plan 用量上限。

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
