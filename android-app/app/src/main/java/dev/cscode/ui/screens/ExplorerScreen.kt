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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import dev.cscode.core.ClipboardState
import dev.cscode.core.ConflictPolicy
import dev.cscode.core.FileClass
import dev.cscode.core.WorkspaceEntry
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.liquidGlass
import dev.cscode.ui.theme.liquidGlassCard

@Composable
fun ExplorerScreen(
    activeTreeUri: String?,
    entries: List<WorkspaceEntry>,
    selectedIds: Set<String>,
    clipboard: ClipboardState?,
    pendingConflictNames: List<String>,
    showHidden: Boolean,
    confirmDelete: Boolean,
    onPickFolder: () -> Unit,
    onToggleHidden: () -> Unit,
    onCollapseAll: () -> Unit,
    onRefresh: () -> Unit,
    onToggleExpandDir: (WorkspaceEntry) -> Unit,
    onOpenFile: (WorkspaceEntry) -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onResolveConflict: (ConflictPolicy?) -> Unit,
    onCreate: (String, Boolean) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current

    var createDirMode by remember { mutableStateOf<Boolean?>(null) }
    var createName by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameField by remember { mutableStateOf(TextFieldValue("")) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 22.dp)
            .padding(10.dp),
    ) {
        // Explorer action toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpChip("Open SAF", accent = true, onClick = onPickFolder)
            if (activeTreeUri != null) {
                ExpChip("+File") { createName = ""; createDirMode = false }
                ExpChip("+Dir") { createName = ""; createDirMode = true }
                ExpChip(if (showHidden) "Hide ." else "Show .", accent = showHidden, onClick = onToggleHidden)
                ExpChip("Collapse", onClick = onCollapseAll)
                ExpChip("Refresh", onClick = onRefresh)
            }
        }

        // Sticky Cut / Copy / Paste / Rename / Delete clipboard bar
        if (selectedIds.isNotEmpty() || clipboard != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accentSoft)
                    .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (selectedIds.isNotEmpty()) "${selectedIds.size} selected" else "${if (clipboard!!.isCut) "CUT" else "COPY"} (${clipboard.uris.size})",
                    color = palette.text,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (selectedIds.isNotEmpty()) {
                        ExpChip("Cut", onClick = onCut)
                        ExpChip("Copy", onClick = onCopy)
                        if (selectedIds.size == 1) {
                            ExpChip("Rename") {
                                val target = entries.firstOrNull { it.uriString in selectedIds }
                                if (target != null) {
                                    val dot = target.name.lastIndexOf('.')
                                    val stemEnd = if (dot > 0) dot else target.name.length
                                    renameField = TextFieldValue(
                                        text = target.name,
                                        selection = TextRange(0, stemEnd),
                                    )
                                    showRenameDialog = true
                                }
                            }
                        }
                        ExpChip("Del", accent = true) {
                            if (confirmDelete) showDeleteConfirm = true else onDelete()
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
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No workspace folder open", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Tap Open SAF above to grant persistent folder access.", color = palette.textMuted, fontSize = 11.5.sp)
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (entry.depth * 14).dp)
                            .liquidGlassCard(palette, tokens, cornerRadius = 12.dp)
                            .clickable {
                                if (entry.isDirectory) onToggleExpandDir(entry) else onOpenFile(entry)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onToggleSelect(entry.uriString) },
                            colors = CheckboxDefaults.colors(checkedColor = palette.accent),
                        )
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
                                .padding(vertical = 2.dp),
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
                            text = if (entry.isDirectory) "-" else formatBytes(entry.sizeBytes),
                            color = palette.textMuted,
                            fontSize = 9.5.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }

    createDirMode?.let { isDir ->
        AlertDialog(
            onDismissRequest = { createDirMode = null },
            title = { Text(if (isDir) "New Folder" else "New File") },
            text = {
                OutlinedTextField(
                    value = createName,
                    onValueChange = { createName = it },
                    singleLine = true,
                    placeholder = { Text(if (isDir) "folder_name" else "index.html") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (createName.isNotBlank()) onCreate(createName, isDir)
                    createDirMode = null
                }) { Text("Create", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { createDirMode = null }) { Text("Cancel") }
            },
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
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
                    if (renameField.text.isNotBlank()) onRename(renameField.text)
                    showRenameDialog = false
                }) { Text("Rename", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${selectedIds.size} item(s)?") },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete()
                    showDeleteConfirm = false
                }) { Text("Delete", color = palette.danger) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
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
private fun ExpChip(label: String, accent: Boolean = false, onClick: () -> Unit) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (accent) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, if (accent) palette.accent else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = if (accent) palette.accent else palette.text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "${bytes} B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KiB"
    else -> "${bytes / (1024L * 1024L)} MiB"
}
