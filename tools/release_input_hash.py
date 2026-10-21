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
            uniq[rel] = _sha256(f)
        digest = hashlib.sha256()
        for rel in sorted(uniq):
            digest.update(rel.encode("utf-8"))
            digest.update(b"\0")
            digest.update(uniq[rel].encode("ascii"))
            digest.update(b"\n")
        out[name] = {"files": len(uniq), "sha256": digest.hexdigest()}
    return out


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

    groups = fingerprint({
        "release": RELEASE_FILES + RELEASE_DIRS,
        "unit": UNIT_DIRS,
        "device": DEVICE_DIRS,
    })
    payload = {"groups": groups, "git": git_state()}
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
