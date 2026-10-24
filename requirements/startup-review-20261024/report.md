# 研序启动性能核验报告（2026-10-24）

本轮只做核验与报告：**产品源码一行未改、未升版、未发包、未动发行文件**。
被测对象是**正式包 2.0.24 / versionCode 67**（`dist/YanXu.apk`），不是 2.0.25 候选。

---

## 0. 结论（一句话）

「页面已经出现，但提交类按钮长期不可点」**不是主线程卡顿、也不是首帧渲染慢**，
而是**启动那一次全局工作本身要几分钟**，而它整段被一个全局 `busy` 标志包住；
界面上所有「提交/保存」按钮的 `enabled` 都带 `!busy`，所以按钮一直点不动。

更精确地说，耗时集中在一个地方：**计划台账表 `StudyPlanVersion` 被反复整表读回**。

- 这张表按设计**装着整个计划的全部状态**：合成档案下 **2117 行 / 2,942,438 字节**文本，
  其中 297 行是**完整五题卷 JSON**（1,694,562 字节）、1 行 `replan-undo` 是 **949,581 字节**。
- `Repository.snapshot()` 每次都把它 `SELECT *` 一遍（`data/StudyDatabase.kt:27`）；
- `Repository.putRecord()` 为了判重，**每写一行之前都把这张表整表读一遍**（`data/TaskPolicy.kt:63-66`）；
- `StudySnapshot.record<T>()` 是**线性扫描**（`data/TaskPolicy.kt:62`），而绑定五题卷时**每个任务要查 2~3 次**
  （`data/TaskQuizzes.kt:561/597/611`），计划里有 **965 个任务**。

于是启动链的工作量随**计划任务数**近似平方增长：一次启动要做上千次整表读，
每次整表读都要把 2.94 MB 文本逐行搬进 JVM。设备上抓到的热线程栈和累计 CPU 时间都指认到同一处（见 §3）。

**第二层问题（更隐蔽）**：回前台（`ui/Root.kt:76` 的 `ON_START`）和每 30 秒轮询
（`ui/StudyViewModel.kt:85`）会**再做一遍同样的 rollover+plan**（`ui/StudyViewModel.kt:292-310`），
而这一遍**不置 `busy`**：界面看起来一切正常、按钮也 enabled，
但用户的写操作排在同一把操作锁后面 —— 就是「按钮能点、按下去没反应」。

---

## 1. 包与设备身份（本轮硬约束，不混用两个版本）

| 角色 | 文件 | SHA-256 | 说明 |
|---|---|---|---|
| **被测应用** | `dist/YanXu.apk` | `4615871e3cff494d35bdfeb88d4ab6777f09aa909c2472b503f1e29f05b3b12d` | 2.0.24 / code 67，`VERSIONING.md` 记载的正式包；20,603,954 字节 |
| 装机核对 | 设备端 `pm path` 取出的 `base.apk` | 同上（逐字节一致） | 见 `build/startup-review-20261024/` 内安装核对输出 |
| 测量夹具 | `build/startup-review-20261024/slot-release/app/outputs/apk/androidTest/release/app-release-androidTest.apk` | `68f332bb64af1f8c2612f39ff1c80885e3c101c0a8aecb0efa15b8e42b78bc53` | 只含测量代码；签名证书 `aeed2376…` 与正式包一致 |
| **未参与测量** | 2.0.25 候选 `app-release.apk` | `b3a2ca13ae8ddf5eebcc743173d86e7fbf2e6c6624bc804198db199ddedd5255` | 未安装、未运行 |

- 源码引用口径：2.0.24 的来源提交 `45fbc32` 与本轮尖端 `48b440e` 的**启动链相关 9 个文件逐字相同**
  （`build/startup-review-20261024/source-identity-2.0.24-vs-head.txt`：IDENTICAL ×9）。
  差异只在 `ui/Components.kt`、`ui/TaskScreen.kt`、`ui/TodayScreen.kt` 三个界面文件，与启动链无关。
