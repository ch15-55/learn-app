"""从内容源生成/校验 WeekendCourses.kt 里的周末单元定义。

为什么要有这个工具：周末单元的**教学正文**同时出现在两处——
  * `app/src/main/java/cn/yanxu/study/engine/WeekendCourses.kt`（App 材料正文）
  * `drafts/task-quizzes/_weekend_content/<course>.json`（题稿的范围依据）
两处必须逐字一致，否则会出现"材料讲的是 A、题卷考的是 B"。

用法：
    python drafts/task-quizzes/_weekend_emit_kotlin.py --emit   # 打印每个课程的 Section(...) 块
    python drafts/task-quizzes/_weekend_emit_kotlin.py --check   # 双向校验（不一致就退出码 1）
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONTENT = ROOT / "drafts" / "task-quizzes" / "_weekend_content"
KOTLIN = ROOT / "app" / "src" / "main" / "java" / "cn" / "yanxu" / "study" / "engine" / "WeekendCourses.kt"


def load_units() -> dict:
    units: dict[str, list[dict]] = {}
    for path in sorted(CONTENT.glob("*.json")):
        payload = json.loads(path.read_text(encoding="utf-8"))
        for unit in payload["units"]:
            units.setdefault(unit["course"], []).append(unit)
    for cid in units:
        units[cid].sort(key=lambda u: u["section"])
    return units


def kotlin_string(value: str) -> str:
    """把任意文本安全地写成 Kotlin 字符串字面量。

    必须转义的字符：反斜杠、双引号（结束字面量）、**美元符号**（Kotlin 字符串模板）、
    以及换行/制表符（Kotlin 普通字符串字面量不能跨行）。
    少转义任何一个，正文就会把 Kotlin 源码写坏——这是 2026-10-23 实际踩过的坑。
    """
    out = value.replace("\\", "\\\\").replace('"', '\\"')
    out = out.replace("$", "\\$")
    out = out.replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
    return '"' + out + '"'


def kotlin_unescape(raw: str) -> str:
    """把 Kotlin 字符串字面量的内容还原成原始文本（与 kotlin_string 互逆）。"""
    mapping = {"n": "\n", "r": "\r", "t": "\t", '"': '"', "\\": "\\", "$": "$"}
    out: list[str] = []
    i = 0
    while i < len(raw):
        c = raw[i]
        if c == "\\" and i + 1 < len(raw) and raw[i + 1] in mapping:
            out.append(mapping[raw[i + 1]])
            i += 2
            continue
        out.append(c)
        i += 1
    return "".join(out)


def emit_section(unit: dict) -> str:
    lines = ["                Section("]
    lines.append(f"                    {kotlin_string(unit['label'])},")
    lines.append(f"                    {kotlin_string(unit['objective'])},")
    lines.append(f"                    {kotlin_string(unit['practice'])},")
    lines.append(f"                    {kotlin_string(unit['done'])},")
    if unit.get("requires"):
        req = ", ".join(kotlin_string(r) for r in unit["requires"])
        lines.append(f"                    requires = listOf({req}),")
    if unit.get("needsBoard"):
        lines.append("                    needsBoard = true,")
    if unit.get("needsCredentials"):
        lines.append("                    needsCredentials = true,")
    if unit.get("teaching"):
        lines.append(f"                    content = {kotlin_string(unit['teaching'])},")
    if unit.get("prepared"):
        lines.append(f"                    prepared = {kotlin_string(unit['prepared'])},")
    if unit.get("preparedDone"):
        lines.append(f"                    preparedDone = {kotlin_string(unit['preparedDone'])},")
    lines.append("                )")
    return "\n".join(lines)


def parse_kotlin_sections(text: str) -> dict:
    """从 Kotlin 源里读出每个课程的 Section 列表（按括号配平扫描，不用正则切课程）。"""
    out: dict[str, list[dict]] = {}
    for cm in re.finditer(r'id = "([a-z0-9]+)"', text):
        cid = cm.group(1)
        # 往前找到 "Course("，往后按括号配平找到这一节的结尾
        head = text.rfind("Course(", 0, cm.start())
        if head < 0:
            continue
        i = text.index("(", head)
        depth = 0
        j = i
        while True:
            if text[j] == "(":
                depth += 1
            elif text[j] == ")":
                depth -= 1
                if depth == 0:
                    break
            j += 1
        body = text[i:j]
        if "sections = listOf(" not in body:
            continue
        sec_body = body[body.index("sections = listOf("):]
        sections = []
        for sm in re.finditer(r"Section\((.*?)\n(\s*)\)", sec_body, re.S):
            chunk = sm.group(1)
            strs = [kotlin_unescape(s) for s in re.findall(r'"((?:[^"\\]|\\.)*)"', chunk)]
            fields = {
                "label": strs[0] if strs else "",
                "objective": strs[1] if len(strs) > 1 else "",
                "practice": strs[2] if len(strs) > 2 else "",
                "done": strs[3] if len(strs) > 3 else "",
            }
            m = re.search(r"requires = listOf\((.*?)\)", chunk)
            fields["requires"] = re.findall(r'"([^"]*)"', m.group(1)) if m else []
            fields["needsBoard"] = "needsBoard = true" in chunk
            fields["needsCredentials"] = "needsCredentials = true" in chunk
            m = re.search(r'content = "((?:[^"\\]|\\.)*)"', chunk)
            fields["teaching"] = kotlin_unescape(m.group(1)) if m else ""
            m = re.search(r'prepared = "((?:[^"\\]|\\.)*)"', chunk)
            fields["prepared"] = kotlin_unescape(m.group(1)) if m else ""
            m = re.search(r'preparedDone = "((?:[^"\\]|\\.)*)"', chunk)
            fields["preparedDone"] = kotlin_unescape(m.group(1)) if m else ""
            sections.append(fields)
        out[cid] = sections
    return out


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--emit", action="store_true")
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
    units = load_units()
    if args.emit:
        for cid, us in units.items():
            print(f"// ===== {cid} =====")
            for u in us:
                print(emit_section(u))
            print()
        return 0

    text = KOTLIN.read_text(encoding="utf-8")
    kotlin = parse_kotlin_sections(text)
    problems = 0
    for cid, us in units.items():
        got = kotlin.get(cid, [])
        for i, u in enumerate(us):
            if i >= len(got):
                print(f"FAIL {cid}#{u['section']}: Kotlin 里没有这一节")
                problems += 1
                continue
            g = got[i]
            for key in ("label", "objective", "practice", "done", "teaching", "prepared", "preparedDone"):
                want = u.get(key, "") or ""
                have = g.get(key, "") or ""
                if want != have:
                    print(f"FAIL {cid}#{u['section']}: {key} 不一致")
                    print(f"     内容源: {want[:80]}")
                    print(f"     Kotlin: {have[:80]}")
                    problems += 1
            if list(u.get("requires", [])) != list(g.get("requires", [])):
                print(f"FAIL {cid}#{u['section']}: requires 不一致 {u.get('requires')} vs {g.get('requires')}")
                problems += 1
            if bool(u.get("needsBoard")) != bool(g.get("needsBoard")):
                print(f"FAIL {cid}#{u['section']}: needsBoard 不一致")
                problems += 1
            if bool(u.get("needsCredentials")) != bool(g.get("needsCredentials")):
                print(f"FAIL {cid}#{u['section']}: needsCredentials 不一致")
                problems += 1
    print(f"内容源单元数={sum(len(v) for v in units.values())} 不一致项={problems}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
