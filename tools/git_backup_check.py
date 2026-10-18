"""Check the exact staged snapshot before committing/pushing. Never print secret values."""
from pathlib import Path
import json
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]


def git(*args):
    result = subprocess.run(['git', '-C', str(ROOT), *args], capture_output=True)
    if result.returncode:
        raise RuntimeError(result.stderr.decode('utf-8', errors='replace'))
    return result.stdout


def main():
    changed = {p.decode('utf-8') for p in git('diff', '--cached', '--name-only', '--diff-filter=ACMR', '-z').split(b'\0') if p}
    entries = []
    problems = []
    for line in git('ls-files', '--stage', '-z').split(b'\0'):
        if not line:
            continue
        meta, path = line.split(b'\t', 1)
        mode, sha, stage = meta.split()
        name = path.decode('utf-8')
        if name not in changed:
            continue
        if stage != b'0':
            problems.append((name, 'unresolved index stage'))
        if mode == b'160000':
            problems.append((name, 'unexpected embedded repository'))
            continue
        entries.append((name, sha.decode('ascii')))

    payload = ''.join(sha+'\n' for _, sha in entries).encode('ascii')
    result = subprocess.run(['git', '-C', str(ROOT), 'cat-file', '--batch'], input=payload, capture_output=True, check=True)
    data = result.stdout
    offset = 0
    secret_patterns = [
        rb'gh[pousr]_[A-Za-z0-9]{30,}',
        rb'github_pat_[A-Za-z0-9_]{40,}',
        rb'sk-(?:proj-)?[A-Za-z0-9_-]{32,}',
        rb'AKIA[0-9A-Z]{16}',
        rb'-----BEGIN (?:[A-Z ]+)?PRIVATE KEY-----',
    ]
    total = 0
    for name, sha in entries:
        end = data.index(b'\n', offset)
        head = data[offset:end].split()
        assert head[0].decode() == sha and head[1] == b'blob', name
        size = int(head[2]); content = data[end+1:end+1+size]; offset = end+size+2; total += size
        parts = Path(name).parts
        lower = name.lower()
        private_path = any(p in {'.workbuddy', '.workbuddy-ai', '_review', '_backup', '学习资料'} for p in parts)
        private_path |= Path(name).name == 'local.properties'
        private_path |= Path(name).name.startswith('.env') and Path(name).name != '.env.example'
        private_path |= lower.endswith(('.apk', '.jks', '.keystore', '.pem', '.p12', '.pfx', '.db', '.db-shm', '.db-wal', '.sqlite', '.sqlite3'))
        private_path |= lower.startswith('dist/') and lower.endswith('.zip')
        if private_path:
            problems.append((name, 'local/private file must not be staged'))
        if size >= 95*1024*1024:
            problems.append((name, 'file exceeds backup size limit'))
        if any(re.search(pattern, content) for pattern in secret_patterns):
            problems.append((name, 'possible credential/private key; inspect locally'))
        if lower.endswith('.json'):
            try:
                json.loads(content.decode('utf-8-sig'))
            except (UnicodeError, ValueError):
                problems.append((name, 'staged JSON is incomplete or invalid'))
    for name, message in problems:
        print(f'FAIL {name}: {message}')
    print(f'STAGED_CHECK files={len(entries)} bytes={total} problems={len(problems)}')
    return 1 if problems else 0


if __name__ == '__main__':
    sys.exit(main())
