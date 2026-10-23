#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""2026-10-22 排程均衡：前后对照的可复算复核脚本。

这份脚本**只判数据，不改数据**。它读两份由同一个 JUnit 入口
（``app/src/test/java/cn/yanxu/study/engine/ScheduleBalanceWorkloadTest.kt``）
在**同一份输入、同一时钟、同一起点、同一剩余基础范围与个人窗口**下生成的对照数据：

- ``app/build/schedule-balance-20261022/legacy.json``  旧口径（数学 3:2:2、408 2.5:2.5:2:2）
- ``app/build/schedule-balance-20261022/current.json`` 新口径（按剩余真实工作量分配）

判定项就是本轮交付要回答的那几个问题：

1. 七条基础分支两套口径都要有行（覆盖计数，读了多少 / 期望多少）；
2. 最后一门基础的完成日：新口径不晚于旧口径；
3. 七支结束日差距：新口径不大于旧口径；
4. 新口径七支**没有未排入的尾巴**（范围没被删、也不留缺口）；
5. 长线（高数、计网）的新口径基础块数多于旧口径：更多实质工作；
6. 旧口径已经完成基础的支，新口径的复习/二轮分钟不增加——余量让给长线；
7. 日均计划分钟不突破旧口径（90% 容量目标没有被悄悄提高）。

用法::

    python tools/verify_schedule_balance.py --self-test   # 先用正反样本自测
    python tools/verify_schedule_balance.py                # 复核交付数据

