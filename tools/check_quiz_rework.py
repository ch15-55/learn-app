"""Validate quiz-rework node files against _SPEC.md. Exit 1 on any failure."""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
# 槽位 -> (难度下限, 是否多选)。新通过题的难度下限是「中等」(2)：
# 旧的 q1/q2 简单题槽位保留编号与多选结构，但内容必须达到中等及以上。
SLOTS = [
    ("q1", 2, False), ("q2", 2, False), ("q3", 2, True), ("a1", 2, False),
    ("a2", 2, False), ("a3", 2, False), ("a4", 2, True),
    ("c1", 3, False), ("c2", 3, False), ("c3", 3, False),
]
# 允许的难度取值：2=中等，3=较难。1=简单 已废止，不再作为新通过题的取值。
ALLOWED_DIFFICULTIES = (2, 3)
MODES = {"概念", "计算", "执行", "推断"}
FIELDS = {"id", "prompt", "options", "answers", "explanation", "difficulty", "mode", "coversCurrent"}
OPTIONAL = {"applied"}
APPLIED_SLOTS = {"a1", "a2", "a3", "a4"}
BANNED_OPTION = re.compile(r"以上(皆是|皆非|都对|都不对|均对|均错)|A\s*和\s*B\s*都对|全部正确")
POSITION_REF = re.compile(r"选项\s*[A-D0-9一二三四]|第\s*[0-9一二三四]\s*项|选项[一二三四]")
CROSS_REF = re.compile(r"上一题|上题|本题第\s*\d|与上题相同")
SECTIONS = ["【正确】", "【错项】", "【考点】", "【复习定位】"]


