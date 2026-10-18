package cn.yanxu.study.engine

object Encouragement {
    fun daily(completed:Int,total:Int,minutes:Long)=when {
        total==0->"留出休息，也是在照顾长期的学习。"
        completed>=total->"今天的安排已完成。认真学过的这一小步，值得肯定。"
        completed>0->"已经完成 $completed 项了。按自己的节奏，继续下一小步。"
        minutes>0->"你已经开始行动了。先把眼前这一件事学明白。"
        else->"不必一下子做到最好，先从今天的第一小步开始。"
    }
    fun quiz(correct:Int)=when(correct) {
        5->"这5道题都答对了，给自己的认真一点肯定。下次再试着独立讲清原理。"
        4->"大部分内容已经答对了。把这一处疑问弄清楚，就是新的进步。"
        2,3->"你已经找到会的部分，也找到了下一步。一次只弄懂一个卡点就很好。"
        else->"这次测验帮你找到了起点。错题是线索，回到基础，再试一次就好。"
    }
    const val reflection="愿意回看今天，就已经在为明天积累方法。累的时候，也可以先休息。"
    const val completed="你又认真完成了一次学习。进步可以很小，但这一步是你自己走出来的。"
}
