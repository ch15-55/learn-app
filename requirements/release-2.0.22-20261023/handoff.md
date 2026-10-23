# 2.0.22 / 65 交接（独立复核 + 修正 + 正式发布轮，2026-10-23）

分支 `task/weekend-course-closure`。本轮承接周末课闭环轮（基线 `f9ddb5e`），
对**周末六门拓展课 37 个单元 / 185 题**做独立复核，查实后改回唯一真源，
重渲三件套、写回 Kotlin、重建资产，在同一 **2.0.22 / versionCode 65** 批次
重建候选并做同包验收，然后正式发布。

---

## 1. 一句话结论

上一轮的交接把「37 单元 / 185 题已齐」当成既成事实；**本轮逐题复核后查出 5 处答案键错误、
9 处 check 文本与答案不一致、2 处正文口径写错、1 处单选有两个都为真的选项**，
已全部改回唯一真源并重新出包；同包验收通过后 **2.0.22 / 65 已正式发布**。

**不采信原作者 review 的「通过」作为证据**：本轮所有结论都由自己写的脚本在磁盘现文上复算得出，
脚本与原始输出都在 `build/weekend-course-closure-20261023/review-r2/`。

---

## 2. 开工基线核对（实查，不是抄交接）

| 项 | 交接声明 | 本轮实查 | 结论 |
|---|---|---|---|
| 分支 / HEAD | `task/weekend-course-closure` / `f9ddb5e` | 一致 | ✅ |
| origin | `https://github.com/ch15-55/learn-app.git` | 一致 | ✅ |
| 旧候选 APK SHA-256 | `b254ae7b…d64b`，20,561,240 字节 | `b254ae7bd25e06ca9bc0cf886f3a1197f5834dafcb77716a55f5a78e0910d64b`，20,561,240 字节 | ✅ 实物在 |
| 旧候选装机 base.apk | 与候选逐字一致 | 同 SHA-256 | ✅ |
| 正式包 `dist/YanXu.apk` | 2.0.21/64，`649f7de9…` | `649f7de90c7e35abfc5de797bbefe68429e223c2d6d32cb33812b6a8df8c26e4` | ✅ 开工时未被改动 |
| `VERSIONING.md` 当前状态 | 写「尚未构建候选、尚未同包设备验收」 | 与实物矛盾（旧候选确已构建并验收过） | ❌ 见 §6 DOC-1 |
| 内容源 | 「6 份」 | 实际 **8 份**（mcu 课程拆成 mcu.json / mcu2.json / mcu3.json），渲染器按 `*.json` 全量合并 | ⚠️ 交接笔误，非缺陷 |

内容源 8 份开工 SHA-256：

```
agent.json     edb8e11447ea5379d107c387c8b4492ab95ae68420426ee194424d95a0ef96e8
compiler.json  271e961f2046aa55366aa24753147763ccc8e34728bf8fb5562b62213267eaec
database.json  7bdc1bade9d3a8dddf5264c3d5b64deb216b450ef3180dae982f60e4201707e0
freertos.json  a69f91e55240551945b539b696ca4970f8a279a91a7b295a0229bacfbb155185
mcu.json       ac88c7509510efdb4137b2d2b0f0e0f90c5e597535add0d40ee936f249ac4430
mcu2.json      fda5d6d1c441c07f303f2b69bb0d6278881edb8aa345e42cf53dffc881bf4428
mcu3.json      5f52c52153604d7cf1c97fcff38b59b5e975acafc407804d8715d8cb27b4879e
stm32.json     ac128f2443c3145bfa3b40fae7b7e019df8d38ba484dd89ac454b04f83608a11
```

---

## 3. 本轮查实并修正的问题（全部附本轮实算依据）

### 3.1 答案键错误 5 处 —— 直接影响判分

