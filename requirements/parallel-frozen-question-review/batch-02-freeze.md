# 并行B：冻结题稿独立复核 —— 批次 02 冻结输入（与批次 01 不重叠）

> 同一冻结提交 `9c5c44d`，同一只读口径。批次 01 覆盖阶段二实质重写与曾错答案键，
> 批次 02 用来补**英语、C++、保留题基线、融合题**的覆盖缺口。

## 冻结来源

| 项 | 值 |
|---|---|
| 冻结提交 SHA | `9c5c44d`（与批次 01 相同） |
| 阶段一台账 | `requirements/medium-plus-2026-10-21/ledger/phase1-read-19.json` |
| 阶段二台账 | `requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-19.json` |
| 曾错答案键台账 | `requirements/medium-plus-2026-10-21/known-defect-handoff.json` |
| 冻结索引 | `requirements/parallel-frozen-question-review/freeze-index.json` |

## 批次 02 题量与分工（26 题，与批次 01 零重叠）

| 分片 | 题数 | 学科 | 风险取向 |
|---|---|---|---|
| part-5 | 11 | 英语 | 从句/省略/词汇多选真值，干扰项是否同样成立 |
| part-6 | 9 | C++ + 数学 | C++17 真实编译求值；曲线积分/分部积分数值推导 |
| part-7 | 6 | 408 | 文件分配与链路层保留题基线核对 |
| 合计 | **26** | english 11 / cpp 6 / cs 4 / math 5 | — |

## 分片题号

### part-5（11）
```
english-133-q3
english-133-a1
english-133-a2
english-133-a3
english-133-a4
english-133-c1
english-133-c2
english-133-c3
h6-2027-01-17-english-132-r2-q4
h6-2027-05-11-english-vocab-keep-w19-q1
h6-2027-05-11-english-vocab-keep-w19-q2
```

### part-6（9）
```
h6-2027-07-04-cpp-keep-w26-q2
h6-2027-07-04-cpp-keep-w26-q3
h6-2027-07-04-cpp-keep-w26-q4
h6-2027-07-04-cpp-keep-w26-q5
cpp-076-q3
math-044-q1
math-044-q2
math-044-c3
h6-2026-11-30-math-024-s0-q1
```

### part-7（6）
```
h6-2027-04-12-cs-115-r2-q1
h6-2027-04-12-cs-115-r2-q2
h6-2027-04-12-cs-115-r2-q3
h6-2027-04-12-cs-115-r2-q4
h6-2027-01-12-cs-120-r2-q1
h6-2027-01-12-cs-120-r2-q2
```

## 判据与纪律

与批次 01 第 5 节完全一致：先 blind 独立求解再看答案；数值用 Python 精确复算；
C++ 用 `g++ -std=c++17` 真实编译运行并排除未定义/未指定行为；英语必须给文本证据；
难度须给「基于内容估计」的具体依据；发现只分「确定错误 / 难度不足 / 证据不足」三类；
只写 `requirements/parallel-frozen-question-review/findings/part-{5,6,7}.md`，不动源稿。
