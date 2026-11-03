"""只读复核本报告及磁盘原始证据；不运行 App、Gradle、adb 或服务。"""
from pathlib import Path
import argparse, collections, csv, hashlib, json, math, re, sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
DOC = Path(__file__).resolve().parent
OUT = ROOT / 'build/comprehensive-evaluation-20261103/root'
STATUSES = ('通过', '失败', '执行错误', '跳过', '未执行', '不适用')

def read_json(p):
    return json.loads(Path(p).read_text(encoding='utf-8-sig'))

def nearest(values, q):
    if not values:
        raise ValueError('missing successful samples')
    return sorted(values)[math.ceil(len(values)*q)-1]

def samples(d):
    rows = d['samples']
    formal = [r for r in rows if not r['warmup']]
    if len(formal) != d['expected'] or len({r['sample'] for r in rows}) != len(rows):
        raise ValueError('missing/duplicate formal sample')
    metric = 'interactiveFrameObservedMs' if 'interactiveFrameObservedMs' in rows[0] else ('totalMs' if 'totalMs' in rows[0] else 'ms')
    ok = [r for r in formal if r['ok']]
    vals = [r[metric] for r in ok]
    result = dict(read=len(formal), expected=d['expected'], omitted=d['expected']-len(formal), success=len(ok), failure=len(formal)-len(ok), allRows=len(rows), warmup=len(rows)-len(formal), metric=metric, p50Ms=nearest(vals,.5), p95Ms=nearest(vals,.95))
    for k in ('p50Ms','p95Ms'):
        if d[k] != result[k]:
            raise ValueError('self-reported percentile differs: '+k)
    for k in ('success','failure','attempts','omitted'):
        if d[k] != result.get(k,result['read']):
            raise ValueError('self-reported count differs: '+k)
    return result

def coverage(plan, rows):
    ids=[r['id'] for r in rows]
    expected=[r['id'] for r in plan]
    if len(set(ids))!=len(ids) or len(set(expected))!=len(expected):
        raise ValueError('duplicate check id')
    invalid=[r['id'] for r in rows if r['status'] not in STATUSES]
    if invalid:
        raise ValueError('invalid status')
    return dict(planned=len(expected), read=len(rows), states={s:sum(r['status']==s for r in rows) for s in STATUSES}, omitted=sorted(set(expected)-set(ids)), unexpected=sorted(set(ids)-set(expected)))

def compact_count(text):
    found=re.findall(r'OK \((\d+) tests?\)',text)
    if len(found)!=1 or 'FAILURES!!!' in text:
        raise ValueError('missing/contradictory compact terminal result')
    return int(found[0])