| 单元 / 题 | 原答案 | 改为 | 为什么原来错 |
|---|---|---|---|
| `weekend-freertos#4#0` q3 | `[1]` | **`[0]`** | 题目问「补齐优先级反转还缺哪个角色」。正文写的三角色是 **低优先级持锁 L + 高优先级等待 H + 中优先级抢占 M**，缺的是中优先级任务。解析的【正确】段写的也是选项[0]，【错项】段把[1]判为错；**答案键与正文、解析三者互相矛盾**。脚本 `check_expl_vs_answers.py` 直接抓出。 |
| `weekend-freertos#6#0` q2 | `[3]` | **`[0]`** | 考「单变量对照」。选项[0]（同工程先后跑深度 2 与深度 64、其它参数不动）才是对照实验；选项[3]（只跑深度 2）没有对照，支撑不了「深度增大后阻塞次数下降」这个比较性结论。check 原文「按单变量对照原则核对」与原答案自相矛盾。 |
| `weekend-freertos#6#0` q3 | `[1]` | **`[0]`** | 考因果链。正文给的链条是「消费者取走数据更快 → 队列空位更多 → 生产者更少被阻塞」，与选项[0]逐字对应；选项[1]「生产者速率自动变快」在系统里不成立。 |
| `weekend-mcu#0#0` q1 | `[0,2]` | **`[0,1,2]`** | 题面里 ② 是 `x \| 0x80`（**或**运算），它确实「把最高位置 1、其余位保持原样」。原解析却说「错在把与运算当成了或运算……0x80 与 x 相与」——把或运算读成了与运算，于是把一个真选项判成错项。 |
| `weekend-mcu#0#0` q3 | `[1,3]` | **`[0,1,3]`** | 选项[0]「x ^= 0x04 能完成翻转，因为 0x04 只有第 2 位为 1」结论与理由都成立：掩码里为 1 的位正是要翻转的位。原解析否掉它的理由（「把掩码换成 0xFF 就会把 8 位全翻转，所以『只有第 2 位为 1』并不是该操作成立的原因」）不成立。 |
| `weekend-mcu#5#0` q1 | `[0,3]` | **`[0,2,3]`** | 题干问 UART 一帧的「典型组成部分」。数据位每一帧都有（5–9 位、低位先发），选项[2]成立。原解析一边说「数据位与校验位属于可选配置」一边又把可选的校验位[3]收进答案，前后自相矛盾。 |

（`weekend-mcu#0#0` q3 的修正后长度比 1.6515 超了 1.6 闸门，把唯一的错项加长到 24 字后回到 **1.5139**。）

### 3.2 check 文本与 answers 不一致 9 处

`check` 是写进 `review.md` 的审校说明（「答案 [x]；…」），不一致时读者按 review 复算会得到不同结论。
脚本 `check_answers_consistency.py` 逐题比对，命中 9 处，全部对齐：

`freertos#3 q3`（声明 [0,3] → 实为 [0,1,3]）、`freertos#3 q4`（[3] → [1]）、
`freertos#4 q1`（[0,2] → [0,1,2]）、`mcu#1 q4`（[3] → [2]）、`mcu#2 q2`（[0,3] → [0,1,3]）、
`mcu#3 q2`（[2] → [0]）、`mcu#3 q3`（[1,3] → [0,2]）、`mcu#3 q5`（[0,3] → [0,2]）、
`mcu#5 q2`（[2] → [1]）。

其中 `mcu#3 q2/q3` 两处的 check 正文自己写的就是正确的那组推导（`复算 1 MHz、1000 步、初值 64536`），
只是下标抄错了——`mcu#1 q4` 也是同类。

### 3.3 正文口径 2 处

