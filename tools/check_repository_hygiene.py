"""Check current version references and root temporary artifacts; read-only."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def check(root: Path, verify_apk: bool = False) -> dict:
    errors = []
    paths = ["VERSIONING.md", "README.md", "AGENTS.md", "GIT_WORKFLOW.md",
             "app/build.gradle.kts", "dist/manifest.json"]
    texts = {}
    for name in paths:
        try:
            texts[name] = (root / name).read_text(encoding="utf-8-sig")
        except (OSError, UnicodeError) as exc:
            errors.append(f"{name}: {type(exc).__name__}")
    current = re.search(r"## 当前状态[：:]\s*(\d+\.\d+\.\d+)\s*/\s*versionCode\s+(\d+)", texts.get("VERSIONING.md", ""))
    if not current:
        errors.append("VERSIONING.md: missing current version")
    else:
        version, code = current[1], int(current[2])
        readme = texts.get("README.md", "")
        if not re.search(rf"\*\*{re.escape(version)} / versionCode {code}\*\*", readme):
            errors.append("README.md: current version differs")
        for name in ("AGENTS.md", "GIT_WORKFLOW.md"):
            if "VERSIONING.md" not in texts.get(name, ""):
                errors.append(f"{name}: missing version authority link")
            if re.search(r"2\.\d+\.\d+\s*/\s*versionCode", texts.get(name, "")):
                errors.append(f"{name}: duplicated current version")
        gradle = texts.get("app/build.gradle.kts", "")
        actual_v = re.search(r'versionName\s*=\s*"([^"]+)"', gradle)
        actual_c = re.search(r"versionCode\s*=\s*(\d+)", gradle)
        if not actual_v or not actual_c or (actual_v[1], int(actual_c[1])) != (version, code):
            errors.append("source version differs from VERSIONING.md")
        try:
            manifest = json.loads(texts.get("dist/manifest.json", ""))
            # A source version may be ahead of the last real release. README must
            # then identify the actual release, never mutate manifest to pass.
            if (manifest.get("version"), manifest.get("versionCode")) != (version, code):
                errors.append("release and source differ: explicitly update documentation policy before release")
            if manifest.get("sha256") not in readme:
                errors.append("README.md: release hash differs")
            if f'{manifest.get("bytes", 0):,}' not in readme:
                errors.append("README.md: release bytes differ")
            if verify_apk:
                apk_name = manifest.get("apk")
                apk = (root / "dist" / str(apk_name)).resolve()
                if apk.parent != (root / "dist").resolve():
                    raise ValueError("unsafe apk path")
                digest = hashlib.sha256(apk.read_bytes()).hexdigest()
                if digest != manifest.get("sha256") or apk.stat().st_size != manifest.get("bytes"):
                    errors.append("actual APK differs from manifest")
        except (ValueError, OSError, TypeError) as exc:
            errors.append(f"release identity: {type(exc).__name__}")
    root_entries = list(root.iterdir())
    for entry in root_entries:
        name = entry.name
        if name.startswith(".parpdf-") or name == "build-out" or re.fullmatch(r"build.*\.(txt|log)", name):
            errors.append(f"root temporary artifact: {name}")
        if "\ufffd" in name or any(ord(c) < 32 for c in name):
            errors.append("root filename contains replacement/control character")
    return {"filesRead": len(texts), "filesExpected": len(paths),
            "missing": len(paths) - len(texts), "rootEntriesRead": len(root_entries),
            "apkChecked": verify_apk, "errors": errors}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--verify-apk", action="store_true")
    args = parser.parse_args()
    result = check(args.root, args.verify_apk)
    print(json.dumps(result, ensure_ascii=False))
    return int(bool(result["errors"]))


if __name__ == "__main__":
    raise SystemExit(main())
