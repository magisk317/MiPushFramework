plugins {
    id("magisk.android.library")
    id("magisk.android.distribution")
    id("magisk.android.compose")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.magisk317.mipush.manager"

    defaultConfig {
        missingDimensionStrategy("version", "normal")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

}

// Keep the navigation-performance verification gate in an allowed Manager module so
// device acceptance cannot be started without the affected-module checks. The kotest-property
// properties run through the existing JUnit 5 debug unit-test tasks.
val navigationPerformancePropertyTests = tasks.register("navigationPerformancePropertyTests") {
    group = "verification"
    description = "Runs Manager and manager:client unit/property tests for navigation performance."
    dependsOn(
        // Play paused 2026-11-05: re-enable alongside flavor("play") in the root build.gradle.kts.
        // ":manager:ui:testPlayDebugUnitTest",
        ":manager:ui:testGithubDebugUnitTest",
        ":manager:client:testDebugUnitTest",
    )
}

val managerKoinGraphVerification = tasks.register("verifyManagerKoinGraph") {
    group = "verification"
    description = "Resolves every Manager Koin definition during unit-test verification."
    dependsOn("testGithubDebugUnitTest")
}

val navigationPerformanceVerification = tasks.register("verifyNavigationPerformance") {
    group = "verification"
    description = "Runs compile, unit/property, and Runtime_Boundary checks before device acceptance."
    dependsOn(
        ":magisk-ui-kit:compileAndroidMain",
        navigationPerformancePropertyTests,
        managerKoinGraphVerification,
        ":verifyModuleBoundaries",
    )
}

tasks.register("deviceAcceptancePrerequisites") {
    group = "verification"
    description = "Prepares the device-acceptance phase by running navigation-performance verification first."
    dependsOn(navigationPerformanceVerification)
}

// A future device-acceptance task registered by the benchmark tooling inherits the
// same gate without adding any runtime, Binder, or device-install behavior here.
tasks.configureEach {
    if (name == "deviceAcceptance") {
        dependsOn(navigationPerformanceVerification)
    }
}

dependencies {
    implementation(libs.okhttp)
    implementation(project(":common"))
    implementation(project(":configuration"))
    implementation(project(":manager:application"))
    implementation(project(":manager:port"))
    implementation(project(":manager:client"))
    implementation(project(":manager:xmsfDelivery"))
    implementation(project(":settings"))
    api(project(":magisk-ui-kit"))
    implementation(libs.miuix.nav)
    implementation(project(":magisk-ui-kit:governance"))
    implementation(project(":magisk-ui-kit:backup"))
    implementation(project(":core"))

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotest.property)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.koin.test)
    testRuntimeOnly(libs.junit.platform.launcher)

    implementation(libs.libsu.core)
    implementation(project(":magisk-xposed-kit:logging"))
    implementation(project(":magisk-xposed-kit:permission"))
    implementation(project(":magisk-xposed-kit:backup-webdav"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.datetime)

    api(libs.androidx.appcompat)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.startup.runtime)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)

    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.koin.compose.viewmodel)
}