| 位置 | 原写法 | 问题 | 改成 |
|---|---|---|---|
| `weekend-mcu#0#0` 正文 | 「它不保证原子性，也不保证多条语句的执行顺序，只保证不被优化成常量」 | C 标准 §5.1.2.3 把对 volatile 对象的访问列为程序的可观察行为，规定它们**不会被省略，也不会与其它 volatile 访问相互重排**。原写法把「volatile 访问之间的顺序」也一并不保证，标准上是错的；顺带导致同单元 q5 的选项[2]被当成错项 | 写清：只约束编译器对这个对象的优化；同一 volatile 变量的各次访问按写在程序里的顺序发生；**不**保证原子性，也**不**保证它与其它变量之间的访问顺序 |
| `weekend-stm32#2#0` 正文 | 「一个周期包含预分频值加一乘以自动重装值加一这么多个计数」 | 与本单元自己的例子（1 MHz 下「一个周期是 1000 个计数即 1 ms」）矛盾，也与 `weekend-mcu#3#0` 的公式 T=(N−CNT)/f 矛盾。按字面算会得到 72 ms | 「一个周期要走自动重装值加一这么多个计数，所以周期等于自动重装值加一除以计数频率；换个角度看，同一个周期包含预分频值加一乘以自动重装值加一这么多个**输入时钟周期**」 |

`volatile` 的外部依据（可复查）：

- C17（ISO/IEC 9899:2018）§5.1.2.3 ¶2：对 volatile 对象的访问属于可观察行为，不会被省略，也不会与其它 volatile 访问重排。
  原文与章节引用见 <https://www.vlsimentor.com/c/what-volatile-actually-means>（该页逐字引用 C17 §5.1.2.3 ¶2）。
- SEI CERT **CON02-C. Do not use volatile as a synchronization primitive**
  <https://cmu-sei.github.io/secure-coding-standards/sei-cert-c-coding-standard/recommendations/concurrency-con/con02-c>
  ——volatile 不提供原子性、不能当同步原语。

### 3.4 单选唯一性 1 处

`weekend-database#2#0` q2 原为单选，选项[0]「它满足 1NF，因为 score、grade 这些列的取值都不可再分」
与选项[2]「它不满足 2NF……」**两句话都成立**（该表满足 1NF，但不满足 2NF）。
原解析把[0]判为错，理由是「只说对了最低一档」——可选项本身就是一道问「达到的范式」的题。
把[0]改成明确为假的说法（「它满足 2NF，因为……」），答案唯一指向[2]。

### 3.5 可验算性 1 处

`weekend-database#1#0` q3 选项[0] 原写「统计的是满足条件的 4 行」。这 4 行与 88/91/92/83 这组分数
**只在 `weekend-database#3#0` 才给出**，#0、#1 单元从未给出 11 行的 score 值，学员在本单元无从验算。
改成不依赖具体行数的口径（「统计的是满足 score > 80 的那些行」），并同步改解析。

### 3.6 题稿元数据 2 处

- `weekend-compiler#2#0` q1 的 check 原写「判出**只有 E** 左递归」。实算 `E → E + T` 与 `T → T * F` **都是**左递归，
  只有 `F → id | num` 不是。答案不受影响（选项[1]说的是 F，原答案仍正确），但审校说明本身错了。
- `weekend-mcu#1#0` q2 的 check 原写「按位算出新值 **0x31**」。实算
  `(0x30 & ~0x31) | 0x01 | (1 << 4) = 0x11`；0x31 的模式位是 `0b11`（=3），并不是题目要求的 01。

---

## 4. 复核方法与覆盖数（脚本可复算）

| 层 | 脚本（`build/weekend-course-closure-20261023/review-r2/`） | 已读 / 期望 | 结果 |
|---|---|---|---|
| 结构层 | `audit_structure.py` | 单元 **37/37**、题目 **185/185** | 结构问题 **0** |
| 答案键自洽 | `check_answers_consistency.py` | 题目 **185/185** | check 与 answers 不一致 **0** |
| 解析自洽 | `check_expl_vs_answers.py` | 题目 **185/185** | 解析自相矛盾 **0**；解析与答案键矛盾 **0** |
| 学科复算 | `recompute_all.py` | 复算项 **60** | 不一致 **0** |
| 数据库实跑 | `verify_database_sql.py` | 25 题 / 12 组断言 | 全部与题面声明一致 |
| 资产差异 | `verify_asset_diff.py` | 443 卷 / 2215 题 | 周末 11 题改动，**考研 0 改动** |

