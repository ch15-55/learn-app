# -*- coding: utf-8 -*-
"""Recompute which phase-2 batches are unlocked by the phase-1 ledgers on disk.

A phase-2 batch is unlocked for the units whose phase-1 record already exists
in some committed/landed phase-1 ledger. A batch is fully unlocked only when
every one of its units has a phase-1 record.

    python tools/unlocked_batches.py
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
sys.stdout.reconfigure(encoding="utf-8")


def main() -> int:
    # 阶段一已落盘的 unit -> 组号
    done = {}
    for n in range(1, 26):
        p = BASE / "ledger" / f"phase1-read-{n:02d}.json"
        if not p.exists():
            continue
        try:
            d = json.loads(p.read_text("utf-8"))
        except Exception:
            continue
        for u in d.get("units", []):
            done.setdefault(u.get("dir"), f"phase1-read-{n:02d}")
    # 分片台账也计入（中心尚未合并，但审稿结论已落盘）
    for p in sorted((BASE / "ledger").glob("phase1-read-*.part-*.json")):
        try:
            d = json.loads(p.read_text("utf-8"))
        except Exception:
            continue
        for u in d.get("units", []):
            done.setdefault(u.get("dir"), p.stem)

    print(f"阶段一已落盘源稿（含分片）：{len(done)} 份\n")
    total_units = total_ready = 0
    rows = []
    for n in range(1, 51):
        g = f"phase2-rewrite-{n:02d}"
        man = json.loads((BASE / "batches" / f"{g}.json").read_text("utf-8"))
        units = man.get("units", [])
        ready = [u for u in units if u.get("dir") in done]
        total_units += len(units)
        total_ready += len(ready)
        rows.append((g, len(units), len(ready), len(units) - len(ready)))

    for g, t, r, w in rows:
        flag = "全解锁" if w == 0 else ("部分" if r else "未解锁")
        print(f"  {g} | {t:>2} 份 | 已审 {r:>2} | 待审 {w:>2} | {flag}")
    print(f"\n合计：阶段二 {total_ready}/{total_units} 份源稿的阶段一结论已就位")
    return 0


if __name__ == "__main__":
    sys.exit(main())
