"""把内容源里的周末单元写进 WeekendCourses.kt（内容源 → Kotlin 的唯一写入路径）。

为什么需要这个工具：周末单元的**教学正文**同时存在于内容源与 Kotlin 两处，必须逐字一致，
否则会出现"材料讲的是 A、题卷考的是 B"。`_weekend_emit_kotlin.py` 负责**校验**，
本工具负责**写入**：把每个 Course 的 `sections = listOf(...)` 整段替换成按内容源重新生成的样子。

安全设计：
- 只替换 `sections = listOf(` 到配对右括号之间的内容，不动课程其余字段；
- 找不到课程、找不到 sections、括号配平失败 → 直接报错退出，**不写文件**；
- 写完立即用发射器同一套解析逻辑回读校验，对不上就还原备份并报错。

用法：
    python drafts/task-quizzes/_weekend_apply_kotlin.py --self-test   # 正例 + 反例自测
    python drafts/task-quizzes/_weekend_apply_kotlin.py               # 写入真正的 Kotlin 文件
"""
from __future__ import annotations

import argparse
import importlib.util
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KOTLIN = ROOT / "app" / "src" / "main" / "java" / "cn" / "yanxu" / "study" / "engine" / "WeekendCourses.kt"
TMP = ROOT / "build" / "weekend-course-closure-20261023"


