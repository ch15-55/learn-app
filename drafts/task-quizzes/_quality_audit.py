# -*- coding: utf-8 -*-
"""质量深审：按 task-quiz-authoring-requirements.md 的软性条款审计全部题稿。"""
import json, os, re, statistics, sys, collections

BASE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, BASE)

def load(p):
    return json.load(open(os.path.join(BASE, p), encoding='utf-8'))

dirs = sorted(d for d in os.listdir(BASE) if os.path.isdir(os.path.join(BASE, d)) and (d.startswith('r6-') or d.startswith('h6-')))
SNAP = 'F:/学习app/_review/full-audit-1.7.2-2026-10-18/device-files/files/full172-real-home-snapshot.json'
_snap = json.load(open(SNAP, encoding='utf-8'))
index = {t['id']: t for t in _snap['tasks']}

issues = []
warns = []
stats = collections.OrderedDict()

# ---------- 1. 解析完整性：是否逐项分析其余选项 ----------
per_option_hits = 0
total_q = 0
for d in dirs:
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        total_q += 1
        e = x['explanation']
        # 解析中提到其它选项的方式：引用选项字母/数字标记，或出现“其余”“其他选项”“B、D”等
        letters = set(re.findall(r'[ABCD]', e))
        has_rest = bool(re.search(r'其余选项|其他选项|项[ABCD][、,，]|选项[一二三四]|排除', e))
        # 按内容指代（P1-c 起的约定）：解析中以「……这一项」或「……不对」逐项分析干扰项
        has_content_refs = len(re.findall(r'这一项', e)) >= 2 or len(re.findall(r'」\s*(?:这\s*[一两二三四五\d]?\s*项)?\s*(?:不对|错误|不成立|不确切)', e)) >= 2
        # 多选题约定：解析中以「正确项 N」「错误项 N」逐项判定
        has_multi_refs = len(re.findall(r'(?:正确项|错误项)\s*\d', e)) >= 2
        if len(letters) >= 2 or has_rest or has_content_refs or has_multi_refs:
            per_option_hits += 1
        else:
            issues.append('%s/%s: 解析未逐项说明其余选项错因（仅 %d 字符）' % (d, x['id'], len(e)))

# ---------- 2. 解析是否含复习定位/纠错动作 ----------
action_hits = 0
for d in dirs:
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        e = x['explanation']
        if re.search(r'复习|回顾|重做|回到|翻到|再练|定位到|第.{0,6}讲|第.{0,6}章|第.{0,6}节', e):
            action_hits += 1
        else:
            warns.append('%s/%s: 解析缺少复习定位/纠错动作' % (d, x['id']))

# ---------- 3. 选项长度均衡 ----------
len_ratios = []
worst = []
for d in dirs:
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        L = [len(o) for o in x['options']]
        mx, mn = max(L), min(L)
        ratio = mx / max(mn, 1)
        len_ratios.append(ratio)
        if ratio > 3.0:
            worst.append((d, x['id'], L, ratio))

# ---------- 4. 正确答案位置分布 ----------
pos_counter = collections.Counter()
for d in dirs:
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        for a in x['answers']:
            pos_counter[a] += 1
total_answers = sum(pos_counter.values())

# ---------- 5. 题干含答案泄露检查 ----------
leak = []
for d in dirs:
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        # 正确选项文本若整体出现在题干里，视为泄露
        for a in x['answers']:
            if len(x['options'][a]) >= 12 and x['options'][a] in x['prompt']:
                leak.append((d, x['id']))

# ---------- 6. 禁用项检查 ----------
banned = []
for d in dirs:
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        blob = x['prompt'] + ' ' + ' '.join(x['options'])
        if re.search(r'以上皆是|以上都对|以上皆非|以上都不|ABCD全', blob):
            banned.append((d, x['id'], 'banned-option'))

# ---------- 7. 同节点跨天题干重复 ----------
by_node = collections.defaultdict(list)
for d in dirs:
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        by_node[q['nodeId']].append((d, x['prompt']))
dup_prompt = []
for node, items in by_node.items():
    seen = {}
    for d, p in items:
        key = re.sub(r'\s', '', p)[:60]
        if key in seen:
            dup_prompt.append((node, seen[key], d, p[:40]))
        seen[key] = d

