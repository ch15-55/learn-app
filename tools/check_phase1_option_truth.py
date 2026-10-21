"""Cross-check a phase-1 ledger against the source drafts it audited.

`check_phase1_ledger.py` validates the ledger's own shape (coverage, required
fields, verdict vocabulary, honesty scan).  It does **not** compare the
ledger's judgements against the questions it is about, so a ledger can mark the
wrong option as "true" and still pass.

This tool adds that comparison:

  * **count mismatch** -- the number of `optionTruth` entries with verdict
    "true" must equal the number of answers the source question has, *unless
    the ledger deliberately concluded the source's answer key is wrong*.
    Auditors do record such findings (an option that is actually false, or a
    question where no option holds), so a mismatch alone is not a defect.
    The tool therefore classifies each mismatch:
      - the ledger's `answerCheck` **asserts consistency** ("与独立复算一致")
        while the counts differ -> **real ledger bookkeeping error** (error)
      - the ledger's `answerCheck` **explains the discrepancy** ("不成立",
        "正确集合应为 {...}", "与独立复算结论相反") -> a deliberate audit
        finding that the source's answer key is wrong (reported, not failed)

    A mismatch is also expected drift once phase 2 has rewritten the draft
    (the answer count may legitimately change, e.g. a "3 true / 1 false" item
    is deliberately compressed to "2 true / 2 false").  The tool detects that
    by comparing the `optionTruth` texts with the source options: if the texts
    already differ, the draft was rewritten and the drift is expected.
  * **text mismatch** (warning) -- the `optionTruth` texts should equal the
    source options in order.  Only meaningful *before* phase 2 rewrites the
    draft, so it never fails the run.

    python tools/check_phase1_option_truth.py phase1-read-18
    python tools/check_phase1_option_truth.py --all
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
LEDGER = BASE / "ledger"

sys.stdout.reconfigure(encoding="utf-8")


def source_questions(unit: dict) -> dict[str, dict]:
    rel = unit.get("dir", "")
    if unit.get("kind") == "task":
        path = ROOT / "drafts" / "task-quizzes" / rel / "questions.json"
    else:
        path = ROOT / rel
    if not path.exists():
        return {}
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception:  # noqa: BLE001
        return {}
    qs = data.get("questions") if isinstance(data.get("questions"), list) else data
    if not isinstance(qs, list):
        return {}
    return {q.get("id"): q for q in qs if isinstance(q, dict) and q.get("id")}


def check_group(name: str) -> tuple[int, int, list[str], list[str], list[str]]:
    path = LEDGER / f"{name}.json"
    if not path.exists():
        return 0, 0, [], [], [f"{name}: 台账不存在"]
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001
        return 0, 0, [], [], [f"{name}: JSON 解析失败 {exc}"]

    errors: list[str] = []
    warns: list[str] = []
    findings: list[str] = []
    checked = 0
    for unit in data.get("units", []):
        if not isinstance(unit, dict):
            continue
        rel = unit.get("dir", "?")
        src = source_questions(unit)
        for q in unit.get("questions", []):
            if not isinstance(q, dict):
                continue
            qid = q.get("id", "?")
            truth = q.get("optionTruth")
            if not isinstance(truth, list):
                continue
            n_true = sum(1 for t in truth
                         if isinstance(t, dict) and t.get("verdict") == "true")
            origin = src.get(qid)
            if origin is None:
                warns.append(f"{rel} / {qid}: 源稿里找不到该题（源稿可能已被阶段二改写）")
                continue
            checked += 1
            answers = origin.get("answers")
            options = origin.get("options")
            # 先判断源稿是否已被阶段二改写：文本不一致即视为已改写
            rewritten = False
            if isinstance(options, list) and len(options) == len(truth):
                rewritten = any(
                    (t.get("text") or "").strip() and str(o).strip()
                    and (t.get("text") or "").strip() != str(o).strip()
                    for t, o in zip(truth, options)
                )
            if isinstance(answers, list) and n_true != len(answers):
                ac = q.get("answerCheck") or ""
                # 台账自称「与独立复算一致」却数不上，是真错；否则是刻意记录的答案键分歧
                claims_consistent = ("一致" in ac and "不一致" not in ac
                                     and "答案存疑" not in ac)
                if rewritten:
                    warns.append(
                        f"{rel} / {qid}: 台账标 true {n_true} 个、源稿现文 {len(answers)} 个"
                        f"（源稿已被阶段二改写，属预期漂移）")
                elif claims_consistent:
                    errors.append(
                        f"{rel} / {qid}: 台账自称答案一致，但标 true 的选项 {n_true} 个、"
                        f"源稿答案 {len(answers)} 个（选项文本未变）")
                else:
                    findings.append(
                        f"{rel} / {qid}: 台账标 true {n_true} 个、源稿答案 {len(answers)} 个"
                        f"——台账已说明分歧（{ac[:70]}）")
            if isinstance(options, list) and len(options) == len(truth) and not rewritten:
                for i, (t, o) in enumerate(zip(truth, options)):
                    tt = (t.get("text") or "").strip()
                    ot = str(o).strip()
                    if tt and ot and tt != ot:
                        warns.append(
                            f"{rel} / {qid}: 第 {i} 项文本与源稿不一致"
                            f"（台账「{tt[:24]}」/ 源稿「{ot[:24]}」）")
                        break
    return checked, len(errors), errors, warns, findings


def main() -> int:
    raw = sys.argv[1:]
    if not raw:
        print("用法: python tools/check_phase1_option_truth.py <phase1-read-NN> | --all")
        return 2
    named = [a for a in raw if not a.startswith("-")]
    if "--all" in raw:
        groups = sorted(p.stem for p in LEDGER.glob("phase1-read-*.json"))
    else:
        groups = named
    if not groups:
        print("没有要检查的组。")
        return 2

    total_checked = 0
    total_errors = 0
    all_warns: list[str] = []
    all_findings: list[str] = []
    for g in groups:
        checked, n_err, errs, warns, finds = check_group(g)
        total_checked += checked
        total_errors += n_err
        all_warns.extend(warns)
        all_findings.extend(finds)
        flag = "OK " if n_err == 0 else "FAIL"
        print(f"[{flag}] {g}: 比对 {checked} 题，台账自相矛盾 {n_err} 处，已说明的答案键分歧 {len(finds)} 处，文本差异 {len(warns)} 处")
        for e in errs:
            print(f"    错误: {e}")

    print()
    print(f"合计：比对 {total_checked} 题，台账自相矛盾 {total_errors} 处，已说明的答案键分歧 {len(all_findings)} 处，文本差异 {len(all_warns)} 处")
    if all_findings:
        print("\n--- 台账已说明的答案键分歧（说明源稿答案键本身有问题，非台账笔误）---")
        for f in all_findings:
            print("  ", f)
    if all_warns:
        print("\n（文本差异多为阶段二已改写源稿所致，仅作提示，不判失败）")
    return 1 if total_errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
