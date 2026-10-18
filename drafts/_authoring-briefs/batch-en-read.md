# 批次 EN-READ：english-134 短篇阅读与定位（4 个任务）

先读 `COMMON-RULES.md`，再读本文件。你只负责以下 4 个 taskId（信息以 task-index.json 为准）：

| taskId | 日期 | 分钟 | 短文主题 |
|---|---|---|---|
| r6:2026-10-19:english-134:理解 | 10-19 | 30 | 城市图书馆转型为共享学习空间（约 200 词） |
| r6:2026-10-20:english-134:理解 | 10-20 | 15 | 居家办公成为常态及其影响（约 130 词） |
| r6:2026-10-21:english-134:理解 | 10-21 | 15 | 高中推迟上学时间的实验（约 130 词） |
| r6:2026-10-22:english-134:理解 | 10-22 | 15 | 纸质阅读与屏幕阅读的比较（约 130 词） |

## 范围划界

当日任务材料「今天只读」为：张剑黄皮书·英语一历年真题解析 → 短篇阅读与定位，沿书签精读短文、做定位阅读题。**当日未提供真题册第一套第 1 篇原文**，按规范以明确标注的自编短文命题；不得冒充真题原文。

- **可测**：主旨概括、细节定位（回原文取证）、语境词义推测、指代、句子/段落功能、基于文本的合理推断。
- **不可测**：需要文章外常识才能作答的题；作者观点题在自编短文中只允许文本明确支持的；翻译题；写作题。
- coreGoals 四天统一：
  - G1 能概括短文主旨
  - G2 能按题干关键词回原文定位细节并取证
  - G3 能结合上下文推测词义
  - G4 能判断句子或段落的功能
  - G5 能基于文本作出合理推断

## 短文原文（已按主题与难度写好，逐字使用；不得改动事实、数值与人名）

### 短文 A（10-19 用，约 200 词，适合 30 分钟任务）

> Over the past decade, many city libraries have quietly changed their role. Once judged mainly by the size of their collections, they are increasingly valued as shared learning spaces. A 2023 survey of forty-two municipal libraries found that visits for quiet reading had fallen by nearly a third, while attendance at workshops, study groups and community talks had doubled.
>
> Librarians have responded by rearranging their buildings. Fixed shelves have given way to movable furniture, and rooms that once stored little-used books now host coding clubs for teenagers and conversation classes for new residents. In one branch in Leeds, the busiest hour of the week is now Tuesday evening, when a local history society meets in what used to be the newspaper archive.
>
> Not everyone welcomes the change. Some longtime readers complain that a library should be a place for silence, not for social events. City officials argue that the library's mission has never been the books themselves but the access to knowledge they provide. "A book on a shelf teaches no one," says Dana Whitfield, who directs the city's library system. "Our job is to bring it to life."

### 短文 B（10-20 用，约 130 词，适合 15 分钟任务）

> Three years after the pandemic forced millions indoors, working from home has settled into a habit rather than an emergency. In a recent study of twelve large employers, employees spent an average of 2.6 days a week at home, and one in four had moved house specifically to gain a shorter journey to the office.
>
> The effects reach beyond the living room. Traffic counts on Monday mornings in several cities have dropped by about fifteen percent, and transit agencies report that Friday ridership remains unusually low. Yet the picture is mixed: researchers note that the drivers still on the road at peak times are often those with no alternative, and their journeys have grown slower, not faster.
>
> Employers, meanwhile, are learning that flexibility has a price. Junior staff who come in twice a week report fewer informal conversations with senior colleagues — the kind of chance exchange that used to teach newcomers how work really gets done.

### 短文 C（10-21 用，约 130 词，适合 15 分钟任务）

> In 2019, the school district of Wenatchee, Washington, moved its start time from 7:30 to 8:30 for high school students. The change was not popular with parents who relied on an early drop-off before work. Two years later, the district published its results: attendance rose, disciplinary referrals fell by half, and the average grade of tenth graders climbed noticeably.
>
> The findings echo a growing body of research. Teenagers' body clocks shift during puberty, making it hard for them to fall asleep before eleven o'clock, yet they still need eight to ten hours of sleep. When schools begin before 8:00, many students are awake long before their brains are ready to learn.
>
> Some districts that tried later starts have rolled them back, citing the cost of rescheduling bus routes. Researchers counter that the schedule is itself a kind of instruction: it teaches students whether their wellbeing is taken seriously.

