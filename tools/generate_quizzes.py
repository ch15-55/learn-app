"""Build original offline quizzes from paired correct statements and misconceptions."""
import json
from pathlib import Path
import random

ROOT = Path(__file__).resolve().parents[1]


def load_rework():
    """知识点题库 v3：drafts/quiz-rework/<subject>/<nodeId>.json 覆盖脚本生成的默认题。"""
    out = {}
    base = ROOT/'drafts/quiz-rework'
    if not base.exists():
        return out
    for path in sorted(base.rglob('*.json')):
        if path.name.startswith('_'):
            continue
        data = json.loads(path.read_text(encoding='utf-8'))
        node_id = data.get('nodeId')
        questions = data.get('questions')
        assert node_id and isinstance(questions, list) and len(questions) == 10, path
        assert node_id not in out, f'duplicate rework for {node_id}'
        out[node_id] = questions
    return out


def generate():
    nodes = json.loads((ROOT/'app/src/main/assets/curriculum.json').read_text(encoding='utf-8'))['nodes']
    rework = load_rework()
    facts, current = {}, None
    for line in (ROOT/'requirements/quiz-facts.txt').read_text(encoding='utf-8-sig').splitlines():
        if not line.strip() or line.startswith('#'):
            continue
        if line.startswith('@'):
            current = line[1:].strip()
            assert current not in facts, current
            facts[current] = []
        else:
            pair = line.split(' ~~ ')
            assert current and len(pair) == 2 and all(pair) and pair[0] != pair[1], line
            facts[current].append(pair)
    assert set(facts) == {n['id'] for n in nodes}, 'Every curriculum node needs a fact set'
    cases={}
    for line in (ROOT/'requirements/applied-quiz-cases.txt').read_text(encoding='utf-8').splitlines():
        if not line.strip() or line.startswith('#'):continue
        row=line.split('|')
        assert len(row)==7, row
        node_id,prompt,correct,*rest=row
        wrong=rest[:3];why=rest[3]
        assert node_id not in cases and len(set([correct]+wrong))==4,node_id
        cases[node_id]=dict(id=f'{node_id}-a1',prompt=prompt,options=[correct]+wrong,answers=[0],explanation=why)
    assert set(cases)==set(facts),'Each node requires a worked application'
    bank = {}
    for node in nodes:
        node_id = node['id']
        pairs = facts[node_id]
        assert len(pairs) == 5, (node_id, len(pairs))
        assert len({s for pair in pairs for s in pair}) == 10, node_id
        questions = []
        # Three single-choice and two multiple-choice items collectively cover all five facts.
        for i in range(5):
            true_ids = [i] if i < 3 else ([3,4] if i == 3 else [0,2,4])
            false_ids = [j for j in range(5) if j not in true_ids][:4-len(true_ids)]
            options = [(pairs[j][0], True, pairs[j][0]) for j in true_ids]
            options += [(pairs[j][1], False, pairs[j][0]) for j in false_ids]
            random.Random(f'{node_id}:{i}:v1').shuffle(options)
            questions.append(dict(
                id=f'{node_id}-q{i+1}',
                prompt=f'「{node["title"]}」概念辨析：'+['下列四项中，哪一项成立？','选出与本知识点相符的说法。','下面哪项结论正确？','下列哪些说法正确？','综合检查：选出所有正确的说法。'][i],
                options=[o[0] for o in options],
                answers=[j for j,o in enumerate(options) if o[1]],
                explanation='\n'.join(('正确：'+o[0] if o[1] else '误区：'+o[0]+'；应为：'+o[2]) for o in options),
            ))
        good=[pair[0] for pair in pairs];bad=[pair[1] for pair in pairs];corrections=[(bad[i],good[i]) for i in range(5)]
        title=node['title']
        for i in range(2):
            wrong,right=corrections[i]
            questions.append(dict(id=f'{node_id}-r{i+1}',prompt=f'复核「{title}」笔记：有人写下“{wrong}”。针对这句话，应怎样纠正？',options=[right]+bad[:3],answers=[0],explanation=f'原断言混淆了适用条件。正确表述是：{right}。其余选项保留了错误。'))
        questions.append(dict(id=f'{node_id}-r3',prompt=f'复习「{title}」时，需要删掉下面哪条错误结论？',options=[bad[0]]+good[:3],answers=[0],explanation=f'应删去“{bad[0]}”。请对照：{corrections[0][1]}。其余三项为正确结论。'))
        questions.append(dict(id=f'{node_id}-r4',prompt=f'给「{title}」制作条件检查卡，下列哪些条目可以保留？',options=[good[-1],bad[-1],good[-2],bad[-2]],answers=[0,2],explanation=f'应保留：{good[-1]}；{good[-2]}。注意不要把必要条件当成充分条件或省略适用范围。'))
        questions.append(dict(id=f'{node_id}-r5',prompt=f'「{title}」订正核验：哪些表述没有引入错误？',options=[bad[1],good[1],bad[2],good[2]],answers=[1,3],explanation=f'正确表述：{good[1]}；{good[2]}。请回对应小节说明理由。'))
        questions.append(cases[node_id])
        for question in questions:
            order=list(range(4));random.Random(question['id']+':export-v3').shuffle(order)
            old=question['options'];answers=question['answers']
            question['options']=[old[i] for i in order]
            question['answers']=[order.index(i) for i in answers]
        bank[node_id] = rework.get(node_id) or questions
    result = dict(format='yanxu-quiz-bank', version=2, description='1650道基础检查，含150道逐知识点自编应用题。每次保留应用检测与3单选2多选；不等同完整真题库或考试分数预测。', nodes=bank)
    (ROOT/'app/src/main/assets/task_quizzes.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    upgraded = sum(1 for k in bank if k in rework)
    dist = {1:0,2:0,3:0}
    for qs in bank.values():
        for q in qs:
            if 'difficulty' in q:
                dist[q['difficulty']] += 1
    print(f'PASS: {len(bank)} nodes, {sum(map(len,bank.values()))} questions, complete curriculum coverage')
    print(f'      v3 rework: {upgraded}/{len(bank)} nodes; difficulty 1/2/3 = {dist[1]}/{dist[2]}/{dist[3]}')

if __name__ == '__main__':
    generate()
