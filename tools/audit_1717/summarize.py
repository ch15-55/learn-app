"""Summarize unique targets, retaining failures and separating automation blocks."""
from pathlib import Path
import hashlib,json,re,shutil
from prepare import ROOT,E,H,SHA

def outcome(log,method):
    bad=set(re.findall(r'Error in ([^(\s]+)\(',log))
    if method in bad:
        part=log.split('Error in '+method+'(',1)[1].split('Error in ',1)[0].split('Time:',1)[0]
        status='unresolved_automation' if any(s in part for s in ['ComposeTimeoutException','Expected exactly','Failed: performScrollToNode']) else 'confirmed_failure'
        return status,part.strip()[:1600]
    assert 'OK (' in log or 'Tests run:' in log,'Missing completed instrumentation result'
    return 'pass',''

def main():
    rows=[]
    for cls in ['Acceptance1717ContractTest','Acceptance1717UiTest','Acceptance1716RepositoryTest']:
        source=H/'app/src/androidTest/java/cn/yanxu/study'/(cls+'.kt')
        methods=re.findall(r'@Test\s+fun\s+(\w+)\s*\(',source.read_text(encoding='utf-8'))
        base=E/('device-'+cls+'.txt');log=base.read_text(encoding='utf-8')
        # The last full UI run predates the one additional real-system-picker case.
        supplemental={'C39_realSystemPickerReadOnlyHealthCheck'} if cls=='Acceptance1717UiTest' else set()
        found=re.search(r'Tests run:\s*(\d+)',log) or re.search(r'OK \((\d+) tests?\)',log)
        assert found and int(found.group(1))==len(set(methods)-supplemental),(cls,methods)
        for method in methods:
            chosen=base;override=E/('device-'+cls+'-'+method+'.txt')
            if override.exists() and (method in supplemental or override.stat().st_mtime>base.stat().st_mtime):chosen=override
            assert method not in supplemental or chosen==override,method
            status,detail=outcome(chosen.read_text(encoding='utf-8'),method)
            rows.append({'class':cls,'method':method,'status':status,'rawLog':chosen.name,'detail':detail})
    assert len(rows)==len({(r['class'],r['method']) for r in rows})==41
    full={'F03','F06','C03','C05','C13','C17','C39','C45','C47','C57','C58','C59'}
    partial={'F07','C01','C07','C09','C18','C20','C40','C41','C51','C53','C60'}
    unverified={'C19','C49','C61'}
    remaining={'F01','F02','F04','F05','F08','F09','C02','C04','C06','C10','C11','C12','C14','C15','C16','C21','C22','C23','C24','C25','C27','C28','C29','C31','C32','C33','C34','C35','C36','C37','C38','C42','C43','C44','C46','C50','C56','C62'}
    rejected={'C26','C30','C48','C52','C54','C55'}
    groups=[full,partial,unverified,remaining,rejected]
    assert sum(map(len,groups))==len(set.union(*groups))==70
    assert len(full)==12 and len(partial)==11 and len(unverified)==3 and len(remaining)==38
    dest=ROOT/'requirements/evidence/1.7.17-independent-delivery';dest.mkdir(parents=True,exist_ok=True)
    summary={'target':'1.7.17/code26','releaseSha256':SHA,'releaseSourceCommit':'2f342ec94f981f3f08df841313a8a6097a01745b','environment':'Android13/API33, isolated synthetic records. Initial verified runs: yanxu-independent1716/5560. After another process installed code27 there, final C39 moved to newly created yanxu-independent1717-delivery/5562. No forced downgrade or clearing of contested device.','uniqueTargets':len(rows),'results':{status:sum(r['status']==status for r in rows) for status in ['pass','confirmed_failure','unresolved_automation']},'featureCounts':{'functionalAcceptance':12,'partial':11,'insufficientAcceptanceEvidence':3,'notImplementedInTestedRelease':38,'excluded':6},'featureIds':{'functionalAcceptance':sorted(full),'partial':sorted(partial),'insufficientAcceptanceEvidence':sorted(unverified),'notImplementedInTestedRelease':sorted(remaining),'excluded':sorted(rejected)},'scope':'Functional acceptance within tested release/API33 scenarios. Not full ten-group, all-font/layout, physical-device, upgrade, reboot, or release-package certification. Source work in progress excluded.'}
    (dest/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (dest/'observations.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (E/'harness-source').mkdir(exist_ok=True)
    for p in (H/'app/src/androidTest/java/cn/yanxu/study').glob('*.kt'):shutil.copy2(p,E/'harness-source'/p.name)
    for name in ['share-after-click','large-font-card','paper-create-edit-undo','health-real-picker','shortcut-roundtrip']:
        src=E/'device-files'/('accept1717-ui-'+name+'.png')
        assert src.is_file(),src
        shutil.copy2(src,dest/(name+'.png'))
    assert hashlib.sha256((E/'tested-release.apk').read_bytes()).hexdigest()==SHA
    (E/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(summary,ensure_ascii=False,indent=2))

if __name__=='__main__':main()
