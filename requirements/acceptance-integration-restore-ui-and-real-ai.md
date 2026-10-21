# 2.0.16：恢复失败界面、发行来源与真实 AI 最小收口

日期：2026-10-21。本轮只做三件事：**I01 恢复失败后确认框不关闭（D2）**、**I02 2.0.15 发行来源准确性**、
**I03 RAI01 / RAI02 两条原始自然指令的真实服务最小复验**。不动题稿、题库资产、取题器、题目测试、缺稿映射和
`requirements/medium-plus-2026-10-21/`，不新增功能，不重跑全量历史场景，不重新评分。

## 0. 结论

| 目标 | 结果 | 一句话 |
|---|---|---|
| **I01 恢复失败界面** | **已修 + 设备实测通过** | 受控恢复失败后确认框关闭、给出失败原因与「重新选择备份」、不显示「备份已恢复」；重新选择同一份备份后可以完成恢复；重复点击不再启动第二次恢复 |
| **I02 发行来源准确性** | **已纠正** | 2.0.15 的来源缺口如实补记（基础提交 + 构建时混入的未提交修改 + 后续对应提交 + 包内行为证据），并明确「来源描述不完整」；2.0.16 的构建输入全部已提交，前后核过摘要 |
| **I03 真实 AI 复验** | **待凭据** | 本轮环境没有可安全提供的本项目凭据：生成请求 **0 次**、token **0**、**账单未读取（费用未知，不能写 0 元）**；复验脚本就绪，凭据到位可直接跑 |

正式交付：**2.0.16 / versionCode 59**，`dist/YanXu.apk`，19,083,394 字节，
SHA-256 `4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e`，
证书 SHA-256 `aeed2376…61ec9`（与 2.0.15 / 2.0.14 同一把钥匙，可覆盖升级），
`sourceCommit = a39607e`。

本轮**没有**真实模型调用，**没有**跑全量发布门禁，**没有**改数据库 schema、没有改工具注册表（仍 40 工具 / 15 类）、
没有动题库资产，**没有**批量改绿 65 条矩阵，**不**宣告 8.5。

---

## 1. 基线与包身份

| 项 | 修复前（已发行 2.0.15） | 本轮交付（2.0.16） |
|---|---|---|
| 版本 | 2.0.15 / code 58 | **2.0.16 / code 59** |
| 字节 | 19,083,396 | **19,083,394** |
| SHA-256 | `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` | **`4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e`** |
| 证书 SHA-256 | `aeed2376…61ec9` | `aeed2376…61ec9`（未变） |
| 包名 | `cn.yanxu.study` | `cn.yanxu.study`（未变） |
| `sourceCommit` | `31a2298`（**只代表基础提交**，见 §3） | **`a39607e`（= 实际已提交的产品源码状态）** |

版本递增理由：本轮有产品改动（`ui/MeScreen.kt`），按 `VERSIONING.md` 的常规更新只递增第三位：
2.0.15 → **2.0.16**；`versionCode` 从已用最大值 58 继续递增到 **59**（不重置、与其他线的预留不冲突：
`git log --all -- app/build.gradle.kts` 显示最后一次改动是 `31a2298` 的 2.0.15/code 58）。
一次更新只升一次；本轮构建重试没有再升版。

**构建环境**（与历史轮次一致）：JDK 17（`C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`，
系统 `JAVA_HOME` 指向 JDK 25，Gradle 8.11 的 Kotlin DSL 会直接失败），
构建输出目录 `F:/yanxu-build/int-restore-ui`（项目既有输出目录，未另建副本），
release 变体 androidTest（`-PyanxuTestBuildType=release`）。

**设备**：本轮自建 AVD `yanxu-int-restore` / `emulator-5690` / API 33，端口 5690。
宿主机上另一个模拟器 `emulator-5610`（`yanxu-205-review`）属于别的进程，**全程未接管**（只经 `adb devices` 只读列举）。

---

## 2. I01：恢复失败后仍能操作失效确认框（B 线 D2）

