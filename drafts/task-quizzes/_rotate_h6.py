#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""h6 题稿答案位置均衡：左旋转选项（opts[k:]+opts[:k]），答案下标按 (a-k)%n 换算。
- 只旋转单选题；多选题答案集合本身已分散，不动。
- 解析全部按内容指代（无位置指代），只需同步 review.md 的「答案 [..]」。
- 写回前先备份到 _backup_pre_rotate_h6/。
"""
import json, os, re, glob, shutil, sys
from collections import Counter

BASE = os.path.dirname(os.path.abspath(__file__))
os.chdir(BASE)
DIRS = sorted(d for d in os.listdir('.') if os.path.isdir(d) and d.startswith('h6-'))

BACKUP = '_backup_pre_rotate_h6'
if os.path.isdir(BACKUP):
    shutil.rmtree(BACKUP)
for d in DIRS:
    shutil.copytree(d, os.path.join(BACKUP, d))
print('backup ->', BACKUP, '(%d dirs)' % len(DIRS))

rotation = {}   # (dir, qid) -> k
counts = Counter()

for d in DIRS:
    qf = os.path.join(d, 'questions.json')
    q = json.load(open(qf, encoding='utf-8'))
    for x in q['questions']:
        if len(x['answers']) != 1:
            continue                      # 多选题不参与位置均衡
        n = len(x['options'])
        a = x['answers'][0]
        best = None
        for k in range(n):
            new_ans = (a - k) % n
            delta = (counts[new_ans] + 1) ** 2 - counts[new_ans] ** 2
            key = (delta, min(k, n - k), k)
            if best is None or key < best[0]:
                best = (key, k, new_ans)
        _, k, new_ans = best
        if k:
            x['options'] = x['options'][k:] + x['options'][:k]
            x['answers'] = [new_ans]
            rotation[(d, x['id'])] = k
        counts[new_ans] += 1
    json.dump(q, open(qf, 'w', encoding='utf-8'), ensure_ascii=False, indent=2)
    open(qf, 'a', encoding='utf-8').write('\n')

print('旋转题数:', len(rotation), '/ 单选题')

# ---- review.md 的「答案 [..]」按同一 qid 的 k 换算 ----
fixed = 0
ANSPAT = re.compile(r'答案\s*\[([0-9,\s]+)\]')
for d in DIRS:
    rf = os.path.join(d, 'review.md')
    lines = open(rf, encoding='utf-8').read().splitlines()
    out = []
    cur_q = None
    for ln in lines:
        mq = re.search(r'\bq([1-5])\b', ln)
        if mq:
            cur_q = mq.group(1)
        def repl(m):
            global fixed
            idxs = [int(t) for t in m.group(1).replace(' ', '').split(',') if t != '']
            k = rotation.get((d, '%s-q%s' % (d, cur_q)), 0) if cur_q else 0
            new = sorted({(i - k) % 4 for i in idxs})
            if new != idxs:
                fixed += 1
            return '答案 [' + ','.join(map(str, new)) + ']'
        out.append(ANSPAT.sub(repl, ln))
    open(rf, 'w', encoding='utf-8').write('\n'.join(out) + '\n')

print('review.md 答案索引修正总数:', fixed)

# ---- 校验：选项=备份旋转 k；答案文本集合不变；review 与 questions 一致 ----
errs = 0
for d in DIRS:
    q = json.load(open(os.path.join(d, 'questions.json'), encoding='utf-8'))
    qb = json.load(open(os.path.join(BACKUP, d, 'questions.json'), encoding='utf-8'))
    for x, xb in zip(q['questions'], qb['questions']):
        k = rotation.get((d, x['id']), 0)
        n = len(x['options'])
        if x['options'] != xb['options'][k:] + xb['options'][:k]:
            print('ERR options', d, x['id']); errs += 1
        exp = sorted({(a - k) % n for a in xb['answers']})
        if sorted(x['answers']) != exp:
            print('ERR answers', d, x['id']); errs += 1
        if {x['options'][a] for a in x['answers']} != {xb['options'][a] for a in xb['answers']}:
            print('ERR 答案文本集合改变', d, x['id']); errs += 1
    rev = open(os.path.join(d, 'review.md'), encoding='utf-8').read()
    for x in q['questions']:
        want = '答案 [' + ','.join(map(str, x['answers'])) + ']'
        if want not in rev:
            print('ERR review 缺少', want, 'in', d, x['id']); errs += 1
print('校验错误数:', errs)
sys.exit(1 if errs else 0)
