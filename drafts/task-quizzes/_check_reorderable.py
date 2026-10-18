#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""检查不可重排的选项特征 + 长度比直方图。"""
import json, glob, re

FILES = sorted(glob.glob('drafts/task-quizzes/*/questions.json'))

def opt_len(s):
    return len(re.sub(r'\s', '', s))

flags = []
hist = {}
ratios = []
for f in FILES:
    data = json.load(open(f, encoding='utf-8'))
    qs = data if isinstance(data, list) else data.get('questions', data.get('items', []))
    for q in qs:
        opts = q['options']
        ans = q['answers']
        lens = [opt_len(o) for o in opts]
        # 不可重排特征
        for i, o in enumerate(opts):
            if re.search(r'以上|皆对|均对|都不对|无法确定|无从判断', o) and i == len(opts) - 1:
                flags.append((q['id'], '尾项总结式', o[:30]))
            if re.search(r'[①②③④⑤]', o):
                flags.append((q['id'], '内嵌序号', o[:30]))
            if re.match(r'^\s*[A-Da-d][\.、\)）]\s', o):
                flags.append((q['id'], '内嵌字母', o[:30]))
        if len(ans) == 1 and len(set(lens)) > 1:
            mx = max(lens)
            ai = ans[0]
            if lens[ai] == mx:
                second = sorted(lens)[-2]
                r = mx / second if second else 99
                ratios.append((r, q['id'], f))
                bucket = '<1.2' if r < 1.2 else '1.2-1.5' if r < 1.5 else '1.5-2' if r < 2 else '2-3' if r < 3 else '>3'
                hist[bucket] = hist.get(bucket, 0) + 1

print('=== 不可重排特征 ===')
for qid, why, snip in flags:
    print(f'  {qid:<30} {why}: {snip}')
print('共', len(flags))
print()
print('=== 答案为最长选项时的 长度/次长 比值分布（单选题） ===')
for k in ['<1.2', '1.2-1.5', '1.5-2', '2-3', '>3']:
    print(f'  {k:<8}: {hist.get(k,0)}')
print()
print('=== 比值 > 1.8 的题（人工优先处理） ===')
for r, qid, f in sorted(ratios, reverse=True):
    if r > 1.8:
        print(f'  {r:.2f}  {qid}')
