# -*- coding: utf-8 -*-
"""批次 NET：cs-118 两个任务题稿自查脚本（依据 COMMON-RULES.md「自查」一节）"""
import json, re, sys

PY = sys.executable
BASE = "F:/学习app/drafts/task-quizzes"
TASKS = [
    {
        "dir": f"{BASE}/r6-2026-10-20-cs-118",
        "taskId": "r6:2026-10-20:cs-118:理解",
        "assessmentId": "assess-r6-2026-10-20-cs-118-v1",
        "nodeId": "cs-118",
        "date": "2026-10-20",
        "minutes": 60,
        "fingerprint": "b5b56519c9eb",
        "maxMinutes": 7.5,
    },
    {
        "dir": f"{BASE}/r6-2026-10-21-cs-118",
        "taskId": "r6:2026-10-21:cs-118:理解",
        "assessmentId": "assess-r6-2026-10-21-cs-118-v1",
        "nodeId": "cs-118",
        "date": "2026-10-21",
        "minutes": 60,
        "fingerprint": "27ea10128841",
        "maxMinutes": 7.5,
    },
]
CORE_GOALS = ["G1", "G2", "G3", "G4", "G5"]
FUSION_PHRASE = "无已学证据；本稿为预写稿，前序同日节点任务尚未确认完成，不能当作已学"

failures = []
def check(cond, msg):
    if not cond:
        failures.append(msg)

