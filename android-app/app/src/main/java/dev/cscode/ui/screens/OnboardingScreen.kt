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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dev.cscode.ui.theme.GlassIntensity
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.ThemeRegistry
import dev.cscode.ui.theme.liquidGlass

@Composable
fun OnboardingScreen(
    selectedThemeId: String,
    glassIntensity: GlassIntensity,
    onSelectTheme: (String) -> Unit,
    onSelectGlass: (GlassIntensity) -> Unit,
    onPickWorkspaceFolder: () -> Unit,
    onComplete: () -> Unit,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    var step by remember { mutableIntStateOf(0) }
    var termsAccepted by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(GlassTier.ELEVATED, hazeState, palette, tokens, cornerRadius = 26.dp)
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(4) { idx ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(if (idx <= step) palette.accent else palette.border),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            when (step) {
                0 -> {
                    Text(
                        text = "Crimson Studio Code",
                        color = palette.text,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Lightweight FOSS Android code editor & modular IDE. Built on Blood 0.0.25, sora-editor 0.24.4, and Crimson Liquid Glass chrome — zero bundled compilers or telemetry.",
                        color = palette.textMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OnboardingBadge("dev.cscode")
                        OnboardingBadge(".csext WASM")
                        OnboardingBadge("100% FOSS")
                    }
                }

                1 -> {
                    Text(
                        text = "Theme & Glass Optics",
                        color = palette.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassIntensity.entries.forEach { preset ->
                            val active = preset == glassIntensity
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (active) palette.accentSoft else palette.surfaceRaised)
                                    .border(1.dp, if (active) palette.accent else palette.border, RoundedCornerShape(999.dp))
                                    .clickable { onSelectGlass(preset) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = preset.label,
                                    color = if (active) palette.accent else palette.text,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(ThemeRegistry.all, key = { it.id }, contentType = { "theme_tile" }) { item ->
                            val active = item.id == selectedThemeId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.72f))
                                    .border(1.dp, if (active) palette.accent else palette.border, RoundedCornerShape(12.dp))
                                    .clickable { onSelectTheme(item.id) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(item.bg)
                                        .border(1.dp, item.accent, RoundedCornerShape(5.dp)),
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = item.name,
                                    color = palette.text,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                2 -> {
                    Text(
                        text = "Terms & Local Privacy",
                        color = palette.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Crimson Studio Code operates 100% locally on your device. No accounts, analytics, crash reporting, or proprietary SDKs are included. App source is licensed under MIT, with LGPL-2.1 (sora-editor) and Apache-2.0 (Haze, WAMR) notices available in Settings.",
                        color = palette.textMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { termsAccepted = !termsAccepted },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = termsAccepted,
                            onCheckedChange = { termsAccepted = it },
                            colors = CheckboxDefaults.colors(checkedColor = palette.accent),
                        )
                        Text(
                            text = "I accept the MIT & local-only terms.",
                            color = palette.text,
                            fontSize = 12.5.sp,
                        )
                    }
                }

                else -> {
                    Text(
                        text = "Workspace Storage",
                        color = palette.text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Grant persistent access to a workspace folder using Android Storage Access Framework (SAF), or open files directly from CrimsonFS via \"Open With\".",
                        color = palette.textMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onPickWorkspaceFolder,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open Workspace Folder (SAF)", color = palette.onAccent, fontSize = 12.5.sp)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { if (step > 0) step-- },
                    enabled = step > 0,
                ) {
                    Text("Back", color = if (step > 0) palette.textMuted else palette.border)
                }
                Button(
                    onClick = {
                        if (step < 3) step++ else onComplete()
                    },
                    enabled = step != 2 || termsAccepted,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(if (step < 3) "Next" else "Enter Workbench", color = palette.onAccent, fontSize = 12.5.sp)
                }
            }
        }
    }
}

@Composable
private fun OnboardingBadge(label: String) {
    val palette = LocalCSPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.accentSoft)
            .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = palette.accent,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}
