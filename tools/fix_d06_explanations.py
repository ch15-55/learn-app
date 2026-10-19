"""Correct the six explanations named in the 1.7.10 deep review. Source files only."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def replace(relative: str, old: str, new: str) -> None:
    path = ROOT / relative
    text = path.read_text(encoding="utf-8")
    if old not in text:
        raise SystemExit(f"missing text in {relative}: {old[:40]}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


replace(
    "drafts/task-quizzes/h6-2026-11-20-math-016-s0/questions.json",
    "要用罗尔定理证明存在 ξ∈(1,2) 使 ξf′(ξ)+f(ξ)=0，应构造的辅助函数是：",
    "哪一个辅助函数求导后能得到与 ξf′(ξ)+f(ξ) 相同的结构？要用罗尔定理，还得另有端点条件。",
)
replace(
    "drafts/task-quizzes/h6-2026-11-20-math-016-s0/questions.json",
    "形式完全吻合；再补端点条件即可用罗尔定理（题目只要求构造，端点值相等由具体问题给出）。",
    "结构吻合。这只说明辅助函数选对了；罗尔定理还要求端点条件使 F(1)=F(2)，例如 f(1)=2f(2)。没有该条件时结论可以不成立：取 f(x)≡1，则 ξf′(ξ)+f(ξ)=1，在 (1,2) 内没有零点。这一问只考导数结构，不把端点条件当成已经成立。",
)
replace(
    "drafts/task-quizzes/h6-2026-12-04-math-027-s0/questions.json",
    "函数趋于零只是收敛的必要条件而非充分条件。",
    "趋于零既不是一般的充分条件（1/x 趋于 0，但 ∫₁^∞dx/x 发散），也不是一般的必要条件：在每个整数 n 附近放高度为 1、半宽为 2^{-n} 的三角尖峰，面积和有限所以积分收敛，被积函数却不趋于 0。",
)
replace(
    "drafts/task-quizzes/h6-2026-12-25-math-047-s0/questions.json",
    "收敛半径 R = 3；中心 x₀ = 2 只平移收敛区间，不改变半径，收敛区间为 |x−2| < 3。",
    "收敛半径 R = 3；中心只平移区间，不改变半径。开区间 |x−2|<3 即 −1<x<5 由半径决定，端点要单独检查：x=−1 是交错调和级数，收敛；x=5 是调和级数，发散。收敛区间是 [−1,5)，不是开区间。",
)
replace(
    "drafts/task-quizzes/h6-2026-12-25-math-047-s0/questions.json",
    "再把区间写成 2−3 < x < 2+3。",
    "再分别检查 x=−1 与 x=5，得到 [−1,5)。",
)
replace(
    "drafts/task-quizzes/h6-2027-02-03-math-054-s0/questions.json",
    "主对角线元素只有在非对角元为零时才等于特征值。",
    "主对角线元素不一定是特征值，也不能反过来说非对角元不为零时对角元就不是特征值。上三角矩阵 [[1,1],[0,2]] 的非对角元不为零，特征值仍是 1 和 2；对角元是否为特征值要用特征方程核对。",
)
replace(
    "drafts/task-quizzes/h6-2027-02-03-math-054-s0/questions.json",
    "只有实对称矩阵才保证特征值全为实。",
    "实对称足以保证特征值全为实，但不是唯一情形：实上三角矩阵 [[1,1],[0,2]] 不是对称矩阵，特征值仍都是实数。实矩阵也不因此全是实特征值，旋转矩阵 [[0,−1],[1,0]] 的特征值是 ±i。",
)
replace(
    "drafts/task-quizzes/h6-2026-10-26-cs-097-1/questions.json",
    "在指令数相同时执行时间更长，性能更差",
    "只有指令数和时钟频率都不变时，CPI 变大才一定使执行时间变长、性能变差。若只固定指令数、不固定频率，CPI 从 1 增到 2 而频率从 1 增到 4，执行时间反而减半",
)
print("d06 explanations updated")
