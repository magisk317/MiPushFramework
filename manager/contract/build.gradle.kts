plugins {
    id("magisk.android.library")
}

android {
    namespace = "io.github.magisk317.mipush.manager.api"

    buildFeatures {
        aidl = true
    }
}

dependencies {
    compileOnly(project(":common"))
    implementation(project(":core"))
}

dependencies {
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
