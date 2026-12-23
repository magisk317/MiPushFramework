// Artifact-first Wave 0 (canonical/ci-release/artifact-first-kit-rollout-2026-12.md):
// the magisk.* convention plugins resolve as artifacts from the magisk-build-logic
// project's GitLab Maven package registry (public project; anonymous reads need no
// credentials). Escape hatch for kit-side development: -PbuildLogicSource=true
// restores the composite build over a manual clone of shared/magisk-build-logic
// placed at build-logic/ (the gitlink itself retired with Wave 0); -PbuildLogicVersion pins
// a different artifact version for smoke tests.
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
requireExistingProjectDir("magisk-ui-kit")
requireExistingProjectDir("magisk-xposed-kit")
requireExistingProjectDir("vendor")
requireExistingProjectDir("pinned")
// Shared submodules first, so the remap block below reads in the same order as
// xinyi-relay and XposedSmsCode: submodules, then host modules, then paths.
include(
    ":magisk-ui-kit",
    ":magisk-ui-kit:billing",
    ":magisk-ui-kit:governance",
    ":magisk-ui-kit:backup",
    ":magisk-xposed-kit",
    ":magisk-xposed-kit:contract",
    ":magisk-xposed-kit:logging",
    ":magisk-xposed-kit:diagnostics",
    ":magisk-xposed-kit:capability",
    ":magisk-xposed-kit:runtime",
    ":magisk-xposed-kit:permission",
    ":magisk-xposed-kit:keepalive",
    ":magisk-xposed-kit:backup",
    ":magisk-xposed-kit:backup-webdav",
    ":magisk-xposed-kit:install",
)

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
project(":magisk-ui-kit:billing").projectDir = file("magisk-ui-kit/billing")
project(":magisk-ui-kit:governance").projectDir = file("magisk-ui-kit/governance")
project(":magisk-ui-kit:backup").projectDir = file("magisk-ui-kit/backup")
project(":magisk-xposed-kit:contract").projectDir = file("magisk-xposed-kit/contract")
project(":magisk-xposed-kit:logging").projectDir = file("magisk-xposed-kit/logging")
project(":magisk-xposed-kit:diagnostics").projectDir = file("magisk-xposed-kit/diagnostics")
project(":magisk-xposed-kit:capability").projectDir = file("magisk-xposed-kit/capability")
project(":magisk-xposed-kit:runtime").projectDir = file("magisk-xposed-kit/runtime")
project(":magisk-xposed-kit:permission").projectDir = file("magisk-xposed-kit/permission")
project(":magisk-xposed-kit:keepalive").projectDir = file("magisk-xposed-kit/keepalive")
project(":magisk-xposed-kit:backup").projectDir = file("magisk-xposed-kit/backup")
project(":magisk-xposed-kit:backup-webdav").projectDir = file("magisk-xposed-kit/backup-webdav")
project(":magisk-xposed-kit:install").projectDir = file("magisk-xposed-kit/install")
project(":manager:ui").projectDir = file("manager/ui")
project(":manager:xmsfDelivery").projectDir = file("manager/xmsfDelivery")
project(":manager:port").projectDir = file("manager/port")
project(":manager:contract").projectDir = file("manager/contract")
project(":manager:client").projectDir = file("manager/client")
project(":xmsf:shell").projectDir = file("xmsf/shell")
project(":xmsf:notification").projectDir = file("xmsf/notification")
project(":xmsf:runtime:store").projectDir = file("xmsf/runtime/store")
project(":xmsf:push").projectDir = file("xmsf/push")
