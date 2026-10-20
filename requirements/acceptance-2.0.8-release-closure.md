# 2.0.8 Release 收口与真实闭环核对

日期：2026-10-20。分支 `main`。基线 2.0.7 / code50（`9c4941c`，交付文档 `f220c88`）。
本轮结论：**在 2.0.7 上复现并修掉了一个会让老用户升级直接失败的缺陷，因此发包 2.0.8 / code51**；其余为 release 补验、覆盖升级、分层统计与文档口径更正。

---

## 0. 先更正上一轮写错的证据口径

上一版交付把 96 项设备结果写成了“本版通过”，但没有区分它们跑在哪个包上。事实是：

| 证据 | 实际对象 | 能证明什么 | 不能证明什么 |
|---|---|---|---|
| JVM 473 例（2.0.7）/ 474 例（2.0.8） | 源码的单测 | 纯逻辑、解析、边界 | 不涉及设备行为 |
| 96 项设备用例（2.0.7 记录） | **debug** APK（`connectedDebugAndroidTest` 会装 debug 包） | 2.0.7 源码在 API33 上的行为 | **不能**当作正式包功能回归 |
| 2.0.7 身份核对（dumpsys / apksigner / base.apk 哈希） | `dist/YanXu.apk` `ca91120d…` | 包身份与签名正确 | 不等于功能通过 |
| 本轮 release 补验 | 冻结的正式包（2.0.7 `ca91120d…`，2.0.8 `e162a04c…`） | 见第 3 节，逐条列了跑在哪个包、哪些用例 | 没跑的仍不算通过 |

原始日志一份没删。2.0.7 的 `device-207-*.log` 保留原样，标题也没有改成 release；本文件是新增的口径更正记录。

另外修正一处小事：`dist/*.apk.sha256` 在 2.0.7 提交时漏了暂存，仓库里仍是 2.0.6 的哈希。本轮已按实际产物重写并在本次提交里说明。

---

## 1. 输入身份

| 项 | 2.0.7（已被取代） | 2.0.8（本轮交付） |
|---|---|---|
| 源码版本 | 2.0.7 / code50 | **2.0.8 / code51** |
| APK 字节 | 18,968,697 | **18,968,681** |
| SHA-256 | `ca91120dfca6c259e0ae64716e397e0cc97045e2f998149b7138fdb2b5555366` | `e162a04c23e62e18b2316cbd6908ff89e8a26910616047dc64805184163ca0b4` |
| 包名 | `cn.yanxu.study` | 同 |
| 证书 | `aeed2376…6f3c61ec9`，v2+v3，v1 关 | 同（未换签名） |
| 安装后 base.apk | 与 dist 一致 | 与 dist 一致（每次设备批次前后都核对） |
| 冻结副本 | `/f/yanxu-release-207/YanXu-2.0.7-code50.apk` | `/f/yanxu-release-207/YanXu-2.0.8-code51.apk` |

冻结目录在仓库外，不入库。`dist/manifest.json` 描述的是 2.0.8。

---

## 2. 本轮发现的发布阻塞缺陷（已复现、已修）

**现象**：2.0.6 → 2.0.7 覆盖安装后，App 打开即提示“输入内容无效，请检查必填项、数值范围和文件格式”，操作日志没有迁移，所有旧记录仍留在旧结构里。

**根因**（设备堆栈，`requirements/evidence/2.0.7-release-closure/upgrade-diagnostic.txt`）：

```
java.lang.NullPointerException: Parameter specified as non-null is null:
  method cn.yanxu.study.data.AiActionRecord.copy, parameter previewFingerprint
  at ...migrateAiActionLog(AiActionRepository.kt:236)
  at ...Repository$initialize$2(Repository.kt:32)
```

2.0.6 的记录没有 `undoable / previewFingerprint / truncated / round` 四个字段。Gson 反射构造时把缺的 String 留成 null，迁移里的 `old.copy(...)` 立刻 NPE；`initialize` 是一个事务，异常让**整次启动回滚**，所以既没迁移，也没有任何用户可见的正确提示。

**修复**（`data/AiActions.kt`）：旧行先用全可空 DTO 解析，再逐字段补默认值，绝不假设旧行有新字段；同时按 2.0.6 的实际语义恢复可撤回标记——已成功、未撤过、留有 before 的记录 `undoable = true`，未确认的预览仍不可撤回。

**回归测试**：`LegacyLogUpgradeTest`（2 例）直接构造 2.0.6 形状的旧行，跑 `initialize` 并断言：旧单行被删、3 条记录迁出、幂等键建好、索引 3 条、旧成功记录仍可撤回、重复启动不重复迁移。

**真实升级验证**：见第 4 节。

---

