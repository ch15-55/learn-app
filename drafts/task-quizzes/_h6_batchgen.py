# -*- coding: utf-8 -*-
"""把 h6 全程计划里尚未出题的任务切成并行批次。"""
import json, os, re, hashlib, collections

BASE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(BASE, '..', '..'))
PLAN = os.path.join(ROOT, '_review', 'feasibility-audit-1.7.8-2026-10-18',
                    'device-files', 'feasible178-real-timetable-plan.json')
CUR = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'curriculum.json')
OUT = os.path.join(ROOT, 'drafts', '_authoring-briefs-h6')
START_AFTER = '2026-10-31'
BATCH_SIZE = 10


def slug_unit(unit):
    s = unit.lower().replace('vocabulary', 'vocab')
    return re.sub(r'[^a-z0-9]+', '-', s).strip('-')


def slug_step(step):
    if step.isdigit():
        return 's' + step
    s = step.lower().replace('#', '-')
    s = re.sub(r'^keep-', 'keep-', s)
    s = s.replace('2026-', '').replace('2027-', '')
    return re.sub(r'[^a-z0-9]+', '-', s).strip('-')


def safe_dir(t):
    """h6-<date>-<unit>-<step>"""
    body = t['id'][3:]                      # math-006#0
    parts = body.split('#')
    unit = parts[0]
    step = '#'.join(parts[1:]) if len(parts) > 1 else '0'
    return 'h6-%s-%s-%s' % (t['date'], slug_unit(unit), slug_step(step))


def quiz_minutes(m):
    caps = [(15, 4.5), (30, 6.0), (50, 7.0), (60, 7.5), (999, 9.0)]
    cap = next(c for lim, c in caps if m <= lim)
    v = round(max(3.0, m * 0.11) * 2) / 2.0
    return min(v, cap)


def main():
    plan = json.load(open(PLAN, encoding='utf-8'))['tasks']
    nodes = {n['id']: n for n in json.load(open(CUR, encoding='utf-8'))['nodes']}
    rem = [t for t in plan if t['date'] > START_AFTER]

    # 已存在的目录跳过
    existing = {d for d in os.listdir(BASE) if os.path.isdir(os.path.join(BASE, d))}

    items = []
    for t in rem:
        sd = safe_dir(t)
        if sd in existing:
            continue
        n = nodes[t['nodeId']]
        items.append({
            'taskId': t['id'], 'date': t['date'], 'nodeId': t['nodeId'],
            'nodeTitle': n['title'], 'subjectId': n['subjectId'],
            'minutes': t['minutes'], 'kind': t['kind'], 'difficulty': t['difficulty'],
            'title': t['title'], 'customSource': t['customSource'],
            'safeDir': sd, 'assessmentId': 'assess-%s-v1' % sd,
            'totalQuizMinutes': quiz_minutes(t['minutes']),
            'qids': ['%s-q%d' % (sd, i) for i in range(1, 6)],
            'node': {k: n.get(k) for k in ('chapter', 'objective', 'exercises', 'pitfalls', 'resource', 'verified')},
            'fingerprint': hashlib.sha256((t['id'] + '\n' + t['customSource']).encode('utf-8')).hexdigest()[:12],
        })

    # 同节点分组：先排重复度高的节点，保证同一节点的多份稿落在相邻批次里可被同一 agent 统筹
    by_node = collections.defaultdict(list)
    for it in items:
        by_node[it['nodeId']].append(it)

    # 科目内聚：同科目、同节点相邻，便于一个批次内统一素材池
    SUBJ = {'math': 0, 'cs': 1, 'english': 2, 'cpp': 3, 'politics': 4}
    order = []
    for node in sorted(by_node, key=lambda k: (SUBJ.get(by_node[k][0]['subjectId'], 9), k)):
        for it in sorted(by_node[node], key=lambda x: x['date']):
            order.append(it)

    # 同一节点的任务尽量放进同一批次：按节点顺序装桶，桶满则换新桶
    buckets = []
    cur = []
    for it in order:
        if len(cur) >= BATCH_SIZE:
            buckets.append(cur)
            cur = []
        cur.append(it)
    if cur:
        buckets.append(cur)

    os.makedirs(OUT, exist_ok=True)
    status = []
    for i, b in enumerate(buckets, 1):
        bid = 'batch-%02d' % i
        # siblings
        for it in b:
            it['siblings'] = [
                {'taskId': s['taskId'], 'date': s['date'], 'safeDir': s['safeDir']}
                for s in by_node[it['nodeId']] if s['taskId'] != it['taskId']
            ]
        payload = {
            'batchId': bid,
            'spec': 'drafts/task-quizzes/AUTHORING-H6.md',
            'taskCount': len(b),
            'questionCount': len(b) * 5,
            'dateRange': [b[0]['date'], b[-1]['date']],
            'tasks': b,
        }
        with open(os.path.join(OUT, bid + '.json'), 'w', encoding='utf-8') as f:
            json.dump(payload, f, ensure_ascii=False, indent=1)
        status.append({'batchId': bid, 'tasks': len(b), 'dateRange': payload['dateRange'],
                       'dirs': [x['safeDir'] for x in b], 'done': False})

    with open(os.path.join(OUT, '_status.json'), 'w', encoding='utf-8') as f:
        json.dump(status, f, ensure_ascii=False, indent=1)

    print('待写任务 %d，题数 %d，批次数 %d' % (len(items), len(items) * 5, len(buckets)))
    for s in status:
        print(' ', s['batchId'], s['tasks'], s['dateRange'])


if __name__ == '__main__':
    main()
