package dev.cscode.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cscode.core.ConsoleLevel
import dev.cscode.core.ConsoleLogEntry
import dev.cscode.core.DraftConflict
import dev.cscode.core.JsonDiagnostic
import dev.cscode.core.OpenTab
import dev.cscode.core.PanelHeightPreset
import dev.cscode.core.RecentFile
import dev.cscode.core.RecentWorkspace
import dev.cscode.core.SearchMatch
import dev.cscode.core.SearchPage
import dev.cscode.core.WorkspaceEntry
import dev.cscode.data.UiPreferences
import dev.cscode.data.WorkspaceRepository
import dev.cscode.ui.components.CodeEditorSurface
import dev.cscode.ui.components.EditorHandle
import dev.cscode.ui.components.GlassAccessoryBar
import dev.cscode.ui.components.GlassStatusPill
import dev.cscode.ui.components.PreviewPane
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.liquidGlass

enum class PanelTab(val label: String) {
    PROBLEMS("Problems"),
    SEARCH("Search"),
    CONSOLE("Console"),
    PREVIEW("Preview"),
}

@Composable
fun WorkbenchScreen(
    tabs: List<OpenTab>,
    activeTabUri: String?,
    workspaceRootUri: String?,
    workspaceQuickFiles: List<WorkspaceEntry>,
    recentWorkspaces: List<RecentWorkspace>,
    recentFiles: List<RecentFile>,
    indexHtmlUri: String?,
    repo: WorkspaceRepository,
    jsonDiag: JsonDiagnostic?,
    pendingJump: Pair<Int, Int>?,
    pendingDraftConflict: DraftConflict?,
    onJumpConsumed: () -> Unit,
    onResolveDraftConflict: (Boolean) -> Unit,
    searchQuery: String,
    searchRegex: Boolean,
    searchCaseSensitive: Boolean,
    searchPage: SearchPage?,
    searchOffset: Int,
    isSearching: Boolean,
    consoleLogs: List<ConsoleLogEntry>,
    prefs: UiPreferences,
    coreLinked: Boolean,
    externalPanelRequest: Pair<PanelTab, Long>?,
    externalFindTrigger: Long,
    externalJumpTrigger: Long,
    externalSaveDialogTrigger: Long,
    showFullPreview: Boolean,
    panelExpanded: Boolean,
    onSetShowFullPreview: (Boolean) -> Unit,
    onSetPanelExpanded: (Boolean) -> Unit,
    onSetPanelHeightPreset: (PanelHeightPreset) -> Unit,
    bindTextProvider: ((() -> String?)?) -> Unit,
    onSyncBeforePreview: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseOthers: (String) -> Unit,
    onCloseSaved: () -> Unit,
    onNewUntitled: () -> Unit,
    onNewProjectClick: () -> Unit,
    onOpenWorkspaceUri: (String) -> Unit,
    onOpenQuickFile: (String) -> Unit,
    onContentDirty: (String) -> Unit,
    onCursorChanged: (Int, Int) -> Unit,
    onFormatJson: () -> Unit,
    onSave: () -> Unit,
    onSaveUntitled: (String, String) -> Unit,
    onSetUntitledLanguage: (String, String) -> Unit,
    onPickSafForSave: () -> Unit,
    onToggleEol: () -> Unit,
    onOpenExplorer: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearchRegex: () -> Unit,
    onToggleSearchCase: () -> Unit,
    onRunSearch: (Int) -> Unit,
    onCancelSearch: () -> Unit,
    onOpenSearchMatch: (SearchMatch) -> Unit,
    onConsoleLog: (ConsoleLevel, String, String) -> Unit,
    onClearConsole: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    val handle = remember { EditorHandle() }

    DisposableEffect(handle) {
        bindTextProvider { handle.getTextSnapshot() }
        onDispose { bindTextProvider(null) }
    }

    var activePanel by remember { mutableStateOf(PanelTab.PROBLEMS) }
    var consoleFilter by remember { mutableStateOf<ConsoleLevel?>(null) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var findRegex by remember { mutableStateOf(false) }
    var findCaseSensitive by remember { mutableStateOf(false) }
    var findError by remember { mutableStateOf<String?>(null) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }
    var tabMenuUri by remember { mutableStateOf<String?>(null) }
    var saveAsUntitledTab by remember { mutableStateOf<OpenTab?>(null) }
    var saveAsInput by remember { mutableStateOf("") }

    LaunchedEffect(externalPanelRequest) {
        if (externalPanelRequest != null) {
            activePanel = externalPanelRequest.first
            if (externalPanelRequest.first == PanelTab.PREVIEW) onSyncBeforePreview()
            onSetPanelExpanded(true)
        }
    }
    LaunchedEffect(externalFindTrigger) {
        if (externalFindTrigger > 0L) showFindBar = true
    }
    LaunchedEffect(externalJumpTrigger) {
        if (externalJumpTrigger > 0L) {
            jumpInput = ((tabs.firstOrNull { it.uriString == activeTabUri }?.cursorLine ?: 0) + 1).toString()
            showJumpDialog = true
        }
    }
    LaunchedEffect(externalSaveDialogTrigger) {
        if (externalSaveDialogTrigger > 0L) {
            val active = tabs.firstOrNull { it.uriString == activeTabUri && it.isUntitled }
            if (active != null) {
                saveAsInput = "${active.title.lowercase()}.txt"
                saveAsUntitledTab = active
            }
        }
    }

    val activeTab = tabs.firstOrNull { it.uriString == activeTabUri }
    val errCount = if (jsonDiag != null && !jsonDiag.ok) 1 else 0
    val isPreviewableActive = activeTab?.languageLabel == "HTML" || activeTab?.languageLabel == "MD"

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Floating glass tab strip + quick Save/Preview/Find/Ln/+ actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .liquidGlass(GlassTier.THIN, hazeState, palette, tokens, cornerRadius = 999.dp)
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected = tab.uriString == activeTabUri
                    Box {
                        Row(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.45f))
                                .border(
                                    width = 1.dp,
                                    color = if (selected) palette.accent else palette.border.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .clickable {
                                    if (selected) tabMenuUri = tab.uriString else onSelectTab(tab.uriString)
                                }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (tab.isModified) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent),
                                )
                            }
                            Text(
                                text = tab.title,
                                color = if (selected) palette.text else palette.textMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "x",
                                color = palette.textMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onCloseTab(tab.uriString) }
                                    .padding(horizontal = 3.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = tabMenuUri == tab.uriString,
                            onDismissRequest = { tabMenuUri = null },
                        ) {
                            DropdownMenuItem(text = { Text("Close Tab") }, onClick = { tabMenuUri = null; onCloseTab(tab.uriString) })
                            DropdownMenuItem(text = { Text("Close Others") }, onClick = { tabMenuUri = null; onCloseOthers(tab.uriString) })
                            DropdownMenuItem(text = { Text("Close Saved") }, onClick = { tabMenuUri = null; onCloseSaved() })
                        }
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            MiniGlassPill("+", isAccent = tabs.isEmpty(), onClick = onNewUntitled)
            if (activeTab != null) {
                Spacer(Modifier.width(3.dp))
                if (activeTab.languageLabel == "JSON") {
                    MiniGlassPill("Fmt", onClick = onFormatJson)
                    Spacer(Modifier.width(3.dp))
                }
                if (isPreviewableActive) {
                    MiniGlassPill(if (showFullPreview) "Code" else "Play", isAccent = showFullPreview) {
                        if (!showFullPreview) onSyncBeforePreview()
                        onSetShowFullPreview(!showFullPreview)
                    }
                    Spacer(Modifier.width(3.dp))
                }
                MiniGlassPill("Save", isAccent = activeTab.isModified || activeTab.isUntitled) {
                    if (activeTab.isUntitled) {
                        saveAsInput = "${activeTab.title.lowercase()}.txt"
                        saveAsUntitledTab = activeTab
                    } else {
                        onSave()
                    }
                }
                Spacer(Modifier.width(3.dp))
                MiniGlassPill("Find") { showFindBar = !showFindBar }
                Spacer(Modifier.width(3.dp))
                MiniGlassPill("Ln") {
                    jumpInput = (activeTab.cursorLine + 1).toString()
                    showJumpDialog = true
                }
            }
        }

        // In-file Find & Replace bar (with both .* regex and Aa case-sensitive toggles + inline regex error)
        if (showFindBar && activeTab != null && !showFullPreview) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 16.dp)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = {
                            findQuery = it
                            findError = handle.search(it, caseSensitive = findCaseSensitive, isRegex = findRegex)
                        },
                        placeholder = { Text("Find", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    MiniGlassPill(".*", isAccent = findRegex) {
                        findRegex = !findRegex
                        findError = handle.search(findQuery, caseSensitive = findCaseSensitive, isRegex = findRegex)
                    }
                    MiniGlassPill("Aa", isAccent = findCaseSensitive) {
                        findCaseSensitive = !findCaseSensitive
                        findError = handle.search(findQuery, caseSensitive = findCaseSensitive, isRegex = findRegex)
                    }
                    MiniGlassPill("<") { handle.prevMatch() }
                    MiniGlassPill(">") { handle.nextMatch() }
                }
                if (findError != null) {
                    Text(
                        text = findError!!,
                        color = palette.danger,
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = replaceQuery,
                        onValueChange = { replaceQuery = it },
                        placeholder = { Text("Replace", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    MiniGlassPill("One") { handle.replaceCurrent(replaceQuery) }
                    MiniGlassPill("All") { handle.replaceAll(replaceQuery) }
                    MiniGlassPill("Done") { handle.stopSearch(); findError = null; showFindBar = false }
                }
            }
        }

        // Sacred high-contrast code canvas (or expanded preview / smart empty card)
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val maxPanelDp = (maxHeight * 0.48f).coerceAtLeast(112.dp)
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        showFullPreview -> {
                            PreviewPane(
                                activeTab = activeTab,
                                workspaceRootUri = workspaceRootUri,
                                repo = repo,
                                indexHtmlUri = indexHtmlUri,
                                isExpanded = true,
                                onToggleExpand = { onSetShowFullPreview(false) },
                                onOpenIndexHtml = { uri -> onOpenQuickFile(uri) },
                                onConsoleLog = onConsoleLog,
                            )
                        }
                        activeTab == null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 20.dp)
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "Crimson Studio Code",
                                    color = palette.text,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (workspaceRootUri != null) {
                                        "Workspace active: ${repo.folderDisplayName(workspaceRootUri)}"
                                    } else {
                                        "Start editing immediately or create a project."
                                    },
                                    color = palette.textMuted,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MiniGlassPill("New File (Untitled)", isAccent = true, onClick = onNewUntitled)
                                    MiniGlassPill("New Project", onClick = onNewProjectClick)
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MiniGlassPill("Browse Files", onClick = onOpenExplorer)
                                    if (indexHtmlUri != null) {
                                        MiniGlassPill("Preview index.html", isAccent = true) {
                                            onOpenQuickFile(indexHtmlUri)
                                            onSetShowFullPreview(true)
                                        }
                                    }
                                }
                                if (recentFiles.isNotEmpty()) {
                                    Spacer(Modifier.height(14.dp))
                                    Text("RECENT FILES", color = palette.textMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        recentFiles.take(8).forEach { f ->
                                            MiniGlassPill(f.displayName) { onOpenQuickFile(f.uriString) }
                                        }
                                    }
                                }
                                if (workspaceQuickFiles.isNotEmpty()) {
                                    Spacer(Modifier.height(12.dp))
                                    Text("QUICK OPEN", color = palette.textMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        workspaceQuickFiles.forEach { f ->
                                            MiniGlassPill(f.name) { onOpenQuickFile(f.uriString) }
                                        }
                                    }
                                } else if (recentWorkspaces.isNotEmpty()) {
                                    Spacer(Modifier.height(12.dp))
                                    Text("RECENT PROJECTS", color = palette.textMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        recentWorkspaces.take(5).forEach { r ->
                                            MiniGlassPill(r.displayName) { onOpenWorkspaceUri(r.uriString) }
                                        }
                                    }
                                }
                            }
                        }
                        activeTab.isReadOnlyBinary -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 20.dp)
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("Binary / Archive File", color = palette.warning, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "${activeTab.title} is skipped safely so the editor stays responsive.",
                                    color = palette.textMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        else -> {
                            CodeEditorSurface(
                                tabKey = activeTab.uriString,
                                languageLabel = activeTab.languageLabel,
                                text = activeTab.content,
                                externalRevision = activeTab.externalRevision,
                                fontSizeSp = prefs.fontSizeSp,
                                fontFamily = prefs.fontFamily,
                                lineSpacingMultiplier = prefs.lineSpacingPreset.multiplier,
                                tabSize = prefs.tabSize,
                                insertSpaces = prefs.insertSpaces,
                                wordWrap = prefs.wordWrap,
                                showLineNumbers = prefs.showLineNumbers,
                                bracketHighlight = prefs.bracketHighlight,
                                autoCompleteEnabled = prefs.autoCompleteEnabled,
                                createIdentifiers = !activeTab.isLargeFileGuard,
                                diagnostic = jsonDiag,
                                pendingJump = pendingJump,
                                onJumpConsumed = onJumpConsumed,
                                handle = handle,
                                onContentDirty = onContentDirty,
                                onCursorChanged = onCursorChanged,
                                onHighlightError = { err ->
                                    onConsoleLog(ConsoleLevel.ERROR, err, "TextMate")
                                },
                            )
                        }
                    }
                }

                // Collapsible glass bottom panel with persisted C/N/T height preset
                if (!showFullPreview) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 18.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PanelTab.entries.forEach { pt ->
                                val active = activePanel == pt && panelExpanded
                                val label = when {
                                    pt == PanelTab.PROBLEMS && errCount > 0 -> "Problems ($errCount)"
                                    pt == PanelTab.CONSOLE && consoleLogs.isNotEmpty() -> "Console (${consoleLogs.size})"
                                    pt == PanelTab.SEARCH && (searchPage?.totalMatches ?: 0) > 0 -> "Search (${searchPage!!.totalMatches})"
                                    else -> pt.label
                                }
                                Text(
                                    text = label,
                                    color = if (active) palette.accent else palette.textMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (active) palette.accentSoft else palette.surface.copy(alpha = 0f))
                                        .clickable {
                                            if (pt == PanelTab.PREVIEW) onSyncBeforePreview()
                                            if (activePanel == pt) onSetPanelExpanded(!panelExpanded) else {
                                                activePanel = pt
                                                onSetPanelExpanded(true)
                                            }
                                        }
                                        .padding(horizontal = 7.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (panelExpanded) {
                                Text(
                                    text = prefs.panelHeightPreset.shortLabel,
                                    color = palette.secondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            val values = PanelHeightPreset.entries
                                            val next = values[(values.indexOf(prefs.panelHeightPreset) + 1) % values.size]
                                            onSetPanelHeightPreset(next)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = if (panelExpanded) "-" else "+",
                                color = palette.textMuted,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .clickable { onSetPanelExpanded(!panelExpanded) }
                                    .padding(horizontal = 6.dp),
                            )
                        }
                        if (panelExpanded) {
                            val baseHeight = if (activePanel == PanelTab.PREVIEW) {
                                (prefs.panelHeightPreset.heightDp + 36).dp
                            } else {
                                prefs.panelHeightPreset.heightDp.dp
                            }
                            val panelHeight = baseHeight.coerceAtMost(maxPanelDp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(panelHeight)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                when (activePanel) {
                                    PanelTab.PROBLEMS -> {
                                        when {
                                            activeTab == null -> Text("No active file.", color = palette.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                            activeTab.isLargeFileGuard && activeTab.languageLabel == "JSON" -> Text("Large file (>512 KiB): live JSON checks paused to keep scrolling smooth.", color = palette.warning, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                                            activeTab.languageLabel != "JSON" -> Text("No built-in diagnostics for ${activeTab.languageLabel}.", color = palette.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                            jsonDiag == null -> Text("Checking JSON...", color = palette.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                            jsonDiag.ok -> Text("OK — 0 JSON syntax errors.", color = palette.success, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                            else -> Text(
                                                text = "${activeTab.title}:${jsonDiag.line}:${jsonDiag.column}  ${jsonDiag.message}",
                                                color = palette.danger,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.clickable { handle.jumpToLine(jsonDiag.line, jsonDiag.column) },
                                            )
                                        }
                                    }

                                    PanelTab.SEARCH -> {
                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxSize()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                OutlinedTextField(
                                                    value = searchQuery,
                                                    onValueChange = onSearchQueryChange,
                                                    singleLine = true,
                                                    placeholder = { Text("Workspace query...", fontSize = 10.5.sp) },
                                                    modifier = Modifier.weight(1f),
                                                )
                                                MiniGlassPill(".*", isAccent = searchRegex, onClick = onToggleSearchRegex)
                                                MiniGlassPill("Aa", isAccent = searchCaseSensitive, onClick = onToggleSearchCase)
                                                if (isSearching) {
                                                    MiniGlassPill("Stop", isAccent = true, onClick = onCancelSearch)
                                                } else {
                                                    MiniGlassPill("Go", isAccent = true) { onRunSearch(0) }
                                                }
                                            }
                                            if (searchPage?.error != null) {
                                                Text(
                                                    text = "[${searchPage.backend}] ${searchPage.error}",
                                                    color = palette.warning,
                                                    fontSize = 10.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                )
                                            } else {
                                                if (searchPage != null) {
                                                    Text(
                                                        text = "${searchPage.totalMatches} match(es) · ${searchPage.backend}",
                                                        color = palette.textMuted,
                                                        fontSize = 9.5.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                    )
                                                }
                                                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                                    val itemsList = searchPage?.items.orEmpty()
                                                    items(
                                                        items = itemsList,
                                                        key = { "${it.path}:${it.line}:${it.column}" },
                                                        contentType = { "search_hit" },
                                                    ) { hit ->
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable { onOpenSearchMatch(hit) }
                                                                .padding(vertical = 3.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                        ) {
                                                            Text(
                                                                text = "${hit.path}:${hit.line}:${hit.column}  ${hit.preview}",
                                                                color = palette.text,
                                                                fontSize = 10.sp,
                                                                fontFamily = FontFamily.Monospace,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                }
                                                if ((searchPage?.totalMatches ?: 0) > 50) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        if (searchOffset > 0) {
                                                            MiniGlassPill("Prev") { onRunSearch((searchOffset - 50).coerceAtLeast(0)) }
                                                        }
                                                        if (searchOffset + 50 < (searchPage?.totalMatches ?: 0)) {
                                                            MiniGlassPill("Next") { onRunSearch(searchOffset + 50) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    PanelTab.CONSOLE -> {
                                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                MiniGlassPill("All", isAccent = consoleFilter == null) { consoleFilter = null }
                                                MiniGlassPill("Log", isAccent = consoleFilter == ConsoleLevel.LOG) { consoleFilter = ConsoleLevel.LOG }
                                                MiniGlassPill("Warn", isAccent = consoleFilter == ConsoleLevel.WARN) { consoleFilter = ConsoleLevel.WARN }
                                                MiniGlassPill("Err", isAccent = consoleFilter == ConsoleLevel.ERROR) { consoleFilter = ConsoleLevel.ERROR }
                                                Spacer(Modifier.weight(1f))
                                                MiniGlassPill("Clear", onClick = onClearConsole)
                                            }
                                            val filteredLogs = if (consoleFilter == null) consoleLogs else consoleLogs.filter { it.level == consoleFilter }
                                            if (filteredLogs.isEmpty()) {
                                                Text("No console logs yet.", color = palette.textMuted, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                                            } else {
                                                LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                                    items(filteredLogs, key = { it.id }, contentType = { "console_row" }) { row ->
                                                        val col = when (row.level) {
                                                            ConsoleLevel.ERROR -> palette.danger
                                                            ConsoleLevel.WARN -> palette.warning
                                                            ConsoleLevel.INFO -> palette.secondary
                                                            ConsoleLevel.LOG -> palette.text
                                                        }
                                                        Text(
                                                            text = "[${row.timestamp} ${row.level.label}] ${row.message} (${row.source})",
                                                            color = col,
                                                            fontSize = 10.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.padding(vertical = 2.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    PanelTab.PREVIEW -> {
                                        PreviewPane(
                                            activeTab = activeTab,
                                            workspaceRootUri = workspaceRootUri,
                                            repo = repo,
                                            indexHtmlUri = indexHtmlUri,
                                            isExpanded = false,
                                            onToggleExpand = {
                                                onSyncBeforePreview()
                                                onSetShowFullPreview(true)
                                            },
                                            onOpenIndexHtml = { uri -> onOpenQuickFile(uri) },
                                            onConsoleLog = onConsoleLog,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (prefs.showAccessoryBar && activeTab != null && !activeTab.isReadOnlyBinary && !showFullPreview) {
            GlassAccessoryBar(
                enabledKeyIds = prefs.accessoryKeyOrder,
                onInsert = { handle.insertText(it) },
                onArrow = { handle.move(it) },
                onUndo = { handle.undo() },
                onRedo = { handle.redo() },
            )
        }

        GlassStatusPill(
            line = activeTab?.cursorLine ?: 0,
            col = activeTab?.cursorColumn ?: 0,
            eolLabel = activeTab?.lineEnding?.label ?: prefs.defaultLineEnding.label,
            languageLabel = activeTab?.languageLabel ?: "TEXT",
            errorCount = errCount,
            coreLinked = coreLinked,
            modifier = Modifier
                .padding(bottom = 6.dp)
                .clickable { onToggleEol() },
        )
    }

    pendingDraftConflict?.let { conflict ->
        AlertDialog(
            onDismissRequest = { onResolveDraftConflict(false) },
            title = { Text("Draft Recovery Conflict") },
            text = {
                Text(
                    text = "'${conflict.title}' changed on disk while CS Code was closed. Recover your unsaved draft or keep the newer disk file?",
                    fontSize = 12.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { onResolveDraftConflict(true) }) {
                    Text("Recover Draft", color = palette.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { onResolveDraftConflict(false) }) {
                    Text("Keep Disk File")
                }
            },
        )
    }

    if (showJumpDialog) {
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Jump to Line") },
            text = {
                OutlinedTextField(
                    value = jumpInput,
                    onValueChange = { jumpInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    label = { Text("1-based line number") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    jumpInput.toIntOrNull()?.let { handle.jumpToLine(it) }
                    showJumpDialog = false
                }) { Text("Go", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
            },
        )
    }

    saveAsUntitledTab?.let { utab ->
        AlertDialog(
            onDismissRequest = { saveAsUntitledTab = null },
            title = { Text("Save ${utab.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = saveAsInput,
                        onValueChange = { saveAsInput = it },
                        singleLine = true,
                        label = { Text("File name or relative path") },
                        placeholder = { Text("index.html or demo/index.html") },
                    )
                    Text(
                        text = "Parent folders are created automatically inside the active folder.",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                    )
                    Text("Syntax mode (before save):", color = palette.textMuted, fontSize = 10.sp)
                    val curLang = tabs.firstOrNull { it.uriString == utab.uriString }?.languageLabel ?: utab.languageLabel
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("TEXT", "HTML", "CSS", "JS", "JSON", "MD", "PY", "BLOOD").forEach { lang ->
                            MiniGlassPill(lang, isAccent = curLang == lang) {
                                onSetUntitledLanguage(utab.uriString, lang)
                            }
                        }
                    }
                    TextButton(onClick = {
                        saveAsUntitledTab = null
                        onPickSafForSave()
                    }) { Text("Choose Folder via System SAF", color = palette.secondary, fontSize = 11.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (saveAsInput.isNotBlank()) {
                        onSaveUntitled(utab.uriString, saveAsInput)
                        saveAsUntitledTab = null
                    }
                }) { Text("Save", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { saveAsUntitledTab = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun MiniGlassPill(
    label: String,
    isAccent: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .height(26.dp)
            .clip(shape)
            .background(if (isAccent) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, if (isAccent) palette.accent else palette.border.copy(alpha = 0.55f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (isAccent) palette.accent else palette.text,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
