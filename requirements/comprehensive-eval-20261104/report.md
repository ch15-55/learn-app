# 研序 App 全面评测报告

日期：2026-11-04（Asia/Shanghai）｜仓库：https://github.com/ch15-55/learn-app.git｜目录：`F:\学习app`

被测对象：`cn.yanxu.study` 2.0.33 / versionCode 76。评测性质是**本轮实际执行**的构建、JVM、lint、内容审计、设备套件、真实 UI 旅程与性能采集；不是只复核旧报告。没有修改 App 生产代码、题库、旧断言、版本号、`dist/`、main、Tag 或 Release。

## 1. 结论摘要

| 结论 | 依据 |
|---|---|
| 工程可构建、可测试 | 当前工作树 Release 构建成功（49 任务，4m47s）；JVM 115 类 / 938 例，失败/错误/跳过 0；lint 0 Error、59 Warning、2 Hint |
| 重建包与交付包内容一致 | 重建 APK 与 `dist/YanXu.apk` 各有 206 个条目；202 个业务/资源条目 SHA-256 全同，差异仅 4 个签名/构建 provenance 元数据 |
| 核心学习闭环可走通 | 真实 UI 旅程完成建档→首项计时→小测草稿→提交/订正→重做→独立复测→完成→报告；整卷开始→暂停→普通进程死亡→恢复→交卷→成绩读回 |
| 数据备份/恢复强 | 30/30 正式样本、235 项身份、4 个附件 SHA 一致、3 个坏包全部拒绝；外部复算 0 问题 |
| 内容覆盖是主要短板 | 当前默认计划 132 条任务中 114 条有合法五题卷，13 条等真实词表、5 条无题稿；投影的 293 个已排基础单元中 96 个缺卷；另有 25/514 份卷无法被当前匹配器命中 |
| 发布安全需要整改 | Release 包使用 Android Debug 证书，`storePassword/keyPassword` 明文固定为 `android`，`keyAlias=androiddebugkey` |
| 性能总体可用，内存余量偏小 | 近上限档案搜索 p50/p95 356/374ms、保存 1873/2143ms、备份总流程 3402/3729ms；恢复峰值 Java 已用堆 196.4MB/201.3MB（97.56%） |
| 仍有未验边界 | 真机/OEM、API36、真实 DeepSeek/OCR、自然通知、TalkBack、旧版覆盖升级、长期提分均未验证 |

**综合定位**：这是一个工程完成度较高、数据与排程规则较扎实、内容覆盖不均的学习工具；不能从“全量测试绿灯”推出“所有任务都有五题卷”“真实提醒一定准时”或“长期提分”。本轮确认 4 项问题、3 项风险、7 项工具/证据问题、9 组未验项。

## 2. 被测身份、环境与方法

### 2.1 源码与包身份

共享检出仍为 `task/ce-fix-20261103`，HEAD `3d0c3f6edd99265582aede127bef7279e6704f9e`，origin 与指定仓库一致；`origin/main...HEAD` 为 0/64，即本任务线领先 main 64 个提交、未合并。工作区有 4 份他线 tracked 修改（`BackupManager.kt`、`LiveSchedule.kt`、`ScheduleAwareReminderWorker.kt`、`AuditFix20261102Round3Test.kt`）及既有未跟踪验收/文档；本轮未接管、未暂存、未提交这些内容。

