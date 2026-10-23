package cn.yanxu.study.engine

import cn.yanxu.study.data.StudySnapshot
import cn.yanxu.study.data.record

/**
 * 周末拓展课的**环境就绪状态**。
 *
 * 「未确认」不等于「已就绪」：
 * 板卡、配套工程、工具链、模型凭据只有**用户确认**或**已执行证据**才能变成就绪，
 * 不能因为「用户已经买了开发板」就推断工程可用，也不能因为「存在 Key」就推断调用成功。
 *
 * 状态存在既有的 `versions` 辅助表里（随备份一起导出），**不新建表、不另建账户体系**。
 */
object WeekendEnvironment {
    const val RECORD = "weekend-env:v1"

    data class State(
        /** 用户已确认：板卡与配套工程真的能用。 */
        val boardReady: Boolean = false,
        val boardNote: String = "",
        /** 用户已确认：模型凭据已配置且可用。 */
        val credentialsReady: Boolean = false,
        val credentialsNote: String = "",
        val toolchain: String = "",
        val model: String = ""
    ) {
        /** 这一节现在能不能按"真实实操"完成。 */
        fun readyFor(section: WeekendCourses.Section): Boolean = when {
            section.needsBoard -> boardReady
            section.needsCredentials -> credentialsReady
            else -> true
        }

        /** 写进材料里的环境说明：只说当前真实状态，不替用户猜。 */
        fun noteFor(section: WeekendCourses.Section): String = when {
            !section.needsBoard && !section.needsCredentials -> "本节不依赖板卡或模型凭据"
            section.needsBoard && boardReady ->
                "板卡与工程已由你确认就绪" + suffix("工具链", toolchain)
            section.needsBoard ->
                "板卡与工程未确认：先做理论准备与桌面推演，真实实验待你确认环境后补做" + suffix("备注", boardNote)
            section.needsCredentials && credentialsReady ->
                "模型凭据已配置并由你确认可用" + suffix("模型", model)
            else ->
                "模型凭据未配置：只做明确标注的模拟练习，不说成真实模型调用" + suffix("备注", credentialsNote)
        }

        private fun suffix(label: String, value: String): String =
            if (value.isBlank()) "" else "（$label：$value）"

        fun toMap(): Map<String, String> = mapOf(
            "boardReady" to boardReady.toString(),
            "boardNote" to boardNote,
            "credentialsReady" to credentialsReady.toString(),
            "credentialsNote" to credentialsNote,
            "toolchain" to toolchain,
            "model" to model
        )

        companion object {
            fun fromMap(raw: Map<String, String>): State = State(
                boardReady = raw["boardReady"] == "true",
                boardNote = raw["boardNote"].orEmpty(),
                credentialsReady = raw["credentialsReady"] == "true",
                credentialsNote = raw["credentialsNote"].orEmpty(),
                toolchain = raw["toolchain"].orEmpty(),
                model = raw["model"].orEmpty()
            )
        }
    }

    /** 从快照里读当前环境状态；没有记录就是"什么都没确认"。 */
    fun read(snapshot: StudySnapshot): State =
        State.fromMap(snapshot.record<Map<String, String>>(RECORD).orEmpty())
}
