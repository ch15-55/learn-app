package cn.yanxu.study.ui

import cn.yanxu.study.data.QuizMiss

/**
 * R01：小测状态只有真实的几种，不再统一显示“小测还在准备”。
 * answer / review 可以进入；其余是缺卷原因，明确说明差在哪一步。
 */
object QuizLabels {
    fun action(state: String): String? = when (state) {
        "answer" -> "做5道题"
        "review" -> "查看测验结果"
        else -> null
    }

    fun short(state: String): String = when (state) {
        "answer" -> "定制小测 · 5题"
        "review" -> "可查看已提交的小测"
        QuizMiss.NO_SCOPE -> "未定位到本书范围"
        QuizMiss.NO_PAPER -> "本节暂无五题题稿"
        QuizMiss.VOCAB_WAITING -> "词汇按实际记录出题"
        QuizMiss.BIND_FAILED -> "配卷未成功 · 重开再试"
        QuizMiss.INCOMPLETE -> "题卷不完整"
        else -> "本节暂无五题题稿"
    }
}
