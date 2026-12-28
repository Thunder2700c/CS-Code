package dev.cscode.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.cscode.core.ClipboardState
import dev.cscode.core.ConflictPolicy
import dev.cscode.core.ConsoleLevel
import dev.cscode.core.ConsoleLogEntry
import dev.cscode.core.EditorCoreDriver
import dev.cscode.core.ExtCommandSpec
import dev.cscode.core.ExtensionSummary
import dev.cscode.core.FileClass
import dev.cscode.core.InstalledExtension
import dev.cscode.core.JsonDiagnostic
import dev.cscode.core.LineEnding
import dev.cscode.core.OpenTab
import dev.cscode.core.SearchMatch
import dev.cscode.core.SearchPage
import dev.cscode.core.WamrRuntimeBridge
import dev.cscode.core.WorkspaceEntry
import dev.cscode.data.ExtensionManager
import dev.cscode.data.PreferencesStore
import dev.cscode.data.UiPreferences
import dev.cscode.data.WorkspaceRepository
import dev.cscode.ui.theme.GlassIntensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class WorkbenchUiState(
    val entries: List<WorkspaceEntry> = emptyList(),
    val expandedDirs: Set<String> = emptySet(),
    val selectedIds: Set<String> = emptySet(),
    val clipboard: ClipboardState? = null,
    val pendingConflictNames: List<String> = emptyList(),
    val openTabs: List<OpenTab> = emptyList(),
    val activeTabUri: String? = null,
    val activeJsonDiag: JsonDiagnostic? = null,
    val pendingJump: Pair<Int, Int>? = null,
    val searchQuery: String = "",
    val searchRegex: Boolean = false,
    val searchCaseSensitive: Boolean = false,
    val searchPage: SearchPage? = null,
    val searchOffset: Int = 0,
    val isSearching: Boolean = false,
    val consoleLogs: List<ConsoleLogEntry> = emptyList(),
    val installedExtensions: List<InstalledExtension> = emptyList(),
    val pendingConsentExt: InstalledExtension? = null,
    val inspectedExtensions: List<ExtensionSummary> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

class WorkbenchViewModel(
    private val core: EditorCoreDriver,
    private val prefs: PreferencesStore,
    val repo: WorkspaceRepository,
    val extManager: ExtensionManager,
) : ViewModel() {

    val preferences: StateFlow<UiPreferences> = prefs.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UiPreferences(),
    )

    private val _uiState = MutableStateFlow(WorkbenchUiState())
    val uiState: StateFlow<WorkbenchUiState> = _uiState.asStateFlow()

    val isCoreLinked: Boolean
        get() = core.isNativeLinked

    val isWamrAvailable: Boolean
        get() = WamrRuntimeBridge.isAvailable

    val hasBundledDemoExt: Boolean
        get() = extManager.hasBundledDemoAsset()

    private var autoSaveJob: Job? = null
    private var jsonCheckJob: Job? = null
    private var searchJob: Job? = null
    private var consoleSeq = 0L
    private var sessionRestored = false
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    init {
        viewModelScope.launch {
            val installed = extManager.loadInstalled()
            _uiState.update { it.copy(installedExtensions = installed) }
        }
        viewModelScope.launch {
            prefs.preferences.collect { p ->
                if (!sessionRestored) {
                    sessionRestored = true
                    if (!p.activeTreeUri.isNullOrBlank()) {
                        refreshWorkspace(p.activeTreeUri, p.showHiddenFiles)
                    }
                    if (p.lastOpenTabUris.isNotEmpty()) {
                        p.lastOpenTabUris.forEach { uri -> openFile(uri, setActive = uri == p.lastActiveTabUri) }
                    }
                }
            }
        }
    }

    fun clearStatus() = _uiState.update { it.copy(statusMessage = null) }
    fun clearPendingJump() = _uiState.update { it.copy(pendingJump = null) }

    fun setTheme(id: String) = viewModelScope.launch { prefs.setTheme(id) }
    fun setFollowSystem(v: Boolean) = viewModelScope.launch { prefs.setFollowSystem(v) }
    fun setGlassIntensity(v: GlassIntensity) = viewModelScope.launch { prefs.setGlassIntensity(v) }
    fun setRespectBatterySaver(v: Boolean) = viewModelScope.launch { prefs.setRespectBatterySaver(v) }
    fun setAmbientScrim(v: Float) = viewModelScope.launch { prefs.setAmbientScrim(v) }
    fun setWallpaperUri(uri: String?) = viewModelScope.launch { prefs.setWallpaperUri(uri) }
    fun setFontSize(sp: Int) = viewModelScope.launch { prefs.setFontSize(sp) }
    fun setFontFamily(family: String) = viewModelScope.launch { prefs.setFontFamily(family) }
    fun setTabSize(size: Int) = viewModelScope.launch { prefs.setTabSize(size) }
    fun setInsertSpaces(v: Boolean) = viewModelScope.launch { prefs.setInsertSpaces(v) }
    fun setWordWrap(v: Boolean) = viewModelScope.launch { prefs.setWordWrap(v) }
    fun setShowLineNumbers(v: Boolean) = viewModelScope.launch { prefs.setShowLineNumbers(v) }
    fun setAutoSave(v: Boolean) = viewModelScope.launch { prefs.setAutoSave(v) }
    fun setDefaultLineEnding(eol: LineEnding) = viewModelScope.launch { prefs.setDefaultLineEnding(eol) }
    fun setFormatOnSave(v: Boolean) = viewModelScope.launch { prefs.setFormatOnSave(v) }
    fun setBracketHighlight(v: Boolean) = viewModelScope.launch { prefs.setBracketHighlight(v) }
    fun setShowAccessoryBar(v: Boolean) = viewModelScope.launch { prefs.setShowAccessoryBar(v) }
    fun setRespectGitignore(v: Boolean) = viewModelScope.launch { prefs.setRespectGitignore(v) }
    fun setConfirmDelete(v: Boolean) = viewModelScope.launch { prefs.setConfirmDelete(v) }
    fun setWasmEnabled(v: Boolean) = viewModelScope.launch {
        prefs.setWasmEnabled(v)
        if (!v) {
            WamrRuntimeBridge.evictAll()
            toast("WASM extensions disabled (cached instances evicted)")
        }
    }
    fun setWasmLimits(memMb: Int, fuelM: Int) = viewModelScope.launch { prefs.setWasmLimits(memMb, fuelM) }
    fun setOnboardingCompleted(v: Boolean) = viewModelScope.launch { prefs.setOnboardingCompleted(v) }

    fun toggleShowHidden() = viewModelScope.launch {
        val next = !preferences.value.showHiddenFiles
        prefs.setShowHiddenFiles(next)
        preferences.value.activeTreeUri?.let { refreshWorkspace(it, next) }
    }

    fun onTreePicked(context: Context, uri: Uri) = viewModelScope.launch {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
        val uriStr = uri.toString()
        prefs.addPersistedTree(uriStr)
        refreshWorkspace(uriStr, preferences.value.showHiddenFiles)
        toast("Workspace opened")
    }

    fun switchActiveTree(uriStr: String) = viewModelScope.launch {
        prefs.setActiveTree(uriStr)
        refreshWorkspace(uriStr, preferences.value.showHiddenFiles)
    }

    fun revokeTree(context: Context, uriStr: String) = viewModelScope.launch {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(Uri.parse(uriStr), flags)
        }
        prefs.removePersistedTree(uriStr)
        val next = preferences.value.activeTreeUri
        if (next == null) {
            _uiState.update { it.copy(entries = emptyList(), expandedDirs = emptySet(), selectedIds = emptySet()) }
        } else {
            refreshWorkspace(next, preferences.value.showHiddenFiles)
        }
        toast("Folder permission revoked")
    }

    fun refreshWorkspace(
        rootUri: String? = preferences.value.activeTreeUri,
        includeHidden: Boolean = preferences.value.showHiddenFiles,
    ) = viewModelScope.launch {
        if (rootUri.isNullOrBlank()) return@launch
        _uiState.update { it.copy(isBusy = true) }
        val flattened = buildTree(rootUri, includeHidden, _uiState.value.expandedDirs, depth = 0)
        _uiState.update { it.copy(entries = flattened, isBusy = false) }
    }

    private suspend fun buildTree(
        parentUri: String,
        includeHidden: Boolean,
        expanded: Set<String>,
        depth: Int,
    ): List<WorkspaceEntry> {
        if (depth > 8) return emptyList()
        val children = repo.listChildren(parentUri, includeHidden, depth)
        val out = mutableListOf<WorkspaceEntry>()
        for (entry in children) {
            out += entry
            if (entry.isDirectory && entry.uriString in expanded) {
                out += buildTree(entry.uriString, includeHidden, expanded, depth + 1)
            }
        }
        return out
    }

    fun toggleExpandDir(entry: WorkspaceEntry) {
        if (!entry.isDirectory) return
        val next = _uiState.value.expandedDirs.toMutableSet()
        if (!next.add(entry.uriString)) next.remove(entry.uriString)
        _uiState.update { it.copy(expandedDirs = next) }
        refreshWorkspace()
    }

    fun collapseAllDirs() {
        _uiState.update { it.copy(expandedDirs = emptySet()) }
        refreshWorkspace()
        toast("Collapsed all folders")
    }

    fun toggleSelect(uriString: String) {
        _uiState.update { s ->
            val set = s.selectedIds.toMutableSet()
            if (!set.add(uriString)) set.remove(uriString)
            s.copy(selectedIds = set)
        }
    }

    fun clearSelection() = _uiState.update { it.copy(selectedIds = emptySet()) }

    fun setClipboard(isCut: Boolean) {
        val s = _uiState.value
        val picked = s.entries.filter { it.uriString in s.selectedIds }
        if (picked.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(
                    isCut = isCut,
                    uris = picked.map { e -> e.uriString },
                    names = picked.map { e -> e.name },
                    isDirs = picked.map { e -> e.isDirectory },
                ),
                statusMessage = "${if (isCut) "Cut" else "Copied"} ${picked.size} item(s)",
            )
        }
    }

    private fun resolvePasteTarget(): String? {
        val s = _uiState.value
        val selectedDir = s.selectedIds.singleOrNull()?.let { id ->
            s.entries.firstOrNull { it.uriString == id && it.isDirectory }?.uriString
        }
        return selectedDir ?: preferences.value.activeTreeUri
    }

    fun requestPasteClipboard() = viewModelScope.launch {
        val clip = _uiState.value.clipboard ?: return@launch
        val targetDir = resolvePasteTarget() ?: return@launch
        for (i in clip.uris.indices) {
            if (repo.isSelfOrDescendant(clip.uris[i], targetDir)) {
                toast("Blocked: cannot paste '${clip.names.getOrElse(i) { "folder" }}' into itself or a subfolder")
                return@launch
            }
        }
        val conflicts = repo.findConflicts(targetDir, clip.names)
        if (conflicts.isNotEmpty()) {
            _uiState.update { it.copy(pendingConflictNames = conflicts) }
        } else {
            executePaste(targetDir, clip, ConflictPolicy.OVERWRITE)
        }
    }

    fun resolvePasteConflict(policy: ConflictPolicy?) {
        _uiState.update { it.copy(pendingConflictNames = emptyList()) }
        if (policy == null) return
        val clip = _uiState.value.clipboard ?: return
        val targetDir = resolvePasteTarget() ?: return
        viewModelScope.launch { executePaste(targetDir, clip, policy) }
    }

    private suspend fun executePaste(targetDir: String, clip: ClipboardState, policy: ConflictPolicy) {
        val res = repo.pasteEntries(targetDir, clip.uris, clip.names, move = clip.isCut, conflictPolicy = policy)
        val msg = res.blockedReason
            ?: "Pasted ${res.copiedCount} item(s)" + if (res.skippedCount > 0) " (${res.skippedCount} skipped)" else ""
        _uiState.update {
            it.copy(
                clipboard = if (clip.isCut && res.blockedReason == null) null else clip,
                selectedIds = emptySet(),
                statusMessage = msg,
            )
        }
        refreshWorkspace()
    }

    fun createItem(name: String, isDir: Boolean) = viewModelScope.launch {
        val root = preferences.value.activeTreeUri ?: return@launch
        val created = repo.createEntry(root, name, isDir)
        if (created != null) {
            refreshWorkspace(root)
            toast("Created ${created.name}")
            if (!isDir) openFile(created.uriString)
        } else {
            toast("Could not create '$name'")
        }
    }

    fun renameSelected(newName: String) = viewModelScope.launch {
        val uri = _uiState.value.selectedIds.firstOrNull() ?: return@launch
        val ok = repo.renameEntry(uri, newName)
        if (ok) {
            _uiState.update { it.copy(selectedIds = emptySet()) }
            refreshWorkspace()
            toast("Renamed to $newName")
        } else {
            toast("Rename failed")
        }
    }

    fun deleteSelected() = viewModelScope.launch {
        val targets = _uiState.value.selectedIds.toList()
        var deleted = 0
        for (u in targets) {
            if (repo.deleteEntry(u)) deleted++
        }
        _uiState.update { s ->
            s.copy(
                selectedIds = emptySet(),
                openTabs = s.openTabs.filterNot { it.uriString in targets },
                activeTabUri = if (s.activeTabUri in targets) null else s.activeTabUri,
                statusMessage = "Deleted $deleted item(s)",
            )
        }
        persistSession()
        refreshWorkspace()
    }

    fun openFile(uriString: String, setActive: Boolean = true, jumpTo: Pair<Int, Int>? = null) = viewModelScope.launch {
        val existing = _uiState.value.openTabs.firstOrNull { it.uriString == uriString }
        if (existing != null) {
            if (setActive) {
                _uiState.update { it.copy(activeTabUri = uriString, pendingJump = jumpTo) }
                scheduleJsonCheck(existing)
                persistSession()
            }
            return@launch
        }
        val name = repo.resolveDisplayName(uriString)
        val fileClass = core.classifyPath(name)
        if (fileClass == FileClass.EXTENSION_PKG) {
            inspectExtensionUri(uriString)
            return@launch
        }
        val bytes = repo.readBytes(uriString)
        val binary = fileClass == FileClass.BINARY || fileClass == FileClass.ARCHIVE || repo.isLikelyBinary(bytes)
        val tab = OpenTab(
            uriString = uriString,
            title = name,
            languageLabel = repo.languageLabelFor(name),
            content = if (binary) "" else bytes.toString(Charsets.UTF_8),
            isModified = false,
            lineEnding = if (binary) LineEnding.LF else repo.detectLineEnding(bytes),
            isReadOnlyBinary = binary,
        )
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs + tab,
                activeTabUri = if (setActive || s.activeTabUri == null) uriString else s.activeTabUri,
                pendingJump = if (setActive) jumpTo else s.pendingJump,
            )
        }
        if (setActive) scheduleJsonCheck(tab)
        persistSession()
    }

    fun openSearchMatch(match: SearchMatch) {
        if (!match.uriString.isNullOrBlank()) {
            openFile(match.uriString, setActive = true, jumpTo = Pair(match.line, match.column))
            return
        }
        val rootUri = preferences.value.activeTreeUri ?: return
        val parsed = Uri.parse(rootUri)
        if (parsed.scheme == "file") {
            val target = File(parsed.path ?: return, match.path)
            openFile(Uri.fromFile(target).toString(), setActive = true, jumpTo = Pair(match.line, match.column))
        } else {
            val entry = _uiState.value.entries.firstOrNull { it.name == match.path.substringAfterLast('/') }
            if (entry != null) {
                openFile(entry.uriString, setActive = true, jumpTo = Pair(match.line, match.column))
            }
        }
    }

    fun selectTab(uriString: String) {
        _uiState.update { it.copy(activeTabUri = uriString) }
        _uiState.value.openTabs.firstOrNull { it.uriString == uriString }?.let { scheduleJsonCheck(it) }
        persistSession()
    }

    fun closeTab(uriString: String) {
        _uiState.update { s ->
            val next = s.openTabs.filterNot { it.uriString == uriString }
            val nextActive = if (s.activeTabUri == uriString) next.lastOrNull()?.uriString else s.activeTabUri
            s.copy(openTabs = next, activeTabUri = nextActive, activeJsonDiag = if (nextActive == null) null else s.activeJsonDiag)
        }
        persistSession()
    }

    fun closeOtherTabs(keepUri: String) {
        _uiState.update { s ->
            s.copy(openTabs = s.openTabs.filter { it.uriString == keepUri }, activeTabUri = keepUri)
        }
        persistSession()
    }

    fun closeSavedTabs() {
        _uiState.update { s ->
            val next = s.openTabs.filter { it.isModified }
            val nextActive = if (next.any { it.uriString == s.activeTabUri }) s.activeTabUri else next.lastOrNull()?.uriString
            s.copy(openTabs = next, activeTabUri = nextActive)
        }
        persistSession()
    }

    fun onActiveContentChanged(newText: String) {
        val activeUri = _uiState.value.activeTabUri ?: return
        var updatedTab: OpenTab? = null
        _uiState.update { s ->
            val next = s.openTabs.map { t ->
                if (t.uriString == activeUri && t.content != newText) {
                    t.copy(content = newText, isModified = true).also { updatedTab = it }
                } else t
            }
            s.copy(openTabs = next)
        }
        updatedTab?.let { tab ->
            scheduleJsonCheck(tab)
            if (preferences.value.autoSave) {
                autoSaveJob?.cancel()
                autoSaveJob = viewModelScope.launch {
                    delay(1_200L)
                    saveActiveTab(durable = false)
                }
            }
        }
    }

    fun onCursorChanged(line: Int, col: Int) {
        val activeUri = _uiState.value.activeTabUri ?: return
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { t ->
                    if (t.uriString == activeUri) t.copy(cursorLine = line, cursorColumn = col) else t
                },
            )
        }
    }

    fun formatActiveJson() = viewModelScope.launch {
        val activeUri = _uiState.value.activeTabUri ?: return@launch
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == activeUri } ?: return@launch
        if (tab.languageLabel != "JSON") {
            toast("Format built-in supports JSON (more formatters in M4 .csext)")
            return@launch
        }
        val formatted = withContext(Dispatchers.Default) {
            core.formatJson(tab.content.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)
        }
        if (formatted != null) {
            _uiState.update { s ->
                s.copy(
                    openTabs = s.openTabs.map { t ->
                        if (t.uriString == activeUri) t.copy(content = formatted, isModified = true) else t
                    },
                    activeJsonDiag = JsonDiagnostic(ok = true),
                    statusMessage = "Formatted JSON (cscode-core)",
                )
            }
        } else {
            toast("Cannot format invalid JSON (fix syntax error first)")
        }
    }

    fun saveActiveTab(durable: Boolean = true) = viewModelScope.launch {
        val activeUri = _uiState.value.activeTabUri ?: return@launch
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == activeUri } ?: return@launch
        if (tab.isReadOnlyBinary) return@launch
        var textToWrite = tab.content
        if (preferences.value.formatOnSave) {
            val p = preferences.value
            val extFmt = if (p.wasmExecutionEnabled) {
                extManager.findFormatterForFile(_uiState.value.installedExtensions, tab.title)
            } else null
            if (extFmt != null && extFmt.second.handler.isNotBlank()) {
                val res = extManager.executeDocHandler(
                    ext = extFmt.first,
                    handlerName = extFmt.second.handler,
                    inputUtf8 = textToWrite.toByteArray(Charsets.UTF_8),
                    wasmEnabled = p.wasmExecutionEnabled,
                    memoryCapMb = p.wasmMemoryCapMb,
                    fuelMillions = p.wasmFuelMillions,
                )
                if (res.ok && res.output.isNotEmpty()) {
                    textToWrite = res.output
                } else if (tab.languageLabel == "JSON") {
                    val formatted = withContext(Dispatchers.Default) {
                        core.formatJson(textToWrite.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)
                    }
                    if (formatted != null) textToWrite = formatted
                }
            } else if (tab.languageLabel == "JSON") {
                val formatted = withContext(Dispatchers.Default) {
                    core.formatJson(textToWrite.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)
                }
                if (formatted != null) textToWrite = formatted
            }
        }
        var bytes = textToWrite.toByteArray(Charsets.UTF_8)
        if (core.isNativeLinked) {
            bytes = core.convertEol(bytes, targetCrlf = tab.lineEnding == LineEnding.CRLF)
        }
        val ok = repo.writeBytes(activeUri, bytes, durable = durable)
        if (ok) {
            _uiState.update { s ->
                s.copy(
                    openTabs = s.openTabs.map { t ->
                        if (t.uriString == activeUri) t.copy(content = textToWrite, isModified = false) else t
                    },
                    statusMessage = "Saved ${tab.title}",
                )
            }
        } else {
            toast("Save failed for ${tab.title}")
        }
    }

    fun saveAllTabs() = viewModelScope.launch {
        val dirty = _uiState.value.openTabs.filter { it.isModified && !it.isReadOnlyBinary }
        var saved = 0
        for (tab in dirty) {
            var bytes = tab.content.toByteArray(Charsets.UTF_8)
            if (core.isNativeLinked) {
                bytes = core.convertEol(bytes, targetCrlf = tab.lineEnding == LineEnding.CRLF)
            }
            if (repo.writeBytes(tab.uriString, bytes, durable = true)) saved++
        }
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { if (it.isModified && !it.isReadOnlyBinary) it.copy(isModified = false) else it },
                statusMessage = "Saved $saved file(s)",
            )
        }
    }

    fun toggleActiveLineEnding() {
        val activeUri = _uiState.value.activeTabUri ?: return
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { t ->
                    if (t.uriString == activeUri) {
                        val nextEol = if (t.lineEnding == LineEnding.CRLF) LineEnding.LF else LineEnding.CRLF
                        t.copy(lineEnding = nextEol, isModified = true)
                    } else t
                },
            )
        }
    }

    fun updateSearchQuery(query: String) = _uiState.update { it.copy(searchQuery = query) }
    fun toggleSearchRegex() = _uiState.update { it.copy(searchRegex = !it.searchRegex) }
    fun toggleSearchCase() = _uiState.update { it.copy(searchCaseSensitive = !it.searchCaseSensitive) }

    fun cancelWorkspaceSearch() {
        searchJob?.cancel()
        _uiState.update { it.copy(isSearching = false, statusMessage = "Search cancelled") }
    }

    fun runWorkspaceSearch(offset: Int = 0) {
        val query = _uiState.value.searchQuery
        val rootUri = preferences.value.activeTreeUri
        if (rootUri.isNullOrBlank()) {
            _uiState.update { it.copy(searchPage = SearchPage(0, emptyList(), "Open a workspace folder first")) }
            return
        }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchPage = null, searchOffset = 0) }
            return
        }
        val parsed = Uri.parse(rootUri)
        searchJob?.cancel()
        _uiState.update { it.copy(isSearching = true, searchOffset = offset) }
        val p = preferences.value
        val s = _uiState.value
        searchJob = viewModelScope.launch {
            val page = if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    core.searchPage(
                        rootPath = parsed.path!!,
                        query = query,
                        offset = offset,
                        limit = 50,
                        includeHidden = p.showHiddenFiles,
                        respectGitignore = p.respectGitignore,
                        caseSensitive = s.searchCaseSensitive,
                        isRegex = s.searchRegex,
                    ).copy(backend = "Blood core")
                }
            } else {
                repo.searchSafWorkspace(
                    rootUriString = rootUri,
                    query = query,
                    offset = offset,
                    limit = 50,
                    includeHidden = p.showHiddenFiles,
                    caseSensitive = s.searchCaseSensitive,
                    isRegex = s.searchRegex,
                )
            }
            _uiState.update { it.copy(searchPage = page, isSearching = false) }
        }
    }

    fun addConsoleLog(level: ConsoleLevel, message: String, source: String) {
        val entry = ConsoleLogEntry(
            id = ++consoleSeq,
            level = level,
            message = message,
            source = source,
            timestamp = timeFmt.format(Date()),
        )
        _uiState.update { s -> s.copy(consoleLogs = (s.consoleLogs + entry).takeLast(200)) }
    }

    fun clearConsoleLogs() = _uiState.update { it.copy(consoleLogs = emptyList()) }

    fun inspectExtensionUri(uriString: String) = viewModelScope.launch {
        val bytes = repo.readBytes(uriString, maxBytes = 16 * 1024 * 1024)
        val (installed, msg) = extManager.installFromBytes(bytes)
        if (installed != null) {
            val list = extManager.loadInstalled()
            val summary = ExtensionSummary(
                ok = true,
                id = installed.id,
                name = installed.name,
                version = installed.version,
                wasmEntry = installed.wasmEntry,
                permissions = installed.permissions,
            )
            _uiState.update { s ->
                s.copy(
                    installedExtensions = list,
                    pendingConsentExt = installed,
                    inspectedExtensions = (listOf(summary) + s.inspectedExtensions).take(20),
                    statusMessage = msg,
                )
            }
        } else {
            val rej = ExtensionSummary(ok = false, errorMessage = msg)
            _uiState.update { s ->
                s.copy(
                    inspectedExtensions = (listOf(rej) + s.inspectedExtensions).take(20),
                    statusMessage = msg,
                )
            }
        }
    }

    fun installBundledDemoExtension() = viewModelScope.launch {
        val (installed, msg) = extManager.installBundledDemo()
        if (installed != null) {
            val list = extManager.loadInstalled()
            _uiState.update { s ->
                s.copy(
                    installedExtensions = list,
                    pendingConsentExt = installed,
                    statusMessage = msg,
                )
            }
        } else {
            toast(msg)
        }
    }

    fun requestToggleExtension(ext: InstalledExtension, enable: Boolean) {
        if (enable && !ext.permissionsApproved) {
            _uiState.update { it.copy(pendingConsentExt = ext) }
            return
        }
        viewModelScope.launch {
            val list = extManager.setEnabled(ext.id, enabled = enable)
            _uiState.update { it.copy(installedExtensions = list, statusMessage = "${ext.name} ${if (enable) "enabled" else "disabled"}") }
        }
    }

    fun approveAndEnableExtension(ext: InstalledExtension) = viewModelScope.launch {
        val list = extManager.setEnabled(ext.id, enabled = true, approved = true)
        _uiState.update {
            it.copy(
                installedExtensions = list,
                pendingConsentExt = null,
                statusMessage = "${ext.name} enabled (permissions approved)",
            )
        }
    }

    fun dismissConsentDialog() = _uiState.update { it.copy(pendingConsentExt = null) }

    fun reloadExtension(extId: String) = viewModelScope.launch {
        val (list, msg) = extManager.reloadExtension(extId)
        _uiState.update { it.copy(installedExtensions = list, statusMessage = msg) }
    }

    fun uninstallExtension(extId: String) = viewModelScope.launch {
        val list = extManager.uninstall(extId)
        _uiState.update { it.copy(installedExtensions = list, pendingConsentExt = null, statusMessage = "Extension uninstalled") }
    }

    fun probeExtensionApi(ext: InstalledExtension) = viewModelScope.launch {
        val p = preferences.value
        val res = extManager.probeApiVersion(ext, p.wasmExecutionEnabled, p.wasmMemoryCapMb, p.wasmFuelMillions)
        val updated = _uiState.value.installedExtensions.map { item ->
            if (item.id == ext.id) {
                if (res.ok) item.copy(lastApiVersion = res.output.toIntOrNull(), lastError = null)
                else item.copy(lastError = res.error)
            } else item
        }
        _uiState.update {
            it.copy(
                installedExtensions = updated,
                statusMessage = if (res.ok) "${ext.name} ext_api_version() = ${res.output}" else "Probe failed: ${res.error}",
            )
        }
    }

    fun runExtensionCommand(ext: InstalledExtension, cmd: ExtCommandSpec) = viewModelScope.launch {
        if (cmd.handler.isBlank()) {
            toast("Command '${cmd.title}' has no WASM handler")
            return@launch
        }
        val activeUri = _uiState.value.activeTabUri
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == activeUri }
        if (tab == null) {
            toast("Open a document first to run ${cmd.title}")
            return@launch
        }
        val p = preferences.value
        val res = extManager.executeDocHandler(
            ext = ext,
            handlerName = cmd.handler,
            inputUtf8 = tab.content.toByteArray(Charsets.UTF_8),
            wasmEnabled = p.wasmExecutionEnabled,
            memoryCapMb = p.wasmMemoryCapMb,
            fuelMillions = p.wasmFuelMillions,
        )
        if (!res.ok) {
            toast("${ext.name}: ${res.error}")
            return@launch
        }
        if (cmd.handler.contains("lint", ignoreCase = true) || cmd.id.contains("lint", ignoreCase = true)) {
            val raw = res.output
            val diag = if (raw == "OK") {
                JsonDiagnostic(ok = true)
            } else if (raw.startsWith("ERR\t")) {
                val parts = raw.split('\t', limit = 4)
                JsonDiagnostic(
                    ok = false,
                    line = parts.getOrNull(1)?.toIntOrNull() ?: 1,
                    column = parts.getOrNull(2)?.toIntOrNull() ?: 1,
                    message = parts.getOrElse(3) { raw },
                )
            } else {
                JsonDiagnostic(ok = false, line = 1, column = 1, message = raw)
            }
            _uiState.update {
                it.copy(
                    activeJsonDiag = diag,
                    statusMessage = if (diag.ok) "${ext.name} lint: OK" else "Lint ${diag.line}:${diag.column} — ${diag.message}",
                )
            }
        } else {
            _uiState.update { s ->
                s.copy(
                    openTabs = s.openTabs.map { t ->
                        if (t.uriString == tab.uriString) t.copy(content = res.output, isModified = true) else t
                    },
                    statusMessage = "Ran ${cmd.title} (WAMR)",
                )
            }
            _uiState.value.openTabs.firstOrNull { it.uriString == tab.uriString }?.let { scheduleJsonCheck(it) }
        }
    }

    private fun scheduleJsonCheck(tab: OpenTab) {
        jsonCheckJob?.cancel()
        if (tab.languageLabel != "JSON") {
            _uiState.update { it.copy(activeJsonDiag = null) }
            return
        }
        jsonCheckJob = viewModelScope.launch {
            delay(250L)
            val diag = withContext(Dispatchers.Default) {
                core.validateJson(tab.content.toByteArray(Charsets.UTF_8))
            }
            _uiState.update { it.copy(activeJsonDiag = diag) }
        }
    }

    private fun persistSession() = viewModelScope.launch {
        val s = _uiState.value
        prefs.saveSession(s.openTabs.map { it.uriString }, s.activeTabUri)
    }

    private fun toast(msg: String) = _uiState.update { it.copy(statusMessage = msg) }

    class Factory(
        private val core: EditorCoreDriver,
        private val prefs: PreferencesStore,
        private val repo: WorkspaceRepository,
        private val extManager: ExtensionManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            WorkbenchViewModel(core, prefs, repo, extManager) as T
    }
}
