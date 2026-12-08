package io.github.magisk317.mipush.notification

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import io.github.magisk317.mipush.common.notification.ChannelNameEnricher
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.notification.policy.NotificationAppSettingsBlockSelector
import io.github.magisk317.mipush.notification.policy.NotificationDumpCommandContract
import io.github.magisk317.xposed.logging.XLog
import io.github.magisk317.mipush.platform.support.AppRootAccessFacade
import io.github.magisk317.mipush.platform.support.BoundedShellResult

private object RootLog {
    fun d(tag: String, message: String?) = XLog.tagged(tag).d { message.orEmpty() }
    fun w(tag: String, message: String?) = XLog.tagged(tag).w { message.orEmpty() }
}

object NotificationRootFallback {
    private const val TAG = "RootNotificationHelper"
    private val SIMPLE_CHANNEL_PATTERN = Regex("""channelId=([^\s,]+).*?importance=(\d+)""")
    private val POLICY_MARKERS = listOf(
        "zenMode=",
        "condition://",
        "ConditionProvider",
        "EVERY_NIGHT_DEFAULT_RULE",
    )

    private const val DUMP_TIMEOUT_SECONDS = 1
    private const val DUMP_TIMEOUT_MS = DUMP_TIMEOUT_SECONDS * 1_000L
    private val dumpCache = NotificationServiceDumpCache {
        AppRootAccessFacade.withRootCommandBudget(DUMP_TIMEOUT_MS) { runCommand ->
            NotificationDumpCommandContract.readDump(
                runCommand = { command -> runDumpsys(command, runCommand) },
                isUsable = ::isUsableNotificationServiceDump,
            )
        }
    }

    internal fun channelNameDump(): String? = dumpCache.current()?.output

    private fun isUsableNotificationServiceDump(output: String): Boolean =
        output.contains("NotificationChannel{") ||
            output.contains("NotificationChannelGroup{") ||
            SIMPLE_CHANNEL_PATTERN.containsMatchIn(output)

    /** 通道发生写操作（创建/删除）后可调用，丢弃缓存避免读到旧状态。 */
    fun invalidateCache() = dumpCache.invalidate()

    fun isRootAvailable(): Boolean = AppRootAccessFacade.withRootCommandBudget(DUMP_TIMEOUT_MS) { true } == true

    fun getNotificationChannel(
        packageName: String,
        channelId: String?,
        packageUid: Int? = null,
    ): NotificationChannel? {
        if (channelId.isNullOrEmpty()) return null
        val channels = getNotificationChannels(packageName, packageUid) ?: return null
        // 同一 channelId 可能存在于多个命名空间（xmsf / 目标 App），取最低 importance（最严格优先）
        return channels.filterNotNull()
            .filter { it.id == channelId }
            .minByOrNull { it.importance }
    }

    fun getNotificationChannels(
        packageName: String,
        packageUid: Int? = null,
    ): List<NotificationChannel?>? {
        val userId = Utils.myUserId().takeIf { it >= 0 } ?: return null
        val snapshot = dumpCache.current() ?: return null
        val identity = NotificationServiceDumpCache.PackageIdentity(packageName, packageUid, userId)
        snapshot.channels[identity]?.let { return it }
        val scoped = selectAppSettingsBlock(snapshot.output, identity) ?: return null
        return snapshot.channels.computeIfAbsent(identity) {
            val channels = parseChannels(scoped, packageName).filterNotNull()
            val enriched = ChannelNameEnricher.enrich(packageName, channels, snapshot.output, packageUid, userId)
            // 同一渠道 ID 保留最低 importance，避免读到比用户设置更宽松的副本。
            enriched.groupBy { it.id }
                .map { (_, group) -> group.minByOrNull { it.importance } }
                .sortedBy { it?.id }
        }
    }

