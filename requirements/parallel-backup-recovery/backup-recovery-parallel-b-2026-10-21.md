# 并行 B 线：备份恢复边界验收与必要修复（2026-10-21）

本轮只做备份/恢复收口（B01–B06），**真实模型请求 0 次**，不碰 A 线文件、题库题稿、版本号与发行清单。

## 0. 结论

在**已发行正式包**上用独立合成 AVD 实跑 B01–B06 共 **9 个设备用例**：

- 在 **2.0.14（code 57，SHA `bcb798d1…`）** 上：8 个通过，**1 个失败**。失败点是**一个真实产品缺陷**：
  恢复中途失败后，预览暂存（全部附件的解压副本）留在应用缓存里**不释放**，且应用自身的缓存清理明确不碰 `restore-*`，等于没有回收路径。
- 该缺陷已在本线允许范围内修复（只改 `BackupManager.kt`）。
- 修复后：**已发行 2.0.15（code 58，SHA `b14d89c5…`）** 上 **9/9 全部通过**。

一个**必须告诉主线的事实**：2.0.15 是 12:43 从共享工作区构建并发布的，而本轮修复是 12:39 写进工作区但**当时还没提交**的。
所以现在**已发行的 2.0.15 包里已经含这个修复，但 git 的 `31a2298` 里没有**。本线的提交会把这部分源码补齐；
在此之前，`dist/manifest.json` 的 `sourceCommit: 31a2298` 并不完整描述该包内容。

---

## 1. 冻结输入与本轮改动归属

### 1.1 被测对象与设备

| 项 | 值 |
|---|---|
| 发行包（批次 1/2 被测） | `dist/YanXu.apk` — 2.0.14 / code 57 / release / debuggable=false |
| 发行包 SHA-256 | `bcb798d15cc078dcb2b350466c8b1211f251de6ff073e464d5b90683bb7916cf`（与 `dist/manifest.json` 一致） |
| 发行包证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与 manifest 一致） |
| 发行包（批次 4 被测） | `dist/YanXu.apk` — 2.0.15 / code 58 / SHA `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` |
| 测试变体 | **release 变体 androidTest**（`-PyanxuTestBuildType=release`），与被测包同一签名证书 |
| 设备 | 本轮自建合成 AVD `yanxu-par-b-backup`（API 33 / `ranchu` / `google/sdk_gphone64_x86_64…/userdebug/dev-keys`），独立端口 5580 |
| 未接管 | `yanxu-205-review`（emulator-5610，运行中，全程未碰） |

源码基线：`main` 分支。本轮开始时 HEAD = `240def5`；本线提交时其上已叠了 A 线的 AI 改动
（`31a2298` → `d736642`），A 线已自行把版本升到 2.0.15/code 58。本线提交为 `2065af8`。

**被测包与备份源码的关系**：2.0.14 的 `sourceCommit` 是 `bdb864e`；从 `bdb864e` 到本轮开始，这四个备份产品文件
（`BackupManager.kt` / `BackupAttachments.kt` / `BackupRules.kt` / `PreferenceBackup.kt`）**逐字节未改**，
所以批次 1/2 的结论对 2.0.14 成立。

### 1.2 每批 APK 身份

| 批次 | 被测包 | 设备上 base.apk SHA-256 | 结论 |
|---|---|---|---|
| 1 | 已发行 2.0.14 | `bcb798d1…` | 仓库层 7 例：2 过 5 败（含 1 个真缺陷 + 4 个夹具错误） |
| 1b | 已发行 2.0.14 | `bcb798d1…` | UI 层 2 例：**2/2 通过** |
| 2 | 已发行 2.0.14 | `bcb798d1…` | 修好夹具后重跑仓库层：**6/7**，唯一失败是 B04 暂存不释放 |
| 3 | 本地自建 release（含本轮修复） | `fcfdbbd7878d2091a8512f9894f44912eec484d41760d07a4629163aa45b8ec9` | 7/7 + 2/2 通过。**不是发行包，不发布** |
| 4 | **已发行 2.0.15** | `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` | **9/9 全部通过** |

批次 3 的本地包之所以与 2.0.15 发行包不同：它是用本轮当时的工作区另一次构建的产物，SHA 不同属正常；
批次 4 才是对**已发行 2.0.15** 的直接复验。

### 1.3 本轮改动归属

| 类别 | 文件 | 归属 |
|---|---|---|
| 产品 | `app/src/main/java/cn/yanxu/study/data/BackupManager.kt` | **本线**（唯一改动的产品文件） |
| 测试 | `app/src/androidTest/java/cn/yanxu/study/ParallelBackupRecoveryDeviceTest.kt` | 本线（新增） |
| 测试 | `app/src/androidTest/java/cn/yanxu/study/ParallelBackupCancelUiDeviceTest.kt` | 本线（新增） |
| 文档 | `requirements/parallel-backup-recovery/` | 本线（新增） |

