package io.github.magisk317.mipush.manager.runtime.read

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class ManagerConfigurationUploadAttributesTest {
    @Test
    fun `invalid json and runtime error carry distinct reasons and error class`() {
        val invalidJson = configurationUploadFailureAttributes(
            reason = "configuration_upload_invalid_json",
            payloadSize = 128,
            errorClass = "ConfigJsonException",
        )
        val runtimeError = configurationUploadFailureAttributes(
            reason = "configuration_upload_runtime_error",
            payloadSize = 128,
            errorClass = "IllegalStateException",
        )

        assertEquals("configuration_upload_invalid_json", invalidJson["reason"])
        assertEquals("configuration_upload_runtime_error", runtimeError["reason"])
        assertEquals("ConfigJsonException", invalidJson["error_class"])
        assertEquals("IllegalStateException", runtimeError["error_class"])
        assertEquals("128", invalidJson["payload_size"])
        assertEquals("error", runtimeError["result"])
        assertEquals("config_upload", runtimeError["stage"])
        assertEquals("main", runtimeError["process"])
    }

    @Test
    fun `error class is omitted when not supplied`() {
        val attrs = configurationUploadFailureAttributes(
            reason = "configuration_upload_missing_descriptor",
        )
        assertFalse("error_class" in attrs)
        assertFalse("payload_size" in attrs)
        assertEquals("configuration_upload_missing_descriptor", attrs["reason"])
    }
}
