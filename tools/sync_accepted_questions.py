# -*- coding: utf-8 -*-
"""把已验收的题目增量写进正式题库。只替换点名的题，不整库重建。"""
from __future__ import annotations

import json
import shutil
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / "app" / "src" / "main" / "assets" / "task_quizzes.json"
ACCEPTED = {
    "math-016-c3": ROOT / "drafts" / "quiz-rework" / "math" / "math-016.json",
    "math-051-a3": ROOT / "drafts" / "quiz-rework" / "math" / "math-051.json",
    "cs-128-a3": ROOT / "drafts" / "quiz-rework" / "cs" / "cs-128.json",
}
EXPECTED = {"math-016-c3": [2], "math-051-a3": [1], "cs-128-a3": [0]}


def load_source(path: Path, qid: str) -> dict:
    doc = json.loads(path.read_text(encoding="utf-8"))
    rows = doc["questions"] if isinstance(doc, dict) and "questions" in doc else []
    return next(row for row in rows if row.get("id") == qid)


def find_object(text: str, qid: str) -> tuple[int, int]:
    marker = f'"id": "{qid}"'
    idx = text.find(marker)
    if idx < 0:
        raise SystemExit(f"missing {qid}")
    start = text.rfind("{", 0, idx)
    depth = 0
    for pos in range(start, len(text)):
        if text[pos] == "{":
            depth += 1
        elif text[pos] == "}":
            depth -= 1
            if depth == 0:
                return start, pos + 1
    raise SystemExit(f"unclosed object {qid}")


def render(obj: dict, indent: int) -> str:
    lines = json.dumps(obj, ensure_ascii=False, indent=2).split("\n")
    pad = " " * indent
    return "\n".join(pad + line for line in lines)


def merge(asset_q: dict, source_q: dict) -> dict:
    if asset_q.get("prompt") != source_q.get("prompt") or asset_q.get("options") != source_q.get("options"):
        raise SystemExit(f"{asset_q.get('id')} prompt or options differ; do not reuse an old index")
    ordered = dict(asset_q)
    for key, value in source_q.items():
        ordered[key] = value
    result = {key: ordered[key] for key in asset_q}
    for key, value in source_q.items():
        if key not in result:
            result[key] = value
    return result


def apply_text(text: str, updates: dict[str, dict]) -> str:
    for qid, new_obj in updates.items():
        start, end = find_object(text, qid)
        old = json.loads(text[start:end])
        if old.get("id") != qid:
            raise SystemExit(f"object at {qid} is {old.get('id')}")
        indent = len(text[start:end]) - len(text[start:end].lstrip(" "))
        # indent of the brace line
        line_start = text.rfind("\n", 0, start) + 1
        indent = start - line_start
        text = text[:start] + render(merge(old, new_obj), indent) + text[end:]
    return text


def questions(doc: dict) -> dict[str, dict]:
    found = {}
    for rows in doc["nodes"].values():
        for row in rows:
            found[row["id"]] = row
    return found


def selftest() -> int:
    work = ROOT / "build" / "sync-accepted-selftest"
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)
    bank = {
        "format": "yanxu-quiz-bank",
        "version": 2,
        "nodes": {
            "n": [
                {"id": "keep-me", "prompt": "不变", "options": ["a", "b", "c", "d"], "answers": [0], "explanation": "留着"},
                {"id": "math-016-c3", "prompt": "题干", "options": ["0", "1", "2", "4"], "answers": [1], "explanation": "旧"},
            ]
        },
    }
    text = json.dumps(bank, ensure_ascii=False, indent=2) + "\n"
    (work / "asset.json").write_text(text, encoding="utf-8")
    updated = apply_text(text, {"math-016-c3": {
        "id": "math-016-c3", "prompt": "题干", "options": ["0", "1", "2", "4"], "answers": [2], "explanation": "新"
    }})
    parsed = json.loads(updated)
    rows = questions(parsed)
    positive = rows["math-016-c3"]["answers"] == [2] and rows["math-016-c3"]["explanation"] == "新"
    negative_kept = rows["keep-me"]["answers"] == [0] and "unknown-id" not in rows
    refused = False
    try:
        apply_text(text, {"math-016-c3": {
            "id": "math-016-c3", "prompt": "另一题干", "options": ["0", "1", "2", "4"], "answers": [2], "explanation": "新"
        }})
    except SystemExit:
        refused = True
    print(f"selftest positive={int(positive)} negative_kept={int(negative_kept)} refused_prompt_change={int(refused)} expected=3")
    return 0 if positive and negative_kept and refused else 1


def main() -> int:
    if "--selftest" in sys.argv:
        return selftest()
    text = ASSET.read_text(encoding="utf-8")
    before = questions(json.loads(text))
    updates = {qid: load_source(path, qid) for qid, path in ACCEPTED.items()}
    for qid, source in updates.items():
        if source.get("answers") != EXPECTED[qid]:
            raise SystemExit(f"{qid} source answers {source.get('answers')} != {EXPECTED[qid]}")
    updated = apply_text(text, updates)
    after = questions(json.loads(updated))
    if set(before) != set(after):
        raise SystemExit("question id set changed")
    for qid, answer in EXPECTED.items():
        row = after[qid]
        if row["answers"] != answer:
            raise SystemExit(f"{qid} answers {row['answers']}")
        if row["prompt"] != before[qid]["prompt"] or row["options"] != before[qid]["options"]:
            raise SystemExit(f"{qid} prompt or options changed")
    others = [qid for qid in before if qid not in EXPECTED]
    drifted = [qid for qid in others if before[qid] != after[qid]]
    if drifted:
        raise SystemExit(f"other questions changed: {drifted[:5]}")
    ASSET.write_text(updated, encoding="utf-8")
    print(json.dumps({
        "updated": EXPECTED,
        "questions": len(after),
        "unchanged": len(others),
    }, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
