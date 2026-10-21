# -*- coding: utf-8 -*-
"""把「答案键 ↔ 解析【正确】段」候选清单按分片导出，供各组 Agent 逐条判定。

用法：
    python tools/make_answer_key_candidates.py            # 导出全量候选
    python tools/make_answer_key_candidates.py --print     # 只打印，不写文件
输出：requirements/medium-plus-2026-10-21/answer-key-candidates.json
"""
import json
import io
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, 'tools'))
sys.stdout.reconfigure(encoding='utf-8')

import check_answer_key_alignment as aka

OUT = os.path.join(ROOT, 'requirements', 'medium-plus-2026-10-21', 'answer-key-candidates.json')
BATCH_DIR = os.path.join(ROOT, 'requirements', 'medium-plus-2026-10-21', 'batches')


def collect():
    rows = []
    for rel, q, err in aka.iter_questions():
        if err or not isinstance(q, dict):
            continue
        e, w = aka.check_question(q)
        if not e:
            continue
        rows.append({
            'sourceFile': rel,
            'questionId': q.get('id'),
            'prompt': (q.get('prompt') or '')[:160],
            'answers': q.get('answers'),
            'options': q.get('options'),
            'flags': e,
        })
    return rows


def main():
    rows = collect()
    groups = {}
    for fn in sorted(os.listdir(BATCH_DIR)):
        if not fn.endswith('.json'):
            continue
        d = json.load(io.open(os.path.join(BATCH_DIR, fn), encoding='utf-8'))
        units = d.get('units') or []
        dirs = set()
        for u in units:
            dirn = u.get('dir') or ''
            if dirn:
                dirs.add(dirn)
        hit = [r for r in rows
               if any(('/' + dd + '/') in ('/' + r['sourceFile'] + '/') or r['sourceFile'].endswith(dd)
                      for dd in dirs)]
        if hit:
            groups[fn[:-5]] = hit

    out = {
        'note': ('本清单是**复核候选**，不是缺陷结论。「非答案选项的文本逐字出现在解析【正确】段」'
                 '既可能是真矛盾（答案键指错），也可能是正常文风（子串碰撞、中间量被顺带写出）。'
                 '必须逐条读题判定：若【正确】段确实在陈述一个非答案选项的内容，判为「答案键与解析自相矛盾」；'
                 '若只是顺带提到中间量或用了否定式，判为正常。'),
        'tool': 'tools/check_answer_key_alignment.py',
        'totalCandidates': len(rows),
        'candidates': rows,
        'byGroup': {g: [{'sourceFile': r['sourceFile'], 'questionId': r['questionId'],
                         'flags': r['flags']} for r in v] for g, v in sorted(groups.items())},
    }
    if '--print' in sys.argv:
        print(json.dumps(out, ensure_ascii=False, indent=1))
        return 0
    io.open(OUT, 'w', encoding='utf-8', newline='\n').write(
        json.dumps(out, ensure_ascii=False, indent=1) + '\n')
    print('候选 %d 条，已写出：%s' % (len(rows), os.path.relpath(OUT, ROOT).replace('\\', '/')))
    print('涉及分组：%d 个' % len(groups))
    for g, v in sorted(groups.items()):
        print('  %-20s %d 条' % (g, len(v)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
