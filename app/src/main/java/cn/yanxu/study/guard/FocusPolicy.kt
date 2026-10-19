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
    /** 只在用户刚刚主动打开相机、选图或文件选择时放行，平时不放行。 */
    val externalPickerPackages = setOf(
        "com.android.camera", "com.android.camera2", "com.google.android.GoogleCamera",
        "com.android.documentsui", "com.google.android.documentsui",
        "com.android.providers.media.module", "com.google.android.apps.photos",
        "com.android.gallery3d", "com.google.android.photopicker", "com.android.photopicker"
    )
    fun allowed(pkg: String, own: String, dialer: String?, keyboard: String?, messaging:Boolean=true, externalPicker:Boolean=false): Boolean =
        pkg == own || pkg == dialer || pkg == keyboard || (messaging && pkg in setOf("com.tencent.mobileqq","com.tencent.mm")) || pkg in setOf(
            "android", "com.android.systemui",
            "com.android.settings", "com.android.phone", "com.android.server.telecom",
            "com.android.incallui", "com.google.android.dialer", "com.android.dialer",
            "com.android.emergency", "com.google.android.permissioncontroller", "com.android.permissioncontroller"
        ) || (externalPicker && pkg in externalPickerPackages)

    /** 选择流程超过这个时间还没回到应用，就不再放行。 */
    const val PICKER_WINDOW = 120_000L
    fun pickerStillOpen(startedElapsed: Long, nowElapsed: Long): Boolean =
        startedElapsed >= 0 && nowElapsed >= startedElapsed && nowElapsed - startedElapsed <= PICKER_WINDOW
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
