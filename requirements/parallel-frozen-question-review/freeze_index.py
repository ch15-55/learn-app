#!/usr/bin/env python3
"""并行B 冻结题稿独立复核 —— 冻结索引构建与复算工具（只读源稿）。

职责边界：
  * 只读。所有源稿内容一律用 `git show <SHA>:<path>` 从冻结提交读入内存，
    不 checkout、不 reset、不把文件复制到其他本地目录。
  * 只写本目录（requirements/parallel-frozen-question-review/）下的索引与证据文件。
  * 输出必须带覆盖计数（读了多少、期望多少、漏了多少），否则结论不可用。

用法：
  python requirements/parallel-frozen-question-review/freeze_index.py build-index
  python requirements/parallel-frozen-question-review/freeze_index.py verify
  python requirements/parallel-frozen-question-review/freeze_index.py dump <qid>...
"""
from __future__ import annotations

import hashlib
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
sys.stdout.reconfigure(encoding="utf-8")

FREEZE_SHA = "9c5c44d"
LEDGER_DIR = "requirements/medium-plus-2026-10-21/ledger"
PHASE1_LEDGER = f"{LEDGER_DIR}/phase1-read-19.json"
PHASE2_LEDGER = f"{LEDGER_DIR}/phase2-rewrite-19.json"
KNOWN_DEFECT = "requirements/medium-plus-2026-10-21/known-defect-handoff.json"
INDEX_PATH = HERE / "freeze-index.json"


def git_show(sha: str, path: str) -> str:
    r = subprocess.run(
        ["git", "show", f"{sha}:{path}"],
        cwd=ROOT, capture_output=True, text=True, encoding="utf-8",
    )
    if r.returncode != 0:
        raise FileNotFoundError(f"git show {sha}:{path} 失败: {r.stderr.strip()}")
    return r.stdout


def question_hash(question: dict) -> str:
    """与 tools/check_phase2_ledger.py 完全一致的口径。"""
    payload = json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def source_path(unit: dict) -> str:
    if unit.get("kind") == "task":
        return f"drafts/task-quizzes/{unit['dir']}/questions.json"
    return unit["dir"]


def load_units(sha: str, ledger_rel: str) -> list[dict]:
    return json.loads(git_show(sha, ledger_rel))["units"]


def build_index() -> dict:
    sha = FREEZE_SHA
    p1_units = load_units(sha, PHASE1_LEDGER)
    p2_units = load_units(sha, PHASE2_LEDGER)
    known = json.loads(git_show(sha, KNOWN_DEFECT))

    known_by_id: dict[str, dict] = {}
    for d in known.get("defects", []):
        known_by_id[d.get("sourceId")] = d
    for d in known.get("nowFixes", []):
        known_by_id[f"{d['nodeId']}-{d['suffix']}"] = d

    p2_by_dir = {u["dir"]: u for u in p2_units}
    entries: list[dict] = []
    read_units = 0
    read_q = 0
    missing: list[str] = []
    hash_ok = 0
    hash_bad: list[str] = []

    for u in p1_units:
        rel = source_path(u)
        read_units += 1
        try:
            src = json.loads(git_show(sha, rel))["questions"]
        except Exception as exc:  # noqa: BLE001
            missing.append(f"{rel}: {exc}")
            continue
        p2u = p2_by_dir.get(u["dir"])
        p2map = {e["id"]: e for e in (p2u["questions"] if p2u else [])}
        for q in src:
            read_q += 1
            qid = q["id"]
            e = p2map.get(qid, {})
            p1e = next((y for y in u["questions"] if y["id"] == qid), {})
            h = question_hash(q)
            expected = e.get("afterHash")
            if expected:
                if h == expected:
                    hash_ok += 1
                else:
                    hash_bad.append(qid)
            entries.append({
                "qid": qid,
                "unit": u["dir"],
                "nodeId": u.get("nodeId"),
                "subject": (u.get("nodeId") or "")[:4],
                "sourcePath": rel,
                "frozenHash": h,
                "ledgerAfterHash": expected,
                "phase2Action": e.get("action"),
                "phase2Status": e.get("status"),
                "phase1Status": p1e.get("status"),
                "knownDefect": qid in known_by_id,
                "answers": q.get("answers"),
                "type": q.get("type"),
                "difficulty": q.get("difficulty"),
                "prompt": (q.get("prompt") or "").replace("\n", " "),
                "optionCount": len(q.get("options") or []),
            })

    # 曾错答案键池：known-defect-handoff.json 记录的 26 项 KNOWN 题目。
    # 其中 7 项的 sourceHash 与冻结提交里的现文不一致（源稿已再改写、台账快照未更新），
    # 这些仍按冻结提交现文纳入复核，并在快照一致性里显式标出。
    kd_added = 0
    for d in known.get("defects", []):
        sid = d.get("sourceId")
        if any(e["qid"] == sid for e in entries):
            continue
        rel = d["sourcePath"].replace("\\", "/")
        try:
            src = json.loads(git_show(sha, rel))["questions"]
            q = next(x for x in src if x["id"] == sid)
        except Exception as exc:  # noqa: BLE001
            missing.append(f"{rel}:{sid}: {exc}")
            continue
        h = question_hash(q)
        entries.append({
            "qid": sid,
            "unit": rel,
            "nodeId": sid.rsplit("-", 1)[0],
            "subject": sid.rsplit("-", 1)[0][:4],
            "sourcePath": rel,
            "frozenHash": h,
            "ledgerAfterHash": d.get("sourceHash"),
            "phase2Action": None,
            "phase2Status": None,
            "phase1Status": None,
            "knownDefect": True,
            "snapshotHashMatches": h == d.get("sourceHash"),
            "recordedAssetAnswers": d.get("assetAnswers"),
            "answers": q.get("answers"),
            "type": q.get("type"),
            "difficulty": q.get("difficulty"),
            "prompt": (q.get("prompt") or "").replace("\n", " "),
            "optionCount": len(q.get("options") or []),
        })
        kd_added += 1

    return {
        "freezeSha": sha,
        "ledgers": [PHASE1_LEDGER, PHASE2_LEDGER],
        "knownDefectSource": KNOWN_DEFECT,
        "coverage": {
            "unitsExpected": len(p1_units),
            "unitsRead": read_units,
            "questionsExpected": sum(len(u.get("questions", [])) for u in p1_units),
            "questionsRead": read_q,
            "knownDefectAdded": kd_added,
            "hashChecked": hash_ok,
            "hashMismatch": len(hash_bad),
            "missingSources": len(missing),
            "missingDetail": missing,
            "hashMismatchDetail": hash_bad,
        },
        "entries": entries,
    }


