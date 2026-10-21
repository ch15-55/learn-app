package cn.yanxu.study.engine

import kotlin.random.Random

/** Parameterized problems supplement recall cards with calculation and execution. */
object AppliedQuiz {
    fun questions(nodeId:String,seed:Int):List<QuizQuestion> {
        val r=Random(seed)
        fun q(index:Int,prompt:String,options:List<String>,answer:Int,why:String)=
            QuizQuestion("$nodeId:applied:$seed:$index",prompt,options,listOf(answer),why)
        return when(nodeId) {
            "math-008"->{
                val k=r.nextInt(2,10)
                listOf(q(1,"数列 aₙ=$k+1/n 的极限是多少？",listOf("0","1",k.toString(),"不存在"),2,"1/n趋于0，所以常数项${k}保留。"),
                    q(2,"aₙ=(−1)ⁿ+$k。偶数项与奇数项的极限分别为${k+1}与${k-1}。aₙ是否收敛？",listOf("收敛于$k","收敛于${k+1}","收敛于${k-1}","不收敛"),3,"两条子列有不同极限，因此原数列不收敛；有界不能推出收敛。"),
                    q(3,"aₙ=$k−1/n。已知它单调递增且上界为$k，可使用哪条结论判断收敛？",listOf("有界数列必收敛","单调有界准则","无界数列必收敛","单调数列必收敛"),1,"必须同时具备单调和有界；这里两项条件均成立。"))
            }
            "math-009"->{
                val a=r.nextInt(2,6)
                listOf(q(1,"lim(x→$a) (x²−${a*a})/(x−$a) 等于多少？",listOf("0",(2*a).toString(),a.toString(),"不存在"),1,"分子分解为(x−$a)(x+$a)，约去后代入得${2*a}。"),
                    q(2,"lim(x→0) x/|x| 的结果是？",listOf("1","−1","0","不存在（左右极限不同）"),3,"左侧为−1、右侧为1，左右极限不相等，所以极限不存在。"),
                    q(3,"f(x)=x+1（x<1）, f(1)=2, f(x)=x²+k（x>1）。若 f 在 x=1 连续，k 等于多少？",listOf("0","1","2","4"),1,"连续要三件事相等：左极限 2、函数值 f(1)=2、右极限 1+k，故 k=1。"))
            }
            "math-010"->{
                listOf(q(1,"当 x→0 时，1−cos x 与下列哪一项是等价无穷小？",listOf("x","x²/2","x³","1"),1,"1−cos x ~ x²/2，所以 lim(1−cos x)/x²=1/2。"),
                    q(2,"lim(x→0) (tan x − sin x)/x³ 等于多少？",listOf("0","1/2","1","不存在"),1,"tan x−sin x = sin x(1−cos x)/cos x ~ x·(x²/2)=x³/2。"),
                    q(3,"当 x→0 时，下列哪一组是同阶但不等价的无穷小？",listOf("x 与 2x","x 与 x²","sin x 与 x","x² 与 x³"),0,"x 与 2x 比值趋于2，是同阶但不等价；等价要求比值趋于1。"))
            }
            "math-011"->{
                val k=r.nextInt(2,6)
                listOf(q(1,"lim(n→∞)(1+1/n)ⁿ 等于多少？",listOf("1","2","e","不存在"),2,"这是第二个重要极限的标准形式，结果为 e。"),
                    q(2,"lim(x→∞)(1+$k/x)^x 等于多少？",listOf("e","e^$k","$k","1"),1,"令 t=x/$k，原式=(1+1/t)^(t·$k) → e^$k。"),
                    q(3,"lim(x→0) sin(${k}x)/x 等于多少？",listOf("1","$k","1/$k","0"),1,"sin(${k}x)/x = $k·sin(${k}x)/(${k}x) → $k。"))
            }
            "math-013"->{
                val a=r.nextInt(3,7)
                listOf(q(1,"f(x)=x²，f′($a) 等于多少？",listOf(a.toString(),(2*a).toString(),(a*a).toString(),"0"),1,"f′(x)=2x，代入得${2*a}。"),
                    q(2,"lim(h→0)((a+h)²−a²)/h 等于多少？",listOf("a","2a","a²","1"),1,"展开后约去 h，得 2a+h→2a；这就是导数的定义。"),
                    q(3,"若 f 在 x₀ 可导，下列哪项一定成立？",listOf("f 在 x₀ 连续","f 在 x₀ 有极值","f′在 x₀ 连续","f 在 x₀ 单调"),0,"可导必连续，反之不成立；导数连续是更强条件。"))
            }
            "cs-097"->{
                val instructions=r.nextInt(2,8);val cpi=r.nextInt(2,5);val mhz=100
                val time=instructions*cpi*10
                listOf(q(1,"某程序执行${instructions}百万条指令，平均CPI=$cpi，主频${mhz}MHz。CPU执行时间为？",listOf("${time}ms","${time*10}ms","${time}秒","${time*100}ms"),0,"时间=指令数×CPI÷频率=$instructions×10⁶×$cpi÷10⁸秒=${time}ms。"),
                    q(2,"同一程序，A主频2GHz、CPI=4；B主频1GHz、CPI=1。指令数相同，哪台CPU执行更快？",listOf("A快2倍","B快2倍","一样快","只凭这些条件无法比较"),1,"每条指令A耗时2ns，B耗时1ns，所以B快2倍。"),
                    q(3,"两类指令各占25%和75%，CPI分别为1和3，平均CPI为多少？",listOf("2","1.5","2.5","3"),2,"按执行频率加权：0.25×1+0.75×3=2.5。"))
            }
            "cs-118"->{
                val bits=r.nextInt(2,9)*1000
                listOf(q(1,"长度为${bits}bit的报文，在1Mbps链路上的发送时延是多少？",listOf("${bits/1000}ms","${bits/1000}秒","${bits}ms","1ms"),0,"发送时延=L/R=$bits/10⁶秒=${bits/1000}ms，与链路距离无关。"),
                    q(2,"链路长2000km，传播速度为2×10⁸m/s。传播时延为？",listOf("1ms","10ms","100ms","1s"),1,"距离2×10⁶m，除以2×10⁸m/s得0.01s=10ms。"),
                    q(3,"10Mbps链路的单程传播时延为20ms，带宽时延积为多少比特？",listOf("200bit","20000bit","200000bit","2000000bit"),2,"10×10⁶bit/s ×0.02s=200000bit，表示传播途中可容纳的比特量。"))
            }
            "cs-098"->{
                val n=r.nextInt(3,20)
                val code=256-n
                listOf(q(1,"−$n 的 8 位补码是？",listOf("0x"+(code.toString(16).uppercase().padStart(2,'0')),"0x"+(n.toString(16).uppercase().padStart(2,'0')),"0x"+((255-n).toString(16).uppercase().padStart(2,'0')),"0x"+((code+1).toString(16).uppercase().padStart(2,'0'))),0,"补码 = 2⁸−$n = $code，即 0x"+(code.toString(16).uppercase().padStart(2,'0'))+"。"),
                    q(2,"8 位补码能表示的整数范围是？",listOf("0～255","−127～127","−128～127","−128～128"),2,"最高位作符号位，负数多表示一个，范围是−128～127。"),
                    q(3,"8 位补码中，127+1 的运算结果是？",listOf("128","−128（溢出）","0","−127"),1,"127+1 超出正数上限，按位加得 1000 0000，解释为−128，属于溢出。"))
            }
            "cs-101"->{
                val lines=r.nextInt(4,9)
                val block=r.nextInt(2,5)*16
                val addr=r.nextInt(1,50)*16
                val line=(addr/block)%lines
                val rows=listOf(line,(line+1)%lines,(line+2)%lines,(line+3)%lines)
                listOf(q(1,"直接映射 Cache 有 $lines 行，块大小 $block B。主存地址 ${addr} 映射到哪一行？",rows.map{"第${it}行"},0,"行号 = (${addr}/$block) mod $lines = $line。"),
                    q(2,"Cache 命中率 90%，命中时 1 个周期、缺失时 100 个周期，平均访问时间约为？",listOf("1.0","10.9","90","100"),1,"0.9×1 + 0.1×100 = 10.9 个周期。"),
                    q(3,"直接映射的主要缺点是？",listOf("硬件成本最高","冲突缺失较多","不能使用 SRAM","无法按块传输"),1,"一个主存块只能进固定行，块冲突时即使有空行也会缺失。"))
            }
            "cs-105"->{
                val k=r.nextInt(3,6)
                val n=r.nextInt(5,12)
                val cycles=k+n-1
                // 非流水执行 n 条指令需 n×k 个周期；流水需 k+n−1 个周期；加速比=(n×k)/(k+n−1)。
                // 原实现把非流水周期写成 k（少了指令数 n），既算错也可能在 k==n 时与 n 选项撞成重复项。
                val noPipeCycles=n*k
                val speed=((n.toDouble()*k)/cycles)
                val speedText=String.format(java.util.Locale.US,"%.2f",speed)
                val noPipeText=String.format(java.util.Locale.US,"%.2f",noPipeCycles.toDouble())
                listOf(q(1,"$k 段流水线，每段 1 个周期，连续执行 $n 条指令需要多少周期？",listOf((n*k).toString(),cycles.toString(),(n+k).toString(),(cycles+2).toString()),1,"首条填满 $k 段，之后每条加 1 个周期：$k+$n−1 = $cycles。"),
                    q(2,"上述流水线的加速比约为？",listOf(noPipeText,speedText,"$n","1.00"),1,"非流水 $n×$k=$noPipeCycles 周期，流水 $cycles 周期，比值 ${noPipeCycles}/$cycles=$speedText。"),
                    q(3,"流水线中「后一条指令需要前一条的结果」属于哪类冒险？",listOf("结构冒险","数据冒险","控制冒险","存储冒险"),1,"这是数据冒险（RAW），需要转发或停顿解决。"))
            }
            "cs-119"->{
                val w=r.nextInt(2,6)*500
                val m=1 shl r.nextInt(2,4)
                val bits=Integer.numberOfTrailingZeros(m)
                val nyquist=2*w*bits
                listOf(q(1,"带宽 ${w}Hz 的理想低通信道，采用 ${m} 级电平，奈奎斯特极限速率是多少？",listOf("${2*w} bit/s","${nyquist} bit/s","${w} bit/s","${w*8} bit/s"),1,"C = 2W·log₂M = 2×$w×$bits = $nyquist bit/s。"),
                    q(2,"信噪比 30 dB、带宽 3000 Hz，香农极限约为多少？",listOf("3000 bit/s","6000 bit/s","约 29900 bit/s","约 30000 bit/s"),2,"30 dB 即 S/N=1000，C=3000×log₂(1001)≈29900 bit/s。"),
                    q(3,"奈奎斯特与香农分别受什么限制？",listOf("都只受带宽限制","前者受带宽与电平数，后者受带宽与信噪比","都只受信噪比限制","都只受介质长度限制"),1,"奈氏看带宽与码元级数，香农看带宽与信噪比。"))
            }
            "cs-122"->{
                val sub=listOf(2,4,8)[r.nextInt(0,3)]
                val bits=Integer.numberOfTrailingZeros(sub)
                val prefix=24+bits
                val perSubnet=1 shl (32-prefix)
                val usable=perSubnet-2
                val lastOctet=256-(1 shl (8-bits))
                listOf(q(1,"192.168.1.0/24 等分为 $sub 个子网，每个子网可用主机地址是多少？",listOf(perSubnet.toString(),usable.toString(),(usable+1).toString(),"254"),1,"借 $bits 位后前缀 /$prefix，每子网 $perSubnet 个地址，去掉网络与广播为 $usable。"),
                    q(2,"上述子网划分后的子网掩码是？",listOf("255.255.255.0","255.255.255.$lastOctet","255.255.254.0","255.255.255.255"),1,"前缀 /$prefix 对应掩码末段 $lastOctet。"),
                    q(3,"路由器转发分组时，最长前缀匹配的含义是？",listOf("选择前缀最长的匹配路由","选择跳数最少的路径","选择带宽最大的链路","随机选择一条默认路由"),0,"同时匹配多条时选前缀最长（最具体）的那条。"))
            }
            "cs-125"->{
                val seq=r.nextInt(1,2000)
                val n=r.nextInt(100,900)
                val window=listOf(500,1000,1500,2500,3000)[r.nextInt(0,5)]
                listOf(q(1,"TCP 发送方已发送到序号 $seq，再发送 $n 字节，下一字节序号是？",listOf("${seq+n}","${seq+n-1}","${seq}","${seq-n}"),0,"序号按字节编号，下一字节序号 = 已发送序号 + 字节数。"),
                    q(2,"接收窗口 $window 字节、发送方还有 2000 字节待发，本次最多可发送多少？",listOf("${maxOf(window,2000)} 字节","${minOf(window,2000)} 字节","${window+2000} 字节","0 字节"),1,"受接收窗口与待发数据双重限制，取两者较小值。"),
                    q(3,"三次握手中，第三次握手的主要作用是？",listOf("确认客户端的发送能力","确认服务端已收到客户端的 SYN，并完成双向确认","协商窗口大小","关闭连接"),1,"第三次 ACK 让服务端确认客户端已收到 SYN+ACK，避免历史连接误判。"))
            }
            "cs-126"->{
                val ssthresh=r.nextInt(16,31)
                // 慢启动每轮翻倍：1→2→4→…→2^k。首次达到 ssthresh 的轮数是满足 2^k>=ssthresh 的最小 k，
                // 即 ceil(log2(ssthresh))。原来的 32-numberOfLeadingZeros(ssthresh-1) 算的是位长，
                // 与轮数无关，会让答案恒为 27/28（恒错）。
                var rounds=0
                var reach=1
                while(reach<ssthresh){ reach*=2; rounds++ }
                val cwnd=r.nextInt(8,15)
                val half=maxOf(2,cwnd/2)
                listOf(q(1,"慢启动初始 cwnd=1 MSS、ssthresh=$ssthresh MSS，每轮翻倍。第几轮首次达到 ssthresh？",listOf(rounds.toString(),(rounds-1).toString(),(rounds+2).toString(),"$ssthresh"),0,"1→2→4→…→2^k，取满足 2^k≥$ssthresh 的最小 k，即 $rounds 轮（1→2→4→8→16）。"),
                    q(2,"超时发生时 cwnd=$cwnd MSS，超时后 cwnd 与 ssthresh 分别变为？",listOf("1 MSS 与 $half MSS","1 MSS 与 $ssthresh MSS","$cwnd 与 $half MSS","$cwnd 与 $ssthresh MSS"),0,"超时后 cwnd 置 1 MSS 重新慢启动；ssthresh 取超时前窗口的一半，即 ${cwnd}÷2=${half} MSS。"),
                    q(3,"快重传的触发条件是？",listOf("收到 3 个重复 ACK","超时定时器到期","收到 1 个重复 ACK","发送窗口用尽"),0,"连续 3 个重复 ACK 说明后续报文丢失，立即重传而不等超时。"))
            }
            "cpp-067"->{
                val a=r.nextInt(2,20);val b=r.nextInt(2,20)
                listOf(q(1,"执行 int a,b; std::cin>>a>>b; std::cout<<a+b; 输入 $a $b，输出什么？",listOf((a+b).toString(),(a+b+1).toString(),"$a $b","编译失败"),0,"顺序读入两个整数，输出它们的和${a+b}。"),
                    q(2,"想读取两个整数，哪条语句可用于标准输入？",listOf("std::cin << a << b;","std::cout >> a >> b;","std::cin >> a >> b;","std::cin = a+b;"),2,"输入流使用提取运算符>>，可连续读取。"),
                    q(3,"程序编译通过，输入0时却除零。接下来最合理的动作是什么？",listOf("认为所有测试都通过了","删掉测试输入0","改文件扩展名","补上边界检查并重跑测试"),3,"编译只检查部分语法和类型问题，边界输入仍需实际验证。"))
            }
            // 未实现专用变式的知识点返回空列表，由调用方回退到该知识点原题库；
            // 不要用通用“学习方法建议”冒充知识检测。
            else->emptyList()
        }
    }
}
