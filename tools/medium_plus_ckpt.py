"""Checkpoint in-progress phase-1 ledgers that are fully parsable.

Agents write ledgers incrementally, so a file can be mid-write. This checks
each one parses and matches its manifest before it is staged.
"""
import json
import sys
from pathlib import Path

ROOT = Path("F:/学习app")
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"

sys.stdout.reconfigure(encoding="utf-8")

ok = []
for path in sorted((BASE / "ledger").glob("phase1-read-*.json")):
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        print(f"跳过 {path.name}：解析失败（写入中）{exc}")
        continue
    units = [u for u in data.get("units", []) if isinstance(u, dict)]
    manifest = json.loads((BASE / "batches" / f"{path.stem}.json").read_text(encoding="utf-8"))
    want = {u["dir"] for u in manifest.get("units", [])}
    have = {u.get("dir") for u in units}
    if want != have:
        print(f"跳过 {path.name}：源稿覆盖不完整（{len(have & want)}/{len(want)}）")
        continue
    questions = sum(len(u.get("questions", [])) for u in units)
    ok.append(path.name)
    print(f"可提交 {path.name}：{len(units)} 份 / {questions} 题（覆盖完整）")

print("\n".join(ok))
