"""重建打包资产（H-0 的可执行入口）。

两个生成器 `tools/generate_quizzes.py` 与 `tools/build_horizon_quizzes.py` 都是直接
往 `app/src/main/assets/` 写。本脚本把它们**拦在内存里**跑完，先出一份差异报告，
只有显式加 `--write --yes` 才真正落盘。

    # 默认：只算不写，出差异报告（正式资产一字未动）
    python tools/rebuild_assets.py

    # 真正重建（会覆盖 app/src/main/assets 下的两份资产 + 一份账本）
    python tools/rebuild_assets.py --write --yes

落盘前会做安全检查：重新生成的结果必须能解析、节点数与题数自洽，
且与现有资产的差异条数会先打印出来供人工确认。
"""
from __future__ import annotations

import json
import runpy
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")

sys.path.insert(0, str(ROOT / "tools"))
from diff_generated_assets import (  # noqa: E402
    Capture,
    HORIZON_ASSET,
    TASK_ASSET,
    compare,
    index_horizon,
    index_task,
)

# 生成器额外会写的账本文件（build_horizon_quizzes.py 负责）
EXTRA_TARGETS = ["requirements/evidence/1.7.12-quiz-coverage.json",
                 "requirements/evidence/1.7.13-quiz-coverage.json"]

# --- 任务卷数量闸门 ----------------------------------------------------------
# 2026-10-23（周末拓展课闭环轮）之前：卷数是写死的常量（406 卷 / 2,030 题 =
# 381 份 h6 + 25 份 r6）。写死的意义是"卷数变了必须有人显式改这里并说明来源"。
#
# 这一轮周末拓展课按单元逐份补卷（每单元 1 份 5 题卷），卷数会随批次增长，
# 再写死总卷数只会让人反复改常量、看不出变化来自哪里。改成：
#   * 考研卷（h6 里非周末的部分）与 r6 旧日期卷：**仍然钉死**，多一份少一份都要
#     显式改这里的常量并说明来源；
#   * 周末卷：期望值由**内容源实际清点**得出（drafts/task-quizzes/_weekend_content/*.json
#     里已写的单元数），资产里的周末卷必须与它逐份对上，每份正好 5 题。
# 两边都必须对上：内容源多写一个单元而没渲染三件套，会在这里被挡住。
EXAM_H6_PAPERS = 381
EXAM_H6_QUESTIONS = 1905
R6_PAPERS = 25
R6_QUESTIONS = 125
WEEKEND_CONTENT = ROOT / "drafts" / "task-quizzes" / "_weekend_content"
QUESTIONS_PER_PAPER = 5


def expected_weekend_units() -> int:
    """内容源里已写的周末单元数（每个单元一份五题卷）。"""
    total = 0
    for path in sorted(WEEKEND_CONTENT.glob("*.json")):
        payload = json.loads(path.read_text(encoding="utf-8"))
        total += len(payload.get("units") or [])
    return total


def check_paper_counts(*, papers: int, n_h_q: int, len_h6: int, n_h6_q: int,
                       len_r6: int, n_r6_q: int, weekend_expected: int) -> str:
    """返回空串表示通过；否则返回一条说明（含期望与实际）的失败原因。"""
    want_papers = EXAM_H6_PAPERS + R6_PAPERS + weekend_expected
    want_questions = EXAM_H6_QUESTIONS + R6_QUESTIONS + weekend_expected * QUESTIONS_PER_PAPER
    want_h6 = EXAM_H6_PAPERS + weekend_expected
    want_h6_q = EXAM_H6_QUESTIONS + weekend_expected * QUESTIONS_PER_PAPER
    if len_r6 != R6_PAPERS or n_r6_q != R6_QUESTIONS:
        return ("r6 旧日期卷必须是 %d 卷 / %d 题（实际 %d / %d），"
                "多一份少一份都要显式改来源说明。" % (R6_PAPERS, R6_QUESTIONS, len_r6, n_r6_q))
    if len_h6 != want_h6 or n_h6_q != want_h6_q:
        return ("h6 卷必须是 %d 份（考研 %d + 周末 %d）/ %d 题（实际 %d / %d），"
                "周末卷数必须与内容源清点一致。"
                % (want_h6, EXAM_H6_PAPERS, weekend_expected, want_h6_q, len_h6, n_h6_q))
    if papers != want_papers or n_h_q != want_questions:
        return ("任务卷总量必须是 %d 卷 / %d 题（实际 %d / %d），"
                "周末卷数必须与内容源清点一致。" % (want_papers, want_questions, papers, n_h_q))
    return ""


def self_test() -> int:
    """闸门自身的正反自测：正例必须放行，反例必须逐条被拒。"""
    base = dict(papers=EXAM_H6_PAPERS + R6_PAPERS, n_h_q=EXAM_H6_QUESTIONS + R6_QUESTIONS,
                len_h6=EXAM_H6_PAPERS, n_h6_q=EXAM_H6_QUESTIONS,
                len_r6=R6_PAPERS, n_r6_q=R6_QUESTIONS, weekend_expected=0)
    ok = check_paper_counts(**base)
    print(("OK  " if ok == "" else "BAD ") + "正例（无周末卷）: " + (ok or "放行"))
    bad = 0
    cases = [
        ("考研卷多一份", {**base, "len_h6": EXAM_H6_PAPERS + 1}),
        ("考研题少一道", {**base, "n_h6_q": EXAM_H6_QUESTIONS - 1}),
        ("r6 卷少一份", {**base, "len_r6": R6_PAPERS - 1}),
        ("总量对不上", {**base, "papers": base["papers"] + 1}),
    ]
    for name, payload in cases:
        msg = check_paper_counts(**payload)
        rejected = bool(msg)
        bad += 0 if rejected else 1
        print(("OK  " if rejected else "BAD ") + name + ": " + (msg[:70] if msg else "没有被拒绝"))
    print(f"反例未被拒绝数: {bad}")
    return 1 if (ok != "" or bad) else 0