- 设备：本轮**独占** AVD `yanxu-startup-review-20261024`（Android 13 / API 33 / google_apis x86_64，
  4 核、1536M、headless SwiftShader），串口 `emulator-5588`。
  `emulator-5782`（其他线的 `yanxu-center-final-20261022`）全程未安装、未清库、未复用。

---

## 2. 实测数据

### 2.1 三个时间点的口径（本轮明确定义，不混用）

| 时间点 | 判定方式 | 意义 |
|---|---|---|
| **首屏出现** | 界面语义树里「居中转圈」消失（`Root.kt:129` 的 `snapshot==null` 占位） | 真的有内容了，用户开始看到界面 |
| **真正可操作** | 界面语义树里**所有进度条消失**（`Root.kt:164` 的 `busy` 进度条） | `busy=false`，`提交/保存` 按钮的 `enabled=!busy` 才恢复 |
| **后台排程结束** | `busy` 消失之后，数据库最后一次写入（`yanxu.db` mtime 变化） | 排程/快照彻底落定，界面不再被后台刷新顶掉 |

采样方式：每 ~0.4~0.6 s 一次 `uiautomator dump`（adb 单次往返），每条采样带**主机毫秒时间戳**、
进度条几何位置、提交按钮 `enabled`、数据库 mtime/大小。原始 CSV：`build/startup-review-20261024/blackbox-*.csv`。

### 2.2 结果

**平台侧首帧（`am start -W` 的 `TotalTime`，设备自测：进程创建 → 首帧画出）**

| 场景 | 样本数 | min | p50 | p95 | max |
|---|---|---|---|---|---|
| 再次启动（warm，进程新建） | 6 | 682 ms | 968 ms | 1520 ms | 1584 ms |
| 回前台（foreground，进程存活） | 3 | 151 ms | 197 ms | N/M(n=3) | 212 ms |
| 首装（fresh，空库） | 1 | 0 ms（进程未重建，TotalTime 不可用；UI 采样显示 2.7 s 内已可操作） | — | — | — |

**用户可感知的时间（黑盒采样，每 ~0.4~0.6 s 一次 `uiautomator dump`）**

| 场景 | 轮次文件 | 采样数 | 首屏出现 ms | 真正可操作 ms（busy 落回 false） | 后台排程结束 ms（最后一次库写入） |
|---|---|---|---|---|---|
| 再次启动 | `blackbox-warm-20261024-202125.csv`（紧接全程重排后） | 179 | 未出现（>420 s） | **>420,000（删失）** | 381,836 |
| 再次启动 | `blackbox-warm-20261024-204109.csv` | 100 | 190,845 | **190,845** | 177,690 |
| 再次启动 | `blackbox-warm-20261024-204505.csv` | 29 | 34,501 | **34,501** | 本轮无写入 |
| 再次启动 | `blackbox-warm-20261024-204625.csv` | 45 | 69,996 | **69,996** | 93,530 |
| 再次启动 | `blackbox-warm-20261024-204821.csv` | 161 | 未出现（>420 s） | **>420,000（删失）** | 409,500 |
| 再次启动 | `blackbox-warm-20261024-205526.csv` | 179 | 未出现（>420 s） | **>420,000（删失）** | 378,225 |
| 回前台 | `blackbox-foreground-20261024-210231.csv` | 79 | 立即（进程存活，界面不重建） | **立即（全局 busy 条 0/79 采样）** | 135,660 |
| 回前台 | `blackbox-foreground-20261024-210537.csv` | 79 | 立即 | **立即（0/79）** | 126,922 |
| 回前台 | `blackbox-foreground-20261024-210843.csv` | 51 | 立即 | **立即（0/51）** | 65,255 |
| 首装（空库对照） | `blackbox-fresh-20261024-212204.csv` | 70 | 立即 | **立即（全局 busy 条 0/70 采样）** | 本轮无写入 |

**统计（再次启动，n=6）**

