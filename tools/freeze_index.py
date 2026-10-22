# -*- coding: utf-8 -*-
"""生成阶段二全量冻结索引：源路径 / 单元与题 ID / 题数 / 内容哈希 / 台账状态。

交付给 App 线用于最终统一重建正式题库资产；本工具不写正式 assets。

用法:
    python tools/freeze_index.py                 # 写到 requirements/.../freeze-index-phase2.json
    python tools/freeze_index.py --stdout        # 只打印摘要
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
sys.stdout.reconfigure(encoding="utf-8")


def sha_obj(obj) -> str:
    payload = json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def sha_file(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def source_path(unit) -> Path:
    d = unit.get("dir", "")
    if unit.get("kind") == "task" or d.startswith("h6-") or d.startswith("r6-"):
        return ROOT / "drafts" / "task-quizzes" / d / "questions.json"
    sub = unit.get("subject") or str(unit.get("nodeId", "")).split("-")[0]
    return ROOT / "drafts" / "quiz-rework" / sub / f"{unit.get('nodeId')}.json"


def main() -> int:
    stdout = "--stdout" in sys.argv
    led_dir = BASE / "ledger"
    groups = {}
    for f in sorted(led_dir.glob("phase2-rewrite-*.json")):
        if ".part-" in f.name:
            continue
        groups[f.stem.replace("phase2-rewrite-", "")] = json.loads(f.read_text("utf-8"))

    total_units = total_q = 0
    action_total: dict[str, int] = {}
    missing = []
    index = {"generatedBy": "tools/freeze_index.py", "groups": {}, "summary": {}}

    for gname, led in sorted(groups.items(), key=lambda kv: int(kv[0])):
        units = []
        for u in led.get("units", []):
            p = source_path(u)
            rel = p.relative_to(ROOT).as_posix()
            disk_qs = []
            if p.exists():
                d = json.loads(p.read_text("utf-8"))
                disk_qs = d.get("questions", []) if isinstance(d, dict) else d
            else:
                missing.append(rel)
            ledger_qs = u.get("questions", [])
            qmap = {q.get("id"): q for q in ledger_qs}
            items = []
            for q in disk_qs:
                qid = q.get("id")
                lq = qmap.get(qid, {})
                items.append({
                    "id": qid,
                    "difficulty": q.get("difficulty"),
                    "answers": q.get("answers"),
                    "contentHash": sha_obj(q),
                    "action": lq.get("action"),
                    "status": lq.get("status"),
                    "ledgerHash": lq.get("afterHash"),
                    "hashMatchesLedger": lq.get("afterHash") == sha_obj(q),
                })
            actions = {}
            for it in items:
                actions[it["action"] or "未标注"] = actions.get(it["action"] or "未标注", 0) + 1
                action_total[it["action"] or "未标注"] = action_total.get(it["action"] or "未标注", 0) + 1
            units.append({
                "dir": u.get("dir"),
                "kind": u.get("kind"),
                "subject": u.get("subject"),
                "nodeId": u.get("nodeId"),
                "taskId": u.get("taskId"),
                "sourcePath": rel,
                "sourceFileHash": sha_file(p) if p.exists() else None,
                "questionCount": len(items),
                "actions": actions,
                "questions": items,
            })
            total_units += 1
            total_q += len(items)
        index["groups"][gname] = {
            "sourceCount": len(units),
            "questionCount": sum(x["questionCount"] for x in units),
            "ledgerFile": f"requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-{gname}.json",
            "units": units,
        }

    index["summary"] = {
        "groupsAccepted": len(groups),
        "sourceCount": total_units,
        "questionCount": total_q,
        "actions": action_total,
        "missingSources": missing,
        "hashMismatch": [
            f"{g}/{u['dir']}/{it['id']}"
            for g, gv in index["groups"].items()
            for u in gv["units"] for it in u["questions"]
            if not it["hashMatchesLedger"]
        ],
    }

    if stdout:
        print(json.dumps(index["summary"], ensure_ascii=False, indent=2))
        return 0

    out = BASE / "freeze-index-phase2.json"
    out.write_text(json.dumps(index, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    print(f"已写出 {out.relative_to(ROOT)}")
    print(json.dumps(index["summary"], ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