def run_generator(script: str) -> dict[str, str]:
    with Capture() as cap:
        runpy.run_path(str(ROOT / "tools" / script), run_name="__main__")
        return dict(cap.writes)


def collect() -> tuple[str, str, str | None]:
    """返回 (task 资产载荷, horizon 资产载荷, 1.7.13 覆盖账本或 None)。"""
    fresh_task = run_generator("generate_quizzes.py")
    task_payload = next(
        (d for p, d in fresh_task.items() if p.endswith("app/src/main/assets/task_quizzes.json")),
        None,
    )
    if task_payload is None:
        raise SystemExit("FAIL: generate_quizzes.py 未产出 task_quizzes.json")

    fresh_horizon = run_generator("build_horizon_quizzes.py")
    horizon_payload = next(
        (d for p, d in fresh_horizon.items() if p.endswith("app/src/main/assets/horizon_task_quizzes.json")),
        None,
    )
    if horizon_payload is None:
        raise SystemExit("FAIL: build_horizon_quizzes.py 未产出 horizon_task_quizzes.json")
    coverage_payload = next(
        (d for p, d in fresh_horizon.items() if p.endswith("requirements/evidence/1.7.13-quiz-coverage.json")),
        None,
    )
    return task_payload, horizon_payload, coverage_payload


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    write = "--write" in sys.argv
    confirmed = "--yes" in sys.argv

    task_payload, horizon_payload, coverage_payload = collect()
    new_task = json.loads(task_payload)
    new_horizon = json.loads(horizon_payload)

    # --- 落盘前自检 ---
    nodes = new_task.get("nodes") or {}
    n_task_q = sum(len(v) for v in nodes.values())
    papers = new_horizon.get("papers") or []
    n_h_q = sum(len(p.get("questions") or []) for p in papers)
    print("=== 将要写入的资产 ===")
    print("task_quizzes.json        节点 %d，题目 %d" % (len(nodes), n_task_q))
    print("horizon_task_quizzes.json 卷 %d，题目 %d" % (len(papers), n_h_q))
    if len(nodes) != 150:
        print("FAIL: 知识点节点数不是 150（实际 %d），中止。" % len(nodes))
        return 1
    if n_task_q != 1500:
        print("FAIL: 知识点题目数不是 1500（实际 %d），中止。" % n_task_q)
        return 1
    h6 = [p for p in papers if str(p.get("taskId") or "").startswith("h6:")]
    r6 = [p for p in papers if str(p.get("taskId") or "").startswith("r6:")]
    n_h6_q = sum(len(p.get("questions") or []) for p in h6)
    n_r6_q = sum(len(p.get("questions") or []) for p in r6)
    print("  其中 h6 %d 卷 / %d 题，r6 %d 卷 / %d 题" % (len(h6), n_h6_q, len(r6), n_r6_q))
    weekend_expected = expected_weekend_units()
    problem = check_paper_counts(
        papers=len(papers), n_h_q=n_h_q, len_h6=len(h6), n_h6_q=n_h6_q,
        len_r6=len(r6), n_r6_q=n_r6_q, weekend_expected=weekend_expected)
    if problem:
        print("FAIL: " + problem)
        return 1

    # --- 差异报告 ---
    committed_task = json.loads(TASK_ASSET.read_text(encoding="utf-8"))
    committed_horizon = json.loads(HORIZON_ASSET.read_text(encoding="utf-8"))
    t_diff = compare("task_quizzes.json", index_task(committed_task), index_task(new_task))
    h_diff = compare("horizon_task_quizzes.json",
                     index_horizon(committed_horizon), index_horizon(new_horizon))
    for d in (t_diff, h_diff):
        print()
        print("[%s] committed=%d regenerated=%d" % (d["label"], d["committedQuestions"], d["regeneratedQuestions"]))
        print("  only-in-committed=%d only-in-regenerated=%d changed=%d"
              % (len(d["onlyInCommitted"]), len(d["onlyInRegenerated"]), len(d["changed"])))

    report = ROOT / "build" / "center-final-20261022" / "asset-rebuild-report.json"
    report.parent.mkdir(parents=True, exist_ok=True)
    report.write_text(json.dumps({"task": t_diff, "horizon": h_diff},
                                 ensure_ascii=False, indent=2), encoding="utf-8")
    print()
    print("差异报告：%s" % report.relative_to(ROOT))

    if not write:
        print()
        print("dry-run 结束：正式资产**未被修改**。确认差异无误后执行")
        print("    python tools/rebuild_assets.py --write --yes")
        return 0

    if not confirmed:
        print()
        print("要真正写入正式资产，请再加 --yes（当前只生成了差异报告，未写入）。")
        return 1

    TASK_ASSET.write_text(task_payload, encoding="utf-8")
    HORIZON_ASSET.write_text(horizon_payload, encoding="utf-8")
    coverage_path = ROOT / "requirements" / "evidence" / "1.7.13-quiz-coverage.json"
    if coverage_payload is not None:
        coverage_path.write_text(coverage_payload, encoding="utf-8")
    print()
    print("已写入：")
    print("  %s" % TASK_ASSET.relative_to(ROOT))
    print("  %s" % HORIZON_ASSET.relative_to(ROOT))
    if coverage_payload is not None:
        print("  %s" % coverage_path.relative_to(ROOT))
    return 0


if __name__ == "__main__":
    sys.exit(main())