- 真正可操作：**完整样本 3/6，删失 3/6**（删失值 >420 s）。
- 完整样本 min **34,501 ms** / p50 **69,996 ms** / max **190,845 ms**；
  **p95 = N/M（完整样本 < 5，且 3/6 被删失，按 `AGENT_EXECUTION.md` 不硬凑）**。
- 另有一次首轮的事后观测：应用进程 12:16:42 启动，12:30:09 才采样到 0 条进度条 ⇒ **该轮 busy 约 524 s（8.7 分钟）**。
- 回前台的「后台排程结束」：**65,255 / 126,922 / 135,660 ms**（p50 126,922 ms），
  即**回前台后后台排程还要跑 1~2 分钟**；期间全局 busy **一次都没出现**（214/214 采样 `busy_topbar=0`）。

**这组数字要连起来读**

| | 再次启动 |
|---|---|
| 首帧画出来 | **0.68 ~ 1.58 s** |
| 界面出现真实内容 | 34.5 s ~ >420 s |
| 「提交测验」按钮恢复可点 | **34.5 s ~ >420 s（中位约 70 s，慢轮 >7 分钟）** |

⇒ **首帧很快（<2 s），可操作很慢（分钟级）**。这两者之间差的就是 `busy`，
而 `busy` 覆盖的是「排程 + 台账读写」这段后台工作（§3）。

**波动从哪来（实测，不是猜）**

- 快轮（34.5 s）的采样里**库没有任何写入**；慢轮的库写入一直持续到 130~410 s。
- 慢的那几轮，热线程栈正好停在
  `bindScheduledQuizzes → noteQuizMiss → putRecord → dao.versions()`（§3.2）。
- 即：**启动要写多少行台账，决定这一轮要付多少「整表读」的代价**。
  台账越大、缺口卷越多，代价越高（首轮紧接全程重排后最慢）。
- 首装（空库、0 个任务）对照：全局 busy **一次都没出现**，界面立即可操作 ——
  证明代价来自**计划规模**，不是来自渲染、不是来自首装迁移。

### 2.3 上一轮那个「约 20 秒」为什么不能直接对比

`requirements/foundation-next20-20261023/handoff.md:125` 记的 `STARTUP_IDLE_MS=20027`，
测法在 `app/src/androidTest/java/cn/yanxu/study/Next20FoundationQuizUiDeviceTest.kt`：

- 第 132 行 `awaitAppIdle(180000)` 是在**第 126 行 `openTask()` 之后**才开始的；
- 而 `openTask()`（第 97-102 行）要等任务页上的「知识点小测 · 5 题」出现，**最多等 60 s**；
- 所以那 20,027 ms 是**首屏已经出现之后剩余的尾巴**，不是从拉起到可点击的整段；
- 本轮测的是**整段**（拉起 → busy 落回 false），两者不是同一个量。

同一台机器、同一份代码下，本轮测的是**整段**（拉起 → busy 落回 false）：
完整样本 p50 **69,996 ms**、最大 **190,845 ms**、另有 3 轮 **>420 s**（首轮事后观测到约 **524 s**）。
与那 20 s 不是一个量级，而且上一轮那 20 s **测的不是同一段**。

---

## 3. 真实原因：调用链与耗时来源

### 3.1 启动链（`app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt:100-129`）

```
openLibrary()                                        StudyViewModel.kt:100
└─ actions.withLock { busy=true … }                   StudyViewModel.kt:102-103   ← 全局锁 + 全局 busy
   └─ withContext(Dispatchers.IO) {                   StudyViewModel.kt:110
      ├─ repo.initialize()                            Repository.kt:29    (2 次 snapshot + 9+ 次 dao.versions() + 解析 542 KB curriculum.json)
      ├─ TaskRolloverWorker.enabled/schedule          TaskRolloverWorker.kt:40-48
      ├─ TaskRolloverWorker.reconcile                 TaskRolloverWorker.kt:36-39 → TaskRollover.kt:92-131
      │    └─ rollOverdue → snapshot() → 可能触发 planFoundation()（全程重排）
      ├─ settings.data.first()                        StudyViewModel.kt:115
      ├─ val s = repo.snapshot()                      StudyViewModel.kt:119   (全量快照 #1)
      ├─ if(onboarded) repo.plan(...)                 StudyViewModel.kt:120 → Repository.kt:218-231
      │    └─ snapshot() ×2 + migrateLegacyQuizBindings(kept) + bindScheduledQuizzes(965 个未完成任务)
      │       Repository.kt:221/224/225/227 · TaskQuizzes.kt:553-605
      └─ repo.snapshot()                              StudyViewModel.kt:121   (全量快照 #2)
   └─ state.value = snapshot; busy=false              StudyViewModel.kt:123/126
```