**本线没有动**：`app/build.gradle.kts`、`VERSIONING.md`、`GIT_WORKFLOW.md`、`dist/`、权威 65 条矩阵、
`AiActions.kt` / `AiActionRepository.kt` / `AiLocalData.kt` / `ChatRecords.kt` / `AiClient.kt` /
`StudyViewModel.kt` / `AiActionCard.kt` / `Root.kt`、共享设置页面、排程、题库、题稿、`requirements/medium-plus-2026-10-21/`。
版本号由 A 线自己升到 2.0.15/code 58，本线不占版本。

---

## 2. B01–B06 逐项

夹具全部是合成数据，用固定标识关联：真实可解码的小图片（`Bitmap` 生成 JPEG）、真实可打开的单页 PDF
（`PdfDocument` 生成、`PdfRenderer` 验证）、中文草稿、独立作答记录、纸书位置书签、概念卡、错题、会话附件。
**没有用随机字节冒充图片或 PDF**，也没有碰用户真实库（全部在自建 AVD 的合成数据上）。

### B01 完整往返与真实附件引用 — 通过

- **入口**：仓库层。`BackupManager.export()` → 真实 `file://` URI（磁盘上的真 ZIP）→ `preview()` → `restore()`
  → **关库再重开**读取。`export()` 内部自带 `preview` 自校验，走的是真实校验路径，不是内存对象序列化后读回。
- **校验路径核对**：包内 `checksums.json` 覆盖除自身外**全部**条目；逐条把包内实际字节重算 SHA-256，
  与清单完全一致（不靠对象自证）。
- **领域值对照（按内容，不只比数量）**：任务标题/时长/类型/状态/知识点、计时 1800 秒、
  作答正确率 80 / 独立度 1 / 评语、错题原因与订正与错因类型与题图引用、概念卡标题与解释、
  纸书位置「第2讲第3段」、会话草稿全文（含中文引号与换行）、助手操作记录的 `before`/`after`/`undoable`。
- **附件对照**：题图 / PDF / 会话附件的 SHA 在**导出物、校验清单、恢复后实际文件**三处一致；
  恢复后照片 `BitmapFactory` 解码成功且尺寸正常，PDF 用 `PdfRenderer` 打开且页数为 1，会话附件可解码。
- **助手部分**：只验证备份后的操作记录与撤回依据仍在，**不发任何模型请求、不改助手代码**。
- **一个必须说明的行为**（不是缺陷）：恢复是"替换"语义，两个 `Repository` 共用同一 `filesDir`，
  恢复后未再被引用的旧附件文件会被清掉——所以附件身份以"内容 SHA 一致"为准，不以旧文件仍在为准。

### B02 两种取消都不改用户数据 — 通过（2 个 UI 用例 + 1 个仓库层用例）

- **B02-a 真实系统创建文档选择器取消（UI）**：`MeScreen` →「导出完整 ZIP 备份」→ 系统 DocumentsUI **真的进入前台**
  （脚本核验前台包名含 `documentsui`，不是用 `discard()` 冒充）→ 按返回取消 → 回到 App。
  取消后逐项对照：任务/成绩/草稿/书签领域值一致、附件文件清单一致、`filesDir/exports` 半成品清单一致、
  `cacheDir` 的 `restore-*` 暂存一致、`cacheDir` 的 `export-*` 临时文件一致、`last-external-backup` 记录一致。
- **B02-b 仓库层丢弃预览**：`preview()` → `discard()` → 领域值一致、附件一致、暂存目录已删除、
  `last-external-backup` 未变、无半成品备份。**这一条单独记账，没有拿它冒充系统选择器取消。**
- **B02-c 真实恢复预览取消（UI）**：`MeScreen` →「恢复前安全副本：…」→ **真的弹出「恢复备份？」确认框**
  → 点「取消」→ 领域值一致、附件文件一致、预览暂存已释放。

### B03 缺附件、损坏与校验失败 — 通过

| 子场景 | 结果 |
|---|---|
| 包内缺题图条目 | 拒绝（清单与包体不一致） |
| ZIP 截断（保留前一半） | 拒绝，错误「无法恢复：…」 |
| `preferences.json` 被改、校验清单未同步 | 拒绝，错误「备份损坏：…」 |
| 校验清单少一条 | 拒绝，错误「备份校验清单不完整」 |
| 库里有记录但文件不存在 → 导出 | 导出直接失败「附件丢失：…」，**不留半成品包** |
| 带 `safety-incomplete.json` 缺损标记 + 内容被篡改 | **仍按 SHA 拒绝**（缺损标记不是跳过校验的通道） |

