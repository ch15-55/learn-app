package cn.yanxu.study.ui

/** 任务 ID 可以含有 # 等保留字符。导航前编码，读回时解码，不改 ID 本身。 */
object RouteIds {
    fun task(id: String) = "task/${encode(id)}"
    fun quiz(id: String) = "quiz/${encode(id)}"

    fun encode(id: String) = buildString {
        id.forEach { c ->
            if (c.isLetterOrDigit() || c == '-' || c == '_' || c == '.' || c == '~') append(c)
            else append("%" + "%02X".format(c.code and 0xFF))
        }
    }

    fun decode(raw: String?): String {
        val text = raw ?: return ""
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 < text.length) {
                val hex = text.substring(i + 1, i + 3)
                val value = hex.toIntOrNull(16)
                if (value != null) {
                    out.append(value.toChar())
                    i += 3
                    continue
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }
}
