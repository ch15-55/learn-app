> 1.7.0逐条处理结果见[合并修复记录](requirements/remediation-1.7.0.md)。下文保留原审查，其中“选A等于未作答”为位掩码误读，部分缺陷属于1.5.0历史基线。

# 给「研序」找茬：一个 408 考生用了半天之后的吐槽清单

> **对象**：`cn.yanxu.study`（研序 / YanXu）v1.5.0，versionCode 7，targetSdk 36
>
> **记录时间**：2026-10-17
>
> **我的位置**：大三，2027 年 12 月 25 日初试，目标数学一 135 / 408 130 / 英语一 75 / 政治 70
>
> **方法**：读源码（`app/src/main/java`，约 70 个 Kotlin 文件）、跑数据（`app/src/main/assets` 全部 JSON）、看截图、核对 APK 哈希，顺手翻完了 `dist/validation` 里的测试与审查记录

先说结论：

**这是一个极其自律、极其诚实、极其精致的 App，但它管的是"每天打开它的人"，不是"要考上的人"。它优化的是打开率，不是得分率。**

下面是我找到的 23 个槽点，按"计划 → 内容 → 情绪 → 信任 → 它到底在优化什么"排。

**目录**

- [第一幕：它给我排的计划](#第一幕它给我排的计划)（1–8）
- [第二幕：它给我的内容](#第二幕它给我的内容)（9–17）
- [第三幕：它怎么对我说话](#第三幕它怎么对我说话)（18–20）
- [第四幕：信任与交付](#第四幕信任与交付)（21–23）
- [它到底在优化什么](#它到底在优化什么)
- [说句公道话](#说句公道话)
- [如果只改三件事](#如果只改三件事)
- [附：证据索引](#附证据索引)

---

## 第一幕：它给我排的计划

![25 分钟、434 天、0%](dist/screenshots/schedule-overview.png)

### 1. 一个考研 App，起的步是 25 分钟

引导第三步写着"起步每天总分钟（25–60）"，默认值写死在代码里：

```kotlin
var minutes by rememberSaveable { mutableStateOf("25") }
```

（[Onboarding.kt:24](app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L24)，校验在 [:72](app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L72)）

我 10 月装机，距初试 434 天，它给我今天的任务是 25 分钟。

### 2. 要 78 天才能涨到 180 分钟

```kotlin
data class StudyProgram(
  val enabled:Boolean=true,
  val startDate:String,
  val initialMinutes:Int=25,
  val dailyStep:Int=2,
  val ceilingMinutes:Int=180
)
return minOf(ceilingMinutes, initialMinutes + dailyStep*(earned+forecast))
```

（[StudyProgram.kt:8-20](app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt#L8-L20)）

25 + 2×78 = 181。也就是说，**连续 78 天一天不落地"稳定完成"，才能到 180 分钟**。等我养成习惯，离考试只剩 356 天。

而且想加量得自己去找"暂停小步模式"那个开关——一个考研 App 最核心的参数，藏在"我的"里，按钮还叫"暂停"。

### 3. 一天只准学一个科目

```kotlin
for ((node,kind) in candidates) {
    if (left < 15) break
    var minutes = minOf(if (left in 61..74) left-15 else 60, left, slot.duration)
```

（[GentlePlanner.kt:33-37](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L33-L37)）

预算 25 分钟 → 第一个科目一口气吃掉 25 分钟 → `left=0` → 循环 `break`。**当天就一节课。**

一直要等预算涨过 60 分钟，才会出现第二个科目。前 18 天，我每天只碰一个学科。

### 4. 一周的课表长这样

优先级数组是写死的：

```kotlin
val priorities = if (day < semesterEnd)
    listOf("math","co","math","net","english-reading","cpp","english-vocabulary")
else listOf("math","co","linear","net","english-reading","ds","probability","os","cpp","english-vocabulary")
val order = (0 until priorities.size).map { priorities[(serial+it) % priorities.size] }.distinct()
```

（[GentlePlanner.kt:21-22](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L21-L22)）

`serial` 是开学第几天，每天整体轮转一格；因为一天只排一科，所以**轮到谁就只学谁**。按默认 25 分钟算，一周是：

| 科目 | 天数 | 每周总时长 |
|---|---|---|
| 数学 | 2 天 | 50 分钟 |
| 计组 | 1 天 | 25 分钟 |
| 计网 | 1 天 | 25 分钟 |
| 英语阅读 | 1 天 | 25 分钟 |
| 英语词汇 | 1 天 | 25 分钟 |
| C++ | 1 天 | 25 分钟 |
| 政治 | 0 天 | 0 分钟（`politicsStart=2027-07-01` 前不排） |

**数学每周 50 分钟，408 每周 50 分钟。** 这不是 11408 的复习计划，这是"每天学一点别太累"的打卡清单。

### 5. 它说"数学优先白天"，但默认模式里根本没这套

README 写着"高数优先白天，计组/计网/C++优先下午，英语优先晚上"，`DailyPlanner` 里确实有锚点：

```kotlin
private val anchors = mapOf("math" to listOf(540,840,1140), "cpp" to listOf(840,1140,540), ...)
```

（[DailyPlanner.kt:11-12](app/src/main/java/cn/yanxu/study/engine/DailyPlanner.kt#L11-L12)）

但默认走的是 `GentlePlanner`——它不看锚点，只看谁排在 `order` 第一位，第一位拿当天最早的时段（[GentlePlanner.kt:36](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L36)）。

考研数学 8:30 开考，考的是你 8:30 的大脑。这个 App 可能让你晚上 8 点做极限，也可能今天压根不做数学。

### 6. 你卡住的地方，它让你一直卡在那儿

```kotlin
val target = eligible.firstOrNull{ it.id !in completed } ?: eligible.firstOrNull()
```

（[GentlePlanner.kt:29](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L29)）

永远是"第一个还没做完的节点"。没有间隔重复、没有交错练习、没有"这节太难先跳过"。我要是卡在数列极限三天，它就让我做三天数列极限，第四天继续。

### 7. 欠 60 分钟，它能两天不给我安排任何事

我装的 1.5.0 上，审查报告 F06 的复现结果是：60 分钟积压遇到 25 分钟额度，连续两天排出 0 项，即使我整天有空。报告给的原因：顺延要求整块放得下、不拆，而普通排程又把积压分钟先扣光（[student-usability-audit.md](requirements/student-usability-audit.md)，探针 A03）。

不是猜的，是探针跑出来的：`dist/validation/audit-2026-10-17/` 里留着记录。

一个"帮我安排时间"的 App，因为我欠了 60 分钟，选择两天什么都不排。这逻辑很像我自己：作业堆多了，先躺两天。

### 8. 点"复习"，它说"已安排"，然后什么也没发生

F05：按钮文案是"今日复习已安排"（[ReviewScreen.kt:105](app/src/main/java/cn/yanxu/study/ui/ReviewScreen.kt#L105)），但在 1.5.0 上点完并不生成复习任务——审查用探针 A11 复现了"cs-126 到期且前置可用，仍无复习任务，也没有该知识点任务"。

"间隔复习"这四个字，在我这台机器上是装饰品。

---

## 第二幕：它给我的内容

### 9. 150 个知识点，没有一个被核过

`curriculum.json` 里 150 个节点，`verified` 全是 `false`（我数过，150/150）。资源描述清一色是：

> 张宇考研数学：高等数学 · 一元函数微分学（**按所购分册目录定位，版本与题号可自行补充**）
> 王道考研《计算机网络》：对应知识点章节（**按所购版本目录定位，不指定页码**）

翻译成人话：它不知道我手上是哪一版，也不知道第几页。我要拿着它去翻一本 500 页的王道，它只能告诉我"第三章"。

唯一有精确页码的，是计网那 354 道例题——因为那份 PDF 有页码（而且，见第 21 条，App 里其实打不开）。

### 10. 150 个知识点的"易错点"，是同一句话复制 150 遍

我对 `pitfalls` 字段做了去重：

```
distinct pitfalls: 2
  136 x 先写适用条件与边界；不能用看懂答案代替独立完成。
   14 x 先写适用条件与边界；不能用看懂答案代替独立完成。代码先独立编写，再运行边界测试；能解释复杂度。
```

一个知识点的"易错点"，跟这个知识点本身没有关系。这不是内容，是占位符。

### 11. 政治：7 个知识点覆盖 100 分

马原、政经、毛中特、习思想、史纲、思修、形策——**7 个节点**。

资源字段写的是"用户选定的当年合法教材；时政与政策必须按当年大纲更新"。行吧，至少它知道时政会过期。

### 12. 英语 84 天，就背一个单词节点

```kotlin
"english-vocabulary" -> it.id == "english-129"
```

（[GentlePlanner.kt:27](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L27)）

硬编码。整个 5500 词的词汇量，压在**一个**叫"词汇摸底与词根"的知识点上；阅读是 4 个固定节点（134–137）。英语一共 15 个节点：词汇 1、语法 4、阅读 4、完形/新题型/翻译各 1、作文 2、真题 1。

### 13. 1500 道题，其实就是 5 句话

`tools/generate_quizzes.py` 的输入是每个知识点 5 对句子（正确 `~~` 错误），输出 10 道题：

- 3 道单选（q1–q3）+ 2 道多选（q4–q5），正确项和"错句"互相搭配；
- 5 道"找错"题（r1–r5），题干是"复核「某某」笔记：有人写下『……』，应怎样纠正？"

也就是说，**一个知识点的十道题，翻来覆去就是那 5 句话的排列组合**。做第二遍的时候，我复习的不是知识，是选项顺序。

更绝的是解析：

```
A：错误，应为：|x−2|<3的解集是(−1,5)
```

（[generate_quizzes.py:42](tools/generate_quizzes.py#L42)）

它把下一轮的正确答案直接印在解析里。这不叫纠错题，这叫抄答案。

### 14. 750 道题共用 5 个题干

> 下列四项中，哪一项成立？——150 次
> 选出与本知识点相符的说法。——150 次
> 下面哪项结论正确？——150 次
> 下列哪些说法正确？——150 次
> 综合检查：选出所有正确的说法。——150 次

（[generate_quizzes.py:39](tools/generate_quizzes.py#L39)）

另外 750 道是独立场景题干，加起来正好 1500。

### 15. 真正要算的题，只有 4 个知识点有

`AppliedQuiz` 里写死了四个节点：`math-008`（数列极限）、`cs-097`（CPI/主频）、`cs-118`（发送/传播时延）、`cpp-067`（cin/cout）。其余 **146 个知识点全是"认句子"**（[AppliedQuiz.kt:10-36](app/src/main/java/cn/yanxu/study/engine/AppliedQuiz.kt#L10-L36)）。

数学一考不了导数，408 考不了子网划分，英语考不了阅读——它们只能让我判断"哪句话是课本原话"。

### 16. 这份题库 JSON，自带答案位置

我统计了 750 道找错题的正确答案下标：

```
r1 {(0,): 150}
r2 {(0,): 150}
r3 {(0,): 150}
r4 {(0, 2): 150}
r5 {(1, 3): 150}
```

**r1/r2/r3 恒为 A，r4 恒为 A+C，r5 恒为 B+D，一次不差。**

App 显示前会再洗一次牌（[TaskQuizzes.kt:38-41](app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt#L38-L41)），所以界面上没暴露。但这份 JSON 是要发给别人用的——谁拿到它，谁就拿到一份带答案的题库。

### 17. 我全选 A，App 认为我一个字没写

```kotlin
data class QuizDraft(val selections:List<Int> = List(5){0}, ...)
fun StudySnapshot.hasWork(t:LearningTask)=... || record<QuizDraft>("quiz-draft:${t.id}")?.selections?.any{it!=0}==true
```

（[TaskPolicy.kt:12](app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt#L12)、[:26](app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt#L26)）

**这一条错了（2026-10-17 更正）。** `selections` 是位掩码：选 A 存 `1`，未答才存 `0`。所以"全选 A"不会被当成没做——`any{it != 0}` 判的是"有没有勾过任何一项"。

我原先把 `List(5){0}` 误读成了"选项下标数组"，只看了默认值、没看写入路径。原文留在这里，当作读代码读漏的记录。

---

## 第三幕：它怎么对我说话

### 18. 00:05，通知栏准时开骂

标题是「**研序 · 昨天的任务，今天亲自签收**」，正文抽一句 100 条狠话里的：

> 手机都快被你盘出包浆了，书还是出厂状态。

后面跟一句"3 项任务将按今日额度分批续学"（[TaskRolloverWorker.kt:51-53](app/src/main/java/cn/yanxu/study/ui/TaskRolloverWorker.kt#L51-L53)）。

狠话写得其实不错："你这不是没时间，是把时间全拿去给'等会儿'做投资了。"但一个要我自己去"我的 → 狠话督学"里打开的骂人功能，本质上是个玩具。

### 19. 它骂得不准

F08 已复现：认真做完、独立完成、只对了 40 分，次日仍被算作欠任务，一样挨骂。它分不清"没学"和"学了但没学会"——而这恰恰是考研前期最常见、最需要被安慰的状态。

### 20. 满屏 0 的时候，标题是"看见真正的进步。"

0 分钟、0/4、0/150、"最高 1 分钟"（[polish-review.png](dist/screenshots/polish-review.png)）。

我不怪它显示 0，我怪它在这种时候还要念一句"把时间、练习与理解，慢慢积累成进步"。这种文案在 0 数据面前，比狠话更伤人。

---

## 第四幕：信任与交付

### 21. "可离线打开 PDF"，其实没内置

界面上写着"PDF第 127–129 页 · 已内置，可离线阅读"（[LocalMaterialPanel.kt:43](app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt#L43)）。

assets 里没有 PDF，`pdfFile` 只是一个字符串字段，全文没有任何 Intent 打开它。内置的是抽出来的文字。我想看原页上的图、原题的排版，还是得自己去找 PDF。

### 22. 手机管控：把我锁进另一个坑

"手机管控 · 专注一小时"要开无障碍服务（能读所有窗口），退出要三轮弹窗各等 3 秒。README 自己写得很清楚："OPPO 后台、分屏/画中画及 Android 16 需真机另测""不能作为不可绕过的系统锁机"。

更关键的是白名单：放行 QQ/微信，但"**QQ/微信内部功能不限制**"。我可以在微信视频号里刷满一小时，它全程认为我在专注。一个防沉迷功能，只防住了图标，没防住内容。

### 23. 我甚至不敢重装它

debug 签名（只有 v2）、`debuggable=true`、卸载清空私有数据、备份只有"我的 → ZIP 导出"。

哪天我换手机、换电脑重新构建、或者签名变了，就只能卸载重装——三个月的照片、计时、笔记、错题，一起没。**这是一个只敢装一次的 App。**

顺便，`dist/YanXu-debug.apk.sha256` 和 `manifest.json` 还停在 1.2.0（`2cae9c95…`，19,537,755 字节），我实际装的 APK 是 1.5.0（`2df6f18d…`，19,618,035 字节）。README 让我校验，校验不过。源码里 `versionName` 又已经是 `1.6.0`（versionCode 8）。

---

## 它到底在优化什么

把上面这些连起来，这个 App 有一套很完整的价值观：

- 每天一个科目，25 分钟，五步走；
- 一个知识点，十道认句子的题；
- 做完练习要留照片，或者写一句"无照片说明"；
- 没来就骂你，来了就夸你；
- 一周涨 2 分钟，78 天涨到 180。

这套东西对"坚持"极其友好，对"上岸"几乎没有帮助。

434 天后，它会诚实地告诉我"知识点掌握 0/150"——而它自己早就警告过我：这 150 个知识点的 `verified` 全是 `false`。

---

## 说句公道话

我不是来砸场子的。这 App 有几件事做得比市面上大多数产品好：

1. **它不骗人。** 50 项问题的审查报告是它自己写的，P1 一条条列出来，还写明"探针通过 ≠ 质量通过"。这份诚实比很多商业 App 强。
2. **它真离线。** Manifest 里没有 `INTERNET` 权限，只有 `ACCESS_NETWORK_STATE`。想偷传也传不出去。
3. **界面真好。** Material 3、深浅色、中文排版、信息层级，比很多大厂 App 干净。
4. **数据能带走。** ZIP 备份带 SHA-256、恢复前先预览、导入前先 diff、还能撤销。这套东西比"每日 25 分钟"有价值得多。

---

## 如果只改三件事

1. **把"起步 25–60 分钟"改成"你每天能拿出多少分钟"**，允许 120/180/240，别把考研当习惯养成。
2. **数学每天必排，其他轮转。** 现在这版一周只给数学 50 分钟，等于没排。
3. **把 150 个知识点的 `verified` 变成真的 true。** 哪怕只核 20 个，也比 150 个 `false` 有用——一个考生不需要 150 个知识点，他需要知道第 3 章第 2 节在哪一页。

---

## 附：证据索引

| 结论 | 位置 |
|---|---|
| 默认 25 分钟 | [Onboarding.kt:24](app/src/main/java/cn/yanxu/study/ui/Onboarding.kt#L24) |
| 78 天到 180 分钟 | [StudyProgram.kt:8-20](app/src/main/java/cn/yanxu/study/engine/StudyProgram.kt#L8-L20) |
| 一天只排一科 | [GentlePlanner.kt:33-37](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L33-L37) |
| 学科按天轮转 | [GentlePlanner.kt:21-22](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L21-L22) |
| 永远推第一个未完成节点 | [GentlePlanner.kt:29](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L29) |
| 英语词汇写死一个节点 | [GentlePlanner.kt:27](app/src/main/java/cn/yanxu/study/engine/GentlePlanner.kt#L27) |
| 150 个节点 `verified:false` | `app/src/main/assets/curriculum.json` |
| 易错点只有 2 种文本 | 同上（`pitfalls` 去重统计） |
| 题库由 5 对句子生成 | [generate_quizzes.py:31-60](tools/generate_quizzes.py#L31-L60) |
| 找错题答案位置固定 | `app/src/main/assets/task_quizzes.json`（r1–r5 下标统计） |
| 参数化题只有 4 个知识点 | [AppliedQuiz.kt:10-36](app/src/main/java/cn/yanxu/study/engine/AppliedQuiz.kt#L10-L36) |
| ~~选项 0 当"未作答"~~（本人误读，已更正为位掩码） | [TaskPolicy.kt:12](app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt#L12)、[:26](app/src/main/java/cn/yanxu/study/data/TaskPolicy.kt#L26) |
| 00:05 的狠话通知 | [TaskRolloverWorker.kt:51-53](app/src/main/java/cn/yanxu/study/ui/TaskRolloverWorker.kt#L51-L53) |
| PDF 未内置 | [LocalMaterialPanel.kt:43](app/src/main/java/cn/yanxu/study/ui/LocalMaterialPanel.kt#L43) + `assets/` 无 PDF |
| dist 校验文件过期 | `dist/manifest.json`、`dist/YanXu-debug.apk.sha256` |
| 50 项审查 / 20 项复现 | [requirements/student-usability-audit.md](requirements/student-usability-audit.md) |

---

*本文是对私有自用 App 的体验审查，写给作者本人看。所有结论都能在仓库里复现；如果哪条错了，那一定是我读代码读漏了，欢迎拍砖。*
