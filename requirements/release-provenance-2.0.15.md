# 2.0.15 发行来源描述的补充说明（provenance）

日期：2026-10-21。本文件是**纯文档**任务：只纠正「已发行 2.0.15 的来源描述」这一件事，
不改产品代码、不改 `dist/manifest.json`、不改版本号、不改任何历史报告的结论与数字。

## 0. 结论（先说要点）

1. 已发行 **2.0.15 / versionCode 58**（`dist/YanXu.apk`，19,083,396 字节，SHA-256 `b14d89c5…a8775fe`，
   `builtAt` 2026-10-21T12:43:27+08:00）的 `dist/manifest.json` 记的 `sourceCommit: 31a2298…`
   **只代表基础提交，不完整描述该包内容**。
2. 该包**确实含有**并行 B 线的 D1 修复（`BackupManager.kt`：恢复失败时释放预览暂存，并给失效预览明确提示）。
   这段修改在 **12:39 写进共享工作区、当时尚未提交**，**12:43 的构建把它打进了 APK**；
   而基础提交 `31a2298`（12:52:11 才提交）**不包含**它——修复后来才作为 `2065af8`（12:57:49）提交。
3. **本包没有完整的构建输入证据**：不是干净构建、拿不出完整补丁、**不能声称可逐字节复现**。
   `sourceCommit` 只能读作「基础提交」，不能读作「该包的完整来源描述」。
4. **严禁**把 `sourceCommit` 改写成 `2065af8`（或任何后来的提交）并宣称该包由它构建——那是事实错误。
   正确做法是**保留 `sourceCommit` 字段的历史语义**，另加一个 `provenance` 对象（见 §5）。
5. 包内行为证据：已发行 2.0.15 上备份恢复设备用例 **9/9 通过**（批次 4），其中 B04 断言的正是
   「恢复失败后预览暂存必须释放」——该断言在 2.0.14 上失败、在本包上通过，**包内确实含 D1 修复**（见 §3）。

本文件**不**改写任何历史 APK 的字节数、SHA-256、证书指纹、测试数字，也**不**把任何后续 App 改动算作该包已验收。

---

## 1. 事实核对（全部为本人跑过的只读 git）

### 1.1 核实方式

本节每条结论都由下列**只读**命令得到（`git log` / `git show` / `git rev-parse` / `git status`，
无任何写操作：无 `add` / `commit` / `push` / `checkout` / `stash` / `reset` / `clean` / `restore`）：

```
git log --oneline -25
git show -s --format='%H%n%ci%n%s' 31a2298
git show -s --format='%H%n%ci%n%s' 2065af8
git show 2065af8 --stat --format='%H %ci %s'
git show 31a2298 --stat --format='%H %ci %s'
git show 31a2298 --stat --format='' -- app/src/main/java/cn/yanxu/study/data/BackupManager.kt
git show 2065af8 --format='' -- app/src/main/java/cn/yanxu/study/data/BackupManager.kt
git show 2065af8 --numstat --format='' -- app/src/main/java/cn/yanxu/study/data/BackupManager.kt
git rev-parse 31a2298 bc7bc70 2065af8 240def5 bdb864e d736642 e80fad1
git rev-parse '31a2298:app/src/main/java/cn/yanxu/study/data/BackupManager.kt'
git rev-parse 'bc7bc70:app/src/main/java/cn/yanxu/study/data/BackupManager.kt'
git rev-parse '2065af8:app/src/main/java/cn/yanxu/study/data/BackupManager.kt'
git rev-parse 'HEAD:app/src/main/java/cn/yanxu/study/data/BackupManager.kt'
git log --oneline -8 -- app/src/main/java/cn/yanxu/study/data/BackupManager.kt
git show 31a2298 --format='' -- app/build.gradle.kts
git show bc7bc70 --stat --format='%H %ci %s'
```

### 1.2 基础提交 `31a2298`

