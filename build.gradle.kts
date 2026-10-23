plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

// 构建输出默认留在仓库内的 build/（AGENT_EXECUTION.md 8.2：不得外迁 buildRoot）。
//
// 历史上这里在「Windows + 中文根路径」时把整个 buildRoot 挪到盘根 yanxu-build，
// 理由是 JDK 17 的 test-worker 读 @argfile 时按 ANSI 代码页解码、非 ASCII 路径里的
// 中文会被读坏。该问题已由 app/build.gradle.kts 的 ASCII 类路径清单 JAR 就地解决：
// 正式类与依赖仍在仓库内的 build/，只有交给 worker 的 -cp 指向一个 ASCII 路径上的
// 清单 JAR，其中 Class-Path 用百分号编码的 file URI（见 asciiTransportJar）。
//
// 需要在多线并发时各自输出到不同槽位，仍可显式传 -Pyanxu.buildRoot=<目录>；
// 那是换构建输出目录，不是复制项目。
if (providers.gradleProperty("yanxu.buildRoot").isPresent) {
    val output = file(providers.gradleProperty("yanxu.buildRoot").get()).canonicalFile
    val allowed = rootDir.resolve("build").canonicalFile.toPath()
    require(output.toPath().startsWith(allowed)) {
        "yanxu.buildRoot must stay inside the repository build/ directory"
    }
    subprojects { layout.buildDirectory.set(output.resolve(name)) }
}

tasks.register<Exec>("distApk") {
    dependsOn(":app:assembleRelease",":app:testDebugUnitTest",":app:lintDebug")
    workingDir(rootDir)
    commandLine("python","tools/package_validation.py")
}
