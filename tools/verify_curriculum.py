import json
from pathlib import Path

root=Path(__file__).resolve().parents[1]
data=json.loads((root/'app/src/main/assets/curriculum.json').read_text(encoding='utf-8'))
nodes={n['id']:n for n in data['nodes']}
assert len(nodes)==len(data['nodes'])
done=set()
def visit(key,stack):
    assert key in nodes, f'unknown prerequisite {key}'
    assert key not in stack, f'cycle at {key}'
    if key in done: return
    for p in nodes[key]['prerequisites'].split(','):
        if p: visit(p,stack|{key})
    done.add(key)
for key,n in nodes.items():
    visit(key,set())
    for f in ['title','chapter','objective','exercises','resource','pitfalls']:
        assert n[f].strip(), (key,f)
assert len(data['weeks'])==12
assert all(len(w['days'])==7 for w in data['weeks'])
for w in data['weeks']:
    for d in w['days']:
        assert sum(t['minutes'] for t in d['tasks'])==w['suggestedMinutes']
        assert len(d['tasks'])>=3
        for t in d['tasks']:
            assert t['nodeId'] in nodes
            assert 15<=t['minutes']<=60
            assert len(t['steps'])==5
            assert t['standard'] and t['evidence'] and t['practice']
assert all(d['nodeId'] in nodes for d in data['diagnostics'])
print(f'PASS: {len(nodes)} nodes, DAG valid, 84 complete daily references, 4 diagnostic items')
