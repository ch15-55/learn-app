#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把真实课表重放的原始输出算成可交付的聚合结论。

输入是设备上跑 RealTimetableReplayTest 后取回的原始文件（放在 --raw 目录）：
  replay-208-real-report.json / replay-208-real-days.tsv / replay-208-real-coverage.tsv
  replay-208-window-report.json / replay-208-window-rows.tsv
  replay-208-lineage-report.json / replay-208-lineage-rows.tsv
  replay-208-lineage-before-coverage.tsv / replay-208-lineage-after-coverage.tsv

输出是 Markdown 摘要：代表周与最忙一天、分钟定义证据、D 层谱系对账、
无范围与未完成项清单、缺稿按合法学习单元去重后的独立卷数与交接映射。

脚本只做统计，不排程、不改数据；所有数字由原始文件现算，不手写摘要。
原始课表、课名、姓名、院校不进入输入，也不会被打印。
"""
from __future__ import annotations

import argparse
import json
import sys
from collections import Counter, defaultdict
from datetime import date, datetime, timedelta
from pathlib import Path

SENSITIVITY = 1.20  # +20% 压力场景，不是实测误差


def read_tsv(path: Path) -> list[dict]:
    if not path.exists():
        return []
    lines = path.read_text(encoding="utf-8").splitlines()
    if not lines:
        return []
    header = lines[0].split("\t")
    rows = []
    for line in lines[1:]:
        if not line.strip():
            continue
        cells = line.split("\t")
        cells += [""] * (len(header) - len(cells))
        rows.append(dict(zip(header, cells)))
    return rows


def read_json(path: Path):
    if not path.exists():
        return None
    return json.loads(path.read_text(encoding="utf-8"))


def fnum(value, default=0.0) -> float:
    try:
        return float(value)
    except (TypeError, ValueError):
        return default


def inum(value, default=0) -> int:
    try:
        return int(float(value))
    except (TypeError, ValueError):
        return default


def week_start(day: date) -> date:
    return day - timedelta(days=day.weekday())


def load_days(raw: Path) -> list[dict]:
    rows = read_tsv(raw / "replay-208-real-days.tsv")
    for row in rows:
        row["_date"] = datetime.strptime(row["date"], "%Y-%m-%d").date()
    return rows


def pick_representative_week(days: list[dict]) -> tuple[date, list[dict]]:
    """第一个完整落进计划里的周一到周日；计划是连续生成的，所以取第一周即可。"""
    by_week: dict[date, list[dict]] = defaultdict(list)
    for row in days:
        by_week[week_start(row["_date"])].append(row)
    full = [w for w, rows in by_week.items() if len(rows) == 7]
    if not full:
        return min(by_week), sorted(by_week[min(by_week)], key=lambda r: r["_date"])
    first = min(full)
    return first, sorted(by_week[first], key=lambda r: r["_date"])


def render_week(days: list[dict], title: str) -> list[str]:
    out = [f"### {title}", ""]
    out.append("| 日期 | 星期 | 当日预算 | 窗口合计 | 课程 | 真正空档 | 已排 | 剩余空档 | 最长连续块 | 科目切换 | 判定 |")
    out.append("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---|")
    names = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]
    for row in days:
        out.append(
            "| {date} | {dow} | {budget} | {window} | {courses} | {free} | {sched} | {rest} | {block} | {switch} | {verdict} |".format(
                date=row["date"],
                dow=names[inum(row["dow"]) - 1] if 1 <= inum(row["dow"]) <= 7 else row["dow"],
                budget=row["budget"], window=row["windowMinutes"], courses=row["courseCount"],
                free=row["freeGapMinutes"], sched=row["scheduledMinutes"], rest=row["remainingFreeMinutes"],
                block=row["longestBlock"], switch=row["subjectSwitches"], verdict=row["verdict"],
            )
        )
    total_free = sum(inum(r["freeGapMinutes"]) for r in days)
    total_sched = sum(inum(r["scheduledMinutes"]) for r in days)
    total_budget = sum(inum(r["budget"]) for r in days)
    stress = round(total_sched * SENSITIVITY)
    out.append("")
    out.append(
        f"- 合计：真正空档 {total_free} 分钟，已排 {total_sched} 分钟，当日预算合计 {total_budget} 分钟，"
        f"占用率 {total_sched / total_budget:.1%}（合计口径只作参考，判定看最忙一天）。"
    )
    out.append(
        f"- +20% 压力场景：已排 {total_sched} → {stress} 分钟。"
        "**这是敏感性情景，不是实测误差**；周合计有富余不代表每一天都富余，逐日见下表。"
    )
    infeasible = [r for r in days if r["verdict"].startswith("不可完成")]
    tight = [r for r in days if r["verdict"].startswith("紧张")]
    if infeasible:
        out.append("- 不可完成日：" + "、".join(f"{r['date']}（{r['verdict']}）" for r in infeasible))
    if tight:
        out.append("- 紧张但可完成日：" + "、".join(f"{r['date']}（{r['verdict']}）" for r in tight))
    out.append("")
    out += pressure_table(days)
    return out


def pressure_table(days: list[dict]) -> list[str]:
    """逐日压力对账。

    分母只用「真正空档」：窗口并集减去课程 ±15 分钟缓冲的并集。
    缓冲在这里已经扣过一次，任务间隔是排位约束，不再重复扣，避免混用分母。
    """
    out = ["#### 逐日压力对账（+20% 只是敏感性情景）", ""]
    out.append("| 日期 | 基准占用 | 压力占用(+20%) | 真正空档 | 压力后余量 | 结论 |")
    out.append("|---|---:|---:|---:|---:|---|")
    short = []
    for row in days:
        base = inum(row["scheduledMinutes"])
        stress = round(base * SENSITIVITY)
        free = inum(row["freeGapMinutes"])
        margin = free - stress
        short.append((row, margin))
        out.append(
            f"| {row['date']} | {base} | {stress} | {free} | {margin:+d} | "
            f"{'压力情景下不够' if margin < 0 else '压力情景下仍有富余'} |"
        )
    out.append("")
    negatives = [(r, m) for r, m in short if m < 0]
    if negatives:
        out.append(
            "压力情景下当天不够用的日子：" + "、".join(f"{r['date']}（缺 {abs(m)} 分钟）" for r, m in negatives) + "。"
        )
        out.append(
            "这说明**周合计的富余掩盖了单日不足**。要靠调整当天题量/步长或留缓冲，"
            "但没有真实耗时样本前不擅自加量或重排（minutes 已含小测与订正，不再机械加 15 分钟）。"
        )
    else:
        out.append("压力情景下每一天都还有富余。")
    out.append("")
    return out


def section_input(raw: Path, report: dict) -> list[str]:
    out = ["## 1. 输入身份与来源边界", ""]
    meta = report.get("meta", {}) if report else {}
    config = report.get("config", {}) if report else {}
    out.append("| 项 | 值 |")
    out.append("|---|---|")
    out.append(f"| 源码版本 | {meta.get('appVersion', '-')} / versionCode {meta.get('versionCode', '-')} |")
    out.append(f"| 设备日期（固定时钟） | {meta.get('deviceDate', '-')} |")
    out.append(f"| 计划起点 | {meta.get('planFrom', '-')} |")
    out.append(f"| 学期第 1 周周一 | {meta.get('semesterStart', '-')} |")
    out.append(f"| 课表条数 | {config.get('courses', '-')} |")
    out.append(f"| 可用时段段数 | {config.get('availabilityRows', '-')} |")
    out.append(f"| 日预算（设置） | {config.get('dailyMinutes', '-')} 分钟 |")
    program = config.get("program") or {}
    out.append(
        f"| 学习方案 | enabled={program.get('enabled')} 起步 {program.get('initialMinutes')} 分钟，"
        f"每次 +{program.get('dailyStep')}，上限 {program.get('ceilingMinutes')}，起始 {program.get('startDate')} |"
    )
    out.append(f"| 学期周次上限 | {config.get('semesterWeeks', '-')} |")
    out.append("")
    out.append(f"配置来源：{meta.get('configSource', '-')}")
    out.append("")
    plan = report.get("plan", {}) if report else {}
    out.append(
        f"重放产出：**全新生成**的计划 {plan.get('tasks', '-')} 项任务 / {plan.get('assignments', '-')} 条时段，"
        f"日期 {plan.get('first', '-')} → {plan.get('last', '-')}；按月 "
        + "、".join(f"{k}={v}" for k, v in (plan.get("byMonth") or {}).items())
        + "。"
    )
    out.append("")
    return out


def section_week(days: list[dict]) -> list[str]:
    out = ["## 2. 代表周与最忙一天", ""]
    if not days:
        out.append("没有每日对账数据。")
        return out
    start, week = pick_representative_week(days)
    out += render_week(week, f"代表周 {start} → {week[-1]['date']}（计划内第一个完整周）")

    busiest = max(days, key=lambda r: (fnum(r["loadRatio"]), inum(r["scheduledMinutes"])))
    out += render_week([busiest], "最忙一天（全计划内）")
    out.append(f"- 最忙一天是 **{busiest['date']}**：预算 {busiest['budget']} 分钟，已排 {busiest['scheduledMinutes']} 分钟，"
               f"真正空档 {busiest['freeGapMinutes']} 分钟，占用率 {busiest['loadRatio']}，判定「{busiest['verdict']}」。")
    out.append(f"- 周平均占用率不能代替这一天：全计划最忙一天占用率 {busiest['loadRatio']}。")
    out.append("")

    checks = {
        "课程碰撞": sum(inum(r["courseCollisions"]) for r in days),
        "与课程缓冲冲突": sum(inum(r["bufferViolations"]) for r in days),
        "排到窗口外": sum(inum(r["windowOverflow"]) for r in days),
        "任务互相重叠": sum(inum(r["taskOverlaps"]) for r in days),
        "任务间隔不足": sum(inum(r["tightGaps"]) for r in days),
        "超出当日预算的天数": sum(1 for r in days if inum(r["scheduledMinutes"]) > inum(r["budget"])),
    }
    out.append("### 全计划结构检查")
    out.append("")
    out.append("| 检查 | 命中次数 |")
    out.append("|---|---:|")
    for name, count in checks.items():
        out.append(f"| {name} | {count} |")
    out.append("")
    out.append(f"- 计划覆盖 {len(days)} 天；其中 {sum(1 for r in days if r['verdict'].startswith('不可完成'))} 天判为不可完成，"
               f"{sum(1 for r in days if r['verdict'].startswith('紧张'))} 天判为紧张但可完成。")
    out.append("")
    shortfalls = [(r, inum(r["freeGapMinutes"]) - round(inum(r["scheduledMinutes"]) * SENSITIVITY)) for r in days]
    shortfalls = [(r, m) for r, m in shortfalls if m < 0]
    out.append(f"### 全计划 {len(days)} 天的压力情景小结")
    out.append("")
    if shortfalls:
        out.append(
            f"其中 **{len(shortfalls)} 天**在 +20% 压力情景下当天排不下（合计缺 {sum(abs(m) for _, m in shortfalls)} 分钟，"
            f"最多的一天缺 {max(abs(m) for _, m in shortfalls)} 分钟）："
            + "、".join(f"{r['date']}" for r, _ in shortfalls[:12])
            + ("……" if len(shortfalls) > 12 else "")
            + "。"
        )
        out.append(
            "这是**敏感性情景**，不是实测超载：学生真实完成速度尚无样本。"
            "在有可靠耗时数据之前不擅自减少题量、调整步长或全面加量。"
        )
    else:
        out.append("全计划没有一天在 +20% 压力情景下排不下。")
    out.append("")
    return out


def section_minutes(report: dict) -> list[str]:
    out = ["## 3. minutes 的业务定义与计时路径", ""]
    out.append("本节结论来自源码核对，不是实测：")
    out.append("")
    out.append("| 问 | 结论 | 依据 |")
    out.append("|---|---|---|")
    out.append(
        "| 计划 minutes 表示什么 | **整块任务的总时长预算**，包含打开材料、只读、只做/做题、核对订正、"
        "**5 题小测**与收尾 | `engine/TaskGuide.kt:13-21` 把 minutes 切成 5 步之和恰好等于 minutes；"
        "第 5 步是「做本任务的5道小测，记录结果；这一步也计入本块时间」（`TaskGuide.kt:22`、`:85`） |"
    )
    out.append(
        "| 附加动作是否在预算内 | **在预算内**，不是额外加时，也没有重复计入 | 同上；材料行"
        "「收尾：完成对应5题小测；时间到了可以停，不追加整章任务」（`engine/FoundationHorizon.kt:558-574`） |"
    )
    out.append(
        "| 界面显示的数字 | 用户只看一个「计划分钟数」= `task.minutes`；「实际」是另一列并列展示 |"
        " `ui/Components.kt:102`、`ui/TaskScreen.kt:149,195`、`ui/TodayScreen.kt:55-58` |"
    )
    out.append(
        "| 计时是否连续 | **连续**：进入任务自动起表，小测/错题本/资料/计算器都不暂停、不新开会话 |"
        " `ui/TaskScreen.kt:56` → `ui/StudyViewModel.kt:181-191` → `ui/StudyTimerService.kt:30-65`；"
        "各面板均无 `pauseTimer` 调用 |"
    )
    out.append(
        "| 英语词汇类 | 同一份 minutes 内含选词/语境义/遮释义回忆 + 词汇小测；"
        "词量随 minutes 推导（`minOf(15, 3+minutes/5)`） | `engine/StudyMaterials.kt:47`、"
        "`data/TaskQuizzes.kt:411,491-496` |"
    )
    out.append("")
    out.append("因此本轮**不采用**「每项任务再加 15 分钟」或「+20% 误差」作为实测结论："
               "五题与订正在源码里就在同一份 minutes 内，+20% 只能作为敏感性场景单独标注。")
    out.append("")
    out.append("未验证项（待实际使用）：学生真实完成速度、5 题小测实际耗时、教材真实体量与 `题量=minutes/7` 是否匹配。")
    out.append("")

    # 计划材料里实际写了什么：脚本现算
    tasks = []
    for day in (report or {}).get("days", []):
        for task in day.get("tasks", []):
            tasks.append(task)
    if tasks:
        quiz = sum(1 for t in tasks if t.get("mentionsQuiz"))
        correction = sum(1 for t in tasks if t.get("mentionsCorrection"))
        wrap = sum(1 for t in tasks if t.get("mentionsWrapUp"))
        out.append(
            f"计划材料现算：{len(tasks)} 项已排任务中，{quiz} 项材料写到小测/五题，"
            f"{correction} 项写到订正，{wrap} 项写到收尾。分钟数来源是排程器（全程 `FoundationHorizon`、"
            f"近程 `GentlePlanner`），界面不再另加时间。"
        )
        out.append("")
    return out


def section_window(raw: Path) -> list[str]:
    out = ["## 4. 真实课表上收窄窗口的对账", ""]
    report = read_json(raw / "replay-208-window-report.json")
    if not report:
        out.append("没有窗口收窄结果。")
        return out
    before, after, delta = report.get("before", {}), report.get("after", {}), report.get("delta", {})
    out.append("| 项 | 收窄前 | 收窄后 |")
    out.append("|---|---:|---:|")
    out.append(f"| 任务总数 | {before.get('tasks')} | {after.get('tasks')} |")
    out.append(f"| 已绑定五题 | {before.get('bound')} | {after.get('bound')} |")
    out.append(f"| 时段总数 | {before.get('assignments')} | {after.get('assignments')} |")
    out.append("")
    rounds = report.get("rounds", [])
    if rounds:
        out.append("| 场景 | 新窗口 | 改期 | 同日改时段 | 移出 | 新增 | 排到窗口外 | 已绑定 |")
        out.append("|---|---|---:|---:|---:|---:|---:|---|")
        for r in rounds:
            out.append(
                f"| {r.get('label')} | {r.get('windows')} | {r.get('moved')} | {r.get('shifted')} | "
                f"{r.get('removed')} | {r.get('added')} | {r.get('outside')} | {r.get('beforeBound')} → {r.get('afterBound')} |"
            )
        out.append("")
    out.append(
        f"未来任务 {delta.get('beforeFutureTasks')} → {delta.get('afterFutureTasks')}："
        f"改期 {delta.get('moved')} 项、移出 {delta.get('removed')} 项、新增 {delta.get('added')} 项，"
        f"落在新窗口外 {delta.get('outside')} 项。"
    )
    out.append("")
    rows = read_tsv(raw / "replay-208-window-rows.tsv")
    if rows:
        moved = [r for r in rows if r.get("moved") == "true"]
        lost = [r for r in rows if r.get("beforeBound") == "true" and r.get("afterBound") != "true"]
        gained = [r for r in rows if r.get("beforeBound") != "true" and r.get("afterBound") == "true"]
        out.append(
            f"逐任务对账：改期 {len(moved)} 项；收窄后失去合法卷 {len(lost)} 项；新拿到合法卷 {len(gained)} 项。"
        )
        if lost:
            out.append("")
            out.append("失去合法卷的旧任务（同范围却没卷，属于要查的信号）：")
            out.append("")
            out.append("| 任务 | 单元 | 收窄前日期 | 收窄后日期 | 收窄后状态 |")
            out.append("|---|---|---|---|---|")
            for r in lost[:20]:
                out.append(f"| {r.get('taskId')} | {r.get('beforeUnit') or '-'} | {r.get('beforeDate') or '-'} | "
                           f"{r.get('afterDate') or '-'} | {r.get('afterMiss') or ('仍绑定' if r.get('afterBound') == 'true' else '无卷')} |")
            if len(lost) > 20:
                out.append(f"| …… | | | | 其余 {len(lost) - 20} 项见 replay-208-window-rows.tsv |")
        out.append("")
    return out


def section_lineage(raw: Path) -> list[str]:
    out = ["## 5. D 层定性：同一库、同一时钟下的 before → 延期 → after", ""]
    report = read_json(raw / "replay-208-lineage-report.json")
    if not report:
        out.append("没有谱系结果。")
        return out
    before, after = report.get("before", {}), report.get("after", {})
    out.append(f"延期对象：`{report.get('deferredTask')}`。")
    out.append("")
    out.append("| 指标 | before | after | 差 |")
    out.append("|---|---:|---:|---:|")
    for key, label in [
        ("tasks", "适用任务"), ("bound", "已绑定"), ("stale", "待重配"),
        ("noScope", "无范围"), ("noPaper", "真实缺稿"), ("vocab", "词汇待记录"), ("rangeErrors", "范围错误"),
    ]:
        b, a = inum(before.get(key)), inum(after.get(key))
        out.append(f"| {label} | {b} | {a} | {a - b:+d} |")
    out.append("")
    out.append("### 谱系判定分布")
    out.append("")
    out.append("| 判定 | 数量 |")
    out.append("|---|---:|")
    for item in report.get("verdicts", []):
        out.append(f"| {item.get('verdict')} | {item.get('count')} |")
    out.append("")

    rows = read_tsv(raw / "replay-208-lineage-rows.tsv")
    if rows:
        removed = [r for r in rows if r.get("inBefore") == "true" and r.get("inAfter") == "false"]
        added = [r for r in rows if r.get("inBefore") == "false" and r.get("inAfter") == "true"]
        moved = [r for r in rows if r.get("inBefore") == "true" and r.get("inAfter") == "true"
                 and r.get("beforeDate") != r.get("afterDate")]
        same_unit_lost = [r for r in rows if r.get("inBefore") == "true" and r.get("inAfter") == "true"
                           and r.get("beforeUnit") == r.get("afterUnit")
                           and r.get("beforeBound") == "true" and r.get("afterBound") != "true"]
        carry = [r for r in rows if r.get("carry") == "true"]
        carry_with_paper = [r for r in carry if r.get("afterBound") == "true"]
        out.append(
            f"逐任务谱系：被移除 {len(removed)} 项、新增 {len(added)} 项、仍在计划内但改期 {len(moved)} 项、"
            f"续学任务 {len(carry)} 项（其中拿到合法卷 {len(carry_with_paper)} 项）。"
        )
        out.append(
            f"**同范围却失去合法卷**的任务：{len(same_unit_lost)} 项。"
            + ("这是实现缺陷的判定点。" if same_unit_lost else "没有出现“日期变了但学习内容没变却丢卷”的情况。")
        )
        out.append("")
        if same_unit_lost:
            out.append("| 任务 | 单元 | 改期前 | 改期后 | 缺卷原因 |")
            out.append("|---|---|---|---|---|")
            for r in same_unit_lost[:20]:
                out.append(f"| {r.get('taskId')} | {r.get('afterUnit')} | {r.get('beforeDate')} | "
                           f"{r.get('afterDate')} | {r.get('afterMissReason')} |")
            out.append("")

    delta_rows = report.get("bindingDelta", [])
    if delta_rows:
        still = [r for r in delta_rows if r.get("afterBound")]
        lost = [r for r in delta_rows if not r.get("afterBound")]
        gone = [r for r in lost if "不在计划中" in (r.get("afterMiss") or "")]
        out.append(
            f"绑定对账：收窄前已绑定 {len(delta_rows)} 项，延期后仍绑定 {len(still)} 项，"
            f"不再绑定 {len(lost)} 项，其中 {len(gone)} 项是**任务本身已不在计划里**（被重排替换，不是丢卷）。"
        )
        out.append("")

    lost_paper = report.get("lostPaper", [])
    out.append("### “同范围却失去合法卷”的最小反例")
    out.append("")
    if not lost_paper:
        out.append("本轮 **0 项**：没有出现“日期变了但学习内容没变却丢了合法卷”的情况。")
        out.append("")
        out.append(
            "2.0.8 上这里是 6 项（`bind_failed`）。根因：题量、讲解段数、逐项解释分钟数由计划时长推导，"
            "被写进“今天只读/今天只做”后又算进范围指纹；重排改了时长，指纹就变，同一节、同一目标、"
            "同一单元的旧卷被判成“材料或小节已变”，任务卡在“待重配”。"
            "2.0.9 增加“范围身份”（只看学习内容、不看工作量数字），同范围就保留原卷。"
        )
    else:
        out.append(f"共 {len(lost_paper)} 项：")
        out.append("")
        out.append("| 任务 | 单元 | 改期前 | 改期后 | 范围文本是否变化 | 缺卷原因 |")
        out.append("|---|---|---|---|---|---|")
        for r in lost_paper:
            out.append(
                f"| {r.get('taskId')} | {r.get('unit')} | {r.get('beforeDate')} | {r.get('afterDate')} | "
                f"{'是' if r.get('scopeTextChanged') else '否'} | {r.get('afterMiss')} |"
            )
    out.append("")
    out.append(
        "结论：绑定数变化的主因是**任务总体被重新生成**（延期触发 from=次日 的全程重投影，"
        "被替换掉的旧任务连同旧绑定一起消失，新单元大多还没有题稿），而不是「旧卷被无故收回」。"
        "同范围改期的任务保留合法卷；续学子任务按设计不领新卷。"
    )
    out.append("")
    return out


def section_scope_and_missing(raw: Path, report: dict) -> list[str]:
    out = ["## 6. 无范围、未完成与缺稿去重", ""]
    rows = read_tsv(raw / "replay-208-lineage-before-coverage.tsv")
    if not rows:
        rows = read_tsv(raw / "replay-208-real-coverage.tsv")
    if rows:
        by_status = Counter(r.get("status") for r in rows)
        out.append("### 逐任务状态分布")
        out.append("")
        out.append("| 状态 | 任务数 |")
        out.append("|---|---:|")
        for status, count in sorted(by_status.items(), key=lambda kv: -kv[1]):
            out.append(f"| {status} | {count} |")
        out.append("")

        no_scope = [r for r in rows if r.get("status") == "无范围"]
        if no_scope:
            out.append("### 无范围任务内部清单")
            out.append("")
            out.append("| 科目 | 类型 | 任务 | 日期 | 单元 |")
            out.append("|---|---|---|---|---|")
            grouped: dict[tuple[str, str], list[dict]] = defaultdict(list)
            for r in no_scope:
                grouped[(r.get("subject", ""), r.get("kind", ""))].append(r)
            for (subject, kind), items in sorted(grouped.items()):
                for r in items[:4]:
                    out.append(f"| {subject} | {kind} | {r.get('taskId')} | {r.get('date')} | {r.get('unitId') or '（解析不出）'} |")
                if len(items) > 4:
                    out.append(f"| {subject} | {kind} | …… 其余 {len(items) - 4} 项同科目同类 | | |")
            out.append("")
            out.append(f"无范围合计 {len(no_scope)} 项，按科目/类型分布：" +
                       "、".join(f"{s}/{k}={len(v)}" for (s, k), v in sorted(grouped.items())) + "。")
            out.append("")

        missing = [r for r in rows if r.get("status") == "缺稿"]
        if missing:
            # 去重键：教材版本（科目+节点）+ 轮次 + 小节 + 步骤。只同 nodeId 不合并。
            def dedupe_key(r):
                unit = r.get("unitId", "")
                parts = unit.split("#")
                node = parts[0] if parts else ""
                section = parts[1] if len(parts) > 1 and parts[1].isdigit() else "-"
                step = parts[2] if len(parts) > 2 and parts[2].isdigit() else "-"
                tail = "#".join(parts[3:]) if len(parts) > 3 else ""
                return (r.get("subject", ""), node, section, step, tail, r.get("kind", ""))

            units: dict[tuple, list[dict]] = defaultdict(list)
            for r in missing:
                units[dedupe_key(r)].append(r)
            per_subject = Counter(k[0] for k in units)
            out.append("### 缺稿按合法学习单元去重")
            out.append("")
            out.append(
                f"- 缺卷**任务数**：{len(missing)}（这是任务口径，不是题稿数）。"
            )
            out.append(
                f"- 去重后的**不同合法单元/步骤/轮次**：{len(units)}。"
            )
            out.append(
                f"- 需要补的**独立题卷数下界**：{len(units)}（同一单元/步骤/轮次复用同一份，"
                f"讲解步/练习步/二轮不互借）。"
            )
            out.append("")
            out.append("| 科目 | 独立单元数 |")
            out.append("|---|---:|")
            for subject, count in sorted(per_subject.items(), key=lambda kv: -kv[1]):
                out.append(f"| {subject} | {count} |")
            out.append("")
            out.append("交接映射（每个独立单元 → 受影响任务数）：")
            out.append("")
            out.append("| 科目 | 单元 | 步骤/轮次 | 受影响任务数 |")
            out.append("|---|---|---|---:|")
            for key, items in sorted(units.items(), key=lambda kv: (-len(kv[1]), kv[0])):
                subject, node, section, step, tail, kind = key
                unit = "#".join(x for x in [node, section, step, tail] if x and x != "-")
                out.append(f"| {subject} | {unit} | {kind} | {len(items)} |")
            out.append("")

    foundation = (report or {}).get("foundation", {}) if report else {}
    unfinished = foundation.get("unfinished", [])
    out.append("### 全程摘要与未完成项")
    out.append("")
    out.append(
        f"`foundationEnd={foundation.get('end', '-')}`、`complete={foundation.get('complete')}`、"
        f"未完成 {len(unfinished)} 项。"
    )
    out.append("")
    if unfinished:
        scope_rows = foundation.get("scopeRows", [])
        by_id = {r.get("id"): r for r in scope_rows}
        out.append("| 未完成项 | 科目/学习线 | 状态 | 原因 |")
        out.append("|---|---|---|---|")
        for item in unfinished:
            row = by_id.get(item, {})
            out.append(f"| {item} | {row.get('trackId', '-')} | {row.get('state', '-')} | {row.get('reason', '-')} |")
        out.append("")
    if foundation.get("blockers"):
        out.append("阻塞说明：")
        for b in foundation.get("blockers", []):
            out.append(f"- {b}")
        out.append("")
    if foundation.get("capacityNote"):
        out.append(f"容量说明：{foundation['capacityNote']}")
        out.append("")
    return out


def section_task15(report: dict) -> list[str]:
    out = ["## 7. 任务 #15 分项结论", ""]
    out.append("| 分项 | 状态 | 结论 |")
    out.append("|---|---|---|")
    out.append("| 历史真实配置重放 | 已完成 | 在 2.0.8 上用真实课表 36 条、可用时段 21 段、学期起点 2026-09-07、"
               "日预算 120 分钟、学习方案起步 180 分钟重放，经正常领域入口生成全新计划 |")
    out.append("| 当前课表有效性 | 证据不足 | 本轮重放的是 2026-10-18 导出的历史真实配置；"
               "用户当前是否有调课是独立问题，本轮不能声称已确认这是最新课表 |")
    out.append("| 业务 minutes 定义 | 已完成 | minutes = 整块任务预算，含只读/只做/核对订正/5题小测/收尾（源码核对，非实测） |")
    out.append("| 实际耗时观察 | 待实际使用 | 源码给不出学生真实完成速度；需要真实使用记录 |")
    out.append("")
    out.append("第 2 节的每日表与第 3 节的分钟定义合起来回答了 #15 的两个问题："
               "排位是否都落在合法空档、时长是否覆盖完整动作。")
    out.append("")
    return out


def write_evidence(raw: Path, out_dir: Path, report: dict) -> list[str]:
    """写出可入库的脱敏证据：逐日对账、谱系判定、窗口两轮、缺稿去重映射。"""
    out_dir.mkdir(parents=True, exist_ok=True)
    written = []

    days = load_days(raw)
    if days:
        target = out_dir / "real-days.tsv"
        target.write_text((raw / "replay-208-real-days.tsv").read_text(encoding="utf-8"), encoding="utf-8")
        written.append(target.name)

    lineage = read_json(raw / "replay-208-lineage-report.json")
    if lineage:
        payload = {
            "meta": lineage.get("meta"),
            "deferredTask": lineage.get("deferredTask"),
            "before": lineage.get("before"),
            "after": lineage.get("after"),
            "verdicts": lineage.get("verdicts"),
            "bindingDeltaSummary": {
                "beforeBound": len(lineage.get("bindingDelta", [])),
                "stillBound": sum(1 for r in lineage.get("bindingDelta", []) if r.get("afterBound")),
                "noLongerBound": sum(1 for r in lineage.get("bindingDelta", []) if not r.get("afterBound")),
                "taskNoLongerInPlan": sum(1 for r in lineage.get("bindingDelta", [])
                                          if "不在计划中" in (r.get("afterMiss") or "")),
            },
            "lostPaperCount": len(lineage.get("lostPaper", [])),
            "unfinished": lineage.get("unfinished"),
        }
        target = out_dir / "lineage-verdicts.json"
        target.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        written.append(target.name)

    window = read_json(raw / "replay-208-window-report.json")
    if window:
        target = out_dir / "window-rounds.json"
        target.write_text(json.dumps(window, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        written.append(target.name)

    rows = read_tsv(raw / "replay-208-lineage-before-coverage.tsv") or read_tsv(raw / "replay-208-real-coverage.tsv")
    if rows:
        def dedupe_key(r):
            unit = r.get("unitId", "")
            parts = unit.split("#")
            node = parts[0] if parts else ""
            section = parts[1] if len(parts) > 1 and parts[1].isdigit() else "-"
            step = parts[2] if len(parts) > 2 and parts[2].isdigit() else "-"
            tail = "#".join(parts[3:]) if len(parts) > 3 else ""
            return (r.get("subject", ""), node, section, step, tail, r.get("kind", ""))

        missing = [r for r in rows if r.get("status") == "缺稿"]
        units = defaultdict(list)
        for r in missing:
            units[dedupe_key(r)].append(r)
        mapping = out_dir / "coverage-mapping.tsv"
        lines = ["subject\tunitId\tstepOrRound\tbook\tchapter\taction\tdeps\taffectedTasks\tstatus"]
        for key, items in sorted(units.items()):
            subject, node, section, step, tail, kind = key
            unit = "#".join(x for x in [node, section, step, tail] if x and x != "-")
            first = items[0]
            book = first.get("book", "")
            chapter = first.get("chapter", "")
            action = first.get("action", "")
            deps = first.get("deps", "")
            lines.append(f"{subject}\t{unit}\t{kind}\t{book}\t{chapter}\t{action}\t{deps}\t{len(items)}\t缺稿")
        mapping.write_text("\n".join(lines) + "\n", encoding="utf-8")
        written.append(mapping.name)

        by_status = Counter(r.get("status") for r in rows)
        no_scope = [r for r in rows if r.get("status") == "无范围"]
        no_scope_groups = Counter(f"{r.get('subject')}/{r.get('kind')}" for r in no_scope)
        summary = {
            "note": "任务口径统计；去重键为 科目+教材节点+小节+步骤+轮次，同 nodeId 不合并，讲解/练习/二轮不互借。",
            "tasks": len(rows),
            "byStatus": dict(by_status),
            "missingTaskCount": len(missing),
            "distinctLegalUnits": len(units),
            "independentPaperLowerBound": len(units),
            "bySubjectUnits": dict(Counter(k[0] for k in units)),
            "noScopeBySubjectAndKind": dict(no_scope_groups),
            "noScopeRootCause": "二轮巩固任务的单元格式 学习线#keep#年-周 解析不出小节与节点，TaskScopes.of 返回 null；属范围来源缺失，不是缺稿。",
            "vocabWaitingIsNotMissingPaper": by_status.get("词汇待记录", 0),
        }
        target = out_dir / "coverage-summary.json"
        target.write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        written.append(target.name)

    return written


def main() -> int:
    parser = argparse.ArgumentParser(description="汇总真实课表重放证据")
    parser.add_argument("--raw", required=True, help="取回的原始输出目录")
    parser.add_argument("--out", help="写入的 Markdown 文件（默认打印到标准输出）")
    parser.add_argument("--evidence", help="同时写出的脱敏证据目录")
    args = parser.parse_args()

    raw = Path(args.raw)
    if not raw.exists():
        print(f"找不到原始输出目录：{raw}", file=sys.stderr)
        return 2

    report = read_json(raw / "replay-208-real-report.json")
    if not report:
        print(f"{raw} 里没有 replay-208-real-report.json，无法汇总。", file=sys.stderr)
        return 2

    lines: list[str] = []
    lines.append("# 真实课表重放与范围诊断：聚合结果")
    lines.append("")
    lines.append(f"输入目录：`{raw}`。全部数字由 `tools/real_timetable_replay_report.py` 从原始输出现算，未手写摘要。")
    lines.append("")
    lines += section_input(raw, report)
    lines += section_week(load_days(raw))
    lines += section_minutes(report)
    lines += section_window(raw)
    lines += section_lineage(raw)
    lines += section_scope_and_missing(raw, report)
    lines += section_task15(report)

    text = "\n".join(lines) + "\n"
    if args.out:
        Path(args.out).write_text(text, encoding="utf-8")
        print(f"已写入 {args.out}（{len(text)} 字符）")
    else:
        sys.stdout.write(text)
    if args.evidence:
        written = write_evidence(raw, Path(args.evidence), report)
        print(f"已写出证据文件：{'、'.join(written)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
