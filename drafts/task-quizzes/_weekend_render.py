"""周末拓展课题稿三件套渲染器（37 个单元共用）。

输入：`drafts/task-quizzes/_weekend_content/<course>.json`（每单元一份，含 5 题正文与元数据）。
输出：`drafts/task-quizzes/h6-weekend-<course>-<section>/{questions.json,manifest.json,review.md}`。

渲染只做**格式与算术**，不生成题目内容：
- 题号、assessmentId、任务号按单元身份推导，避免手抄出错；
- `scope.fingerprint` = sha256(taskId + "\n" + 材料模板) 的前 12 位，用脚本算，不手写；
- manifest / review 的字段与 `drafts/task-quizzes/AUTHORING-H6.md` 的三件套基准一致。

用法：
    python drafts/task-quizzes/_weekend_render.py --check      # 只做正例自检 + 反例夹具
    python drafts/task-quizzes/_weekend_render.py --write      # 渲染全部单元
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DRAFTS = ROOT / "drafts" / "task-quizzes"
CONTENT = DRAFTS / "_weekend_content"
POSITIONAL = re.compile(r"选项\s*[0-3一二三四A-D]|第\s*[0-3一二三四]\s*(?:个)?选项")
BANNED = re.compile(r"以上(?:皆是|皆非|都对|都不对|均对)")
CROSS_REF = re.compile(r"上一题|本题第\s*\d+\s*题|与上题相同|上一小题")


def unit_id(course: str, section: int) -> str:
    return f"weekend-{course}#{section}#0"


def node_id(course: str) -> str:
    return f"weekend-{course}"


def safe_dir(course: str, section: int) -> str:
    return f"h6-weekend-{course}-{section}"


def material_template(content: dict) -> str:
    """周末单元材料模板：与 WeekendCourses.material 的稳定部分一致（不含随状态变化的行）。"""
    lines = [
        f"书籍：{content['book']}",
        f"小步序号：{content['section'] + 1}",
        f"章节：周末拓展 → {content['courseName']}",
        f"今天只读：{content['objective']}",
        f"教学正文：{content['teaching']}",
        f"今天只做：{content['practice']}",
        f"完成判据：{content['done']}",
        "收尾：完成对应5题小测；时间到了可以停，不追加整章任务。",
        "轮次：拓展",
        f"单元：{content['unitId']}",
        f"学习线：{content['course']}",
        f"小节：{content['label']}",
        f"范围：{content['label']} · 第1/1步",
        f"依赖：{content['depends']}",
        f"学习目标：{content['objective']}",
        f"绑定：task-quiz:h6:{content['unitId']}",
    ]
    if content.get("environmentNote"):
        lines.append(f"环境依赖：{content['environmentNote']}")
    return "\n".join(lines)


def fingerprint(task_id: str, material: str) -> str:
    raw = (task_id + "\n" + material).encode("utf-8")
    return hashlib.sha256(raw).hexdigest()[:12]


def render_unit(content: dict) -> tuple[dict, dict, str]:
    course = content["course"]
    section = content["section"]
    unit = content["unitId"]
    task_id = f"h6:{unit}"
    assessment = f"assess-h6-weekend-{course}-{section}-v1"
    material = material_template(content)
    fp = fingerprint(task_id, material)

    questions = []
    for i, q in enumerate(content["questions"], start=1):
        questions.append({
            "id": f"{safe_dir(course, section)}-q{i}",
            "prompt": q["prompt"],
            "options": list(q["options"]),
            "answers": list(q["answers"]),
            "explanation": q["explanation"],
            "materials": None,
        })

    questions_doc = {
        "taskId": task_id,
        "assessmentId": assessment,
        "nodeId": node_id(course),
        "questions": questions,
    }

    total_minutes = round(sum(float(q["minutes"]) for q in content["questions"]), 1)
    manifest_questions = []
    for i, q in enumerate(content["questions"], start=1):
        manifest_questions.append({
            "id": f"{safe_dir(course, section)}-q{i}",
            "type": q["type"],
            "mode": q["mode"],
            "currentGoals": list(q["goals"]),
            "fusedOldKnowledge": [],
            "oldKnowledgeEvidence": [],
            "fusionReason": (
                "未融合：周末拓展课是 2.0.21 新增的独立学习线，没有任何已学记录、掌握度或历史作答可援引；"
                "按规范缺少可用旧知识时只围绕当前知识编满 5 题，不把预测中的前置当作已学。"
            ),
            "difficulty": int(q["difficulty"]),
            "estimatedMinutes": float(q["minutes"]),
        })

    manifest = {
        "format": "yanxu-task-quiz-draft",
        "version": 1,
        "taskId": task_id,
        "assessmentId": assessment,
        "nodeId": node_id(course),
        "revision": 1,
        "revisionNote": content["revisionNote"],
        "scope": {
            "fingerprint": fp,
            "scopeVersion": "v1",
            "taskDate": "",
            "taskMinutes": content["minutes"],
            "taskKind": "基础",
            "taskDifficulty": 2,
            "kindNote": (
                "周末拓展单元在 App 里的轮次字段写的是「拓展」（计划页筛选按它分），"
                "但内容范围解析（TaskScopes.roundOf）只认 基础 / 二轮 / 二轮巩固，"
                "而目录匹配要求 paper.kind 与范围轮次一致；因此这里的卷按范围实际使用的「基础」登记。"
            ),
            "fingerprintInput": (
                "taskId + 换行 + 周末单元材料模板全文；周末单元的落位日期由用户进度决定，"
                "材料里随状态变化的「预测依赖」与「时段说明」不参与指纹，因此同一份稿在任意落位日期都成立"
            ),
            "dateNote": (
                "周末拓展单元每周六/周日各推进一小节，具体落位日期随用户真实完成进度变化，"
                "本稿按单元身份（周末-<课程>#<小节>#0）编写，与落位日期无关"
            ),
        },
        "book": {
            "title": content["book"],
            "volume": content["courseName"],
            "editionNote": content["editionNote"],
            "chapter": f"周末拓展 → {content['courseName']}",
            "section": f"「{content['label']}」小节",
            "exercisesScope": content["exercisesScope"],
            "verified": False,
            "pageNumbers": None,
            "pageNote": "周末拓展课不使用纸书页码；本稿为自编讲义，未核实任何教材版次与页码，不编页码/题号",
        },
        "coreGoals": [{"id": gid, "text": text} for gid, text in content["goals"]],
        "questions": manifest_questions,
        "totalEstimatedMinutes": total_minutes,
        "source": {
            "type": "自编",
            "basis": content["sourceBasis"],
            "materials": None,
        },
        "independentReview": {
            "method": content["reviewMethod"],
            "result": content["reviewResult"],
            "unverifiedFacts": content["unverifiedFacts"],
        },
        "prewritten": True,
        "prewrittenNote": (
            "周末拓展单元的预写稿：落位日期随进度变化，但单元身份与材料范围固定；"
            "当日实际范围如与本单元材料不一致，须更新 scope.fingerprint 与 revision 后再用"
        ),
        "binding": {
            "retakeRule": "同一任务重做为新 attempt，仍用本 assessment 原5题，不算新首测",
            "optionShuffleRule": "若接入方打乱选项，须保存本次选项快照与选择身份，answers 下标按快照换算",
            "revisionRule": "仅改落位日期且范围未变不另写题稿；单元材料、小节、目标改变时更新 scope.fingerprint 与 revision，不静默复用",
            "historyRule": "纠正事实错误时保留修订关系，不篡改历史作答中的旧题快照",
        },
    }
    review = render_review(content, total_minutes, fp, assessment)
    return questions_doc, manifest, review


def render_review(content: dict, total_minutes: float, fp: str, assessment: str) -> str:
    lines = [
        f"# 审核：h6:{content['unitId']}",
        "",
        f"- **任务**：周末拓展 → {content['courseName']} · 「{content['label']}」小节"
        f"（难度2，{content['minutes']}分钟，状态：未开始）",
        f"- **实际内容**：{content['teaching']}",
        f"- **5题总预计用时**：{total_minutes} 分钟（"
        + " + ".join(str(q["minutes"]) for q in content["questions"]) + "），计入任务时间",
        f"- **assessmentId**：{assessment}（修订号 1，范围指纹 {fp}）",
        f"- **本版说明**：{content['revisionNote']}",
        "",
        "| 题号 | 当前核心目标 | 融合旧知识 | 旧知识已学证据 | 解题为何需要当前知识 | 答案及校验 |",
        "|---|---|---|---|---|---|",
    ]
    for i, q in enumerate(content["questions"], start=1):
        lines.append(
            f"| q{i} | {'/'.join(q['goals'])} {q['mode']} | 无 | 无（周末线无任何已学记录） | "
            f"{q['needs']} | 答案 {q['answers']}；{q['check']} |"
        )
    lines += [
        "",
        "## 覆盖情况",
        "",
    ]
    lines += [f"- {g}：{t}" for g, t in content["coverage"]]
    lines += [
        "",
        "## 未覆盖内容及理由",
        "",
    ]
    lines += [f"- {item}" for item in content["notCovered"]]
    lines += [
        "",
        "## 未学概念检查",
        "",
        content["newConceptCheck"],
        "",
        "## 不必要计算与歧义检查",
        "",
        content["ambiguityCheck"],
        "",
        "## 融合说明",
        "",
        content["fusionNote"],
        "",
    ]
    return "\n".join(lines)


def structural_errors(content: dict, questions_doc: dict, manifest: dict, review: str) -> list[str]:
    """结构自检：题数、字段、答案合法、解析格式、指纹、时长、单元身份、禁止项。"""
    errs = []
    qs = questions_doc["questions"]
    # 单元身份：内容自称的单元必须等于按课程与小节推导出来的身份，且与任务号、节点一致。
    expect_unit = unit_id(content["course"], content["section"])
    if content["unitId"] != expect_unit:
        errs.append(f"单元身份应为 {expect_unit}，实际 {content['unitId']}")
    if questions_doc["taskId"] != f"h6:{expect_unit}":
        errs.append("任务号与单元身份不一致")
    if questions_doc["nodeId"] != node_id(content["course"]):
        errs.append("节点身份与课程不一致")
    if len(qs) != 5:
        errs.append(f"不是 5 题：{len(qs)}")
    ids = [q["id"] for q in qs]
    if len(set(ids)) != 5:
        errs.append("题号重复")
    if manifest["taskId"] != questions_doc["taskId"] or manifest["nodeId"] != questions_doc["nodeId"]:
        errs.append("清单与题稿身份不一致")
    if manifest["assessmentId"] != questions_doc["assessmentId"]:
        errs.append("卷身份不一致")
    total = 0.0
    for i, q in enumerate(qs):
        total += float(manifest["questions"][i]["estimatedMinutes"])
        if len(q["options"]) != 4 or len(set(q["options"])) != 4:
            errs.append(f"q{i+1} 不是四个互异选项")
        if any(not str(o).strip() for o in q["options"]):
            errs.append(f"q{i+1} 有空选项")
        if not q["answers"] or len(set(q["answers"])) != len(q["answers"]):
            errs.append(f"q{i+1} 答案不合法")
        if any((not isinstance(a, int)) or a < 0 or a > 3 for a in q["answers"]):
            errs.append(f"q{i+1} 答案越界")
        mq = manifest["questions"][i]
        if mq["id"] != q["id"]:
            errs.append(f"q{i+1} 题号与清单漂移")
        if mq["difficulty"] not in (2, 3):
            errs.append(f"q{i+1} 难度 {mq['difficulty']} 不在 {{2,3}}")
        if mq["type"] == "单选" and len(q["answers"]) != 1:
            errs.append(f"q{i+1} 单选但答案数 {len(q['answers'])}")
        if mq["type"] == "多选" and not (2 <= len(q["answers"]) <= 3):
            errs.append(f"q{i+1} 多选但答案数 {len(q['answers'])}")
        if POSITIONAL.search(q["explanation"]):
            errs.append(f"q{i+1} 解析出现位置指代")
        if BANNED.search("".join(q["options"])):
            errs.append(f"q{i+1} 选项出现「以上皆是」类")
        if CROSS_REF.search(q["prompt"]):
            errs.append(f"q{i+1} 题干出现跨题指代")
        if len(q["explanation"]) < 120:
            errs.append(f"q{i+1} 解析过短")
        for seg in ("【正确】", "【错项】", "【考点】", "【复习定位】"):
            if seg not in q["explanation"]:
                errs.append(f"q{i+1} 解析缺 {seg}")
        # 答案项文本必须出现在解析里（按内容引用）
        if all(0 <= a < len(q["options"]) for a in q["answers"]):
            for a in q["answers"]:
                if q["options"][a][:12] not in q["explanation"]:
                    errs.append(f"q{i+1} 解析没有按内容引用正确项")
                    break
        # 长度泄答：正确项不得是最长项的 1.6 倍以上
        lengths = [len(o) for o in q["options"]]
        if len(lengths) == 4 and q["answers"] and len(q["answers"]) < 4 \
                and all(0 <= a < 4 for a in q["answers"]):
            correct_avg = sum(lengths[a] for a in q["answers"]) / len(q["answers"])
            wrong_avg = sum(lengths[i] for i in range(4) if i not in q["answers"]) / (4 - len(q["answers"]))
            if wrong_avg > 0 and correct_avg / wrong_avg > 1.6:
                errs.append(f"q{i+1} 正确项明显更长（{correct_avg / wrong_avg:.2f}）")
    if abs(total - float(manifest["totalEstimatedMinutes"])) > 1e-6:
        errs.append("逐题时长之和与 totalEstimatedMinutes 不符")
    material = material_template(content)
    if manifest["scope"]["fingerprint"] != fingerprint(questions_doc["taskId"], material):
        errs.append("范围指纹算错")
    for q in content["questions"]:
        if not q.get("goals"):
            errs.append("题缺 currentGoals")
    for gid, _ in content["goals"]:
        if not any(gid in q["goals"] for q in content["questions"]):
            errs.append(f"目标 {gid} 没有题覆盖")
    if review.count("| q") < 5:
        errs.append("review 五题表格不齐")
    return errs


def load_courses() -> dict:
    courses = {}
    for path in sorted(CONTENT.glob("*.json")):
        payload = json.loads(path.read_text(encoding="utf-8"))
        shared = {k: v for k, v in payload.items() if k != "units"}
        for unit in payload["units"]:
            merged = dict(shared)
            merged.update(unit)
            courses[(unit["course"], unit["section"])] = merged
    return courses


def negative_fixtures() -> list[tuple[str, list[str]]]:
    """故意反例：结构闸门必须拒绝它们。"""
    payload = json.loads((CONTENT / "mcu.json").read_text(encoding="utf-8"))
    shared = {k: v for k, v in payload.items() if k != "units"}
    base = dict(shared)
    base.update(payload["units"][0])
    out = []

    def variant(name: str, mutate) -> list[str]:
        unit = json.loads(json.dumps(base))
        mutate(unit)
        q, m, r = render_unit(unit)
        return name, structural_errors(unit, q, m, r)

    out.append(variant("只给 4 题", lambda u: u["questions"].pop()))
    out.append(variant("题号错绑到别的单元", lambda u: u.update(unitId="weekend-mcu#3#0")))
    out.append(variant("难度标成简单题 1", lambda u: u["questions"][0].update(difficulty=1)))
    out.append(variant("选项不是四个", lambda u: u["questions"][0].update(options=u["questions"][0]["options"][:3])))
    out.append(variant("答案越界", lambda u: u["questions"][0].update(answers=[7])))
    out.append(variant("解析按位置指代", lambda u: u["questions"][0].update(
        explanation="【正确】选项 0 正确。【错项】其余三项错。【考点】x【复习定位】y")))
    out.append(variant("正确项明显更长", lambda u: u["questions"][0].update(
        options=["正确项" * 30, "短", "也短", "还短"])))
    out.append(variant("解析不按内容引用正确项", lambda u: u["questions"][0].update(
        explanation="【正确】就是这一项。【错项】其它三项都不对。【考点】x【复习定位】y")))
    out.append(variant("多选只给一个答案", lambda u: u["questions"][0].update(type="多选", answers=[0])))

    # 清单被手改坏的情况：逐题时长之和必须等于清单声明的总时长。
    unit = json.loads(json.dumps(base))
    q, m, r = render_unit(unit)
    m["totalEstimatedMinutes"] = float(m["totalEstimatedMinutes"]) + 3
    out.append(("清单里的总时长与逐题之和对不上", structural_errors(unit, q, m, r)))
    # 题号与清单漂移
    unit = json.loads(json.dumps(base))
    q, m, r = render_unit(unit)
    m["questions"][0]["id"] = "h6-weekend-mcu-0-qX"
    out.append(("清单题号与题稿漂移", structural_errors(unit, q, m, r)))
    # 指纹算错（范围变了却不更新指纹）
    unit = json.loads(json.dumps(base))
    q, m, r = render_unit(unit)
    m["scope"]["fingerprint"] = "000000000000"
    out.append(("范围指纹算错", structural_errors(unit, q, m, r)))
    return out


def check_synced(courses: dict) -> list[str]:
    """三件套必须与内容源同步：内容改了而三件套没重渲染，也要报错。"""
    stale = []
    for (course, section), content in sorted(courses.items()):
        d = DRAFTS / safe_dir(course, section)
        if not d.is_dir():
            stale.append(f"{safe_dir(course, section)}: 还没有三件套")
            continue
        q, m, r = render_unit(content)
        for name, expected in (("questions.json", json.dumps(q, ensure_ascii=False, indent=2) + "\n"),
                               ("manifest.json", json.dumps(m, ensure_ascii=False, indent=2) + "\n"),
                               ("review.md", r)):
            path = d / name
            if not path.is_file():
                stale.append(f"{safe_dir(course, section)}/{name}: 缺文件")
            elif path.read_text(encoding="utf-8") != expected:
                stale.append(f"{safe_dir(course, section)}/{name}: 与内容源不同步，需要重新渲染")
    return stale


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--write", action="store_true")
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()

    courses = load_courses()
    print(f"内容单元数: {len(courses)}")
    problems = 0
    for (course, section), content in sorted(courses.items()):
        if content["unitId"] != unit_id(course, section):
            print(f"FAIL {course}#{section}: 单元身份应为 {unit_id(course, section)}")
            problems += 1
            continue
        q, m, r = render_unit(content)
        errs = structural_errors(content, q, m, r)
        if errs:
            problems += 1
            print(f"FAIL {content['unitId']}: " + "; ".join(errs))
        else:
            print(f"PASS {content['unitId']} ({len(q['questions'])} 题, "
                  f"{m['totalEstimatedMinutes']} 分钟, 指纹 {m['scope']['fingerprint']})")
        if args.write and not errs:
            d = DRAFTS / safe_dir(course, section)
            d.mkdir(parents=True, exist_ok=True)
            (d / "questions.json").write_text(
                json.dumps(q, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            (d / "manifest.json").write_text(
                json.dumps(m, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            (d / "review.md").write_text(r, encoding="utf-8")

    print()
    print("== 故意反例（结构闸门必须逐条拒绝）==")
    neg_problems = 0
    for name, errs in negative_fixtures():
        ok = len(errs) > 0
        neg_problems += 0 if ok else 1
        print(f"  {'OK ' if ok else 'BAD'} {name}: " + ("; ".join(errs[:2]) if errs else "没有被拒绝"))
    print(f"反例未被拒绝数: {neg_problems}")

    stale = check_synced(courses)
    for item in stale:
        print(f"  不同步 {item}")
    print(f"三件套不同步数: {len(stale)}")

    if args.write and problems == 0:
        print("已写出全部三件套。")
    return 1 if (problems or neg_problems) else 0


if __name__ == "__main__":
    sys.exit(main())
