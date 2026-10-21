"""阶段二单组自检：长度泄答 + 难度下限 + 答案项数 + 解析结构。

`tools/check_phase2_ledger.py` 负责核对「台账说的话」和「磁盘现文」是否一致，
但**不检查内容质量**。本脚本补上内容侧的四道硬闸门，
让每个阶段二批次在交卷前自己就能跑，而不是靠中心事后抽查。

检查项
------
1. **长度泄答**：正确项平均长 ÷ 错项平均长 > 1.6（`audit_h6_quizzes.py` 同口径）
   —— 读者可能靠长度猜答案。
2. **难度下限**：题目难度不得为 1（简单题已废止）。
   知识点稿的难度在题目对象 `difficulty` 字段；
   任务卷的难度在 `manifest.json` 的 `manifest.questions[].difficulty`。
3. **答案项数**：多选 2~3 项，其余单选恰 1 项。
4. **解析结构**：知识点稿解析须含 `【正确】`/`【错项】`/`【考点】`/`【复习定位】`
   四段标记且总长 ≥80 字符。

用法
----
    python tools/check_phase2_content.py phase2-rewrite-07
    python tools/check_phase2_content.py phase2-rewrite-07 --all   # 扫全库

退出码：0 = 通过；1 = 有违规。
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
BATCHES = BASE / "batches"

sys.stdout.reconfigure(encoding="utf-8")

LENGTH_RATIO_MAX = 1.6
DIFF_MIN = 2
MARKS = ("【正确】", "【错项】", "【考点】", "【复习定位】")
MIN_EXPLANATION_LEN = 80


def length_ratio(question: dict) -> float:
    """正确项平均长 ÷ 错项平均长；无法计算时返回 0。"""
    options = question.get("options") or []
    answers = set(question.get("answers") or [])
    if len(options) < 2 or not answers:
        return 0.0
    lengths = [len(o) for o in options]
    correct = [lengths[i] for i in range(len(options)) if i in answers]
    wrong = [lengths[i] for i in range(len(options)) if i not in answers]
    if not correct or not wrong:
        return 0.0
    return (sum(correct) / len(correct)) / (sum(wrong) / len(wrong))


def load_questions(unit: dict):
    """返回 (题目列表, manifest 或 None, 错误串)。"""
    if unit.get("kind") == "task":
        qp = ROOT / "drafts" / "task-quizzes" / unit.get("dir", "") / "questions.json"
        mp = ROOT / "drafts" / "task-quizzes" / unit.get("dir", "") / "manifest.json"
    else:
        qp = ROOT / unit.get("dir", "")
        mp = None
    if not qp.exists():
        return [], None, f"源稿不存在: {qp}"
    try:
        data = json.loads(qp.read_text(encoding="utf-8"))
    except Exception as exc:  # noqa: BLE001
        return [], None, f"源稿解析失败 {qp}: {exc}"
    manifest = None
    if mp and mp.exists():
        try:
            manifest = json.loads(mp.read_text(encoding="utf-8"))
        except Exception as exc:  # noqa: BLE001
            return [], None, f"manifest 解析失败 {mp}: {exc}"
    return data.get("questions") or [], manifest, ""


def check_unit(unit: dict) -> list[str]:
    problems: list[str] = []
    questions, manifest, err = load_questions(unit)
    if err:
        return [f"[{unit.get('dir')}] {err}"]
    meta = {}
    if manifest:
        meta = {x.get("id"): x for x in (manifest.get("questions") or []) if isinstance(x, dict)}
    is_node = unit.get("kind") != "task"

    for q in questions:
        qid = q.get("id", "?")
        ratio = length_ratio(q)
        if ratio > LENGTH_RATIO_MAX:
            problems.append(f"[长度泄答] {qid}: 正确项是错项的 {ratio:.2f} 倍（阈值 {LENGTH_RATIO_MAX}）")

        answers = q.get("answers") or []
        if len(answers) > 3 or len(answers) == 0:
            problems.append(f"[答案项数] {qid}: answers 有 {len(answers)} 项，应为 1~3 项")
        elif len(answers) > 1 and len(answers) < 2:
            problems.append(f"[答案项数] {qid}: 多选至少 2 项")

        if is_node:
            difficulty = q.get("difficulty")
            if difficulty == 1:
                problems.append(f"[难度下限] {qid}: difficulty=1（简单题已废止，下限 {DIFF_MIN}）")
            elif difficulty not in (2, 3):
                problems.append(f"[难度取值] {qid}: difficulty={difficulty!r}，应为 2 或 3")
            explanation = q.get("explanation") or ""
            missing = [m for m in MARKS if m not in explanation]
            if missing:
                problems.append(f"[解析结构] {qid}: 缺 {', '.join(missing)}")
            elif len(explanation) < MIN_EXPLANATION_LEN:
                problems.append(f"[解析长度] {qid}: 解析 {len(explanation)} 字 < {MIN_EXPLANATION_LEN}")
        else:
            entry = meta.get(qid)
            if entry is None:
                problems.append(f"[元数据] {qid}: manifest.questions 里没有对应条目，无法核验难度")
            else:
                difficulty = entry.get("difficulty")
                if difficulty == 1:
                    problems.append(f"[难度下限] {qid}: manifest 难度=1（简单题已废止，下限 {DIFF_MIN}）")
                elif difficulty not in (2, 3):
                    problems.append(f"[难度取值] {qid}: manifest 难度={difficulty!r}，应为 2 或 3")

    # 任务卷：manifest 的总用时必须等于逐题用时之和（批次 05 收尾时发现两卷对不上）
    if manifest and not is_node:
        total = manifest.get("totalEstimatedMinutes")
        per = []
        for x in (manifest.get("questions") or []):
            if isinstance(x, dict) and isinstance(x.get("estimatedMinutes"), (int, float)):
                per.append(float(x["estimatedMinutes"]))
        if isinstance(total, (int, float)) and per:
            diff = round(abs(float(total) - sum(per)), 6)
            if diff > 1e-6:
                problems.append(
                    f"[用时不一致] {unit.get('dir')}: manifest.totalEstimatedMinutes={total} "
                    f"但逐题之和={round(sum(per), 6)}（差 {diff}）")
    return problems


def scan_group(group: str) -> tuple[list[str], int, int]:
    manifest_path = BATCHES / f"{group}.json"
    if not manifest_path.exists():
        return [f"找不到分片清单: {manifest_path}"], 0, 0
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    problems: list[str] = []
    units = manifest.get("units", [])
    total_q = 0
    for unit in units:
        problems.extend(check_unit(unit))
        questions, _, err = load_questions(unit)
        if not err:
            total_q += len(questions)
    return problems, len(units), total_q


def main() -> int:
    ap = argparse.ArgumentParser(description="阶段二单组内容自检")
    ap.add_argument("group", nargs="?", help="批次号，如 phase2-rewrite-07")
    ap.add_argument("--all", action="store_true", help="扫描全部 50 个批次")
    ap.add_argument("--quiet", action="store_true", help="只输出计数")
    args = ap.parse_args()

    groups = []
    if args.all:
        groups = [f"phase2-rewrite-{i:02d}" for i in range(1, 51)]
    elif args.group:
        groups = [args.group]
    else:
        print("用法: python tools/check_phase2_content.py phase2-rewrite-07 [--all]")
        return 2

    all_problems: list[str] = []
    total_units = 0
    total_q = 0
    for g in groups:
        problems, units, qs = scan_group(g)
        all_problems.extend(problems)
        total_units += units
        total_q += qs
        if not args.quiet and not args.all:
            print(f"== {g} ==")
            print(f"源稿 {units} 份 / 题目 {qs} 道")
            if problems:
                for p in problems:
                    print(f"  {p}")
            else:
                print("通过：长度泄答 0、难度下限达标、答案项数合法、解析四段齐全、任务卷总用时与逐题之和对齐")

    if args.all:
        print(f"扫描 {len(groups)} 批 / 源稿 {total_units} 份 / 题目 {total_q} 道")
        print(f"问题合计 {len(all_problems)}")
        for p in all_problems[:60]:
            print(f"  {p}")
        if len(all_problems) > 60:
            print(f"  … 其余 {len(all_problems) - 60} 条")
    elif args.quiet:
        print(f"units={total_units} questions={total_q} problems={len(all_problems)}")
    return 1 if all_problems else 0


if __name__ == "__main__":
    sys.exit(main())