### 2.1 原始失败（修复前实测，不是推断）

**入口**：设置页「数据备份与恢复」→「恢复前安全副本：…」→ 真实恢复预览 → 真实「恢复备份？」确认框 → 点「确认」。
**故障注入**：把题图目录设为不可写，附件复制中途产生受控 I/O 失败（只在自建模拟器的合成数据上做，
不填满真实磁盘、不动用户目录、不在生产代码里加后门）。

修复前把 `MeScreen.kt` 临时还原成旧写法重跑同一套用例，得到**原始失败**（原始输出见
`requirements/evidence/integration-restore-ui-20261021/before-fix-d2-ui.txt`）：

```
Error in restoreFailureClosesConfirmShowsReasonAndAllowsReselect(...):
java.lang.AssertionError: 界面上找不到「恢复失败」；当前语义树：
  ...
  | Text = '[恢复备份？]'                     ← 失败后确认框仍然留在屏幕上
  | Text = '[最近错误：保存操作 · 这次恢复预览已经失效，请重新选择备份文件再恢复]'
  ...
Tests run: 2,  Failures: 2
```

三条原始症状，逐条对上 B 线报告 §3 的 D2：

1. **确认框不关闭**：失败后「恢复备份？」仍在屏幕上（B 线记录：再点「确认」只能报「预览已经失效」）。
2. **没有可理解的失败原因与下一步**：界面只给「无法读写文件…」这类原始原因，
   既没有「恢复失败」定性，也没有「重新选择备份」的下一步。
3. **重复点击真的启动了第二次恢复**：语义树里出现「这次恢复预览已经失效，请重新选择备份文件再恢复」——
   那是**第二次**恢复拿着已被释放的暂存去撞 `require(preview.staging.isDirectory)` 的报错，
   说明旧代码没有任何重复点击保护。

### 2.2 改了什么（只改 `ui/MeScreen.kt`，不重构设置页 / 备份架构 / ViewModel）

`app/src/main/java/cn/yanxu/study/ui/MeScreen.kt`：

- 恢复确认从 `vm.act("备份已恢复"){…}` 改成 **`vm.actResult { … } { err -> … }`**：
  成功与失败**都走完成回调**。失败时 `restore=null`（关掉持有失效预览的确认框），
  提示 `恢复失败：<真实原因>。请重新选择备份后再恢复。`；成功时 `restore=null` + `备份已恢复`。
- 新增一个局部 `restoreRunning` 标记：恢复进行中再点「确认」**直接忽略**，
  不会启动第二次恢复，也就不会重复生成安全副本、不会覆盖数据。
- 「计时未暂停」的前置条件**移出**恢复操作、在启动前判定：此时预览**仍然有效**，
  于是保留确认框并给暂停指引（`请先暂停学习计时再恢复；暂停后可以直接再点确认。`），
  不把它当成恢复失败；用户暂停后可以直接再点「确认」。
- B 线 D1 的修复（`BackupManager.kt` 失败时 `discard(preview)` 释放暂存）**原样保留**，
  **没有**为了让界面好看而回退 `discard()`。

### 2.3 修复后（跑在正式包 2.0.16 上）

`app/src/androidTest/java/cn/yanxu/study/RestoreFailureUiDeviceTest.kt`（本轮新增，2 个用例）：

| 用例 | 覆盖 | 结果 |
|---|---|---|
| `restoreFailureClosesConfirmShowsReasonAndAllowsReselect` | 受控失败 → 确认框关闭 / 失败原因 / 「重新选择备份」/ 不显示「备份已恢复」/ 忙碌状态结束 / 领域值与附件不变 / 预览暂存已释放 / 重复点击不再起第二次恢复 / **重新选择同一份备份后成功恢复** | 通过 |
| `timerNotPausedKeepsPreviewValidAndDoesNotStartRestore` | 前置拒绝：确认框保留、预览仍有效（暂存仍在）、不生成安全副本、不改动领域值；暂停后同一预览可以完成恢复 | 通过 |

