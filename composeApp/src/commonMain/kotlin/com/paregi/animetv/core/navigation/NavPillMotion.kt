package com.paregi.animetv.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

private const val MAX_DT_SECONDS = 0.064f
private const val REST_EPS = 1e-4f
private const val RELEASE_THRESHOLD_RATIO = 0.025f
private val TRACK_STIFFNESS = 240f / 0.9f
private val TRACK_DAMPING = 18f / (2f * sqrt(240f * 0.9f))

internal data class NavPillRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val radiusX: Float,
    val radiusY: Float
)

private class NavSpring(
    initial: Float,
    val stiffness: Float,
    val dampingRatio: Float
) {
    var value by mutableFloatStateOf(initial)
        private set
    var velocity: Float = 0f
        private set
    var target: Float = initial
        private set

    val atRest: Boolean
        get() = abs(value - target) <= REST_EPS && abs(velocity) <= REST_EPS

    fun snapTo(newValue: Float) {
        value = newValue
        target = newValue
        velocity = 0f
    }

    fun setTarget(newTarget: Float) {
        target = newTarget
    }

    // Analytical solution for x'' + 2ζω₀x' + ω₀²(x - target) = 0 (unit mass).
    fun step(dtSeconds: Float): Boolean {
        if (atRest) {
            value = target
            velocity = 0f
            return false
        }
        val dt = dtSeconds.coerceIn(0f, MAX_DT_SECONDS).toDouble()
        if (dt == 0.0) return true

        val omega0 = sqrt(stiffness.toDouble())
        if (omega0 <= 0.0) {
            snapTo(target)
            return false
        }

        val zeta = dampingRatio.toDouble()
        val x0 = (value - target).toDouble()
        val v0 = velocity.toDouble()

        val nextOffset: Double
        val nextVelocity: Double
        when {
            abs(zeta - 1.0) <= 1e-6 -> {
                val e = exp(-omega0 * dt)
                val c2 = v0 + omega0 * x0
                val poly = x0 + c2 * dt
                nextOffset = e * poly
                nextVelocity = e * (c2 - omega0 * poly)
            }
            zeta < 1.0 -> {
                val omegaD = omega0 * sqrt(1.0 - zeta * zeta)
                val e = exp(-zeta * omega0 * dt)
                val c = cos(omegaD * dt)
                val s = sin(omegaD * dt)
                val c2 = (v0 + zeta * omega0 * x0) / omegaD
                nextOffset = e * (x0 * c + c2 * s)
                nextVelocity = e * ((c2 * omegaD - zeta * omega0 * x0) * c - (x0 * omegaD + zeta * omega0 * c2) * s)
            }
            else -> {
                val alpha = omega0 * sqrt(zeta * zeta - 1.0)
                val r1 = -zeta * omega0 + alpha
                val r2 = -zeta * omega0 - alpha
                val c2 = (v0 - r1 * x0) / (r2 - r1)
                val c1 = x0 - c2
                val e1 = exp(r1 * dt)
                val e2 = exp(r2 * dt)
                nextOffset = c1 * e1 + c2 * e2
                nextVelocity = c1 * r1 * e1 + c2 * r2 * e2
            }
        }

        val candidateValue = target + nextOffset.toFloat()
        val candidateVelocity = nextVelocity.toFloat()
        if (abs(candidateValue - target) <= REST_EPS && abs(candidateVelocity) <= REST_EPS) {
            value = target
            velocity = 0f
            return false
        }
        value = candidateValue
        velocity = candidateVelocity
        return true
    }
}

