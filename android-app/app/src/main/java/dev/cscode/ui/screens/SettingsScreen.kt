package dev.cscode.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.cscode.BuildConfig
import dev.cscode.core.LineEnding
import dev.cscode.core.LineSpacingPreset
import dev.cscode.core.SandboxSelfTestResult
import dev.cscode.data.ALL_ACCESSORY_KEYS
import dev.cscode.data.DEFAULT_ACCESSORY_KEY_IDS
import dev.cscode.data.UiPreferences
import dev.cscode.ui.theme.GlassIntensity
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.ThemeRegistry
import dev.cscode.ui.theme.liquidGlass
import dev.cscode.ui.theme.liquidGlassCard

@Composable
fun SettingsScreen(
    prefs: UiPreferences,
    hasAllFilesAccess: Boolean,
    defaultProjectsRootPath: String,
    selfTestResult: SandboxSelfTestResult?,
    onGrantAllFilesAccess: () -> Unit,
    onSetTheme: (String) -> Unit,
    onSetFollowSystem: (Boolean) -> Unit,
    onSetGlass: (GlassIntensity) -> Unit,
    onSetBackdropMotion: (Boolean) -> Unit,
    onSetRespectBattery: (Boolean) -> Unit,
    onSetScrim: (Float) -> Unit,
    onPickWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
    onSetFontSize: (Int) -> Unit,
    onSetFontFamily: (String) -> Unit,
    onSetLineSpacing: (LineSpacingPreset) -> Unit,
    onSetTabSize: (Int) -> Unit,
    onSetInsertSpaces: (Boolean) -> Unit,
    onSetWordWrap: (Boolean) -> Unit,
    onSetLineNumbers: (Boolean) -> Unit,
    onSetAutoSave: (Boolean) -> Unit,
    onSetDefaultEol: (LineEnding) -> Unit,
    onSetFormatOnSave: (Boolean) -> Unit,
    onSetBracketHighlight: (Boolean) -> Unit,
    onSetAutoComplete: (Boolean) -> Unit,
    onSetAccessoryBar: (Boolean) -> Unit,
    onSetAccessoryKeyOrder: (List<String>) -> Unit,
    onResetAccessoryKeys: () -> Unit,
    onSetShowHidden: () -> Unit,
    onSetRespectGitignore: (Boolean) -> Unit,
    onSetConfirmDelete: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onSwitchFolder: (String) -> Unit,
    onRevokeFolder: (String) -> Unit,
    onSetWasmEnabled: (Boolean) -> Unit,
    onSetWasmLimits: (Int, Int) -> Unit,
    onRunSelfTest: () -> Unit,
    onReplayOnboarding: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    var showLicenses by remember { mutableStateOf(false) }
    var showAccessoryEditor by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 22.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "hdr_1", contentType = "heading") {
            SectionTitle("1. Appearance & Crimson Liquid Glass")
        }
        item(key = "glass_row", contentType = "row") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassCard(palette, tokens)
                    .padding(12.dp),
            ) {
                Text("Glass Intensity", color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text("Off = Reduced Transparency / Performance Mode", color = palette.textMuted, fontSize = 10.5.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassIntensity.entries.forEach { preset ->
                        ChoicePill(
                            label = preset.label,
                            active = prefs.glassIntensity == preset,
                            onClick = { onSetGlass(preset) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Ambient Scrim (${(prefs.ambientScrim * 100).toInt()}%)",
                    color = palette.textMuted,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Slider(
                    value = prefs.ambientScrim,
                    onValueChange = onSetScrim,
                    valueRange = 0f..0.65f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoicePill("Pick Local Wallpaper", active = false, onClick = onPickWallpaper)
                    if (prefs.wallpaperUri != null) {
                        ChoicePill("Clear Wallpaper", active = true, onClick = onClearWallpaper)
                    }
                }
            }
        }
        item(key = "follow_sys", contentType = "switch") {
            SwitchRow("Follow System", "CS Dark / Crimson Light", prefs.followSystem, onSetFollowSystem)
        }
        item(key = "backdrop_motion", contentType = "switch") {
            SwitchRow("Backdrop Motion", "Off by default — stops idle GPU blur churn", prefs.backdropMotion, onSetBackdropMotion)
        }
        item(key = "battery_save", contentType = "switch") {
            SwitchRow("Respect Battery Saver", "Auto-pause ambient pool drift", prefs.respectBatterySaver, onSetRespectBattery)
        }
        item(key = "theme_grid", contentType = "themes") {
            // Bounded 2-column non-scrolling grid inside LazyColumn (zero nested scroll crash!)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ThemeRegistry.all.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pair.forEach { t ->
                            val active = !prefs.followSystem && prefs.themeId == t.id
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.7f))
                                    .border(1.dp, if (active) palette.accent else palette.border, RoundedCornerShape(12.dp))
                                    .clickable { onSetFollowSystem(false); onSetTheme(t.id) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(t.bg)
                                        .border(1.dp, t.accent, RoundedCornerShape(5.dp)),
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = t.name,
                                    color = palette.text,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item(key = "hdr_2", contentType = "heading") { SectionTitle("2. Editor") }
        item(key = "font_size", contentType = "row") {
            Column(
                modifier = Modifier.fillMaxWidth().liquidGlassCard(palette, tokens).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Font Size", color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("Opaque high-contrast code canvas", color = palette.textMuted, fontSize = 10.5.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChoicePill("-", active = false) { onSetFontSize(prefs.fontSizeSp - 1) }
                        Text("${prefs.fontSizeSp}", color = palette.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        ChoicePill("+", active = false) { onSetFontSize(prefs.fontSizeSp + 1) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Font Family", color = palette.textMuted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        ChoicePill("JetBrains Mono", active = prefs.fontFamily == "jetbrains") { onSetFontFamily("jetbrains") }
                        ChoicePill("System Mono", active = prefs.fontFamily != "jetbrains") { onSetFontFamily("monospace") }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Line Spacing", color = palette.textMuted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        LineSpacingPreset.entries.forEach { preset ->
                            ChoicePill(preset.label, active = prefs.lineSpacingPreset == preset) { onSetLineSpacing(preset) }
                        }
                    }
                }
            }
        }
        item(key = "tab_size", contentType = "row") {
            Row(
                modifier = Modifier.fillMaxWidth().liquidGlassCard(palette, tokens).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Tab Size & EOL", color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    ChoicePill("2", active = prefs.tabSize == 2) { onSetTabSize(2) }
                    ChoicePill("4", active = prefs.tabSize == 4) { onSetTabSize(4) }
                    ChoicePill("LF", active = prefs.defaultLineEnding == LineEnding.LF) { onSetDefaultEol(LineEnding.LF) }
                    ChoicePill("CRLF", active = prefs.defaultLineEnding == LineEnding.CRLF) { onSetDefaultEol(LineEnding.CRLF) }
                }
            }
        }
        item(key = "sw_spaces", contentType = "switch") { SwitchRow("Insert Spaces", "Use spaces instead of tabs", prefs.insertSpaces, onSetInsertSpaces) }
        item(key = "sw_wrap", contentType = "switch") { SwitchRow("Word Wrap", "Soft-wrap long lines", prefs.wordWrap, onSetWordWrap) }
        item(key = "sw_ln", contentType = "switch") { SwitchRow("Show Line Numbers", "Gutter numbering", prefs.showLineNumbers, onSetLineNumbers) }
        item(key = "sw_autosave", contentType = "switch") { SwitchRow("Auto-Save", "Save after 1.2s idle", prefs.autoSave, onSetAutoSave) }
        item(key = "sw_fmt", contentType = "switch") { SwitchRow("Format on Save", "Uses enabled .csext formatter or built-in JSON formatter", prefs.formatOnSave, onSetFormatOnSave) }
        item(key = "sw_brk", contentType = "switch") { SwitchRow("Bracket Pair Highlight", "Highlight matched delimiters", prefs.bracketHighlight, onSetBracketHighlight) }
        item(key = "sw_ac", contentType = "switch") { SwitchRow("Code Completion / Hints", "Offline snippets, tags, APIs & file identifiers", prefs.autoCompleteEnabled, onSetAutoComplete) }
        item(key = "sw_acc", contentType = "switch") { SwitchRow("Accessory Bar", "Floating glass keys above keyboard", prefs.showAccessoryBar, onSetAccessoryBar) }
        item(key = "acc_customize", contentType = "row") {
            Row(
                modifier = Modifier.fillMaxWidth().liquidGlassCard(palette, tokens).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Accessory Keys Order", color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("${prefs.accessoryKeyOrder.size} of ${ALL_ACCESSORY_KEYS.size} enabled", color = palette.textMuted, fontSize = 10.sp)
                }
                ChoicePill("Customize", active = false) { showAccessoryEditor = true }
            }
        }

        item(key = "hdr_3", contentType = "heading") { SectionTitle("3. Workspace & Files") }
        item(key = "all_files_access", contentType = "row") {
            Row(
                modifier = Modifier.fillMaxWidth().liquidGlassCard(palette, tokens).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "All Files Access (Direct POSIX)",
                        color = palette.text,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (hasAllFilesAccess) "Granted · $defaultProjectsRootPath" else "Optional · Using app-private fallback",
                        color = if (hasAllFilesAccess) palette.success else palette.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ChoicePill(if (hasAllFilesAccess) "Manage" else "Grant", active = !hasAllFilesAccess, onClick = onGrantAllFilesAccess)
            }
        }
        item(key = "sw_hid", contentType = "switch") { SwitchRow("Show Hidden Files", "Include dotfiles in Explorer", prefs.showHiddenFiles) { onSetShowHidden() } }
        item(key = "sw_gi", contentType = "switch") { SwitchRow("Respect .gitignore", "Skip ignored files in core search", prefs.respectGitignore, onSetRespectGitignore) }
        item(key = "sw_del", contentType = "switch") { SwitchRow("Confirm Before Delete", "Prompt before removing files", prefs.confirmDelete, onSetConfirmDelete) }
        item(key = "saf_list", contentType = "row") {
            Column(modifier = Modifier.fillMaxWidth().liquidGlassCard(palette, tokens).padding(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("SAF Persisted Folders (${prefs.persistedTreeUris.size})", color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    ChoicePill("Add Folder", active = true, onClick = onPickFolder)
                }
                Spacer(Modifier.height(6.dp))
                if (prefs.persistedTreeUris.isEmpty()) {
                    Text("None saved yet.", color = palette.textMuted, fontSize = 10.5.sp)
                } else {
                    prefs.persistedTreeUris.forEach { uri ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = uri.substringAfterLast("%2F").ifBlank { uri },
                                color = if (uri == prefs.activeTreeUri) palette.accent else palette.textMuted,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).clickable { onSwitchFolder(uri) },
                            )
                            ChoicePill("Revoke", active = false) { onRevokeFolder(uri) }
                        }
                    }
                }
            }
        }

        item(key = "hdr_4", contentType = "heading") { SectionTitle("4. Extensions & Security") }
        item(key = "sw_wasm", contentType = "switch") {
            SwitchRow("Enable WASM Extensions", "Sandboxed WAMR-2.4.6 interpreter (no FS/net/shell)", prefs.wasmExecutionEnabled, onSetWasmEnabled)
        }
        item(key = "wasm_limits", contentType = "row") {
            Column(modifier = Modifier.fillMaxWidth().liquidGlassCard(palette, tokens).padding(12.dp)) {
                Text("Sandbox Limit Preset", color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text("Memory cap (64/128/256 pages) & instruction budget", color = palette.textMuted, fontSize = 10.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    ChoicePill("4M / 2M", active = prefs.wasmMemoryCapMb == 4) { onSetWasmLimits(4, 2) }
                    ChoicePill("8M / 5M", active = prefs.wasmMemoryCapMb == 8) { onSetWasmLimits(8, 5) }
                    ChoicePill("16M / 10M", active = prefs.wasmMemoryCapMb == 16) { onSetWasmLimits(16, 10) }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selfTestResult?.summary ?: "Test bundled JSON Tools WASM on device",
                        color = when {
                            selfTestResult == null -> palette.textMuted
                            selfTestResult.ok -> palette.success
                            else -> palette.danger
                        },
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                    )
                    ChoicePill("Run Self-Test", active = true, onClick = onRunSelfTest)
                }
            }
        }

        item(key = "hdr_5", contentType = "heading") { SectionTitle("5. About & Maintenance") }
        item(key = "about_card", contentType = "row") {
            Column(modifier = Modifier.fillMaxWidth().liquidGlassCard(palette, tokens).padding(12.dp)) {
                Text("Crimson Studio Code", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · dev.cscode · Launcher: CS Code",
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = "100% FOSS · github.com/Thunder2700c/CS-Code",
                    color = palette.textMuted,
                    fontSize = 10.5.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoicePill("Open-Source Licenses", active = false) { showLicenses = true }
                    ChoicePill("Replay Onboarding", active = true, onClick = onReplayOnboarding)
                }
            }
        }
    }

    if (showLicenses) {
        LicensesDialog(onDismiss = { showLicenses = false })
    }

    if (showAccessoryEditor) {
        AccessoryBarCustomizeDialog(
            currentOrder = prefs.accessoryKeyOrder,
            onSave = {
                onSetAccessoryKeyOrder(it)
                showAccessoryEditor = false
            },
            onReset = {
                onResetAccessoryKeys()
                showAccessoryEditor = false
            },
            onDismiss = { showAccessoryEditor = false },
        )
    }
}

