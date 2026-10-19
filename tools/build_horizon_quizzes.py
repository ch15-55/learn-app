"""Build the horizon quiz asset from git-tracked task manuscripts.

The questions.json files are the source. This script does not read untracked
drafts, and it does not mark an unreviewed paper as content-accepted.
"""
from __future__ import annotations

import json
import subprocess
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DRAFTS = ROOT / "drafts" / "task-quizzes"
ASSET = ROOT / "app" / "src" / "main" / "assets" / "horizon_task_quizzes.json"
COVERAGE = ROOT / "requirements" / "evidence" / "1.7.12-quiz-coverage.json"

FIXED = {
    "h6-2026-11-20-math-016-s0": "上一轮改正罗尔辅助函数的端点条件",
    "h6-2026-12-04-math-027-s0": "上一轮改正反常积分趋于零的必要性表述",
    "h6-2026-12-25-math-047-s0": "上一轮补上幂级数端点",
    "h6-2027-02-03-math-054-s0": "上一轮改正对角元与实对称的错误限定",
    "h6-2026-10-26-cs-097-1": "上一轮补上比较 CPI 时必须同时看指令条数和时钟频率。这一轮另改 q2：2GHz 是 500MHz 的 4 倍，不是多一个数量级",
    "h6-2027-01-01-math-001-r2": "这一轮改正开闭区间只少端点、3+5+5=13 而不是 14、以及 |x|<1 的解是 (−1,1)",
    "h6-2027-01-26-math-050-s0": "这一轮改正 q4：两列对调仍是 2×2，BA 才是 3×3",
    "h6-2026-10-28-cs-118-1": "这一轮改正 q1：物理层只传比特，不加首部",
    "h6-2026-10-25-english-129-r2": "这一轮把 q5 从学习习惯改成词表原句的词义判断",
}


def tracked_questions() -> list[Path]:
    listed = subprocess.check_output(
        ["git", "ls-files", "drafts/task-quizzes"],
        cwd=ROOT,
        text=True,
        encoding="utf-8",
    ).splitlines()
    return [ROOT / path for path in listed if path.endswith("/questions.json")]


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def question_error(question: dict) -> str:
    if not isinstance(question, dict):
        return "题目不是对象"
    if not str(question.get("id") or "").strip():
        return "缺题号"
    if not str(question.get("prompt") or "").strip():
        return "缺题干"
    options = question.get("options")
    if not isinstance(options, list) or len(options) != 4 or len({str(item) for item in options}) != 4:
        return "不是四个不同选项"
    if any(not str(item).strip() for item in options):
        return "选项为空"
    answers = question.get("answers")
    if not isinstance(answers, list) or not answers or len(set(answers)) != len(answers):
        return "答案不合法"
    if any(not isinstance(item, int) or item not in range(4) for item in answers):
        return "答案下标越界"
    if not str(question.get("explanation") or "").strip():
        return "缺解析"
    return ""


