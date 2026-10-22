"""把生成结果逐题对上冻结 contentHash，并核对题干、选项、答案、难度、解析。

不写正式资产。包装字段（applied、coversCurrent）不参与学术比对。
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from rebuild_assets import collect  # noqa: E402

FREEZE = ROOT / "requirements" / "medium-plus-2026-10-21" / "freeze-index-phase2.json"
OUT = ROOT / "build" / "center-final-20261022" / "frozen-rebuild-check.json"


def sha_obj(obj) -> str:
    payload = json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    task_payload, horizon_payload, _coverage = collect()
    task = json.loads(task_payload)
    horizon = json.loads(horizon_payload)
    fresh: dict[str, dict] = {}
    dupes = []
    for questions in (task.get("nodes") or {}).values():
        for question in questions:
            qid = question.get("id")
            if qid in fresh:
                dupes.append(qid)
            fresh[qid] = question
    for paper in horizon.get("papers") or []:
        for question in paper.get("questions") or []:
            qid = question.get("id")
            if qid in fresh:
                dupes.append(qid)
            fresh[qid] = question
    freeze = json.loads(FREEZE.read_text(encoding="utf-8"))
    academic = ("id", "prompt", "options", "answers", "explanation")
    missing = []
    hash_mismatch = []
    field_mismatch = []
    difficulty_mismatch = []
    seen = 0
    for group in freeze.get("groups", {}).values():
        for unit in group.get("units", []):
            source_path = ROOT / unit["sourcePath"]
            body = json.loads(source_path.read_text(encoding="utf-8"))
            source_questions = body.get("questions", []) if isinstance(body, dict) else body
            source_by_id = {q.get("id"): q for q in source_questions}
            for item in unit.get("questions", []):
                seen += 1
                qid = item.get("id")
                source_q = source_by_id.get(qid)
                if source_q is None:
                    missing.append({"id": qid, "why": "源稿没有这一题"})
                    continue
                if sha_obj(source_q) != item.get("contentHash"):
                    hash_mismatch.append(qid)
                generated = fresh.get(qid)
                if generated is None:
                    missing.append({"id": qid, "why": "生成资产没有这一题"})
                    continue
                fields = [name for name in academic if generated.get(name) != source_q.get(name)]
                if fields:
                    field_mismatch.append({"id": qid, "fields": fields})
                if source_q.get("difficulty") is not None and generated.get("difficulty") != source_q.get("difficulty"):
                    difficulty_mismatch.append(qid)
    report = {
        "freezeQuestions": seen,
        "generatedQuestions": len(fresh),
        "duplicateIds": dupes,
        "missing": missing,
        "contentHashMismatch": hash_mismatch,
        "academicFieldMismatch": field_mismatch,
        "difficultyMismatch": difficulty_mismatch,
        "taskNodes": len(task.get("nodes") or {}),
        "taskQuestions": sum(len(v) for v in (task.get("nodes") or {}).values()),
        "horizonPapers": len(horizon.get("papers") or []),
        "horizonQuestions": sum(len(p.get("questions") or []) for p in horizon.get("papers") or []),
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(
        "freeze=%d generated=%d missing=%d hash=%d fields=%d difficulty=%d dupes=%d"
        % (seen, len(fresh), len(missing), len(hash_mismatch), len(field_mismatch), len(difficulty_mismatch), len(dupes))
    )
    print("report", OUT)
    bad = missing or hash_mismatch or field_mismatch or difficulty_mismatch or dupes or seen != 3525
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