### 3.2 耗时落点（设备实测，不是推断）

| 证据 | 位置 | 内容 |
|---|---|---|
| 热线程栈 | `build/startup-review-20261024/diag-20261024-201605/threads-*.txt`、`trace-live.txt`、`trace-queue.txt` | 业务线程停在 `StudyDao_Impl.versions$lambda` → `SupportSQLiteStatement.getText` → `CursorWindow.getString` → `SQLiteConnection.executeForCursorWindow`，即**整表扫描 `StudyPlanVersion` 并逐行搬字符串** |
| 累计 CPU | 同上 `schedstat` | 单个 `arch_disk_io_*` 线程：启动期 ≈ **96.9 s**；回前台后台排程期 ≈ **257.8 s**（`utm` 197.78 s + `stm` 59.99 s） |
| 台账规模 | 设备端 `sqlite3` 查询 | `StudyPlanVersion` **2117 行 / 2,942,438 字节**；`task-quiz:*` **297 行 / 1,694,562 字节**；`replan-undo` **1 行 / 949,581 字节**；`quiz-miss:*` **771 行**；`task-identity:*` **1017 行** |
| 计划规模 | 同上 | `LearningTask` **965 行**、`TaskAssignment` **965 行** |
| GC | `threads-*.txt` 头部 | `MarkingPhase Sum 12.546 s`、`SweepLargeObjects Sum 11.991 s`（288 次 GC）——大量短命字符串对象的代价 |

**放大链路（三处叠加）**：

1. `Repository.putRecord()`（`data/TaskPolicy.kt:63-66`）
   → 每次写一行前 `dao.versions()` **整表读**（`data/StudyDatabase.kt:27`，`SELECT *` 无投影）→ 启动期约 **1000+ 次写**（965 个任务的 `task-identity` / `task-quiz` / `quiz-miss`）
   ⇒ 约 1000 × 2.94 MB ≈ **2.9 GB** 的字符串搬运，只为了判断「这行是不是已经存在」。
2. `StudySnapshot.record<T>()`（`data/TaskPolicy.kt:62`）**线性扫描** `versions`；
   `bindScheduledQuizzes` 每个任务查 `task-quiz:`（`:561`）、`quiz-draft:`（`:597`），
   `migrateLegacyQuizBindings` 再查一次（`:611`）⇒ 965 × ~3 × 2117 ≈ **610 万次**字符串比较 + 上千次 Gson 解析。
3. `Repository.snapshot()`（`data/Repository.kt:133-135`）= **17 张表各 `SELECT *`**（含 `versions`），
   启动链显式调 2 次，`plan()` 内部再 2 次，`bindScheduledQuizzes`/`migrateLegacyQuizBindings` 各 1 次，
   `putRecord` 判重再各 1 次 ⇒ 单次启动 **十余次** 全量快照。

⇒ 结论：**这不是「排程算法慢」，是「台账表被当成了状态容器，每次读写都整表搬运」。**
计划越大越糟：965 个任务 → 分钟级；任务少时（首装没排课）就看不出问题（见 §2.2 的首装对照）。

### 3.3 为什么「首屏先出现、按钮却点不动」

