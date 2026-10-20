package cn.yanxu.study

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * R06：设备测试的归属约束。
 *
 * 这些用例会清空数据库，只能在模拟器上跑；但不再要求某台固定名字或固定端口的 AVD。
 * 需要指定设备时用 `-e ownedAvd <名字>`，只有显式指定才核对名字；
 * 没有指定时只核对“确实是模拟器”，这样换一台全新 AVD 也不会因为端口/名字失败。
 */
object DeviceGuard {
    /**
     * 默认拒绝：破坏性用例必须显式写明本轮拥有的 AVD，并在清库前核对名字。
     * “是模拟器”不等于“属于本轮”——没传参数、空值、别的 AVD 名字都直接失败。
     */
    fun requireOwnedEmulator() {
        assertTrue(
            "这些用例会清空本机数据库，只允许在模拟器上运行；当前 hardware=${Build.HARDWARE}",
            Build.HARDWARE in listOf("ranchu", "goldfish")
        )
        val expected = InstrumentationRegistry.getArguments().getString("ownedAvd")?.trim().orEmpty()
        assertTrue(
            "破坏性测试必须在清库前显式指定本轮拥有的 AVD：-e ownedAvd yanxu-<本轮名字>；" +
                "缺参数、空值或未知设备都不执行清库",
            expected.startsWith("yanxu-")
        )
        val actual = avdName()
        assertEquals("设备归属应为 $expected（实际 ${actual ?: "未知"}）", expected, actual)
        assertTrue("不是 QEMU 模拟器内核", property("ro.kernel.qemu") == "1")
        assertTrue(
            "设备指纹不像合成模拟器：${Build.FINGERPRINT}",
            Build.FINGERPRINT.contains("generic") || Build.FINGERPRINT.contains("emulator") ||
                Build.FINGERPRINT.contains("sdk_gphone") || Build.FINGERPRINT.contains("dev-keys")
        )
    }

    fun avdName(): String? = property("ro.boot.qemu.avd_name")

    fun serialNumber(): String? = property("ro.serialno") ?: property("ro.boot.serialno")

    private fun property(name: String): String? = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("getprop", name))
        val text = process.inputStream.bufferedReader().use { it.readText() }.trim()
        process.waitFor()
        text.ifBlank { null }
    }.getOrNull()
}
