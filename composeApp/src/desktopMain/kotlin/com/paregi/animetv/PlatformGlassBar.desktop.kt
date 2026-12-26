package com.paregi.animetv

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

private val GlassSurfaceColor = Color(0xFF1C1C1E)

@Composable
internal actual fun PlatformGlassBarSurface(
    hazeState: HazeState?,
    modifier: Modifier,
    glowStrength: Float
) {
    Box(
        modifier
            .then(
                if (hazeState != null) {
                    Modifier.hazeEffect(state = hazeState) {
                        blurRadius = 24.dp
                        backgroundColor = GlassSurfaceColor
                        tints = listOf(HazeTint(Color.Transparent))
                        noiseFactor = 0f
                    }
                } else Modifier
            )
            .drawWithCache {
                val fill = GlassSurfaceColor.copy(alpha = if (hazeState != null) 0.55f else 0.82f)
                val edge = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.27f), Color.White.copy(alpha = 0.02f))
                )
                val strokeWidth = 0.75.dp.toPx()
                onDrawBehind {
                    drawRect(fill)
                    if (glowStrength > 0.005f) {
                        drawRoundRect(
                            brush = edge,
                            topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                            size = Size(size.width - strokeWidth, size.height - strokeWidth),
                            cornerRadius = CornerRadius((size.height - strokeWidth) / 2f),
                            style = Stroke(strokeWidth),
                            alpha = glowStrength
                        )
                    }
                }
            }
    )
}
