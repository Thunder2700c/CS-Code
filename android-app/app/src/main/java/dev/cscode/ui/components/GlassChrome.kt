package dev.cscode.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cscode.ui.theme.GlassTier
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import dev.cscode.ui.theme.liquidGlass

enum class CSRoute {
    EDITOR,
    EXPLORER,
    EXTENSIONS,
    SETTINGS,
}

@Composable
fun FloatingGlassTopBar(
    title: String,
    subtitle: String,
    activeRoute: CSRoute,
    onNavigate: (CSRoute) -> Unit,
    onOpenPalette: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .height(48.dp)
            .liquidGlass(GlassTier.REGULAR, hazeState, palette, tokens, cornerRadius = 999.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopPillButton(
            label = "Files",
            active = activeRoute == CSRoute.EXPLORER,
            onClick = { onNavigate(if (activeRoute == CSRoute.EXPLORER) CSRoute.EDITOR else CSRoute.EXPLORER) },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .clickable { onNavigate(CSRoute.EDITOR) },
        ) {
            Text(
                text = title,
                color = palette.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = palette.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TopPillButton(
            label = "Cmd",
            active = false,
            onClick = onOpenPalette,
        )
        Spacer(Modifier.width(4.dp))
        TopPillButton(
            label = "Ext",
            active = activeRoute == CSRoute.EXTENSIONS,
            onClick = { onNavigate(CSRoute.EXTENSIONS) },
        )
        Spacer(Modifier.width(4.dp))
        TopPillButton(
            label = "Set",
            active = activeRoute == CSRoute.SETTINGS,
            onClick = { onNavigate(CSRoute.SETTINGS) },
        )
    }
}

@Composable
private fun TopPillButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(if (active) palette.accentSoft else palette.specular.copy(alpha = if (palette.isDark) 0.06f else 0.35f))
            .border(
                width = 1.dp,
                color = if (active) palette.accent else palette.border.copy(alpha = 0.5f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) palette.accent else palette.text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
fun GlassAccessoryBar(
    isModified: Boolean,
    onInsert: (String) -> Unit,
    onArrow: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    val middleSymbols = listOf(
        "{ }" to "{}",
        "( )" to "()",
        "[ ]" to "[]",
        ";" to ";",
        ":" to ":",
        "\"" to "\"",
        "'" to "'",
        "=" to "=",
        "< >" to "<>",
        "/" to "/",
        "\\" to "\\",
        "Up" to "__UP__",
        "Dn" to "__DOWN__",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .liquidGlass(GlassTier.THIN, hazeState, palette, tokens, cornerRadius = 999.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Pinned left: Tab + Left/Right cursor nudge (never buried!)
        AccessoryChip(label = "Tab", isAccent = false) { onInsert("\t") }
        AccessoryChip(label = "<", isAccent = false) { onArrow("LEFT") }
        AccessoryChip(label = ">", isAccent = false) { onArrow("RIGHT") }

        // Scrollable middle: brackets & punctuation
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            middleSymbols.forEach { (label, payload) ->
                AccessoryChip(label = label, isAccent = false) {
                    when (payload) {
                        "__UP__" -> onArrow("UP")
                        "__DOWN__" -> onArrow("DOWN")
                        else -> onInsert(payload)
                    }
                }
            }
        }

        // Pinned right: Undo, Redo, Save (always reachable in one thumb tap!)
        AccessoryChip(label = "Undo", isAccent = false, onClick = onUndo)
        AccessoryChip(label = "Redo", isAccent = false, onClick = onRedo)
        AccessoryChip(label = "Save", isAccent = isModified, onClick = onSave)
    }
}

@Composable
private fun AccessoryChip(
    label: String,
    isAccent: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalCSPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(shape)
            .background(if (isAccent) palette.accentSoft else palette.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, if (isAccent) palette.accent else palette.border.copy(alpha = 0.6f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (isAccent) palette.accent else palette.text,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun GlassStatusPill(
    line: Int,
    col: Int,
    eolLabel: String,
    languageLabel: String,
    errorCount: Int,
    coreLinked: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .liquidGlass(GlassTier.THIN, hazeState, palette, tokens, cornerRadius = 999.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (errorCount > 0) palette.danger else palette.success),
            )
            Text(
                text = "Ln ${line + 1}, Col ${col + 1}",
                color = palette.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = eolLabel,
                color = palette.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "UTF-8",
                color = palette.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (coreLinked) "core:ok" else "core:stub",
                color = if (coreLinked) palette.success else palette.warning,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "$languageLabel · ${errorCount} err",
                color = if (errorCount > 0) palette.danger else palette.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