| 项 | 值 | 核实方式 |
|---|---|---|
| 完整 SHA | `31a22984ac7284760db2e5f2a118e502691d9cd6` | `git rev-parse 31a2298` |
| 提交时间 | 2026-10-21 12:52:11 +0800 | `git show -s --format='%ci' 31a2298` |
| 标题 | `fix(ai): 局部保护不再等于整轮只读，查询上限写进模型可见目录` | 同上 |
| 改动规模 | 16 个文件，+1176 / -36 | `git show 31a2298 --stat` |
| 产品源码内容 | 新增 `data/AiScope.kt`；改 `data/AiActions.kt`、`data/AiActionRepository.kt`、`data/AiLocalData.kt`、`data/ChatRecords.kt`、`ui/StudyViewModel.kt`；**改 `app/build.gradle.kts` 把 `versionCode` 57→58、`versionName` 2.0.14→2.0.15** | `git show 31a2298 --stat` + `git show 31a2298 -- app/build.gradle.kts` |

**`31a2298` 完全没有碰 `BackupManager.kt`。** 证据（`git show 31a2298 --stat --format='' -- app/src/main/java/cn/yanxu/study/data/BackupManager.kt`）
输出为空——该提交对这个路径**零改动**。

更强的证据是 blob 身份（`git rev-parse '<commit>:app/src/main/java/cn/yanxu/study/data/BackupManager.kt'`）：

| 提交 | `BackupManager.kt` blob SHA-1 | 含义 |
|---|---|---|
| `bdb864e`（2.0.14 的 `sourceCommit`） | `65811ab3d219135ededa6db1df990ff232741043` | 修复前 |
| `240def5`（B 线开工时的 HEAD） | `65811ab3d219135ededa6db1df990ff232741043` | 修复前（与上者**逐字节相同**） |
| **`31a2298`（本包基础提交）** | **`65811ab3d219135ededa6db1df990ff232741043`** | **修复前** |
| `bc7bc70`（提交 `dist/manifest.json` 的那次） | `65811ab3d219135ededa6db1df990ff232741043` | 修复前 |
| **`2065af8`（D1 修复提交）** | **`5f916e1dec71c82004fdf3becbd48645dfe8cb10`** | **修复后** |
| `HEAD`（`4de3dc8`） | `5f916e1dec71c82004fdf3becbd48645dfe8cb10` | 修复后（未被再改动） |

`git log --oneline -8 -- app/src/main/java/cn/yanxu/study/data/BackupManager.kt` 显示，
该文件在 `e863111`（2.0.5 / code 48）之后**长期未变**；
从 2.0.14 的 `bdb864e` 到 2.0.15 的基础提交 `31a2298`，它的 blob 一直是 `65811ab…`。
**唯一改变过它的提交是 `2065af8`。**

### 1.3 构建时混入的备份修改（D1）

**文件**：`app/src/main/java/cn/yanxu/study/data/BackupManager.kt`（B 线本轮唯一改动的产品文件）。

`git show 2065af8 --numstat --format='' -- app/src/main/java/cn/yanxu/study/data/BackupManager.kt`
→ `8  3`（+8 / -3 行，3 个 hunk），逐 hunk 内容如下（`git show 2065af8 --format='' -- <该路径>` 原文）：

1. **hunk 1（`@@ -327,13 +327,15 @@`）**：`restore()` 开头新增失效预览的明确提示，并把安全副本导出移入 `try`：
   ```diff
   +require(preview.staging.isDirectory) { "这次恢复预览已经失效，请重新选择备份文件再恢复" }
   ```
   （原 `exportSafety(safety)` 从 `try` 之前移到 `try` 之内）
2. **hunk 2（`@@ -400,6 +402,9 @@`）**：`catch` 分支补上暂存释放——**这就是 D1 本身**：
   ```diff
   +runCatching { discard(preview) }
   ```
   配合注释「恢复失败也要释放预览暂存：里面是全部附件的解压副本。
   应用的缓存清理只删可重建缓存、明确保留 restore-*，不释放就会一直堆在应用缓存里。」
3. **hunk 3**：同一 hunk 内的注释补充（无行为变化）。

**为什么 `31a2298` 里没有**：`31a2298` 的 stat 里根本没有这个文件（§1.2 已给出空输出与 blob 证据）。
该修改在 12:39 写进**共享工作区**，但当时**尚未提交**；`31a2298` 直到 12:52:11 才提交，
提交时只包含 AI 线自己的改动，**没有**把 B 线的这段工作区修改一起收进去。

### 1.4 后续对应提交 `2065af8`

