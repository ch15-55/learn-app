#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""并行质量线 B：真实学习周只读分析器。

输入（均在本机，不写入仓库）：
  1. 设备导出的真实课表/计划 JSON（含 availability、courses、tasks、assignments）
  2. 每日计划导出 JSON（含 days[].minutes/assignments，可交叉核对）
  3. App 内置题卷资产 horizon_task_quizzes.json

输出：
  仅聚合值的 JSON（不含真实课名、上课时间、姓名、院校、examDate 等可识别信息），
  用于 requirements/evidence/parallel-85/<轮次>/ 入库。

边界：
  - 不做排程、不改写任务，只做“日历占用 vs 已排负荷”的对账；
  - 题卷匹配只按 TaskScopes 已公开的单元编号约定查表（#0 讲解步 / #1 练习步），
    不重算小节、不推断书签。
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


def weekday(d: dt.date) -> int:
    return d.isoweekday()


def week_no(semester_start: dt.date, d: dt.date) -> int:
    return (d - semester_start).days // 7 + 1


def applies(course: dict, d: dt.date, semester_start: dt.date) -> bool:
    if course.get("exactDate"):
        return course["exactDate"] == d.isoformat()
    if course["dayOfWeek"] != weekday(d):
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
    wins = [(a["startMinute"], a["endMinute"]) for a in availability
            if a["dayOfWeek"] == weekday(day) and not a.get("rest")]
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


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", required=True, help="真实课表/计划快照 JSON")
    ap.add_argument("--days", required=True, help="每日计划导出 JSON")
    ap.add_argument("--quizzes", required=True, help="horizon_task_quizzes.json")
    ap.add_argument("--start", required=True, help="代表周第一天 ISO 日期")
    ap.add_argument("--days-count", type=int, default=7)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()

    snap = json.load(open(args.snapshot, encoding="utf-8"))
    plan = json.load(open(args.days, encoding="utf-8"))
    units = quiz_lookup(args.quizzes)

    profile = snap["profiles"][0]
    semester_start = dt.date.fromisoformat(profile["semesterStart"])
    node_by_id = {n["id"]: n for n in snap["nodes"]}
    plan_by_date = {d["date"]: d for d in plan["days"]}

    start = dt.date.fromisoformat(args.start)
    days = []
    for i in range(args.days_count):
        day = start + dt.timedelta(days=i)
        ds = day.isoformat()
        pday = plan_by_date.get(ds, {"minutes": 0, "assignments": []})
        assignments = sorted(pday["assignments"], key=lambda x: x["startMinute"])
        courses = [c for c in snap["courses"] if applies(c, day, semester_start)]
        remaining, windows = free_minutes(snap["availability"], courses,
                                          assignments, day)
        # 不含已排任务时的空档（只看课程与作息）
        empty, empty_windows = free_minutes(snap["availability"], courses, [], day)
        planned = sum(a["endMinute"] - a["startMinute"] for a in assignments)

        # 任务明细（去识别：只保留科目/类型/时长/是否有卷）
        tasks = []
        for a in assignments:
            body = a["taskId"].split(":")
            node_id = body[2] if len(body) > 3 else ""
            kind = body[3] if len(body) > 3 else ""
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
        # 是否与课程/其他安排重叠：把任务与课程按分钟占用对账
        overlap = 0
        for a in assignments:
            for c in courses:
                lo = max(a["startMinute"], c["startMinute"] - WINDOW_BUFFER)
                hi = min(a["endMinute"], c["endMinute"] + WINDOW_BUFFER)
                if hi > lo:
                    overlap += hi - lo
        clash = 0
        for x in range(len(assignments)):
            for y in range(x + 1, len(assignments)):
                a, b = assignments[x], assignments[y]
                lo, hi = max(a["startMinute"], b["startMinute"]), min(a["endMinute"], b["endMinute"])
                if hi > lo:
                    clash += hi - lo

        subjects = [t["subject"] for t in tasks]
        switches = sum(1 for x, y in zip(subjects, subjects[1:]) if x != y)
        days.append({
            "date": ds,
            "weekday": weekday(day),
            "weekNo": week_no(semester_start, day),
            "courseBlocks": len(courses),
            "courseMinutes": sum(c["endMinute"] - c["startMinute"] for c in courses),
            "availabilityWindows": len(empty_windows),
            "freeBeforePlan": empty,
            "freeAfterPlan": remaining,
            "plannedMinutes": planned,
            "plannedPlus20": round(planned * 1.2),
            "taskCount": len(tasks),
            "longestTask": max([t["minutes"] for t in tasks], default=0),
            "subjectSwitches": switches,
            "tasksWithoutQuiz": sum(1 for t in tasks if t["quizQuestions"] == 0),
            "tasksWithQuiz": sum(1 for t in tasks if t["quizQuestions"] >= 5),
            "overlapWithCourse": overlap,
            "taskClash": clash,
            "tasks": tasks,
        })

    total_planned = sum(d["plannedMinutes"] for d in days)
    total_free = sum(d["freeBeforePlan"] for d in days)
    out = {
        "generatedBy": "tools/parallel_85/audit_study_week.py",
        "source": {
            "snapshotNote": "设备导出快照（旧版本，本地保留；本文件已去除课名/时间/姓名/院校）",
            "planNote": "同一设备的 14 天计划导出",
            "quizAsset": os.path.basename(args.quizzes),
        },
        "profile": {
            "dailyMinutes": profile["dailyMinutes"],
            "programMinutes": 180,
            "startDate": profile["startDate"],
            "semesterStartRule": "第 1 周为学期开始当周",
        },
        "week": {"start": days[0]["date"], "end": days[-1]["date"]},
        "totals": {
            "plannedMinutes": total_planned,
            "freeMinutesBeforePlan": total_free,
            "tasks": sum(d["taskCount"] for d in days),
            "tasksWithoutQuiz": sum(d["tasksWithoutQuiz"] for d in days),
            "quizCoveredSubjects": sorted({t["subject"] for d in days for t in d["tasks"] if t["quizQuestions"] >= 5}),
        },
        "days": days,
    }
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    json.dump(out, open(args.out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print(json.dumps(out["totals"], ensure_ascii=False))
    for d in days:
        print(d["date"], "wk", d["weekNo"], "courses", d["courseBlocks"],
              "free", d["freeBeforePlan"], "plan", d["plannedMinutes"],
              "tasks", d["taskCount"], "noquiz", d["tasksWithoutQuiz"],
              "overlap", d["overlapWithCourse"], "clash", d["taskClash"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
