#!/usr/bin/env python3
"""发布输入指纹：核对一次构建所用的真实源码，避免并行写入导致包来源漂移。

用途：
  1. 构建前记录一次指纹，构建后再算一次；两次不一致说明这次候选的来源在构建期间变了，
     该候选不发布（对齐 AGENT_EXECUTION.md「已通过必须能被外部脚本复算」）。
  2. 发行清单里写 sourceInputs（分组文件数 + 组合 sha256），任何人都能重算核对。

分组：
  release  —— 真正进入 APK 的输入（app/src/main、Gradle 配置、wrapper、assets、schema）
  unit     —— JVM 单测源码（app/src/test）
  device   —— 设备测试源码（app/src/androidTest）

只读，不写任何文件；输出带覆盖计数（文件数 / 分组数）。
用法：
  python tools/release_input_hash.py            # 打印人类可读结果 + JSON
  python tools/release_input_hash.py --json     # 只输出 JSON
  python tools/release_input_hash.py --compare a.json b.json   # 比较两次指纹
"""
from __future__ import annotations
import argparse, hashlib, json, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

# release：进入 APK 的真实输入
RELEASE_FILES = [
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
    "gradle/libs.versions.toml",
    "gradle/wrapper/gradle-wrapper.properties",
    "app/build.gradle.kts",
]
RELEASE_DIRS = ["app/src/main", "app/schemas"]
UNIT_DIRS = ["app/src/test"]
DEVICE_DIRS = ["app/src/androidTest"]

SKIP_NAMES = {".git"}


def _iter_files(rel: str):
    p = ROOT / rel
    if p.is_file():
        yield p
    elif p.is_dir():
        for f in sorted(p.rglob("*")):
            if f.is_file() and not any(part in SKIP_NAMES for part in f.parts):
                yield f


def _sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _sha256_normalized(path: Path) -> str:
    """工作区文件的指纹：先做行尾归一化（CRLF→LF）。

    工作区可能是 CRLF、Git blob 永远是 LF（或二进制文件里本来就含 CRLF）。
    两侧必须按同一形态算，否则**内容完全一致**的提交态与工作区也会算出两个不同的哈希，
    「实际输入是否等于已提交输入」这件事就没法判断了。
    """
    return hashlib.sha256(_norm(path.read_bytes())).hexdigest()


def fingerprint(groups: dict[str, list[str]]) -> dict:
    out = {}
    for name, entries in groups.items():
        files = []
        for rel in entries:
            for f in _iter_files(rel):
                files.append(f)
        uniq = {}
        for f in files:
            try:
                rel = f.relative_to(ROOT).as_posix()
            except ValueError:
                continue
            uniq[rel] = _sha256_normalized(f)
        digest = hashlib.sha256()
        for rel in sorted(uniq):
            digest.update(rel.encode("utf-8"))
            digest.update(b"\0")
            digest.update(uniq[rel].encode("ascii"))
            digest.update(b"\n")
        out[name] = {"files": len(uniq), "sha256": digest.hexdigest()}
    return out


def git_blob_fingerprint(groups: dict[str, list[str]], commit: str = "HEAD") -> dict:
    """按**提交态**（不是工作区）算指纹：用来证明某个候选包等于哪次提交的构建输入。"""
    out = {}
    for name, entries in groups.items():
        files: dict[str, str] = {}
        for rel in entries:
            p = ROOT / rel
            paths = [rel] if p.is_file() else [str(f.relative_to(ROOT).as_posix()) for f in sorted(p.rglob("*"))
                                              if f.is_file() and not any(part in SKIP_NAMES for part in f.parts)]
            if not paths:
                continue
            ls = subprocess.run(["git", "ls-tree", "-r", "--format=%(objectname) %(path)", commit, "--"] + paths,
                                cwd=ROOT, capture_output=True, text=True)
            for line in ls.stdout.splitlines():
                if not line.strip():
                    continue
                sha, path = line.split(" ", 1)
                blob = subprocess.run(["git", "cat-file", "blob", sha], cwd=ROOT, capture_output=True)
                if blob.returncode != 0:
                    continue
                # 与工作区侧同一形态：行尾归一化后再算，两侧才可比
                files[path] = hashlib.sha256(_norm(blob.stdout)).hexdigest()
        digest = hashlib.sha256()
        for rel in sorted(files):
            digest.update(rel.encode("utf-8"))
            digest.update(b"\0")
            digest.update(files[rel].encode("ascii"))
            digest.update(b"\n")
        out[name] = {"files": len(files), "sha256": digest.hexdigest()}
    return out


def _norm(data: bytes) -> bytes:
    """行尾归一化：工作区是 CRLF、Git blob 是 LF，比对时要按同一形态算。"""
    return data.replace(b"\r\n", b"\n")


def verify_against_commit(commit: str, entries: list[str]) -> dict:
    """逐文件核对：当前工作区的产品输入与该提交的内容是否一致（行尾归一化后）。"""
    mismatches, checked = [], 0
    for rel in entries:
        p = ROOT / rel
        paths = [rel] if p.is_file() else [str(f.relative_to(ROOT).as_posix()) for f in sorted(p.rglob("*"))
                                          if f.is_file() and not any(part in SKIP_NAMES for part in f.parts)]
        if not paths:
            continue
        ls = subprocess.run(["git", "ls-tree", "-r", "--format=%(objectname) %(path)", commit, "--"] + paths,
                            cwd=ROOT, capture_output=True, text=True)
        for line in ls.stdout.splitlines():
            if not line.strip():
                continue
            sha, path = line.split(" ", 1)
            blob = subprocess.run(["git", "cat-file", "blob", sha], cwd=ROOT, capture_output=True)
            checked += 1
            local = ROOT / path
            if not local.is_file():
                mismatches.append({"path": path, "reason": "工作区没有这个文件"})
                continue
            if _norm(local.read_bytes()) != _norm(blob.stdout):
                mismatches.append({"path": path, "reason": "内容与该提交不同"})
    return {"commit": commit, "checked": checked, "mismatchCount": len(mismatches), "mismatches": mismatches}


