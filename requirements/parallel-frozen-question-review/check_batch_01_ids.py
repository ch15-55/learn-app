#!/usr/bin/env python3
"""批次 01 题号清单校验：确认分片互斥、题号齐全、全部命中冻结索引。

只读本目录的 batch-01-freeze.md 与 freeze-index.json，输出带覆盖计数。
"""
from __future__ import annotations

import json
import sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.stdout.reconfigure(encoding="utf-8")

FENCE = "`" * 3


def parse_parts(md: str) -> dict[str, list[str]]:
    parts: dict[str, list[str]] = {}
    cur: str | None = None
    inside = False
    for raw in md.split("\n"):
        s = raw.strip()
        if s.startswith("### part-"):
            cur = s.split()[1].split("（")[0]
            parts[cur] = []
            inside = False
        elif s == FENCE:
            inside = not inside
        elif inside and s and cur:
            parts[cur].append(s)
    return parts


def main() -> int:
    idx = json.loads((HERE / "freeze-index.json").read_text(encoding="utf-8"))
    have = {e["qid"] for e in idx["entries"]}
    byid = {e["qid"]: e for e in idx["entries"]}
    parts = parse_parts((HERE / "batch-01-freeze.md").read_text(encoding="utf-8"))
    all_ids: list[str] = []
    bad = 0
    for name, ids in parts.items():
        print(f"{name}: 声明 {len(ids)} 题")
        all_ids += ids
    dup = [q for q, n in Counter(all_ids).items() if n > 1]
    missing = [q for q in all_ids if q not in have]
    print(f"合计 {len(all_ids)} 题，去重后 {len(set(all_ids))} 题")
    print(f"重复题号: {dup}")
    print(f"未命中冻结索引: {missing}")
    print(f"学科分布: {dict(Counter(q.rsplit('-', 1)[0].rsplit('-', 1)[0][:5] for q in all_ids))}")
    kd = [q for q in all_ids if byid.get(q, {}).get("knownDefect")]
    print(f"曾错答案键池命中: {len(kd)} 题 -> {kd}")
    for q in all_ids:
        e = byid.get(q)
        if e and e.get("phase2Action") and e.get("frozenHash") != e.get("ledgerAfterHash"):
            print(f"[阶段二 afterHash 与冻结现文不一致] {q}")
            bad += 1
        if e and e.get("knownDefect") and e.get("snapshotHashMatches") is False:
            print(f"[信息] {q} 曾错答案键台账快照哈希与冻结现文不一致（源稿已再改写），按冻结现文复核")
    if dup or missing or bad:
        print("FAIL")
        return 1
    print(f"OK：{len(all_ids)} 题全部命中冻结索引；阶段二 afterHash 全部与冻结现文一致")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
