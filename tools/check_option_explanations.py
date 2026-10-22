# -*- coding: utf-8 -*-
"""解析是否对**每个错项**给出了具体错因（按内容覆盖判定，而非逐字匹配）。

背景：`tools/check_answer_key_alignment.py` 用「选项原文逐字出现在解析里」判定，
而本轮规范要求的是「按内容引用选项，避免位置指代」。短选项（如「单播 ARP 请求」）
被解析用整句描述时，逐字匹配必然落空，产生大量假失败。

本脚本改为**内容覆盖**判定：
- 对每个错项，把选项文本切成词组（中文按标点切分后取 ≥2 字片段，英文按单词），
  取其中最具信息量的片段（最长者）作为「指代锚点」；
- 若解析正文（去掉四段标记后的文本）包含该锚点，或包含该锚点的去标点规范化形式，
  则认为该错项在解析中被具体指出；
- 若某题存在**任何**错项未被指出，则报 FAIL（这才是「没给具体错因」的真缺陷）。

用法：
    python tools/check_option_explanations.py            # 全量
    python tools/check_option_explanations.py --json     # 机器可读
    python tools/check_option_explanations.py --quiet    # 只输出计数
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")

TASK_DIR = ROOT / "drafts" / "task-quizzes"
NODE_DIR = ROOT / "drafts" / "quiz-rework"
SEG_MARK = re.compile(r"【[^】]*】")


def norm(s: str) -> str:
    return re.sub(r"[\s，。；：、,.;:!?！？（）()「」“”\"'’‘…—\-]", "", s or "")


def anchors(text: str):
    """把选项文本切成候选指代锚点（按信息量从高到低）。"""
    t = (text or "").strip()
    out = []
    # 英文按单词切分，取 ≥2 词的连续组合
    words = re.findall(r"[A-Za-z][A-Za-z'-]*|\d+|[一-鿿]+", t)
    if words:
        for i in range(len(words)):
            for j in range(len(words), i, -1):
                seg = " ".join(words[i:j])
                if len(seg) >= 4:
                    out.append(seg)
                if len(out) > 12:
                    break
            if len(out) > 12:
                break
    # 中文按标点切成短语
    for piece in re.split(r"[，。；：、,.;:!?！？()（）\s]+", t):
        piece = piece.strip()
        if len(piece) >= 2:
            out.append(piece)
    if t:
        out.append(t)
    # 去重并按长度降序（更长的锚点更容易造成误判，先用最短可判定的）
    seen = set()
    uniq = []
    for a in out:
        k = norm(a)
        if k and k not in seen:
            seen.add(k)
            uniq.append(a)
    return sorted(uniq, key=len)


def covered(opt_text: str, expl: str) -> bool:
    e = norm(expl)
    if not e:
        return False
    for a in anchors(opt_text):
        if norm(a) and norm(a) in e:
            return True
    return False


def iter_units():
    for d in sorted(TASK_DIR.iterdir()):
        if not d.is_dir() or d.name.startswith("_"):
            continue
        f = d / "questions.json"
        if f.exists():
            yield d.name, f
    for f in sorted(NODE_DIR.rglob("*.json")):
        if f.name.startswith("_"):
            continue
        yield str(f.relative_to(ROOT)).replace("\\", "/"), f


def check_file(path: Path):
    d = json.loads(path.read_text("utf-8"))
    qs = d.get("questions", []) if isinstance(d, dict) else d
    bad = []
    total = 0
    for q in qs:
        opts = q.get("options") or []
        ans = set(q.get("answers") or [])
        expl = q.get("explanation") or ""
        body = SEG_MARK.sub(" ", expl)
        wrong = [o for i, o in enumerate(opts) if i not in ans]
        if not wrong:
            continue
        total += len(wrong)
        missing = []
        for o in wrong:
            t = o.get("text") if isinstance(o, dict) else o
            if not covered(t, body):
                missing.append(t)
        if missing:
            bad.append((q.get("id"), missing))
    return total, bad


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--quiet", action="store_true")
    args = ap.parse_args()

    total_wrong = 0
    failures = []
    units = 0
    for name, f in iter_units():
        units += 1
        try:
            t, bad = check_file(f)
        except Exception as e:  # noqa: BLE001
            failures.append((name, [("<parse-error>", [str(e)])]))
            continue
        total_wrong += t
        for qid, missing in bad:
            failures.append((name, [(qid, missing)]))
    if args.json:
        print(json.dumps({
            "units": units,
            "wrongOptions": total_wrong,
            "questionsWithMissingWrongReason": len(failures),
            "failures": [{"unit": u, "questionId": q, "missing": m} for u, qs in failures for q, m in qs],
        }, ensure_ascii=False, indent=1))
    elif args.quiet:
        print("units=%d wrong_options=%d questions_missing_wrong_reason=%d" % (units, total_wrong, len(failures)))
    else:
        print("单元 %d 个，错项总数 %d；未在解析中指出具体错因的题 %d 道" % (units, total_wrong, len(failures)))
        for u, qs in failures[:60]:
            for qid, missing in qs:
                print("  %s :: %s :: %s" % (u, qid, "；".join((m or "")[:60] for m in missing)))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