def _commit_exists(commit: str) -> bool:
    """提交必须真的能解析；解析不了就拒绝，不给空指纹。"""
    p = subprocess.run(["git", "rev-parse", "--verify", f"{commit}^{{commit}}"],
                       cwd=ROOT, capture_output=True, text=True)
    return p.returncode == 0 and p.stdout.strip() != ""


def git_state() -> dict:
    def run(*args: str) -> str:
        p = subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True)
        return (p.stdout or "").strip()

    dirty = [l for l in run("status", "--porcelain", "--", "app", "build.gradle.kts",
                            "settings.gradle.kts", "gradle", "gradle.properties").splitlines() if l]
    return {
        "commit": run("rev-parse", "HEAD"),
        "branch": run("rev-parse", "--abbrev-ref", "HEAD"),
        "dirtyProductFiles": dirty,
        "dirtyProductCount": len(dirty),
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--from-git", action="store_true", help="按提交态（默认 HEAD）算指纹，用于核对候选包属于哪次提交")
    ap.add_argument("--verify-commit", help="逐文件核对当前产品输入与该提交是否一致（行尾归一化）")
    ap.add_argument("--commit", default="HEAD")
    ap.add_argument("--out", type=Path, help="把 JSON 结果写到指定文件（构建前后各存一份，便于 --compare）")
    ap.add_argument("--compare", nargs=2, metavar=("A", "B"))
    args = ap.parse_args()

    if args.compare:
        a = json.loads(Path(args.compare[0]).read_text(encoding="utf-8"))
        b = json.loads(Path(args.compare[1]).read_text(encoding="utf-8"))
        ok = True
        for group in sorted(set(a.get("groups", {})) | set(b.get("groups", {}))):
            ga = a.get("groups", {}).get(group, {})
            gb = b.get("groups", {}).get(group, {})
            same = ga.get("sha256") == gb.get("sha256") and ga.get("files") == gb.get("files")
            ok = ok and same
            print(f"{'SAME' if same else 'DIFF'} {group}: {ga.get('files')} -> {gb.get('files')} "
                  f"{ga.get('sha256', '')[:12]} -> {gb.get('sha256', '')[:12]}")
        same_commit = a.get("git", {}).get("commit") == b.get("git", {}).get("commit")
        print(f"{'SAME' if same_commit else 'DIFF'} commit: {a.get('git', {}).get('commit')} -> {b.get('git', {}).get('commit')}")
        print("RESULT=" + ("IDENTICAL" if ok and same_commit else "CHANGED"))
        return 0 if (ok and same_commit) else 2

    if args.verify_commit:
        result = verify_against_commit(args.verify_commit, RELEASE_FILES + RELEASE_DIRS)
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return 0

    group_map = {
        "release": RELEASE_FILES + RELEASE_DIRS,
        "unit": UNIT_DIRS,
        "device": DEVICE_DIRS,
    }
    if args.from_git:
        if not _commit_exists(args.commit):
            print(f"\u63d0\u4ea4\u4e0d\u5b58\u5728\u6216\u4e0d\u53ef\u89e3\u6790\uff1a{args.commit}", file=sys.stderr)
            return 3
        groups = git_blob_fingerprint(group_map, args.commit)
        empty = [name for name, g in groups.items() if g["files"] == 0]
        if empty:
            # \u7a7a\u6307\u7eb9\u7b49\u4e8e\u300c\u4ec0\u4e48\u90fd\u6ca1\u8bfb\u5230\u300d\uff0c\u4e0d\u80fd\u5f53\u6210\u300c\u8f93\u5165\u4e00\u81f4\u300d\u7528
            print(f"\u63d0\u4ea4 {args.commit} \u4e0b\u8fd9\u4e9b\u7ec4\u7684\u8f93\u5165\u4e3a\u7a7a\uff1a{empty}\uff0c\u62d2\u7edd\u7ed9\u51fa\u7a7a\u6307\u7eb9", file=sys.stderr)
            return 4
    else:
        groups = fingerprint(group_map)
    payload = {"groups": groups, "git": git_state()}
    if args.from_git:
        payload["git"]["commit"] = args.commit
        payload["git"]["source"] = "git-commit"
    text = json.dumps(payload, ensure_ascii=False, indent=2)
    if args.out:
        out_path = args.out if args.out.is_absolute() else ROOT / args.out
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(text + "\n", encoding="utf-8")
        print(f"written={out_path}")
    if args.json:
        print(text)
    else:
        for name, g in groups.items():
            print(f"{name}: files={g['files']} sha256={g['sha256']}")
        print(f"git: commit={payload['git']['commit']} branch={payload['git']['branch']} "
              f"dirtyProductFiles={payload['git']['dirtyProductCount']}")
        for line in payload["git"]["dirtyProductFiles"]:
            print(f"  dirty: {line}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
