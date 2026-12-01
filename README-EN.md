# MiPushFramework (English)

> 🚧 English documentation is being prepared. Please refer to the [Chinese README](./README.md) for the full guide.

## What is this?

MiPushFramework provides near-MIUI, system-level Xiaomi push on non-MIUI systems. It ships as `com.xiaomi.xmsf`: apps that integrate Xiaomi Push delegate their push traffic to a single framework process instead of each keeping a background `XMPushService` alive. Notification rewriting, event observation, config rules, focus notifications, HyperIsland and Android live-notification compatibility are preserved. The current development branch supports Android 9.0 (API 28) and above.

This is not an official Xiaomi project, and identical behavior across all ROMs or all apps is not guaranteed.

## Download

Grab the manager APK (`*_MiPush_*.apk`) and the XMSF runtime APK (`*_xmsf_*.apk`) matching your device architecture from the [GitHub Releases](https://github.com/magisk317/MiPushFramework/releases) page, install both, enable the recommended scopes in LSPosed, then reboot and follow the manager's setup wizard.

## Links

- 用户使用指南 / User guide (Chinese): [docs/USER_GUIDE.md](./docs/USER_GUIDE.md)
- 隐私政策 / Privacy policy: [docs/PRIVACY.md](./docs/PRIVACY.md)
