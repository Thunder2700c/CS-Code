package dev.cscode

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.cscode.core.CommandItem
import dev.cscode.core.FileClass
import dev.cscode.data.ShareHelper
import dev.cscode.data.StandardStorageProvider
import dev.cscode.ui.WorkbenchViewModel
import dev.cscode.ui.components.AmbientBackdrop
import dev.cscode.ui.components.CSRoute
import dev.cscode.ui.components.CommandPaletteOverlay
import dev.cscode.ui.components.FloatingGlassTopBar
import dev.cscode.ui.screens.ExplorerScreen
import dev.cscode.ui.screens.ExtensionsScreen
import dev.cscode.ui.screens.OnboardingScreen
import dev.cscode.ui.screens.PanelTab
import dev.cscode.ui.screens.SettingsScreen
import dev.cscode.ui.screens.WorkbenchScreen
import dev.cscode.ui.theme.CSCodeTheme
import dev.cscode.ui.theme.GlassIntensity
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.ThemeRegistry
import dev.cscode.ui.theme.liquidGlass
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val viewModel: WorkbenchViewModel by viewModels {
        val app = application as CSCodeApp
        WorkbenchViewModel.Factory(app, app.coreDriver, app.prefsStore, app.workspaceRepo, app.extensionManager, app.draftStore)
    }

    private var paletteOpenCallback: (() -> Unit)? = null

    override fun onResume() {
        super.onResume()
        viewModel.refreshStorageStatus()
    }

    override fun onStop() {
        super.onStop()
        viewModel.flushDirtyDraftsNow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        handleIncomingIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsState()
            val uiState by viewModel.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val palette = ThemeRegistry.resolve(prefs.themeId, prefs.followSystem, systemDark)
            val keyboard = LocalSoftwareKeyboardController.current
            val focusManager = LocalFocusManager.current

            var route by remember { mutableStateOf(CSRoute.EDITOR) }
            var paletteVisible by remember { mutableStateOf(false) }
            var panelRequest by remember { mutableStateOf<Pair<PanelTab, Long>?>(null) }
            var findTrigger by remember { mutableLongStateOf(0L) }
            var jumpTrigger by remember { mutableLongStateOf(0L) }
            var saveDialogTrigger by remember { mutableLongStateOf(0L) }
            var newProjectTrigger by remember { mutableLongStateOf(0L) }
            var showFullPreview by remember { mutableStateOf(false) }
            var lastBackMs by remember { mutableLongStateOf(0L) }

            paletteOpenCallback = {
                if (paletteVisible) {
                    focusManager.clearFocus(force = true)
                    keyboard?.hide()
                }
                paletteVisible = !paletteVisible
            }

            // Android 16 predictive-back friendly BackHandler priority stack!
            // (Dialogs handle their own Back dismissal before this runs.)
            BackHandler(enabled = prefs.onboardingCompleted) {
                when {
                    paletteVisible -> {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        paletteVisible = false
                    }
                    route == CSRoute.EDITOR && showFullPreview -> {
                        showFullPreview = false
                    }
                    route == CSRoute.EDITOR && prefs.panelExpanded -> {
                        viewModel.setPanelExpanded(false)
                    }
                    route == CSRoute.EXPLORER && uiState.multiSelectMode -> {
                        viewModel.clearSelection()
                    }
                    route == CSRoute.EXPLORER && viewModel.navigateExplorerUp() -> {
                        // Navigated UP one parent directory inside Explorer
                    }
                    route != CSRoute.EDITOR -> {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        route = CSRoute.EDITOR
                    }
                    else -> {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastBackMs <= 2_000L) {
                            finish()
                        } else {
                            lastBackMs = now
                            viewModel.showToast("Press back again to exit CS Code")
                        }
                    }
                }
            }

            val treePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri: Uri? ->
                if (uri != null) {
                    viewModel.onTreePicked(this@MainActivity, uri)
                    route = CSRoute.EXPLORER
                }
            }

            val csextPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    viewModel.inspectExtensionUri(uri.toString())
                    route = CSRoute.EXTENSIONS
                }
            }

            val wallpaperPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    viewModel.setWallpaperUri(uri.toString())
                }
            }

            val commands = remember(
                uiState.openTabs,
                uiState.entries,
                uiState.installedExtensions,
                prefs.recentFiles,
                prefs.wordWrap,
                prefs.themeId,
                prefs.glassIntensity,
                prefs.wasmExecutionEnabled,
            ) {
                buildList {
                    add(CommandItem("act_new_untitled", "New File (Untitled)", "File") {
                        viewModel.createUntitledTab()
                        showFullPreview = false
                        route = CSRoute.EDITOR
                    })
                    add(CommandItem("act_new_project", "New Project...", "File") {
                        route = CSRoute.EXPLORER
                        newProjectTrigger = System.nanoTime()
                    })
                    add(CommandItem("act_save", "Save Active File", "Editor") {
                        if (!viewModel.saveActiveTab(durable = true)) {
                            saveDialogTrigger = System.nanoTime()
                        }
                    })
                    add(CommandItem("act_save_all", "Save All Modified Files", "Editor") { viewModel.saveAllTabs() })
                    add(CommandItem("act_fmt_json", "Format / Prettify JSON (cscode-core)", "JSON") { viewModel.formatActiveJson() })
                    add(CommandItem("act_find", "Find & Replace in File", "Editor") { route = CSRoute.EDITOR; findTrigger = System.nanoTime() })
                    add(CommandItem("act_jump", "Go to Line...", "Editor") { route = CSRoute.EDITOR; jumpTrigger = System.nanoTime() })
                    add(CommandItem("act_wrap", "Toggle Word Wrap", "Editor") { viewModel.setWordWrap(!prefs.wordWrap) })
                    add(CommandItem("act_eol", "Toggle Line Ending (LF/CRLF)", "Editor") { viewModel.toggleActiveLineEnding() })
                    add(CommandItem("act_close_saved", "Close Saved Tabs", "Editor") { viewModel.closeSavedTabs() })
                    uiState.activeTabUri?.let { uri ->
                        add(CommandItem("act_close_tab", "Close Active Tab", "Editor") { viewModel.closeTab(uri) })
                    }

                    add(CommandItem("view_explorer", "Open Explorer", "View") { route = CSRoute.EXPLORER })
                    add(CommandItem("view_problems", "Show Problems Panel", "Panel") { route = CSRoute.EDITOR; showFullPreview = false; panelRequest = PanelTab.PROBLEMS to System.nanoTime() })
                    add(CommandItem("view_search", "Search in Workspace", "Panel") { route = CSRoute.EDITOR; showFullPreview = false; panelRequest = PanelTab.SEARCH to System.nanoTime() })
                    add(CommandItem("view_console", "Show JS Console", "Panel") { route = CSRoute.EDITOR; showFullPreview = false; panelRequest = PanelTab.CONSOLE to System.nanoTime() })
                    add(CommandItem("view_preview", "Open Offline Live Preview", "Panel") { route = CSRoute.EDITOR; showFullPreview = true })
                    add(CommandItem("view_ext", "Manage Extensions (.csext)", "Ext") { route = CSRoute.EXTENSIONS })
                    add(CommandItem("view_settings", "Open Settings", "Prefs") { route = CSRoute.SETTINGS })

                    // Recent files history (max 15, deduplicated, auto-pruned)
                    prefs.recentFiles.forEach { rf ->
                        add(
                            CommandItem(
                                id = "recent_${rf.uriString.hashCode()}",
                                title = rf.displayName,
                                category = "Recent",
                                subtitle = rf.languageLabel,
                            ) {
                                viewModel.openFile(rf.uriString)
                                showFullPreview = false
                                route = CSRoute.EDITOR
                            },
                        )
                    }

                    // Open files jump
                    uiState.entries.filterNot { it.isDirectory }.take(40).forEach { entry ->
                        add(
                            CommandItem(
                                id = "file_${entry.id}",
                                title = entry.name,
                                category = "File",
                                subtitle = entry.uriString.substringAfterLast("%2F").takeLast(48),
                            ) {
                                viewModel.openFile(entry.uriString)
                                showFullPreview = false
                                route = if (entry.fileClass == FileClass.EXTENSION_PKG) CSRoute.EXTENSIONS else CSRoute.EDITOR
                            },
                        )
                    }

                    // Theme switcher (all 11 palettes)
                    ThemeRegistry.all.forEach { t ->
                        add(CommandItem("theme_${t.id}", "Theme: ${t.name}", "Theme") {
                            viewModel.setFollowSystem(false)
                            viewModel.setTheme(t.id)
                        })
                    }

                    // Glass Intensity presets
                    GlassIntensity.entries.forEach { g ->
                        add(CommandItem("glass_${g.name}", "Glass Intensity: ${g.label}", "Glass") {
                            viewModel.setGlassIntensity(g)
                        })
                    }

                    // Dynamic commands from enabled & approved `.csext` WASM extensions
                    if (prefs.wasmExecutionEnabled) {
                        uiState.installedExtensions
                            .filter { it.enabled && it.permissionsApproved && "command:register" in it.permissions }
                            .forEach { ext ->
                                ext.commands.forEach { cmd ->
                                    add(
                                        CommandItem(
                                            id = "ext_${ext.id}_${cmd.id}",
                                            title = cmd.title,
                                            category = "Ext",
                                            subtitle = "${ext.name} v${ext.version} · WAMR",
                                        ) {
                                            viewModel.runExtensionCommand(ext, cmd)
                                            route = CSRoute.EDITOR
                                        },
                                    )
                                }
                            }
                    }
                }
            }

            LaunchedEffect(uiState.statusMessage) {
                if (uiState.statusMessage != null) {
                    delay(2_200L)
                    viewModel.clearStatus()
                }
            }

            CSCodeTheme(palette = palette, glassIntensity = prefs.glassIntensity) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AmbientBackdrop(
                        scrimAlpha = prefs.ambientScrim,
                        wallpaperUri = prefs.wallpaperUri,
                        backdropMotion = prefs.backdropMotion,
                        respectBatterySaver = prefs.respectBatterySaver,
                    )

                    if (!prefs.onboardingCompleted) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .systemBarsPadding()
                                .imePadding(),
                        ) {
                            OnboardingScreen(
                                selectedThemeId = prefs.themeId,
                                glassIntensity = prefs.glassIntensity,
                                onSelectTheme = viewModel::setTheme,
                                onSelectGlass = viewModel::setGlassIntensity,
                                onPickWorkspaceFolder = { treePicker.launch(null) },
                                onComplete = { viewModel.setOnboardingCompleted(true) },
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .systemBarsPadding()
                                .imePadding(),
                        ) {
                            val title = when (route) {
                                CSRoute.EDITOR -> uiState.openTabs.firstOrNull { it.uriString == uiState.activeTabUri }?.title ?: "CS Code"
                                CSRoute.EXPLORER -> uiState.breadcrumbs.lastOrNull()?.first ?: "Explorer"
                                CSRoute.EXTENSIONS -> "Extensions"
                                CSRoute.SETTINGS -> "Settings"
                            }
                            val subtitle = when (route) {
                                CSRoute.EDITOR -> prefs.activeTreeUri?.let { viewModel.repo.folderDisplayName(it) } ?: "No folder open"
                                CSRoute.EXPLORER -> "${uiState.entries.size} item(s)"
                                CSRoute.EXTENSIONS -> if (viewModel.isWamrAvailable) "WAMR-2.4.6 sandbox" else ".csext validator"
                                CSRoute.SETTINGS -> "Crimson Liquid Glass"
                            }
                            FloatingGlassTopBar(
                                title = title,
                                subtitle = subtitle,
                                activeRoute = route,
                                onNavigate = {
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                    route = it
                                },
                                onOpenPalette = { paletteVisible = true },
                            )

                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                when (route) {
                                    CSRoute.EDITOR -> WorkbenchScreen(
                                        tabs = uiState.openTabs,
                                        activeTabUri = uiState.activeTabUri,
                                        workspaceRootUri = prefs.activeTreeUri,
                                        workspaceQuickFiles = uiState.workspaceQuickFiles,
                                        recentWorkspaces = prefs.recentWorkspaces,
                                        recentFiles = prefs.recentFiles,
                                        indexHtmlUri = uiState.indexHtmlUri,
                                        repo = viewModel.repo,
                                        jsonDiag = uiState.activeJsonDiag,
                                        pendingJump = uiState.pendingJump,
                                        pendingDraftConflict = uiState.pendingDraftConflict,
                                        onJumpConsumed = viewModel::clearPendingJump,
                                        onResolveDraftConflict = viewModel::resolveDraftConflict,
                                        searchQuery = uiState.searchQuery,
                                        searchRegex = uiState.searchRegex,
                                        searchCaseSensitive = uiState.searchCaseSensitive,
                                        searchPage = uiState.searchPage,
                                        searchOffset = uiState.searchOffset,
                                        isSearching = uiState.isSearching,
                                        consoleLogs = uiState.consoleLogs,
                                        prefs = prefs,
                                        coreLinked = viewModel.isCoreLinked,
                                        externalPanelRequest = panelRequest,
                                        externalFindTrigger = findTrigger,
                                        externalJumpTrigger = jumpTrigger,
                                        externalSaveDialogTrigger = saveDialogTrigger,
                                        showFullPreview = showFullPreview,
                                        panelExpanded = prefs.panelExpanded,
                                        onSetShowFullPreview = { showFullPreview = it },
                                        onSetPanelExpanded = viewModel::setPanelExpanded,
                                        onSetPanelHeightPreset = viewModel::setPanelHeightPreset,
                                        bindTextProvider = viewModel::bindActiveTextProvider,
                                        onSyncBeforePreview = { viewModel.syncActiveTabFromEditor() },
                                        onSelectTab = viewModel::selectTab,
                                        onCloseTab = viewModel::closeTab,
                                        onCloseOthers = viewModel::closeOtherTabs,
                                        onCloseSaved = viewModel::closeSavedTabs,
                                        onNewUntitled = {
                                            viewModel.createUntitledTab()
                                            showFullPreview = false
                                        },
                                        onNewProjectClick = {
                                            route = CSRoute.EXPLORER
                                            newProjectTrigger = System.nanoTime()
                                        },
                                        onOpenWorkspaceUri = { viewModel.openWorkspaceFolder(it) },
                                        onOpenQuickFile = { uri ->
                                            viewModel.openFile(uri, setActive = true)
                                        },
                                        onContentDirty = viewModel::onActiveContentDirty,
                                        onCursorChanged = viewModel::onCursorChanged,
                                        onFormatJson = viewModel::formatActiveJson,
                                        onSave = {
                                            if (!viewModel.saveActiveTab(durable = true)) {
                                                saveDialogTrigger = System.nanoTime()
                                            }
                                        },
                                        onSaveUntitled = { tabUri, relPath ->
                                            viewModel.saveUntitledTab(tabUri, relPath, durable = true)
                                        },
                                        onSetUntitledLanguage = viewModel::setUntitledLanguage,
                                        onPickSafForSave = { treePicker.launch(null) },
                                        onToggleEol = viewModel::toggleActiveLineEnding,
                                        onOpenExplorer = { route = CSRoute.EXPLORER },
                                        onSearchQueryChange = viewModel::updateSearchQuery,
                                        onToggleSearchRegex = viewModel::toggleSearchRegex,
                                        onToggleSearchCase = viewModel::toggleSearchCase,
                                        onRunSearch = viewModel::runWorkspaceSearch,
                                        onCancelSearch = viewModel::cancelWorkspaceSearch,
                                        onOpenSearchMatch = { match ->
                                            viewModel.openSearchMatch(match)
                                            showFullPreview = false
                                            route = CSRoute.EDITOR
                                        },
                                        onConsoleLog = viewModel::addConsoleLog,
                                        onClearConsole = viewModel::clearConsoleLogs,
                                    )
                                    CSRoute.EXPLORER -> ExplorerScreen(
                                        activeTreeUri = prefs.activeTreeUri,
                                        explorerCurrentUri = uiState.explorerCurrentUri,
                                        breadcrumbs = uiState.breadcrumbs,
                                        entries = uiState.entries,
                                        myProjects = uiState.myProjects,
                                        recentWorkspaces = prefs.recentWorkspaces,
                                        hasAllFilesAccess = uiState.hasAllFilesAccess,
                                        isAppPrivateRoot = uiState.isAppPrivateRoot,
                                        defaultProjectsRootPath = uiState.defaultProjectsRootPath,
                                        multiSelectMode = uiState.multiSelectMode,
                                        selectedIds = uiState.selectedIds,
                                        clipboard = uiState.clipboard,
                                        pendingConflictNames = uiState.pendingConflictNames,
                                        showHidden = prefs.showHiddenFiles,
                                        confirmDelete = prefs.confirmDelete,
                                        externalNewProjectTrigger = newProjectTrigger,
                                        onPickSafFolder = { treePicker.launch(null) },
                                        onOpenWorkspaceUri = { viewModel.openWorkspaceFolder(it) },
                                        onCloseWorkspace = viewModel::closeWorkspace,
                                        onCreateProject = { name, tpl ->
                                            viewModel.createNewProject(name, tpl, openStarter = true)
                                            if (tpl != dev.cscode.core.ProjectTemplate.BLANK) {
                                                showFullPreview = false
                                                route = CSRoute.EDITOR
                                            }
                                        },
                                        onTogglePinRecent = viewModel::togglePinRecent,
                                        onRemoveRecent = viewModel::removeRecent,
                                        onGrantAllFilesAccess = {
                                            StandardStorageProvider.openAllFilesAccessSettings(this@MainActivity)
                                        },
                                        onToggleHidden = viewModel::toggleShowHidden,
                                        onNavigateUp = { viewModel.navigateExplorerUp() },
                                        onNavigateToBreadcrumb = viewModel::navigateToBreadcrumb,
                                        onNavigateIntoDir = viewModel::navigateIntoDir,
                                        onRefresh = { viewModel.refreshWorkspace() },
                                        onOpenFile = { entry ->
                                            viewModel.openFile(entry.uriString)
                                            showFullPreview = false
                                            route = if (entry.fileClass == FileClass.EXTENSION_PKG) CSRoute.EXTENSIONS else CSRoute.EDITOR
                                        },
                                        onLivePreviewFile = { entry ->
                                            viewModel.openFile(entry.uriString, setActive = true)
                                            showFullPreview = true
                                            route = CSRoute.EDITOR
                                        },
                                        onShareFile = { entry ->
                                            ShareHelper.openWithOrShare(this@MainActivity, entry.uriString, entry.name)
                                                .onFailure { viewModel.showToast("Share failed: ${it.message}") }
                                        },
                                        onDuplicateEntry = viewModel::duplicateEntry,
                                        onSetMultiSelect = viewModel::setMultiSelectMode,
                                        onToggleSelect = viewModel::toggleSelect,
                                        onClearSelection = viewModel::clearSelection,
                                        onCut = { targets -> viewModel.setClipboard(isCut = true, explicitTargets = targets) },
                                        onCopy = { targets -> viewModel.setClipboard(isCut = false, explicitTargets = targets) },
                                        onPaste = viewModel::requestPasteClipboard,
                                        onResolveConflict = viewModel::resolvePasteConflict,
                                        onCreate = { rawPath, isDir, openAfter ->
                                            viewModel.createItem(rawPath, isDir, openAfter)
                                            if (!isDir && openAfter) {
                                                showFullPreview = false
                                                route = CSRoute.EDITOR
                                            }
                                        },
                                        onRename = viewModel::renameEntry,
                                        onDelete = viewModel::deleteEntries,
                                    )
                                    CSRoute.EXTENSIONS -> ExtensionsScreen(
                                        installed = uiState.installedExtensions,
                                        rejectedLog = uiState.inspectedExtensions,
                                        pendingConsent = uiState.pendingConsentExt,
                                        wasmAvailable = viewModel.isWamrAvailable,
                                        wasmExecutionEnabled = prefs.wasmExecutionEnabled,
                                        hasBundledDemo = viewModel.hasBundledDemoExt,
                                        memoryCapMb = prefs.wasmMemoryCapMb,
                                        fuelMillions = prefs.wasmFuelMillions,
                                        selfTestResult = uiState.selfTestResult,
                                        onPickCsext = {
                                            csextPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                        },
                                        onInstallDemo = viewModel::installBundledDemoExtension,
                                        onRunSelfTest = viewModel::runSandboxSelfTest,
                                        onToggleEnabled = viewModel::requestToggleExtension,
                                        onApproveConsent = viewModel::approveAndEnableExtension,
                                        onDismissConsent = viewModel::dismissConsentDialog,
                                        onReload = viewModel::reloadExtension,
                                        onUninstall = viewModel::uninstallExtension,
                                        onProbeApi = viewModel::probeExtensionApi,
                                        onRunCommand = { ext, cmd ->
                                            viewModel.runExtensionCommand(ext, cmd)
                                            route = CSRoute.EDITOR
                                        },
                                    )
                                    CSRoute.SETTINGS -> SettingsScreen(
                                        prefs = prefs,
                                        hasAllFilesAccess = uiState.hasAllFilesAccess,
                                        defaultProjectsRootPath = uiState.defaultProjectsRootPath,
                                        selfTestResult = uiState.selfTestResult,
                                        onGrantAllFilesAccess = {
                                            StandardStorageProvider.openAllFilesAccessSettings(this@MainActivity)
                                        },
                                        onSetTheme = viewModel::setTheme,
                                        onSetFollowSystem = viewModel::setFollowSystem,
                                        onSetGlass = viewModel::setGlassIntensity,
                                        onSetBackdropMotion = viewModel::setBackdropMotion,
                                        onSetRespectBattery = viewModel::setRespectBatterySaver,
                                        onSetScrim = viewModel::setAmbientScrim,
                                        onPickWallpaper = { wallpaperPicker.launch(arrayOf("image/*")) },
                                        onClearWallpaper = { viewModel.setWallpaperUri(null) },
                                        onSetFontSize = viewModel::setFontSize,
                                        onSetFontFamily = viewModel::setFontFamily,
                                        onSetLineSpacing = viewModel::setLineSpacing,
                                        onSetTabSize = viewModel::setTabSize,
                                        onSetInsertSpaces = viewModel::setInsertSpaces,
                                        onSetWordWrap = viewModel::setWordWrap,
                                        onSetLineNumbers = viewModel::setShowLineNumbers,
                                        onSetAutoSave = viewModel::setAutoSave,
                                        onSetDefaultEol = viewModel::setDefaultLineEnding,
                                        onSetFormatOnSave = viewModel::setFormatOnSave,
                                        onSetBracketHighlight = viewModel::setBracketHighlight,
                                        onSetAutoComplete = viewModel::setAutoCompleteEnabled,
                                        onSetAccessoryBar = viewModel::setShowAccessoryBar,
                                        onSetAccessoryKeyOrder = viewModel::setAccessoryKeyOrder,
                                        onResetAccessoryKeys = viewModel::resetAccessoryKeyOrder,
                                        onSetShowHidden = viewModel::toggleShowHidden,
                                        onSetRespectGitignore = viewModel::setRespectGitignore,
                                        onSetConfirmDelete = viewModel::setConfirmDelete,
                                        onPickFolder = { treePicker.launch(null) },
                                        onSwitchFolder = { uri ->
                                            viewModel.switchActiveTree(uri)
                                            route = CSRoute.EXPLORER
                                        },
                                        onRevokeFolder = { uri -> viewModel.revokeTree(this@MainActivity, uri) },
                                        onSetWasmEnabled = viewModel::setWasmEnabled,
                                        onSetWasmLimits = viewModel::setWasmLimits,
                                        onRunSelfTest = viewModel::runSandboxSelfTest,
                                        onReplayOnboarding = { viewModel.setOnboardingCompleted(false) },
                                    )
                                }
                            }
                        }

                        CommandPaletteOverlay(
                            visible = paletteVisible,
                            commands = commands,
                            onDismiss = { paletteVisible = false },
                        )
                    }

                    uiState.statusMessage?.let { msg ->
                        val p = LocalCSPalette.current
                        val t = LocalGlassTokens.current
                        val h = LocalHazeState.current
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 44.dp, start = 24.dp, end = 24.dp)
                                .liquidGlass(GlassTier.ELEVATED, h, p, t, cornerRadius = 999.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = msg,
                                color = p.text,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            event.keyCode == KeyEvent.KEYCODE_P &&
            event.isCtrlPressed &&
            event.isShiftPressed
        ) {
            paletteOpenCallback?.invoke()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_VIEW || action == Intent.ACTION_EDIT) {
            val uri = intent.data ?: return
            viewModel.openFile(uri.toString(), setActive = true)
        }
    }
}