internal class NavPillMotion(
    initialIndex: Int,
    initialCount: Int,
    var animEnabled: Boolean = true
) {
    private var itemCount: Int = initialCount.coerceAtLeast(1)
    private val maxIndex: Int
        get() = (itemCount - 1).coerceAtLeast(0)

    private val clampedInitial = initialIndex.coerceIn(0, maxIndex).toFloat()
    private val positionSpring = NavSpring(clampedInitial, 1000f, 1.0f)
    private val velocitySpring = NavSpring(0f, 300f, 0.5f)
    private val pressSpring = NavSpring(0f, 1000f, 1.0f)
    private val scaleXSpring = NavSpring(1f, 250f, 0.6f)
    private val scaleYSpring = NavSpring(1f, 250f, 0.7f)
    private val panelSpring = NavSpring(0f, 300f, 1.0f)
    private val trackYSpring = NavSpring(0f, TRACK_STIFFNESS, TRACK_DAMPING)
    private val trackXSpring = NavSpring(0f, TRACK_STIFFNESS, TRACK_DAMPING)
    private val trackPressSpring = NavSpring(1f, TRACK_STIFFNESS, TRACK_DAMPING)
    private val glowSpring = NavSpring(0f, TRACK_STIFFNESS, TRACK_DAMPING)

    private var dragStartTarget: Float = clampedInitial
    private var dragStartX: Float = 0f
    private var dragStartY: Float = 0f
    private var releasePending: Boolean = false
    private var loopRunning: Boolean = false

    val position: Float
        get() = positionSpring.value
    val press: Float
        get() = pressSpring.value
    val scaleX: Float
        get() = scaleXSpring.value
    val scaleY: Float
        get() = scaleYSpring.value
    val panel: Float
        get() = panelSpring.value
    val trackOffsetY: Float
        get() = trackYSpring.value
    val trackOffsetX: Float
        get() = trackXSpring.value
    val trackPress: Float
        get() = trackPressSpring.value
    val glow: Float
        get() = glowSpring.value

    var originX by mutableFloatStateOf(0f)
        private set
    var originY by mutableFloatStateOf(0f)
        private set
    var isDragging by mutableStateOf(false)
        private set
    var targetIndex by mutableIntStateOf(clampedInitial.toInt())
        private set
    var tickVersion by mutableIntStateOf(0)
        private set

    fun syncItemCount(count: Int) {
        val safeCount = count.coerceAtLeast(1)
        if (safeCount == itemCount) return
        itemCount = safeCount
        val maxIdx = maxIndex.toFloat()
        val clampedTarget = positionSpring.target.coerceIn(0f, maxIdx)
        val clampedValue = positionSpring.value.coerceIn(0f, maxIdx)
        if (!animEnabled) {
            snapRest(clampedTarget)
        } else if (clampedTarget != positionSpring.target) {
            positionSpring.setTarget(clampedTarget)
            wake()
        } else if (clampedValue != positionSpring.value) {
            positionSpring.snapTo(clampedValue)
            positionSpring.setTarget(clampedTarget)
        }
        targetIndex = floor(clampedTarget + 0.5f).toInt().coerceIn(0, maxIndex)
        dragStartTarget = dragStartTarget.coerceIn(0f, maxIdx)
    }

    fun setSelected(index: Int, animate: Boolean = animEnabled) {
        if (index !in 0 until itemCount || isDragging) return
        val target = index.toFloat()
        targetIndex = index
        if (animate && animEnabled) {
            if (positionSpring.target == target && positionSpring.atRest && !releasePending) return
            positionSpring.setTarget(target)
            wake()
        } else {
            snapRest(target)
        }
    }

    fun begin(x: Float, y: Float, width: Float, height: Float, touchIndex: Int) {
        val clamped = touchIndex.coerceIn(0, maxIndex)
        dragStartTarget = clamped.toFloat()
        dragStartX = x
        dragStartY = y
        originX = if (width > 0f) x.coerceIn(0f, width) else x
        originY = if (height > 0f) y.coerceIn(0f, height) else y
        isDragging = true
        releasePending = false
        targetIndex = clamped
        if (animEnabled) {
            positionSpring.setTarget(dragStartTarget)
            pressSpring.setTarget(1f)
            scaleXSpring.setTarget(1.3f)
            scaleYSpring.setTarget(1.3f)
            trackPressSpring.setTarget(1.025f)
            glowSpring.setTarget(1f)
            wake()
        } else {
            positionSpring.snapTo(dragStartTarget)
            velocitySpring.snapTo(0f)
            pressSpring.snapTo(1f)
            scaleXSpring.snapTo(1.3f)
            scaleYSpring.snapTo(1.3f)
            trackPressSpring.snapTo(1.025f)
            glowSpring.snapTo(1f)
        }
    }

    fun drag(dx: Float, dy: Float, width: Float, height: Float, maxPanelPx: Float = 4f) {
        if (!isDragging || width <= 0f || height <= 0f) return
        val tabWidth = (width / itemCount).coerceAtLeast(1f)
        val nextTarget = (dragStartTarget + dx / tabWidth).coerceIn(0f, maxIndex.toFloat())
        targetIndex = floor(nextTarget + 0.5f).toInt().coerceIn(0, maxIndex)
        originX = (dragStartX + dx).coerceIn(0f, width)
        originY = (dragStartY + dy).coerceIn(0f, height)

        val rbY = rubberBand(dy, height) * 0.25f
        val panelPx = panelOffset(dx, width, maxPanelPx)
        trackYSpring.snapTo(rbY)
        trackXSpring.snapTo(panelPx)
        panelSpring.snapTo(panelPx)

        if (animEnabled) {
            positionSpring.setTarget(nextTarget)
            wake()
        } else {
            positionSpring.snapTo(nextTarget)
            velocitySpring.snapTo(0f)
        }
    }

    fun end(movedDistancePx: Float, tapSlopPx: Float, downIndex: Int): Int {
        val chosen = if (movedDistancePx < tapSlopPx) {
            downIndex.coerceIn(0, maxIndex)
        } else {
            floor(positionSpring.target + 0.5f).toInt().coerceIn(0, maxIndex)
        }
        isDragging = false
        targetIndex = chosen
        if (animEnabled) {
            positionSpring.setTarget(chosen.toFloat())
            releasePending = true
            panelSpring.setTarget(0f)
            trackYSpring.setTarget(0f)
            trackXSpring.setTarget(0f)
            trackPressSpring.setTarget(1f)
            glowSpring.setTarget(0f)
            wake()
        } else {
            snapRest(chosen.toFloat())
        }
        return chosen
    }

    fun cancel(restoreIndex: Int) {
        val clamped = restoreIndex.coerceIn(0, maxIndex)
        isDragging = false
        releasePending = false
        targetIndex = clamped
        if (animEnabled) {
            positionSpring.setTarget(clamped.toFloat())
            velocitySpring.setTarget(0f)
            pressSpring.setTarget(0f)
            scaleXSpring.setTarget(1f)
            scaleYSpring.setTarget(1f)
            panelSpring.setTarget(0f)
            trackYSpring.setTarget(0f)
            trackXSpring.setTarget(0f)
            trackPressSpring.setTarget(1f)
            glowSpring.setTarget(0f)
            wake()
        } else {
            snapRest(clamped.toFloat())
        }
    }

    fun advance(dtSeconds: Float): Boolean {
        val dt = dtSeconds.coerceIn(0f, MAX_DT_SECONDS)
        if (!animEnabled) {
            if (!isDragging) {
                snapRest(positionSpring.target)
            }
            return false
        }

        positionSpring.step(dt)

        val span = max(1, maxIndex).toFloat()
        val velocityTarget = if (isDragging) positionSpring.velocity / span else 0f
        velocitySpring.setTarget(velocityTarget)
        velocitySpring.step(dt)

        if (releasePending && abs(positionSpring.value - positionSpring.target) < span * RELEASE_THRESHOLD_RATIO) {
            releasePending = false
            pressSpring.setTarget(0f)
            scaleXSpring.setTarget(1f)
            scaleYSpring.setTarget(1f)
        }

        pressSpring.step(dt)
        scaleXSpring.step(dt)
        scaleYSpring.step(dt)
        panelSpring.step(dt)
        trackYSpring.step(dt)
        trackXSpring.step(dt)
        trackPressSpring.step(dt)
        glowSpring.step(dt)

        return !positionSpring.atRest ||
            !velocitySpring.atRest ||
            !pressSpring.atRest ||
            !scaleXSpring.atRest ||
            !scaleYSpring.atRest ||
            !panelSpring.atRest ||
            !trackYSpring.atRest ||
            !trackXSpring.atRest ||
            !trackPressSpring.atRest ||
            !glowSpring.atRest ||
            releasePending
    }

    fun computePillRect(width: Float, height: Float, insetPx: Float): NavPillRect {
        val speed = velocitySpring.value / 10f
        val pillScaleX = scaleXSpring.value / (1f - (speed * 0.75f).coerceIn(-0.2f, 0.2f))
        val pillScaleY = scaleYSpring.value * (1f - (speed * 0.25f).coerceIn(-0.2f, 0.2f))
        val tabWidth = (width - 2f * insetPx).coerceAtLeast(0f) / itemCount
        val itemHeight = (height - 2f * insetPx).coerceAtLeast(0f)
        val centerX = insetPx + (positionSpring.value + 0.5f) * tabWidth
        val centerY = insetPx + itemHeight * 0.5f
        val halfW = (tabWidth * pillScaleX * 0.5f).coerceAtLeast(0f)
        val halfH = (itemHeight * pillScaleY * 0.5f).coerceAtLeast(0f)
        val r = min(tabWidth, itemHeight) * 0.5f
        return NavPillRect(
            left = centerX - halfW,
            top = centerY - halfH,
            right = centerX + halfW,
            bottom = centerY + halfH,
            radiusX = (r * pillScaleX).coerceAtLeast(0f),
            radiusY = (r * pillScaleY).coerceAtLeast(0f)
        )
    }

    fun computePillPath(
        width: Float,
        height: Float,
        insetPx: Float,
        reusablePath: Path = Path()
    ): Path {
        val rect = computePillRect(width, height, insetPx)
        reusablePath.reset()
        reusablePath.addRoundRect(
            RoundRect(
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                cornerRadius = CornerRadius(rect.radiusX, rect.radiusY)
            )
        )
        return reusablePath
    }

    fun contentScaleFor(visualIndex: Int): Float {
        val proximity = (1f - abs(positionSpring.value - visualIndex)).coerceIn(0f, 1f)
        return 1f + 0.2f * pressSpring.value * proximity
    }

    fun trackScaleX(dragDy: Float): Float {
        val t = (abs(dragDy) / 700f).coerceIn(0f, 1f)
        return 1f - t * 0.08f
    }

    internal fun markRunning() {
        loopRunning = true
    }

    internal fun markIdle() {
        loopRunning = false
    }

    private fun wake() {
        if (!loopRunning) {
            tickVersion++
        }
    }

    private fun snapRest(target: Float) {
        releasePending = false
        positionSpring.snapTo(target)
        velocitySpring.snapTo(0f)
        pressSpring.snapTo(0f)
        scaleXSpring.snapTo(1f)
        scaleYSpring.snapTo(1f)
        panelSpring.snapTo(0f)
        trackYSpring.snapTo(0f)
        trackXSpring.snapTo(0f)
        trackPressSpring.snapTo(1f)
        glowSpring.snapTo(0f)
    }
}

