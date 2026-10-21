"""Validate one phase-2 rewrite ledger against the manifests and the real files.

Checks, per phase-2 group:
  * every unit in batches/phase2-rewrite-NN.json is present in the ledger;
  * every question in the current source manuscript is present in the ledger;
  * every required field exists and is non-empty;
  * optionTruthAfter has 4 entries, verdicts are true/false, and the number of
    "true" entries equals the question's real len(answers);
  * afterHash equals the sha256 of the question object as it exists on disk
    right now -- this is what makes "I rewrote it" verifiable rather than
    merely claimed;
  * action and status use the allowed vocabulary.

    python tools/check_phase2_ledger.py phase2-rewrite-07
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
BATCHES = BASE / "batches"
LEDGER = BASE / "ledger"

sys.stdout.reconfigure(encoding="utf-8")

REQUIRED_Q_FIELDS = (
    "id", "action", "beforeHash", "afterHash", "problemCategory", "changeSummary",
    "independentSolveAfter", "optionTruthAfter", "answerCheck", "difficultyRationale",
    "currentKnowledgeUse", "estimatedMinutes", "verification", "status",
)
ACTIONS = {"重写", "保留", "微修"}
STATUSES = {"学术通过", "中等以上估计通过", "范围待核实", "待重写", "接入阻塞"}


def question_hash(question: dict) -> str:
    payload = json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def load_json(path: Path):
    try:
        return json.loads(path.read_text(encoding="utf-8")), ""
    except Exception as exc:  # noqa: BLE001
        return None, f"JSON 解析失败: {exc}"


def source_questions(unit: dict) -> tuple[list, str]:
    """Return the question list of a unit's source file, plus an error string."""
    rel = unit.get("dir", "")
    if unit.get("kind") == "task":
        path = ROOT / "drafts" / "task-quizzes" / rel / "questions.json"
    else:
        path = ROOT / rel
    if not path.exists():
        return [], f"源稿不存在: {path}"
    data, err = load_json(path)
    if err:
        return [], err
    if not isinstance(data, dict):
        return [], f"源稿结构异常: {rel}"
    return data.get("questions") or [], ""


def main() -> int:
    if len(sys.argv) < 2:
        print("用法: python tools/check_phase2_ledger.py phase2-rewrite-NN")
        return 2
    group = sys.argv[1]
    manifest_path = BATCHES / f"{group}.json"
    ledger_path = LEDGER / f"{group}.json"
    for arg in sys.argv[2:]:
        if arg.startswith("--ledger="):
            ledger_path = Path(arg.split("=", 1)[1])
    if not manifest_path.exists():
        print(f"FAIL 找不到分片清单: {manifest_path}")
        return 1
    if not ledger_path.exists():
        print(f"FAIL 找不到台账: {ledger_path}")
        return 1

    manifest, err = load_json(manifest_path)
    if err:
        print(f"FAIL 清单{err}")
        return 1
    ledger, err = load_json(ledger_path)
    if err:
        print(f"FAIL 台账{err}")
        return 1

    errors: list[str] = []
    ledger_units = {u.get("dir"): u for u in ledger.get("units", []) if isinstance(u, dict)}
    total_q = 0
    actions = {"重写": 0, "保留": 0, "微修": 0}

    for unit in manifest.get("units", []):
        rel = unit.get("dir", "")
        lu = ledger_units.get(rel)
        if lu is None:
            errors.append(f"[缺源稿] 台账中没有 {rel}")
            continue
        src, err = source_questions(unit)
        if err:
            errors.append(f"[源稿] {rel}: {err}")
            continue
        by_id = {q.get("id"): q for q in lu.get("questions", []) if isinstance(q, dict)}
        for question in src:
            total_q += 1
            qid = question.get("id")
            entry = by_id.get(qid)
            if entry is None:
                errors.append(f"[缺题] {rel} / {qid} 未在台账中")
                continue
            for field in REQUIRED_Q_FIELDS:
                if field not in entry:
                    errors.append(f"[缺字段] {rel} / {qid} 缺 {field}")
                    continue
                value = entry[field]
                if value is None or (isinstance(value, (str, list, dict)) and not value):
                    errors.append(f"[空值] {rel} / {qid} 的 {field} 为空")
            action = entry.get("action")
            if action not in ACTIONS:
                errors.append(f"[非法 action] {rel} / {qid} = {action!r}")
            else:
                actions[action] += 1
            status = entry.get("status")
            if status not in STATUSES:
                errors.append(f"[非法 status] {rel} / {qid} = {status!r}")
            truth = entry.get("optionTruthAfter")
            if isinstance(truth, list) and truth:
                if len(truth) != 4:
                    errors.append(f"[选项数] {rel} / {qid} optionTruthAfter 有 {len(truth)} 项，应为 4")
                truths = sum(1 for t in truth if isinstance(t, dict) and t.get("verdict") == "true")
                real = len(question.get("answers") or [])
                if truths != real:
                    errors.append(f"[判真伪] {rel} / {qid} 标 true {truths} 项，答案实为 {real} 项")
            after = entry.get("afterHash")
            if isinstance(after, str) and after:
                actual = question_hash(question)
                if after != actual:
                    errors.append(f"[哈希不符] {rel} / {qid} 台账 afterHash 与磁盘现文不一致")
            if action == "保留":
                if isinstance(after, str) and after != entry.get("beforeHash"):
                    errors.append(f"[保留却改动] {rel} / {qid} action=保留 但前后哈希不同")

    for rel in ledger_units:
        if rel not in {u.get("dir") for u in manifest.get("units", [])}:
            errors.append(f"[越界] 台账含清单外源稿 {rel}")

    print(f"== {group} ==")
    print(f"源稿 {len(manifest.get('units', []))} 份 / 台账 {len(ledger_units)} 份 / 题目 {total_q} 道")
    print(f"动作: 重写 {actions['重写']} / 保留 {actions['保留']} / 微修 {actions['微修']}")
    if errors:
        print(f"问题 {len(errors)} 条：")
        for e in errors[:40]:
            print(f"  {e}")
        if len(errors) > 40:
            print(f"  … 其余 {len(errors) - 40} 条")
        return 1
    print("通过：字段齐全、判真伪与答案一致、afterHash 与磁盘现文相符")
    return 0


if __name__ == "__main__":
    sys.exit(main())