- `state.value` 有 6 个写入点（`StudyViewModel.kt:84/123/148/155/169/235/304`）。
- 启动链跑到一半时，`init` 里那条 `db.invalidationTracker…debounce(200).collect{ state.value = snapshot() }`
  （`StudyViewModel.kt:84`）会因为**链中的某次写库**而先发布一份快照 → **界面提前出现**；
  但 `busy` 仍为 true（`StudyViewModel.kt:103`），于是所有 `enabled=!busy` 的按钮依旧不可点。
- 按钮上的闸门位置（全仓只有两处读 `vm.busy`）：
  - `app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt:345` → `提交测验`
  - `app/src/main/java/cn/yanxu/study/ui/Onboarding.kt:95` → `建立我的学习计划`
  - 其余写操作（`vm.act` / `vm.actResult` / `saveQuizDraft` / `flushText`）**不看 `busy`**，
    但都要 `actions.withLock` → **排在启动链后面，表现为「按了没反应」**。

---

## 4. 等待期间的行为核验

### 4.1 计时：等待期间**不继续**（实测）

- 计时服务本身活着：`dumpsys activity services cn.yanxu.study` → `StudyTimerService`
  `isForeground=true` / `startRequested=true`（`build/startup-review-20261024/` 内取证记录）。
- 但它的心跳 `study-timer.xml` 的 `lastBeat` **不是每秒推进**：
  实测采样 `3340474 → 3398599 → 3400623 → 3400623 → 3400623 → 3448868 → 3459008`，
  两次推进之间**卡住 40~48 秒**（`behavior-final-*.txt`）。
- 原因在代码里对得上：`StudyTimerService.launchTicker()`（`ui/StudyTimerService.kt:102-112`）是
  `while(isActive){flush();delay(1000)}`，而 `flush()`（`:113-151`）在写学习时长切片时
  要 `repo.db.withTransaction{...}`（`:138`）。**Room 的写事务是串行的**，
  App 那条几分钟的长写事务占着写锁，计时器的写就排在后面 → 整个 ticker 循环被堵住。
- 后果有两条，都实测到：
  ① 等待期间**计时不按秒走**（`lastBeat` 停滞）；
  ② 等待期间的**学习时长切片没落库**（`LearningSession` 行数在 7 分钟等待前后都是 **3**，
  `behavior-final-*.txt` 与设备端 `sqlite3` 均可复核）。
- 另外：冷启动会杀掉计时服务，重启后按 `StudyTimerService.kt:119-129` 的
  `discard-reboot` / `discard-gap` 策略**清空本次会话**（实测 prefs 的 `task`/`elapsed` 在重启后被清），
  所以**跨越启动的那段学习时长是丢的**。

### 4.2 草稿：等待期间**存不进去**（实测，决定性）

- 探针：在任务页的小测面板里点「部分借助提示」（`ui/TaskQuizPanel.kt` 的独立程度选择），
  它会走 `vm.saveQuizDraft(...)`（`ui/StudyViewModel.kt:279-288`，`actions.withLock`），
  落库目标是 `StudyPlanVersion` 的 `quiz-draft:<taskId>`。
- 实测：点击时刻 **21:13:52**，之后 **420 秒（7 分钟）内 `quiz-draft` 行始终为空**
  （`behavior-final-*.txt`：`草稿落库耗时ms=-1`，`草稿行=` 空）。
- 即：**用户选好的答案，在这段时间里既没进库、也没进界面反馈**。
  这与上一轮记录的现象一致（`requirements/foundation-next20-20261023/handoff.md:122`
  「草稿里的 `independence` 是空的（草稿落库排在同一把操作锁后面）」）——本轮把它量化到了「7 分钟仍未落库」。
- 代码事实：`saveQuizDraft` 与启动链共用同一把 `actions` 锁（`ui/StudyViewModel.kt:81/102/279`），
  排队顺序就是「后台排程 → 用户草稿」。

### 4.3 重复点击：**带 busy 闸门的按钮不排队（被吞掉），不带闸门的排队串行执行**

