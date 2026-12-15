package io.github.magisk317.mipush.notification

import io.github.magisk317.mipush.common.cache.ApplicationNameCache
import io.github.magisk317.mipush.common.utils.logD
import android.annotation.TargetApi
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import io.github.magisk317.mipush.notification.NotificationManagerEx
import com.xiaomi.push.service.NotificationManagerHelper
import com.xiaomi.xmpush.thrift.PushMetaInfo
import io.github.magisk317.mipush.platform.support.XMPushUtils
import io.github.magisk317.mipush.common.utils.NotificationUtils.getChannelIdByPkg
import io.github.magisk317.mipush.common.utils.NotificationUtils.getGroupIdByPkg
import io.github.magisk317.mipush.common.utils.NotificationUtils.isMiPushManagedChannelId

object NotificationChannelManager {
    @JvmStatic
    fun getNotificationManagerEx(): NotificationManagerEx = NotificationManagerEx

    private fun createGroupWithPackage(
        packageName: String,
        appName: CharSequence
    ): NotificationChannelGroup = NotificationChannelGroup(getGroupIdByPkg(packageName), appName)

    private fun createChannelWithPackage(
        context: Context,
        metaInfo: PushMetaInfo,
        packageName: String
    ): NotificationChannel? {
        val configuration = XMPushUtils.getConfiguration(metaInfo)
        val channelName = configuration.channelName("未分类")
        val channelDescription = configuration.channelDescription(null)
        val sound = resolveChannelSound(metaInfo)

        val channel = NotificationChannel(
            getChannelId(context, metaInfo, packageName),
            channelName,
            NotificationManager.IMPORTANCE_HIGH
        )
        channel.description = channelDescription
        if (sound != null) {
            val attr = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            channel.setSound(Uri.parse(sound), attr)
        }
        return channel
    }

