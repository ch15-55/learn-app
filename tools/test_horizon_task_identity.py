"""正反例：h6 与 r6 都进资产，空前缀和其他前缀不进。难度只抄整数，不改答案。"""
from build_horizon_quizzes import classify_task_id, difficulty_of, unit_id_for


def main() -> None:
    assert classify_task_id("h6:math-001#0") == "h6"
    assert unit_id_for("h6:math-001#0") == "math-001#0"
    assert classify_task_id("r6:2026-10-24:english-129:理解") == "r6"
    assert unit_id_for("r6:2026-10-24:english-129:理解") == "2026-10-24:english-129:理解"
    assert "h6:" + unit_id_for("r6:2026-10-24:english-129:理解") != "r6:2026-10-24:english-129:理解"
    for bad in ("", "h6:", "r6:", "h6", "r6", "quiz:math-001", "H6:math-001#0", None, 3):
        assert classify_task_id(bad) is None, bad
        if isinstance(bad, str):
            assert unit_id_for(bad) == ""
    question = {"id": "q", "answers": [0, 2], "difficulty": 2}
    manifest = [{"id": "q", "difficulty": 1}]
    assert difficulty_of(question, manifest) == 2
    assert difficulty_of({"id": "q", "answers": [0, 2]}, manifest) == 1
    assert difficulty_of({"id": "q", "answers": [0, 2]}, []) is None
    assert difficulty_of({"id": "q", "difficulty": True}, [{"id": "q", "difficulty": "2"}]) is None
    assert question["answers"] == [0, 2]
    print("PASS: horizon task identity 4 positive, 8 negative; difficulty 4 cases")


if __name__ == "__main__":
    main()
