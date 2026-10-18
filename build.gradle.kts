plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

// JDK 17 test-worker argument files on Windows cannot reliably load classes
// from non-ASCII paths. Keep sources here and place generated files in ASCII.
if (System.getProperty("os.name").startsWith("Windows") && rootDir.path.any { it.code > 127 }) {
    // KSP-generated files must remain on the same Windows drive as sources.
    val output = providers.gradleProperty("yanxu.buildRoot")
        .getOrElse("${rootDir.toPath().root}yanxu-build/${rootDir.path.hashCode().toUInt()}")
    subprojects { layout.buildDirectory.set(file("$output/$name")) }
}

tasks.register<Exec>("distApk") {
    dependsOn(":app:assembleRelease",":app:testDebugUnitTest",":app:lintDebug")
    workingDir(rootDir)
    commandLine("python","tools/package_validation.py")
}
