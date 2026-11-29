package com.paregi.animetv

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

@Composable
actual fun platformIsTelevision(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration.uiMode) {
        val uiModeType = configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        uiModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }
}

@Composable
actual fun platformIsTouchDevice(): Boolean {
    val context = LocalContext.current
    val view = LocalView.current
    val hasTouchscreenFeature = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }
    var isTouch by remember(context, hasTouchscreenFeature) {
        mutableStateOf(hasTouchscreenFeature)
    }
    val window = remember(context) { context.findActivity()?.window }

    DisposableEffect(window, view) {
        if (window != null) {
            val originalCallback = window.callback
            if (originalCallback != null) {
                val wrapper = TouchObservingWindowCallback(
                    delegate = originalCallback,
                    onTouchDetected = { if (!isTouch) isTouch = true },
                    onDpadDetected = { if (isTouch) isTouch = false }
                )
                window.callback = wrapper
                return@DisposableEffect onDispose {
                    if (window.callback === wrapper) {
                        window.callback = originalCallback
                    }
                }
            }
        }
        view.setOnTouchListener { _, event ->
            if (isPhysicalTouchDown(event) && !isTouch) {
                isTouch = true
            }
            false
        }
        view.setOnKeyListener { _, _, event ->
            if (event != null && isDpadNavigationKeyDown(event) && isTouch) {
                isTouch = false
            }
            false
        }
        onDispose {
            view.setOnTouchListener(null)
            view.setOnKeyListener(null)
        }
    }

    return isTouch
}

@Composable
actual fun platformIsLowRamDevice(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }
}

private class TouchObservingWindowCallback(
    private val delegate: Window.Callback,
    private val onTouchDetected: () -> Unit,
    private val onDpadDetected: () -> Unit
) : Window.Callback by delegate {
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        if (event != null && isPhysicalTouchDown(event)) {
            onTouchDetected()
        }
        return delegate.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null && isDpadNavigationKeyDown(event)) {
            onDpadDetected()
        }
        return delegate.dispatchKeyEvent(event)
    }
}

private fun isDpadNavigationKeyDown(event: KeyEvent): Boolean {
    if (event.action != KeyEvent.ACTION_DOWN) return false
    return when (event.keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER -> true
        else -> false
    }
}

private fun isPhysicalTouchDown(event: MotionEvent): Boolean {
    val action = event.actionMasked
    if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_POINTER_DOWN) {
        return false
    }
    val toolType = event.getToolType(event.actionIndex)
    return event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) ||
        toolType == MotionEvent.TOOL_TYPE_FINGER
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
