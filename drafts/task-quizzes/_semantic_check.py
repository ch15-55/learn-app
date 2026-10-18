#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""语义自检：
1. 解析中不得把「正确选项」判为错误（「X」这一项错/不对/不成立 且 X 是正确选项的前缀）。
2. 解析中形如「……」这一项/两项/N项 的引用，必须能在该题选项里找到对应（前缀或子串匹配）。
3. 答案索引必须在选项范围内；选项无重复。
"""
import json, glob, os, re

ROOT = 'drafts/task-quizzes'
BADJUDGE = re.compile(r'「([^」]{4,60})」\s*(?:这\s*[一两二三四五\d]?\s*项)?\s*(?:错|不对|不成立|不确切|错误)')
REF = re.compile(r'「([^」]{4,60})」\s*这\s*[一两二三四五\d]?\s*项')
MULTI = re.compile(r'「([^」]{4,60})」「([^」]{4,60})」\s*[一两二三四五\d]?\s*项')

def norm(s):
    return re.sub(r'[\s…]', '', s)

problems = []
checked = 0
for f in sorted(glob.glob(f'{ROOT}/*/questions.json')):
    d = json.load(open(f, encoding='utf-8'))
    for q in d['questions']:
        checked += 1
        opts = q['options']
        ans = q['answers']
        # 3. 基本合法性
        if not opts or any(not o.strip() for o in opts):
            problems.append(f'{q["id"]}: 存在空选项')
        if len(set(opts)) != len(opts):
            problems.append(f'{q["id"]}: 选项有重复')
        for a in ans:
            if not (0 <= a < len(opts)):
                problems.append(f'{q["id"]}: 答案索引越界 {a}')
        # 1. 不得把正确选项判错
        for m in BADJUDGE.finditer(q['explanation']):
            frag = norm(m.group(1))
            for a in ans:
                oa = norm(opts[a])
                if oa.startswith(frag) or frag in oa:
                    problems.append(f'{q["id"]}: 把正确选项判为错误 -> 「{m.group(1)[:30]}」')
        # 2. 引用必须能对应到选项
        for m in list(REF.finditer(q['explanation'])) + list(MULTI.finditer(q['explanation'])):
            for g in m.groups():
                if not g:
                    continue
                frag = norm(g)
                if len(frag) < 4:
                    continue
                if not any(norm(o).startswith(frag) or frag in norm(o) for o in opts):
                    problems.append(f'{q["id"]}: 引用无法对应任何选项 -> 「{g[:30]}」')

print('检查题目数:', checked)
print('问题数:', len(problems))
for p in problems:
    print('  ', p)
