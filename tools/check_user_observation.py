"""Read a private App ZIP; report seven-day logged study coverage, not usability acceptance."""
from __future__ import annotations

import argparse
from datetime import date, datetime, timedelta, timezone
import hashlib
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
LOCAL_TZ = timezone(timedelta(hours=8))


def review(path: Path, start: date, today: date | None = None) -> dict:
    today = today or datetime.now(LOCAL_TZ).date()
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if names.count("data.json") != 1 or names.count("checksums.json") != 1:
            raise ValueError("missing or duplicate data/checksum entries")
        for name in ("data.json", "checksums.json"):
            if archive.getinfo(name).file_size > 32 * 1024 * 1024:
                raise ValueError("oversized data/checksum entry")
        raw = archive.read("data.json")
        sums = json.loads(archive.read("checksums.json"))
        if sums.get("data.json") != hashlib.sha256(raw).hexdigest():
            raise ValueError("data checksum mismatch")
        bundle = json.loads(raw)
    if bundle.get("format") != "yanxu-backup" or bundle.get("version") != 1:
        raise ValueError("unsupported backup")
    exported = datetime.fromtimestamp(bundle["exportedAt"] / 1000, LOCAL_TZ).date()
    if exported > today:
        raise ValueError("backup is from the future")
    snapshot = bundle["data"]
    tasks = snapshot.get("tasks", [])
    sessions = snapshot.get("sessions", [])
    task_by_id = {t["id"]: t for t in tasks}
    if len(task_by_id) != len(tasks) or len({s["id"] for s in sessions}) != len(sessions):
        raise ValueError("duplicate task/session ids")
    for session in sessions:
        seconds = session["seconds"]
        day = date.fromisoformat(session["date"])
        if session["taskId"] not in task_by_id or not isinstance(seconds, (int, float)) or not 0 <= seconds <= 86400:
            raise ValueError("invalid session or dangling task")
        if day > min(today, exported) or session["recordedAt"] > bundle["exportedAt"]:
            raise ValueError("future session")
    reflections = {r["date"] for r in snapshot.get("reflections", [])
                   if all(str(r.get(k, "")).strip() for k in ("understanding", "difficulty", "adjustment"))}
    rows = []
    for offset in range(7):
        day = start + timedelta(days=offset)
        ds = day.isoformat()
        day_sessions = [s for s in sessions if s["date"] == ds]
        day_tasks = [t for t in tasks if t["date"] == ds]
        actual = sum(s["seconds"] for s in day_sessions) / 60
        if actual > 1440:
            raise ValueError("daily recorded time exceeds 24 hours")
        rows.append({"date": ds, "plannedMinutes": sum(t["minutes"] for t in day_tasks),
                     "actualMinutes": round(actual, 2),
                     "completedTasks": sum(t.get("status") in ("已完成", "等待复习") for t in day_tasks),
                     "tasks": len(day_tasks), "sessions": len(day_sessions),
                     "reflection": ds in reflections,
                     "elapsed": day < today and day <= exported})
    observed = sum(r["elapsed"] and r["actualMinutes"] > 0 and r["reflection"] for r in rows)
    return {"daysRead": 7, "daysExpected": 7, "observedDays": observed, "missingDays": 7-observed,
            "tasksRead": len(tasks), "sessionsRead": len(sessions), "rows": rows,
            "loggedCoverageComplete": observed == 7,
            "scope": "App-recorded time and user reflections only; physical-device and learning-quality acceptance require separate observation. Private report; do not commit."}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backup", type=Path, required=True)
    parser.add_argument("--start", type=date.fromisoformat, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if not args.output.resolve().is_relative_to((ROOT / "build").resolve()):
        parser.error("private output must stay under repository build/")
    try:
        result = review(args.backup, args.start)
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile) as exc:
        print(json.dumps({"daysRead": 0, "daysExpected": 7, "observedDays": 0,
                          "missingDays": 7, "error": type(exc).__name__}))
        return 1
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    print(json.dumps({k: result[k] for k in ("daysRead", "daysExpected", "observedDays", "missingDays", "loggedCoverageComplete")}))
    return 0 if result["loggedCoverageComplete"] else 2


if __name__ == "__main__":
    raise SystemExit(main())
