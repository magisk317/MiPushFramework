package io.github.magisk317.mipush.hook.system;

// Fixture for NmsPermissionHooker.channelApiHookTargets: models an
// INotificationManager where the legacy two-argument channel delete survives
// only as a Java default forwarding shim for the user-scoped overload (the
// Android 17 QPR3 / Android 18 shape). Kotlin cannot express a true interface
// default method without -Xjvm-default=all, so this fixture is Java. The shim
// must not be hooked on top of the real binding, or the permission hook body
// runs twice per binder transaction.
interface NmsChannelShimFixtureApi {
    default void deleteNotificationChannel(String pkg, String channelId) {
        deleteNotificationChannel(pkg, channelId, 0);
    }

    void deleteNotificationChannel(String pkg, String channelId, int userId);
}
