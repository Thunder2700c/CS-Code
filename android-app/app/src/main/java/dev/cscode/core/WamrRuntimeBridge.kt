package dev.cscode.core

/**
 * Sandboxed WAMR-2.4.6 bridge (`libcscode_jni.so` -> `cscode_wamr.c`).
 * Enforces memory page caps, instruction metering limits, and watchdog termination timeouts.
 */
object WamrRuntimeBridge {
    private val libraryLoaded: Boolean = try {
        System.loadLibrary("cscode_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    val isAvailable: Boolean
        get() = libraryLoaded && runCatching { nativeIsAvailable() }.getOrDefault(false)

    fun callApiVersion(
        extId: String,
        wasmBytes: ByteArray,
        memoryCapMb: Int,
        fuelMillions: Int,
        timeoutMs: Int = 2500,
    ): ExtensionCallResult {
        if (!isAvailable) return ExtensionCallResult(ok = false, error = "WAMR runtime not linked")
        val maxPages = (memoryCapMb.coerceIn(4, 64) * 16)
        val instrLimit = (fuelMillions.coerceIn(1, 20) * 1_000_000)
        val raw = nativeCallApiVersion(extId, wasmBytes, maxPages, instrLimit, timeoutMs)
        return parseResult(raw)
    }

    fun callDocumentFn(
        extId: String,
        wasmBytes: ByteArray,
        handlerName: String,
        inputUtf8: ByteArray,
        memoryCapMb: Int,
        fuelMillions: Int,
        timeoutMs: Int = 2500,
    ): ExtensionCallResult {
        if (!isAvailable) return ExtensionCallResult(ok = false, error = "WAMR runtime not linked")
        val maxPages = (memoryCapMb.coerceIn(4, 64) * 16)
        val instrLimit = (fuelMillions.coerceIn(1, 20) * 1_000_000)
        val raw = nativeCallDocFn(extId, wasmBytes, handlerName, inputUtf8, maxPages, instrLimit, timeoutMs)
        return parseResult(raw)
    }

    fun evict(extId: String) {
        if (libraryLoaded) runCatching { nativeEvict(extId) }
    }

    fun evictAll() {
        if (libraryLoaded) runCatching { nativeEvictAll() }
    }

    private fun parseResult(raw: String): ExtensionCallResult = when {
        raw.startsWith("OK\t") -> ExtensionCallResult(ok = true, output = raw.substring(3))
        raw.startsWith("PLUGIN_ERR\t") -> {
            val code = raw.substringAfter('\t').toIntOrNull() ?: -1
            val msg = when (code) {
                -1 -> "Syntax error in input document"
                -2 -> "Invalid UTF-8 input"
                -3 -> "Output buffer too small"
                else -> "Plugin error code $code"
            }
            ExtensionCallResult(ok = false, pluginErrorCode = code, error = msg)
        }
        else -> ExtensionCallResult(ok = false, error = raw.removePrefix("ERR\t"))
    }

    private external fun nativeIsAvailable(): Boolean
    private external fun nativeCallApiVersion(
        extId: String,
        wasmBytes: ByteArray,
        maxMemoryPages: Int,
        instructionLimit: Int,
        timeoutMs: Int,
    ): String

    private external fun nativeCallDocFn(
        extId: String,
        wasmBytes: ByteArray,
        funcName: String,
        inputBytes: ByteArray,
        maxMemoryPages: Int,
        instructionLimit: Int,
        timeoutMs: Int,
    ): String

    private external fun nativeEvict(extId: String)
    private external fun nativeEvictAll()
}