private fun rubberBand(delta: Float, size: Float): Float {
    if (size <= 0f || delta == 0f) return 0f
    return sign(delta) * (1f - 1f / (abs(delta) * 0.14f / size + 1f)) * size
}

private fun cubicBezierCoord(u: Double, p1: Double, p2: Double): Double {
    val inv = 1.0 - u
    return 3.0 * inv * inv * u * p1 + 3.0 * inv * u * u * p2 + u * u * u
}

// Solves cubic-bezier(0.58, 1, 1, 1) x(u) = t by 10-step binary search.
private fun panelEase(t: Float): Float {
    val clamped = t.coerceIn(0f, 1f).toDouble()
    if (clamped <= 0.0) return 0f
    if (clamped >= 1.0) return 1f
    var lo = 0.0
    var hi = 1.0
    repeat(10) {
        val mid = (lo + hi) * 0.5
        if (cubicBezierCoord(mid, 0.58, 1.0) < clamped) {
            lo = mid
        } else {
            hi = mid
        }
    }
    return cubicBezierCoord((lo + hi) * 0.5, 1.0, 1.0).toFloat()
}

private fun panelOffset(rawPx: Float, width: Float, maxPanelPx: Float): Float {
    if (width <= 0f || maxPanelPx <= 0f || rawPx == 0f) return 0f
    return sign(rawPx) * panelEase(abs(rawPx) / width) * maxPanelPx
}