| 对象 | 版本 | 字节 | SHA-256 |
|---|---|---:|---|
| 重建 `app/build/outputs/apk/release/app-release.apk` | 2.0.33/76 | 20,843,529 | `f4398f8bb3a0fbdbf2f5d31de5a443d1288aaab489b61d408cf20134a6fc3bfd` |
| 本地交付 `dist/YanXu.apk`（别名同字节） | 2.0.33/76 | 20,843,524 | `3f7811d3a9d5818d135f3f36a323fd11529e5e8f0aa40bee98482f7b092c8b3e` |
| 测试 APK `app-release-androidTest.apk` | 针对 release 包 | 2,178,297 | `e15083fb19ed93af87c2a45c5454e7b0b66a0141bcd56941b1182fa6fb71c782` |
| 证书 | Android Debug | — | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` |

重建包与交付包逐条目比较：206/206 条目名称相同，0 缺失/额外；202 个业务/资源条目 CRC 与内容 SHA-256 全同；只有 `META-INF/CERT.RSA`、`CERT.SF`、`MANIFEST.MF`、`META-INF/version-control-info.textproto` 4 项不同。差异来自重新签名与构建 provenance，不是业务内容差异。三包（重建、dist、测试 APK）均为 `cn.yanxu.study`、minSdk26/targetSdk36、非 debuggable，v2/v3 签名有效。

### 2.2 环境

- JDK 17.0.20.1 Temurin、Gradle 8.11.1、AGP 8.10.1、Kotlin 2.1.21、compileSdk 36、build-tools 35.0.0、Windows PowerShell 7。
- 机器默认 `JAVA_HOME` 指向 JDK 25.0.1，首次构建报 `IllegalArgumentException: 25.0.1`；显式使用 JDK 17 后成功。此为本机环境问题，不改项目。
- 沙箱 ACL 使 Kotlin 编译守护进程无法写 `AppData\Local\kotlin\daemon`；使用 `--no-daemon` + `-Pkotlin.compiler.execution.strategy=in-process` 完成构建与测试。ASCII 类路径转运文件首次被锁，改用本轮独立 `LOCALAPPDATA` 目录后测试成功。
- 设备为两台 API33 / Android 13 模拟器：`yanxu-eval-20261104-api33`（emulator-5800，UI/性能）与 `yanxu-ce-fix-20261103-eval`（emulator-5802，备份身份套件）；`sdk_gphone64_x86_64`，fingerprint `google/sdk_gphone64_x86_64/emu64x:13/TE1A.240213.009/12342917:userdebug/dev-keys`。系统时区 Asia/Shanghai；为词汇/备份夹具把日期固定为 2026-11-03 15:00，`auto_time=0`。**不是真机，也不是 API36。**

### 2.3 方法

1. Git/远端/工作树/暂存区核对；`python tools/check_repository_hygiene.py` 与 `python tools/git_backup_check.py`。
2. 当前工作树 `--rerun-tasks` 重建 Release；aapt2/apksigner 实读身份；zip 条目逐项比较。
3. 全量 JVM 测试 + 逐 XML 类/例/失败复算；全量 lint XML 分类。
4. 内容脚本全读两份题库资产：结构、ID 唯一性、选项/答案范围、题干重复、答案位置、卷可达性；再人工抽检 6 题（数学/408/C++/英语/政治/周末）。
5. 设备套件：真实 UI 旅程 6 阶段、备份身份 30 样本、排程 3 例、配卷 3 例、词汇 2 例、AI 16 例、计时 3 例、提醒队列 1 例、PDF 4 例、大字 2 例、桌面卡片 1 例、当前计划覆盖扫描 2 例。
6. 性能：近上限档案搜索/保存/备份各 3 预热 + 30 正式；冷启动各 10 次 `am start -W`。
7. 外部复算：JUnit XML、lint XML、备份样本 JSON、附件字节 SHA；脚本含正例/故意反例自测。

## 3. 总体结果

| 检查 | 已读/期望 | 失败/错误/跳过 | 结论 |
|---|---|---:|---|
| Release 构建 | 49/49 任务执行 | 0 | 通过 |
| JVM 全量 | 115/115 类、938/938 例 | 0/0/0 | 通过 |
| JVM 类完整性 | 115 XML / 115 编译顶层 Test 类 | 遗漏 0 | 通过 |
| lint | 61 条 | Error 0；Warning 59；Hint 2 | 通过（无 Error） |
| 内容结构 | 514 卷 / 2570 题；150 节点 / 1500 题 | 结构错误 1（重复题干） | 大部分通过，见 C06 |
| 设备测试（进入断言） | 44 例 | 40 通过、3 失败、1 工具阻塞 | 见第 5 节 |
| 设备测试（未进入断言） | 14 例 | 3 无 runId、2 日期漂移、9 缺 baseline | 不计 App 失败 |
| 备份身份套件 | 30/30 正式 + 3/3 负包 | 0 | 通过 |
| 备份外部复算 | 30 样本、235 身份、4 附件 | 0 问题 | 通过 |
| 当前默认计划配卷 | 132 任务 | 114 绑定；5 无题稿；13 等词表；0 范围错误 | 部分通过 |
| 近上限性能 | 搜索/保存/备份各 30/30 | 0 | 通过（内存余量小） |

设备失败 3 例的具体性质不同：1 例为内容边界（严格 42 覆盖缺 6 个待词表任务），1 例为 UI 横屏断言失败，1 例为旧测试断言与当前“续学继承同一份卷”规则冲突。另有 1 例材料 SAF 导出被 DocumentsUI 工具问题阻塞。详见第 5、6 节。

## 4. 分维度评价

### 4.1 学习机制与闭环

真实 UI 旅程（API33，release 包）实际完成：

- **建档与首个任务**：5 页引导、目标院校/专业/考试日期/开始日期保存，生成计划；首页焦点任务启动真实计时，6.5 秒后暂停并写回会话。
- **小测与证据**：答 2 题后关闭，草稿保存；次日阶段恢复草稿，补完 5 题、故意错 1 题，提交后 80 分；错题进入复盘，订正内容保存；重做错题正确；再做一次独立复测 100%；完成小步后写完成撤销/审计/掌握/复习计划；报告页显示“报告仅依据已保存记录；不推断录取概率”。
- **整卷**：开始 30 分钟整卷、3 组，录入 8/7/9 分并暂停；宿主执行 HOME + `am kill`，应用进程 PID 在阶段间为空；恢复后整卷仍在，补录原因、标记独立完成/未严格限时，双击“结束整卷并保存”，成绩 24/30 读回。
- **材料与适配**：文本资料导入与关键词搜索命中 1 处；键盘弹出、取消不保存、重复导航保留记录均通过。
- **未完成**：材料阶段的 SAF 导出/恢复因系统文件选择器定位失败未走完；备份数据层另行 30/30 通过。

结论：核心学习链路在模拟器上真实可用，成功路径证据强；首次用户理解成本、真实设备长期使用仍无证据。

### 4.2 内容与题库

- 固定资产：514 份定制卷 / 2570 题（cs183、cpp52、english78、math157、politics7、weekend37）；通用库 150 节点 / 1500 题；合计 4070 题。
- 结构：所有卷均为 5 题；选项数、答案范围、题号唯一性通过；`reviewStatus` 514/514 为 `pending`，不代表学科验收通过。
- 缺口：投影 293 个已排基础单元中 96 缺卷（32.8%）；全部 306 个基础单元缺 102；167 个二轮单元缺 66。当前默认计划扫描 132 项：114 有卷、5 无题稿、13 等真实词表、0 范围错误。冻结七天 42 项：36 有卷、6 个 `english-129#0#1..#6` 等词表。
- 可达性：25/514 份卷的 `taskId` 为 `r6:`、`unitId` 非 `h6:`，当前 `HorizonQuizCatalog.match` 永远无法命中；实际可用 489 份。
- 质量：发现 1 处逐字重复题干——`math-050-c3` 与 `cs-114-c3` 都是操作系统 FIFO 缺页题，math-050 是“矩阵与逆矩阵”节点，属跨学科错放；通用库当前生产可达性未证明。
- 答案位置：1803 道单选题中正确答案在 A/B/C/D 的比例为 678/452/390/283（37.6%/25.1%/21.6%/15.7%）；静态定制卷不运行时打乱，词汇动态题才打乱。
- 人工抽检 6 题（每科 1 题）未发现明显答案错误；这只是抽检，不是教材逐题审定。

