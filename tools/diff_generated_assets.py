"""Compare the packaged quiz assets against a fresh in-memory regeneration.

The two generators write straight into app/src/main/assets/. This tool never
lets them touch disk: it patches Path.write_text so every write is captured
as a string, runs the generator, then diffs the captured payload against the
committed asset question by question.

Nothing under app/src/main/assets is modified. Run:

    python tools/diff_generated_assets.py
"""
from __future__ import annotations

import io
import json
import runpy
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
HORIZON_ASSET = ROOT / "app" / "src" / "main" / "assets" / "horizon_task_quizzes.json"
TASK_ASSET = ROOT / "app" / "src" / "main" / "assets" / "task_quizzes.json"

sys.stdout.reconfigure(encoding="utf-8")

CONTENT_FIELDS = ("prompt", "options", "answers", "explanation")


class Capture:
    """Collect write_text payloads instead of letting them reach the disk."""

    def __init__(self) -> None:
        self.writes: dict[str, str] = {}
        self._original = None

    def __enter__(self):
        import pathlib

        self._original = pathlib.Path.write_text
        sink = self.writes

        def patched(target, data, *args, **kwargs):
            sink[str(target).replace("\\", "/")] = data
            return len(data)

        pathlib.Path.write_text = patched
        return self

    def __exit__(self, *exc):
        import pathlib

        pathlib.Path.write_text = self._original
        return False

    def payload_for(self, suffix: str) -> str | None:
        for path, data in self.writes.items():
            if path.endswith(suffix):
                return data
        return None


def run_generator(script: str) -> dict[str, str]:
    """Execute a generator script with disk writes captured."""
    with Capture() as cap:
        runpy.run_path(str(ROOT / "tools" / script), run_name="__main__")
        return dict(cap.writes)


def index_horizon(payload: dict) -> dict[str, dict]:
    out: dict[str, dict] = {}
    for paper in payload.get("papers", []):
        for question in paper.get("questions", []):
            out[question["id"]] = question
    return out


def index_task(payload: dict) -> dict[str, dict]:
    out: dict[str, dict] = {}
    for node_id, questions in (payload.get("nodes") or {}).items():
        for question in questions:
            out[question["id"]] = question
    return out


def compare(label: str, committed: dict, fresh: dict) -> dict:
    """Field level diff between the committed asset and the regenerated one."""
    only_committed = sorted(set(committed) - set(fresh))
    only_fresh = sorted(set(fresh) - set(committed))
    changed = []
    for qid in sorted(set(committed) & set(fresh)):
        old, new = committed[qid], fresh[qid]
        fields = [f for f in CONTENT_FIELDS if old.get(f) != new.get(f)]
        if fields:
            changed.append({"questionId": qid, "fields": fields, "committed": old, "regenerated": new})
    return {
        "label": label,
        "committedQuestions": len(committed),
        "regeneratedQuestions": len(fresh),
        "onlyInCommitted": only_committed,
        "onlyInRegenerated": only_fresh,
        "changed": changed,
    }


def main() -> None:
    report: dict = {"assets": []}

    fresh_task = run_generator("generate_quizzes.py")
    payload = fresh_task and next(
        (data for path, data in fresh_task.items() if path.endswith("app/src/main/assets/task_quizzes.json")),
        None,
    )
    if payload is None:
        print("FAIL: generate_quizzes.py produced no task_quizzes.json payload")
        return
    committed_task = json.loads(TASK_ASSET.read_text(encoding="utf-8"))
    report["assets"].append(
        compare("task_quizzes.json", index_task(committed_task), index_task(json.loads(payload)))
    )

    fresh_horizon = run_generator("build_horizon_quizzes.py")
    payload = next(
        (data for path, data in fresh_horizon.items() if path.endswith("app/src/main/assets/horizon_task_quizzes.json")),
        None,
    )
    if payload is None:
        print("FAIL: build_horizon_quizzes.py produced no horizon_task_quizzes.json payload")
        return
    committed_horizon = json.loads(HORIZON_ASSET.read_text(encoding="utf-8"))
    report["assets"].append(
        compare(
            "horizon_task_quizzes.json",
            index_horizon(committed_horizon),
            index_horizon(json.loads(payload)),
        )
    )

    out = ROOT / "requirements" / "medium-plus-2026-10-21" / "asset-regeneration-diff.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")

    for asset in report["assets"]:
        print(f"[{asset['label']}] committed={asset['committedQuestions']} regenerated={asset['regeneratedQuestions']}")
        print(f"  only-in-committed={len(asset['onlyInCommitted'])} only-in-regenerated={len(asset['onlyInRegenerated'])} changed={len(asset['changed'])}")
        for item in asset["changed"][:20]:
            print(f"  - {item['questionId']}: {','.join(item['fields'])}")
        if len(asset["changed"]) > 20:
            print(f"  ... {len(asset['changed']) - 20} more")
    print(f"report: {out}")


if __name__ == "__main__":
    main()
