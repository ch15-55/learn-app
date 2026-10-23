package cn.yanxu.study.engine

import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.SyllabusNode
import cn.yanxu.study.data.finished
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 2026-10-23：周末拓展课程（单片机、STM32、FreeRTOS、数据库、编译原理、AI Agent）。
 *
 * 用户 2026-10-23 的安排："我还要学 STM32、Agent、FreeRTOS、单片机、数据库、编译原理，
 * 周内正常排，周末排这些课程。" 因此：
 *
 * - **周内**（周一至周五）完全沿用现有考研主线，本文件不参与；
 * - **周末**（周六、周日）改用这里的模板，替代这两天原自动的数学 / 408 主线配额，
 *   并且**不用考研主线回填周末空档**；
 * - 周末仍然保留每日英语保底（由 [IntensiveSchedule.ENGLISH_MIN_MINUTES] 约束，不在本文件里重复实现）。
 *
 * ## 身份是独立的，不挂到考研科目下
 *
 * 每门课有自己的 `nodeId`（如 `weekend-stm32`）与单元身份 `<课程>#<小节>#<步>`，
 * 任务号 `h6:<课程>#<小节>#<步>`。这样：
 *
 * - 六门课互不合并、互不覆盖，也不会被当成"408 已完成"；
 * - 它们**不在** `curriculum.json` 的 150 个考研知识点里，因此知识点题库与它的
 *   150 节点 / 1,500 题闸门不受影响；
 * - 题卷绑定按单元身份走（[TaskScopes.declaredScope] 只看任务申报的单元与 nodeId 是否一致），
 *   缺卷时如实显示缺卷原因，不伪造覆盖。
 *
 * ## 资料口径：不核实就不写
 *
 * [Course.material] 只写**真实存在的资料依赖**（例如"需要用户手上那块已用型号的板卡与工具链"），
 * 不写页码、题号、板卡型号、已安装软件或 API 版本。这些没有核实前一律留空。
 *
 * ## 前置必须真完成
 *
 * [Course.prerequisite] / [Section.requires] 指向的单元只有在**真实完成**（做完的任务或已掌握）
 * 时才算满足。仅"排进计划"不算——排过不等于学过。没满足时这一段不排课，
 * 原因写进内部审计，不进前台缺口清单，也不编造"已完成前置"。
 */
object WeekendCourses {
    /** 六门拓展线的父类分组名，便于首页与统计与考研主线分开显示。 */
    const val PARENT = "周末拓展"

    /** 节点 id 前缀。考研主线按它把周末任务摘出去，不让两边口径互相污染。 */
    const val NODE_PREFIX = "weekend-"
    const val SUBJECT_ID = "weekend"

    /** 任务类型。与考研主线分开，避免按题型误判轮次。 */
    const val KIND = "拓展"

    /** 一段可排课的内容：一个小节/一个实验目标。 */
    data class Section(
        val label: String,
        val objective: String,
        val practice: String,
        /** 完成判据：什么算做完，可检验。 */
        val done: String,
        /** 依赖的前置单元（`<课程>#<小节>`）。空表示无前置。 */
        val requires: List<String> = emptyList(),
        /** 需要真实板卡/硬件环境。没有就不排，不假装做过硬件实验。 */
        val needsBoard: Boolean = false,
        /** 需要真实模型凭据。没有就只做标注清楚的模拟练习，不说成真实调用。 */
        val needsCredentials: Boolean = false,
        /**
         * 本节**可读的教学正文**：讲解 + 例子/实验步骤 + 练习与核对依据。
         *
         * 只有课程名和"需要某教材"不构成可学习材料；这一段是 App 里真正给用户读的正文，
         * 与题稿的范围依据同源（drafts/task-quizzes/_weekend_content 目录下的内容源）。
         */
        val content: String = "",
        /** 环境未确认时仍能完成的理论准备 / 桌面模拟部分。 */
        val prepared: String = "",
        /** 只做准备时的诚实完成判据（环境就绪后才补真实实操）。 */
        val preparedDone: String = ""
    )

    /**
     * 一门课在周末模板里的固定位置。
     *
     * [startMinute]/[endMinute] 是**无冲突时的默认时段**；已有个人时间窗口与挡期优先，
     * 放不下就顺延到下一个有容量的周末，不占用工作日。
     */
    data class Course(
        val id: String,
        val name: String,
        val dayOfWeek: DayOfWeek,
        val startMinute: Int,
        val endMinute: Int,
        val minutes: Int,
        val prerequisite: String?,
        val material: String,
        val sections: List<Section>
    ) {
        val nodeId: String get() = "$NODE_PREFIX$id"

        /**
         * 一段内容的单元身份：`<节点>#<小节>#<步>`。
         *
         * 用**完整节点 id**做前缀（不是课程 id），这样任务号、申报单元与范围解析三处
         * 永远一致——[TaskScopes] 的申报范围要求 `单元` 的节点部分与任务 `nodeId` 相同。
         */
        fun unitId(sectionIndex: Int, stepIndex: Int = 0) = "$nodeId#$sectionIndex#$stepIndex"

        fun sectionUnitId(sectionIndex: Int) = "$nodeId#$sectionIndex"

        fun label() = "$name"
    }

