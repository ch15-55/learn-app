# -*- coding: utf-8 -*-
"""P1-c 清理：修掉转换后的残留瑕疵。
1) 「……片段」以截断标点（→ ， ： ； 、 空格）结尾的，剥掉尾部标点；
2) 「选项『...」」这种无数值指代，去掉「选项」前缀；
3) 「这一项 / 两项 / N项」后跟 CJK 时的多余空格。
"""
import json, os, re

BASE = os.path.dirname(os.path.abspath(__file__))
DIRS = sorted(d for d in os.listdir(BASE) if os.path.isdir(os.path.join(BASE, d)) and d.startswith('r6-'))

TRAIL = '→，：；、 '
frag_re = re.compile(r'「([^」]*)……」')  # 占位，实际用下一条
frag_re = re.compile(r'「([^」]*?)……」')
CJK = r'\u4e00-\u9fff\u3001\u3002\uff1a\uff0c\uff1b'

fixed_frag, fixed_optprefix, fixed_space = 0, 0, 0
for d in DIRS:
    p = os.path.join(BASE, d, 'questions.json')
    data = json.load(open(p, encoding='utf-8'))
    dirty = False
    for q in data['questions']:
        e = q['explanation']
        # 1) 截断片段尾部标点
        def clean_frag(m):
            global fixed_frag
            inner = m.group(1)
            stripped = inner.rstrip(TRAIL)
            if stripped != inner:
                fixed_frag += 1
                return '「%s……」' % stripped
            return m.group(0)
        e2 = frag_re.sub(clean_frag, e)
        # 2) 选项『...」（无数字）-> 『...」
        e3, n = re.subn(r'选项(「[^」]+」)', r'\1', e2)
        if n:
            fixed_optprefix += n
        # 3) 这一项/两项/N项 后的多余空格（后随 CJK 时）
        e4, n2 = re.subn(r'(这一项|两项|三项|四项|5项|6项)\s+(?=[%s])' % CJK, r'\1', e3)
        if n2:
            fixed_space += n2
        if e4 != e:
            q['explanation'] = e4
            dirty = True
    if dirty:
        json.dump(data, open(p, 'w', encoding='utf-8'), ensure_ascii=False, indent=2)

print('修整截断片段:', fixed_frag)
print('去掉「选项」前缀:', fixed_optprefix)
print('清理项后空格:', fixed_space)

# 复查
bad = []
for d in DIRS:
    data = json.load(open(os.path.join(BASE, d, 'questions.json'), encoding='utf-8'))
    for q in data['questions']:
        e = q['explanation']
        if re.search(r'选项「', e):
            bad.append((d, q['id'], '选项「残留'))
        if re.search(r'这一项\s+[\u4e00-\u9fff]', e):
            bad.append((d, q['id'], '空格残留'))
        if re.search(r'「[^」]*[→，：；、 ]……」', e):
            bad.append((d, q['id'], '尾部标点残留'))
print('残留问题:', len(bad))
for b in bad:
    print('  ', b)
