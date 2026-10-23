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
    # 2026-10-23：按 QuizVolumeCoverageTest 清点出的实际排程缺口补写第一份新卷
    # （h6:cs-081#0#1），故 h6 由 380 卷 / 1,900 题增至 381 卷 / 1,905 题，
    # 总量 405 卷 / 2,025 题 → 406 卷 / 2,030 题；r6 旧日期卷不动。
    # 这个闸门的作用就是让"卷数变了"必须有人显式改这里并说明来源，不能悄悄漂移。
    EXPECTED = {"papers": 406, "questions": 2030, "h6": 381, "h6q": 1905, "r6": 25, "r6q": 125}
    if (len(papers) != EXPECTED["papers"] or n_h_q != EXPECTED["questions"]
            or len(h6) != EXPECTED["h6"] or n_h6_q != EXPECTED["h6q"]
            or len(r6) != EXPECTED["r6"] or n_r6_q != EXPECTED["r6q"]):
        print("FAIL: 任务卷必须是 %d 卷 / %d 题，且为 %d 份 h6 + %d 份 r6"
              "（实际卷 %d / 题 %d，h6 %d/%d，r6 %d/%d），中止。"
              % (EXPECTED["papers"], EXPECTED["questions"], EXPECTED["h6"], EXPECTED["r6"],
                 len(papers), n_h_q, len(h6), n_h6_q, len(r6), n_r6_q))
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
