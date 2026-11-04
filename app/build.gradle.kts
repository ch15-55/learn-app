import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}
// 2026-11-04（deepseek-fix）：签名材料只从本机环境变量读取，仓库不再保存口令或私人路径。
// 缺任何一项时，发布构建在 validateSigningRelease 明确失败，不静默退回其他密钥。
val releaseStorePath = System.getenv("YANXU_KEYSTORE").orEmpty()
val releaseStorePassword = System.getenv("YANXU_KEYSTORE_PASSWORD").orEmpty()
val releaseKeyAlias = System.getenv("YANXU_KEY_ALIAS").orEmpty()
val releaseKeyPassword = System.getenv("YANXU_KEY_PASSWORD").orEmpty()

fun missingReleaseSigning(): List<String> {
    val missing = mutableListOf<String>()
    if (releaseStorePath.isBlank()) missing += "YANXU_KEYSTORE"
    if (releaseStorePassword.isBlank()) missing += "YANXU_KEYSTORE_PASSWORD"
    if (releaseKeyAlias.isBlank()) missing += "YANXU_KEY_ALIAS"
    if (releaseKeyPassword.isBlank()) missing += "YANXU_KEY_PASSWORD"
    if (releaseStorePath.isNotBlank() && !file(releaseStorePath).isFile) missing += "YANXU_KEYSTORE（文件不存在）"
    return missing
}

// 显式请求发布构建时，在配置阶段就给出缺项清单；AGP 在该配置不完整时不会注册
// validateSigningRelease，不能只靠任务内检查。
val requestedReleaseTask = gradle.startParameter.taskNames.any {
    val leaf = it.substringAfterLast(':')
    leaf == "assembleRelease" || leaf == "bundleRelease" || leaf == "packageRelease" ||
        leaf == "installRelease" || leaf == "validateSigningRelease"
}
if (requestedReleaseTask) {
    val missing = missingReleaseSigning()
    check(missing.isEmpty()) {
        "发布签名配置缺失：${missing.joinToString("、")}。请在本机环境变量中设置；仓库不保存签名口令或密钥文件。"
    }
}

