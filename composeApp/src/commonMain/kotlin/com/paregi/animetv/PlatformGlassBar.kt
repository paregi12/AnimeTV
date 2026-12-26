package com.paregi.animetv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.HazeState

internal val LocalNavHazeState = compositionLocalOf<HazeState?> { null }

@Composable
internal expect fun PlatformGlassBarSurface(
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    glowStrength: Float = 1f
)
