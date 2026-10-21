"""Commit only the paths you name, even if the shared index holds someone else's work.

This repository is used by several processes at once, and the git index is
shared.  A plain `git add` + `git commit` therefore commits *everything* that
happens to be staged, which twice pulled another process's files into this
project's commits.

`git commit --only -- <paths>` takes the working-tree content of exactly the
named paths and disregards whatever else is staged, leaving the other
process's staged entries in the index untouched.

    python tools/commit_only.py -m "message" -- path1 path2 ...

After committing it verifies that HEAD contains nothing outside the requested
paths, and fails loudly if it does.
"""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")


def git(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run(["git", *args], cwd=str(ROOT), capture_output=True,
                          text=True, encoding="utf-8", errors="replace")


def main() -> None:
    argv = sys.argv[1:]
    if not argv:
        print(__doc__)
        return
    if "-m" not in argv:
        print("用法: python tools/commit_only.py -m \"<message>\" -- <path> [<path> ...]")
        sys.exit(2)
    msg = argv[argv.index("-m") + 1]
    rest = argv[argv.index("-m") + 2:]
    if rest and rest[0] == "--":
        rest = rest[1:]
    paths = [p for p in rest if not p.startswith("-")]
    if not paths:
        print("没有指定任何路径，放弃提交。")
        sys.exit(2)

    print(f"准备提交 {len(paths)} 个路径：")
    for p in paths:
        print(f"  {p}")

    r = git("add", "--", *paths)
    if r.returncode != 0:
        print("git add 失败：\n" + r.stderr)
        sys.exit(1)

    r = git("diff", "--cached", "--check", "--", *paths)
    if r.returncode != 0:
        print("git diff --cached --check 未通过：\n" + r.stdout + r.stderr)
        sys.exit(1)

    r = git("commit", "--only", "-m", msg, "--", *paths)
    if r.returncode != 0:
        print("提交失败：\n" + r.stdout + r.stderr)
        sys.exit(1)
    print(r.stdout.strip().splitlines()[-1] if r.stdout.strip() else "已提交")

    r = git("show", "--name-only", "--pretty=format:", "HEAD")
    touched = [x for x in r.stdout.splitlines() if x.strip()]
    # 请求的路径可能是目录，git 列出的是目录内的文件；先把请求路径展开成文件集合
    requested: set[str] = set()
    for p in paths:
        full = (ROOT / p)
        if full.is_dir():
            for f in full.rglob("*"):
                if f.is_file():
                    requested.add(f.relative_to(ROOT).as_posix())
        else:
            requested.add(p.replace("\\", "/"))
    extra = [x for x in touched if x not in requested]
    if extra:
        print("!! 警告：本次提交包含未请求的路径：")
        for e in extra:
            print("   ", e)
        sys.exit(3)
    print(f"校验通过：本次提交只含 {len(touched)} 个请求路径内的文件。")

    r = git("rev-parse", "HEAD")
    print("HEAD =", r.stdout.strip())


if __name__ == "__main__":
    main()
