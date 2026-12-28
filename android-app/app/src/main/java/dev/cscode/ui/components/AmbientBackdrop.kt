package dev.cscode.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.PowerManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import dev.chrisbanes.haze.hazeSource
import dev.cscode.ui.theme.GlassIntensity
import dev.cscode.ui.theme.LocalCSPalette
import dev.cscode.ui.theme.LocalGlassTokens
import dev.cscode.ui.theme.LocalHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Single shared HazeSource backdrop layer rendering subtle drifting radial light pools
 * (and optional user-picked local wallpaper URI). Zero copyrighted assets committed in repo.
 */
@Composable
fun AmbientBackdrop(
    scrimAlpha: Float,
    wallpaperUri: String?,
    respectBatterySaver: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCSPalette.current
    val tokens = LocalGlassTokens.current
    val hazeState = LocalHazeState.current
    val context = LocalContext.current

    val isPowerSave = if (respectBatterySaver) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    } else false

    val animatePools = tokens.intensity != GlassIntensity.OFF && !isPowerSave
    val drift = if (animatePools) {
        val transition = rememberInfiniteTransition(label = "ambient_drift")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22_000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pool_phase",
        )
        value
    } else 0f

    val wallpaperBitmap: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, wallpaperUri) {
        value = if (wallpaperUri.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(wallpaperUri)
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    BitmapFactory.decodeStream(ins)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .hazeSource(state = hazeState)
            .background(palette.bg),
    ) {
        if (wallpaperBitmap != null) {
            Image(
                bitmap = wallpaperBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.bg.copy(alpha = (1f - scrimAlpha).coerceIn(0.35f, 0.92f))),
            )
        }

        if (tokens.intensity != GlassIntensity.OFF) {
            val strength = (palette.poolOpacity * (scrimAlpha / 0.34f)).coerceIn(0f, 0.85f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientPoolA.copy(alpha = strength), palette.bg.copy(alpha = 0f)),
                        center = Offset(w * (0.14f + 0.14f * drift), h * (0.08f + 0.08f * drift)),
                        radius = w * 0.72f,
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * (0.14f + 0.14f * drift), h * (0.08f + 0.08f * drift)),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientPoolB.copy(alpha = strength * 0.92f), palette.bg.copy(alpha = 0f)),
                        center = Offset(w * (0.88f - 0.12f * drift), h * (0.86f - 0.08f * drift)),
                        radius = w * 0.78f,
                    ),
                    radius = w * 0.78f,
                    center = Offset(w * (0.88f - 0.12f * drift), h * (0.86f - 0.08f * drift)),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.ambientPoolC.copy(alpha = strength * 0.7f), palette.bg.copy(alpha = 0f)),
                        center = Offset(w * (0.48f - 0.08f * drift), h * (0.46f + 0.08f * drift)),
                        radius = w * 0.62f,
                    ),
                    radius = w * 0.62f,
                    center = Offset(w * (0.48f - 0.08f * drift), h * (0.46f + 0.08f * drift)),
                )
            }
        }
    }
}
