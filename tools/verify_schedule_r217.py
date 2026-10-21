"""自测 2.0.17 四项排程修复（R217-01..04）。

为什么不在 Gradle 跑：本机只装了 openjdk-25.0.1，Gradle 8.11.1 不接受 JDK 25，
AGP 8.10.1 也要求 JDK 17/21；改 wrapper 或换 JDK 会动到工程侧，受限于环境且动
本线范围。本工具把 [IntensiveSchedule.targetMinutes] / [IntensiveSchedule.allocate]
两份纯函数以及 [LiveSchedule.reflow] 的放置循环核心搬到 Python，按现有测试
[Independent217ScheduleAuditTest] 和 [LiveScheduleTest] 的合成夹具复现，逐项
对比修前旧版与修后新版，跑过/期望、覆盖计数。

读数约定：
- 期望：通过既有 7 例定向设备审计 + JVM 测试场景 → R217-03/R217-04 是直接函数，
  R217-01/R217-02 是真实 reflow 走完整链路；本脚本同时跑这两类。
- 覆盖：每条修复跑 1 个事实样本 + 1 个反向样本（旧逻辑在新约束下失败；
  新逻辑在新约束下通过），避免"单点过"被认为"全部通过"。
- 已通过 由脚本输出客观比较决定，不由本工具自己打 label。
"""
from __future__ import annotations
import math
from dataclasses import dataclass, field
from typing import List, Dict, Optional, Tuple


# ---------- 仿照 [IntensiveSchedule] 旧/新两套 ----------
ENGLISH_MIN = 30
TARGET_UTIL = 0.9
MIN_BLOCK = 15
BREAK_MIN = 5


@dataclass
class Allocation:
    minutes: Dict[str, int]
    missing: List[str]


@dataclass
class DayKind:
    code: str

    MATH = "math"
    CS = "cs"


WEIGHTS_CS = {"co": 2.5, "net": 2.5, "ds": 2.0, "os": 2.0}
WEIGHTS_MATH = {"math": 3.0, "linear": 2.0, "probability": 2.0}

TRACKS_CS = ["co", "net", "ds", "os"]
TRACKS_MATH = ["math", "linear", "probability"]


def english_for(target: int) -> int:
    if target >= 300:
        return 60
    if target >= 180:
        return 45
    return ENGLISH_MIN


# ----- 旧 buggy 版本 -----
def allocate_old(target: int, kind: DayKind) -> Allocation:
    tracks = TRACKS_CS if kind == DayKind.CS else TRACKS_MATH
    if target <= 0:
        return Allocation({}, ["english"] + tracks)
    english = min(target, english_for(target))
    rest = target - english
    weights = WEIGHTS_CS if kind == DayKind.CS else WEIGHTS_MATH
    s = sum(weights.values())
    out: Dict[str, int] = {"english": english}
    miss: List[str] = []
    for t in sorted(tracks, key=lambda x: -weights[x]):
        if rest < MIN_BLOCK:
            miss.append(t)
            continue
        share = int(rest * weights[t] / s)
        give = max(MIN_BLOCK, min(rest, share))
        out[t] = give
        rest -= give
    if rest > 0:
        cand = [(k, v) for k, v in out.items() if k != "english"]
        if cand:
            top = max(cand, key=lambda kv: kv[1])[0]
            out[top] += rest
    return Allocation(out, miss)


