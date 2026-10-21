# -*- coding: utf-8 -*-
"""独立复验：已交付阶段二台账里「保留」题的源稿是否真的一字未改。

这**不复用** `tools/check_phase2_ledger.py` 的判定，而是从零重算：
- 口径与台账一致：sha256(json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":")))
- 「保留」= 台账 action 为「保留」：其 beforeHash 必须 == afterHash == 磁盘现文摘要；
- 非保留题：afterHash 必须等于磁盘现文摘要。

只读工具：不改任何文件。
用法：python tools/verify_phase2_keep_hashes.py
"""
import hashlib
import io
import json
import os
import sys

BASE = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                    'requirements', 'medium-plus-2026-10-21', 'ledger')
sys.stdout.reconfigure(encoding='utf-8')


def h(obj):
    return hashlib.sha256(json.dumps(obj, ensure_ascii=False, sort_keys=True,
                                     separators=(',', ':')).encode('utf-8')).hexdigest()


def load_questions(rel):
    """台账里任务卷的 dir 只是文件夹名，知识点稿的 dir 是带路径的 json 文件，两种都要能定位。"""
    cands = [rel]
    if not rel.startswith('drafts/'):
        cands.append(os.path.join('drafts', 'task-quizzes', rel))
        cands.append(os.path.join('drafts', 'quiz-rework', rel))
    for c in cands:
        p = c if (c.endswith('.json') and os.path.exists(c)) else os.path.join(c, 'questions.json')
        if os.path.exists(p):
            d = json.load(io.open(p, encoding='utf-8'))
            return {q.get('id'): q for q in d.get('questions', [])}
    return None


def main():
    keep = keep_ok = 0
    keep_bad = []
    other = other_ok = 0
    other_bad = []
    files = [f for f in sorted(os.listdir(BASE))
             if f.startswith('phase2-rewrite-') and f.endswith('.json')]
    for fn in files:
        led = json.load(io.open(os.path.join(BASE, fn), encoding='utf-8'))
        for u in led.get('units', []):
            qs = load_questions(u.get('dir', ''))
            if qs is None:
                continue
            for q in u.get('questions', []):
                qid = q.get('id')
                cur = qs.get(qid)
                if cur is None:
                    continue
                disk = h(cur)
                if q.get('action') == '保留':
                    keep += 1
                    if q.get('beforeHash') == q.get('afterHash') == disk:
                        keep_ok += 1
                    else:
                        keep_bad.append((fn, qid, q.get('beforeHash'), q.get('afterHash'), disk))
                else:
                    other += 1
                    if q.get('afterHash') == disk:
                        other_ok += 1
                    else:
                        other_bad.append((fn, qid, q.get('afterHash'), disk))

    print('已交付批次文件：%d 个' % len(files))
    print()
    print('=== 保留题（必须一字未改）===')
    print('  数量 %d，完全一致 %d，例外 %d' % (keep, keep_ok, len(keep_bad)))
    for b in keep_bad[:10]:
        print('   ', b)
    print()
    print('=== 非保留题（afterHash 必须等于磁盘现文）===')
    print('  数量 %d，相符 %d，不符 %d' % (other, other_ok, len(other_bad)))
    for b in other_bad[:10]:
        print('   ', b)
    return 0 if not keep_bad and not other_bad else 1


if __name__ == '__main__':
    sys.exit(main())