### 4.3 排程、提醒与计时

- 实时顺延：`CeFix20261103ScheduleDeviceTest` 3/3 通过（4m08s），覆盖全程与近程按日升序、当天/未来手动保留时段不被搬走；当前 APK 已包含工作区中的 `LiveSchedule` 修复。
- 提醒队列：并发重建用例 1/1 通过；两槽位交替与轮次登记逻辑在设备上未丢队列。
- 计时：任务非法/合法切换、暂停后重进不计间隙、两次 flush 保留会话，3/3 通过（74.7s）。
- 未验：自然到点投递、普通进程死亡后的通知、重启/低电量/权限/时区变化、真实 OEM 后台策略。

### 4.4 数据备份与恢复

- `CeFix20261103BackupDeviceTest`：1 个套件内 3 预热 + 30 正式，全部成功；每次 235 项稳定身份（DB 行 + 偏好 + 4 附件引用）；4 个实际附件 SHA-256 与预期一致；坏 ZIP、缺 preferences、同长篡改 3 个负包全部拒绝且原数据不变。
- 外部复算脚本读取 `samples.json`、`actual-*.json`、`readback-*-attachment-index.json`、`negative-results.json`：30/30、negatives 3/3、身份 235、0 差异；自测 5/5。
- 近上限档案（`data.json` 18,354,327B）备份总流程 30/30，p50 3402ms / p95 3729ms；export 730/868ms、preview 192/248ms、restore 1477/1682ms。
- 内存：恢复峰值 Java 已用堆 196,411,568B / 上限 201,326,592B（97.56%），PSS 243,703KB；小档案身份套件峰值 196,617,920B（97.66%）。30/30 成功不等于低内存设备安全，历史 CE-H01 的 30 次旧失败仍无逐样本异常可归因。

