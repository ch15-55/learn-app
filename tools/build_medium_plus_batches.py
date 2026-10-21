#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成「全量中等以上审改」的阶段一/阶段二分片清单。

阶段一（通读）：把全部可编辑题目源稿切成 25 组，每组一份 manifest JSON，
供并行 Agent 各自读取、盲解、逐题判定，形成审改台账。
阶段二（改写）：把同一批源稿切成 50 组（阶段一组的子集划分），
供并行 Agent 按台账逐题实质重写。

输出目录：requirements/medium-plus-2026-10-21/batches/
本脚本只读题稿、只写分片清单，不修改任何题目内容。
"""
import json
import os
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TASK_DIR = ROOT / "drafts" / "task-quizzes"
REWORK_DIR = ROOT / "drafts" / "quiz-rework"
BRIEF_DIR = ROOT / "drafts" / "_authoring-briefs-h6"
OUT = ROOT / "requirements" / "medium-plus-2026-10-21" / "batches"
LEDGER_DIR = ROOT / "requirements" / "medium-plus-2026-10-21" / "ledger"

PHASE1_GROUPS = 25
PHASE2_GROUPS = 50
# 运行时的子 Agent 并发上限是 4（实测 SUBAGENT_CONCURRENCY_LIMIT: 4 running, limit 4），
# 无法通过配置调高。因此 25/50 组要按滚动波次调度，而不是同时起 25/50 个。
# 单组体量必须让一个 Agent 在一次会话内做完全部题目：每组约 20-25 份源稿 / 120-145 题，
# 实测每份源稿（5 或 10 题，含盲解与四项判真伪）需要相当篇幅的推理与产出。
# 保持 25/50 的分组数不变（用户要求的结构），靠滚动补位跑完。

# 截止日：2027-03-31。晚于该日的任务卷属截止日外旧稿，单独标注但不丢弃。
DEADLINE = "2027-03-31"

SUBJECT_ORDER = ["math", "cs", "english", "cpp", "politics", "other"]


def subject_of(node_id: str, dirname: str) -> str:
    nid = (node_id or "").lower()
    if nid.startswith("math-"):
        return "math"
    if nid.startswith("cs-"):
        return "cs"
    if nid.startswith("english-"):
        return "english"
    if nid.startswith("cpp-"):
        return "cpp"
    if nid.startswith("politics-"):
        return "politics"
    d = dirname.lower()
    for key, subj in (
        ("english", "english"), ("cpp", "cpp"), ("politics", "politics"),
        ("math", "math"), ("probability", "math"), ("linear", "math"),
        ("cs-", "cs"), ("net", "cs"), ("os-", "cs"), ("co-", "cs"), ("ds-", "cs"),
    ):
        if key in d:
            return subj
    return "other"


def load_briefs() -> dict:
    """safeDir -> brief 任务条目。用于给 Agent 提供当日真实范围（customSource）。"""
    out = {}
    if not BRIEF_DIR.is_dir():
        return out
    for path in sorted(BRIEF_DIR.glob("batch-*.json")):
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except Exception:
            continue
        for task in data.get("tasks", []) or []:
            sd = task.get("safeDir")
            if sd:
                out[sd] = task
    return out


def collect_task_units(briefs: dict) -> list:
    units = []
    if not TASK_DIR.is_dir():
        return units
    for d in sorted(p for p in TASK_DIR.iterdir() if p.is_dir()):
        if d.name.startswith("_backup"):
            continue
        qpath = d / "questions.json"
        mpath = d / "manifest.json"
        if not qpath.exists():
            continue
        try:
            body = json.loads(qpath.read_text(encoding="utf-8"))
        except Exception:
            body = {}
        manifest = {}
        if mpath.exists():
            try:
                manifest = json.loads(mpath.read_text(encoding="utf-8"))
            except Exception:
                manifest = {}
        node_id = str(manifest.get("nodeId") or body.get("nodeId") or "")
        task_id = str(manifest.get("taskId") or body.get("taskId") or "")
        date = ""
        parts = d.name.split("-")
        if len(parts) > 2 and len(parts[2]) == 5 and parts[2][2] == "-":
            date = parts[1] + "-" + parts[2]
        brief = briefs.get(d.name)
        units.append({
            "kind": "task",
            "dir": d.name,
            "nodeId": node_id,
            "taskId": task_id,
            "assessmentId": str(manifest.get("assessmentId") or body.get("assessmentId") or ""),
            "revision": int(manifest.get("revision") or 0),
            "subject": subject_of(node_id, d.name),
            "date": date,
            "withinDeadline": bool(date) and date <= DEADLINE,
            "hasBrief": brief is not None,
            "questions": len(body.get("questions", []) or []),
            "scopeFingerprint": str((manifest.get("scope") or {}).get("fingerprint") or ""),
            "coreGoals": [g.get("text", "") for g in (manifest.get("coreGoals") or []) if isinstance(g, dict)],
            "revisionNote": str(manifest.get("revisionNote") or ""),
            "bookSection": str((manifest.get("book") or {}).get("section") or ""),
            "briefFile": "drafts/_authoring-briefs-h6/batch-*.json" if brief else "",
        })
    return units


def collect_rework_units() -> list:
    units = []
    if not REWORK_DIR.is_dir():
        return units
    for subj_dir in sorted(p for p in REWORK_DIR.iterdir() if p.is_dir()):
        for path in sorted(subj_dir.glob("*.json")):
            if path.name.startswith("_"):
                continue
            try:
                data = json.loads(path.read_text(encoding="utf-8"))
            except Exception:
                data = {}
            node_id = str(data.get("nodeId") or path.stem)
            units.append({
                "kind": "node",
                "dir": str(path.relative_to(ROOT)).replace("\\", "/"),
                "nodeId": node_id,
                "taskId": "",
                "assessmentId": "",
                "revision": 0,
                "subject": str(data.get("subject") or subj_dir.name),
                "date": "",
                "withinDeadline": True,
                "hasBrief": False,
                "questions": len(data.get("questions", []) or []),
                "scopeFingerprint": "",
                "coreGoals": [],
                "revisionNote": "",
                "bookSection": str(data.get("title") or ""),
                "briefFile": "",
            })
    return units


def sort_key(u: dict):
    subj = u["subject"]
    rank = SUBJECT_ORDER.index(subj) if subj in SUBJECT_ORDER else len(SUBJECT_ORDER)
    return (rank, u["subject"], u["nodeId"], u["date"], u["dir"])


def chunk(items: list, groups: int) -> list:
    """按题量均衡切成 groups 组（每组题目数尽量接近）。"""
    buckets = [[] for _ in range(groups)]
    load = [0] * groups
    for item in sorted(items, key=lambda x: (-x["questions"], sort_key(x))):
        target = load.index(min(load))
        buckets[target].append(item)
        load[target] += item["questions"]
    return [sorted(b, key=sort_key) for b in buckets]


def write_manifest(path: Path, group_id: str, phase: int, units: list, total_units: int, total_questions: int):
    payload = {
        "groupId": group_id,
        "phase": phase,
        "projectRoot": str(ROOT),
        "unitCount": len(units),
        "questionCount": sum(u["questions"] for u in units),
        "totalUnits": total_units,
        "totalQuestions": total_questions,
        "units": units,
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return payload


def main() -> int:
    briefs = load_briefs()
    task_units = collect_task_units(briefs)
    rework_units = collect_rework_units()
    all_units = task_units + rework_units
    total_units = len(all_units)
    total_questions = sum(u["questions"] for u in all_units)

    OUT.mkdir(parents=True, exist_ok=True)
    p1 = chunk(all_units, PHASE1_GROUPS)
    for i, units in enumerate(p1, 1):
        write_manifest(OUT / f"phase1-read-{i:02d}.json", f"phase1-read-{i:02d}", 1, units, total_units, total_questions)

    # 阶段一 → 阶段二 台账映射：标出每个源稿的审读结论在哪个 phase1 台账里，
    # 阶段二改稿人据此只读需要的台账，不用遍历全部 25 份。
    phase1_of: dict = {}
    for i, units in enumerate(p1, 1):
        for u in units:
            phase1_of[u["dir"]] = f"phase1-read-{i:02d}"

    # 阶段二基于阶段一同批源稿再细分，保持同一批文件、切成 50 组。
    p2 = chunk(all_units, PHASE2_GROUPS)
    for i, units in enumerate(p2, 1):
        for u in units:
            ledger = phase1_of.get(u["dir"], "")
            u["phase1Ledger"] = ledger
            # 完整文件名与绝对路径：改稿人直接按这两个字段读盘，不靠拼后缀。
            u["phase1LedgerFile"] = f"{ledger}.json" if ledger else ""
            u["phase1LedgerPath"] = str(LEDGER_DIR / f"{ledger}.json") if ledger else ""
        write_manifest(OUT / f"phase2-rewrite-{i:02d}.json", f"phase2-rewrite-{i:02d}", 2, units, total_units, total_questions)

    summary = {
        "projectRoot": str(ROOT),
        "taskUnits": len(task_units),
        "nodeUnits": len(rework_units),
        "totalUnits": total_units,
        "totalQuestions": total_questions,
        "phase1Groups": PHASE1_GROUPS,
        "phase2Groups": PHASE2_GROUPS,
        "deadline": DEADLINE,
        "phase1": [
            {"groupId": f"phase1-read-{i:02d}", "units": len(u), "questions": sum(x["questions"] for x in u)}
            for i, u in enumerate(p1, 1)
        ],
        "phase2": [
            {"groupId": f"phase2-rewrite-{i:02d}", "units": len(u), "questions": sum(x["questions"] for x in u)}
            for i, u in enumerate(p2, 1)
        ],
    }
    (OUT / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"任务卷 {len(task_units)} 份 / 知识点稿 {len(rework_units)} 份 / 合计 {total_units} 份 {total_questions} 题")
    print(f"阶段一 {PHASE1_GROUPS} 组已写出，阶段二 {PHASE2_GROUPS} 组已写出 → {OUT}")
    for i, u in enumerate(p1, 1):
        print(f"  phase1-read-{i:02d}: {len(u)} 份 / {sum(x['questions'] for x in u)} 题")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