## 3. 正式包上实际跑过的功能结果

不用 `connectedDebugAndroidTest`（它会把目标 App 覆盖成 debug），改为：
1. 安装冻结的正式 APK；
2. 只安装 release 变体的测试 APK（`-PyanxuTestBuildType=release :app:assembleReleaseAndroidTest`，签名相同、目标包相同）；
3. `adb shell am instrument` 显式运行；
4. 每个批次前后核对 `/data/app/.../base.apk` 的 SHA-256。

### 3.1 2.0.7 包（`ca91120d…`）

| 套件 | 结果 |
|---|---|
| AiActionConsistencyTest | 12 |
| AiActionNewToolsTest | 8 |
| AiChatLoopDeviceTest | 2 |
| BackupRoundTripAiStateTest | 1 |
| StudyFlowDeviceTest | 2 |
| Visual170DeviceTest | 1 |
| Regression204UiTest | 4 |
| Round1710UiTest | 1 |
| NavigationTest | 首跑 1 例失败（`Failed to perform text input.`），同一包重跑 2 次通过 → 判为 UI 输入竞态，非 release 专属 |
| ChatMultiAttachmentTest（专用 AVD `yanxu-chat-multiselect`） | 4 |

### 3.2 2.0.8 包（`e162a04c…`）

| 套件 | 结果 |
|---|---|
| AiActionConsistencyTest | 12 |
| AiActionNewToolsTest | 8 |
| AiChatLoopDeviceTest | 2 |
| BackupRoundTripAiStateTest | 1 |
| BackupEdgeCasesTest（新增） | 2 |
| NavigationTest | 1 |
| StudyFlowDeviceTest | 2 |
| Regression204UiTest | 4 |
| Round1710UiTest | 1 |
| Visual170DeviceTest | 1 |
| **合计** | **34 例通过，0 失败**；批次前后 base.apk 均为 `e162a04c…` |
| ChatMultiAttachmentTest（专用 AVD） | 4（见下节补记） |

这些用例覆盖：真实聊天入口的“查→改→读回→撤回”、一条回复多操作分别撤回、并发同请求只执行一次、预览过期不执行、两次移动撤第一条、字段级撤回、时间/分数更正独立、只读材料零写入；任务/课表/提醒/笔记/纸书/复习篮子落盘与撤回；ZIP 往返与两个边界；进入任务即计时、暂停、跨页状态。

**没有做的**：真实模型驱动的调用（第 7 节）、真实非放行应用拦截（需要装第三方 App 到该 AVD，未执行）、真机。

---

## 4. 覆盖升级、计时重启、ZIP 边界

### 4.1 2.0.6 → 2.0.8 覆盖升级（真实、不卸载、不清库）

- **旧包**：`612fa2f` 源码在隔离 worktree 重新构建的 2.0.6 release，18,919,570 字节，SHA-256 `36c9d4be…`，同签名。**与已分发 2.0.6 包（18,919,549 字节，`16b5f85e…`）不是同一份字节**——分发包本机已不存在，这一点如实写明，不拿重建包冒充原包。
- **旧数据**：在 2.0.6 上写入合成数据后导出核对（`before.db`）：单行 `ai-actions` 含 3 条记录（2 done + 1 preview）、11 个任务与排期、1 条成绩、1 张照片、1 张概念卡、1 个会话（草稿文字 + 1 个待发附件）、2 条消息。
- **升级**：`adb install -r` 覆盖安装 2.0.8，启动一次，再启动一次验证幂等。
- **结果**（`after208b.db` / `after208c.db`）：

| 检查 | 升级前 | 升级后 |
|---|---|---|
| `ai-actions` 单行 | 1 | **0（已删除）** |
| 逐条记录 `ai-action:*` | 0 | 3 |
| 幂等键 `ai-action-req:*` | 0 | 3 |
| 索引条目 | 0 | 3（task.move/done、notes.update/done、tasks.remove/preview） |
| 任务 / 排期 | 11 / 11 | 11 / 11 |
| 成绩 / 照片 | 1 / 1 | 1 / 1 |
| 概念卡 | 1 | 1（标题仍是升级前改过的“Cache 映射”） |
| 会话草稿与附件 | 有 | 有（文字与 `att-206.png` 都在） |
| 消息 | 2 | 2 |
| 旧记录可撤回 | — | `undoable=true`（done + 有 before）；preview 为 false |
| 启动故障记录 | 0 | 0 |
| 二次启动 | — | 记录仍 3 条，索引仍 3 条，无重复迁移 |

**对照**：同一套旧数据在 2.0.7 上启动会回滚并写一条 `last-fault`（“输入内容无效…”），`ai-actions` 原样保留——这就是本轮修掉的缺陷，两次结果都在 `upgrade/` 目录里。