def main() -> None:
    rows = []
    papers = []
    seen_tasks = {}
    seen_ids = {}
    for path in tracked_questions():
        folder = path.parent.name
        manifest_path = path.parent / "manifest.json"
        reason = ""
        task_id = ""
        unit_id = ""
        node_id = ""
        assessment = ""
        kind = ""
        try:
            body = load(path)
        except json.JSONDecodeError:
            reason = "questions.json 无法解析"
            body = {}
        manifest = {}
        if not reason:
            if not manifest_path.exists():
                reason = "缺 manifest.json"
            else:
                try:
                    manifest = load(manifest_path)
                except json.JSONDecodeError:
                    reason = "manifest.json 无法解析"
        if not reason:
            task_id = str(body.get("taskId") or "")
            node_id = str(body.get("nodeId") or "")
            assessment = str(body.get("assessmentId") or "")
            unit_id = task_id.removeprefix("h6:")
            kind = str((manifest.get("scope") or {}).get("taskKind") or "")
            questions = body.get("questions")
            if manifest.get("taskId") != task_id or manifest.get("nodeId") != node_id:
                reason = "清单与题稿的任务或知识点不一致"
            elif not task_id.startswith("h6:") or not unit_id or not node_id:
                reason = "任务身份不能对应全程单元"
            elif not assessment:
                reason = "缺卷身份"
            elif not kind:
                reason = "缺任务类型"
            elif not isinstance(questions, list) or len(questions) != 5:
                reason = f"不是完整五题（实际 {len(questions) if isinstance(questions, list) else 0}）"
            else:
                for question in questions:
                    reason = question_error(question)
                    if reason:
                        break
                ids = [question.get("id") for question in questions] if not reason else []
                if not reason and len(set(ids)) != 5:
                    reason = "同一卷题号重复"
        review = FIXED.get(folder, "结构合格，未逐题做学科验收")
        if reason:
            rows.append({
                "folder": folder,
                "taskId": task_id,
                "unitId": unit_id,
                "nodeId": node_id,
                "assessmentId": assessment,
                "kind": kind,
                "usable": False,
                "reason": reason,
                "review": "未接入",
            })
            continue
        revision = int(manifest.get("revision") or 0)
        previous = seen_tasks.get(task_id)
        if previous is not None and previous >= revision:
            rows.append({
                "folder": folder,
                "taskId": task_id,
                "unitId": unit_id,
                "nodeId": node_id,
                "assessmentId": assessment,
                "kind": kind,
                "usable": False,
                "reason": "同一任务已有更高或相同修订版本",
                "review": review,
            })
            continue
        clash = next((question["id"] for question in body["questions"] if question["id"] in seen_ids and seen_ids[question["id"]] != task_id), "")
        if clash:
            rows.append({
                "folder": folder,
                "taskId": task_id,
                "unitId": unit_id,
                "nodeId": node_id,
                "assessmentId": assessment,
                "kind": kind,
                "usable": False,
                "reason": f"题号与其他任务重复：{clash}",
                "review": review,
            })
            continue
        if previous is not None:
            papers = [paper for paper in papers if paper["taskId"] != task_id]
            for row in rows:
                if row["taskId"] == task_id and row["usable"]:
                    row["usable"] = False
                    row["reason"] = "被更高修订版本替换"
        objective = str(manifest.get("revisionNote") or "").strip() or f"考查{node_id}"
        objective = objective[:180]
        converted = []
        for question in body["questions"]:
            converted.append({
                "id": question["id"],
                "prompt": question["prompt"],
                "options": question["options"],
                "answers": question["answers"],
                "explanation": question["explanation"],
                "applied": bool(question.get("applied") or False),
                "coversCurrent": True,
            })
            seen_ids[question["id"]] = task_id
        seen_tasks[task_id] = revision
        papers.append({
            "taskId": task_id,
            "unitId": unit_id,
            "nodeId": node_id,
            "assessmentId": assessment,
            "kind": kind,
            "objective": objective,
            "questions": converted,
        })
        rows.append({
            "folder": folder,
            "taskId": task_id,
            "unitId": unit_id,
            "nodeId": node_id,
            "assessmentId": assessment,
            "kind": kind,
            "scopeVersion": str((manifest.get("scope") or {}).get("scopeVersion") or ""),
            "usable": True,
            "reason": "",
            "review": review,
        })
    papers.sort(key=lambda paper: paper["taskId"])
    asset = {"format": "yanxu-horizon-quizzes", "version": 1, "papers": papers}
    ASSET.write_text(json.dumps(asset, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    reasons = Counter(row["reason"] for row in rows if not row["usable"])
    summary = {
        "trackedManuscripts": len(rows),
        "usablePapers": sum(1 for row in rows if row["usable"]),
        "questions": sum(1 for row in rows if row["usable"]) * 5,
        "excluded": dict(reasons),
        "contentReview": "只有清单中写明本轮改正的稿件改过对应解析。其余可用卷只表示结构与任务身份可以绑定，不是 920 题已经逐题审完。",
        "rows": rows,
    }
    COVERAGE.parent.mkdir(parents=True, exist_ok=True)
    COVERAGE.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"papers={summary['usablePapers']} excluded={dict(reasons)}")


if __name__ == "__main__":
    main()
