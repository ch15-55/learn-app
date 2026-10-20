#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""B3 独立只读口径校验（不修改任何既有产物）。

输入：
  - 原始扫描（延期前/延期后两个快照）：
      _review/real-timetable-replay-2026-10-20/replay-208-lineage-before-coverage.tsv
      _review/real-timetable-replay-2026-10-20/replay-208-lineage-after-coverage.tsv
  - 已提交映射：
      requirements/evidence/2.0.9-real-timetable/coverage-mapping.tsv                 （延期前）
      requirements/evidence/2.0.12-wallclock-and-mapping/coverage-mapping-after-defer.tsv（延期后）

规则（独立复述，不 import 上游分析器）：
  扫描侧 unitId 形如 <节点>[#<小节>][#<步骤>][#<尾段>]，其中尾段是调度/内容标记（如 r2、keep）。
  映射表按"节点 + 数字小节 + 数字步骤"规范化后单独成列，轮次另列。
  本脚本用同一规范化重算，并额外检查"同一规范化单元是否跨轮次出现"。

只读：不写回扫描、不写回映射、不写回 coverage-audit.json。
输出：本目录 final-b-mapping-check.json（脱敏聚合值）。
"""
import json
import os
import sys
from collections import defaultdict

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
# 原始扫描目录在 .gitignore 之外（本机保留）。优先本 checkout，其次环境变量，最后主 checkout。
RAW_CANDIDATES = [
    os.path.join(ROOT, "_review", "real-timetable-replay-2026-10-20"),
    os.path.join(os.environ["RAW_REVIEW_DIR"], "real-timetable-replay-2026-10-20") if os.environ.get("RAW_REVIEW_DIR") else None,
    r"F:\学习app\_review\real-timetable-replay-2026-10-20",
]
RAW = next((p for p in RAW_CANDIDATES if p and os.path.isdir(p)), RAW_CANDIDATES[0])
BEFORE_SCAN = os.path.join(RAW, "replay-208-lineage-before-coverage.tsv")
AFTER_SCAN = os.path.join(RAW, "replay-208-lineage-after-coverage.tsv")
BEFORE_MAP = os.path.join(ROOT, "requirements", "evidence", "2.0.9-real-timetable", "coverage-mapping.tsv")
AFTER_MAP = os.path.join(ROOT, "requirements", "evidence", "2.0.12-wallclock-and-mapping", "coverage-mapping-after-defer.tsv")
OUT = os.path.join(os.path.dirname(__file__), "final-b-mapping-check.json")


def read_tsv(path):
    with open(path, "r", encoding="utf-8-sig", newline="") as fh:
        raw = fh.read().replace("\r\n", "\n").replace("\r", "\n")
    rows = [line.split("\t") for line in raw.split("\n") if line.strip()]
    header = [h.strip() for h in rows[0]]
    out = []
    for r in rows[1:]:
        r = [(x.strip() if isinstance(x, str) else x) for x in (r + [""] * len(header))[: len(header)]]
        out.append(dict(zip(header, r)))
    return out


def canon_unit(unit_id):
    """<节点>[#<数字小节>][#<数字步骤>]：丢掉 r2 / keep 这类轮次或内容尾段。"""
    parts = (unit_id or "").split("#")
    node = parts[0] if parts else ""
    keep = [p for p in parts[1:3] if p.isdigit()]
    return "#".join([node] + keep)


def check_snapshot(label, scan_path, map_path):
    res = {"label": label, "scanFile": os.path.relpath(scan_path, ROOT), "mapFile": os.path.relpath(map_path, ROOT)}
    if not os.path.exists(scan_path) or not os.path.exists(map_path):
        res["error"] = "missing input"
        return res
    scan = read_tsv(scan_path)
    mapping = read_tsv(map_path)
    res["scanRows"] = len(scan)
    counts = defaultdict(int)
    for r in scan:
        counts[r.get("status", "")] += 1
    res["scanStatusCounts"] = dict(sorted(counts.items()))

    missing = [r for r in scan if r.get("status") == "缺稿"]
    res["missingTaskCount"] = len(missing)

    # 扫描侧：按 (科目, 规范化单元, 轮次) 归组
    scan_groups = defaultdict(list)
    for r in missing:
        scan_groups[(r.get("subject", ""), canon_unit(r.get("unitId", "")), r.get("kind", ""))].append(r)
    res["scanDistinctUnits"] = len(scan_groups)

    counts = defaultdict(int)
    for r in mapping:
        counts[r.get("status", "")] += 1
    res["mappingRows"] = len(mapping)
    res["mappingStatusCounts"] = dict(sorted(counts.items()))
    map_groups = defaultdict(list)
    for r in mapping:
        map_groups[(r.get("subject", ""), canon_unit(r.get("unitId", "")), r.get("stepOrRound", ""))].append(r)
    res["mappingDistinctUnits"] = len(map_groups)
    res["mappingDuplicateUnits"] = sorted("%s|%s|%s" % k for k, v in map_groups.items() if len(v) > 1)
    res["mappingUnitIdNotCanonical"] = sorted(
        {r.get("unitId", "") for r in mapping if canon_unit(r.get("unitId", "")) != r.get("unitId", "")}
    )

    # 双向覆盖：扫描单元集合 与 映射单元集合 必须完全相同
    only_scan = sorted("%s|%s|%s" % k for k in scan_groups if k not in map_groups)
    only_map = sorted("%s|%s|%s" % k for k in map_groups if k not in scan_groups)
    res["unitsOnlyInScan"] = only_scan
    res["unitsOnlyInMapping"] = only_map
    res["bidirectionalZeroOmission"] = (not only_scan) and (not only_map)

    # 每个缺稿任务必须落到唯一单元
    task_units = defaultdict(set)
    for r in missing:
        task_units[r.get("taskId", "")].add(
            (r.get("subject", ""), canon_unit(r.get("unitId", "")), r.get("kind", ""))
        )
    res["missingTasksMapped"] = len(task_units)
    res["orphanTasks"] = sorted(t for t, v in task_units.items() if len(v) != 1 or "" in v)

    # affectedTasks 与扫描逐行一致
    mismatch = []
    sum_affected = 0
    for k, rows in map_groups.items():
        declared = 0
        for r in rows:
            try:
                declared += int(r.get("affectedTasks", "0") or 0)
            except ValueError:
                declared = -1
        sum_affected += declared
        actual = len(scan_groups.get(k, []))
        if declared != actual:
            mismatch.append({"unit": "%s|%s|%s" % k, "mappingAffectedTasks": declared, "scanRows": actual})
    res["affectedTasksMismatch"] = mismatch
    res["sumAffectedTasks"] = sum_affected
    res["equalityMissingEqualsSumAffected"] = (sum_affected == len(missing))
    res["equalityHolds"] = res["equalityMissingEqualsSumAffected"] and res["bidirectionalZeroOmission"]

    # 跨科目 / 跨轮次借卷
    unit_subjects = defaultdict(set)
    unit_kinds = defaultdict(set)
    for (subj, unit, kind) in scan_groups:
        unit_subjects[unit].add(subj)
        unit_kinds[unit].add(kind)
    res["unitsAcrossSubjects"] = sorted(u for u, v in unit_subjects.items() if len(v) > 1)
    res["unitsAcrossRounds"] = sorted("%s|%s" % (u, "/".join(sorted(v))) for u, v in unit_kinds.items() if len(v) > 1)
    res["crossRoundBorrowCount"] = len(res["unitsAcrossRounds"])
    # 内容口径的独立卷下界：同一 (科目, 规范化单元) 跨轮次出现时，内容仍是同一份
    res["contentIdentityUnits"] = len({(s, u) for (s, u, _k) in scan_groups})
    res["independentPaperLowerBoundByContent"] = res["contentIdentityUnits"]

    # 单元复用分布
    buckets = defaultdict(int)
    for _k, rows in scan_groups.items():
        buckets[str(len(rows))] += 1
    res["multiplicityDistribution"] = dict(sorted(buckets.items(), key=lambda kv: int(kv[0])))
    res["unitsCoveringMoreThanOneTask"] = sorted(
        [{"unit": "%s|%s|%s" % k, "affectedTasks": len(v)} for k, v in scan_groups.items() if len(v) > 1],
        key=lambda x: -x["affectedTasks"],
    )
    subs = defaultdict(int)
    for (s, _u, _k) in scan_groups:
        subs[s] += 1
    res["bySubjectUnits"] = dict(sorted(subs.items()))
    return res


def index_units(rows):
    groups = defaultdict(list)
    for r in rows:
        if r.get("status") == "缺稿":
            groups[(r.get("subject", ""), canon_unit(r.get("unitId", "")), r.get("kind", ""))].append(r)
    return {"%s|%s|%s" % k: len(v) for k, v in groups.items()}


def main():
    out = {
        "reviewer": "final-B (independent read-only review)",
        "note": "两个快照各自独立核对；不把不同快照相减当作丢任务。规范化规则独立复述，不 import 上游分析器。",
        "before": check_snapshot("lineage-before(延期前)", BEFORE_SCAN, BEFORE_MAP),
        "after": check_snapshot("lineage-after(延期后)", AFTER_SCAN, AFTER_MAP),
    }
    b, a = out["before"], out["after"]
    if "error" not in b and "error" not in a:
        bi = index_units(read_tsv(BEFORE_SCAN))
        ai = index_units(read_tsv(AFTER_SCAN))
        out["crossSnapshot"] = {
            "warning": "before/after 是两个不同快照，只能做差异说明，不能相减判丢任务。",
            "onlyInBefore": sorted(k for k in bi if k not in ai),
            "onlyInAfter": sorted(k for k in ai if k not in bi),
            "taskCountChanged": sorted(
                "%s:延期前 %d 项 → 延期后 %d 项" % (k, bi[k], ai[k]) for k in sorted(set(bi) & set(ai)) if bi[k] != ai[k]
            ),
            "beforeMissingTasks": b["missingTaskCount"],
            "afterMissingTasks": a["missingTaskCount"],
            "beforeUnits": b["mappingDistinctUnits"],
            "afterUnits": a["mappingDistinctUnits"],
        }
    with open(OUT, "w", encoding="utf-8") as fh:
        json.dump(out, fh, ensure_ascii=False, indent=2)
    brief = {
        k: {
            kk: vv for kk, vv in v.items()
            if kk not in ("unitsOnlyInScan", "unitsOnlyInMapping", "affectedTasksMismatch", "unitsCoveringMoreThanOneTask")
        }
        for k, v in out.items() if isinstance(v, dict)
    }
    brief["crossSnapshot"] = {
        "onlyInBeforeCount": len(out["crossSnapshot"]["onlyInBefore"]),
        "onlyInAfterCount": len(out["crossSnapshot"]["onlyInAfter"]),
        "taskCountChanged": out["crossSnapshot"]["taskCountChanged"],
    }
    print(json.dumps(brief, ensure_ascii=False, indent=2))
    print("written:", OUT)


if __name__ == "__main__":
    sys.exit(main())