    /** Resolves the sound used for a newly provisioned channel. */
    internal fun resolveChannelSound(metaInfo: PushMetaInfo): String? {
        val configuration = XMPushUtils.getConfiguration(metaInfo)
        configuration.soundUrl(null)?.takeIf { it.isNotBlank() }?.let { return it }
        configuration.notificationSoundUri(null)?.takeIf { it.isNotBlank() }?.let { return it }
        if (VoipNotificationHelper.isIncomingCall(metaInfo)) {
            return runCatching {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE).toString()
            }.getOrNull()
        }
        return null
    }

    /**
     * Reconciles a canonical MiPush channel without touching borrowed or user-customized channels.
     * Android channel sound is immutable after creation; a safe rebuild preserves the public
     * channel attributes that are independent of the payload sound.
     */
    @JvmStatic
    fun ensureChannelSound(
        context: Context,
        metaInfo: PushMetaInfo,
        packageName: String,
        channelId: String,
    ): String {
        if (!isMiPushManagedChannelId(packageName, channelId)) return channelId
        if (channelId != getChannelId(context, metaInfo, packageName)) return channelId
        val desiredSound = resolveChannelSound(metaInfo) ?: return channelId
        val existing = runCatching {
            getNotificationManagerEx().getNotificationChannel(packageName, channelId)
        }.getOrNull() ?: return channelId
        if (existing.sound?.toString() == desiredSound) return channelId
        // hasUserSetSound/Importance are the platform's explicit user-edit markers. A channel
        // with custom vibration or DND state is also retained because those settings have no
        // independent user-set marker on all supported API levels.
        if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                (existing.hasUserSetSound() || existing.hasUserSetImportance())) ||
            existing.shouldVibrate() || existing.canBypassDnd()) {
            logD("ensureChannelSound() preserves user channel pkg=$packageName channel=$channelId")
            return channelId
        }
        val replacement = copyChannel(existing, Uri.parse(desiredSound))
        val rebuilt = runCatching {
            check(getNotificationManagerEx().deleteNotificationChannel(packageName, channelId)) {
                "channel delete rejected"
            }
            getNotificationManagerEx().createNotificationChannels(packageName, listOf(replacement))
            check(getNotificationManagerEx().getNotificationChannel(packageName, channelId) != null) {
                "channel recreate not visible"
            }
            replacement.id
        }.onFailure {
            // Deleting a channel is destructive if the target-side create path rejects the new
            // sound. Best-effort restore the original channel before returning its id.
            getNotificationManagerEx().createNotificationChannels(
                packageName,
                listOf(copyChannel(existing, existing.sound)),
            )
            logD("ensureChannelSound() kept existing channel pkg=$packageName channel=$channelId error=${it.message}")
        }.getOrNull()
        return rebuilt ?: channelId
    }

    private fun copyChannel(source: NotificationChannel, sound: Uri?): NotificationChannel =
        NotificationChannel(source.id, source.name, source.importance).apply {
            description = source.description
            group = source.group
            enableLights(source.shouldShowLights())
            lightColor = source.lightColor
            enableVibration(source.shouldVibrate())
            vibrationPattern = source.vibrationPattern
            lockscreenVisibility = source.lockscreenVisibility
            setShowBadge(source.canShowBadge())
            setBypassDnd(source.canBypassDnd())
            setSound(sound, source.audioAttributes)
        }

    @JvmStatic
    fun getChannelId(context: Context, metaInfo: PushMetaInfo, packageName: String): String {
        val configuration = XMPushUtils.getConfiguration(metaInfo)
        val sourceChannelId = configuration.channelId(null)
            ?.takeIf(String::isNotBlank)
            ?: NotificationManagerHelper.DEFAULT_ID
        // Stock 7.4.67-C g1.i/m namespaces channels as mipush|pkg|source when
        // belong-to-app is available and mipush_pkg_source otherwise. The old
        // ch_<package>_<source> name was invisible to stock g1.u ownership checks, so all
        // newly provisioned channels use the stock identity required by active clear.
        return NotificationManagerHelper.from(context.applicationContext, packageName)
            .getMipushChannelId(sourceChannelId)
    }

    internal fun getLegacyChannelId(metaInfo: PushMetaInfo, packageName: String): String {
        // This is lookup-only migration support for channels created before the stock
        // 7.4.67-C naming alignment. Reusing an existing ID preserves the user's channel
        // importance and sound; channel creation must continue through getChannelId().
        val configuration = XMPushUtils.getConfiguration(metaInfo)
        return getChannelIdByPkg(packageName) + "_" + configuration.channelId("")
    }

    @JvmStatic
    fun getCandidateChannelIds(context: Context, metaInfo: PushMetaInfo, packageName: String): List<String> {
        val candidates = mutableListOf<String>()
        val custom = XMPushUtils.getConfiguration(metaInfo)
        custom.borrowChannelId(null)?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
        val stockChannelId = getChannelId(context, metaInfo, packageName)
        candidates.add(stockChannelId)
        val legacyChannelId = getLegacyChannelId(metaInfo, packageName)
        candidates.add(legacyChannelId)
        custom.channelId(null)?.takeIf { it.isNotBlank() }?.let { rawId ->
            candidates.add(rawId)
            candidates.add("ch_${packageName}_${rawId}")
            candidates.add("mipush|${packageName}|${rawId}")
            candidates.add("mipush_${packageName}_${rawId}")
        }
        return candidates.distinct()
    }

    @JvmStatic
    fun isNotificationChannelEnabled(channel: NotificationChannel?): Boolean {
        return channel != null && channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    @JvmStatic
    fun isNotificationChannelEnabled(packageName: String, channelId: String?): Boolean {
        if (!channelId.isNullOrEmpty()) {
            return try {
                val channel = NotificationManagerEx.getNotificationChannel(packageName, channelId)
                isNotificationChannelEnabled(channel)
            } catch (_: Exception) {
                // 查询失败时降级为"禁用"，避免绕过用户通道设置
                false
            }
        }
        return false
    }

    @JvmStatic
    fun registerChannelIfNeeded(
        context: Context,
        metaInfo: PushMetaInfo,
        packageName: String
    ): NotificationChannel? {
        val appName = ApplicationNameCache.getAppName(context, packageName) ?: return null
        return createNotificationChannel(context, metaInfo, packageName, appName)
    }

    private fun createNotificationChannel(
        context: Context,
        metaInfo: PushMetaInfo,
        packageName: String,
        appName: CharSequence
    ): NotificationChannel? {
        val notificationChannelGroup = createGroupWithPackage(packageName, appName)
        getNotificationManagerEx().createNotificationChannelGroups(
            packageName,
            listOf(notificationChannelGroup)
        )

        // 建组在部分 ROM 上只更新、不创建缺失的组（issue #149：一台 system_server 混淆的
        // Android 16 设备上 updateNotificationChannelGroupForPackage 永远无法落地新组，NMS
        // 的 PreferencesHelper.createNotificationChannel 随即抛
        // "NotificationChannelGroup doesn't exist"，19 次 IAE 每次发布一条，
        // 全部通知被 publish skipped）。组只是 UI 归类装饰，不是投递必需项：
        // 校验组真的存在才挂到通道上，否则发一个无组通道，保证通知至少能出来。
        val groupProvisioned = runCatching {
            getNotificationManagerEx()
                .getNotificationChannelGroup(packageName, notificationChannelGroup.id) != null
        }.getOrDefault(false)

        val notificationChannel = createChannelWithPackage(context, metaInfo, packageName)
        if (notificationChannel != null) {
            if (groupProvisioned) {
                notificationChannel.group = notificationChannelGroup.id
            } else {
                logD(
                    "createNotificationChannel() group unavailable, publishing group-less channel " +
                        "pkg=$packageName group=${notificationChannelGroup.id}",
                )
            }
            getNotificationManagerEx().createNotificationChannels(
                packageName,
                listOf(notificationChannel)
            )
        }
        return notificationChannel
    }
}
