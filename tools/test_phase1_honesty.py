"""Sanity check: the phase-1 honesty scan must actually reject real violations."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path("F:/学习app/tools")))
sys.stdout.reconfigure(encoding="utf-8")

from check_phase1_ledger import honesty_violations  # noqa: E402

MUST_CATCH = [
    "本班学生实测正确率为 62%，难度中等。",
    "该题区分度为 0.34，可以区分高分组与低分组。",
    "预计正确率在 0.7 左右，属于较难题。",
    "抽样调查显示本题区分度良好。",
    "改写后预计提分 3 分。",
    "难度系数 0.45，属于中等偏易。",
]
MUST_PASS = [
    "内容判断为中等，无考生样本，不给正确率。",
    "本题区分度好：必须先做分栏对比才能下结论。",
    "若把正确率由 40% 升到 75%，说明整体复盘有效（总正确率掩盖了分类差异）。",
    "二次正确率可量化复盘效果；无样本，非实测。",
    "干扰项「统一归为粗心」为一眼可排的荒谬项。",
    "把「ε 改成 0.0」列为改法，区分度自然提高。",
]

failures = 0
for text in MUST_CATCH:
    hits = honesty_violations(text)
    ok = bool(hits)
    print(f"[应拦下] {text}\n           -> {hits if hits else '未命中'}")
    if not ok:
        failures += 1
for text in MUST_PASS:
    hits = honesty_violations(text)
    ok = not hits
    print(f"[应放行] {text}\n           -> {hits if hits else '放行'}")
    if not ok:
        failures += 1

if failures:
    print(f"\n自测失败 {failures} 项")
    sys.exit(1)
print(f"\n自测通过：{len(MUST_CATCH)} 条违规全部拦下，{len(MUST_PASS)} 条合法表述全部放行")