def find_entry(qid: str) -> dict:
    for e in json.loads(INDEX_PATH.read_text(encoding="utf-8"))["entries"]:
        if e["qid"] == qid:
            return e
    raise KeyError(qid)


def frozen_question(qid: str) -> dict:
    e = find_entry(qid)
    src = json.loads(git_show(FREEZE_SHA, e["sourcePath"]))["questions"]
    return next(q for q in src if q["id"] == qid)


def blind_question(q: dict) -> dict:
    """遮住答案与解析的题目视图，用于「不看原答案先独立求解」。"""
    out = {k: v for k, v in q.items() if k not in ("answers", "explanation", "answer")}
    out["_blinded"] = True
    return out


def main() -> int:
    cmd = sys.argv[1] if len(sys.argv) > 1 else "build-index"
    if cmd == "build-index":
        idx = build_index()
        INDEX_PATH.write_text(json.dumps(idx, ensure_ascii=False, indent=1), encoding="utf-8")
        c = idx["coverage"]
        print(f"冻结 SHA: {idx['freezeSha']}")
        print(f"单元: 读 {c['unitsRead']}/{c['unitsExpected']}  题: 读 {c['questionsRead']}/{c['questionsExpected']}")
        print(f"afterHash 复算: 一致 {c['hashChecked']}  不一致 {c['hashMismatch']}  缺源稿 {c['missingSources']}")
        print(f"索引写入: {INDEX_PATH}")
        return 0
    if cmd == "verify":
        idx = json.loads(INDEX_PATH.read_text(encoding="utf-8"))
        c = idx["coverage"]
        bad = 0
        for e in idx["entries"]:
            if not e["ledgerAfterHash"]:
                continue
            src = json.loads(git_show(idx["freezeSha"], e["sourcePath"]))["questions"]
            byid = {q["id"]: q for q in src}
            q = byid.get(e["qid"])
            if q is None:
                print(f"[缺题] {e['qid']}")
                bad += 1
                continue
            if question_hash(q) != e["ledgerAfterHash"]:
                print(f"[哈希不符] {e['qid']}")
                bad += 1
        print(f"复算: 期望 {c['hashChecked']} 题逐题比对，题级不符 {bad}；单元 {c['unitsRead']}/{c['unitsExpected']}")
        return 1 if bad else 0
    if cmd == "dump":
        for qid in sys.argv[2:]:
            e = find_entry(qid)
            src = json.loads(git_show(FREEZE_SHA, e["sourcePath"]))["questions"]
            q = next(x for x in src if x["id"] == qid)
            print(json.dumps(q, ensure_ascii=False, indent=1))
        return 0
    if cmd == "blind":
        for qid in sys.argv[2:]:
            print(json.dumps(blind_question(frozen_question(qid)), ensure_ascii=False, indent=1))
        return 0
    if cmd == "reveal":
        for qid in sys.argv[2:]:
            print(json.dumps(frozen_question(qid), ensure_ascii=False, indent=1))
        return 0
    if cmd == "ledger":
        sha = FREEZE_SHA
        led = json.loads(git_show(sha, PHASE2_LEDGER))
        for u in led["units"]:
            for e in u["questions"]:
                if e["id"] in sys.argv[2:]:
                    print(f"### {e['id']}  action={e.get('action')} status={e.get('status')}")
                    print(json.dumps(e, ensure_ascii=False, indent=1))
        return 0
    if cmd == "meta":
        for qid in sys.argv[2:]:
            print(json.dumps(find_entry(qid), ensure_ascii=False))
        return 0
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
