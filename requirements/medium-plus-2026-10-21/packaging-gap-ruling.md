# 打包缺口裁定：已发布任务卷只有 139 / 380

> 结论：**运行中的 App 只装载了 380 份 h6 任务卷中的 139 份（695 / 1900 题）**。
> 差额 241 卷 / 1205 题已写完、已终检，但从未进入打包资产。
> 本轮不修（提示词要求「不直接覆盖正式 assets」），列为最高优先级接入交接项 **H-0**。

本文所有数字均由本轮实测得出，可复现；不含任何估计值。

---

## 1. 复现方式

新增只读工具 `tools/diff_generated_assets.py`：拦截 `pathlib.Path.write_text`，
让两个生成器在内存里跑完并把写入内容截获，再与已提交资产逐题比对。
**正式 assets 一个字节都没有被改动。**

```powershell
python tools/diff_generated_assets.py
```

输出：

```
[task_quizzes.json]        committed=1500 regenerated=1500
  only-in-committed=0 only-in-regenerated=0 changed=0
[horizon_task_quizzes.json] committed=695 regenerated=1900
  only-in-committed=0 only-in-regenerated=1205 changed=3
  - h6-2027-03-19-math-007-r2-q2: answers
  - h6-2027-06-07-probability-keep-w23-q5: prompt
  - h6-2027-07-07-probability-keep-w27-q2: prompt,options,explanation
```

报告落盘：`requirements/medium-plus-2026-10-21/asset-regeneration-diff.json`。

---

## 2. 两条资产链的现状不同

| 资产 | 已提交 | 重新生成 | 差异 | 判定 |
|---|---|---|---|---|
| `task_quizzes.json`（知识点稿，150 节点 / 1,500 题） | 1,500 | 1,500 | **0** | 链健康，无陈旧 |
| `horizon_task_quizzes.json`（任务卷，h6） | 695（139 卷） | 1,900（380 卷） | 1,205 题**从未上线** + 3 题内容陈旧 | **存在打包缺口** |

`task_quizzes.json` 由 `tools/generate_quizzes.py` 从 `drafts/quiz-rework/` 生成，
已提交版本与当前源稿**逐题完全一致**，这条链没有陈旧问题。

---

## 3. 根因（已用 git 历史定位到具体提交）

| 提交 | 日期 | 做了什么 | 仓库内 h6 源稿数 | 打包资产卷数 |
|---|---|---|---|---|
| `8f5635d` | 2026-10-19 | 修正 math-001-r2 区间解析，记下 1.7.13 接入范围 | 139 | **139（695 题）** ✅ 与当时源稿一致 |
| `23e6da0` | 2026-10-19 | 「全程计划题稿补全（batch-15~38，205 任务 / 1025 题），全库 380 任务 1900 题终检 PASS」 | **380** | 未重建资产 ❌ |
| `acd4efb` | 2026-10-19 | 质检修正 3 处答案与解析矛盾 | 380 | 未重建资产 ❌ |

实测提交树上的源稿数量：

```
8f5635d  tracked questions.json = 164   （139 h6 + 25 r6）→ 生成 139 卷 × 5 = 695 题
acd4efb  tracked questions.json = 405   （380 h6 + 25 r6）→ 应生成 380 卷 × 5 = 1900 题
HEAD     tracked questions.json = 405
```

`git log -- app/src/main/assets/horizon_task_quizzes.json` 只有 `8f5635d`、`8310b0f`、`9e8f715`
三条记录——`23e6da0` 与 `acd4efb` 都没有碰过资产文件。

**结论：资产是在 139 卷的世界里构建的，此后源稿扩到 380 卷，资产从未重建。**
这就是 `published-difference-ruling.md` 里那 3 处差异的真正背景——它们不是孤立错误，
而是「资产停在 139 卷时代」的同一个症状。

---

## 4. 这对 App 意味着什么

`app/src/main/java/cn/yanxu/study/data/Repository.kt:25`：

```kotlin
val horizonQuizzes: HorizonQuizCatalog by lazy {
    context.assets.open("horizon_task_quizzes.json").bufferedReader().use{...}
}
```

App 直接读这份资产。因此**用户手上的版本目前只抽得到 139 份任务卷**，
另有 241 份写好的任务卷在源码里躺着，抽不出来。

缺失卷按知识点分布：

| 知识点 | 缺失卷数 |
|---|---|
| cs | 91 |
| english | 67 |
| cpp | 47 |
| co | 10 |
| net | 10 |
| os | 9 |
| politics | 7 |
| **合计** | **241** |

