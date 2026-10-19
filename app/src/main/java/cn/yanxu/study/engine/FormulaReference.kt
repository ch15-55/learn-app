package cn.yanxu.study.engine

import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.record

/**
 * C62：公式定理条件速查。只收通用、可核查的数学定义/定理，逐条写适用条件、边界和来源说明；
 * 不冒充具体教材页码，不生成背诵任务；作答中查看只记辅助。
 */
data class FormulaEntry(
    val id: String,
    val title: String,
    val formula: String,
    val conditions: String,
    val boundary: String,
    val source: String,
    val verifiedAgainstTextbook: Boolean = false
)

object FormulaReference {
    val entries: List<FormulaEntry> = listOf(
        FormulaEntry(
            "limit-def", "函数极限定义",
            "lim(x→a) f(x)=L：对任意 ε>0，存在 δ>0，使 0<|x−a|<δ 时 |f(x)−L|<ε。",
            "f 在 a 的某去心邻域内有定义；L 为有限实数。",
            "a 可以不在 f 的定义域内；左右极限都存在且相等才成立；无限极限需另写定义。",
            "通用微积分定义；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "derivative-def", "导数定义",
            "f'(x₀)=lim(h→0) [f(x₀+h)−f(x₀)]/h。",
            "该极限存在且有限；f 在 x₀ 的某邻域内有定义。",
            "导数存在必连续，连续不一定可导；分段点要分别看左右导数。",
            "通用微积分定义；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "power-rule", "幂函数求导",
            "(xⁿ)'=n·xⁿ⁻¹。",
            "n 为实数；x 取在 xⁿ 有定义且可导的区间内。",
            "n 为负或分数时，x=0 等端点常不在定义域；不能直接套用。",
            "通用求导法则；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "product-rule", "乘积求导",
            "(uv)'=u'v+uv'。",
            "u、v 在讨论点都可导。",
            "不是 (uv)'=u'v'；多因子需逐次使用或推广公式。",
            "通用求导法则；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "chain-rule", "链式法则",
            "若 y=f(u)、u=g(x)，则 dy/dx=f'(u)·g'(x)。",
            "f 在 u=g(x) 处可导，g 在 x 处可导。",
            "内外层不能颠倒；多层复合要逐层乘。",
            "通用求导法则；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "newton-leibniz", "牛顿–莱布尼茨公式",
            "∫ₐᵇ f(x)dx = F(b)−F(a)，其中 F'=f。",
            "f 在 [a,b] 上连续；F 是 f 在该区间上的一个原函数。",
            "有瑕点、跳跃间断或区间无界时不能直接套；需广义积分另行判断。",
            "通用微积分基本定理；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "integration-by-parts", "分部积分",
            "∫ u dv = uv − ∫ v du。",
            "u、v 在积分区间上连续可导。",
            "定积分版本要带上下限；选 u、dv 不当会让积分更复杂。",
            "通用积分法则；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "taylor", "带佩亚诺余项的泰勒公式",
            "f(x)=Σ_{k=0}^{n} f⁽ᵏ⁾(x₀)/k!·(x−x₀)ᵏ + o((x−x₀)ⁿ)。",
            "f 在 x₀ 的某邻域内有直到 n 阶的导数。",
            "佩亚诺余项只说明 x→x₀ 的局部行为；需要定量误差时用拉格朗日余项并检查条件。",
            "通用泰勒定理；未核对你的教材版本或页码。"
        ),
        FormulaEntry(
            "invertible-matrix", "矩阵可逆的等价条件",
            "n 阶方阵 A 可逆 ⇔ det(A)≠0 ⇔ 齐次方程 Ax=0 只有零解。",
            "A 为 n 阶方阵，数域明确。",
            "非方阵不谈通常意义下的逆；det=0 时可能有广义逆但不能当普通逆使用。",
            "通用线性代数结论；未核对你的教材版本或页码。"
        )
    )

    fun search(query: String): List<FormulaEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries
        return entries.filter {
            listOf(it.title, it.formula, it.conditions, it.boundary).any { text -> text.lowercase().contains(q) }
        }
    }
}

/** 作答中查看公式记为辅助，不修改成绩/掌握。 */
data class FormulaLookup(val taskId: String, val formulaId: String, val at: Long = System.currentTimeMillis())

fun StudySnapshot.formulaLookups(taskId: String? = null): List<FormulaLookup> =
    record<List<FormulaLookup>>("formula-lookups").orEmpty().filter { taskId == null || it.taskId == taskId }
