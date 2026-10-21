"""Extract the phase-1 ledger records a phase-2 batch actually needs.

Phase-2 workers were hand-rolling their own extraction script every time,
which cost each group several minutes of reading and debugging.  This tool
writes one small JSON file per phase-2 group so a worker can load exactly the
records for its own units with a single call.

    python tools/extract_phase1_digest.py phase2-rewrite-07
    python tools/extract_phase1_digest.py phase2-rewrite-07 --stdout

The digest lives under build/ and is transient: it is derived from the
committed phase-1 ledgers and is never a source of truth.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
OUT_DIR = ROOT / "build" / "p2digests"

sys.stdout.reconfigure(encoding="utf-8")

KEEP_Q = (
    "id", "status", "issueTypes", "independentSolve", "optionTruth",
    "answerCheck", "difficultyRationale", "currentKnowledgeUse",
    "estimatedMinutes", "rewriteDirective", "evidence",
)
KEEP_U = ("dir", "kind", "nodeId", "taskId", "assessmentId", "revision",
          "scopeEvidence", "scopeNote", "crossChecks")


def main() -> None:
    if len(sys.argv) < 2:
        print("用法: python tools/extract_phase1_digest.py phase2-rewrite-NN [--stdout]")
        return
    group = sys.argv[1]
    stdout_only = "--stdout" in sys.argv

    manifest = json.loads((BASE / "batches" / f"{group}.json").read_text(encoding="utf-8"))
    wanted: dict[str, dict] = {}
    ledger_paths: set[str] = set()
    for unit in manifest.get("units", []):
        rel = unit.get("dir", "")
        if not rel:
            continue
        wanted[rel] = unit
        p = unit.get("phase1LedgerPath") or unit.get("phase1LedgerFile") or ""
        if p:
            ledger_paths.add(p)

    found: dict[str, dict] = {}
    for raw in sorted(ledger_paths):
        path = Path(raw)
        if not path.is_absolute():
            path = BASE / raw
        if not path.exists():
            alt = BASE / "ledger" / path.name
            path = alt if alt.exists() else path
        if not path.exists():
            print(f"[警告] 找不到阶段一台账: {raw}", file=sys.stderr)
            continue
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except Exception as exc:  # noqa: BLE001
            print(f"[警告] 台账解析失败 {path}: {exc}", file=sys.stderr)
            continue
        for unit in data.get("units", []):
            rel = unit.get("dir", "")
            if rel in wanted and rel not in found:
                found[rel] = unit

    units = []
    missing = []
    for rel, meta in wanted.items():
        src = found.get(rel)
        if src is None:
            missing.append(rel)
            continue
        slim = {k: src[k] for k in KEEP_U if k in src}
        slim["questions"] = [
            {k: q[k] for k in KEEP_Q if k in q}
            for q in src.get("questions", []) if isinstance(q, dict)
        ]
        slim["sourcePath"] = (
            f"drafts/task-quizzes/{rel}" if meta.get("kind") == "task"
            else f"drafts/quiz-rework/{meta.get('nodeId')}.json"
        )
        units.append(slim)

    digest = {
        "groupId": group,
        "note": ("阶段一审稿结论摘录，供阶段二改稿人使用。"
                 "原始记录见对应 phase1-read-*.json 台账；本文件是派生物，不是审计原件。"),
        "unitCount": len(units),
        "questionCount": sum(len(u["questions"]) for u in units),
        "missingUnits": missing,
        "units": units,
    }

    if stdout_only:
        print(json.dumps(digest, ensure_ascii=False, indent=1))
        return

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    out = OUT_DIR / f"{group}.json"
    out.write_text(json.dumps(digest, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"已写出 {out}")
    print(f"源稿 {len(units)} 份 / 题目 {digest['questionCount']} 道"
          + (f"；缺失 {len(missing)}：{missing}" if missing else ""))


if __name__ == "__main__":
    main()