两份覆盖账本 `requirements/evidence/1.7.12-quiz-coverage.json` 与
`1.7.13-quiz-coverage.json` 同样停在 `trackedManuscripts=164 / usablePapers=139 / questions=695`，
一并陈旧。

---

## 5. 为什么本轮不立即重建

### 5.1 重建会立刻发布已知有缺陷的题

`tools/audit_h6_quizzes.py` 的 24 处长度泄答按上线状态交叉：

| 状态 | 处数 |
|---|---|
| 已在 App 上线（h6） | 7 |
| 从未上线（h6 8 处 + r6 9 处） | 17 |

其中 **8 处属于重新生成会带出的 h6 卷**，例如：

- `h6-2027-01-14-english-vocab-keep-w2-q5`（2.72 倍）
- `h6-2027-05-30-english-reading-keep-w21-q5`（2.41 倍）
- `h6-2026-12-19-cs-106-s0-q5`（2.17 倍）
- `h6-2027-01-30-english-137-r2-q5`（2.50 倍）

另外阶段一通读已经在这些从未上线的卷里查出多处学术缺陷
（如 `net-keep-w17-q5` 的错项无推导路径、`math-051-*` 的答案错指、整卷换皮泄题）。

**现在重建 = 把 241 卷缺陷一次性推给用户。所以重建必须排在阶段二改写之后。**

### 5.2 结构上不会引入新的排除

生成器对全部 380 份 h6 稿件做结构校验，实测仅 25 份 r6 被排除
（原因：`任务身份不能对应全程单元`，因 taskId 不以 `h6:` 开头），
380 份 h6 全部通过结构校验。重建本身不会少出卷。

### 5.3 `applied` 标记不会丢

实测：380 份 h6 源稿中 `applied=true` 的题目 **0 道**；
已提交资产中 `applied=true` 的题目也是 **0 道**；
`requirements/evidence/1.7.13-applied-review.json` 的 `items` 为 **空**。
生成器规则是 `accepted_applied(...) or question.applied`，
两侧都是空集，所以重建前后 `applied` 分布一致，无回归风险。

> 附带记录：**「应用题」标记当前在整个任务卷体系里是空转的**，
> 侧车账本从未录入过任何一条。这属于既有状态，不在本轮改动范围，
> 但接入阶段若要展示「应用检测」，需要先补侧车账本。

---

## 6. 交接项 H-0（本轮未执行）

| 项 | 动作 | 触发条件 | 验收 |
|---|---|---|---|
| **H-0** | 重建 `horizon_task_quizzes.json` 并同步两份覆盖账本 | **阶段二改写完成后** | 资产 1,900 题 = 380 卷；`diff_generated_assets.py` 报 changed=0；账本 `usablePapers=380` |

执行命令：

```powershell
python tools/build_horizon_quizzes.py     # 写 assets + requirements/evidence/1.7.13-quiz-coverage.json
python tools/diff_generated_assets.py     # 复验：应报 changed=0
```

### 6.1 需要用户拍板的一个范围问题

重建会把 App 的任务卷从 139 卷一次性变成 380 卷（题量约 2.7 倍）。
这是**用户可见的功能面变化**，不是纯粹的缺陷修复。请确认走哪一条：

- **一次性全量**：380 卷同时上线。实现最简单，但首次打开计划页的体量变化最大。
- **分批灰度**：先放量一部分（例如按知识点或按周次），观察题目表现再铺开。需要额外一版权限/白名单配置。

在用户明确之前，本项按「一次性全量」准备命令，但不执行。

### 6.2 历史作答不得重判

与 H-4 同源：241 卷从未上线，所以用户没有这批题的历史作答；
但已上线的 139 卷中，有 7 道带长度泄答的题和 3 道答案陈旧的题，
它们的**旧成绩对应旧题面**。重建后 App 不得用新题面/新答案重判历史作答。
新旧对应关系需在接入验收中单独确认。

---

## 7. 与既有文档的关系

- `published-difference-ruling.md` 里的三处差异**裁定不变**（源稿正确、打包陈旧），
  但它们是症状而非全部；本文件给出的是根因与完整差额。
- `template-entry-review.md` 的 H-1 与本文件的 H-0 是**同一件事**，
  以本文件 H-0 为准（口径更全：不止 3 题，而是缺 1,205 题）。
- 本轮**未修改任何正式资产**，也未构建 APK；
  `tools/diff_generated_assets.py` 是新增的只读核验工具。

> **交接项已合并去重**：本文件的 H-0 在统一交接单
> [`app-line-handoff.md`](app-line-handoff.md) 中同样是 **H-0**，
> 并补齐了"一次性全量 vs 分批灰度"的产品拍板项、H-1 复跑清单与 H-2 账本同步项。
> 交接单是唯一入口。
