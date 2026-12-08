package com.paregi.animetv

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.KeyEvent

internal actual fun KeyEvent.isRepeatKeyDown(): Boolean = nativeKeyEvent.repeatCount > 0

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    RegisterEscapeHandler(enabled = enabled, onBack = onBack)
    BackHandler(enabled = enabled, onBack = onBack)
}