### 4.2 计时重启（真实 reboot）

`RebootTimerDeviceTest` 两阶段：`-e rebootTimer seed` 起真实前台计时服务并写回执 → `adb reboot`（`boot_count` 3 → 4，不是强停进程、不是旋转）→ `-e rebootTimer verify`。校验：计时标志已清理、服务内任务为空、会话 id 集合与秒数**与重启前完全一致**。通过。

### 4.3 ZIP 边界

| 场景 | 结果 |
|---|---|
| 完整导出→预览→恢复→重开（含操作日志与撤回关系） | `BackupRoundTripAiStateTest` 通过 |
| 库里登记了照片但文件缺失 | 导出**明确失败**并带“附件丢失/文件名”，不是静默少写条目（`BackupEdgeCasesTest`） |
| 损坏包预览 | 报错且任务集合、版本记录条数不变（`BackupEdgeCasesTest`） |
| 取消选择文件/取消恢复 | 不调用 restore，库不变；本轮未单独造 UI 用例 |
| 恢复失败与安全副本回读 | 未执行本轮 |

---

## 5. 分层小测覆盖（并纠正上一轮的越范围结论）

上一轮写的“整个基础计划已扫描”“范围解析本身没有错误”是**超范围结论**：那个用例每天给 0–1440 分钟可用、只调 `repo.plan(days=14)`，56 项只是 14 天合成样本。本轮改为分层统计（`CoverageLayersScanTest`，每层独立库）：

| 层 | 配置 | 适用任务 | 已绑定 | 真实缺稿 | 无范围 | 词汇待记录 | 待重配 | 范围错误 | 日期范围 |
|---|---|---|---|---|---|---|---|---|---|
| A 14 天合成样本 | 每日 0–1440，`plan(days=14)` | 56 | 19 | 37 | 0 | 0 | 0 | 0 | 2026-10-20 → 11-02 |
| B 全程基础（全天可用） | `planFoundation` | 360 | 95 | 215 | 27 | 23 | 0 | 0 | 2026-10-20 → 2027-03-31 |
| C 学期周窗口 | 工作日 19:00–22:30，周末 09:00–12:00 + 14:00–17:00 | 360 | 95 | 215 | 27 | 23 | 0 | 0 | 同上 |
| D 延期/carry | 同 C，先对一项任务 `defer` | 287 | 31 | 177 | 51 | 22 | 6 | 0 | 同上 |

结论与限制：

- **范围错误在所有层都是 0**：没有给错书/错节/错版本的卷。
- **缺稿是真实内容缺口，不是绑定 bug**：全程 360 项里 215 项所在单元没有题稿；逐个任务的精确映射在 `quiz-coverage-207-mapping.tsv`（可按层取用），供独立出题复核线使用，本轮未改题稿/未并题/未凑数。
- **B 与 C 数字相同**说明：在日预算 120 分钟、晚间窗口 210 分钟的情况下，窗口不是约束，预算是。窗口约束要在第 6 节的收窄用例里才显现。
- **D 是待复核的观察，不是通过**：只延期一项任务，任务数从 360 降到 287、已绑定从 95 降到 31、待重配 6。可能是重排后单元位移导致旧卷不匹配，也可能是绑定丢失。本轮没有定性，也没有改排程算法；已记入遗留项。
- **全程摘要**：B/C 的 `foundationEnd=2027-02-20`、`complete=false`、`unfinished=2`——即 2027-03-31 目标前基础部分结束，仍有 2 项未放入，按设计只内部记录，不显示成欠账。

---

## 6. 真实课表与窗口可完成性

**能做实的**：用当前包的真实保存入口 `Repository.saveAvailability` 复现“下午窗口 18:00 收窄到 17:00”：

| | 保存前（14:00–18:00） | 保存后（14:00–17:00） |
|---|---|---|
| 未来任务 | 360 | 360 |
| 落在窗口外的任务 | 0 | **0** |
| 被移出计划的任务 | — | 0 |
| 最忙一天占用 | 120 / 240 分钟（50%） | 120 / 180 分钟（67%） |

即：**当前包在统一窗口下没有复现 1.7.2 导出里那种越界排位**，收窄窗口也不会静默丢任务。另用 19:00–22:30 单窗口跑一遍排位，同样 0 越界。

**做不实的**：本轮没有用户当前的真实课表导出（B 的导出是 1.7.2 旧快照，按约定不能拿来算 2.0.8 故障）。因此：

- “满课日实际排位/总负荷是否都在合法空档”“三类任务的 minutes 到底覆盖哪些动作（五题与订正是否共用预算）”“18:00→17:00 在**真实课表**上的表现”**均未验证**，不写通过。
- N3（任务时长是否包含五题与订正）没有改动：按“先看定义再决定”的要求，本轮只记录现状，没有凭两个面板分开显示就加 15 分钟。