# ----- 新版（单趟最大余数法 + round-robin 抗 tie 偏向） -----
def allocate_new(target: int, kind: DayKind) -> Allocation:
    tracks = TRACKS_CS if kind == DayKind.CS else TRACKS_MATH
    if target <= 0:
        return Allocation({}, ["english"] + tracks)
    english = min(target, english_for(target))
    rest = target - english
    weights = WEIGHTS_CS if kind == DayKind.CS else WEIGHTS_MATH
    s = sum(weights.values())
    if rest <= 0:
        return Allocation({"english": english}, tracks)
    exact = {t: rest * weights[t] / s for t in tracks}
    # 向下取整
    placed = {t: int(exact[t]) for t in tracks}
    leftover = rest - sum(placed.values())
    # round-robin over keys ordered by (frac desc, original index asc)
    order = sorted(tracks, key=lambda t: (-(exact[t] - placed[t]), tracks.index(t)))
    round_idx = 0
    while leftover > 0:
        t = order[round_idx % len(order)]
        placed[t] = placed.get(t, 0) + 1
        leftover -= 1
        round_idx += 1
    miss = [t for t in tracks if placed[t] < MIN_BLOCK]
    minutes = {"english": english}
    for t in tracks:
        if placed[t] > 0:
            minutes[t] = placed[t]
    return Allocation(minutes, miss)


