# -*- coding: utf-8 -*-
"""Cross-check a phase-2 ledger piece / patch against the on-disk source.

For every question row in a piece (or patch) it recomputes the question
object's sha256 from disk and reports how many rows agree, how many disagree
and how many cannot be found. Prints an explicit coverage count.

    python build/check_piece_hashes.py build/p2r10b/ledger-part-a.json
    python build/check_piece_hashes.py build/p2r10b/ledger-patch.json --field afterHash
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
sys.stdout.reconfigure(encoding="utf-8")

MANIFESTS = {}


def sha(q) -> str:
    payload = json.dumps(q, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def manifest(group):
    if group not in MANIFESTS:
        MANIFESTS[group] = json.loads(
            (BASE / "batches" / f"{group}.json").read_text("utf-8"))
    return MANIFESTS[group]


def source_path(group, d, unit):
    if unit.get("kind") == "task":
        return ROOT / "drafts" / "task-quizzes" / d / "questions.json"
    sub = unit.get("subject") or str(unit.get("nodeId", "")).split("-")[0]
    return ROOT / "drafts" / "quiz-rework" / sub / (str(unit.get("nodeId")) + ".json")


def disk_questions(group, d, unit):
    p = source_path(group, d, unit)
    if not p.exists():
        return {}
    data = json.loads(p.read_text("utf-8"))
    return {q.get("id"): q for q in data.get("questions", []) if isinstance(q, dict)}


def main() -> int:
    path = Path(sys.argv[1])
    field = "afterHash"
    if "--field" in sys.argv:
        field = sys.argv[sys.argv.index("--field") + 1]
    group = "phase2-rewrite-10"
    if "--group" in sys.argv:
        group = sys.argv[sys.argv.index("--group") + 1]

    data = json.loads(path.read_text("utf-8"))
    units = data.get("units") or []
    rows = []
    for u in units:
        for q in u.get("questions", []):
            rows.append((u.get("dir"), q.get("id"), q))
    for r in data.get("patched", []):
        rows.append((r.get("dir"), r.get("questionId"), r))

    units_by_dir = {u.get("dir"): u for u in manifest(group).get("units", [])}
    ok = bad = miss = 0
    problems = []
    for d, qid, row in rows:
        unit = units_by_dir.get(d)
        if unit is None:
            miss += 1
            problems.append(f"{qid}: 清单里没有 {d}")
            continue
        disk = disk_questions(group, d, unit)
        obj = disk.get(qid)
        if obj is None:
            miss += 1
            problems.append(f"{qid}: 磁盘上找不到该题")
            continue
        h = sha(obj)
        claimed = row.get(field)
        if claimed is None:
            miss += 1
            problems.append(f"{qid}: 缺 {field}")
        elif claimed == h:
            ok += 1
        else:
            bad += 1
            problems.append(f"{qid}: {field} 不符 disk={h[:12]} claimed={str(claimed)[:12]}")

    print(f"覆盖：读 {len(rows)} 条 / 期望 {len(rows)} 条 / 漏 {miss} 条")
    print(f"{field} 与磁盘现文：一致 {ok} / 不一致 {bad} / 无法核对 {miss}")
    for p in problems[:20]:
        print("  -", p)
    return 0 if (bad == 0 and miss == 0) else 1


if __name__ == "__main__":
    sys.exit(main())