**学科层不是「跑脚本输出 PASS」**，每条结论都给出可检查的输入与推导：

- **数据库**：用 sqlite3 现场建表、插数据、执行题面每一条语句并打印实际输出。
  例：`UPDATE … WHERE city='北京'` 实测受影响 **2** 行；`COUNT(*) WHERE city='上海'` 实测 **4**；
  `COUNT(*) WHERE city IS NULL` 实测 **1**；`city<>'上海'` 实测 **1**（NULL 行确实没被选中）；
  四条 INSERT 逐条实跑，只有选项[3]落库成 `(7,'孙悦','杭州')`（选项[0]在 SQLite 下落库 `sid=NULL`，
  仍不满足「sid=7」）；`DELETE … WHERE sid=5` 实测影响 **2** 行、enroll 剩 **9** 行、student 仍 **6** 行；
  LEFT JOIN **12** 行 / INNER JOIN **11** 行；分课程人数 **3、4、2、2、0**，线性代数 `COUNT(e.sid)=0` 而 `COUNT(*)=1`。
- **编译原理**：写了 chart parse 判 `aabb ∈ L(G)`（并反证 `aabbb ∉ L(G)`）、
  逐步验证题面声称的**每一��**最左推导确实替换了最左非终结符、程序化划分基本块（首指令 4 个 → 4 块）、
  按活跃区间算冲突图（t1–t2 冲突、t1–t3 冲突、t2–t3 不冲突）、常量折叠 12/17/34。
- **STM32**：时钟树 64/32/64、计数频率 1 MHz、周期 1 ms、向量地址 0x40、占空比 25%、
  BRR 39.0625→39 与 +0.16% 误差、36 MHz 下 19 与 +2.8%、3% 口径下四个接收端配置的误差
  （+0.52% / +3.30% / −0.35% / −91.67%）、ADC 1.2 MS/s 与 0.806 mV、I²C 47 位 470 µs。
- **FreeRTOS**：按 tick 逐拍模拟队列水位（深度 4、生产 10 tick、消费 50 tick），
  比较「第一次装满」与「发送方第一次被顶住」两个时刻，说明题面口径。
- **AI Agent**：按「第 3 次出现」逐次计数，验证 `search(A)` 在第 1、3、4 步出现、
  第 4 步为第 3 次 → `stalled`，且 4 步 < 8 步上限、4 秒 < 60 秒总时限。
- **单片机**：位运算逐值展开、定时器初值 64536 / 63536 / 65336、波特率分频 8.68→9→111111（误差 3.55%）。

---

## 5. 工具正反自测

| 工具 | 正例 | 故意反例 | 结果 |
|---|---|---|---|
| `drafts/task-quizzes/_weekend_render.py --check` | 37 单元全 PASS | 12 条结构反例 | 反例未被拒绝数 **0**；三件套不同步数 **0** |
| `drafts/task-quizzes/_weekend_apply_kotlin.py --self-test` | 1 条 | 5 条（篡改正文 / 未知课程 / 收尾括号缩进被吃 / sections 语句头被改坏 / Section 收尾缩进被吃） | 自测未通过项 **0** |
| `drafts/task-quizzes/_weekend_emit_kotlin.py --check` | 内容源 37 单元 | — | 不一致项 **0** |
| `tools/rebuild_assets.py --self-test` | 1 条 | 4 条（周末卷多一份 / 考研题少一道 / r6 少一份 / 总量对不上） | 反例未被拒绝数 **0** |
| `build/.../review-r2/apply_content_fixes*.py` | 40 + 4 处替换全部命中 | 把 old 改成不存在的文本 | 两次都**中止退出（exit 2）**，不静默跳过 |

