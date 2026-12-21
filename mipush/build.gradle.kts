import org.gradle.api.provider.Provider

plugins {
    id("magisk.android.application")
    id("magisk.android.distribution")
    id("magisk.app.signing")
    id("magisk.app.packaging")
    id("magisk.android.compose")
    alias(libs.plugins.kotlin.parcelize)
}

extra["artifactBaseName"] = "MiPush"

@Suppress("UNCHECKED_CAST")
val managerVersionName = (rootProject.extra["gitVersionName"] as Provider<String>).get()

android {
    namespace = "io.github.magisk317.mipush.app"

    defaultConfig {
        applicationId = rootProject.extra["APPLICATION_ID"] as String

        @Suppress("UNCHECKED_CAST")
        val verCode = (rootProject.extra["gitVersionCode"] as Provider<Int>).get()

        versionCode = verCode
        versionName = managerVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        missingDimensionStrategy("version", "normal")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(project(":common"))
    implementation(project(":manager:application"))
    implementation(project(":manager:ui"))
    implementation(project(":manager:client"))
    implementation(project(":xposed"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.koin.android)
    implementation(libs.androidx.datastore.preferences)
    // Play paused 2026-11-05: re-enable alongside flavor("play") in the root build.gradle.kts.
    // add("playImplementation", project(":magisk-ui-kit:billing"))

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)

    // R8-only classpath shim: kotlinx-datetime 0.9.x calls
    // java.time.zone.ZoneRulesProvider.getVersions(), a JDK-internal class that
    // android.jar does not expose. compileOnly keeps it out of the APK.
    compileOnly(files(rootProject.file("gradle/r8-shim/java-time-zone-shim.jar")))
}
