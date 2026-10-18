import json, re, os, sys, hashlib

BASE = os.path.dirname(os.path.abspath(__file__))
os.chdir(BASE)

index = {t['taskId']: t for t in json.load(open('../_authoring-briefs/task-index.json', encoding='utf-8'))}

# h6 计划任务（feasible178-real-timetable-plan.json）：safeDir -> taskId
H6_PLAN = {}
_plan_path = '../../_review/feasibility-audit-1.7.8-2026-10-18/device-files/feasible178-real-timetable-plan.json'
if os.path.isfile(_plan_path):
    for t in json.load(open(_plan_path, encoding='utf-8'))['tasks']:
        H6_PLAN[t['id']] = t

H6_DIR2TASK = {
    'h6-2026-10-25-math-003': 'h6:math-003#0',
    'h6-2026-10-25-english-129-r2': 'h6:english-129#r2',
    'h6-2026-10-26-cs-097-1': 'h6:cs-097#1',
    'h6-2026-10-26-english-vocab-keep-w44': 'h6:english-vocabulary#keep#2026-W44',
    'h6-2026-10-27-math-004': 'h6:math-004#0',
    'h6-2026-10-28-cs-118-1': 'h6:cs-118#1',
    'h6-2026-10-29-english-130': 'h6:english-130#0',
    'h6-2026-10-30-cpp-069': 'h6:cpp-069#0',
    'h6-2026-10-31-math-005': 'h6:math-005#0',
}

TEXT_NODES = ('english-134', 'english-129', 'english-130')

ok = True
def fail(msg):
    global ok
    ok = False
    print('FAIL:', msg)

def ceiling(m):
    if m <= 15: return 4.5
    if m <= 30: return 6.0
    if m <= 60: return 7.0
    return 9.0

r6_dirs = sorted(d for d in os.listdir('.') if os.path.isdir(d) and d.startswith('r6-'))
h6_dirs = sorted(d for d in os.listdir('.') if os.path.isdir(d) and d.startswith('h6-'))
dirs = r6_dirs + h6_dirs
if len(r6_dirs) != 25:
    fail('expected 25 r6 task dirs, got %d' % len(r6_dirs))

all_prompts = {}  # nodeId -> list of (dir, prompt)

