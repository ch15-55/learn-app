# 分层总清单：全量审改至考研中等及以上

> 分母口径固定为 **555 份源稿 / 3,525 题**。
> 打包资产是产物、摸底题与原生资料例题是开放式形态，**都不计入分母**，四层不得相加。

## 一、四层口径

| 层 | 对象 | 规模 | 是否计入分母 |
|---|---|---|---|
| L1 | 任务五题卷源稿 `drafts/task-quizzes/**` | 405 份 / 2,025 题 | ✅ |
| L2 | 知识点 10 题稿源稿 `drafts/quiz-rework/**` | 150 份 / 1,500 题 | ✅ |
| L3 | 打包资产 `app/src/main/assets/*.json` | 产物 | ❌ |
| L4 | 摸底题 4 道 + 原生资料例题 354 道 | 开放式 | ❌ |

## 二、阶段一（通读）进度

- 分母：555 份 / 3525 题
- 已审：357 份 / 2265 题（64%）
- 已落盘台账：16 / 25 组

> 进行中（台账已部分落盘，**未计入下表与统计**）：phase1-read-17 17 份 / 110 题；phase1-read-18 15 份 / 95 题；phase1-read-19 11 份 / 70 题；phase1-read-20 11 份 / 70 题；phase1-read-21 8 份 / 50 题

| 组号 | 源稿 | 题目 | 学术通过 | 中等以上 | 范围待核实 | 待重写 | 接入阻塞 |
|---|---:|---:|---:|---:|---:|---:|---:|
| phase1-read-01 | 23 | 145 | 38 | 47 | 0 | 60 | 0 |
| phase1-read-02 | 23 | 145 | 0 | 107 | 0 | 38 | 0 |
| phase1-read-03 | 23 | 145 | 83 | 19 | 0 | 43 | 0 |
| phase1-read-04 | 23 | 145 | 0 | 82 | 0 | 63 | 0 |
| phase1-read-05 | 23 | 145 | 0 | 79 | 0 | 61 | 5 |
| phase1-read-06 | 22 | 140 | 0 | 84 | 0 | 56 | 0 |
| phase1-read-07 | 22 | 140 | 0 | 77 | 0 | 63 | 0 |
| phase1-read-08 | 22 | 140 | 0 | 79 | 0 | 61 | 0 |
| phase1-read-09 | 22 | 140 | 0 | 97 | 0 | 43 | 0 |
| phase1-read-10 | 22 | 140 | 0 | 92 | 0 | 48 | 0 |
| phase1-read-11 | 22 | 140 | 0 | 37 | 0 | 103 | 0 |
| phase1-read-12 | 22 | 140 | 0 | 71 | 0 | 69 | 0 |
| phase1-read-13 | 22 | 140 | 0 | 75 | 0 | 65 | 0 |
| phase1-read-14 | 22 | 140 | 0 | 85 | 0 | 55 | 0 |
| phase1-read-15 | 22 | 140 | 0 | 63 | 0 | 77 | 0 |
| phase1-read-16 | 22 | 140 | 0 | 63 | 0 | 77 | 0 |

## 三、状态分布（分母 = 已审题数）

| 状态 | 题数 | 占比 | 是否可接入 |
|---|---:|---:|---|
| 学术通过 | 121 | 5% | ✅ 是 |
| 中等以上估计通过 | 1157 | 51% | ✅ 是 |
| 范围待核实 | 0 | 0% | ❌ 否 |
| 待重写 | 982 | 43% | ❌ 否 |
| 接入阻塞 | 5 | 0% | ❌ 否 |

## 四、按知识点分布

| 知识点 | 已审 | 学术通过 | 中等以上 | 范围待核实 | 待重写 | 接入阻塞 |
|---|---:|---:|---:|---:|---:|---:|
| cpp | 280 | 2 | 144 | 0 | 134 | 0 |
| cs | 785 | 44 | 411 | 0 | 327 | 3 |
| english | 300 | 18 | 124 | 0 | 158 | 0 |
| math | 875 | 56 | 473 | 0 | 344 | 2 |
| politics | 25 | 1 | 5 | 0 | 19 | 0 |

## 五、待处理条目（不计可接入）

共 **987** 道题在阶段一被判为「待重写 / 范围待核实 / 接入阻塞」，是阶段二必须处理或如实标注仍待处理的对象。

