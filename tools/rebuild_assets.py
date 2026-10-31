"""重建打包资产（H-0 的可执行入口）。

两个生成器 `tools/generate_quizzes.py` 与 `tools/build_horizon_quizzes.py` 都是直接
往 `app/src/main/assets/` 写。本脚本把它们**拦在内存里**跑完，先出一份差异报告，
只有显式加 `--write --yes` 才真正落盘。

    # 默认：只算不写，出差异报告（正式资产一字未动）
    python tools/rebuild_assets.py

    # 指定本批报告目录（必须落在仓库 build/ 内）
    python tools/rebuild_assets.py --report-dir build/<批次>

    # 真正重建（会覆盖 app/src/main/assets 下的两份资产 + 一份账本）
    python tools/rebuild_assets.py --write --yes

落盘前会做安全检查：重新生成的结果必须能解析、节点数与题数自洽，
且与现有资产的差异条数会先打印出来供人工确认。

差异报告的输出位置（2026-10-23 修）：
  此前本文件把报告**写死**在 `build/center-final-20261022/asset-rebuild-report.json`。
  那是上一轮的目录，任何一次 dry-run 都会**静默覆盖**上一轮的报告，报告也就失去了
  「哪一轮跑出来的」这个身份。现在改成：
    * 不指定 `--report-dir` → 写入 `build/asset-rebuild/run-<时间戳>-<pid>/`，每次运行独立；
    * 指定 `--report-dir` → 必须解析后落在**仓库 `build/` 内**且不是 `build/` 本身，
      否则在**任何写入之前**就失败退出（不生成、不写资产、不写报告）；
    * 目标报告文件已存在 → 失败退出，绝不覆盖（保护旧轮报告与同批上一次运行的报告）；
    * 实际输出路径始终打印到 stdout。
  已经被覆盖掉的历史报告**不假装恢复**——原始内容已不可复原，只在交接里如实写明。
"""
from __future__ import annotations

import json
import os
import runpy
import sys
from datetime import datetime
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
#
# 考研卷 381 → 391、1,905 → 1,955（2026-10-23 首批 10 份基础缺卷轮）：
# 新增 10 份五题卷（50 题），单元是按 2026-10-22 投影的排程日期取的最早 10 个缺卷单元：
# math-001#0 / #0#1 / #0#2、math-002#0 / #0#1、math-003#0#1、math-004#0#1、math-005#0#1、
# cs-097#0、cs-118#0。清单与逐卷身份见 requirements/foundation-quiz-first10-20261023/。
# 考研卷 391 → 411、1,955 → 2,055（2026-10-23 续补 20 份基础缺卷轮）：
# 新增 20 份五题卷（100 题），单元是按 2026-10-22 投影的排程日期取的最早 20 个缺卷单元
# （每节点最多取一份、前置步已有卷、排除无真实词表/篇目的 english 单元）：
# math-006#0#1、math-008#0#1、cs-097#0#1、cs-118#0#1、math-009#0#1、math-010#0#1、
# math-057#0#1、cs-119#0#1、math-011#0#1、math-049#0#1、cs-083#0#1、math-012#0#1、
# math-050#0#1、math-058#0#1、cs-098#0#1、math-013#0#1、math-059#0#1、cs-084#0#1、
# cs-112#0#1、cs-120#0#1。清单与逐卷身份见 requirements/foundation-next20-20261023/。
#
# 考研卷 411 → 431、2,055 → 2,155（2026-10-24 续补 20 份基础缺卷轮，批次 foundation-next20b-20261024）：
# 新增 20 份五题卷（100 题），单元同样取自 2026-10-22 固定投影快照下**按实际任务日期最早**
# 的 20 个可核实且尚无卷的基础单元（每节点最多取一份、前置步已有卷、不跨节借卷、
# 排除无真实词表/篇目的 english 单元）：
# cs-118#1#1、cs-097#1#1、math-010#0#2、cs-119#1#1、math-011#0#2、math-050#0#2、
# cs-098#1#1、math-012#0#2、math-014#0#1、math-051#0#1、math-052#0#1、math-060#0#1、
# cs-085#0#1、cs-100#0#1、cs-120#1#1、math-015#0#1、cs-113#0#1、cs-121#0#1、
# math-016#0#1、math-053#0#1。清单与逐卷身份见 requirements/foundation-next20b-20261024/。
#
# 计数来源：411 = 2026-10-23 那轮收盘时的考研卷数（391 + 20），本轮 411 + 20 = 431；
# 题数同理，2,055 = 1,955 + 100，本轮 2,055 + 100 = 2,155。
# 周末卷的期望值仍由内容源实际清点得出（不写死），阈值未放宽。
# 二轮首批20卷来自6a609bda，见requirements/round2-first20-20261024/unit-list.md。
# 已提交493卷基线中考研卷431份；新增20份不同单元/100题，基础覆盖门不变。
# 2026-10-31：首步 english-129#0 增加一份公开构词知识五题；其他六步仍缺卷。
# math-001#0 仅修订 q2，不增加卷数或题数。
EXAM_H6_PAPERS = 452
EXAM_H6_QUESTIONS = 2260
R6_PAPERS = 25
R6_QUESTIONS = 125
WEEKEND_CONTENT = ROOT / "drafts" / "task-quizzes" / "_weekend_content"
QUESTIONS_PER_PAPER = 5

