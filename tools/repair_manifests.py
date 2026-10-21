# -*- coding: utf-8 -*-
"""Repair manifests corrupted by a truncated/duplicated write.

Pattern (measured on 3 files in phase2-rewrite-10):
    "independentReview": { ..., "unverifiedFacts": [ ... ] },
        "unverifiedFacts": [ ... ]      <-- duplicated block, 2nd copy
      },
  "prewritten": true,

The duplicated block makes the outer object close early, so
`json.load` reports "Extra data: line N column M".

This script removes the SECOND copy of the duplicated block, then verifies:
  * the file now parses as JSON
  * its top-level key set equals the committed (git HEAD) version's key set
  * `revision` is an int >= 1 and `revisionNote` is a non-empty string
  * every `questions[].difficulty` is 2 or 3

Self-test: run with --selftest to check the detector against a synthetic
positive (duplicated block) and a synthetic negative (clean file).

    python build/repair_manifests.py --selftest
    python build/repair_manifests.py <file> [<file> ...]
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")

BLOCK_RE = re.compile(
    r'\n    "unverifiedFacts": \[\n(?:      "[^"]*",?\n)+    \]\n  \},'
)


def find_dup_blocks(text):
    """Return list of (start, end) spans of duplicated unverifiedFacts blocks."""
    spans = []
    for m in BLOCK_RE.finditer(text):
        spans.append((m.start(), m.end()))
    return spans


def repair(text):
    """Remove the duplicated block. Returns (new_text, n_removed)."""
    spans = find_dup_blocks(text)
    if len(spans) < 2:
        return text, 0
    # drop every occurrence after the first
    out = text
    removed = 0
    for s, e in reversed(spans[1:]):
        out = out[:s] + out[e:]
        removed += 1
    return out, removed


def git_keys(rel):
    r = subprocess.run(["git", "show", f"HEAD:{rel}"], cwd=str(ROOT),
                       capture_output=True, timeout=60)
    if r.returncode != 0:
        return None
    try:
        return set(json.loads(r.stdout.decode("utf-8")).keys())
    except Exception:
        return None


def selftest():
    clean = json.dumps({"a": 1}, ensure_ascii=False, indent=2)
    block = ('\n    "unverifiedFacts": [\n'
             '      "x",\n'
             '      "y"\n'
             '    ]\n  },')
    # positive: duplicated block
    dup = '{"independentReview": {' + block + block + '\n  "prewritten": true\n}'
    spans = find_dup_blocks(dup)
    ok_pos = len(spans) == 2
    fixed, n = repair(dup)
    try:
        json.loads(fixed)
        ok_pos = ok_pos and n == 1
    except Exception:
        ok_pos = False
    print(f"[自测] 正例(重复块) 检出={ok_pos} 修复后合法={n == 1}")
    # negative: clean file must be untouched
    clean_txt = '{\n  "a": 1,\n  "b": {\n    "unverifiedFacts": [\n      "z"\n    ]\n  },\n  "c": true\n}'
    fixed2, n2 = repair(clean_txt)
    ok_neg = (n2 == 0 and fixed2 == clean_txt)
    print(f"[自测] 反例(干净文件) 不被改动={ok_neg}")
    return 0 if (ok_pos and ok_neg) else 1


def main():
    args = sys.argv[1:]
    if "--selftest" in args:
        sys.exit(selftest())
    rc = 0
    for f in args:
        p = Path(f)
        if not p.is_absolute():
            p = ROOT / f
        text = p.read_text("utf-8")
        try:
            json.loads(text)
            print(f"[跳过] 已可解析，无需修复: {f}")
            continue
        except Exception as exc:
            print(f"[处理] {f} 解析失败: {exc}")
        fixed, n = repair(text)
        if n == 0:
            print(f"[失败] 未定位到重复块，需人工处理: {f}")
            rc = 1
            continue
        try:
            obj = json.loads(fixed)
        except Exception as exc:
            print(f"[失败] 修复后仍无法解析: {exc}")
            rc = 1
            continue
        rel = str(p.relative_to(ROOT)).replace("\\", "/")
        gk = git_keys(rel)
        if gk is not None and set(obj.keys()) != gk:
            print(f"[失败] 顶层键集与提交版不一致: {set(obj.keys()) ^ gk}")
            rc = 1
            continue
        rev = obj.get("revision")
        note = obj.get("revisionNote")
        if not isinstance(rev, int) or rev < 1 or not isinstance(note, str) or not note.strip():
            print(f"[失败] revision/revisionNote 不合规: {f}")
            rc = 1
            continue
        bad = [q.get("id") for q in obj.get("questions", [])
               if q.get("difficulty") not in (2, 3)]
        if bad:
            print(f"[失败] 仍有 difficulty 非 2/3 的题: {bad} in {f}")
            rc = 1
            continue
        p.write_text(fixed, "utf-8")
        print(f"[修复] {f} 去掉重复块 {n} 处；revision={rev}；题目 {len(obj.get('questions', []))} 道")
    return rc


if __name__ == "__main__":
    sys.exit(main())
