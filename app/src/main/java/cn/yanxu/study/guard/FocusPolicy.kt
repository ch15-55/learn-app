package cn.yanxu.study.guard

data class GuardSession(val endWall: Long, val endElapsed: Long, val boot: Int)

object FocusPolicy {
    const val HOUR = 3_600_000L
    const val WAIT = 3_000L
    fun remaining(session: GuardSession?, wall: Long, elapsed: Long, boot: Int): Long {
        if (session == null) return 0
        val left = if (session.boot == boot) session.endElapsed - elapsed else session.endWall - wall
        return left.coerceIn(0, HOUR)
    }
    fun allowed(pkg: String, own: String, dialer: String?, keyboard: String?,messaging:Boolean=true): Boolean =
        pkg == own || pkg == dialer || pkg == keyboard || (messaging && pkg in setOf("com.tencent.mobileqq","com.tencent.mm")) || pkg in setOf(
            "android", "com.android.systemui",
            "com.android.settings", "com.android.phone", "com.android.server.telecom",
            "com.android.incallui", "com.google.android.dialer", "com.android.dialer",
            "com.android.emergency", "com.google.android.permissioncontroller", "com.android.permissioncontroller"
        )
}

/** Each round starts its own monotonic wait; a cancelled dialog loses all progress. */
class ExitGate(start: Long) {
    var round = 1
        private set
    private var since = start
    private var finished = false
    fun waitMillis(now: Long) = (FocusPolicy.WAIT - (now - since)).coerceIn(0, FocusPolicy.WAIT)
    fun confirm(now: Long): Boolean {
        if (finished || waitMillis(now) > 0) return false
        if (round == 3) { finished = true; return true }
        round++
        since = now
        return false
    }
}