    private fun hhmm(text: String): Int {
        val parts = text.split(":")
        return parts[0].toInt() * 60 + parts[1].toInt()
    }

    /**
     * 周末模板。按用户 2026-10-23 提供的默认代表周写入：
     *
     * | 周末日 | 时段 | 课程 | 专注 |
     * |---|---|---|---:|
     * | 周六 | 09:00–10:00 | 单片机通用基础 | 60 |
     * | 周六 | 10:15–11:45 | STM32 | 90 |
     * | 周六 | 14:00–15:30 | FreeRTOS | 90 |
     * | 周日 | 09:00–10:30 | 数据库 | 90 |
     * | 周日 | 10:45–12:15 | 编译原理 | 90 |
     * | 周日 | 14:00–15:30 | AI Agent | 90 |
     *
     * 这些数字是**默认模板**，不是硬塞指标：真实容量不足时只排放得下的内容，
     * 也不因为旧的 90% 容量规则把拓展内容拉长来凑利用率。
     */
    val courses: List<Course> = listOf(
        Course(
            id = "mcu", name = "单片机通用基础", dayOfWeek = DayOfWeek.SATURDAY,
            startMinute = hhmm("09:00"), endMinute = hhmm("10:00"), minutes = 60,
            prerequisite = null,
            material = "用户手上已有的单片机教材或板卡资料；型号、页码与配套工程未经核实前不写。",
            sections = listOf(
                Section(
                    "必要 C 与位操作",
                    "看懂位运算与常用 C 结构，能解释移位、掩码与 volatile 的作用",
                    "把三段带掩码的位操作代码逐行解释，并写出等价写法；核对每个位的含义",
                    "能不看资料写出「读某寄存器某一位并置位」的 C 片段并解释每一行",
                    content = "位运算按位独立计算：& 与、| 或、^ 异或、~ 取反、<< 左移、>> 右移。掩码的用法是把关心的位用 1 标出来：读某一位用 & 取出，置位用 |，清位用 & ~。移位的换算关系是左移一位等于乘 2、右移一位等于除 2（对无符号数就是整除）；要注意左移溢出位会丢掉，不能拿它当乘法用。^ 的一个常用场景是翻转某几位（异或同一个掩码两次就还原）。volatile 告诉编译器「这个变量随时可能被硬件或中断改变，每次都必须真的到内存去读」，寄存器映射地址和中断共享的标志位都要加；它不保证原子性，也不保证多条语句的执行顺序，只保证不被优化成常量。例子：把 status 的第 3 位置 1 写成 status |= (1u << 3)；把第 3 位清 0 写成 status &= ~(1u << 3)；读出该位写成 (status >> 3) & 1u。练习：逐行解释并写出等价写法——(a) x & 0x0F；(b) x | 0x80；(c) (x & 0x01) << 7。核对依据：说清每一行里哪些位被留下、哪些位被改动，并说明为什么置位必须先读回原值再写回，而不能直接写一个常量。",
                ),
                Section(
                    "存储器与寄存器",
                    "理解内存映射寄存器、地址与位域的关系",
                    "画出一段寄存器位域图，标出保留位与可写位，并写出读改写序列",
                    "能对给定寄存器位域说明哪些位可写、哪些只读，写出正确的读改写顺序",
                    content = "单片机的片上外设寄存器通常不接在总线上，而是占用一段固定的内存地址，CPU 用普通读写指令就能访问，这叫内存映射 I/O：地址空间的划分由芯片手册规定，某个地址上的位就是某个外设的某个控制位。位域是寄存器内部的划分，例如一个 32 位寄存器可以分成若干个宽度不等的小段，每段各有名字（使能位、模式位、状态位），读回整寄存器时每一段都带着自己的位。保留位是写下去没有意义或写了会出问题的位，通常必须保持复位值；只读位是硬件写不进去的位，读出来的是当前状态；读改写是改一位而不动其它位的标准做法：先读回整个寄存器，在内存里用掩码改掉目标位，再整体写回；如果直接写一个常量覆盖整个寄存器，其它位就被清成 0 了。例子：设 CTRL 寄存器第 0 位是使能位、第 4–5 位是模式位，读改写置使能写成 CTRL = (CTRL | 0x01) & ~0x30 | (mode << 4) 这样的分步写法，实际代码里要先算好新值再写。练习：对题面给出的位域图，写出「只置第 0 位、保留第 4–5 位原值」的完整语句，并标出保留位应当怎么写。核对依据：能说清哪些位可写、哪些只读、哪些必须保持原值，并解释为什么不能直接写常量。",
                ),
                Section(
                    "GPIO",
                    "理解输入/输出/复用模式与上下拉，能解释电平与寄存器配置的关系",
                    "按要求写出 GPIO 初始化步骤与顺序，并说明每一步为什么不能提前",
                    "能独立完成一次 GPIO 输入读取与输出翻转的寄存器配置并解释顺序",
                    content = "GPIO（通用输入输出）一根引脚可以按配置当成输入、输出或复用功能（串口、SPI 等外设信号）。模式通常由两个寄存器决定：一个选方向（输入/输出/复用/模拟），一个选上下拉（浮空、上拉、下拉）。上拉的意思是引脚内部接一个到电源的弱电阻，输入悬空时被拉到高电平；下拉则拉到地。用作输入时要先想清楚「悬空时读到什么」，所以上拉/下拉不是可选项，而是读到的默认值。复位后引脚通常是浮空输入，读到的电平不确定——这是最常见的「上电读回随机值」的原因。配置顺序有硬依赖：先给 GPIO 端口的时钟打开，再配置引脚寄存器；引脚本身先设成需要的模式，最后才写输出数据寄存器，否则在模式还是输入时写入的值不会出现在引脚上（写进去的是输出锁存器，但引脚并没有在驱动它）。输出电平与寄存器位的对应：写 1 通常输出高电平、写 0 输出低电平（具体还要看芯片手册对「有效电平」的定义）。例子：把 PA0 配成推挽输出并输出高电平，要先开 GPIOA 时钟、把 PA0 的模式位清成输出、关掉上拉，最后写 BSRR 的对应位置 1；把 PA1 配成输入并用上拉，就要开时钟、把方向位设成输入、把上下拉位选成上拉，然后读 IDR 得到电平。练习：给出一段「先写输出值、后配模式」的代码，指出它的问题并改成正确顺序。核对依据：能说出每一步为什么必须在这个位置，并解释「读到的电平为什么不等于你写进去的值」在什么情况下会发生。",
                ),
                Section(
                    "定时器",
                    "理解定时器计数、预分频与周期计算的换算关系",
                    "由已知主频、预分频值与目标周期反推计数初值，并复算一次",
                    "给定主频与目标周期，能算出分频与初值并验证周期落在目标附近",
                    content = "定时器的本质是一个不断加一的计数器：每收到一个计数脉冲就加一，加到上限就溢出并产生一次事件（更新中断或输出翻转），同时计数器从初值重新开始。计数脉冲的来源通常有两种：外部引脚上的脉冲，或内部主频经**预分频**得到的时钟。主频是系统跑得最快的节拍（比如 72 MHz），定时器直接按这个速度数就太粗，所以要先用**预分频器**把它除小，得到计数频率 f_count = f_clk / (PSC + 1)，其中 PSC 是预分频寄存器里的值。计数器的最大值取决于定时器是 16 位还是 32 位（16 位最大 65535，32 位最大约 4.29e9）。定时周期由三段决定：计数频率、计数到溢出所走的步数、初值。设预分频后计数频率为 f，计数器从初值 CNT 走到溢出值 N（16 位就是 65536，因为溢出值本身不可表示），一共数了 N − CNT 步，于是周期 T = (N − CNT) / f。例：主频 72 MHz，预分频 PSC = 71（实际除以 72），计数频率 = 1 MHz；想要 1 ms 周期，需要数 1000 步，初值 CNT = 65536 − 1000 = 64536。如果 PSC 改成 719（除以 720），计数频率变成 100 kHz，同样的 1 ms 需要数 100 步，初值 = 65536 − 100 = 65436。两种配法周期相同，但后者每步代表 10 µs，计数分辨率更粗。练习：给定主频 8 MHz、要求 2 ms 周期、16 位定时器，先选一个预分频使计数频率是整数 MHz，再算初值并把周期复算一遍。核对依据：能说清「预分频决定每步多长时间、初值决定数多少步」，并解释为什么改变预分频后周期不变而每步变长。",
                ),
                Section(
                    "中断",
                    "理解中断使能、优先级与嵌套，能画出一次中断的完整流程",
                    "画中断响应流程图，标出保护现场与恢复现场的位置",
                    "能说明一次中断从发生到返回的执行序列，并指出可被打断的阶段",
                    content = "中断的完整链路有五步：外设提出中断请求（置起请求标志）→ CPU 在每条指令执行完后检查有没有挂起的中断 → 满足响应条件（使能打开、优先级够）就响应 → 保护现场并跳转到该中断源的服务函数 → 处理完恢复现场、返回断点继续执行被打断的那条指令之后。要注意三处「使能」是并列的：外设自己的中断使能位、CPU 的全局中断使能开关、以及该中断源在向量表里的优先级设定，缺一个都不会进入服务函数。优先级决定谁能打断谁：数值越小优先级越高（具体口径看芯片手册），高优先级可以抢占正在执行的低优先级中断，形成嵌套；相同优先级之间不能互相打断。嵌套的代价是每多一层嵌套就要多压一次现场。服务函数里必须把外设的中断标志清掉，否则执行完还会立刻再进来，形成「进去就出不来」的死循环。共享数据是中断最容易出错的地方：主程序和中断服务函数都要访问的计数器或标志，声明成 volatile 只能保证每次都真读内存，不能保证「读—改—写」三步不被插入；这三步要么关中断（短临界区），要么用原子操作/双缓冲。例子：主程序读一个由 1 ms 定时器中断累加的 32 位计数器，CPU 是 16 位时读计数器会被中断打断、读到高低两半不一致的中间值，正确的做法是关中断读或用双缓冲。练习：画一次「定时器更新中断」的流程图，在图上标出「清中断标志」必须放在哪一步，并标出哪些阶段允许被更高优先级中断嵌套。核对依据：能说清响应条件的三处使能、嵌套成立的边界，以及共享变量为什么要加临界区。",
                ),
                Section(
                    "串口与常用总线",
                    "理解串口波特率配置与常用总线的时序与主从关系",
                    "按给定波特率算分频并核对误差；对比一次 SPI 传输的时序线",
                    "能算出串口分频系数与实际波特率误差，并画出一帧 SPI 传输的时序",
                    content = "UART 是**异步**串行接口：没有时钟线，发送方和接收方各自用自己的时钟，靠约定的波特率（每秒多少位）和帧格式对齐。一帧的典型结构是 1 位起始位（恒为低电平）、5–9 位数据位（低位先发）、可选 1 位校验、1–2 位停止位（恒为高电平）；接收方靠起始位的下降沿重新对齐，然后按位采样。波特率通常由主频经分频得到：实际波特率 = f_clk / (分频系数 × 16)（16 位分频寄存器的常见形式）或 f_clk / (PSC+1) / (ARR+1) 这类结构，所以**算出来的实际波特率常常和想要的标称值有误差**，接收端允许的误差通常在 2%–3%（有的芯片更严），所以要用整数分频算出实际值再算误差百分比，而不是假设能整除。例：主频 16 MHz，要 115200 波特，16 位分频系数 = 16e6 / (115200×16) ≈ 8.68，取整后 9 得实际波特率 16e6/(9×16) ≈ 111111，误差约 3.5%，已经偏大；取 8 得 125000，误差 8.5% 更差——这时说明主频选得不合，或者需要用带小数分频/更细分频结构的芯片。常用总线里，SPI 是**同步**四线：片选、时钟、主出从入、主入从出，时钟由主机提供，从机靠片选识别自己被选中；每个时钟周期移一位，传输位数由数据宽度决定，时钟极性（CPOL）与相位（CPHA）决定在哪个边沿采样、在哪个边沿改变。I²C 是**同步**两线：时钟线与开漏数据线，靠上拉电阻把总线拉高，设备用开漏输出（能拉低、不能拉高）所以线与才能实现「多设备共享总线 + 应答」；每个字节后面有应答位，主机发起起始/停止条件。例子：一次 SPI 传输 8 位，CPOL=0、CPHA=0，主机在时钟上升沿改变数据、从机在上升沿采样（具体边沿随组合变化，配置前必须查手册）。练习：按给定主频与目标波特率求分频系数、算出实际波特率与误差百分比；再画出一次 8 位 SPI 传输的四条线时序，标出采样边沿。核对依据：能说清 UART 为什么要约定波特率与误差从哪来，并指出 SPI 与 I²C 在「谁提供时钟」和「为什么需要上拉」上的根本差别。",
                )
            )
        ),
        Course(
            id = "stm32", name = "STM32", dayOfWeek = DayOfWeek.SATURDAY,
            startMinute = hhmm("10:15"), endMinute = hhmm("11:45"), minutes = 90,
            prerequisite = "mcu",
            material = "用户实际在用的芯片型号、工具链与板卡工程。型号与工具链版本未经核实前不写进任务。",
            sections = listOf(
                Section(
                    "工程与调试",
                    "能建立工程、配置时钟树、跑通下载与断点调试",
                    "从空目录建立最小工程并跑通串口打印，记录每一步的配置文件变化",
                    "能独立完成工程建立、时钟配置、下载与断点验证，并留下可复现的记录",
                    requires = listOf("mcu#0"),
                    needsBoard = true
                ),
                Section(
                    "GPIO 与时钟",
                    "在目标芯片上把 GPIO 与时钟树配置起来，并解释为什么顺序不能反",
                    "配置一个 GPIO 输出并用调试器观察寄存器值变化，写下先后依赖的原因",
                    "能完成 GPIO 时钟与引脚配置，并用寄存器值证明配置生效",
                    requires = listOf("mcu#2"),
                    needsBoard = true
                ),
                Section(
                    "中断与定时器",
                    "把中断向量、定时器与 PWM 输出接起来",
                    "用定时器产生固定周期翻转并用中断计数，核对实际周期",
                    "能跑通定时器中断与 PWM 输出，并用测量值验证周期",
                    requires = listOf("mcu#3", "mcu#4"),
                    needsBoard = true
                ),
                Section(
                    "UART",
                    "完成 UART 收发与波特率配置，并能定位一次收发失败的原因",
                    "实现一次收发并对照示波/串口助手记录；对一次故意配错的波特率定位原因",
                    "能跑通 UART 收发，并能解释一次失败配置的错在哪一位",
                    requires = listOf("mcu#5"),
                    needsBoard = true
                ),
                Section(
                    "ADC 与 DMA",
                    "理解采样、通道选择与 DMA 搬运的关系",
                    "采一路模拟量并用 DMA 搬到内存，画出数据流向",
                    "能完成一次 ADC+DMA 采样并解释采样率与搬运的关系",
                    requires = listOf("mcu#5"),
                    needsBoard = true
                ),
                Section(
                    "I²C 与 SPI",
                    "理解两种总线的时序与主从分工，能选择合适总线",
                    "分别写出一次 I²C 写与一次 SPI 传输的时序，并说明选型差异",
                    "能画出两种总线的时序差异，并说明在什么场景下选哪一个",
                    requires = listOf("mcu#5"),
                    needsBoard = true
                ),
                Section(
                    "综合练习",
                    "把时钟、GPIO、定时器与串口组合成一个可复现的小系统",
                    "做一个带串口输出与定时翻转的小系统，记录接线、配置与现象",
                    "小系统能在断电重上电后复现，并能解释每个模块的作用",
                    requires = listOf("stm32#1", "stm32#2", "stm32#3"),
                    needsBoard = true
                )
            )
        ),
        Course(
            id = "freertos", name = "FreeRTOS", dayOfWeek = DayOfWeek.SATURDAY,
            startMinute = hhmm("14:00"), endMinute = hhmm("15:30"), minutes = 90,
            prerequisite = "stm32",
            material = "FreeRTOS 内核源码与配套例程；板上移植需要前一步的 STM32 工程。版本未经核实前不写。",
            sections = listOf(
                Section(
                    "并发、任务状态与调度",
                    "理解就绪、运行、阻塞与挂起的含义，以及抢占发生的时机",
                    "画出状态转换图并标出每条转换的触发条件",
                    "能画出任务状态转换图，并说明每个状态由什么事件进入",
                    requires = listOf("stm32#0"),
                    needsBoard = false
                ),
                Section(
                    "任务创建与延时",
                    "掌握任务函数、栈大小与延时 API 的关系",
                    "创建两个任务并用延时切换，打印各自运行的证据",
                    "能创建并调试两个任务，解释栈大小选择依据",
                    requires = listOf("freertos#0"),
                    needsBoard = true
                ),
                Section(
                    "任务调度",
                    "理解优先级与时间片如何决定谁先跑",
                    "改变优先级与时间片，记录调度顺序变化并解释",
                    "能通过实验说明优先级与时间片各自如何影响执行顺序",
                    requires = listOf("freertos#1"),
                    needsBoard = true
                ),
                Section(
                    "队列",
                    "理解队列的阻塞语义与深度对实时性的影响",
                    "用队列在两个任务间传数据，故意写满一次并记录现象",
                    "能完成一次跨任务数据传递，并解释队列满时的行为",
                    requires = listOf("freertos#1"),
                    needsBoard = true
                ),
                Section(
                    "信号量与互斥量",
                    "区分二者的适用场景，理解优先级反转与优先级继承",
                    "用互斥量保护共享资源，并构造一次优先级反转现象",
                    "能说明互斥量与信号量的差别，并给出一次优先级反转的实验记录",
                    requires = listOf("freertos#3"),
                    needsBoard = true
                ),
                Section(
                    "软件定时器",
                    "理解软件定时器回调与任务上下文的差别",
                    "建立两个周期不同的软件定时器并观察回调顺序",
                    "能跑通软件定时器并说明回调在什么上下文执行",
                    requires = listOf("freertos#2"),
                    needsBoard = true
                ),
                Section(
                    "综合实验",
                    "把任务、队列与互斥量组合成一个完整的小实验",
                    "做一个多任务协作实验，写清现象与结论",
                    "小实验可复现，结论能解释线程交互结果",
                    requires = listOf("freertos#4", "freertos#5"),
                    needsBoard = true
                )
            )
        ),
        Course(
            id = "database", name = "数据库", dayOfWeek = DayOfWeek.SUNDAY,
            startMinute = hhmm("09:00"), endMinute = hhmm("10:30"), minutes = 90,
            prerequisite = null,
            material = "用户实际在用的数据库与其文档。版本与特性未经核实前不写。",
            sections = listOf(
                Section(
                    "关系模型与基本 SQL",
                    "理解关系、元组与主键外键，能写基础查询",
                    "对一张真实表写出查询、更新与删除，并核对受影响行数",
                    "能独立完成建表、插入与三类查询，并解释结果行数"
                ),
                Section(
                    "连接、聚合与子查询",
                    "掌握内连接、外连接、聚合与子查询的写法差异",
                    "把同一个统计需求用连接与子查询各写一遍，比对结果",
                    "能用两种写法得到同一结果，并说明各自代价差异"
                ),
                Section(
                    "键、约束与规范化",
                    "理解候选键、主键、外键与范式，能判断一张表的结构问题",
                    "给一张设计不合理的关系找出冗余并拆表，解释拆分依据",
                    "能指出给定关系中的冗余并给出拆表方案"
                ),
                Section(
                    "索引与执行计划",
                    "理解索引结构与代价，能读执行计划定位慢查询",
                    "为一条慢查询加索引并对比执行计划变化",
                    "能用执行计划解释一次加索引前后的差异"
                ),
                Section(
                    "事务与并发",
                    "理解 ACID、隔离级别与丢失更新/不可重复读",
                    "用两个会话复现一次不可重复读，并给出隔离级别调整后的结果",
                    "能复现一次并发异常并说明隔离级别如何影响它"
                )
            )
        ),
        Course(
            id = "compiler", name = "编译原理", dayOfWeek = DayOfWeek.SUNDAY,
            startMinute = hhmm("10:45"), endMinute = hhmm("12:15"), minutes = 90,
            prerequisite = null,
            material = "龙书或用户手头的教材；页码与课后题未经核实前不写。",
            sections = listOf(
                Section(
                    "语言处理流程",
                    "理解编译各阶段的输入输出与整体流程",
                    "画出从前端到目标代码的流水线，标出每阶段产物",
                    "能画出完整流程并说明每阶段的输入输出"
                ),
                Section(
                    "词法分析",
                    "理解正则文法、最长匹配与 token 流，能手算一次扫描",
                    "对一段源码手算 token 序列，并解释一处最长匹配的歧义",
                    "能对给定源码给出 token 序列并说明歧义如何消解"
                ),
                Section(
                    "文法与语法分析",
                    "理解上下文无关文法与自顶向下/自底向上分析的取舍",
                    "为一个小语言写文法，并用递归下降或 LR 思路推导一棵分析树",
                    "能给出一个完整文法并推导指定串的推导过程"
                ),
                Section(
                    "语义分析与符号表",
                    "理解类型检查、作用域与符号表结构",
                    "为一个带作用域的小程序画符号表并标出遮蔽关系",
                    "能说明一次遮蔽查找的查找路径"
                ),
                Section(
                    "中间表示",
                    "理解三地址码与基本块划分",
                    "把一段语句翻译成三地址码，并划分基本块",
                    "能完成一次三地址码翻译并正确划分基本块"
                ),
                Section(
                    "基础优化与代码生成",
                    "理解常量折叠、公共子表达式与寄存器分配的基本思路",
                    "对一段中间代码做一次局部优化并写出结果与理由",
                    "能指出一次优化机会并说明为什么等价"
                )
            )
        ),
        Course(
            id = "agent", name = "AI Agent", dayOfWeek = DayOfWeek.SUNDAY,
            startMinute = hhmm("14:00"), endMinute = hhmm("15:30"), minutes = 90,
            prerequisite = null,
            material = "用户已有的大模型服务凭据与官方文档。没有凭据时只做明确标注的模拟练习。",
            sections = listOf(
                Section(
                    "模型输入输出与结构化结果",
                    "理解提示输入、模型输出与结构化结果的边界",
                    "把一次自由文本输出改成结构化字段，并说明校验点",
                    "能让一次调用返回可校验的结构化结果",
                    needsCredentials = true
                ),
                Section(
                    "工具定义与调用",
                    "理解工具描述、入参校验与调用失败的处理",
                    "为一个函数写工具定义，故意传错参数看校验如何拦截",
                    "能定义并校验一个工具调用，失败时给出可读错误",
                    needsCredentials = true
                ),
                Section(
                    "多步执行循环与停止条件",
                    "设计执行循环的步数上限、超时与停止条件",
                    "实现一个带上限的循环，并构造一次必须提前停止的情况",
                    "能说明循环在什么条件下停止，并给出一个提前停止的实例",
                    needsCredentials = true
                ),
                Section(
                    "状态与记忆",
                    "区分会话状态与长期记忆，知道各自何时该用",
                    "设计一次会话状态与一次记忆写入，并说明取舍",
                    "能解释一次状态读写发生在哪一步"
                ),
                Section(
                    "检索",
                    "理解检索的切分、召回与重排，以及它如何影响答案",
                    "对同一问题比较有无检索的输出差异并解释原因",
                    "能说明一次检索如何改变答案"
                ),
                Section(
                    "日志、失败恢复与小型评测",
                    "让 Agent 可观测、可重放，并用小评测集判定改动好坏",
                    "给执行过程加结构化日志并跑一个 5 条的小评测集",
                    "能从日志复现一次失败，并用评测集说明改动是否有效"
                )
            )
        )
    )

