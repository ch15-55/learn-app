# -*- coding: utf-8 -*-
"""核对任务卷的 h6 / r6 绑定关系：目录数、题数、是否被阶段二台账覆盖、资产收录情况。

只读，不改任何文件。输出为可复算数字。
"""
from __future__ import annotations

import collections
import glob
import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
sys.stdout.reconfigure(encoding="utf-8")

TASK_DIR = ROOT / "drafts" / "task-quizzes"


def load_ledger_units():
    """dir -> (batch, question ids)"""
    out = {}
    for f in sorted(BASE.glob("ledger/phase2-rewrite-*.json")):
        if ".part-" in f.name:
            continue
        g = f.stem.replace("phase2-rewrite-", "")
        d = json.loads(f.read_text("utf-8"))
        for u in d.get("units", []):
            out[u.get("dir")] = (g, [q.get("id") for q in u.get("questions", [])])
    return out


def load_shards_units():
    out = {}
    for f in sorted(BASE.glob("shards/phase2-rewrite-*.json")):
        g = os.path.basename(f).split(".part-")[0].replace("phase2-rewrite-", "")
        d = json.loads(f.read_text("utf-8"))
        units = d if isinstance(d, list) else d.get("units", [])
        for u in units:
            out.setdefault(u.get("dir"), set()).add(g)
    return out


def main() -> int:
    dirs = sorted(p for p in TASK_DIR.iterdir() if p.is_dir())
    prefix = collections.Counter()
    question_total = collections.Counter()
    no_questions = []
    for d in dirs:
        m = re.match(r"^(h6|r6)-", d.name)
        k = m.group(1) if m else "other"
        prefix[k] += 1
        qf = d / "questions.json"
        if not qf.exists():
            no_questions.append(d.name)
            continue
        data = json.loads(qf.read_text("utf-8"))
        qs = data.get("questions", []) if isinstance(data, dict) else data
        question_total[k] += len(qs)

    ledger = load_ledger_units()
    shards = load_shards_units()
    task_dirs = [d.name for d in dirs]
    in_ledger = [n for n in task_dirs if n in ledger]
    in_shards = [n for n in task_dirs if n in shards]
    missing_ledger = [n for n in task_dirs if n not in ledger]
    missing_shards = [n for n in task_dirs if n not in shards]

    print("=== 任务卷目录（drafts/task-quizzes）===")
    print("目录总数: %d" % len(dirs))
    for k, v in sorted(prefix.items()):
        print("  %-6s 卷数 %3d，题数 %4d" % (k, v, question_total[k]))
    print("缺 questions.json: %d" % len(no_questions))
    for n in no_questions:
        print("   ", n)

    print()
    print("=== 与阶段二台账/分片清单的覆盖 ===")
    print("已被已合并阶段二台账覆盖的卷: %d / %d" % (len(in_ledger), len(task_dirs)))
    print("已被阶段二分片清单(shards)覆盖的卷: %d / %d" % (len(in_shards), len(task_dirs)))
    if missing_ledger:
        print("未进入已合并台账的卷 %d 个:" % len(missing_ledger))
        for n in missing_ledger:
            print("   ", n)
    if missing_shards:
        print("未进入分片清单的卷 %d 个:" % len(missing_shards))
        for n in missing_shards:
            print("   ", n)

    # 卷内题数分布
    dist = collections.Counter()
    for d in dirs:
        qf = d / "questions.json"
        if not qf.exists():
            continue
        data = json.loads(qf.read_text("utf-8"))
        qs = data.get("questions", []) if isinstance(data, dict) else data
        dist[(re.match(r"^(h6|r6)-", d.name).group(1) if re.match(r"^(h6|r6)-", d.name) else "other", len(qs))] += 1
    print()
    print("=== 每卷题数分布（前缀, 题数）-> 卷数 ===")
    for k, v in sorted(dist.items()):
        print("  ", k, "->", v)
    return 0


if __name__ == "__main__":
    sys.exit(main())
