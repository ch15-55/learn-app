# -*- coding: utf-8 -*-
"""按批次校验 h6 题稿三件套。用法：python _h6_check.py batch-01 [batch-02 ...]"""
import json, os, re, sys, hashlib

BASE = os.path.dirname(os.path.abspath(__file__))
BRIEF = os.path.join(BASE, '..', '_authoring-briefs-h6')
FIELDS = {'id', 'prompt', 'options', 'answers', 'explanation', 'materials'}
MAN_Q = {'id', 'type', 'mode', 'currentGoals', 'fusedOldKnowledge', 'oldKnowledgeEvidence',
         'fusionReason', 'difficulty', 'estimatedMinutes'}
POS_REF = re.compile(r'选项\s*[0-3一二三四]|第\s*[0-3一二三四]\s*(?:个)?选项')
CROSS = re.compile(r'上一题|上题|前一题|本题第\s*[0-9一二三四]\s*题')
FORBID = re.compile(r'以上(?:皆是|皆非|都对|都不对|均对)')


def check_task(t, errs):
    sd = t['safeDir']
    d = os.path.join(BASE, sd)
    tag = sd

    def e(msg):
        errs.append('%s: %s' % (tag, msg))

    if not os.path.isdir(d):
        e('缺少目录'); return None, None

    qp, mp, rp = (os.path.join(d, f) for f in ('questions.json', 'manifest.json', 'review.md'))
    for p in (qp, mp, rp):
        if not os.path.exists(p):
            e('缺少 %s' % os.path.basename(p))
    if not (os.path.exists(qp) and os.path.exists(mp) and os.path.exists(rp)):
        return None, None

    try:
        q = json.load(open(qp, encoding='utf-8'))
    except Exception as ex:
        e('questions.json 解析失败 %s' % ex); return None, None
    try:
        m = json.load(open(mp, encoding='utf-8'))
    except Exception as ex:
        e('manifest.json 解析失败 %s' % ex); return None, None
    rev = open(rp, encoding='utf-8').read()

    # ---- questions.json ----
    if q.get('taskId') != t['taskId']:
        e('questions.taskId=%r 应为 %r' % (q.get('taskId'), t['taskId']))
    if q.get('assessmentId') != t['assessmentId']:
        e('assessmentId=%r 应为 %r' % (q.get('assessmentId'), t['assessmentId']))
    if q.get('nodeId') != t['nodeId']:
        e('nodeId=%r 应为 %r' % (q.get('nodeId'), t['nodeId']))
    qs = q.get('questions')
    if not isinstance(qs, list) or len(qs) != 5:
        e('题目数=%s 应为 5' % (len(qs) if isinstance(qs, list) else 'N/A'))
        return q, m
    if [x.get('id') for x in qs] != t['qids']:
        e('题目 id 顺序不符：%s' % [x.get('id') for x in qs])

    positions = []
    for x in qs:
        qid = x.get('id', '?')
        if set(x) != FIELDS:
            e('%s 字段集=%s' % (qid, sorted(set(x) ^ FIELDS)))
        opts, ans, exp = x.get('options'), x.get('answers'), x.get('explanation', '')
        if not isinstance(opts, list) or len(opts) != 4:
            e('%s 选项数≠4' % qid); continue
        if len(set(opts)) != 4:
            e('%s 选项重复' % qid)
        if any(not isinstance(o, str) or not o.strip() for o in opts):
            e('%s 有空选项' % qid)
        if not isinstance(ans, list) or not ans or len(set(ans)) != len(ans):
            e('%s answers 非法 %r' % (qid, ans)); continue
        if any((not isinstance(a, int)) or a < 0 or a > 3 for a in ans):
            e('%s answers 下标越界 %r' % (qid, ans)); continue
        if len(ans) not in (1, 2, 3):
            e('%s 答案数=%d 应为 1 或 2-3' % (qid, len(ans)))
        # 解析
        if '复习定位' not in exp:
            e('%s 解析缺复习定位' % qid)
        if POS_REF.search(exp):
            e('%s 解析有位置指代：%s' % (qid, POS_REF.search(exp).group(0)))
        if CROSS.search(x.get('prompt', '') + exp):
            e('%s 有跨题指代' % qid)
        for o in opts:
            if FORBID.search(o):
                e('%s 有禁用选项 %r' % (qid, o))
        if re.search(r'\\[a-zA-Z]+\{', exp + ' '.join(opts)):
            e('%s 出现 LaTeX 命令' % qid)
        # 长度暗示
        if len(ans) == 1:
            a = ans[0]; L = [len(o.strip()) for o in opts]
            positions.append(a)
            if L[a] == max(L) and L.count(max(L)) == 1:
                others = sorted(L[:a] + L[a + 1:], reverse=True)
                r = L[a] / max(others[0], 1)
                if r > 1.5:
                    e('%s 正确项过长（比值 %.2f）' % (qid, r))
        if len(exp) < 80:
            e('%s 解析过短（%d 字）' % (qid, len(exp)))
        # materials
        mat = x.get('materials')
        if mat is not None:
            if not isinstance(mat, dict) or 'sharedText' not in mat:
                e('%s materials 结构不对' % qid)
    if positions and len(set(positions)) < 3:
        e('单选答案位置只覆盖 %d 个（%s），至少要 3 个' % (len(set(positions)), positions))

    # ---- manifest.json ----
    for k in ('format', 'version', 'taskId', 'assessmentId', 'nodeId', 'revision', 'revisionNote',
              'scope', 'book', 'coreGoals', 'questions', 'totalEstimatedMinutes', 'source',
              'independentReview', 'prewritten', 'prewrittenNote', 'binding'):
        if k not in m:
            e('manifest 缺 %s' % k)
    if m.get('taskId') != t['taskId'] or m.get('assessmentId') != t['assessmentId'] or m.get('nodeId') != t['nodeId']:
        e('manifest 三处 id 与 questions 不一致')
    cg = m.get('coreGoals') or []
    if not (3 <= len(cg) <= 5):
        e('coreGoals 数量=%d 应为 3-5' % len(cg))
    gids = [g.get('id') for g in cg]
    if len(set(gids)) != len(gids):
        e('coreGoals id 重复')
    mqs = m.get('questions') or []
    if [x.get('id') for x in mqs] != t['qids']:
        e('manifest 逐题 id 与 questions.json 不一致')
    tot = 0.0
    for x, qq in zip(mqs, qs):
        if not MAN_Q <= set(x):
            e('manifest %s 缺字段 %s' % (x.get('id'), sorted(MAN_Q - set(x))))
        want = '单选' if len(qq['answers']) == 1 else '多选'
        if x.get('type') != want:
            e('%s type=%s 应为 %s' % (x.get('id'), x.get('type'), want))
        if x.get('mode') not in ('概念', '计算', '执行', '推断'):
            e('%s mode 非法' % x.get('id'))
        if x.get('fusedOldKnowledge') != [] or x.get('oldKnowledgeEvidence') != []:
            e('%s 违反零融合' % x.get('id'))
        for g in x.get('currentGoals') or []:
            if g not in gids:
                e('%s currentGoals 引用未定义目标 %s' % (x.get('id'), g))
        tot += float(x.get('estimatedMinutes') or 0)
    if abs(tot - float(t.get('totalQuizMinutes'))) > 1e-6:
        e('逐题时长之和 %.2f ≠ totalQuizMinutes %.2f' % (tot, t['totalQuizMinutes']))
    if abs(float(m.get('totalEstimatedMinutes') or 0) - tot) > 1e-6:
        e('manifest totalEstimatedMinutes 与逐题之和不一致')
    if m['scope'].get('fingerprint') != t['fingerprint']:
        e('fingerprint=%s 应为 %s' % (m['scope'].get('fingerprint'), t['fingerprint']))
    if m.get('prewritten') is not True:
        e('prewritten 不为 true')
    if (m.get('book') or {}).get('pageNumbers') is not None:
        e('pageNumbers 应为 null')
    # 覆盖：每个 coreGoal 至少被一题引用
    used = {g for x in mqs for g in (x.get('currentGoals') or [])}
    if set(gids) - used:
        e('核心目标未被覆盖：%s' % sorted(set(gids) - used))

    # ---- review.md ----
    rows = [ln for ln in rev.splitlines() if ln.strip().startswith('| q')]
    if len(rows) < 5:
        e('review.md 题目表格行数=%d' % len(rows))
    for kw in ('覆盖', '未覆盖', '未学概念', '融合'):
        if kw not in rev:
            e('review.md 缺「%s」' % kw)
    for x in qs:
        want = '答案 [' + ','.join(map(str, x['answers'])) + ']'
        if want not in rev:
            e('review.md 缺 %s 的 %s' % (x['id'], want))
    return q, m


def check_batch(bid):
    path = os.path.join(BRIEF, bid + '.json')
    data = json.load(open(path, encoding='utf-8'))
    errs, done = [], 0
    for t in data['tasks']:
        q, m = check_task(t, errs) or (None, None)
        if q:
            done += 1
    print('=' * 70)
    print('%s | %d 个任务 | 已完成 %d | 问题 %d' % (bid, len(data['tasks']), done, len(errs)))
    for x in errs[:80]:
        print('  ✗', x)
    if len(errs) > 80:
        print('  … 其余 %d 条省略' % (len(errs) - 80))
    print('  结果:', 'PASS' if not errs and done == len(data['tasks']) else 'FAIL')
    return not errs and done == len(data['tasks'])


if __name__ == '__main__':
    args = sys.argv[1:]
    if not args:
        args = sorted(f[:-5] for f in os.listdir(BRIEF) if f.startswith('batch-') and f.endswith('.json'))
    ok = all([check_batch(b) for b in args])
    sys.exit(0 if ok else 1)
