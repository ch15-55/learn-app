# -*- coding: utf-8 -*-
"""按 COMMON-RULES.md「自查」一节，对批次 CO 的 4 个 cs-097 任务逐项断言。"""
import json, re, sys, io

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding="utf-8")

BASE = "F:/学习app/drafts/task-quizzes"
INDEX = "F:/学习app/drafts/_authoring-briefs/task-index.json"

TASKS = [
    {"taskId": "r6:2026-10-19:cs-097:理解", "dir": "r6-2026-10-19-cs-097",
     "date": "2026-10-19", "minutes": 60, "cap": 7.5, "fp": "3c3bb7832b1e", "exercises": 8},
    {"taskId": "r6:2026-10-22:cs-097:理解", "dir": "r6-2026-10-22-cs-097",
     "date": "2026-10-22", "minutes": 30, "cap": 6.0, "fp": "fde43d02118c", "exercises": 4},
    {"taskId": "r6:2026-10-23:cs-097:理解", "dir": "r6-2026-10-23-cs-097",
     "date": "2026-10-23", "minutes": 50, "cap": 7.0, "fp": "a7510224ff03", "exercises": 7},
    {"taskId": "r6:2026-10-24:cs-097:理解", "dir": "r6-2026-10-24-cs-097",
     "date": "2026-10-24", "minutes": 45, "cap": 7.0, "fp": "30fd0ab929ae", "exercises": 6},
]

FORBIDDEN = ["CPI", "时钟周期", "主频", "CPU执行时间", "执行时间"]

errors = []
def check(cond, msg):
    if not cond:
        errors.append(msg)

with open(INDEX, encoding="utf-8") as f:
    index = json.load(f)
idx = {t["taskId"]: t for t in index}

all_prompts = {}
# 参照：同节点 10-18 题稿（避免跨任务重复）
with open(f"{BASE}/r6-2026-10-18-cs-097/questions.json", encoding="utf-8") as f:
    for q in json.load(f)["questions"]:
        all_prompts[q["prompt"].strip()] = "r6-2026-10-18-cs-097"

