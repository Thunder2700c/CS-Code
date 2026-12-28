package dev.cscode.ui.screens

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.cscode.core.ClipboardState
import dev.cscode.core.ConflictPolicy
import dev.cscode.core.FileClass
import dev.cscode.core.ProjectTemplate
import dev.cscode.core.RecentWorkspace
import dev.cscode.core.WorkspaceEntry
import dev.cscode.data.StandardStorageProvider
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.liquidGlass
import dev.cscode.ui.theme.liquidGlassCard
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExplorerScreen(
    activeTreeUri: String?,
    explorerCurrentUri: String?,
    breadcrumbs: List<Pair<String, String>>,
    entries: List<WorkspaceEntry>,
    myProjects: List<WorkspaceEntry>,
    recentWorkspaces: List<RecentWorkspace>,
    hasAllFilesAccess: Boolean,
    isAppPrivateRoot: Boolean,
    defaultProjectsRootPath: String,
    multiSelectMode: Boolean,
    selectedIds: Set<String>,
    clipboard: ClipboardState?,
    pendingConflictNames: List<String>,
    showHidden: Boolean,
    confirmDelete: Boolean,
    externalNewProjectTrigger: Long,
    onPickSafFolder: () -> Unit,
    onOpenWorkspaceUri: (String) -> Unit,
    onCloseWorkspace: () -> Unit,
    onCreateProject: (String, ProjectTemplate) -> Unit,
    onTogglePinRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onGrantAllFilesAccess: () -> Unit,
    onToggleHidden: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateToBreadcrumb: (String) -> Unit,
    onNavigateIntoDir: (WorkspaceEntry) -> Unit,
    onRefresh: () -> Unit,
    onOpenFile: (WorkspaceEntry) -> Unit,
    onLivePreviewFile: (WorkspaceEntry) -> Unit,
    onShareFile: (WorkspaceEntry) -> Unit,
    onDuplicateEntry: (WorkspaceEntry) -> Unit,
    onSetMultiSelect: (Boolean) -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onCut: (List<WorkspaceEntry>?) -> Unit,
    onCopy: (List<WorkspaceEntry>?) -> Unit,
    onPaste: () -> Unit,
    onResolveConflict: (ConflictPolicy?) -> Unit,
    onCreate: (String, Boolean, Boolean) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current

    var showOpenDialog by remember { mutableStateOf(false) }
    var showDeviceBrowser by remember { mutableStateOf(false) }
    var deviceBrowsePath by remember { mutableStateOf(StandardStorageProvider.sharedStorageRoot().absolutePath) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var projectNameInput by remember { mutableStateOf("") }
    var projectTemplate by remember { mutableStateOf(ProjectTemplate.WEB_STARTER) }

    var createDirMode by remember { mutableStateOf<Boolean?>(null) }
    var createName by remember { mutableStateOf("") }
    var openAfterCreate by remember { mutableStateOf(true) }

    var menuEntryId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<WorkspaceEntry?>(null) }
    var renameField by remember { mutableStateOf(TextFieldValue("")) }
    var deleteTargets by remember { mutableStateOf<List<String>?>(null) }

    androidx.compose.runtime.LaunchedEffect(externalNewProjectTrigger) {
        if (externalNewProjectTrigger > 0L) {
            projectNameInput = ""
            showNewProjectDialog = true
        }
    }

    val canGoUp = activeTreeUri != null && explorerCurrentUri != null && explorerCurrentUri != activeTreeUri

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 22.dp)
            .padding(10.dp),
    ) {
        // Tidy 2-row compact toolbar — zero mid-word clipping on 360-412dp phone widths!
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpChip("Open", accent = true, modifier = Modifier.weight(1f)) { showOpenDialog = true }
            ExpChip("+Proj", modifier = Modifier.weight(1f)) {
                projectNameInput = ""
                showNewProjectDialog = true
            }
            ExpChip("+File", modifier = Modifier.weight(1f)) {
                createName = ""
                openAfterCreate = true
                createDirMode = false
            }
            ExpChip("+Dir", modifier = Modifier.weight(1f)) {
                createName = ""
                createDirMode = true
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpChip(
                label = if (canGoUp) "Up" else "Root",
                accent = canGoUp,
                modifier = Modifier.weight(1f),
            ) { if (canGoUp) onNavigateUp() }
            ExpChip(
                label = if (showHidden) "Hide ." else "Show .",
                accent = showHidden,
                modifier = Modifier.weight(1f),
                onClick = onToggleHidden,
            )
            ExpChip(
                label = if (multiSelectMode) "Done" else "Select",
                accent = multiSelectMode,
                modifier = Modifier.weight(1f),
            ) { onSetMultiSelect(!multiSelectMode) }
            ExpChip("Refresh", modifier = Modifier.weight(1f), onClick = onRefresh)
        }

        // Clickable path breadcrumb bar (CrimsonFS-style)
        if (breadcrumbs.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceRaised.copy(alpha = 0.6f))
                    .border(1.dp, palette.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                breadcrumbs.forEachIndexed { idx, (label, uri) ->
                    val isLast = idx == breadcrumbs.lastIndex
                    Text(
                        text = label,
                        color = if (isLast) palette.accent else palette.textMuted,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onNavigateToBreadcrumb(uri) }
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                    if (!isLast) {
                        Text("/", color = palette.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        // Non-blocking notice when using app-private Projects Root (cleared on uninstall)
        if (isAppPrivateRoot && !hasAllFilesAccess && activeTreeUri != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.warning.copy(alpha = 0.12f))
                    .border(1.dp, palette.warning.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "App-private storage (cleared on uninstall).",
                    color = palette.text,
                    fontSize = 9.5.sp,
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                )
                Text(
                    text = "Grant Access",
                    color = palette.accent,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onGrantAllFilesAccess)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        // Sticky Cut / Copy / Paste / Rename / Delete clipboard bar (shown in multi-select or clipboard active)
        if (selectedIds.isNotEmpty() || clipboard != null) {
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accentSoft)
                    .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (selectedIds.isNotEmpty()) "${selectedIds.size} sel" else "${if (clipboard!!.isCut) "CUT" else "COPY"} (${clipboard.uris.size})",
                    color = palette.text,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (selectedIds.isNotEmpty()) {
                        ExpChip("Cut") { onCut(null) }
                        ExpChip("Copy") { onCopy(null) }
                        if (selectedIds.size == 1) {
                            ExpChip("Rename") {
                                val target = entries.firstOrNull { it.uriString in selectedIds }
                                if (target != null) {
                                    renameTarget = target
                                    val dot = target.name.lastIndexOf('.')
                                    val stemEnd = if (!target.isDirectory && dot > 0) dot else target.name.length
                                    renameField = TextFieldValue(target.name, TextRange(0, stemEnd))
                                }
                            }
                        }
                        ExpChip("Del", accent = true) {
                            val list = selectedIds.toList()
                            if (confirmDelete) deleteTargets = list else onDelete(list)
                        }
                        ExpChip("Clear", onClick = onClearSelection)
                    }
                    if (clipboard != null) {
                        ExpChip("Paste", accent = true, onClick = onPaste)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (activeTreeUri == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No folder open", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpChip("Open Project", accent = true) { showOpenDialog = true }
                        ExpChip("+ New Project") {
                            projectNameInput = ""
                            showNewProjectDialog = true
                        }
                    }
                }
            }
        } else if (entries.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Folder is empty", color = palette.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExpChip("+ New File", accent = true) { createName = ""; openAfterCreate = true; createDirMode = false }
                        ExpChip("+ New Folder") { createName = ""; createDirMode = true }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(
                    items = entries,
                    key = { it.id },
                    contentType = { if (it.isDirectory) "dir" else "file" },
                ) { entry ->
                    val checked = entry.uriString in selectedIds
                    val isPreviewable = !entry.isDirectory && isPreviewableName(entry.name)
                    Box {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidGlassCard(palette, tokens, cornerRadius = 12.dp)
                                .combinedClickable(
                                    onClick = {
                                        if (multiSelectMode) {
                                            onToggleSelect(entry.uriString)
                                        } else if (entry.isDirectory) {
                                            onNavigateIntoDir(entry)
                                        } else {
                                            onOpenFile(entry)
                                        }
                                    },
                                    onLongClick = { menuEntryId = entry.id },
                                )
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (multiSelectMode) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggleSelect(entry.uriString) },
                                    colors = CheckboxDefaults.colors(checkedColor = palette.accent),
                                )
                            }
                            val badge = when {
                                entry.isDirectory -> "DIR"
                                entry.fileClass == FileClass.EXTENSION_PKG -> "EXT"
                                entry.fileClass == FileClass.ARCHIVE -> "ZIP"
                                entry.fileClass == FileClass.BINARY -> "BIN"
                                else -> entry.name.substringAfterLast('.', "TXT").uppercase().take(4)
                            }
                            Box(
                                modifier = Modifier
                                    .width(38.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (entry.fileClass == FileClass.EXTENSION_PKG) palette.accentSoft else palette.surfaceRaised)
                                    .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                                    .padding(vertical = 3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = badge,
                                    color = if (entry.isDirectory) palette.secondary else if (entry.fileClass == FileClass.EXTENSION_PKG) palette.accent else palette.textMuted,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = entry.name,
                                color = if (entry.isHidden) palette.textMuted else palette.text,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = when {
                                    entry.isDirectory && entry.childCount == 0 -> "Empty >"
                                    entry.isDirectory && entry.childCount == 1 -> "1 item >"
                                    entry.isDirectory && entry.childCount > 1 -> "${entry.childCount} items >"
                                    entry.isDirectory -> "Folder >"
                                    else -> formatBytes(entry.sizeBytes)
                                },
                                color = palette.textMuted,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(end = 4.dp),
                            )
                            // Wrap Menu + `⋮` inside their own Box so DropdownMenu anchors on the RIGHT edge!
                            Box {
                                Text(
                                    text = "⋮",
                                    color = palette.textMuted,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { menuEntryId = entry.id }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                DropdownMenu(
                                    expanded = menuEntryId == entry.id,
                                    onDismissRequest = { menuEntryId = null },
                                ) {
                                    if (isPreviewable) {
                                        DropdownMenuItem(
                                            text = { Text("Live Preview", color = palette.accent, fontWeight = FontWeight.Bold) },
                                            onClick = { menuEntryId = null; onLivePreviewFile(entry) },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (entry.isDirectory) "Open Folder" else "Open") },
                                        onClick = {
                                            menuEntryId = null
                                            if (entry.isDirectory) onNavigateIntoDir(entry) else onOpenFile(entry)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        onClick = {
                                            menuEntryId = null
                                            renameTarget = entry
                                            val dot = entry.name.lastIndexOf('.')
                                            val stemEnd = if (!entry.isDirectory && dot > 0) dot else entry.name.length
                                            renameField = TextFieldValue(entry.name, TextRange(0, stemEnd))
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Duplicate") },
                                        onClick = { menuEntryId = null; onDuplicateEntry(entry) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Copy") },
                                        onClick = { menuEntryId = null; onCopy(listOf(entry)) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Cut") },
                                        onClick = { menuEntryId = null; onCut(listOf(entry)) },
                                    )
                                    if (!entry.isDirectory) {
                                        DropdownMenuItem(
                                            text = { Text("Open With / Share") },
                                            onClick = { menuEntryId = null; onShareFile(entry) },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Select Multiple") },
                                        onClick = {
                                            menuEntryId = null
                                            onSetMultiSelect(true)
                                            onToggleSelect(entry.uriString)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = palette.danger) },
                                        onClick = {
                                            menuEntryId = null
                                            val list = listOf(entry.uriString)
                                            if (confirmDelete) deleteTargets = list else onDelete(list)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Clean 3-option Open Folder / Project dialog (My Projects / Device Storage / System SAF)
    if (showOpenDialog) {
        Dialog(onDismissRequest = { showOpenDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .liquidGlass(GlassTier.ELEVATED, hazeState, palette, tokens, cornerRadius = 24.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Open Folder / Project", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "1. My Projects ($defaultProjectsRootPath)",
                    color = palette.accent,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExpChip("+ New Project", accent = true) {
                        showOpenDialog = false
                        projectNameInput = ""
                        showNewProjectDialog = true
                    }
                    ExpChip("Open Root") {
                        showOpenDialog = false
                        onOpenWorkspaceUri(Uri.fromFile(File(defaultProjectsRootPath)).toString())
                    }
                }
                if (myProjects.isNotEmpty()) {
                    LazyColumn(modifier = Modifier.heightIn(max = 120.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(myProjects, key = { it.id }) { proj ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlassCard(palette, tokens, cornerRadius = 10.dp)
                                    .clickable { showOpenDialog = false; onOpenWorkspaceUri(proj.uriString) }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(proj.name, color = palette.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                Text("${proj.childCount} item(s)", color = palette.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }

                // Option 2: Direct POSIX Device Storage
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassCard(palette, tokens, cornerRadius = 12.dp)
                        .clickable {
                            showOpenDialog = false
                            if (hasAllFilesAccess) {
                                deviceBrowsePath = StandardStorageProvider.sharedStorageRoot().absolutePath
                                showDeviceBrowser = true
                            } else {
                                onGrantAllFilesAccess()
                            }
                        }
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("2. Device Storage (POSIX)", color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (hasAllFilesAccess) "Browse shared storage with zero SAF popups" else "Tap to grant All Files Access (one-time)",
                            color = palette.textMuted,
                            fontSize = 10.sp,
                        )
                    }
                    Text(">", color = palette.accent, fontFamily = FontFamily.Monospace)
                }

                // Option 3: System SAF fallback
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassCard(palette, tokens, cornerRadius = 12.dp)
                        .clickable { showOpenDialog = false; onPickSafFolder() }
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("3. System Picker (SAF)", color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Optional fallback for SD cards / cloud docs", color = palette.textMuted, fontSize = 10.sp)
                    }
                    Text(">", color = palette.textMuted, fontFamily = FontFamily.Monospace)
                }

                if (recentWorkspaces.isNotEmpty()) {
                    Text("RECENT", color = palette.textMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    LazyColumn(modifier = Modifier.heightIn(max = 110.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        items(recentWorkspaces, key = { it.uriString }) { r ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = (if (r.isPinned) "[*] " else "") + r.displayName,
                                    color = if (r.uriString == activeTreeUri) palette.accent else palette.text,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f).clickable { showOpenDialog = false; onOpenWorkspaceUri(r.uriString) },
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    ExpChip(if (r.isPinned) "Unpin" else "Pin") { onTogglePinRecent(r.uriString) }
                                    ExpChip("x") { onRemoveRecent(r.uriString) }
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (activeTreeUri != null) {
                        TextButton(onClick = { showOpenDialog = false; onCloseWorkspace() }) {
                            Text("Close Folder", color = palette.danger)
                        }
                    } else Spacer(Modifier.width(1.dp))
                    TextButton(onClick = { showOpenDialog = false }) { Text("Close", color = palette.accent) }
                }
            }
        }
    }

    // Direct POSIX Device Storage folder browser
    if (showDeviceBrowser) {
        val (dirs, errMsg) = remember(deviceBrowsePath) {
            StandardStorageProvider.listDirectDirectories(deviceBrowsePath)
        }
        Dialog(onDismissRequest = { showDeviceBrowser = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .liquidGlass(GlassTier.ELEVATED, hazeState, palette, tokens, cornerRadius = 24.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Device Storage", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(deviceBrowsePath, color = palette.textMuted, fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, maxLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val parent = File(deviceBrowsePath).parentFile
                    if (parent != null && deviceBrowsePath != StandardStorageProvider.sharedStorageRoot().absolutePath) {
                        ExpChip("Up") { deviceBrowsePath = parent.absolutePath }
                    }
                    ExpChip("Use This Folder", accent = true) {
                        showDeviceBrowser = false
                        onOpenWorkspaceUri(Uri.fromFile(File(deviceBrowsePath)).toString())
                    }
                }
                if (errMsg != null) {
                    Text(errMsg, color = palette.warning, fontSize = 11.sp)
                } else {
                    LazyColumn(modifier = Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(dirs, key = { it.absolutePath }) { d ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlassCard(palette, tokens, cornerRadius = 10.dp)
                                    .clickable { deviceBrowsePath = d.absolutePath }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(d.name, color = palette.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                Text(">", color = palette.textMuted, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { showDeviceBrowser = false }) { Text("Cancel") }
                }
            }
        }
    }

    // New Project dialog with 3 templates
    if (showNewProjectDialog) {
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            title = { Text("New Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = projectNameInput,
                        onValueChange = { projectNameInput = it },
                        singleLine = true,
                        placeholder = { Text("my-web-app") },
                        label = { Text("Folder name") },
                    )
                    ProjectTemplate.entries.forEach { tpl ->
                        val active = projectTemplate == tpl
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.6f))
                                .border(1.dp, if (active) palette.accent else palette.border, RoundedCornerShape(10.dp))
                                .clickable { projectTemplate = tpl }
                                .padding(8.dp),
                        ) {
                            Column {
                                Text(tpl.label, color = if (active) palette.accent else palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(tpl.subtitle, color = palette.textMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (projectNameInput.isNotBlank()) {
                        onCreateProject(projectNameInput, projectTemplate)
                        showNewProjectDialog = false
                    }
                }) { Text("Create Project", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showNewProjectDialog = false }) { Text("Cancel") }
            },
        )
    }

    createDirMode?.let { isDir ->
        AlertDialog(
            onDismissRequest = { createDirMode = null },
            title = { Text(if (isDir) "New Folder" else "New File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = createName,
                        onValueChange = { createName = it },
                        singleLine = true,
                        placeholder = { Text(if (isDir) "components/nav" else "pages/index.html") },
                    )
                    Text(
                        text = "Tip: paths like pages/sub.html auto-create parent folders.",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                    )
                    if (!isDir) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { openAfterCreate = !openAfterCreate },
                        ) {
                            Checkbox(checked = openAfterCreate, onCheckedChange = { openAfterCreate = it })
                            Text("Open in Editor immediately", fontSize = 11.5.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (createName.isNotBlank()) onCreate(createName, isDir, openAfterCreate)
                    createDirMode = null
                }) { Text("Create", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { createDirMode = null }) { Text("Cancel") }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = renameField,
                    onValueChange = { renameField = it },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameField.text.isNotBlank()) onRename(target.uriString, renameField.text)
                    renameTarget = null
                }) { Text("Rename", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    deleteTargets?.let { list ->
        AlertDialog(
            onDismissRequest = { deleteTargets = null },
            title = { Text("Delete ${list.size} item(s)?") },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(list)
                    deleteTargets = null
                }) { Text("Delete", color = palette.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = null }) { Text("Cancel") }
            },
        )
    }

    if (pendingConflictNames.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { onResolveConflict(null) },
            title = { Text("Name Conflict (${pendingConflictNames.size})") },
            text = {
                Text(
                    "Already exists: ${pendingConflictNames.take(3).joinToString(", ")}" +
                        if (pendingConflictNames.size > 3) " ..." else "",
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onResolveConflict(ConflictPolicy.KEEP_BOTH) }) {
                        Text("Keep Both", color = palette.secondary)
                    }
                    TextButton(onClick = { onResolveConflict(ConflictPolicy.SKIP) }) {
                        Text("Skip", color = palette.textMuted)
                    }
                    TextButton(onClick = { onResolveConflict(ConflictPolicy.OVERWRITE) }) {
                        Text("Overwrite", color = palette.accent)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { onResolveConflict(null) }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ExpChip(
    label: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (accent) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, if (accent) palette.accent else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (accent) palette.accent else palette.text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

private fun isPreviewableName(name: String): Boolean {
    val lower = name.lowercase()
    return lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".md") || lower.endsWith(".markdown")
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "${bytes} B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KiB"
    else -> "${bytes / (1024L * 1024L)} MiB"
}
