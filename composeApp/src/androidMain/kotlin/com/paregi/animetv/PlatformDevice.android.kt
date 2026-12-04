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
import java.util.WeakHashMap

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

    DisposableEffect(window, view, hasTouchscreenFeature) {
        if (window != null) {
            val listener = TouchObserverListener(
                onTouchDetected = { if (!isTouch) isTouch = true },
                onDpadDetected = { if (isTouch) isTouch = false }
            )
            val dispatcher = windowDispatchers.getOrPut(window) { WindowTouchDispatcher(window) }
            dispatcher.attach(listener)
            return@DisposableEffect onDispose {
                dispatcher.detach(listener)
                if (dispatcher.isEmpty()) {
                    windowDispatchers.remove(window)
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

private class TouchObserverListener(
    val onTouchDetected: () -> Unit,
    val onDpadDetected: () -> Unit
)

private val windowDispatchers = WeakHashMap<Window, WindowTouchDispatcher>()

private class WindowTouchDispatcher(private val window: Window) {
    private val listeners = LinkedHashSet<TouchObserverListener>()
    private var installedWrapper: TouchObservingWindowCallback? = null
    private var originalCallback: Window.Callback? = null

    fun attach(listener: TouchObserverListener) {
        listeners.add(listener)
        if (installedWrapper == null) {
            val current = window.callback ?: return
            val wrapper = TouchObservingWindowCallback(
                delegate = current,
                onTouchDetected = { listeners.toList().forEach { it.onTouchDetected() } },
                onDpadDetected = { listeners.toList().forEach { it.onDpadDetected() } }
            )
            originalCallback = current
            installedWrapper = wrapper
            window.callback = wrapper
        }
    }

    fun detach(listener: TouchObserverListener) {
        listeners.remove(listener)
        if (listeners.isEmpty()) {
            val wrapper = installedWrapper
            val original = originalCallback
            installedWrapper = null
            originalCallback = null
            if (wrapper != null && original != null && window.callback === wrapper) {
                window.callback = original
            }
        }
    }

    fun isEmpty(): Boolean = listeners.isEmpty()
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
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> true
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