for d in dirs:
    if d.startswith('r6-'):
        if not re.fullmatch(r'r6-\d{4}-\d{2}-\d{2}-[a-z]+-\d+', d):
            fail('dir name pattern: ' + d)
        m = re.fullmatch(r'r6-(\d{4}-\d{2}-\d{2})-([a-z]+-\d+)', d)
        expect_task = 'r6:%s:%s:理解' % (m.group(1), m.group(2))
        future = '2026-10-18' not in d
    else:
        expect_task = H6_DIR2TASK.get(d)
        if not expect_task:
            fail('unknown h6 dir: ' + d)
            continue
        future = True
    qf = os.path.join(d, 'questions.json')
    mf = os.path.join(d, 'manifest.json')
    rf = os.path.join(d, 'review.md')
    for f in (qf, mf, rf):
        if not os.path.isfile(f):
            fail('missing file: ' + f)
    q = json.load(open(qf, encoding='utf-8'))
    man = json.load(open(mf, encoding='utf-8'))
    rev = open(rf, encoding='utf-8').read()

    for k in ('taskId', 'assessmentId', 'nodeId'):
        if k not in q: fail(d + ' questions missing ' + k)
    if q['taskId'] != expect_task:
        fail(d + ' taskId %s != %s' % (q['taskId'], expect_task))
    if man['taskId'] != q['taskId']: fail(d + ' manifest taskId mismatch')
    if man['assessmentId'] != q['assessmentId']: fail(d + ' manifest assessmentId mismatch')
    if man['nodeId'] != q['nodeId']: fail(d + ' manifest nodeId mismatch')
    if q['assessmentId'] != 'assess-%s-v1' % d: fail(d + ' assessmentId naming')

    qs = q['questions']
    if len(qs) != 5: fail(d + ' question count %d' % len(qs))
    ids = [x['id'] for x in qs]
    if len(set(ids)) != 5: fail(d + ' duplicate ids')
    for i, x in enumerate(qs):
        if x['id'] != '%s-q%d' % (d, i + 1): fail(d + ' id naming: ' + x['id'])
        if set(x.keys()) != {'id', 'prompt', 'options', 'answers', 'explanation', 'materials'}:
            fail(x['id'] + ' fields: ' + str(sorted(x.keys())))
        opts = x['options']
        if len(opts) != 4: fail(x['id'] + ' options %d' % len(opts))
        if len(set(opts)) != 4: fail(x['id'] + ' options not distinct')
        ans = x['answers']
        if not ans or len(set(ans)) != len(ans): fail(x['id'] + ' answers dup/empty')
        if any((not isinstance(a, int)) or a < 0 or a > 3 for a in ans): fail(x['id'] + ' answer index')
        if not x['prompt'].strip(): fail(x['id'] + ' empty prompt')
        if not x['explanation'].strip(): fail(x['id'] + ' empty explanation')

    types = []
    for x in qs:
        n = len(x['answers'])
        types.append(n)
    if not all(t in (1, 2, 3) for t in types): fail(d + ' odd answer counts ' + str(types))
    if types.count(1) < 3: fail(d + ' too few single-answer questions ' + str(types))

    # manifest alignment
    mq = {y['id']: y for y in man['questions']}
    if set(mq) != set(ids): fail(d + ' manifest/question id mismatch')
    for x in qs:
        y = mq[x['id']]
        n = len(x['answers'])
        want = '单选' if n == 1 else '多选'
        if y['type'] != want: fail(x['id'] + ' type mismatch')
    for k in ('taskId', 'assessmentId', 'nodeId', 'revision', 'scope', 'book', 'coreGoals',
              'questions', 'totalEstimatedMinutes', 'source', 'independentReview', 'binding'):
        if k not in man: fail(d + ' manifest missing ' + k)
    if len(man['coreGoals']) < 3 or len(man['coreGoals']) > 5: fail(d + ' coreGoals %d' % len(man['coreGoals']))
    total = sum(y['estimatedMinutes'] for y in man['questions'])
    if abs(total - man['totalEstimatedMinutes']) > 1e-9: fail(d + ' minutes mismatch')
    # minutes ceiling by task length
    task_minutes = man['scope']['taskMinutes']
    if man['totalEstimatedMinutes'] > ceiling(task_minutes) + 1e-9:
        fail(d + ' total minutes %s exceeds ceiling for %s-min task' % (man['totalEstimatedMinutes'], task_minutes))
    if q['taskId'] in index:
        if man['scope']['taskMinutes'] != index[q['taskId']]['minutes']:
            fail(d + ' taskMinutes != index')
        if man['scope']['fingerprint'] != index[q['taskId']]['fingerprint']:
            fail(d + ' fingerprint mismatch: %s vs %s' % (man['scope']['fingerprint'], index[q['taskId']]['fingerprint']))
    if q['taskId'] in H6_PLAN:
        plan = H6_PLAN[q['taskId']]
        if man['scope']['taskMinutes'] != plan['minutes']:
            fail(d + ' taskMinutes %s != h6 plan %s' % (man['scope']['taskMinutes'], plan['minutes']))
        fp = hashlib.sha256((q['taskId'] + '\n' + plan['customSource']).encode('utf-8')).hexdigest()[:12]
        if man['scope']['fingerprint'] != fp:
            fail(d + ' fingerprint %s != recomputed %s' % (man['scope']['fingerprint'], fp))
        dm = re.match(r'h6-(\d{4}-\d{2}-\d{2})-', d)
        if dm and dm.group(1) != plan['date']:
            fail(d + ' dir date != h6 plan date %s' % plan['date'])

    # prewritten flags for future tasks (all except 2026-10-18)
    if future:
        if man.get('prewritten') is not True: fail(d + ' missing prewritten')
        if not man.get('prewrittenNote'): fail(d + ' missing prewrittenNote')
        for x in qs:
            y = mq[x['id']]
            if y.get('fusedOldKnowledge') or y.get('oldKnowledgeEvidence'):
                fail(x['id'] + ' unexpected fusion')

    # review.md structure
    rows = [ln for ln in rev.splitlines() if ln.startswith('| q')]
    if len(rows) < 5: fail(d + ' review table rows %d' % len(rows))
    for kw in ('覆盖情况', '未覆盖', '未学概念', '融合'):
        if kw not in rev: fail(d + ' review missing section: ' + kw)

    # materials handling
    node = q['nodeId']
    if node in TEXT_NODES:
        texts = set()
        for x in qs:
            mat = x['materials']
            if not mat or 'sharedText' not in mat: fail(x['id'] + ' missing materials.sharedText')
            else: texts.add(mat['sharedText'])
        if len(texts) != 1: fail(d + ' sharedText differs across questions')
        if len({x['materials'].get('sharedTextId') for x in qs}) != 1: fail(d + ' sharedTextId differs')
        if not any(t.strip() for t in texts): fail(d + ' empty sharedText')
    else:
        for x in qs:
            if x['materials'] is not None: fail(x['id'] + ' materials should be null')

    # collect prompts for cross-day duplicate check
    all_prompts.setdefault(node, [])
    for x in qs:
        all_prompts[node].append((d, x['prompt']))

# cross-day exact duplicate prompts within same node
for node, items in all_prompts.items():
    seen = {}
    for d, p in items:
        key = p.strip()
        if key in seen:
            fail('duplicate prompt across days: %s (%s vs %s)' % (node, seen[key], d))
        seen[key] = d

print()
print('checked dirs:', len(dirs), '(r6 %d + h6 %d)' % (len(r6_dirs), len(h6_dirs)))
print('total questions:', sum(len(json.load(open(os.path.join(d, "questions.json"), encoding="utf-8"))["questions"]) for d in dirs))
print('ALL CHECKS PASSED' if ok else 'CHECKS FAILED')
sys.exit(0 if ok else 1)
