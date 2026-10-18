#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""P2：把 15 分钟任务的小测预计用时从 4.4–4.5 分钟压缩到 3.0 分钟（占任务 20%）。
按比例缩放逐题用时（保留相对权重，四舍五入到 0.05，末题抹平总和），
同步 manifest 与 review.md 表头；题目内容、选项、答案一律不动。
"""
import json, os, re

TARGET = 3.0
DIRS = ['r6-2026-10-20-cpp-067', 'r6-2026-10-20-english-134', 'r6-2026-10-21-cpp-067',
        'r6-2026-10-21-english-134', 'r6-2026-10-22-english-134', 'r6-2026-10-23-english-129']

for d in DIRS:
    mf = os.path.join(d, 'manifest.json')
    man = json.load(open(mf, encoding='utf-8'))
    old = [q['estimatedMinutes'] for q in man['questions']]
    old_total = man['totalEstimatedMinutes']
    scale = TARGET / old_total
    new = [round(v * scale * 20) / 20 for v in old]          # 四舍五入到 0.05
    new[-1] = round(new[-1] + (TARGET - sum(new)), 2)        # 末题抹平，保证总和精确
    assert abs(sum(new) - TARGET) < 1e-9, (d, sum(new))
    for q, v in zip(man['questions'], new):
        q['estimatedMinutes'] = v
    man['totalEstimatedMinutes'] = TARGET
    man['revision'] = man.get('revision', 1) + 1
    note = ('本次仅压缩小测预计用时（15 分钟任务由 %s 分钟压到 %s 分钟，逐题等比例缩放），'
            '题目内容、选项与答案均未改动。' % (old_total, TARGET))
    man['revisionNote'] = (man.get('revisionNote', '') + ' ' + note).strip()
    json.dump(man, open(mf, 'w', encoding='utf-8'), ensure_ascii=False, indent=2)
    open(mf, 'a', encoding='utf-8').write('\n')

    # review.md 表头
    rf = os.path.join(d, 'review.md')
    txt = open(rf, encoding='utf-8').read()
    expr = ' + '.join(('%g' % v) for v in new)
    pct = round(TARGET / man['scope']['taskMinutes'] * 100)
    pat = re.compile(r'\*\*5题总预计用时\*\*：[^*]*')
    txt2 = pat.sub('**5题总预计用时**：%g 分钟（%s），计入任务时间，约占任务时长 %d%%' % (TARGET, expr, pct), txt, count=1)
    assert txt2 != txt, d
    open(rf, 'w', encoding='utf-8').write(txt2)
    print('%-26s %s -> 3.0  %s' % (d, old_total, new))
