"""Watch the parallel author's h6 quiz batches without touching active files.

Runs the author's own _h6_check.py, then classifies each failing task:
  ACTIVE  - files modified within the last N minutes: another agent is writing it,
            report only, never edit
  STABLE  - untouched for N+ minutes and still failing: safe to fix
  PENDING - required files/directory missing entirely: not started yet
"""
import os
import subprocess
import sys
import time
from pathlib import Path

BASE = Path(__file__).resolve().parents[1] / 'drafts/task-quizzes'
CHECK = BASE / '_h6_check.py'
ACTIVE_MINUTES = 15


def newest(d: Path) -> float:
    ts = [p.stat().st_mtime for p in d.rglob('*') if p.is_file()]
    return max(ts) if ts else 0.0


def main():
    out = subprocess.run([sys.executable, str(CHECK)], cwd=BASE, capture_output=True, text=True)
    text = out.stdout
    print(text[-2000:] if len(text) > 2000 else text)

    problems = {}
    current = None
    for line in text.splitlines():
        s = line.strip()
        if s.startswith('✗'):
            safe = s[2:].split(':', 1)[0].strip()
            problems.setdefault(safe, []).append(s[2:].split(':', 1)[1].strip())

    now = time.time()
    active, stable, pending = [], [], []
    for safe, msgs in sorted(problems.items()):
        d = BASE / safe
        if not d.exists():
            pending.append((safe, msgs))
            continue
        age = (now - newest(d)) / 60
        (active if age < ACTIVE_MINUTES else stable).append((safe, msgs, age))

    print('=' * 70)
    print(f'ACTIVE（{ACTIVE_MINUTES} 分钟内仍在写入，只报告、不动文件）：{len(active)}')
    for safe, msgs, age in active:
        print(f'  {safe}  (最后写入 {age:.1f} 分钟前)')
        for m in msgs:
            print(f'      - {m}')
    print(f'STABLE（已稳定但仍有问题，可修正）：{len(stable)}')
    for safe, msgs, age in stable:
        print(f'  {safe}  (最后写入 {age:.1f} 分钟前)')
        for m in msgs:
            print(f'      - {m}')
    print(f'PENDING（尚未开始，缺少目录或整套文件）：{len(pending)}')
    for safe, msgs in pending[:10]:
        print(f'  {safe}')

    print('=' * 70)
    total = len(active) + len(stable) + len(pending)
    print(f'合计问题任务 {total}；需人工修正 {len(stable)}，勿动 {len(active)}，未开始 {len(pending)}')
    return 1 if stable else 0


if __name__ == '__main__':
    sys.exit(main())