设备原始输出（正式包 2.0.16 上）：`requirements/evidence/integration-restore-ui-20261021/after-fix-2.0.16-device.txt`，
**11 项全通过**（`OK (11 tests)`）：

```
cn.yanxu.study.ParallelBackupCancelUiDeviceTest:..
cn.yanxu.study.ParallelBackupRecoveryDeviceTest:.......
cn.yanxu.study.RestoreFailureUiDeviceTest:..

Time: 17.342
OK (11 tests)
```

即：本轮新增 2 项 + 既有备份回归 9 项（仓库层 7 + UI 层 2），**在 2.0.16 这个包上**全部通过。
旧正式包上的 9 项**没有**直接算作新包的验证。

### 2.4 如实写下来的口径与边界

- **对照口径不是「整库冻结」**：App 自己在 Activity 重新创建时会按排程补出新一轮任务
  （`r6:…` 前缀），这与恢复无关。所以失败前后的对照是：
  ① 合成夹具自身逐项内容原样（任务标题/状态/时长/知识点、正确率/独立度/评语、计时秒数、书签、草稿、附件名）；
  ② 原有任务**一个都不能少**；③ 附件**文件清单**一致，题图仍能解码、PDF 仍能打开。
  报告与用例里都写明了这个口径，没有拿「总行数」代替内容。
- **「重新选择」走的是 App 内的「恢复前安全副本」入口**（真实恢复入口、真实预览、真实确认框），
  不是系统文件选择器：系统选择器在本轮只做取消路径（B 线已覆盖），选中一个文件需要驱动 DocumentsUI 选文件，
  不稳定且不增加对 D2 的证明力。被重新选中的就是失败前那一份（列表按时间倒序，第 0 份是失败尝试自己生成的
  安全副本，第 1 份才是原来那份），断言里明确校验了「新预览是新对象、不是复用旧暂存」。
- **「计时未暂停」是用计时状态流模拟的**（`StudyTimerService.task`），没有真的启动计时服务。
- **未覆盖**：断电 / 杀进程 / 磁盘写满导致的中断；一般缓存清理功能；真实手机；跨版本迁移；超大附件体量。

---

## 3. I02：纠正 2.0.15 发行来源，防止新包再次混入未提交代码

### 3.1 2.0.15 的来源缺口（已发生的，不是假设）

B 线记录了可核对的事实：2.0.15 于 **12:43:27** 从共享工作区构建，而 D1 修复（`BackupManager.kt`：
恢复失败时释放预览暂存 + 对失效预览给明确提示）于 **12:39 写进工作区但当时未提交**，
所以**这个包里有这段修复，而 `31a2298`（12:52:11 才提交）里没有**；
该修复后来才作为 `2065af8`（12:57:49）入库。

本轮用只读 git 复核了这条链（详见补充报告 §1）：`BackupManager.kt` 的 blob 在
`bdb864e` / `240def5` / `31a2298` / `bc7bc70` 处都是 `65811ab…`（修复前），
只有 `2065af8` 与 HEAD 是 `5f916e1…`（修复后）；`git show 31a2298 --stat -- <该路径>` 输出为空。

**包内行为证据**：已发行 2.0.15 上备份恢复设备用例 9/9 通过（批次 4），其中
`b04FailedRestoreKeepsLibraryIntactAndSurvivesReopen` 断言的正是「恢复失败后预览暂存必须释放」——
该断言在 2.0.14 上失败、在 2.0.15 上通过，说明**包内确实含 D1 修复**。

### 3.2 做了什么

1. **新增补充报告** `requirements/release-provenance-2.0.15.md`：
   写清基础提交、构建时混入的备份修改（哪个文件、哪几处）、后续对应提交、时间线、
   包内行为证据与引用路径，并**明确声明「来源描述不完整」**：
   不是干净构建、拿不出完整补丁、**不能声称可逐字节复现**。
   同时明确写死：**不得**把 `sourceCommit` 改写成 `2065af8` 或任何后来的提交并宣称该包由它构建
   （`2065af8` 的提交时间晚于构建时间 12:57:49 > 12:43:27，与 git 记录直接矛盾）。
