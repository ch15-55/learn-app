plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}
android {
    namespace = "cn.yanxu.study"
    compileSdk = 36
    defaultConfig {
        applicationId = "cn.yanxu.study"
        minSdk = 26
        targetSdk = 36
        versionCode = 60
        versionName = "2.0.17"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    signingConfigs {
        create("personal") {
            storeFile=file(System.getenv("YANXU_KEYSTORE") ?: "${System.getProperty("user.home")}/.codex/yanxu-signing/yanxu.keystore")
            storePassword="android";keyAlias="androiddebugkey";keyPassword="android"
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
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.all{it.systemProperty("yanxu.assets",file("src/main/assets").absolutePath)} }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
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
    debugImplementation(libs.compose.test.manifest)
}



