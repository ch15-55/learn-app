"""Classify horizon manuscripts without editing author directories.

Tracked papers are already eligible for the generator. Untracked directories are
recorded and left out of the app asset. A quiet file is not a release of edit
rights, and a readable triple is not subject-matter acceptance.
"""
from __future__ import annotations

import hashlib
import json
import subprocess
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DRAFTS = ROOT / "drafts" / "task-quizzes"
BRIEFS = ROOT / "drafts" / "_authoring-briefs-h6"
OUT = ROOT / "requirements" / "evidence" / "1.7.13-intake.json"
HANDOFF = ROOT / "requirements" / "evidence" / "1.7.13-author-handoff.md"
NAMES = ("questions.json", "manifest.json", "review.md")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def tracked_questions() -> set[str]:
    listed = subprocess.check_output(
        ["git", "ls-files", "drafts/task-quizzes"],
        cwd=ROOT,
        text=True,
        encoding="utf-8",
    ).splitlines()
    return {path for path in listed if path.endswith("/questions.json")}


def load_briefs() -> dict[str, dict]:
    found = {}
    if not BRIEFS.exists():
        return found
    for path in sorted(BRIEFS.glob("batch-*.json")):
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except json.JSONDecodeError:
            continue
        for task in payload.get("tasks") or []:
            safe = str(task.get("safeDir") or "")
            if safe:
                found[safe] = {
                    "batch": payload.get("batchId") or path.stem,
                    "taskId": task.get("taskId") or "",
                    "date": task.get("date") or "",
                    "kind": task.get("kind") or "",
                    "nodeId": task.get("nodeId") or "",
                }
    return found


def fingerprint(directory: Path) -> dict[str, str] | None:
    paths = {name: directory / name for name in NAMES}
    if any(not path.is_file() for path in paths.values()):
        return None
    first = {name: sha256(path) for name, path in paths.items()}
    second = {name: sha256(path) for name, path in paths.items()}
    if first != second:
        return None
    return first


def main() -> None:
    briefs = load_briefs()
    tracked = tracked_questions()
    rows = []
    for directory in sorted(path for path in DRAFTS.iterdir() if path.is_dir()):
        present = {name: (directory / name).is_file() for name in NAMES}
        rel = f"drafts/task-quizzes/{directory.name}/questions.json"
        hashes = fingerprint(directory) if all(present.values()) else None
        task_id = ""
        if present["questions.json"]:
            try:
                task_id = str(json.loads((directory / "questions.json").read_text(encoding="utf-8")).get("taskId") or "")
            except (json.JSONDecodeError, OSError):
                task_id = ""
        brief = briefs.get(directory.name)
        if hashes is None and all(present.values()):
            state = "changing"
        elif not all(present.values()):
            state = "incomplete"
        elif rel in tracked:
            state = "tracked"
        else:
            state = "untracked-complete"
        rows.append({
            "directory": directory.name,
            "taskId": task_id or (brief or {}).get("taskId") or "",
            "state": state,
            "tracked": rel in tracked,
            "present": present,
            "hashes": hashes or {},
            "brief": brief,
            "packaged": rel in tracked and state == "tracked",
        })
    assigned = {str(item.get("taskId") or "") for item in briefs.values()}
    counts = Counter(row["state"] for row in rows)
    summary = {
        "format": "yanxu-h6-intake",
        "version": 1,
        "note": "未跟踪的完整三件套没有打进 App。文件安静不等于作者已释放编辑权，自查通过也不等于学科验收。",
        "counts": dict(counts),
        "firstDayTask": "h6:math-001#0",
        "firstDayAssigned": "h6:math-001#0" in assigned,
        "firstDayManuscript": any(row["taskId"] == "h6:math-001#0" and row["state"] in {"tracked", "untracked-complete"} for row in rows),
        "packagedRound2Only": any(row["taskId"] == "h6:math-001#r2" and row["tracked"] for row in rows),
        "rows": rows,
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    missing = [row for row in rows if row["state"] == "incomplete"]
    changing = [row for row in rows if row["state"] == "changing"]
    lines = [
        "# 1.7.13 作者交接",
        "",
        "这份清单只给开发转交。它不是 App 里的欠账页，也不要求另写一套题。",
        "",
        "## 首日基础卷",
        "",
        "- taskId：`h6:math-001#0`",
        "- 单元：实数、区间与绝对值，基础第 0 步",
        "- 现状：brief 没有这个 taskId，目录里也没有 questions/manifest/review 三件套。",
        "- 包内只有二轮卷 `h6:math-001#r2`。不能改这个 ID 去冒充基础卷，也不能用通用题顶上。",
        "- 期望：作者交一套基础五题，范围与当天「实数、区间与绝对值」一致，通过后再接入。",
        "",
        "## 已在跟踪稿改正、请作者核对",
        "",
        "- taskId：`h6:math-001#r2`",
        "- 题号：`h6-2027-01-01-math-001-r2-q3`",
        "- 原句：把「(2,4)」说成把 |x−2|<1 误当成 0<x−2<1 的右半段。",
        "- 问题：0<x−2<1 的解是 (2,3)，不是 (2,4)。3.5 在 (2,4) 内，到 2 的距离是 1.5。",
        "- 期望：解析写明 (2,3)，正确答案仍是 (1,3)。",
        "- 处理：只改了已跟踪的 questions.json。review.md 仍是作者原表，没有重写，不能称为作者已重审。",
        "",
        "## 应用角色",
        "",
        "- 作者 questions.json 仍是固定六字段。没有要求出题者重写。",
        "- `requirements/evidence/1.7.13-applied-review.json` 的 items 为空，所以没有新的 applied=true。",
        "- 需要作者确认某一题确是应用角色时，请给出 taskId、题号、原文、结论。缺依据保持待审。",
        "",
        "## 未接入",
        "",
        f"- 不完整目录 {len(missing)} 个，扫描中发生变化 {len(changing)} 个。这些都没有打进资产。",
        f"- 未跟踪但三件套齐全 {counts.get('untracked-complete', 0)} 个。文件时间不能当作交付，这一轮没有打包。",
        "",
    ]
    if missing:
        lines.append("不完整目录：")
        lines.append("")
        for row in missing[:40]:
            absent = [name for name, ok in row["present"].items() if not ok]
            lines.append(f"- `{row['directory']}` 缺 {', '.join(absent)}")
        if len(missing) > 40:
            lines.append(f"- 其余 {len(missing) - 40} 个见 intake.json")
        lines.append("")
    HANDOFF.write_text("\n".join(lines), encoding="utf-8")
    print(f"intake counts={dict(counts)} firstDay={summary['firstDayManuscript']}")


if __name__ == "__main__":
    main()
