# 批次 EN-VOCAB：english-129 词汇摸底与词根（2 个任务）

先读 `COMMON-RULES.md`，再读本文件。你只负责以下 2 个 taskId（信息以 task-index.json 为准）：

| taskId | 日期 | 分钟 | 侧重 |
|---|---|---|---|
| r6:2026-10-23:english-129:理解 | 10-23 | 15 | 6 词样本：语境义、词性、un- 词根、主动回忆步骤 |
| r6:2026-10-24:english-129:理解 | 10-24 | 45 | 12 词样本：语境义、词性、re-/mis- 词根、主动回忆步骤 |

## 范围划界

当日任务材料「今天只读/只做」为：从当前精读文章找若干个未掌握的词，核对语境义；遮住释义回忆刚选的词，只标记没记住的词，不另背一整单元。节点范围：主动回忆、词性和语境义。

- **可测**：单词在给定语境中的词义、句中词性判断、常见词缀含义（un- 否定、re- 再/重新、mis- 错/坏）、主动回忆方法的步骤与要点、从文章中摘词积累的正确做法。
- **不可测**：离开语境背孤立释义的题；要求拼写整词的题（本节点不考拼写）；词源学细节；「哪些词出现在某份词表里」式考法（规范明确禁止作为主要检测）。
- coreGoals 两天统一：
  - G1 能在语境中判断单词的词义
  - G2 能判断单词在句中的词性
  - G3 能识别常见词根词缀的含义（un- 否定、re- 再/重新、mis- 错/坏）
  - G4 能描述主动回忆的正确步骤（遮住释义先自测，再核对并标记）
  - G5 能从阅读文章中摘录生词并连同语境一起积累

**当日任务未提供真题册文章原文与个人词表**：按规范以明确标注的自编词表命题，词表放入 materials.sharedText；不得冒充用户当日读过的文章。manifest.source.type="自编"，basis 说明「未提供真题文章与个人词表，以自编语境句样本替代」；missingInputs 记录缺「当日精读文章原文、个人词表」。

## 自编词表原文（逐字使用，不得改动句子）

### 词表 A（10-23 用，6 词，每个词配一个语境句）

> 1. reliable — The old printer is still reliable: it has never failed during an important deadline.
> 2. records — She records the temperature every morning and writes it in a notebook.
> 3. current — The current issue of the magazine discusses changes in city transport.
> 4. unhappy — The unhappy customer asked to speak with the manager.
> 5. present — We present our findings to the committee on Friday.
> 6. approach — As winter approaches, the farmers begin to prepare their greenhouses.

### 词表 B（10-24 用，12 词，每个词配一个语境句）

> 1. reduce — The city plans to reduce traffic in the centre by charging a small fee.
> 2. rebuild — After the fire, the town decided to rebuild the old library first.
> 3. unpredictable — The weather here is unpredictable: sunshine and storms in one hour.
> 4. mislead — The graph was drawn to mislead readers about the real cost.
> 5. forecast — Nobody can forecast the result of the experiment with confidence.
> 6. abstract — The lecture was too abstract for students who had never studied philosophy.
> 7. contract — The two companies signed a three-year contract last week.
> 8. subject — Maths was her favourite subject at school, but she now works in design.
> 9. object — A strange object was found on the beach after the storm.
> 10. content — She is content with the current design and wants no further changes.
> 11. frequent — Frequent breaks help workers stay focused during long tasks.
> 12. significant — The new policy produced a significant drop in traffic accidents.

## 题目要求与蓝图

- 题干用中文，引用词表时给英文语境句（题干内摘录或引导查看 materials 均可，但引用必须完整到能独立判断）。选项中文，四选项同类、长度接近。
- 每题的 explanation 必须引用词表中的原句作为证据，并说明其余选项为何不对（词义不合语境 / 词性判断错误 / 词缀含义错误 / 步骤顺序错误）。
- 五题共用同一词表：每题 materials 形如 `{"sharedTextId": "r6-YYYY-MM-DD-english-129-text-1", "sharedText": "<该日词表全文>", "note": "自编语境句词表，非用户当日真题文章与个人词表；本组题目为自编"}`。
- book 字段两天一致：title=张剑黄皮书·英语一历年真题解析（2026年12月初试适用版），chapter=阅读理解 → 词汇摸底与词根，section=自编词表（示例，非真题文章），verified=false，pageNumbers=null，pageNote=未提供真题文章与个人词表，按规范不编造。
- 题干不得问「以下哪个词在词表中出现」（规范禁止以词表成员关系作为主要检测）。

### 10-23（15 分钟，词表 A，3 单选 + 1 单选 + 1 多选，总用时 ≤4.5 分钟）

- q1 单选·语境义（G1）：reliable 在 "The old printer is still reliable: it has never failed during an important deadline." 中的意思是：**可靠的**。干扰项：可记录的；当前的；容易操作的。
- q2 单选·词性（G2）：records 在 "She records the temperature every morning and writes it in a notebook." 中的词性是：**动词（第三人称单数）**。干扰项：名词复数；形容词；副词。
- q3 单选·词根（G3）：unhappy 中的 un- 表示：**否定，即「不」**（节点易错点：不是「再次」）。干扰项：再次；向下；超过。
- q4 单选·方法（G4）：任务要求的「遮住释义回忆刚选的词，只标记没记住的词」对应的学习方法是：**主动回忆**（先自测再核对）。干扰项：反复朗读直到记住；单纯重读词表；把释义抄写多遍。
- q5 多选·综合（G1/G4/G5）：从精读文章中摘词并核对语境义的正确做法有：①摘录时连同原句一起记，保留语境 ✓；②先遮住释义自测回忆，再核对释义 ✓；③把单词从句子中抠出来，只背孤立释义 ✗；④标记没记住的词，下次优先复习 ✓。答案 [0,1,3]。

### 10-24（45 分钟，词表 B，3 单选 + 1 单选 + 1 多选，总用时 ≤6 分钟）

- q1 单选·语境义（G1）：contract 在 "The two companies signed a three-year contract last week." 中的意思是：**合同**。干扰项：收缩；联系；对照。
- q2 单选·词性（G2）：content 在 "She is content with the current design and wants no further changes." 中的词性是：**形容词（意为「满足的」）**。干扰项：名词（内容）；动词；副词。
- q3 单选·词根（G3）：rebuild 中的 re- 表示：**再、重新**。干扰项：否定；向下；在……之前。
- q4 单选·方法（G4）：用词表做「主动回忆」的正确步骤是：**遮住释义先自己回忆词义 → 再核对 → 标记没记住的词**。干扰项：先朗读十遍再盖住测试；只看释义不测试；按字母顺序抄写词表。
- q5 多选·词根（G3）：关于词缀含义，正确的有：①un- 通常表示否定 ✓；②re- 通常表示「再、重新」✓；③mis- 通常表示「错、坏」（如 mislead 误导）✓；④pre- 通常表示「在……之后」✗（pre- 表示「在……之前」）。答案 [0,1,2]。

## 额外要求

- 两天题干、选项、解析措辞不得重复；词表 A 的词不得在词表 B 题目中作为考问主体（rebuild/un- 等词根题与 10-23 的 un- 题属同一知识点的不同词例，允许但表述须不同）。
- 15 分钟日题干短、解析简洁（仍含每个选项错因）；45 分钟日可在解析中补充「同词根词族的其他例子」一小句（如 reduce/rebuild/mislead），但不得引入未学词缀作为考点。