| 项 | 值 | 核实方式 |
|---|---|---|
| 完整 SHA | `2065af8a03e609bda78420b3435055e814eb9525` | `git rev-parse 2065af8` |
| 提交时间 | 2026-10-21 12:57:49 +0800 | `git show -s --format='%ci' 2065af8` |
| 标题 | `fix(backup): 恢复失败时释放预览暂存，并给失效预览明确提示` | 同上 |
| 改动规模 | 13 个文件，+2178 / -3 | `git show 2065af8 --stat` |
| 其中产品文件 | `BackupManager.kt`（+8 / -3，唯一的产品文件） | `git show 2065af8 --stat` |
| 其余 | 两个 androidTest（`ParallelBackupRecoveryDeviceTest.kt`、`ParallelBackupCancelUiDeviceTest.kt`）、B 线报告、`evidence-index.md`、8 份 evidence 原始输出 | 同上 |

**它如何让源码与包内容对齐**：`2065af8` 把 §1.3 那两处改动写进 git，
使 `BackupManager.kt` 的 blob 从 `65811ab…` 变为 `5f916e1…`——
即**与已发行包里的实际行为一致**。对齐后该文件在后续提交中未被再改动
（`git log --oneline -8 -- <该路径>` 显示 `2065af8` 之后无新提交触及它；
`git rev-parse 'HEAD:…'` 仍为 `5f916e1…`）。

**但 `2065af8` 晚于本包构建（12:57:49 > 12:43:27），它不是这个 APK 的构建输入**——
它只是让 git 记录追上了包内已经存在的行为。

### 1.5 时间线

| 时刻 | 事件 | 核实方式 |
|---|---|---|
| 2026-10-21 12:39 | D1 修复写进共享工作区（**未提交**） | B 线报告 §0 记载；与 §1.2/§1.3 的 blob 证据一致 |
| 2026-10-21 **12:43:27** | `assembleRelease` 产出 `dist/YanXu.apk`（`builtAt`） | `dist/manifest.json` |
| 2026-10-21 12:52:11 | `31a2298` 提交（**不含** D1 修复） | `git show -s --format='%ci' 31a2298` + §1.2 blob 证据 |
| 2026-10-21 12:52:50 | `bc7bc70` 提交 `dist/manifest.json`，记 `sourceCommit: 31a2298…` | `git show bc7bc70 --stat` |
| 2026-10-21 12:57:49 | `2065af8` 提交 D1 修复，源码与包内容对齐 | `git show -s --format='%ci' 2065af8` |
| 2026-10-21 12:58:58 | `e80fad1` 更正 B 线报告里的最终 HEAD 记录 | `git show -s --format='%ci' e80fad1` |

### 1.6 `dist/manifest.json` 的两处来源描述缺口

1. **`sourceCommit`**（`31a22984ac7284760db2e5f2a118e502691d9cd6`）= 基础提交，**不含**包内实际存在的 D1 修复。
2. **`change.files`** 只列了 6 个 AI 相关文件（`AiScope.kt` / `AiActions.kt` / `AiActionRepository.kt` /
   `AiLocalData.kt` / `ChatRecords.kt` / `StudyViewModel.kt`），**没有** `BackupManager.kt`；
   `change.summary` 描述的也只是两项 AI 修复。

> 说明：以上两条是**对现有文件的如实观察**。本任务**不**修改 `dist/manifest.json`（该文件由主线在下一个正式版统一处置）。
> §5 给出的是**待粘贴的补充片段**，不是改写后的 manifest。

---

## 2. 来源描述不完整的明确声明

**本包没有完整的构建输入证据。** 具体地：

- **不是干净构建。** 12:43 的构建输入是**共享工作区**的状态，其中至少含有一段**未提交**的产品源码修改
  （`BackupManager.kt` 的 D1 修复）。构建当时的 `git status` / `git diff` 原始输出**没有留档**，
  因此**无法重建**当时的完整输入集合。
- **拿不出完整补丁。** 那段未提交修改的**原始 unified diff 没有留档**；现在能拿到的只有
  `2065af8` 的**事后**提交内容（§1.3 / §1.4），它与当时工作区里的未提交状态**是否逐字节等同，无法证明**。
- **不能声称可逐字节复现。** APK 的字节内容还取决于工具链、依赖解析、签名时间戳等构建期因素；
  在输入集合不完整的前提下，本包**不具备**可复现性声明的资格。

因此：

- `sourceCommit` 只能读作**「基础提交」**（= 2.0.15 的 AI 线改动 + 版本号 2.0.15/code 58 所在的那次提交），
  **不是**该包的完整来源描述。
