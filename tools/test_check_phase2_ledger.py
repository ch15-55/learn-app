"""Self-test for tools/check_phase2_ledger.py.

Builds a synthetic ledger for one phase-2 group, then injects three defects
and asserts the validator catches each one.
"""
import hashlib
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path("F:/学习app")
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
GROUP = "phase2-rewrite-01"
OUT = ROOT / "build" / "_p2test"

sys.stdout.reconfigure(encoding="utf-8")


def qhash(question):
    payload = json.dumps(question, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def build(manifest):
    units = []
    for unit in manifest["units"]:
        if unit["kind"] == "task":
            path = ROOT / "drafts" / "task-quizzes" / unit["dir"] / "questions.json"
        else:
            path = ROOT / unit["dir"]
        data = json.loads(path.read_text(encoding="utf-8"))
        questions = []
        for question in data["questions"]:
            answers = set(question.get("answers") or [])
            truth = []
            for index, option in enumerate(question["options"]):
                truth.append({
                    "text": option,
                    "verdict": "true" if index in answers else "false",
                    "why": "测试用",
                })
            questions.append({
                "id": question["id"],
                "action": "保留",
                "beforeHash": qhash(question),
                "afterHash": qhash(question),
                "problemCategory": "其他",
                "changeSummary": "测试保留",
                "independentSolveAfter": "测试",
                "optionTruthAfter": truth,
                "answerCheck": "一致",
                "difficultyRationale": "测试",
                "currentKnowledgeUse": "测试",
                "estimatedMinutes": 1.0,
                "verification": "测试",
                "status": "中等以上估计通过",
            })
        units.append({
            "dir": unit["dir"],
            "kind": unit["kind"],
            "nodeId": unit.get("nodeId", ""),
            "taskId": unit.get("taskId", ""),
            "revisionBefore": 1,
            "revisionAfter": 1,
            "questions": questions,
        })
    return {"groupId": GROUP, "agent": "selftest", "units": units}


def run(path):
    result = subprocess.run(
        [sys.executable, "tools/check_phase2_ledger.py", GROUP, f"--ledger={path}"],
        cwd=ROOT, capture_output=True, text=True, encoding="utf-8",
    )
    return result.returncode, result.stdout + result.stderr


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    manifest = json.loads((BASE / "batches" / f"{GROUP}.json").read_text(encoding="utf-8"))
    good = build(manifest)

    good_path = OUT / "good.json"
    good_path.write_text(json.dumps(good, ensure_ascii=False, indent=2), encoding="utf-8")
    code, out = run(good_path)
    print(f"[正确台账] exit={code}")
    print("  " + out.strip().replace("\n", "\n  "))
    assert code == 0, "正确的台账应当通过"

    cases = []

    broken = json.loads(json.dumps(good))
    broken["units"][0]["questions"][0]["afterHash"] = "0" * 64
    cases.append(("哈希不符", broken, "[哈希不符]"))

    broken = json.loads(json.dumps(good))
    truth = broken["units"][0]["questions"][0]["optionTruthAfter"]
    truth[0]["verdict"] = "false" if truth[0]["verdict"] == "true" else "true"
    cases.append(("判真伪与答案不符", broken, "[判真伪]"))

    broken = json.loads(json.dumps(good))
    del broken["units"][0]["questions"][0]["difficultyRationale"]
    cases.append(("缺字段", broken, "[缺字段]"))

    broken = json.loads(json.dumps(good))
    broken["units"][0]["questions"][0]["action"] = "随便改"
    cases.append(("非法 action", broken, "[非法 action]"))

    broken = json.loads(json.dumps(good))
    broken["units"].append({"dir": "drafts/quiz-rework/math/math-999.json", "kind": "node",
                            "questions": []})
    cases.append(("越界源稿", broken, "[越界]"))

    failures = 0
    for name, payload, marker in cases:
        path = OUT / f"bad-{name}.json"
        path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        code, out = run(path)
        hit = marker in out
        print(f"[{name}] exit={code} 命中 {marker}: {'是' if hit else '否'}")
        if not hit or code == 0:
            failures += 1
            print(out)

    if failures:
        print(f"\n自测失败 {failures} 项")
        return 1
    print("\n自测通过：正确台账放行，5 类人为缺陷全部被抓出")
    return 0


if __name__ == "__main__":
    sys.exit(main())
