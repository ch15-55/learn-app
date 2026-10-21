"""h6 任务卷「难度下限」机器校验器。

背景
----
本项目已废止「20% 简单题」规则，题目作为考核/训练/小测使用时，
新通过题的难度下限为「中等」。这条规则此前只在知识点稿
（`tools/check_quiz_rework.py`，150 节点）上有机器校验，
**h6 任务卷这一侧没有**——405 份任务卷 / 2,025 题的难度可以任意低而不被拦下。

h6 的难度存放位置与知识点稿不同：
- 知识点稿：题目对象自带 `difficulty` 字段；
- h6 任务卷：`questions.json` 里**没有**难度字段，难度写在
  `manifest.json` 的 `manifest.questions[].difficulty`，`mode` 同理。
所以本脚本按 manifest 侧读难度。

本脚本只做**门槛校验**，不做内容判断：
- q1/q2 等早期槽位不得标 difficulty=1（简单题已废止，1 仅保留历史兼容语义）；
- 全卷不得出现 difficulty=1；
- `scope.taskDifficulty` 标 1（简单）的卷，其 manifest 题目难度必须全部 ≥2；
- manifest 题目难度取值必须落在 {2,3}（3=较难）；
- 题目 id 与 manifest 元数据必须一一对应，不允许漂移。

用法
----
    python tools/check_h6_difficulty_floor.py            # 全量，exit 1 表示有违规
    python tools/check_h6_difficulty_floor.py --json     # 机器可读输出
    python tools/check_h6_difficulty_floor.py --quiet     # 只输出计数

退出码
------
0 = 全部通过；1 = 有违规项。
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

BASE = Path(__file__).resolve().parents[1] / 'drafts' / 'task-quizzes'
LEGAL_DIFFICULTIES = (2, 3)


def iter_task_dirs():
    """遍历全部任务卷源稿目录（含 h6-* 与 r6-* 旧稿），排除备份与临时目录。"""
    if not BASE.is_dir():
        return
    for d in sorted(BASE.iterdir()):
        if not d.is_dir() or d.name.startswith('_'):
            continue
        if not (d / 'questions.json').exists():
            continue
        yield d


def check_task(d: Path):
    """返回 (violations, stats)；violations 为 [(qid_or_dir, message), ...]。"""
    violations = []
    stats = {'tasks': 0, 'questions': 0, 'difficulty_hist': {}, 'low_tasks': 0}

    try:
        questions = json.loads((d / 'questions.json').read_text(encoding='utf-8'))
    except Exception as exc:  # noqa: BLE001
        return [(d.name, f'questions.json 无法解析：{exc}')], stats

    manifest = {}
    mp = d / 'manifest.json'
    if mp.exists():
        try:
            manifest = json.loads(mp.read_text(encoding='utf-8'))
        except Exception as exc:  # noqa: BLE001
            violations.append((d.name, f'manifest.json 无法解析：{exc}'))
            return violations, stats

    stats['tasks'] += 1
    meta_by_id = {}
    for item in (manifest.get('questions') or []):
        if isinstance(item, dict) and item.get('id'):
            meta_by_id[item['id']] = item

    task_difficulty = ((manifest.get('scope') or {}).get('taskDifficulty'))
    simple_task = task_difficulty == 1
    simple_task_questions = []

    for q in questions.get('questions', []):
        qid = q.get('id', '?')
        stats['questions'] += 1
        meta = meta_by_id.get(qid)
        if meta is None:
            violations.append((qid, f'题目在 manifest.questions 中无对应元数据（难度/模式无法核验）'))
            continue
        diff = meta.get('difficulty')
        stats['difficulty_hist'][diff] = stats['difficulty_hist'].get(diff, 0) + 1
        if diff not in LEGAL_DIFFICULTIES:
            if diff == 1:
                violations.append((qid, 'difficulty=1（简单题已废止，新通过题下限为中等）'))
                if simple_task:
                    simple_task_questions.append(qid)
            else:
                violations.append((qid, f'difficulty 取值非法：{diff!r}，应为 2(中等) 或 3(较难)'))

    # 任务级问题只报一次，不与题目级重复计数
    if simple_task_questions:
        stats['low_tasks'] += 1
        violations.append((d.name, f'任务 scope.taskDifficulty=1（简单），'
                                   f'其中 {len(simple_task_questions)} 道题难度为 1，需随题目一并升级'))

    # manifest 有、questions 没有的孤儿元数据
    q_ids = {q.get('id') for q in questions.get('questions', [])}
    for mid in meta_by_id:
        if mid not in q_ids:
            violations.append((mid, 'manifest.questions 中的元数据在 questions.json 里没有对应题目'))
    return violations, stats


def main() -> int:
    ap = argparse.ArgumentParser(description='h6 任务卷难度下限校验')
    ap.add_argument('--json', action='store_true', help='输出 JSON')
    ap.add_argument('--quiet', action='store_true', help='只输出计数')
    args = ap.parse_args()

    all_violations = []
    total = {'tasks': 0, 'questions': 0, 'difficulty_hist': {}, 'low_tasks': 0}
    for d in iter_task_dirs():
        v, s = check_task(d)
        all_violations.extend(v)
        total['tasks'] += s['tasks']
        total['questions'] += s['questions']
        total['low_tasks'] += s['low_tasks']
        for k, n in s['difficulty_hist'].items():
            total['difficulty_hist'][k] = total['difficulty_hist'].get(k, 0) + n

    if args.json:
        print(json.dumps({
            'ok': not all_violations,
            'tasks': total['tasks'],
            'questions': total['questions'],
            'difficulty_hist': {str(k): v for k, v in sorted(
                total['difficulty_hist'].items(), key=lambda kv: str(kv[0]))},
            'violations': [{'id': a, 'message': b} for a, b in all_violations],
        }, ensure_ascii=False, indent=2))
        return 1 if all_violations else 0

    if not args.quiet:
        print('== h6 任务卷难度下限校验 ==')
        print(f'任务卷 {total["tasks"]} 份 / 题目 {total["questions"]} 道')
        hist = {str(k): v for k, v in sorted(total['difficulty_hist'].items(), key=lambda kv: str(kv[0]))}
        print('难度分布：', hist)
        print('合法取值：2(中等) / 3(较难)；difficulty=1 属已废止的简单题')
        print('-' * 60)
        if all_violations:
            for qid, msg in all_violations:
                print(f'FAIL {qid}: {msg}')
            print(f'\n共 {len(all_violations)} 处违规')
        else:
            print('全部通过：无 difficulty=1，难度取值合法，元数据无漂移')
    else:
        print(f'tasks={total["tasks"]} questions={total["questions"]} '
              f'violations={len(all_violations)}')
    return 1 if all_violations else 0


if __name__ == '__main__':
    sys.exit(main())
