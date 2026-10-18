"""Package the user's network notes, explanations and exercises with verified PDF pages."""
import json,re
from pathlib import Path
from pypdf import PdfReader

ROOT=Path(__file__).resolve().parents[1]
folder=ROOT/'学习资料/计算机通信与网络_知识点全覆盖例题与融合题版'
source=folder/'复现脚本'
def read(name):return json.loads((source/name).read_text(encoding='utf-8-sig'))
points=read('kp_struct.json')['points']
explain={p['code']:p['explain'] for f in sorted(source.glob('e_*.json')) for p in read(f.name)}
questions={p['code']:p['questions'] for f in sorted(source.glob('q_m*.json')) for p in read(f.name)}
pdf=next(folder.glob('*.pdf'));reader=PdfReader(pdf)
pages={}
for index,page in enumerate(reader.pages):
    text=page.extract_text() or ''
    if 'KNOWLEDGE POINT' not in text:continue
    for p in points:
        if re.search(r'\b'+re.escape(p['code'])+r'\s',text):pages[p['code']]=index+1
assert len(pages)==len(points)==59
result=[]
for p in points:
    start=pages[p['code']];examples=questions[p['code']]
    assert len(examples)==6
    for q in examples:
        q['page']=start+3+(q['no']-1)//2
        assert q['stem'][:8].replace(' ','') in (reader.pages[q['page']-1].extract_text() or '').replace('\n','').replace(' ','')
    result.append(dict(code=p['code'],title=p['title'],definition=p['def'],rules=p['rules'],trap=p['trap'],explanations=explain[p['code']],examples=examples,firstPage=start,lastPage=start+5))
asset=dict(title=pdf.stem,pdfFile=pdf.name,points=result)
(ROOT/'app/src/main/assets/local_study_materials.json').write_text(json.dumps(asset,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(f'PASS: {len(result)} local topics, {sum(len(p["examples"]) for p in result)} examples, each PDF page verified')
