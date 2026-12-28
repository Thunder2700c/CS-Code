package dev.cscode.core

/**
 * Clean abstraction boundary between the Android UI shell and the Blood `cscode-core` engine.
 */
interface EditorCoreDriver {
    val isNativeLinked: Boolean

    fun classifyPath(path: String): FileClass
    fun validateJson(bytes: ByteArray): JsonDiagnostic
    fun formatJson(bytes: ByteArray): ByteArray?
    fun atomicWrite(path: String, content: ByteArray, durable: Boolean = false): Boolean
    fun convertEol(content: ByteArray, targetCrlf: Boolean): ByteArray
    fun bracketMatch(content: ByteArray, cursor: Int): BracketMatch?
    fun searchPage(
        rootPath: String,
        query: String,
        offset: Int = 0,
        limit: Int = 50,
        includeHidden: Boolean = false,
        respectGitignore: Boolean = true,
        caseSensitive: Boolean = true,
        isRegex: Boolean = false,
    ): SearchPage

    fun validateManifest(manifestBytes: ByteArray): ExtensionSummary
    fun validateCsextBytes(zipBytes: ByteArray): ExtensionSummary
    fun validateCsextFile(path: String): ExtensionSummary
}