# --- 差异报告的输出位置（2026-10-23 新增，见文件头说明）---------------------
BUILD_ROOT = ROOT / "build"
REPORT_FILENAME = "asset-rebuild-report.json"
DEFAULT_REPORT_PARENT = "asset-rebuild"


class ReportPathError(Exception):
    """报告目录不合法。必须在任何生成与写入之前抛出。"""


def _under(child: Path, parent: Path) -> bool:
    try:
        child.relative_to(parent)
    except ValueError:
        return False
    return True


def resolve_report_dir(explicit: str | None, *, stamp: str | None = None,
                       pid: int | None = None) -> Path:
    """把 --report-dir 解析成仓库 build/ 内的绝对目录；不合法直接抛 [ReportPathError]。

    不指定时给每次运行一个独立目录（run-<时间戳>-<pid>），同秒重跑再自动加序号，
    这样 dry-run / 正式写入 / 重试三次的证据各自留得住，不会互相覆盖。
    """
    build_root = BUILD_ROOT.resolve()
    if explicit:
        raw = Path(explicit)
        candidate = (raw if raw.is_absolute() else ROOT / raw).resolve()
        if candidate == build_root:
            raise ReportPathError(
                "报告目录不能就是 build/ 本身，请指定 build/ 下的一个批次目录")
        if not _under(candidate, build_root):
            raise ReportPathError(
                "报告目录必须落在仓库 build/ 内，实际解析到：%s" % candidate)
        if candidate.exists() and not candidate.is_dir():
            raise ReportPathError("报告目录已存在但不是目录：%s" % candidate)
        return candidate

    stamp = stamp or datetime.now().strftime("%Y%m%d-%H%M%S")
    pid = os.getpid() if pid is None else pid
    base = build_root / DEFAULT_REPORT_PARENT / ("run-%s-%d" % (stamp, pid))
    candidate = base
    index = 2
    while candidate.exists():
        candidate = Path("%s-%d" % (base, index))
        index += 1
    return candidate


def write_report(report_dir: Path, payload: dict) -> Path:
    """写差异报告；目标文件已存在就拒绝（保护旧轮报告与同批上一次运行的报告）。"""
    report = report_dir / REPORT_FILENAME
    if report.exists():
        raise ReportPathError(
            "报告已存在，拒绝覆盖：%s。换个 --report-dir，或直接看那份已有报告。" % report)
    report_dir.mkdir(parents=True, exist_ok=True)
    report.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    return report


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
    """闸门自身的正反自测：正例必须放行，反例必须逐条被拒。

    两组：卷数闸门（原有）与差异报告输出位置（2026-10-23 新增）。
    """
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

    # ---- 报告输出位置的正反自测（临时目录只在 build/ 内，用完即删）----
    bad += self_test_report_paths()
    print(f"反例未被拒绝数: {bad}")
    return 1 if (ok != "" or bad) else 0