    val byId: Map<String, Course> = courses.associateBy { it.id }

    /** Runtime parents for LearningTask's Room foreign key; exam assets stay unchanged. */
    fun syllabusNodes(): List<SyllabusNode> = courses.mapIndexed { index, course ->
        SyllabusNode(course.nodeId, SUBJECT_ID, "", course.name, PARENT, "",
            course.sections.first().objective, course.sections.first().practice,
            course.sections.size, course.material, "遵守本节真实前置与环境依赖", 10000 + index)
    }

    /** 某个周末日要上的课（周六 3 门、周日 3 门）。 */
    fun coursesOn(dayOfWeek: DayOfWeek): List<Course> = courses.filter { it.dayOfWeek == dayOfWeek }

    /** 某天是不是周末拓展日。 */
    fun isWeekend(day: LocalDate): Boolean =
        day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY

    /** 某门课的真实完成小节数：只认做完的任务与已掌握记录，"排过了"不算。 */
    fun completedSections(source: StudySnapshot, courseId: String): Int {
        val fromTasks = source.tasks.filter { it.nodeId == byId[courseId]?.nodeId && it.finished() }
            .mapNotNull { task ->
                TaskScopes.declaredUnit(task).substringBefore('#').let { _ ->
                    TaskScopes.parseUnit(TaskScopes.declaredUnit(task))?.sectionIndex
                }
            }
            .filter { it >= 0 }
        val fromMastery = source.mastery.filter { it.nodeId == byId[courseId]?.nodeId && it.state in 2..4 }.size
        return maxOf(fromTasks.maxOrNull()?.plus(1) ?: 0, fromMastery)
    }