---

## 7. 真实 AI 与手机

| 项 | 状态 |
|---|---|
| F10 真实多轮“查→改→读回→撤回” | **未验收（阻塞）**：本机无可用授权 Key；未使用任何其他应用的密钥，未付费调用 |
| F01 题图识别 / F08 课表提取 | 同上 |
| 真实非放行应用拦截、放行流程 | 未执行（需在该 AVD 装第三方 App 并配置管控） |
| 真机 / TalkBack / 桌面小组件 / OPPO | 未执行本轮；沿用历史结果并注明包与版本 |
| 启动/保存/搜索 p50/p95 | 未执行；模拟器数字不代表真机 |

替身链路只能证明“本地执行闭环正确”，不能证明模型会正确调用工具，这一点在矩阵里仍记为阻塞。

---

## 8. 65 条矩阵的状态变化

只按本轮真实证据改状态（`requirements/acceptance-matrix-2.0.8.md`）：

- **F10**：由“部分”维持“部分”，但证据换成 release 上的 34 例，并把“旧日志迁移会崩”记为本轮已修。
- **C06 / C14 / C17 / C45 / C39 / C24 / C28 / C13**：维持或升为“部分/通过”的判据改为 release 实测，不再引用 debug 结果。
- 其余条目**未因本轮重跑而改变**：没跑不等于坏了，历史合格证据保留并注明适用包。

---

## 9. 8.5 判定

按 `app-acceptance-standard.md` 的权重与五道停止门槛：

| 维度 | 本轮结论 |
|---|---|
| 真实学习闭环 | 未过：真实 AI 全链路阻塞，真实课表可完成性缺数据 |
| 数据安全与升级 | **本轮修复后通过**：覆盖升级不丢任务/成绩/照片/草稿/附件，旧日志可迁、旧记录可撤回，重复启动幂等 |
| 执行一致性 | 通过（release 实测）：幂等、预览过期、按记录撤回、字段级、只读不授权 |
| 内容完整度 | 未过：全程 215 项缺稿（映射已交独立出题线） |
| 证据口径 | **本轮纠正**：debug/release、合成/真实、身份/功能分开列 |

**结论：未达到可停止（8.5）。** 卡点集中在“真实 AI 链路”“真实课表与满课日可完成性”“题稿缺口”三项，且都不是靠再写文档能补的。本轮不新增功能，也不承诺补齐这些就等于 8.5。

---

## 10. Git 与证据

- 分支 `main`，按可恢复批次提交，每批提交前执行 `python tools/git_backup_check.py`（`problems=0`）

| 批次 | 提交 | 内容 |
|---|---|---|
| 1 | `95883e0` | 源码修复：`AiActions.kt` 旧行可空 DTO、`build.gradle.kts` 的 `testBuildType` 开关与 2.0.8/code51、`VERSIONING.md` |
| 2 | `2283d6c` | 新增 6 个测试文件（1 个 JVM、5 个设备） |
| 3 | `2164fb1` | 本文件、`acceptance-matrix-2.0.8.md`、`evidence/2.0.7-release-closure/`、2.0.7 交付文档顶部口径更正 |
| 4 | `3938572` | `dist/`：重写 manifest 与两份哈希，`sourceCommit` 回填 `95883e0` |

- 推送后 `git rev-parse HEAD` 与 `git ls-remote origin refs/heads/main` 均为 `3938572598805358859b3c5787f38674e532dfdd`
- `dist/manifest.json` 的 `sourceCommit` 指向 `95883e0`——即产出这份 APK 的源码提交；同轮测试/文档/证据在其后，不参与该二进制
- 上文四批之后还有一次仅回填本节提交表的 docs 提交，其 SHA 以 `git log` 为准，不在此自指
- 证据：`requirements/evidence/2.0.7-release-closure/`
  - `release-instrument.log`、`release-ui-instrument.log`、`release-chat-instrument.log`（2.0.7 release）
  - `release-208-keypaths.log`、`release-newsuites.log`（2.0.8 release）
  - `unit-208.log`
  - `upgrade-diagnostic.txt`（NPE 堆栈）
  - `quiz-coverage-207-{A,B,C,D}.txt` 与 `-mapping.tsv`
  - `plan-window-207.txt`
- 未入库：冻结 APK、`before.db` / `after208*.db`、种子脚本与旧包重建产物（在 `/f/yanxu-release-207/`）
- 未触碰：`requirements/parallel-85/`、他人未跟踪的 `drafts/**` 题稿与 `tools/verify_*`