本轮新增的写入脚本（`apply_content_fixes.py`、`apply_content_fixes_round2.py`）用**锚定式原文替换**，
不做 JSON 往返序列化 —— 源文件用了一种把短数组内联的自定义排版，往返一次会把
`goals`/`coverage` 这些数组重新展开，产生大片无关差异。实际 diff 只有 **38 增 / 44 删**，分布在 7 个文件。

---

## 6. 文档口径纠正

| 编号 | 位置 | 原写法 | 纠正 |
|---|---|---|---|
| DOC-1 | `VERSIONING.md`「当前状态」 | 写「**尚未**构建候选、**尚未**同包设备验收」 | 旧候选确实已构建并在模拟器上验收过（SHA `b254ae7b…`）。本轮发布后改为 2.0.22/65 的真实记录 |
| DOC-2 | `requirements/weekend-course-closure-20261023/debt.md` §2.4 | 写「可串行化下丢失更新得 **115**……题面已写成『才可能得到』」 | 当前 `weekend-database#4#0` 正文与 q5 的口径是 **105**（A 写 110、B 写 105，后提交者覆盖先提交者），题面**没有**「才可能得到」措辞，也没有 115。本轮按现文纠正 |

---

## 7. 修正回到唯一真源，再验证全部产物

修正全部落在唯一真源 `drafts/task-quizzes/_weekend_content/*.json`，没有单独改 App 正文或已生成题卷；
改完按现有工具重新生成三件套、写回 Kotlin、重建资产：

| 步骤 | 命令 | 结果 |
|---|---|---|
| 渲染三件套 | `python drafts/task-quizzes/_weekend_render.py --write` | 37 单元全 PASS；故意反例未被拒绝数 **0**；三件套不同步数 **0** |
| 写回 Kotlin | `python drafts/task-quizzes/_weekend_apply_kotlin.py` | 写入 37 个单元（备份在 `build/…/WeekendCourses.kt.bak`） |
| 双向校验 | `python drafts/task-quizzes/_weekend_emit_kotlin.py --check` | 内容源单元数=37，不一致项 **0** |
| 重建资产 | `python tools/rebuild_assets.py --write --yes` | `horizon_task_quizzes.json` **443 卷 / 2215 题**；h6 **418 卷 / 2090 题**，r6 **25 卷 / 125 题**；`task_quizzes.json` 150 节点 / 1500 题 |

**资产差异必须落到具体题**（`review-r2/verify_asset_diff.py`，对比 HEAD 版与工作区版）：

- 题数 **2215 → 2215**、卷数 **443 → 443**，无新增、无删除；
- 改动 **11 题，全部在周末卷内**：`h6-weekend-mcu-0-q1/q3/q5`、`mcu-4-q1`、`mcu-5-q1`、
  `freertos-3-q5`、`freertos-4-q3`、`freertos-6-q2/q3`、`database-1-q3`、`database-2-q2`；
- **考研卷 0 改动**（h6 418 卷 = 考研 381 + 周末 37），r6 25 卷 0 改动；
- 37 份周末卷每份**恰好 5 题**。

> `check` 文本的修正不进资产（资产只取题干/选项/答案/解析），所以资产差异是 11 题而不是更多。

---

## 8. 同包验收（本轮实跑）

### 8.1 候选包身份

| 项 | 值 |
|---|---|
| 版本 | 2.0.22 / versionCode 65 |
| SHA-256 | `6ac124ecc1a915a000ea356c97a72016ce33f2f4c9f9b9e2beeeb39ea2d04d28` |
| 字节数 | 20,562,084 |
| 包名 | `cn.yanxu.study`（minSdk 26 / targetSdk 36） |
| 签名证书摘要 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（**与 2.0.21 同一把**，v1 false / v2 true / v3 true） |
| 来源提交 | `c01bd39c0332ba1a4d8450d136c40755c4fa2609` |
| release 输入指纹 | `7b95de14694fa93e5c7bcfa9e2b09f8556f9fb3b37632a59a0b334590e90a51a`（214 个文件） |
| unit 输入指纹 | `0a27854c2687a93cd0b6e6d38176a94579ef7cf28503b1ca80ad98713a31b046`（97 个文件） |
| device 输入指纹 | `4c92aea5af8429d045f3ef8930289939e42fe7e1dd8fedc8347e2515c8470122`（92 个文件） |
| 构建 | JDK 17.0.20.101-hotspot；`gradlew :app:assembleRelease :app:assembleReleaseAndroidTest -Pyanxu.buildRoot=build/weekend-course-closure-20261023 -PyanxuTestBuildType=release` |

