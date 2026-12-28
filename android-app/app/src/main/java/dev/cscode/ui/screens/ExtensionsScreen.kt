package dev.cscode.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cscode.core.ExtensionSummary
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.liquidGlass
import dev.cscode.ui.theme.liquidGlassCard

@Composable
fun ExtensionsScreen(
    inspected: List<ExtensionSummary>,
    memoryCapMb: Int,
    fuelMillions: Int,
    onPickCsext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current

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
                    text = "Blood validator live · Cap ${memoryCapMb} MiB / ${fuelMillions}M instr",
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
                Text("Inspect .csext", color = palette.onAccent, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.accentSoft)
                .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(10.dp),
        ) {
            Text(
                text = "Sandboxed WASM execution is pending Milestone 4 (WAMR-2.4.6 runtime integration). Package zip-slip, symlink, manifest, and .wasm header checks are already active via cscode-core.",
                color = palette.text,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.height(10.dp))

        if (inspected.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No .csext packages inspected yet.",
                    color = palette.textMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = inspected,
                    key = { idx, item -> "${idx}_${item.id}_${item.errorMessage.hashCode()}" },
                    contentType = { _, _ -> "ext_card" },
                ) { _, item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlassCard(palette, tokens)
                            .padding(12.dp),
                    ) {
                        if (item.ok) {
                            Text(
                                text = "${item.name}  v${item.version}",
                                color = palette.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${item.id} · wasm: ${item.wasmEntry.ifBlank { "none" }}",
                                color = palette.textMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Permissions: ${item.permissions.joinToString(", ").ifBlank { "none" }}",
                                color = palette.success,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        } else {
                            Text("Rejected Package", color = palette.danger, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = item.errorMessage,
                                color = palette.textMuted,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }
}
