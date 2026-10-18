package cn.yanxu.study.engine

data class LocalExplanation(val h:String,val t:String)
data class LocalExample(val no:Int,val type:String,val stem:String,val solution:List<String>?,val answer:String,val page:Int)
data class LocalStudyPoint(val code:String,val title:String,val definition:String,val rules:List<String>,val trap:String,val explanations:List<LocalExplanation>,val examples:List<LocalExample>,val firstPage:Int,val lastPage:Int)
data class LocalStudyLibrary(val title:String,val pdfFile:String,val points:List<LocalStudyPoint>) {
    fun forNode(id:String):List<LocalStudyPoint> {
        val number=id.substringAfterLast('-').toIntOrNull() ?: return emptyList()
        if(!id.startsWith("cs-") || number !in 118..128)return emptyList()
        val selected=points.filter{p->when(number){
            118->p.code in listOf("1.1","1.2","1.3","1.4","1.5","1.6")
            119->p.code.startsWith("2.") || p.code in listOf("1.7","1.8")
            120,121->p.code.startsWith("3.")
            122,123,124->p.code.startsWith("4.")
            else->p.code.startsWith("5.")
        }}
        val keywords=when(number){121->listOf("以太","MAC","VLAN","交换");123->listOf("路由","IPv6");124->listOf("ARP","DHCP","ICMP","NAT");125->listOf("TCP","UDP","可靠");126->listOf("拥塞","流量","窗口");127->listOf("HTTP","DNS","应用","FTP","邮件");else->emptyList()}
        return if(keywords.isEmpty())selected else selected.filter{p->keywords.any{p.title.contains(it,ignoreCase=true)}}.ifEmpty{selected}
    }
}