`release_input_hash.py --verify-commit c01bd39` → **checked 214 / mismatchCount 0**，
构建时产品文件相对提交**无未提交改动**（`dirtyProductCount = 0`）。

### 8.2 候选包换了字节，旧证据一律不移用

内容源修正改变了资产（卷的 `objective` 字段取自 `revisionNote`），release 输入随之改变，
所以**上一轮那个候选 `b254ae7b…` 与本轮中途那个 `7ba9c122…` 的包身份和设备证据都没有沿用**。
本轮重新出包、重新跑完整设备验收。

### 8.3 JVM 与 lint（按原始输出重算）

- `gradlew :app:testDebugUnitTest`：**96 个测试类 / 728 例 / 失败 0 / 错误 0 / 跳过 0**
  （按 JUnit XML 逐份重算；首轮 Gradle 报 UP-TO-DATE 时发现 XML 时间早于资产改动，
  用 `--rerun` 强制真跑了一遍，XML 时间戳晚于资产改动后才采信）。
- `gradlew :app:lintDebug`：**0 error、49 warning、2 hint**。

### 8.4 设备验收（Android 13 / API 33 / `emulator-5782`，AVD `yanxu-center-final-20261022`）

流程照抄既定做法（`build/weekend-course-closure-20261023/run-device-acceptance-final.ps1`）：

1. 装**已发布的 2.0.21 正式包**（SHA `649f7de9…`）与它的测试包，跑 `Upgrade220SeedTest` 播种夹具；
2. 启动 2.0.21 让它自己写记录，`force-stop`；
3. **`adb install -r`（不带 `-d`）覆盖升级**到本轮候选包；
4. 核对装机 `base.apk` 摘要与 `firstInstallTime`；
5. 启动候选包（迁移在 `initialize()` 里跑），装候选测试包；
6. 跑 `Upgrade221VerifyTest` 与全部设备套件。

**结果：19 份套件、50 例，失败 0。**（套件数与用例数都从每份 instrumentation 原始输出里的
`OK (N tests)` 逐份读出来重算，不是抄上一轮的数。）

| 核对项 | 结果 |
|---|---|
| 装机 base.apk 摘要 | `6ac124ec…d04d28`，**与候选包逐字一致** |
| `firstInstallTime` | 升级前后都是 `2026-10-22 10:37:54` → **没有 uninstall、没有 pm clear** |
| 升级读回 `Upgrade221VerifyTest` | 绿：升级前的已完成任务与完成态、成绩 88、书签、草稿、五题绑定、照片可解码、PDF 1 页全部读回；周末六门课父节点补齐且**没动**既有记录 |

套件清单（逐份原始输出在 `dist/validation/2.0.22/`）：

```
WeekendCourseQuizClosureDeviceTest(5)  WeekendEnvironmentDeviceTest(4)
WeekendCoursesDeviceTest(4)           WeekendCoursesUiDeviceTest(1)
WeekendUpgradeDeviceTest(2)            DailyUseCompletionDeviceTest(4)
DailyUseRestoreRotationDeviceTest(1)  DailyUseTimerServiceDeviceTest(3)
DailyUseRestoreZipDeviceTest(4)        BookEntryDeviceTest(2)
NavigationTest(1)                     RestoreFailureUiDeviceTest(2)
QuizRetryClosureTest(9)               QuizRetryUiDeviceTest@full/@seed/@read(1+1+1)
TaskQuizDeviceTest(1)                 ExamFocusDeviceTest(3)
Upgrade221VerifyTest(1)
```

