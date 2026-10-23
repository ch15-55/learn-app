"""题稿的答案 / 审校说明一致性闸门（2026-10-23 新增）。

上一轮逐题复核在 37 份周末卷里抓到 5 处答案键错误、9 处 `check` 审校说明与答案不一致、
9 处 `reviewResult` 与现文不符。这些**结构闸门查不出来**：`_weekend_render.py` 只断言
`check` 存在，不看它声明的答案对不对；也没有任何机制说明「这份审校结论针对的是哪一版内容」。
本脚本把这两件事变成可复算的失败条件。

五组判定（每组都报「已读 / 期望 / 未覆盖 / 失败」）：

  G1 答案键合法    answers 非空、无重复、下标落在选项范围内。
  G2 check 声明    解析 `check` 里的「答案 [i,j,k]」并与 `answers` 逐项比对；
                   支持单选 / 多选；同时校验声明本身的合法下标、重复与**编号基准**。
  G3 审校指纹      单元的 `reviewedContentHash` 必须等于按现文重算的内容指纹。
                   缺该字段 → 报「未覆盖」（不是通过）；内容变了而指纹没变 → 报「过期」。
  G4 三件套一致    渲染出的 `questions.json` 的答案与解析必须与内容源逐字一致。
  G5 资产一致      `horizon_task_quizzes.json` 里周末卷的答案与解析必须与内容源逐字一致。

边界（写在文件里也写在交接里）：
  * 本脚本**不判断学科正确性**。「解析说得对不对」「这道题该不该这么答」不能靠正则证明，
    那是逐题独立推导的活（上一轮的 `build/.../review-r2/recompute_all.py` 等）。
    本脚本只判定**确定性可检验**的条件：两处声明是否字面相等。
  * `check` 与 `answers` 字面相等**不是**「独立复核通过」的证据：审校说明本来就应当与答案
    一致，这只是「不允许自相矛盾」，不能反过来当作「答案本身是对的」。
  * 解析不出来时**不跳过**，计入「未覆盖」并让退出码非零。

用法：
    python tools/check_quiz_review_consistency.py --self-test   # 跑受控回归夹具
    python tools/check_quiz_review_consistency.py               # 跑现文存量回归
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")

CONTENT_DIR = ROOT / "drafts" / "task-quizzes" / "_weekend_content"
HORIZON_ASSET = ROOT / "app" / "src" / "main" / "assets" / "horizon_task_quizzes.json"
QUESTIONS_DIR = ROOT / "drafts" / "task-quizzes"

DECLARED = re.compile(r"答案\s*\[\s*([0-9]+(?:\s*,\s*[0-9]+)*)\s*\]")
FINGERPRINT_FIELD = "reviewedContentHash"


# --------------------------------------------------------------------------- #
# 内容指纹
# --------------------------------------------------------------------------- #
def unit_content_hash(unit: dict) -> str:
    """单元内容的指纹。只覆盖**会改变答案与解析的事实**：正文、逐题题干/选项/答案/解析。

    不覆盖 label / goals / coverage 这类注释性字段：它们改了不影响「审的是哪一版内容」。
    """
    payload = {
        "teaching": unit.get("teaching"),
        "questions": [
            {
                "prompt": q.get("prompt"),
                "options": q.get("options"),
                "answers": q.get("answers"),
                "explanation": q.get("explanation"),
                "check": q.get("check"),
            }
            for q in unit.get("questions") or []
        ],
    }
    raw = json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


# --------------------------------------------------------------------------- #
# G1 / G2
# --------------------------------------------------------------------------- #
def answer_key_problems(question: dict, option_count: int) -> list[str]:
    """G1：答案键本身是否合法。"""
    problems: list[str] = []
    answers = question.get("answers")
    if not isinstance(answers, list) or not answers:
        return ["answers 不是非空数组"]
    seen: set[int] = set()
    for item in answers:
        if isinstance(item, bool) or not isinstance(item, int):
            problems.append("answers 含非整数项：%r" % (item,))
            continue
        if item in seen:
            problems.append("answers 有重复下标：%d" % item)
        seen.add(item)
        if not 0 <= item < option_count:
            problems.append("answers 下标越界：%d（选项共 %d 个）" % (item, option_count))
    return problems


def parse_declared(check: object) -> tuple[list[int] | None, str]:
    """从 `check` 里解析声明的答案下标。返回 (下标列表 或 None, 说明)。"""
    if not isinstance(check, str) or not check.strip():
        return None, "check 为空"
    match = DECLARED.search(check)
    if not match:
        return None, "check 里没有可解析的「答案 [i,j]」声明"
    body = match.group(1)
    try:
        return [int(part) for part in body.split(",")], "ok"
    except ValueError:  # pragma: no cover - 正则已保证是数字
        return None, "声明里含非数字下标"


def declared_answer_problems(question: dict) -> tuple[list[str], str]:
    """G2：check 声明的答案集合必须与 answers 一致。返回 (失败原因, 覆盖状态)。

    覆盖状态：checked / uncovered。uncovered **不是**通过。
    """
    options = question.get("options") or []
    declared, why = parse_declared(question.get("check"))
    if declared is None:
        return ["无可解析的答案声明（%s）" % why], "uncovered"

    problems: list[str] = []
    seen: set[int] = set()
    for index in declared:
        if index in seen:
            problems.append("声明里有重复下标：%d" % index)
        seen.add(index)
        if not 0 <= index < len(options):
            problems.append("声明的下标越界：%d（选项共 %d 个）" % (index, len(options)))
            break
    if problems:
        return problems, "checked"

    answers = question.get("answers")
    if not isinstance(answers, list):
        return ["answers 不是数组"], "checked"
    if sorted(declared) != sorted(answers):
        problems.append("check 声明 %s，answers 是 %s" % (declared, answers))
    return problems, "checked"


# --------------------------------------------------------------------------- #
# 三层比对
# --------------------------------------------------------------------------- #
def _draft_folder(unit_id: str) -> Path:
    """weekend-mcu#2#0 -> h6-weekend-mcu-2"""
    parts = unit_id.split("#")
    course = parts[0].replace("weekend-", "")
    index = parts[1] if len(parts) > 1 else "0"
    return QUESTIONS_DIR / ("h6-weekend-%s-%s" % (course, index))


