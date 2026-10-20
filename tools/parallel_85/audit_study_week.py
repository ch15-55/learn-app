#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""并行质量线 B：真实学习周只读分析器（第 2 轮，带自动汇总校验）。

本轮在第 1 轮基础上补三件事：

1. **状态/来源分离**：分别读取「14 天计划导出」与「首页快照」两份**不同时点**的导出，
   分别统计越窗、重叠、任务时长差异，并把两份的每日负荷都算出来，供文档区分口径；
   文档摘要只引用脚本计算出的 `summary` 字段。
2. **自动汇总校验**：任意文档里出现的占比、压力后占比、超载天数、周总数，都从同一份聚合数据
   现算，杜绝摘要与明细互相矛盾。用 `--out` 输出 machine-readable JSON，摘要字段由脚本生成。
3. **不再硬编码**：学习计划参数（起步/上限/步长）从导出里的 `versions` 记录读取，不手写。

输入（均在本机，不写入仓库）：
  1. 设备导出的真实课表/计划快照 JSON（availability、courses、tasks、assignments）
  2. 每日计划导出 JSON（days[].minutes/assignments）
  3. App 内置题卷资产 horizon_task_quizzes.json

输出：仅聚合值的 JSON，不含真实课名、上课时间、姓名、院校、examDate 等可识别信息。

边界：不做排程、不改写任务，只做「日历占用 vs 已排负荷」的对账；
      题卷匹配只按 TaskScopes 已公开的单元编号约定查表，不重算小节、不推断书签。
