#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""分析答案位置分布、最长选项暗示、自然排序选项情况。"""
import json, glob, os, re

FILES = sorted(glob.glob('drafts/task-quizzes/*/questions.json'))

def opt_len(s):
    return len(re.sub(r'\s', '', s))

def looks_ordered(opts):
    """判断选项是否天然有序（不可重排）。"""
    # 1. 纯数字/数值型且递增
    vals = []
    numeric = True
    for o in opts:
        t = o.strip().replace(',', '').replace('，', '')
        t = re.sub(r'[＋+\-−]?(\d+)(\.\d+)?$', '', t)
        try:
            vals.append(float(t))
        except Exception:
            numeric = False
            break
    if numeric and len(vals) >= 3:
        if all(vals[i] < vals[i+1] for i in range(len(vals)-1)):
            return True, '数值递增'
    # 2. 箭头序列
    for o in opts:
        if '→' in o:
            return True, '箭头序列'
    # 3. 首字为数字序号/罗马/甲乙丙
    for o in opts:
        if re.match(r'^\s*(第[一二三四五六]|[甲乙丙丁戊]|[ⅠⅡⅢⅣⅤ]|\d+[\.、)）])\s', o):
            return True, '序号前缀'
    # 4. 时间/年代顺序
    years = [o for o in opts if re.search(r'(19|20)\d{2}', o)]
    if len(years) >= 2:
        ys = []
        ok = True
        for o in opts:
            m = re.findall(r'(19|20)\d{2}', o)
            ys.append(int(m[0]) if m else None)
        if all(x is not None for x in ys) and all(ys[i] < ys[i+1] for i in range(len(ys)-1)):
            return True, '年代递增'
    return False, ''

def dist_of(ans, n):
    d = []
    for a in ans:
        d.append(a)
    return d

pos = {}
total_ans = 0
longest_is_answer = 0
ratio_over_3 = []
nat_ordered = []
nat_by_type = {}
for f in FILES:
    data = json.load(open(f, encoding='utf-8'))
    qs = data if isinstance(data, list) else data.get('questions', data.get('items', []))
    for q in qs:
        opts = q['options']
        ans = q['answers']
        n = len(opts)
        for a in ans:
            pos[a] = pos.get(a, 0) + 1
            total_ans += 1
        lens = [opt_len(o) for o in opts]
        order, why = looks_ordered(opts)
        if order:
            nat_ordered.append((f, q['id'], why))
            nat_by_type[why] = nat_by_type.get(why, 0) + 1
            continue
        mx = max(lens)
        idxs = [i for i, l in enumerate(lens) if l == mx]
        if all(i in ans for i in idxs) and len(idxs) == 1:
            longest_is_answer += 1
            second = sorted(lens)[-2]
            if second > 0 and mx / second > 3.0:
                ratio_over_3.append((f, q['id'], round(mx/second, 2), lens))

print('文件数:', len(FILES))
print('答案项总数:', total_ans)
print('答案位置分布:', dict(sorted(pos.items())))
print('最长选项即答案(唯一)题数:', longest_is_answer)
print('自然排序题数:', len(nat_ordered), nat_by_type)
print()
print('=== 长度比 >3 且最长即答案（需人工改写） ===')
for f, qid, r, lens in sorted(ratio_over_3, key=lambda x: -x[2]):
    print(f'{r:>5}  {qid:<28} {lens}')
