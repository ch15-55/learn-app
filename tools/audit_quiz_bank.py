"""Audit the merged quiz bank beyond per-node checks: cross-node duplication,
sampling invariants (3 single + 2 multiple, difficulty mix), and applied evidence."""
import json
import random
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BANK = json.loads((ROOT / 'app/src/main/assets/task_quizzes.json').read_text(encoding='utf-8'))
CURR = json.loads((ROOT / 'app/src/main/assets/curriculum.json').read_text(encoding='utf-8'))
NODES = BANK['nodes']
SECTIONS = ["【正确】", "【错项】", "【考点】", "【复习定位】"]
POSITION_REF = ("选项A", "选项B", "选项C", "选项D", "选项一", "选项二", "选项三", "选项四")

problems = []


def note(msg):
    problems.append(msg)


# 1. structure / field sanity
for nid, qs in NODES.items():
    for q in qs:
        if q.get('difficulty') not in (1, 2, 3):
            note(f"{q['id']}: difficulty={q.get('difficulty')}")
        if len(q['options']) != 4 or len(set(q['options'])) != 4:
            note(f"{q['id']}: 选项非四个互异")
        if any(POSITION_REF in q['explanation'] for POSITION_REF in POSITION_REF):
            note(f"{q['id']}: 解析含位置指代")
        if not all(sec in q['explanation'] for sec in SECTIONS):
            note(f"{q['id']}: 解析缺段")
        if q.get('applied') is None and q['id'].endswith(('-a1', '-a2', '-a3', '-a4')):
            note(f"{q['id']}: 应用题缺 applied 标记")
        if q.get('applied') is True and not q['id'].endswith(('-a1', '-a2', '-a3', '-a4')):
            note(f"{q['id']}: 非应用题标了 applied")

# 2. cross-node duplication of identical prompts
seen = defaultdict(list)
for nid, qs in NODES.items():
    for q in qs:
        seen[q['prompt'].strip()].append(q['id'])
dupes = {p: ids for p, ids in seen.items() if len(ids) > 1}
print(f"[1] 题干完全重复：{len(dupes)} 组（涉及 {sum(len(v) for v in dupes.values())} 题）")
if dupes:
    note(f"题干完全重复 {len(dupes)} 组：{list(dupes.values())[:5]}")
for p, ids in list(dupes.items())[:5]:
    print(f"    {ids} <- {p[:60]}")

# 3. option text reuse across nodes (informational, not failure)
opt_pool = Counter()
for qs in NODES.values():
    for q in qs:
        for o in q['options']:
            opt_pool[o.strip()] += 1
shared = {o: c for o, c in opt_pool.items() if c > 2}
print(f"[2] 跨节点复用>2 次的选项文本：{len(shared)} 条（最高 {max(opt_pool.values())} 次）")

# 4. sampling invariants, mirroring QuizBank.questions(nodeId, seed)
# 全量中等以上题库：简单题已废止，题库只有中等(2)与较难(3)。
# 取题规则与 App 端一致：2 多选 + 2 较难单选 + 1 中等单选，按 id 去重后恰好 5 题。
def sample(qs, seed):
    graded = [q for q in qs if q.get('difficulty') is not None]
    if len(graded) < 5:
        return None
    r = random.Random(seed)
    multi = [q for q in graded if len(q['answers']) > 1]
    hard_single = [q for q in graded if len(q['answers']) == 1 and q['difficulty'] == 3]
    mid_single = [q for q in graded if len(q['answers']) == 1 and q['difficulty'] != 3]
    if len(multi) < 2 or len(hard_single) < 2 or not mid_single:
        return None
    picked = []
    seen = set()
    for q in r.sample(multi, 2) + r.sample(hard_single, 2) + r.sample(mid_single, 1):
        if q['id'] not in seen:
            seen.add(q['id'])
            picked.append(q)
    if len(picked) < 5:
        for q in r.sample(graded, len(graded)):
            if q['id'] not in seen:
                seen.add(q['id'])
                picked.append(q)
                if len(picked) == 5:
                    break
    return picked if len(picked) == 5 else None


bad = Counter()
dist_sample = Counter()
applied_in_sample = 0
trials = 0
for nid, qs in NODES.items():
    for seed in range(1, 61):
        picks = sample(qs, seed)
        if picks is None:
            bad['no-difficulty'] += 1
            continue
        trials += 1
        if len(picks) != 5:
            bad['not-5'] += 1
        if len({q['id'] for q in picks}) != 5:
            bad['duplicate-id'] += 1
        if sum(1 for q in picks if len(q['answers']) > 1) != 2:
            bad['multiple!=2'] += 1
        if sum(1 for q in picks if len(q['answers']) == 1) != 3:
            bad['single!=3'] += 1
        d = Counter(q['difficulty'] for q in picks)
        dist_sample[tuple(sorted(d.items()))] += 1
        if d.get(1, 0) > 0:
            bad['has-easy'] += 1
        if d.get(3, 0) < 2:
            bad['fewer-than-2-hard'] += 1
        if not any(q.get('applied') for q in picks):
            bad['no-applied-evidence'] += 1
        else:
            applied_in_sample += 1

print(f"[3] 抽题不变量（{trials} 次抽样，复刻 App 的 QuizBank.questions）")
for k, v in bad.items():
    note(f"抽题不变量 {k}: {v} 次")
print(f"    违规：{dict(bad) if bad else '无'}")
print(f"    含应用层证据的比例：{applied_in_sample}/{trials} = {applied_in_sample*100//max(trials,1)}%")
print(f"    难度组合分布（抽样）：{dict(sorted(dist_sample.items(), key=lambda kv: -kv[1])[:4])}")

# 5. per-node difficulty mix
mix = Counter()
for nid, qs in NODES.items():
    mix[tuple(sorted(Counter(q['difficulty'] for q in qs).items()))] += 1
print(f"[4] 每节点难度组合：{dict(mix)}")

# 6. explanation length distribution
lens = [len(q['explanation']) for qs in NODES.values() for q in qs]
lens.sort()
n = len(lens)
print(f"[5] 解析长度：最短 {lens[0]}，P25 {lens[n//4]}，中位 {lens[n//2]}，P75 {lens[3*n//4]}，最长 {lens[-1]}")
short = [q['id'] for qs in NODES.values() for q in qs if len(q['explanation']) < 120]
if short:
    note(f"解析过短(<120字)：{short[:10]} 共{len(short)}题")

# 7. curriculum coverage
cids = {n['id'] for n in CURR['nodes']}
if set(NODES) != cids:
    note(f"题库节点与知识点不一致：缺 {sorted(cids-set(NODES))}，多 {sorted(set(NODES)-cids)}")
print(f"[6] 知识点覆盖：{len(NODES)}/{len(cids)}，题目总数 {sum(len(v) for v in NODES.values())}")

print()
if problems:
    print(f"自查发现 {len(problems)} 个问题：")
    for p in problems[:40]:
        print(f"  FAIL {p}")
    raise SystemExit(1)
print("自查通过：结构、查重、抽题不变量、难度分布、覆盖度均无问题。")
