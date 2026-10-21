#!/usr/bin/env python3
"""批次 01 机器格式检查（与学术判断分开报告）。

只做可机器判定的形式检查，不判断学术正确性：
  1. 冻结现文哈希 == 阶段二台账 afterHash；
  2. 「保留」题 beforeHash == afterHash（哈希与基线一致）；
  3. 答案下标在选项范围内，且答案项数 == 台账 optionTruthAfter 标 true 的项数；
  4. 选项数为 4、选项互不重复；
  5. 解析【正确】段是否逐字包含**非答案**选项（泄答）；
  6. 单选题答案数 == 1，多选题答案数在 2..3；
  7. 答案位置分布（是否堆在固定位置）。

用法：python requirements/parallel-frozen-question-review/check_batch_01_machine.py
输出：requirements/parallel-frozen-question-review/evidence/batch-01-machine.json
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.stdout.reconfigure(encoding="utf-8")

SHA = "9c5c44d"
LEDGER = "requirements/medium-plus-2026-10-21/ledger/phase2-rewrite-19.json"
FENCE = "`" * 3


def git_show(path: str) -> str:
    r = subprocess.run(["git", "show", f"{SHA}:{path}"], cwd=ROOT,
                       capture_output=True, text=True, encoding="utf-8")
    if r.returncode != 0:
        raise FileNotFoundError(path)
    return r.stdout


def question_hash(q: dict) -> str:
    payload = json.dumps(q, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    import hashlib
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def batch_ids() -> list[str]:
    parts: dict[str, list[str]] = {}
    cur = None
    inside = False
    for raw in (HERE / "batch-01-freeze.md").read_text(encoding="utf-8").split("\n"):
        s = raw.strip()
        if s.startswith("### part-"):
            cur = s.split()[1].split("（")[0]
            parts[cur] = []
            inside = False
        elif s == FENCE:
            inside = not inside
        elif inside and s and cur:
            parts[cur].append(s)
    return [q for ids in parts.values() for q in ids]


def correct_section(expl: str) -> str:
    m = re.search(r"【正确】(.*?)(?=【|$)", expl or "", re.S)
    return m.group(1) if m else ""


def main() -> int:
    idx = json.loads((HERE / "freeze-index.json").read_text(encoding="utf-8"))
    byid = {e["qid"]: e for e in idx["entries"]}
    led = json.loads(git_show(LEDGER))
    ledq = {e["id"]: e for u in led["units"] for e in u["questions"]}
    ids = batch_ids()

    results = []
    counters = Counter()
    leaks = []
    for qid in ids:
        e = byid[qid]
        src = json.loads(git_show(e["sourcePath"]))["questions"]
        q = next(x for x in src if x["id"] == qid)
        options = q.get("options") or []
        answers = q.get("answers") or []
        expl = q.get("explanation") or ""
        flags = []

        frozen = question_hash(q)
        if e.get("phase2Action"):
            le = ledq.get(qid)
            if not le:
                flags.append("阶段二台账缺该题")
            else:
                if frozen != le["afterHash"]:
                    flags.append("冻结现文哈希 != 台账 afterHash")
                if le["action"] == "保留" and le.get("beforeHash") != le.get("afterHash"):
                    flags.append("「保留」题 beforeHash != afterHash")
                truth = le.get("optionTruthAfter") or []
                if truth:
                    t_true = sum(1 for t in truth if t.get("verdict") == "true")
                    if t_true != len(answers):
                        flags.append(f"台账判真 {t_true} 项 vs 答案 {len(answers)} 项")
                    texts = [t.get("text") for t in truth]
                    if texts != options:
                        flags.append("台账 optionTruthAfter 文本与现文选项不一致")
        else:
            counters["无阶段二台账条目（按源稿复核）"] += 1

        if len(options) != 4:
            flags.append(f"选项数 {len(options)} ≠ 4")
        if len(set(options)) != len(options):
            flags.append("选项有重复")
        if not answers:
            flags.append("无答案")
        for a in answers:
            if not (0 <= a < len(options)):
                flags.append(f"答案下标 {a} 越界")
        if len(answers) == 1:
            counters["单选"] += 1
        elif 2 <= len(answers) <= 3:
            counters["多选"] += 1
        else:
            flags.append(f"答案项数 {len(answers)} 异常")

        sec = correct_section(expl)
        for i, o in enumerate(options):
            if i in answers or not o:
                continue
            # 泄答候选判定（保守）：
            #  · 非答案选项文本出现在【正确】段；
            #  · 且不是答案选项文本的子串（避免 "1" 因出现在 "41" 里而误报）；
            #  · 且选项文本长度 ≥ 5（单字符数字项无法可靠判定，不报）。
            # 这只是**候选**：出现在【正确】段也可能是「说明某个错项为什么错」，需人工判定是否真的泄答。
            if len(o) < 5:
                continue
            if o in sec and not any(o in a for a in (options[j] for j in answers)):
                flags.append(f"泄答候选：非答案选项逐字出现在【正确】段：'{o[:24]}'")
                leaks.append({"qid": qid, "option": o, "index": i,
                              "snippet": sec[:120].replace("\n", " ")})
        if answers:
            quoted = any(options[i] and options[i] in sec for i in answers)
            if not quoted:
                counters["【正确】段未逐字引用答案选项（可能为转述，非缺陷）"] += 1

        results.append({
            "qid": qid,
            "unit": e["unit"],
            "sourcePath": e["sourcePath"],
            "frozenHash": frozen,
            "ledgerAfterHash": e.get("ledgerAfterHash"),
            "phase2Action": e.get("phase2Action"),
            "knownDefect": e.get("knownDefect"),
            "answers": answers,
            "optionCount": len(options),
            "flags": flags,
        })
        counters["题数"] += 1
        counters["有机器标记"] += 1 if flags else 0

    pos = Counter()
    pos_single = Counter()
    pos_rewrite = Counter()
    pos_keep = Counter()
    pos_rewrite_single = Counter()
    for r in results:
        for a in r["answers"]:
            pos[a] += 1
            if len(r["answers"]) == 1:
                pos_single[a] += 1
                if r.get("phase2Action") == "重写":
                    pos_rewrite_single[a] += 1
            if r.get("phase2Action") == "重写":
                pos_rewrite[a] += 1
            elif r.get("phase2Action") == "保留":
                pos_keep[a] += 1

    out = {
        "freezeSha": SHA,
        "ledger": LEDGER,
        "coverage": {
            "expected": len(ids),
            "read": len(results),
            "missing": len(ids) - len(results),
            "withMachineFlag": counters["有机器标记"],
            "clean": counters["题数"] - counters["有机器标记"],
            "singleChoice": counters["单选"],
            "multiChoice": counters["多选"],
            "noPhase2LedgerEntry": counters["无阶段二台账条目（按源稿复核）"],
        },
        "answerPositionDistribution": {str(k): v for k, v in sorted(pos.items())},
        "answerPositionSingleChoice": {str(k): v for k, v in sorted(pos_single.items())},
        "answerPositionRewritten": {str(k): v for k, v in sorted(pos_rewrite.items())},
        "answerPositionKept": {str(k): v for k, v in sorted(pos_keep.items())},
        "answerPositionRewrittenSingleChoice": {str(k): v for k, v in sorted(pos_rewrite_single.items())},
        "infoCounters": {k: v for k, v in counters.items() if k.startswith("【")},
        "questions": results,
        "leakCandidates": leaks,
    }
    ev = HERE / "evidence"
    ev.mkdir(exist_ok=True)
    (ev / "batch-01-machine.json").write_text(
        json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"题数: 读 {out['coverage']['read']} / 期望 {out['coverage']['expected']}")
    print(f"机器标记: {out['coverage']['withMachineFlag']} 题；干净 {out['coverage']['clean']} 题")
    print(f"答案位置分布(全部): {out['answerPositionDistribution']}")
    print(f"答案位置分布(仅单选): {out['answerPositionSingleChoice']}")
    print(f"答案位置分布(阶段二重写): {out['answerPositionRewritten']}")
    print(f"答案位置分布(阶段二保留): {out['answerPositionKept']}")
    print(f"答案位置分布(阶段二重写·仅单选): {out['answerPositionRewrittenSingleChoice']}")
    print(f"提示（非缺陷）: {out['infoCounters']}")
    for r in results:
        if r["flags"]:
            print(f"  [{r['qid']}] " + "；".join(r["flags"]))
    print(f"证据写入: {ev / 'batch-01-machine.json'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
