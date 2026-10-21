# -*- coding: utf-8 -*-
"""Audit phase-2 batches on disk: which units are actually complete vs half-edited.

For each batch in the given list:
  - compare each unit's source file against the committed version (git show HEAD:<path>)
  - report: untouched / modified / JSON-broken
  - report whether the batch ledger exists and how many units it covers
  - report which units have a beforeHash in the ledger

Read-only: never writes to drafts/ or requirements/.
"""
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"


def git_show(rel):
    r = subprocess.run(["git", "show", f"HEAD:{rel}"], cwd=str(ROOT),
                       capture_output=True, timeout=60)
    return r.stdout if r.returncode == 0 else None


def main():
    batches = sys.argv[1:] or ["09", "10", "11"]
    for b in batches:
        man = json.loads((BASE / "batches" / f"phase2-rewrite-{b}.json").read_text("utf-8"))
        led_p = BASE / "ledger" / f"phase2-rewrite-{b}.json"
        led_units = {}
        if led_p.exists():
            led = json.loads(led_p.read_text("utf-8"))
            led_units = {u.get("dir"): u for u in led.get("units", [])}
        print(f"=== phase2-rewrite-{b} | 清单 {len(man['units'])} 份 | 台账 {len(led_units)} 份 "
              f"{'（已写）' if led_p.exists() else '（缺）'} ===")
        for u in man["units"]:
            d = u.get("dir", "")
            kind = u.get("kind")
            if kind == "task":
                rel = f"drafts/task-quizzes/{d}/questions.json"
            else:
                sub = u.get("subject")
                if not sub:
                    nid = u.get("nodeId", "")
                    sub = nid.split("-")[0] if "-" in nid else nid
                rel = f"drafts/quiz-rework/{sub}/{u.get('nodeId')}.json"
            p = ROOT / rel
            state = "缺失"
            detail = ""
            if p.exists():
                try:
                    cur = json.loads(p.read_text("utf-8"))
                    old = git_show(rel)
                    if old is None:
                        state = "新文件"
                    elif old.decode("utf-8") == p.read_text("utf-8"):
                        state = "未改"
                    else:
                        state = "已改"
                    nq = len(cur.get("questions", []))
                    detail = f"{nq}题"
                except Exception as exc:
                    state = "JSON损坏"
                    detail = str(exc)[:60]
            else:
                rel2 = f"drafts/task-quizzes/{d}/manifest.json"
                if (ROOT / rel2).exists():
                    state = "仅manifest"
            led = "有台账" if d in led_units else "无台账"
            print(f"  {state:<10} {led:<8} {detail:<12} {d}")
        print()


if __name__ == "__main__":
    main()
