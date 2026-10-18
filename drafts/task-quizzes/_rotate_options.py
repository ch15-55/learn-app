#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""P1-a：轮转选项使答案位置分布均匀化。
- 只对「非自然排序」的题做轮转（保留作者原有相对次序，仅整体移位）。
- 同步更新 questions.json 的 answers 与 review.md 表格中的「答案 [..]」。
- 输出轮转映射供复核。
"""
import json, glob, os, re
from collections import Counter

ROOT = 'drafts/task-quizzes'
SKIP = {'箭头序列'}  # 已在分析中确认为自然排序的题

def looks_arrow(opts):
    return any('→' in o for o in opts)

def load(f):
    return json.load(open(f, encoding='utf-8'))

def save(f, d):
    with open(f, 'w', encoding='utf-8') as fh:
        json.dump(d, fh, ensure_ascii=False, indent=2)
        fh.write('\n')

# ---------- 收集全部题目 ----------
entries = []  # (dirpath, q)
for f in sorted(glob.glob(f'{ROOT}/*/questions.json')):
    d = load(f)
    for q in d['questions']:
        entries.append((os.path.dirname(f), q))

print('题目总数:', len(entries))

# ---------- 贪心均衡 ----------
counts = Counter()
rotation = {}   # qid -> k
for dirp, q in entries:
    opts = q['options']
    ans = list(q['answers'])
    n = len(opts)
    if looks_arrow(opts):
        rotation[q['id']] = 0
        for a in ans:
            counts[a] += 1
        continue
    best = None
    for k in range(n):
        new_ans = sorted({(a - k) % n for a in ans})
        # counts 只反映「已处理题目」的答案，本轮的增量就是把 new_ans 加进去
        delta = 0
        for p, c in Counter(new_ans).items():
            delta += (counts[p] + c) ** 2 - counts[p] ** 2
        key = (delta, min(k, n - k), k)
        if best is None or key < best[0]:
            best = (key, k, new_ans)
    _, k, new_ans = best
    rotation[q['id']] = k
    for a in new_ans:
        counts[a] += 1

print('轮转后答案位置分布:', dict(sorted(counts.items())))
print('非零轮转题数:', sum(1 for v in rotation.values() if v))

# ---------- 写回 questions.json ----------
for f in sorted(glob.glob(f'{ROOT}/*/questions.json')):
    d = load(f)
    changed = False
    for q in d['questions']:
        k = rotation[q['id']]
        if k:
            opts = q['options']
            q['options'] = opts[k:] + opts[:k]
            q['answers'] = sorted({(a - k) % len(opts) for a in q['answers']})
            changed = True
    if changed:
        save(f, d)
        print('  已写回', f)

# ---------- 更新 review.md 的「答案 [..]」 ----------
qn_re = re.compile(r'\bq([1-5])\b')
ans_re = re.compile(r'答案\s*\[([0-9,\s]*)\]')
total_fix = 0
for f in sorted(glob.glob(f'{ROOT}/*/review.md')):
    d = load(os.path.join(os.path.dirname(f), 'questions.json'))
    qmap = {q['id'][-2:]: q for q in d['questions']}   # '-qN' -> q
    lines = open(f, encoding='utf-8').read().split('\n')
    out = []
    fixed = 0
    for line in lines:
        def repl(m):
            global fixed
            before = line[:m.start()]
            qs = qn_re.findall(before)
            if not qs:
                return m.group(0)
            qn = qs[-1]
            q = qmap.get(f'q{qn}')
            if q is None:
                return m.group(0)
            old = [int(x) for x in m.group(1).replace(' ', '').split(',') if x != '']
            k = rotation[q['id']]
            new = sorted({(a - k) % len(q['options']) for a in old})
            fixed += 1
            return '答案 [' + ','.join(str(x) for x in new) + ']'
        out.append(ans_re.sub(repl, line))
    if fixed:
        open(f, 'w', encoding='utf-8').write('\n'.join(out))
        total_fix += fixed
        print(f'  {os.path.basename(os.path.dirname(f))}: 修正 {fixed} 处')
print('review.md 答案索引修正总数:', total_fix)

json.dump(rotation, open(f'{ROOT}/_rotation_map.json', 'w', encoding='utf-8'),
          ensure_ascii=False, indent=1)
print('轮转映射已存 _rotation_map.json')
