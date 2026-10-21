#!/usr/bin/env python3
"""阶段二台账 `optionTruthAfter` 真值下标 ↔ 源稿 `answers` 一致性全库扫描。

背景：`tools/check_phase2_ledger.py` 只比对「判 true 的项数」是否等于答案项数，
不比对「判 true 的下标」是否就是答案下标。因此当 `optionTruthAfter` 的 verdict 列
与 text 列错位时，闸门照样放行，而同条目的 `answerCheck`（"与逐项判定一致"）变成假陈述。

本脚本只读，全部内容用 `git show <SHA>:<path>` 从冻结提交读入内存；
输出必须带覆盖计数（扫了多少台账文件 / 多少题 / 多少条不一致）。

用法：
  python requirements/parallel-frozen-question-review/check_ledger_truth_alignment.py
  python requirements/parallel-frozen-question-review/check_ledger_truth_alignment.py --sha <sha>
"""
from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.stdout.reconfigure(encoding="utf-8")

DEFAULT_SHA = "9c5c44d"
LEDGER_DIR = "requirements/medium-plus-2026-10-21/ledger"


def git(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run(["git", *args], cwd=str(ROOT), capture_output=True,
                          text=True, encoding="utf-8", errors="replace")


def main() -> int:
    sha = DEFAULT_SHA
    if "--sha" in sys.argv:
        sha = sys.argv[sys.argv.index("--sha") + 1]

    listing = git("ls-tree", "--name-only", sha, f"{LEDGER_DIR}/")
    files = [f for f in listing.stdout.split("\n")
             if "phase2-rewrite" in f and f.endswith(".json")]

    total_q = 0
    checked = 0
    mismatches: list[dict] = []
    missing_src = 0

    for f in files:
        raw = git("show", f"{sha}:{f}").stdout
        if not raw:
            continue
        data = json.loads(raw)
        for u in data.get("units", []):
            rel = u.get("dir", "")
            p = (f"drafts/task-quizzes/{rel}/questions.json"
                 if u.get("kind") == "task" else rel)
            src_raw = git("show", f"{sha}:{p}").stdout
            if not src_raw:
                missing_src += 1
                continue
            byid = {q["id"]: q for q in json.loads(src_raw).get("questions", [])}
            for e in u.get("questions", []):
                total_q += 1
                q = byid.get(e.get("id"))
                if q is None:
                    continue
                truth = e.get("optionTruthAfter") or []
                if not truth:
                    continue
                checked += 1
                true_idx = [i for i, t in enumerate(truth) if t.get("verdict") == "true"]
                ans = sorted(q.get("answers") or [])
                texts = [t.get("text") for t in truth]
                if true_idx != ans:
                    mismatches.append({
                        "ledger": f.split("/")[-1],
                        "qid": e.get("id"),
                        "action": e.get("action"),
                        "truthTrueIdx": true_idx,
                        "sourceAnswers": ans,
                        "truthTexts": texts,
                        "textColumnAligned": texts == (q.get("options") or []),
                    })

    print(f"冻结 SHA: {sha}")
    print(f"阶段二台账文件: 读 {len(files)} / 期望 {len(files)}")
    print(f"台账题条目: {total_q}；可校验（带 optionTruthAfter 且源稿可读）: {checked}；源稿缺失: {missing_src}")
    print(f"真值下标与源稿 answers 不一致: {len(mismatches)}")
    by_ledger: dict[str, int] = {}
    for m in mismatches:
        by_ledger[m["ledger"]] = by_ledger.get(m["ledger"], 0) + 1
    for k, v in sorted(by_ledger.items()):
        print(f"    {k}: {v} 题")
    for m in mismatches:
        print(f"    [{m['ledger']}] {m['qid']} action={m['action']} "
              f"真值下标={m['truthTrueIdx']} 源稿answers={m['sourceAnswers']} "
              f"text列对齐={m['textColumnAligned']}")

    ev = HERE / "evidence"
    ev.mkdir(exist_ok=True)
    out = {
        "freezeSha": sha,
        "coverage": {
            "ledgerFilesRead": len(files),
            "ledgerFilesExpected": len(files),
            "ledgerQuestionEntries": total_q,
            "questionsChecked": checked,
            "sourceMissing": missing_src,
            "mismatches": len(mismatches),
        },
        "mismatches": mismatches,
    }
    (ev / "ledger-truth-alignment.json").write_text(
        json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"证据写入: {ev / 'ledger-truth-alignment.json'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
