"""Summarize the final, unique checks and copy only synthetic, shareable evidence."""
from pathlib import Path
import hashlib
import json
import re
import shutil

ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / '_review/deep-audit-1.7.10-2026-10-19'
OUT = ROOT / 'requirements/evidence/1.7.10-deep-audit'

def load(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))

def main():
    OUT.mkdir(parents=True, exist_ok=True)
    classes = []
    for name in ['Feasibility179Test', 'Acceptance179RepositoryTest', 'Deep1710RepositoryTest', 'Deep1710UiTest', 'Remediation179UiTest']:
        text = (RAW / ('device-' + name + '.txt')).read_text(encoding='utf-8')
        ok = re.search(r'OK \((\d+) tests?\)', text)
        failed = re.search(r'Tests run: (\d+),\s+Failures: (\d+)', text)
        assert ok or failed, name
        count, failures = (int(ok[1]), 0) if ok else (int(failed[1]), int(failed[2]))
        methods = re.findall(r'^\d+\) (\w+)\(cn\.yanxu\.study\.' + name + r'\)', text, re.M)
        assert len(methods) == failures, name
        source = ROOT / 'tools/audit_1710' / (name + '.kt')
        assert len(re.findall(r'@Test\s+fun\s+', source.read_text(encoding='utf-8'))) == count, name
        classes.append({'class': name, 'run': count, 'passed': count - failures, 'failed': failures, 'failedMethods': methods})
    baseline = load(RAW / 'baseline.json')
    changed = [name for name, digest in baseline['sourceHashes'].items() if hashlib.sha256((ROOT / name).read_bytes()).hexdigest() != digest]
    plan = load(RAW / 'real-timetable-plan.json')
    drafts = load(RAW / 'draft-inspection.json')
    coverage = load(RAW / 'quiz-coverage.json')
    current_ids = {task['id'] for task in plan['tasks']}
    draft_ids = {paper['taskId'] for paper in drafts['catalogue']}
    metrics = plan['metrics']
    report = {
        'date': '2026-10-19', 'version': '1.7.10', 'versionCode': 19,
        'releaseSha256': baseline['sha256'],
        'installedVerification': load(RAW / 'installed-apk-verification.json'),
        'sourceChangedDuringAudit': changed,
        'device': 'Android 13 API 33, owned yanxu-audit172 emulator, emulator-5556',
        'tests': {'run': sum(x['run'] for x in classes), 'passed': sum(x['passed'] for x in classes), 'failed': sum(x['failed'] for x in classes), 'skipped': 0, 'classes': classes},
        'plan': {'courses': len(plan['courses']), 'tasks': metrics['taskCount'], 'totalMinutes': metrics['totalMinutes'], 'daysWithTasks': metrics['daysWithTasks'], 'calendarDays': metrics['calendarDays'], 'lastDate': max(t['date'] for t in plan['tasks']), 'complete': metrics['summary']['complete'], 'dailyBudgetViolations': sum(row['minutes'] > row['budget'] for row in metrics['daily'].values()), 'maxDailyMinutes': max(row['minutes'] for row in metrics['daily'].values()), 'maxConsecutiveDays': metrics['maxConsecutiveStudyDays'], 'vocabulary': {k: v for k, v in metrics['tracks']['english-vocabulary'].items() if k != 'foundationTasks'}},
        'quizCoverage': {key: coverage[key] for key in ['taskCount', 'availablePapers', 'bindingRecords']},
        'draftSnapshot': {key: drafts[key] for key in ['papers', 'h6Papers', 'questions', 'structuralProblems', 'duplicateTaskIds', 'duplicateQuestionIds']},
        'draftTaskIdsMatchingThisPlan': len(current_ids & draft_ids),
        'limitations': ['Synthetic controlled test data; no personal device or private learning database used.', '55 unique checks are composed from final per-class logs; repeated runs are not added together.', 'Failure scenarios were selected deliberately; the ratio is not a user defect rate.', 'Question structure checks do not establish semantic correctness or postgraduate exam difficulty.', 'Draft authoring/rework continued after the frozen snapshot; drafts are not installed quiz bindings.', 'No fresh full lint, physical-device, Android 16, TalkBack, or upgrade/reboot test in this run.']
    }
    assert report['tests']['run'] == 55 and report['tests']['failed'] == 13
    # Another author may edit question assets while the delivered APK remains unchanged.
    # Never label those unbuilt edits as tested, or overwrite them to make a snapshot clean.
    assert not [name for name in changed if name.endswith('.kt')], 'Review newly changed implementation separately'
    if changed:
        report['limitations'].append('Concurrent question-asset edits listed above are outside the frozen release and have not been accepted by these tests.')
    (OUT / 'summary.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    observations = {}
    for name in ['section-cursor', 'section-locator', 'complete-changed-bookmark', 'carry-paper', 'stale-submit', 'duplicate-question-id', 'future-bookmark-paper', 'hidden-cutoff']:
        observations[name] = load(RAW / 'device-files' / ('deep1710-' + name + '.json'))
    observations['clearedChoiceDraft'] = load(RAW / 'device-files/deep1710-ui-clear-choice.json')
    (OUT / 'observations.json').write_text(json.dumps(observations, ensure_ascii=False, indent=2), encoding='utf-8')
    for name in ['completed-result', 'running-home', 'carry-paper-buttons', 'finish-section-buttons']:
        shutil.copy2(RAW / 'device-files' / ('deep1710-ui-' + name + '.png'), OUT / (name + '.png'))
    print(json.dumps({'tests': {k: v for k, v in report['tests'].items() if k != 'classes'}, 'sourceChanges': len(changed), 'draftPapers': drafts['papers'], 'questionCount': drafts['questions'], 'currentTasksWithQuiz': coverage['availablePapers']}, ensure_ascii=False))

if __name__ == '__main__':
    main()