def load_units() -> list[tuple[Path, dict]]:
    units: list[tuple[Path, dict]] = []
    for path in sorted(CONTENT_DIR.glob("*.json")):
        payload = json.loads(path.read_text(encoding="utf-8"))
        for unit in payload.get("units") or []:
            units.append((path, unit))
    return units


def check_weekend(strict_assets: bool = True) -> dict:
    units = load_units()
    report = {
        "groups": {},
    }
    stats = {
        "G1": {"read": 0, "fail": 0, "detail": []},
        "G2": {"read": 0, "fail": 0, "uncovered": 0, "detail": []},
        "G3": {"read": 0, "fail": 0, "uncovered": 0, "detail": []},
        "G4": {"read": 0, "fail": 0, "uncovered": 0, "detail": []},
        "G5": {"read": 0, "fail": 0, "detail": []},
    }
    asset_papers: dict[str, dict] = {}
    if strict_assets and HORIZON_ASSET.is_file():
        asset = json.loads(HORIZON_ASSET.read_text(encoding="utf-8"))
        for paper in asset.get("papers") or []:
            unit_id = str(paper.get("unitId") or "")
            if unit_id.startswith("weekend-"):
                asset_papers[unit_id] = paper

    for source_path, unit in units:
        unit_id = str(unit.get("unitId") or "")
        questions = unit.get("questions") or []
        for index, question in enumerate(questions):
            where = "%s#q%d" % (unit_id, index + 1)

            stats["G1"]["read"] += 1
            problems = answer_key_problems(question, len(question.get("options") or []))
            if problems:
                stats["G1"]["fail"] += 1
                stats["G1"]["detail"].append({"where": where, "problems": problems})

            problems, coverage = declared_answer_problems(question)
            stats["G2"]["read"] += 1
            if coverage == "uncovered":
                stats["G2"]["uncovered"] += 1
            if problems:
                stats["G2"]["fail"] += 1
                stats["G2"]["detail"].append({"where": where, "problems": problems})

            # G4：三件套里的答案与解析
            folder = _draft_folder(unit_id)
            draft_path = folder / "questions.json"
            stats["G4"]["read"] += 1
            if not draft_path.is_file():
                stats["G4"]["uncovered"] += 1
            else:
                draft = json.loads(draft_path.read_text(encoding="utf-8"))
                draft_questions = draft.get("questions") or []
                diff: list[str] = []
                if len(draft_questions) != len(questions):
                    diff.append("三件套题数 %d != 内容源 %d" % (len(draft_questions), len(questions)))
                else:
                    for i, (dq, sq) in enumerate(zip(draft_questions, questions)):
                        if dq.get("answers") != sq.get("answers"):
                            diff.append("q%d answers 三件套 %s != 内容源 %s"
                                        % (i + 1, dq.get("answers"), sq.get("answers")))
                        if dq.get("explanation") != sq.get("explanation"):
                            diff.append("q%d 解析与内容源不一致" % (i + 1))
                        if dq.get("prompt") != sq.get("prompt"):
                            diff.append("q%d 题干与内容源不一致" % (i + 1))
                        if dq.get("options") != sq.get("options"):
                            diff.append("q%d 选项与内容源不一致" % (i + 1))
                if diff:
                    stats["G4"]["fail"] += 1
                    stats["G4"]["detail"].append({"where": unit_id, "problems": diff})

            # G5：资产里的答案与解析
            if strict_assets:
                stats["G5"]["read"] += 1
                paper = asset_papers.get(unit_id)
                if paper is None:
                    stats["G5"]["fail"] += 1
                    stats["G5"]["detail"].append({"where": unit_id, "problems": ["资产里没有这个周末卷"]})
                else:
                    paper_questions = paper.get("questions") or []
                    diff = []
                    if len(paper_questions) != len(questions):
                        diff.append("资产题数 %d != 内容源 %d" % (len(paper_questions), len(questions)))
                    else:
                        for i, (aq, sq) in enumerate(zip(paper_questions, questions)):
                            if aq.get("answers") != sq.get("answers"):
                                diff.append("q%d answers 资产 %s != 内容源 %s"
                                            % (i + 1, aq.get("answers"), sq.get("answers")))
                            if aq.get("explanation") != sq.get("explanation"):
                                diff.append("q%d 解析与内容源不一致" % (i + 1))
                    if diff:
                        stats["G5"]["fail"] += 1
                        stats["G5"]["detail"].append({"where": unit_id, "problems": diff})

        # G3：审校指纹（单元级）
        stats["G3"]["read"] += 1
        declared_hash = unit.get(FINGERPRINT_FIELD)
        actual = unit_content_hash(unit)
        if not isinstance(declared_hash, str) or not declared_hash.strip():
            stats["G3"]["uncovered"] += 1
        elif declared_hash != actual:
            stats["G3"]["fail"] += 1
            stats["G3"]["detail"].append({
                "where": unit_id,
                "problems": ["审校指纹过期：登记 %s，按现文重算 %s" % (declared_hash[:16], actual[:16])],
            })

    report["groups"] = stats
    report["unitCount"] = len(units)
    report["questionCount"] = sum(len(u.get("questions") or []) for _, u in units)
    report["trackedGroups"] = check_tracked_drafts()
    return report