    /** 某节内容的前置单元（`<节点>#<小节>`），用于 [Course.sections] 的 requires 解析。 */
    fun sectionUnit(courseId: String, sectionIndex: Int) = byId[courseId]?.sectionUnitId(sectionIndex).orEmpty()

    /** 一段内容的单元在前置上是否已经**真完成**。 */
    fun prerequisiteMet(source: StudySnapshot, unit: String): Boolean {
        // 单元写法是 `<节点>#<小节>` 或 `<节点>#<小节>#<步>`，节点带 weekend- 前缀。
        val parts = unit.split('#')
        val courseId = parts.getOrNull(0).orEmpty().removePrefix(NODE_PREFIX)
        val course = byId[courseId] ?: return false
        val sectionIndex = parts.getOrNull(1)?.toIntOrNull() ?: return false
        if (course.prerequisite != null && completedSections(source, course.prerequisite) == 0) return false
        return completedSections(source, courseId) > sectionIndex
    }

    /**
     * 一段内容当前**为什么**排不了。
     *
     * 空串表示可以排；非空是要写进内部审计的原因，不进前台缺口清单。
     */
    fun blockedReason(source: StudySnapshot, course: Course, sectionIndex: Int): String {
        val section = course.sections.getOrNull(sectionIndex) ?: return "没有这一节的内容"
        val unmet = section.requires.filterNot { prerequisiteMet(source, it) }
        if (unmet.isNotEmpty()) return "前置未完成：${unmet.joinToString("、")}"
        // 2026-10-23：环境未确认**不再**整节挡掉。板卡/凭据没就绪时，
        // 这一节仍然有真实可学的理论正文与五题卷，排进来并在材料里写明
        // 「当前可做」与「真实实操待环境就绪后补做」；完成判据按环境状态如实收窄。
        // 整节挡掉会让这一门课永远学不到，而用户手里未必有板卡。
        return ""
    }

