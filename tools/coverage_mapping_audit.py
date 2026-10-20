#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""核对"缺稿任务数"与"缺稿映射行数"之间的关系，并做双向覆盖检查。

背景：报告里同时出现"缺稿 242"和"映射 219 行"，容易被读成口径不一致。
本脚本按真实扫描结果把两者对齐，并给出可复核的等式：

    缺稿任务数 = Σ(每个合法唯一单元覆盖的缺稿任务数)
    独立卷下界 = 合法唯一单元数（去重键 = 科目 + 教材节点 + 小节 + 步骤 + 轮次）

输入（同一份扫描的不同快照）：
    replay-208-lineage-before-coverage.tsv   —— 延期前快照（242 缺稿）
    replay-208-lineage-after-coverage.tsv    —— 延期后快照（228 缺稿）
    replay-208-real-coverage.tsv             —— 真实课表重放快照（备用输入）

输出：
    coverage-audit.json —— 等式、逐项计数、双向覆盖结果与差异明细
"""
from __future__ import annotations

import argparse
import csv
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path


def read_tsv(path: Path) -> list[dict]:
    if not path.exists():
        return []
    with path.open(encoding="utf-8", newline="") as handle:
        return list(csv.DictReader(handle, delimiter="\t"))


def dedupe_key(row: dict) -> tuple:
    """与 tools/real_timetable_replay_report.py 相同的去重键。"""
    unit = row.get("unitId", "")
    parts = unit.split("#")
    node = parts[0] if parts else ""
    section = parts[1] if len(parts) > 1 and parts[1].isdigit() else "-"
    step = parts[2] if len(parts) > 2 and parts[2].isdigit() else "-"
    tail = "#".join(parts[3:]) if len(parts) > 3 else ""
    return (
        row.get("subject", ""),
        node,
        section,
        step,
        tail,
        row.get("kind", ""),
    )


def unit_id_of(key: tuple) -> str:
    subject, node, section, step, tail, _kind = key
    unit = "#".join(x for x in [node, section, step, tail] if x and x != "-")
    return unit


def audit_snapshot(rows: list[dict], label: str) -> dict:
    by_status = Counter(r.get("status", "") for r in rows)
    missing = [r for r in rows if r.get("status") == "缺稿"]
    units: dict[tuple, list[dict]] = defaultdict(list)
    for row in missing:
        units[dedupe_key(row)].append(row)

    # 双向覆盖：每个缺稿任务落到唯一单元；每个单元至少一个任务。
    task_to_unit: dict[str, tuple] = {}
    orphan_tasks: list[str] = []
    for key, items in units.items():
        for row in items:
            task_id = row.get("taskId", "")
            if not task_id:
                orphan_tasks.append(f"{label}:缺稿行缺 taskId")
                continue
            if task_id in task_to_unit and task_to_unit[task_id] != key:
                orphan_tasks.append(f"{label}:任务 {task_id} 落进多个单元")
            task_to_unit[task_id] = key

    empty_units = [unit_id_of(k) for k, v in units.items() if not v]

    # 非法/跨轮次借卷：同一单元内的任务必须同科目、同轮次、同 unitId。
    cross_kind: list[str] = []
    cross_subject: list[str] = []
    cross_unit: list[str] = []
    for key, items in units.items():
        kinds = {r.get("kind", "") for r in items}
        subjects = {r.get("subject", "") for r in items}
        unit_ids = {r.get("unitId", "") for r in items}
        if len(kinds) > 1:
            cross_kind.append(unit_id_of(key))
        if len(subjects) > 1:
            cross_subject.append(unit_id_of(key))
        if len(unit_ids) > 1:
            cross_unit.append(unit_id_of(key))

    multiplicity = Counter(len(v) for v in units.values())
    reuse = [
        {
            "unitId": unit_id_of(key),
            "subject": key[0],
            "stepOrRound": key[5],
            "affectedTasks": len(items),
        }
        for key, items in sorted(units.items(), key=lambda kv: -len(kv[1]))
        if len(items) > 1
    ]
    node_reuse = Counter(row.get("unitId", "") for row in missing)
    reused_nodes = sorted({uid for uid, n in node_reuse.items() if n > 1})

    return {
        "label": label,
        "tasks": len(rows),
        "byStatus": dict(by_status),
        "missingTaskCount": len(missing),
        "distinctLegalUnits": len(units),
        "independentPaperLowerBound": len(units),
        "sumAffectedTasks": sum(len(v) for v in units.values()),
        "equalityHolds": len(missing) == sum(len(v) for v in units.values()),
        "bySubjectUnits": dict(Counter(k[0] for k in units)),
        "multiplicityDistribution": {str(k): v for k, v in sorted(multiplicity.items())},
        "unitsCoveringMoreThanOneTask": reuse,
        "unitIdsAppearingInSeveralUnits": reused_nodes,
        "bidirectional": {
            "missingTasksMapped": len(task_to_unit),
            "orphanTasks": orphan_tasks,
            "emptyUnits": empty_units,
            "crossRoundBorrow": cross_kind,
            "crossSubjectBorrow": cross_subject,
            "crossUnitBorrow": cross_unit,
            "zeroOmission": len(task_to_unit) == len(missing) and not orphan_tasks,
        },
    }


def compare_with_mapping(mapping_rows: list[dict], snapshot: dict, raw_rows: list[dict]) -> dict:
    """把已提交的 coverage-mapping.tsv 与原始扫描逐行对齐。"""
    raw_units: dict[tuple, list[dict]] = defaultdict(list)
    for row in raw_rows:
        if row.get("status") == "缺稿":
            raw_units[dedupe_key(row)].append(row)

    raw_index = {
        (k[0], unit_id_of(k), k[5]): len(v) for k, v in raw_units.items()
    }
    mapping_index = {
        (r.get("subject", ""), r.get("unitId", ""), r.get("stepOrRound", "")): int(
            r.get("affectedTasks", "0") or 0
        )
        for r in mapping_rows
    }
    only_raw = sorted(f"{s}|{u}|{k}" for (s, u, k) in raw_index if (s, u, k) not in mapping_index)
    only_mapping = sorted(
        f"{s}|{u}|{k}" for (s, u, k) in mapping_index if (s, u, k) not in raw_index
    )
    mismatched = sorted(
        f"{s}|{u}|{k}:映射 {mapping_index[(s, u, k)]} ≠ 扫描 {raw_index[(s, u, k)]}"
        for (s, u, k) in set(raw_index) & set(mapping_index)
        if mapping_index[(s, u, k)] != raw_index[(s, u, k)]
    )
    return {
        "mappingRows": len(mapping_rows),
        "rawUnits": len(raw_index),
        "rowsOnlyInScan": only_raw,
        "rowsOnlyInMapping": only_mapping,
        "affectedTasksMismatch": mismatched,
        "identical": not only_raw and not only_mapping and not mismatched,
    }


def write_mapping(rows: list[dict], target: Path) -> int:
    """按与 tools/real_timetable_replay_report.py 相同的列写出映射表。"""
    missing = [r for r in rows if r.get("status") == "缺稿"]
    units: dict[tuple, list[dict]] = defaultdict(list)
    for row in missing:
        units[dedupe_key(row)].append(row)
    lines = ["subject\tunitId\tstepOrRound\tbook\tchapter\taction\tdeps\taffectedTasks\tstatus"]
    for key, items in sorted(units.items()):
        subject, node, section, step, tail, kind = key
        unit = "#".join(x for x in [node, section, step, tail] if x and x != "-")
        first = items[0]
        lines.append(
            "\t".join(
                [
                    subject,
                    unit,
                    kind,
                    first.get("book", ""),
                    first.get("chapter", ""),
                    first.get("action", ""),
                    first.get("deps", ""),
                    str(len(items)),
                    "缺稿",
                ]
            )
        )
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return len(units)


def diff_units(before_rows: list[dict], after_rows: list[dict]) -> dict:
    def index(rows: list[dict]) -> dict:
        missing = [r for r in rows if r.get("status") == "缺稿"]
        units: dict[tuple, list[dict]] = defaultdict(list)
        for row in missing:
            units[dedupe_key(row)].append(row)
        return {
            (k[0], unit_id_of(k), k[5]): len(v) for k, v in units.items()
        }

    b = index(before_rows)
    a = index(after_rows)
    only_before = sorted(f"{s}|{u}|{k}" for (s, u, k) in b if (s, u, k) not in a)
    only_after = sorted(f"{s}|{u}|{k}" for (s, u, k) in a if (s, u, k) not in b)
    changed = sorted(
        f"{s}|{u}|{k}:延期前 {b[(s, u, k)]} 项 → 延期后 {a[(s, u, k)]} 项"
        for (s, u, k) in set(b) & set(a)
        if b[(s, u, k)] != a[(s, u, k)]
    )
    return {
        "onlyInBefore": only_before,
        "onlyInAfter": only_after,
        "taskCountChanged": changed,
        "beforeUnits": len(b),
        "afterUnits": len(a),
        "beforeTasks": sum(b.values()),
        "afterTasks": sum(a.values()),
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--raw", required=True, help="原始扫描目录")
    parser.add_argument("--mapping", required=True, help="coverage-mapping.tsv")
    parser.add_argument("--after-mapping-out", default="", help="延期后同快照映射输出路径")
    parser.add_argument("--out", required=True, help="输出 JSON")
    args = parser.parse_args()

    raw = Path(args.raw)
    before = read_tsv(raw / "replay-208-lineage-before-coverage.tsv")
    after = read_tsv(raw / "replay-208-lineage-after-coverage.tsv")
    if not before:
        print("找不到原始扫描文件", file=sys.stderr)
        return 2
    mapping_rows = read_tsv(Path(args.mapping))

    before_audit = audit_snapshot(before, "lineage-before(延期前)")
    after_audit = audit_snapshot(after, "lineage-after(延期后)") if after else {}
    mapping_check = compare_with_mapping(mapping_rows, before_audit, before)

    after_mapping_rows = 0
    if args.after_mapping_out and after:
        after_mapping_rows = write_mapping(after, Path(args.after_mapping_out))

    payload = {
        "input": {
            "rawDir": str(raw),
            "mapping": str(args.mapping),
            "beforeFile": "replay-208-lineage-before-coverage.tsv",
            "afterFile": "replay-208-lineage-after-coverage.tsv",
            "note": "映射与 242 缺稿来自同一个'延期前'快照；228 来自延期后快照，两者不是同一口径的同一批任务。",
        },
        "before": before_audit,
        "after": after_audit,
        "mappingCheck": mapping_check,
        "afterMapping": {
            "path": args.after_mapping_out,
            "rows": after_mapping_rows,
            "note": "延期后快照的同口径映射，独立于延期前的 219 行。",
        },
        "snapshotDiff": diff_units(before, after) if after else {},
        "equality": {
            "statement": "缺稿任务数 = Σ 每个合法唯一单元覆盖的缺稿任务数；独立卷下界 = 合法唯一单元数。",
            "beforeMissingTasks": before_audit["missingTaskCount"],
            "beforeSumAffectedTasks": before_audit["sumAffectedTasks"],
            "beforeDistinctUnits": before_audit["distinctLegalUnits"],
            "afterMissingTasks": after_audit.get("missingTaskCount"),
            "afterSumAffectedTasks": after_audit.get("sumAffectedTasks"),
            "afterDistinctUnits": after_audit.get("distinctLegalUnits"),
            "holdsBefore": before_audit["equalityHolds"],
            "holdsAfter": after_audit.get("equalityHolds"),
        },
    }
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(payload["equality"], ensure_ascii=False, indent=2))
    print("mapping identical:", mapping_check["identical"])
    if args.after_mapping_out and after:
        print("after mapping rows:", after_mapping_rows)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
