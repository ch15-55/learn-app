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
    fun requireOwnedEmulator() {
        assertTrue(
            "这些用例会清空本机数据库，只允许在模拟器上运行；当前 hardware=${Build.HARDWARE}",
            Build.HARDWARE in listOf("ranchu", "goldfish")
        )
        val expected = InstrumentationRegistry.getArguments().getString("ownedAvd")
        if (expected.isNullOrBlank()) return
        val actual = avdName()
        assertEquals("设备归属应为 $expected（实际 ${actual ?: "未知"}）；换设备时用 -e ownedAvd 指定", expected, actual)
    }

    fun avdName(): String? = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("getprop", "ro.boot.qemu.avd_name"))
        val text = process.inputStream.bufferedReader().use { it.readText() }.trim()
        process.waitFor()
        text.ifBlank { null }
    }.getOrNull()
}
