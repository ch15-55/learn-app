"""Replace generic pitfalls and provide political subtopics without claiming future syllabus verification."""
import json
from pathlib import Path
root=Path(__file__).resolve().parents[1]
assets=root/'app/src/main/assets'
path=assets/'curriculum.json'
data=json.loads(path.read_text(encoding='utf-8'))
facts={};current=None
for line in (root/'requirements/quiz-facts.txt').read_text(encoding='utf-8-sig').splitlines():
    if line.startswith('@'):current=line[1:].strip();facts[current]=[]
    elif current and ' ~~ ' in line:facts[current].append(line.split(' ~~ '))
subtopics={
    'politics-144':'物质与意识、联系与发展、矛盾分析、实践与认识、真理与价值、社会存在与社会意识、人民群众与历史',
    'politics-145':'商品二因素、价值规律、货币与资本、剩余价值、资本积累、资本循环与周转、社会再生产',
    'politics-146':'理论形成的历史条件、新民主主义革命、社会主义改造、建设道路探索、改革开放与理论发展、历史经验辨析',
    'politics-147':'当年教材框架核对、核心概念及逻辑关系、重要论述的适用背景、发展与改革相关专题、依法治国相关专题、民生与生态相关专题、政策原文与年份核验',
    'politics-148':'近代中国社会与主要矛盾、不同救国方案、革命道路与历史转折、抗日战争与解放战争、建国与制度建立、改革开放的历史进程、事件时间线与因果辨析',
    'politics-149':'理想信念、人生观与价值观、道德判断、社会公德与职业道德、宪法与法律基础、权利义务与法治案例',
    'politics-150':'考试年度与来源核验、国内重大事件时间线、国际重大事件背景、政策主旨与条件、热点与基础理论联系、过期材料排除'
}
upgrade_path=assets/'content-upgrade.json'
previous=json.loads(upgrade_path.read_text(encoding='utf-8')) if upgrade_path.exists() else {}
for node in data['nodes']:
    correct,wrong=facts[node['id']][0]
    node['pitfalls']=f'易误判：{wrong}。核对：{correct}。'
    if node['id'] in subtopics:
        previous.setdefault(node['id'],{'oldObjective':node['objective']})
        node['objective']=subtopics[node['id']]
        previous[node['id']]['objective']=node['objective']
path.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
upgrade_path.write_text(json.dumps(previous,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(f'150 specific pitfalls; 7 political modules with {sum(len(x.split("、")) for x in subtopics.values())} concrete subtopics; official verification flags preserved')
