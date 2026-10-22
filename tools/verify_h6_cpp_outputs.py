"""Compile and run every C++ snippet embedded in h6 quiz prompts, then check whether
the real stdout matches the option that `answers` points to.

stdin is taken from the prompt when it states something like "输入 `0`".
"""
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

BASE = Path(__file__).resolve().parents[1] / 'drafts/task-quizzes'
CODE = re.compile(r'(#include[^\n]*\n(?:[^\n]*\n)*?[^\n]*\})')
HAS_MAIN = re.compile(r'\bint\s+main\s*\(')
READS_STDIN = re.compile(r'\bcin\s*>>|\bscanf\s*\(|\bgetchar\s*\(')
STDIN_HINT = re.compile(r'输入\s*`([^`]*)`|输入\s*([\d\s\-.]+?)\s*[，。\n]')


def stdin_of(prompt):
    """Collect every value the prompt says will be typed, in order (supports
    "第一行输入 8，第二行输入 5" and "输入 `0`")."""
    vals = re.findall(r'输入\s*`([^`]*)`', prompt)
    if not vals:
        vals = re.findall(r'输入\s*(-?[\d.]+)', prompt)
    return '\n'.join(v.strip() for v in vals) if vals else None


def run(code, stdin=None):
    with tempfile.TemporaryDirectory() as td:
        src = Path(td) / 'a.cpp'
        exe = Path(td) / 'a.exe'
        src.write_text(code, encoding='utf-8')
        c = subprocess.run(['g++', '-std=c++17', '-Wall', '-o', str(exe), str(src)],
                           capture_output=True, text=True, timeout=60)
        if c.returncode != 0:
            return None, c.stderr.strip()[:300]
        data = (stdin + '\n') if stdin is not None else ''
        try:
            r = subprocess.run([str(exe)], input=data, capture_output=True, text=True, timeout=5)
        except subprocess.TimeoutExpired:
            return None, 'timeout'
        return r.stdout.strip(), None


def main():
    checked = skipped = mismatch = 0
    findings = []
    for qdir in sorted(BASE.glob('h6-*')):
        qp = qdir / 'questions.json'
        if not qp.exists():
            continue
        data = json.loads(qp.read_text(encoding='utf-8'))
        for q in data.get('questions', []):
            prompt = q.get('prompt', '')
            m = CODE.search(prompt)
            if not m or not HAS_MAIN.search(m.group(1)):
                continue
            code = m.group(1)
            stdin = stdin_of(prompt)
            if READS_STDIN.search(code) and stdin is None:
                skipped += 1
                continue
            out, err = run(code, stdin)
            if out is None:
                skipped += 1
                continue
            checked += 1
            opts = [o.strip() for o in q['options']]
            ans_texts = [opts[i] for i in q['answers']]
            norm = lambda s: re.sub(r'[\s"\'「」]', '', s)
            hit = any(norm(out) in norm(a) or norm(a) in norm(out) for a in ans_texts)
            if not hit:
                mismatch += 1
                findings.append((q['id'], out, ans_texts, opts, stdin))
    print(f'自动编译验证 {checked} 题，跳过 {skipped} 题（缺 stdin 或编译失败），不一致 {mismatch} 题')
    for qid, out, ans, opts, stdin in findings:
        print('=' * 60)
        print(qid, f'(stdin={stdin!r})')
        print(f'  实际输出: {out!r}')
        print(f'  答案指向: {ans}')
        print(f'  全部选项: {opts}')
    return 1 if findings else 0


if __name__ == '__main__':
    sys.exit(main())
