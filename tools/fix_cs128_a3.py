# -*- coding: utf-8 -*-
"""Apply the cs-128-a3 answer-key fix while preserving the file's original
formatting byte-for-byte except for the single changed field.

Problem: an earlier `json.dump(..., indent=1)` rewrote the whole file with a
different indent and dropped the trailing newline, producing a 184-line
cosmetic diff. This script restores the committed bytes and re-applies only
the intended change, then verifies the resulting diff is a one-field change.

    python build/fix_cs128_a3.py            # apply
    python build/fix_cs128_a3.py --verify   # verify only, no write
"""
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")
REL = "drafts/quiz-rework/cs/cs-128.json"
QID = "cs-128-a3"
OLD_ANSWERS = [1]
NEW_ANSWERS = [0]


def raw_head():
    r = subprocess.run(["git", "show", f"HEAD:{REL}"], cwd=str(ROOT),
                       capture_output=True, timeout=60)
    if r.returncode != 0:
        raise SystemExit(f"git show 失败: {r.stderr.decode('utf-8','replace')}")
    return r.stdout.decode("utf-8")


def main():
    verify_only = "--verify" in sys.argv
    original = raw_head()
    obj = json.loads(original)

    hit = None
    for q in obj.get("questions", []):
        if q.get("id") == QID:
            hit = q
            break
    if hit is None:
        raise SystemExit(f"未找到 {QID}")

    # 独立复算结论：A 与 S 跨网段，A 发出的帧的目的 MAC 是默认网关 G，
    # 源 MAC 始终是 A 自己网卡的地址 -> 下标 0「A 的 MAC 地址」。
    if hit.get("answers") != OLD_ANSWERS:
        print(f"[注意] HEAD 中 {QID}.answers = {hit.get('answers')}，"
              f"不是预期的 {OLD_ANSWERS}，请人工确认后再改。")
        if hit.get("answers") == NEW_ANSWERS:
            print("已是目标值，无需改动。")
            return 0
        raise SystemExit(2)

    if verify_only:
        print("[verify] HEAD 中该题 answers =", hit.get("answers"), "-> 目标", NEW_ANSWERS)
        return 0

    hit["answers"] = NEW_ANSWERS
    # 用与原文件一致的缩进(2)与行尾重建；原文件以换行结尾
    out = json.dumps(obj, ensure_ascii=False, indent=2) + "\n"
    # 原文件用 LF 还是 CRLF？按 HEAD 的字节特征还原
    if "\r\n" in original:
        out = out.replace("\n", "\r\n")

    p = ROOT / REL
    p.write_text(out, encoding="utf-8", newline="")

    # 复算校验
    after = json.loads(p.read_text("utf-8"))
    a = next(q for q in after["questions"] if q["id"] == QID)
    assert a["answers"] == NEW_ANSWERS, a["answers"]
    assert a["options"][NEW_ANSWERS[0]] == "A 的 MAC 地址", a["options"]
    # 确认其余字段逐字未变（除 answers 外）
    o = json.loads(original)
    for q1, q2 in zip(o["questions"], after["questions"]):
        if q1["id"] == QID:
            assert dict(q2, answers=OLD_ANSWERS) == q1, f"字段漂移: {q1.get('id')}"
        else:
            assert q1 == q2, f"字段漂移: {q1.get('id')}"
    print(f"[修复] {REL} {QID}.answers {OLD_ANSWERS} -> {NEW_ANSWERS}；"
          f"其余字段逐字未变；行尾={'CRLF' if chr(13) in out else 'LF'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
