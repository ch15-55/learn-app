"""Validate phase-1 read ledgers: field completeness plus academic-honesty scan.

The ledger is the only evidence that a question was actually read and solved.
Two things are checked here:

  1. structure -- every unit/question carries the required fields, optionTruth
     has four verdicts, status uses the agreed vocabulary, and a question that
     is NOT passing must name at least one issue type;
  2. honesty   -- no psychometric claims. No candidate sample exists in this
     project, so a ledger may only say "content judged medium/harder" or
     "expert estimate". Correctness rate, discrimination and expected score
     gain are not measurable here and must never be asserted.

  The honesty scan is deliberately assertion-shaped, not word-shaped.
  "区分度好" is instructional-design talk about whether a question separates
  understanding from guessing, which is legitimate; "区分度为 0.32" would be a
  fabricated measurement and is not. Bare words are therefore only flagged when
  an empirical qualifier or a plausible psychometric value sits next to them.

    python tools/check_phase1_ledger.py phase1-read-01
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LEDGER = ROOT / "requirements" / "medium-plus-2026-10-21" / "ledger"
BATCHES = ROOT / "requirements" / "medium-plus-2026-10-21" / "batches"

sys.stdout.reconfigure(encoding="utf-8")

REQUIRED_Q_FIELDS = (
    "id", "status", "issueTypes", "independentSolve", "optionTruth",
    "difficultyRationale", "currentKnowledgeUse", "rewriteDirective", "evidence",
)
STATUSES = {"学术通过", "中等以上估计通过", "范围待核实", "待重写", "接入阻塞"}
PASSING = {"学术通过", "中等以上估计通过"}
VERDICTS = {"true", "false"}

# 心理测量学指标词：只有以断言形式出现才违规。
PSYCH_TERMS = ("正确率", "区分度", "实测难度", "预期提分", "通过率", "难度系数", "信度", "效度", "提分")
# 无条件违规：这些词本身就是"报告了一个测量值"的说法。
ALWAYS_FORBIDDEN = ("难度系数", "预期提分", "预计提分", "提分")
# 实证性限定词：出现即说明在陈述测量结果。
EMPIRICAL = ("实测", "测量结果", "调查显示", "统计显示", "抽样", "样本数据", "实测得",
             "考生实际", "经验值", "预测试", "试测", "实测正确率")
# 否定形式不算实证表述。
NEGATED = ("非实测", "未实测", "不实测", "无法实测", "并非实测", "不是实测", "无实测")
# 心理测量学取值只可能是小数或百分比。
PSYCH_VALUE = re.compile(r"\d+\.\d+|\d+\s*%")
# 明确的免责/不可测声明，不算违规。
DISCLAIMER = ("无考生样本", "无样本", "不给正确率", "未提供", "无法测", "不可测", "无法给出",
              "没有数据", "无数据", "不臆测", "不给", "无从", "不预期提分", "不提分", "无法提分")
# 题内情境量：题干/改写方案自带的假设数据（如"某次模考 20 道错题，重做对 8 道"），
# 说的是这道题里的数，不是对本项目考生的测量。
SCENARIO = ("某次", "某同学", "某学生", "假设", "假如", "情境", "题干", "题中", "题里", "模考",
            "示例", "例如", "设定", "重做", "二刷", "答对", "做对", "错题", "重测", "若把", "若")


def honesty_violations(text: str) -> list[str]:
    hits: list[str] = []
    for term in PSYCH_TERMS:
        for match in re.finditer(re.escape(term), text):
            start, end = match.start(), match.end()
            context = text[max(0, start - 40): min(len(text), end + 40)]
            if any(word in context for word in DISCLAIMER):
                continue
            if term in ALWAYS_FORBIDDEN:
                hits.append(f"{term}（无条件禁止）")
                continue
            # 实证性措辞优先于题内情境：说"实测/调查"就是在陈述测量结果。
            cleaned = context
            for negated in NEGATED:
                cleaned = cleaned.replace(negated, "")
            if any(word in cleaned for word in EMPIRICAL):
                hits.append(f"{term} 出现在实证性表述中")
                continue
            if any(word in context for word in SCENARIO):
                continue
            after = text[end: end + 6]
            if PSYCH_VALUE.search(after):
                hits.append(f"{term} 紧跟数值「{after.strip()[:10]}」")
                continue
    return hits


def source_question_count(unit: dict) -> int:
    """How many questions the unit's source file actually has."""
    rel = unit.get("dir", "")
    if unit.get("kind") == "task":
        path = ROOT / "drafts" / "task-quizzes" / rel / "questions.json"
    else:
        path = ROOT / rel
    if not path.exists():
        return -1
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception:  # noqa: BLE001
        return -1
    return len(data.get("questions") or [])


