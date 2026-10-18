# -*- coding: utf-8 -*-
"""重排 curriculum.json 的 weeks[].days[].tasks[] 节点索引。

原生成器按 seq 线性取节点并在列表末尾截断：
    math[min(seq, 65)] / cs[min(seq-14, 47)] / english[min(seq//2, 14)]
导致数学从第 9 周起固定 math-066、英语从第 4 周起固定 english-143。
这里改成在整个 84 天区间上均匀铺开，任务的其他字段（分钟、步骤、标准）保持不变。
"""
import json, re, sys

P = r"F:\学习app\app\src\main\assets\curriculum.json"

def spread(seq, lo, hi, n):
    if n <= 1:
        return 0
    t = (seq - lo) / (hi - lo)
    return round(t * (n - 1))

def main():
    raw = open(P, encoding="utf-8").read()
    c = json.loads(raw)
    by = {}
    for n in c["nodes"]:
        by.setdefault(n["subjectId"], []).append(n)
    for s in by:
        by[s].sort(key=lambda n: n.get("order", 0))

    ranges = {
        "math": (0, 83),
        "english": (0, 83),
        "cpp": (0, 13),
        "cs": (14, 83),
    }

    before = {}
    for w in c["weeks"]:
        for d in w["days"]:
            for t in d["tasks"]:
                before.setdefault((w["week"], d["day"]), set()).add(t["nodeId"])

    changed = 0
    for w in c["weeks"]:
        for d in w["days"]:
            seq = (w["week"] - 1) * 7 + (d["day"] - 1)
            for t in d["tasks"]:
                node = next(n for n in c["nodes"] if n["id"] == t["nodeId"])
                subj = node["subjectId"]
                lo, hi = ranges[subj]
                idx = spread(seq, lo, hi, len(by[subj]))
                target = by[subj][idx]
                if target["id"] != t["nodeId"]:
                    changed += 1
                suffix = ""
                m = re.search(r"( · 微步骤\d+)$", t.get("title", ""))
                if m:
                    suffix = m.group(1)
                t["nodeId"] = target["id"]
                t["title"] = target["title"] + suffix
                t["objectives"] = target["objective"]
                t["practice"] = target["exercises"]

    open(P, "w", encoding="utf-8").write(json.dumps(c, ensure_ascii=False, indent=2) + "\n")
    print(f"changed tasks: {changed}")

    # 校验
    import collections
    for w in c["weeks"][-3:]:
        ids = [t["nodeId"] for d in w["days"] for t in d["tasks"]]
        cnt = collections.Counter(ids)
        print(f"week {w['week']}: tasks={len(ids)} distinct={len(cnt)} maxRepeat={cnt.most_common(1)[0][1]}")
    total_days = sum(len(w["days"]) for w in c["weeks"])
    total_tasks = sum(len(d["tasks"]) for w in c["weeks"] for d in w["days"])
    print(f"weeks={len(c['weeks'])} days={total_days} tasks={total_tasks} nodes={len(c['nodes'])}")

if __name__ == "__main__":
    main()