| 源稿 | 题号 | 状态 |
|---|---|---|
| drafts/quiz-rework/math/math-001.json | math-001-q1 | 待重写 |
| drafts/quiz-rework/math/math-001.json | math-001-q2 | 待重写 |
| drafts/quiz-rework/math/math-001.json | math-001-a1 | 待重写 |
| drafts/quiz-rework/math/math-001.json | math-001-a3 | 待重写 |
| drafts/quiz-rework/math/math-026.json | math-026-q1 | 待重写 |
| drafts/quiz-rework/math/math-026.json | math-026-q2 | 待重写 |
| drafts/quiz-rework/math/math-026.json | math-026-a2 | 待重写 |
| drafts/quiz-rework/math/math-026.json | math-026-a3 | 待重写 |
| drafts/quiz-rework/math/math-026.json | math-026-c1 | 待重写 |
| drafts/quiz-rework/math/math-051.json | math-051-q1 | 待重写 |
| drafts/quiz-rework/math/math-051.json | math-051-q2 | 待重写 |
| drafts/quiz-rework/math/math-051.json | math-051-q3 | 待重写 |
| drafts/quiz-rework/math/math-051.json | math-051-a3 | 待重写 |
| drafts/quiz-rework/math/math-051.json | math-051-c1 | 待重写 |
| drafts/quiz-rework/cs/cs-090.json | cs-090-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-090.json | cs-090-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-115.json | cs-115-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-115.json | cs-115-c1 | 待重写 |
| drafts/quiz-rework/english/english-140.json | english-140-q1 | 待重写 |
| drafts/quiz-rework/english/english-140.json | english-140-q2 | 待重写 |
| h6-2027-01-01-math-001-r2 | h6-2027-01-01-math-001-r2-q1 | 待重写 |
| h6-2027-01-01-math-001-r2 | h6-2027-01-01-math-001-r2-q2 | 待重写 |
| h6-2027-01-01-math-001-r2 | h6-2027-01-01-math-001-r2-q3 | 待重写 |
| h6-2027-01-01-math-001-r2 | h6-2027-01-01-math-001-r2-q4 | 待重写 |
| h6-2027-01-01-math-001-r2 | h6-2027-01-01-math-001-r2-q5 | 待重写 |
| h6-2026-11-10-math-011-s0 | h6-2026-11-10-math-011-s0-q1 | 待重写 |
| h6-2026-11-10-math-011-s0 | h6-2026-11-10-math-011-s0-q2 | 待重写 |
| h6-2026-11-10-math-011-s0 | h6-2026-11-10-math-011-s0-q4 | 待重写 |
| h6-2027-01-26-math-050-s0 | h6-2027-01-26-math-050-s0-q1 | 待重写 |
| h6-2027-01-26-math-050-s0 | h6-2027-01-26-math-050-s0-q2 | 待重写 |
| h6-2027-02-26-cs-084-r2 | h6-2027-02-26-cs-084-r2-q1 | 待重写 |
| h6-2026-10-26-cs-097-1 | h6-2026-10-26-cs-097-1-q2 | 待重写 |
| h6-2027-01-11-cs-100-r2 | h6-2027-01-11-cs-100-r2-q2 | 待重写 |
| h6-2027-03-11-net-keep-w10 | h6-2027-03-11-net-keep-w10-q1 | 待重写 |
| h6-2027-03-11-net-keep-w10 | h6-2027-03-11-net-keep-w10-q2 | 待重写 |
| h6-2027-03-11-net-keep-w10 | h6-2027-03-11-net-keep-w10-q4 | 待重写 |
| h6-2027-03-11-net-keep-w10 | h6-2027-03-11-net-keep-w10-q5 | 待重写 |
| h6-2026-11-30-english-vocab-keep-w49 | h6-2026-11-30-english-vocab-keep-w49-q1 | 待重写 |
| h6-2026-11-30-english-vocab-keep-w49 | h6-2026-11-30-english-vocab-keep-w49-q2 | 待重写 |
| h6-2026-11-30-english-vocab-keep-w49 | h6-2026-11-30-english-vocab-keep-w49-q3 | 待重写 |
| h6-2026-11-30-english-vocab-keep-w49 | h6-2026-11-30-english-vocab-keep-w49-q4 | 待重写 |
| h6-2026-11-30-english-vocab-keep-w49 | h6-2026-11-30-english-vocab-keep-w49-q5 | 待重写 |
| r6-2026-10-24-english-129 | r6-2026-10-24-english-129-q1 | 待重写 |
| r6-2026-10-24-english-129 | r6-2026-10-24-english-129-q2 | 待重写 |
| r6-2026-10-24-english-129 | r6-2026-10-24-english-129-q3 | 待重写 |
| r6-2026-10-24-english-129 | r6-2026-10-24-english-129-q4 | 待重写 |
| r6-2026-10-24-english-129 | r6-2026-10-24-english-129-q5 | 待重写 |
| r6-2026-10-20-english-134 | r6-2026-10-20-english-134-q1 | 待重写 |
| r6-2026-10-20-english-134 | r6-2026-10-20-english-134-q2 | 待重写 |
| r6-2026-10-20-english-134 | r6-2026-10-20-english-134-q3 | 待重写 |
| h6-2027-01-19-cpp-keep-w3 | h6-2027-01-19-cpp-keep-w3-q1 | 待重写 |
| h6-2027-01-19-cpp-keep-w3 | h6-2027-01-19-cpp-keep-w3-q2 | 待重写 |
| h6-2027-01-19-cpp-keep-w3 | h6-2027-01-19-cpp-keep-w3-q3 | 待重写 |
| h6-2027-01-19-cpp-keep-w3 | h6-2027-01-19-cpp-keep-w3-q4 | 待重写 |
| h6-2027-01-19-cpp-keep-w3 | h6-2027-01-19-cpp-keep-w3-q5 | 待重写 |
| h6-2027-07-03-politics-146-s0 | h6-2027-07-03-politics-146-s0-q1 | 待重写 |
| h6-2027-07-03-politics-146-s0 | h6-2027-07-03-politics-146-s0-q2 | 待重写 |
| h6-2027-07-03-politics-146-s0 | h6-2027-07-03-politics-146-s0-q3 | 待重写 |
| h6-2027-07-03-politics-146-s0 | h6-2027-07-03-politics-146-s0-q4 | 待重写 |
| h6-2027-07-03-politics-146-s0 | h6-2027-07-03-politics-146-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-002.json | math-002-q1 | 待重写 |
| drafts/quiz-rework/math/math-002.json | math-002-a2 | 待重写 |
| drafts/quiz-rework/math/math-027.json | math-027-q1 | 待重写 |
| drafts/quiz-rework/math/math-052.json | math-052-q1 | 待重写 |
| drafts/quiz-rework/math/math-052.json | math-052-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-091.json | cs-091-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-091.json | cs-091-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-116.json | cs-116-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-116.json | cs-116-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-116.json | cs-116-a2 | 待重写 |
| drafts/quiz-rework/english/english-141.json | english-141-q1 | 待重写 |
| drafts/quiz-rework/english/english-141.json | english-141-q2 | 待重写 |
| h6-2027-01-02-math-002-r2 | h6-2027-01-02-math-002-r2-q3 | 待重写 |
| h6-2027-01-02-math-002-r2 | h6-2027-01-02-math-002-r2-q5 | 待重写 |
| h6-2026-12-10-math-032-s0 | h6-2026-12-10-math-032-s0-q1 | 待重写 |
| h6-2027-01-29-cs-085-s0 | h6-2027-01-29-cs-085-s0-q4 | 待重写 |
| h6-2026-12-28-cs-097-r2 | h6-2026-12-28-cs-097-r2-q1 | 待重写 |
| h6-2027-04-01-net-keep-w13 | h6-2027-04-01-net-keep-w13-q1 | 待重写 |
| h6-2027-04-01-net-keep-w13 | h6-2027-04-01-net-keep-w13-q2 | 待重写 |
| h6-2027-01-23-cs-123-r2 | h6-2027-01-23-cs-123-r2-q5 | 待重写 |
| h6-2026-12-07-english-vocab-keep-w50 | h6-2026-12-07-english-vocab-keep-w50-q1 | 待重写 |
| h6-2026-12-07-english-vocab-keep-w50 | h6-2026-12-07-english-vocab-keep-w50-q2 | 待重写 |
| h6-2026-12-07-english-vocab-keep-w50 | h6-2026-12-07-english-vocab-keep-w50-q3 | 待重写 |
| h6-2026-12-07-english-vocab-keep-w50 | h6-2026-12-07-english-vocab-keep-w50-q4 | 待重写 |
| h6-2026-12-07-english-vocab-keep-w50 | h6-2026-12-07-english-vocab-keep-w50-q5 | 待重写 |
| h6-2026-10-29-english-130 | h6-2026-10-29-english-130-q2 | 待重写 |
| h6-2026-10-29-english-130 | h6-2026-10-29-english-130-q5 | 待重写 |
| h6-2027-01-25-cpp-keep-w4 | h6-2027-01-25-cpp-keep-w4-q1 | 待重写 |
| h6-2027-01-25-cpp-keep-w4 | h6-2027-01-25-cpp-keep-w4-q2 | 待重写 |
| h6-2027-01-25-cpp-keep-w4 | h6-2027-01-25-cpp-keep-w4-q3 | 待重写 |
| h6-2027-01-25-cpp-keep-w4 | h6-2027-01-25-cpp-keep-w4-q4 | 待重写 |
| h6-2027-01-25-cpp-keep-w4 | h6-2027-01-25-cpp-keep-w4-q5 | 待重写 |
| h6-2026-11-05-cpp-070-s0 | h6-2026-11-05-cpp-070-s0-q1 | 待重写 |
| h6-2026-11-05-cpp-070-s0 | h6-2026-11-05-cpp-070-s0-q2 | 待重写 |
| h6-2026-11-05-cpp-070-s0 | h6-2026-11-05-cpp-070-s0-q4 | 待重写 |
| h6-2027-07-04-politics-147-s0 | h6-2027-07-04-politics-147-s0-q1 | 待重写 |
| h6-2027-07-04-politics-147-s0 | h6-2027-07-04-politics-147-s0-q4 | 待重写 |
| h6-2027-07-04-politics-147-s0 | h6-2027-07-04-politics-147-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-003.json | math-003-q1 | 待重写 |
| drafts/quiz-rework/math/math-003.json | math-003-q2 | 待重写 |
| drafts/quiz-rework/math/math-003.json | math-003-a3 | 待重写 |
| h6-2026-11-13-math-012-s0 | h6-2026-11-13-math-012-s0-q1 | 待重写 |
| h6-2026-11-13-math-012-s0 | h6-2026-11-13-math-012-s0-q2 | 待重写 |
| h6-2026-11-13-math-012-s0 | h6-2026-11-13-math-012-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-028.json | math-028-q1 | 待重写 |
| drafts/quiz-rework/math/math-028.json | math-028-q2 | 待重写 |
| h6-2027-01-27-math-051-s0 | h6-2027-01-27-math-051-s0-q1 | 待重写 |
| h6-2027-01-27-math-051-s0 | h6-2027-01-27-math-051-s0-q3 | 待重写 |
| h6-2027-01-27-math-051-s0 | h6-2027-01-27-math-051-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-053.json | math-053-q1 | 待重写 |
| drafts/quiz-rework/math/math-053.json | math-053-q2 | 待重写 |
| h6-2027-03-21-math-060-r2 | h6-2027-03-21-math-060-r2-q3 | 待重写 |
| h6-2027-03-21-math-060-r2 | h6-2027-03-21-math-060-r2-q5 | 待重写 |
| h6-2027-03-02-cs-085-r2 | h6-2027-03-02-cs-085-r2-q1 | 待重写 |
| h6-2027-03-02-cs-085-r2 | h6-2027-03-02-cs-085-r2-q2 | 待重写 |
| h6-2027-03-02-cs-085-r2 | h6-2027-03-02-cs-085-r2-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-092.json | cs-092-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-092.json | cs-092-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-092.json | cs-092-c2 | 待重写 |
| h6-2027-03-30-co-keep-w13 | h6-2027-03-30-co-keep-w13-q1 | 待重写 |
| h6-2027-03-30-co-keep-w13 | h6-2027-03-30-co-keep-w13-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-117.json | cs-117-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-117.json | cs-117-q2 | 待重写 |
| h6-2026-12-21-cs-124-s0 | h6-2026-12-21-cs-124-s0-q1 | 待重写 |
| h6-2026-12-21-cs-124-s0 | h6-2026-12-21-cs-124-s0-q5 | 待重写 |
| h6-2026-12-14-english-vocab-keep-w51 | h6-2026-12-14-english-vocab-keep-w51-q1 | 待重写 |
| h6-2026-12-14-english-vocab-keep-w51 | h6-2026-12-14-english-vocab-keep-w51-q2 | 待重写 |
| h6-2026-12-14-english-vocab-keep-w51 | h6-2026-12-14-english-vocab-keep-w51-q3 | 待重写 |
| h6-2026-12-14-english-vocab-keep-w51 | h6-2026-12-14-english-vocab-keep-w51-q4 | 待重写 |
| h6-2026-12-14-english-vocab-keep-w51 | h6-2026-12-14-english-vocab-keep-w51-q5 | 待重写 |
| h6-2026-12-24-english-130-r2 | h6-2026-12-24-english-130-r2-q5 | 待重写 |
| h6-2027-02-03-cpp-keep-w5 | h6-2027-02-03-cpp-keep-w5-q1 | 待重写 |
| h6-2027-02-03-cpp-keep-w5 | h6-2027-02-03-cpp-keep-w5-q2 | 待重写 |
| h6-2027-02-03-cpp-keep-w5 | h6-2027-02-03-cpp-keep-w5-q3 | 待重写 |
| h6-2027-02-03-cpp-keep-w5 | h6-2027-02-03-cpp-keep-w5-q4 | 待重写 |
| h6-2027-02-03-cpp-keep-w5 | h6-2027-02-03-cpp-keep-w5-q5 | 待重写 |
| h6-2026-12-13-cpp-070-r2 | h6-2026-12-13-cpp-070-r2-q2 | 待重写 |
| h6-2026-12-13-cpp-070-r2 | h6-2026-12-13-cpp-070-r2-q4 | 待重写 |
| h6-2027-07-05-politics-148-s0 | h6-2027-07-05-politics-148-s0-q1 | 待重写 |
| h6-2027-07-05-politics-148-s0 | h6-2027-07-05-politics-148-s0-q2 | 待重写 |
| h6-2027-07-05-politics-148-s0 | h6-2027-07-05-politics-148-s0-q3 | 待重写 |
| h6-2027-01-04-math-003-r2 | h6-2027-01-04-math-003-r2-q2 | 待重写 |
| h6-2027-01-04-math-003-r2 | h6-2027-01-04-math-003-r2-q5 | 待重写 |
| drafts/quiz-rework/math/math-004.json | math-004-q1 | 待重写 |
| drafts/quiz-rework/math/math-004.json | math-004-q2 | 待重写 |
| drafts/quiz-rework/math/math-004.json | math-004-a1 | 待重写 |
| drafts/quiz-rework/math/math-004.json | math-004-a2 | 待重写 |
| drafts/quiz-rework/math/math-004.json | math-004-a3 | 待重写 |
| drafts/quiz-rework/math/math-004.json | math-004-a4 | 待重写 |
| h6-2027-05-16-math-012-r2 | h6-2027-05-16-math-012-r2-q1 | 待重写 |
| drafts/quiz-rework/math/math-029.json | math-029-q1 | 待重写 |
| drafts/quiz-rework/math/math-029.json | math-029-q2 | 待重写 |
| h6-2026-12-12-math-034-s0 | h6-2026-12-12-math-034-s0-q1 | 待重写 |
| h6-2026-12-12-math-034-s0 | h6-2026-12-12-math-034-s0-q5 | 待重写 |
| h6-2027-03-20-math-051-r2 | h6-2027-03-20-math-051-r2-q1 | 待重写 |
| drafts/quiz-rework/math/math-054.json | math-054-q1 | 待重写 |
| drafts/quiz-rework/math/math-054.json | math-054-q2 | 待重写 |
| h6-2027-02-06-math-061-s0 | h6-2027-02-06-math-061-s0-q1 | 待重写 |
| h6-2027-01-30-cs-086-s0 | h6-2027-01-30-cs-086-s0-q4 | 待重写 |
| h6-2027-01-30-cs-086-s0 | h6-2027-01-30-cs-086-s0-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-093.json | cs-093-q1 | 待重写 |
| h6-2027-04-07-co-keep-w14 | h6-2027-04-07-co-keep-w14-q1 | 待重写 |
| h6-2027-04-07-co-keep-w14 | h6-2027-04-07-co-keep-w14-q2 | 待重写 |
| h6-2027-04-07-co-keep-w14 | h6-2027-04-07-co-keep-w14-q3 | 待重写 |
| h6-2027-04-07-co-keep-w14 | h6-2027-04-07-co-keep-w14-q4 | 待重写 |
| h6-2027-04-07-co-keep-w14 | h6-2027-04-07-co-keep-w14-q5 | 待重写 |
| h6-2027-06-21-os-keep-w25 | h6-2027-06-21-os-keep-w25-q1 | 待重写 |
| h6-2027-06-21-os-keep-w25 | h6-2027-06-21-os-keep-w25-q2 | 待重写 |
| h6-2027-05-01-net-keep-w17 | h6-2027-05-01-net-keep-w17-q1 | 待重写 |
| h6-2027-05-01-net-keep-w17 | h6-2027-05-01-net-keep-w17-q2 | 待重写 |
| h6-2027-05-01-net-keep-w17 | h6-2027-05-01-net-keep-w17-q3 | 待重写 |
| h6-2027-05-01-net-keep-w17 | h6-2027-05-01-net-keep-w17-q4 | 待重写 |
| h6-2027-05-01-net-keep-w17 | h6-2027-05-01-net-keep-w17-q5 | 待重写 |
| h6-2026-12-22-cs-124-s1 | h6-2026-12-22-cs-124-s1-q2 | 待重写 |
| h6-2026-12-22-cs-124-s1 | h6-2026-12-22-cs-124-s1-q4 | 待重写 |
| h6-2026-12-22-cs-124-s1 | h6-2026-12-22-cs-124-s1-q5 | 待重写 |
| h6-2026-12-22-english-vocab-keep-w52 | h6-2026-12-22-english-vocab-keep-w52-q1 | 待重写 |
| h6-2026-12-22-english-vocab-keep-w52 | h6-2026-12-22-english-vocab-keep-w52-q2 | 待重写 |
| h6-2026-12-22-english-vocab-keep-w52 | h6-2026-12-22-english-vocab-keep-w52-q3 | 待重写 |
| h6-2026-12-22-english-vocab-keep-w52 | h6-2026-12-22-english-vocab-keep-w52-q4 | 待重写 |
| h6-2026-12-22-english-vocab-keep-w52 | h6-2026-12-22-english-vocab-keep-w52-q5 | 待重写 |
| h6-2027-02-08-english-reading-keep-w6 | h6-2027-02-08-english-reading-keep-w6-q1 | 待重写 |
| h6-2027-02-08-english-reading-keep-w6 | h6-2027-02-08-english-reading-keep-w6-q2 | 待重写 |
| h6-2027-02-08-english-reading-keep-w6 | h6-2027-02-08-english-reading-keep-w6-q3 | 待重写 |
| h6-2027-02-08-english-reading-keep-w6 | h6-2027-02-08-english-reading-keep-w6-q4 | 待重写 |
| h6-2027-02-08-english-reading-keep-w6 | h6-2027-02-08-english-reading-keep-w6-q5 | 待重写 |
| h6-2026-11-25-english-135-s0 | h6-2026-11-25-english-135-s0-q1 | 待重写 |
| h6-2026-11-25-english-135-s0 | h6-2026-11-25-english-135-s0-q2 | 待重写 |
| h6-2026-11-25-english-135-s0 | h6-2026-11-25-english-135-s0-q3 | 待重写 |
| h6-2026-11-25-english-135-s0 | h6-2026-11-25-english-135-s0-q4 | 待重写 |
| h6-2026-11-25-english-135-s0 | h6-2026-11-25-english-135-s0-q5 | 待重写 |
| drafts/quiz-rework/english/english-143.json | english-143-q1 | 待重写 |
| drafts/quiz-rework/english/english-143.json | english-143-q2 | 待重写 |
| drafts/quiz-rework/english/english-143.json | english-143-a4 | 待重写 |
| h6-2027-02-09-cpp-keep-w6 | h6-2027-02-09-cpp-keep-w6-q1 | 待重写 |
| h6-2027-02-09-cpp-keep-w6 | h6-2027-02-09-cpp-keep-w6-q2 | 待重写 |
| h6-2027-02-09-cpp-keep-w6 | h6-2027-02-09-cpp-keep-w6-q3 | 待重写 |
| h6-2027-02-09-cpp-keep-w6 | h6-2027-02-09-cpp-keep-w6-q4 | 待重写 |
| h6-2027-02-09-cpp-keep-w6 | h6-2027-02-09-cpp-keep-w6-q5 | 待重写 |
| h6-2026-11-06-cpp-071-s0 | h6-2026-11-06-cpp-071-s0-q5 | 待重写 |
| h6-2027-07-06-politics-149-s0 | h6-2027-07-06-politics-149-s0-q1 | 待重写 |
| h6-2027-07-06-politics-149-s0 | h6-2027-07-06-politics-149-s0-q2 | 待重写 |
| h6-2027-07-06-politics-149-s0 | h6-2027-07-06-politics-149-s0-q4 | 待重写 |
| h6-2027-07-06-politics-149-s0 | h6-2027-07-06-politics-149-s0-q5 | 待重写 |
| h6-2026-10-27-math-004 | h6-2026-10-27-math-004-q1 | 待重写 |
| h6-2026-10-27-math-004 | h6-2026-10-27-math-004-q2 | 待重写 |
| h6-2026-10-27-math-004 | h6-2026-10-27-math-004-q3 | 待重写 |
| h6-2026-10-27-math-004 | h6-2026-10-27-math-004-q4 | 待重写 |
| h6-2026-10-27-math-004 | h6-2026-10-27-math-004-q5 | 待重写 |
| drafts/quiz-rework/math/math-005.json | math-005-q1 | 待重写 |
| drafts/quiz-rework/math/math-005.json | math-005-q2 | 待重写 |
| drafts/quiz-rework/math/math-005.json | math-005-a1 | 待重写 |
| drafts/quiz-rework/math/math-005.json | math-005-a2 | 待重写 |
| drafts/quiz-rework/math/math-005.json | math-005-a3 | 待重写 |
| h6-2026-11-14-math-013-s0 | h6-2026-11-14-math-013-s0-q1 | 待重写 |
| drafts/quiz-rework/math/math-030.json | math-030-q1 | 接入阻塞 |
| drafts/quiz-rework/math/math-030.json | math-030-q2 | 接入阻塞 |
| h6-2026-12-13-math-035-s0 | h6-2026-12-13-math-035-s0-q1 | 待重写 |
| h6-2027-01-28-math-052-s0 | h6-2027-01-28-math-052-s0-q1 | 待重写 |
| h6-2027-01-28-math-052-s0 | h6-2027-01-28-math-052-s0-q4 | 待重写 |
| drafts/quiz-rework/math/math-055.json | math-055-q1 | 待重写 |
| drafts/quiz-rework/math/math-055.json | math-055-q2 | 待重写 |
| h6-2027-03-29-math-061-r2 | h6-2027-03-29-math-061-r2-q1 | 待重写 |
| h6-2027-03-07-cs-086-r2 | h6-2027-03-07-cs-086-r2-q2 | 待重写 |
| h6-2027-03-07-cs-086-r2 | h6-2027-03-07-cs-086-r2-q4 | 待重写 |
| h6-2027-03-07-cs-086-r2 | h6-2027-03-07-cs-086-r2-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-094.json | cs-094-q1 | 接入阻塞 |
| drafts/quiz-rework/cs/cs-094.json | cs-094-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-094.json | cs-094-c3 | 待重写 |
| h6-2027-04-15-co-keep-w15 | h6-2027-04-15-co-keep-w15-q4 | 待重写 |
| h6-2027-04-15-co-keep-w15 | h6-2027-04-15-co-keep-w15-q5 | 待重写 |
| h6-2027-07-01-os-keep-w26 | h6-2027-07-01-os-keep-w26-q1 | 待重写 |
| h6-2027-07-01-os-keep-w26 | h6-2027-07-01-os-keep-w26-q2 | 待重写 |
| h6-2027-07-01-os-keep-w26 | h6-2027-07-01-os-keep-w26-q3 | 待重写 |
| h6-2027-07-01-os-keep-w26 | h6-2027-07-01-os-keep-w26-q4 | 待重写 |
| h6-2027-07-01-os-keep-w26 | h6-2027-07-01-os-keep-w26-q5 | 待重写 |
| h6-2027-05-09-net-keep-w18 | h6-2027-05-09-net-keep-w18-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-119.json | cs-119-q1 | 接入阻塞 |
| drafts/quiz-rework/cs/cs-119.json | cs-119-q2 | 接入阻塞 |
| drafts/quiz-rework/cs/cs-119.json | cs-119-a3 | 待重写 |
| drafts/quiz-rework/cs/cs-119.json | cs-119-c2 | 待重写 |
| h6-2026-12-23-cs-124-s2 | h6-2026-12-23-cs-124-s2-q1 | 待重写 |
| h6-2026-12-23-cs-124-s2 | h6-2026-12-23-cs-124-s2-q2 | 待重写 |
| h6-2026-12-23-cs-124-s2 | h6-2026-12-23-cs-124-s2-q5 | 待重写 |
| h6-2026-12-30-english-vocab-keep-w53 | h6-2026-12-30-english-vocab-keep-w53-q1 | 待重写 |
| h6-2026-12-30-english-vocab-keep-w53 | h6-2026-12-30-english-vocab-keep-w53-q2 | 待重写 |
| h6-2026-12-30-english-vocab-keep-w53 | h6-2026-12-30-english-vocab-keep-w53-q3 | 待重写 |
| h6-2026-12-30-english-vocab-keep-w53 | h6-2026-12-30-english-vocab-keep-w53-q4 | 待重写 |
| h6-2026-12-30-english-vocab-keep-w53 | h6-2026-12-30-english-vocab-keep-w53-q5 | 待重写 |
| h6-2027-04-03-english-reading-keep-w13 | h6-2027-04-03-english-reading-keep-w13-q1 | 待重写 |
| h6-2027-04-03-english-reading-keep-w13 | h6-2027-04-03-english-reading-keep-w13-q5 | 待重写 |
| h6-2027-01-28-english-135-r2 | h6-2027-01-28-english-135-r2-q2 | 待重写 |
| h6-2027-01-28-english-135-r2 | h6-2027-01-28-english-135-r2-q4 | 待重写 |
| drafts/quiz-rework/cpp/cpp-067.json | cpp-067-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-067.json | cpp-067-q2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-067.json | cpp-067-a2 | 待重写 |
| h6-2027-02-18-cpp-keep-w7 | h6-2027-02-18-cpp-keep-w7-q1 | 待重写 |
| h6-2027-02-18-cpp-keep-w7 | h6-2027-02-18-cpp-keep-w7-q2 | 待重写 |
| h6-2027-02-18-cpp-keep-w7 | h6-2027-02-18-cpp-keep-w7-q3 | 待重写 |
| h6-2027-02-18-cpp-keep-w7 | h6-2027-02-18-cpp-keep-w7-q4 | 待重写 |
| h6-2027-02-18-cpp-keep-w7 | h6-2027-02-18-cpp-keep-w7-q5 | 待重写 |
| h6-2026-12-15-cpp-071-r2 | h6-2026-12-15-cpp-071-r2-q1 | 待重写 |
| h6-2026-12-15-cpp-071-r2 | h6-2026-12-15-cpp-071-r2-q2 | 待重写 |
| h6-2026-12-15-cpp-071-r2 | h6-2026-12-15-cpp-071-r2-q3 | 待重写 |
| h6-2026-12-15-cpp-071-r2 | h6-2026-12-15-cpp-071-r2-q4 | 待重写 |
| h6-2026-12-15-cpp-071-r2 | h6-2026-12-15-cpp-071-r2-q5 | 待重写 |
| h6-2027-07-07-politics-150-s0 | h6-2027-07-07-politics-150-s0-q1 | 待重写 |
| h6-2027-07-07-politics-150-s0 | h6-2027-07-07-politics-150-s0-q2 | 待重写 |
| h6-2027-07-07-politics-150-s0 | h6-2027-07-07-politics-150-s0-q4 | 待重写 |
| h6-2027-07-07-politics-150-s0 | h6-2027-07-07-politics-150-s0-q5 | 待重写 |
| h6-2027-05-22-math-013-r2 | h6-2027-05-22-math-013-r2-q3 | 待重写 |
| h6-2027-05-22-math-013-r2 | h6-2027-05-22-math-013-r2-q5 | 待重写 |
| drafts/quiz-rework/math/math-031.json | math-031-q1 | 待重写 |
| drafts/quiz-rework/math/math-031.json | math-031-q3 | 待重写 |
| drafts/quiz-rework/math/math-031.json | math-031-a3 | 待重写 |
| h6-2026-12-14-math-036-s0 | h6-2026-12-14-math-036-s0-q1 | 待重写 |
| h6-2027-03-28-math-052-r2 | h6-2027-03-28-math-052-r2-q2 | 待重写 |
| h6-2027-02-07-math-062-s0 | h6-2027-02-07-math-062-s0-q3 | 待重写 |
| h6-2027-01-31-cs-087-s0 | h6-2027-01-31-cs-087-s0-q2 | 待重写 |
| h6-2027-04-19-co-keep-w16 | h6-2027-04-19-co-keep-w16-q1 | 待重写 |
| h6-2027-04-19-co-keep-w16 | h6-2027-04-19-co-keep-w16-q2 | 待重写 |
| h6-2027-04-19-co-keep-w16 | h6-2027-04-19-co-keep-w16-q3 | 待重写 |
| h6-2026-12-06-cs-103-s0 | h6-2026-12-06-cs-103-s0-q1 | 待重写 |
| h6-2026-12-06-cs-103-s0 | h6-2026-12-06-cs-103-s0-q2 | 待重写 |
| h6-2026-12-06-cs-103-s0 | h6-2026-12-06-cs-103-s0-q3 | 待重写 |
| h6-2026-12-06-cs-103-s0 | h6-2026-12-06-cs-103-s0-q4 | 待重写 |
| h6-2027-02-02-cs-109-s0 | h6-2027-02-02-cs-109-s0-q1 | 待重写 |
| h6-2027-02-02-cs-109-s0 | h6-2027-02-02-cs-109-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-056.json | math-056-q1 | 待重写 |
| drafts/quiz-rework/math/math-056.json | math-056-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-095.json | cs-095-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-095.json | cs-095-c2 | 待重写 |
| h6-2027-01-09-english-vocab-keep-w1 | h6-2027-01-09-english-vocab-keep-w1-q1 | 待重写 |
| h6-2027-01-09-english-vocab-keep-w1 | h6-2027-01-09-english-vocab-keep-w1-q2 | 待重写 |
| h6-2027-01-09-english-vocab-keep-w1 | h6-2027-01-09-english-vocab-keep-w1-q3 | 待重写 |
| h6-2027-01-09-english-vocab-keep-w1 | h6-2027-01-09-english-vocab-keep-w1-q4 | 待重写 |
| h6-2027-01-09-english-vocab-keep-w1 | h6-2027-01-09-english-vocab-keep-w1-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-120.json | cs-120-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-120.json | cs-120-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-120.json | cs-120-a2 | 待重写 |
| drafts/quiz-rework/cs/cs-120.json | cs-120-a3 | 待重写 |
| h6-2026-12-24-cs-124-s3 | h6-2026-12-24-cs-124-s3-q3 | 待重写 |
| h6-2026-12-24-cs-124-s3 | h6-2026-12-24-cs-124-s3-q4 | 待重写 |
| h6-2026-12-24-cs-124-s3 | h6-2026-12-24-cs-124-s3-q5 | 待重写 |
| h6-2027-04-05-english-reading-keep-w14 | h6-2027-04-05-english-reading-keep-w14-q1 | 待重写 |
| h6-2027-04-05-english-reading-keep-w14 | h6-2027-04-05-english-reading-keep-w14-q2 | 待重写 |
| h6-2027-04-05-english-reading-keep-w14 | h6-2027-04-05-english-reading-keep-w14-q5 | 待重写 |
| h6-2027-02-22-cpp-keep-w8 | h6-2027-02-22-cpp-keep-w8-q1 | 待重写 |
| h6-2027-02-22-cpp-keep-w8 | h6-2027-02-22-cpp-keep-w8-q2 | 待重写 |
| h6-2027-02-22-cpp-keep-w8 | h6-2027-02-22-cpp-keep-w8-q3 | 待重写 |
| h6-2027-02-22-cpp-keep-w8 | h6-2027-02-22-cpp-keep-w8-q4 | 待重写 |
| h6-2027-02-22-cpp-keep-w8 | h6-2027-02-22-cpp-keep-w8-q5 | 待重写 |
| h6-2026-11-12-cpp-072-s0 | h6-2026-11-12-cpp-072-s0-q2 | 待重写 |
| h6-2026-11-12-cpp-072-s0 | h6-2026-11-12-cpp-072-s0-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-068.json | cpp-068-q1 | 待重写 |
| h6-2027-01-10-math-004-r2 | h6-2027-01-10-math-004-r2-q1 | 待重写 |
| h6-2027-01-10-math-004-r2 | h6-2027-01-10-math-004-r2-q2 | 待重写 |
| h6-2027-01-10-math-004-r2 | h6-2027-01-10-math-004-r2-q5 | 待重写 |
| drafts/quiz-rework/math/math-006.json | math-006-q1 | 待重写 |
| drafts/quiz-rework/math/math-006.json | math-006-q2 | 待重写 |
| drafts/quiz-rework/math/math-006.json | math-006-q3 | 待重写 |
| drafts/quiz-rework/math/math-006.json | math-006-a2 | 待重写 |
| drafts/quiz-rework/math/math-006.json | math-006-a3 | 待重写 |
| drafts/quiz-rework/math/math-006.json | math-006-a4 | 待重写 |
| h6-2027-05-10-net-keep-w19 | h6-2027-05-10-net-keep-w19-q4 | 待重写 |
| h6-2027-05-10-net-keep-w19 | h6-2027-05-10-net-keep-w19-q5 | 待重写 |
| h6-2026-10-31-math-005 | h6-2026-10-31-math-005-q1 | 待重写 |
| h6-2026-10-31-math-005 | h6-2026-10-31-math-005-q2 | 待重写 |
| h6-2026-10-31-math-005 | h6-2026-10-31-math-005-q3 | 待重写 |
| h6-2026-10-31-math-005 | h6-2026-10-31-math-005-q4 | 待重写 |
| h6-2026-10-31-math-005 | h6-2026-10-31-math-005-q5 | 待重写 |
| drafts/quiz-rework/math/math-007.json | math-007-q1 | 待重写 |
| drafts/quiz-rework/math/math-007.json | math-007-q2 | 待重写 |
| drafts/quiz-rework/math/math-007.json | math-007-a1 | 待重写 |
| h6-2026-11-15-math-014-s0 | h6-2026-11-15-math-014-s0-q1 | 待重写 |
| h6-2026-11-15-math-014-s0 | h6-2026-11-15-math-014-s0-q2 | 待重写 |
| h6-2026-11-15-math-014-s0 | h6-2026-11-15-math-014-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-032.json | math-032-q1 | 待重写 |
| drafts/quiz-rework/math/math-032.json | math-032-q2 | 待重写 |
| drafts/quiz-rework/math/math-032.json | math-032-a1 | 待重写 |
| drafts/quiz-rework/math/math-032.json | math-032-a2 | 待重写 |
| h6-2026-12-15-math-037-s0 | h6-2026-12-15-math-037-s0-q2 | 待重写 |
| drafts/quiz-rework/math/math-057.json | math-057-q1 | 待重写 |
| drafts/quiz-rework/math/math-057.json | math-057-q2 | 待重写 |
| drafts/quiz-rework/math/math-057.json | math-057-c3 | 待重写 |
| h6-2027-03-31-math-062-r2 | h6-2027-03-31-math-062-r2-q1 | 待重写 |
| h6-2027-03-31-math-062-r2 | h6-2027-03-31-math-062-r2-q2 | 待重写 |
| h6-2027-03-16-cs-087-r2 | h6-2027-03-16-cs-087-r2-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-096.json | cs-096-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-096.json | cs-096-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-096.json | cs-096-c2 | 待重写 |
| h6-2027-04-29-co-keep-w17 | h6-2027-04-29-co-keep-w17-q1 | 待重写 |
| h6-2027-04-29-co-keep-w17 | h6-2027-04-29-co-keep-w17-q2 | 待重写 |
| h6-2027-04-29-co-keep-w17 | h6-2027-04-29-co-keep-w17-q3 | 待重写 |
| h6-2027-04-29-co-keep-w17 | h6-2027-04-29-co-keep-w17-q4 | 待重写 |
| h6-2027-04-29-co-keep-w17 | h6-2027-04-29-co-keep-w17-q5 | 待重写 |
| h6-2026-12-07-cs-103-s1 | h6-2026-12-07-cs-103-s1-q1 | 待重写 |
| h6-2026-12-07-cs-103-s1 | h6-2026-12-07-cs-103-s1-q4 | 待重写 |
| h6-2027-02-27-cs-109-r2 | h6-2027-02-27-cs-109-r2-q1 | 待重写 |
| h6-2027-02-27-cs-109-r2 | h6-2027-02-27-cs-109-r2-q2 | 待重写 |
| h6-2027-06-06-net-keep-w22 | h6-2027-06-06-net-keep-w22-q1 | 待重写 |
| h6-2027-06-06-net-keep-w22 | h6-2027-06-06-net-keep-w22-q2 | 待重写 |
| h6-2027-06-06-net-keep-w22 | h6-2027-06-06-net-keep-w22-q3 | 待重写 |
| h6-2027-06-06-net-keep-w22 | h6-2027-06-06-net-keep-w22-q4 | 待重写 |
| drafts/quiz-rework/cs/cs-121.json | cs-121-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-121.json | cs-121-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-121.json | cs-121-a2 | 待重写 |
| drafts/quiz-rework/cs/cs-121.json | cs-121-c2 | 待重写 |
| h6-2027-02-13-cs-124-r2 | h6-2027-02-13-cs-124-r2-q2 | 待重写 |
| h6-2027-02-13-cs-124-r2 | h6-2027-02-13-cs-124-r2-q3 | 待重写 |
| h6-2027-02-13-cs-124-r2 | h6-2027-02-13-cs-124-r2-q4 | 待重写 |
| h6-2027-01-14-english-vocab-keep-w2 | h6-2027-01-14-english-vocab-keep-w2-q1 | 待重写 |
| h6-2027-01-14-english-vocab-keep-w2 | h6-2027-01-14-english-vocab-keep-w2-q2 | 待重写 |
| h6-2027-01-14-english-vocab-keep-w2 | h6-2027-01-14-english-vocab-keep-w2-q3 | 待重写 |
| h6-2027-01-14-english-vocab-keep-w2 | h6-2027-01-14-english-vocab-keep-w2-q4 | 待重写 |
| h6-2027-01-14-english-vocab-keep-w2 | h6-2027-01-14-english-vocab-keep-w2-q5 | 待重写 |
| h6-2027-04-17-english-reading-keep-w15 | h6-2027-04-17-english-reading-keep-w15-q1 | 待重写 |
| h6-2027-04-17-english-reading-keep-w15 | h6-2027-04-17-english-reading-keep-w15-q2 | 待重写 |
| h6-2027-04-17-english-reading-keep-w15 | h6-2027-04-17-english-reading-keep-w15-q5 | 待重写 |
| h6-2027-01-29-english-136-r2 | h6-2027-01-29-english-136-r2-q5 | 待重写 |
| h6-2027-03-04-cpp-keep-w9 | h6-2027-03-04-cpp-keep-w9-q1 | 待重写 |
| h6-2027-03-04-cpp-keep-w9 | h6-2027-03-04-cpp-keep-w9-q2 | 待重写 |
| h6-2027-03-04-cpp-keep-w9 | h6-2027-03-04-cpp-keep-w9-q3 | 待重写 |
| h6-2027-03-04-cpp-keep-w9 | h6-2027-03-04-cpp-keep-w9-q4 | 待重写 |
| h6-2027-03-04-cpp-keep-w9 | h6-2027-03-04-cpp-keep-w9-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-069.json | cpp-069-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-069.json | cpp-069-q2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-069.json | cpp-069-a2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-069.json | cpp-069-a3 | 待重写 |
| h6-2027-01-21-math-005-r2 | h6-2027-01-21-math-005-r2-q1 | 待重写 |
| h6-2027-01-21-math-005-r2 | h6-2027-01-21-math-005-r2-q2 | 待重写 |
| h6-2027-01-21-math-005-r2 | h6-2027-01-21-math-005-r2-q4 | 待重写 |
| drafts/quiz-rework/math/math-008.json | math-008-q1 | 待重写 |
| drafts/quiz-rework/math/math-008.json | math-008-a1 | 待重写 |
| drafts/quiz-rework/math/math-008.json | math-008-a3 | 待重写 |
| drafts/quiz-rework/math/math-008.json | math-008-c2 | 待重写 |
| h6-2027-06-23-math-014-r2 | h6-2027-06-23-math-014-r2-q3 | 待重写 |
| h6-2027-06-23-math-014-r2 | h6-2027-06-23-math-014-r2-q4 | 待重写 |
| h6-2027-06-23-math-014-r2 | h6-2027-06-23-math-014-r2-q5 | 待重写 |
| drafts/quiz-rework/math/math-033.json | math-033-q1 | 待重写 |
| drafts/quiz-rework/math/math-033.json | math-033-q2 | 待重写 |
| drafts/quiz-rework/math/math-033.json | math-033-c1 | 待重写 |
| drafts/quiz-rework/math/math-033.json | math-033-c2 | 待重写 |
| drafts/quiz-rework/math/math-033.json | math-033-c3 | 待重写 |
| h6-2026-12-16-math-038-s0 | h6-2026-12-16-math-038-s0-q1 | 待重写 |
| h6-2026-12-16-math-038-s0 | h6-2026-12-16-math-038-s0-q2 | 待重写 |
| h6-2026-12-16-math-038-s0 | h6-2026-12-16-math-038-s0-q3 | 待重写 |
| h6-2026-12-16-math-038-s0 | h6-2026-12-16-math-038-s0-q4 | 待重写 |
| h6-2026-12-16-math-038-s0 | h6-2026-12-16-math-038-s0-q5 | 待重写 |
| h6-2027-04-11-math-053-r2 | h6-2027-04-11-math-053-r2-q3 | 待重写 |
| drafts/quiz-rework/math/math-058.json | math-058-q1 | 待重写 |
| h6-2027-02-08-math-063-s0 | h6-2027-02-08-math-063-s0-q5 | 待重写 |
| h6-2027-02-03-cs-088-s0 | h6-2027-02-03-cs-088-s0-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-097.json | cs-097-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-097.json | cs-097-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-097.json | cs-097-c3 | 待重写 |
| h6-2027-05-07-co-keep-w18 | h6-2027-05-07-co-keep-w18-q1 | 待重写 |
| h6-2027-05-07-co-keep-w18 | h6-2027-05-07-co-keep-w18-q2 | 待重写 |
| h6-2027-05-07-co-keep-w18 | h6-2027-05-07-co-keep-w18-q3 | 待重写 |
| h6-2027-05-07-co-keep-w18 | h6-2027-05-07-co-keep-w18-q4 | 待重写 |
| h6-2027-05-07-co-keep-w18 | h6-2027-05-07-co-keep-w18-q5 | 待重写 |
| h6-2027-02-15-cs-103-r2 | h6-2027-02-15-cs-103-r2-q1 | 待重写 |
| h6-2027-02-15-cs-103-r2 | h6-2027-02-15-cs-103-r2-q3 | 待重写 |
| h6-2027-02-15-cs-103-r2 | h6-2027-02-15-cs-103-r2-q4 | 待重写 |
| h6-2027-02-11-cs-110-s0 | h6-2027-02-11-cs-110-s0-q1 | 待重写 |
| h6-2027-02-11-cs-110-s0 | h6-2027-02-11-cs-110-s0-q3 | 待重写 |
| h6-2027-06-11-net-keep-w23 | h6-2027-06-11-net-keep-w23-q2 | 待重写 |
| h6-2027-06-11-net-keep-w23 | h6-2027-06-11-net-keep-w23-q4 | 待重写 |
| drafts/quiz-rework/cs/cs-122.json | cs-122-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-122.json | cs-122-c1 | 待重写 |
| drafts/quiz-rework/cs/cs-122.json | cs-122-c3 | 待重写 |
| h6-2026-12-25-cs-125-s0 | h6-2026-12-25-cs-125-s0-q1 | 待重写 |
| h6-2026-12-25-cs-125-s0 | h6-2026-12-25-cs-125-s0-q2 | 待重写 |
| h6-2026-12-25-cs-125-s0 | h6-2026-12-25-cs-125-s0-q3 | 待重写 |
| h6-2026-12-25-cs-125-s0 | h6-2026-12-25-cs-125-s0-q4 | 待重写 |
| h6-2027-01-24-english-vocab-keep-w3 | h6-2027-01-24-english-vocab-keep-w3-q1 | 待重写 |
| h6-2027-01-24-english-vocab-keep-w3 | h6-2027-01-24-english-vocab-keep-w3-q2 | 待重写 |
| h6-2027-01-24-english-vocab-keep-w3 | h6-2027-01-24-english-vocab-keep-w3-q3 | 待重写 |
| h6-2027-01-24-english-vocab-keep-w3 | h6-2027-01-24-english-vocab-keep-w3-q4 | 待重写 |
| h6-2027-01-24-english-vocab-keep-w3 | h6-2027-01-24-english-vocab-keep-w3-q5 | 待重写 |
| h6-2027-04-24-english-reading-keep-w16 | h6-2027-04-24-english-reading-keep-w16-q1 | 待重写 |
| h6-2027-04-24-english-reading-keep-w16 | h6-2027-04-24-english-reading-keep-w16-q4 | 待重写 |
| h6-2027-04-24-english-reading-keep-w16 | h6-2027-04-24-english-reading-keep-w16-q5 | 待重写 |
| h6-2027-03-18-cpp-keep-w11 | h6-2027-03-18-cpp-keep-w11-q1 | 待重写 |
| h6-2027-03-18-cpp-keep-w11 | h6-2027-03-18-cpp-keep-w11-q2 | 待重写 |
| h6-2027-03-18-cpp-keep-w11 | h6-2027-03-18-cpp-keep-w11-q3 | 待重写 |
| h6-2027-03-18-cpp-keep-w11 | h6-2027-03-18-cpp-keep-w11-q4 | 待重写 |
| h6-2027-03-18-cpp-keep-w11 | h6-2027-03-18-cpp-keep-w11-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-070.json | cpp-070-q1 | 待重写 |
| h6-2026-11-13-cpp-073-s0 | h6-2026-11-13-cpp-073-s0-q3 | 待重写 |
| h6-2026-11-01-math-006-s0 | h6-2026-11-01-math-006-s0-q1 | 待重写 |
| h6-2026-11-01-math-006-s0 | h6-2026-11-01-math-006-s0-q3 | 待重写 |
| h6-2026-11-01-math-006-s0 | h6-2026-11-01-math-006-s0-q4 | 待重写 |
| drafts/quiz-rework/math/math-009.json | math-009-q1 | 待重写 |
| drafts/quiz-rework/math/math-009.json | math-009-c2 | 待重写 |
| drafts/quiz-rework/math/math-034.json | math-034-q1 | 待重写 |
| drafts/quiz-rework/math/math-034.json | math-034-c1 | 待重写 |
| h6-2026-12-17-math-039-s0 | h6-2026-12-17-math-039-s0-q1 | 待重写 |
| h6-2026-12-17-math-039-s0 | h6-2026-12-17-math-039-s0-q2 | 待重写 |
| h6-2027-02-03-math-054-s0 | h6-2027-02-03-math-054-s0-q1 | 待重写 |
| drafts/quiz-rework/math/math-059.json | math-059-q1 | 待重写 |
| drafts/quiz-rework/math/math-059.json | math-059-q2 | 待重写 |
| h6-2027-03-22-cs-088-r2 | h6-2027-03-22-cs-088-r2-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-098.json | cs-098-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-098.json | cs-098-q2 | 待重写 |
| h6-2027-06-18-net-keep-w24 | h6-2027-06-18-net-keep-w24-q1 | 待重写 |
| h6-2027-06-18-net-keep-w24 | h6-2027-06-18-net-keep-w24-q2 | 待重写 |
| h6-2027-06-18-net-keep-w24 | h6-2027-06-18-net-keep-w24-q3 | 待重写 |
| h6-2027-06-18-net-keep-w24 | h6-2027-06-18-net-keep-w24-q4 | 待重写 |
| drafts/quiz-rework/cs/cs-123.json | cs-123-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-123.json | cs-123-q2 | 待重写 |
| h6-2026-12-26-cs-125-s1 | h6-2026-12-26-cs-125-s1-q2 | 待重写 |
| h6-2026-12-26-cs-125-s1 | h6-2026-12-26-cs-125-s1-q3 | 待重写 |
| h6-2026-12-26-cs-125-s1 | h6-2026-12-26-cs-125-s1-q4 | 待重写 |
| h6-2027-01-26-english-vocab-keep-w4 | h6-2027-01-26-english-vocab-keep-w4-q1 | 待重写 |
| h6-2027-01-26-english-vocab-keep-w4 | h6-2027-01-26-english-vocab-keep-w4-q2 | 待重写 |
| h6-2027-01-26-english-vocab-keep-w4 | h6-2027-01-26-english-vocab-keep-w4-q3 | 待重写 |
| h6-2027-01-26-english-vocab-keep-w4 | h6-2027-01-26-english-vocab-keep-w4-q4 | 待重写 |
| h6-2027-01-26-english-vocab-keep-w4 | h6-2027-01-26-english-vocab-keep-w4-q5 | 待重写 |
| h6-2027-05-15-english-reading-keep-w19 | h6-2027-05-15-english-reading-keep-w19-q1 | 待重写 |
| h6-2027-03-24-cpp-keep-w12 | h6-2027-03-24-cpp-keep-w12-q2 | 待重写 |
| h6-2027-03-24-cpp-keep-w12 | h6-2027-03-24-cpp-keep-w12-q3 | 待重写 |
| h6-2027-03-24-cpp-keep-w12 | h6-2027-03-24-cpp-keep-w12-q4 | 待重写 |
| h6-2027-03-24-cpp-keep-w12 | h6-2027-03-24-cpp-keep-w12-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-q2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-a1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-a2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-a3 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-c1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-c2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-071.json | cpp-071-c3 | 待重写 |
| h6-2026-12-17-cpp-073-r2 | h6-2026-12-17-cpp-073-r2-q4 | 待重写 |
| h6-2027-02-12-math-006-r2 | h6-2027-02-12-math-006-r2-q1 | 待重写 |
| h6-2027-02-12-math-006-r2 | h6-2027-02-12-math-006-r2-q3 | 待重写 |
| drafts/quiz-rework/math/math-010.json | math-010-q1 | 待重写 |
| drafts/quiz-rework/math/math-010.json | math-010-q2 | 待重写 |
| drafts/quiz-rework/math/math-010.json | math-010-a4 | 待重写 |
| h6-2027-07-05-math-015-r2 | h6-2027-07-05-math-015-r2-q1 | 待重写 |
| h6-2027-07-05-math-015-r2 | h6-2027-07-05-math-015-r2-q2 | 待重写 |
| drafts/quiz-rework/math/math-035.json | math-035-q1 | 待重写 |
| drafts/quiz-rework/math/math-035.json | math-035-a1 | 待重写 |
| h6-2026-12-18-math-040-s0 | h6-2026-12-18-math-040-s0-q1 | 待重写 |
| h6-2026-12-18-math-040-s0 | h6-2026-12-18-math-040-s0-q2 | 待重写 |
| h6-2027-04-27-math-054-r2 | h6-2027-04-27-math-054-r2-q4 | 待重写 |
| drafts/quiz-rework/math/math-060.json | math-060-q1 | 待重写 |
| drafts/quiz-rework/math/math-060.json | math-060-q2 | 待重写 |
| drafts/quiz-rework/math/math-060.json | math-060-q3 | 待重写 |
| drafts/quiz-rework/math/math-060.json | math-060-c2 | 待重写 |
| h6-2027-02-09-math-064-s0 | h6-2027-02-09-math-064-s0-q1 | 待重写 |
| h6-2027-02-09-math-064-s0 | h6-2027-02-09-math-064-s0-q2 | 待重写 |
| h6-2027-02-09-math-064-s0 | h6-2027-02-09-math-064-s0-q3 | 待重写 |
| h6-2027-02-04-cs-089-s0 | h6-2027-02-04-cs-089-s0-q1 | 待重写 |
| h6-2027-02-04-cs-089-s0 | h6-2027-02-04-cs-089-s0-q2 | 待重写 |
| h6-2027-02-04-cs-089-s0 | h6-2027-02-04-cs-089-s0-q4 | 待重写 |
| h6-2027-06-09-co-keep-w23 | h6-2027-06-09-co-keep-w23-q1 | 待重写 |
| h6-2027-06-09-co-keep-w23 | h6-2027-06-09-co-keep-w23-q2 | 待重写 |
| h6-2027-06-09-co-keep-w23 | h6-2027-06-09-co-keep-w23-q3 | 待重写 |
| h6-2027-06-09-co-keep-w23 | h6-2027-06-09-co-keep-w23-q4 | 待重写 |
| drafts/quiz-rework/cs/cs-099.json | cs-099-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-099.json | cs-099-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-099.json | cs-099-a4 | 待重写 |
| h6-2026-12-12-cs-104-s1 | h6-2026-12-12-cs-104-s1-q1 | 待重写 |
| h6-2026-12-12-cs-104-s1 | h6-2026-12-12-cs-104-s1-q2 | 待重写 |
| h6-2026-12-12-cs-104-s1 | h6-2026-12-12-cs-104-s1-q3 | 待重写 |
| h6-2027-02-12-cs-111-s0 | h6-2027-02-12-cs-111-s0-q1 | 待重写 |
| h6-2027-02-12-cs-111-s0 | h6-2027-02-12-cs-111-s0-q3 | 待重写 |
| h6-2027-06-22-net-keep-w25 | h6-2027-06-22-net-keep-w25-q3 | 待重写 |
| h6-2027-06-22-net-keep-w25 | h6-2027-06-22-net-keep-w25-q4 | 待重写 |
| drafts/quiz-rework/cs/cs-124.json | cs-124-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-124.json | cs-124-a4 | 待重写 |
| h6-2027-02-16-cs-125-r2 | h6-2027-02-16-cs-125-r2-q3 | 待重写 |
| h6-2027-02-01-english-vocab-keep-w5 | h6-2027-02-01-english-vocab-keep-w5-q1 | 待重写 |
| h6-2027-02-01-english-vocab-keep-w5 | h6-2027-02-01-english-vocab-keep-w5-q2 | 待重写 |
| h6-2027-02-01-english-vocab-keep-w5 | h6-2027-02-01-english-vocab-keep-w5-q5 | 待重写 |
| h6-2027-05-30-english-reading-keep-w21 | h6-2027-05-30-english-reading-keep-w21-q1 | 待重写 |
| h6-2027-05-30-english-reading-keep-w21 | h6-2027-05-30-english-reading-keep-w21-q5 | 待重写 |
| h6-2027-04-10-cpp-keep-w14 | h6-2027-04-10-cpp-keep-w14-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-072.json | cpp-072-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-072.json | cpp-072-a1 | 待重写 |
| h6-2026-11-19-cpp-074-s0 | h6-2026-11-19-cpp-074-s0-q5 | 待重写 |
| h6-2026-11-03-math-007-s0 | h6-2026-11-03-math-007-s0-q1 | 待重写 |
| h6-2026-11-03-math-007-s0 | h6-2026-11-03-math-007-s0-q2 | 待重写 |
| h6-2026-11-03-math-007-s0 | h6-2026-11-03-math-007-s0-q3 | 待重写 |
| h6-2026-11-03-math-007-s0 | h6-2026-11-03-math-007-s0-q4 | 待重写 |
| h6-2026-11-03-math-007-s0 | h6-2026-11-03-math-007-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-011.json | math-011-q1 | 待重写 |
| drafts/quiz-rework/math/math-011.json | math-011-q2 | 待重写 |
| drafts/quiz-rework/math/math-011.json | math-011-q3 | 待重写 |
| drafts/quiz-rework/math/math-011.json | math-011-a1 | 待重写 |
| drafts/quiz-rework/math/math-011.json | math-011-a2 | 待重写 |
| drafts/quiz-rework/math/math-011.json | math-011-a3 | 待重写 |
| drafts/quiz-rework/math/math-011.json | math-011-c3 | 待重写 |
| h6-2026-11-20-math-016-s0 | h6-2026-11-20-math-016-s0-q1 | 待重写 |
| h6-2026-11-20-math-016-s0 | h6-2026-11-20-math-016-s0-q2 | 待重写 |
| h6-2026-11-20-math-016-s0 | h6-2026-11-20-math-016-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-q1 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-q2 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-q3 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-a1 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-a2 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-a3 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-a4 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-c1 | 待重写 |
| drafts/quiz-rework/math/math-036.json | math-036-c2 | 待重写 |
| h6-2026-12-19-math-041-s0 | h6-2026-12-19-math-041-s0-q1 | 待重写 |
| h6-2026-12-19-math-041-s0 | h6-2026-12-19-math-041-s0-q2 | 待重写 |
| h6-2026-12-19-math-041-s0 | h6-2026-12-19-math-041-s0-q5 | 待重写 |
| h6-2027-02-04-math-055-s0 | h6-2027-02-04-math-055-s0-q1 | 待重写 |
| h6-2027-02-04-math-055-s0 | h6-2027-02-04-math-055-s0-q2 | 待重写 |
| h6-2027-02-04-math-055-s0 | h6-2027-02-04-math-055-s0-q3 | 待重写 |
| h6-2027-02-04-math-055-s0 | h6-2027-02-04-math-055-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-061.json | math-061-q1 | 待重写 |
| drafts/quiz-rework/math/math-061.json | math-061-q2 | 待重写 |
| drafts/quiz-rework/math/math-061.json | math-061-q3 | 待重写 |
| drafts/quiz-rework/math/math-061.json | math-061-a3 | 待重写 |
| drafts/quiz-rework/math/math-061.json | math-061-c1 | 待重写 |
| h6-2027-04-28-math-064-r2 | h6-2027-04-28-math-064-r2-q1 | 待重写 |
| h6-2027-04-28-math-064-r2 | h6-2027-04-28-math-064-r2-q2 | 待重写 |
| h6-2027-04-28-math-064-r2 | h6-2027-04-28-math-064-r2-q3 | 待重写 |
| h6-2027-04-28-math-064-r2 | h6-2027-04-28-math-064-r2-q5 | 待重写 |
| h6-2027-03-25-cs-089-r2 | h6-2027-03-25-cs-089-r2-q4 | 待重写 |
| h6-2027-03-25-cs-089-r2 | h6-2027-03-25-cs-089-r2-q5 | 待重写 |
| h6-2027-06-27-co-keep-w25 | h6-2027-06-27-co-keep-w25-q1 | 待重写 |
| h6-2027-06-27-co-keep-w25 | h6-2027-06-27-co-keep-w25-q2 | 待重写 |
| h6-2027-06-27-co-keep-w25 | h6-2027-06-27-co-keep-w25-q3 | 待重写 |
| h6-2027-06-27-co-keep-w25 | h6-2027-06-27-co-keep-w25-q4 | 待重写 |
| h6-2027-06-27-co-keep-w25 | h6-2027-06-27-co-keep-w25-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-100.json | cs-100-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-100.json | cs-100-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-100.json | cs-100-q3 | 待重写 |
| drafts/quiz-rework/cs/cs-100.json | cs-100-a4 | 待重写 |
| h6-2026-12-13-cs-104-s2 | h6-2026-12-13-cs-104-s2-q1 | 待重写 |
| h6-2026-12-13-cs-104-s2 | h6-2026-12-13-cs-104-s2-q2 | 待重写 |
| h6-2026-12-13-cs-104-s2 | h6-2026-12-13-cs-104-s2-q3 | 待重写 |
| h6-2026-12-13-cs-104-s2 | h6-2026-12-13-cs-104-s2-q4 | 待重写 |
| h6-2026-12-13-cs-104-s2 | h6-2026-12-13-cs-104-s2-q5 | 待重写 |
| h6-2027-03-17-cs-111-r2 | h6-2027-03-17-cs-111-r2-q1 | 待重写 |
| h6-2027-03-17-cs-111-r2 | h6-2027-03-17-cs-111-r2-q2 | 待重写 |
| h6-2027-03-17-cs-111-r2 | h6-2027-03-17-cs-111-r2-q3 | 待重写 |
| h6-2027-03-17-cs-111-r2 | h6-2027-03-17-cs-111-r2-q4 | 待重写 |
| h6-2027-03-17-cs-111-r2 | h6-2027-03-17-cs-111-r2-q5 | 待重写 |
| r6-2026-10-20-cs-118 | r6-2026-10-20-cs-118-q1 | 待重写 |
| r6-2026-10-20-cs-118 | r6-2026-10-20-cs-118-q2 | 待重写 |
| r6-2026-10-20-cs-118 | r6-2026-10-20-cs-118-q3 | 待重写 |
| r6-2026-10-20-cs-118 | r6-2026-10-20-cs-118-q4 | 待重写 |
| r6-2026-10-20-cs-118 | r6-2026-10-20-cs-118-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-125.json | cs-125-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-125.json | cs-125-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-125.json | cs-125-q3 | 待重写 |
| drafts/quiz-rework/cs/cs-125.json | cs-125-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-125.json | cs-125-a4 | 待重写 |
| drafts/quiz-rework/cs/cs-125.json | cs-125-c1 | 待重写 |
| drafts/quiz-rework/cs/cs-125.json | cs-125-c3 | 待重写 |
| h6-2026-12-27-cs-126-s0 | h6-2026-12-27-cs-126-s0-q1 | 待重写 |
| h6-2026-12-27-cs-126-s0 | h6-2026-12-27-cs-126-s0-q2 | 待重写 |
| h6-2026-12-27-cs-126-s0 | h6-2026-12-27-cs-126-s0-q3 | 待重写 |
| h6-2026-12-27-cs-126-s0 | h6-2026-12-27-cs-126-s0-q4 | 待重写 |
| h6-2026-12-27-cs-126-s0 | h6-2026-12-27-cs-126-s0-q5 | 待重写 |
| h6-2027-02-10-english-vocab-keep-w6 | h6-2027-02-10-english-vocab-keep-w6-q1 | 待重写 |
| h6-2027-02-10-english-vocab-keep-w6 | h6-2027-02-10-english-vocab-keep-w6-q2 | 待重写 |
| h6-2027-02-10-english-vocab-keep-w6 | h6-2027-02-10-english-vocab-keep-w6-q3 | 待重写 |
| h6-2027-02-10-english-vocab-keep-w6 | h6-2027-02-10-english-vocab-keep-w6-q4 | 待重写 |
| h6-2027-02-10-english-vocab-keep-w6 | h6-2027-02-10-english-vocab-keep-w6-q5 | 待重写 |
| h6-2027-06-05-english-reading-keep-w22 | h6-2027-06-05-english-reading-keep-w22-q1 | 待重写 |
| h6-2027-06-05-english-reading-keep-w22 | h6-2027-06-05-english-reading-keep-w22-q2 | 待重写 |
| h6-2027-06-05-english-reading-keep-w22 | h6-2027-06-05-english-reading-keep-w22-q3 | 待重写 |
| h6-2027-06-05-english-reading-keep-w22 | h6-2027-06-05-english-reading-keep-w22-q4 | 待重写 |
| h6-2027-06-05-english-reading-keep-w22 | h6-2027-06-05-english-reading-keep-w22-q5 | 待重写 |
| h6-2027-01-31-english-138-r2 | h6-2027-01-31-english-138-r2-q1 | 待重写 |
| h6-2027-01-31-english-138-r2 | h6-2027-01-31-english-138-r2-q2 | 待重写 |
| h6-2027-01-31-english-138-r2 | h6-2027-01-31-english-138-r2-q3 | 待重写 |
| h6-2027-01-31-english-138-r2 | h6-2027-01-31-english-138-r2-q5 | 待重写 |
| h6-2027-04-13-cpp-keep-w15 | h6-2027-04-13-cpp-keep-w15-q1 | 待重写 |
| h6-2027-04-13-cpp-keep-w15 | h6-2027-04-13-cpp-keep-w15-q2 | 待重写 |
| h6-2027-04-13-cpp-keep-w15 | h6-2027-04-13-cpp-keep-w15-q4 | 待重写 |
| h6-2027-04-13-cpp-keep-w15 | h6-2027-04-13-cpp-keep-w15-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-073.json | cpp-073-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-073.json | cpp-073-q2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-073.json | cpp-073-q3 | 待重写 |
| drafts/quiz-rework/cpp/cpp-073.json | cpp-073-a2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-073.json | cpp-073-a4 | 待重写 |
| h6-2026-12-18-cpp-074-r2 | h6-2026-12-18-cpp-074-r2-q3 | 待重写 |
| h6-2026-12-18-cpp-074-r2 | h6-2026-12-18-cpp-074-r2-q4 | 待重写 |
| h6-2027-03-19-math-007-r2 | h6-2027-03-19-math-007-r2-q1 | 待重写 |
| h6-2027-03-19-math-007-r2 | h6-2027-03-19-math-007-r2-q2 | 待重写 |
| h6-2027-03-19-math-007-r2 | h6-2027-03-19-math-007-r2-q3 | 待重写 |
| h6-2027-03-19-math-007-r2 | h6-2027-03-19-math-007-r2-q4 | 待重写 |
| drafts/quiz-rework/math/math-012.json | math-012-q1 | 待重写 |
| drafts/quiz-rework/math/math-012.json | math-012-q2 | 待重写 |
| drafts/quiz-rework/math/math-012.json | math-012-q3 | 待重写 |
| drafts/quiz-rework/math/math-012.json | math-012-a1 | 待重写 |
| drafts/quiz-rework/math/math-012.json | math-012-a2 | 待重写 |
| h6-2026-11-21-math-017-s0 | h6-2026-11-21-math-017-s0-q1 | 待重写 |
| h6-2026-11-21-math-017-s0 | h6-2026-11-21-math-017-s0-q2 | 待重写 |
| h6-2026-11-21-math-017-s0 | h6-2026-11-21-math-017-s0-q4 | 待重写 |
| h6-2026-11-21-math-017-s0 | h6-2026-11-21-math-017-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-037.json | math-037-q1 | 待重写 |
| drafts/quiz-rework/math/math-037.json | math-037-q2 | 待重写 |
| drafts/quiz-rework/math/math-037.json | math-037-a1 | 待重写 |
| h6-2026-12-20-math-042-s0 | h6-2026-12-20-math-042-s0-q1 | 待重写 |
| h6-2026-12-20-math-042-s0 | h6-2026-12-20-math-042-s0-q4 | 待重写 |
| h6-2026-12-20-math-042-s0 | h6-2026-12-20-math-042-s0-q5 | 待重写 |
| h6-2027-05-05-math-055-r2 | h6-2027-05-05-math-055-r2-q1 | 待重写 |
| h6-2027-05-05-math-055-r2 | h6-2027-05-05-math-055-r2-q2 | 待重写 |
| drafts/quiz-rework/math/math-062.json | math-062-q1 | 待重写 |
| drafts/quiz-rework/math/math-062.json | math-062-q2 | 待重写 |
| drafts/quiz-rework/math/math-062.json | math-062-c2 | 待重写 |
| h6-2027-02-10-math-065-s0 | h6-2027-02-10-math-065-s0-q1 | 待重写 |
| h6-2027-02-10-math-065-s0 | h6-2027-02-10-math-065-s0-q4 | 待重写 |
| h6-2027-02-10-math-065-s0 | h6-2027-02-10-math-065-s0-q5 | 待重写 |
| h6-2027-02-05-cs-090-s0 | h6-2027-02-05-cs-090-s0-q2 | 待重写 |
| h6-2027-02-05-cs-090-s0 | h6-2027-02-05-cs-090-s0-q3 | 待重写 |
| h6-2027-02-05-cs-090-s0 | h6-2027-02-05-cs-090-s0-q4 | 待重写 |
| h6-2027-06-28-co-keep-w26 | h6-2027-06-28-co-keep-w26-q1 | 待重写 |
| h6-2027-06-28-co-keep-w26 | h6-2027-06-28-co-keep-w26-q2 | 待重写 |
| h6-2027-06-28-co-keep-w26 | h6-2027-06-28-co-keep-w26-q3 | 待重写 |
| h6-2027-06-28-co-keep-w26 | h6-2027-06-28-co-keep-w26-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-101.json | cs-101-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-101.json | cs-101-q2 | 待重写 |
| h6-2026-12-14-cs-104-s3 | h6-2026-12-14-cs-104-s3-q1 | 待重写 |
| h6-2026-12-14-cs-104-s3 | h6-2026-12-14-cs-104-s3-q2 | 待重写 |
| h6-2026-12-14-cs-104-s3 | h6-2026-12-14-cs-104-s3-q3 | 待重写 |
| h6-2026-12-14-cs-104-s3 | h6-2026-12-14-cs-104-s3-q4 | 待重写 |
| h6-2027-02-13-cs-112-s0 | h6-2027-02-13-cs-112-s0-q1 | 待重写 |
| h6-2027-02-13-cs-112-s0 | h6-2027-02-13-cs-112-s0-q2 | 待重写 |
| h6-2027-02-13-cs-112-s0 | h6-2027-02-13-cs-112-s0-q3 | 待重写 |
| r6-2026-10-21-cs-118 | r6-2026-10-21-cs-118-q1 | 待重写 |
| r6-2026-10-21-cs-118 | r6-2026-10-21-cs-118-q2 | 待重写 |
| r6-2026-10-21-cs-118 | r6-2026-10-21-cs-118-q3 | 待重写 |
| r6-2026-10-21-cs-118 | r6-2026-10-21-cs-118-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-126.json | cs-126-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-126.json | cs-126-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-126.json | cs-126-a1 | 待重写 |
| h6-2027-02-25-cs-126-r2 | h6-2027-02-25-cs-126-r2-q1 | 待重写 |
| h6-2027-02-25-cs-126-r2 | h6-2027-02-25-cs-126-r2-q2 | 待重写 |
| h6-2027-02-25-cs-126-r2 | h6-2027-02-25-cs-126-r2-q4 | 待重写 |
| h6-2027-02-19-english-vocab-keep-w7 | h6-2027-02-19-english-vocab-keep-w7-q1 | 待重写 |
| h6-2027-02-19-english-vocab-keep-w7 | h6-2027-02-19-english-vocab-keep-w7-q2 | 待重写 |
| h6-2027-02-19-english-vocab-keep-w7 | h6-2027-02-19-english-vocab-keep-w7-q3 | 待重写 |
| h6-2027-02-19-english-vocab-keep-w7 | h6-2027-02-19-english-vocab-keep-w7-q4 | 待重写 |
| h6-2027-02-19-english-vocab-keep-w7 | h6-2027-02-19-english-vocab-keep-w7-q5 | 待重写 |
| h6-2027-06-08-english-reading-keep-w23 | h6-2027-06-08-english-reading-keep-w23-q5 | 待重写 |
| h6-2026-12-09-english-139-s0 | h6-2026-12-09-english-139-s0-q5 | 待重写 |
| h6-2027-04-22-cpp-keep-w16 | h6-2027-04-22-cpp-keep-w16-q1 | 待重写 |
| h6-2027-04-22-cpp-keep-w16 | h6-2027-04-22-cpp-keep-w16-q2 | 待重写 |
| h6-2027-04-22-cpp-keep-w16 | h6-2027-04-22-cpp-keep-w16-q3 | 待重写 |
| h6-2027-04-22-cpp-keep-w16 | h6-2027-04-22-cpp-keep-w16-q4 | 待重写 |
| h6-2027-04-22-cpp-keep-w16 | h6-2027-04-22-cpp-keep-w16-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-074.json | cpp-074-c3 | 待重写 |
| h6-2026-11-20-cpp-075-s0 | h6-2026-11-20-cpp-075-s0-q1 | 待重写 |
| h6-2026-11-20-cpp-075-s0 | h6-2026-11-20-cpp-075-s0-q3 | 待重写 |
| h6-2026-11-20-cpp-075-s0 | h6-2026-11-20-cpp-075-s0-q5 | 待重写 |
| h6-2026-11-06-math-008-s0 | h6-2026-11-06-math-008-s0-q1 | 待重写 |
| h6-2026-11-06-math-008-s0 | h6-2026-11-06-math-008-s0-q2 | 待重写 |
| h6-2026-11-06-math-008-s0 | h6-2026-11-06-math-008-s0-q3 | 待重写 |
| h6-2026-11-06-math-008-s0 | h6-2026-11-06-math-008-s0-q4 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-q1 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-q2 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-a1 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-a2 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-a3 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-a4 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-c1 | 待重写 |
| drafts/quiz-rework/math/math-013.json | math-013-c3 | 待重写 |
| h6-2026-11-22-math-018-s0 | h6-2026-11-22-math-018-s0-q1 | 待重写 |
| h6-2026-11-22-math-018-s0 | h6-2026-11-22-math-018-s0-q2 | 待重写 |
| h6-2026-11-22-math-018-s0 | h6-2026-11-22-math-018-s0-q3 | 待重写 |
| h6-2026-11-22-math-018-s0 | h6-2026-11-22-math-018-s0-q4 | 待重写 |
| drafts/quiz-rework/math/math-038.json | math-038-q1 | 待重写 |
| drafts/quiz-rework/math/math-038.json | math-038-q2 | 待重写 |
| drafts/quiz-rework/math/math-038.json | math-038-c3 | 待重写 |
| h6-2026-12-21-math-043-s0 | h6-2026-12-21-math-043-s0-q2 | 待重写 |
| h6-2027-02-05-math-056-s0 | h6-2027-02-05-math-056-s0-q1 | 待重写 |
| h6-2027-02-05-math-056-s0 | h6-2027-02-05-math-056-s0-q3 | 待重写 |
| drafts/quiz-rework/math/math-063.json | math-063-q1 | 待重写 |
| drafts/quiz-rework/math/math-063.json | math-063-q2 | 待重写 |
| drafts/quiz-rework/math/math-063.json | math-063-a1 | 待重写 |
| drafts/quiz-rework/math/math-063.json | math-063-c1 | 待重写 |
| h6-2027-05-06-math-065-r2 | h6-2027-05-06-math-065-r2-q4 | 待重写 |
| h6-2027-05-06-math-065-r2 | h6-2027-05-06-math-065-r2-q5 | 待重写 |
| h6-2027-04-08-cs-090-r2 | h6-2027-04-08-cs-090-r2-q1 | 待重写 |
| h6-2027-04-08-cs-090-r2 | h6-2027-04-08-cs-090-r2-q3 | 待重写 |
| r6-2026-10-18-cs-097 | r6-2026-10-18-cs-097-q1 | 待重写 |
| r6-2026-10-18-cs-097 | r6-2026-10-18-cs-097-q2 | 待重写 |
| r6-2026-10-18-cs-097 | r6-2026-10-18-cs-097-q3 | 待重写 |
| r6-2026-10-18-cs-097 | r6-2026-10-18-cs-097-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-102.json | cs-102-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-102.json | cs-102-q2 | 待重写 |
| h6-2027-02-24-cs-104-r2 | h6-2027-02-24-cs-104-r2-q1 | 待重写 |
| h6-2027-02-24-cs-104-r2 | h6-2027-02-24-cs-104-r2-q3 | 待重写 |
| h6-2027-02-24-cs-104-r2 | h6-2027-02-24-cs-104-r2-q5 | 待重写 |
| h6-2027-03-23-cs-112-r2 | h6-2027-03-23-cs-112-r2-q2 | 待重写 |
| h6-2027-03-23-cs-112-r2 | h6-2027-03-23-cs-112-r2-q5 | 待重写 |
| h6-2026-11-04-cs-119-s0 | h6-2026-11-04-cs-119-s0-q1 | 待重写 |
| h6-2026-11-04-cs-119-s0 | h6-2026-11-04-cs-119-s0-q3 | 待重写 |
| h6-2026-11-04-cs-119-s0 | h6-2026-11-04-cs-119-s0-q4 | 待重写 |
| h6-2026-11-04-cs-119-s0 | h6-2026-11-04-cs-119-s0-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-127.json | cs-127-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-127.json | cs-127-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-127.json | cs-127-a3 | 待重写 |
| drafts/quiz-rework/cs/cs-127.json | cs-127-c1 | 待重写 |
| drafts/quiz-rework/cs/cs-127.json | cs-127-c2 | 待重写 |
| h6-2027-02-28-english-vocab-keep-w8 | h6-2027-02-28-english-vocab-keep-w8-q1 | 待重写 |
| h6-2027-02-28-english-vocab-keep-w8 | h6-2027-02-28-english-vocab-keep-w8-q3 | 待重写 |
| h6-2027-02-28-english-vocab-keep-w8 | h6-2027-02-28-english-vocab-keep-w8-q4 | 待重写 |
| h6-2027-02-28-english-vocab-keep-w8 | h6-2027-02-28-english-vocab-keep-w8-q5 | 待重写 |
| h6-2027-06-14-english-reading-keep-w24 | h6-2027-06-14-english-reading-keep-w24-q1 | 待重写 |
| h6-2027-06-14-english-reading-keep-w24 | h6-2027-06-14-english-reading-keep-w24-q4 | 待重写 |
| h6-2027-06-14-english-reading-keep-w24 | h6-2027-06-14-english-reading-keep-w24-q5 | 待重写 |
| h6-2027-02-02-english-139-r2 | h6-2027-02-02-english-139-r2-q5 | 待重写 |
| h6-2027-05-03-cpp-keep-w18 | h6-2027-05-03-cpp-keep-w18-q1 | 待重写 |
| h6-2027-05-03-cpp-keep-w18 | h6-2027-05-03-cpp-keep-w18-q2 | 待重写 |
| h6-2027-05-03-cpp-keep-w18 | h6-2027-05-03-cpp-keep-w18-q3 | 待重写 |
| h6-2027-05-03-cpp-keep-w18 | h6-2027-05-03-cpp-keep-w18-q4 | 待重写 |
| h6-2027-05-03-cpp-keep-w18 | h6-2027-05-03-cpp-keep-w18-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-075.json | cpp-075-q1 | 待重写 |
| h6-2026-12-19-cpp-075-r2 | h6-2026-12-19-cpp-075-r2-q5 | 待重写 |
| h6-2027-04-04-math-008-r2 | h6-2027-04-04-math-008-r2-q1 | 待重写 |
| h6-2027-04-04-math-008-r2 | h6-2027-04-04-math-008-r2-q2 | 待重写 |
| h6-2027-04-04-math-008-r2 | h6-2027-04-04-math-008-r2-q3 | 待重写 |
| drafts/quiz-rework/math/math-014.json | math-014-q1 | 待重写 |
| drafts/quiz-rework/math/math-014.json | math-014-q2 | 待重写 |
| drafts/quiz-rework/math/math-014.json | math-014-q3 | 待重写 |
| h6-2026-11-23-math-019-s0 | h6-2026-11-23-math-019-s0-q1 | 待重写 |
| h6-2026-11-23-math-019-s0 | h6-2026-11-23-math-019-s0-q2 | 待重写 |
| h6-2026-11-23-math-019-s0 | h6-2026-11-23-math-019-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-039.json | math-039-q1 | 待重写 |
| drafts/quiz-rework/math/math-039.json | math-039-q2 | 待重写 |
| drafts/quiz-rework/math/math-039.json | math-039-q3 | 待重写 |
| drafts/quiz-rework/math/math-039.json | math-039-a3 | 待重写 |
| drafts/quiz-rework/math/math-039.json | math-039-c2 | 待重写 |
| drafts/quiz-rework/math/math-039.json | math-039-c3 | 待重写 |
| h6-2026-12-22-math-044-s0 | h6-2026-12-22-math-044-s0-q3 | 待重写 |
| drafts/quiz-rework/math/math-064.json | math-064-q1 | 待重写 |
| h6-2027-02-11-math-066-s0 | h6-2027-02-11-math-066-s0-q1 | 待重写 |
| h6-2027-02-11-math-066-s0 | h6-2027-02-11-math-066-s0-q3 | 待重写 |
| r6-2026-10-19-cs-097 | r6-2026-10-19-cs-097-q1 | 待重写 |
| r6-2026-10-19-cs-097 | r6-2026-10-19-cs-097-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-103.json | cs-103-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-103.json | cs-103-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-103.json | cs-103-a2 | 待重写 |
| drafts/quiz-rework/cs/cs-103.json | cs-103-c2 | 待重写 |
| h6-2026-12-18-cs-105-s0 | h6-2026-12-18-cs-105-s0-q1 | 待重写 |
| h6-2026-12-18-cs-105-s0 | h6-2026-12-18-cs-105-s0-q3 | 待重写 |
| h6-2027-02-14-cs-113-s0 | h6-2027-02-14-cs-113-s0-q1 | 待重写 |
| h6-2027-02-14-cs-113-s0 | h6-2027-02-14-cs-113-s0-q2 | 待重写 |
| h6-2026-11-11-cs-119-s1 | h6-2026-11-11-cs-119-s1-q1 | 待重写 |
| h6-2026-11-11-cs-119-s1 | h6-2026-11-11-cs-119-s1-q2 | 待重写 |
| h6-2026-11-11-cs-119-s1 | h6-2026-11-11-cs-119-s1-q3 | 待重写 |
| h6-2026-11-11-cs-119-s1 | h6-2026-11-11-cs-119-s1-q4 | 待重写 |
| h6-2026-12-29-cs-127-s1 | h6-2026-12-29-cs-127-s1-q3 | 待重写 |
| drafts/quiz-rework/cs/cs-128.json | cs-128-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-128.json | cs-128-a2 | 待重写 |
| drafts/quiz-rework/cs/cs-128.json | cs-128-a3 | 待重写 |
| drafts/quiz-rework/cs/cs-128.json | cs-128-c3 | 待重写 |
| h6-2027-03-15-english-vocab-keep-w11 | h6-2027-03-15-english-vocab-keep-w11-q1 | 待重写 |
| h6-2027-03-15-english-vocab-keep-w11 | h6-2027-03-15-english-vocab-keep-w11-q2 | 待重写 |
| h6-2027-03-15-english-vocab-keep-w11 | h6-2027-03-15-english-vocab-keep-w11-q3 | 待重写 |
| h6-2027-03-15-english-vocab-keep-w11 | h6-2027-03-15-english-vocab-keep-w11-q4 | 待重写 |
| h6-2027-06-26-english-reading-keep-w25 | h6-2027-06-26-english-reading-keep-w25-q1 | 待重写 |
| h6-2027-06-26-english-reading-keep-w25 | h6-2027-06-26-english-reading-keep-w25-q2 | 待重写 |
| h6-2027-06-26-english-reading-keep-w25 | h6-2027-06-26-english-reading-keep-w25-q4 | 待重写 |
| h6-2027-06-26-english-reading-keep-w25 | h6-2027-06-26-english-reading-keep-w25-q5 | 待重写 |
| h6-2026-12-10-english-140-s0 | h6-2026-12-10-english-140-s0-q4 | 待重写 |
| h6-2027-05-12-cpp-keep-w19 | h6-2027-05-12-cpp-keep-w19-q2 | 待重写 |
| h6-2027-05-12-cpp-keep-w19 | h6-2027-05-12-cpp-keep-w19-q3 | 待重写 |
| h6-2027-05-12-cpp-keep-w19 | h6-2027-05-12-cpp-keep-w19-q4 | 待重写 |
| drafts/quiz-rework/cpp/cpp-076.json | cpp-076-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-076.json | cpp-076-q2 | 待重写 |
| h6-2026-11-26-cpp-076-s0 | h6-2026-11-26-cpp-076-s0-q1 | 待重写 |
| h6-2026-11-26-cpp-076-s0 | h6-2026-11-26-cpp-076-s0-q2 | 待重写 |
| h6-2026-11-26-cpp-076-s0 | h6-2026-11-26-cpp-076-s0-q4 | 待重写 |
| r6-2026-10-18-math-008 | r6-2026-10-18-math-008-q1 | 待重写 |
| r6-2026-10-18-math-008 | r6-2026-10-18-math-008-q2 | 待重写 |
| r6-2026-10-18-math-008 | r6-2026-10-18-math-008-q3 | 待重写 |
| r6-2026-10-18-math-008 | r6-2026-10-18-math-008-q5 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-q1 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-q2 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-q3 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-a1 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-a2 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-a3 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-a4 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-c2 | 待重写 |
| drafts/quiz-rework/math/math-015.json | math-015-c3 | 待重写 |
| h6-2026-11-24-math-020-s0 | h6-2026-11-24-math-020-s0-q1 | 待重写 |
| h6-2026-11-24-math-020-s0 | h6-2026-11-24-math-020-s0-q4 | 待重写 |
| h6-2026-11-24-math-020-s0 | h6-2026-11-24-math-020-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-040.json | math-040-q1 | 待重写 |
| drafts/quiz-rework/math/math-040.json | math-040-q2 | 待重写 |
| drafts/quiz-rework/math/math-040.json | math-040-q3 | 待重写 |
| drafts/quiz-rework/math/math-040.json | math-040-a1 | 待重写 |
| h6-2026-12-23-math-045-s0 | h6-2026-12-23-math-045-s0-q1 | 待重写 |
| h6-2026-12-23-math-045-s0 | h6-2026-12-23-math-045-s0-q2 | 待重写 |
| h6-2026-12-23-math-045-s0 | h6-2026-12-23-math-045-s0-q3 | 待重写 |
| h6-2027-01-29-math-057-s0 | h6-2027-01-29-math-057-s0-q1 | 待重写 |
| h6-2027-01-29-math-057-s0 | h6-2027-01-29-math-057-s0-q3 | 待重写 |
| h6-2027-01-29-math-057-s0 | h6-2027-01-29-math-057-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-065.json | math-065-q1 | 待重写 |
| drafts/quiz-rework/math/math-065.json | math-065-q2 | 待重写 |
| drafts/quiz-rework/math/math-065.json | math-065-a3 | 待重写 |
| drafts/quiz-rework/math/math-065.json | math-065-a4 | 待重写 |
| h6-2027-05-08-math-066-r2 | h6-2027-05-08-math-066-r2-q1 | 待重写 |
| h6-2027-05-08-math-066-r2 | h6-2027-05-08-math-066-r2-q2 | 待重写 |
| h6-2027-05-08-math-066-r2 | h6-2027-05-08-math-066-r2-q4 | 待重写 |
| h6-2027-05-08-math-066-r2 | h6-2027-05-08-math-066-r2-q5 | 待重写 |
| h6-2027-04-20-cs-091-r2 | h6-2027-04-20-cs-091-r2-q3 | 待重写 |
| h6-2027-04-20-cs-091-r2 | h6-2027-04-20-cs-091-r2-q5 | 待重写 |
| r6-2026-10-22-cs-097 | r6-2026-10-22-cs-097-q1 | 待重写 |
| r6-2026-10-22-cs-097 | r6-2026-10-22-cs-097-q2 | 待重写 |
| r6-2026-10-22-cs-097 | r6-2026-10-22-cs-097-q3 | 待重写 |
| r6-2026-10-22-cs-097 | r6-2026-10-22-cs-097-q4 | 待重写 |
| r6-2026-10-22-cs-097 | r6-2026-10-22-cs-097-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-q3 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-a2 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-a3 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-a4 | 待重写 |
| drafts/quiz-rework/cs/cs-104.json | cs-104-c1 | 待重写 |
| h6-2027-03-05-cs-105-r2 | h6-2027-03-05-cs-105-r2-q2 | 待重写 |
| h6-2027-03-05-cs-105-r2 | h6-2027-03-05-cs-105-r2-q3 | 待重写 |
| h6-2027-03-05-cs-105-r2 | h6-2027-03-05-cs-105-r2-q5 | 待重写 |
| h6-2027-03-26-cs-113-r2 | h6-2027-03-26-cs-113-r2-q5 | 待重写 |
| h6-2026-11-18-cs-119-s2 | h6-2026-11-18-cs-119-s2-q1 | 待重写 |
| h6-2026-11-18-cs-119-s2 | h6-2026-11-18-cs-119-s2-q2 | 待重写 |
| h6-2026-11-18-cs-119-s2 | h6-2026-11-18-cs-119-s2-q4 | 待重写 |
| h6-2026-11-18-cs-119-s2 | h6-2026-11-18-cs-119-s2-q5 | 待重写 |
| h6-2026-12-30-cs-127-s2 | h6-2026-12-30-cs-127-s2-q1 | 待重写 |
| h6-2026-12-30-cs-127-s2 | h6-2026-12-30-cs-127-s2-q3 | 待重写 |
| h6-2026-12-30-cs-127-s2 | h6-2026-12-30-cs-127-s2-q5 | 待重写 |
| drafts/quiz-rework/english/english-129.json | english-129-q1 | 待重写 |
| drafts/quiz-rework/english/english-129.json | english-129-q2 | 待重写 |
| drafts/quiz-rework/english/english-129.json | english-129-q3 | 待重写 |
| drafts/quiz-rework/english/english-129.json | english-129-a4 | 待重写 |
| h6-2027-03-27-english-vocab-keep-w12 | h6-2027-03-27-english-vocab-keep-w12-q1 | 待重写 |
| h6-2027-03-27-english-vocab-keep-w12 | h6-2027-03-27-english-vocab-keep-w12-q4 | 待重写 |
| h6-2027-03-27-english-vocab-keep-w12 | h6-2027-03-27-english-vocab-keep-w12-q5 | 待重写 |
| h6-2027-06-30-english-reading-keep-w26 | h6-2027-06-30-english-reading-keep-w26-q1 | 待重写 |
| h6-2027-06-30-english-reading-keep-w26 | h6-2027-06-30-english-reading-keep-w26-q5 | 待重写 |
| h6-2027-02-04-english-140-r2 | h6-2027-02-04-english-140-r2-q1 | 待重写 |
| h6-2027-02-04-english-140-r2 | h6-2027-02-04-english-140-r2-q5 | 待重写 |
| h6-2027-05-19-cpp-keep-w20 | h6-2027-05-19-cpp-keep-w20-q4 | 待重写 |
| h6-2027-05-19-cpp-keep-w20 | h6-2027-05-19-cpp-keep-w20-q5 | 待重写 |
| h6-2026-12-21-cpp-076-r2 | h6-2026-12-21-cpp-076-r2-q2 | 待重写 |
| h6-2026-12-21-cpp-076-r2 | h6-2026-12-21-cpp-076-r2-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-077.json | cpp-077-q2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-077.json | cpp-077-a3 | 待重写 |
| r6-2026-10-19-math-008 | r6-2026-10-19-math-008-q1 | 待重写 |
| r6-2026-10-19-math-008 | r6-2026-10-19-math-008-q2 | 待重写 |
| r6-2026-10-19-math-008 | r6-2026-10-19-math-008-q3 | 待重写 |
| r6-2026-10-19-math-008 | r6-2026-10-19-math-008-q4 | 待重写 |
| r6-2026-10-19-math-008 | r6-2026-10-19-math-008-q5 | 待重写 |
| drafts/quiz-rework/math/math-016.json | math-016-q1 | 待重写 |
| drafts/quiz-rework/math/math-016.json | math-016-q2 | 待重写 |
| drafts/quiz-rework/math/math-016.json | math-016-a3 | 待重写 |
| drafts/quiz-rework/math/math-016.json | math-016-c1 | 待重写 |
| drafts/quiz-rework/math/math-016.json | math-016-c3 | 待重写 |
| h6-2026-11-27-math-021-s0 | h6-2026-11-27-math-021-s0-q1 | 待重写 |
| h6-2026-11-27-math-021-s0 | h6-2026-11-27-math-021-s0-q2 | 待重写 |
| h6-2026-11-27-math-021-s0 | h6-2026-11-27-math-021-s0-q3 | 待重写 |
| h6-2026-11-27-math-021-s0 | h6-2026-11-27-math-021-s0-q4 | 待重写 |
| drafts/quiz-rework/math/math-041.json | math-041-q1 | 待重写 |
| drafts/quiz-rework/math/math-041.json | math-041-q2 | 待重写 |
| drafts/quiz-rework/math/math-041.json | math-041-a1 | 待重写 |
| drafts/quiz-rework/math/math-041.json | math-041-c3 | 待重写 |
| h6-2026-12-24-math-046-s0 | h6-2026-12-24-math-046-s0-q1 | 待重写 |
| h6-2026-12-24-math-046-s0 | h6-2026-12-24-math-046-s0-q5 | 待重写 |
| drafts/quiz-rework/math/math-066.json | math-066-q1 | 待重写 |
| h6-2027-01-25-cs-081-s0 | h6-2027-01-25-cs-081-s0-q1 | 待重写 |
| h6-2027-01-25-cs-081-s0 | h6-2027-01-25-cs-081-s0-q2 | 待重写 |
| h6-2027-01-25-cs-081-s0 | h6-2027-01-25-cs-081-s0-q4 | 待重写 |
| h6-2027-01-25-cs-081-s0 | h6-2027-01-25-cs-081-s0-q5 | 待重写 |
| h6-2027-02-07-cs-092-s0 | h6-2027-02-07-cs-092-s0-q1 | 待重写 |
| h6-2027-02-07-cs-092-s0 | h6-2027-02-07-cs-092-s0-q3 | 待重写 |
| h6-2027-02-07-cs-092-s0 | h6-2027-02-07-cs-092-s0-q4 | 待重写 |
| r6-2026-10-23-cs-097 | r6-2026-10-23-cs-097-q1 | 待重写 |
| r6-2026-10-23-cs-097 | r6-2026-10-23-cs-097-q2 | 待重写 |
| r6-2026-10-23-cs-097 | r6-2026-10-23-cs-097-q3 | 待重写 |
| r6-2026-10-23-cs-097 | r6-2026-10-23-cs-097-q4 | 待重写 |
| r6-2026-10-23-cs-097 | r6-2026-10-23-cs-097-q5 | 待重写 |
| drafts/quiz-rework/cs/cs-105.json | cs-105-q1 | 待重写 |
| drafts/quiz-rework/cs/cs-105.json | cs-105-q2 | 待重写 |
| drafts/quiz-rework/cs/cs-105.json | cs-105-a1 | 待重写 |
| drafts/quiz-rework/cs/cs-105.json | cs-105-c3 | 待重写 |
| h6-2026-12-19-cs-106-s0 | h6-2026-12-19-cs-106-s0-q1 | 待重写 |
| h6-2026-12-19-cs-106-s0 | h6-2026-12-19-cs-106-s0-q2 | 待重写 |
| h6-2026-12-19-cs-106-s0 | h6-2026-12-19-cs-106-s0-q3 | 待重写 |
| h6-2026-12-19-cs-106-s0 | h6-2026-12-19-cs-106-s0-q4 | 待重写 |
| h6-2026-12-19-cs-106-s0 | h6-2026-12-19-cs-106-s0-q5 | 待重写 |
| h6-2027-02-15-cs-114-s0 | h6-2027-02-15-cs-114-s0-q1 | 待重写 |
| h6-2027-02-15-cs-114-s0 | h6-2027-02-15-cs-114-s0-q3 | 待重写 |
| h6-2027-02-15-cs-114-s0 | h6-2027-02-15-cs-114-s0-q4 | 待重写 |
| h6-2027-02-15-cs-114-s0 | h6-2027-02-15-cs-114-s0-q5 | 待重写 |
| h6-2026-12-31-cs-127-s3 | h6-2026-12-31-cs-127-s3-q4 | 待重写 |
| h6-2026-12-31-cs-127-s3 | h6-2026-12-31-cs-127-s3-q5 | 待重写 |
| h6-2027-04-02-english-vocab-keep-w13 | h6-2027-04-02-english-vocab-keep-w13-q1 | 待重写 |
| h6-2027-04-02-english-vocab-keep-w13 | h6-2027-04-02-english-vocab-keep-w13-q2 | 待重写 |
| h6-2027-04-02-english-vocab-keep-w13 | h6-2027-04-02-english-vocab-keep-w13-q3 | 待重写 |
| h6-2027-04-02-english-vocab-keep-w13 | h6-2027-04-02-english-vocab-keep-w13-q4 | 待重写 |
| h6-2027-04-02-english-vocab-keep-w13 | h6-2027-04-02-english-vocab-keep-w13-q5 | 待重写 |
| drafts/quiz-rework/english/english-130.json | english-130-q1 | 待重写 |
| drafts/quiz-rework/english/english-130.json | english-130-q2 | 待重写 |
| h6-2026-11-05-english-131-s0 | h6-2026-11-05-english-131-s0-q1 | 待重写 |
| h6-2026-11-05-english-131-s0 | h6-2026-11-05-english-131-s0-q2 | 待重写 |
| h6-2026-11-05-english-131-s0 | h6-2026-11-05-english-131-s0-q3 | 待重写 |
| h6-2026-11-05-english-131-s0 | h6-2026-11-05-english-131-s0-q4 | 待重写 |
| h6-2026-11-05-english-131-s0 | h6-2026-11-05-english-131-s0-q5 | 待重写 |
| h6-2026-12-16-english-141-s0 | h6-2026-12-16-english-141-s0-q1 | 待重写 |
| h6-2026-12-16-english-141-s0 | h6-2026-12-16-english-141-s0-q2 | 待重写 |
| h6-2026-12-16-english-141-s0 | h6-2026-12-16-english-141-s0-q3 | 待重写 |
| h6-2026-12-16-english-141-s0 | h6-2026-12-16-english-141-s0-q5 | 待重写 |
| h6-2027-05-28-cpp-keep-w21 | h6-2027-05-28-cpp-keep-w21-q1 | 待重写 |
| h6-2027-05-28-cpp-keep-w21 | h6-2027-05-28-cpp-keep-w21-q2 | 待重写 |
| h6-2027-05-28-cpp-keep-w21 | h6-2027-05-28-cpp-keep-w21-q3 | 待重写 |
| h6-2027-05-28-cpp-keep-w21 | h6-2027-05-28-cpp-keep-w21-q4 | 待重写 |
| h6-2027-05-28-cpp-keep-w21 | h6-2027-05-28-cpp-keep-w21-q5 | 待重写 |
| h6-2026-11-27-cpp-077-s0 | h6-2026-11-27-cpp-077-s0-q1 | 待重写 |
| h6-2026-11-27-cpp-077-s0 | h6-2026-11-27-cpp-077-s0-q2 | 待重写 |
| h6-2026-11-27-cpp-077-s0 | h6-2026-11-27-cpp-077-s0-q3 | 待重写 |
| h6-2026-11-27-cpp-077-s0 | h6-2026-11-27-cpp-077-s0-q4 | 待重写 |
| h6-2026-11-27-cpp-077-s0 | h6-2026-11-27-cpp-077-s0-q5 | 待重写 |
| drafts/quiz-rework/cpp/cpp-078.json | cpp-078-q1 | 待重写 |
| drafts/quiz-rework/cpp/cpp-078.json | cpp-078-q2 | 待重写 |
| drafts/quiz-rework/cpp/cpp-078.json | cpp-078-q3 | 待重写 |