    fun getNotificationChannelGroup(
        packageName: String,
        groupId: String,
        packageUid: Int? = null,
    ): NotificationChannelGroup? {
        val groups = getNotificationChannelGroups(packageName, packageUid) ?: return null
        return groups.filterNotNull().firstOrNull { it.id == groupId }
    }

    fun getNotificationChannelGroups(
        packageName: String,
        packageUid: Int? = null,
    ): List<NotificationChannelGroup?>? {
        val userId = Utils.myUserId().takeIf { it >= 0 } ?: return null
        val snapshot = dumpCache.current() ?: return null
        val identity = NotificationServiceDumpCache.PackageIdentity(packageName, packageUid, userId)
        snapshot.groups[identity]?.let { return it }
        val scoped = selectAppSettingsBlock(snapshot.output, identity) ?: return null
        return snapshot.groups.computeIfAbsent(identity) {
            parseGroups(scoped, packageName)
        }
    }

    private fun selectAppSettingsBlock(
        output: String,
        identity: NotificationServiceDumpCache.PackageIdentity,
    ): String? = NotificationAppSettingsBlockSelector.select(
        notificationDump = output,
        packageName = identity.packageName,
        preferredUid = identity.uid,
        requiredUserId = identity.userId,
    )

    fun areNotificationsEnabled(packageName: String): Boolean? {
        val command = "dumpsys notification policy"
        val output = AppRootAccessFacade.withRootCommandBudget(DUMP_TIMEOUT_MS) { runCommand ->
            runDumpsys(command, runCommand)
        } ?: return null
        val pattern = Regex("""$packageName.*?enqueue.*?=(true|false)""", RegexOption.DOT_MATCHES_ALL)
        return pattern.find(output)?.groupValues?.get(1)?.toBoolean()
    }

    private fun runDumpsys(command: String, runCommand: (String) -> BoundedShellResult): String? {
        // dumpsys 自身也设置超时，限制等待方退出后仍在运行的转储。
        val result = runCommand(command.replaceFirst("dumpsys ", "dumpsys -t $DUMP_TIMEOUT_SECONDS "))
        if (result.isSuccess) return result.stdoutText
        RootLog.w(TAG, "dumpsys failed: $command, exit=${result.exitCode}, timeout=${result.timedOut}")
        return null
    }