- `提交测验`（`ui/TaskQuizPanel.kt:345`）与 `建立我的学习计划`（`ui/Onboarding.kt:95`）
  的 `enabled` 里都带 `!busy` —— busy 期间点击**被 Compose 直接吞掉，不会排队、也不会重复执行**
  （全仓只有这两处读 `vm.busy`，其余地方只读进度条）。
  本轮实测：回前台的 214 个采样里全局 busy 条 **0 次**出现，说明**回前台时按钮一直是可点的**。
- 不带 busy 闸门的写操作（`vm.act` / `vm.actResult` / `flushText` / `saveQuizDraft`，
  见 `ui/StudyViewModel.kt:150/165/263/279`）**每次点击都会新建一个协程去 `actions.withLock`**：
  ⇒ 连点 N 次 = **N 个动作排队串行执行**，等锁释放后逐个跑；每次执行完还要再算一次全量快照
  （`ui/StudyViewModel.kt:155`）。
- 实测到的后果就是 §4.2：**按下去没反应，但请求已经在队列里**（7 分钟未落库），
  用户看到的就是「按钮能点、点了没动静」。

### 4.4 旧计算覆盖后续操作：**代码级确认存在，本轮未在设备复现**

- 写 `state.value` 的点：`ui/StudyViewModel.kt:84`（invalidation 收集器）、`:123`（启动链末尾）、
  `:148`（`publishState`）、`:155`（`act`）、`:169`（`actResult`）、`:235`、`:304`。
- **全仓没有任何「快照新旧比较」**：收集器算出的快照可能比用户操作后的状态更早开始、更晚赋值，
  于是**旧快照会覆盖新状态**（界面回到重排前的任务列表）。
- 赋值都回到主线程（`ui/StudyViewModel.kt:148` 用 `Main.immediate`，2026-10-24 已修过跨线程写缺陷），
  所以这不是可见性问题，而是**缺少快照新旧判定**。
- 本轮**没有**在设备上构造出可稳定复现的覆盖现象，因此**只登记为代码级判定，不当作已复现的缺陷**。
- 反向覆盖同理：启动链末尾那次 `state.value=snapshot`（`:123`）会把用户在等待期间写入的数据盖回去。

---

## 5. 最小修复位置（按性价比排序，均不改资产、不改排程结果）

> 说明：本轮**没有实施**任何一项（按任务要求只读、只报告）。下面给到函数与行号，可直接开工。

### 方案 A（首选，收益最大、语义零变化）：台账表按 id 查，别整表读

| 改点 | 现状 | 改成 | 风险 |
|---|---|---|---|
| `data/StudyDatabase.kt:27` | `@Query("SELECT * FROM StudyPlanVersion ORDER BY createdAt DESC") fun versions()` | 增加 `versionById(id)`（只取这一行）与 `versionIds()`（只取 id + description 长度，或按需投影） | 依赖 `versions` 全表顺序的调用点要一并核对：`data/TaskPolicy.kt:16` 的 `RolloverRecord.all`、`data/TaskRollover.kt` 的回执口径 |
| `data/TaskPolicy.kt:63-66` `putRecord` | `dao.versions().none{it.id==id && it.description==text}` | 改成 `dao.versionById(id)` 再比 description（主键即 id，`StudyDatabase.kt` 里是 `@Upsert`，语义等价） | 要保留「id 与 description 都相同才跳过写」的比较语义 |
| `data/TaskPolicy.kt:62` `record<T>` | `versions.firstOrNull{it.id==id}` 线性扫描 | 在 `StudySnapshot` 里建一次 `versions.associateBy{it.id}` 索引（或在 `record` 内部缓存索引），查找 O(1) | `record<T>` 是 inline reified 通用入口，改动面比表面大；但这是**纯读**改动，不影响落库内容 |

预期效果：把「每写一次整表读 2.94 MB」降成「每写一次读一行」，启动链的平方项消失。

### 方案 B：把「首屏」与「排程」解耦，缩短用户可感知等待

