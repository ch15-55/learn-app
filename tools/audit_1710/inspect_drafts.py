"""Inspect the frozen question snapshot; no question files or application data are changed."""
from pathlib import Path
import collections
import hashlib
import json

ROOT = Path(__file__).resolve().parents[2]
EVIDENCE = ROOT / '_review/deep-audit-1.7.10-2026-10-19'

def main():
    snapshot = EVIDENCE / 'frozen-drafts'
    assert snapshot.exists(), 'Use the frozen audit snapshot, not a moving authoring directory'
    papers = []
    problems = []
    task_ids = collections.Counter()
    question_ids = collections.Counter()
    for folder in sorted(snapshot.iterdir()):
        source = folder / 'questions.json'
        raw = source.read_bytes()
        paper = json.loads(raw.decode('utf-8-sig'))
        manifest = json.loads((folder / 'manifest.json').read_text(encoding='utf-8-sig'))
        questions = paper['questions']
        task_ids[paper['taskId']] += 1
        if len(questions) != 5:
            problems.append([folder.name, 'question count'])
        if paper['taskId'] != manifest['taskId'] or paper['nodeId'] != manifest['nodeId']:
            problems.append([folder.name, 'manifest identity mismatch'])
        for question in questions:
            question_ids[question['id']] += 1
            options, answers = question['options'], question['answers']
            if len(options) != 4 or len(set(options)) != 4 or not answers or len(set(answers)) != len(answers) or any(type(i) is not int or not 0 <= i < 4 for i in answers):
                problems.append([folder.name, question['id'], 'options/answers'])
        papers.append({'folder': folder.name, 'taskId': paper['taskId'], 'nodeId': paper['nodeId'], 'questions': len(questions), 'sha256': hashlib.sha256(raw).hexdigest()})
    result = {'papers': len(papers), 'h6Papers': sum(p['folder'].startswith('h6-') for p in papers), 'questions': sum(p['questions'] for p in papers), 'structuralProblems': problems, 'duplicateTaskIds': {k: v for k, v in task_ids.items() if v > 1}, 'duplicateQuestionIds': {k: v for k, v in question_ids.items() if v > 1}, 'catalogue': papers}
    (EVIDENCE / 'draft-inspection.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({k: v for k, v in result.items() if k != 'catalogue'}, ensure_ascii=False, indent=2))

if __name__ == '__main__':
    main()