### 4.5 AI/OCR 与隐私边界

- AI 作用域：6/6 通过（命名对象更新、受保护对象拒绝、只读零写入、未解析保护阻塞、只改点名字段）。
- 图片可靠性：10/10 通过（图片随问题发送、空发送拒绝、双击只发一次、超限拒绝、网络失败保留、截断提示、重启后挂起转可重试、图片问题不能授权写入、密钥不进入请求体/故障记录）。
- 密钥：Android Keystore AES/GCM 加密，位于应用私有 SharedPreferences；备份测试检查明文密钥不进入 ZIP；manifest `allowBackup=false`，备份/迁移规则全部 exclude。
- 未验：真实 DeepSeek 生成、OCR 准确率、服务端取消/计费、真实图片质量；本轮真实调用 0 次。

### 4.6 UI、适配与无障碍

- 2× 字号：任务页主操作可达，`填结果` 高度 ≥44dp；截图见 `layout206-task-font20.png`。初始视口内“本步小测”标题被底部固定栏遮住一半，需滚动。
- 横屏：`TaskLargeFont206Test` 横屏断言失败；人工把应用置于前台后旋转，首屏为任务、本步动作、计时卡，本步小测在下方。主操作可见，未发现崩溃。
- 小屏 360×640dp：首页可渲染，底栏完整；筛选行被底栏遮住一部分，可滚动恢复。
- 深色模式：首页深色配色、卡片与底栏对比度正常。
- 键盘：真实 IME 弹出、保存控件可见、返回取消不保存，通过。
- TalkBack：没有完整朗读/焦点/作答恢复轨迹；未验证。

### 4.7 性能

| 场景 | 档位/设备 | 样本 | 成功/失败 | p50 | p95 |
|---|---|---:|---:|---:|---:|
| 冷启动 `am start -W TotalTime` | 小档案 / API33 | 10 | 10/0 | 538ms | 582ms |
| 冷启动 `am start -W TotalTime` | 近上限 / API33 | 10 | 10/0 | 524ms | 709ms |
| 仓库搜索（同步段） | 近上限 / API33 | 30+3 预热 | 30/0 | 356ms | 374ms |
| 保存后 ViewModel 状态可见 | 近上限 / API33 | 30+3 预热 | 30/0 | 1873ms | 2143ms |
| 备份导出+预览+恢复 | 近上限 / API33 | 30+3 预热 | 30/0 | 3402ms | 3729ms |

口径：冷启动为 force-stop 后 `am start -W` 平台 TotalTime；搜索/保存/备份为仓库或状态层，不是 Compose 绘制时间；不能替代交互首帧。近上限档案 `data.json` 18.3MB，备份峰值 Java 97.56% 是已用堆采样最大值。

### 4.8 工程、发布与安全

- 仓库 hygiene：6/6 文件读取、缺失 0、错误 0；暂存 0；工具自测 9/9；用户观察工具自测 8/8。
- CI：`.github/workflows/repository-hygiene.yml` 存在，运行 hygiene + JVM + lint；没有设备测试/发布门禁。`gh` 未安装，未取得 GitHub Actions 实际运行状态。
- 签名：Release 使用 Android Debug 证书，`app/build.gradle.kts:37-42` 明文 `storePassword="android"`、`keyPassword="android"`、`keyAlias="androiddebugkey"`；不适合作为正式发布密钥。
- 加固：Release 未启用 minify/obfuscation；lint 提示 12 条依赖/AGP 版本落后、25 条 UseKtx、16 条 ApplySharedPref 等；未见安全类别 lint。
- 数据库：`StudyDatabase` 当前 `version = 1`，但仓库仍保留 `app/schemas/.../2.json`（v2，MasteryRecord 不同）；没有对应 Migration，当前代码从未切到 v2。属仓库残留 schema，需确认历史是否曾发布 v2。
- 测试隔离：`IntensiveAuditTableTest` 直接写 `requirements/evidence/intensive-20261021/audit-table.json/.md`（`IntensiveAuditTableTest.kt:516-517`），运行全量 JVM 会改写 tracked 工作区证据；本轮 preserved JSON 前后 SHA 相同、MD 运行前已是 M，未提交该文件。