def main() -> int:
    if len(sys.argv) < 2:
        print("用法: python tools/check_phase1_ledger.py phase1-read-NN")
        return 2
    name = sys.argv[1]
    path = LEDGER / f"{name}.json"
    if not path.exists():
        print(f"FAIL 找不到台账: {path}")
        return 1
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001
        print(f"FAIL JSON 解析失败: {exc}")
        return 1

    errors: list[str] = []
    units = [u for u in data.get("units", []) if isinstance(u, dict)]
    total = 0
    status_count: dict[str, int] = {}

    # 覆盖核对：清单里的每一份源稿都必须在台账中，且题数与源文件一致。
    manifest_path = BATCHES / f"{name}.json"
    if manifest_path.exists():
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        by_dir = {u.get("dir"): u for u in units}
        for unit in manifest.get("units", []):
            rel = unit.get("dir", "?")
            entry = by_dir.get(rel)
            if entry is None:
                errors.append(f"[未覆盖] 清单里的 {rel} 不在台账中")
                continue
            expected = source_question_count(unit)
            actual = len([q for q in entry.get("questions", []) if isinstance(q, dict)])
            if expected >= 0 and actual != expected:
                errors.append(f"[题数不符] {rel} 源文件 {expected} 题，台账 {actual} 题")
        for rel in by_dir:
            if rel not in {u.get("dir") for u in manifest.get("units", [])}:
                errors.append(f"[越界] 台账含清单外源稿 {rel}")
    else:
        errors.append(f"[缺清单] 找不到分片清单 {manifest_path}")

    for unit in units:
        rel = unit.get("dir", "?")
        questions = [q for q in unit.get("questions", []) if isinstance(q, dict)]
        if not questions:
            errors.append(f"[空源稿] {rel} 没有任何题")
        for question in questions:
            total += 1
            qid = question.get("id", "?")
            for field in REQUIRED_Q_FIELDS:
                if field not in question:
                    errors.append(f"[缺字段] {rel} / {qid} 缺 {field}")
                    continue
                value = question[field]
                if value is None or (isinstance(value, (str, list, dict)) and not value):
                    # issueTypes 允许为空（通过状态表示"没发现问题"），由下面的专门规则判定。
                    if field != "issueTypes":
                        errors.append(f"[空值] {rel} / {qid} 的 {field} 为空")
            status = question.get("status")
            if status not in STATUSES:
                errors.append(f"[非法 status] {rel} / {qid} = {status!r}")
            else:
                status_count[status] = status_count.get(status, 0) + 1
            # 非通过状态必须至少写出一个问题类型；通过状态允许为空。
            if status not in PASSING and not question.get("issueTypes"):
                errors.append(f"[缺问题类型] {rel} / {qid} 状态 {status} 但 issueTypes 为空")
            truth = question.get("optionTruth")
            if isinstance(truth, list):
                if len(truth) != 4:
                    errors.append(f"[选项数] {rel} / {qid} optionTruth 有 {len(truth)} 项，应为 4")
                for item in truth:
                    if not isinstance(item, dict):
                        errors.append(f"[选项结构] {rel} / {qid} optionTruth 项不是对象")
                        continue
                    if item.get("verdict") not in VERDICTS:
                        errors.append(f"[判定值] {rel} / {qid} verdict={item.get('verdict')!r}")
                    if not str(item.get("text") or "").strip():
                        errors.append(f"[选项文本] {rel} / {qid} 缺 text")
            for field in REQUIRED_Q_FIELDS:
                blob = question.get(field)
                if isinstance(blob, str):
                    for hit in honesty_violations(blob):
                        errors.append(f"[学术诚实] {rel} / {qid} 的 {field} 出现「{hit}」")

    print(f"== {name} ==")
    print(f"源稿 {len(units)} 份 / 题目 {total} 道")
    if status_count:
        print("状态: " + " / ".join(f"{k} {v}" for k, v in sorted(status_count.items())))
    if errors:
        print(f"问题 {len(errors)} 条：")
        for e in errors[:40]:
            print(f"  {e}")
        if len(errors) > 40:
            print(f"  … 其余 {len(errors) - 40} 条")
        return 1
    print("通过：字段齐全、状态合法、判真伪四项齐全、无不可测量的心理测量学断言")
    return 0


if __name__ == "__main__":
    sys.exit(main())
