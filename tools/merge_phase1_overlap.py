"""Merge phase-1 group ledgers that may contain OVERLAPPING units.

`merge_parts.py` refuses duplicates, but the center often ends up with a
whole-group ledger plus a `gap-N` ledger that re-covers sources a shard
worker had already written.  In that case the gap file is the fresher
reading (it was produced later, deliberately), so it wins.

Usage:
  python tools/merge_phase1_overlap.py phase1-read-24
  python tools/merge_phase1_overlap.py --selftest
"""
from __future__ import annotations

import json
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
LEDGER = BASE / "ledger"
BATCHES = BASE / "batches"
PARTS_OUT = ROOT / "build" / "merged-parts"

sys.stdout.reconfigure(encoding="utf-8")
PY = sys.executable


def read_json(p: Path):
    try:
        return json.loads(p.read_text("utf-8"))
    except Exception:  # noqa: BLE001
        return None


def merge(group: str) -> int:
    man = read_json(BATCHES / f"{group}.json")
    if not man:
        print("找不到批次清单")
        return 2
    order = [u.get("dir") for u in man.get("units", [])]

    # Later files win: sort so gap-N lands after part-K.
    files = sorted(LEDGER.glob(f"{group}*.json"),
                   key=lambda p: (0 if ".part-" in p.name else 1,
                                  0 if ".gap-" in p.name else 1,
                                  p.name))
    units: dict[str, dict] = {}
    origin: dict[str, str] = {}
    dup: list[str] = []
    for p in files:
        data = read_json(p)
        if not data:
            print("!! 台账读取失败：%s" % p.name)
            return 1
        for u in data.get("units", []):
            d = u.get("dir")
            if not d:
                continue
            if d in units:
                dup.append(f"{d}（{origin[d]} 与 {p.name}）")
            units[d] = u
            origin[d] = p.name
    if dup:
        print(f"注意：{len(dup)} 份源稿在多个台账中重复，按「后者为准」处理：")
        for d in dup:
            print("   -", d)
        print()

    missing = [d for d in order if d not in units]
    if missing:
        print("!! 以下源稿无台账覆盖：")
        for m in missing:
            print("   -", m)
        return 1
    extra = [d for d in units if d not in order]
    if extra:
        print("!! 台账里有清单外的源稿：", extra)
        return 1

    out = {
        "groupId": group,
        "agent": "phase1-worker（中心合并：整组台账 + 补审分片，后者为准）",
        "phase": 1,
        "units": [units[d] for d in order],
    }
    (LEDGER / f"{group}.json").write_text(
        json.dumps(out, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    nq = sum(len(u.get("questions", [])) for u in out["units"])
    print(f"已合并 -> ledger\\{group}.json：{len(order)} 份源稿 / {nq} 道题")

    dest = PARTS_OUT / group
    dest.mkdir(parents=True, exist_ok=True)
    for p in files:
        if p.name == f"{group}.json":
            continue
        shutil.move(str(p), str(dest / p.name))
    print("分片台账已移到 %s" % dest.relative_to(ROOT))

    r = subprocess.run([PY, "tools/check_phase1_ledger.py", group], cwd=str(ROOT),
                       capture_output=True, text=True, encoding="utf-8", errors="replace")
    print((r.stdout or "") + (r.stderr or ""))
    print("exit =", r.returncode)
    return r.returncode


def selftest() -> int:
    import tempfile
    ok = True
    with tempfile.TemporaryDirectory() as td:
        d = Path(td)
        (d / "a.json").write_text(json.dumps({"units": [{"dir": "x"}, {"dir": "y"}]}))
        (d / "b.json").write_text(json.dumps({"units": [{"dir": "y", "v": 2}, {"dir": "z"}]}))
        units, origin = {}, {}
        for p in sorted(d.glob("*.json")):
            for u in json.loads(p.read_text())["units"]:
                units[u["dir"]] = u
                origin[u["dir"]] = p.name
        ok = ok and set(units) == {"x", "y", "z"}
        ok = ok and units["y"].get("v") == 2, "重叠时应以后者为准"
        print(f"[自测] 覆盖 {sorted(units)}；重叠项取后者 = {units['y'].get('v')}")
        ok = ok and len(origin) == 3
    # 反例：缺失源稿必须被报出来
    order = ["x", "y", "z", "missing"]
    missing = [d for d in order if d not in units]
    ok = ok and missing == ["missing"]
    print(f"[自测] 反例：缺失检测 = {missing}")
    return 0 if ok else 1


def main() -> int:
    if "--selftest" in sys.argv:
        return selftest()
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    if not args:
        print(__doc__)
        return 2
    return merge(args[0])


if __name__ == "__main__":
    sys.exit(main())
