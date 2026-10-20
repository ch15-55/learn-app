# 并行质量线 B：8.5 分收口

日期：2026-10-20。分支 `codex/parallel-85-20261020`，基线 `b86b6f9`（2.0.6/code49）。**第 2 轮更正已合入**：先读 `corrections-20261020-round2.md`（C0–C5），它覆盖下列任何与之冲突的旧表述。

这条线只做质量收口，不实现业务功能、不改 App 源码、不补题稿、不升版本。主线 A 的 A01–A06、F10 接入、小测范围、设备保护、发行与验收矩阵仍由 A 负责。

## 阅读顺序

0. `corrections-20261020-round2.md` —— **第 2 轮更正记录**：包 Availability（2.0.7 已交付但二进制被覆盖）、样本来源 1.7.4、4 工作日、签名概念、nextExercise 撤回、用户配置。
1. `target-and-stop-rules.md` —— 8.5 分的权重、分档、五道停止门槛（评分规则不能被结果倒推）。
2. `study-week-feasibility.md` —— 真实周审计（更正版：双状态口径 + 脚本现算摘要）。
3. `daily-journey-findings.md` —— 五条日常旅程：源码基线 + 合成设备实测 9 步。
4. `final-85-assessment.md` —— 2.0.6 记 5.0/10（4.5–5.5）；2.0.7 记"证据不足，不评分"。
5. `evidence-index.md`、`seven-day-observation.md` —— 证据怎么复用、七天怎么观察。
6. `handoff-to-main.md` —— 四类交接：已确认 / 未复现已修 / 仅静态风险 / 条件阻塞。
7. `dedup-and-scope.md` —— 与 A 的去重表和写入边界。

## 一句话结论

2.0.6 按证据评 5.0/10，未达 8.5；2.0.7 已交付但 B 只拿到清单级身份（二进制被主线推进覆盖），本结论**不外推**。缺口集中在"五题闭环覆盖"与"真实使用观察"，另外两条确定问题是卡住对话框的材料入口断链与"已排超过当日可用空档"的排程形状。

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
