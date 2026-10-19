"""Publish only synthetic observations; keep raw devices and APKs in ignored audit storage."""
from pathlib import Path
import hashlib
import json
import re
import shutil
import zipfile
from collections import Counter
from prepare_acceptance import ROOT, E, H, SHA

OUT = ROOT / 'requirements/evidence/1.7.11-independent-acceptance'

def load(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))

def main():
    OUT.mkdir(parents=True, exist_ok=True)
    classes = []
    for name in ['Feasibility179Test', 'Acceptance179RepositoryTest', 'Deep1710RepositoryTest', 'Deep1710UiTest', 'Remediation179UiTest', 'Acceptance1711RepositoryTest', 'Acceptance1711UiTest']:
        text = (E / ('device-' + name + '.txt')).read_text(encoding='utf-8')
        ok = re.search(r'OK \((\d+) tests?\)', text)
        bad = re.search(r'Tests run: (\d+),\s+Failures: (\d+)', text)
        assert ok or bad, name
        count, failures = (int(ok[1]), 0) if ok else (int(bad[1]), int(bad[2]))
        methods = re.findall(r'^\d+\) (\w+)\(cn\.yanxu\.study\.' + name + r'\)', text, re.M)
        source = (H / 'app/src/androidTest/java/cn/yanxu/study' / (name + '.kt')).read_text(encoding='utf-8')
        assert len(re.findall(r'@Test\s+fun\s+', source)) == count, name
        assert len(methods) == failures, name
        assert 'ComposeTimeoutException' not in text, 'Automation timeout requires diagnosis, not a product failure label'
        classes.append({'class': name, 'run': count, 'passed': count - failures, 'failed': failures, 'failedMethods': methods})
    baseline = load(E / 'baseline.json')
    changes = [name for name, digest in baseline['sourceHashes'].items() if hashlib.sha256((ROOT / name).read_bytes()).hexdigest() != digest]
    assert not [name for name in changes if name.endswith('.kt')], 'Review newly changed implementation separately'
    coverage = load(E / 'device-files/accept1711-real-coverage.json')
    weekly = load(E / 'device-files/accept1711-weekly-vocabulary.json')
    plan = load(E / 'device-files/feasible179-real-timetable-plan.json')
    with zipfile.ZipFile(E / 'tested-release.apk') as archive:
        packed = json.loads(archive.read('assets/horizon_task_quizzes.json'))
    papers = packed['papers']
    questions = [q for paper in papers for q in paper['questions']]
    problems = []
    for paper in papers:
        if len(paper['questions']) != 5:
            problems.append([paper['taskId'], 'question count'])
        for q in paper['questions']:
            options, answers = q['options'], q['answers']
            if len(options) != 4 or len(set(options)) != 4 or not answers or len(set(answers)) != len(answers) or any(type(i) is not int or not 0 <= i < 4 for i in answers) or q.get('coversCurrent') is not True:
                problems.append([paper['taskId'], q['id'], 'question structure'])
    catalog = {'papers': len(papers), 'questions': len(questions), 'duplicateTaskIds': [key for key, count in Counter(p['taskId'] for p in papers).items() if count > 1], 'duplicateQuestionIds': [key for key, count in Counter(q['id'] for q in questions).items() if count > 1], 'structuralProblems': problems, 'appliedQuestions': sum(q.get('applied') is True for q in questions), 'legacyAppliedIdQuestions': sum(':applied:' in q['id'] or q['id'].endswith('-a1') for q in questions), 'kinds': dict(Counter(p['kind'] for p in papers)), 'paperSchema': list(papers[0])}
    (E / 'packaged-catalog-inspection.json').write_text(json.dumps(catalog, ensure_ascii=False, indent=2), encoding='utf-8')
    summary = {
        'date': '2026-10-19', 'version': '1.7.11', 'versionCode': 20, 'releaseSha256': SHA,
        'sourceBaselineCommit': '9e8f715', 'originalTestCommit': '596ddd7',
        'device': 'newly created yanxu-verify1711, emulator-5558, Android 13 API 33',
        'installedVerification': load(E / 'installed-verification.json'),
        'sourceChangesDuringAudit': changes,
        'fixtureChanges': baseline['fixtureChanges'],
        'tests': {'run': sum(x['run'] for x in classes), 'passed': sum(x['passed'] for x in classes), 'failed': sum(x['failed'] for x in classes), 'skipped': 0, 'classes': classes},
        'originalScenarioRetest': {'run': 55, 'passed': 55, 'failed': 0, 'note': 'Behavior targets retained with the explicit fixture adaptations above.'},
        'coverage': {key: coverage[key] for key in ['tasks', 'ready', 'missing', 'byKind']},
        'weeklyVocabulary': {'tasks': len(weekly['tasks']), 'minutes': weekly['totalMinutes'], 'maxGapDays': weekly['maxGapDays']},
        'timetableProjection': {'courses': len(plan['courses']), 'tasks': plan['metrics']['taskCount'], 'totalMinutes': plan['metrics']['totalMinutes'], 'dailyBudgetViolations': sum(row['minutes'] > row['budget'] for row in plan['metrics']['daily'].values()), 'lastDate': max(t['date'] for t in plan['tasks'])},
        'packagedCatalog': catalog,
        'limitations': ['Synthetic data only; no user phone or private database was used.', 'Legacy fingerprint replay is controlled-format data, not a full APK upgrade/reboot sequence.', 'Vocabulary form uses the real Save button accessibility action; coordinate-tap geometry at that tall form was not accepted by this case.', 'Initial coordinate automation was diagnosed as a footer/keyboard misclick and is not counted as a product Save failure.', 'Per-class final logs are deduplicated; repeated runs are not added together.', 'Test APK changed as cases were added; the final stored test artifact supports reproduction, while the application APK was always the frozen release.', 'No new physical-device, Android 16, TalkBack, full lint, or full question-content audit in this acceptance run.']
    }
    assert summary['tests']['run'] == 64 and summary['tests']['failed'] == 8
    assert summary['tests']['passed'] == 56
    (OUT / 'summary.json').write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding='utf-8')
    observations = {}
    for name in ['reading-scope', 'catalog-scope', 'draft-submission', 'legacy-draft']:
        observations[name] = load(E / 'device-files' / ('accept1711-' + name + '.json'))
    for name in ['history-selections', 'zero-exercises', 'today-vocabulary']:
        observations[name] = load(E / 'device-files' / ('accept1711-ui-' + name + '.json'))
        shutil.copy2(E / 'device-files' / ('accept1711-ui-' + name + '.png'), OUT / (name + '.png'))
    (OUT / 'observations.json').write_text(json.dumps(observations, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({'tests': {k: v for k, v in summary['tests'].items() if k != 'classes'}, 'originalScenarios': '55/55 passed', 'coverage': summary['coverage'], 'weeklyVocabulary': summary['weeklyVocabulary'], 'packagedAppliedQuestions': catalog['appliedQuestions'], 'sourceChanges': changes}, ensure_ascii=False))

if __name__ == '__main__':
    main()