@Composable
internal fun rememberNavPillMotion(
    selectedIndex: Int,
    itemCount: Int,
    animEnabled: Boolean
): NavPillMotion {
    val motion = remember {
        NavPillMotion(
            initialIndex = selectedIndex,
            initialCount = itemCount,
            animEnabled = animEnabled
        )
    }
    SideEffect {
        motion.animEnabled = animEnabled
        motion.syncItemCount(itemCount)
        motion.setSelected(selectedIndex, animate = animEnabled)
    }
    LaunchedEffect(motion, motion.tickVersion, animEnabled) {
        if (!animEnabled) {
            motion.markIdle()
            motion.advance(0f)
            return@LaunchedEffect
        }
        motion.markRunning()
        try {
            var lastFrameNanos = withFrameNanos { it }
            var keepGoing = motion.advance(0f)
            while (keepGoing) {
                val frameNanos = withFrameNanos { it }
                val dt = ((frameNanos - lastFrameNanos) * 1e-9).toFloat()
                lastFrameNanos = frameNanos
                keepGoing = motion.advance(dt)
            }
        } finally {
            motion.markIdle()
        }
    }
    return motion
}

internal fun DrawScope.drawNavPillGlow(
    originX: Float,
    originY: Float,
    glowOpacity: Float,
    accentColor: Color,
    radiusPx: Float
) {
    if (glowOpacity <= 0.005f || radiusPx <= 0f) return
    val baseAlpha = (0.15f * glowOpacity * accentColor.alpha).coerceIn(0f, 1f)
    if (baseAlpha <= 0f) return
    val center = Offset(originX, originY)
    drawCircle(
        brush = Brush.radialGradient(
            0f to accentColor.copy(alpha = baseAlpha),
            0.45f to accentColor.copy(alpha = baseAlpha * 0.43f),
            1f to Color.Transparent,
            center = center,
            radius = radiusPx
        ),
        radius = radiusPx,
        center = center
    )
}
