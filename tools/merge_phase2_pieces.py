# -*- coding: utf-8 -*-
"""Merge phase-2 ledger pieces into the official group ledger, then run the gates.

Center-side merge, because several workers contributed disjoint pieces to one
group (e.g. batch 10: one worker rewrote all 11 sources, another assembled the
ledger, a third patched the 4 remaining content-gate violations).

Rules enforced here:
  * `units[]` order must equal the order in `batches/<group>.json`.
  * every source in the batch manifest must appear exactly once.
  * `afterHash` is ALWAYS recomputed from the current on-disk question object.
  * `beforeHash` is taken from the piece; if a piece lacks it, from a
    `before_hash.json` map (dir -> {questionId: hash}).
  * `action == "保留"` requires beforeHash == afterHash. If they differ, the
    question was in fact modified -> the action is reported as a mismatch so
    the center can fix the label instead of silently shipping a false claim.
  * patch files may override action/changeSummary/verification/problemCategory.

Usage:
  python build/merge_phase2_pieces.py phase2-rewrite-10 \
      build/p2r10b/ledger-part-a.json \
      --patch build/p2r10b/ledger-patch.json \
      --before-hash build/p2r10/before_hash.json
"""
from __future__ import annotations

import hashlib
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
PY = sys.executable

sys.stdout.reconfigure(encoding="utf-8")