2. **补 `dist/manifest.json`**：保留原 `sourceCommit` 字段的历史语义（**没有**替换），
   另加 `history[0]` 条目登记 2.0.15 的身份、来源缺口与补充报告引用。
3. **本轮（2.0.16）自己的来源纪律**：
   - 正式构建前确认 `git status -- app/` **为空**——进入 APK 的产品源码、资源、构建配置全部是已提交状态；
   - 未提交修改由**所属工作线**自己 checkpoint：本轮没有把别的线（题目线）尚未提交的改动混进包，
     也没有擅自暂存别人的工作；
   - **构建前后各核一次**：`git rev-parse HEAD`、`git ls-files -s` 的 blob、关键产品文件的 SHA-256，
     前后完全一致（见下表），即**构建过程中源文件没有变化**；
   - `sourceCommit = a39607e` 指向**实际已提交**的产品源码状态（含 D2 修复与版本号 2.0.16 / code 59）；
   - 版本号、摘要、签名、安装后 base.apk 同步核验（见 §4）。

| 构建输入 | 构建前 | 构建后 |
|---|---|---|
| `git rev-parse HEAD` | `a39607e` | `a39607e` |
| `app/src/main/java/cn/yanxu/study/ui/MeScreen.kt` blob / SHA-256 | `3bfe5d2…` / `743e3bfd…` | 同左 |
| `app/src/main/java/cn/yanxu/study/data/BackupManager.kt` blob / SHA-256 | `5f916e1…` / `fcae781a…` | 同左 |
| `app/build.gradle.kts` blob | `a1310b1…` | 同左 |

**没有**为改文档重建同版本不同字节的正式包；**没有**搭建新 CI 平台或复杂发行系统；
**没有**重建历史所有版本。

### 3.3 仍存在的缺口（如实写）

- 2.0.15 的来源描述**永远只能是不完整的**：构建当时的 `git status` / `git diff` 原始输出没有留档，
  那段未提交修改的**原始补丁也没有留档**，事后拿到的只有 `2065af8` 的提交内容，
  它与当时工作区状态**是否逐字节等同，无法证明**。
- 本轮**没有**跑 `tools/package_validation.py` 的完整历史发布门禁（那套门禁要求预登记整套
  单元 / 可视化 / 重启 / 升级证据，超出本轮「只跑受影响检查」的范围）。
  发行身份是用 `aapt2 dump badging`、`apksigner verify --print-certs`、`zipalign -c` 和安装后 base.apk 摘要独立核验的。

---

## 4. I03：只复验 RAI01 / RAI02 的原始自然指令 —— 待凭据

### 4.1 结论

**本轮没有发生任何真实模型调用。** 生成请求 **0 次**，输入/输出 token 均为 **0**，
**账单未读取 → 实际费用未知（不能写 0 元）**。

凭据只允许从「本轮安全提供的配置/内存入口」取得，逐个查过：

| 入口 | 结果 |
|---|---|
| 进程 / 用户 / 机器作用域环境变量（`DEEPSEEK_API_KEY` 等） | 均未设置 |
| 仓库里被 `.gitignore` 排除的 `local.properties` | 只有 `sdk.dir`，无 Key 字段 |
| 仓库根 `.env` / `.env.local` / `secrets.properties` 等 | 不存在 |
| 文档指定的「本轮安全配置入口」 | 全仓检索零命中 |

日志、shell 历史、其它项目目录、聊天记录、Git 历史、设备 Keystore、磁盘暴力扫描**一律没有查**，
也没有在任何位置发现疑似凭据。**没有用替身模型冒充真实服务，没有伪造任何请求记录。**

### 4.2 不是「项目从未接通过真实模型」

