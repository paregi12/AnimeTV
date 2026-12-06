package com.paregi.animetv

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    RegisterEscapeHandler(enabled = enabled, onBack = onBack)
    BackHandler(enabled = enabled, onBack = onBack)
}
