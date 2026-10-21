# -*- coding: utf-8 -*-
"""Print the exact path list for one phase-2 batch, for commit_only.py.

    python build/batch_paths.py phase2-rewrite-09
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"


def main():
    group = sys.argv[1]
    extra = sys.argv[2:]
    man = json.loads((BASE / "batches" / f"{group}.json").read_text("utf-8"))
    paths = []
    for u in man.get("units", []):
        if u.get("kind") == "task":
            paths.append("drafts/task-quizzes/" + u["dir"])
        else:
            sub = u.get("subject") or str(u.get("nodeId", "")).split("-")[0]
            paths.append("drafts/quiz-rework/%s/%s.json" % (sub, u.get("nodeId")))
    paths.append("requirements/medium-plus-2026-10-21/ledger/%s.json" % group)
    paths.extend(extra)
    for p in paths:
        print(p)


if __name__ == "__main__":
    main()