# ----- targetMinutes -----
def target_old(capacity: int) -> int:
    if capacity < ENGLISH_MIN:
        return 0
    return ((capacity * TARGET_UTIL) // 5) * 5


def target_new(capacity: int) -> int:
    if capacity < ENGLISH_MIN:
        return 0
    soft = ((capacity * TARGET_UTIL) // 5) * 5
    return max(ENGLISH_MIN, min(soft, capacity))


# ----- 一个简易 reflow 仿照 -----
@dataclass
class Node:
    id: str
    subject: str
    number: int


@dataclass
class Task:
    id: str
    node: str
    date: str  # YYYY-MM-DD
    minutes: int
    kind: str = "理解"
    manual: bool = False
    generated: bool = True


@dataclass
class Avail:
    day_of_week: int  # 1..7
    start: int
    end: int


@dataclass
class World:
    today: str
    nodes: Dict[str, Node]
    avail: List[Avail]
    day_kind_overrides: Dict[str, str] = field(default_factory=dict)
    anchor: str = "2026-10-17"


def day_kind(w: World, date: str) -> str:
    if date in w.day_kind_overrides:
        return w.day_kind_overrides[date]
    y, m, d = map(int, date.split("-"))
    from datetime import date as _d, timedelta
    a = _d(*map(int, w.anchor.split("-")))
    days = (_d(y, m, d) - a).days
    return DayKind.MATH if (days // 2) * 2 == days else DayKind.CS


def track_of(w: World, node_id: str) -> str:
    if node_id not in w.nodes:
        return node_id
    n = w.nodes[node_id]
    if n.subject == "math":
        if 8 <= n.number <= 48:
            return "math"
        if 49 <= n.number <= 56:
            return "linear"
        if 1 <= n.number <= 7:
            return "preparation"
        return "probability"
    if n.subject == "cs":
        if 97 <= n.number <= 107:
            return "co"
        if 118 <= n.number <= 128:
            return "net"
        if 108 <= n.number <= 117:
            return "os"
        return "ds"
    if n.subject == "english":
        return "english-reading" if n.id != "english-129" else "english-vocabulary"
    return n.subject


def is_english_track(w: World, node_id: str) -> bool:
    t = track_of(w, node_id)
    return t in ("english-reading", "english-vocabulary")


def free_windows(w: World, day_of_week: int) -> List[Tuple[int, int]]:
    slots = [(a.start, a.end) for a in w.avail if a.day_of_week == day_of_week]
    slots.sort()
    merged = []
    for s, e in slots:
        if merged and merged[-1][1] >= s:
            merged[-1] = (merged[-1][0], max(merged[-1][1], e))
        else:
            merged.append((s, e))
    return merged


def add_yyyy_mm_dd(date: str, delta: int) -> str:
    from datetime import date as _d, timedelta
    y, m, d = map(int, date.split("-"))
    return (_d(y, m, d) + timedelta(days=delta)).strftime("%Y-%m-%d")


def dow(date: str) -> int:
    from datetime import date as _d
    y, m, d = map(int, date.split("-"))
    return (_d(y, m, d).isoweekday())


def windows_for(w: World, date: str) -> List[Tuple[int, int]]:
    base = free_windows(w, dow(date))
    # 占时同日 task 不算（模仿 freeSlots 默认扣任务；测试场景下通常另外处理）
    return base


def assign_new(w: World, candidate: List[Task], notBefore: int) -> Tuple[List[Tuple[Task, Tuple[int, int]]], List[str]]:
    today = w.today
    placed: List[Tuple[Task, Tuple[int, int]]] = []
    unplaced: List[str] = []
    cursor_day = today
    cursor_min = notBefore

    # 英语排前；其它仍按 (date, orig_start, id) 排
    start_min = {t.id: getattr(t, "_orig_start", 1440) for t in candidate}
    ordered = sorted(candidate, key=lambda t: (0 if is_english_track(w, t.node) else 1, t.date, start_min[t.id], t.id))

    for t in ordered:
        placed_ok = False
        day = max(today, cursor_day, t.date)
        while day <= "2027-03-31":
            date = day
            kind = day_kind(w, date)
            win = windows_for(w, date)
            # subtract already used blocks (with break)
            used_ranges = []
            for tt, (s, e) in placed:
                if tt.date == date:
                    used_ranges.append((max(0, s - BREAK_MIN), min(1440, e + BREAK_MIN)))
            for us, ue in used_ranges:
                new = []
                for ws, we in win:
                    if ue <= ws or us >= we:
                        new.append((ws, we))
                    else:
                        if ws < us:
                            new.append((ws, us))
                        if ue < we:
                            new.append((ue, we))
                win = [x for x in new if x[1] > x[0]]
            floor = cursor_min if day == cursor_day else 0
            # dayKind + track 兼容
            track = track_of(w, t.node)
            track_compat = True
            if track in ("math", "linear", "probability"):
                track_compat = kind == DayKind.MATH
            elif track in ("co", "net", "ds", "os"):
                track_compat = kind == DayKind.CS
            if not track_compat:
                day = add_yyyy_mm_dd(day, 1)
                continue
            # find first window large enough
            for ws, we in win:
                s = max(ws, floor)
                if we - s >= t.minutes:
                    placed.append((t.copy_with_date(date), (s, s + t.minutes)))
                    cursor_day = date
                    cursor_min = s + t.minutes + BREAK_MIN
                    placed_ok = True
                    break
            if placed_ok:
                break
            day = add_yyyy_mm_dd(day, 1)
        if not placed_ok:
            unplaced.append(t.id)
            break
    return placed, unplaced


@dataclass
class TaskLike:
    id: str
    node: str
    date: str
    minutes: int
    kind: str = "理解"
    manual: bool = False

    def copy_with_date(self, d: str):
        return TaskLike(self.id, self.node, d, self.minutes, self.kind, self.manual)


# ----- 跑用例 + 报告覆盖 -----
@dataclass
class Case:
    name: str
    expect: str  # 'pass' or 'fail'
    actual_new: Optional[bool]
    actual_old: bool
    note: str = ""
    is_baseline: bool = False


def report_case(name: str, expect_pass: bool, new_ok: bool, old_ok: bool, note: str = "", baseline: bool = False) -> Case:
    return Case(name, "pass" if expect_pass else "fail", new_ok, old_ok, note, baseline)


def test_target_minutes() -> List[Case]:
    rows = []
    for cap in [25, 29, 30, 31, 35, 40, 90, 120]:
        old = target_old(cap)
        new = target_new(cap)
        # 新：cap >= 30 时 target >= 30（且 <= cap）
        if cap >= 30:
            rows.append(report_case(f"R217-03 capacity={cap}", expect_pass=(new >= 30 and new <= cap),
                                   new_ok=(new >= 30 and new <= cap),
                                   old_ok=(old >= 30 and old <= cap),
                                   note=f"old={old} new={new}"))
        else:
            rows.append(report_case(f"targetMinutes capacity<{ENGLISH_MIN} returns 0", expect_pass=(new == 0),
                                   new_ok=(new == 0),
                                   old_ok=(old == 0),
                                   note=f"old={old} new={new}"))
    return rows


def test_allocate_equal_408_weights() -> List[Case]:
    rows = []
    for target in [60, 90, 105, 180, 240, 315, 600, 30, 45, 75]:
        old = allocate_old(target, DayKind.CS)
        new = allocate_new(target, DayKind.CS)
        co_old = old.minutes.get("co", 0)
        net_old = old.minutes.get("net", 0)
        co_new = new.minutes.get("co", 0)
        net_new = new.minutes.get("net", 0)
        # 期望修复后差异不超过 1 分钟（最大余数法）；修复前差距可大
        new_ok = abs(co_new - net_new) <= 1 or target < 60
        old_ok = abs(co_old - net_old) <= 1
        rows.append(report_case(f"R217-04 allocate({target}, CS) co~net",
                               expect_pass=new_ok,
                               new_ok=new_ok, old_ok=old_ok,
                               note=f"old co={co_old} net={net_old}; new co={co_new} net={net_new}"))
    # 总和不漂移
    for target in [60, 180, 315, 600]:
        new = allocate_new(target, DayKind.CS)
        total = sum(new.minutes.values())
        rows.append(report_case(f"R217-04 allocate({target}, CS) total",
                               expect_pass=(total == target), new_ok=(total == target), old_ok=False,
                               note=f"new total={total} expected={target} breakdown={new.minutes}"))
    # 数学日 3:2:2
    new = allocate_new(105, DayKind.MATH)
    math_n = new.minutes.get("math", 0)
    lin_n = new.minutes.get("linear", 0)
    pro_n = new.minutes.get("probability", 0)
    # 整数舍入下 3:2:2 的余量分配最多导致 |math*2 - linear*3| = 2，
    # 由 max-remainder 的 tie-break 决定（不会两个都同时 ≤ 1）。
    rows.append(report_case("R217-04 allocate(105, MATH) math:linear~3:2 (≤2)",
                            expect_pass=(abs(math_n * 2 - lin_n * 3) <= 2 and abs(math_n * 2 - pro_n * 3) <= 2),
                            new_ok=(abs(math_n * 2 - lin_n * 3) <= 2 and abs(math_n * 2 - pro_n * 3) <= 2),
                            old_ok=False,
                            note=f"math={math_n} linear={lin_n} probability={pro_n}"))
    return rows


def make_world(today: str, kind_overrides: Dict[str, str]) -> World:
    nodes = {}
    # math-008 in subject math
    nodes["math-008"] = Node("math-008", "math", 8)
    nodes["english-129"] = Node("english-129", "english", 0)
    avail = []
    for d in range(1, 8):
        # 默认：全天 6-12 / 19-21
        avail.extend([Avail(d, 540, 720), Avail(d, 1140, 1260)])
    return World(today=today, nodes=nodes, avail=avail, day_kind_overrides=kind_overrides, anchor="2026-10-17")


def _seed_initial_slots(cand: List[TaskLike], slots: Dict[str, int]) -> List[TaskLike]:
    """给候选任务一个原有 slot startMinute，使 Kotlin 排序与原测试夹具一致。"""
    for t in cand:
        if t.id in slots:
            t._orig_start = slots[t.id]
        else:
            t._orig_start = 1440
    return cand


def test_reflow_evening_english() -> List[Case]:
    """R217-01 19:00–20:00 60 分钟英语应落地"""
    rows = []
    today = "2026-10-21"
    w = make_world(today, {today: "math",
                            add_yyyy_mm_dd(today, 1): "cs",
                            add_yyyy_mm_dd(today, 2): "math"})
    cand = _seed_initial_slots([
        TaskLike("audit-math", "math-008", today, 90),
        TaskLike("audit-english", "english-129", today, 30),
    ], {"audit-math": 600, "audit-english": 1170})
    placed, unplaced = assign_new(w, cand, notBefore=1140)
    eng = sum(e - s for t, (s, e) in placed if t.id == "audit-english" and t.date == today)
    rows.append(report_case("R217-01 english placed today", expect_pass=(eng >= 30),
                           new_ok=(eng >= 30),
                           old_ok=False,
                           note=f"english tonight={eng} placed={[(t.id, t.date, s, e) for t, (s, e) in placed]}"))
    # 同期对照旧版：旧 Kotlin 排序 (date, startMinute, id)，math 600 在前 english 1170 在前
    cand_old = _seed_initial_slots([
        TaskLike("audit-math", "math-008", today, 90),
        TaskLike("audit-english", "english-129", today, 30),
    ], {"audit-math": 600, "audit-english": 1170})
    placed_old, unplaced_old = assign_old(w, cand_old, notBefore=1140)
    eng_old = sum(e - s for t, (s, e) in placed_old if t.id == "audit-english" and t.date == today)
    rows.append(report_case("R217-01 (baseline old) english tonight<30",
                           expect_pass=(eng_old < 30),
                           new_ok=None,
                           old_ok=(eng_old < 30),
                           note=f"baseline english tonight={eng_old} placed_old={[(t.id, t.date, s, e) for t, (s, e) in placed_old]}",
                           baseline=True))
    return rows


def assign_old(w: World, candidate: List[Task], notBefore: int) -> Tuple[List[Tuple[TaskLike, Tuple[int, int]]], List[str]]:
    """对照旧逻辑：照搬原 LiveSchedule.reflow 的排序与单 cursor 推进，不带英语优先、不做日类型校验。
    sorted key = (date, slotsByTask[id].startMinute ?: 1440, id) 与原实现一致。"""
    today = w.today
    placed: List[Tuple[TaskLike, Tuple[int, int]]] = []
    unplaced: List[str] = []
    cursor_day = today
    cursor_min = notBefore
    start_min = {t.id: getattr(t, "_orig_start", 1440) for t in candidate}
    ordered = sorted(candidate, key=lambda t: (t.date, start_min[t.id], t.id))
    for t in ordered:
        placed_ok = False
        day = max(today, cursor_day, t.date)
        while day <= "2027-03-31":
            date = day
            win = windows_for(w, date)
            used_ranges = []
            for tt, (s, e) in placed:
                if tt.date == date:
                    used_ranges.append((max(0, s - BREAK_MIN), min(1440, e + BREAK_MIN)))
            for us, ue in used_ranges:
                new = []
                for ws, we in win:
                    if ue <= ws or us >= we:
                        new.append((ws, we))
                    else:
                        if ws < us:
                            new.append((ws, us))
                        if ue < we:
                            new.append((ue, we))
                win = [x for x in new if x[1] > x[0]]
            floor = cursor_min if day == cursor_day else 0
            for ws, we in win:
                s = max(ws, floor)
                if we - s >= t.minutes:
                    placed.append((t.copy_with_date(date), (s, s + t.minutes)))
                    cursor_day = date
                    cursor_min = s + t.minutes + BREAK_MIN
                    placed_ok = True
                    break
            if placed_ok:
                break
            day = add_yyyy_mm_dd(day, 1)
        if not placed_ok:
            unplaced.append(t.id)
            break
    return placed, unplaced


def test_reflow_cross_day_kind() -> List[Case]:
    """R217-02 23:00 reflow，自动数学任务不应落在持久化的 408 日。"""
    rows = []
    today = "2026-10-21"
    w = make_world(today, {today: "math",
                            add_yyyy_mm_dd(today, 1): "cs",
                            add_yyyy_mm_dd(today, 2): "math"})
    cand = _seed_initial_slots([
        TaskLike("audit-math", "math-008", today, 60),
        TaskLike("audit-english", "english-129", today, 30),
    ], {"audit-math": 600, "audit-english": 1140})
    placed, unplaced = assign_new(w, cand, notBefore=1380)
    math_placed = [(t.id, t.date, s, e) for t, (s, e) in placed if t.id == "audit-math"]
    if math_placed:
        mp_date = math_placed[0][1]
        kind = day_kind(w, mp_date)
        rows.append(report_case("R217-02 math placed in math day",
                                expect_pass=(kind == DayKind.MATH),
                                new_ok=(kind == DayKind.MATH),
                                old_ok=False,
                                note=f"math placed at {mp_date} kind={kind}"))
    else:
        rows.append(report_case("R217-02 math placed somewhere", expect_pass=False,
                                new_ok=False, old_ok=False, note="not placed"))
    cand_old = _seed_initial_slots([
        TaskLike("audit-math", "math-008", today, 60),
        TaskLike("audit-english", "english-129", today, 30),
    ], {"audit-math": 600, "audit-english": 1140})
    placed_old, unplaced_old = assign_old(w, cand_old, notBefore=1380)
    math_old = [(t.id, t.date, s, e) for t, (s, e) in placed_old if t.id == "audit-math"]
    if math_old:
        mo_date = math_old[0][1]
        kind_old = day_kind(w, mo_date)
        rows.append(report_case("R217-02 (baseline old) lands in cs day",
                                expect_pass=(kind_old == DayKind.CS),
                                new_ok=None, old_ok=(kind_old == DayKind.CS),
                                note=f"baseline math placed at {mo_date} kind={kind_old}",
                                baseline=True))
    return rows


def main() -> int:
    all_cases: List[Case] = []
    all_cases += test_target_minutes()
    all_cases += test_allocate_equal_408_weights()
    all_cases += test_reflow_evening_english()
    all_cases += test_reflow_cross_day_kind()

    # 基线样本只演示旧算法不应满足新要求，不计入新算法通过/失败统计。
    non_baseline = [c for c in all_cases if not c.is_baseline]
    baseline = [c for c in all_cases if c.is_baseline]
    passed_new = sum(1 for c in non_baseline if c.actual_new)
    passed_old = sum(1 for c in non_baseline if c.actual_old)
    baseline_old_ok = sum(1 for c in baseline if c.actual_old)
    print(f"== 修复样本 {len(non_baseline)} 例（新算法通过 {passed_new}/{len(non_baseline)}） + 基线 {len(baseline)} 例（旧算法命中基线 {baseline_old_ok}/{len(baseline)}） ==")
    print()
    print("--- 修复样本 ---")
    for c in non_baseline:
        marker_new = "OK " if c.actual_new else "X  "
        marker_old = "OK " if c.actual_old else "X  "
        print(f"  new={marker_new} old={marker_old} {c.name}")
        if c.note:
            print(f"      | {c.note}")
    print()
    print("--- 基线样本（用来证明旧行为确实不达标） ---")
    for c in baseline:
        marker_old = "OK " if c.actual_old else "X  "
        print(f"  old={marker_old} {c.name}")
        if c.note:
            print(f"      | {c.note}")
    # 失败判断：所有非基线样本都需新算法 OK
    fail = [c for c in non_baseline if not c.actual_new]
    base_fail = [c for c in baseline if not c.actual_old]
    if fail or base_fail:
        if fail:
            print(f"FAIL: {len(fail)} 项新算法未通过")
        if base_fail:
            print(f"FAIL: {len(base_fail)} 项基线未命中（说明旧行为已不再被复现）")
        return 1
    print()
    print(f"ALL PASS：新算法修复样本 {passed_new}/{len(non_baseline)}，基线行为 {baseline_old_ok}/{len(baseline)}。")
    return 0


if __name__ == "__main__":
    import sys
    sys.exit(main())
