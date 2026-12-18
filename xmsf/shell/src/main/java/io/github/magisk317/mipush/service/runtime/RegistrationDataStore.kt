package io.github.magisk317.mipush.service

import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.platform.support.PermissionUtils
import io.github.magisk317.mipush.utils.RegistrationHelper
import android.content.Context
import io.github.magisk317.mipush.runtime.store.db.RegisteredApplicationDb
import io.github.magisk317.mipush.runtime.store.kmp.RuntimePendingRegistrationRow
import io.github.magisk317.mipush.runtime.store.kmp.RuntimeRegisteredApplicationRow
import io.github.magisk317.mipush.compat.RegistrationStateStore
import io.github.magisk317.mipush.runtime.store.kmp.RegisteredAppRegisteredType

internal interface RegistrationDataStore {
    fun currentUserId(): Int
    fun getRegisteredApplication(packageName: String, userId: Int): RuntimeRegisteredApplicationRow?
    fun registerApplication(packageName: String, userId: Int): RuntimeRegisteredApplicationRow
    fun setRegistrationPolicy(packageName: String, type: Int, userId: Int, clearPending: Boolean = true): Boolean
    fun getPendingRegistration(packageName: String, userId: Int): RuntimePendingRegistrationRow?
    fun savePendingRegistration(request: RuntimePendingRegistrationRow)
    fun clearPendingRegistration(packageName: String, userId: Int): Int
    fun update(application: RuntimeRegisteredApplicationRow): Long
}

private object ProductionRegistrationDataStore : RegistrationDataStore {
    override fun currentUserId(): Int = Utils.requireValidUserId(Utils.myUserId())
    override fun getRegisteredApplication(packageName: String, userId: Int): RuntimeRegisteredApplicationRow? =
        RegisteredApplicationDb.getRegisteredApplication(packageName, userId)
    override fun registerApplication(packageName: String, userId: Int): RuntimeRegisteredApplicationRow =
        RegisteredApplicationDb.registerApplication(packageName)
    override fun setRegistrationPolicy(packageName: String, type: Int, userId: Int, clearPending: Boolean): Boolean =
        RegisteredApplicationDb.setRegistrationPolicy(packageName, type, userId, clearPending)
    override fun getPendingRegistration(packageName: String, userId: Int): RuntimePendingRegistrationRow? =
        RegisteredApplicationDb.getPendingRegistration(packageName, userId)
    override fun savePendingRegistration(request: RuntimePendingRegistrationRow) =
        RegisteredApplicationDb.savePendingRegistration(request)
    override fun clearPendingRegistration(packageName: String, userId: Int): Int =
        RegisteredApplicationDb.clearPendingRegistration(packageName, userId)
    override fun update(application: RuntimeRegisteredApplicationRow): Long = RegisteredApplicationDb.update(application)
}

internal interface RegistrationStateUpdater { fun markUnregistered(application: RuntimeRegisteredApplicationRow): Boolean }

private object ProductionRegistrationStateUpdater : RegistrationStateUpdater {
    override fun markUnregistered(application: RuntimeRegisteredApplicationRow): Boolean =
        RegistrationStateStore.updateIfChanged(application, RegisteredAppRegisteredType.Unregistered, RegistrationStateStore.Source.MANUAL)
}

internal object RegistrationStateUpdaterHolder {
    @Volatile
    var current: RegistrationStateUpdater = ProductionRegistrationStateUpdater
    fun resetForTests() { current = ProductionRegistrationStateUpdater }
}

internal interface RegistrationRootAccess {
    fun request(): Boolean
}

private object ProductionRegistrationRootAccess : RegistrationRootAccess {
    override fun request(): Boolean = PermissionUtils.requestRootAccess()
}

internal interface RegistrationCleanup { fun remove(context: Context, packageName: String, userId: Int): Boolean }

private object ProductionRegistrationCleanup : RegistrationCleanup {
    override fun remove(context: Context, packageName: String, userId: Int): Boolean = RegistrationHelper(context, packageName).removeMiPushData(userId)
}

internal object RegistrationCleanupHolder {
    @Volatile
    var current: RegistrationCleanup = ProductionRegistrationCleanup
    fun resetForTests() { current = ProductionRegistrationCleanup }
}

internal object RegistrationRootAccessHolder {
    @Volatile
    var current: RegistrationRootAccess = ProductionRegistrationRootAccess
    fun resetForTests() { current = ProductionRegistrationRootAccess }
}

internal object RegistrationDataStoreHolder {
    @Volatile
    var current: RegistrationDataStore = ProductionRegistrationDataStore
    fun resetForTests() { current = ProductionRegistrationDataStore }
}
