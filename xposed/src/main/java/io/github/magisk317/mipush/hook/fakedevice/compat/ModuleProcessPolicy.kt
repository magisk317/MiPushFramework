package io.github.magisk317.mipush.hook.fakedevice.compat

object ModuleProcessPolicy {
    private val defaultDeniedProcessPrefixes = listOf(
        ":sandboxed_process",
        ":widgetProcess",
        ":webview",
        ":renderer",
        ":gpu",
        ":isolated",
    )

    /**
     * Process names that identify a system server rather than any app. Frameworks normalize
     * system_server's process name to "android" here, while some report "system" or
     * "system_server" directly (issue #159). A third-party package loaded inside one of these
     * processes keeps its own packageName, so only these names can recognize a system host.
     */
    private val systemProcessNames = setOf("android", "system", "system_server")

    fun isSystemProcessName(processName: String): Boolean =
        processName.trim() in systemProcessNames

    fun shouldHandleProcess(packageName: String, processName: String): Boolean {
        return shouldHandleProcess(ModuleCompatRegistry.getProfile(packageName), packageName, processName)
    }

    internal fun shouldHandleProcess(
        profile: ModuleCompatProfile?,
        packageName: String,
        processName: String,
    ): Boolean {
        if (profile == null) {
            return false
        }
        // Applies to every profile shape, auto-detected ones included: their relaxed process-name
        // rule below tolerates custom names, but never a system process (issue #159).
        if (isSystemProcessName(processName)) {
            return false
        }
        if (profile.isAutoDetected) {
            return processName.isNotBlank()
        }
        if (processName == packageName) {
            return true
        }
        if (!processName.startsWith("$packageName:")) {
            return false
        }
        val suffix = processName.removePrefix(packageName)
        val deniedPrefixes = profile.deniedProcessPrefixes ?: defaultDeniedProcessPrefixes
        if (deniedPrefixes.any { suffix.startsWith(it) }) {
            return false
        }
        val allowedSuffixes = profile.allowedProcessSuffixes
        if (allowedSuffixes != null) {
            return suffix in allowedSuffixes
        }
        return true
    }
}
