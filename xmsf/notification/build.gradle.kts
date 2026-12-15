plugins {
    id("magisk.android.library")
}

android {
    namespace = "io.github.magisk317.mipush.xmsf.notification"

    defaultConfig {
        val callStyleExperiment = providers.gradleProperty("mipush.callStyleExperiment")
            .map { it.toBooleanStrictOrNull() ?: false }
            .getOrElse(false)
        buildConfigField("boolean", "CALL_STYLE_EXPERIMENT", callStyleExperiment.toString())
    }

    buildFeatures {
        // The extension-notification wire model lives here, so the module owns its AIDL too.
        aidl = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":common"))
    implementation(libs.hiddenapibypass)
    implementation(project(":core"))
    implementation(project(":xmsf:platform"))
    implementation(project(":pinned"))
    implementation(project(":vendor"))
    implementation(project(":settings"))
    implementation(project(":xmsf:runtime"))
    implementation(project(":xmsf:runtime:store"))
    implementation(project(":magisk-xposed-kit:logging"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hyperisland.kit) {
        exclude(group = "androidx.appcompat", module = "appcompat")
        exclude(group = "com.google.android.material", module = "material")
    }

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(libs.kotest.property)
    testRuntimeOnly(libs.junit.platform.launcher)
}