更早的 **2.0.14 轮次确实发生过真实 DeepSeek 调用**（`requirements/evidence/real-ai-authorized-20261021/summary.json`）：
`deepseek-flash`，生成请求 **17 次**（设备 16 + 宿主 1 + 模型列表 1），
prompt **35,820** / completion **3,017** / total **38,837** token，缓存命中 29,696，
**账单同样未读取**。那一轮跑出的正是 RAI01 / RAI02 的**原始失败**（局部否定被判整轮只读、`limit=100` 被拒），
2.0.15 正是针对这两个失败做的修复。**本轮的状态是「修复后的真实复验没有凭据」，不是「从未接过」。**

### 4.3 复验装置就绪（凭据到位可直接跑）

- 脚本：`app/src/androidTest/java/cn/yanxu/study/RealDeepSeekNegationQueryTest.kt`（本轮**未改动**）。
  它自己种合成夹具、自己发真实请求、自己断言「第二张真被改、第一张原样」和
  「查真实 id → 预览 → 确认零写入 → 确认后落盘 → 撤回读回原值」，
  内置**请求预算 10**（含工具回灌与纠正回合），到上限自动停止。
- **没有**手工注入模型响应，**没有**往测试提示里塞真实 ID、工具 JSON 或查询上限。
- 跑法（一次性回环内存通道，Key 只在内存里，测试后关闭并清理引用）：

```
adb -s <emulator> reverse tcp:<port> tcp:<port>
adb -s <emulator> shell am instrument -w -e realAiAuthorized true -e ownedAvd <本轮 AVD> \
  -e keyRelayPort <port> -e keyRelayNonce <nonce> \
  -e class cn.yanxu.study.RealDeepSeekNegationQueryTest cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
```

### 4.4 本轮没有做的事

真实 DeepSeek 回合（两条自然指令）、真实识图、真实题图/课表/PDF 全流程、聊天界面上的确认/撤回按钮点击、
账单查询、结果卡 UI 旅程——**都没做**，不冒充「全 UI 点击通过」。

---

## 5. 集成验证、版本与升级

### 5.1 受影响检查（只跑该跑的）

| 检查 | 范围 | 结果 |
|---|---|---|
| 设备（release 变体 androidTest，跑在 **2.0.16 正式包**上） | `RestoreFailureUiDeviceTest` 2、`ParallelBackupCancelUiDeviceTest` 2、`ParallelBackupRecoveryDeviceTest` 7 | **11 项全通过，0 失败 0 跳过** |
| 覆盖升级窄检 | 2.0.15 → 2.0.16，`adb install -r`（不卸载、不 `pm clear`） | 通过（见 §5.3） |
| 产物身份 | `aapt2 dump badging` / `apksigner verify --print-certs` / `zipalign -c` / `sha256sum` | versionName 2.0.16、versionCode 59、包名 `cn.yanxu.study`、证书与 2.0.15/2.0.14 相同、zipalign 通过 |
| 单元测试 | —— | **本轮未跑**（AI 实现未改动；2.0.15 的 39 项不继承为本包验证） |

### 5.2 设备与被测包

- 本轮自建 AVD：`yanxu-int-restore` / `emulator-5690` / API 33（`ranchu`，`sdk_gphone64_x86_64`）。
- 被测包：先装**已发行 2.0.15**（设备 base.apk SHA-256 与 `dist` 一致：
  `b14d89c5…a8775fe`）做升级前种子；再装本轮 2.0.16（设备 base.apk SHA-256 =
  `4dfa899a…58a4e`，与本地产物一致）做升级后核对。
- `emulator-5610`（`yanxu-205-review`）属于别的进程，**全程未接管**（未 stop、未 install、未清库）。

### 5.3 2.0.15 → 2.0.16 覆盖升级（不卸载、不清库）

