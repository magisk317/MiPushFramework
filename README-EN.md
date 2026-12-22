# MiPushFramework (English)

> 🚧 English documentation is being prepared. Please refer to the [Chinese README](./README.md) for the full guide.

<div align="center">

<!-- badges:platform:start -->
[![GitLab](https://img.shields.io/badge/GitLab-magisk3171/MiPushFramework-FC6D26?style=flat-square&logo=gitlab&logoColor=white)](https://gitlab.com/magisk3171/MiPushFramework) [![CI](https://img.shields.io/gitlab/pipeline-status/magisk3171%2FMiPushFramework?branch=beta&style=flat-square&logo=gitlab&label=CI)](https://gitlab.com/magisk3171/MiPushFramework/-/pipelines?ref=beta) [![Latest Release](https://img.shields.io/gitlab/v/release/magisk3171%2FMiPushFramework?include_prereleases&style=flat-square&logo=gitlab)](https://gitlab.com/magisk3171/MiPushFramework/-/releases) [![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square)](LICENSE)
<!-- badges:platform:end -->

<!-- badges:tech:start -->
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.20--Beta1-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org) [![Java](https://img.shields.io/badge/Java-27%2B-E76F00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org) [![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-BOM_2026.12.01-4285F4?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/jetpack/compose) [![Gradle](https://img.shields.io/badge/Gradle-9.10.0--milestone--2-02303A?style=flat-square&logo=gradle&logoColor=white)](https://gradle.org) [![AGP](https://img.shields.io/badge/AGP-9.6.0--rc01-3DDC84?style=flat-square&logo=gradle&logoColor=white)](https://developer.android.com/studio/releases/gradle-plugin) [![Min SDK](https://img.shields.io/badge/Min_SDK-28-brightgreen?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/about/versions) [![Target SDK](https://img.shields.io/badge/Target_SDK-38-blue?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/about/versions) [![Xposed API](https://img.shields.io/badge/Xposed_API-102-orange?style=flat-square)](https://github.com/libxposed/api) [![Telegram](https://img.shields.io/badge/Telegram-Group-2CA5E0?style=flat-square&logo=telegram&logoColor=white)](https://t.me/+NR2QaQ4dlEgxYmNl)
<!-- badges:tech:end -->

</div>

## What is this?

MiPushFramework provides near-MIUI, system-level Xiaomi push on non-MIUI systems. It ships as `com.xiaomi.xmsf`: apps that integrate Xiaomi Push delegate their push traffic to a single framework process instead of each keeping a background `XMPushService` alive. Notification rewriting, event observation, config rules, focus notifications, HyperIsland and Android live-notification compatibility are preserved. The current development branch supports Android 9.0 (API 28) and above.

This is not an official Xiaomi project, and identical behavior across all ROMs or all apps is not guaranteed.

## Download

Grab the manager APK (`*_MiPush_*.apk`) and the XMSF runtime APK (`*_xmsf_*.apk`) matching your device architecture from the [GitHub Releases](https://github.com/magisk317/MiPushFramework/releases) page, install both, enable the recommended scopes in LSPosed, then reboot and follow the manager's setup wizard.

## Links

- 用户使用指南 / User guide (Chinese): [docs/USER_GUIDE.md](./docs/USER_GUIDE.md)
- 隐私政策 / Privacy policy: [docs/PRIVACY.md](./docs/PRIVACY.md)
