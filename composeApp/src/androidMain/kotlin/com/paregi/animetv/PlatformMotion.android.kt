package com.paregi.animetv

import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive

@Composable
actual fun PlatformHighRefreshWhile(active: () -> Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    PlatformHighRefreshWhileApi35(active)
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
@Composable
private fun PlatformHighRefreshWhileApi35(active: () -> Boolean) {
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentActive by rememberUpdatedState(active)
    val voter = remember(view) { HighRateVoter(view) }
    val token = remember { Any() }

    LaunchedEffect(voter, token, lifecycleOwner) {
        combine(
            snapshotFlow { currentActive() },
            lifecycleOwner.lifecycle.currentStateFlow
        ) { want, state ->
            want && state.isAtLeast(Lifecycle.State.STARTED)
        }
            .distinctUntilChanged()
            .collectLatest { shouldVote ->
                if (!shouldVote) return@collectLatest
                voter.acquire(token)
                try {
                    while (currentCoroutineContext().isActive) {
                        withFrameNanos {
                            voter.pulse()
                        }
                    }
                } finally {
                    voter.release(token)
                }
            }
    }
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private class VoterPixel(context: Context) : View(context) {
    val activeTokens = HashSet<Any>()
    var votingActive = false

    init {
        isClickable = false
        isLongClickable = false
        isContextClickable = false
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private class HighRateVoter(private val root: View) {
    private var cachedPixel: VoterPixel? = null

    private fun findOrAttachPixel(): VoterPixel? {
        cachedPixel?.let { pixel ->
            if (pixel.isAttachedToWindow || pixel.parent != null) return pixel
        }
        val content = root.rootView.findViewById<ViewGroup>(android.R.id.content) ?: return null
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child is VoterPixel) {
                cachedPixel = child
                return child
            }
        }
        return VoterPixel(content.context).also { pixel ->
            content.addView(pixel, ViewGroup.LayoutParams(1, 1))
            cachedPixel = pixel
        }
    }

    fun acquire(token: Any) {
        val pixel = findOrAttachPixel() ?: return
        pixel.activeTokens.add(token)
        if (pixel.votingActive) return
        pixel.votingActive = true
        val display = root.display
        val currentMode = display?.mode
        val matchingMaxRate = if (currentMode != null) {
            display.supportedModes
                .asSequence()
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxOfOrNull { it.refreshRate }
        } else {
            null
        }
        pixel.requestedFrameRate =
            matchingMaxRate?.takeIf { it > 0f }
                ?: View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
        pixel.invalidate()
    }

    fun pulse() {
        val pixel = cachedPixel ?: return
        if (pixel.votingActive) {
            pixel.invalidate()
        }
    }

    fun release(token: Any) {
        val pixel = cachedPixel ?: return
        pixel.activeTokens.remove(token)
        if (pixel.activeTokens.isNotEmpty() || !pixel.votingActive) return
        pixel.votingActive = false
        pixel.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        pixel.invalidate()
    }
}