---

## 9. 发布身份与 Git

### 9.1 正式包

`dist/YanXu.apk` 与别名 `dist/YanXu-debug.apk` **同字节**，
SHA-256 `6ac124ecc1a915a000ea356c97a72016ce33f2f4c9f9b9e2beeeb39ea2d04d28`，20,562,084 字节；
`dist/manifest.json` 已更新为 2.0.22 / 65，来源提交 `c01bd39`，三组输入指纹与上表一致，
`previousRelease` 记的是 2.0.21 / 64 的真实 SHA `649f7de9…`；
`dist/validation/2.0.22/` 存了包身份、签名、输入指纹、96 份 JUnit XML 与 19 份设备原始输出。

`VERSIONING.md` 与 `README.md` 已改成 2.0.22 / 65 的真实状态；
2.0.19 的详情按「只保留最近三版」移入 `requirements/history/version-history-2.0.19.md`，
2.0.18 及更早仍在原处；`requirements/release-2.0.21-20261023/` 的历史记录未改写。

### 9.2 Git

分支 `task/weekend-course-closure`（中心合并线之外的普通任务分支，**没有**推 main）。

| 提交 | 内容 |
|---|---|
| `339b492` | 独立复核后修正答案键与两处正文口径，重渲三件套并重建资产 |
| `c01bd39` | 改正与现文对不上的审校元数据（9 处 `reviewResult` + 14 处 `revisionNote`），**这一版就是出包的来源提交** |
| `6742f88` | release(2.0.22)：发行清单、VERSIONING/README、逐单元复核表、交接与欠账、收口工具、发行证据 |

推送结果：`git push origin task/weekend-course-closure` → `f9ddb5e..6742f88` 成功；
随后本文件自身的补记再推一次（只动 `requirements/`，**release 输入指纹不变**，
出包来源提交仍是 `c01bd39`）。

**分支头以 `git ls-remote origin refs/heads/task/weekend-course-closure` 为准**，
每次推送后都用 `git rev-parse HEAD` 与它逐字比对，一致才算 GitHub 备份完成。
本文件这一句是在最后一次提交里补进去的，所以它本身不写死分支头的 SHA（否则会自我指涉）。

提交前每批都跑了 `git diff --cached --check`、`python tools/check_repository_hygiene.py`
（`filesRead 6 / filesExpected 6 / missing 0 / errors []`）与
`python tools/git_backup_check.py`（`STAGED_CHECK files=132 bytes=250393 problems=0`）。

> `git diff --cached --check` 的行尾空白告警**只**出现在 `dist/validation/2.0.22/` 的生成证据里
> （instrumentation 原始输出、JUnit XML、`aapt2 dump badging` 输出），按原样保留不改动 ——
> 与 2.0.21 已入库证据的既有形态一致；自己写的文档与脚本已逐个清干净。

**没有动别人的东西**：工作区里 `requirements/ai-ui-comfort/`、`requirements/comprehensive-review-20261022/`、
`requirements/project-audit-20261023/`、`requirements/prompt-review-release-2.0.22-20261023/`
这些**其他线的未跟踪文件全程未改、未删、未提交**；没有 reset/clean/强推；没有建副本或 worktree；
构建输出只在仓库内的 `build/weekend-course-closure-20261023/`。

---

## 10. 未验 / 未做（不写「全部通过」）

真机、Android 16、TalkBack、实际学习速度、连续七天观察**未验**；
真实模型**没有调用**（没有生成请求，账单未读取，费用未知，不写 0 元）；
真实板卡实验**没有做**（13 个单元只写理论与桌面推演，算式是 Python 复算，不是硬件测得）；
没有购买开发板、教材或服务。逐条见 `debt.md`。

「全部通过」只覆盖本轮实跑的范围：37 单元 / 185 题的逐题复算、96 类 728 例 JVM 用例、
19 份设备套件 50 例、lint、以及升级读回。
