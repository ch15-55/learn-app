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
from typing import Any, Dict, List

TRACKS = ["math", "linear", "probability", "co", "net", "ds", "os"]
LONG_LINES = ["math", "net"]
DEFAULT_DIR = pathlib.Path("app/build/schedule-balance-20261022")


def _track_map(data: Dict[str, Any]) -> Dict[str, Dict[str, Any]]:
    return {row["id"]: row for row in data.get("tracks", [])}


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

    # 6) 旧口径已完成的支，复习分钟不增加（余量优先给还没结束的基础）。
    for track in TRACKS:
        if track not in cur or track not in old:
            continue
        old_end_day = old[track].get("end", "")
        if not old_end_day or old_end_day >= legacy.get("roundOneEnd", ""):
            continue  # 旧口径里这一支本来就没排完，复习时间不算"让出"
        if cur[track].get("reviewMinutes", 0) > old[track].get("reviewMinutes", 0):
            failures.append(
                f"{track} 已经完成基础，复习分钟却增加了："
                f"旧 {old[track].get('reviewMinutes')} → 新 {cur[track].get('reviewMinutes')}"
            )

    # 7) 日均计划分钟不突破旧口径（90% 容量目标没被悄悄提高）。
    if current.get("minutesPerDay", 0) > legacy.get("minutesPerDay", 0) + 5:
        failures.append(
            f"日均计划分钟超过旧口径：旧 {legacy.get('minutesPerDay')}，新 {current.get('minutesPerDay')}"
        )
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
    }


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
            "已完成的支复习分钟反而增加",
            lambda d: d["tracks"][1].update({"reviewMinutes": 999}),
            "复习分钟却增加了",
        ),
        (
            "日均分钟突破旧口径",
            lambda d: d.update({"minutesPerDay": 400}),
            "日均计划分钟超过旧口径",
        ),
        (
            "少了一条学习线",
            lambda d: d["tracks"].pop(3),
            "缺少学习线",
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
    print("[自测] 全部通过：判定对正例零误报，对反例逐条报错")
    return 0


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
    if failures:
        print(f"复核不通过：{len(failures)} 条")
        for line in failures:
            print("  -", line)
        return 1
    print("复核通过：以上 7 条判定全部成立")
    return 0


if __name__ == "__main__":
    sys.exit(main())
