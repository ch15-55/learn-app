#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""校验轮转一致性：磁盘题目 == 备份原题按 k 轮转；review.md 答案索引 == questions.json。"""
import json, glob, os, re

ROOT = 'drafts/task-quizzes'
BK = f'{ROOT}/_backup_pre_rotate'
rotation = json.load(open(f'{ROOT}/_rotation_map.json', encoding='utf-8'))
QN = re.compile(r'\bq([1-5])\b')
ANS = re.compile(r'答案\s*\[([0-9,\s]*)\]')

errs = []
checked = 0
for f in sorted(glob.glob(f'{ROOT}/*/questions.json')):
    name = os.path.basename(os.path.dirname(f))
    new = json.load(open(f, encoding='utf-8'))
    old = json.load(open(os.path.join(BK, name, 'questions.json'), encoding='utf-8'))
    for qn, qo in zip(new['questions'], old['questions']):
        assert qn['id'] == qo['id']
        k = rotation[qn['id']]
        n = len(qo['options'])
        exp_opts = qo['options'][k:] + qo['options'][:k]
        exp_ans = sorted({(a - k) % n for a in qo['answers']})
        if qn['options'] != exp_opts:
            errs.append(f'{qn["id"]} 选项与轮转不符')
        if qn['answers'] != exp_ans:
            errs.append(f'{qn["id"]} 答案 {qn["answers"]} != 期望 {exp_ans}')
        # 语义不变量：被选中的选项「文本集合」必须与轮转前完全一致
        old_texts = sorted(qo['options'][i] for i in qo['answers'])
        new_texts = sorted(qn['options'][i] for i in qn['answers'])
        if old_texts != new_texts:
            errs.append(f'{qn["id"]} 答案文本被改变: {old_texts} -> {new_texts}')
        if sorted(qn['answers']) != qn['answers']:
            errs.append(f'{qn["id"]} 答案未排序')
        if len(qn['options']) != n or not qn['options']:
            errs.append(f'{qn["id"]} 选项数量异常')
        checked += 1
    # review.md 答案索引
    qmap = {q['id'][-2:]: q for q in new['questions']}
    txt = open(os.path.join(ROOT, name, 'review.md'), encoding='utf-8').read()
    for line in txt.split('\n'):
        for m in ANS.finditer(line):
            before = line[:m.start()]
            qs = QN.findall(before)
            if not qs:
                continue
            q = qmap.get('q' + qs[-1])
            if q is None:
                errs.append(f'{name} 无法定位题号: {line[:60]}')
                continue
            got = [int(x) for x in m.group(1).replace(' ', '').split(',') if x != '']
            if got != q['answers']:
                errs.append(f'{name} {q["id"]} review 答案 {got} != questions {q["answers"]}')

print('校验题目数:', checked)
print('错误数:', len(errs))
for e in errs[:40]:
    print('  ', e)