- **严禁**把 `sourceCommit` 改写成 `2065af8`（或任何后续提交）并宣称「该包由它构建」——
  `2065af8` 的提交时间（12:57:49）**晚于**构建时间（12:43:27），这个说法与 git 记录直接矛盾。
- 正确表述是：**该包由 `31a2298` 的工作区状态 + 一段未提交的 B 线备份修复构建而成；
  该未提交修复后来以 `2065af8` 入库，使源码状态与包内容对齐。**

---

## 3. 包内行为证据（包内确实含 D1 修复）

证据来自**已发行 2.0.15 本体**上的实跑，不是来自源码推断：

| 项 | 值 | 出处 |
|---|---|---|
| 被测包 | `dist/YanXu.apk` · 2.0.15 / code 58 · SHA-256 `b14d89c53e30c5b2c9d188e5387d535641233e9cd2a9e9bb6029ef81a8775fe` | `requirements/parallel-backup-recovery/evidence-index.md` §1 |
| 设备上 base.apk SHA-256 | 与上面一致（批次前后均核验） | 同上 §1 末段 |
| 结果 | **9/9 全部通过**（仓库层 7 例 + UI 层 2 例） | 同上 §2；批次 4 = 已发行 2.0.15 |
| 原始输出 | `requirements/parallel-backup-recovery/evidence/batch4-repo-published-2.0.15.txt`、`…/batch4-ui-published-2.0.15.txt` | 同上 §2 表 |

**关键断言（B04）**：用例 `b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen`
断言的正是「恢复失败后预览暂存必须释放」。

- 在 **2.0.14**（`bcb798d1…`）上：**失败**（批次 2 唯一失败项 = 缺陷 D1），
  原始输出 `evidence/batch2-repo-release-2.0.14.txt`。
- 在 **已发行 2.0.15** 上：**通过**（批次 4 仓库层 7/7，原始输出中含
  `OK (7 tests)` 与 `INSTRUMENTATION_STATUS: test=b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen`）。

**这条断言正是 D1 修复的直接行为特征**。它在 2.0.14 上失败、在本包上通过，
说明**包内确实含 D1 修复**——这与 §1.2 / §1.3 的 git 证据（`31a2298` 不含、`2065af8` 含）**互相印证**：
工作区里的未提交修改在 12:43 被打进了包，之后才以 `2065af8` 入库。

引用路径：
- `requirements/parallel-backup-recovery/backup-recovery-parallel-b-2026-10-21.md`（§0 结论、§3 的 D1、§5 第 4 条）
- `requirements/parallel-backup-recovery/evidence-index.md`（§1 冻结输入、§2 原始运行输出、§3 用例→场景映射）
- `requirements/parallel-backup-recovery/evidence/batch2-repo-release-2.0.14.txt`（2.0.14 上的失败）
- `requirements/parallel-backup-recovery/evidence/batch4-repo-published-2.0.15.txt`、`…/batch4-ui-published-2.0.15.txt`（2.0.15 上的 9/9）

---

## 4. 历史不变项（按历史事实保留，不改写、不合并、不重算）

以下数字与结论**全部保持历史语义**，本文件**不**重新计算、**不**改写、**不**与其它轮次合并：