失败前后对照的是**领域值 map**与**附件目录文件清单**，不是只比任务 ID。

### B04 恢复中途失败与重开 — 2.0.14 **失败（缺陷 D1）**，修复后通过

- **故障注入**：把题图目录设为不可写，在恢复复制附件时制造**受控 I/O 失败**（测试专用环境，未填满真实磁盘、
  未破坏用户目录、未在生产代码里加后门）。
- **通过的断言**：领域值一致、附件文件清单一致、题图/PDF/会话附件都还在
  （**没有出现"库恢复了、附件只有一半"**）、关库重开后原数据仍能读到。
- **失败的断言**：`恢复失败后预览暂存必须释放` → 缺陷 D1（见 §3）。
- **覆盖边界（如实写）**：只覆盖**受控 I/O 异常**。**未**覆盖断电、杀进程、磁盘写满；
  本报告**不宣称**覆盖所有中断情形。

### B05 恢复前安全副本真的能撤回 — 通过（2 个用例）

- **完整副本**：状态 A → 改成状态 B → 恢复 A → **真实生成** `before-restore-*.zip`（内容是 B）→
  走正常 `preview`/校验/恢复路径回到 B → 再用 A 的包回到 A。
  逐项对照领域值、题图/PDF/会话附件 SHA、书签、概念卡。
  **只读预览不改当前库**：预览安全副本那一刻，库里仍然是 A。
- **缺损副本**：库里带一条指向已丢失原件的题图记录时，安全副本带 `safety-incomplete.json`；
  预览**如实**给出 `omittedAttachments` 与「缺少附件：…」说明；恢复它**不会凭空造出**缺失附件，
  指向缺失图片的错题**保留正文但解除图片关联**。缺损副本没有被标成完整恢复。
  另见 B03 末行：缺损标记也不能被用来跳过 SHA 校验。

### B06 凭据排除与临时文件收尾 — 通过

- **只用运行时生成的非真实哨兵值**（`PAR-B-SENTINEL-<UUID>`），经 `AiKeyStore` 写进本机 Keystore 加密存储。
  **没有使用、读取或扫描用户之前提供的真实 Key，没有调用任何服务。**
- 导出后**逐条目**扫描 ZIP 全部字节（`data.json` / `preferences.json` / `checksums.json` / 各附件），
  哨兵值一次都没出现；`shared_prefs/ai-local-secrets.xml` 里也没有明文哨兵。
- 临时文件收尾：失败预览后 `cacheDir` 的 `restore-*` 目录数不变；丢弃预览后暂存已删除；
  导出后无 `export-*` 临时文件；应用内无被当成可恢复备份的半成品。
- **覆盖边界（如实写）**：只清理/核对了**本轮自己创建**的临时对象。
  **未**覆盖一般缓存清理功能（`StorageAudit.clearCache` 明确只删可重建缓存、**保留** `restore-*`），
  因此本报告**不宣称**"清缓存"这条通过。

---

## 3. 新发现的产品缺陷（本轮已修 1 个）

### D1【产品缺陷 · 本轮已修】恢复失败后预览暂存不释放

- **文件**：`app/src/main/java/cn/yanxu/study/data/BackupManager.kt`
- **调用路径**：`ui/MeScreen.kt:253-256`（恢复确认框「确认」）→ `vm.backups.restore(preview)` → `BackupManager.restore()`
- **失败证据**：批次 2（已发行 2.0.14）`b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen`
  断言「恢复失败后预览暂存必须释放」失败；同用例其余断言（数据、附件、重开）全部通过。
  原始输出见 `evidence/batch2-repo-release-2.0.14.txt`。
- **原因**：`restore()` 的 `catch` 只回滚新建附件与偏好，**没有 `discard(preview)`**；
  而 `StorageAudit.clearCache` 明确只删可重建缓存、保留 `restore-*`，
  所以这份"全部附件的解压副本"**没有任何回收路径**，每次恢复失败都会在应用缓存里留下一份（上限 512MB）。
- **修复（只改 `BackupManager.kt`，2 处小改）**：
  1. `catch` 分支补 `runCatching { discard(preview) }`——恢复失败也释放暂存；
  2. `restore()` 开头加 `require(preview.staging.isDirectory) { "这次恢复预览已经失效，请重新选择备份文件再恢复" }`
     ——预览已失效时给明确提示，而不是等复制附件时才抛一串路径错误。
- **复验**：
  - 批次 3（本地自建 release，含修复）：仓库层 **7/7**、UI 层 **2/2** 通过；
  - 批次 4（**已发行 2.0.15**）：仓库层 **7/7**、UI 层 **2/2** 通过。