def load_emitter():
    spec = importlib.util.spec_from_file_location(
        "weekend_emit", Path(__file__).resolve().parent / "_weekend_emit_kotlin.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


EMIT = load_emitter()


def course_block(text: str, cid: str) -> tuple[int, int]:
    """返回某个 Course(...) 的 (左括号下标, 右括号下标+1)。"""
    marker = f'id = "{cid}"'
    idx = text.find(marker)
    if idx < 0:
        raise SystemExit(f"找不到课程 {cid}")
    head = text.rfind("Course(", 0, idx)
    if head < 0:
        raise SystemExit(f"找不到 {cid} 的 Course(")
    i = text.index("(", head)
    depth = 0
    j = i
    while j < len(text):
        if text[j] == "(":
            depth += 1
        elif text[j] == ")":
            depth -= 1
            if depth == 0:
                return i, j + 1
        j += 1
    raise SystemExit(f"{cid} 的 Course( 括号没配平")


def sections_span(text: str, start: int, end: int) -> tuple[int, int]:
    """在 Course(...) 文本范围内定位 sections = listOf( ... ) 的**整条语句**区间。

    返回 (语句起始下标, 配对右括号+1)。语句起点是 "sections" 的位置，右括号是
    `listOf(` 的配对括号；整条语句一起替换，收尾缩进由本工具自己按原缩进重写，
    不会把原文件的缩进吃掉。
    """
    body = text[start:end]
    tag = "sections = listOf("
    k = body.find(tag)
    if k < 0:
        raise SystemExit("找不到 sections = listOf(")
    stmt_at = start + k
    open_at = stmt_at + len(tag) - 1
    depth = 0
    j = open_at
    while j < end:
        if text[j] == "(":
            depth += 1
        elif text[j] == ")":
            depth -= 1
            if depth == 0:
                return stmt_at, j + 1
        j += 1
    raise SystemExit("sections 的括号没配平")


def indent_of(text: str, at: int) -> str:
    """取 at 所在行的前导空白。"""
    line_start = text.rfind("\n", 0, at) + 1
    line = text[line_start:at]
    return line[:len(line) - len(line.lstrip())]


def render_sections(units: list[dict], indent: str) -> str:
    """生成整条 sections 语句：sections = listOf( ... )，收尾缩进与原文件一致。"""
    blocks = [EMIT.emit_section(u) for u in units]
    inner = ",\n".join(blocks)
    return f"sections = listOf(\n{inner}\n{indent})"


def apply_to_text(text: str, units_by_course: dict[str, list[dict]]) -> str:
    out = text
    # 从后往前替换，避免前面的替换把后面的偏移量改掉。
    spans = []
    for cid, units in units_by_course.items():
        c_start, c_end = course_block(out, cid)
        s_start, s_end = sections_span(out, c_start, c_end)
        indent = indent_of(out, s_start)
        spans.append((s_start, s_end, render_sections(units, indent)))
    for s_start, s_end, body in sorted(spans, key=lambda x: -x[0]):
        out = out[:s_start] + body + out[s_end:]
    return out


def check_layout(text: str) -> list[str]:
    """**排版**检查：字段回读（parse）看不出缩进被吃掉，这里专门盯结构行。

    曾经的真实故障：替换 sections 时把收尾 `)` 的缩进连同换行一起吃掉，
    Kotlin 编译报 "Expecting member declaration"，而字段回读却是"一致"的。
    """
    problems = []
    for cid in re.findall(r'id = "([a-z0-9]+)"', text):
        try:
            c_start, c_end = course_block(text, cid)
            s_start, s_end = sections_span(text, c_start, c_end)
        except SystemExit as exc:
            problems.append(f"{cid}: {exc}")
            continue
        indent = indent_of(text, s_start)
        head = text[s_start:s_start + len("sections = listOf(")]
        if head != "sections = listOf(":
            problems.append(f"{cid}: sections 语句头不对：{head!r}")
        tail = text[s_end - len(indent) - 2:s_end]
        if tail != f"\n{indent})":
            problems.append(f"{cid}: sections 收尾缩进不对，实际 {tail!r}，应为 \\n + {len(indent)} 空格 + ')'")
        first_nl = text.find("\n", s_start)
        first_line = text[first_nl + 1:text.find("\n", first_nl + 1)]
        if not first_line.startswith(indent + "    Section("):
            problems.append(f"{cid}: 第一个 Section 的缩进不对：{first_line[:40]!r}")
        # 块内除最后一行外，每一行的缩进都必须比 sections 语句更深——
        # 收尾括号缩进被吃掉时就是这一条能抓到。
        block = text[s_start:s_end].splitlines()
        for line in block[1:-1]:
            if not line.strip():
                continue
            lead = len(line) - len(line.lstrip())
            if lead <= len(indent):
                problems.append(f"{cid}: sections 块内有一行的缩进不深于语句本身：{line[:40]!r}")
    return problems


def verify(text: str, units_by_course: dict[str, list[dict]]) -> list[str]:
    """回读校验：写进去的内容必须与内容源逐字一致。"""
    parsed = EMIT.parse_kotlin_sections(text)
    problems = []
    for cid, units in units_by_course.items():
        got = parsed.get(cid, [])
        for i, u in enumerate(units):
            if i >= len(got):
                problems.append(f"{cid}#{u['section']}: Kotlin 里没有这一节")
                continue
            g = got[i]
            for key in ("label", "objective", "practice", "done", "teaching", "prepared", "preparedDone"):
                if (u.get(key, "") or "") != (g.get(key, "") or ""):
                    problems.append(f"{cid}#{u['section']}: {key} 不一致")
            if list(u.get("requires", [])) != list(g.get("requires", [])):
                problems.append(f"{cid}#{u['section']}: requires 不一致")
            if bool(u.get("needsBoard")) != bool(g.get("needsBoard")):
                problems.append(f"{cid}#{u['section']}: needsBoard 不一致")
            if bool(u.get("needsCredentials")) != bool(g.get("needsCredentials")):
                problems.append(f"{cid}#{u['section']}: needsCredentials 不一致")
    problems += check_layout(text)
    return problems


def self_test() -> int:
    TMP.mkdir(parents=True, exist_ok=True)
    units_by_course = EMIT.load_units()
    original = KOTLIN.read_text(encoding="utf-8")
    probe = TMP / "weekend-apply-self-test.kt"
    problems = 0

    # 正例：把副本写一遍，回读必须与内容源完全一致。
    probe.write_text(original, encoding="utf-8")
    updated = apply_to_text(probe.read_text(encoding="utf-8"), units_by_course)
    probe.write_text(updated, encoding="utf-8")
    good = probe.read_text(encoding="utf-8")
    errs = verify(good, units_by_course)
    if errs:
        problems += 1
        print("BAD 正例：写入后回读不一致")
        for e in errs[:5]:
            print("   ", e)
    else:
        print(f"OK  正例：{sum(len(v) for v in units_by_course.values())} 个单元写入后回读一致")

    # 反例：把副本里一节的正文改掉一个字，回读必须抓出来。
    broken = good
    first_cid = sorted(units_by_course)[0]
    needle = units_by_course[first_cid][0].get("teaching", "")[:12]
    if needle:
        broken = broken.replace(needle, needle[:-1] + "X", 1)
        errs = verify(broken, units_by_course)
        if errs:
            print(f"OK  反例：篡改一节正文后回读被抓出（{len(errs)} 项不一致）")
        else:
            problems += 1
            print("BAD 反例：篡改正文后回读没有报错")
    else:
        problems += 1
        print("BAD 反例：找不到可篡改的正文，跳过")

    # 反例二：内容源里多一个小节（Kotlin 没有对应节），必须报错而不是静默少写。
    ghost = dict(units_by_course)
    ghost["__ghost__"] = [{
        "course": "__ghost__", "section": 0, "label": "不存在的小节",
        "objective": "x", "practice": "x", "done": "x", "teaching": "t",
    }]
    try:
        apply_to_text(good, ghost)
        problems += 1
        print("BAD 反例二：内容源里多出未知课程时没有报错")
    except SystemExit as e:
        print(f"OK  反例二：未知课程被拒绝（{e}）")

    # 反例三：把 sections 的收尾括号缩进吃掉（真实发生过的故障）。
    # 字段回读此时**仍然一致**，只有排版检查能抓到——这正是要留这道反例的原因。
    eaten = good.replace("\n            )\n", "\n)\n", 1)
    errs = verify(eaten, units_by_course)
    if errs:
        print(f"OK  反例三：收尾括号缩进被吃掉后被抓出（{len(errs)} 项）")
    else:
        problems += 1
        print("BAD 反例三：收尾括号缩进被吃掉却没有报错")

    # 反例四：把 sections 语句头改坏，必须报错。
    head_broken = good.replace("sections = listOf(", "sections=listOf(", 1)
    errs = verify(head_broken, units_by_course)
    if errs:
        print(f"OK  反例四：sections 语句头被改坏后被抓出（{len(errs)} 项）")
    else:
        problems += 1
        print("BAD 反例四：sections 语句头被改坏却没有报错")

    # 反例五：把某个 Section 的收尾括号缩进吃掉，排版检查必须抓到。
    broken_sect = good.replace("\n                )\n", "\n)\n", 1)
    errs = verify(broken_sect, units_by_course)
    if errs:
        print(f"OK  反例五：Section 收尾缩进被吃掉后被抓出（{len(errs)} 项）")
    else:
        problems += 1
        print("BAD 反例五：Section 收尾缩进被吃掉却没有报错")

    probe.unlink(missing_ok=True)
    print(f"自测未通过项: {problems}")
    return 1 if problems else 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--self-test", action="store_true")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()
    if args.self_test:
        return self_test()

    units_by_course = EMIT.load_units()
    original = KOTLIN.read_text(encoding="utf-8")
    updated = apply_to_text(original, units_by_course)
    errs = verify(updated, units_by_course)
    if errs:
        print("回读校验失败，未写入：")
        for e in errs:
            print("   ", e)
        return 1
    if args.dry_run:
        print("dry-run：回读校验通过，未写文件")
        return 0
    backup = TMP / "WeekendCourses.kt.bak"
    backup.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(KOTLIN, backup)
    KOTLIN.write_text(updated, encoding="utf-8")
    print(f"已写入 {KOTLIN}（备份 {backup}）")
    print(f"单元数：{sum(len(v) for v in units_by_course.values())}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
