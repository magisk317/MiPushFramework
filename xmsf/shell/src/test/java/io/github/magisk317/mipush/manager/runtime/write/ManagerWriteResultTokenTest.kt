package io.github.magisk317.mipush.manager.runtime.write

import io.github.magisk317.mipush.manager.api.ManagerProtocol
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ManagerWriteResultTokenTest {
    @Test
    fun `idempotent no-op is a skip not an error`() {
        assertEquals(
            "skip",
            managerWriteResultToken(
                status = ManagerProtocol.WRITE_STATUS_FAILED,
                details = "application_no_change",
            ),
        )
        assertEquals(
            "error",
            managerWriteResultToken(
                status = ManagerProtocol.WRITE_STATUS_FAILED,
                details = "application_not_found",
            ),
        )
    }

    @Test
    fun `existing control-plane skip classification is preserved`() {
        assertEquals(
            "skip",
            managerWriteResultToken(
                status = ManagerProtocol.WRITE_STATUS_FAILED,
                details = "zygisk_packages_unavailable",
            ),
        )
        assertEquals(
            "ok",
            managerWriteResultToken(
                status = ManagerProtocol.WRITE_STATUS_SUCCESS,
                details = "application_updated",
            ),
        )
        assertEquals(
            "skip",
            managerWriteResultToken(
                status = ManagerProtocol.WRITE_STATUS_UNSUPPORTED,
                details = "whatever",
            ),
        )
    }
}
