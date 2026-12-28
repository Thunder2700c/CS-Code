package dev.cscode.core

import androidx.compose.runtime.Immutable

enum class FileClass(val code: Int) {
    TEXT(0),
    BINARY(1),
    EXTENSION_PKG(2),
    ARCHIVE(3);

    companion object {
        fun fromCode(code: Int): FileClass = entries.firstOrNull { it.code == code } ?: TEXT
    }
}

enum class LineEnding(val label: String) {
    LF("LF"),
    CRLF("CRLF"),
    MIXED("MIXED"),
}

enum class ConsoleLevel(val label: String) {
    LOG("LOG"),
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERR"),
}

enum class ConflictPolicy {
    OVERWRITE,
    SKIP,
    KEEP_BOTH,
}

enum class ProjectTemplate(val label: String, val subtitle: String) {
    BLANK("Blank Folder", "Empty workspace directory"),
    WEB_STARTER("Web Starter", "index.html + style.css + app.js"),
    JSON_CONFIG("JSON Config", "config.json ready for Format / Lint"),
}

enum class LineSpacingPreset(val label: String, val multiplier: Float) {
    COMPACT("Compact", 1.0f),
    NORMAL("Normal", 1.2f),
    RELAXED("Relaxed", 1.45f),
}

enum class PanelHeightPreset(val shortLabel: String, val label: String, val heightDp: Int) {
    COMPACT("C", "Compact", 112),
    NORMAL("N", "Normal", 156),
    TALL("T", "Tall", 220),
}

@Immutable
data class RecentWorkspace(
    val uriString: String,
    val displayName: String,
    val isPinned: Boolean = false,
    val isPosix: Boolean = true,
)

@Immutable
data class RecentFile(
    val uriString: String,
    val displayName: String,
    val languageLabel: String = "TEXT",
)

@Immutable
data class DraftConflict(
    val tabUri: String,
    val title: String,
    val draftContent: String,
    val diskContent: String,
)

@Immutable
data class SandboxSelfTestResult(
    val ok: Boolean,
    val summary: String,
    val checks: List<String>,
)

@Immutable
data class ConsoleLogEntry(
    val id: Long,
    val level: ConsoleLevel,
    val message: String,
    val source: String,
    val timestamp: String,
)

@Immutable
data class JsonDiagnostic(
    val ok: Boolean,
    val line: Int = 0,
    val column: Int = 0,
    val message: String = "",
)

@Immutable
data class BracketMatch(
    val openPos: Int,
    val closePos: Int,
)

@Immutable
data class SearchMatch(
    val path: String,
    val line: Int,
    val column: Int,
    val preview: String,
    val uriString: String? = null,
)

@Immutable
data class SearchPage(
    val totalMatches: Int,
    val items: List<SearchMatch>,
    val error: String? = null,
    val backend: String = "Blood core",
)

@Immutable
data class ExtCommandSpec(
    val id: String,
    val title: String,
    val handler: String,
)

@Immutable
data class InstalledExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val wasmEntry: String,
    val wasmSizeBytes: Long,
    val permissions: List<String>,
    val fileAssociations: List<String>,
    val commands: List<ExtCommandSpec>,
    val enabled: Boolean,
    val permissionsApproved: Boolean,
    val installDirPath: String,
    val manifestRawJson: String,
    val lastApiVersion: Int? = null,
    val lastError: String? = null,
)

@Immutable
data class ExtensionCallResult(
    val ok: Boolean,
    val output: String = "",
    val pluginErrorCode: Int = 0,
    val errorCode: Int = 0,
    val errorLabel: String = "",
    val error: String = "",
)

@Immutable
data class ExtensionSummary(
    val ok: Boolean,
    val id: String = "",
    val name: String = "",
    val version: String = "",
    val wasmEntry: String = "",
    val permissions: List<String> = emptyList(),
    val errorMessage: String = "",
)

@Immutable
data class WorkspaceEntry(
    val id: String,
    val name: String,
    val uriString: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val isHidden: Boolean,
    val fileClass: FileClass,
    val depth: Int = 0,
    val childCount: Int = -1,
)

@Immutable
data class OpenTab(
    val uriString: String,
    val title: String,
    val languageLabel: String,
    val content: String,
    val isModified: Boolean = false,
    val lineEnding: LineEnding = LineEnding.LF,
    val cursorLine: Int = 0,
    val cursorColumn: Int = 0,
    val isReadOnlyBinary: Boolean = false,
    val isUntitled: Boolean = false,
    val externalRevision: Int = 0,
    val baseLastModified: Long = 0L,
    val baseSizeBytes: Long = -1L,
    val isLargeFileGuard: Boolean = false,
)

@Immutable
data class ClipboardState(
    val isCut: Boolean,
    val uris: List<String>,
    val names: List<String>,
    val isDirs: List<Boolean> = emptyList(),
)

@Immutable
data class PasteResult(
    val copiedCount: Int,
    val skippedCount: Int,
    val blockedReason: String? = null,
)

@Immutable
data class CommandItem(
    val id: String,
    val title: String,
    val category: String,
    val subtitle: String = "",
    val onExecute: () -> Unit,
)
