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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.cscode.core.ExtCommandSpec
import dev.cscode.core.ExtensionSummary
import dev.cscode.core.InstalledExtension
import dev.cscode.core.SandboxSelfTestResult
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.liquidGlass
import dev.cscode.ui.theme.liquidGlassCard

@Composable
fun ExtensionsScreen(
    installed: List<InstalledExtension>,
    rejectedLog: List<ExtensionSummary>,
    pendingConsent: InstalledExtension?,
    wasmAvailable: Boolean,
    wasmExecutionEnabled: Boolean,
    hasBundledDemo: Boolean,
    memoryCapMb: Int,
    fuelMillions: Int,
    selfTestResult: SandboxSelfTestResult?,
    onPickCsext: () -> Unit,
    onInstallDemo: () -> Unit,
    onRunSelfTest: () -> Unit,
    onToggleEnabled: (InstalledExtension, Boolean) -> Unit,
    onApproveConsent: (InstalledExtension) -> Unit,
    onDismissConsent: () -> Unit,
    onReload: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onProbeApi: (InstalledExtension) -> Unit,
    onRunCommand: (InstalledExtension, ExtCommandSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    var inspectTarget by remember { mutableStateOf<InstalledExtension?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 22.dp)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Extensions (.csext)", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Cap ${memoryCapMb} MiB (${memoryCapMb * 16}p) / ${fuelMillions}M instr",
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Button(
                onClick = onPickCsext,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                shape = RoundedCornerShape(999.dp),
            ) {
                Text("Install .csext", color = palette.onAccent, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))

        val bannerColor = when {
            !wasmAvailable -> palette.warning
            !wasmExecutionEnabled -> palette.warning
            else -> palette.success
        }
        val bannerText = when {
            !wasmAvailable -> "WAMR-2.4.6 runtime not linked in this build. Blood manifest/zip validation remains active."
            !wasmExecutionEnabled -> "WASM extension execution is disabled in Settings. Cached instances are evicted."
            else -> "WAMR-2.4.6 sandbox active: classic interpreter, no WASI/FS/network/shell, instruction metering + 2.5s watchdog."
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(bannerColor.copy(alpha = 0.14f))
                .border(1.dp, bannerColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = bannerText, color = palette.text, fontSize = 10.5.sp, lineHeight = 15.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selfTestResult?.summary ?: "Verify WAMR-2.4.6 on this device",
                        color = when {
                            selfTestResult == null -> palette.textMuted
                            selfTestResult.ok -> palette.success
                            else -> palette.danger
                        },
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    ExtActionPill("Run Sandbox Self-Test", accent = true, onClick = onRunSelfTest)
                }
                selfTestResult?.checks?.forEach { line ->
                    Text(
                        text = line,
                        color = if (line.startsWith("PASS")) palette.success else palette.danger,
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        if (hasBundledDemo && installed.none { it.id == "dev.cscode.json-tools" }) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassCard(palette, tokens)
                    .clickable(onClick = onInstallDemo)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Install Built-in Demo Extension (JSON Tools)",
                        color = palette.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Blood-compiled .wasm (format, minify, lint) — requires consent to enable",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                ExtActionPill("Install", accent = true, onClick = onInstallDemo)
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (installed.isEmpty()) {
                item(key = "empty_ext", contentType = "empty") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No extensions installed yet.",
                            color = palette.textMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            } else {
                items(
                    items = installed,
                    key = { it.id },
                    contentType = { "installed_ext" },
                ) { ext ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlassCard(palette, tokens)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ext.name}  v${ext.version}",
                                    color = palette.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "${ext.id} · ${ext.wasmEntry.ifBlank { "no wasm" }} (${ext.wasmSizeBytes / 1024} KiB)",
                                    color = palette.textMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            Switch(
                                checked = ext.enabled && ext.permissionsApproved,
                                onCheckedChange = { onToggleEnabled(ext, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.onAccent,
                                    checkedTrackColor = palette.accent,
                                ),
                            )
                        }
                        if (ext.description.isNotBlank()) {
                            Text(ext.description, color = palette.textMuted, fontSize = 11.sp)
                        }
                        Text(
                            text = "Perms: ${ext.permissions.joinToString(", ").ifBlank { "none" }}",
                            color = if (ext.permissionsApproved) palette.success else palette.warning,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (ext.lastApiVersion != null) {
                            Text(
                                text = "Last WAMR probe: ext_api_version() = ${ext.lastApiVersion}",
                                color = palette.secondary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        if (!ext.lastError.isNullOrBlank()) {
                            Text(
                                text = "Error: ${ext.lastError}",
                                color = palette.danger,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            ExtActionPill("Inspect") { inspectTarget = ext }
                            ExtActionPill("Reload") { onReload(ext.id) }
                            ExtActionPill("Probe API", accent = ext.enabled && ext.permissionsApproved) { onProbeApi(ext) }
                            ExtActionPill("Uninstall") { onUninstall(ext.id) }
                        }
                        if (ext.enabled && ext.permissionsApproved && ext.commands.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                ext.commands.forEach { cmd ->
                                    ExtActionPill(
                                        label = cmd.title.substringAfter(": "),
                                        accent = false,
                                    ) { onRunCommand(ext, cmd) }
                                }
                            }
                        }
                    }
                }
            }

            val rejected = rejectedLog.filterNot { it.ok }
            if (rejected.isNotEmpty()) {
                item(key = "rej_hdr", contentType = "heading") {
                    Text(
                        text = "RECENTLY REJECTED PACKAGES",
                        color = palette.danger,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                    )
                }
                itemsIndexed(
                    items = rejected,
                    key = { idx, item -> "rej_${idx}_${item.errorMessage.hashCode()}" },
                    contentType = { _, _ -> "rejected_ext" },
                ) { _, item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.danger.copy(alpha = 0.1f))
                            .border(1.dp, palette.danger.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                    ) {
                        Text(item.errorMessage, color = palette.text, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }

    pendingConsent?.let { ext ->
        Dialog(onDismissRequest = onDismissConsent) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .liquidGlass(GlassTier.ELEVATED, hazeState, palette, tokens, cornerRadius = 24.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Approve Extension Permissions", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("${ext.name} v${ext.version} (${ext.id})", color = palette.accent, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                Text(
                    text = "WASM: ${ext.wasmEntry.ifBlank { "none" }} (${ext.wasmSizeBytes} bytes) · Files: ${ext.fileAssociations.joinToString(", ").ifBlank { "none" }}",
                    color = palette.textMuted,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text("Declared permissions:", color = palette.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                ext.permissions.forEach { perm ->
                    Text("• $perm", color = palette.warning, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                }
                if (ext.commands.isNotEmpty()) {
                    Text("Commands:", color = palette.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    ext.commands.forEach { c ->
                        Text("• ${c.title} (${c.handler})", color = palette.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Text(
                    text = "Sandbox enforces zero filesystem, network, or shell access, plus memory (${memoryCapMb} MiB) and instruction (${fuelMillions}M) caps.",
                    color = palette.textMuted,
                    fontSize = 10.sp,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismissConsent) { Text("Keep Disabled") }
                    TextButton(onClick = { onApproveConsent(ext) }) {
                        Text("Approve & Enable", color = palette.accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    inspectTarget?.let { ext ->
        Dialog(onDismissRequest = { inspectTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .liquidGlass(GlassTier.ELEVATED, hazeState, palette, tokens, cornerRadius = 24.dp)
                    .padding(18.dp),
            ) {
                Text("${ext.name} — manifest.json", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = ext.manifestRawJson,
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { inspectTarget = null }) {
                        Text("Close", color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtActionPill(label: String, accent: Boolean = false, onClick: () -> Unit) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (accent) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, if (accent) palette.accent else palette.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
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