## 六、缺陷类型频次（阶段一 issueTypes）

| 缺陷类型 | 次数 |
|---|---:|
| 难度低于中等 | 559 |
| 定义原句识别 | 268 |
| 公式直接代入 | 166 |
| difficulty 标签已废止 | 104 |
| 难度接近中等下沿 | 61 |
| difficulty=1 已废止 | 59 |
| 干扰项错因质量偏弱 | 47 |
| 干扰项荒谬 | 41 |
| 槽位不符 | 38 |
| 低于中等难度 | 34 |
| 与兄弟卷同知识点重复 | 31 |
| 难度标签 difficulty=1 | 30 |
| 跨卷换皮重复 | 28 |
| 难度标签为 1 | 28 |
| 与兄弟卷换皮重复 | 26 |
| difficulty 标签偏低 | 25 |
| 难度处于中等下沿 | 25 |
| 与兄弟卷同构换皮 | 23 |
| 难度标签为已废止的 1 | 23 |
| 槽位偏低 | 22 |
| 同卷泄题 | 21 |
| 干扰项质量偏弱 | 21 |
| 标签与内容不一致 | 20 |
| 难度标签违规(difficulty=1 简单档) | 18 |
| 干扰项明显无关 | 17 |
| 多选正确项多为命题复述 | 15 |
| 学术错误 | 14 |
| 与同卷 q5 重复 | 14 |
| 只改数字 | 13 |
| 难度标签违规(difficulty=1 已废止) | 12 |
| 明显无关干扰项 | 12 |
| 与 q1 同族 | 12 |
| 干扰项一眼可辨 | 12 |
| difficulty 标签 1 | 11 |
| 任务粒度冲突 | 10 |
| difficulty 标签已废止（校验器 FAIL） | 10 |
| 正确项措辞偏长（轻度泄题） | 10 |
| 与兄弟卷同型 | 10 |
| 多选 3/4 正确项猜中率偏高 | 9 |
| 与同卷换皮重复 | 9 |
| 解析错因与选项值矛盾 | 9 |
| 难度标签与内容不一致 | 9 |
| 解析错因陈述与数值不符 | 9 |
| 概念清单式多选 | 9 |
| 标签偏低 | 8 |
| difficulty 标签为 1（_SPEC.md 已废止该档） | 8 |
| 三真一假的真值结构偏易猜 | 8 |
| 卷内重复 | 8 |
| 答案由措辞直接暴露 | 8 |
| 背表即可作答 | 8 |
| 选项长度泄题 | 8 |
| 多选错项固定在末位 | 8 |
| 答案由荒谬干扰项排除确定 | 8 |
| 答案由长度暴露 | 7 |
| 卷内泄题 | 7 |
| manifest difficulty 标签低于内容 | 7 |
| 新增思维要求不足 | 7 |
| 与兄弟卷同考点 | 7 |
| 正确项措辞偏长 | 6 |
| 简单槽位内容不足 | 6 |
| 干扰项强度偏弱 | 6 |
| difficulty 标签为 1 | 6 |
| 逐项独立判断、缺少整合 | 6 |
| 干扰项错因路径推不出该值 | 6 |
| manifest 难度标签为 1（简单档），须改为 2 | 6 |
| 猜中结构风险（3真1假） | 6 |
| 难度标签偏低 | 6 |
| 干扰项错因不可推导 | 6 |
| 跨卷换皮重复（仅换数值） | 6 |
| 干扰项含荒谬项（可排除法速答） | 6 |
| 与 q2 同族 | 6 |
| 素材重复 | 6 |
| 同卷重复 | 6 |
| 解析错因表述错误 | 6 |
| 干扰项错因与数值对不上 | 6 |
| 与本卷前四题重复 | 6 |
| 泛泛学习建议 | 5 |
| 答案由措辞暴露 | 5 |
| 机械单步运算 | 5 |
| 范围/任务粒度冲突 | 5 |
| 干扰项荒谬、无真实误解路径 | 5 |
| 解析错因与选项值不符 | 5 |
| 成员判断 | 5 |
| 与兄弟卷 net-keep-w13 换皮重复 | 5 |
| 与同卷 q5 答案重复（泄题） | 5 |
| 与同节点兄弟稿部分同构 | 5 |
| 跨稿内容重复 | 5 |
| 词缀义记忆 | 5 |
| 与 q4 同族 | 5 |
| 与知识点稿换皮重复 | 5 |
| 与兄弟卷同题重复 | 5 |
| 与二轮卷同考点换皮 | 5 |
| difficulty 标签与内容不符 | 4 |
| 难度标签偏高 | 4 |
| 机械匹配（题干即词表句直译） | 4 |
| 同构换皮 | 4 |
| 答案由长度与措辞暴露 | 4 |
| 结论原句识别 | 4 |
| 解析错因不成立 | 4 |
| 词义回忆式选义 | 4 |
| 解析错因表述不精确 | 4 |
| 语境推理缺失 | 4 |
| 机械套公式 | 4 |
| 非考研同型内容 | 4 |
| 无推理量 | 4 |
| 明显无关的干扰项 | 4 |
| 定义原句识别（背过词根即可作答） | 4 |
| 推理量偏低 | 4 |
| 题干直接给出中文义项 | 4 |
| 干扰项与正解语义距离过远（非细微错误） | 4 |
| 干扰项过于荒谬（可排除法速答） | 4 |
| 与 a1 同族 | 4 |
| 与兄弟稿换皮重复 | 4 |
| 与 q3 同族 | 4 |
| 与同卷 q1、q3 重复 | 4 |
| 同卷同型重复 | 4 |
| 干扰项错因不可达 | 4 |
| 难度标签可下调 | 4 |
| 题干自带待排除的误判方向 | 4 |
| 例句过短、判别量小 | 4 |
| 与兄弟卷 s0 同题型模板 | 4 |
| 干扰项明显不成立 | 4 |
| 词义直查（背过词即答） | 4 |
| 干扰项与语境无关联 | 4 |
| 目标词未被真正考查 | 4 |
| 标签与内容一致但低于门槛 | 4 |
| 槽位偏离 | 4 |
| 解析错因与数值不对应 | 4 |
| 概念清单式判断 | 4 |
| 无代码或数据支撑 | 4 |
| 解析有错（按 AUDIT_CRITERIA 第一节口径不计通过） | 3 |
| 错因与选项数值不匹配 | 3 |
| 定义级识别 | 3 |
| 干扰项明显与原文相反 | 3 |
| 与 q1 考点重复 | 3 |
| 干扰项偏弱 | 3 |
| 正确项偏长 | 3 |
| 定理直接复述 | 3 |
| 与 curriculum 节点 pitfall 同题 | 3 |
| 难度标签 difficulty=2 与内容判断一致 | 3 |
| 干扰项为荒谬项 | 3 |
| 答案在共享材料中逐字可见（待填句即词表原句） | 3 |
| difficulty 标签 1 已废止 | 3 |
| 无具体场景 | 3 |
| 无可执行片段 | 3 |
| 与同卷 q5 结论重复 | 3 |
| 定义原句识别（部分选项） | 3 |
| 规则原句识别 | 3 |
| 目标技能可被绕开 | 3 |
| 与同卷 q1、q2 重复 | 3 |
| 与知识点稿素材重复 | 3 |
| 答案错误 | 3 |
| 形式辨认 | 3 |
| 解析错因表述不严谨 | 3 |
| 卷内考点重复 | 3 |
| 干扰项错因推不出选项值 | 3 |
| difficulty=2 与实际不符 | 3 |
| 记忆复述 | 3 |
| 纯结论复述、无新增判断量 | 3 |
| 难度标签与内容一致地停留在中等档 | 3 |
| 与同卷 q3 重复 | 3 |
| 违反难度 1 废止 | 3 |
| 槽位要求未满足 | 3 |
| 干扰项错因表述不精确 | 3 |
| 与兄弟卷命题重复 | 3 |
| 构词法片段义识别 | 3 |
| 选项措辞暴露答案 | 3 |
| 标签与实际难度不一致 | 3 |
| 与同节点任务卷同构换皮 | 3 |
| 答案由选项括注直接暴露 | 3 |
| 情境不承载推理 | 2 |
| 答案下标错误 | 2 |
| 与 q2 同型 | 2 |
| 错因推不出所标值 | 2 |
| 难度标签与内容一致但低于门槛 | 2 |
| 错项双重错误过于明显 | 2 |
| 干扰项偏离真实误解 | 2 |
| 记忆直答 | 2 |
| 与 q3 考点重复 | 2 |
| 解析错因不能推出所给数值 | 2 |
| 错因表述不严谨 | 2 |
| 与 q5 选项重复 | 2 |
| 与 q3 换皮重复 | 2 |
| 无概念辨析 | 2 |
| 与 q5 重复 | 2 |
| 与任务性质不匹配 | 2 |
| 例句偏短 | 2 |
| 干扰项明显荒谬 | 2 |
| 定理清单复述 | 2 |
| 错误选项来源不可证 | 2 |
| 解析数值错误 | 2 |
| 干扰项同源 | 2 |
| 解析含位置指代 | 2 |
| 同卷换皮重复 | 2 |
| 正确项措辞不严谨 | 2 |
| 三个正确项为性质复述 | 2 |
| 两个错误项属明显无关的荒谬项，区分度不足 | 2 |
| 干扰项质量不足 | 2 |
| difficulty=1（_SPEC.md 已废止该档） | 2 |
| 背过词的成员判断 | 2 |
| 与考研同型题差距明显 | 2 |
| 成员判断式提问 | 2 |
| 术语原句识别 | 2 |
| 结论复述 | 2 |
| 接入层：difficulty=1 已被项目校验器判 FAIL | 2 |
| 难度标签偏低(difficulty=1 实际中等下限) | 2 |
| 选项内嵌解释文字（正确项措辞最完整，存在措辞暴露风险） | 2 |
| 无新增思维要求（复盘型题目） | 2 |
| 难度标签与内容不符 | 2 |
| 干扰项无可达致错路径 | 2 |
| difficulty 标签 1 偏低 | 2 |
| 与兄弟卷 cs-121-r2-q2 同域 | 2 |
| 题面深度偏浅 | 2 |
| 错误项质量偏低 | 2 |
| 干扰项同质易排除 | 2 |
| 难度标签为已废止的1 | 2 |
| 跨卷同考点重复 | 2 |
| 跨卷同型重复 | 2 |
| 跨轮换皮重复 | 2 |
| 单步读图可解 | 2 |
| 同卷同型 | 2 |
| 干扰项措辞可按形式排除 | 2 |
| 两题答案互为对方干扰项 | 2 |
| 接入后必错 | 2 |
| 与同卷 q5 考点重叠 | 2 |
| 与 q2 使用同一反例 | 2 |
| 解析有事实错误 | 2 |
| 与 q1 重复 | 2 |
| 与 a3 同族 | 2 |
| 未增加新思维要求 | 2 |
| 与同卷同型重复 | 2 |
| 题面条件不足 | 2 |
| 与同卷 q1 重复 | 2 |
| 与兄弟卷结论重复 | 2 |
| 与兄弟卷素材重复 | 2 |
| 与同卷 q2、q3 重复 | 2 |
| 与兄弟任务卷 r2-q2 换皮重复 | 2 |
| 解析复算数值有误 | 2 |
| 解析错因表述偏弱 | 2 |
| 干扰项错因表述含糊 | 2 |
| 与知识点稿 cs-126-a4 选项 0 同源 | 2 |
| 选项自带中文释义、答案被直接暴露 | 2 |
| 干扰项为不成句表达 | 2 |
| 正确项是词表原句逐字片段 | 2 |
| 与兄弟卷同槽位重复 | 2 |
| 单点查表 | 2 |
| 与同卷 q4 内容重叠 | 2 |
| 答案存疑 | 2 |
| 正确项明显最长，措辞有形式提示 | 2 |
| 公式直接识别 | 2 |
| 干扰项多数一眼可辨 | 2 |
| 例句过短 | 2 |
| 与同节点周更稿 w1/w2/w6/w22 重复 | 2 |
| 推理高度偏低，属中等下沿 | 2 |
| 与同卷 q2 重复 | 2 |
| 正确项选项略长于其余项 | 2 |
| 与兄弟卷 r2-q2 同题重复 | 2 |
| 与基础轮素材重复 | 2 |
| 与 q1 同型 | 2 |
| 背公式即可作答 | 2 |
| 槽位部分不符 | 2 |
| 干扰项错因不可复算 | 2 |
| 同卷素材重复 | 2 |
| 与同节点知识点稿换皮重复 | 2 |
| 槽位难度不符 | 2 |
| 答案键与解析自相矛盾 | 2 |
| 结构分析存在双解风险 | 2 |
| 多选正确项比例过高 | 2 |
| 选项为二乘二穷举排列 | 2 |
| 干扰项错因依据偏弱 | 2 |
| 题干已给出关键中间结果 | 2 |
| 与同卷 q1 内容重复 | 2 |
| 答案可由记忆公式直达 | 2 |
| 多选正确项均为命题复述 | 2 |
| 答案由长度与完整度直接暴露 | 2 |
| 与同节点任务卷同题干重复 | 2 |
| 与兄弟卷同型重复 | 2 |
| 选项无推理量 | 1 |
| 与任务卷 h6-2027-01-01-math-001-r2-q2 换皮 | 1 |
| 选项靠自相矛盾排除 | 1 |
| 与 a1 同构风险 | 1 |
| 纯计算 | 1 |
| 错因与选项值不匹配 | 1 |
| 反例无效 | 1 |
| 解析错误 | 1 |
| 解析推导表述不准确 | 1 |
| 解析与答案自相矛盾 | 1 |
| 构造例子不满足题设 | 1 |
| 干扰项不可达 | 1 |
| 错因表述含混 | 1 |
| 错因论证不充分 | 1 |
| 结构识别低于中等 | 1 |
| 词表成员判断 | 1 |
| 答案在题干中直接给出 | 1 |
| 两项判断偏基础 | 1 |
| 与 q5 泄题 | 1 |
| 与节点稿 math-001-a1 换皮 | 1 |
| 拆两支无判断 | 1 |
| 与 q1 泄题 | 1 |
| 前提记忆题 | 1 |
| 正确项最短可作长度线索 | 1 |
| 选项长度偏斜 | 1 |
| 与 q3 同型 | 1 |
| 与前四题泄题 | 1 |
| 干扰项近似重复 | 1 |
| 与 q4 同型换皮 | 1 |
| 错因措辞不严谨 | 1 |
| 解析措辞多此一语 | 1 |
| 第三条表述偏弱 | 1 |
| 与 q4 首项结论轻度重复 | 1 |
| 措辞略暴露正确项 | 1 |
| 干扰项同质 | 1 |
| 与 q1/q2/q4 结论重复 | 1 |
| 多选 2/4 正确项但两项为明显排除项 | 1 |
| 解析未逐项说明 | 1 |
| 干扰项结构二元化 | 1 |
| 干扰项量纲荒谬 | 1 |
| 干扰项过于明显 | 1 |
| 干扰项可由绝对化措辞排除 | 1 |
| 选项结构二元化 | 1 |
| 干扰项数值无自然路径 | 1 |
| 错项明显荒谬 | 1 |
| 错项字面差异过大 | 1 |
| 与 q1/q2 证据重复 | 1 |
| 与 q1/q3/q4 结论重复 | 1 |
| 干扰项与史实明显相反 | 1 |
| 干扰项区分度低 | 1 |
| 与任务卷 r2 q1 近乎重复 | 1 |
| difficulty 标签与内容不一致 | 1 |
| 与任务卷 r2 q4 同型 | 1 |
| 解析错因与所给数值不自洽 | 1 |
| 题干问法与选项不完全对齐 | 1 |
| 槽位与题型不匹配 | 1 |
| 全卷最易项 | 1 |
| 情境较薄 | 1 |
| 题干问法与第 4 项不完全对齐 | 1 |
| 学术错误：存在第二个正确项 | 1 |
| 与 a4 考点重复 | 1 |
| 与 a1 素材相同 | 1 |
| 选项区分度偏弱 | 1 |
| 单位换算型换皮重复 | 1 |
| 与 q1/c2/c3 换皮重复 | 1 |
| 部分错因表述不精确 | 1 |
| 与 q1/a2 同链换皮 | 1 |
| 单位约定未在题干写明 | 1 |
| MB 换算口径未在题干写明 | 1 |
| 题干未给出被误用的名字 | 1 |
| 段落功能清单式识别 | 1 |
| 干扰项归属过于整齐 | 1 |
| 与 q2 情境重复 | 1 |
| 情境与选项结合偏松 | 1 |
| 与 c2 素材镜像重复 | 1 |
| 第③项表述不严谨 | 1 |
| 与 c3 情境重复 | 1 |
| 与 a3 素材镜像重复 | 1 |
| 与 a4 情境重复 | 1 |
| 第②项错因不精确 | 1 |
| 与节点稿 q2 近乎同题 | 1 |
| 题干直接给出条件，省略了条件发现步骤 | 1 |
| 与 q4 考点重叠 | 1 |
| 与节点稿 a1 同型 | 1 |
| 偏背结论 | 1 |
| 题干措辞不严谨 | 1 |
| 与兄弟基础卷只换数字 | 1 |
| 与兄弟基础卷考点接近 | 1 |
| 本卷最薄一项 | 1 |
| 与 q4 重复使用 a·a=|a|² | 1 |
| 结论复述型 | 1 |
| 与 q2 考点轻度重叠 | 1 |
| 干扰项区分度中等 | 1 |
| 一项错因表述与数值不自洽 | 1 |
| 与 q4 换皮重复 | 1 |
| 与 q5 选项 2 重复 | 1 |
| 与 q1、q3、q4 重复度高 | 1 |
| 定义配对 | 1 |
| 干扰项类别不匹配 | 1 |
| 与 q2 换皮重复 | 1 |
| 路数未成为必答项 | 1 |
| 与 q4 主线重叠 | 1 |
| 与 q1 主线重叠 | 1 |
| 否定问法 | 1 |
| 缺概念辨析 | 1 |
| 纯数值记忆 | 1 |
| 与 q3 选项 1 重复 | 1 |
| 泛泛方法建议 | 1 |
| 题目类型为阅读最易档 | 1 |
| 立场信号偏弱 | 1 |
| 干扰项区分度一般 | 1 |
| 短文整体较短 | 1 |
| 与 q5 选项重叠 | 1 |
| 清单式判断 | 1 |
| 与 q4 重叠 | 1 |
| 追踪过于容易 | 1 |
| 与 q5 内容重复 | 1 |
| 背顺序 | 1 |
| 答案较易猜 | 1 |
| 干扰项与源码不符 | 1 |
| 前两条选项与 q2 重叠 | 1 |
| 纯年份记忆 | 1 |
| 与 q5 换皮重复 | 1 |
| 干扰项全部荒谬或方向相反 | 1 |
| 纯定位复述 | 1 |
| 唯一错误项荒谬 | 1 |
| 复合顺序一步可得 | 1 |
| 错误项错因偏弱 | 1 |
| 定义直接读数 | 1 |
| 表述不够严谨 | 1 |
| 事实陈述不准确 | 1 |
| 术语识别 | 1 |
| 答案回收 | 1 |
| 范文版本不一致 | 1 |
| 泛泛陈述 | 1 |
| 等价选项 | 1 |
| 时间点识别 | 1 |
| 干扰项与正确项同源 | 1 |
| 名词识别 | 1 |
| 成员识别 | 1 |
| 概念辨析不足 | 1 |
| 选项过浅且与正确项只差符号 | 1 |
| 与同卷 q5 的反函数表述无区分 | 1 |
| 选项结构易被形态猜中（唯一奇次幂） | 1 |
| 选项为孤立定义复述 | 1 |
| 多选未形成需要辨析的结构 | 1 |
| 四个选项均为孤立公式陈述，推理链偏短（中等偏下沿） | 1 |
| 干扰项「3」的错因路径在原解析中不自洽 | 1 |
| 干扰项「4」在原解析中缺少可推出的错误路径 | 1 |
| 纯数值代入、无条件判断 | 1 |
| 情境应用槽位未落在「选做法/选结论」 | 1 |
| 背定义/读数型 | 1 |
| 多选槽位未形成需要辨析的结构 | 1 |
| 正确项为教材分类表的逐字复述 | 1 |
| difficulty 标签 3 高于内容实际（内容判断为中等） | 1 |
| 两个错项属明显荒谬项，干扰项强度不均 | 1 |
| 两个正确项为定理原句复述，但与两个错项的反例构造形成辨析结构 | 1 |
| 槽位与内容不符（q1 要求概念辨析，实为计算） | 1 |
| 与同卷 a1 同构（仅系数不同） | 1 |
| 槽位与内容不符（q2 要求概念辨析/要素/反例，实为计算） | 1 |
| 四个选项均为单句判型陈述，推理链较短（中等偏下沿） | 1 |
| 与 q2 同卷同构（只换系数与积分结果） | 1 |
| 三个正确项是同一类验证，区分度集中在单个错项上 | 1 |
| 解析中「9/4」一项的错因括注与其主述不自洽（应属表述修正） | 1 |
| 选项问法为「……的定义是」 | 1 |
| 与同卷 q5 内容大面积重叠 | 1 |
| 两个错项属一眼可排除项 | 1 |
| 与同卷 q4 大面积重叠（同一逻辑链重排） | 1 |
| 四个选项以命题复述为主 | 1 |
| 解析含不可能的构造（学术错误） | 1 |
| 内容偏浅（概念复述层） | 1 |
| 与兄弟卷 h6-2027-01-27-math-051-s0-q4 同构（同一 3×3 模板，仅参数位置与设问不同） | 1 |
| 核心是一次定理的直接套用，推理链偏短（中等偏下沿） | 1 |
| 三个正确项为定义/定理复述，区分度集中在单个错项上（中等偏下沿） | 1 |
| 槽位与内容不符（q1 要求概念辨析/条件辨析） | 1 |
| 三个正确项均为恒等式直接套用，区分度集中在单个错项上（中等偏下沿） | 1 |
| 情境为装饰包装，未改变推理内容 | 1 |
| 与同卷 a3 在「可对角化」主题上轻度重叠 | 1 |
| 两个正确项为定理原句复述 | 1 |
| 与同卷 q5 同卷重复（正确项为同一条性质） | 1 |
| 性质复述型，推理负担低 | 1 |
| difficulty 标签为 1，与内容实际不符（标签问题，不作通过依据） | 1 |
| 正确项是标准公式，回忆权重偏高（中等偏下沿） | 1 |
| 三个正确项为定义/性质复述 | 1 |
| 与同卷 q1 存在重复（须与 q1 改写配套执行） | 1 |
| 同卷 q5 的选项泄露了本题的判据 n0=n2+1（须靠 q5 改写消除） | 1 |
| 若已背公式则本题退化为一步代入 | 1 |
| 与同卷 q2 共用背景，但设问不同，可接受 | 1 |
| 题干索取定义句本身 | 1 |
| 与同卷 q5 的「完全二叉树可按层序存入一维数组」选项重叠 | 1 |
| 同卷泄题：选项直接陈述了 q1 的判据 n0=n2+1 | 1 |
| 与 q4 在「完全二叉树」知识点上重叠 | 1 |
| 题面条件歧义：解析补了题干没有的条件 | 1 |
| 选型题推理偏浅 | 1 |
| 槽位角度不符（q2 要求要素/条件/反例，题面为执行） | 1 |
| 插入序列仅 3 个结点，是 AVL 失衡的最小情形 | 1 |
| 三个正确项为教材性质/定义复述，区分度集中在单个错项上（中等偏下沿） | 1 |
| 干扰项「3.00」的来源较弱（把 37/12 截断） | 1 |
| 与同卷 q1 同为「选型题」，推理类型相近 | 1 |
| 结论依赖对 AVL 与红黑树权衡的记诵 | 1 |
| 与同卷 q2 同构（同一关系换方向、换数值） | 1 |
| 与同卷 q1 同构（同一关系换方向、换数值） | 1 |
| 干扰项全部是同一因子的错乘/错除 | 1 |
| 三因子公式的机械套用，无任何条件判断 | 1 |
| 与同卷 q3 关系链相邻、无新增判断 | 1 |
| 纯单位换算，属定义级操作 | 1 |
| 与同卷其它题无推理增量 | 1 |
| 正确项与教材表述高度接近，属结构识别型 | 1 |
| 本卷最浅一题：一步换算 | 1 |
| difficulty 标签为 1（与内容不符，属标签问题） | 1 |
| 两个正确项为定义/机制复述 | 1 |
| 场景情境为装饰，未增加推理量 | 1 |
| 一个错误项属明显荒谬项 | 1 |
| 两个错误项较易排除，区分度中等偏下 | 1 |
| difficulty 标签为 1（_SPEC.md 已废止该档），与内容不符，属标签问题 | 1 |
| difficulty 标签为 1（_SPEC.md 已废止该档），与内容基本相符但偏下沿 | 1 |
| 三个正确项为性质复述，区分度集中在单个错项上 | 1 |
| KB 的单位约定（1 KB=1000 B 还是 1024 B）未在题干写明 | 1 |
| 两个正确项为分层原理的复述 | 1 |
| 解析中「1.6 s」一项的错因措辞不准确（称 50 Mbps 为「中间链路」，实为第三段） | 1 |
| 跨卷换皮重复：与 h6-2027-05-10-net-keep-w19-q4 共用同一组数字（100 Mb/s、12.5 MB/s、8 倍） | 1 |
| 定义原句识别：题干直接索取带宽的定义与单位 | 1 |
| 干扰项质量：4 个选项中 2 个量纲荒谬（比特每秒传播米、传播时延用比特每秒） | 1 |
| 难度标签 difficulty=1（简单档），与内容一致但未达中等线 | 1 |
| 跨卷泄题：本题正确答案「处理时延与排队时延」原样是 h6-2027-06-18-net-keep-w24-q5 的正确项 0 | 1 |
| 一步归类：只问四类时延的发生位置，属定义复述 | 1 |
| 跨卷换皮：与 h6-2027-06-18-net-keep-w24-q3（每层只识别并剥离自己加的那份首部）同构 | 1 |
| 与知识点卷 drafts/quiz-rework/cs/cs-118.json 的 a4（分层结构与封装多选）重叠 | 1 |
| 干扰项质量：4 个选项中 3 个为荒谬表述（用户数据的一部分供本机备份、下一层生成校验码、物理层统一编排首部） | 1 |
| 跨卷换皮：与 h6-2027-05-09-net-keep-w18-q2（带宽时延积中的时延须指单向传播时延）同构 | 1 |
| 与 h6-2027-06-18-net-keep-w24-q4（带宽时延积描述的对象）重叠 | 1 |
| 与知识点卷 cs-118-q3/a2 重叠 | 1 |
| 定义原句识别：只问构成要素，不需任何计算或前提辨析 | 1 |
| 跨卷换皮：与 h6-2027-06-18-net-keep-w24-q5 的四条判断逐条对应（选项0＝w24 选项1、选项2 与 w24 选项3 为同一知识点的正反表述、选项3 与 w24 选项0 同义） | 1 |
| 与知识点卷 cs-118-q3 重叠 | 1 |
| 多选题难度：四个判断均为教材式结论的复述，逐项判断不需要整合推理 | 1 |
| 难度标签 difficulty=1（简单档）低于本审计的内容判断，实际应升为 2 | 1 |
| 干扰项质量偏弱：「必须先手工配置一个临时 IP 地址」一眼可排除 | 1 |
| 纯记忆：只考 UDP 与 67/68 两个端口号，一步检索即可 | 1 |
| 干扰项质量：4 个选项中「直接封装在以太网帧中，不使用任何运输层协议」为荒谬项 | 1 |
| 浅层机制复述：只问租用期的一般作用，不需推演 | 1 |
| 干扰项质量：3 个错误项均为一眼可辨的荒谬表述（租期内禁发数据、租期到 MAC 失效、限制 TCP 连接数） | 1 |
| 成员判断：等价于「背过配置清单的哪些项属于 DHCP 交付」，属 AUDIT_CRITERIA 明列的不达标类型 | 1 |
| 浅层复述：四项中三项为教材配置清单原样罗列 | 1 |
| 定义原句识别／一步词性检索：答对只需回忆 affect 是动词、effect 是名词 | 1 |
| 干扰项质量：4 个选项中 3 个读一遍即可排除（意思完全相反、effect 只能用于否定句、都必须接 of） | 1 |
| 难度标签 difficulty=1（简单档） | 1 |
| 定义原句识别／一步词义检索：adapt to＝适应 属初中水平固定搭配 | 1 |
| 干扰项质量：4 个选项中 3 个为荒谬或与题面证据直接矛盾（两词通用、adopt 必须接 to、词义正好说反） | 1 |
| 定义原句识别／一步词性检索：raise 及物、rise 不及物属初中固定规则 | 1 |
| 干扰项质量：4 个选项中 2 个为荒谬表述（完全同义可随意互换、raise 只能用于天气场景） | 1 |
| 与同卷 q4 同卷重复：q4 的正确答案正是靠 q3 已给出的「rise 不及物、自身变化」结论 | 1 |
| 浅层语法填空：一步时态与词性判断即可 | 1 |
| 同卷重复：q4 的解析直接引用 q3 已给出的「rise 不及物、主语自身变化」结论，构成卷内泄题 | 1 |
| 泛泛学习建议型多选：AUDIT_CRITERIA 明列的不达标类型 | 1 |
| 跨卷内容重叠：与 h6-2026-11-09-english-vocab-keep-w46-q5（动词使用前先核对句法条件）同构 | 1 |
| 干扰项质量：唯一错误项「只背一个中文释义即可」为一眼可排除的荒谬项 | 1 |
| 跨卷换皮：与 h6-2027-04-05-english-reading-keep-w14-q1、h6-2027-06-05-english-reading-keep-w22-q1 同构（介词短语内成分误判） | 1 |
| 浅层成分识别：答案＝主语中心词，属一步定位 | 1 |
| 干扰项质量：4 个选项中「介词短语可以单独充当主语」为一眼可排除项 | 1 |
| 跨卷换皮：与 h6-2026-10-29-english-130-q1、h6-2027-04-05-english-reading-keep-w14-q2 同构（定语从句谓语顶替主句谓语） | 1 |
| 浅层成分识别：答案＝主句限定动词 | 1 |
| 干扰项质量：「that 可以承担谓语功能」「good news 是谓语」两条为一眼可排除项 | 1 |
| 跨卷换皮（强）：与 h6-2027-06-05-english-reading-keep-w22-q3 几乎逐字同构——同句型 The children kept the room + 形容词、同问该形容词是不是宾补，w22 用 clean/all day，本卷用 tidy/during the holiday | 1 |
| 浅层成分识别：答案＝宾补 | 1 |
| 跨卷换皮：与 h6-2027-04-17-english-reading-keep-w15-q3 同构（send + 人 + 物的双宾语判定） | 1 |
| 浅层成分识别：答案＝双宾语的两个位置 | 1 |
| 干扰项质量：「her 是地点状语」为一眼可排除项 | 1 |
| 同卷/跨卷模板重复：第 5 题为「下列做法正确的有」方法论多选，与 english-130 节点其余 13 卷的同类第 5 题同构 | 1 |
| 泛泛学习建议型：AUDIT_CRITERIA 明列的不达标类型 | 1 |
| 干扰项质量：唯一错误项「谓语前紧邻名词一律当主语」为已被本卷 q1 证伪的明显错误 | 1 |
| 一步词义检索：raise funds＝筹集资金属初中水平固定搭配 | 1 |
| 卷内互提示：q5 的选项集合与本题选项集合逐条对应（筹集资金/抚养/提高），做对本题会直接影响 q5 | 1 |
| 一步词义检索：launch a product＝推出 属常见固定搭配 | 1 |
| 干扰项质量：4 个选项中「解雇（员工）」「暂停（项目）」并非 launch 的义项，属伪义项，一读即排 | 1 |
| 一步搭配检索：pay attention to 属初中级固定搭配 | 1 |
| 干扰项质量：4 个选项中 3 个（make attention to、pay attention on、give attention for）都不是任何真实搭配，属伪搭配，一读即排 | 1 |
| 一步搭配检索：be aware of 属初中级固定搭配 | 1 |
| 干扰项质量：4 个选项中 3 个（警惕的/against、未知的/with）是伪搭配，一读即排 | 1 |
| 跨卷重复（强）：h6-2027-01-28-english-135-r2-q4 的正确项 0「raise awareness 在第3条原句中是「提高意识」，不是「养育」」与本题同一判断、同一组干扰项（提高水位/抚养意识/筹集资金/提高意识） | 1 |
| 卷内互提示：q1 已讲 raise 的义项由宾语决定，q5 的正确答案即 q1 错项「提高（数值）」的近义变体 | 1 |
| 例句不在给定材料内：q5 的例句未出现在 sharedText 七句中，材料与设问不统一 | 1 |
| 答案不能由给定材料唯一推出：题面只给「阅读 Part A 共四篇、每篇五题」，未给整卷 180 分钟与其它模块的用时预算，15–18 分钟无从推出 | 1 |
| 浅层约定检索：难度依赖记忆经验值而非推理 | 1 |
| 阈值口径与同卷 q3（20 分钟标记线）、a1（18 分钟硬上限）未统一说明 | 1 |
| 干扰项质量：4 个选项中 3 个为明显荒谬项（只记总分与班级排名、只记错题的正确答案、只记当天的心情与状态） | 1 |
| 浅层清单复述：只问「必须记录哪三项」 | 1 |
| 阈值口径需与 q1、a1 统一：本题用 20 分钟作标记线，q1 给 15–18 分钟区间、a1 用 18 分钟作硬上限，三者关系在解析中未说明 | 1 |
| 两个错误项中「可以先看答案再做题」为明显错误项，干扰项质量偏弱 | 1 |
| 18 分钟上限与 q1 的结论重复复用（同卷信息依赖），需解耦或说明 | 1 |
| 阈值口径与 q3 的 20 分钟标记线不一致 | 1 |
| 解析中「符合要求」一词指代含混：四篇共 68 分钟确实落在 q1 的 60–72 分钟区间内，该干扰项被判错的理由是「只看总量不看结构」，应在题干或解析中写明总时长下限 | 1 |
| 干扰项质量偏弱：「先做新题，错题留到考前再看」与「先抄解析再重做整卷」两条偏荒谬，一读即排 | 1 |
| 与同卷 a4、c3 主题重叠（错因记录与复盘流程），需在改写时错开层次 | 1 |
| 同卷重复：四个选项所考查的内容（错因分类为可操作类型、遮住答案重做、统计二次正确率）已在同卷 a3（先测后查、遮答案重做）与 c3（乙的错因记录、遮答案重做、二次正确率）中完整出现，本题只是把它们并列成清单再问一次 | 1 |
| 干扰项质量：唯一错误项「统一归为粗心」为一眼可排的荒谬项 | 1 |
| 与节点 objective「错因」要素的连接停留在态度层，没有新的推理要求 | 1 |
| 与同卷 a3、a4 主题重叠（错因记录 + 遮答案重做 + 二次正确率三项同时出现），需在改写中把本题的考点收窄到「方法比较的判据」上 | 1 |
| 跨卷换皮：与 h6-2027-02-03-cpp-keep-w5-q3、h6-2026-12-10-cpp-067-r2-q5、h6-2027-01-19-cpp-keep-w3-q1 同构 | 1 |
| 同卷重复：q5 的正确项之一「语句末尾漏写分号」与本题同一考点 | 1 |
| 干扰项质量：4 个选项中「输出错误，显示器或显卡出了问题」「输入错误，键盘没有响应造成的」为荒谬项 | 1 |
| 跨卷换皮：与 h6-2027-01-25-cpp-keep-w4-q3、h6-2027-01-13-cpp-keep-w2-q4、h6-2027-04-22-cpp-keep-w16-q1 同构 | 1 |
| 浅层定义复述：输入输出角色一句话即可 | 1 |
| 干扰项质量：4 个选项中「.cpp 是给操作系统直接执行的，.exe 是给人读的」等三条为一眼可排项 | 1 |
| 跨卷换皮：与 h6-2027-03-18-cpp-keep-w11-q2、h6-2027-02-03-cpp-keep-w5-q1、h6-2027-02-22-cpp-keep-w8-q2 同构 | 1 |
| 浅层方向记忆：箭头朝向一句话即可 | 1 |
| 干扰项质量：4 个选项中「两个符号可以随意互换着用，编译器不会检查」已被实测证伪（编译器会报 no match for operator>>），属伪选项 | 1 |
| 跨卷换皮（强）：与 r6-2026-10-20-cpp-067-q4 几乎同题（同一 sum.cpp 改名为 sum.exe 的场景、同一正确结论） | 1 |
| 本卷自述「素材全新、不与既有稿重复」与实际重复不符（manifest revisionNote 声明不与既有稿重复） | 1 |
| 浅层定义复述：改名前后内容不变一句话即可 | 1 |
| 干扰项质量：4 个选项中「改名后文件内容会自动变成机器指令」等三条为一眼可排项 | 1 |
| 跨卷换皮：与 h6-2027-04-13-cpp-keep-w15-q1、h6-2027-02-03-cpp-keep-w5-q3/q4/q5、h6-2027-03-24-cpp-keep-w12-q5、h6-2026-12-10-cpp-067-r2-q5 同构 | 1 |
| 同卷重复：第 0 项「语句末尾漏写分号」与同卷 q1 的考点完全相同，q5 泄 q1 的答案 | 1 |
| 浅层清单归类：只需知道「语法/名字问题编译期报，运行时才知道数值」 | 1 |
| 难度标签 difficulty=1（简单档）低于本审计的内容判断，应升为 2 | 1 |
| 代码即任务给定的最小示例，题面短、无额外状态，推理量在中等线的下沿 | 1 |
| 本题的三个正确性判定分散在 return 语义、void 合法性、缺 return 只告警三处，属整合型而非单点检索 | 1 |
| 本题与节点 pitfalls 表述高度接近，间隔训练增量有限（但仍考的是关系判定而非 pitfalls 原句复述） | 1 |
| 一个干扰项为荒谬项（a 被清零） | 1 |
| 同卷泄题：第 0 项「函数可以没有返回值，返回类型写 void 即可」正是 q2 错误项 3 的解析结论（void 函数本来就没有 return 值，完全合法）；第 1 项「return 执行后函数立即结束」正是 q2 正确答案的后半句；第 2 项「形参是实参的副本，函数返回时随之销毁」正是 q3 的正确答案 | 1 |
| 三个正确项全部可在同卷 q2、q3 的题面与解析中直接读到，本题不产生新的推理要求 | 1 |
| 干扰项质量：唯一错误项「局部变量跨调用保留」可用一个关键词（static）直接排除 | 1 |
| 干扰项质量：3 个错误项（理想信念保证人生必定一帆风顺、可代替努力和奋斗、只对少数杰出人物有意义）均为一眼可辨的荒谬表述 | 1 |
| 浅层定义复述：正确项即教材作用表述的原文 | 1 |
| 干扰项质量：3 个错误项（理想是一成不变的固定教条、等同于凭空幻想、完全是天生本能的自然流露）均为对教材表述的否定式变体，一眼可辨 | 1 |
| 浅层定义复述：正确项即教材「三特征」原文 | 1 |
| 难度标签 difficulty=1 低于本审计的内容判断，应升为 2 | 1 |
| 一个干扰项为荒谬项（个人理想与社会理想彼此无关） | 1 |
| 教材原文未逐字核对：本轮未取得用户选定的当年教材实物，判定基于通行表述 | 1 |
| 干扰项质量：3 个错误项（理想与现实绝对对立、理想就是幻想越脱离越有价值、应当放弃理想迁就现实）均为一眼可辨的荒谬立场 | 1 |
| 浅层结论复述：正确答案即教材「源于现实又超越现实、通过实践可以转化为现实」原文，情境包装不改变这一点 | 1 |
| mode 标为推断但实际是结论复述 | 1 |
| 浅层清单复述：三个正确项分别是教材对信念的定义与两条特征的原样复述 | 1 |
| 干扰项质量：唯一错误项「信念完全凭感觉形成，与人的认识毫无关系」为一眼可排的荒谬项 | 1 |
| 干扰项错因偏弱 | 1 |
| manifest difficulty 标签已废止 | 1 |
| 特殊角数值记忆 | 1 |
| 特殊角查表（单步） | 1 |
| 单步套平方关系 | 1 |
| 模型代入单步 | 1 |
| 干扰项『16/65』的错因路径不闭合（须改写解析） | 1 |
| manifest difficulty 标签高于内容 | 1 |
| 同卷与 q4 内容相邻 | 1 |
| 内容偏简单（可保留但需加推理量） | 1 |
| 与同卷 q5 泄题 | 1 |
| 与同卷 q2 结构相邻 | 1 |
| 与同卷 q1 内容相邻（轻度泄题） | 1 |
| 单步代入 | 1 |
| 与 q3 共用素材（递进依赖，非换皮） | 1 |
| 与 q2 共用素材（递进依赖，非换皮） | 1 |
| 干扰项含「结论对、依据错」型（需在解析中说明） | 1 |
| 干扰项为稻草人 | 1 |
| 与同卷 q4 泄题 | 1 |
| 同卷 q4 已泄露本卷 q3 的结论 | 1 |
| 同卷泄题（q2、q3 结论被直接写出） | 1 |
| 定义对应式识别 | 1 |
| 情境给出但结论仍偏结论复述 | 1 |
| 干扰项『35』的错因路径推不出该值（学术瑕疵） | 1 |
| 干扰项『63』的错因路径同样不闭合 | 1 |
| 泛泛解释型题目 | 1 |
| manifest difficulty 标签 | 1 |
| 答案含与解析自相矛盾的表述（学术错误） | 1 |
| 与同卷 q5 内容相邻 | 1 |
| 与同卷 q1、q2 内容相邻 | 1 |
| 可改造的边界辨析未被利用 | 1 |
| 干扰项无推理量 | 1 |
| 同卷与 q5 主题相邻 | 1 |
| 同卷 q5 重复了本题结论 | 1 |
| 与同卷 q1、q2 内容重复（同卷泄题） | 1 |
| 选项脱离已给定语境 | 1 |
| 与同节点 a3 数值完全重复 | 1 |
| 与同节点 c2 结构同构（仅数值不同） | 1 |
| 与同节点 q2 参数与答案完全重复（同节点换皮） | 1 |
| 与同节点 a1 同构（仅数值不同） | 1 |
| 定义原句识别（正确项即课本原句） | 1 |
| 与同节点核心目标 G1 的『辨析』要求不匹配 | 1 |
| 定义原句识别（背过分类表的成员判断） | 1 |
| 同卷泄题：答案集合被 q4 的正确集合完全包含 | 1 |
| 与同卷 q2 高度重叠（q2 须同步改写） | 1 |
| 解析对教材版本差异的措辞需收敛 | 1 |
| 定义原句识别（正确项即课本结论原句） | 1 |
| 干扰项与 ICMP 无概念交叉、一眼可辨 | 1 |
| 与同卷 q2/q4 同属『ICMP 报文分类』同一条知识线，无新增思维要求 | 1 |
| 与同卷 q2–q4 同模板同构（仅换被拆单词） | 1 |
| 与同卷 q1/q3/q4 同模板同构（仅换被拆单词） | 1 |
| 与同卷 q1/q2/q4 同模板同构（仅换被拆单词） | 1 |
| 与同卷 q1–q3 同模板同构（仅换被拆单词） | 1 |
| 泛泛学习建议（问『哪种做法更好』） | 1 |
| 正确项内容与同卷 q1–q4 解析逐条重复，无增量 | 1 |
| 方法论原句复述（正确项即判据本身的表述） | 1 |
| 与同卷 q5 构成同一判据的重复考查 | 1 |
| 与同卷 q1 同一判据的重复考查 | 1 |
| 第④项脱离共享文本（四句均无定语从句），自足性不足 | 1 |
| 答案由原句直接暴露（题干问介词，证据句里已写出该介词） | 1 |
| 干扰项为不可能搭配，一眼可辨 | 1 |
| 正确项为原句直认（无推理） | 1 |
| 第④项为稻草人（不产生真实误解路径） | 1 |
| 定义原句识别（在四个阶段名中挑一个） | 1 |
| 干扰项为同表并列阶段名、无真实误解路径 | 1 |
| 错误类别的成员识别（判哪一阶段会发现，无跨阶段推理） | 1 |
| 学术错误：解析所给错因被实测证伪（称 3-5 会使 cin 读失败，实测不失败） | 1 |
| 错误选项的错因不成立，违反『错误路径必须能推出该值』 | 1 |
| 题干『各自单独处理』口径含混，未说明是否只编译不链接 | 1 |
| 第④项『属逻辑错误』的定性偏松，建议改为按阶段描述现象 | 1 |
| 公式直接代入（单步、无条件与边界判断） | 1 |
| 干扰项为初学者真实想法但区分力低 | 1 |
| 公式直接代入（读入与求和各一步） | 1 |
| 干扰项荒谬（-83 一眼可辨） | 1 |
| 公式直接代入（单条赋值语句的一步求值） | 1 |
| 干扰项为明显误读（一眼可辨） | 1 |
| 正确答案由题干自述直接暴露 | 1 |
| 干扰项荒谬、无机制依据 | 1 |
| 泛泛流程常识陈述（无具体知识、无条件判断） | 1 |
| 错误项荒谬（一眼可辨） | 1 |
| 公式直接代入（把一条已知规则套到两参数程序上得一个两位数） | 1 |
| 无参数讨论、无条件分支 | 1 |
| 定义原句识别（正确项即教材原句） | 1 |
| 无具体需求场景，不要求判断何时该用哪种传递方式 | 1 |
| 定义原句识别（正确项即作用域与生命周期的结论原话） | 1 |
| 错误项为全局变量与 static 变量的常见混淆，但无推理动作 | 1 |
| 公式直接代入（两个常量输入、一次求值） | 1 |
| 无多返回路径的相互影响考查 | 1 |
| 定义原句识别（三条结论的原文复述） | 1 |
| 选项之间无相互依赖，无整合与反例 | 1 |
| 与同节点 q1/q2 知识点重复且无增量 | 1 |
| 定义原句识别（正确项即本节点判据的原话） | 1 |
| 干扰项与考试年度无关、一眼可辨 | 1 |
| 题干未提供任何材料，考生无需接触材料即可作答 | 1 |
| 定义原句识别（常识性来源分级） | 1 |
| 干扰项为明显的低可信来源，一刀切即可排除 | 1 |
| 不接触任何具体时政内容，无法训练查证动作 | 1 |
| 与同卷 q1 同一判据的反向表述（同卷同构） | 1 |
| 干扰项为完全不相干的物理/容量/编排特征 | 1 |
| 同一判据在同卷 q1/q4/q5 出现三次，无一次要求处理真实材料信息 | 1 |
| 定义原句识别（三条结论的原文复述汇总） | 1 |
| 与同卷 q1/q3/q4 构成同一判据的重复考查 | 1 |
| 第④项即 q3 第①项错因的再次陈述 | 1 |
| 跨批次换皮重复（与兄弟卷 h6-2026-11-14-math-013-s0-q4） | 1 |
| manifest 回避素材声明与实际不符 | 1 |
| 答案由结构泄露 | 1 |
| 跨批次换皮重复（与兄弟卷 h6-2026-11-14-math-013-s0-q5） | 1 |
| 同卷与 q1 素材/结论重复 | 1 |
| 公式直接代入/一步翻译 | 1 |
| 与 q3 选项重复 | 1 |
| 与 a2 同卷同构 | 1 |
| 与 q1 泄题（选项[0] 与 q1 正确答案同内容） | 1 |
| 与 a4 同构多选 | 1 |
| 干扰项错因表述不可复现(20 年一项) | 1 |
| 干扰项错因路径推不出该值(25 分钟一项) | 1 |
| 与 q2/a2 同卷同构 | 1 |
| 与 q2/q5 素材重复 | 1 |
| 解析与所给错因自相矛盾 | 1 |
| 干扰项无真实可达路径（源稿自认「与本题密度不符」） | 1 |
| 机械一步积分、缺条件辨析 | 1 |
| 与 q3 考点重叠但角度无区分 | 1 |
| 跨批次换皮重复（cs-097-r2 q2/q3/q4、co-keep-w15 q1/q3） | 1 |
| 跨批次换皮重复（cs-097-r2 q4、co-keep-w15 q3） | 1 |
| 干扰项错误路径单一（只差数量级） | 1 |
| 与兄弟卷数值设定重复 | 1 |
| 一步知识识别 | 1 |
| 干扰项荒谬（含自相矛盾项） | 1 |
| 未测出题规范要求的「寻址方式与有效地址」边界外的机制 | 1 |
| 四选一均为其它状态定义的直述 | 1 |
| 干扰项互为同类但无推理 | 1 |
| 干扰项含明显荒谬项 | 1 |
| 同卷与 q2 重复泄题 | 1 |
| 干扰项均为同类定义对调 | 1 |
| 机械一步（写矩阵） | 1 |
| 与 q3 同卷重复泄题（q2 答案即 q3 的正确选项[0]） | 1 |
| 定理识别 | 1 |
| 单步定义识别（哪个算法稳定） | 1 |
| 干扰项偏弱（仅顺序转置可达，违反大根堆取顶单调性） | 1 |
| 答案在共享材料中逐字可见（待填句即词表原句前缀） | 1 |
| 泛泛学习建议型题目（考做法而非语言能力） | 1 |
| 与同节点兄弟卷第 5 题跨批次同型重复 | 1 |
| 机械一步（逐位填充） | 1 |
| 错项描述不严谨 | 1 |
| 机械一步（读最高次幂） | 1 |
| 同卷泄题（答案被 a1 题干写出） | 1 |
| 同卷泄题（题干直接写出 q2 的答案「4 位」） | 1 |
| 错因与选项值错配 | 1 |
| 单步概念识别（记 GBN 与 SR 的差别即可作答） | 1 |
| 难度不足（私有地址块归属判断，以记忆为主） | 1 |
| 难度不足（单步规则应用） | 1 |
| 干扰项含明显荒谬项（把路由器当存储设备） | 1 |
| 难度不足（单步概念识别） | 1 |
| 干扰项可由题干直接排除 | 1 |
| 跨批次重复风险（与 cs-124-r2-q4 同场景同结论） | 1 |
| 答案由选项长度直接暴露（正确项 58 字符为最长、最短项 25 字符的 2.32 倍） | 1 |
| 正确项是唯一带完整解释的表述 | 1 |
| 跨批次重复风险（与 english-130-q3 同为介词短语定/状两读考点） | 1 |
| 难度不足（两个错误项为荒谬/不成立表述，可排除法直接答出） | 1 |
| 题干直接提示典型错误 | 1 |
| 跨批次重复风险（与 english-130-r2-q1/q3 同为全句谓语考点） | 1 |
| 跨批次重复风险（与 english-130-r2-q4、english-reading-keep-w15-q4 同为宾语后形容词作宾补考点） | 1 |
| 选项长度失衡（46/21/51/44，最长/最短 2.43） | 1 |
| 跨批次重复风险（与 english-reading-keep-w13-q4、w15-q3 同为双宾结构考点） | 1 |
| 同卷泄题（四个选项即 q1–q4 的结论复述，做完前四题可照抄） | 1 |
| 单步识别（报错文本→拼写错误） | 1 |
| 干扰项含明显荒谬项（少回车、换编译器） | 1 |
| 跨批次重复风险（同一 'not a member of std' 报错家族已见于 cpp-keep-w5/w6/w9/w12） | 1 |
| 语法原句识别（写出三连读入的固定写法） | 1 |
| 跨批次重复风险（与 cpp-keep-w6-q3 的 >>/<< 辨析同考点） | 1 |
| 公式直接代入（45÷5=9，无条件判断与变形） | 1 |
| 干扰项为算术级错误 | 1 |
| 单步常识判断（打开文本 vs 运行） | 1 |
| 干扰项含明显荒谬项（中毒、文件太大加载慢） | 1 |
| 跨批次重复风险（与 cpp-keep-w3/w6/w11 的 .cpp 与 .exe 场景同族） | 1 |
| 泛泛调试建议型题目（考做法清单而非代码判断） | 1 |
| 干扰项为「直接交差」式错误做法 | 1 |
| 跨批次同型重复（与 cpp-072-r2-q1 同为遍历求值题） | 1 |
| 定义原句识别（长度 n 的有效下标 0..n−1） | 1 |
| 干扰项含明显荒谬项（由数组里存的数值大小决定） | 1 |
| manifest 难度标签为 2，可保留 | 1 |
| 跨批次同型重复风险（同节点 r2-q1 亦为下标求值题） | 1 |
| 同卷泄题（四个选项即 q1–q3 的结论复述） | 1 |
| 公式直接代入（5/2 一步求值） | 1 |
| 跨批次换皮重复（与 cpp-068-r2-q1 几乎同题同错项） | 1 |
| 跨批次重复风险（与 cpp-068-r2-q3/q5 同源：溢出行为类别与 int→double 转换） | 1 |
| 跨批次重复风险（与 cpp-068-r2-q3/q4 同机制） | 1 |
| 与同卷 a1 考点重叠（都考「转换加在除法前还是后」） | 1 |
| 干扰项错因非概念性误解 | 1 |
| 答案由措辞/长度暴露 | 1 |
| 与 a4 同构泄题 | 1 |
| 难度偏易 | 1 |
| 情境建模无实质推理 | 1 |
| 与 a1 同构 | 1 |
| 题干引导与选项内容不符 | 1 |
| 与 q3 同构泄题 | 1 |
| 选项与正确项视觉近似(排版风险) | 1 |
| 跨批次重复风险（与 net-keep-w18-q3、w16-q5、w25-q4 同知识点） | 1 |
| 跨批次重复风险（与 cs-118-1-q4、net-keep-w25-q2、w16-q3 同知识点） | 1 |
| 跨批次重复风险（与 net-keep-w17-q2、w24-q1、w18-q1 同知识点） | 1 |
| 答案键与解析矛盾（answers=[3]，但解析判 [0] 正确） | 1 |
| coreGoal 与答案键矛盾 | 1 |
| manifest 自检结论与题稿不符 | 1 |
| 同卷泄题（q5 四选项即 q1–q4 的结论） | 1 |
| 跨批次同型重复（w10/w17/w24/w25 的归纳型多选） | 1 |
| 正确答案含与题干结论完全对应的原词，可被关键词直接定位（偏下限） | 1 |
| 与同卷 q4 正确项同源（同一处 mainly 事实） | 1 |
| 两个错误项与原文直接冲突、易排除 | 1 |
| 与同卷 q3 正确项同源（同一处 mainly 事实，文字高度相近） | 1 |
| 四个选项中三项为单句直查、一个为 all 式陷阱，区分度偏低 | 1 |
| 与同卷 Q1 换皮重复 | 1 |
| 四个选项各自独立、缺少交叉整合 | 1 |
| 答案键与解析矛盾 | 1 |
| 错项只给代回验算、未写致错路径 | 1 |
| 三真一假的选项结构偏易猜 | 1 |
| 四个选项为平行换算 | 1 |
| 与同卷 Q3/Q4 同构重复 | 1 |
| 与同卷 Q2/Q4 同构重复 | 1 |
| 与同卷 Q2/Q3 同构重复 | 1 |
| 3 真 1 假的真值结构偏易猜 | 1 |
| 三条正确项为性质陈述 | 1 |
| 解析错因数值错误 | 1 |
| 错因推不出所标注的选项值 | 1 |
| 解析只给代回验算 | 1 |
| 一次机械配方 | 1 |
| 一个干扰项的致错路径未写明 | 1 |
| 「端点」措辞不严谨 | 1 |
| difficulty 标签 1 与项目口径冲突 | 1 |
| 与兄弟卷 h6-2027-04-11-math-053-r2 的 q3/q4/q5 换皮重复风险 | 1 |
| 与兄弟卷 r2-q5 换皮重复风险 | 1 |
| 与兄弟卷 s0-q1 实质重复 | 1 |
| 公式恒等式识别 | 1 |
| 与兄弟卷 r2-q1 实质重复 | 1 |
| 与兄弟卷 r2-q2 设问几乎逐字相同 | 1 |
| 错误项只给回代验算、未写致错路径 | 1 |
| 解析错因与选项值不自洽 | 1 |
| 纯名词对应背诵 | 1 |
| 与同卷 Q5 结论重叠 | 1 |
| 与兄弟卷 s0-q5 属同一知识域（线索化）且同为多选 | 1 |
| 一次套用复杂度结论 | 1 |
| 与兄弟卷 r2-q2 同算法 | 1 |
| 与兄弟卷 r2-q3 属同一公式换数值 | 1 |
| 与兄弟卷 s0-q2/q3 事实重叠 | 1 |
| 错项(0)的错因描述与所写序列不符 | 1 |
| 与兄弟卷 r2-q3 属同一公式换数值的换皮重复 | 1 |
| 解析的构造示例与结论矛盾 | 1 |
| 解析示例实际只比较 9 次 | 1 |
| 公式原句识别 | 1 |
| 与同卷 Q3/Q4 同族重复 | 1 |
| 干扰项 8 无可推出的致错路径 | 1 |
| 与同卷 Q2/Q4 同族重复 | 1 |
| 与同卷 Q2/Q3 同族重复 | 1 |
| 机械两步计算 | 1 |
| 与兄弟卷 co-keep-w18 换皮重复 | 1 |
| 纯名词背诵无具体场景 | 1 |
| 孤立的公式代入（三项相加） | 1 |
| 与兄弟卷 r2-q1 数字撞车 | 1 |
| 与同卷 Q1/Q2 事实重叠 | 1 |
| 组成原句识别 | 1 |
| 纯名词排除可猜 | 1 |
| 题干已列出全部首部长度，退化为纯加法 | 1 |
| 两步单位换算无机制判断 | 1 |
| 题目仍为纯数值追踪，未含时序或边界判断 | 1 |
| 单点机制事实 | 1 |
| 与兄弟卷 cs-121-s1-q2 实质重复 | 1 |
| 单点事实套用 | 1 |
| 与同卷 c3 换皮 | 1 |
| 与兄弟卷 cs-121-r2-q4 同域 | 1 |
| 与兄弟卷 cs-121-s1-q5 同域 | 1 |
| 一次查表即得答案 | 1 |
| 与同卷 q1 构成同一考点的两面 | 1 |
| 答案与解析共同漏掉一台接收主机 | 1 |
| 泛洪端口集合写错 | 1 |
| 难度与 c3 槽位（较难）标签不匹配 | 1 |
| 与同卷 q2 换皮 | 1 |
| 选项表述压缩 | 1 |
| 条件不自足 | 1 |
| 过度绝对化限定 | 1 |
| 词缀定义配对 | 1 |
| 卷内换皮重复 | 1 |
| 难度标签与内容基本相符 | 1 |
| mode 标注与实际不符 | 1 |
| 干扰项中存在荒谬项 | 1 |
| 解析实测转述不准确 | 1 |
| 解析错因不完整 | 1 |
| 选项逻辑冗余 | 1 |
| 选项措辞可更精确 | 1 |
| 答案由题干原文直接暴露 | 1 |
| 选项设计过易 | 1 |
| 跨卷同考点重复（与本稿 q1 同属赋值当条件） | 1 |
| 跨批次换皮重复 | 1 |
| 背得值即可作答 | 1 |
| 与同节点 a4 共用反例 | 1 |
| 题干歧义 | 1 |
| 条件不足 | 1 |
| 解析未证单调性 | 1 |
| 与同节点 q3 共用反例 | 1 |
| 节点内素材重复 | 1 |
| 解析自述无意义 | 1 |
| 与同节点 a4 泄题 | 1 |
| 解析含错误断言 | 1 |
| 与同稿 a3 自相矛盾 | 1 |
| 解析提前给出 c3 的正确答案 | 1 |
| 干扰项过于荒谬（可猜 0 速答） | 1 |
| 与同节点 c1、c3 共用同一函数 | 1 |
| 正确项与同节点 q1 同函数同路径同值 | 1 |
| 与同节点 a3、c3 共用函数 | 1 |
| 结论被 q3 与 a3 提前给出 | 1 |
| 换皮重复 | 1 |
| 答案在同节点 q3 的解析中被直接给出 | 1 |
| 干扰项与 a3、a4 素材重复 | 1 |
| 解析方位措辞错误 | 1 |
| 与 q1 换皮 | 1 |
| 干扰项靠代入排除（可试值绕过推导） | 1 |
| 只换数字 | 1 |
| 与首轮同节点卷共用同一命题 | 1 |
| 与同卷 q4 结论部分重叠 | 1 |
| 与兄弟卷首轮 q1 主题重复 | 1 |
| 与兄弟卷 r2-q1 命题重复 | 1 |
| 干扰项含明显荒谬值 | 1 |
| 干扰项靠代入排除 | 1 |
| 标签与实际推理量略不匹配 | 1 |
| 公式直接代入（处在中等下沿） | 1 |
| 难度标签与实际推理量不匹配 | 1 |
| c2 槽位要求多知识点联合，本题只用了单一知识点 | 1 |
| 与兄弟卷两轮同概念重复 | 1 |
| 解析措辞含混（易被读成错误断言） | 1 |
| 与同卷 q2、q5 部分重复 | 1 |
| 两个错项措辞荒谬（可排除法速答） | 1 |
| 与同卷 q1 结论重复 | 1 |
| 与二轮同节点卷换皮重复 | 1 |
| 无推理量（单次乘法） | 1 |
| 与同卷 q1 错因同源 | 1 |
| 未实际考查『逐叶求边数』 | 1 |
| 定义原句识别（正确项即定义表述） | 1 |
| 与同节点 a4 考点重复 | 1 |
| 与同节点 q3 考点重复 | 1 |
| 难度标签偏高（内容为中等） | 1 |
| 与同节点 a1 同用加权 CPI 式子 | 1 |
| 跨卷换皮重复（仅换数值/同构） | 1 |
| 与兄弟卷 w17-q1 同构 | 1 |
| 与兄弟卷 w17-q5 同构 | 1 |
| 与兄弟卷 w17-q4 同构 | 1 |
| 与同节点节点稿 c3 同考点降级重复 | 1 |
| 与同节点节点稿 a3 同构 | 1 |
| 答案位置轻度偏置 | 1 |
| 与同卷 q1、q4 答案重复 | 1 |
| 与同卷 q5 结论部分重叠 | 1 |
| 与同卷 q1、q3 答案重复 | 1 |
| 与兄弟卷 w16-q1 场景同构（跨批次重复风险） | 1 |
| 干扰项含与题设直接矛盾的项 | 1 |
| 跨卷换皮重复（仅换数值与情境措辞） | 1 |
| 干扰项含常识级荒谬项 | 1 |
| 与首轮同节点卷 cs-118-r2-q2 素材重合（跨批次重复风险） | 1 |
| 与兄弟卷 w16-q4 同模板 | 1 |
| 与首轮同节点卷 cs-118-r2-q4 答案数值重合 | 1 |
| 与同卷 q1、q2、q4 结论重复（卷内泄题） | 1 |
| 跨卷换皮重复（仅换主机 IP） | 1 |
| 与兄弟任务卷 cs-122-r2-q3 考点部分重叠（跨批次重复风险） | 1 |
| 与同卷 c3 同构（只换数字与优化方向） | 1 |
| 答案下标与解析矛盾（接入后必错） | 1 |
| 与同卷 a3 同构（只换数字与优化方向） | 1 |
| 干扰项含自相矛盾项（可排除法速答） | 1 |
| 与同卷 q5 结论重叠（泄题） | 1 |
| 干扰项同源（两条实为同一误解） | 1 |
| 干扰项含编造项 | 1 |
| 与同卷 q1、q2 答案重叠（卷内泄题） | 1 |
| 与同卷 q2、q3、q4 同构（仅换目标词） | 1 |
| 与同卷 q1、q3、q4 同构（仅换目标词） | 1 |
| 干扰项含句法上不成立的荒谬项 | 1 |
| 与同卷 q1、q2、q4 同构（仅换目标词） | 1 |
| 干扰项含词形上不成立的荒谬项 | 1 |
| 与同卷 q1、q2、q3 同构（仅换目标词） | 1 |
| 跨卷同搭配重复（raise funds for a new library 句型） | 1 |
| 与同卷 q1、q2 答案重复（卷内泄题） | 1 |
| 与同卷 q1、q2、q3、q4 同构（汇总型） | 1 |
| 泛泛学习建议型（问哪种读句策略更有效） | 1 |
| 解析的检验方法不能区分两种分析（被动检验无效） | 1 |
| 干扰项含荒谬项 | 1 |
| 与兄弟卷 w24-q2 同考点（跨批次重复风险） | 1 |
| 材料与题目不一致（选项与解析引用材料中不存在的句子） | 1 |
| 跨卷换皮重复（与 w24-q4 同一组选项） | 1 |
| 材料与题目不一致（正确项引用材料中不存在的改写） | 1 |
| 跨卷换皮重复（与 w24-q5 同一组选项） | 1 |
| 与同卷 q5 部分重复 | 1 |
| 干扰项均为 however 之后的让步信息（可按位置排除） | 1 |
| 题干问『作者态度』而原文的直接表态主体是市政会（需说明归属） | 1 |
| 与同卷 q1、q2、q3 结论重复（卷内泄题） | 1 |
| 干扰项含两个一眼可排除项（中文分号、汉字数字） | 1 |
| 干扰项含一眼可排除项（不编译也能保证正确） | 1 |
| 与同卷 q1、q2、q3 考点重叠 | 1 |
| 跨卷换皮重复（与 cpp-070-r2 q2 同结论） | 1 |
| 跨卷换皮重复（与 cpp-070-s0 q4 同型，仅换数字） | 1 |
| 正确项含定义原句（循环不变量） | 1 |
| 与兄弟卷 cpp-070-s0 q1 同类素材（等差累加，仅方向相反） | 1 |
| 与兄弟卷 cpp-070-s0 q4 同类素材（步长 2 的累加） | 1 |
| 与同卷 q4 结论重复（同卷泄题） | 1 |
| 与同卷 q5 的空串规则重复 | 1 |
| 干扰项含杜撰项（一眼可排除） | 1 |
| 与同卷 q1 结论重复（同卷泄题） | 1 |
| 与同卷 q1、q2 结论部分重复 | 1 |
| 同卷与 q1 同族 | 1 |
| 干扰项仅为算术漏项 | 1 |
| 需与 c3 区分考点 | 1 |
| 同卷与 q1/q2 考点重复 | 1 |
| 与 q2 考点重复 | 1 |
| 步骤不完整 | 1 |
| 选项长度分布不均 | 1 |
| 与 q1 命题重复 | 1 |
| 记忆对照 | 1 |
| 记忆型成员判断 | 1 |
| 与同卷 q1 同族 | 1 |
| 未使用 C++ 知识 | 1 |
| 干扰项仅为代回验算 | 1 |
| 情境缺失 | 1 |
| 推导步数不足 | 1 |
| 干扰项仅为展开漏项 | 1 |
| 与 a4 同族 | 1 |
| 考点越过本节点 | 1 |
| 与同卷 a2 同型 | 1 |
| 教材标准例题 | 1 |
| 二阶偏导范围待确认 | 1 |
| 与同卷 q3 同构换皮 | 1 |
| 与同卷 q2 同构换皮 | 1 |
| 干扰项跨题重复 | 1 |
| 与同卷 q1、q4 重复 | 1 |
| 正确项可猜 | 1 |
| 与同卷 q1、q2、q3 重复 | 1 |
| 与同卷 c3 素材相近 | 1 |
| 退化情形未排除 | 1 |
| 与兄弟卷同概念重复 | 1 |
| 与兄弟卷题目相邻 | 1 |
| 与同卷 q5 题目相近 | 1 |
| 与同卷 q4 对象相同 | 1 |
| 与兄弟卷重复选项 | 1 |
| 与同卷 q2 换皮重复 | 1 |
| 解析表述不严谨 | 1 |
| 与同卷 q3 重复选项 | 1 |
| 与兄弟卷 s0-q3 重复选项 | 1 |
| 与兄弟任务卷 r2-q3 换皮重复 | 1 |
| 当前知识作用点偏弱 | 1 |
| 解析复算方法不当 | 1 |
| 题干提示削弱推理量 | 1 |
| 与同卷 q1 角度重叠 | 1 |
| 与同卷 q2 角度重叠 | 1 |
| 考点与题面不匹配 | 1 |
| 干扰项之间无区分性 | 1 |
| 与同卷 a4 角度重叠 | 1 |
| 同卷选项互为重复 | 1 |
| difficulty=3 标签高于实际 | 1 |
| 答案与解析矛盾 | 1 |
| 干扰项与正确项等价风险 | 1 |
| 解析算术错误 | 1 |
| 干扰项错因不成立 | 1 |
| 解析错因表述含混 | 1 |
| 定理复述 | 1 |
| 与兄弟任务卷 r2-q4 素材换皮重复 | 1 |
| 与知识点稿及兄弟卷换皮重复 | 1 |
| 与同卷 a4 素材重复 | 1 |
| 与兄弟任务卷 r2-q2/r2-q3 素材重复 | 1 |
| 与兄弟任务卷 r2-q4 素材重复 | 1 |
| 与知识点稿 c3 同族 | 1 |
| 与知识点稿 a2 换皮重复 | 1 |
| 与知识点稿 a4 考点重叠 | 1 |
| 选项之间非独立 | 1 |
| 与知识点稿 q1 换皮重复 | 1 |
| 与兄弟卷 w26-q2 同族 | 1 |
| 与知识点稿 a2 及兄弟卷 w26-q3 同族 | 1 |
| 与知识点稿 c1 换皮重复 | 1 |
| 与兄弟任务卷 s0-q1/s0-q5 重复 | 1 |
| 与兄弟任务卷 s1-q3/s1-q5 重复 | 1 |
| 与兄弟任务卷 s0-q3 换皮重复 | 1 |
| 干扰项错误路径同质 | 1 |
| 与本卷 q5 选项 1 重复 | 1 |
| 与兄弟任务卷 s3-q4 考点重叠 | 1 |
| 与本卷 q5 选项 0 重复 | 1 |
| 与兄弟任务卷 r2-q1 考点重叠 | 1 |
| 套公式一次代入 | 1 |
| 错因表述与选项数值来源不符 | 1 |
| 与知识点稿 cs-104-q2 同构换皮 | 1 |
| 与知识点稿 cs-104-a2/c1 同族 | 1 |
| 与兄弟任务卷 s3-q4、r2-q2 考点重叠 | 1 |
| 卷内与 q1/q2 重复 | 1 |
| 与知识点稿 cs-104-q3、兄弟卷 s3-q3 重复 | 1 |
| 与知识点稿 cs-111-a2 同知识点 | 1 |
| 卷内与 q5 重复 | 1 |
| 与知识点稿 cs-111-c1 换皮重复 | 1 |
| 同节点内重复 | 1 |
| 干扰项为明显反面陈述 | 1 |
| 固定结构复述 | 1 |
| 卷内与 q1/q3 重复 | 1 |
| 与知识点稿 cs-111-q3 同族 | 1 |
| 与本卷 q3 同为层次顺序记忆 | 1 |
| 正确项明显最长、答案由措辞完整度暴露 | 1 |
| 与兄弟卷 r6-2026-10-21-cs-118-q5 选项 0 重复 | 1 |
| 与本卷 q1 同为层次顺序记忆 | 1 |
| 与兄弟卷 h6-2026-10-28-cs-118-1-q1 重复 | 1 |
| 功能归属单点查表 | 1 |
| 与兄弟卷 r6-2026-10-21-cs-118-q1/q5 重复 | 1 |
| 与兄弟任务卷 s0-q1/s0-q4 同族 | 1 |
| 与兄弟任务卷 s1-q5/r2-q4 同族 | 1 |
| 与兄弟任务卷 r2-q3/s1-q3 换皮重复 | 1 |
| 与兄弟任务卷 r2-q5/s1-q4 同族 | 1 |
| 与兄弟节点 cs-126-a3 计算形式相近 | 1 |
| 与兄弟节点 cs-126-c3 同族 | 1 |
| 解析中两处错因与选项数值不符 | 1 |
| 选项自带算式、答案由措辞直接暴露 | 1 |
| 与本卷 q2 同源 | 1 |
| 机制名复述 | 1 |
| 与知识点稿 cs-126-a4 选项 2 重复 | 1 |
| 与知识点稿 cs-126-a4 同形多选 | 1 |
| 与本卷 q5 选项 2 重复 | 1 |
| 题干用词直接暴露答案 | 1 |
| 干扰项与情境直接矛盾、一眼可辨 | 1 |
| 与本卷 q5 选项 3 同词条 | 1 |
| 干扰项为不成句或语义荒谬表达 | 1 |
| 与本卷 q5 选项 0 同词条 | 1 |
| 解析中关于 recommend 用法的说法不准确 | 1 |
| 词义直查、定义原句识别 | 1 |
| 与本卷 q1/q2/q3 同词条重复 | 1 |
| 与兄弟卷 w5-q5/w7-q5 同型 | 1 |
| 与兄弟卷 w6-q3 换皮重复 | 1 |
| 与兄弟卷多份同槽位重复 | 1 |
| 正确项为唯一含方法说明的长选项 | 1 |
| 与本卷 q1/q2/q3 结论重复 | 1 |
| 与兄弟卷多份第五题同型 | 1 |
| 干扰项在句法语义上均不成立 | 1 |
| 未真正考查通读全篇 | 1 |
| 词汇复现泄漏答案 | 1 |
| 干扰项在语境上均不可能 | 1 |
| 与兄弟卷 w18-q1 同考点重复 | 1 |
| 与兄弟卷 w7-q4/w7-q5 同考点重复 | 1 |
| 与兄弟卷 w16-q1/q2、w6-q2 相邻重复 | 1 |
| 与兄弟卷 w19-q5 同型同答案集合 | 1 |
| 与兄弟任务卷 s0-q3 重复 | 1 |
| 与本稿 a4 选项 1 同知识点 | 1 |
| 行为约定复述 | 1 |
| 与兄弟任务卷 s0-q4、r2-q4 重复 | 1 |
| 与兄弟任务卷 s0-q5 同型同答案集合 | 1 |
| 与本稿 a4 选项 1、2 同知识点 | 1 |
| 单点查表加一次代入 | 1 |
| 与兄弟任务卷 r2-q2 同族 | 1 |
| 与本稿 q3 选项 1、2 同知识点 | 1 |
| 与兄弟任务卷 r2-q3 相邻 | 1 |
| 与兄弟卷 s0-q2 代码骨架近重复 | 1 |
| manifest 声称与 s0 稿不重合但与源稿不符 | 1 |
| 干扰项错因勉强成立 | 1 |
| 错因表述不准确（未指出同样编译失败） | 1 |
| 与知识点稿 q2 同族 | 1 |
| 单点代入、无新增判断量 | 1 |
| 与兄弟卷 s0-q1 同族 | 1 |
| 与知识点稿 a3 同一知识点 | 1 |
| 干扰项为同一步骤的记号错误 | 1 |
| 干扰项为同一步骤的算术或记号错误 | 1 |
| 干扰项措辞形成形式提示 | 1 |
| 与 a2 同函数同考点 | 1 |
| 标准反例的记忆识别 | 1 |
| 多项互不相关缺少统一推理 | 1 |
| 与 a4 同分母同模板 | 1 |
| 与 q2 同函数同考点 | 1 |
| 干扰项为任意数 | 1 |
| 干扰项只在常数项与斜率上变化 | 1 |
| 与 a1 同分母同模板 | 1 |
| 题面给出的 f(1)=3 未被答案用到 | 1 |
| 答案符号暴露 | 1 |
| 解析中因果链缺一句 | 1 |
| 干扰项层次偏薄 | 1 |
| 干扰项为同一步骤的算术失误 | 1 |
| 干扰项为其他三个式子而非错误结论 | 1 |
| 干扰项仅一处绝对化措辞 | 1 |
| 与 a1 同模板 | 1 |
| 同卷与 q2 考点重复 | 1 |
| 与 q1 同模板 | 1 |
| 与 a3 同模板 | 1 |
| 错项路径描述与数值不匹配 | 1 |
| 干扰项多为算术滑步 | 1 |
| 与 a2 同模板 | 1 |
| 端点取值严格说不在定义域内 | 1 |
| 干扰项多为任意数值 | 1 |
| 错因描述与数值对应不精确 | 1 |
| 被积式恰为全微分使整题可一步塌缩 | 1 |
| 干扰项仅为漏段与弧长混淆 | 1 |
| 假项是唯一带绝对化措辞的选项 | 1 |
| 与兄弟稿内容重叠 | 1 |
| 步骤原句识别 | 1 |
| 选项为程序陈述而非实例判断 | 1 |
| 与兄弟稿 q3 同考点（特征向量单位化） | 1 |
| 与同节点兄弟稿 q4 素材完全相同（换皮重复） | 1 |
| 与兄弟稿 q1、q5 内容重叠 | 1 |
| 与同节点任务卷 r2 q1 同族 | 1 |
| 与同节点任务卷 r2 q1 只改数字 | 1 |
| 与同节点任务卷 r2 q4、q5 内容重叠 | 1 |
| 与同节点任务卷 s0 q2 分布取值置换 | 1 |
| 与同节点任务卷 r2 q3 同构且中间值相同 | 1 |
| 结论表述绝对化：题设不足以断定 U 与 V 不独立 | 1 |
| 解析以单个反例代替对全体情形的论证 | 1 |
| 与兄弟卷 r2 q1 共用同一总体 U(0,θ) | 1 |
| 与 q4 共用「分母取 n 而非 n−1」这一辨析点 | 1 |
| 与 q2 同族且更简单 | 1 |
| 错因路径与数值不匹配 | 1 |
| 与 q1 同图同执行，答案即 q1 的求和 | 1 |
| 与 q1 同图，仅换起点问第一轮 | 1 |
| 第 3 项与兄弟卷 r2 q2 内容重叠 | 1 |
| 与 q5 第 1 项同源 | 1 |
| 与 q2 同族（同一公式的反向） | 1 |
| 与兄弟卷 W25 q5 落在同一知识点 | 1 |
| 与 q1 同源 | 1 |
| 与同节点任务卷 s0 q1 只改数字 | 1 |
| 与同节点任务卷 s0 q2 只改数字 | 1 |
| 与同节点两稿的选项同源 | 1 |
| 与同节点任务卷 s0 q1、q2 合并重复 | 1 |
| 较难槽位（c1）实际只含两步推导 | 1 |
| 错项路径与数值不匹配 | 1 |
| 与同节点 a4 素材相近 | 1 |
| 与兄弟稿 s0 q1/q2/q4 内容重叠 | 1 |
| 与兄弟稿 s1 q1 换皮重复 | 1 |
| 错误项与兄弟稿 r2 q5 逐字重复 | 1 |
| 与兄弟稿 s2 q2/q5 换皮重复 | 1 |
| 与兄弟稿 s2 q1/q4 换皮重复 | 1 |
| 与二轮兄弟稿 r2 的 q3/q4/q5 高度重复 | 1 |
| 与基础兄弟稿 s0/s1/s2 多题同源 | 1 |
| 定义/名称原句识别 | 1 |
| 记忆对照型题目 | 1 |
| 题干已把关键条件写明，推理空间偏小 | 1 |
| 与节点稿 c2、兄弟稿 r2 q4 结论同源 | 1 |
| 正确项整体略长，措辞有轻微形式提示 | 1 |
| 第 4 项结论与节点稿 c2 重合 | 1 |
| 与前一日同节点稿 r6-2026-10-20-cs-118 q5 第 3 项换皮重复 | 1 |
| 与后续稿 h6-2026-10-28-cs-118-1 q5 第 3 项换皮重复 | 1 |
| 数据单元名称与兄弟稿 h6-2026-10-28-cs-118-1 q4 重叠 | 1 |
| 功能维度与节点稿 cs-118-q1 同源 | 1 |
| 跨稿换皮重复 | 1 |
| 唯一错误项是方向颠倒，其余为前一日已交付内容 | 1 |
| 与前一日同节点稿 r6-2026-10-20-cs-118 q5、q2 重合 | 1 |
| 与任务卷 h6-2027-02-25-cs-126-r2 q4 换皮重复 | 1 |
| 定义/数值原句识别 | 1 |
| 前三个正确项均为教材规则复述 | 1 |
| 与任务卷 h6-2027-02-25-cs-126-r2 q1、q2、q5 逐条对应 | 1 |
| 机械重复同一运算，无关键条件判断 | 1 |
| 题给条件（ssthresh=16）恰好不产生作用 | 1 |
| 与同卷 a2、c1 属同一规则的参数变体 | 1 |
| 与同卷 c1 的增量仅为门限与轮数 | 1 |
| 错误项之一（16 MSS）属概念性错误而非算术滑步，已由解析点明 | 1 |
| 同卷 q1 已给出取小规则，存在轻度同卷提示 | 1 |
| 推理步数偏少（两步） | 1 |
| 第 1、3 项与基础任务卷 s0 的 q2、q4 内容重复 | 1 |
| 第 2 项较为直白 | 1 |
| 与同卷 a2 的增量仅为门限与轮数 | 1 |
| 与任务卷 r2 q3 同属窗口演化规则 | 1 |
| 与任务卷 r2 q1、q2 考的是同一条分支 | 1 |
| 快恢复的 cwnd 取值采用教材简化口径，未注明依据 | 1 |
| 错误项 100 与 200 只反推了可达吞吐率，未给出具体错因路径 | 1 |
| 与节点 cs-118 的带宽时延积题属同一族知识 | 1 |
| 定义/动作原句识别与配对 | 1 |
| 与知识点题库稿 cs-126-q3 重复 | 1 |
| 正确项把完整推导写进选项文本，构成措辞提示 | 1 |
| 与知识点题库稿 cs-126-a1/a2/c1 同属一个计算规则族 | 1 |
| 单公式直接识别 | 1 |
| 与知识点题库稿 cs-126-q1 换皮重复 | 1 |
| 第 1 项考的是术语理解而非机制推理，深度有限 | 1 |
| 与知识点题库稿 cs-126-q3 的第 2、3 项重复 | 1 |
| 与同卷 q5 第 3 项重复 | 1 |
| 与同卷 q5 第 4 项重复 | 1 |
| 词缀固定义记忆（背过即答） | 1 |
| 与同卷 q1、q3 泄题 | 1 |
| 干扰项仅一处精细 | 1 |
| 例句过短，句末状语语序不自然 | 1 |
| 例句过短，成分线索明显 | 1 |
| 同卷复述（结论已由 q1–q4 给出） | 1 |
| 正确项与错误项长度相近，无形式提示 | 1 |
| 材料较短，干扰项的矛盾点较直白 | 1 |
| 错误项 the lights 的排除依赖比较结构，路径较短 | 1 |
| 三个错误项均为材料中其他事实，干扰强度中等 | 1 |
| 题面给出的是通用规则而非材料内定位，材料利用偏弱 | 1 |
| 错误项中有两项明显荒谬 | 1 |
| 同卷复述（三个正确项均为前题已给结论） | 1 |
| 唯一新增项为直接细节复述 | 1 |
| 与同节点二轮稿 q5 同一模板 | 1 |
| 与同节点知识点稿 cpp-067-q3 及周更稿 w5/w11 重复 | 1 |
| 与同节点知识点稿 cpp-067-q3 及周更稿 w5/w18 重复 | 1 |
| 规则记忆型多选（第 1、2 项为同一条规则） | 1 |
| 与同节点知识点稿及周更稿重复 | 1 |
| 与同节点任务卷 s0 q4、r2 q3 覆盖同一事实 | 1 |
| 第 4 项与同卷 q2 重复 | 1 |
| 第 1、2 项在 a2/a4/c3 被再次考查 | 1 |
| 两个干扰项（11、22）区分度偏弱 | 1 |
| 与同卷 a4/c3 属同一「元素偏移」族 | 1 |
| 解析措辞失准（称「输出 1 2」，但程序无输出语句） | 1 |
| 两个错误项一眼可辨 | 1 |
| 与同卷 q3/a2/c3 属同一「元素偏移」族 | 1 |
| 与同卷 q3/a4 的偏移族相邻 | 1 |
| 错误项 11 的错因在解析中说得含糊 | 1 |
| 难度标签与内容一致（较难档） | 1 |
| 与同卷 a2/a4 属同一「元素偏移」族，未增加新思维要求 | 1 |
| 槽位 c3 要求构造/反例/恒成立/最值类，本题只是同族第三次追踪 | 1 |
| 错误项只是 q3 已考过的字节/元素之别 | 1 |
| 干扰项质量偏弱（两项无依据） | 1 |
| 推理高度不足（一条规则即可作答） | 1 |
| 与同卷 q2 为同一程序形状的镜像，增量仅在形参类型 | 1 |
| 干扰项中「r2」一项可编译，读者需先做完两轴判断才能排除 | 1 |
| 同卷复述（三个正确项均为 q1、q2、q3 的结论） | 1 |
| 唯一新增内容是唯一错误项 | 1 |
| 题面歧义 | 1 |
| 与同卷 q1 同型重复 | 1 |
| 选项依赖余项形式 | 1 |
| 与同卷 a4 重复 | 1 |
| 与同卷 a2、a4 同型重复 | 1 |
| 与同卷 a2、a3 同型重复 | 1 |
| 机械计算偏多 | 1 |
| 复算方式偏弱 | 1 |
| 与同卷 q4 同型重复 | 1 |
| 与同卷 q2 同型重复 | 1 |
| 与同卷 q5 素材相近 | 1 |
| 与兄弟卷 r2-q5 题目相邻 | 1 |
| 与兄弟卷 r2-q4 题目相邻 | 1 |
| 与兄弟卷 s0-q3 同模板 | 1 |
| 选项集完全重复 | 1 |
| 干扰项错因表述不严谨 | 1 |
| 与兄弟卷 r2-q2 同模板 | 1 |
| 与基础卷同族对照 | 1 |
| 选项表述不严谨 | 1 |
| 与基础卷 q5 选项直接重叠 | 1 |
| 选项表述有歧义 | 1 |
| 与基础卷 q4 同知识点重复 | 1 |
| 与基础卷 q5 同型且答案下标集合相同 | 1 |
| 与兄弟卷 s0-q3 近乎同题 | 1 |
| 与兄弟卷 r2-q1 同知识点重复 | 1 |
| 与兄弟卷 r2-q3、r2-q4 同知识点重复 | 1 |
| 与兄弟卷 r2-q2 同构换皮 | 1 |
| 与基础卷同知识点重复 | 1 |
| 与基础卷 s2-q1、s2-q4 同知识点重复 | 1 |
| 与基础卷同题换皮 | 1 |
| 与基础卷同构换皮 | 1 |
| 答案下标集合与同节点四卷雷同 | 1 |
| 解析推导错误 | 1 |
| 数值不自洽 | 1 |
| 选项无唯一正解 | 1 |
| 与同卷 q1、q5 知识点重叠 | 1 |
| 与基础卷 s0-q4 辨析路径相近 | 1 |
| 与同卷 q1、q3 知识点重叠 | 1 |
| 与同卷 q5 同源 | 1 |
| 事实罗列无推理 | 1 |
| 与兄弟卷 s2-q2、r2-q4 知识点重复 | 1 |
| 与兄弟卷 s2-q5 同构换皮 | 1 |
| 与兄弟卷 s0-q4、r2-q4 知识点重复 | 1 |
| 与兄弟卷 s0-q3 知识点重复 | 1 |
| 与兄弟卷 s1-q4、s1-q5 同知识点重复 | 1 |
| 与兄弟卷 s1-q3 同型换皮 | 1 |
| 错因表述不精确 | 1 |
| 与兄弟卷 s2-q2、s3-q1、s3-q5 同知识点重复 | 1 |
| 与兄弟卷 s1-q3、s1-q4 同型重复 | 1 |
| 与兄弟卷 s1-q3 同型重复 | 1 |
| 与兄弟卷 s2-q1、s2-q4、r2-q2 同知识点重复 | 1 |
| 语境已直接泄露答案 | 1 |
| 答案由长度与完整度暴露 | 1 |
| 与兄弟卷 w21-q4、w23-q3、w25-q4 同结构重复 | 1 |
| 与兄弟卷 w26-q4、w22-q1 同结构重复 | 1 |
| 与兄弟卷 w22-q4、w23-q2 同结构重复 | 1 |
| 错误项明显最短 | 1 |
| 与兄弟卷 s0-q1 同题型重复 | 1 |
| 与兄弟卷 s0-q2 同题型重复 | 1 |
| 未覆盖节点目标中的复现与段落排序 | 1 |
| 与兄弟卷 w15-q1 同知识点重复 | 1 |
| 与兄弟卷 w9-q4 同知识点重复 | 1 |
| 与兄弟卷 w16-q4 同知识点重复 | 1 |
| 与兄弟卷 s0-q1 同知识点重复 | 1 |
| 难度标签违反 1 已废止 | 1 |
| 干扰项依据偏弱 | 1 |
| 与兄弟卷 s0-q2 同知识点重复 | 1 |
| 难度接近中等上沿 | 1 |
| 与兄弟卷 s0-q1、s0-q5 及节点题库 q1 同知识点重复 | 1 |
| 与节点题库 a3 同题重复 | 1 |
| 与节点题库 a4、r2-q5 第三项同知识点重复 | 1 |
| 措辞泄题 | 1 |
| 题干前提与选项不匹配 | 1 |
| 素材跨卷重复 | 1 |
| 反例由选项代给 | 1 |
| 素材同卷重复 | 1 |
| 解析中理由表述需精确 | 1 |
| 与本稿 revisionNote 自述矛盾 | 1 |
| 干扰项错因表述偏弱 | 1 |
| 与同节点兄弟卷判定冲突 | 1 |
| 干扰项错因未给具体例子 | 1 |
| 与同节点知识点稿同类重复 | 1 |
| 与 q1 内容重叠 | 1 |
| 与兄弟卷角度部分重叠 | 1 |
| 同卷与 q1 内容重叠 | 1 |
| 与兄弟卷内容重叠 | 1 |
| 与兄弟卷同源 | 1 |
| 干扰项错因描述不具体 | 1 |
| 答案集存疑 | 1 |
| 与同节点知识点稿判定冲突 | 1 |
| 题面自泄答案 | 1 |
| 无数据无计算 | 1 |
| 与同节点知识点稿部分同构 | 1 |
| 干扰项错因描述失当 | 1 |
| 与兄弟卷只改数字 | 1 |
| 词形透明度导致语境推断被短路 | 1 |
| 解析检验法不足以排除干扰项 | 1 |
| 正确项一眼可辨 | 1 |
| 题面缺 include 指令（自包含性不足） | 1 |
| 题面未标注语言标准版本 | 1 |
| 题面缺类型定义（自包含性不足） | 1 |
| 反例已写在选项内 | 1 |
| 干扰项错因与数值不对应 | 1 |
| 干扰项由正确项倍乘生成 | 1 |
| 超出节点前置范围 | 1 |
| 干扰项区分度有限 | 1 |
| 解析错因段为同义反复 | 1 |
| 题干直接给出待判的凹凸命名，判别点单一 | 1 |
| 解析未点明「f″=0 只是候选」这一关键步骤 | 1 |
| 与同卷 q5 内容重复 | 1 |
| 所选反例是本小节的标准例，识别性强于推理性 | 1 |
| 题干未自包含凹凸命名约定，答案依赖教材叫法 | 1 |
| 干扰项明显无关，判别点单一 | 1 |
| 与同卷 q1、q3 内容重复 | 1 |
| 多选正确项均为公式复述 | 1 |
| 与同卷 q1、a4 内容重复 | 1 |
| 答案可能被公式记忆替代 | 1 |
| 解析错因质量偏弱 | 1 |
| 解析中间式写法不成立 | 1 |
| 判别维度单一 | 1 |
| 干扰项同型 | 1 |
| 与同卷 q1、q4 知识点集中重复 | 1 |
| 题干未给出可判定的具体样本空间 | 1 |
| 缺具体场景 | 1 |
| 多选正确项多为定律复述 | 1 |
| 与兄弟卷同素材重复 | 1 |
| 与同卷 q5 的 α 概念重复 | 1 |
| 与同卷 q5 的错误项同源 | 1 |
| 干扰项结论与理由自洽易致误选 | 1 |
| 与同卷 q3 同源 | 1 |
| 选项「含自环的图」存在歧义 | 1 |
| 与同卷 q1、q3、q4 重复 | 1 |
| 题干已给出判别特征 | 1 |
| 顺序复述 | 1 |
| 与同卷 c1 同型重复 | 1 |
| 题干已给出关键推理依据 | 1 |
| 与同卷 a3 主题相邻 | 1 |
| 与同卷 a2 同型重复 | 1 |
| 与兄弟卷解析内容重复 | 1 |
| 题干直接给出待判事实 | 1 |
| 选项与题干一一对应无需推理 | 1 |
| 题干问「处理」而正确项讲「根源」，题答指向不齐 | 1 |
| 与同卷 q2、q3、q4 内容重复 | 1 |
| 干扰项错因同型（页段对调重复出现两次） | 1 |
| 干扰项表述不严谨 | 1 |
| 选项长度差（正确项最长） | 1 |
| 纯记忆复述（三步固定顺序） | 1 |
| 干扰项区分点集中在第一步 | 1 |
| 与兄弟卷 s0-q5 同构换皮 | 1 |
| 与 manifest.revisionNote 声明的范围相抵触 | 1 |
| 正确项长度略长于其余三项 | 1 |
| 与同卷 q1 内容相邻 | 1 |
| 与同卷 q1、q4 内容重复 | 1 |
| 词根释义直接识别 | 1 |
| 后缀词性直接识别 | 1 |
| 与同卷 q2 同型 | 1 |
| 词缀义直接识别 | 1 |
| 干扰项多与句义直接矛盾 | 1 |
| 正确项由构词字面直接得出 | 1 |
| 未提供具体句子供检验 | 1 |
| 与兄弟卷 english-130-r2-q3 同构换皮 | 1 |
| 与兄弟卷 english-130-s0-q3 同构换皮 | 1 |
| 与同卷 q1、q2、q4 重复 | 1 |
| 未提供待译句子供检验 | 1 |
| 与同卷 q2、q4 重复 | 1 |
| 与同节点前一周 cpp-keep-w19-q4 考点相邻 | 1 |
| 单一事实判断 | 1 |
| 与同卷 q1 的输出连排知识重叠 | 1 |
| 两个正确项是同一事实的两种说法 | 1 |
| 第三正确项属泛泛常识 | 1 |
| 与兄弟卷 s0-q4 同知识点重复 | 1 |
| 与同卷 q2、q3、q4 重复 | 1 |
| 与兄弟卷 cpp-077-r2-q2 同题重复 | 1 |
| 干扰项为同一规则的错误变体 | 1 |
| 与同卷 a4 同型重复 | 1 |
| 答案由措辞直接暴露（正确项含题干的关键词 RAII） | 1 |
| 与同卷 a1 同型重复 | 1 |
| 反例素材重复 | 1 |
| 与兄弟卷同构 | 1 |
| 只换包装 | 1 |
| 与同卷 a1 同构 | 1 |
| 干扰项本身为真命题 | 1 |
| 答案键指向错误选项 | 1 |
| 正式资产同样带错键 | 1 |
| 与同卷 q4 重复 | 1 |
| 结论识别 | 1 |
| 缺少可计算的判据 | 1 |
| 与同卷 q1/q2 重复 | 1 |
| 干扰项明显可排除 | 1 |
| 流程背诵 | 1 |
| 与兄弟卷同构重复 | 1 |
| 与兄弟卷相邻重复 | 1 |
| 背诵式清单题 | 1 |
| 背诵式定位词 | 1 |
| 正确项直引定义措辞 | 1 |
| 与兄弟卷错误项重复 | 1 |
| 答案由原句直查暴露 | 1 |
| 答案由唯一合语法项暴露 | 1 |
| 答案由唯一带词形标记项暴露 | 1 |
| 与二轮卷同考点 | 1 |
| 答案由措辞对比确定 | 1 |
| 干扰项无错因路径 | 1 |
| 答案由代码字面暴露 | 1 |
| 与二轮卷同代码模板换数字 | 1 |
| 与任务卷同构换皮 | 1 |
| 与任务卷同型换皮 | 1 |
| 与本卷 q1 重复 | 1 |
| 正确项可凭背诵教材原句直接得出 | 1 |