for t in TASKS:
    d, tid = t["dir"], t["taskId"]
    qpath, mpath, rpath = f"{BASE}/{d}/questions.json", f"{BASE}/{d}/manifest.json", f"{BASE}/{d}/review.md"
    with open(qpath, encoding="utf-8") as f:
        qj = json.load(f)
    with open(mpath, encoding="utf-8") as f:
        mj = json.load(f)
    with open(rpath, encoding="utf-8") as f:
        review = f.read()

    # ---- questions.json ----
    check(qj.get("taskId") == tid, f"{tid}: questions.taskId 不一致")
    check(qj.get("nodeId") == "cs-097", f"{tid}: nodeId 应为 cs-097")
    qs = qj["questions"]
    check(len(qs) == 5, f"{tid}: 题目数={len(qs)}，应为 5")
    ids = [q["id"] for q in qs]
    check(len(set(ids)) == 5, f"{tid}: 题目 id 不唯一")
    for n, q in enumerate(qs, 1):
        expect_id = f"r6-{t['date']}-cs-097-q{n}"
        check(q["id"] == expect_id, f"{tid}: 第{n}题 id={q['id']}，应为 {expect_id}")
        check(set(q.keys()) == {"id", "prompt", "options", "answers", "explanation", "materials"},
              f"{tid} {q['id']}: 字段集合={sorted(q.keys())}")
        for k in ("id", "prompt", "options", "answers", "explanation"):
            check(bool(q[k]), f"{tid} {q['id']}: 字段 {k} 为空")
        check(q["materials"] is None, f"{tid} {q['id']}: materials 应为 null")
        check(len(q["options"]) == 4, f"{tid} {q['id']}: 选项数={len(q['options'])}")
        check(len(set(q["options"])) == 4, f"{tid} {q['id']}: 选项存在重复")
        for o in q["options"]:
            check("以上皆是" not in o and "以上皆非" not in o, f"{tid} {q['id']}: 出现「以上皆是/皆非」")
        ans = q["answers"]
        check(isinstance(ans, list) and len(ans) >= 1, f"{tid} {q['id']}: answers 为空")
        check(len(set(ans)) == len(ans), f"{tid} {q['id']}: answers 有重复下标")
        check(all(isinstance(a, int) and 0 <= a <= 3 for a in ans), f"{tid} {q['id']}: answers 含非 0-3 整数")
        n_single, n_multi = 0, 0
        if len(ans) == 1:
            n_single = 1
        elif 2 <= len(ans) <= 3:
            n_multi = 1
        else:
            errors.append(f"{tid} {q['id']}: 答案数={len(ans)}，超出 1-3")
        # manifest 中逐题 type 与答案数一致
        mq = next(x for x in mj["questions"] if x["id"] == q["id"])
        expect_type = "单选" if n_single else "多选"
        check(mq["type"] == expect_type, f"{tid} {q['id']}: manifest type={mq['type']} 与答案数不符")
        # 范围划界：题干/选项/解析不得出现 1.3 性能指标内容
        text = q["prompt"] + "".join(q["options"]) + q["explanation"]
        for w in FORBIDDEN:
            check(w not in text, f"{tid} {q['id']}: 出现越界词汇「{w}」")
        # 跨任务题目不重复
        check(q["prompt"].strip() not in all_prompts, f"{tid} {q['id']}: 题干与 {all_prompts.get(q['prompt'].strip())} 重复")
        all_prompts[q["prompt"].strip()] = tid

    # ---- manifest.json ----
    check(mj["taskId"] == tid, f"{tid}: manifest.taskId 不一致")
    check(mj["assessmentId"] == qj["assessmentId"] == f"assess-r6-{t['date']}-cs-097-v1",
          f"{tid}: assessmentId 不规范")
    check(mj["nodeId"] == "cs-097", f"{tid}: manifest.nodeId 不一致")
    check(mj["scope"]["fingerprint"] == t["fp"] == idx[tid]["fingerprint"], f"{tid}: fingerprint 与 task-index 不一致")
    check(mj["scope"]["taskDate"] == t["date"] and mj["scope"]["taskMinutes"] == t["minutes"],
          f"{tid}: scope 日期/分钟与索引不一致")
    check(3 <= len(mj["coreGoals"]) <= 5, f"{tid}: coreGoals 数量={len(mj['coreGoals'])}")
    goal_ids = {g["id"] for g in mj["coreGoals"]}
    check(goal_ids == {"G1", "G2", "G3", "G4", "G5"}, f"{tid}: coreGoals 标识={goal_ids}")
    covered = set()
    for mq in mj["questions"]:
        check(mq["fusedOldKnowledge"] == [] and mq["oldKnowledgeEvidence"] == [],
              f"{tid} {mq['id']}: 旧知识字段应为空数组")
        check("无已学证据" in mq["fusionReason"] and "预写稿" in mq["fusionReason"],
              f"{tid} {mq['id']}: fusionReason 不符合规范措辞")
        covered |= set(mq["currentGoals"])
        check(set(mq["currentGoals"]) <= goal_ids, f"{tid} {mq['id']}: currentGoals 越界")
    check(covered == goal_ids, f"{tid}: 核心目标覆盖不全，缺 {goal_ids - covered}")
    total = sum(mq["estimatedMinutes"] for mq in mj["questions"])
    check(abs(total - mj["totalEstimatedMinutes"]) < 1e-9,
          f"{tid}: 逐题用时和={total} 与 totalEstimatedMinutes={mj['totalEstimatedMinutes']} 不符")
    check(total <= t["cap"], f"{tid}: 总用时 {total} 超过上限 {t['cap']}")
    check(mj.get("prewritten") is True, f"{tid}: 缺 prewritten=true")
    check(mj.get("prewrittenNote", "").find("预写稿") >= 0, f"{tid}: prewrittenNote 不合规")
    check(len(mj["binding"]) == 4, f"{tid}: binding 规则数={len(mj['binding'])}")
    check({mq["id"] for mq in mj["questions"]} == set(ids), f"{tid}: manifest 与 questions 的 id 集合不一致")
    check(mj["book"]["pageNumbers"] is None and bool(mj["book"].get("pageNote")), f"{tid}: 页码未按规范留空")
    check(mj["source"]["type"] == "自编", f"{tid}: source.type 应为自编")
    check(f"只做{t['exercises']}道" in mj["book"]["exercisesScope"], f"{tid}: exercisesScope 题量不符（应 {t['exercises']} 道）")

    # ---- review.md ----
    q_rows = [ln for ln in review.splitlines() if ln.strip().startswith("| q")]
    check(len(q_rows) >= 5, f"{tid}: review.md 题目表格行数={len(q_rows)}")
    for kw in ("覆盖情况", "未覆盖", "未学概念检查", "融合说明", "预写稿", "零融合"):
        check(kw in review, f"{tid}: review.md 缺少「{kw}」")

    print(f"[OK] {tid}: 5题（{[('单选' if len(q['answers'])==1 else '多选') for q in qs]}），"
          f"总用时 {total} 分钟（上限 {t['cap']}），覆盖 {sorted(covered)}")

if errors:
    print("\n自查未通过：")
    for e in errors:
        print(" -", e)
    sys.exit(1)
print("\n全部 4 个任务自查通过。")