    /** 这一门课当前该排第几节。 */
    fun nextSectionIndex(source: StudySnapshot, course: Course): Int = completedSections(source, course.id)

    private fun hhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

    /**
     * 周末拓展任务的材料全文。
     *
     * [FoundationHorizon]（全程投影）与 [GentlePlanner]（近程逐日）**共用这一份**，
     * 两条路径不会写出两种材料口径。
     *
     * @param predicted 还没真完成、只是排在前面的小节；写明"预测依赖"，不当作已经学过。
     * @param shiftedTo 实际落位时段与模板不同时给出；为 null 表示落在模板时段内。
     */
    fun material(
        course: Course,
        section: Section,
        sectionIndex: Int,
        unit: String,
        startMinute: Int,
        predicted: List<String>,
        shiftedTo: Int?,
        env: WeekendEnvironment.State = WeekendEnvironment.State()
    ): String = buildString {
        val deps = (course.prerequisite?.let { "$it（课程前置）" } ?: "无") + "；本节前置 " +
            (if (section.requires.isEmpty()) "无" else section.requires.joinToString("、"))
        val needsEnv = section.needsBoard || section.needsCredentials
        val ready = !needsEnv || env.readyFor(section)
        appendLine("书籍：${course.material}")
        appendLine("小步序号：${sectionIndex + 1}")
        appendLine("章节：$PARENT → ${course.name}")
        appendLine("今天只读：${section.objective}")
        if (section.content.isNotBlank()) appendLine("教学正文：${section.content}")
        if (needsEnv && section.prepared.isNotBlank()) appendLine("当前可做：${section.prepared}")
        appendLine("今天只做：${section.practice}")
        appendLine(
            "完成判据：" + if (ready) {
                section.done
            } else {
                (section.preparedDone.ifBlank { section.done }) +
                    "；真实" + (if (section.needsBoard) "板卡实验" else "模型调用") +
                    "待你确认环境后补做，本节完成只记准备与对应5题"
            }
        )
        appendLine("收尾：完成对应5题小测；时间到了可以停，不追加整章任务。")
        // 2026-10-23：轮次写「拓展」，与任务类型 [KIND] 一致。
        // 导出与筛选都按轮次字面匹配（FoundationHorizon.exportPlanTasks 断言轮次==kind），
        // 写成「基础」会让周末任务混进考研基础轮次的计数与题卷口径里。
        appendLine("轮次：$KIND")
        appendLine("单元：$unit")
        appendLine("学习线：${course.id}")
        appendLine("小节：${section.label}")
        appendLine("范围：${section.label} · 第1/1步")
        appendLine("依赖：$deps")
        if (predicted.isNotEmpty()) {
            appendLine("预测依赖：${predicted.joinToString("、")} 尚未真实完成，这一节按排在前面处理，不当作已经学过")
        }
        if (needsEnv) appendLine("环境状态：${env.noteFor(section)}")
        appendLine("学习目标：${section.objective}")
        // 题卷绑定按单元身份走，与考研主线同一个协议：绑定 id 写清楚，
        // 有没有卷由题库如实回答（没有卷的单元界面显示缺卷，不假装有）。
        appendLine("绑定：task-quiz:h6:$unit")
        if (shiftedTo != null) {
            appendLine(
                "时段说明：模板时段 ${hhmm(course.startMinute)}–${hhmm(course.endMinute)} 里没有 ${course.minutes} 分钟连续空档，" +
                    "按合法空档顺延到 ${hhmm(shiftedTo)}。块长不变，不压缩内容，也不占用工作日。"
            )
        }
    }

    /** 这一节的前置里，哪些只是"排在前面"而不是真完成。 */
    fun predictedDependencies(source: StudySnapshot, section: Section): List<String> =
        section.requires.filterNot { prerequisiteMet(source, sectionUnit(it.substringBefore('#'), it.substringAfter('#').toIntOrNull() ?: 0)) }
}