def raw_recount():
    result={}
    perf=[]
    for name in ('v06-cold-start-small.json','v06-cold-start-medium.json','v06-cold-start-nearLimit.json','v06-search-small.json','v06-search-medium.json','v06-search-nearLimit.json','v06-save-refresh-nearLimit.json','v06-backup-restore-nearLimit.json','v06-backup-restore-nearLimit-api36.json'):
        p=ROOT/'build/acceptance-20261102'/name
        d=read_json(p); r=samples(d); r.update(path=p.relative_to(ROOT).as_posix(),scenario=d['scenario'],tier=d['tier'],sdk=d.get('sdk'),device=d.get('device'))
        if 'platformTotalTimeMs' in d['samples'][0]:
            vals=[x['platformTotalTimeMs'] for x in d['samples'] if not x['warmup'] and x['ok']]
            r['platformTotalTimeMs']={'p50':nearest(vals,.5),'p95':nearest(vals,.95)}
        if 'peakJavaBytes' in d['samples'][0]:
            r['sampledMaxAllRows']={k:max(x[k] for x in d['samples']) for k in ('peakJavaBytes','peakNativeBytes','peakPssKb')}
        perf.append(r)
    result['performance']=perf
    papers=read_json(ROOT/'app/src/main/assets/horizon_task_quizzes.json')['papers']
    units={x['unitId'] for x in papers}
    tasks=read_json(ROOT/'build/reliability-20261031/quiz-scope.json')['tasks']
    result['content']={'papers':len(papers),'questions':sum(len(x['questions']) for x in papers),'reviewStatus':dict(collections.Counter(x['reviewStatus'] for x in papers)),'historicalScopeRead':len(tasks),'currentAssetMissingUnits':[x['unitId'] for x in tasks if x['unitId'] not in units],'runtimeAppliedQuizIncluded':False,'runtimeVocabularyIncluded':False}
    xmls=list((ROOT/'app/build/test-results/testDebugUnitTest').glob('TEST-*.xml'))
    suites=[ET.parse(p).getroot() for p in xmls]
    cases=[x for s in suites for x in s.findall('testcase')]
    compiled={'.'.join(p.relative_to(ROOT/'app/build/tmp/kotlin-classes/debugUnitTest').with_suffix('').parts) for p in (ROOT/'app/build/tmp/kotlin-classes/debugUnitTest').rglob('*Test.class') if '$' not in p.name}
    suite_ids={s.attrib['name'] for s in suites}
    result['jvm']={'filesRead':len(xmls),'classesExpected':len(compiled),'casesRead':len(cases),'casesExpected':sum(int(s.attrib['tests']) for s in suites),'caseExpectedBasis':'同份XML的tests表头；未独立枚举测试方法','methodCoverageVerified':False,'failed':sum(x.find('failure') is not None for x in cases),'errors':sum(x.find('error') is not None for x in cases),'skipped':sum(x.find('skipped') is not None for x in cases),'omittedClasses':sorted(compiled-suite_ids),'unexpectedClasses':sorted(suite_ids-compiled)}
    issues=ET.parse(ROOT/'app/build/reports/lint-results-debug.xml').getroot().findall('issue')
    result['lint']=dict(collections.Counter(x.attrib['severity'] for x in issues))
    # Recount instrument final events, not OK labels alone. Failed trials stay separate.
    instrument=[]
    dirs=[ROOT/'build/acceptance-20261102',ROOT/'build/audit-fix-20261102/round4',ROOT/'build/audit-fix-20261102/round4/device-streams']
    for folder in dirs:
        for p in sorted(folder.glob('*.txt')):
            text=p.read_text(encoding='utf-8-sig',errors='replace')
            codes=[int(x) for x in re.findall(r'^INSTRUMENTATION_STATUS_CODE: (-?\d+)\s*$',text,re.M)]
            if codes:
                instrument.append({'path':p.relative_to(ROOT).as_posix(),'passed':codes.count(0),'failed':codes.count(-2),'errors':codes.count(-1),'started':codes.count(1),'otherCodes':[x for x in codes if x not in (0,1,-1,-2)],'terminalMarker':'INSTRUMENTATION_CODE:' in text})
    result['instrumentation']=instrument
    folder=ROOT/'build/audit-fix-20261102/round4'
    historical={'devices':{},'loops':[],'upgrade':[]}
    names=('A39MaterialCapacityDeviceTest','AuditFix20261102Round2DeviceTest','AuditFix20261102Round3ExamWeekDeviceTest','AuditFix20261102Round4ReminderQueueDeviceTest','PaperExamDeviceTest','PrintPdfDeviceTest')
    for serial in ('5795','5797'):
        historical['devices'][serial]=[compact_count((folder/f'device-127.0.0.1_{serial}-{name}.txt').read_text(encoding='utf-8-sig')) for name in names]
        report=(folder/f'device-streams/upgrade-127.0.0.1_{serial}-report.txt').read_text(encoding='utf-8-sig')
        historical['upgrade'].append({'serial':serial,'externalSteps':len(re.findall(r'^\[OK\]',report,re.M)),'seed':compact_count((folder/f'device-streams/upgrade-127.0.0.1_{serial}-seed.txt').read_text(encoding='utf-8-sig')),'readback':compact_count((folder/f'device-streams/upgrade-127.0.0.1_{serial}-readback.txt').read_text(encoding='utf-8-sig'))})
    historical['loops']=[compact_count((folder/f'after-fix-api36-loop{i}.txt').read_text(encoding='utf-8-sig')) for i in range(1,9)]
    result['historical']=historical
    return result

