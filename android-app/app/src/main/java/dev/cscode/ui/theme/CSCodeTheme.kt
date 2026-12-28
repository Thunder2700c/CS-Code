package dev.cscode.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState

val LocalCSPalette = staticCompositionLocalOf { ThemeRegistry.byId(ThemeRegistry.DEFAULT_ID) }
val LocalGlassTokens = staticCompositionLocalOf {
    GlassTokens(GlassIntensity.BALANCED, supportsNativeBlur = true, codeCanvasOpacity = 0.97f)
}
val LocalHazeState = staticCompositionLocalOf<HazeState> {
    error("LocalHazeState not provided")
}

@Composable
fun CSCodeTheme(
    palette: CSCodePalette,
    glassIntensity: GlassIntensity,
    content: @Composable () -> Unit,
) {
    val glassTokens = rememberGlassTokens(glassIntensity, palette.isDark)
    val hazeState = rememberHazeState(blurEnabled = glassIntensity != GlassIntensity.OFF && glassTokens.supportsNativeBlur)

    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.secondary,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceRaised,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.secondary,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceRaised,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            error = palette.danger,
        )
    }

    CompositionLocalProvider(
        LocalCSPalette provides palette,
        LocalGlassTokens provides glassTokens,
        LocalHazeState provides hazeState,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
