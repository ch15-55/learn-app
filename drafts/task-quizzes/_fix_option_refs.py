# -*- coding: utf-8 -*-
"""P1-c：把解析中的位置指代（选项 0/1/2/3、选项〇/一/二/三）改为按选项内容引用。
输出：改写后的 questions.json（保留六字段与 answers 不变），并打印改写明细供人工抽检。
"""
import json, os, re, sys

BASE = os.path.dirname(os.path.abspath(__file__))
DIRS = sorted(d for d in os.listdir(BASE) if os.path.isdir(os.path.join(BASE, d)) and d.startswith('r6-'))

NUM = {'〇': 0, '0': 0, '一': 1, '1': 1, '二': 2, '2': 2, '三': 3, '3': 3}
LABEL_SPAN = re.compile(r'选项\s*((?:[〇0-3一二三四])(?:\s*[、,，和与及]\s*[〇0-3一二三四])*)')

CUTS = ['，', '：', '；', '→', '、', ' ']

def trim_option(text, minlen=8, maxlen=20):
    """截取选项的可识别片段：优先在标点处断，长度尽量落在 [minlen, maxlen]。"""
    t = text.strip()
    if len(t) <= maxlen:
        return t
    best = None
    for c in CUTS:
        i = t.find(c, minlen)
        if i != -1 and i <= maxlen:
            if best is None or i < best:
                best = i
    if best is not None:
        return t[:best] + '……'
    return t[:maxlen] + '……'

def build_trims(options):
    trims = [trim_option(o) for o in options]
    # 处理截断后撞车：逐步加长到互不相同
    if len(set(trims)) != len(trims):
        for i in range(len(options)):
            for L in range(24, min(len(options[i]), 60) + 1, 6):
                if L >= len(options[i]):
                    trims[i] = options[i].strip()
                    break
                trims[i] = options[i][:L] + '……'
                if len(set(trims)) == len(trims):
                    break
    return trims

def make_ref(labels, trims):
    parts = ['「%s」' % trims[i] for i in labels]
    if len(labels) == 1:
        return parts[0] + '这一项'
    if len(labels) == 2:
        return parts[0] + '与' + parts[1] + '两项'
    return ''.join(parts) + '%d项' % len(labels)

def convert(expl, trims):
    def repl(m):
        span = m.group(1)
        labels = [NUM[x] for x in re.findall(r'[〇0-3一二三四]', span)]
        # 去掉重复标签，保留顺序
        seen, uniq = set(), []
        for i in labels:
            if i not in seen:
                seen.add(i); uniq.append(i)
        return make_ref(uniq, trims)
    return LABEL_SPAN.sub(repl, expl)

changed = []
unchanged = []
for d in DIRS:
    p = os.path.join(BASE, d, 'questions.json')
    data = json.load(open(p, encoding='utf-8'))
    dirty = False
    for q in data['questions']:
        e = q['explanation']
        if not LABEL_SPAN.search(e):
            continue
        trims = build_trims(q['options'])
        new = convert(e, trims)
        if new != e:
            q['explanation'] = new
            dirty = True
            changed.append((d, q['id']))
        else:
            unchanged.append((d, q['id']))
    if dirty:
        json.dump(data, open(p, 'w', encoding='utf-8'), ensure_ascii=False, indent=2)

print('改写题数:', len(changed))
print('未改动题数:', len(unchanged))
for x in unchanged:
    print('  未改动:', x[0], x[1])

# 复查：还有没有位置指代残留
left = []
for d in DIRS:
    data = json.load(open(os.path.join(BASE, d, 'questions.json'), encoding='utf-8'))
    for q in data['questions']:
        if LABEL_SPAN.search(q['explanation']):
            left.append((d, q['id']))
        if re.search(r'选项 ?0', q['explanation']):
            left.append((d, q['id'], '选项0残留'))
print('位置指代残留:', len(left))
for x in left:
    print('  ', x)