def check_node(path: Path, node_ids: set) -> list:
    errs = []
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        return [f"{path.name}: JSON 解析失败: {exc}"]

    nid = data.get("nodeId", "")
    if nid not in node_ids:
        errs.append(f"nodeId {nid!r} 不在 curriculum.json 中")
    if path.stem != nid:
        errs.append(f"文件名 {path.stem} 与 nodeId {nid} 不一致")

    qs = data.get("questions")
    if not isinstance(qs, list) or len(qs) != 10:
        errs.append(f"题目数应为 10，实际 {len(qs) if isinstance(qs, list) else '非数组'}")
        return errs

    dist = {1: 0, 2: 0, 3: 0}
    answer_pos = {0: 0, 1: 0, 2: 0, 3: 0}
    for slot, (suffix, want_diff, want_multi) in zip(qs, SLOTS):
        qid = slot.get("id", "?")
        tag = f"{nid}/{qid}"

        if set(slot.keys()) - OPTIONAL != FIELDS:
            missing = FIELDS - set(slot.keys())
            extra = set(slot.keys()) - FIELDS - OPTIONAL
            errs.append(f"{tag}: 字段不符 缺={sorted(missing)} 多={sorted(extra)}")
            continue
        if suffix in APPLIED_SLOTS and slot.get("applied") is not True:
            errs.append(f"{tag}: 应用题必须带 applied: true（否则掌握度统计不到应用层证据）")
        if suffix not in APPLIED_SLOTS and slot.get("applied") is True:
            errs.append(f"{tag}: 非应用题不应标 applied")
        if qid != f"{nid}-{suffix}":
            errs.append(f"{tag}: id 应为 {nid}-{suffix}")
        if not isinstance(slot["prompt"], str) or len(slot["prompt"].strip()) < 6:
            errs.append(f"{tag}: 题干过短或非字符串")
        if CROSS_REF.search(slot["prompt"]):
            errs.append(f"{tag}: 题干含跨题指代")

        opts = slot["options"]
        if not isinstance(opts, list) or len(opts) != 4:
            errs.append(f"{tag}: 选项必须 4 个")
            continue
        if len(set(opts)) != 4:
            errs.append(f"{tag}: 选项有重复")
        for opt in opts:
            if BANNED_OPTION.search(opt):
                errs.append(f"{tag}: 出现禁用选项「{opt[:16]}」")
        if any(not isinstance(o, str) or not o.strip() for o in opts):
            errs.append(f"{tag}: 存在空选项")

        ans = slot["answers"]
        if not isinstance(ans, list) or not ans:
            errs.append(f"{tag}: answers 必须是非空数组")
            continue
        if len(set(ans)) != len(ans):
            errs.append(f"{tag}: answers 有重复下标")
        if any(not isinstance(i, int) or i not in range(4) for i in ans):
            errs.append(f"{tag}: answers 下标越界")
            continue
        if want_multi:
            if not 2 <= len(ans) <= 3:
                errs.append(f"{tag}: 多选题应有 2–3 个正确项，实际 {len(ans)}")
        elif len(ans) != 1:
            errs.append(f"{tag}: 单选题应恰好 1 个正确项，实际 {len(ans)}")
        if len(ans) == 1:
            answer_pos[ans[0]] += 1

        if slot["difficulty"] not in ALLOWED_DIFFICULTIES:
            errs.append(f"{tag}: difficulty 必须是 2(中等)或 3(较难)，实际 {slot['difficulty']}")
        elif slot["difficulty"] != want_diff:
            errs.append(f"{tag}: difficulty 应为 {want_diff}，实际 {slot['difficulty']}")
        else:
            dist[want_diff] += 1
        if slot["mode"] not in MODES:
            errs.append(f"{tag}: mode 非法 {slot['mode']!r}")
        if slot["coversCurrent"] is not True:
            errs.append(f"{tag}: coversCurrent 必须为 true")

        exp = slot["explanation"]
        if not isinstance(exp, str):
            errs.append(f"{tag}: explanation 非字符串")
        else:
            for sec in SECTIONS:
                if sec not in exp:
                    errs.append(f"{tag}: 解析缺少 {sec}")
            if POSITION_REF.search(exp):
                errs.append(f"{tag}: 解析含位置指代（App 会打乱选项）")
            if len(exp) < 80:
                errs.append(f"{tag}: 解析过短（{len(exp)} 字符）")

        # 选项长度平衡：最长项不得超过最短项的 2.2 倍
        lens = [len(o) for o in opts]
        if min(lens) > 0 and max(lens) / min(lens) > 2.2:
            errs.append(f"{tag}: 选项长度失衡 {lens}")

    if dist != {1: 0, 2: 7, 3: 3}:
        errs.append(f"{nid}: 难度分布应为 中等7/较难3（简单题已废止），实际 {dist}")
    if max(answer_pos.values()) > 4:
        errs.append(f"{nid}: 正确项位置过于集中 {answer_pos}")
    if sum(1 for v in answer_pos.values() if v > 0) < 3:
        errs.append(f"{nid}: 正确项只覆盖 {sum(1 for v in answer_pos.values() if v > 0)} 个位置，应至少 3 个")
    return errs


def main():
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "drafts/quiz-rework"
    if not target.is_absolute():
        target = ROOT / target
    if not target.is_dir():
        print(f"FAIL 目录不存在: {target}")
        return 1

    curriculum = json.loads((ROOT / "app/src/main/assets/curriculum.json").read_text(encoding="utf-8"))
    node_ids = {n["id"] for n in curriculum["nodes"]}

    files = sorted(p for p in target.rglob("*.json") if not p.name.startswith("_"))
    if not files:
        print(f"FAIL 未找到节点文件: {target}")
        return 1

    all_errs, total, dist = [], 0, {1: 0, 2: 0, 3: 0}
    for path in files:
        errs = check_node(path, node_ids)
        all_errs.extend(errs)
        if not errs:
            data = json.loads(path.read_text(encoding="utf-8"))
            total += len(data["questions"])
            for q in data["questions"]:
                dist[q["difficulty"]] += 1

    for e in all_errs:
        print(f"FAIL {e}")
    passed = len(files) - len({e.split("/")[0].split(":")[0] for e in all_errs})
    print(f"\n节点 {len(files)} 个，通过 {max(passed, 0)} 个，问题 {len(all_errs)} 条")
    if total:
        print(f"题目 {total} 道：中等 {dist[2]} ({dist[2]*100//total}%) / 较难 {dist[3]} ({dist[3]*100//total}%)；简单题 {dist[1]}（废止）")
    return 1 if all_errs else 0


if __name__ == "__main__":
    sys.exit(main())
