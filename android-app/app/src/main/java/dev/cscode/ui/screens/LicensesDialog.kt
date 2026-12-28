package dev.cscode.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.liquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
private data class LicenseEntry(
    val name: String,
    val license: String,
    val note: String,
)

private val FOSS_LICENSES = listOf(
    LicenseEntry("Crimson Studio Code", "MIT", "Copyright (c) 2026 Thunder2700c — 100% local-only FOSS editor"),
    LicenseEntry("Blood 0.0.25 (cscode-core)", "See upstream", "Core engine & standard library (anomalyco/blood)"),
    LicenseEntry(
        "sora-editor 0.24.4",
        "LGPL-2.1",
        "io.github.rosemoe:editor — source at github.com/Rosemoe/sora-editor/tree/0.24.4 (relinkable via CS-Code Gradle build)",
    ),
    LicenseEntry(
        "language-textmate 0.24.4",
        "LGPL-2.1",
        "Deps: gson (Apache-2.0), jcodings/joni (MIT), snakeyaml-engine (Apache-2.0) — relinkable via libs.versions.toml",
    ),
    LicenseEntry("Haze 1.7.2", "Apache-2.0", "dev.chrisbanes.haze:haze-android — github.com/chrisbanes/haze"),
    LicenseEntry("WAMR 2.4.6", "Apache-2.0 WITH LLVM-exception", "Sandboxed classic interpreter for .csext plugins (no WASI/AOT/JIT)"),
    LicenseEntry("AndroidX / Jetpack Compose / Kotlin", "Apache-2.0", "compose-bom 2026.01.00, core-ktx 1.17.0, datastore 1.1.7"),
    LicenseEntry("JetBrains Mono v2.304", "OFL-1.1", "Bundled Regular/Bold TTFs — github.com/JetBrains/JetBrainsMono"),
    LicenseEntry("CS Code TextMate Grammars (17)", "MIT", "Original minimal grammars (HTML/CSS/JS/JSON/MD/Blood/MCFN/INI/TOML/XML/YAML/GD/Py/C/RS/GLSL/SH)"),
    LicenseEntry("CS Code Completions & Snippets (4)", "MIT", "Original offline HTML/CSS/JS snippets + 15 keyword lists under assets/completions/"),
)

@Composable
fun LicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    var viewingAsset by remember { mutableStateOf<Pair<String, String>?>(null) }
    var loadedText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(viewingAsset) {
        val target = viewingAsset
        if (target == null) {
            loadedText = null
        } else {
            loadedText = withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open(target.second).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrElse { "Could not read ${target.second}" }
            }
        }
    }

    Dialog(onDismissRequest = {
        if (viewingAsset != null) viewingAsset = null else onDismiss()
    }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .liquidGlass(GlassTier.ELEVATED, hazeState, palette, tokens, cornerRadius = 24.dp)
                .padding(18.dp),
        ) {
            Text(
                text = viewingAsset?.first ?: "Open-Source Licenses",
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))

            if (viewingAsset != null) {
                Text(
                    text = loadedText ?: "Loading license text...",
                    color = palette.textMuted,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 13.5.sp,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { viewingAsset = null }) {
                        Text("Back", color = palette.accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Text(
                    text = "Zero Play Services, Firebase, AdMob, or telemetry SDKs. Full LGPL-2.1 & MIT texts bundled offline.",
                    color = palette.textMuted,
                    fontSize = 10.5.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LicenseTextPill("Full LGPL-2.1") {
                        viewingAsset = "GNU LGPL v2.1" to "licenses/LGPL-2.1.txt"
                    }
                    LicenseTextPill("Full MIT") {
                        viewingAsset = "MIT License (CS Code)" to "licenses/MIT.txt"
                    }
                }
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FOSS_LICENSES.forEach { entry ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = entry.name,
                                    color = palette.text,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                                )
                                Text(
                                    text = entry.license,
                                    color = palette.accent,
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            Text(
                                text = entry.note,
                                color = palette.textMuted,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = palette.accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun LicenseTextPill(label: String, onClick: () -> Unit) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(palette.accentSoft)
            .border(1.dp, palette.accent, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = palette.accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
        )
    }
}
