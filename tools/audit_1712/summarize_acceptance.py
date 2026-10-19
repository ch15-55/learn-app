"""Summarize final per-class logs without assuming any acceptance target passed."""
from pathlib import Path
from collections import Counter
import hashlib
import json
import re
import shutil
import zipfile
from prepare_acceptance import ROOT, E, H, SHA

OUT = ROOT / 'requirements/evidence/1.7.12-independent-acceptance'
CLASSES = ['Feasibility179Test', 'Acceptance179RepositoryTest', 'Deep1710RepositoryTest',
           'Deep1710UiTest', 'Remediation179UiTest', 'Acceptance1711RepositoryTest',
           'Acceptance1711UiTest', 'Acceptance1712RepositoryTest', 'Acceptance1712UiTest']

def load(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))

def main():
    OUT.mkdir(parents=True, exist_ok=True)
    classes = []
    for name in CLASSES:
        log = (E / ('device-' + name + '.txt')).read_text(encoding='utf-8')
        ok = re.search(r'OK \((\d+) tests?\)', log)
        bad = re.search(r'Tests run: (\d+),\s+Failures: (\d+)', log)
        assert ok or bad, name
        count, failures = (int(ok[1]), 0) if ok else (int(bad[1]), int(bad[2]))
        methods = re.findall(r'^\d+\) (\w+)\(cn\.yanxu\.study\.' + name + r'\)', log, re.M)
        source = (H / 'app/src/androidTest/java/cn/yanxu/study' / (name + '.kt')).read_text(encoding='utf-8')
        assert len(re.findall(r'@Test\s+fun\s+', source)) == count, name
        assert len(methods) == failures, name
        assert 'ComposeTimeoutException' not in log, 'Diagnose automation timeouts before classifying product failures'
        classes.append(dict(name=name, run=count, passed=count-failures, failed=failures, failedMethods=methods))
    baseline = load(E / 'baseline.json')
    changes = [p for p, digest in baseline['sourceHashes'].items()
               if hashlib.sha256((ROOT / p).read_bytes()).hexdigest() != digest]
    assert not changes, 'Frozen target sources changed; classify these separately'
    assert load(E / 'installed-verification.json')['sha256'] == SHA
    coverage = load(E / 'device-files/accept1711-real-coverage.json')
    with zipfile.ZipFile(E / 'tested-release.apk') as archive:
        papers = json.loads(archive.read('assets/horizon_task_quizzes.json'))['papers']
    questions = [q for p in papers for q in p['questions']]
    problems = []
    for p in papers:
        if len(p['questions']) != 5: problems.append([p['taskId'], 'count'])
        for q in p['questions']:
            if (len(q['options']) != 4 or len(set(q['options'])) != 4 or not q['answers'] or
                len(set(q['answers'])) != len(q['answers']) or
                any(type(i) is not int or not 0 <= i < 4 for i in q['answers']) or
                q.get('coversCurrent') is not True):
                problems.append([p['taskId'], q['id'], 'structure'])
    catalog = dict(papers=len(papers), questions=len(questions), applied=sum(q.get('applied') is True for q in questions),
                   duplicateQuestionIds=[k for k,v in Counter(q['id'] for q in questions).items() if v>1], structuralProblems=problems)
    summary = dict(version='1.7.12', code=21, sha256=SHA,
                   tests=dict(run=sum(c['run'] for c in classes), passed=sum(c['passed'] for c in classes),
                              failed=sum(c['failed'] for c in classes), skipped=0, classes=classes),
                   original55=dict(run=sum(c['run'] for c in classes[:5]), passed=sum(c['passed'] for c in classes[:5]),
                                   failed=sum(c['failed'] for c in classes[:5])),
                   original64=dict(run=sum(c['run'] for c in classes[:7]), passed=sum(c['passed'] for c in classes[:7]),
                                   failed=sum(c['failed'] for c in classes[:7])),
                   coverage={k:coverage[k] for k in ['tasks','ready','missing','byKind']},
                   packagedCatalog=catalog, sourceChangesAfterFreeze=changes,
                   limitations=['Synthetic data on separately owned API33 emulator; no private phone data.',
                                'Legacy draft is controlled-format replay, not seeded two-APK upgrade.',
                                'Old vocabulary form test uses Save OnClick semantics, not touch geometry.',
                                'Onboarding UI starts with cleared synthetic Room tables and bundled defaults; not a phone reinstall.',
                                'First five classes retain the earlier documented fixture adaptations.',
                                'Latest log per class only; retests are not counted again.',
                                'No physical-device, Android16, TalkBack, reboot, notification, full lint or exhaustive academic audit.'])
    (OUT / 'summary.json').write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding='utf-8')
    observations = {}
    for p in sorted((E / 'device-files').glob('accept171*-*.json')):
        value=load(p)
        if p.stem=='accept1711-real-coverage': value={k:value[k] for k in ['tasks','ready','missing','byKind']}
        observations[p.stem] = value
    (OUT / 'observations.json').write_text(json.dumps(observations, ensure_ascii=False, indent=2), encoding='utf-8')
    for name in ['accept1711-ui-zero-exercises', 'accept1711-ui-history-selections', 'accept1711-ui-today-vocabulary',
                 'accept1712-ui-onboarding-skip','accept1712-ui-onboarding-finish','accept1712-ui-growth-start',
                 'accept1712-ui-touch-today-vocabulary']:
        p=E / 'device-files' / (name+'.png')
        if p.exists(): shutil.copy2(p, OUT / (name+'.png'))
    print(json.dumps({k:summary[k] for k in ['version','tests','original55','coverage','packagedCatalog']},ensure_ascii=False))

if __name__ == '__main__':
    main()
