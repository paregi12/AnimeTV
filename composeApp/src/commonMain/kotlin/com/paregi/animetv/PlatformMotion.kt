package com.paregi.animetv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

private const val MaxFrameNanos = 25_000_000L

private class CappedFrameClock(
    private val real: MonotonicFrameClock
) : MonotonicFrameClock {
    private var hasFrame = false
    private var lastReal = 0L
    private var shown = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
        real.withFrameNanos { now ->
            val frameNanos = if (!hasFrame) {
                hasFrame = true
                shown = now
                now
            } else {
                shown += (now - lastReal).coerceIn(0L, MaxFrameNanos)
                shown
            }
            lastReal = now
            onFrame(frameNanos)
        }
}

internal suspend fun <T> smoothFrames(block: suspend CoroutineScope.() -> T): T {
    val real = coroutineContext[MonotonicFrameClock]
    if (real == null || real is CappedFrameClock) {
        return coroutineScope(block)
    }
    return withContext(CappedFrameClock(real), block)
}

@Composable
expect fun PlatformHighRefreshWhile(active: () -> Boolean)
