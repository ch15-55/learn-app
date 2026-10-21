"""Report which phase-2 rewrite batches are ready to start.

A phase-2 batch is ready when every one of its units has a phase-1 ledger
on disk that already contains that unit. This lets the scheduler pipeline
phase 2 behind phase 1 instead of waiting for all 25 ledgers.

    python tools/medium_plus_ready.py
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
BATCHES = BASE / "batches"
LEDGER = BASE / "ledger"

sys.stdout.reconfigure(encoding="utf-8")


def main() -> None:
    ready: list[tuple[str, int, int]] = []
    waiting: list[tuple[str, int, int, list[str]]] = []
    for path in sorted(BATCHES.glob("phase2-rewrite-*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        units = data.get("units", [])
        missing_groups: set[str] = set()
        for unit in units:
            ledger_file = unit.get("phase1LedgerFile") or f"{unit.get('phase1Ledger','')}.json"
            ledger_path = LEDGER / ledger_file
            if not ledger_path.exists():
                missing_groups.add(ledger_file)
                continue
            try:
                ledger = json.loads(ledger_path.read_text(encoding="utf-8"))
            except json.JSONDecodeError:
                missing_groups.add(ledger_file + "(写入中)")
                continue
            dirs = {item.get("dir") for item in ledger.get("units", []) if isinstance(item, dict)}
            if unit.get("dir") not in dirs:
                missing_groups.add(ledger_file + "(未含该源稿)")
        questions = sum(int(unit.get("questions") or 0) for unit in units)
        if missing_groups:
            waiting.append((path.stem, len(units), questions, sorted(missing_groups)))
        else:
            ready.append((path.stem, len(units), questions))

    print(f"就绪 {len(ready)} / 50 组，未就绪 {len(waiting)} 组")
    for name, units, questions in ready:
        print(f"  [就绪] {name}  {units} 份 / {questions} 题")
    if waiting:
        print("--- 未就绪 ---")
        for name, units, questions, missing in waiting:
            print(f"  {name}  缺 {len(missing)} 份台账: {', '.join(missing[:4])}"
                  + (" ..." if len(missing) > 4 else ""))


if __name__ == "__main__":
    main()
