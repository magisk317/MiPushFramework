package com.xiaomi.push.service

/**
 * Diagnostics-domain slice of [IPushRuntimeObserver]: the foundation layer reports structured
 * events here and the product layer decides where they go (MagiskOtel, JSONL sink, suppression
 * rules). Vendor keeps no product-layer import, so stock logging (MyLog) stays untouched for
 * logcat parity while the event stream stays queryable on the product side.
 */
interface IPushRuntimeDiagnosticsObserver {

    /**
     * [statusOk] drives the product-layer success-path suppression. [attributes] must already
     * be sanitised at the call site: class name plus a short reason, never raw exception text,
     * socket addresses or tokens.
     */
    fun onDiagnosticEvent(
        name: String,
        attributes: Map<String, String> = emptyMap(),
        statusOk: Boolean = true,
    ) {}
}
