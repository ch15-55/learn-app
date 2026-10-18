package cn.yanxu.study.engine

/** User confirmed the complete edition intended for the December 2026 examination. */
object OwnedBooks {
    const val EDITION="2026年12月初试适用版（2027考研）"
    private val mathLectures=mapOf(
        8 to 2,9 to 1,10 to 1,11 to 1,12 to 1,13 to 3,14 to 4,15 to 3,
        16 to 6,17 to 6,18 to 6,19 to 5,20 to 5,21 to 5,22 to 8,23 to 9,24 to 9,25 to 8,26 to 9,27 to 9,28 to 10,
        29 to 15,30 to 15,31 to 15,32 to 17,33 to 13,34 to 13,35 to 13,36 to 13,37 to 13,38 to 14,39 to 18,40 to 18,
        41 to 18,42 to 18,43 to 18,44 to 18,45 to 16,46 to 16,47 to 16,48 to 16)
    fun book(id:String)=when {
        id.startsWith("math-")->when(id.substringAfterLast('-').toIntOrNull()){
            in 1..7->"张宇《基础30讲·高等数学分册》配套《零基础通关讲义》"
            in 49..56->"张宇《基础30讲·线性代数分册》"
            in 57..66->"张宇《基础30讲·概率论与数理统计分册》"
            else->"张宇《基础30讲·高等数学分册》"
        }
        id.startsWith("cs-")->when(id.substringAfterLast('-').toIntOrNull()){
            in 97..107->"王道《2027年计算机组成原理考研复习指导》"
            in 118..128->"王道《2027年计算机网络考研复习指导》"
            in 108..117->"王道《2027年操作系统考研复习指导》"
            else->"王道《2027年数据结构考研复习指导》"
        }
        id.startsWith("english-")->"张剑黄皮书·英语一历年真题解析（2026年12月初试适用版）"
        else->""
    }
    fun location(id:String,step:Int):String? = sections(id)?.let{ it[(step-1).coerceIn(0,it.lastIndex)] }

    /** 该知识点在书里可推进的小节列表；没有章节信息时按一个小节处理。 */
    fun sections(id:String):List<String>? {
        val number=id.substringAfterLast('-').toIntOrNull() ?: return null
        if(id.startsWith("math-"))return mathLectures[number]?.let{listOf("第${it}讲")}
        if(!id.startsWith("cs-"))return null
        return when(number){
            97->listOf("1.2 系统层次结构","1.3 性能指标")
            98->listOf("2.1 数制与编码","2.3 浮点数")
            99->listOf("2.2 运算方法和运算电路")
            100->listOf("3.1 存储器概述","3.2 主存储器","3.3 主存与CPU连接")
            101->listOf("3.5 高速缓冲存储器")
            102->listOf("3.6 虚拟存储器")
            103->listOf("4.1 指令系统","4.2 寻址方式")
            104->listOf("5.1 CPU基本结构","5.2 指令执行过程","5.3 数据通路","5.4 控制器")
            105->listOf("5.6 指令流水线")
            106->listOf("第6章 总线")
            107->listOf("第7章 输入/输出系统")
            118->listOf("1.1 计算机网络概述 · 讲解p1–8，习题p9起","1.2 体系结构与参考模型 · 讲解p15–21，习题p22起")
            119->listOf("2.1 通信基础 · 讲解p30–34，习题p35起","2.2 传输介质 · 讲解p42–44，习题p44起","2.3 物理层设备 · 讲解p46，习题p47起")
            120->listOf("3.3 差错控制 · 讲解p56–58，习题p59起","3.4 流量控制与可靠传输 · 讲解p61–66，习题p67起")
            121->listOf("3.6 局域网 · 讲解p87–99，习题p100起","3.8 数据链路层设备 · 讲解p117–120，习题p120起")
            122->listOf("4.2 IPv4 · 讲解p137–150，习题p151起")
            123->listOf("4.3 IPv6 · 讲解p181–184，习题p184起","4.4 路由协议 · 讲解p186–195，习题p196起")
            124->listOf("4.2.5 ARP · p147–148","4.2.6 DHCP · p149","4.2.7 ICMP · p150","4.2.3 NAT · p144–145")
            125->listOf("5.2 UDP · 讲解p229–230，习题p231起","5.3.1–5.3.4 TCP · p236–241，习题p246起")
            126->listOf("5.3.5–5.3.6 TCP流量与拥塞控制 · p242–245，习题p246起")
            127->listOf("6.2 DNS · 讲解p270–272，习题p273起","6.5 万维网与HTTP · 讲解p289–294，习题p295起","6.3 FTP · 讲解p277，习题p278起","6.4 电子邮件 · 讲解p283–285，习题p286起")
            128->listOf("第1–6章综合：从已记录的跨层错题继续，不追加整套题")
            else->null
        }
    }

    /** 该知识点的小节总数，未知时按 1 处理。 */
    fun sectionCount(id:String):Int = sections(id)?.size ?: 1
}