def sha(q) -> str:
    payload = json.dumps(q, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def source_path(unit) -> Path:
    d = unit.get("dir", "")
    if unit.get("kind") == "task":
        return ROOT / "drafts" / "task-quizzes" / d / "questions.json"
    sub = unit.get("subject") or str(unit.get("nodeId", "")).split("-")[0]
    return ROOT / "drafts" / "quiz-rework" / sub / f"{unit.get('nodeId')}.json"


def load_questions(unit):
    p = source_path(unit)
    if not p.exists():
        return {}
    d = json.loads(p.read_text("utf-8"))
    return {q.get("id"): q for q in d.get("questions", []) if isinstance(q, dict)}


def run(cmd):
    r = subprocess.run(cmd, cwd=str(ROOT), capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    return r.returncode, (r.stdout or "") + (r.stderr or "")


def main() -> int:
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    group = sys.argv[1]
    pieces, patches, before_map = [], [], {}
    i = 2
    while i < len(sys.argv):
        a = sys.argv[i]
        if a == "--patch":
            patches.append(json.loads(Path(sys.argv[i + 1]).read_text("utf-8")))
            i += 2
        elif a == "--before-hash":
            before_map = json.loads(Path(sys.argv[i + 1]).read_text("utf-8"))
            i += 2
        else:
            pieces.append(json.loads(Path(a).read_text("utf-8")))
            i += 1

    man = json.loads((BASE / "batches" / f"{group}.json").read_text("utf-8"))
    order = [u.get("dir") for u in man.get("units", [])]

    units = {}
    for p in pieces:
        for u in p.get("units", []):
            d = u.get("dir")
            if d in units:
                print(f"!! 源稿在多个片段中重复：{d}")
                return 1
            units[d] = u
    missing = [d for d in order if d not in units]
    if missing:
        print("!! 以下源稿无片段覆盖：")
        for m in missing:
            print("   -", m)
        return 1
    extra = [d for d in units if d not in order]
    if extra:
        print("!! 片段里有清单外的源稿：", extra)
        return 1

    # 补丁：按 questionId 覆盖字段
    pmap = {}
    for pt in patches:
        for row in pt.get("patched", []):
            pmap[(row.get("dir"), row.get("questionId"))] = row

    nq = 0
    keep_mismatch = []
    hash_missing = []
    stale_claims = []
    for d in order:
        u = units[d]
        disk = load_questions(u)
        bmap = before_map.get(d, {}) if before_map else {}
        for q in u.get("questions", []):
            qid = q.get("id")
            nq += 1
            obj = disk.get(qid)
            if obj is None:
                hash_missing.append(f"{d}/{qid} 磁盘上找不到该题")
                continue
            # afterHash 一律以磁盘现文为准：片段/补丁自报的 afterHash 可能
            # 是并发写入前的旧值（同一源稿曾有两个写入者），采信它就会
            # 交出「台账与文件对不上」的假通过。
            disk_hash = sha(obj)
            for src in (q, pmap.get((d, qid), {})):
                claimed = src.get("afterHash")
                if claimed and claimed != disk_hash:
                    stale_claims.append(
                        f"{d}/{qid} 自报 afterHash={str(claimed)[:12]} ≠ 磁盘 {disk_hash[:12]}")
            q["afterHash"] = disk_hash
            if not q.get("beforeHash"):
                q["beforeHash"] = bmap.get(qid, "")
            pr = pmap.get((d, qid))
            if pr:
                for k in ("action", "changeSummary", "verification",
                          "problemCategory", "beforeHash",
                          "independentSolveAfter", "optionTruthAfter",
                          "answerCheck", "difficultyRationale",
                          "currentKnowledgeUse", "estimatedMinutes", "status"):
                    if k in pr and pr[k] not in (None, ""):
                        q[k] = pr[k]
            if q.get("action") == "保留" and q.get("beforeHash") and \
                    q["beforeHash"] != q.get("afterHash"):
                keep_mismatch.append(f"{d}/{qid} 标保留但 beforeHash≠afterHash")
            if not q.get("afterHash"):
                hash_missing.append(f"{d}/{qid} 缺 afterHash")
            if not q.get("beforeHash"):
                hash_missing.append(f"{d}/{qid} 缺 beforeHash（快照与片段都没有）")

    if stale_claims:
        print(f"注意：{len(stale_claims)} 条自报 afterHash 与磁盘现文不符，"
              f"已一律改用磁盘重算值（片段自报值是并发写入前的旧值）：")
        for h in stale_claims[:6]:
            print("   -", h)
        if len(stale_claims) > 6:
            print(f"   ... 其余 {len(stale_claims) - 6} 条")
        print()

    if hash_missing:
        print("!! 以下题有问题，先修：")
        for h in hash_missing[:20]:
            print("   -", h)
        return 1
    if keep_mismatch:
        print("!! 保留题与磁盘不一致（必须改标注，不能算保留）：")
        for h in keep_mismatch[:20]:
            print("   -", h)
        return 1

    out = {
        "groupId": group,
        "agent": "phase2-worker（中心合并）",
        "phase": 2,
        "hashRule": 'sha256(json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":")))',
        "beforeHashNote": "beforeHash 取自改写前快照；afterHash 由中心按同一口径对磁盘现文重算。",
        "summary": {
            "units": len(order),
            "questions": nq,
            "mergedFrom": [str(Path(p).name) for p in [sys.argv[2]]] if False else [],
        },
        "units": [units[d] for d in order],
    }
    out["summary"]["mergedFrom"] = sorted(
        {Path(a).name for a in sys.argv[2:] if not a.startswith("--")
         and Path(a).exists() and a.endswith(".json")})
    led = BASE / "ledger" / f"{group}.json"
    led.write_text(json.dumps(out, ensure_ascii=False, indent=1) + "\n",
                   encoding="utf-8", newline="\n")
    print(f"已写出 {led.relative_to(ROOT)}：{len(order)} 份源稿 / {nq} 道题")

    rc_all = 0
    for c in ([PY, "tools/check_phase2_ledger.py", group],
              [PY, "tools/check_phase2_content.py", group]):
        rc, o = run(c)
        print()
        print("$ python " + " ".join(c[1:]))
        print(o.strip())
        print("exit =", rc)
        if rc != 0:
            rc_all = rc
    return rc_all


if __name__ == "__main__":
    sys.exit(main())