### 短文 D（10-22 用，约 130 词，适合 15 分钟任务）

> Ask students whether they understand a text better on paper or on a screen, and most will insist the screen is just as good. The research says otherwise. In experiments where readers were asked to summarize and reconstruct arguments, paper readers consistently outperformed screen readers — not because screens are harder to see, but because scrolling invites a quicker, shallower kind of reading.
>
> The difference seems to lie in how the two formats signal location. A printed page gives a stable map: you remember that a key definition sat in the upper left of page forty-two. A screen offers no such landmarks unless the reader makes an effort to create them, for example by taking notes with page numbers.
>
> None of this means screens are useless for reading. For short texts and quick lookups they are often more convenient. But when the goal is deep comprehension of a long, difficult argument, the printed page still holds an advantage.

## 题目要求与蓝图

- 题干用中文；需要引用原文时，在题干中给英文引文（可摘录句中关键词组）。选项用中文，四选项同类、长度接近。
- 每道题的 explanation 必须引用支撑答案的**原文英文句子**，并说明其余选项为何不对（与原文相反 / 原文未提及且推不出 / 张冠李戴）。
- 五题共用同一短文：每题 materials 形如 `{"sharedTextId": "r6-YYYY-MM-DD-english-134-text-1", "sharedText": "<该日短文全文>", "note": "自编短文，非黄皮书真题原文；本组题目为自编"}`。
- manifest.source.type="自编"，basis 写明「当日任务未提供真题册篇目原文，按规范以明确标注的自编短文命题，不冒充黄皮书真题」；missingInputs 记录「缺真题册第一套第 1 篇原文与个人词表」。
- book 字段四天一致：title=张剑黄皮书·英语一历年真题解析（2026年12月初试适用版），chapter=阅读理解·从真题册第一套的第 1 篇开始 → 短篇阅读与定位，section=自编短文（非真题原文），verified=false，pageNumbers=null，pageNote=未提供真题原文，按规范不编年份篇号。

### 10-19（30 分钟，短文 A，4 单选 + 1 多选，总用时 ≤6 分钟）

- q1 单选·主旨（G1）：主旨是：**许多城市图书馆正从按藏书量评价的机构转变为被重视为共享学习空间**。干扰项：图书馆应恢复安静阅读的主导地位（与原文官员立场相反）；图书馆的价值始终只在于藏书规模（与原文相反）；数字化将在十年内取代图书馆（原文未提及且推不出）。
- q2 单选·细节定位（G2）：2023 年调查显示：**安静阅读的访问量下降了近三分之一，而工作坊、学习小组和社区讲座的参与量翻倍**。干扰项：两项数据对调；图书馆总访问量下降近三分之一（原文只说 quiet reading 一类）；藏书量翻倍。
- q3 单选·词义（G3）：第二段中 "given way to" 的意思是：**被……取代**。干扰项：为……让出物理通道（仅字面义，不合语境）；修复；扩建。
- q4 单选·推断（G5）：由 Leeds 分馆的例子可以推断：**重新安排空间后，图书馆的高峰使用模式发生了明显变化**。干扰项：报纸档案已被销毁；历史学会是该馆唯一受益者；全市分馆最忙时段都是周二晚（过度推断）。
- q5 多选·段落功能（G4）：关于最后一段，正确的有：①该段呈现了针对转变的不同态度 ✓；②Whitfield 的引语用管理者立场支持「图书馆的价值在于让知识被使用」✓；③该段用调查数据证明反对者正确 ✗；④「Not everyone welcomes the change」提示本段将出现反对声音 ✓。答案 [0,1,3]。

### 10-20（15 分钟，短文 B，3 单选 + 1 单选 + 1 多选，总用时 ≤4.5 分钟）

