"""Deduplicate by class+method, allowing a diagnosed UI method to be retested alone."""
from pathlib import Path
import hashlib
import json
import re
import shutil
from prepare_acceptance import ROOT,E,H,SHA,CLASSES

OUT=ROOT/'requirements/evidence/1.7.16-independent-acceptance'

def load(p):return json.loads(p.read_text(encoding='utf-8-sig'))

def parse(p):
    s=p.read_text(encoding='utf-8')
    ok=re.search(r'OK \((\d+) tests?\)',s)
    bad=re.search(r'Tests run: (\d+),\s+Failures: (\d+)',s)
    assert ok or bad,p.name
    count,failures=(int(ok[1]),0) if ok else (int(bad[1]),int(bad[2]))
    starts=list(re.finditer(r'^\d+\) (\w+)\(cn\.yanxu\.study\.\w+\)',s,re.M))
    failed={m[1]:s[m.start():starts[i+1].start() if i+1<len(starts) else len(s)] for i,m in enumerate(starts)}
    assert len(failed)==failures,p.name
    return count,failed

def main():
    OUT.mkdir(parents=True,exist_ok=True)
    rows=[]
    for cls in CLASSES:
        source=(H/'app/src/androidTest/java/cn/yanxu/study'/(cls+'.kt')).read_text(encoding='utf-8')
        methods=re.findall(r'@Test\s+fun\s+(\w+)',source)
        base=E/('device-'+cls+'.txt');count,failed=parse(base)
        assert count==len(methods),cls
        for method in methods:
            path=base;reason=failed.get(method)
            override=E/('device-'+cls+'-'+method+'.txt')
            if override.exists():
                n,errors=parse(override);assert n==1,override.name
                path=override;reason=errors.get(method)
            assert not reason or 'ComposeTimeoutException' not in reason,'Unresolved automation timeout: '+method
            rows.append({'class':cls,'method':method,'passed':reason is None,'log':path.name,'failure':reason.splitlines()[2:8] if reason else []})
    baseline=load(E/'baseline.json')
    changed=[name for name,digest in baseline['sourceHashes'].items() if hashlib.sha256((ROOT/name).read_bytes()).hexdigest()!=digest]
    assert not changed,'Review any newly changed app sources separately'
    assert load(E/'installed-verification.json')['releaseSha256']==SHA
    summary={'version':'1.7.16','code':25,'sha256':SHA,'device':'yanxu-independent1716 / emulator-5560 / Android13 API33',
             'tests':{'run':len(rows),'passed':sum(r['passed'] for r in rows),'failed':sum(not r['passed'] for r in rows),'skipped':0,'cases':rows},
             'baselineRegression':{'run':sum(r['class'] in CLASSES[:3] for r in rows),'passed':sum(r['passed'] and r['class'] in CLASSES[:3] for r in rows)},
             'sourceChangesAfterFreeze':changed,
             'limitations':['Synthetic data on a new independently owned AVD; no phone or peer emulator data cleared.',
                            'Screen-off timer run is on an emulator, not physical deep sleep, process kill or reboot.',
                            'System picker uses real DocumentsUI and Downloads; other OEM providers not accepted.',
                            'Repository and UI probes are reported separately; not all ten requested groups are covered.',
                            'Question authoring/intake paused. Synthetic five-question fixtures test app mechanics only.',
                            'Latest per-method result wins; repeated runs are not added together. Test APK revisions preserved in raw phases.']}
    (OUT/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    observations={}
    for p in sorted((E/'device-files').glob('accept1716-*.json')):
        if p.stem=='accept1716-ui-open-task-failure':continue
        observations[p.stem]=load(p)
    (OUT/'observations.json').write_text(json.dumps(observations,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    for name in ['picker-normal','picker-recreate','timer-screen-off','complete-undo','clear-note','finish-recreate']:
        p=E/'device-files'/('accept1716-ui-'+name+'.png')
        if p.exists():shutil.copy2(p,OUT/(name+'.png'))
    print(json.dumps({'tests':{k:v for k,v in summary['tests'].items() if k!='cases'},'failedMethods':[r['method'] for r in rows if not r['passed']],'baseline':summary['baselineRegression']},ensure_ascii=False))

if __name__=='__main__':main()