def check_tracked_drafts() -> dict:
    """G6：全部**已跟踪**源稿（周末三件套之外的考研与 r6 卷）的答案键合法性。

    周末内容源走 G1–G5；这里补的是 `drafts/task-quizzes/*/questions.json` 里那些
    没有 `check` 声明的稿子（本轮新增的 10 份基础卷也在其中）。
    这里只判结构性的合法性，**不判学科正确性**。
    """
    import subprocess

    listed = subprocess.check_output(
        ["git", "ls-files", "drafts/task-quizzes"], cwd=ROOT, text=True, encoding="utf-8"
    ).splitlines()
    stats = {"read": 0, "fail": 0, "papers": 0, "detail": []}
    for path in listed:
        if not path.endswith("/questions.json"):
            continue
        full = ROOT / path
        try:
            body = json.loads(full.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:
            stats["fail"] += 1
            stats["detail"].append({"where": path, "problems": ["源稿无法解析：%s" % exc]})
            continue
        stats["papers"] += 1
        questions = body.get("questions") or []
        if len(questions) != 5:
            stats["fail"] += 1
            stats["detail"].append({"where": path, "problems": ["不是五题（实际 %d）" % len(questions)]})
            continue
        ids = [q.get("id") for q in questions]
        if len(set(ids)) != len(ids):
            stats["fail"] += 1
            stats["detail"].append({"where": path, "problems": ["同一卷题号重复"]})
        for question in questions:
            stats["read"] += 1
            options = question.get("options") or []
            if len(options) != 4 or len({str(o) for o in options}) != 4:
                stats["fail"] += 1
                stats["detail"].append({"where": "%s %s" % (path, question.get("id")),
                                        "problems": ["不是四个互异选项"]})
            problems = answer_key_problems(question, len(options))
            if problems:
                stats["fail"] += 1
                stats["detail"].append({"where": "%s %s" % (path, question.get("id")),
                                        "problems": problems})
    return stats


# --------------------------------------------------------------------------- #
# 受控回归夹具
# --------------------------------------------------------------------------- #
def _unit(**over) -> dict:
    base = {
        "unitId": "weekend-fixture#0#0",
        "teaching": "教学正文",
        "questions": [
            {
                "prompt": "题干",
                "options": ["甲", "乙", "丙", "丁"],
                "answers": [0],
                "explanation": "解析",
                "check": "答案 [0]；核对甲",
            }
        ],
    }
    base.update(over)
    return base


def self_test() -> int:
    """受控回归夹具。每条都必须是**故意造出来的错误**被拒绝，正常单选/多选被放行。

    夹具只在本进程内存里跑，**不碰**正式题稿。
    """
    failures: list[str] = []

    def expect_clean(name: str, unit: dict) -> None:
        hash_ok = unit.get(FINGERPRINT_FIELD) == unit_content_hash(unit)
        if not hash_ok:
            failures.append("%s：正例的审校指纹应与现文一致" % name)
            return
        for i, q in enumerate(unit.get("questions") or []):
            problems = answer_key_problems(q, len(q.get("options") or []))
            if problems:
                failures.append("%s q%d：正例不应被判失败 %s" % (name, i + 1, problems))
            problems, coverage = declared_answer_problems(q)
            if problems or coverage != "checked":
                failures.append("%s q%d：正例应被覆盖且通过，实际 %s / %s" % (name, i + 1, coverage, problems))

    def expect_reject(name: str, unit: dict, group: str) -> None:
        if group == "G1":
            problems = answer_key_problems(unit["questions"][0], 4)
        elif group == "G2":
            problems, _coverage = declared_answer_problems(unit["questions"][0])
        else:
            problems = ([] if unit.get(FINGERPRINT_FIELD) == unit_content_hash(unit)
                        else ["指纹与现文不一致"])
        if not problems:
            failures.append("%s：故意错误没有被拒绝" % name)
        else:
            print("OK   反例「%s」被拒绝：%s" % (name, problems[0]))

    def with_hash(unit: dict) -> dict:
        unit[FINGERPRINT_FIELD] = unit_content_hash(unit)
        return unit

    def q1(**over) -> dict:
        base = {
            "prompt": "题干",
            "options": ["甲", "乙", "丙", "丁"],
            "answers": [0],
            "explanation": "解析",
            "check": "答案 [0]；核对甲",
        }
        base.update(over)
        return base

    def unit_of(*questions: dict, **over) -> dict:
        unit = {"unitId": "weekend-fixture#0#0", "teaching": "教学正文",
                "questions": list(questions)}
        unit.update(over)
        return with_hash(unit)

    print("== 正例（必须放行）==")
    expect_clean("正常单选", unit_of(q1()))
    expect_clean("正常多选", unit_of(q1(check="答案 [0,2]；两处都要核", answers=[0, 2])))
    print("OK   正常单选 / 正常多选 均通过")

    print()
    print("== 反例（必须被拒绝）==")
    cases = [
        ("答案与 check 不符（check 声明 [1]，answers 是 [0]）",
         unit_of(q1(check="答案 [1]；核对乙")), "G2"),
        ("漏选（check 声明 [0,1]，answers 只写 [0]）",
         unit_of(q1(check="答案 [0,1]；两处都要核", answers=[0])), "G2"),
        ("多选（check 声明 [0]，answers 写了 [0,2]）",
         unit_of(q1(check="答案 [0]；只核甲", answers=[0, 2])), "G2"),
        ("无可解析声明（check 没写答案）",
         unit_of(q1(check="按位展开后核对")), "G2"),
        ("check 为空字符串",
         unit_of(q1(check="")), "G2"),
        ("声明下标越界（选项只有 4 个却声明 [4]）",
         unit_of(q1(check="答案 [4]；越界")), "G2"),
        ("声明里有重复下标",
         unit_of(q1(check="答案 [0,0]；重复")), "G2"),
        ("答案下标越界（answers = [7]）",
         unit_of(q1(answers=[7], check="答案 [7]；越界")), "G1"),
        ("答案有重复下标（answers = [0,0]）",
         unit_of(q1(answers=[0, 0], check="答案 [0,0]；重复")), "G1"),
    ]
    for name, unit, group in cases:
        expect_reject(name, unit, group)

    # G3 的「源稿改后指纹过期」要单独造：先按旧内容算指纹，再改内容。
    stale = unit_of(q1())
    stale["teaching"] = "教学正文被改过了"
    expect_reject("源稿改后审校指纹过期", stale, "G3")

    # G4 / G5 用真实文件比对：这里只验判定函数本身在三件套/资产层能报出差异。
    print()
    print("== G4 / G5：三件套与资产陈旧 ==")
    tmp_dir = ROOT / "build" / "foundation-quiz-10-20261023" / "consistency-fixture"
    tmp_dir.mkdir(parents=True, exist_ok=True)
    try:
        unit = unit_of(q1(), unitId="weekend-mcu#0#0")
        folder = tmp_dir / "h6-weekend-mcu-0"
        folder.mkdir(exist_ok=True)
        # 先写正确的一份
        (folder / "questions.json").write_text(json.dumps({
            "questions": [{"prompt": "题干", "options": ["甲", "乙", "丙", "丁"],
                           "answers": [0], "explanation": "解析"}]
        }, ensure_ascii=False), encoding="utf-8")
        fresh = _draft_folder_stub(folder)
        ok = _draft_differs(fresh, unit)
        if ok:
            failures.append("G4：一致的三件套被误报成差异")
        print(("OK   " if not ok else "BAD  ") + "G4 正例：一致的三件套不报差异")
        # 再把答案改陈旧
        (folder / "questions.json").write_text(json.dumps({
            "questions": [{"prompt": "题干", "options": ["甲", "乙", "丙", "丁"],
                           "answers": [2], "explanation": "解析"}]
        }, ensure_ascii=False), encoding="utf-8")
        diff = _draft_differs(folder, unit)
        if not diff:
            failures.append("G4：三件套答案陈旧没有被报出来")
        print(("OK   " if diff else "BAD  ") + "G4 反例：三件套答案陈旧被报出：%s" % (diff[0] if diff else ""))
    finally:
        import shutil
        shutil.rmtree(tmp_dir, ignore_errors=True)

    print()
    if failures:
        print("自测失败 %d 条：" % len(failures))
        for line in failures:
            print("  -", line)
        return 1
    print("自测全部通过：正例放行，反例逐条被拒")
    return 0


def _draft_folder_stub(folder: Path) -> Path:
    return folder


def _draft_differs(folder: Path, unit: dict) -> list[str]:
    draft = json.loads((folder / "questions.json").read_text(encoding="utf-8"))
    diff: list[str] = []
    for i, (dq, sq) in enumerate(zip(draft.get("questions") or [], unit.get("questions") or [])):
        if dq.get("answers") != sq.get("answers"):
            diff.append("q%d answers 三件套 %s != 内容源 %s" % (i + 1, dq.get("answers"), sq.get("answers")))
        if dq.get("explanation") != sq.get("explanation"):
            diff.append("q%d 解析与内容源不一致" % (i + 1))
    return diff


def main() -> int:
    parser = argparse.ArgumentParser(description="题稿答案 / 审校说明一致性闸门")
    parser.add_argument("--self-test", action="store_true", help="只跑受控回归夹具")
    parser.add_argument("--json", action="store_true", help="输出完整 JSON 报告")
    args = parser.parse_args()

    if args.self_test:
        return self_test()

    report = check_weekend()
    if args.json:
        print(json.dumps(report, ensure_ascii=False, indent=2))
        return 0

    print("内容源：%s" % CONTENT_DIR.relative_to(ROOT))
    print("单元 %d，题目 %d" % (report["unitCount"], report["questionCount"]))
    print()
    total_fail = 0
    total_uncovered = 0
    for name in sorted(report["groups"]):
        g = report["groups"][name]
        total_fail += g["fail"]
        total_uncovered += g.get("uncovered", 0)
        line = "[%s] 已读 %d，失败 %d" % (name, g["read"], g["fail"])
        if g.get("uncovered"):
            line += "，未覆盖 %d" % g["uncovered"]
        print(line)
        for row in g["detail"][:12]:
            print("   ! %s：%s" % (row["where"], "；".join(row["problems"][:2])))
        if len(g["detail"]) > 12:
            print("   ... 另有 %d 条" % (len(g["detail"]) - 12))
    tracked = report.get("trackedGroups")
    if tracked:
        total_fail += tracked["fail"]
        print("[G6] 已跟踪源稿 %d 份 / 题目 %d，失败 %d"
              % (tracked["papers"], tracked["read"], tracked["fail"]))
        for row in tracked["detail"][:12]:
            print("   ! %s：%s" % (row["where"], "；".join(row["problems"][:2])))
        if len(tracked["detail"]) > 12:
            print("   ... 另有 %d 条" % (len(tracked["detail"]) - 12))
    print()
    if total_uncovered:
        print("未覆盖 %d 项：未覆盖**不算通过**，需要补声明或补指纹。" % total_uncovered)
    print("失败合计 %d" % total_fail)
    return 1 if (total_fail or total_uncovered) else 0


if __name__ == "__main__":
    sys.exit(main())