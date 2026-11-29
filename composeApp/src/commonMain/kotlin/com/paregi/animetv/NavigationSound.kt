package com.paregi.animetv

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

internal val LocalNavigationSound = compositionLocalOf<() -> Unit> { {} }

@Composable
expect fun rememberPlatformClickSound(enabled: Boolean): () -> Unit

@Composable
internal fun Modifier.navigationClickable(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val playClickSound by rememberUpdatedState(LocalNavigationSound.current)
    var selfFocused by remember { mutableStateOf(false) }
    return onFocusChanged { state ->
        val f = state.isFocused
        if (f && !selfFocused) {
            playClickSound()
        }
        selfFocused = f
    }.clickable(enabled = enabled) {
        playClickSound()
        onClick()
    }
}

@Composable
internal fun Modifier.navigationFocusable(enabled: Boolean = true): Modifier {
    val playClickSound by rememberUpdatedState(LocalNavigationSound.current)
    var selfFocused by remember { mutableStateOf(false) }
    return onFocusChanged { state ->
        val f = state.isFocused
        if (f && !selfFocused) {
            playClickSound()
        }
        selfFocused = f
    }.focusable(enabled = enabled)
}