@Composable
private fun AccessoryBarCustomizeDialog(
    currentOrder: List<String>,
    onSave: (List<String>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    val allById = remember { ALL_ACCESSORY_KEYS.associateBy { it.id } }
    var working by remember {
        mutableStateOf(
            currentOrder.filter { it in allById } +
                DEFAULT_ACCESSORY_KEY_IDS.filterNot { it in currentOrder },
        )
    }
    var enabled by remember { mutableStateOf(currentOrder.toSet()) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .liquidGlass(GlassTier.ELEVATED, hazeState, palette, tokens, cornerRadius = 24.dp)
                .padding(16.dp),
        ) {
            Text("Customize Accessory Bar", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Toggle or reorder keys. First 5 stay pinned left.", color = palette.textMuted, fontSize = 10.sp)
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                working.forEachIndexed { idx, id ->
                    val def = allById[id] ?: return@forEachIndexed
                    val isOn = id in enabled
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isOn,
                                onCheckedChange = { chk ->
                                    enabled = if (chk) enabled + id else enabled - id
                                },
                                colors = CheckboxDefaults.colors(checkedColor = palette.accent),
                            )
                            Text(
                                text = def.label,
                                color = palette.text,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (idx > 0) {
                                ChoicePill("Up", active = false) {
                                    val m = working.toMutableList()
                                    val t = m[idx - 1]; m[idx - 1] = m[idx]; m[idx] = t
                                    working = m
                                }
                            }
                            if (idx < working.lastIndex) {
                                ChoicePill("Dn", active = false) {
                                    val m = working.toMutableList()
                                    val t = m[idx + 1]; m[idx + 1] = m[idx]; m[idx] = t
                                    working = m
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onReset) { Text("Reset Default", color = palette.secondary, fontSize = 11.sp) }
                Row {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onSave(working.filter { it in enabled }) }) {
                        Text("Save", color = palette.accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val palette = LocalCSPalette.current
    Text(
        text = text.uppercase(),
        color = palette.textMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassCard(palette, tokens)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = palette.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.textMuted, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = palette.onAccent, checkedTrackColor = palette.accent),
        )
    }
}

@Composable
private fun ChoicePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, if (active) palette.accent else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = if (active) palette.accent else palette.text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
        )
    }
}