android {
    namespace = "cn.yanxu.study"
    compileSdk = 36
    defaultConfig {
        applicationId = "cn.yanxu.study"
        minSdk = 26
        targetSdk = 36
        // 2026-10-23：周末拓展课补齐可读教学正文与配套五题卷，属接入 App 的用户可见变更，
        // 按常规更新只递增第三位；versionCode 从已用最大值 65 继续递增到 66，不重置。
        // 2026-10-23：首批 10 份考研基础缺卷（50 题）进入运行时资产，属接入 App 的用户可见变更。
        // 2026-10-24：续补轮 20 份考研基础缺卷（100 题）进入运行时资产，属接入 App 的用户可见变更；
        // 常规更新只递增第三位，versionCode 从 66 连续递增到 67，不重置。本批只升这一次。
        // 2026-10-24：再续补 20 份考研基础缺卷（100 题）进入运行时资产，属接入 App 的用户可见变更；
        // 常规更新只递增第三位，versionCode 从 67 连续递增到 68，不重置。本批只升这一次。
        // 中心性能候选；2.0.25/code68 正式包保留，不继承其验收。
        // 2026-11-02：审计修复轮（学习证据口径、备份规则校验、AI 撤回与竞态、排程提醒与计时恢复、
        // 生词与资料容量、打印展开等）属接入 App 的用户可见变更；
        // 常规更新只递增第三位，versionCode 从 75 连续递增到 76，不重置。本批只升这一次。
        // 本轮只做 JVM 回归，未构建候选 APK、未跑 lint、未做设备回归，验收边界见 requirements/audit-fix-20261102/handoff.md。
        versionCode = 76
        versionName = "2.0.33"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    signingConfigs {
        create("personal") {
            storeFile = if (releaseStorePath.isBlank()) null else file(releaseStorePath)
            if (releaseStorePassword.isNotBlank()) storePassword = releaseStorePassword
            if (releaseKeyAlias.isNotBlank()) keyAlias = releaseKeyAlias
            if (releaseKeyPassword.isNotBlank()) keyPassword = releaseKeyPassword
            enableV1Signing=true;enableV2Signing=true;enableV3Signing=true
        }
    }
    buildTypes {
        getByName("release") {
            isDebuggable=false
            signingConfig=signingConfigs.getByName("personal")
        }
    }
    // 默认对所有构建保持 debug 测试变体；只有显式传 -PyanxuTestBuildType=release
    // 时才让 androidTest 针对正式包编译，用于在 release APK 上补验关键链路。
    testBuildType = providers.gradleProperty("yanxuTestBuildType").getOrElse("debug")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests.isReturnDefaultValues = true
        val evidenceRoot = providers.systemProperty("yanxu.evidenceRoot")
        unitTests.all {
            it.systemProperty("yanxu.assets", file("src/main/assets").absolutePath)
            // 2026-11-04（deepseek-fix）：只在显式传入时重定向证据输出，默认行为不变。
            if (evidenceRoot.isPresent) it.systemProperty("yanxu.evidenceRoot", evidenceRoot.get())
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
// 2026-11-04（deepseek-fix）：发布签名缺项时在 validateSigningRelease 明确失败。
tasks.configureEach {
    if (name == "validateSigningRelease") {
        doFirst {
            val missing = missingReleaseSigning()
            check(missing.isEmpty()) {
                "发布签名配置缺失：${missing.joinToString("、")}。请在本机环境变量中设置；仓库不保存签名口令或密钥文件。"
            }
        }
    }
}
// Gradle 8.11 把 worker 类路径写进 @argfile，编码是 JVM 默认字符集（本仓库为 UTF-8）。
// Windows 启动器却按系统 ANSI 代码页读取 @argfile。路径里的中文会被读坏，测试类在 BuiltinClassLoader 里找不到。
// 正式类和依赖仍留在仓库 build/。交给 worker 的 -cp 只放一个 ASCII 路径上的清单 JAR，
// 清单 Class-Path 用百分号编码的 file URI，和已跑通的 648 例直接 JUnit 同一原理。
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    // JVM 内容检查直接读取资产；题稿更新也必须让测试失效，不能复用旧结果。
    inputs.dir(file("src/main/assets")).withPathSensitivity(org.gradle.api.tasks.PathSensitivity.RELATIVE)
    doFirst {
        val entries = classpath.files.toList()
        val repoJar = layout.buildDirectory.file("unicode-classpath/${name}.jar").get().asFile
        writeUriClasspathJar(repoJar, entries)
        setClasspath(project.files(asciiTransportJar(repoJar)))
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.tooling)
    implementation(libs.compose.material)
    implementation(libs.compose.icons)
    implementation(libs.activity)
    implementation(libs.lifecycle)
    implementation(libs.lifecycle.runtime)
    implementation(libs.navigation)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.work)
    implementation(libs.exif)
    implementation(libs.gson)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.android.test)
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.compose.test.manifest)
}

fun writeUriClasspathJar(dest: File, files: Iterable<File>) {
    val uris = files.map { file ->
        var uri = file.toURI().toASCIIString()
        if (uri.startsWith("file:/") && !uri.startsWith("file:///")) uri = "file://" + uri.removePrefix("file:")
        if (file.isDirectory && !uri.endsWith("/")) uri += "/"
        uri
    }
    val logical = "Class-Path: " + uris.joinToString(" ")
    check(logical.all { it.code < 128 }) { "类路径清单含非 ASCII，worker 无法稳定读取" }
    val folded = logical.chunked(70).joinToString("\r\n ")
    val text = "Manifest-Version: 1.0\r\n$folded\r\n\r\n"
    dest.parentFile?.mkdirs()
    ZipOutputStream(FileOutputStream(dest)).use { zip ->
        zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
        zip.write(text.toByteArray(Charsets.US_ASCII))
        zip.closeEntry()
    }
}

fun asciiTransportJar(repoJar: File): File {
    if (repoJar.absolutePath.none { it.code > 127 }) return repoJar
    val root = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("java.io.tmpdir"), "yanxu-unicode-classpath")
    root.mkdirs()
    val link = File(root, repoJar.name)
    if (link.exists()) link.delete()
    try {
        Files.createSymbolicLink(link.toPath(), repoJar.absoluteFile.toPath())
    } catch (_: Exception) {
        repoJar.copyTo(link, overwrite = true)
    }
    check(link.absolutePath.none { it.code > 127 }) { "测试类路径转运文件不在 ASCII 路径上：${link.absolutePath}" }
    check(link.isFile) { "测试类路径转运文件没有生成：${link.absolutePath}" }
    return link
}



