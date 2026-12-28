package dev.cscode.core

/**
 * JNI implementation backed by `libcscode_jni.so` -> `libcscode_core.so` (Blood 0.0.25).
 * When the native library is not yet linked (e.g., pre-CI stub check), calls fail closed clearly
 * rather than silently faking Blood results in Kotlin.
 */
class NativeEditorCoreDriver : EditorCoreDriver {
    private val libraryLoaded: Boolean = try {
        System.loadLibrary("cscode_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    override val isNativeLinked: Boolean
        get() = libraryLoaded && runCatching { nativeIsLinked() }.getOrDefault(false)

    override fun classifyPath(path: String): FileClass {
        if (isNativeLinked) {
            val code = nativeClassifyPath(path.toByteArray(Charsets.UTF_8))
            if (code >= 0) return FileClass.fromCode(code)
        }
        val lower = path.lowercase()
        return when {
            lower.endsWith(".csext") -> FileClass.EXTENSION_PKG
            ARCHIVE_EXTS.any { lower.endsWith(it) } -> FileClass.ARCHIVE
            BINARY_EXTS.any { lower.endsWith(it) } -> FileClass.BINARY
            else -> FileClass.TEXT
        }
    }

    override fun validateJson(bytes: ByteArray): JsonDiagnostic {
        if (!isNativeLinked) {
            return JsonDiagnostic(ok = false, line = 1, column = 1, message = "cscode-core native library not linked")
        }
        val raw = nativeValidateJson(bytes)
        if (raw == "OK") return JsonDiagnostic(ok = true)
        if (raw == "UNAVAILABLE") {
            return JsonDiagnostic(ok = false, line = 1, column = 1, message = "cscode-core native library not linked")
        }
        val parts = raw.split('\t', limit = 4)
        return if (parts.size >= 4 && parts[0] == "ERR") {
            JsonDiagnostic(
                ok = false,
                line = parts[1].toIntOrNull() ?: 1,
                column = parts[2].toIntOrNull() ?: 1,
                message = parts[3],
            )
        } else {
            JsonDiagnostic(ok = false, line = 1, column = 1, message = raw)
        }
    }

    override fun formatJson(bytes: ByteArray): ByteArray? {
        if (!isNativeLinked) return null
        return nativeFormatJson(bytes)
    }

    override fun atomicWrite(path: String, content: ByteArray, durable: Boolean): Boolean {
        if (!isNativeLinked) return false
        return nativeAtomicWrite(path.toByteArray(Charsets.UTF_8), content, durable) == 0
    }

    override fun convertEol(content: ByteArray, targetCrlf: Boolean): ByteArray {
        if (!isNativeLinked) return content
        return nativeConvertEol(content, targetCrlf) ?: content
    }

    override fun bracketMatch(content: ByteArray, cursor: Int): BracketMatch? {
        if (!isNativeLinked || cursor < 0) return null
        val pair = nativeBracketMatch(content, cursor.toLong())
        return if (pair.size == 2 && pair[0] >= 0 && pair[1] >= 0) {
            BracketMatch(pair[0].toInt(), pair[1].toInt())
        } else {
            null
        }
    }

    override fun searchPage(
        rootPath: String,
        query: String,
        offset: Int,
        limit: Int,
        includeHidden: Boolean,
        respectGitignore: Boolean,
        caseSensitive: Boolean,
        isRegex: Boolean,
    ): SearchPage {
        if (!isNativeLinked) {
            return SearchPage(totalMatches = 0, items = emptyList(), error = "cscode-core native library not linked")
        }
        val tsv = nativeSearchPage(
            rootPath.toByteArray(Charsets.UTF_8),
            query.toByteArray(Charsets.UTF_8),
            offset.toLong(),
            limit.toLong(),
            includeHidden,
            respectGitignore,
            caseSensitive,
            isRegex,
        )
        if (tsv.startsWith("ERR\t")) {
            return SearchPage(0, emptyList(), error = tsv.removePrefix("ERR\t"))
        }
        if (tsv == "UNAVAILABLE") {
            return SearchPage(0, emptyList(), error = "cscode-core native library not linked")
        }
        val lines = tsv.lineSequence().filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return SearchPage(0, emptyList())
        val header = lines.first().split('\t')
        val total = if (header.size >= 4 && header[0] == "TOTAL") header[1].toIntOrNull() ?: 0 else 0
        val matches = lines.drop(1).mapNotNull { line ->
            val cols = line.split('\t', limit = 4)
            if (cols.size >= 4) {
                SearchMatch(
                    path = cols[0],
                    line = cols[1].toIntOrNull() ?: 1,
                    column = cols[2].toIntOrNull() ?: 1,
                    preview = cols[3],
                )
            } else null
        }
        return SearchPage(totalMatches = total, items = matches)
    }

    override fun validateManifest(manifestBytes: ByteArray): ExtensionSummary {
        if (!isNativeLinked) return ExtensionSummary(ok = false, errorMessage = "cscode-core native library not linked")
        return parseExtensionSummary(nativeValidateManifest(manifestBytes))
    }

    override fun validateCsextBytes(zipBytes: ByteArray): ExtensionSummary {
        if (!isNativeLinked) return ExtensionSummary(ok = false, errorMessage = "cscode-core native library not linked")
        return parseExtensionSummary(nativeValidateCsextBytes(zipBytes))
    }

    override fun validateCsextFile(path: String): ExtensionSummary {
        if (!isNativeLinked) return ExtensionSummary(ok = false, errorMessage = "cscode-core native library not linked")
        return parseExtensionSummary(nativeValidateCsextFile(path.toByteArray(Charsets.UTF_8)))
    }

    private fun parseExtensionSummary(raw: String): ExtensionSummary {
        if (raw.startsWith("OK\t")) {
            val parts = raw.split('\t', limit = 6)
            return ExtensionSummary(
                ok = true,
                id = parts.getOrElse(1) { "" },
                name = parts.getOrElse(2) { "" },
                version = parts.getOrElse(3) { "" },
                wasmEntry = parts.getOrElse(4) { "" },
                permissions = parts.getOrElse(5) { "" }.split(',').filter { it.isNotBlank() },
            )
        }
        return ExtensionSummary(ok = false, errorMessage = raw.removePrefix("ERR\t"))
    }

    private external fun nativeIsLinked(): Boolean
    private external fun nativeClassifyPath(pathUtf8: ByteArray): Int
    private external fun nativeValidateJson(jsonBytes: ByteArray): String
    private external fun nativeFormatJson(jsonBytes: ByteArray): ByteArray?
    private external fun nativeAtomicWrite(pathUtf8: ByteArray, content: ByteArray, durable: Boolean): Int
    private external fun nativeConvertEol(content: ByteArray, targetCrlf: Boolean): ByteArray?
    private external fun nativeBracketMatch(content: ByteArray, cursor: Long): LongArray
    private external fun nativeSearchPage(
        rootUtf8: ByteArray,
        queryUtf8: ByteArray,
        offset: Long,
        limit: Long,
        includeHidden: Boolean,
        respectGitignore: Boolean,
        caseSensitive: Boolean,
        isRegex: Boolean,
    ): String

    private external fun nativeValidateManifest(manifestBytes: ByteArray): String
    private external fun nativeValidateCsextBytes(zipBytes: ByteArray): String
    private external fun nativeValidateCsextFile(pathUtf8: ByteArray): String

    private companion object {
        val ARCHIVE_EXTS = listOf(".zip", ".tar", ".gz", ".tgz", ".bz2", ".xz", ".zst", ".7z", ".rar", ".apk", ".jar", ".mcpack", ".mcaddon", ".mcworld")
        val BINARY_EXTS = listOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".ico", ".wasm", ".so", ".a", ".o", ".pdf", ".ttf", ".otf", ".woff2", ".mp3", ".mp4", ".ogg", ".wav")
    }
}
