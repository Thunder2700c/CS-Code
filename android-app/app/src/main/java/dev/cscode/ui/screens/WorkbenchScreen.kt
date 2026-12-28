package dev.cscode.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import dev.cscode.core.JsonDiagnostic
import dev.cscode.core.OpenTab
import dev.cscode.core.SearchMatch
import dev.cscode.core.SearchPage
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
    repo: WorkspaceRepository,
    jsonDiag: JsonDiagnostic?,
    pendingJump: Pair<Int, Int>?,
    onJumpConsumed: () -> Unit,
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
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseOthers: (String) -> Unit,
    onCloseSaved: () -> Unit,
    onContentChanged: (String) -> Unit,
    onCursorChanged: (Int, Int) -> Unit,
    onFormatJson: () -> Unit,
    onSave: () -> Unit,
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

    var activePanel by remember { mutableStateOf(PanelTab.PROBLEMS) }
    var panelCollapsed by remember { mutableStateOf(false) }
    var consoleFilter by remember { mutableStateOf<ConsoleLevel?>(null) }
    var showFullPreview by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var findRegex by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }
    var tabMenuUri by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalPanelRequest) {
        if (externalPanelRequest != null) {
            activePanel = externalPanelRequest.first
            panelCollapsed = false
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

    val activeTab = tabs.firstOrNull { it.uriString == activeTabUri }
    val errCount = if (jsonDiag != null && !jsonDiag.ok) 1 else 0

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Floating glass tab strip + quick actions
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
                if (tabs.isEmpty()) {
                    Text(
                        text = "No open tabs — tap Files",
                        color = palette.textMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                } else {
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
                                DropdownMenuItem(
                                    text = { Text("Close Tab") },
                                    onClick = { tabMenuUri = null; onCloseTab(tab.uriString) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Close Others") },
                                    onClick = { tabMenuUri = null; onCloseOthers(tab.uriString) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Close Saved") },
                                    onClick = { tabMenuUri = null; onCloseSaved() },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            if (activeTab?.languageLabel == "JSON") {
                MiniGlassPill("Fmt", isAccent = true, onClick = onFormatJson)
                Spacer(Modifier.width(3.dp))
            }
            if (activeTab?.languageLabel == "HTML" || activeTab?.languageLabel == "MD") {
                MiniGlassPill(if (showFullPreview) "Code" else "View", isAccent = showFullPreview) {
                    showFullPreview = !showFullPreview
                }
                Spacer(Modifier.width(3.dp))
            }
            MiniGlassPill("Find") { showFindBar = !showFindBar }
            Spacer(Modifier.width(3.dp))
            MiniGlassPill("Ln") {
                jumpInput = ((activeTab?.cursorLine ?: 0) + 1).toString()
                showJumpDialog = true
            }
        }

        // In-file Find & Replace bar (wired to sora-editor EditorSearcher)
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = {
                            findQuery = it
                            handle.search(it, caseSensitive = false, isRegex = findRegex)
                        },
                        placeholder = { Text("Find", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    MiniGlassPill(if (findRegex) ".*" else "Aa") {
                        findRegex = !findRegex
                        handle.search(findQuery, caseSensitive = false, isRegex = findRegex)
                    }
                    MiniGlassPill("<") { handle.prevMatch() }
                    MiniGlassPill(">") { handle.nextMatch() }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    MiniGlassPill("Done") { handle.stopSearch(); showFindBar = false }
                }
            }
        }

        // Sacred high-contrast code canvas (or full offline preview toggle for HTML/MD)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                showFullPreview && activeTab != null -> {
                    PreviewPane(
                        activeTab = activeTab,
                        workspaceRootUri = workspaceRootUri,
                        repo = repo,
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
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Open a folder in Explorer or hand off a file from CrimsonFS to begin editing.",
                            color = palette.textMuted,
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        MiniGlassPill("Open Explorer", isAccent = true, onClick = onOpenExplorer)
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
                        fontSizeSp = prefs.fontSizeSp,
                        fontFamily = prefs.fontFamily,
                        tabSize = prefs.tabSize,
                        insertSpaces = prefs.insertSpaces,
                        wordWrap = prefs.wordWrap,
                        showLineNumbers = prefs.showLineNumbers,
                        bracketHighlight = prefs.bracketHighlight,
                        diagnostic = jsonDiag,
                        pendingJump = pendingJump,
                        onJumpConsumed = onJumpConsumed,
                        handle = handle,
                        onTextChanged = onContentChanged,
                        onCursorChanged = onCursorChanged,
                    )
                }
            }
        }

        // Collapsible glass bottom panel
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
                    val active = activePanel == pt && !panelCollapsed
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
                                if (activePanel == pt) panelCollapsed = !panelCollapsed else {
                                    activePanel = pt
                                    panelCollapsed = false
                                }
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (panelCollapsed) "+" else "-",
                    color = palette.textMuted,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clickable { panelCollapsed = !panelCollapsed }
                        .padding(horizontal = 8.dp),
                )
            }
            if (!panelCollapsed) {
                val panelHeight = if (activePanel == PanelTab.PREVIEW) 180.dp else 132.dp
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
                                onConsoleLog = onConsoleLog,
                            )
                        }
                    }
                }
            }
        }

        if (prefs.showAccessoryBar && !showFullPreview) {
            GlassAccessoryBar(
                onInsert = { handle.insertText(it) },
                onArrow = { handle.move(it) },
                onUndo = { handle.undo() },
                onRedo = { handle.redo() },
                onSave = onSave,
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
            .padding(horizontal = 8.dp),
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
