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


def phase1_group_complete(stem: str, cache: dict) -> bool:
    """True when that phase-1 group has delivered its whole manifest."""
    if stem in cache:
        return cache[stem]
    ledger_path = LEDGER / f"{stem}.json"
    manifest_path = BATCHES / f"{stem}.json"
    if not ledger_path.exists() or not manifest_path.exists():
        cache[stem] = False
        return False
    try:
        ledger = json.loads(ledger_path.read_text(encoding="utf-8"))
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        cache[stem] = False
        return False
    have = {u.get("dir") for u in ledger.get("units", []) if isinstance(u, dict)}
    want = {u.get("dir") for u in manifest.get("units", [])}
    cache[stem] = have == want
    return cache[stem]


def main() -> None:
    ready: list[tuple[str, int, int]] = []
    waiting: list[tuple[str, int, int, list[str]]] = []
    group_cache: dict[str, bool] = {}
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
                continue
            # 阶段一该组必须整组交付完毕才允许动稿：
            # 否则阶段二会改写一份还在被阶段一通读的源稿。
            if not phase1_group_complete(unit.get("phase1Ledger", ""), group_cache):
                missing_groups.add(ledger_file.replace(".json", "") + "(该组未整组交付)")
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
