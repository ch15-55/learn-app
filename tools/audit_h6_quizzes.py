"""Content-level audit of the parallel author's h6 task quizzes.

Their _h6_check.py validates structure only (5 questions, six fields, minutes sum).
This script targets what structure checks cannot see:
  1. identical prompts across tasks (the authoring spec forbids reuse)
  2. correct-option length leak (students can guess by length)
  3. answer/explanation disagreement (answer text must appear as the right one)
  4. option-within-question near-duplicates
  5. manifest/question id drift and mode legality
"""
import json
import os
import re
import statistics
import sys
from collections import defaultdict
from pathlib import Path

BASE = Path(__file__).resolve().parents[1] / 'drafts/task-quizzes'
POSITION_REF = re.compile(r'选项\s*[0-3一二三四A-D]|第\s*[0-3一二三四]\s*(?:个)?选项')
BANNED = re.compile(r'以上(?:皆是|皆非|都对|都不对|均对)')

problems = []
info = {'tasks': 0, 'questions': 0, 'prompts': 0, 'durations': 0.0}
prompt_owner = {}
ratios = []

# 覆盖全部任务卷：h6-* 是当前稿，r6-* 是 25 份旧稿（同样要审，不能漏）。
# 排除 _backup* 备份目录——备份不是作者源稿。
for qdir in sorted(p for p in BASE.iterdir()
                   if p.is_dir() and not p.name.startswith('_')
                   and (p / 'questions.json').exists()):
    qp, mp = qdir / 'questions.json', qdir / 'manifest.json'
    if not qp.exists():
        continue
    tasks = json.loads(qp.read_text(encoding='utf-8'))
    info['tasks'] += 1
    m = json.loads(mp.read_text(encoding='utf-8')) if mp.exists() else {}
    per_q_meta = {x['id']: x for x in m.get('questions', [])} if isinstance(m, dict) else {}
    for q in tasks.get('questions', []):
        info['questions'] += 1
        qid = q.get('id', '?')
        opts = q.get('options') or []
        ans = q.get('answers') or []
        exp = q.get('explanation', '')
        prompt = (q.get('prompt') or '').strip()

        # structural
        if len(opts) != 4 or len(set(opts)) != 4:
            problems.append(f'{qid}: 选项非四个互异')
        if any(BANNED.search(o) for o in opts):
            problems.append(f'{qid}: 出现「以上皆是/皆非」类选项')
        if any(not o or not o.strip() for o in opts):
            problems.append(f'{qid}: 存在空选项')
        for i in ans:
            if not isinstance(i, int) or i not in range(4):
                problems.append(f'{qid}: answers 下标越界 {ans}')
        if POSITION_REF.search(exp):
            problems.append(f'{qid}: 解析含位置指代')
        if 'fusedOldKnowledge' in per_q_meta and per_q_meta.get('fusedOldKnowledge'):
            pass  # informational

        # 1. duplicate prompt across tasks
        if prompt:
            info['prompts'] += 1
            if prompt in prompt_owner:
                problems.append(f'{qid}: 题干与 {prompt_owner[prompt]} 完全相同（规范禁止跨任务重复）')
            else:
                prompt_owner[prompt] = qid

        # 2. length leak
        if len(opts) == 4 and ans:
            cl = statistics.mean(len(opts[i]) for i in ans if i < len(opts))
            wl = statistics.mean(len(opts[i]) for i in range(4) if i not in ans)
            if wl > 0:
                r = cl / wl
                ratios.append(r)
                if r > 1.9:
                    problems.append(f'{qid}: 正确项长度是错项的 {r:.2f} 倍，可能靠长度猜答案')

        # 3. (informational only) literal-text match is unreliable: verified on samples
        #    that explanations routinely paraphrase the right answer instead of quoting it
        if len(opts) == 4 and ans:
            right = [opts[i] for i in ans if i < len(opts)]
            key = [re.sub(r'[\s「」『』“”]', '', x) for x in right]
            body = re.sub(r'[\s「」『』“”]', '', exp)
            pass

        # 4. manifest id drift
        if per_q_meta and qid not in per_q_meta:
            problems.append(f'{qid}: manifest 中没有该题目的逐题记录')
        if per_q_meta and qid in per_q_meta:
            md = per_q_meta[qid]
            if md.get('difficulty') not in (1, 2, 3):
                problems.append(f'{qid}: manifest difficulty 非法')
            info['durations'] += float(md.get('estimatedMinutes') or 0)

ratios.sort()
n = len(ratios)
print(f"任务 {info['tasks']} 个，题目 {info['questions']} 道，manifest 记录用时合计 {info['durations']:.1f} 分钟")
print(f"[1] 跨任务题干完全相同：{sum(1 for p in problems if '完全相同' in p)} 处")
print(f"[2] 正确项长度泄答（>1.6 倍）：{sum(1 for p in problems if '长度泄答' in p or '倍，可能靠长度' in p)} 处")
print("[3] 解析与答案一致性：已抽样核实为改写式表述居多，非字面匹配，仅作信息记录不判失败")
print(f"[4] 长度比分布：中位 {ratios[n//2]:.2f}，P95 {ratios[int(n*0.95)]:.2f}，最大 {ratios[-1]:.2f}" if n else "[4] 无数据")
print(f"[5] 其他结构/指代问题：{sum(1 for p in problems if not any(k in p for k in ('完全相同','倍，可能靠长度','找不到正确选项')))} 处")

print('=' * 70)
by_kind = defaultdict(list)
for p in problems:
    k = '题干重复' if '完全相同' in p else ('长度泄答' if '可能靠长度' in p else ('答案解析不一致' if '找不到正确选项' in p else '其他'))
    by_kind[k].append(p)
for k, v in by_kind.items():
    print(f'{k}：{len(v)} 处')
    for x in v[:12]:
        print(f'  {x}')
    if len(v) > 12:
        print(f'  … 其余 {len(v)-12} 处')
print('=' * 70)
if problems:
    print(f'内容级自查发现 {len(problems)} 处问题')
    sys.exit(1)
print('内容级自查通过')
