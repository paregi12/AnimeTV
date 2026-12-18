package com.paregi.animetv

import androidx.compose.runtime.Composable

@Composable
actual fun platformIsTelevision(): Boolean = false

@Composable
actual fun platformIsTouchDevice(): Boolean = false

@Composable
actual fun platformIsLowRamDevice(): Boolean = false