    internal fun parseChannels(output: String, packageName: String): List<NotificationChannel?> {
        val channels = mutableListOf<NotificationChannel?>()

        extractBalancedBlocks(output, "NotificationChannel").forEach { raw ->
            val channelId = firstFieldValue(
                raw,
                Regex("""\bmId='([^']*)'"""),
                Regex("""\bid=([^\s,}]+)""")
            ) ?: return@forEach
            val importance = firstFieldValue(
                raw,
                Regex("""\bmImportance=(\d+)"""),
                Regex("""\bimportance=(\d+)""")
            )?.toIntOrNull() ?: NotificationManager.IMPORTANCE_DEFAULT
            val name = firstFieldValue(
                raw,
                Regex("""\bmName='([^']*)'"""),
                Regex("""\bmName="([^"]*)""""),
                Regex("""\bmName=([^,}]*)"""),
                Regex("""\bname='([^']*)'"""),
                Regex("""\bname="([^"]*)""""),
                Regex("""\bname=([^,}]*)"""),
            ).orEmpty()
            if (isPolicyChannel(raw, channelId, name)) {
                RootLog.d(TAG, "skip policy channel while parsing $packageName: $channelId")
                return@forEach
            }
            runCatching {
                val channel = NotificationChannel(channelId, name.ifEmpty { channelId }, importance)
                channels.add(channel)
            }.onFailure {
                RootLog.w(TAG, "parse channel failed: $channelId, ${it.message}")
            }
        }

        if (channels.isEmpty()) {
            SIMPLE_CHANNEL_PATTERN.findAll(output).forEach { match ->
                val channelId = match.groupValues[1]
                val importance = match.groupValues[2].toIntOrNull() ?: NotificationManager.IMPORTANCE_DEFAULT
                val raw = surroundingText(output, match.range)
                if (isPolicyChannel(raw, channelId, channelId)) {
                    RootLog.d(TAG, "skip simple policy channel while parsing $packageName: $channelId")
                    return@forEach
                }
                runCatching {
                    val channel = NotificationChannel(channelId, channelId, importance)
                    channels.add(channel)
                }.onFailure {
                    RootLog.w(TAG, "parse simple channel failed: $channelId, ${it.message}")
                }
            }
        }

        RootLog.d(TAG, "parsed ${channels.size} channels for $packageName")
        return channels
    }

    internal fun parseGroups(output: String, packageName: String): List<NotificationChannelGroup?> {
        val groups = mutableListOf<NotificationChannelGroup?>()

        extractBalancedBlocks(output, "NotificationChannelGroup").forEach { raw ->
            val groupId = firstFieldValue(
                raw,
                Regex("""\bmId='([^']*)'"""),
                Regex("""\bid=([^\s,}]+)""")
            ) ?: return@forEach
            val name = firstFieldValue(
                raw,
                Regex("""\bmName='([^']*)'"""),
                Regex("""\bmName="([^"]*)""""),
                Regex("""\bmName=([^,}]*)"""),
                Regex("""\bname='([^']*)'"""),
                Regex("""\bname="([^"]*)""""),
                Regex("""\bname=([^,}]*)"""),
            ).orEmpty()
            if (isPolicyChannel(raw, groupId, name)) {
                RootLog.d(TAG, "skip policy channel group while parsing $packageName: $groupId")
                return@forEach
            }
            runCatching {
                val group = NotificationChannelGroup(groupId, name.ifEmpty { groupId })
                groups.add(group)
            }.onFailure {
                RootLog.w(TAG, "parse group failed: $groupId, ${it.message}")
            }
        }

        RootLog.d(TAG, "parsed ${groups.size} groups for $packageName")
        return groups
    }

    /**
     * Extract `Type{...}` blocks with nested braces (HyperOS vibration effect dumps nest `{}`).
     * The old `[^}]*` regex stopped at the first `}` and could drop later fields on some ROMs.
     */
    internal fun extractBalancedBlocks(output: String, type: String): List<String> {
        val prefix = "$type{"
        val blocks = mutableListOf<String>()
        var index = 0
        while (index < output.length) {
            val start = output.indexOf(prefix, index)
            if (start < 0) break
            val openBrace = start + type.length
            if (openBrace >= output.length || output[openBrace] != '{') {
                index = start + prefix.length
                continue
            }
            var depth = 0
            var cursor = openBrace
            while (cursor < output.length) {
                when (output[cursor]) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            blocks += output.substring(start, cursor + 1)
                            index = cursor + 1
                            break
                        }
                    }
                }
                cursor++
            }
            if (depth != 0) {
                // Unbalanced trailing dump: keep a conservative single-level slice.
                val fallbackEnd = output.indexOf('}', openBrace + 1).let { if (it < 0) output.length else it + 1 }
                blocks += output.substring(start, fallbackEnd)
                index = fallbackEnd
            }
        }
        return blocks
    }

    private fun firstFieldValue(raw: String, vararg patterns: Regex): String? {
        for (pattern in patterns) {
            val value = pattern.find(raw)?.groupValues?.getOrNull(1)
                ?.trim()
                ?.trim('\'', '"')
                ?.takeIf { it.isNotEmpty() && it != "null" }
            if (value != null) return value
        }
        return null
    }

    private fun surroundingText(output: String, range: IntRange): String {
        val start = (range.first - 200).coerceAtLeast(0)
        val end = (range.last + 200).coerceAtMost(output.lastIndex)
        if (start > end) return ""
        return output.substring(start, end + 1)
    }

    private fun isPolicyChannel(raw: String, id: String, name: String): Boolean {
        val text = "$raw $id $name"
        return POLICY_MARKERS.any { marker -> text.contains(marker, ignoreCase = true) }
    }
}