- **仍需主线做的**：本轮**没有**新建/发布任何包；本线的提交让 git 源码与已发行的 2.0.15 对齐。
  若主线后续重建 2.0.15 之后的包，仍应把 `b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen` 放进 release 设备回归。

### D2【跨边界发现 · 本轮未改】恢复失败后确认框不关闭

- **位置**：`app/src/main/java/cn/yanxu/study/ui/MeScreen.kt:253-256`
- **失败证据**：`vm.act` 捕获异常后只写 `message.value`，`restore=null` **没有执行**；
  恢复失败时「恢复备份？」弹窗留在屏幕上，用户再点「确认」会看到
  「这次恢复预览已经失效，请重新选择备份文件再恢复」（D1 修复后这句话才出现）。
- **最小修改建议**：把恢复改用 `vm.actResult { … } { err -> restore=null; if(err!=null) vm.message.value=err }`，
  失败时也关掉弹窗并提示重新选择。
- **为什么本线不改**：共享设置页面与 `StudyViewModel` 不在本线允许改动范围内，交主线处理。

---

## 4. 测试夹具错误（本轮自己修掉的，**不算**产品缺陷）

这几条都是本线测试写错、把产品正确行为当成了缺陷；已修正后重跑，结果见 §2。

| 编号 | 夹具错误 | 修正 |
|---|---|---|
| F1 | 以为"原会话附件文件恢复后仍在" | 恢复是替换语义，未被引用的旧附件会被清掉；改为比内容 SHA |
| F2 | 以为 `discard()` 不该有 `last-external-backup` | 导出本身就会写这个时间戳；改为"丢弃前后一致" |
| F3 | 状态 A/B 用固定任务 id 取值，看起来一样 | 把任务 id 集合纳入对照 |
| F4 | 缺附件用例先加"幽灵附件"再导出 | 导出遇到缺附件本就该失败；改为先导出、再加入幽灵记录 |
| F5 | 安全副本查找写成了"以前缀当目录名" | 安全副本直接躺在 `files` 目录里；改为按目录过滤 |
| F6 | `createEmptyComposeRule` + 手动 `ActivityScenario.launch` 取不到 Compose 语义树 | 改用 `createAndroidComposeRule<MainActivity>()` |
| F7 | LazyColumn 里"数据备份与恢复"还没合成就去找 | 改为先 `performScrollToNode` 再断言 |

另外：**首轮 UI 用例的失败是测试框架问题，不是产品问题**（语义树没注册 / 列表项未合成），
原始输出保留在 `evidence/batch1-ui-release-2.0.14-first-attempt.txt`，已用 F6/F7 修正。

---

## 5. 给 A 线的可合入清单

1. **`app/src/main/java/cn/yanxu/study/data/BackupManager.kt`** —— D1 修复（2 处小改，见 §3）。
   这是本线唯一的产品改动，不涉及版本号、数据库 schema、依赖或工具权限。
2. **两个新测试文件**（androidTest）：`ParallelBackupRecoveryDeviceTest.kt`（仓库层 7 例）、
   `ParallelBackupCancelUiDeviceTest.kt`（UI 层 2 例）。两个类都调用
   `DeviceGuard.requireOwnedEmulator()`，跑之前必须带 `-e ownedAvd <本轮 AVD 名>`。
3. **本目录报告与证据**：`requirements/parallel-backup-recovery/`。
4. **需要主线拍板的一件事**：已发行的 2.0.15（`b14d89c5…`）里**已经含** D1 修复，
   但 `dist/manifest.json` 记的 `sourceCommit: 31a2298` **不含**它。本线提交后源码才对齐。
   `dist/` 本线没有改，是否补记发行说明由主线决定。
5. **需要主线跨界处理的一件事**：D2（`ui/MeScreen.kt:253-256` 恢复失败后确认框不关闭），
   位置与最小改法已在 §3 给出。

---

## 6. 本轮**不**主张的事

- **真实模型请求 0 次**。本轮全程没有调用任何模型，没有使用/读取/扫描用户真实 Key。
- 不用"9 个用例通过"替代备份安全结论：本报告只对这些用例实际覆盖的路径负责。
- **不**宣告 8.5 或全部需求完成；**不**改权威 65 条矩阵。
- 未覆盖：断电 / 杀进程 / 磁盘写满（只覆盖受控 I/O 异常）；一般缓存清理功能；
  PDF 阅读器 / OCR / 性能；真实手机。
- 备份恢复的其它未覆盖入口（换机、跨版本迁移、真实大文件体量）本轮未跑。

---

## 7. 证据索引

见同目录 [`evidence-index.md`](evidence-index.md)。
