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
import dev.cscode.core.DraftConflict
import dev.cscode.core.EditorCoreDriver
import dev.cscode.core.ExtCommandSpec
import dev.cscode.core.ExtensionSummary
import dev.cscode.core.FileClass
import dev.cscode.core.InstalledExtension
import dev.cscode.core.JsonDiagnostic
import dev.cscode.core.LineEnding
import dev.cscode.core.LineSpacingPreset
import dev.cscode.core.OpenTab
import dev.cscode.core.PanelHeightPreset
import dev.cscode.core.ProjectTemplate
import dev.cscode.core.RecentFile
import dev.cscode.core.RecentWorkspace
import dev.cscode.core.SandboxSelfTestResult
import dev.cscode.core.SearchMatch
import dev.cscode.core.SearchPage
import dev.cscode.core.WamrRuntimeBridge
import dev.cscode.core.WorkspaceEntry
import dev.cscode.data.DraftStore
import dev.cscode.data.ExtensionManager
import dev.cscode.data.PreferencesStore
import dev.cscode.data.StandardStorageProvider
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
    val explorerCurrentUri: String? = null,
    val breadcrumbs: List<Pair<String, String>> = emptyList(),
    val indexHtmlUri: String? = null,
    val workspaceQuickFiles: List<WorkspaceEntry> = emptyList(),
    val myProjects: List<WorkspaceEntry> = emptyList(),
    val hasAllFilesAccess: Boolean = false,
    val isAppPrivateRoot: Boolean = true,
    val defaultProjectsRootPath: String = "",
    val multiSelectMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val clipboard: ClipboardState? = null,
    val pendingConflictNames: List<String> = emptyList(),
    val openTabs: List<OpenTab> = emptyList(),
    val activeTabUri: String? = null,
    val activeJsonDiag: JsonDiagnostic? = null,
    val pendingJump: Pair<Int, Int>? = null,
    val pendingDraftConflict: DraftConflict? = null,
    val selfTestResult: SandboxSelfTestResult? = null,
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
    private val appContext: Context,
    private val core: EditorCoreDriver,
    private val prefs: PreferencesStore,
    val repo: WorkspaceRepository,
    val extManager: ExtensionManager,
    private val draftStore: DraftStore,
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

    private var activeTextProvider: (() -> String?)? = null
    private var autoSaveJob: Job? = null
    private var draftFlushJob: Job? = null
    private var jsonCheckJob: Job? = null
    private var searchJob: Job? = null
    private var consoleSeq = 0L
    private var untitledSeq = 1
    private var sessionRestored = false
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    init {
        refreshStorageStatus()
        viewModelScope.launch {
            val installed = extManager.loadInstalled()
            _uiState.update { it.copy(installedExtensions = installed) }
        }
        viewModelScope.launch {
            prefs.preferences.collect { p ->
                if (!sessionRestored) {
                    sessionRestored = true
                    pruneMissingRecentFiles(p.recentFiles)
                    val initialRoot = if (!p.activeTreeUri.isNullOrBlank()) {
                        p.activeTreeUri
                    } else {
                        val defDir = StandardStorageProvider.defaultProjectsRoot(appContext)
                        val defUri = Uri.fromFile(defDir).toString()
                        prefs.setActiveTree(defUri)
                        defUri
                    }
                    openWorkspaceFolder(initialRoot, recordRecent = !p.activeTreeUri.isNullOrBlank())

                    val savedDrafts = draftStore.loadAllDrafts()
                    val draftByUri = savedDrafts.associateBy { it.uriString }

                    // Restore backed workspace tabs first (applying draft if disk unchanged, else conflict prompt)
                    val backedUris = (p.lastOpenTabUris.filterNot { it.startsWith("untitled://") } +
                        savedDrafts.filterNot { it.isUntitled }.map { it.uriString }).distinct()
                    for (uri in backedUris) {
                        val draft = draftByUri[uri]
                        if (draft == null) {
                            openFile(uri, setActive = uri == p.lastActiveTabUri)
                        } else {
                            restoreBackedTabWithDraft(uri, draft, setActive = uri == p.lastActiveTabUri)
                        }
                    }

                    // Restore Untitled scratch tabs directly from DraftStore
                    var maxUntitled = 0
                    for (draft in savedDrafts.filter { it.isUntitled }) {
                        val num = draft.title.removePrefix("Untitled-").toIntOrNull() ?: 0
                        if (num > maxUntitled) maxUntitled = num
                        val tab = OpenTab(
                            uriString = draft.uriString,
                            title = draft.title,
                            languageLabel = draft.languageLabel,
                            content = draft.content,
                            isModified = true,
                            lineEnding = draft.lineEnding,
                            isUntitled = true,
                            externalRevision = 1,
                            isLargeFileGuard = draft.content.length >= LARGE_GUARD_CHARS,
                        )
                        _uiState.update { s ->
                            s.copy(
                                openTabs = s.openTabs.filterNot { it.uriString == draft.uriString } + tab,
                                activeTabUri = s.activeTabUri ?: tab.uriString,
                            )
                        }
                    }
                    if (maxUntitled >= untitledSeq) untitledSeq = maxUntitled + 1
                }
            }
        }
    }

    fun bindActiveTextProvider(provider: (() -> String?)?) {
        activeTextProvider = provider
    }

    /** Pulls the live text buffer from CodeEditor lazily (only on Save/Draft/Format/Tab switch). */
    fun syncActiveTabFromEditor(): String? {
        val activeUri = _uiState.value.activeTabUri ?: return null
        val snap = activeTextProvider?.invoke() ?: return _uiState.value.openTabs.firstOrNull { it.uriString == activeUri }?.content
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { t ->
                    if (t.uriString == activeUri && t.content != snap) t.copy(content = snap) else t
                },
            )
        }
        return snap
    }

    private suspend fun restoreBackedTabWithDraft(
        uriString: String,
        draft: dev.cscode.data.SavedDraft,
        setActive: Boolean,
    ) {
        val exists = withContext(Dispatchers.IO) { repo.uriExistsReadable(uriString) }
        if (!exists) {
            // Disk file gone — keep draft text accessible as modified tab so user doesn't lose work
            val tab = OpenTab(
                uriString = draft.uriString,
                title = draft.title,
                languageLabel = draft.languageLabel,
                content = draft.content,
                isModified = true,
                lineEnding = draft.lineEnding,
                isUntitled = false,
                externalRevision = 1,
                isLargeFileGuard = draft.content.length >= LARGE_GUARD_CHARS,
            )
            _uiState.update { s ->
                s.copy(
                    openTabs = s.openTabs.filterNot { it.uriString == uriString } + tab,
                    activeTabUri = if (setActive || s.activeTabUri == null) uriString else s.activeTabUri,
                )
            }
            return
        }

        val (diskMtime, diskSize) = withContext(Dispatchers.IO) { repo.statFile(uriString) }
        val diskBytes = repo.readBytes(uriString)
        val diskText = diskBytes.toString(Charsets.UTF_8)
        val changedExternally = draft.baseSizeBytes >= 0 &&
            diskSize >= 0 &&
            (diskSize != draft.baseSizeBytes || (draft.baseLastModified > 0 && diskMtime > 0 && diskMtime != draft.baseLastModified)) &&
            diskText != draft.content

        val name = repo.resolveDisplayName(uriString)
        val useText = if (changedExternally) diskText else draft.content
        val tab = OpenTab(
            uriString = uriString,
            title = name,
            languageLabel = draft.languageLabel.ifBlank { repo.languageLabelFor(name) },
            content = useText,
            isModified = !changedExternally && draft.content != diskText,
            lineEnding = draft.lineEnding,
            isUntitled = false,
            externalRevision = 1,
            baseLastModified = diskMtime,
            baseSizeBytes = diskSize,
            isLargeFileGuard = useText.length >= LARGE_GUARD_CHARS,
        )
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.filterNot { it.uriString == uriString } + tab,
                activeTabUri = if (setActive || s.activeTabUri == null) uriString else s.activeTabUri,
                pendingDraftConflict = if (changedExternally) {
                    DraftConflict(
                        tabUri = uriString,
                        title = name,
                        draftContent = draft.content,
                        diskContent = diskText,
                    )
                } else s.pendingDraftConflict,
            )
        }
        if (draft.content == diskText) {
            draftStore.deleteDraft(uriString)
        }
    }

    fun resolveDraftConflict(recoverDraft: Boolean) = viewModelScope.launch {
        val conflict = _uiState.value.pendingDraftConflict ?: return@launch
        if (recoverDraft) {
            _uiState.update { s ->
                s.copy(
                    pendingDraftConflict = null,
                    openTabs = s.openTabs.map { t ->
                        if (t.uriString == conflict.tabUri) {
                            t.copy(
                                content = conflict.draftContent,
                                isModified = true,
                                externalRevision = t.externalRevision + 1,
                                isLargeFileGuard = conflict.draftContent.length >= LARGE_GUARD_CHARS,
                            )
                        } else t
                    },
                    statusMessage = "Recovered draft for ${conflict.title}",
                )
            }
        } else {
            draftStore.deleteDraft(conflict.tabUri)
            _uiState.update { s ->
                s.copy(
                    pendingDraftConflict = null,
                    statusMessage = "Kept disk version of ${conflict.title}",
                )
            }
        }
    }

    private suspend fun pruneMissingRecentFiles(files: List<RecentFile>) {
        if (files.isEmpty()) return
        val kept = withContext(Dispatchers.IO) {
            files.filter { repo.uriExistsReadable(it.uriString) }
        }
        if (kept.size != files.size) {
            prefs.setRecentFiles(kept)
        }
    }

    fun refreshStorageStatus() {
        val granted = StandardStorageProvider.hasAllFilesAccess()
        val rootFile = StandardStorageProvider.defaultProjectsRoot(appContext)
        val projects = StandardStorageProvider.listProjects(appContext).map { f ->
            WorkspaceEntry(
                id = f.toURI().toString(),
                name = f.name,
                uriString = Uri.fromFile(f).toString(),
                isDirectory = true,
                sizeBytes = 0L,
                isHidden = false,
                fileClass = FileClass.TEXT,
                childCount = -1,
            )
        }
        val active = preferences.value.activeTreeUri
        _uiState.update {
            it.copy(
                hasAllFilesAccess = granted,
                defaultProjectsRootPath = rootFile.absolutePath,
                isAppPrivateRoot = StandardStorageProvider.isUsingAppPrivateRoot(appContext, active),
                myProjects = projects,
            )
        }
    }

    fun clearStatus() = _uiState.update { it.copy(statusMessage = null) }
    fun clearPendingJump() = _uiState.update { it.copy(pendingJump = null) }

    fun setTheme(id: String) = viewModelScope.launch { prefs.setTheme(id) }
    fun setFollowSystem(v: Boolean) = viewModelScope.launch { prefs.setFollowSystem(v) }
    fun setGlassIntensity(v: GlassIntensity) = viewModelScope.launch { prefs.setGlassIntensity(v) }
    fun setBackdropMotion(v: Boolean) = viewModelScope.launch { prefs.setBackdropMotion(v) }
    fun setRespectBatterySaver(v: Boolean) = viewModelScope.launch { prefs.setRespectBatterySaver(v) }
    fun setAmbientScrim(v: Float) = viewModelScope.launch { prefs.setAmbientScrim(v) }
    fun setWallpaperUri(uri: String?) = viewModelScope.launch { prefs.setWallpaperUri(uri) }
    fun setFontSize(sp: Int) = viewModelScope.launch { prefs.setFontSize(sp) }
    fun setFontFamily(family: String) = viewModelScope.launch { prefs.setFontFamily(family) }
    fun setLineSpacing(preset: LineSpacingPreset) = viewModelScope.launch { prefs.setLineSpacing(preset) }
    fun setTabSize(size: Int) = viewModelScope.launch { prefs.setTabSize(size) }
    fun setInsertSpaces(v: Boolean) = viewModelScope.launch { prefs.setInsertSpaces(v) }
    fun setWordWrap(v: Boolean) = viewModelScope.launch { prefs.setWordWrap(v) }
    fun setShowLineNumbers(v: Boolean) = viewModelScope.launch { prefs.setShowLineNumbers(v) }
    fun setAutoSave(v: Boolean) = viewModelScope.launch { prefs.setAutoSave(v) }
    fun setDefaultLineEnding(eol: LineEnding) = viewModelScope.launch { prefs.setDefaultLineEnding(eol) }
    fun setFormatOnSave(v: Boolean) = viewModelScope.launch { prefs.setFormatOnSave(v) }
    fun setBracketHighlight(v: Boolean) = viewModelScope.launch { prefs.setBracketHighlight(v) }
    fun setAutoCompleteEnabled(v: Boolean) = viewModelScope.launch { prefs.setAutoCompleteEnabled(v) }
    fun setShowAccessoryBar(v: Boolean) = viewModelScope.launch { prefs.setShowAccessoryBar(v) }
    fun setAccessoryKeyOrder(ids: List<String>) = viewModelScope.launch { prefs.setAccessoryKeyOrder(ids) }
    fun resetAccessoryKeyOrder() = viewModelScope.launch { prefs.resetAccessoryKeyOrder() }
    fun setPanelExpanded(v: Boolean) = viewModelScope.launch { prefs.setPanelExpanded(v) }
    fun setPanelHeightPreset(preset: PanelHeightPreset) = viewModelScope.launch { prefs.setPanelHeightPreset(preset) }
    fun setRespectGitignore(v: Boolean) = viewModelScope.launch { prefs.setRespectGitignore(v) }
    fun setConfirmDelete(v: Boolean) = viewModelScope.launch { prefs.setConfirmDelete(v) }
    fun setWasmLimits(memMb: Int, fuelM: Int) = viewModelScope.launch { prefs.setWasmLimits(memMb, fuelM) }
    fun setOnboardingCompleted(v: Boolean) = viewModelScope.launch { prefs.setOnboardingCompleted(v) }

    fun setWasmEnabled(v: Boolean) = viewModelScope.launch {
        prefs.setWasmEnabled(v)
        if (!v) {
            WamrRuntimeBridge.evictAll()
            toast("WASM extensions disabled (cached instances evicted)")
        }
    }

    fun toggleShowHidden() = viewModelScope.launch {
        val next = !preferences.value.showHiddenFiles
        prefs.setShowHiddenFiles(next)
        refreshExplorer(includeHidden = next)
    }

    fun onTreePicked(context: Context, uri: Uri) = viewModelScope.launch {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
        val uriStr = uri.toString()
        prefs.addPersistedTree(uriStr)
        openWorkspaceFolder(uriStr, recordRecent = true)
        toast("Workspace opened")
    }

    fun openWorkspaceFolder(uriStr: String, recordRecent: Boolean = true) = viewModelScope.launch {
        prefs.setActiveTree(uriStr)
        val parsed = Uri.parse(uriStr)
        if (recordRecent) {
            prefs.upsertRecentWorkspace(
                RecentWorkspace(
                    uriString = uriStr,
                    displayName = repo.folderDisplayName(uriStr),
                    isPosix = parsed.scheme == "file",
                ),
            )
        }
        _uiState.update {
            it.copy(
                explorerCurrentUri = uriStr,
                selectedIds = emptySet(),
                multiSelectMode = false,
                isAppPrivateRoot = StandardStorageProvider.isUsingAppPrivateRoot(appContext, uriStr),
            )
        }
        refreshExplorer(rootUri = uriStr, currentUri = uriStr)
        refreshStorageStatus()
    }

    fun closeWorkspace() = viewModelScope.launch {
        prefs.setActiveTree(null)
        _uiState.update {
            it.copy(
                entries = emptyList(),
                explorerCurrentUri = null,
                breadcrumbs = emptyList(),
                indexHtmlUri = null,
                workspaceQuickFiles = emptyList(),
                selectedIds = emptySet(),
                multiSelectMode = false,
                statusMessage = "Folder closed",
            )
        }
    }

    fun createNewProject(name: String, template: ProjectTemplate, openStarter: Boolean = true) = viewModelScope.launch {
        val (dir, starter, err) = withContext(Dispatchers.IO) {
            StandardStorageProvider.createProject(appContext, name, template)
        }
        if (dir == null) {
            toast(err ?: "Could not create project")
            return@launch
        }
        val projUri = Uri.fromFile(dir).toString()
        openWorkspaceFolder(projUri, recordRecent = true)
        refreshStorageStatus()
        if (openStarter && starter != null) {
            openFile(Uri.fromFile(starter).toString(), setActive = true)
        }
        toast("Created project ${dir.name}")
    }

    fun togglePinRecent(uriStr: String) = viewModelScope.launch { prefs.togglePinRecent(uriStr) }
    fun removeRecent(uriStr: String) = viewModelScope.launch { prefs.removeRecent(uriStr) }

    fun switchActiveTree(uriStr: String) {
        openWorkspaceFolder(uriStr, recordRecent = true)
    }

    fun revokeTree(context: Context, uriStr: String) = viewModelScope.launch {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(Uri.parse(uriStr), flags)
        }
        prefs.removePersistedTree(uriStr)
        val next = preferences.value.activeTreeUri
        if (next == null) {
            closeWorkspace()
        } else {
            openWorkspaceFolder(next, recordRecent = false)
        }
        toast("Folder permission revoked")
    }

    fun refreshWorkspace(
        rootUri: String? = preferences.value.activeTreeUri,
        includeHidden: Boolean = preferences.value.showHiddenFiles,
    ) = refreshExplorer(rootUri = rootUri, currentUri = _uiState.value.explorerCurrentUri ?: rootUri, includeHidden = includeHidden)

    fun refreshExplorer(
        rootUri: String? = preferences.value.activeTreeUri,
        currentUri: String? = _uiState.value.explorerCurrentUri ?: preferences.value.activeTreeUri,
        includeHidden: Boolean = preferences.value.showHiddenFiles,
    ) = viewModelScope.launch {
        if (rootUri.isNullOrBlank()) {
            _uiState.update { it.copy(entries = emptyList(), breadcrumbs = emptyList(), indexHtmlUri = null, workspaceQuickFiles = emptyList()) }
            return@launch
        }
        val targetDir = if (!currentUri.isNullOrBlank()) currentUri else rootUri
        _uiState.update { it.copy(isBusy = true) }
        val list = repo.listChildren(targetDir, includeHidden, depth = 0)
        val rootChildren = if (targetDir == rootUri) list else repo.listChildren(rootUri, includeHidden = false, depth = 0)
        val idxHtml = repo.findIndexHtmlUri(rootUri)
        val crumbs = buildBreadcrumbs(rootUri, targetDir)
        _uiState.update {
            it.copy(
                entries = list,
                explorerCurrentUri = targetDir,
                breadcrumbs = crumbs,
                indexHtmlUri = idxHtml,
                workspaceQuickFiles = rootChildren.filterNot { e -> e.isDirectory }.take(6),
                isAppPrivateRoot = StandardStorageProvider.isUsingAppPrivateRoot(appContext, rootUri),
                isBusy = false,
            )
        }
    }

    private fun buildBreadcrumbs(rootUri: String, currentUri: String): List<Pair<String, String>> {
        val rootName = repo.folderDisplayName(rootUri)
        val result = mutableListOf(rootName to rootUri)
        val rel = repo.relativePathInWorkspace(rootUri, currentUri) ?: return result
        if (rel.isBlank()) return result
        val rootParsed = Uri.parse(rootUri)
        if (rootParsed.scheme == "file") {
            var curFile = File(rootParsed.path ?: return result)
            for (seg in rel.split('/').filter { it.isNotEmpty() }) {
                curFile = File(curFile, seg)
                result += seg to Uri.fromFile(curFile).toString()
            }
        } else {
            val parts = rel.split('/').filter { it.isNotEmpty() }
            val chain = mutableListOf<Pair<String, String>>()
            var cursor: String? = currentUri
            var idx = parts.lastIndex
            while (cursor != null && cursor != rootUri && idx >= 0) {
                chain += parts[idx] to cursor
                cursor = repo.parentFolderUri(rootUri, cursor)
                idx--
            }
            result += chain.reversed()
        }
        return result
    }

    fun navigateIntoDir(entry: WorkspaceEntry) {
        if (!entry.isDirectory) return
        val root = preferences.value.activeTreeUri ?: entry.uriString
        _uiState.update { it.copy(selectedIds = emptySet(), multiSelectMode = false) }
        refreshExplorer(rootUri = root, currentUri = entry.uriString)
    }

    fun navigateExplorerUp(): Boolean {
        val root = preferences.value.activeTreeUri ?: return false
        val cur = _uiState.value.explorerCurrentUri ?: return false
        if (cur == root) return false
        val parent = repo.parentFolderUri(root, cur) ?: return false
        _uiState.update { it.copy(selectedIds = emptySet(), multiSelectMode = false) }
        refreshExplorer(rootUri = root, currentUri = parent)
        return true
    }

    fun navigateToBreadcrumb(uriString: String) {
        val root = preferences.value.activeTreeUri ?: return
        _uiState.update { it.copy(selectedIds = emptySet(), multiSelectMode = false) }
        refreshExplorer(rootUri = root, currentUri = uriString)
    }

    fun setMultiSelectMode(enabled: Boolean) {
        _uiState.update { it.copy(multiSelectMode = enabled, selectedIds = if (enabled) it.selectedIds else emptySet()) }
    }

    fun toggleSelect(uriString: String) {
        _uiState.update { s ->
            val set = s.selectedIds.toMutableSet()
            if (!set.add(uriString)) set.remove(uriString)
            s.copy(selectedIds = set, multiSelectMode = set.isNotEmpty() || s.multiSelectMode)
        }
    }

    fun clearSelection() = _uiState.update { it.copy(selectedIds = emptySet(), multiSelectMode = false) }

    fun setClipboard(isCut: Boolean, explicitTargets: List<WorkspaceEntry>? = null) {
        val s = _uiState.value
        val picked = explicitTargets ?: s.entries.filter { it.uriString in s.selectedIds }
        if (picked.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(
                    isCut = isCut,
                    uris = picked.map { e -> e.uriString },
                    names = picked.map { e -> e.name },
                    isDirs = picked.map { e -> e.isDirectory },
                ),
                selectedIds = emptySet(),
                multiSelectMode = false,
                statusMessage = "${if (isCut) "Cut" else "Copied"} ${picked.size} item(s)",
            )
        }
    }

    private fun resolvePasteTarget(): String? =
        _uiState.value.explorerCurrentUri ?: preferences.value.activeTreeUri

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
                multiSelectMode = false,
                statusMessage = msg,
            )
        }
        refreshExplorer()
    }

    fun createItem(rawPath: String, isDir: Boolean, openAfter: Boolean = true) = viewModelScope.launch {
        val parentDir = _uiState.value.explorerCurrentUri
            ?: preferences.value.activeTreeUri
            ?: Uri.fromFile(StandardStorageProvider.defaultProjectsRoot(appContext)).toString()
        val created = repo.createEntry(parentDir, rawPath, isDir)
        if (created != null) {
            refreshExplorer()
            toast("Created ${created.name}")
            if (!isDir && openAfter) openFile(created.uriString, setActive = true)
        } else {
            toast("Could not create '$rawPath'")
        }
    }

    fun duplicateEntry(entry: WorkspaceEntry) = viewModelScope.launch {
        val parent = _uiState.value.explorerCurrentUri ?: preferences.value.activeTreeUri ?: return@launch
        val dup = repo.duplicateEntry(entry.uriString, parent)
        if (dup != null) {
            refreshExplorer()
            toast("Duplicated as ${dup.name}")
        } else {
            toast("Duplicate failed for ${entry.name}")
        }
    }

    fun renameEntry(uriString: String, newName: String) = viewModelScope.launch {
        val ok = repo.renameEntry(uriString, newName)
        if (ok) {
            _uiState.update { it.copy(selectedIds = emptySet(), multiSelectMode = false) }
            refreshExplorer()
            toast("Renamed to $newName")
        } else {
            toast("Rename failed")
        }
    }

    fun deleteEntries(uris: List<String>) = viewModelScope.launch {
        var deleted = 0
        for (u in uris) {
            if (repo.deleteEntry(u)) {
                deleted++
                draftStore.deleteDraft(u)
                prefs.removeRecentFile(u)
            }
        }
        _uiState.update { s ->
            s.copy(
                selectedIds = emptySet(),
                multiSelectMode = false,
                openTabs = s.openTabs.filterNot { it.uriString in uris },
                activeTabUri = if (s.activeTabUri in uris) null else s.activeTabUri,
                statusMessage = "Deleted $deleted item(s)",
            )
        }
        persistSession()
        refreshExplorer()
    }

    fun createUntitledTab(languageLabel: String = "TEXT"): OpenTab {
        syncActiveTabFromEditor()
        val n = untitledSeq++
        val tab = OpenTab(
            uriString = "untitled://Untitled-$n",
            title = "Untitled-$n",
            languageLabel = languageLabel,
            content = "",
            isModified = false,
            lineEnding = preferences.value.defaultLineEnding,
            isUntitled = true,
        )
        _uiState.update { s ->
            s.copy(openTabs = s.openTabs + tab, activeTabUri = tab.uriString)
        }
        scheduleJsonCheck(tab)
        return tab
    }

    fun setUntitledLanguage(uriString: String, languageLabel: String) {
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { t ->
                    if (t.uriString == uriString && t.isUntitled) t.copy(languageLabel = languageLabel) else t
                },
            )
        }
        _uiState.value.openTabs.firstOrNull { it.uriString == uriString }?.let { scheduleJsonCheck(it) }
    }

    fun saveUntitledTab(tabUri: String, rawRelativePath: String, durable: Boolean = true) = viewModelScope.launch {
        syncActiveTabFromEditor()
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == tabUri && it.isUntitled } ?: return@launch
        val targetRoot = _uiState.value.explorerCurrentUri
            ?: preferences.value.activeTreeUri
            ?: Uri.fromFile(StandardStorageProvider.defaultProjectsRoot(appContext)).toString()
        val created = repo.createEntry(targetRoot, rawRelativePath, isDir = false)
        if (created == null) {
            toast("Invalid path '$rawRelativePath'")
            return@launch
        }
        val bytes = tab.content.toByteArray(Charsets.UTF_8)
        val finalBytes = if (core.isNativeLinked) core.convertEol(bytes, tab.lineEnding == LineEnding.CRLF) else bytes
        if (!repo.writeBytes(created.uriString, finalBytes, durable = durable)) {
            toast("Failed saving ${created.name}")
            return@launch
        }
        draftStore.deleteDraft(tabUri)
        val (mtime, size) = withContext(Dispatchers.IO) { repo.statFile(created.uriString) }
        val lang = repo.languageLabelFor(created.name)
        val updatedTab = tab.copy(
            uriString = created.uriString,
            title = created.name,
            languageLabel = lang,
            isModified = false,
            isUntitled = false,
            baseLastModified = mtime,
            baseSizeBytes = size,
            externalRevision = tab.externalRevision + 1,
        )
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { if (it.uriString == tabUri) updatedTab else it },
                activeTabUri = if (s.activeTabUri == tabUri) created.uriString else s.activeTabUri,
                statusMessage = "Saved ${created.name}",
            )
        }
        prefs.upsertRecentFile(RecentFile(created.uriString, created.name, lang))
        scheduleJsonCheck(updatedTab)
        persistSession()
        refreshExplorer()
    }

    fun openFile(uriString: String, setActive: Boolean = true, jumpTo: Pair<Int, Int>? = null) = viewModelScope.launch {
        syncActiveTabFromEditor()
        val existing = _uiState.value.openTabs.firstOrNull { it.uriString == uriString }
        if (existing != null) {
            if (setActive) {
                _uiState.update { it.copy(activeTabUri = uriString, pendingJump = jumpTo) }
                scheduleJsonCheck(existing)
                persistSession()
            }
            return@launch
        }
        val exists = withContext(Dispatchers.IO) { repo.uriExistsReadable(uriString) }
        if (!exists) {
            prefs.removeRecentFile(uriString)
            toast("File no longer exists")
            return@launch
        }
        val name = repo.resolveDisplayName(uriString)
        val fileClass = core.classifyPath(name)
        if (fileClass == FileClass.EXTENSION_PKG) {
            inspectExtensionUri(uriString)
            return@launch
        }
        val (mtime, size) = withContext(Dispatchers.IO) { repo.statFile(uriString) }
        val bytes = repo.readBytes(uriString)
        val binary = fileClass == FileClass.BINARY || fileClass == FileClass.ARCHIVE || repo.isLikelyBinary(bytes)
        val text = if (binary) "" else bytes.toString(Charsets.UTF_8)
        val largeGuard = !binary && bytes.size >= LARGE_GUARD_BYTES
        val lang = repo.languageLabelFor(name)
        val tab = OpenTab(
            uriString = uriString,
            title = name,
            languageLabel = lang,
            content = text,
            isModified = false,
            lineEnding = if (binary) LineEnding.LF else repo.detectLineEnding(bytes),
            isReadOnlyBinary = binary,
            isUntitled = false,
            baseLastModified = mtime,
            baseSizeBytes = size,
            isLargeFileGuard = largeGuard,
        )
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs + tab,
                activeTabUri = if (setActive || s.activeTabUri == null) uriString else s.activeTabUri,
                pendingJump = if (setActive) jumpTo else s.pendingJump,
                statusMessage = if (largeGuard && setActive) {
                    "Large file (${bytes.size / 1024} KiB): live checks/identifiers paused"
                } else s.statusMessage,
            )
        }
        prefs.upsertRecentFile(RecentFile(uriString, name, lang))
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
        syncActiveTabFromEditor()
        _uiState.update { it.copy(activeTabUri = uriString) }
        _uiState.value.openTabs.firstOrNull { it.uriString == uriString }?.let { scheduleJsonCheck(it) }
        persistSession()
    }

    fun closeTab(uriString: String) {
        val wasActive = _uiState.value.activeTabUri == uriString
        if (!wasActive) syncActiveTabFromEditor()
        _uiState.update { s ->
            val next = s.openTabs.filterNot { it.uriString == uriString }
            val nextActive = if (s.activeTabUri == uriString) next.lastOrNull()?.uriString else s.activeTabUri
            s.copy(openTabs = next, activeTabUri = nextActive, activeJsonDiag = if (nextActive == null) null else s.activeJsonDiag)
        }
        viewModelScope.launch { draftStore.deleteDraft(uriString) }
        persistSession()
    }

    fun closeOtherTabs(keepUri: String) {
        val dropped = _uiState.value.openTabs.filterNot { it.uriString == keepUri }.map { it.uriString }
        _uiState.update { s ->
            s.copy(openTabs = s.openTabs.filter { it.uriString == keepUri }, activeTabUri = keepUri)
        }
        viewModelScope.launch { dropped.forEach { draftStore.deleteDraft(it) } }
        persistSession()
    }

    fun closeSavedTabs() {
        val dropped = _uiState.value.openTabs.filterNot { it.isModified || it.isUntitled }.map { it.uriString }
        _uiState.update { s ->
            val next = s.openTabs.filter { it.isModified || it.isUntitled }
            val nextActive = if (next.any { it.uriString == s.activeTabUri }) s.activeTabUri else next.lastOrNull()?.uriString
            s.copy(openTabs = next, activeTabUri = nextActive)
        }
        viewModelScope.launch { dropped.forEach { draftStore.deleteDraft(it) } }
        persistSession()
    }

    /** Marks the active tab dirty without calling `text.toString()` on every keystroke! */
    fun onActiveContentDirty(tabUri: String) {
        val cur = _uiState.value.openTabs.firstOrNull { it.uriString == tabUri } ?: return
        if (!cur.isModified) {
            _uiState.update { s ->
                s.copy(
                    openTabs = s.openTabs.map { t ->
                        if (t.uriString == tabUri) t.copy(isModified = true) else t
                    },
                )
            }
        }
        // Debounced draft save (pulls snapshot lazily once typing pauses for 800ms)
        draftFlushJob?.cancel()
        draftFlushJob = viewModelScope.launch {
            delay(800L)
            flushActiveDraftInternal(tabUri)
        }
        if (cur.languageLabel == "JSON" && !cur.isLargeFileGuard) {
            jsonCheckJob?.cancel()
            jsonCheckJob = viewModelScope.launch {
                delay(450L)
                val snap = if (_uiState.value.activeTabUri == tabUri) syncActiveTabFromEditor() else cur.content
                if (snap == null || snap.length >= LARGE_GUARD_CHARS) return@launch
                val diag = withContext(Dispatchers.Default) {
                    core.validateJson(snap.toByteArray(Charsets.UTF_8))
                }
                if (_uiState.value.activeTabUri == tabUri) {
                    _uiState.update { it.copy(activeJsonDiag = diag) }
                }
            }
        }
        if (preferences.value.autoSave && !cur.isUntitled) {
            autoSaveJob?.cancel()
            autoSaveJob = viewModelScope.launch {
                delay(1_200L)
                saveActiveTab(durable = false)
            }
        }
    }

    fun flushDirtyDraftsNow() {
        val activeSnap = syncActiveTabFromEditor()
        val tabsSnapshot = _uiState.value.openTabs
        val activeUri = _uiState.value.activeTabUri
        viewModelScope.launch {
            for (t in tabsSnapshot) {
                if (t.isReadOnlyBinary) continue
                val content = if (t.uriString == activeUri && activeSnap != null) activeSnap else t.content
                if (t.isModified || (t.isUntitled && content.isNotEmpty())) {
                    draftStore.saveDraft(
                        uriString = t.uriString,
                        title = t.title,
                        languageLabel = t.languageLabel,
                        lineEnding = t.lineEnding,
                        isUntitled = t.isUntitled,
                        baseLastModified = t.baseLastModified,
                        baseSizeBytes = t.baseSizeBytes,
                        content = content,
                    )
                }
            }
        }
    }

    private suspend fun flushActiveDraftInternal(tabUri: String) {
        val snap = if (_uiState.value.activeTabUri == tabUri) syncActiveTabFromEditor() else null
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == tabUri } ?: return
        val content = snap ?: tab.content
        if (tab.isModified || (tab.isUntitled && content.isNotEmpty())) {
            draftStore.saveDraft(
                uriString = tab.uriString,
                title = tab.title,
                languageLabel = tab.languageLabel,
                lineEnding = tab.lineEnding,
                isUntitled = tab.isUntitled,
                baseLastModified = tab.baseLastModified,
                baseSizeBytes = tab.baseSizeBytes,
                content = content,
            )
        }
    }

    fun onCursorChanged(line: Int, col: Int) {
        val activeUri = _uiState.value.activeTabUri ?: return
        val cur = _uiState.value.openTabs.firstOrNull { it.uriString == activeUri } ?: return
        if (cur.cursorLine == line && cur.cursorColumn == col) return
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { t ->
                    if (t.uriString == activeUri) t.copy(cursorLine = line, cursorColumn = col) else t
                },
            )
        }
    }

    fun formatActiveJson() = viewModelScope.launch {
        val live = syncActiveTabFromEditor()
        val activeUri = _uiState.value.activeTabUri ?: return@launch
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == activeUri } ?: return@launch
        if (tab.languageLabel != "JSON") {
            toast("Built-in format supports JSON (use .csext for more)")
            return@launch
        }
        val text = live ?: tab.content
        val formatted = withContext(Dispatchers.Default) {
            core.formatJson(text.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)
        }
        if (formatted != null) {
            _uiState.update { s ->
                s.copy(
                    openTabs = s.openTabs.map { t ->
                        if (t.uriString == activeUri) {
                            t.copy(
                                content = formatted,
                                isModified = true,
                                externalRevision = t.externalRevision + 1,
                            )
                        } else t
                    },
                    activeJsonDiag = JsonDiagnostic(ok = true),
                    statusMessage = "Formatted JSON (cscode-core)",
                )
            }
        } else {
            toast("Cannot format invalid JSON (fix syntax error first)")
        }
    }

    fun saveActiveTab(durable: Boolean = true): Boolean {
        val live = syncActiveTabFromEditor()
        val activeUri = _uiState.value.activeTabUri ?: return true
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == activeUri } ?: return true
        if (tab.isUntitled) return false
        if (tab.isReadOnlyBinary) return true
        viewModelScope.launch {
            var textToWrite = live ?: tab.content
            var formattedChanged = false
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
                        formattedChanged = res.output != textToWrite
                        textToWrite = res.output
                    } else if (!res.ok) {
                        recordExtError(extFmt.first, res.error)
                        if (tab.languageLabel == "JSON") {
                            core.formatJson(textToWrite.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)?.let {
                                formattedChanged = it != textToWrite
                                textToWrite = it
                            }
                        }
                    }
                } else if (tab.languageLabel == "JSON") {
                    core.formatJson(textToWrite.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)?.let {
                        formattedChanged = it != textToWrite
                        textToWrite = it
                    }
                }
            }
            var bytes = textToWrite.toByteArray(Charsets.UTF_8)
            if (core.isNativeLinked) {
                bytes = core.convertEol(bytes, targetCrlf = tab.lineEnding == LineEnding.CRLF)
            }
            val ok = repo.writeBytes(activeUri, bytes, durable = durable)
            if (ok) {
                draftStore.deleteDraft(activeUri)
                val (mtime, size) = withContext(Dispatchers.IO) { repo.statFile(activeUri) }
                _uiState.update { s ->
                    s.copy(
                        openTabs = s.openTabs.map { t ->
                            if (t.uriString == activeUri) {
                                t.copy(
                                    content = textToWrite,
                                    isModified = false,
                                    baseLastModified = mtime,
                                    baseSizeBytes = size,
                                    externalRevision = if (formattedChanged) t.externalRevision + 1 else t.externalRevision,
                                )
                            } else t
                        },
                        statusMessage = "Saved ${tab.title}",
                    )
                }
            } else {
                toast("Save failed for ${tab.title}")
            }
        }
        return true
    }

    fun saveAllTabs() = viewModelScope.launch {
        syncActiveTabFromEditor()
        val dirty = _uiState.value.openTabs.filter { it.isModified && !it.isReadOnlyBinary && !it.isUntitled }
        var saved = 0
        for (tab in dirty) {
            var bytes = tab.content.toByteArray(Charsets.UTF_8)
            if (core.isNativeLinked) {
                bytes = core.convertEol(bytes, targetCrlf = tab.lineEnding == LineEnding.CRLF)
            }
            if (repo.writeBytes(tab.uriString, bytes, durable = true)) {
                saved++
                draftStore.deleteDraft(tab.uriString)
            }
        }
        _uiState.update { s ->
            s.copy(
                openTabs = s.openTabs.map { if (it.isModified && !it.isReadOnlyBinary && !it.isUntitled) it.copy(isModified = false) else it },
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

    fun runSandboxSelfTest() = viewModelScope.launch {
        val p = preferences.value
        val result = withContext(Dispatchers.IO) {
            WamrRuntimeBridge.runSandboxSelfTest(appContext, p.wasmMemoryCapMb, p.wasmFuelMillions)
        }
        _uiState.update { it.copy(selfTestResult = result, statusMessage = result.summary) }
        addConsoleLog(
            level = if (result.ok) ConsoleLevel.INFO else ConsoleLevel.ERROR,
            message = result.summary + " — " + result.checks.joinToString(" | "),
            source = "WAMR",
        )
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
        if (!res.ok) recordExtError(ext, res.error)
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

    private fun recordExtError(ext: InstalledExtension, errorMsg: String) {
        addConsoleLog(ConsoleLevel.ERROR, errorMsg, ext.name)
        _uiState.update { s ->
            s.copy(
                installedExtensions = s.installedExtensions.map { item ->
                    if (item.id == ext.id) item.copy(lastError = errorMsg) else item
                },
            )
        }
    }

    fun runExtensionCommand(ext: InstalledExtension, cmd: ExtCommandSpec) = viewModelScope.launch {
        if (cmd.handler.isBlank()) {
            toast("Command '${cmd.title}' has no WASM handler")
            return@launch
        }
        val live = syncActiveTabFromEditor()
        val activeUri = _uiState.value.activeTabUri
        val tab = _uiState.value.openTabs.firstOrNull { it.uriString == activeUri }
        if (tab == null) {
            toast("Open a document first to run ${cmd.title}")
            return@launch
        }
        val p = preferences.value
        val input = live ?: tab.content
        val res = extManager.executeDocHandler(
            ext = ext,
            handlerName = cmd.handler,
            inputUtf8 = input.toByteArray(Charsets.UTF_8),
            wasmEnabled = p.wasmExecutionEnabled,
            memoryCapMb = p.wasmMemoryCapMb,
            fuelMillions = p.wasmFuelMillions,
        )
        if (!res.ok) {
            recordExtError(ext, "${cmd.title}: ${res.error}")
            toast("${ext.name}: ${res.errorLabel.ifBlank { res.error }}")
            return@launch
        }
        // Clear stale error after a clean run
        _uiState.update { s ->
            s.copy(
                installedExtensions = s.installedExtensions.map { item ->
                    if (item.id == ext.id) item.copy(lastError = null) else item
                },
            )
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
                        if (t.uriString == tab.uriString) {
                            t.copy(
                                content = res.output,
                                isModified = true,
                                externalRevision = t.externalRevision + 1,
                            )
                        } else t
                    },
                    statusMessage = "Ran ${cmd.title} (WAMR)",
                )
            }
            _uiState.value.openTabs.firstOrNull { it.uriString == tab.uriString }?.let { scheduleJsonCheck(it) }
        }
    }

    private fun scheduleJsonCheck(tab: OpenTab) {
        jsonCheckJob?.cancel()
        if (tab.languageLabel != "JSON" || tab.isLargeFileGuard) {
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
        val realTabs = s.openTabs.filterNot { it.isUntitled }.map { it.uriString }
        val activeReal = s.activeTabUri?.takeUnless { it.startsWith("untitled://") }
        prefs.saveSession(realTabs, activeReal)
    }

    fun showToast(msg: String) = toast(msg)
    private fun toast(msg: String) = _uiState.update { it.copy(statusMessage = msg) }

    companion object {
        const val LARGE_GUARD_CHARS = 512 * 1024
        const val LARGE_GUARD_BYTES = 512 * 1024
    }

    class Factory(
        private val appContext: Context,
        private val core: EditorCoreDriver,
        private val prefs: PreferencesStore,
        private val repo: WorkspaceRepository,
        private val extManager: ExtensionManager,
        private val draftStore: DraftStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            WorkbenchViewModel(appContext.applicationContext, core, prefs, repo, extManager, draftStore) as T
    }
}
