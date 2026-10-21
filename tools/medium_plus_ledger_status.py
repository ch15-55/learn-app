"""统计阶段一/二台账进度：每组已审源稿数与题目数，标出题目数不足的组。"""
import glob
import io
import json
import os
import sys

LEDGER = r"F:\学习app\requirements\medium-plus-2026-10-21\ledger"
BATCH = r"F:\学习app\requirements\medium-plus-2026-10-21\batches"

phase = sys.argv[1] if len(sys.argv) > 1 else "phase1"
prefix = "phase1-read" if phase == "phase1" else "phase2-rewrite"

expect = {}
for p in glob.glob(os.path.join(BATCH, f"{prefix}-*.json")):
    name = os.path.basename(p)[:-5]
    d = json.load(io.open(p, encoding="utf-8"))
    expect[name] = (d.get("unitCount", 0), d.get("questionCount", 0))

done = {}
for p in sorted(glob.glob(os.path.join(LEDGER, f"{prefix}-*.json"))):
    name = os.path.basename(p)[:-5]
    # 分片台账（<group>.part-K.json / <group>.gap-K.json）是中心合并前的中间态，
    # 必须排除，否则同一个组会被重复计数（曾把 555 份算成 575 份）。
    if ".part-" in name or ".gap-" in name:
        continue
    try:
        d = json.load(io.open(p, encoding="utf-8"))
    except Exception as exc:
        print(f"{name}: JSON 解析失败 {exc}")
        continue
    units = d.get("units", [])
    # Agent 正在增量写盘时，units 里可能暂时混入非对象项，跳过而不是让整个统计崩掉。
    units = [u for u in units if isinstance(u, dict)]
    nq = sum(len(u.get("questions", []) or []) for u in units)
    done[name] = (len(units), nq)

total_exp_u = sum(v[0] for v in expect.values())
total_exp_q = sum(v[1] for v in expect.values())
total_got_u = sum(v[0] for v in done.values())
total_got_q = sum(v[1] for v in done.values())

print(f"{'组号':<22}{'应审源稿':>10}{'已审':>8}{'应审题数':>10}{'已审':>8}  状态")
for name in sorted(expect):
    eu, eq = expect[name]
    gu, gq = done.get(name, (0, 0))
    state = "完成" if (gu >= eu and gq >= eq) else ("进行中" if gu else "未开始")
    print(f"{name:<22}{eu:>10}{gu:>8}{eq:>10}{gq:>8}  {state}")
print()
print(f"合计：源稿 {total_got_u}/{total_exp_u}，题目 {total_got_q}/{total_exp_q}")
print(f"已落盘台账组数：{len(done)}/{len(expect)}")
