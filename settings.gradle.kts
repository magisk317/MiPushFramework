// Artifact-first (magisk-build-logic Wave 0, magisk-xposed-kit Wave 1): the
// magisk.* convention plugins and the xposed kit resolve as artifacts from
// their projects' GitLab Maven package registries (public projects; anonymous
// reads need no credentials). Escape hatches for kit-side development:
// -PbuildLogicSource=true restores the composite build over a manual clone of
// shared/magisk-build-logic at build-logic/, and -PkitSource=true over a
// manual clone of shared/magisk-xposed-kit at magisk-xposed-kit/ (the gitlink
// retired with Wave 1); -PbuildLogicVersion pins a different artifact version
// for smoke tests. -PuiKitSource=true restores the composite build over a
// manual clone of shared/magisk-ui-kit at magisk-ui-kit/ (Wave 2 retired the
// ui-kit gitlink).
pluginManagement {
    // Read inside the block on purpose: pluginManagement is evaluated before the
    // rest of the settings script, so script-level vals are out of scope here.
    val buildLogicSource = providers.gradleProperty("buildLogicSource").orNull?.toBoolean() == true
    val buildLogicVersion = providers.gradleProperty("buildLogicVersion").getOrElse("1.0.0")
    if (buildLogicSource) {
        includeBuild("build-logic")
    } else {
        repositories {
            // GitLab Maven package registry of magisk3171/shared/magisk-build-logic.
            maven("https://gitlab.com/api/v4/projects/83955125/packages/maven")
        }
        resolutionStrategy {
            eachPlugin {
                if (requested.id.id.startsWith("magisk.")) {
                    useVersion(buildLogicVersion)
                }
            }
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

fun requireExistingProjectDir(path: String) {
    val dir = file(path)
    check(dir.isDirectory) {
        buildString {
            appendLine("Missing required project directory: $path")
            appendLine("This repository uses git submodules. Run:")
            appendLine("  git submodule update --init --recursive")
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // GitLab Maven package registry of magisk3171/shared/magisk-xposed-kit.
        maven("https://gitlab.com/api/v4/projects/83955135/packages/maven")
        // GitLab Maven package registry of magisk3171/shared/magisk-ui-kit
        // (Wave 2; public project, anonymous reads need no credentials).
        maven("https://gitlab.com/api/v4/projects/83955132/packages/maven")
        google()
        mavenCentral()
        maven {
            name = "JitPack"
            url = uri("https://jitpack.io")
            content {
                includeGroupByRegex("com\\.github\\..*")
            }
        }
    }
}

rootProject.name = "MiPushFramework"
requireExistingProjectDir("vendor")
requireExistingProjectDir("pinned")
include(
    ":xmsf",
    ":xmsf:platform",
    ":xmsf:shell",
    ":xmsf:notification",
    ":xmsf:push",
    ":xmsf:runtime",
    ":xmsf:runtime:store",
    ":mipush",
    ":xposed",
    ":common",
    ":core",
    ":settings",
    ":configuration",
    ":vendor",
    ":pinned",
    ":manager:contract",
    ":manager:port",
    ":manager:application",
    ":manager:client",
    ":manager:ui",
    ":manager:xmsfDelivery",
)

// Explicitly remap moved physical paths
project(":xmsf:runtime").projectDir = file("xmsf/runtime")
project(":manager:ui").projectDir = file("manager/ui")
project(":manager:xmsfDelivery").projectDir = file("manager/xmsfDelivery")
project(":manager:port").projectDir = file("manager/port")
project(":manager:contract").projectDir = file("manager/contract")
project(":manager:client").projectDir = file("manager/client")
project(":xmsf:shell").projectDir = file("xmsf/shell")
project(":xmsf:notification").projectDir = file("xmsf/notification")
project(":xmsf:runtime:store").projectDir = file("xmsf/runtime/store")
project(":xmsf:push").projectDir = file("xmsf/push")

// Wave 1: the kit is consumed through the catalog (libs.xposed.*). This escape
// hatch keeps kit-side development possible: -PkitSource=true includeBuilds a
// manual clone of shared/magisk-xposed-kit placed at magisk-xposed-kit/; its
// xposed-* publications substitute the catalog modules, so no dependency line
// changes for a kit experiment.
if (providers.gradleProperty("kitSource").orNull?.toBoolean() == true) {
    includeBuild("magisk-xposed-kit") {
        // Explicit substitution: Gradle's automatic detection never sees the
        // xposed-* artifact ids the magisk.maven.publish convention assigns in
        // afterEvaluate, so map every coordinate MiPush consumes onto its kit
        // project. Consuming another kit module means adding a substitute() line.
        dependencySubstitution {
            substitute(module("io.github.magisk317.kit:xposed-kit"))
                .using(project(":"))
            substitute(module("io.github.magisk317.kit:xposed-logging"))
                .using(project(":logging"))
            substitute(module("io.github.magisk317.kit:xposed-diagnostics"))
                .using(project(":diagnostics"))
            substitute(module("io.github.magisk317.kit:xposed-permission"))
                .using(project(":permission"))
            substitute(module("io.github.magisk317.kit:xposed-backup-webdav"))
                .using(project(":backup-webdav"))
            substitute(module("io.github.magisk317.kit:xposed-install"))
                .using(project(":install"))
            substitute(module("io.github.magisk317.kit:xposed-keepalive"))
                .using(project(":keepalive"))
        }
    }
}

// Wave 2: the ui-kit is consumed through the catalog (libs.ui.kit and the
// uikit-* artifacts). This escape hatch keeps kit-side development possible:
// -PuiKitSource=true includeBuilds a manual clone of shared/magisk-ui-kit
// placed at magisk-ui-kit/; its publications substitute the catalog modules,
// so no dependency line changes for a kit experiment. Explicit substitution:
// Gradle's automatic detection never sees the uikit artifact ids the
// magisk.maven.publish convention assigns in afterEvaluate.
if (providers.gradleProperty("uiKitSource").orNull?.toBoolean() == true) {
    includeBuild("magisk-ui-kit") {
        dependencySubstitution {
            substitute(module("io.github.magisk317.kit:uikit"))
                .using(project(":"))
            substitute(module("io.github.magisk317.kit:uikit-backup"))
                .using(project(":backup"))
            substitute(module("io.github.magisk317.kit:uikit-billing"))
                .using(project(":billing"))
            substitute(module("io.github.magisk317.kit:uikit-governance-play"))
                .using(project(":governance"))
            substitute(module("io.github.magisk317.kit:uikit-governance-github"))
                .using(project(":governance"))
        }
    }
}