"""

from __future__ import annotations

import argparse
import collections
import datetime as dt
import json
import os
import sys

WINDOW_BUFFER = 15  # Planner.COURSE_BUFFER
BREAK = 5           # Planner.BREAK_MINUTES
STRESS = 0.20       # 敏感性压力假设：+20%，不代表实测误差


def iso_weekday(d: dt.date) -> int:
    return d.isoweekday()


def week_no(semester_start: dt.date, d: dt.date) -> int:
    return (d - semester_start).days // 7 + 1


def applies(course: dict, d: dt.date, semester_start: dt.date) -> bool:
    if course.get("exactDate"):
        return course["exactDate"] == d.isoformat()
    if course["dayOfWeek"] != iso_weekday(d):
        return False
    w = week_no(semester_start, d)
    if not (course["firstWeek"] <= w <= course["lastWeek"]):
        return False
    parity = course.get("parity", 0)
    return parity == 0 or w % 2 == parity % 2


def merge(intervals):
    out = []
    for s, e in sorted(intervals):
        if out and s <= out[-1][1]:
            out[-1] = (out[-1][0], max(out[-1][1], e))
        else:
            out.append((s, e))
    return out


def subtract(intervals, block):
    """扣掉一个区间（课程/缓冲/任务），重叠课程不会重复扣时。"""
    out = []
    bs, be = block
    for s, e in intervals:
        if be <= s or bs >= e:
            out.append((s, e))
        else:
            if s < bs:
                out.append((s, min(e, bs)))
            if e > be:
                out.append((max(s, be), e))
    return [(s, e) for s, e in out if e > s]


def free_minutes(availability, courses, assignments, day):
    """先合并可用窗口，再减课程（含前后缓冲）并集，最后减已排任务（含间隔）。"""
    wins = [(a["startMinute"], a["endMinute"]) for a in availability
            if a["dayOfWeek"] == iso_weekday(day) and not a.get("rest")]
    if not wins:
        return 0, []
    merged = merge(wins)
    for c in courses:
        merged = subtract(merged, (max(0, c["startMinute"] - WINDOW_BUFFER),
                                   min(1440, c["endMinute"] + WINDOW_BUFFER)))
    for a in assignments:
        merged = subtract(merged, (max(0, a["startMinute"] - BREAK),
                                   min(1440, a["endMinute"] + BREAK)))
    return sum(e - s for s, e in merged), merged


def window_minutes(availability, day):
    wins = [(a["startMinute"], a["endMinute"]) for a in availability
            if a["dayOfWeek"] == iso_weekday(day) and not a.get("rest")]
    return sum(e - s for s, e in merge(wins))


def windows_of(availability, day):
    wins = [(a["startMinute"], a["endMinute"]) for a in availability
            if a["dayOfWeek"] == iso_weekday(day) and not a.get("rest")]
    return merge(wins)


def hhmm(m: int) -> str:
    return "%02d:%02d" % (m // 60, m % 60)


def placement_checks(assignments_by_date, availability):
    """越窗与互相重叠：分别按每一份导出统计，不混用。"""
    out_window, overlaps = [], []
    for date, items in sorted(assignments_by_date.items()):
        w = windows_of(availability, dt.date.fromisoformat(date))
        ordered = sorted(items, key=lambda x: x["startMinute"])
        for a in ordered:
            if not any(s <= a["startMinute"] and a["endMinute"] <= e for s, e in w):
                out_window.append({"date": date,
                                   "start": hhmm(a["startMinute"]),
                                   "end": hhmm(a["endMinute"]),
                                   "minutes": a["endMinute"] - a["startMinute"]})
        for x, y in zip(ordered, ordered[1:]):
            if y["startMinute"] < x["endMinute"]:
                overlaps.append({"date": date,
                                 "a": f"{hhmm(x['startMinute'])}-{hhmm(x['endMinute'])}",
                                 "b": f"{hhmm(y['startMinute'])}-{hhmm(y['endMinute'])}"})
    return out_window, overlaps


def quiz_lookup(quizzes_path: str):
    data = json.load(open(quizzes_path, encoding="utf-8"))
    units = collections.defaultdict(list)
    for p in data["papers"]:
        units[p["nodeId"]].append({
            "unitId": p["unitId"],
            "kind": p.get("kind", ""),
            "questions": len(p.get("questions", [])),
            "reviewStatus": p.get("reviewStatus", ""),
        })
    return units


def reading_kind(kind: str) -> bool:
    return kind in {"理解", "回顾", "例题", "预习", "阅读", "精读", "概念"}


def paper_for(units, node_id: str, kind: str):
    """按 TaskScopes 的单元约定做只读查表（默认书签在第 1 节）。"""
    cands = units.get(node_id, [])
    if kind in {"提高", "真题", "模考", "二轮"}:
        want = f"{node_id}#r2"
        return next((c for c in cands if c["unitId"] == want), None)
    step = 0 if reading_kind(kind) else 1
    exact = f"{node_id}#0" if step == 0 else f"{node_id}#0#{step}"
    hit = next((c for c in cands if c["unitId"] == exact), None)
    if hit is None and step == 1:
        hit = next((c for c in cands if c["unitId"] == f"{node_id}#0#1"), None)
    return hit


def split_task_id(task_id: str):
    body = task_id.split(":")
    return (body[2] if len(body) > 3 else ""), (body[3] if len(body) > 3 else "")


def study_program(snap):
    """从导出里的版本记录读取学习计划参数，不硬编码。"""
    for v in snap.get("versions", []):
        if v["id"].startswith("study-program:"):
            try:
                body = json.loads(v["description"])
            except Exception:
                continue
            return {k: body.get(k) for k in
                    ("initialMinutes", "ceilingMinutes", "dailyStep", "enabled", "startDate")}
    return {}


def build_rows(days, snap, assignments_by_date, plan_declared, units, node_by_id,
               semester_start):
    rows = []
    for day in days:
        ds = day.isoformat()
        assignments = sorted(assignments_by_date.get(ds, []), key=lambda x: x["startMinute"])
        courses = [c for c in snap["courses"] if applies(c, day, semester_start)]
        empty, _ = free_minutes(snap["availability"], courses, [], day)
        remaining, _ = free_minutes(snap["availability"], courses, assignments, day)
        planned = sum(a["endMinute"] - a["startMinute"] for a in assignments)
        tasks = []
        for a in assignments:
            node_id, kind = split_task_id(a["taskId"])
            node = node_by_id.get(node_id, {})
            paper = paper_for(units, node_id, kind)
            tasks.append({
                "subject": node.get("subjectId", "?"),
                "kind": kind,
                "minutes": a["endMinute"] - a["startMinute"],
                "startWindow": "morning" if a["startMinute"] < 720 else
                               ("afternoon" if a["startMinute"] < 1080 else "evening"),
                "quizQuestions": paper["questions"] if paper else 0,
            })
        subjects = [t["subject"] for t in tasks]
        switches = sum(1 for x, y in zip(subjects, subjects[1:]) if x != y)
        rows.append({
            "date": ds,
            "weekday": iso_weekday(day),
            "weekNo": week_no(semester_start, day),
            "courseBlocks": len(courses),
            "courseMinutes": sum(c["endMinute"] - c["startMinute"] for c in courses),
            "windowMinutes": window_minutes(snap["availability"], day),
            "freeBeforePlan": empty,
            "freeAfterPlan": remaining,
            "plannedMinutes": planned,
            "plannedPlus20": round(planned * (1 + STRESS)),
            "declaredDailyMinutes": plan_declared.get(ds),
            "taskCount": len(tasks),
            "longestTask": max([t["minutes"] for t in tasks], default=0),
            "subjectSwitches": switches,
            "tasksWithoutQuiz": sum(1 for t in tasks if t["quizQuestions"] == 0),
            "tasksWithQuiz": sum(1 for t in tasks if t["quizQuestions"] >= 5),
            "tasks": tasks,
        })
    return rows


def summarize(rows, stress=STRESS):
    """所有摘要数字都从这里现算，文档不得手写。"""
    total_planned = sum(r["plannedMinutes"] for r in rows)
    total_free = sum(r["freeBeforePlan"] for r in rows)
    workdays = [r for r in rows if r["weekday"] <= 5]
    weekend = [r for r in rows if r["weekday"] > 5]
    over_now = [r["date"] for r in rows if r["freeBeforePlan"] > 0 and r["plannedMinutes"] > r["freeBeforePlan"]]
    over_stress = [r["date"] for r in rows if r["freeBeforePlan"] > 0 and r["plannedMinutes"] * (1 + stress) > r["freeBeforePlan"]]
    over_stress_wd = [d for d in over_stress if d in {r["date"] for r in workdays}]
    busiest = max(workdays, key=lambda r: (r["plannedMinutes"] / r["freeBeforePlan"] if r["freeBeforePlan"] else 9),
                  default=None)
    tightest = max(workdays, key=lambda r: (r["freeBeforePlan"] - r["plannedMinutes"]), default=None)
    return {
        "ruleEnergyVersion": "auto",
        "weekStart": rows[0]["date"],
        "weekEnd": rows[-1]["date"],
        "plannedMinutes": total_planned,
        "freeMinutesBeforePlan": total_free,
        "weekAverageLoad": round(total_planned / total_free * 100, 1) if total_free else None,
        "tasks": sum(r["taskCount"] for r in rows),
        "tasksWithoutQuiz": sum(r["tasksWithoutQuiz"] for r in rows),
        "tasksWithQuiz": sum(r["tasksWithQuiz"] for r in rows),
        "quizCoveredSubjects": sorted({t["subject"] for r in rows for t in r["tasks"] if t["quizQuestions"] >= 5}),
        "daysOverloaded": sorted(over_now),
        "daysOverloadedCount": len(over_now),
        "daysOverloadedAfterStress": sorted(over_stress),
        "daysOverloadedAfterStressCount": len(over_stress),
        "workdaysOverloadedAfterStressCount": len(over_stress_wd),
        "workdayCount": len(workdays),
        "weekendFreeLeftover": sum(r["freeBeforePlan"] - r["plannedMinutes"] for r in weekend),
        "busiestWorkday": busiest["date"] if busiest else None,
        "busiestWorkdayLoadPct": round(busiest["plannedMinutes"] / busiest["freeBeforePlan"] * 100) if busiest and busiest["freeBeforePlan"] else None,
        "averageWorkdayLoadPct": round(sum(r["plannedMinutes"] for r in workdays) / sum(r["freeBeforePlan"] for r in workdays) * 100) if workdays else None,
        "note": f"+{int(stress*100)}% 是敏感性假设，不代表实测误差；超载判定为 planned > freeBeforePlan",
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", required=True, help="首页/状态快照 JSON（含 tasks/assignments/versions）")
    ap.add_argument("--days", required=True, help="每日计划导出 JSON")
    ap.add_argument("--quizzes", required=True, help="horizon_task_quizzes.json")
    ap.add_argument("--start", required=True, help="代表周第一天 ISO 日期")
    ap.add_argument("--days-count", type=int, default=7)
    ap.add_argument("--source-version", default="", help="导出所属 App 版本，用于证据溯源")
    ap.add_argument("--source-code", default="", help="导出所属 versionCode")
    ap.add_argument("--source-sha256", default="", help="导出所属 APK SHA-256")
    ap.add_argument("--out", required=True)
    args = ap.parse_args()

    snap = json.load(open(args.snapshot, encoding="utf-8"))
    plan = json.load(open(args.days, encoding="utf-8"))
    units = quiz_lookup(args.quizzes)

    profile = snap["profiles"][0]
    semester_start = dt.date.fromisoformat(profile["semesterStart"])
    node_by_id = {n["id"]: n for n in snap["nodes"]}
    plan_declared = {d["date"]: d["minutes"] for d in plan["days"]}

    # ---- 两份导出的 assignment/task 分别归组，不做跨文件拼状态 ----
    plan_assign = collections.defaultdict(list)
    for d in plan["days"]:
        for a in d["assignments"]:
            plan_assign[d["date"]].append(a)
    snap_assign = collections.defaultdict(list)
    for a in snap.get("assignments", []):
        snap_assign[a["date"]].append(a)
    snap_tasks_by_date = collections.defaultdict(list)
    for t in snap["tasks"]:
        snap_tasks_by_date[t["date"]].append(t)

    plan_out, plan_over = placement_checks(plan_assign, snap["availability"])
    snap_out, snap_over = placement_checks(snap_assign, snap["availability"])

    start = dt.date.fromisoformat(args.start)
    days = [start + dt.timedelta(days=i) for i in range(args.days_count)]

    rows = build_rows(days, snap, plan_assign, plan_declared, units, node_by_id, semester_start)
    snap_rows = build_rows(days, snap, snap_assign, {}, units, node_by_id, semester_start)

    # ---- 交叉检查：明细 ↔ 声明总额、计划 ↔ 快照任务时长 ----
    internal = [{"date": d["date"], "declared": d["minutes"],
                 "slotSum": sum(a["endMinute"] - a["startMinute"] for a in d["assignments"])}
                for d in plan["days"]]
    internal_mismatch = [x for x in internal if x["declared"] != x["slotSum"]]

    snap_minutes = {t["id"]: t["minutes"] for t in snap["tasks"]}
    cross = []
    for d in plan["days"]:
        for a in d["assignments"]:
            tm = snap_minutes.get(a["taskId"])
            if tm is not None and tm != a["endMinute"] - a["startMinute"]:
                cross.append({"date": d["date"], "taskId": a["taskId"],
                              "taskMinutes": tm, "slotMinutes": a["endMinute"] - a["startMinute"]})
    missing = sorted({a["taskId"] for d in plan["days"] for a in d["assignments"]} - set(snap_minutes))

    out = {
        "generatedBy": "tools/parallel_85/audit_study_week.py (round 2, auto-summary)",
        "source": {
            "snapshotNote": "首页/状态快照导出（本地保留，本文件已去识别）",
            "planNote": "同一设备的 14 天计划导出，内部 minutes 与占格时长自洽",
            "quizAsset": os.path.basename(args.quizzes),
            "appVersion": args.source_version,
            "appVersionCode": args.source_code,
            "appSha256": args.source_sha256,
            "stateWarning": "两份导出来自不同时点/不同处理阶段，不能直接拼成同一状态",
        },
        "profile": {
            "dailyMinutesProfile": profile["dailyMinutes"],
            "willingToIncrease": profile.get("willingToIncrease"),
            "startDate": profile["startDate"],
            "semesterStart": profile["semesterStart"],
            "studyProgram": study_program(snap),
        },
        "week": {"start": rows[0]["date"], "end": rows[-1]["date"]},
        "summary": summarize(rows),
        "summarySnapshotState": summarize(snap_rows),
        "checks": {
            "internalDeclaredVsSlotMismatch": internal_mismatch,
            "internalDeclaredVsSlotMismatchCount": len(internal_mismatch),
            "crossSlotVsTaskMinutesMismatchCount": len(cross),
            "crossSlotVsTaskMinutesSample": cross[:10],
            "planTaskIdsMissingInSnapshot": len(missing),
        },
        "placement": {
            "planExportOutOfWindow": len(plan_out),
            "planExportOutOfWindowSample": plan_out[:10],
            "planExportOverlaps": len(plan_over),
            "snapshotOutOfWindow": len(snap_out),
            "snapshotOverlaps": len(snap_over),
            "snapshotOverlapsSample": snap_over[:6],
        },
        "days": rows,
        "daysSnapshotState": snap_rows,
    }
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    json.dump(out, open(args.out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)

    s = out["summary"]
    print("PLAN-STATE week", s["weekStart"], "~", s["weekEnd"])
    print(" planned", s["plannedMinutes"], "free", s["freeMinutesBeforePlan"],
          "weekAvg%", s["weekAverageLoad"], "workdayAvg%", s["averageWorkdayLoadPct"])
    print(" overloaded", s["daysOverloaded"], "afterStress", s["daysOverloadedAfterStress"],
          "(workdays %d/%d)" % (s["workdaysOverloadedAfterStressCount"], s["workdayCount"]))
    print(" busiest", s["busiestWorkday"], s["busiestWorkdayLoadPct"], "%  weekendLeftover",
          s["weekendFreeLeftover"])
    print(" quiz", s["tasksWithQuiz"], "noQuiz", s["tasksWithoutQuiz"], s["quizCoveredSubjects"])
    print("CHECKS internal-mismatch", out["checks"]["internalDeclaredVsSlotMismatchCount"],
          "cross-slot-vs-task", out["checks"]["crossSlotVsTaskMinutesMismatchCount"],
          "plan-ids-missing-in-snapshot", out["checks"]["planTaskIdsMissingInSnapshot"])
    print("PLACEMENT plan-out-window", out["placement"]["planExportOutOfWindow"],
          "plan-overlap", out["placement"]["planExportOverlaps"],
          "snap-out-window", out["placement"]["snapshotOutOfWindow"],
          "snap-overlap", out["placement"]["snapshotOverlaps"])
    ss = out["summarySnapshotState"]
    print("SNAP-STATE planned", ss["plannedMinutes"], "overloaded", ss["daysOverloaded"],
          "afterStress", ss["daysOverloadedAfterStress"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