# ---------- 8. 英语题：解析是否引用原文证据 ----------
en_evidence = []
for d in dirs:
    if 'english' not in d:
        continue
    q = load(os.path.join(d, 'questions.json'))
    for x in q['questions']:
        e = x['explanation']
        # 引号内的英文内容视作原文引用
        quotes = re.findall(r'[“"]([A-Za-z][^”"]{10,})[”"]', e)
        if quotes:
            en_evidence.append(1)
        else:
            en_evidence.append(0)
            issues.append('%s/%s: 英语解析未引用短文原句作为证据' % (d, x['id']))

# ---------- 9. manifest 核心目标覆盖 ----------
goal_cov = []
for d in dirs:
    man = load(os.path.join(d, 'manifest.json'))
    goals = {g['id'] for g in man['coreGoals']}
    used = set()
    for mq in man['questions']:
        for g in mq.get('coreGoalIds', []):
            used.add(g)
    missing = goals - used
    if missing:
        goal_cov.append((d, sorted(missing)))
        issues.append('%s: manifest 核心目标未被任何题目覆盖: %s' % (d, sorted(missing)))

# ---------- 10. 用时 ----------
time_rows = []
for d in dirs:
    man = load(os.path.join(d, 'manifest.json'))
    q = load(os.path.join(d, 'questions.json'))
    tmin = index[q['taskId']]['minutes'] if q['taskId'] in index else man['scope']['taskMinutes']
    total = man['totalEstimatedMinutes']
    ratio = total / tmin
    time_rows.append((d, total, tmin, ratio))
    if ratio > 0.15:
        warns.append('%s: 小测总时长 %s 分钟占任务 %d 分钟的 %.0f%%，超过 15%% 参考线' % (d, total, tmin, ratio * 100))

# ---------- 11. 占位符/模板残留 ----------
placeholder = []
for d in dirs:
    for fn in ('questions.json', 'manifest.json', 'review.md'):
        p = os.path.join(BASE, d, fn)
        txt = open(p, encoding='utf-8').read()
        if re.search(r'TODO|待补|占位|PLACEHOLDER|示例[：:]?\s*$|XXX|lorem', txt, re.I):
            placeholder.append((d, fn))

# ---------- 汇总 ----------
print('=' * 72)
print('题稿数量: %d 个任务 / %d 题' % (len(dirs), total_q))
print('-' * 72)
print('1. 解析逐项分析: %d/%d 题包含其余选项错因说明' % (per_option_hits, total_q))
print('2. 解析含复习定位: %d/%d 题' % (action_hits, total_q))
print('3. 选项最长/最短长度比: 平均 %.2f, 最大 %.2f, 超过3.0的有 %d 题' % (
    statistics.mean(len_ratios), max(len_ratios), len(worst)))
for w in worst:
    print('   长度失衡: %s/%s 长度=%s' % w[:3])
print('4. 答案位置分布 (0-3): %s  (共 %d 个答案项)' % (dict(sorted(pos_counter.items())), total_answers))
print('5. 题干泄露答案: %d 题' % len(leak))
print('6. 禁用选项(以上皆是/皆非): %d 题' % len(banned))
print('7. 同节点跨天题干重复: %d 处' % len(dup_prompt))
for x in dup_prompt:
    print('   重复: %s %s 与 %s' % x[:3])
if en_evidence:
    print('8. 英语解析引用原文证据: %d/%d 题' % (sum(en_evidence), len(en_evidence)))
print('9. manifest 核心目标未覆盖: %d 个任务' % len(goal_cov))
print('10. 小测用时占任务时长: 最小 %.0f%%, 最大 %.0f%%' % (
    min(r[3] for r in time_rows) * 100, max(r[3] for r in time_rows) * 100))
print('11. 占位符残留: %d 处' % len(placeholder))
print('=' * 72)
print('严重问题 (issues): %d' % len(issues))
for i in issues:
    print('  [I]', i)
print('提示 (warnings): %d' % len(warns))
for w in warns:
    print('  [W]', w)
