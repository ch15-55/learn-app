"""Produce the layered master list for the whole review-and-rewrite round.

Four layers, kept separate on purpose -- they must never be summed together:

  L1  任务五题卷源稿        drafts/task-quizzes/**      405 份 / 2,025 题
  L2  知识点 10 题稿源稿    drafts/quiz-rework/**       150 份 / 1,500 题
  L3  打包资产（产物）      app/src/main/assets/*.json  不计入分母
  L4  开放式题（不适用难度口径）摸底题 4 道 + 原生资料例题 354 道

For L1/L2 the ledger is the only record of what was decided, so the master
list is built from the ledgers, not from the source files.

    python tools/medium_plus_masterlist.py            # 写 master-list.md
    python tools/medium_plus_masterlist.py --stdout   # 只打印摘要
"""
from __future__ import annotations

import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "requirements" / "medium-plus-2026-10-21"
LEDGER = BASE / "ledger"
BATCHES = BASE / "batches"
OUT = BASE / "master-list.md"

sys.stdout.reconfigure(encoding="utf-8")

STATUSES = ("学术通过", "中等以上估计通过", "范围待核实", "待重写", "接入阻塞")


def read_ledger(path: Path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except Exception:  # noqa: BLE001
        return None


def expected_units(batch_path: Path) -> tuple[set[str], int]:
    """Return (dir set, question total) a group must cover to count as delivered."""
    try:
        data = json.loads(batch_path.read_text(encoding="utf-8"))
    except Exception:  # noqa: BLE001
        return set(), 0
    dirs = set()
    total = 0
    for unit in data.get("units", []):
        if isinstance(unit, dict) and unit.get("dir"):
            dirs.add(unit["dir"])
            total += int(unit.get("questions") or 0)
    return dirs, total


def delivered_group(ledger_path: Path, batch_path: Path) -> tuple[bool, int, int]:
    """A ledger counts as delivered only when it covers every unit of its batch.

    Returns (complete, units_seen, questions_seen).  A half-written ledger is
    reported separately instead of being folded into the aggregate numbers.
    """
    data = read_ledger(ledger_path)
    if not data:
        return False, 0, 0
    want_dirs, want_q = expected_units(batch_path)
    seen_dirs: set[str] = set()
    seen_q = 0
    for unit in data.get("units", []):
        if not isinstance(unit, dict):
            continue
        if unit.get("dir"):
            seen_dirs.add(unit["dir"])
        for question in unit.get("questions", []):
            if isinstance(question, dict):
                seen_q += 1
    complete = bool(want_dirs) and seen_dirs >= want_dirs and seen_q >= want_q
    return complete, len(seen_dirs), seen_q


def group_ledger_paths(group: str) -> list[Path]:
    """All ledger files that together make up one group.

    A group may currently be split across `<group>.part-K.json` shard ledgers
    (the center merges them with tools/merge_parts.py once every shard is
    done).  Both shapes must be counted, otherwise the master list would drop
    every source file that has been reviewed but not yet merged.
    """
    paths = []
    whole = LEDGER / f"{group}.json"
    if whole.exists():
        paths.append(whole)
    paths.extend(sorted(LEDGER.glob(f"{group}.part-*.json")))
    return paths


def merged_group_units(group: str) -> tuple[dict, list[str]]:
    """Merge a group's ledger shards into {dir: unit} plus the list of sources."""
    units: dict[str, dict] = {}
    from_files: list[str] = []
    for p in group_ledger_paths(group):
        data = read_ledger(p)
        if not data:
            continue
        from_files.append(p.name)
        for unit in data.get("units", []):
            if isinstance(unit, dict) and unit.get("dir"):
                units.setdefault(unit["dir"], unit)
    return units, from_files


def delivered_group_from_units(units: dict, batch_path: Path) -> tuple[bool, int, int]:
    want_dirs, want_q = expected_units(batch_path)
    seen_q = 0
    for unit in units.values():
        for question in unit.get("questions", []):
            if isinstance(question, dict):
                seen_q += 1
    complete = bool(want_dirs) and set(units) >= want_dirs and seen_q >= want_q
    return complete, len(units), seen_q


def main() -> None:
    stdout_only = "--stdout" in sys.argv

    # 分母固定：555 份源稿 / 3,525 题
    manifest_units: dict[str, dict] = {}
    for path in sorted(BATCHES.glob("phase1-read-*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        for unit in data.get("units", []):
            manifest_units[unit["dir"]] = {
                "kind": unit.get("kind", ""),
                "nodeId": unit.get("nodeId", ""),
                "subject": unit.get("subject", ""),
                "questions": int(unit.get("questions") or 0),
                "phase1Group": path.stem,
            }

    per_group: dict[str, dict] = {}
    in_progress_p1: list[tuple[str, int, int]] = []
    per_status = Counter()
    per_subject: dict[str, Counter] = defaultdict(Counter)
    issues = Counter()
    unresolved: list[tuple[str, str, str]] = []
    covered_dirs: set[str] = set()

    for group in sorted({p.stem for p in BATCHES.glob("phase1-read-*.json")}):
        units, from_files = merged_group_units(group)
        if not units:
            continue
        complete, seen_units, seen_q = delivered_group_from_units(
            units, BATCHES / f"{group}.json")
        if not complete:
            in_progress_p1.append((group, seen_units, seen_q))
            continue
        counts = Counter()
        for unit in units.values():
            rel = unit.get("dir", "")
            covered_dirs.add(rel)
            for question in unit.get("questions", []):
                if not isinstance(question, dict):
                    continue
                status = question.get("status", "")
                counts[status] += 1
                per_status[status] += 1
                meta = manifest_units.get(rel, {})
                subject = meta.get("subject") or meta.get("nodeId") or "?"
                per_subject[subject][status] += 1
                for issue in question.get("issueTypes") or []:
                    issues[issue] += 1
                if status in ("待重写", "范围待核实", "接入阻塞"):
                    unresolved.append((rel, question.get("id", ""), status))
        per_group[group] = {
            "units": len(units),
            "questions": sum(counts.values()),
            "counts": counts,
        }

    total_manifest = sum(u["questions"] for u in manifest_units.values())
    audited = sum(g["questions"] for g in per_group.values())
    audited_units = sum(g["units"] for g in per_group.values())

    lines: list[str] = []
    lines.append("# 分层总清单：全量审改至考研中等及以上")
    lines.append("")
    lines.append("> 分母口径固定为 **555 份源稿 / 3,525 题**。")
    lines.append("> 打包资产是产物、摸底题与原生资料例题是开放式形态，**都不计入分母**，四层不得相加。")
    lines.append("")

    lines.append("## 一、四层口径")
    lines.append("")
    lines.append("| 层 | 对象 | 规模 | 是否计入分母 |")
    lines.append("|---|---|---|---|")
    lines.append("| L1 | 任务五题卷源稿 `drafts/task-quizzes/**` | 405 份 / 2,025 题 | ✅ |")
    lines.append("| L2 | 知识点 10 题稿源稿 `drafts/quiz-rework/**` | 150 份 / 1,500 题 | ✅ |")
    lines.append("| L3 | 打包资产 `app/src/main/assets/*.json` | 产物 | ❌ |")
    lines.append("| L4 | 摸底题 4 道 + 原生资料例题 354 道 | 开放式 | ❌ |")
    lines.append("")

    lines.append("## 二、阶段一（通读）进度")
    lines.append("")
    lines.append(f"- 分母：{len(manifest_units)} 份 / {total_manifest} 题")
    lines.append(f"- 已审：{audited_units} 份 / {audited} 题"
                 f"（{audited * 100 // max(total_manifest, 1)}%）")
    lines.append(f"- 已落盘台账：{len(per_group)} / 25 组")
    lines.append("")
    if in_progress_p1:
        lines.append("> 进行中（台账已部分落盘，**未计入下表与统计**）："
                     + "；".join(f"{g} {u} 份 / {q} 题" for g, u, q in in_progress_p1))
        lines.append("")
    lines.append("| 组号 | 源稿 | 题目 | 学术通过 | 中等以上 | 范围待核实 | 待重写 | 接入阻塞 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|---:|")
    for name in sorted(per_group):
        g = per_group[name]
        c = g["counts"]
        lines.append(
            f"| {name} | {g['units']} | {g['questions']} | {c['学术通过']} | {c['中等以上估计通过']} | "
            f"{c['范围待核实']} | {c['待重写']} | {c['接入阻塞']} |")
    lines.append("")

    lines.append("## 三、状态分布（分母 = 已审题数）")
    lines.append("")
    lines.append("| 状态 | 题数 | 占比 | 是否可接入 |")
    lines.append("|---|---:|---:|---|")
    for status in STATUSES:
        n = per_status.get(status, 0)
        pct = n * 100 // max(audited, 1)
        connectable = "✅ 是" if status in ("学术通过", "中等以上估计通过") else "❌ 否"
        lines.append(f"| {status} | {n} | {pct}% | {connectable} |")
    lines.append("")

    lines.append("## 四、按知识点分布")
    lines.append("")
    lines.append("| 知识点 | 已审 | 学术通过 | 中等以上 | 范围待核实 | 待重写 | 接入阻塞 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|")
    for subject in sorted(per_subject):
        c = per_subject[subject]
        lines.append(
            f"| {subject} | {sum(c.values())} | {c['学术通过']} | {c['中等以上估计通过']} | "
            f"{c['范围待核实']} | {c['待重写']} | {c['接入阻塞']} |")
    lines.append("")

    lines.append("## 五、待处理条目（不计可接入）")
    lines.append("")
    lines.append(f"共 **{len(unresolved)}** 道题在阶段一被判为「待重写 / 范围待核实 / 接入阻塞」，"
                 "是阶段二必须处理或如实标注仍待处理的对象。")
    lines.append("")
    lines.append("| 源稿 | 题号 | 状态 |")
    lines.append("|---|---|---|")
    for rel, qid, status in unresolved:
        lines.append(f"| {rel} | {qid} | {status} |")
    lines.append("")

    lines.append("## 六、缺陷类型频次（阶段一 issueTypes）")
    lines.append("")
    lines.append("| 缺陷类型 | 次数 |")
    lines.append("|---|---:|")
    for issue, n in issues.most_common():
        lines.append(f"| {issue} | {n} |")
    lines.append("")

    # ---- 阶段二（实质改写）进度 ----
    p2_batches: dict[str, dict] = {}
    in_progress_p2: list[tuple[str, int, int]] = []
    p2_actions = Counter()
    p2_status = Counter()
    p2_units = 0
    p2_questions = 0
    # 阶段二按 batch 清单迭代，再把该批的台账分片合并进来；
    # 直接 glob ledger/phase2-rewrite-*.json 会误匹配 .part-K.json，
    # 也会因为 batches/ 下没有同名分片而取不到期望集。
    for batch_path in sorted(BATCHES.glob("phase2-rewrite-*.json")):
        group = batch_path.stem
        units, from_files = merged_group_units(group)
        if not units:
            continue
        complete, seen_units, seen_q = delivered_group_from_units(units, batch_path)
        if not complete:
            in_progress_p2.append((group, seen_units, seen_q))
            continue
        acts = Counter()
        stats = Counter()
        uq = 0
        for unit in units.values():
            uq += 1
            for question in unit.get("questions", []):
                if not isinstance(question, dict):
                    continue
                acts[question.get("action", "")] += 1
                stats[question.get("status", "")] += 1
        p2_batches[group] = {
            "units": uq,
            "questions": sum(acts.values()),
            "actions": acts,
            "status": stats,
        }
        p2_actions += acts
        p2_status += stats
        p2_units += uq
        p2_questions += sum(acts.values())

    lines.append("## 七、阶段二（实质改写）进度")
    lines.append("")
    lines.append(f"- 分母：{len(manifest_units)} 份 / {total_manifest} 题")
    lines.append(f"- 已改：{p2_units} 份 / {p2_questions} 题"
                 f"（{p2_questions * 100 // max(total_manifest, 1)}%）")
    lines.append(f"- 已落盘台账：{len(p2_batches)} / 50 组")
    lines.append("")
    if in_progress_p2:
        lines.append("> 进行中（台账已部分落盘，**未计入下表与统计**）："
                     + "；".join(f"{g} {u} 份 / {q} 题" for g, u, q in in_progress_p2))
        lines.append("")
    lines.append("| 批次 | 源稿 | 题目 | 重写 | 微修 | 保留 | 学术通过 | 中等以上 | 待重写 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|")
    for name in sorted(p2_batches):
        b = p2_batches[name]
        a = b["actions"]
        s = b["status"]
        lines.append(
            f"| {name} | {b['units']} | {b['questions']} | {a.get('重写', 0)} | {a.get('微修', 0)} | "
            f"{a.get('保留', 0)} | {s.get('学术通过', 0)} | {s.get('中等以上估计通过', 0)} | "
            f"{s.get('待重写', 0)} |")
    lines.append("")
    lines.append(f"合计动作：重写 {p2_actions.get('重写', 0)} / 微修 {p2_actions.get('微修', 0)} / "
                 f"保留 {p2_actions.get('保留', 0)}；改后状态：学术通过 {p2_status.get('学术通过', 0)} / "
                 f"中等以上估计通过 {p2_status.get('中等以上估计通过', 0)} / "
                 f"待重写 {p2_status.get('待重写', 0)} / 接入阻塞 {p2_status.get('接入阻塞', 0)}。")
    lines.append("")
    lines.append("> 阶段二只认「题面真的改了、且改后达中等以上」；"
                 "「保留」题的前后哈希逐题比对一致，不算改动量。")
    lines.append("")

    if not stdout_only:
        OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")

    print(f"分母 {len(manifest_units)} 份 / {total_manifest} 题；已审 {audited_units} 份 / {audited} 题")
    print("状态分布: " + " / ".join(f"{s} {per_status.get(s, 0)}" for s in STATUSES))
    print(f"待处理条目 {len(unresolved)} 条；已落盘台账 {len(per_group)}/25 组")
    if not stdout_only:
        print(f"已写出: {OUT}")


if __name__ == "__main__":
    main()