## 5. 已确认问题与风险

### EV-01 P1：计划内大量单元没有五题卷

- 数据：293 个已排基础单元缺 96；306 个全部基础单元缺 102；167 个二轮单元缺 66；当前默认计划 132 任务中 114 绑定、5 无题稿、13 等真实词表、0 范围错误；冻结七天 42 任务中 36 有卷、6 等词表。
- 影响：这些任务不能完成“客观五题小测→错题→复测”闭环；界面按缺卷提示，不以通用题冒充。不是所有用户都遇到同样比例。
- 证据：[gap.json](F:/学习app/build/quiz-volume-coverage-20261024/gap.json)、[quiz-coverage-207.txt](F:/学习app/build/comprehensive-eval-20261104/device/quiz-coverage-207.txt)、[QuizVolumeCoverageTest.xml](F:/学习app/app/build/test-results/testDebugUnitTest/TEST-cn.yanxu.study.engine.QuizVolumeCoverageTest.xml)、[RecentWeekQuizCoverageTest.xml](F:/学习app/app/build/test-results/testDebugUnitTest/TEST-cn.yanxu.study.engine.RecentWeekQuizCoverageTest.xml)。
- 最小修复：按真实学习范围补题稿或合法动态配卷；每补一批下调 `QuizVolumeCoverageTest` 的缺口上限；不要用通用题凑数。

### EV-02 P2：25/514 份卷不可达

