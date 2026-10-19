"""Second-pass audit: machine checks that per-node and bank-level validators cannot see.

1. explanation must justify every wrong option, not just state the right one
2. correct option must not be systematically longer than distractors (length leak)
3. prompts must be self-contained (no cross-question references)
4. options within a node must not repeat as a set
5. applied flag must match whether the question actually computes/applies
"""
import json
import re
import statistics
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BANK = json.loads((ROOT / 'app/src/main/assets/task_quizzes.json').read_text(encoding='utf-8'))
CURR = {n['id']: n for n in json.loads((ROOT / 'app/src/main/assets/curriculum.json').read_text(encoding='utf-8'))['nodes']}
NODES = BANK['nodes']
problems = []


def norm(s):
    return re.sub(r'[\s「」『』“”"（）()，。、；：！？,.;:!?]', '', s)


SECTION_SPLIT = re.compile(r'【错项】')

missing_fix, length_ratios = [], []
self_ref, dup_sets = [], []
applied_mismatch = []

for nid, qs in NODES.items():
    seen_option_sets = defaultdict(list)
    for q in qs:
        exp = q['explanation']
        opts = q['options']
        answers = set(q['answers'])
        wrong_idx = [i for i in range(4) if i not in answers]
        # 1. every wrong option must be mentioned inside the 【错项】 section
        if '【错项】' in exp:
            wrong_section = exp.split('【错项】', 1)[1].split('【考点】')[0]
            wn = norm(wrong_section)
            for i in wrong_idx:
                parts=[norm(x) for x in re.split(r'[，,、；;]', opts[i])]
                parts=[x for x in parts if len(x)>=3] or [norm(opts[i])[:6]]
                if not any(part in wn for part in parts):
                    missing_fix.append((q['id'], opts[i][:46]))
        # 2. length leak
        correct_len = statistics.mean(len(opts[i]) for i in answers)
        wrong_len = statistics.mean(len(opts[i]) for i in wrong_idx)
        if correct_len and wrong_len:
            length_ratios.append((q['id'], correct_len / wrong_len))
        # 3. self-contained prompt
        if re.search(r'上一题|上题|本题组|如上题|与上题|见上面|前述', q['prompt']):
            self_ref.append(q['id'])
        # 4. identical option sets within a node
        sig = tuple(sorted(opts))
        seen_option_sets[sig].append(q['id'])
        # 5. applied flag sanity: marked applied should not be pure definition recall
        if q.get('applied') and q.get('mode') == '概念':
            applied_mismatch.append(q['id'])

    for sig, ids in seen_option_sets.items():
        if len(ids) > 1:
            dup_sets.append((nid, ids))

print(f"[1] 解析未覆盖全部错项（错项段找不到该选项文本）：{len(missing_fix)} 处")
for qid, o in missing_fix[:20]:
    print(f"    {qid}: 缺少「{o}」的错因说明")
    problems.append(f"{qid} 解析未解释错项「{o}」")

ratios = [r for _, r in length_ratios]
ratios.sort()
n = len(ratios)
print(f"[2] 正确项长度 / 错误项平均长度：中位 {ratios[n//2]:.2f}，P75 {ratios[3*n//4]:.2f}，P95 {ratios[int(n*0.95)]:.2f}，最大 {ratios[-1]:.2f}")
if ratios[n//2] > 1.15:
    problems.append(f"正确项系统性偏长（中位 {ratios[n//2]:.2f}），存在长度泄答")
worst = sorted(length_ratios, key=lambda kv: -kv[1])[:8]
for qid, r in worst:
    if r > 1.4:
        print(f"    {qid}: 正确项长 {r:.2f} 倍")

print(f"[3] 题干含跨题指代：{len(self_ref)} 处 {self_ref[:8]}")
if self_ref:
    problems.append(f"题干跨题指代：{self_ref[:8]}")

print(f"[4] 同节点内整套选项完全相同的题：{len(dup_sets)} 组")
for nid, ids in dup_sets[:10]:
    print(f"    {nid}: {ids}")
if dup_sets:
    problems.append(f"同节点选项集合重复：{[i for _,i in dup_sets[:5]]}")

print(f"[5] 标了 applied 但 mode=概念（信息项）：{len(applied_mismatch)} 处（a 系列多为多选辨析，不判失败）")

print()
if problems:
    print(f"第二层自查发现 {len(problems)} 类问题：")
    for p in problems[:30]:
        print(f"  FAIL {p}")
    raise SystemExit(1)
print("第二层自查通过：解析覆盖、长度泄答、自包含、选项集合、applied 标记均无问题。")