def self_test():
    n=0
    d={'expected':2,'attempts':2,'success':1,'failure':1,'omitted':0,'p50Ms':10,'p95Ms':10,'samples':[{'sample':0,'warmup':False,'ok':True,'ms':10},{'sample':1,'warmup':False,'ok':False,'ms':-1}]}
    assert samples(d)['failure']==1; n+=1
    for bad in (dict(d,p95Ms=11),dict(d,samples=d['samples'][:1])):
        try: samples(bad)
        except ValueError: n+=1
        else: raise AssertionError('bad sample accepted')
    assert coverage([{'id':'X'}],[{'id':'X','status':'通过'}])['states']['通过']==1; n+=1
    assert coverage([{'id':'X'}],[])['omitted']==['X']; n+=1
    try: coverage([{'id':'X'}],[{'id':'X','status':'unknown'}])
    except ValueError: n+=1
    else: raise AssertionError('invalid status accepted')
    assert compact_count('OK (9 tests)')==9; n+=1
    for bad in ('OK (9 tests)\nFAILURES!!!',''):
        try: compact_count(bad)
        except ValueError: n+=1
        else: raise AssertionError('bad compact log accepted')
    return {'read':n,'expected':9,'passed':n,'omitted':9-n}

def main():
    ap=argparse.ArgumentParser(); ap.add_argument('--self-test',action='store_true'); ap.add_argument('--recount-only',action='store_true'); args=ap.parse_args()
    if args.self_test:
        r=self_test(); OUT.mkdir(parents=True,exist_ok=True); (OUT/'verifier-selftest.json').write_text(json.dumps(r),encoding='utf-8'); print(json.dumps(r)); return 0
    r=raw_recount(); OUT.mkdir(parents=True,exist_ok=True)
    if args.recount_only:
        (OUT/'recomputed.json').write_text(json.dumps(r,ensure_ascii=False,indent=2),encoding='utf-8'); print(json.dumps({'groupsRead':len(r['performance']),'groupsExpected':9,'omitted':9-len(r['performance']),'jvm':r['jvm'],'content':r['content']},ensure_ascii=False)); return 0
    plan=read_json(DOC/'review-plan.json')['checks']
    with (DOC/'coverage.csv').open(encoding='utf-8-sig',newline='') as f: rows=list(csv.DictReader(f))
    counts=coverage(plan,rows); r['coverage']=counts
    findings=read_json(DOC/'findings.json'); idx=read_json(DOC/'evidence-index.json')
    problems=[]
    if r['jvm']['casesRead']!=r['jvm']['casesExpected'] or r['jvm']['omittedClasses'] or r['jvm']['unexpectedClasses']:
        problems.append('JVM XML/compiled class completeness differs')
    if counts['omitted'] or counts['unexpected']: problems.append('coverage ID difference')
    if counts!=findings['coverage']: problems.append('coverage counts differ')
    by_eid={e['id']:e for e in idx['files']}
    for e in idx['files']:
        p=ROOT/e['path']
        if not p.is_file(): problems.append('missing evidence: '+e['path']); continue
        if hashlib.sha256(p.read_bytes()).hexdigest()!=e['sha256']: problems.append('changed evidence: '+e['path'])
    for row in rows:
        for eid in row['evidence'].split(';'):
            if eid and eid not in by_eid: problems.append('unknown evidence '+eid)
        if row['status'] in ('跳过','未执行','不适用') and not row['actual']: problems.append('missing reason '+row['id'])
    if any(r[k]!=findings['raw_recount'][k] for k in ('performance','jvm','content','historical')):
        problems.append('raw product evidence recount differs')
    r['findingCounts']={k:len(findings[k]) for k in ('defects','risks','unverified','suggestions','tool_issues')}
    r['evidence']={'read':len(idx['files']),'expected':len(idx['files']),'missing':sum(not (ROOT/e['path']).is_file() for e in idx['files'])}
    r['problems']=problems
    (OUT/'verification.json').write_text(json.dumps(r,ensure_ascii=False,indent=2),encoding='utf-8')
    print(json.dumps({k:r[k] for k in ('coverage','findingCounts','evidence','problems')},ensure_ascii=False))
    return int(bool(problems))

if __name__=='__main__':
    sys.exit(main())
