package io.github.magisk317.mipush.service.runtime

import com.xiaomi.push.service.PushClientsManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class XMPushServiceLifecycleRuntimeTest {
    @Test
    fun `product listener appends channel tracking without replacing stock listeners`() {
        val manager = newManager()
        val syncSources = mutableListOf<String>()
        val runtime = XMPushServiceLifecycleRuntime(syncSources::add)

        runtime.configureClientChangeListener(manager)
        val listener = getRegisteredListener(manager)
        listener.onChange()

        assertEquals(1, getRegisteredListeners(manager).size)
        assertEquals(
            listOf(
                "XMPushServiceLifecycleRuntime.configureClientChangeListener",
                "XMPushServiceLifecycleRuntime.ClientChangeListener",
            ),
            syncSources,
        )
    }

    @Test
    fun `close removes only the product listener and blocks late callbacks`() {
        val manager = newManager()
        val syncSources = mutableListOf<String>()
        val runtime = XMPushServiceLifecycleRuntime(syncSources::add)
        runtime.configureClientChangeListener(manager)
        val listener = getRegisteredListener(manager)

        runtime.close()
        listener.onChange()

        assertEquals(0, getRegisteredListeners(manager).size)
        assertEquals(
            listOf("XMPushServiceLifecycleRuntime.configureClientChangeListener"),
            syncSources,
        )
    }

    private fun newManager(): PushClientsManager {
        val constructor = PushClientsManager::class.java.getDeclaredConstructor()
        constructor.isAccessible = true
        return constructor.newInstance()
    }

    private fun getRegisteredListeners(manager: PushClientsManager): List<PushClientsManager.ClientChangeListener> {
        val field = PushClientsManager::class.java.getDeclaredField("clients")
        field.isAccessible = true
        val collection = field.get(manager)
        val listeners = collection.javaClass.getDeclaredField("clientChangeListeners")
        listeners.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return (listeners.get(collection) as List<PushClientsManager.ClientChangeListener>).toList()
    }

    private fun getRegisteredListener(manager: PushClientsManager): PushClientsManager.ClientChangeListener =
        getRegisteredListeners(manager).single()

}