## 七、阶段二（实质改写）进度

- 分母：555 份 / 3525 题
- 已改：104 份 / 655 题（18%）
- 已落盘台账：9 / 50 组

> 进行中（台账已部分落盘，**未计入下表与统计**）：phase2-rewrite-08 9 份 / 60 题；phase2-rewrite-14 5 份 / 35 题

| 批次 | 源稿 | 题目 | 重写 | 微修 | 保留 | 学术通过 | 中等以上 | 待重写 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| phase2-rewrite-01 | 12 | 75 | 41 | 17 | 17 | 53 | 22 | 0 |
| phase2-rewrite-02 | 12 | 75 | 27 | 33 | 15 | 27 | 48 | 0 |
| phase2-rewrite-03 | 12 | 75 | 22 | 9 | 44 | 68 | 7 | 0 |
| phase2-rewrite-04 | 12 | 75 | 37 | 11 | 27 | 46 | 29 | 0 |
| phase2-rewrite-05 | 12 | 75 | 41 | 34 | 0 | 41 | 34 | 0 |
| phase2-rewrite-06 | 11 | 70 | 33 | 37 | 0 | 0 | 70 | 0 |
| phase2-rewrite-07 | 11 | 70 | 43 | 14 | 13 | 43 | 27 | 0 |
| phase2-rewrite-09 | 11 | 70 | 22 | 15 | 33 | 0 | 70 | 0 |
| phase2-rewrite-10 | 11 | 70 | 27 | 31 | 12 | 0 | 70 | 0 |

合计动作：重写 293 / 微修 201 / 保留 161；改后状态：学术通过 278 / 中等以上估计通过 377 / 待重写 0 / 接入阻塞 0。

> 阶段二只认「题面真的改了、且改后达中等以上」；「保留」题的前后哈希逐题比对一致，不算改动量。

