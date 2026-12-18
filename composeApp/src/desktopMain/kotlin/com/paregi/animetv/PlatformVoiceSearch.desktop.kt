package com.paregi.animetv

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit

@Composable
actual fun PlatformVoiceSearchButton(
    onResult: (String) -> Unit,
    inlineSearchBar: Boolean,
    iconColor: Color?,
    iconSize: TextUnit?
) = Unit
