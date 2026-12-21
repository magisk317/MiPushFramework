package com.xiaomi.mipush.sdk

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * MiPushMessage is Java-serialized into the notification click intent ("key_message") and read
 * back by the stock SDK bundled inside the target app, which declares `HashMap extra`.
 *
 * ART's ObjectStreamClass only binds a stream field to a local field when name AND declared
 * type match, so writing `extra` as `Map` makes the app see `extra == null` and crash on
 * `getExtra().get(...)` (e.g. com.douban.frodo FacadeActivity). OpenJDK is lenient here, so a
 * JVM round-trip alone cannot catch the regression: assert the declared type directly.
 */
class MiPushMessageWireTypeTest {

    @Test
    fun `extra is declared as HashMap to match the stock serialized form`() {
        val field = MiPushMessage::class.java.getDeclaredField("extra")
        assertEquals(HashMap::class.java, field.type)
    }

    @Test
    fun `extra survives a serialization round trip`() {
        val original = MiPushMessage().apply {
            messageId = "msg-001"
            extra = hashMapOf("notify_effect" to "2")
        }

        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).use { out -> out.writeObject(original) } }
            .toByteArray()
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() as MiPushMessage }

        assertEquals("msg-001", restored.messageId)
        assertEquals(mapOf("notify_effect" to "2"), restored.extra)
    }

    @Test
    fun `extra starts as an empty HashMap and null assignment empties instead of nulling`() {
        val message = MiPushMessage()
        assertNotNull(message.extra)
        assertTrue(message.extra!!.isEmpty())

        message.extra = hashMapOf("notify_effect" to "2")
        message.extra = null

        // Stock setExtra(null) clears the map; it never nulls the field.
        assertNotNull(message.extra)
        assertTrue(message.extra!!.isEmpty())
    }
}