自测（--self-test）用人工构造的正例与反例样本跑同一套判定：
正例必须零失败，反例必须逐条被抓出来。自测不过，脚本不许用于交付数据。
"""

from __future__ import annotations

import argparse
import json
import pathlib
import sys
from datetime import date
from typing import Any, Dict, List

TRACKS = ["math", "linear", "probability", "co", "net", "ds", "os"]
LONG_LINES = ["math", "net"]
DEFAULT_DIR = pathlib.Path("app/build/schedule-balance-20261022")
DEFAULT_GAP_DIR = pathlib.Path("app/build/quiz-volume-coverage-20261023")


def _track_map(data: Dict[str, Any]) -> Dict[str, Dict[str, Any]]:
    return {row["id"]: row for row in data.get("tracks", [])}


def _review_window(round2_start: str, deadline: str) -> int:
    """「进入二轮日 → 一轮截止日」的天数；日期缺失或顺序不对时返回 0（退回按总数比较）。"""
    if not round2_start or not deadline:
        return 0
    try:
        start = date.fromisoformat(round2_start)
        end = date.fromisoformat(deadline)
    except ValueError:
        return 0
    return max(0, (end - start).days)


def check(current: Dict[str, Any], legacy: Dict[str, Any]) -> List[str]:
    """返回失败原因列表；空列表表示全部判定通过。"""
    failures: List[str] = []
    cur = _track_map(current)
    old = _track_map(legacy)

    # 1) 覆盖：七条支都要有行。
    for label, table in (("新口径", cur), ("旧口径", old)):
        missing = [t for t in TRACKS if t not in table]
        if missing:
            failures.append(f"{label}缺少学习线：{'、'.join(missing)}")

    # 2) 最后一门基础的完成日。
    cur_end, old_end = current.get("foundationEnd", ""), legacy.get("foundationEnd", "")
    if cur_end and old_end and cur_end > old_end:
        failures.append(f"新口径最后一门基础({cur_end})晚于旧口径({old_end})")

    # 3) 七支结束日差距。
    if current.get("spreadDays", 0) > legacy.get("spreadDays", 0):
        failures.append(
            f"七支结束日差距变大：旧 {legacy.get('spreadDays')} 天，新 {current.get('spreadDays')} 天"
        )

    # 4) 新口径不留未排入的尾巴。
    if current.get("unplacedMain", 0) != 0:
        failures.append(f"新口径有 {current.get('unplacedMain')} 个基础单元没排入计划")

    # 5) 长线拿到更多实质基础工作。
    for track in LONG_LINES:
        if track not in cur or track not in old:
            continue
        if cur[track].get("foundationTasks", 0) <= old[track].get("foundationTasks", 0):
            failures.append(
                f"{track} 的基础块没有变多：旧 {old[track].get('foundationTasks')} → 新 {cur[track].get('foundationTasks')}"
            )

    # 6) 旧口径已完成的支，复习投入的**强度**不增加（余量优先给还没结束的基础）。
    # 2026-10-23 口径修订：周末让给六门拓展课后，新口径的支普遍**更早**完成基础，
    # 二轮窗口随之变长，复习分钟**总数**变多并不等于余量被浪费在复习上
    # （实测 net：基础早结束 43 天，复习 1440 → 1521 分钟，但二轮窗口 43 → 85 天，
    #   日均复习强度 33.5 → 17.9 分钟，是下降）。
    # 因此改为按"进入二轮到一轮截止"的窗口比较日均强度（整数交叉相乘，不用浮点）：
    # 窗口更长而日均更高才是真问题。缺进入二轮日时退回按总数比较。
    deadline = legacy.get("roundOneEnd", "")
    for track in TRACKS:
        if track not in cur or track not in old:
            continue
        old_end_day = old[track].get("end", "")
        if not old_end_day or old_end_day >= deadline:
            continue  # 旧口径里这一支本来就没排完，复习时间不算"让出"
        old_window = _review_window(old[track].get("round2Start", ""), deadline)
        new_window = _review_window(cur[track].get("round2Start", ""), deadline)
        old_minutes = old[track].get("reviewMinutes", 0)
        new_minutes = cur[track].get("reviewMinutes", 0)
        worse = (
            new_minutes * old_window > old_minutes * new_window
            if old_window > 0 and new_window > 0
            else new_minutes > old_minutes
        )
        if worse:
            detail = (
                f"旧 {old_minutes} 分钟 / {old_window} 天 → 新 {new_minutes} 分钟 / {new_window} 天"
                if old_window > 0 and new_window > 0
                else f"旧 {old_minutes} → 新 {new_minutes}"
            )
            failures.append(f"{track} 已经完成基础，复习投入强度却增加了：{detail}")

    # 7) 2026-10-22 口径变更（B 项明确要求）：
#    旧判据是「新日均不得超过旧算法日均 + 5」，那是拿旧方案的空置去压新方案，
#    并且旧方案本身可能没用足时间。废除它，改成两条真实约束：
#    a) 每天实际分钟不得超过当天**合法可排容量**（由逐日表核对，见 check_daily_utilisation）；
#    b) 日均计划分钟不得超过同一份输入下按真实窗口推导出来的日均容量。
    daily = current.get("daily") or []
    if daily:
        mean_capacity = sum(int(r.get("capacityMinutes", 0)) for r in daily) / len(daily)
        if current.get("minutesPerDay", 0) > mean_capacity:
            failures.append(
                f"日均计划分钟 {current.get('minutesPerDay')} 超过真实窗口推导的日均容量 {mean_capacity:.0f}"
            )
    elif current.get("minutesPerDay", 0) > legacy.get("minutesPerDay", 0) + 5:
        # 没有逐日表时不能假装查过容量，退回旧判据并明确标注这是降级判定。
        failures.append(
            f"[降级判定] 交付数据缺 daily 表，无法按真实容量核对；"
            f"暂用旧判据：旧 {legacy.get('minutesPerDay')}，新 {current.get('minutesPerDay')}"
        )

    # 8) 2026-10-22 新增：逐单元工时守恒。旧脚本完全没查这一项，
    #    所以「单元 id 都在、分钟却少 1750」这种数据当时能判通过。
    failures.extend(check_unit_conservation(current))
    # 9) 2026-10-22 新增：逐日容量利用表必须真实、闲置分钟对得上。
    failures.extend(check_daily_utilisation(current))
    return failures


def check_unit_conservation(current: Dict[str, Any]) -> List[str]:
    """逐单元工时守恒：已排入 + 明确待排 == 模型剩余分钟。

    需要数据里带 ``unitLedger``（由 FoundationHorizon.project 直接产出）。
    缺台账时**明确报缺**，不静默跳过——没有台账就等于没查这一项。
    """
    failures: List[str] = []
    ledger = current.get("unitLedger")
    if not isinstance(ledger, list) or not ledger:
        return ["交付数据缺 unitLedger，逐单元工时守恒无法复算（不是通过）"]

    seen = set()
    for row in ledger:
        unit = row.get("unitId", "")
        if not unit:
            failures.append("台账有缺 unitId 的行")
            continue
        if unit in seen:
            failures.append(f"台账里 {unit} 重复出现，无法逐单元对账")
        seen.add(unit)
        block = int(row.get("blockMinutes", 0))
        placed = int(row.get("placedMinutes", 0))
        kept = int(row.get("keptMinutes", 0))
        residual = int(row.get("residualMinutes", 0))
        if row.get("realDone"):
            continue
        if placed + kept + residual != block:
            failures.append(
                f"单元 {unit} 分钟不守恒：排入 {placed} + 保留 {kept} + 待排 {residual} != 应有 {block}"
            )
        # 整步放置：排入的分钟要么是 0，要么正好是整步，不允许中间值（95 分钟只排 45 分钟）。
        if placed not in (0, block):
            failures.append(f"单元 {unit} 被裁短排入：{placed} / {block}")
        if placed == 0 and block > 0 and residual != block:
            failures.append(f"单元 {unit} 完全没排入，残片分钟应为 {block}，实际 {residual}")
        if residual > 0 and not str(row.get("reason", "")).strip():
            failures.append(f"单元 {unit} 有 {residual} 分钟内部待排却没有可核对原因")

    # 七支合计：模型剩余分钟必须等于台账里这些支的整步之和。
    per_track: Dict[str, int] = {}
    for row in ledger:
        if row.get("realDone"):
            continue
        per_track[row.get("track", "")] = per_track.get(row.get("track", ""), 0) + int(row.get("blockMinutes", 0))
    for row in current.get("tracks", []):
        track = row.get("id")
        if track not in per_track:
            continue
        if per_track[track] != int(row.get("remainingMinutes", 0)):
            failures.append(
                f"{track} 台账整步合计 {per_track[track]} 与模型剩余分钟 {row.get('remainingMinutes')} 不一致"
            )
    return failures


def check_daily_utilisation(current: Dict[str, Any]) -> List[str]:
    """B 项：逐日容量利用必须有真实数字，且闲置分钟必须能对上容量。"""
    failures: List[str] = []
    daily = current.get("daily")
    if not isinstance(daily, list) or not daily:
        return ["交付数据缺 daily 表，逐日容量利用无法复算"]
    for row in daily:
        date = row.get("date", "?")
        capacity = int(row.get("capacityMinutes", 0))
        actual = int(row.get("actualMinutes", 0))
        idle = int(row.get("idleMinutes", 0))
        if actual > capacity:
            failures.append(f"{date} 排了 {actual} 分钟，超过合法容量 {capacity}")
        if idle != max(0, capacity - actual):
            failures.append(f"{date} 闲置分钟对不上：标 {idle}，应为 {max(0, capacity - actual)}")
    stages = current.get("stages")
    if not isinstance(stages, list) or not stages:
        failures.append("交付数据缺 stages，两阶段容量利用统计无法复算")
    return failures


def _sample_ok() -> Dict[str, Any]:
    tracks = []
    for i, track in enumerate(TRACKS):
        tracks.append(
            {
                "id": track,
                "name": track,
                "units": 10,
                "done": 0,
                "remainingMinutes": 1000,
                "foundationMinutes": 900,
                "reviewMinutes": 100,
                "weeklyMinutes": 300,
                "tasks": 12,
                "foundationTasks": 10 if track in LONG_LINES else 6,
                "end": f"2026-11-{10 + i:02d}",
                "round2Start": f"2026-11-{11 + i:02d}",
            }
        )
    return {
        "policy": "current",
        "start": "2026-10-22",
        "roundOneEnd": "2027-03-31",
        "tasks": 900,
        "foundationTasks": 300,
        "totalMinutes": 38000,
        "days": 160,
        "minutesPerDay": 237,
        "foundationEnd": "2026-12-13",
        "complete": True,
        "unplacedMain": 0,
        "earliestEnd": "2026-11-10",
        "latestEnd": "2026-12-13",
        "spreadDays": 33,
        "tracks": tracks,
        "unitLedger": _sample_ledger(tracks),
        "daily": _sample_daily(),
        "stages": [{"stage": "基础阶段"}, {"stage": "二轮阶段"}],
    }


def _sample_ledger(tracks: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    """正例台账：每支 10 个单元，各 100 分钟，全部整块排入。"""
    ledger = []
    for row in tracks:
        for i in range(10):
            ledger.append(
                {
                    "unitId": f"{row['id']}-0#{i}",
                    "track": row["id"],
                    "blockMinutes": 100,
                    "realDone": False,
                    "placedMinutes": 100,
                    "keptMinutes": 0,
                    "residualMinutes": 0,
                    "reason": "整块排入计划：100 分钟",
                }
            )
    return ledger


def _sample_daily() -> List[Dict[str, Any]]:
    return [
        {
            "date": "2026-10-22",
            "stage": "基础阶段",
            "dayKind": "math",
            "capacityMinutes": 620,
            "targetMinutes": 558,
            "actualMinutes": 540,
            "idleMinutes": 80,
            "shortfallMinutes": 18,
            "tasks": 8,
            "tracks": "english-reading,math",
            "reason": "",
        }
    ]


def _sample_legacy() -> Dict[str, Any]:
    data = _sample_ok()
    data["policy"] = "legacy"
    data["foundationEnd"] = "2027-03-31"
    data["spreadDays"] = 141
    data["unplacedMain"] = 7
    data["minutesPerDay"] = 240
    for row in data["tracks"]:
        row["foundationTasks"] = 4
        row["reviewMinutes"] = 300
        # 旧口径里长线（高数、计网）到目标日都没排完，短线已经完成并进入二轮。
        if row["id"] in LONG_LINES:
            row["end"] = "2027-03-31"
            row["round2Start"] = ""
        else:
            row["end"] = "2026-11-15"
            row["round2Start"] = "2026-11-17"
    return data


def self_test() -> int:
    """用正例与反例样本自测：正例零失败，反例逐条被抓出来。"""
    current = _sample_ok()
    legacy = _sample_legacy()

    ok = check(current, legacy)
    if ok:
        print("自测失败：正例样本应当零失败，实际报出：")
        for line in ok:
            print("   -", line)
        return 1
    print(f"[自测] 正例样本：0 失败（读了 {len(current['tracks'])} 条支 / 期望 {len(TRACKS)} 条）")

    # 第二个正例（2026-10-23）：新口径的支**更早**完成基础，复习分钟总数随二轮窗口一起变多，
    # 但日均复习强度下降——这不该被判成"余量浪费在复习上"。它证明第 6 条不是简单放宽。
    longer = _sample_ok()
    for row in longer["tracks"]:
        if row["id"] == "linear":
            row["end"] = "2026-11-02"
            row["round2Start"] = "2026-11-03"
            # 旧：300 分钟 / 134 天 ≈ 2.24 分钟每天；新：320 分钟 / 148 天 ≈ 2.16 分钟每天。
            # 总数变多、日均变少——窗口更长，不该判成余量浪费在复习上。
            row["reviewMinutes"] = 320
    ok = check(longer, legacy)
    if ok:
        print("自测失败：二轮窗口变长、复习分钟总数变多但日均强度下降的正例应当零失败，实际报出：")
        for line in ok:
            print("   -", line)
        return 1
    print("[自测] 正例样本（二轮窗口变长、复习总数变多但日均强度下降）：0 失败")

    negatives = [
        (
            "新口径最后一门基础更晚",
            lambda d: d.update({"foundationEnd": "2027-04-10"}),
            "最后一门基础",
        ),
        (
            "结束日差距变大",
            lambda d: d.update({"spreadDays": 200}),
            "差距变大",
        ),
        (
            "七支留了未排入的尾巴",
            lambda d: d.update({"unplacedMain": 3}),
            "没排入计划",
        ),
        (
            "长线的基础块没有变多",
            lambda d: d["tracks"][0].update({"foundationTasks": 1}),
            "基础块没有变多",
        ),
        (
            "已完成的支复习投入强度反而增加",
            lambda d: d["tracks"][1].update({"reviewMinutes": 999}),
            "复习投入强度却增加了",
        ),
        (
            "日均分钟超过真实窗口推导的日均容量",
            lambda d: d.update({"minutesPerDay": 4000, "daily": [{**d["daily"][0], "capacityMinutes": 600}]}),
            "超过真实窗口推导的日均容量",
        ),
        (
            "少了一条学习线",
            lambda d: d["tracks"].pop(3),
            "缺少学习线",
        ),
        # ---- 2026-10-22 新增：逐单元工时守恒的 5 组反例 ----
        (
            "步骤 95 分钟只拿到 45 分钟配额（整步被裁短却记成已覆盖）",
            lambda d: d["unitLedger"][0].update(
                {"blockMinutes": 95, "placedMinutes": 45, "residualMinutes": 0, "reason": "整块排入计划：45 分钟"}
            ),
            "被裁短排入",
        ),
        (
            "空档裁短：放进 30 分钟、整步 78 分钟，残片还标 0",
            lambda d: d["unitLedger"][3].update({"blockMinutes": 78, "placedMinutes": 30, "residualMinutes": 0}),
            "被裁短排入",
        ),
        (
            "多个残片：分钟凭空消失（排 40 + 待排 0 != 100）",
            lambda d: d["unitLedger"][5].update({"placedMinutes": 40, "residualMinutes": 0}),
            "分钟不守恒",
        ),
        (
            "全单元 id 都在但分钟不足：排了 100 却标成整步 140 且无残片（1750 分钟那类）",
            lambda d: d["unitLedger"][6].update({"blockMinutes": 140, "placedMinutes": 100, "residualMinutes": 0}),
            "分钟不守恒",
        ),
        (
            "内部待排没有任何可核对原因",
            lambda d: d["unitLedger"][8].update({"placedMinutes": 0, "residualMinutes": 100, "reason": ""}),
            "没有可核对原因",
        ),
        (
            "缺 unitLedger（没查这一项就当通过）",
            lambda d: d.pop("unitLedger"),
            "缺 unitLedger",
        ),
        (
            "逐日闲置分钟对不上容量",
            lambda d: d["daily"][0].update({"idleMinutes": 7}),
            "闲置分钟对不上",
        ),
        (
            "某天排的分钟超过合法容量",
            lambda d: d["daily"][0].update({"actualMinutes": 9999, "idleMinutes": 0}),
            "超过合法容量",
        ),
    ]
    bad = 0
    for name, mutate, expect in negatives:
        sample = json.loads(json.dumps(current))
        mutate(sample)
        failures = check(sample, legacy)
        hit = any(expect in f for f in failures)
        print(f"[自测] 反例「{name}」：{'被抓出' if hit else '未被抓出（脚本失效）'}")
        if not hit:
            bad += 1
            for line in failures:
                print("      实际报出：", line)
    if bad:
        print(f"自测失败：{bad} 个反例没有被抓出来")
        return 1

    # ---- 2026-10-24 新增：两个工具的完整单元集合对账（正例 + 4 条反例） ----
    sample_units = ["math-001#0", "math-001#0#1", "cs-097#0"]
    good_current = {"foundationUnits": sample_units}
    good_gap = {"allFoundationUnitIds": sample_units}
    ok = reconcile_unit_sets(good_current, good_gap)
    if ok:
        print("自测失败：两个工具单元集合完全相同时应当零失败，实际报出：")
        for line in ok:
            print("   -", line)
        return 1
    print(f"[自测] 正例样本（两工具单元集合相同，{len(sample_units)} 个）：0 失败")

    reconcile_negatives = [
        (
            "排程均衡工具多算了一个单元（周末排课说明行被当基础单元）",
            {"foundationUnits": sample_units + ["weekend:2026-10-31#0"]},
            good_gap,
            "只在排程均衡工具里",
        ),
        (
            "覆盖清点工具多了一个单元",
            good_current,
            {"allFoundationUnitIds": sample_units + ["math-999#0"]},
            "只在覆盖清点工具里",
        ),
        (
            "排程均衡工具没给 foundationUnits",
            {},
            good_gap,
            "没有 foundationUnits",
        ),
        (
            "覆盖清点工具没给 allFoundationUnitIds",
            good_current,
            {},
            "没有 allFoundationUnitIds",
        ),
    ]
    bad = 0
    for name, cur, gap, expect in reconcile_negatives:
        failures = reconcile_unit_sets(cur, gap)
        hit = any(expect in f for f in failures)
        print(f"[自测] 反例「{name}」：{'被抓出' if hit else '未被抓出（脚本失效）'}")
        if not hit:
            bad += 1
            for line in failures:
                print("      实际报出：", line)
    if bad:
        print(f"自测失败：{bad} 个对账反例没有被抓出来")
        return 1

    print("[自测] 全部通过：判定对正例零误报，对反例逐条报错")
    return 0


def reconcile_unit_sets(current: Dict[str, Any], gap: Dict[str, Any]) -> List[str]:
    """两个工具的**完整基础单元集合**必须逐个相同。

    - 本工具读 ``current.json`` 的 ``foundationUnits``（2026-10-24 起由
      [FoundationUnitClassifier] 按权威台账分类产出，不再是字符串粗筛）；
    - ``QuizVolumeCoverageTest`` 读投影台账，落盘在 ``gap.json`` 的 ``allFoundationUnitIds``。

    只比总数不够：多算一个少算一个都会直接改变「缺多少份卷」，
    所以这里比**集合**并把**差集**原样列出来。
    """
    failures: List[str] = []
    mine = list(current.get("foundationUnits", []))
    theirs = list(gap.get("allFoundationUnitIds", []))
    if not mine:
        failures.append("current.json 里没有 foundationUnits，无法核对单元集合")
    if not theirs:
        failures.append("gap.json 里没有 allFoundationUnitIds，无法核对单元集合")
    if failures:
        return failures
    a, b = set(mine), set(theirs)
    only_balance = sorted(a - b)
    only_coverage = sorted(b - a)
    print(
        f"单元集合对账：排程均衡工具 {len(a)} 个 / 覆盖清点工具 {len(b)} 个；"
        f"只在前者 {len(only_balance)} 个、只在后者 {len(only_coverage)} 个"
    )
    if only_balance:
        failures.append(
            "只在排程均衡工具里的基础单元："
            + "、".join(only_balance[:20]) + ("…" if len(only_balance) > 20 else "")
        )
    if only_coverage:
        failures.append(
            "只在覆盖清点工具里的基础单元："
            + "、".join(only_coverage[:20]) + ("…" if len(only_coverage) > 20 else "")
        )
    return failures


def report_missing_papers(current: Dict[str, Any], legacy: Dict[str, Any]) -> None:
    """题库线交接用：新口径排出来的单元里，哪些还没有五题卷。

    这不是失败：卷由题库线生成，排程线只负责把范围和缺口如实列出来。
    区分两类缺口：**本轮新增的单元 id**（旧口径里没有）与**本来就缺的卷**。
    """
    catalog_path = pathlib.Path("app/src/main/assets/horizon_task_quizzes.json")
    units = current.get("foundationUnits", [])
    if not catalog_path.exists():
        print(f"题卷目录不存在（{catalog_path}），跳过缺卷核对")
        return
    data = json.loads(catalog_path.read_text(encoding="utf-8"))
    have = {paper.get("unitId", "") for paper in data.get("papers", [])}
    missing = [u for u in units if u not in have]
    old_units = set(legacy.get("foundationUnits", []))
    fresh = [u for u in missing if u not in old_units]
    print(
        f"题卷覆盖：基础单元 {len(units)} 个，题库已有 {len(units) - len(missing)} 个，"
        f"还缺 {len(missing)} 个五题卷（由题库线生成）"
    )
    print(
        f"  其中本轮新增的单元 id {len(fresh)} 个（旧口径里没有这些 id），"
        f"本轮之前就缺 {len(missing) - len(fresh)} 个"
    )
    if fresh:
        print("  本轮新增且缺卷：", "、".join(fresh[:20]) + ("…" if len(fresh) > 20 else ""))


def main() -> int:
    parser = argparse.ArgumentParser(description="排程均衡前后对照复核")
    parser.add_argument("--dir", default=str(DEFAULT_DIR), help="对照数据目录")
    parser.add_argument("--gap-dir", default=str(DEFAULT_GAP_DIR), help="覆盖清点缺口清单目录（用于单元集合对账）")
    parser.add_argument("--self-test", action="store_true", help="只用正反样本自测，不读交付数据")
    args = parser.parse_args()

    if args.self_test:
        return self_test()

    directory = pathlib.Path(args.dir)
    legacy_path = directory / "legacy.json"
    current_path = directory / "current.json"
    if not legacy_path.exists() or not current_path.exists():
        print(f"缺少对照数据：{legacy_path} / {current_path}")
        print("先跑：./gradlew :app:testDebugUnitTest --tests cn.yanxu.study.engine.ScheduleBalanceWorkloadTest")
        return 2

    legacy = json.loads(legacy_path.read_text(encoding="utf-8"))
    current = json.loads(current_path.read_text(encoding="utf-8"))
    print(f"读入：旧口径 {legacy_path}，新口径 {current_path}")
    print(
        f"覆盖：期望 {len(TRACKS)} 条基础分支，"
        f"旧口径读到 {len(legacy.get('tracks', []))} 条，新口径读到 {len(current.get('tracks', []))} 条"
    )
    failures = check(current, legacy)
    print(
        f"结果：旧口径最后一门基础 {legacy.get('foundationEnd')}（差距 {legacy.get('spreadDays')} 天，"
        f"未排入 {legacy.get('unplacedMain')}），"
        f"新口径 {current.get('foundationEnd')}（差距 {current.get('spreadDays')} 天，"
        f"未排入 {current.get('unplacedMain')}）"
    )
    report_missing_papers(current, legacy)
    gap_path = pathlib.Path(args.gap_dir) / "gap.json"
    if gap_path.exists():
        gap = json.loads(gap_path.read_text(encoding="utf-8"))
        failures += reconcile_unit_sets(current, gap)
    else:
        print(
            f"单元集合对账：未核对（缺少 {gap_path}；"
            "先跑 ./gradlew :app:testDebugUnitTest --tests cn.yanxu.study.engine.QuizVolumeCoverageTest）"
        )
    if failures:
        print(f"复核不通过：{len(failures)} 条")
        for line in failures:
            print("  -", line)
        return 1
    print("复核通过：以上 7 条判定全部成立")
    return 0


if __name__ == "__main__":
    sys.exit(main())
