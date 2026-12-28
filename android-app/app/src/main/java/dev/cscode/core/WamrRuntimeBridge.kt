package dev.cscode.core

import android.content.Context
import java.util.zip.ZipInputStream

/**
 * Sandboxed WAMR-2.4.6 bridge (`libcscode_jni.so` -> `cscode_wamr.c`).
 * Enforces memory page caps, instruction metering limits, and watchdog termination timeouts.
 * Document output crosses JNI as raw `ByteArray` and is decoded safely as UTF-8 in Kotlin
 * (replacing malformed sequences rather than risking a JNI `NewStringUTF` abort).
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
        if (!isAvailable) {
            return ExtensionCallResult(
                ok = false,
                errorCode = -10,
                errorLabel = "WAMR unavailable",
                error = "WAMR unavailable: runtime not linked",
            )
        }
        val maxPages = (memoryCapMb.coerceIn(4, 64) * 16)
        val instrLimit = (fuelMillions.coerceIn(1, 20) * 1_000_000)
        val raw = nativeCallApiVersion(extId, wasmBytes, maxPages, instrLimit, timeoutMs)
        return parseResultBytes(raw.toByteArray(Charsets.UTF_8))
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
        if (!isAvailable) {
            return ExtensionCallResult(
                ok = false,
                errorCode = -10,
                errorLabel = "WAMR unavailable",
                error = "WAMR unavailable: runtime not linked",
            )
        }
        val maxPages = (memoryCapMb.coerceIn(4, 64) * 16)
        val instrLimit = (fuelMillions.coerceIn(1, 20) * 1_000_000)
        val rawBytes = nativeCallDocFn(extId, wasmBytes, handlerName, inputUtf8, maxPages, instrLimit, timeoutMs)
            ?: return ExtensionCallResult(
                ok = false,
                errorCode = -15,
                errorLabel = "Memory cap reached",
                error = "Memory cap reached: JNI response allocation failed",
            )
        return parseResultBytes(rawBytes)
    }

    fun evict(extId: String) {
        if (libraryLoaded) runCatching { nativeEvict(extId) }
    }

    fun evictAll() {
        if (libraryLoaded) runCatching { nativeEvictAll() }
    }

    /**
     * Runs a quick live on-device WAMR-2.4.6 sandbox self-test against the bundled
     * `examples/json-tools-ext.csext` inside an isolated temporary slot.
     */
    fun runSandboxSelfTest(
        context: Context,
        memoryCapMb: Int,
        fuelMillions: Int,
    ): SandboxSelfTestResult {
        if (!isAvailable) {
            return SandboxSelfTestResult(
                ok = false,
                summary = "WAMR runtime unavailable",
                checks = listOf("FAIL: libcscode_jni.so did not link WAMR-2.4.6"),
            )
        }
        val wasmBytes = extractDemoWasm(context)
            ?: return SandboxSelfTestResult(
                ok = false,
                summary = "Bundled demo WASM missing",
                checks = listOf("FAIL: assets/examples/json-tools-ext.csext missing main.wasm"),
            )

        val slotId = "__selftest__"
        val checks = mutableListOf<String>()
        var allOk = true
        try {
            val ver = callApiVersion(slotId, wasmBytes, memoryCapMb, fuelMillions)
            if (ver.ok && ver.output.trim() == "1") {
                checks += "PASS api_version -> 1"
            } else {
                allOk = false
                checks += "FAIL api_version -> ${ver.error.ifBlank { ver.output }}"
            }

            val minified = """{"app":"CS Code","ok":true,"items":[1,2]}"""
            val fmt = callDocumentFn(slotId, wasmBytes, "ext_format_json", minified.toByteArray(Charsets.UTF_8), memoryCapMb, fuelMillions)
            if (fmt.ok && fmt.output.contains("\n  \"app\": \"CS Code\"")) {
                checks += "PASS format_json -> ${fmt.output.length} chars"
            } else {
                allOk = false
                checks += "FAIL format_json -> ${fmt.error.ifBlank { "unexpected output" }}"
            }

            val min = if (fmt.ok) {
                callDocumentFn(slotId, wasmBytes, "ext_minify_json", fmt.output.toByteArray(Charsets.UTF_8), memoryCapMb, fuelMillions)
            } else fmt
            if (min.ok && !min.output.contains('\n') && min.output.length < fmt.output.length) {
                checks += "PASS minify_json -> ${min.output.length} chars"
            } else {
                allOk = false
                checks += "FAIL minify_json -> ${min.error.ifBlank { "unexpected output" }}"
            }

            val lintOk = callDocumentFn(slotId, wasmBytes, "ext_lint_json", minified.toByteArray(Charsets.UTF_8), memoryCapMb, fuelMillions)
            val lintBad = callDocumentFn(slotId, wasmBytes, "ext_lint_json", "{\n  \"x\": 1,\n}".toByteArray(Charsets.UTF_8), memoryCapMb, fuelMillions)
            if (lintOk.ok && lintOk.output == "OK" && lintBad.ok && lintBad.output.startsWith("ERR\t3\t1\t")) {
                checks += "PASS lint_json -> valid='OK', bad=3:1"
            } else {
                allOk = false
                checks += "FAIL lint_json -> ok='${lintOk.output}' bad='${lintBad.output}' ${lintBad.error}"
            }
        } finally {
            evict(slotId)
        }
        val passCount = checks.count { it.startsWith("PASS") }
        return SandboxSelfTestResult(
            ok = allOk,
            summary = if (allOk) "Self-test passed ($passCount/${checks.size})" else "Self-test failed ($passCount/${checks.size})",
            checks = checks,
        )
    }

    private fun extractDemoWasm(context: Context): ByteArray? = runCatching {
        context.assets.open("examples/json-tools-ext.csext").use { raw ->
            ZipInputStream(raw).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.endsWith(".wasm")) {
                        return@use zis.readBytes()
                    }
                    zis.closeEntry()
                }
                null
            }
        }
    }.getOrNull()

    private fun parseResultBytes(rawBytes: ByteArray): ExtensionCallResult {
        val okPrefix = byteArrayOf('O'.code.toByte(), 'K'.code.toByte(), '\t'.code.toByte())
        if (startsWith(rawBytes, okPrefix)) {
            val out = String(rawBytes, okPrefix.size, rawBytes.size - okPrefix.size, Charsets.UTF_8)
            return ExtensionCallResult(ok = true, output = out)
        }
        val text = String(rawBytes, Charsets.UTF_8)
        if (text.startsWith("PLUGIN_ERR\t")) {
            val code = text.substringAfter('\t').toIntOrNull() ?: -1
            val msg = when (code) {
                -1 -> "Syntax error in input document"
                -2 -> "Invalid UTF-8 input"
                -3 -> "Output buffer too small"
                else -> "Plugin error code $code"
            }
            return ExtensionCallResult(
                ok = false,
                pluginErrorCode = code,
                errorLabel = "Plugin error",
                error = msg,
            )
        }
        val parts = text.split('\t', limit = 3)
        if (parts.size >= 3 && parts[0] == "ERR") {
            val code = parts[1].toIntOrNull() ?: -1
            val detail = parts[2].ifBlank { "WAMR execution error" }
            val label = mapErrorLabel(code, detail)
            return ExtensionCallResult(
                ok = false,
                errorCode = code,
                errorLabel = label,
                error = "$label: $detail",
            )
        }
        return ExtensionCallResult(
            ok = false,
            errorCode = -1,
            errorLabel = "Runtime error",
            error = text.removePrefix("ERR\t").ifBlank { "WAMR execution error" },
        )
    }

    private fun mapErrorLabel(code: Int, detail: String): String = when (code) {
        -10 -> "WAMR unavailable"
        -11 -> "Invalid arguments"
        -12 -> "Runtime init failed"
        -13 -> "Load/ABI error"
        -14 -> "Missing export"
        -15 -> "Memory cap reached"
        -16 -> if (detail.contains("instruction", ignoreCase = true)) {
            "Instruction limit exceeded"
        } else {
            "Runtime trap"
        }
        -17 -> "Timed out"
        -18 -> "Buffer limit exceeded"
        else -> "Runtime error ($code)"
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) {
            if (bytes[i] != prefix[i]) return false
        }
        return true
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
    ): ByteArray?

    private external fun nativeEvict(extId: String)
    private external fun nativeEvictAll()
}