for t in TASKS:
    d = t["dir"]; nodeId = t["nodeId"]; date = t["date"]
    # ---------- questions.json ----------
    with open(f"{d}/questions.json", encoding="utf-8") as f:
        q = json.load(f)
    check(q["taskId"] == t["taskId"], f"{d} questions.taskId 不符")
    check(q["assessmentId"] == t["assessmentId"], f"{d} questions.assessmentId 不符")
    check(q["nodeId"] == nodeId, f"{d} questions.nodeId 不符")
    qs = q["questions"]
    check(len(qs) == 5, f"{d} 题目数 != 5")
    ids = [x["id"] for x in qs]
    check(len(set(ids)) == 5, f"{d} 题目 id 不唯一")
    for i, x in enumerate(qs, 1):
        check(x["id"] == f"r6-{date}-{nodeId}-q{i}", f"{d} id 命名不规范: {x['id']}")
        check(set(x.keys()) == {"id", "prompt", "options", "answers", "explanation", "materials"},
              f"{d} {x['id']} 字段集合错误: {sorted(x.keys())}")
        for k in ("prompt", "options", "answers", "explanation"):
            check(x[k], f"{d} {x['id']} 字段 {k} 为空")
        check(len(x["options"]) == 4, f"{d} {x['id']} 选项数 != 4")
        check(len(set(x["options"])) == 4, f"{d} {x['id']} 选项不互异")
        a = x["answers"]
        check(isinstance(a, list) and len(a) >= 1, f"{d} {x['id']} answers 为空")
        check(len(set(a)) == len(a), f"{d} {x['id']} answers 有重复")
        check(all(isinstance(v, int) and 0 <= v <= 3 for v in a), f"{d} {x['id']} answers 含非 0-3 整数")
        check(x["materials"] is None, f"{d} {x['id']} materials 应为 null（非阅读题）")
        check(not re.search(r"以上皆是|以上皆非", x["prompt"]), f"{d} {x['id']} 出现禁用问法")
        # 解析四要素粗检：每个错误选项的具体错因 + 复习定位
        check("复习定位" in x["explanation"], f"{d} {x['id']} 解析缺少复习定位")
        wrong = [v for v in range(4) if v not in a]
        check(all(f"选项 {v}" in x["explanation"] for v in wrong),
              f"{d} {x['id']} 解析未逐一覆盖错误选项 {wrong}")
    # ---------- manifest.json ----------
    with open(f"{d}/manifest.json", encoding="utf-8") as f:
        m = json.load(f)
    check(m["taskId"] == t["taskId"] and m["assessmentId"] == t["assessmentId"] and m["nodeId"] == nodeId,
          f"{d} manifest 与 questions 的 taskId/assessmentId/nodeId 不一致")
    check(m["scope"]["fingerprint"] == t["fingerprint"], f"{d} scope.fingerprint 与 task-index 不符")
    check(m["scope"]["taskDate"] == date and m["scope"]["taskMinutes"] == t["minutes"], f"{d} scope 任务日期/分钟不符")
    check(3 <= len(m["coreGoals"]) <= 5, f"{d} coreGoals 数量不在 3-5")
    check([g["id"] for g in m["coreGoals"]] == CORE_GOALS, f"{d} coreGoals 与批次统一清单不一致")
    mq = m["questions"]
    check(len(mq) == 5, f"{d} manifest.questions 数量 != 5")
    check({x["id"] for x in mq} == set(ids), f"{d} manifest 与 questions 的 id 集合不一致")
    total = 0.0
    covered = set()
    for x, qq in zip(mq, qs):
        na = len(qq["answers"])
        check(x["type"] == ("单选" if na == 1 else "多选"), f"{d} {x['id']} type 与答案数不符")
        check(na == 1 or 2 <= na <= 3, f"{d} {x['id']} 答案数 {na} 非法")
        check(isinstance(x["estimatedMinutes"], (int, float)) and x["estimatedMinutes"] > 0,
              f"{d} {x['id']} estimatedMinutes 非法")
        total += x["estimatedMinutes"]
        check(x["fusedOldKnowledge"] == [] and x["oldKnowledgeEvidence"] == [],
              f"{d} {x['id']} 融合字段应为空数组")
        check(FUSION_PHRASE in x["fusionReason"], f"{d} {x['id']} fusionReason 缺少规定表述")
        covered.update(x["currentGoals"])
    check(abs(total - m["totalEstimatedMinutes"]) < 1e-9,
          f"{d} 逐题用时合计 {total} != totalEstimatedMinutes {m['totalEstimatedMinutes']}")
    check(total <= t["maxMinutes"], f"{d} 总用时 {total} 超过上限 {t['maxMinutes']}")
    check(covered == set(CORE_GOALS), f"{d} 核心目标未全覆盖: 缺 {set(CORE_GOALS) - covered}")
    check(m.get("prewritten") is True, f"{d} 缺少 prewritten=true")
    check("prewrittenNote" in m and m["prewrittenNote"], f"{d} 缺少 prewrittenNote")
    check(m["book"]["pageNumbers"] is None and m["book"]["pageNote"], f"{d} book 页码未按规范留空")
    check(m["book"]["verified"] is False, f"{d} book.verified 应为 false")
    check(m["source"]["type"] == "自编", f"{d} source.type 应为自编")
    check(set(m["binding"].keys()) == {"retakeRule", "optionShuffleRule", "revisionRule", "historyRule"},
          f"{d} binding 四条规则不齐全")
    # ---------- review.md ----------
    with open(f"{d}/review.md", encoding="utf-8") as f:
        rv = f.read()
    check(len([ln for ln in rv.splitlines() if ln.startswith("| q")]) >= 5, f"{d} review 题目表格行不足 5")
    for kw in ("覆盖情况", "未覆盖内容及理由", "未学概念检查", "不必要计算与歧义检查", "融合说明"):
        check(kw in rv, f"{d} review 缺少「{kw}」")
    check("预写稿 + 无已学证据，零融合" in rv, f"{d} review 融合说明缺少规定表述")
    print(f"[OK-checked] {d}: 5题, 用时 {total}, 目标覆盖 {sorted(covered)}")

# ---------- 跨日不重复 ----------
q20 = json.load(open(f"{BASE}/r6-2026-10-20-cs-118/questions.json", encoding="utf-8"))
q21 = json.load(open(f"{BASE}/r6-2026-10-21-cs-118/questions.json", encoding="utf-8"))
p20 = [x["prompt"] for x in q20["questions"]]
p21 = [x["prompt"] for x in q21["questions"]]
check(not (set(p20) & set(p21)), "两天题干重复")
o20 = [o for x in q20["questions"] for o in x["options"]]
o21 = [o for x in q21["questions"] for o in x["options"]]
dup_opts = set(o20) & set(o21)
check(not dup_opts, f"两天选项重复: {dup_opts}")
e20 = [x["explanation"] for x in q20["questions"]]
e21 = [x["explanation"] for x in q21["questions"]]
check(not (set(e20) & set(e21)), "两天解析重复")

print("=" * 60)
if failures:
    print(f"FAIL：{len(failures)} 项未通过")
    for f in failures:
        print(" -", f)
    sys.exit(1)
print("PASS：两个任务全部断言通过")
