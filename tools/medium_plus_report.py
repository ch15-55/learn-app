"""汇总全量审改台账：产出分层总清单与逐题统计，口径可对账。

用法：
  python tools/medium_plus_report.py phase1     # 阶段一（通读）统计
  python tools/medium_plus_report.py phase2     # 阶段二（改写）统计

只读台账与分片清单，不修改任何题目内容。
"""
import glob
import io
import json
import os
import sys
from collections import Counter

ROOT = r"F:\学习app"
LEDGER = os.path.join(ROOT, "requirements", "medium-plus-2026-10-21", "ledger")
BATCH = os.path.join(ROOT, "requirements", "medium-plus-2026-10-21", "batches")

STATUSES = ["学术通过", "中等以上估计通过", "范围待核实", "待重写", "接入阻塞"]
ACTIONS = ["重写", "保留", "微修"]


def load_batches(prefix):
    out = {}
    for p in glob.glob(os.path.join(BATCH, f"{prefix}-*.json")):
        name = os.path.basename(p)[:-5]
        d = json.load(io.open(p, encoding="utf-8"))
        out[name] = d
    return out


def load_ledgers(prefix):
    out = {}
    for p in sorted(glob.glob(os.path.join(LEDGER, f"{prefix}-*.json"))):
        name = os.path.basename(p)[:-5]
        try:
            out[name] = json.load(io.open(p, encoding="utf-8"))
        except Exception as exc:
            print(f"[警告] {name} 台账无法解析：{exc}")
    return out


def report_phase1():
    batches = load_batches("phase1-read")
    ledgers = load_ledgers("phase1-read")
    exp_units = sum(b["unitCount"] for b in batches.values())
    exp_q = sum(b["questionCount"] for b in batches.values())
    got_units = 0
    got_q = 0
    status = Counter()
    by_subject = {}
    incomplete = []
    for name, b in batches.items():
        led = ledgers.get(name)
        if not led:
            incomplete.append((name, b["unitCount"], b["questionCount"], 0, 0))
            continue
        units = led.get("units", [])
        nq = sum(len(u.get("questions", []) or []) for u in units)
        got_units += len(units)
        got_q += nq
        if len(units) < b["unitCount"] or nq < b["questionCount"]:
            incomplete.append((name, b["unitCount"], b["questionCount"], len(units), nq))
        for u in units:
            subj = u.get("nodeId", "?")
            bucket = by_subject.setdefault(subj, Counter())
            for q in u.get("questions", []) or []:
                st = q.get("status", "?")
                status[st] += 1
                bucket[st] += 1

    print("=" * 78)
    print("阶段一（通读审稿）统计")
    print("=" * 78)
    print(f"应审源稿 {exp_units} 份 / 应审题目 {exp_q} 道")
    print(f"已审源稿 {got_units} 份 / 已审题目 {got_q} 道"
          f"（{got_q * 100 // max(exp_q, 1)}%）")
    print(f"已落盘台账 {len(ledgers)}/{len(batches)} 组")
    print()
    print("状态分布（分母 = 已审题目数）：")
    for s in STATUSES:
        n = status.get(s, 0)
        pct = n * 100 // max(got_q, 1)
        print(f"  {s:<18}{n:>6}  ({pct}%)")
    other = {k: v for k, v in status.items() if k not in STATUSES}
    if other:
        print(f"  [非标准状态] {other}")
    print()
    print("可接入（学术通过 + 中等以上估计通过）："
          f"{status.get('学术通过', 0) + status.get('中等以上估计通过', 0)} / {got_q}")
    print("不计可接入（范围待核实 + 待重写 + 接入阻塞）："
          f"{status.get('范围待核实', 0) + status.get('待重写', 0) + status.get('接入阻塞', 0)} / {got_q}")
    print()
    if incomplete:
        print("未完成组（应审 vs 已审）：")
        for name, eu, eq, gu, gq in sorted(incomplete):
            print(f"  {name:<22} 源稿 {gu}/{eu}  题目 {gq}/{eq}")
    else:
        print("全部分组已完成。")
    return 0


def report_phase2():
    batches = load_batches("phase2-rewrite")
    ledgers = load_ledgers("phase2-rewrite")
    exp_units = sum(b["unitCount"] for b in batches.values())
    exp_q = sum(b["questionCount"] for b in batches.values())
    got_units = 0
    got_q = 0
    action = Counter()
    status = Counter()
    problem = Counter()
    incomplete = []
    for name, b in batches.items():
        led = ledgers.get(name)
        if not led:
            incomplete.append((name, b["unitCount"], b["questionCount"], 0, 0))
            continue
        units = led.get("units", [])
        nq = sum(len(u.get("questions", []) or []) for u in units)
        got_units += len(units)
        got_q += nq
        if len(units) < b["unitCount"] or nq < b["questionCount"]:
            incomplete.append((name, b["unitCount"], b["questionCount"], len(units), nq))
        for u in units:
            for q in u.get("questions", []) or []:
                action[q.get("action", "?")] += 1
                status[q.get("status", "?")] += 1
                problem[q.get("problemCategory", "?")] += 1

    print("=" * 78)
    print("阶段二（实质改写）统计")
    print("=" * 78)
    print(f"应改源稿 {exp_units} 份 / 应改题目 {exp_q} 道")
    print(f"已改源稿 {got_units} 份 / 已改题目 {got_q} 道"
          f"（{got_q * 100 // max(exp_q, 1)}%）")
    print(f"已落盘台账 {len(ledgers)}/{len(batches)} 组")
    print()
    print("改动类型：")
    for a in ACTIONS:
        n = action.get(a, 0)
        print(f"  {a:<8}{n:>6}  ({n * 100 // max(got_q, 1)}%)")
    for k, v in sorted(action.items(), key=lambda kv: -kv[1]):
        if k not in ACTIONS:
            print(f"  [非标准] {k}: {v}")
    print()
    print("改后状态分布：")
    for s in STATUSES:
        n = status.get(s, 0)
        print(f"  {s:<18}{n:>6}  ({n * 100 // max(got_q, 1)}%)")
    print()
    print("问题类别分布（改写原因）：")
    for k, v in sorted(problem.items(), key=lambda kv: -kv[1])[:15]:
        print(f"  {k:<24}{v:>6}")
    print()
    if incomplete:
        print("未完成组：")
        for name, eu, eq, gu, gq in sorted(incomplete):
            print(f"  {name:<22} 源稿 {gu}/{eu}  题目 {gq}/{eq}")
    else:
        print("全部分组已完成。")
    return 0


if __name__ == "__main__":
    phase = sys.argv[1] if len(sys.argv) > 1 else "phase1"
    if phase == "phase1":
        raise SystemExit(report_phase1())
    if phase == "phase2":
        raise SystemExit(report_phase2())
    print("用法：python tools/medium_plus_report.py [phase1|phase2]")
    raise SystemExit(2)
