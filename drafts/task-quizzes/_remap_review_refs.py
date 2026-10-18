#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按轮转映射，把 review.md 里的「选项N / 干扰项N」位置指代改写为新序号。"""
import json, glob, os, re

ROOT = 'drafts/task-quizzes'
rotation = json.load(open(f'{ROOT}/_rotation_map.json', encoding='utf-8'))
QN = re.compile(r'\bq([1-5])\b')
REF = re.compile(r'(选项|干扰项)(\s*)(\d)((?:\s*[/与、,，和]\s*\d)*)')
TAILDIGIT = re.compile(r'(\s*[/与、,，和]\s*)(\d)')

def load(f):
    return json.load(open(f, encoding='utf-8'))

total = 0
for f in sorted(glob.glob(f'{ROOT}/*/review.md')):
    d = load(os.path.join(os.path.dirname(f), 'questions.json'))
    qmap = {q['id'][-2:]: q for q in d['questions']}
    lines = open(f, encoding='utf-8').read().split('\n')
    out = []
    fixed = [0]

    def make_repl(line, qmap, fixed):
        def repl(m):
            before = line[:m.start()]
            qs = QN.findall(before)
            if not qs:
                return m.group(0)
            q = qmap.get('q' + qs[-1])
            if q is None:
                return m.group(0)
            k = rotation[q['id']]
            n = len(q['options'])
            head = str((int(m.group(3)) - k) % n)
            tail = TAILDIGIT.sub(
                lambda t: t.group(1) + str((int(t.group(2)) - k) % n), m.group(4))
            fixed[0] += 1
            return m.group(1) + m.group(2) + head + tail
        return repl

    for line in lines:
        out.append(REF.sub(make_repl(line, qmap, fixed), line))
    if fixed[0]:
        open(f, 'w', encoding='utf-8').write('\n'.join(out))
        total += fixed[0]
        print(f'  {os.path.basename(os.path.dirname(f))}: {fixed[0]} 处')
print('选项位置指代改写总数:', total)
