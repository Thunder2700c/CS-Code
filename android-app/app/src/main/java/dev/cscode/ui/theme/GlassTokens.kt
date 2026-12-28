package dev.cscode.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

enum class GlassIntensity(val label: String) {
    OFF("Off"),
    BALANCED("Balanced"),
    HIGH("High"),
}

enum class GlassTier {
    THIN,
    REGULAR,
    ELEVATED,
}

@Immutable
data class GlassTokens(
    val intensity: GlassIntensity,
    val supportsNativeBlur: Boolean,
    val codeCanvasOpacity: Float,
) {
    fun blurRadius(tier: GlassTier): Dp = when (intensity) {
        GlassIntensity.OFF -> 0.dp
        GlassIntensity.BALANCED -> when (tier) {
            GlassTier.THIN -> 14.dp
            GlassTier.REGULAR -> 18.dp
            GlassTier.ELEVATED -> 24.dp
        }
        GlassIntensity.HIGH -> when (tier) {
            GlassTier.THIN -> 22.dp
            GlassTier.REGULAR -> 28.dp
            GlassTier.ELEVATED -> 36.dp
        }
    }

    fun surfaceAlpha(tier: GlassTier, isDark: Boolean): Float {
        if (intensity == GlassIntensity.OFF) return 0.98f
        val apiFallbackBoost = if (supportsNativeBlur) 0f else 0.14f
        val base = when (intensity) {
            GlassIntensity.BALANCED -> when (tier) {
                GlassTier.THIN -> if (isDark) 0.56f else 0.68f
                GlassTier.REGULAR -> if (isDark) 0.66f else 0.76f
                GlassTier.ELEVATED -> if (isDark) 0.78f else 0.84f
            }
            GlassIntensity.HIGH -> when (tier) {
                GlassTier.THIN -> if (isDark) 0.42f else 0.54f
                GlassTier.REGULAR -> if (isDark) 0.52f else 0.62f
                GlassTier.ELEVATED -> if (isDark) 0.66f else 0.72f
            }
            GlassIntensity.OFF -> 0.98f
        }
        return (base + apiFallbackBoost).coerceAtMost(0.96f)
    }

    fun rimHighlightAlpha(tier: GlassTier, isDark: Boolean): Float = when (tier) {
        GlassTier.THIN -> if (isDark) 0.22f else 0.72f
        GlassTier.REGULAR -> if (isDark) 0.26f else 0.80f
        GlassTier.ELEVATED -> if (isDark) 0.34f else 0.90f
    }

    fun rimShadowAlpha(tier: GlassTier): Float = when (tier) {
        GlassTier.THIN -> 0.06f
        GlassTier.REGULAR -> 0.08f
        GlassTier.ELEVATED -> 0.12f
    }
}

@Composable
fun rememberGlassTokens(intensity: GlassIntensity, isDark: Boolean): GlassTokens =
    remember(intensity, isDark) {
        GlassTokens(
            intensity = intensity,
            supportsNativeBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            codeCanvasOpacity = if (isDark) 0.97f else 0.99f,
        )
    }

/**
 * Applies Crimson Liquid Glass to static/floating chrome layers only.
 * Never apply inside every LazyColumn row (use [liquidGlassCard] for cheap cached rims inside lists).
 */
@Composable
fun Modifier.liquidGlass(
    tier: GlassTier,
    hazeState: HazeState,
    palette: CSCodePalette,
    tokens: GlassTokens,
    cornerRadius: Dp = 20.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
): Modifier {
    val useBlur = tokens.intensity != GlassIntensity.OFF && tokens.supportsNativeBlur
    val tintColor = palette.glassTint.copy(alpha = tokens.surfaceAlpha(tier, palette.isDark))
    val style = remember(palette, tokens, tier) {
        HazeStyle(
            backgroundColor = palette.bg.copy(alpha = if (useBlur) 0.35f else 0.92f),
            tint = HazeTint(color = tintColor),
            blurRadius = tokens.blurRadius(tier),
            noiseFactor = when (tokens.intensity) {
                GlassIntensity.HIGH -> 0.045f
                GlassIntensity.BALANCED -> 0.03f
                GlassIntensity.OFF -> 0f
            },
            fallbackTint = HazeTint(color = palette.glassTint.copy(alpha = tokens.surfaceAlpha(tier, palette.isDark))),
        )
    }

    val base = this.clip(shape)
    val surfaceMod = if (tokens.intensity == GlassIntensity.OFF) {
        base.background(palette.surface.copy(alpha = 0.98f), shape)
    } else if (useBlur) {
        base.hazeEffect(state = hazeState, style = style) {
            blurEnabled = true
        }
    } else {
        // API 26-30 frosted translucent fallback (zero RenderScript / zero crash)
        base.background(tintColor, shape)
    }

    val rimHigh = palette.specular.copy(alpha = if (tokens.intensity == GlassIntensity.OFF) 0.14f else tokens.rimHighlightAlpha(tier, palette.isDark))
    val rimLow = palette.border.copy(alpha = if (tokens.intensity == GlassIntensity.OFF) 1f else 0.65f)
    val strokeWidthDp = if (tier == GlassTier.THIN) 0.75.dp else 1.dp

    return surfaceMod.drawWithCache {
        val strokePx = strokeWidthDp.toPx()
        val cr = cornerRadius.toPx()
        val rimBrush = Brush.linearGradient(
            colors = listOf(rimHigh, rimLow.copy(alpha = 0.25f), rimLow),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush = rimBrush,
                cornerRadius = CornerRadius(cr, cr),
                style = Stroke(width = strokePx),
            )
        }
    }
}

/**
 * Lightweight cached glass card for LazyColumn rows (no per-row full-screen blur passes).
 */
fun Modifier.liquidGlassCard(
    palette: CSCodePalette,
    tokens: GlassTokens,
    cornerRadius: Dp = 16.dp,
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val fillAlpha = when {
        tokens.intensity == GlassIntensity.OFF -> 0.98f
        palette.isDark -> 0.72f
        else -> 0.78f
    }
    val topRim = palette.specular.copy(alpha = if (palette.isDark) 0.18f else 0.85f)
    val lowRim = palette.border.copy(alpha = if (palette.isDark) 0.55f else 0.85f)
    return this
        .clip(shape)
        .background(palette.surface.copy(alpha = fillAlpha), shape)
        .drawWithCache {
            val cr = cornerRadius.toPx()
            val brush = Brush.linearGradient(
                colors = listOf(topRim, lowRim),
                start = Offset.Zero,
                end = Offset(size.width * 0.8f, size.height),
            )
            onDrawWithContent {
                drawContent()
                drawRoundRect(
                    brush = brush,
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
}
