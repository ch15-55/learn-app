"""Scan phase-1 rewrite directives for substance.

A 待重写 verdict is only actionable if the directive says what to change.
Vague directives ("加强难度", "优化选项", "提高区分度") push the work back
onto the rewriter with no starting point.

    python tools/scan_rewrite_directives.py
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LEDGER = ROOT / "requirements" / "medium-plus-2026-10-21" / "ledger"

sys.stdout.reconfigure(encoding="utf-8")

VAGUE = (
    "加强难度", "提高难度", "优化选项", "优化干扰项", "提升区分度", "提高区分度",
    "更好一点", "再认真", "加以改进", "改进题目", "使得更好", "更合理",
)

# 具体的改写指令通常会包含这些要素之一。
CONCRETE = (
    "题干改为", "改为「", "改为\"", "保留 id", "四个选项", "干扰项", "正确项",
    "错项", "情境", "必须卡住", "卡住", "错因", "选项改为", "选项给出",
)


def main() -> None:
    total = 0
    vague = []
    short = []
    concrete = 0
    for path in sorted(LEDGER.glob("phase1-read-*.json")):
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except Exception as exc:  # noqa: BLE001
            print(f"跳过 {path.name}（写入中：{exc}）")
            continue
        for unit in data.get("units", []):
            if not isinstance(unit, dict):
                continue
            for question in unit.get("questions", []):
                if not isinstance(question, dict):
                    continue
                if question.get("status") not in {"待重写", "范围待核实"}:
                    continue
                total += 1
                directive = str(question.get("rewriteDirective") or "")
                if len(directive) < 40:
                    short.append((path.stem, question.get("id"), len(directive)))
                hit = [w for w in VAGUE if w in directive]
                if hit and not any(w in directive for w in CONCRETE):
                    vague.append((path.stem, question.get("id"), hit[0], directive[:90]))
                if any(w in directive for w in CONCRETE):
                    concrete += 1

    print(f"待重写/范围待核实的题：{total} 道")
    print(f"  含具体改写要素（题干/选项/干扰项/错因/情境…）：{concrete} 道 "
          f"({concrete * 100 // max(total, 1)}%)")
    print(f"  指令过短（<40 字）：{len(short)} 道")
    print(f"  只含空话、无具体要素：{len(vague)} 道")
    for item in vague[:15]:
        print(f"    [空话] {item[0]} / {item[1]} 「{item[2]}」 :: {item[3]}")
    for item in short[:15]:
        print(f"    [过短] {item[0]} / {item[1]}（{item[2]} 字）")


if __name__ == "__main__":
    main()