- 机制：`HorizonQuizCatalog.match` 要求 `paper.taskId == "h6:" + paper.unitId`；25 份 `r6:` 历史卷不满足，永远匹配不到。实际可用 489/514。
- 影响：资产数量高估约 4.9%；若对应旧任务仍存在，会表现为缺卷。当前用户是否命中未证实。
- 证据：[content-audit.json](F:/学习app/build/comprehensive-eval-20261104/content-audit.json)、[HorizonQuizzes.kt](file:///F:/学习app/app/src/main/java/cn/yanxu/study/engine/HorizonQuizzes.kt#L46-L52)。

### EV-03 P2：通用库跨学科重复题

- 事实：`math-050-c3` 与 `cs-114-c3` 题干逐字相同，均为 FIFO 页面置换；math-050 是矩阵与逆矩阵节点。
- 影响：若通用备用库被绑定到数学任务，会考错学科；当前生产可达性未证明，先按资产缺陷登记。
- 证据：[task_quizzes.json](F:/学习app/app/src/main/assets/task_quizzes.json)、[content-audit.json](F:/学习app/build/comprehensive-eval-20261104/content-audit.json)。

### EV-04 P2：Debug 证书 + 明文签名口令

- 事实：apksigner 证书 DN 为 `C=US, O=Android, CN=Android Debug`；`app/build.gradle.kts` 明文口令 `android`、alias `androiddebugkey`。
- 影响：不是生产级发布密钥；取得 keystore 者可用公开默认口令签名更新。自用侧载不等于远程可利用，但降低发布信任。
- 证据：[app/build.gradle.kts](file:///F:/学习app/app/build.gradle.kts#L37-L42)、[apk-identity.txt](F:/学习app/build/comprehensive-eval-20261104/root/apk-identity.txt)。

### EV-05 P2：恢复内存峰值接近堆上限

- 数据：近上限恢复峰值 Java 196,411,568B / 201,326,592B（97.56%），PSS 243,703KB；小档案身份套件 196,617,920B（97.66%）。
- 影响：201MB 堆 API33 模拟器 30/30 成功，但余量约 4.9MB；低内存设备/更大合法档案/并发恢复可能 OOM。历史旧失败仍不可归因。
- 证据：[v06-backup-nearLimit.json](F:/学习app/build/comprehensive-eval-20261104/device/v06-backup-nearLimit.json)、[backup-b2 memory](F:/学习app/build/comprehensive-eval-20261104/device/backup-b2/memory-14.json)。

### EV-06 P3：横屏/大字/小屏首屏遮挡

- 事实：2× 字号主操作可达但“本步小测”标题被底栏遮住一半；横屏首屏没有本步小测；360×640dp 首页筛选行被底栏遮住一部分。
- 影响：需要滚动，未发现完全不可点的操作或崩溃。
- 证据：[layout206-task-font20.png](F:/学习app/build/comprehensive-eval-20261104/device/layout206-task-font20.png)、[landscape-while-top.png](F:/学习app/build/comprehensive-eval-20261104/device/landscape-while-top.png)、[small-screen-home.png](F:/学习app/build/comprehensive-eval-20261104/device/small-screen-home.png)。

### EV-07 P3：答案位置偏差

- 数据：1803 道单选题正确答案在 A/B/C/D 为 678/452/390/283（37.6%/25.1%/21.6%/15.7%）；静态定制卷不运行时打乱。
- 影响：可作为猜测线索，削弱客观小测测量效度；未证明被利用。
- 证据：[content-audit.json](F:/学习app/build/comprehensive-eval-20261104/content-audit.json)、[TaskQuizzes.kt](file:///F:/学习app/app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt#L614)。

## 6. 设备失败与工具/夹具问题

| 用例/套件 | 结果 | 归因 |
|---|---|---|
| Journey `material`（SAF 导出） | 1 失败 | DocumentsUI 的 Downloads 入口没有测试要求的 `roots_list` 祖先；材料导入/搜索已通过，数据层备份另行通过 |
| `CeFix20261103QuizDeviceTest` 严格 42 覆盖 | 1 失败 | 6 个 `english-129` 词义后续任务 `vocab_waiting`，内容边界；严格断言未降低 |
| `TaskLargeFont206Test` 横屏 | 1 失败 | 横屏首屏没有“本步小测”；2× 字号用例通过；人工前台旋转截图支持需滚动结论 |
| `DefaultQuizCoverageScanTest` 续学不领新卷 | 1 失败 | 当前生产 `enqueueContinuation` 会让续学任务继承父任务同一份卷；旧测试要求空卷，属断言/规则冲突，不是已证 App 缺陷 |
| `UiEntryNavigationDeviceTest` | 0/9 执行 | 9/9 缺 baseline fixture 早退，未进入被测断言 |
| 排程套件首次 | 0/3 执行 | 未传 `runId`；带 `runId` 后 3/3 通过 |
| 词汇套件首次 | 0/2 执行 | 实际日期 2026-11-04 与夹具 2026-11-03 不同；调到夹具日期后 2/2 通过 |
| 备份套件 | 需特定 AVD 名前缀 | 新建本轮专用 `yanxu-ce-fix-20261103-eval` 后 30/30 通过；未占用他线设备 |
| Release 构建首次 | 失败 | 默认 JDK25；改用 JDK17 后成功 |
| JVM 首次 | 失败 | 类路径转运文件被锁；换独立 `LOCALAPPDATA` 后 938/938 |

这些失败均保留原始日志，没有用后续成功抹掉，也没有改旧断言让结果转绿。

## 7. 未验证边界

1. **真机与 OEM**：没有真机；厂商后台、权限弹窗、真实传感器、打印未验。
2. **API36 / Android 16**：本轮两台均为 API33；没有 API36 运行证据。
3. **真实 DeepSeek/OCR**：无付费授权，真实调用 0；假模型执行层不能证明教学质量、OCR 准确率、服务端取消/计费。
4. **自然通知**：只验证队列重建/并发；跨日到点、普通进程死亡、重启、低电量、时区变化未验；`force-stop`/拨时钟不作为自然投递。
5. **TalkBack**：无完整朗读/焦点/作答恢复轨迹。
6. **旧版覆盖升级**：本轮为全新安装；未复验 2.0.25/2.0.31→2.0.33 数据读回。
7. **完整 UI 入口库存**：`UiEntryNavigationDeviceTest` 未执行；静态入口存在不等于逐入口真实导航。
8. **长期学习收益**：无真实目标用户、延迟复测、纵向对照；模拟器通过不能推出提分。
9. **全库学科/教材审定**：只做结构审计与 6 题抽检，没有教材逐题定位或独立审题。

## 8. 性能明细

- 搜索/保存/备份均 `3 预热 + 30 正式`；正式样本全部成功，失败/遗漏 0。
- 近上限备份 `data.json` 18,354,327B；export p50/p95 730/868ms；preview 192/248ms；restore 1477/1682ms；总流程 3402/3729ms。
- 近上限内存：Java 峰值 196,411,568B（堆上限 201,326,592B，97.56%）；PSS 243,703KB；Native 采样最大 4,571,840B，采样间隔 25ms，不是精确峰值。
- 冷启动：小档案 10 次 538/582ms；近上限 10 次 524/709ms；`am start -W TotalTime` 包含系统启动路径，不是可交互首帧。
- 小档案身份备份总流程 8046/8524ms（含 235 项完整身份读回 4338/4559ms），与近上限系列不混算。
- 未测：页面切换、长聊天、PDF 渲染、排程 UI 的 30 样本；没有整体 ANR/崩溃监测窗口。

## 9. 建议优先级

1. **先补内容，不先改代码**：按真实学习范围补 96 个已排基础单元和 6 个七天任务；同步清理/迁移 25 份不可达 `r6:` 卷；建立 missing>0 即失败的覆盖门禁，保留缺卷/错绑负例。
2. **发布安全**：换独立 release keystore、口令走环境变量/安全存储、删除明文；再谈 minify/依赖升级。
3. **恢复内存**：在低内存设备/近上限档案上重复 30 次恢复，记录逐样本异常；不降低容量正确性。历史 CE-H01 的 30 次失败若无原始异常，应明确声明不可恢复，不重造。
4. **UI 避让**：横屏/2× 字号/小屏把“本步小测”与筛选行移出固定底栏遮挡，或让底栏只在滚动到底时出现；加真实旋转与字体缩放截图门禁。
5. **测试工具**：去掉 AVD 名/日期硬编码；为 SAF 选择器提供版本无关定位；把写入 `requirements/evidence` 的测试输出改到 `build/`；为 `UiEntryNavigationDeviceTest` 提供自包含 baseline。
6. **内容效度**：检查答案位置分布，考虑对静态卷运行时打乱选项并保留原顺序映射；不要把答案位置当难度。
7. **补验**：真机/OEM、API36、自然通知、TalkBack、旧版升级、真实模型/OCR、长期学习收益。

## 10. 复算与证据

```powershell
python -X utf8 build/comprehensive-eval-20261104/tools/verify_junit.py
python -X utf8 build/comprehensive-eval-20261104/tools/verify_lint.py
python -X utf8 build/comprehensive-eval-20261104/tools/audit_content.py
python -X utf8 build/comprehensive-eval-20261104/tools/verify_backup_evidence.py
python -X utf8 requirements/comprehensive-eval-20261104/verify_report.py --self-test
python -X utf8 requirements/comprehensive-eval-20261104/verify_report.py
python tools/check_repository_hygiene.py
python tools/git_backup_check.py
```

- JUnit：115 个 XML，938 例；115 个编译顶层 `*Test.class` 与 XML 一一对应。
- lint：`app/build/reports/lint-results-debug.xml`，61 条；0 Error/Fatal。
- 内容：`content-audit.json`；原始题库为 `app/src/main/assets/horizon_task_quizzes.json`、`task_quizzes.json`。
- 备份：`backup-verification.json`；30/30、3/3 负包、235 身份、4 附件；自测 5/5。
- 设备：`device-suite-summary.json`；原始 `device/*.txt`、截图、`backup-b2/`。
- 临时脚本、原始日志、截图、APK 与设备 JSON 都在 `build/comprehensive-eval-20261104/`，不提交 Git；报告只提交自己的文档。

## 11. Git 与交付边界

- 本轮只新增 `requirements/comprehensive-eval-20261104/` 文档，不修改 App 源码、题库、旧断言、版本、`dist/`。
- 共享检出仍为 `task/ce-fix-20261103`；不切分支、不复制项目、不建 worktree。报告使用本轮独立 index 以共享 HEAD 为基线提交到 `task/comprehensive-eval-20261104`，提交后推送并核 SHA；精确提交以本线 `git log`/远端 ref 和 `handoff.md` 为准。
- 这是**已执行评测的报告备份**，不是 App 已测试候选，也不是正式发布；`dist/` 保持 2.0.33/76，未推 main、未建 Tag/Release。
- 工作区中他线 4 份 tracked 修改、验收测试和既有未跟踪资料未动、未提交。
