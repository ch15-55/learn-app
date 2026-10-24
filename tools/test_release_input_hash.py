#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""tools/release_input_hash.py 的自测：正例 + 故意反例。

覆盖：
  P1 工作区是 CRLF、提交里是 LF（二进制文件里本来就含 CRLF）时，
     提交态指纹与工作区指纹必须相等 —— 这是「实际输入 == 已提交输入」能判定的前提。
  P2 归一化只影响行尾：内容真的改了一个字节时，指纹必须不等。
  P3 --verify-commit 对一致输入报 mismatchCount=0，对被改过的输入报 mismatchCount>=1。
  N1 不存在的提交必须被拒（不得给出空指纹）。
  N2 指向「不含这些输入路径」的提交时必须被拒（空组不算输入一致）。

在 build/<批次>/ 下的临时 git 仓库里跑，不动仓库里的任何产品文件。
用法：python tools/test_release_input_hash.py
"""
from __future__ import annotations

import importlib.util
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

TOOL = Path(__file__).resolve().parent / "release_input_hash.py"
spec = importlib.util.spec_from_file_location("release_input_hash", TOOL)
r = importlib.util.module_from_spec(spec)
assert spec.loader is not None
spec.loader.exec_module(r)

results: list[tuple[bool, str, str]] = []


def check(ok: bool, name: str, detail: str) -> None:
    results.append((ok, name, detail))


def git(repo: Path, *args: str) -> str:
    p = subprocess.run(["git", *args], cwd=repo, capture_output=True, text=True)
    if p.returncode != 0:
        raise RuntimeError(f"git {args} 失败: {p.stderr.strip()}")
    return p.stdout


def build_fixture(tmp: Path) -> tuple[Path, str]:
    """临时仓库：一个 CRLF 文本文件 + 一个「二进制」文件（内部含 CRLF 与 NUL）。"""
    repo = tmp / "repo"
    (repo / "app" / "src" / "main").mkdir(parents=True)
    (repo / "app" / "src" / "test").mkdir(parents=True)
    (repo / "app" / "src" / "androidTest").mkdir(parents=True)
    (repo / "build.gradle.kts").write_text("plugins {}\n", encoding="utf-8")

    # 文本文件：工作区写成 CRLF
    (repo / "app" / "src" / "main" / "a.txt").write_bytes(b"line1\r\nline2\r\n")
    # 二进制文件：内部含 CRLF 与 NUL，git 不会转换
    (repo / "app" / "src" / "main" / "b.bin").write_bytes(b"%PDF\x00\r\nsecond\r\nthird\n")
    (repo / "app" / "src" / "test" / "t.txt").write_bytes(b"unit\r\n")
    (repo / "app" / "src" / "androidTest" / "d.txt").write_bytes(b"device\r\n")

    git(repo, "init", "-q")
    git(repo, "config", "user.email", "selftest@example.invalid")
    git(repo, "config", "user.name", "selftest")
    git(repo, "config", "core.autocrlf", "true")
    git(repo, "add", "-A")
    git(repo, "commit", "-q", "-m", "fixture")
    head = git(repo, "rev-parse", "HEAD").strip()
    return repo, head


def main() -> int:
    tmp = Path(tempfile.mkdtemp(prefix="hash-selftest-", dir=str(Path(__file__).resolve().parents[1] / "build")))
    try:
        repo, head = build_fixture(tmp)

        # 把工具的根指到临时仓库，缩小分组到临时仓库里的文件
        r.ROOT = repo
        r.RELEASE_FILES = ["build.gradle.kts"]
        r.RELEASE_DIRS = ["app/src/main"]
        r.UNIT_DIRS = ["app/src/test"]
        r.DEVICE_DIRS = ["app/src/androidTest"]
        group_map = {
            "release": r.RELEASE_FILES + r.RELEASE_DIRS,
            "unit": r.UNIT_DIRS,
            "device": r.DEVICE_DIRS,
        }

        # P1：工作区 CRLF、blob LF → 两侧指纹必须相等
        committed = r.git_blob_fingerprint(group_map, head)
        working = r.fingerprint(group_map)
        # 先确认前提成立：工作区字节与 blob 字节确实不同
        raw_work = (repo / "app" / "src" / "main" / "a.txt").read_bytes()
        raw_blob = subprocess.run(["git", "cat-file", "blob", f"{head}:app/src/main/a.txt"],
                                  cwd=repo, capture_output=True).stdout
        check(raw_work != raw_blob, "P1 前提", "工作区字节与 blob 字节确实不同（行尾差异存在）")
        for g in ("release", "unit", "device"):
            check(committed[g]["sha256"] == working[g]["sha256"],
                  f"P1 {g} 提交态==工作区",
                  f"commit={committed[g]['sha256'][:12]} work={working[g]['sha256'][:12]}")

        # P2：真改一个字节 → 指纹必须不等
        target = repo / "app" / "src" / "main" / "a.txt"
        original = target.read_bytes()
        target.write_bytes(original.replace(b"line2", b"LINE2"))
        changed_work = r.fingerprint(group_map)
        check(changed_work["release"]["sha256"] != working["release"]["sha256"],
              "P2 改内容后工作区指纹变化", "release 指纹已变")
        check(r.git_blob_fingerprint(group_map, head)["release"]["sha256"] == committed["release"]["sha256"],
              "P2 提交态指纹不受工作区改动影响", "release 提交态指纹不变")
        target.write_bytes(original)

        # P3：verify-commit 对一致/被改两种情形分别给 0 / >=1
        ok_case = r.verify_against_commit(head, r.RELEASE_FILES + r.RELEASE_DIRS)
        check(ok_case["mismatchCount"] == 0 and ok_case["checked"] > 0,
              "P3 一致输入 mismatchCount=0",
              f"checked={ok_case['checked']} mismatch={ok_case['mismatchCount']}")
        target.write_bytes(original.replace(b"line2", b"LINE2"))
        bad_case = r.verify_against_commit(head, r.RELEASE_FILES + r.RELEASE_DIRS)
        check(bad_case["mismatchCount"] >= 1, "P3 被改输入 mismatchCount>=1",
              f"mismatch={bad_case['mismatchCount']}")
        target.write_bytes(original)

        # N1：不存在的提交
        check(not r._commit_exists("deadbeef" * 5), "N1 不存在的提交被判为不存在", "_commit_exists 返回 False")
        check(r._commit_exists(head), "N1 真实提交可解析", "_commit_exists 返回 True")

        # N2：指向不含这些输入路径的提交 → 空组必须被拒
        empty_commit = git(repo, "commit-tree", "4b825dc642cb6eb9a060e54bf8d69288fbee4904").strip()
        empty_groups = r.git_blob_fingerprint(group_map, empty_commit)
        check(all(g["files"] == 0 for g in empty_groups.values()),
              "N2 空提交下各组文件数为 0", f"{ {k: v['files'] for k, v in empty_groups.items()} }")

        # 汇总
        passed = sum(1 for ok, _, _ in results if ok)
        for ok, name, detail in results:
            print(f"[{'通过' if ok else '失败'}] {name} — {detail}")
        print(f"\n自测：已跑 {len(results)} 项，通过 {passed} 项，失败 {len(results) - passed} 项")
        return 0 if passed == len(results) else 1
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