- `ui/StudyViewModel.kt:100-129`：拿到第一次快照就**先发布**（`state.value`），把重排放到后面；
  `busy` 只包住真正写库的那几段。
- 风险：界面会先显示「重排前的任务列表」再跳到重排后（列表跳动）；
  且必须在写侧保证「排程未完成前不接受写入」，否则提交会与 `planFoundation` 的删/建任务并发
  （`data/Repository.kt:329-354` 会 `dao.deleteTask` 再 `dao.putTasks`）。
- 因此方案 B 必须配套「写操作 await 排程完成」的可等待句柄，语义从「按钮不可点」变成「点击后排队等待」。

### 方案 C：消除 rollover+plan 的重复执行

- 事实：启动链做一遍（`StudyViewModel.kt:114/120`），`reconcileSchedule()`（`:292-310`）又做一遍，
  而后者由**每 30 秒轮询**（`:85`）与**每次回前台**（`ui/Root.kt:76`）各触发一次。
- 改点：在 `data/TaskRollover.kt:127-129` 附近加「今天已重排过」的幂等标记
  （`versions` 辅助表，键形如 `rollover-done:<date>`，`data/TaskPolicy.kt:63` 的 `putRecord` 已是幂等写法），
  与既有回执口径（`TaskRollover.kt:97` 的 `task-rollover:<date>` / `task-notice:<date>`）对齐。
- 风险：`overdue/expired` 的判定（`TaskRollover.kt:100-113`）依赖当天真实状态，
  标记过粗会把「07:00 后第一次触发才重排」变成「整天不重排」。

### 方案 D：把排程工作移出主线程/关键路径的可见等待（纯并行化，不改语义）

- 资产解析（`horizon_task_quizzes.json` **4.9 MB**，`Repository.kt:25` 的 lazy）
  与 `curriculum.json`（542.7 KB，`Repository.kt:23`）目前首次触发都发生在启动链内。
  可在 `ui/StudyViewModel.kt:83` 的 `init` 里于 **IO 线程**预热这两个 lazy，与数据库读并行。
- 风险：总 CPU 不变，只是把耗时挪出等待窗口；**必须**在 IO 线程触碰 lazy，误落主线程会直接卡 UI。

### 明确不建议的做法

- ❌ 延长超时 / 放宽断言 / 推进时钟：只会把「慢」藏起来。
- ❌ 用空壳首页制造「更快」的首屏：问题在后台工作量，不在首屏渲染。
- ❌ 把 `busy` 单纯改成 `startupBusy` 就放开提交按钮：会让提交与重排并发（见方案 B 的风险）。

---

## 6. 本轮未验项（不当作结论）

- **真机**（非模拟器）未测：本轮全部数据来自 API 33 模拟器，绝对秒数含模拟器开销；
  但**热点函数与平方级结构**由代码 + 线程栈共同指认，与真机差异只影响系数。
- **Android 16 / 大字号 / 横屏**未重复跑（按任务要求）。
- 2.0.25 候选包未参与任何测量。
- **「旧计算覆盖后续操作」**只有代码级判定，未在设备上复现（见 §4）。
- 设备级五题小测的**提交**动作本身没能在界面上点完（控件在折叠面板里、滚动定位不稳），
  提交路径改用同一把锁上的**草稿保存**做等价探针（见 §4）。
- 本轮**没有**修改产品代码，因此**没有**验证任何修复方案的收益数字。

---

## 7. 复算入口

- 原始采样：`build/startup-review-20261024/blackbox-*.csv`（每条带主机毫秒时间戳）
- 复算脚本：`build/startup-review-20261024/summarize.py`（读 CSV → 三个时间点 + p50/p95）
- 设备端台账规模查询：本报告 §3.2 的 `sqlite3` 语句可直接对同一台设备复算
- 线程栈：`build/startup-review-20261024/diag-*/threads-*.txt`、`trace-live.txt`、`trace-queue.txt`
- 包身份：`build/startup-review-20261024/` 内安装核对输出 + `dist/manifest.json`
