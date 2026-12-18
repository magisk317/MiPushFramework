package com.xiaomi.push.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MIPushNotificationViewSupportTest {
    @Test
    fun `dedicated small icon wins over large icon`() {
        assertEquals(2, MIPushNotificationViewSupport.chooseSmallIconId(2, 1, 3, 4))
    }

    @Test
    fun `large icon is fallback before application icon`() {
        assertEquals(1, MIPushNotificationViewSupport.chooseSmallIconId(0, 1, 3, 4))
        assertEquals(3, MIPushNotificationViewSupport.chooseSmallIconId(0, 0, 3, 4))
        assertEquals(4, MIPushNotificationViewSupport.chooseSmallIconId(0, 0, 0, 4))
    }
}
