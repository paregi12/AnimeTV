package com.paregi.animetv

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.KeyEvent

internal actual fun KeyEvent.isRepeatKeyDown(): Boolean = false

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    RegisterEscapeHandler(enabled = enabled, onBack = onBack)
}
