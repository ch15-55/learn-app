# -*- coding: utf-8 -*-
"""把分片台账合并成组台账，并自动跑该组校验器。

用法：python tools/merge_parts.py <group>
     python tools/merge_parts.py phase2-rewrite-08 --no-check

流程：
1. 读 `shards/<group>.part-K.json` 确认分片数与每片应含哪些源稿；
2. 读 `ledger/<group>.part-K.json`，按 `batches/<group>.json` 里 units[] 的**原始顺序**拼接；
3. 写 `ledger/<group>.json`；
4. 跑该组校验器（阶段一：check_phase1_ledger；阶段二：check_phase2_ledger + check_phase2_content）；
5. 把分片台账移到 `build/merged-parts/<group>/`（`ledger/` 目录只保留正式组台账）。

只读源稿；只写 `ledger/<group>.json` 与 `build/merged-parts/`。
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
SHARDS = BASE / "shards"
BATCHES = BASE / "batches"
PARTS_OUT = ROOT / "build" / "merged-parts"

sys.stdout.reconfigure(encoding="utf-8")
PY = sys.executable


def run(args):
    r = subprocess.run(args, cwd=str(ROOT), capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    return r.returncode, (r.stdout or "") + (r.stderr or "")


def main() -> int:
    if len(sys.argv) < 2:
        print("用法: python tools/merge_parts.py <group> [--no-check]")
        return 2
    group = sys.argv[1]
    do_check = "--no-check" not in sys.argv

    manifest = json.loads((BATCHES / f"{group}.json").read_text(encoding="utf-8"))
    units = manifest.get("units", [])
    order = [u.get("dir") for u in units]

    shard_files = sorted(SHARDS.glob(f"{group}.part-*.json"))
    if not shard_files:
        print("找不到分片清单：%s.part-*.json" % (SHARDS / group))
        return 2

    # 每个分片应含的源稿
    shard_dirs = {}
    for sf in shard_files:
        k = sf.stem.rsplit(".part-", 1)[1]
        shard_dirs[k] = [u.get("dir") for u in json.loads(sf.read_text(encoding="utf-8"))]

    part_units = {}
    seen = set()
    missing = []
    for k, dirs in shard_dirs.items():
        pf = LEDGER / f"{group}.part-{k}.json"
        if not pf.exists():
            missing.append(str(pf.name))
            continue
        data = json.loads(pf.read_text(encoding="utf-8"))
        got = [u.get("dir") for u in data.get("units", [])]
        for d in dirs:
            if d not in got:
                missing.append("%s（分片 %s 缺源稿 %s）" % (pf.name, k, d))
        for u in data.get("units", []):
            d = u.get("dir")
            if d in seen:
                missing.append("源稿重复出现在多个分片：%s" % d)
            seen.add(d)
            part_units[d] = u

    if missing:
        print("合并中止，以下问题必须先解决：")
        for m in missing:
            print("  -", m)
        return 1

    absent = [d for d in order if d not in part_units]
    if absent:
        print("合并中止，以下源稿没有任何分片覆盖：")
        for d in absent:
            print("  -", d)
        return 1

    merged_units = [part_units[d] for d in order]
    out = {
        "groupId": group,
        "agent": "phase2-worker" if group.startswith("phase2") else "phase1-worker",
        "phase": 2 if group.startswith("phase2") else 1,
        "units": merged_units,
    }
    # 阶段二台账还需要 hashRule / beforeHashNote / summary
    if group.startswith("phase2"):
        out = {
            "groupId": group,
            "agent": "phase2-worker（分片合并）",
            "phase": 2,
            "hashRule": 'sha256(json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":")))',
            "beforeHashNote": "beforeHash 由各分片 Agent 在改写前快照时取自磁盘现文；afterHash 为同一口径下磁盘现文。",
            "summary": {"units": len(merged_units),
                        "questions": sum(len(u.get("questions", [])) for u in merged_units),
                        "mergedFrom": sorted(f"{group}.part-{k}.json" for k in shard_dirs)},
            "units": merged_units,
        }
    LEDGER.mkdir(parents=True, exist_ok=True)
    (LEDGER / f"{group}.json").write_text(
        json.dumps(out, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    nq = sum(len(u.get("questions", [])) for u in merged_units)
    print("已合并 %d 个分片 -> ledger\\%s.json：%d 份源稿 / %d 道题"
          % (len(shard_dirs), group, len(merged_units), nq))

    # 分片台账移出 ledger/，保留到 build/ 备查
    dest = PARTS_OUT / group
    dest.mkdir(parents=True, exist_ok=True)
    for k in shard_dirs:
        pf = LEDGER / f"{group}.part-{k}.json"
        if pf.exists():
            shutil.move(str(pf), str(dest / pf.name))
    print("分片台账已移到 %s" % dest.relative_to(ROOT))

    if not do_check:
        return 0

    if group.startswith("phase1"):
        cmds = [[PY, "tools/check_phase1_ledger.py", group]]
    else:
        cmds = [[PY, "tools/check_phase2_ledger.py", group],
                [PY, "tools/check_phase2_content.py", group]]
    rc_all = 0
    for c in cmds:
        rc, out = run(c)
        print()
        print("$ python " + " ".join(c[1:]))
        print(out.strip())
        print("exit =", rc)
        if rc != 0:
            rc_all = rc
    return rc_all


if __name__ == "__main__":
    sys.exit(main())