- q1 单选·主旨（G1）：短文主旨：**居家办公已从应急做法变成习惯，其影响波及交通与人际交往等多个方面**。干扰项：疫情已彻底结束；居家办公没有任何代价；通勤时间缩短是唯一影响。
- q2 单选·细节定位（G2）：对十二家大型雇主的研究发现：**员工平均每周 2.6 天在家工作，四分之一的人为缩短通勤而搬过家**。干扰项：数据对调（2.6 与四分之一互换）；所有员工都搬过家；研究显示周五交通量上升（与原文相反）。
- q3 单选·推断（G5）：由第二段可以推断：**高峰时段仍在路上的多为没有其他出行选择的人，他们的行程反而更慢**。干扰项：周一早晨交通量上升约 15%；公交机构认为周五客流正常；所有人都因居家办公而通勤更快。
- q4 单选·指代（G2）：第二段末句 "their journeys have grown slower" 中 their 指代的是：**高峰时段仍在路上的司机们**。干扰项：transit agencies 的工作人员；十二家大雇主；搬过家的员工。
- q5 多选·细节/推断（G2/G5）：①短文提到居家办公已维持约三年 ✓；②新员工过去常通过与资深同事的偶然交流了解工作实际如何进行 ✓；③雇主认为灵活性完全没有代价 ✗；④一些城市的周一早晨交通量下降了约 15% ✓。答案 [0,1,3]。

### 10-21（15 分钟，短文 C，4 单选 + 1 多选，总用时 ≤4.5 分钟）

- q1 单选·细节定位（G2）：Wenatchee 学区推迟上学时间两年后公布的结果包括：**出勤率上升、纪律处分减少一半、十年级平均成绩明显提高**。干扰项：家长一致支持该改变（与原文相反）；成绩下降；学区取消了校车。
- q2 单选·词义（G3）：第三段中 "rolled them back" 的意思是：**撤销（已实施的改变）、恢复原状**。干扰项：扩大实施范围；重新评估；增加预算。
- q3 单选·推断（G5）：根据第二段的研究可以推断：**青春期的生理节律变化使青少年难以早睡，因此早上 8 点前上课时许多学生大脑尚未进入适合学习的状态**。干扰项：青少年只需要四小时睡眠；所有学区都已推迟上课时间；研究表明早起床能提高成绩。
- q4 单选·作者态度（G5）：作者对「推迟上学时间」的态度更接近：**支持**（引用研究结果并反驳成本论点）。干扰项：反对；中立无偏向；认为数据不足以下结论。
- q5 多选·段落功能（G4）：关于最后一句 "the schedule is itself a kind of instruction"，正确的有：①它强调上学时间安排本身向学生传递了学校是否重视其福祉的信号 ✓；②它是研究者对「成本论」的反驳 ✓；③它表示学校应该取消校车 ✗；④它把「时间表」比喻为一种教育方式 ✓。答案 [0,1,3]。

### 10-22（15 分钟，短文 D，4 单选 + 1 多选，总用时 ≤4.5 分钟）

- q1 单选·主旨（G1）：短文主旨：**实验表明在深度理解长篇高难度文本时，纸质阅读仍优于屏幕阅读**。干扰项：屏幕在一切场景下都更差（过度绝对）；学生认为纸质更好（与原文相反）；屏幕阅读无法阅读任何文本。
- q2 单选·细节定位（G2）：实验中纸质读者表现更好，原因是：**滚动浏览会诱发更快、更浅的阅读方式**。干扰项：屏幕字更小更难看清（与原文明确否定一致的反项）；纸质书更便宜；屏幕读者不识字。
- q3 单选·词义（G3）：第二段中 "landmarks" 指的是：**帮助读者回忆内容位置的参照点（如「第 42 页左上角」这类稳定线索）**。干扰项：印刷错误；书店招牌；屏幕亮度设置。
- q4 单选·段落功能（G4）：第三段（"None of this means screens are useless..."）的作用是：**限定前文结论的适用范围，避免绝对化**。干扰项：全盘否定前文研究；引入新的实验数据；呼吁禁用屏幕阅读。
- q5 多选·细节/推断（G2/G5）：①短文提到多数学生自以为屏幕阅读效果不差 ✓；②纸质页提供稳定「地图」，屏幕则缺少类似线索 ✓；③研究认为屏幕对短文本和快速查找往往更方便 ✓；④实验要求读者逐字背诵文本 ✗。答案 [0,1,2]。

## 额外要求

- 四天短文、题干、选项、解析措辞不得互相重复。
- 15 分钟日的题干与选项尽量短，解析一两句点明证据即可（但仍须含每个选项错因）。
- 每份 review.md 的融合说明中除「零融合」外，注明短文为自编、待真题原文提供后应据原文重命题并升 revision。
