"""Build the horizon quiz asset from git-tracked task manuscripts.

The questions.json files are the source. This script does not read untracked
drafts, and it does not mark an unreviewed paper as content-accepted.
"""
from __future__ import annotations

import hashlib
import json
import subprocess
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DRAFTS = ROOT / "drafts" / "task-quizzes"
ASSET = ROOT / "app" / "src" / "main" / "assets" / "horizon_task_quizzes.json"
COVERAGE = ROOT / "requirements" / "evidence" / "1.7.13-quiz-coverage.json"
APPLIED = ROOT / "requirements" / "evidence" / "1.7.13-applied-review.json"

FIXED = {
    "h6-2026-11-20-math-016-s0": "上一轮改正罗尔辅助函数的端点条件",
    "h6-2026-12-04-math-027-s0": "上一轮改正反常积分趋于零的必要性表述",
    "h6-2026-12-25-math-047-s0": "上一轮补上幂级数端点",
    "h6-2027-02-03-math-054-s0": "上一轮改正对角元与实对称的错误限定",
    "h6-2026-10-26-cs-097-1": "上一轮补上比较 CPI 时必须同时看指令条数和时钟频率。这一轮另改 q2：2GHz 是 500MHz 的 4 倍，不是多一个数量级",
    "h6-2027-01-01-math-001-r2": "源稿已改正 q3：(2,4) 不是 0<x−2<1 的右半段，该式的解是 (2,3)。review.md 仍是作者原表，本轮没有改它，不能称为作者已重审。",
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


def file_hash(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def accepted_applied(question_id: str, content_hash: str) -> bool:
    """只有侧车里按题号和内容哈希明确接受的题才标应用。缺文件或未接受都保持原样。"""
    if not APPLIED.exists():
        return False
    try:
        payload = json.loads(APPLIED.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return False
    for item in payload.get("items") or []:
        if item.get("questionId") == question_id and item.get("contentHash") == content_hash and item.get("status") == "accepted":
            return True
    return False


def classify_task_id(task_id: object) -> str | None:
    """h6 是全程单元卷，r6 是旧日期卷。两者都要进资产。空前缀和其他前缀拒绝。"""
    if not isinstance(task_id, str):
        return None
    for prefix in ("h6:", "r6:"):
        if task_id.startswith(prefix) and task_id[len(prefix):].strip():
            return prefix[:2]
    return None


def unit_id_for(task_id: str) -> str:
    kind = classify_task_id(task_id)
    if kind is None:
        return ""
    return task_id[len(kind) + 1:]


def difficulty_of(question: dict, manifest_questions: object) -> int | None:
    """题稿上的难度优先。没有时才用清单里同一题号的整数难度。不猜测、不改答案。"""
    own = question.get("difficulty")
    if isinstance(own, int) and not isinstance(own, bool):
        return own
    if not isinstance(manifest_questions, list):
        return None
    qid = question.get("id")
    for item in manifest_questions:
        if isinstance(item, dict) and item.get("id") == qid:
            value = item.get("difficulty")
            if isinstance(value, int) and not isinstance(value, bool):
                return value
            return None
    return None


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
    explanation = str(question.get("explanation") or "")
    if not explanation.strip():
        return "缺解析"
    if "误当成 0<x−2<1" in explanation or "误当成 0<x-2<1" in explanation:
        return "解析仍把 (2,4) 说成 0<x−2<1 的右半段"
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
            kind_prefix = classify_task_id(task_id)
            unit_id = unit_id_for(task_id)
            kind = str((manifest.get("scope") or {}).get("taskKind") or "")
            questions = body.get("questions")
            if manifest.get("taskId") != task_id or manifest.get("nodeId") != node_id:
                reason = "清单与题稿的任务或知识点不一致"
            elif kind_prefix is None or not unit_id or not node_id:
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
        question_hashes = []
        applied_count = 0
        for question in body["questions"]:
            content = json.dumps({
                "prompt": question["prompt"],
                "options": question["options"],
                "answers": question["answers"],
                "explanation": question["explanation"],
            }, ensure_ascii=False, separators=(",", ":"))
            content_hash = hashlib.sha256(content.encode("utf-8")).hexdigest()
            applied = accepted_applied(question["id"], content_hash) or bool(question.get("applied") or False)
            if applied:
                applied_count += 1
            converted_question = {
                "id": question["id"],
                "prompt": question["prompt"],
                "options": question["options"],
                "answers": question["answers"],
                "explanation": question["explanation"],
                "applied": applied,
                "coversCurrent": True,
            }
            difficulty = difficulty_of(question, manifest.get("questions"))
            if difficulty is not None:
                converted_question["difficulty"] = difficulty
            converted.append(converted_question)
            question_hashes.append({"id": question["id"], "contentHash": content_hash, "applied": applied})
            seen_ids[question["id"]] = task_id
        seen_tasks[task_id] = revision
        scope = manifest.get("scope") or {}
        review_path = path.parent / "review.md"
        papers.append({
            "taskId": task_id,
            "unitId": unit_id,
            "nodeId": node_id,
            "assessmentId": assessment,
            "kind": kind,
            "objective": objective,
            "questions": converted,
            "sourceFingerprint": str(scope.get("fingerprint") or ""),
            "scopeVersion": str(scope.get("scopeVersion") or ""),
            "reviewStatus": "pending",
        })
        rows.append({
            "folder": folder,
            "taskId": task_id,
            "unitId": unit_id,
            "nodeId": node_id,
            "assessmentId": assessment,
            "kind": kind,
            "scopeVersion": str(scope.get("scopeVersion") or ""),
            "sourceFingerprint": str(scope.get("fingerprint") or ""),
            "questionsHash": file_hash(path),
            "manifestHash": file_hash(manifest_path),
            "reviewHash": file_hash(review_path) if review_path.exists() else "",
            "questionHashes": question_hashes,
            "appliedCount": applied_count,
            "reviewStatus": "pending",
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
        "contentReview": "coversCurrent 只表示这道题写在当前任务卷里，不是学科验收。reviewStatus=pending 的卷可以绑定，但不能当成已审应用证据。applied=true 只来自题目自身字段，或 1.7.13-applied-review.json 里 status=accepted 且内容哈希一致的记录。",
        "appliedQuestions": sum(row.get("appliedCount") or 0 for row in rows),
        "ledger": "1.7.12 的覆盖账本仍在 requirements/evidence/1.7.12-quiz-coverage.json，本文件不覆盖它。",
        "rows": rows,
    }
    COVERAGE.parent.mkdir(parents=True, exist_ok=True)
    COVERAGE.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"papers={summary['usablePapers']} excluded={dict(reasons)}")


if __name__ == "__main__":
    main()
