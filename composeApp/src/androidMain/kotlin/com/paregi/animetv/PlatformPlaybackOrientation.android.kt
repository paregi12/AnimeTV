package com.paregi.animetv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun PlatformPlaybackOrientation(landscape: Boolean) {
    val activity = LocalContext.current.findActivity()
    var previousOrientation by remember(activity) { mutableStateOf<Int?>(null) }

    LaunchedEffect(activity, landscape) {
        if (activity == null) return@LaunchedEffect
        if (landscape) {
            if (previousOrientation == null) {
                previousOrientation = activity.requestedOrientation
            }
            if (activity.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        } else {
            val saved = previousOrientation
            if (saved != null) {
                if (activity.requestedOrientation != saved) {
                    activity.requestedOrientation = saved
                }
                previousOrientation = null
            }
        }
    }

    DisposableEffect(activity) {
        onDispose {
            val saved = previousOrientation
            if (activity != null && saved != null && activity.requestedOrientation != saved) {
                activity.requestedOrientation = saved
            }
            previousOrientation = null
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
