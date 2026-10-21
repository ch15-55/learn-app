# -*- coding: utf-8 -*-
"""Generate known-defect handoff JSON for App line.

Compares source `drafts/quiz-rework/*.json` against formal asset
`app/src/main/assets/task_quizzes.json` for the 26 candidates in
`tools/check_live_asset_defects.py:KNOWN`.

Output: `build/p2r00/known-defect-handoff.json`. The center writes to this
file only; never touches the assets. App line consumes.
"""
import json
import sys
import hashlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.stdout.reconfigure(encoding="utf-8")

ASSET = ROOT / "app" / "src" / "main" / "assets" / "task_quizzes.json"
OUT = ROOT / "build" / "p2r00" / "known-defect-handoff.json"

PRIORITY = [
    ("cs-128", "a3"), ("cs-128", "a1"), ("cs-128", "c3"),
    ("cs-119", "q1"), ("cs-119", "q2"),
    ("cs-094", "q1"),
    ("math-051", "a3"), ("math-016", "c3"),
    ("math-014", "q3"),
    ("math-039", "a3"), ("math-039", "c2"), ("math-039", "c3"),
    ("math-064", "q1"),
    ("math-060", "c2"), ("math-052", "q1"),
    ("math-030", "q1"), ("math-030", "q2"),
    ("cs-090", "a1"), ("cs-116", "a2"),
    ("cs-103", "c2"), ("cs-113", "q3"),
    ("cpp-076", "q1"), ("cpp-076", "q2"),
    ("cpp-076", "a1"), ("cpp-076", "q3"),
    ("math-053", "a2"),
]


def node_subject(node: str) -> str:
    if node.startswith("cs-"):
        return "cs"
    if node.startswith("math-"):
        return "math"
    if node.startswith("cpp-"):
        return "cpp"
    return "other"


def sha(q):
    if q is None:
        return None
    payload = json.dumps(q, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def fetch_source(node, suf):
    sub = node_subject(node)
    p = ROOT / "drafts" / "quiz-rework" / sub / f"{node}.json"
    if not p.exists():
        return None, p
    d = json.loads(p.read_text(encoding="utf-8"))
    for q in d.get("questions", []):
        if str(q.get("id", "")).endswith("-" + suf):
            return q, p
    return None, p


def fetch_asset(node, suf, nodes):
    val = nodes.get(node)
    if isinstance(val, list):
        for q in val:
            if str(q.get("id", "")).endswith("-" + suf):
                return q
        return None
    if isinstance(val, dict):
        for q in val.get("questions", []):
            if str(q.get("id", "")).endswith("-" + suf):
                return q
    return None


def main():
    nodes = json.loads(ASSET.read_text(encoding="utf-8")).get("nodes", {})
    results = []
    for node, suf in PRIORITY:
        src_q, src_path = fetch_source(node, suf)
        asset_q = fetch_asset(node, suf, nodes)
        row = {
            "nodeId": node,
            "suffix": suf,
            "sourcePath": str(src_path.relative_to(ROOT)) if isinstance(src_path, Path) else None,
            "sourceId": src_q.get("id") if src_q else None,
            "sourceAnswers": src_q.get("answers") if src_q else None,
            "sourceDifficulty": src_q.get("difficulty") if src_q else None,
            "sourceHash": sha(src_q),
        }
        if src_q:
            row["sourceOptions"] = src_q.get("options")
            row["sourcePrompt"] = src_q.get("prompt", "")
        row["assetAnswers"] = asset_q.get("answers") if asset_q else None
        row["assetDifficulty"] = asset_q.get("difficulty") if asset_q else None
        row["assetHash"] = sha(asset_q)
        results.append(row)

    out = {
        "name": "已知缺陷对账 — 给 App 线修正式 assets 用",
        "note": ("本表对账 `drafts/quiz-rework/*.json` 与 "
                 "`app/src/main/assets/task_quizzes.json` 的 26 项 KNOWN 题目。"
                 "中心只改源稿；本表交给 App 线消费。"),
        "policy": {
            "thisLine": "题目线仅改源稿、不动正式 assets、不构建 APK",
            "appLine": "App 线在阶段二 50/50 完成 + H-0 重建时同步本表",
            "synced": "True = 源稿已修改；False = 源稿正确仅资产陈旧",
        },
        "nowFixes": [
            {
                "nodeId": "cs-128", "suffix": "a3",
                "answer": "0", "correctOption": "A 的 MAC 地址",
                "indepVerdict": "源 answers=[1]、资产 answers=[1] 均错。问「A 发往 G 时该帧的源 MAC」，"
                                "因 A 与 S 跨网段、源 MAC 是 A 自己的网卡 = 选项 0。",
                "sourceHashAfter": results[0]["sourceHash"],
            },
        ],
        "defects": results,
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"已写出 {OUT}: {len(results)} 行对账")


if __name__ == "__main__":
    main()
