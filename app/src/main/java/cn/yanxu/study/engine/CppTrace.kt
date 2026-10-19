package cn.yanxu.study.engine

/**
 * C27：C++ 逐步追踪。只在明确限定的短片段内用确定性规则执行，展示变量、循环、调用、引用和指针；
 * 不是完整 C++ 解释器/调试器，不用模型猜测冒充执行。未定义行为直接说明，不给出编造结果。
 */
data class CppTraceStep(
    val line: Int,
    val text: String,
    val variables: Map<String, String> = emptyMap(),
    val output: String = ""
)

data class CppTrace(
    val title: String,
    val code: String,
    val steps: List<CppTraceStep>,
    val expected: String,
    val note: String,
    val undefinedBehavior: String = ""
) {
    val safe get() = undefinedBehavior.isBlank()
}

object CppTracer {
    fun forSum(n: Int): CppTrace {
        require(n in 0..100) { "循环次数请限定在 0–100" }
        val steps = mutableListOf<CppTraceStep>()
        var sum = 0
        steps += CppTraceStep(1, "int sum = 0;", mapOf("sum" to "0"))
        for (i in 1..n) {
            sum += i
            steps += CppTraceStep(3, "i = $i，sum += i", mapOf("i" to "$i", "sum" to "$sum"))
        }
        steps += CppTraceStep(4, "循环结束，输出 sum", mapOf("sum" to "$sum"), "$sum")
        return CppTrace(
            "for 循环求和",
            "int sum=0;\nfor(int i=1;i<=$n;++i) sum+=i;\nstd::cout<<sum;",
            steps, "$sum", "每一轮 i 加 1，sum 累加；n=$n 时共执行 $n 轮。"
        )
    }

    fun valueInc(a: Int): CppTrace = CppTrace(
        "值传递",
        "void inc(int x){ ++x; }\nint main(){ int a=$a; inc(a); std::cout<<a; }",
        listOf(
            CppTraceStep(1, "main: a = $a", mapOf("a" to "$a")),
            CppTraceStep(1, "调用 inc(a)：形参 x 复制 a 的值", mapOf("a" to "$a", "x" to "$a")),
            CppTraceStep(1, "++x，只改形参", mapOf("a" to "$a", "x" to "${a + 1}")),
            CppTraceStep(1, "返回 main，a 未变", mapOf("a" to "$a"), "$a")
        ),
        "$a", "值传递复制一份，形参变化不影响实参。"
    )

    fun referenceInc(a: Int): CppTrace = CppTrace(
        "引用传递",
        "void inc(int& x){ ++x; }\nint main(){ int a=$a; inc(a); std::cout<<a; }",
        listOf(
            CppTraceStep(1, "main: a = $a", mapOf("a" to "$a")),
            CppTraceStep(1, "inc(a)：x 是 a 的引用（别名），不复制", mapOf("a" to "$a", "x→a" to "$a")),
            CppTraceStep(1, "++x 等价于 ++a", mapOf("a" to "${a + 1}", "x→a" to "${a + 1}")),
            CppTraceStep(1, "返回 main，a 已被修改", mapOf("a" to "${a + 1}"), "${a + 1}")
        ),
        "${a + 1}", "引用是别名；通过引用修改会作用到原对象。"
    )

    fun pointerWrite(a: Int, value: Int): CppTrace = CppTrace(
        "指针写入",
        "int a=$a; int* p=&a; *p=$value; std::cout<<a;",
        listOf(
            CppTraceStep(1, "a = $a", mapOf("a" to "$a")),
            CppTraceStep(2, "p = &a：p 保存 a 的地址", mapOf("a" to "$a", "p" to "&a")),
            CppTraceStep(3, "*p = $value：通过地址改 a", mapOf("a" to "$value", "p" to "&a")),
            CppTraceStep(4, "输出 a", mapOf("a" to "$value"), "$value")
        ),
        "$value", "p 必须指向有效对象；空指针或悬空指针解引用是未定义行为。"
    )

    fun recursionSum(n: Int): CppTrace {
        if (n < 0) return CppTrace(
            "递归求和", "int sum(int n){ if(n==0)return 0; return n+sum(n-1); }\nsum($n);",
            emptyList(), "未定义", "本例只对 n>=0 有定义；负数会无限递归直到栈溢出。",
            undefinedBehavior = "n<0：缺少终止条件，递归不会停止，结果未定义。"
        )
        require(n in 0..12) { "递归深度请限定在 0–12" }
        val steps = mutableListOf<CppTraceStep>()
        for (i in n downTo 1) {
            steps += CppTraceStep(1, "调用 sum($i)", mapOf("n" to "$i"), "")
        }
        steps += CppTraceStep(1, "sum(0) 命中终止条件，返回 0", mapOf("n" to "0"), "0")
        var acc = 0
        for (i in 1..n) {
            acc += i
            steps += CppTraceStep(1, "sum($i) 返回 $i + $acc = $acc", mapOf("n" to "$i", "返回" to "$acc"))
        }
        return CppTrace(
            "递归求和",
            "int sum(int n){ if(n==0)return 0; return n+sum(n-1); }\nstd::cout<<sum($n);",
            steps, "$acc", "先展开到终止条件，再逐层返回；深度 $n。"
        )
    }

    fun arraySum(values: List<Int>): CppTrace {
        require(values.size in 1..8) { "数组长度请限定在 1–8" }
        var sum = 0
        val steps = mutableListOf<CppTraceStep>()
        values.forEachIndexed { index, value ->
            sum += value
            steps += CppTraceStep(2, "a[$index] = $value，sum += $value", mapOf("i" to "$index", "sum" to "$sum"))
        }
        return CppTrace(
            "数组遍历",
            "int a[${values.size}]={${values.joinToString(",")}}; int sum=0;\nfor(int i=0;i<${values.size};++i) sum+=a[i];",
            steps, "$sum", "合法下标是 0…${values.size - 1}。"
        )
    }

    fun arrayOutOfBounds(values: List<Int>, index: Int): CppTrace = CppTrace(
        "数组越界",
        "int a[${values.size}]={...}; a[$index];",
        emptyList(), "未定义",
        "越界访问没有确定的 C++ 结果；这里不编造一个“读到”的值。",
        undefinedBehavior = "a[$index] 超出合法范围 0…${(values.size - 1).coerceAtLeast(0)}，属于未定义行为。"
    )
}
