# 并行质量线 B：8.5 分收口

日期：2026-10-20。分支 `codex/parallel-85-20261020`，基线 `b86b6f9`（2.0.6/code49）。

这条线只做质量收口，不实现业务功能、不改 App 源码、不补题稿、不升版本。主线 A 的 A01–A06、F10 接入、小测范围、设备保护、发行与 65 条矩阵仍由 A 负责。

## 阅读顺序

1. `target-and-stop-rules.md` —— 8.5 分的权重、分档、五道停止门槛（先看这个，评分规则不能被结果倒推）。
2. `study-week-feasibility.md` —— 真实周 21 项任务，学生到底做不做得完。
3. `daily-journey-findings.md` —— 五条日常旅程要几步、填什么、哪里会迷路。
4. `final-85-assessment.md` —— 当前 5.0/10（4.5–5.5），结论"尚未达到"。
5. `evidence-index.md`、`seven-day-observation.md` —— 证据怎么复用、七天怎么观察。
6. `handoff-to-main.md` —— 给 A 的 7 个新问题与集成输入。
7. `dedup-and-scope.md` —— 与 A 的去重表和写入边界。

## 一句话结论

按当前证据，2.0.6 达不到 8.5：缺的不是功能数量，是"每任务五题"和"真实使用"两块。工作日计划本身也贴着甚至超过可用时段，五题与订正没有进入时长。

## 复现分析器

```bash
python tools/parallel_85/audit_study_week.py \
  --snapshot <设备导出的课表/计划快照.json> \
  --days <14 天计划导出.json> \
  --quizzes app/src/main/assets/horizon_task_quizzes.json \
  --start 2026-10-19 --days-count 7 \
  --out requirements/evidence/parallel-85/<轮次>/study-week-real-export.json
```

分析器只做"日历占用 vs 已排负荷"的对账，不重写排程；输出已去除课名、上课时间、姓名、院校。原始导出留在本机，不入库。