| 项 | 历史值（保持不变） | 出处 |
|---|---|---|
| 2.0.15 包字节数 | **19,083,396** | `dist/manifest.json`（本文件另以只读 `Get-FileHash` / 文件长度复核，值一致） |
| 2.0.15 包 SHA-256 | `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` | 同上；`dist/YanXu.apk.sha256` 内容一致 |
| 2.0.15 证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` | `dist/manifest.json`（与 2.0.14 同一把钥匙） |
| 2.0.15 `builtAt` | `2026-10-21T12:43:27+08:00` | 同上 |
| 2.0.15 单元测试 | 39 项（3 个类），失败 0、跳过 0，release 变体 | 同上 `tests.unit` |
| 2.0.15 设备测试 | 35 项，失败 0、跳过 0（AI 定向套件，跑在 2.0.15 正式候选包上） | 同上 `tests.releaseDevice` |
| 2.0.14 包 | `bcb798d15cc078dcb2b350466c8b1211f251de6ff073e464d5b90683bb7916cf` | `git show 31a2298^:dist/YanXu.apk.sha256` |
| 备份恢复设备用例（批次 4） | 已发行 2.0.15 上 **9/9**；批次 2 的 2.0.14 为 6/7（唯一失败 = D1） | B 线报告 §0 / §2、evidence-index §2–§3 |
| 真实模型请求 | 2.0.15 发行轮次**真实 DeepSeek 复验未执行（待凭据）**，生成请求 0 次 | `requirements/acceptance-real-ai-negation-and-query-fix.md`；`dist/manifest.json` `ai.*` |

**上一轮报告（`requirements/acceptance-real-ai-negation-and-query-fix.md`）与 B 线报告
（`requirements/parallel-backup-recovery/backup-recovery-parallel-b-2026-10-21.md`）的版本号、结论、数字
一律按历史事实保留**，本文件只在它们之上补充来源说明，不覆盖、不合并。

---

## 5. 给维护者的 `dist/manifest.json` 补充片段

**用法**：把下面代码块里的 `"provenance"` 这一项（**含冒号与它的内层花括号**）整体复制，
作为一个**新的顶层键 `provenance`** 插入 `dist/manifest.json` 的顶层对象，并按相邻项补一个逗号。
代码块最外层的 `{ }` 只是为了让它本身是一份合法 JSON（便于机器校验），**不要**把最外层这对花括号一起粘进去。

**不要替换、不要改写**已有的 `sourceCommit` 字段（它保留历史语义 = 基础提交），
也不要动 `version` / `versionCode` / `builtAt` / `bytes` / `sha256` / `certificateSha256` / `change` / `tests` 等既有字段。

```json
{
  "provenance": {
    "note": "补充说明，不是重建：本对象只补记已发行 2.0.15 的来源缺口；sourceCommit 字段保留原历史语义（基础提交），未被替换。",
    "sourceDescriptionComplete": false,
    "baseCommit": "31a22984ac7284760db2e5f2a118e502691d9cd6",
    "baseCommitRole": "构建时的基础提交：AI 局部保护与查询参数修复 + 版本号 2.0.15 / versionCode 58。该提交不包含下列备份修复。",
    "builtAt": "2026-10-21T12:43:27+08:00",
    "uncommittedAtBuildTime": {
      "file": "app/src/main/java/cn/yanxu/study/data/BackupManager.kt",
      "writtenAt": "2026-10-21T12:39:00+08:00",
      "changeCount": 2,
      "summary": "恢复失败时释放预览暂存（catch 分支补 discard(preview)），并对已失效预览给出明确提示（restore() 开头 require(preview.staging.isDirectory)）。",
      "includedInBaseCommit": false,
      "presentInPackage": true,
      "originalUncommittedDiffArchived": false
    },
    "followUpCommit": "2065af8a03e609bda78420b3435055e814eb9525",
    "followUpCommitRole": "把上述备份修复补进 git，使源码状态与本包内容对齐。该提交时间晚于 builtAt，不是本包的构建输入。",
    "notClaimed": [
      "不是干净构建",
      "构建输入集合不完整，无法重建",
      "未提交状态的原始补丁未留档",
      "不能声称可逐字节复现"
    ],
    "sourceCommitCaveat": "sourceCommit 只代表基础提交，不是本包的完整来源描述；不得被改写成 followUpCommit 后声称本包由其构建。",
    "behaviorEvidence": {
      "report": "requirements/parallel-backup-recovery/backup-recovery-parallel-b-2026-10-21.md",
      "index": "requirements/parallel-backup-recovery/evidence-index.md",
      "publishedPackageBatch": "batch4",
      "deviceTestsPassed": "9/9",
      "keyAssertion": "b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen 的「恢复失败后预览暂存必须释放」在 2.0.14 上失败、在本包上通过"
    },
    "supplementaryReport": "requirements/release-provenance-2.0.15.md"
  }
}
```

**字段名清单**（供维护者核对）：

- 顶层：`provenance`
- 一级：`note`、`sourceDescriptionComplete`、`baseCommit`、`baseCommitRole`、`builtAt`、
  `uncommittedAtBuildTime`、`followUpCommit`、`followUpCommitRole`、`notClaimed`、
  `sourceCommitCaveat`、`behaviorEvidence`、`supplementaryReport`
- `uncommittedAtBuildTime`：`file`、`writtenAt`、`changeCount`、`summary`、
  `includedInBaseCommit`、`presentInPackage`、`originalUncommittedDiffArchived`
- `behaviorEvidence`：`report`、`index`、`publishedPackageBatch`、`deviceTestsPassed`、`keyAssertion`

**风格一致性**：沿用现有 manifest 的 camelCase 键名、2 空格缩进、字符串型说明字段（`summary` / `note` /
`keyAssertion` 用中文，与既有 `change.summary`、`signing.note`、`upgrade.note` 一致）。
布尔值沿用 `true` / `false`（与 `schemaChanged`、`debuggable`、`installedBaseApkSha256Matches` 一致）。
`deviceTestsPassed` 用字符串 `"9/9"` 而非数字，以免被误读为字节数或计数口径不明的数值。

---

## 6. 下一版构建的来源纪律（写给下一轮执行者）

以下条款针对**下一个正式版**的构建与发行，**不**追溯适用于 2.0.15（2.0.15 的缺口只能如实补记，不能追认）。

1. **进入 APK 的产品源码、资源、构建配置都必须是已提交状态。**
   正式构建前，确认 `git status` 中**没有**任何会进入包内的未提交修改（产品源码 / 资源 / `app/build.gradle.kts` 等）。
2. **未提交修改由所属工作线先 checkpoint。** 谁改的谁先提交；**不得擅自 `git add` 别人的工作**，
   **不得**把别的线尚未提交的修改混进自己的包。暂存区与工作区状态要在构建前核对清楚。
3. **构建前后核对输入的提交/差异与文件摘要。**
   构建前记录 `git rev-parse HEAD`、工作区差异清单与关键产品文件的摘要（如 `git hash-object`），
   构建后复核一次，确认**构建输入在构建过程中没有变化**。
4. **构建过程中源文件变化则该产物不能作为正式交付。**
   若构建期间有任何会进入包内的文件被改动（哪怕改动后又被改回），
   该产物**不得**发布为正式版；应等输入稳定后**重新构建**并重新走完整核验。
5. **不终止其他进程、不复制项目规避。**
   不得为了"干净构建"去杀掉正在运行的 Gradle / 模拟器 / 其它线的构建进程，
   不得把项目复制到别处、另建克隆/镜像/worktree 再回写。
   需要隔离就绪状态时，走第 1–3 条的**提交与核对**，不走复制。
6. **`sourceCommit` 必须指向实际已提交的产品源码状态**，且该提交必须**包含**包内全部产品改动。
   若仍有未提交修改混入，**不要**在 manifest 里把它伪装成某个提交——应如实写"输入不完整"（可仿 §5 的 `provenance` 写法）。
7. **版本号、摘要、签名、安装后 base.apk 要同步核验**：
   `versionName` / `versionCode` 与 `VERSIONING.md` 一致；`bytes` 与 `sha256` 与实际产物一致；
   `certificateSha256` 与上一版一致（可覆盖升级）；设备上安装后的 `base.apk` 摘要与发行包一致。
8. **测试和报告可以后补提交，但不得把后续 App 改动算作该包已验收。**
   后补的测试/报告提交只覆盖该包**当时**的行为；该包之后合入的 App 改动**不能**记作该包已验证的内容。
   反过来同理：某个后续提交里的修复，**不能**追溯地算作更早的包里就已包含。

---

## 7. 本文件**不**主张的事

- **不**声称 2.0.15 是干净构建，**不**声称可复现，**不**提供事后拼凑的"完整补丁"。
- **不**声称 `sourceCommit` 可以被替换为 `2065af8`；那个替换本身就是错误描述。
- **不**修改 `dist/manifest.json`（只给补充片段），**不**改 `app/` 任何源码，**不**改版本号，
  **不**改 `VERSIONING.md` / `GIT_WORKFLOW.md` / `AGENTS.md`，**不**动题稿线与题库资产。
- **不**改写任何既有报告的版本号、结论与数字（历史 APK 的字节数、SHA-256、证书指纹、测试结果全部按历史事实保留）。
- **不**把 B 线报告 §3 的 **D2**（恢复失败后确认框不关闭，位于 `ui/MeScreen.kt:253-256`）算作已解决——
  它是 B 线明确交给主线的跨边界问题，**本包未修**，也不能由本文件主张已修。
- 本文件**不**评价备份安全结论本身，只对**该包的来源描述**负责。