| 项 | 结果 |
|---|---|
| `firstInstallTime` | 升级前后**保持不变**（`2026-10-21 05:16:18`），未卸载、未 `pm clear` |
| `versionName` / `versionCode` | 2.0.15 / 58 → **2.0.16 / 59** |
| 设备 base.apk SHA-256 | 与本地产物 `4dfa899a…58a4e` 一致 |
| 合成夹具内容连续性 | **逐项内容比对通过**（不是只比总行数）：任务标题/状态/时长/知识点、正确率/独立度/评语、计时秒数、书签定位、中文草稿、题图/PDF/会话附件引用与文件 |
| 附件可用性 | 题图仍能解码、PDF 仍能用 `PdfRenderer` 打开（1 页）、会话附件文件仍在 |
| 覆盖边界 | 只覆盖**一条合成夹具链**；不宣称跑过历史升级链 |

用例：`app/src/androidTest/java/cn/yanxu/study/RestoreUpgradeContinuityDeviceTest.kt`（本轮新增，
`seed` / `verify` 两段分别对着当时装在设备上的包跑）。

### 5.4 新旧包分开记账

| 包 | 版本 | 归属 | 本轮结论 |
|---|---|---|---|
| `dist/YanXu.apk`（本轮交付） | 2.0.16 / 59 | 本轮 | 11 项设备用例 + 升级窄检 + 身份核验 |
| 已发行 2.0.15 | 2.0.15 / 58 | 历史 | 其 9 项备份设备用例**不**算作 2.0.16 的验证；本包上重跑了对应 9 项并通过 |
| 已发行 2.0.14 | 2.0.14 / 57 | 历史 | 只作对照（RAI01/RAI02 原始真实失败、2.0.15 之前的历史用例） |

---

## 6. 变更文件

- `app/src/main/java/cn/yanxu/study/ui/MeScreen.kt`（恢复确认改走 `actResult` + 重复点击保护 + 前置条件分离）
- `app/build.gradle.kts`（版本号 2.0.15/code 58 → **2.0.16 / code 59**）
- `app/src/androidTest/java/cn/yanxu/study/RestoreFailureUiDeviceTest.kt`（新增，D2 窄范围设备用例 2 项）
- `app/src/androidTest/java/cn/yanxu/study/RestoreUpgradeContinuityDeviceTest.kt`（新增，覆盖升级夹具两段）
- `requirements/release-provenance-2.0.15.md`（新增，2.0.15 来源补充说明）
- `requirements/acceptance-integration-restore-ui-and-real-ai.md`（本文件）
- `requirements/evidence/integration-restore-ui-20261021/`（新增，原始输出）
- `dist/manifest.json`（2.0.16 发行清单 + `provenance` + 2.0.15 的 `history` 条目）
- `dist/YanXu.apk` / `dist/YanXu-debug.apk` / `*.sha256`（本地产物，不入库）
- `VERSIONING.md`（版本状态）

**没有**触碰：题稿、brief、题库资产、取题器、题目测试、缺稿映射、`requirements/medium-plus-2026-10-21/`、
`app/src/main/java/cn/yanxu/study/data/BackupManager.kt`（B 线 D1 修复原样保留）、
`AiActions.kt` / `AiActionRepository.kt` / `AiScope.kt` / `ChatRecords.kt` / `StudyViewModel.kt`。

---

## 7. 本轮**不**主张的事

- **不**主张真实 DeepSeek 复验已通过（待凭据，0 次请求，费用未知）。
- **不**主张全 App 验收通过；本轮只跑了受影响的 11 项设备用例。
- **不**主张跑过历史全量发布门禁（`tools/package_validation.py`）。
- **不**主张 2.0.15 是干净构建或可复现；它的来源描述**不完整**，这一点已如实登记。
- **不**主张覆盖了断电 / 杀进程 / 磁盘写满、真实手机、一般缓存清理、跨版本迁移、超大附件体量。
- **不**改写任何历史报告的版本号、结论与数字；**不**批量改绿 65 条权威矩阵；**不**重新评分；**不**宣告 8.5。

---

## 8. 证据索引

见 [`evidence/integration-restore-ui-20261021/index.md`](evidence/integration-restore-ui-20261021/index.md)。