def self_test_report_paths() -> int:
    """报告目录的正反例。正例能解析并写得出；反例必须逐条被拒，且旧轮哨兵不被改动。"""
    import hashlib
    import shutil

    sandbox = BUILD_ROOT / DEFAULT_REPORT_PARENT / "self-test"
    if sandbox.exists():
        shutil.rmtree(sandbox)
    sandbox.mkdir(parents=True, exist_ok=True)
    made: list[Path] = []
    bad = 0
    try:
        # 哨兵：模拟旧轮已经存在的报告，SHA 前后必须一致。
        legacy_dir = sandbox / "legacy-round"
        legacy_dir.mkdir(parents=True)
        sentinel = legacy_dir / REPORT_FILENAME
        sentinel.write_text('{"legacy": "上一轮的报告，不能被覆盖"}\n', encoding="utf-8")
        before = hashlib.sha256(sentinel.read_bytes()).hexdigest()

        # 正例 1：指定 build/ 下的新目录能解析，且第一次写入成功。
        good = resolve_report_dir(str(sandbox / "batch-a"))
        try:
            report = write_report(good, {"task": {}, "horizon": {}})
            pos1 = report.is_file() and report.name == REPORT_FILENAME
        except ReportPathError as exc:  # pragma: no cover - 正例不该走到这里
            pos1 = False
            print("   正例异常：", exc)
        bad += 0 if pos1 else 1
        print(("OK  " if pos1 else "BAD ") + "正例：指定 build/ 内的新目录能写出报告")

        # 正例 2：不指定时每次运行一个独立目录；目录已存在时自动加序号，绝不复用旧目录。
        # 用进程号做戳，保证自测自己不留残留、也不受历史运行影响。
        stamp = "selftest-%d" % os.getpid()
        d1 = resolve_report_dir(None, stamp=stamp, pid=1)
        d1.mkdir(parents=True, exist_ok=True)
        made.append(d1)
        d2 = resolve_report_dir(None, stamp=stamp, pid=1)
        pos2 = d1 != d2 and not d2.exists()
        bad += 0 if pos2 else 1
        print(("OK  " if pos2 else "BAD ")
              + "正例：未指定时同秒重跑得到独立目录（%s -> %s）" % (d1.name, d2.name))

        negatives = [
            ("旧轮报告哨兵：目录里已有报告时拒绝覆盖",
             lambda: write_report(legacy_dir, {"task": {}, "horizon": {}})),
            ("同名重复运行：dry-run 后再用同一目录写必须被拒",
             lambda: write_report(good, {"task": {}, "horizon": {}})),
            ("相对路径指到仓库外（build/ 的上一级）",
             lambda: resolve_report_dir("../escape-at-root")),
            ("绝对仓库外路径：系统临时目录",
             lambda: resolve_report_dir(str(Path(os.environ.get("TEMP", "C:/Windows")) / "x"))),
            ("目录就是 build/ 本身",
             lambda: resolve_report_dir("build")),
            ("报告目录已存在但是个文件",
             lambda: resolve_report_dir(str(sentinel))),
        ]
        for name, action in negatives:
            try:
                action()
                rejected = False
                detail = "没有被拒绝"
            except ReportPathError as exc:
                rejected = True
                detail = str(exc)
            bad += 0 if rejected else 1
            print(("OK  " if rejected else "BAD ") + "反例「%s」：%s" % (name, detail[:78]))

        after = hashlib.sha256(sentinel.read_bytes()).hexdigest()
        same = before == after
        bad += 0 if same else 1
        print(("OK  " if same else "BAD ")
              + "旧轮哨兵 SHA 前后一致：%s（前后 %s）" % ("是" if same else "否", before[:16]))
    finally:
        for path in made:
            shutil.rmtree(path, ignore_errors=True)
        shutil.rmtree(sandbox, ignore_errors=True)
    return bad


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

    # 报告目录**先**解析：非法路径要在跑生成器之前就失败退出，
    # 不能出现「资产已经算完、报告写到一半才报错」。
    explicit = None
    argv = sys.argv
    if "--report-dir" in argv:
        index = argv.index("--report-dir")
        if index + 1 >= len(argv):
            print("FAIL: --report-dir 后面必须给目录。")
            return 2
        explicit = argv[index + 1]
        if not explicit.strip():
            print("FAIL: --report-dir 给了空目录。")
            return 2
    try:
        report_dir = resolve_report_dir(explicit)
    except ReportPathError as exc:
        print("FAIL: " + str(exc))
        return 2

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

    # 报告里补上本次运行的批次目录与运行模式，dry-run / 正式写入 / 重试的证据互不覆盖。
    try:
        report = write_report(report_dir, {
            "reportDir": str(report_dir),
            "mode": "write" if write else "dry-run",
            "confirmed": confirmed,
            "task": t_diff,
            "horizon": h_diff,
        })
    except ReportPathError as exc:
        print()
        print("FAIL: " + str(exc))
        return 2
    print()
    print("差异报告：%s" % report.relative_to(ROOT))

    if not write:
        print()
        print("dry-run 结束：正式资产**未被修改**。确认差异无误后执行")
        print("    python tools/rebuild_assets.py --write --yes --report-dir <新的报告目录>")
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
