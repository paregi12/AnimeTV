package com.paregi.animetv.core.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.paregi.animetv.LocalNavHazeState
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.PlatformGlassBarSurface
import com.paregi.animetv.PlatformVoiceSearchButton
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.LocalGlassGlow
import com.paregi.animetv.core.theme.LocalTransparentTabs
import com.paregi.animetv.core.theme.blendColors
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.ui.FloatingPillActiveTint
import com.paregi.animetv.core.ui.FloatingPillBg
import com.paregi.animetv.core.ui.FloatingPillBgSolid
import com.paregi.animetv.core.ui.FloatingPillFocusBg
import com.paregi.animetv.core.ui.FloatingPillHairline
import com.paregi.animetv.core.ui.FloatingPillMutedInk
import com.paregi.animetv.domain.AppSettings
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.domain.UserProfile
import com.paregi.animetv.features.profile.ProfileAvatar
import com.paregi.animetv.features.profile.parentalRatingShortNames
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.platformClockLabel
import com.paregi.animetv.smoothFrames
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

internal enum class Section(val label: String, val icon: String) {
    Home("Home", IconGlyphs.Home),
    Search("Search", IconGlyphs.Search),
    MyList("MyList", IconGlyphs.MyList),
    Schedule("Schedule", IconGlyphs.Schedule),
    Settings("Settings", IconGlyphs.Settings)
}

@Composable
internal fun AppHeader(
    selected: Section,
    tvLayout: Boolean,
    portraitLayout: Boolean,
    headerScrolled: Boolean,
    showClock: Boolean,
    directPageSwitch: Boolean,
    directSidebar: Boolean,
    sidebarOpen: Boolean,
    showVoiceSearch: Boolean,
    onOpenSidebar: () -> Unit,
    onVoiceSearchResult: (String) -> Unit,
    onSelect: (Section) -> Unit,
    onSectionActionRequest: (Section) -> Unit = {},
    onRefreshSchedule: () -> Unit = {},
    headerFocusRequester: FocusRequester? = null,
    onNavigateDown: (() -> Boolean)? = null,
    lastFocusedSection: Section? = null,
    onHeaderSectionFocused: ((Section) -> Unit)? = null
) {
    if (portraitLayout) {
        PortraitNavCapsule(
            selected = selected,
            headerScrolled = headerScrolled,
            onOpenSidebar = onOpenSidebar,
            onSelect = onSelect,
            onSectionActionRequest = onSectionActionRequest,
            onRefreshSchedule = onRefreshSchedule
        )
    } else {
        TvHeader(
            selected = selected,
            tvLayout = tvLayout,
            headerScrolled = headerScrolled,
            showClock = showClock,
            directPageSwitch = directPageSwitch,
            directSidebar = directSidebar,
            sidebarOpen = sidebarOpen,
            showVoiceSearch = showVoiceSearch,
            onOpenSidebar = onOpenSidebar,
            onVoiceSearchResult = onVoiceSearchResult,
            onSelect = onSelect,
            onSectionActionRequest = onSectionActionRequest,
            onRefreshSchedule = onRefreshSchedule,
            headerFocusRequester = headerFocusRequester,
            onNavigateDown = onNavigateDown,
            lastFocusedSection = lastFocusedSection,
            onHeaderSectionFocused = onHeaderSectionFocused
        )
    }
}

@Stable
private class NavSlidingPillState {
    val startLeftPx = Animatable(0f)
    val endRightPx = Animatable(0f)
    val shown = Animatable(0f)
    val lift = Animatable(0f)
}

@Composable
private fun rememberNavSlidingPillState(
    targetStartPx: Float?,
    targetEndPx: Float?,
    lifted: Boolean,
    animEnabled: Boolean,
    fadeDurationMs: Int,
    easing: Easing
): NavSlidingPillState {
    val state = remember { NavSlidingPillState() }

    LaunchedEffect(targetStartPx, targetEndPx, animEnabled) {
        if (targetStartPx == null || targetEndPx == null || targetEndPx <= targetStartPx) {
            if (animEnabled) {
                state.shown.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = fadeDurationMs, easing = easing)
                )
            } else {
                state.shown.snapTo(0f)
            }
            return@LaunchedEffect
        }

        // Snap bounds while hidden so re-entering from an off-strip section does not sweep from 0.
        val wasHidden = state.shown.value <= 0.01f
        if (wasHidden || !animEnabled) {
            state.startLeftPx.snapTo(targetStartPx)
            state.endRightPx.snapTo(targetEndPx)
            if (animEnabled) {
                state.shown.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = fadeDurationMs, easing = easing)
                )
            } else {
                state.shown.snapTo(1f)
            }
        } else {
            val currentCenter = (state.startLeftPx.value + state.endRightPx.value) * 0.5f
            val targetCenter = (targetStartPx + targetEndPx) * 0.5f
            val movingRight = targetCenter >= currentCenter
            val leadSpec = spring<Float>(dampingRatio = 0.74f, stiffness = 760f)
            val trailSpec = spring<Float>(dampingRatio = 0.78f, stiffness = 340f)
            smoothFrames {
                if (state.shown.value < 0.99f) {
                    launch {
                        state.shown.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = fadeDurationMs, easing = easing)
                        )
                    }
                }
                launch {
                    state.startLeftPx.animateTo(
                        targetValue = targetStartPx,
                        animationSpec = if (movingRight) trailSpec else leadSpec
                    )
                }
                launch {
                    state.endRightPx.animateTo(
                        targetValue = targetEndPx,
                        animationSpec = if (movingRight) leadSpec else trailSpec
                    )
                }
            }
        }
    }

    LaunchedEffect(lifted, animEnabled) {
        val targetLift = if (lifted) 1f else 0f
        if (animEnabled) {
            smoothFrames {
                state.lift.animateTo(
                    targetValue = targetLift,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f)
                )
            }
        } else {
            state.lift.snapTo(targetLift)
        }
    }

    return state
}

private fun Modifier.drawHeaderUnderline(
    lineThickness: Dp,
    topOffset: Dp,
    progressProvider: () -> Float
): Modifier = drawWithContent {
    drawContent()
    val progress = progressProvider()
    if (progress > 0.01f) {
        val lineW = size.width * 0.60f * progress
        val lineH = lineThickness.toPx()
        val left = (size.width - lineW) / 2f
        val top = size.height + topOffset.toPx()
        drawRect(
            color = Color.White.copy(alpha = progress),
            topLeft = Offset(left, top),
            size = Size(lineW, lineH)
        )
    }
}

private fun DrawScope.drawNavSlidingPill(
    state: NavSlidingPillState,
    swellPx: Float = 0f,
    pillColor: Color = FloatingPillActiveTint,
    showInnerRim: Boolean = false
) {
    val alphaProgress = state.shown.value
    if (alphaProgress <= 0.01f) return
    val left = state.startLeftPx.value
    val right = state.endRightPx.value
    if (right - left <= 1f) return
    val liftValue = state.lift.value
    val swell = liftValue * swellPx
    val pillLeft = left - swell * 0.6f
    val pillTop = -swell
    val pillWidth = (right - left) + swell * 1.2f
    val pillHeight = size.height + swell * 2f
    val radius = pillHeight * 0.5f
    val baseAlpha = if (showInnerRim) 0.16f else pillColor.alpha
    val tintAlpha = (baseAlpha + 0.08f * liftValue) * alphaProgress
    drawRoundRect(
        color = pillColor.copy(alpha = tintAlpha),
        topLeft = Offset(pillLeft, pillTop),
        size = Size(pillWidth, pillHeight),
        cornerRadius = CornerRadius(radius, radius)
    )
    if (showInnerRim) {
        val strokeW = 0.75.dp.toPx()
        val halfStroke = strokeW * 0.5f
        val innerH = (pillHeight - strokeW).coerceAtLeast(0f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.24f * alphaProgress),
                1f to pillColor.copy(alpha = 0.08f * alphaProgress)
            ),
            topLeft = Offset(pillLeft + halfStroke, pillTop + halfStroke),
            size = Size((pillWidth - strokeW).coerceAtLeast(0f), innerH),
            cornerRadius = CornerRadius(innerH * 0.5f, innerH * 0.5f),
            style = Stroke(strokeW)
        )
    }
}

@Composable
private fun PortraitNavCapsule(
    selected: Section,
    headerScrolled: Boolean,
    onOpenSidebar: () -> Unit,
    onSelect: (Section) -> Unit,
    onSectionActionRequest: (Section) -> Unit,
    onRefreshSchedule: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val perfEffects = LocalPerformanceEffects.current
    val shadowsDisabled = perfEffects.performanceEffectDisabled(2)
    val transparentTabs = LocalTransparentTabs.current
    val glassGlow = LocalGlassGlow.current
    val animEnabled = tokens.tim3s > 0
    val hideDistance = tokens.vh * 12f + tokens.sysNavHeight
    val scrollOffsetYState = animateDpAsState(
        targetValue = if (headerScrolled) hideDistance else 0.dp,
        animationSpec = if (animEnabled) {
            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        } else {
            snap()
        }
    )
    val density = LocalDensity.current
    val tabs = remember {
        listOf(
            Section.Home,
            Section.MyList,
            Section.Search,
            Section.Schedule,
            Section.Settings
        )
    }
    val handleTabClick: (Section) -> Unit = { tab ->
        when {
            tab == Section.Schedule && selected == Section.Schedule -> onRefreshSchedule()
            (tab == Section.Home || tab == Section.MyList) && selected == tab -> {
                onSectionActionRequest(tab)
            }
            else -> onSelect(tab)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = tokens.sysNavHeight + tokens.vh * 2f)
            .graphicsLayer {
                translationY = with(density) { scrollOffsetYState.value.toPx() }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        if (transparentTabs) {
            val navHazeState = LocalNavHazeState.current
            val glowStrength by animateFloatAsState(
                targetValue = if (glassGlow) 1f else 0f,
                animationSpec = if (animEnabled) {
                    tween(durationMillis = 420, easing = tokens.easing)
                } else {
                    snap()
                }
            )
            val isNarrow = maxWidth < 400.dp
            val iconSize = if (isNarrow) 22.dp else 24.dp
            val menuSize = if (isNarrow) 38.dp else 40.dp
            val stripHeight = 48.dp
            val selectedIndex = tabs.indexOf(selected)
            val motion = rememberNavPillMotion(
                selectedIndex = selectedIndex,
                itemCount = tabs.size,
                animEnabled = animEnabled
            )
            var capsuleSize by remember { mutableStateOf(IntSize.Zero) }
            var stripOffsetInCapsule by remember { mutableStateOf(Offset.Zero) }
            val capsulePadPx = with(density) { 4.dp.toPx() }
            val glowRadiusPx = with(density) { 300.dp.toPx() }

            Box(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .onSizeChanged { capsuleSize = it }
                    .graphicsLayer {
                        val trackScale = motion.trackPress
                        val dyDp = abs(motion.trackOffsetY) * 4f / density.density
                        val stretchX = motion.trackScaleX(dyDp)
                        val originFracX = if (capsuleSize.width > 0) {
                            ((capsulePadPx + stripOffsetInCapsule.x + motion.originX) / capsuleSize.width).coerceIn(0f, 1f)
                        } else {
                            0.5f
                        }
                        transformOrigin = TransformOrigin(originFracX, 0.5f)
                        scaleX = trackScale * stretchX
                        scaleY = trackScale
                        translationX = motion.panel
                        translationY = motion.trackOffsetY
                    }
                    .then(
                        if (!shadowsDisabled) {
                            Modifier.shadow(12.dp, CircleShape, clip = false)
                        } else Modifier
                    )
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .drawWithContent {
                            drawContent()
                            if (glowStrength > 0.005f) {
                                drawNavPillGlow(
                                    originX = capsulePadPx + stripOffsetInCapsule.x + motion.originX,
                                    originY = capsulePadPx + stripOffsetInCapsule.y + motion.originY,
                                    glowOpacity = motion.glow * glowStrength,
                                    accentColor = colors.accent1,
                                    radiusPx = glowRadiusPx
                                )
                            }
                        }
                ) {
                    PlatformGlassBarSurface(
                        hazeState = navHazeState,
                        modifier = Modifier.matchParentSize(),
                        glowStrength = glowStrength
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PortraitNavIcon(
                        icon = IconGlyphs.Menu,
                        active = false,
                        transparentTabs = true,
                        width = menuSize,
                        height = menuSize,
                        pressHighlight = true,
                        iconSizeDp = iconSize,
                        onClick = onOpenSidebar
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(24.dp)
                            .background(FloatingPillHairline)
                    )
                    Spacer(Modifier.width(4.dp))

                    TransparentPortraitTabStrip(
                        tabs = tabs,
                        selected = selected,
                        selectedIndex = selectedIndex,
                        motion = motion,
                        stripHeight = stripHeight,
                        iconSize = iconSize,
                        glowStrength = glowStrength,
                        glowRadiusPx = glowRadiusPx,
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { coords ->
                                stripOffsetInCapsule = coords.positionInParent()
                            },
                        onSelect = onSelect,
                        onTabClick = handleTabClick
                    )
                }
            }
        } else {
            val capsuleShape = remember(tokens.vh) { RoundedCornerShape(tokens.vh * 10f) }
            val navVh = minOf(
                tokens.vh,
                ((maxWidth - 16.dp).coerceAtLeast(160.dp)) / 35.5f
            )
            val originalIconSize = navVh * 5f
            Row(
                modifier = Modifier
                    .then(
                        if (!shadowsDisabled) {
                            Modifier.shadow(tokens.vh * 0.08f, capsuleShape, clip = false)
                        } else Modifier
                    )
                    .clip(capsuleShape)
                    .background(Color(0xFF222222))
                    .padding(
                        start = navVh * 0.3f,
                        top = navVh * 0.9f,
                        end = navVh * 0.7f,
                        bottom = navVh * 0.6f
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PortraitNavIcon(
                    icon = IconGlyphs.Menu,
                    active = false,
                    transparentTabs = false,
                    width = originalIconSize,
                    height = originalIconSize,
                    unitVh = navVh,
                    onClick = onOpenSidebar
                )

                Spacer(Modifier.width(navVh * 1.5f))

                tabs.forEach { tab ->
                    val selectable = tab == Section.Home || tab == Section.MyList || tab == Section.Schedule
                    PortraitNavIcon(
                        icon = tab.icon,
                        active = selectable && selected == tab,
                        transparentTabs = false,
                        width = originalIconSize,
                        height = originalIconSize,
                        unitVh = navVh,
                        onClick = { handleTabClick(tab) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TransparentPortraitTabStrip(
    tabs: List<Section>,
    selected: Section,
    selectedIndex: Int,
    motion: NavPillMotion,
    stripHeight: Dp,
    iconSize: Dp,
    glowStrength: Float,
    glowRadiusPx: Float,
    modifier: Modifier = Modifier,
    onSelect: (Section) -> Unit,
    onTabClick: (Section) -> Unit
) {
    val colors = LocalAnimeTvColors.current
    val density = LocalDensity.current
    val playClickSound = LocalNavigationSound.current
    val currentTabs by rememberUpdatedState(tabs)
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnTabClick by rememberUpdatedState(onTabClick)
    val currentPlayClickSound by rememberUpdatedState(playClickSound)
    val inactivePillPath = remember { Path() }
    val activePillPath = remember { Path() }
    val maxPanelPx = with(density) { 4.dp.toPx() }
    val pillBleedPx = with(density) { 2.5.dp.toPx() }

    Box(
        modifier = modifier
            .height(stripHeight)
            .pointerInput(motion) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    val stripW = size.width.toFloat()
                    val stripH = size.height.toFloat()
                    val slotW = (stripW / currentTabs.size).takeIf { it > 0f } ?: return@awaitEachGesture
                    val downIndex = (down.position.x / slotW).toInt().coerceIn(0, currentTabs.lastIndex)
                    val touchSlop = viewConfiguration.touchSlop
                    motion.begin(down.position.x, down.position.y, stripW, stripH, downIndex)
                    var claimed = false
                    var finished = false
                    var maxMoved = 0f
                    try {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            if (!motion.isDragging) {
                                finished = true
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (event.changes.count { it.pressed } > 1) break
                            val delta = change.position - down.position
                            val dist = maxOf(abs(delta.x), abs(delta.y))
                            if (dist > maxMoved) maxMoved = dist
                            if (dist > touchSlop) claimed = true
                            if (claimed) change.consume()
                            awaitPointerEvent(pass = PointerEventPass.Main)
                            if (!motion.isDragging) {
                                finished = true
                                break
                            }
                            if (change.isConsumed && !claimed) break
                            if (!change.pressed) {
                                val chosen = motion.end(if (claimed) maxMoved else 0f, touchSlop, downIndex)
                                finished = true
                                val targetTab = currentTabs[chosen]
                                if (!claimed) {
                                    currentPlayClickSound()
                                    currentOnTabClick(targetTab)
                                } else if (targetTab != currentSelected) {
                                    currentPlayClickSound()
                                    currentOnSelect(targetTab)
                                }
                                change.consume()
                                break
                            }
                            motion.drag(delta.x, delta.y, stripW, stripH, maxPanelPx = maxPanelPx)
                        }
                    } finally {
                        if (!finished) {
                            val restore = currentTabs.indexOf(currentSelected).coerceAtLeast(0)
                            motion.cancel(restore)
                        }
                    }
                }
            }
    ) {
        Row(
            modifier = Modifier
                .matchParentSize()
                .selectableGroup()
                .drawWithContent {
                    if (size.width > 0f && size.height > 0f) {
                        val path = buildClampedPillPath(motion, size.width, size.height, pillBleedPx, inactivePillPath)
                        clipPath(path, ClipOp.Difference) {
                            this@drawWithContent.drawContent()
                        }
                    } else {
                        drawContent()
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            role = Role.Tab
                            this.selected = index == selectedIndex
                            contentDescription = tab.label
                            onClick {
                                playClickSound()
                                onTabClick(tab)
                                true
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    PortraitTabLabelContent(
                        tab = tab,
                        color = FloatingPillMutedInk,
                        iconSize = iconSize
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .matchParentSize()
                .clearAndSetSemantics {}
                .drawWithContent {
                    if (size.width > 0f && size.height > 0f) {
                        val path = buildClampedPillPath(motion, size.width, size.height, pillBleedPx, activePillPath)
                        val padX = 48.dp.toPx()
                        val padY = 16.dp.toPx()
                        clipPath(path, ClipOp.Intersect) {
                            drawRect(
                                color = colors.accent1.copy(alpha = 0.15f),
                                topLeft = Offset(-padX, -padY),
                                size = Size(size.width + padX * 2f, size.height + padY * 2f)
                            )
                            if (glowStrength > 0.005f) {
                                drawNavPillGlow(
                                    originX = motion.originX,
                                    originY = motion.originY,
                                    glowOpacity = motion.glow * glowStrength,
                                    accentColor = colors.accent1,
                                    radiusPx = glowRadiusPx
                                )
                            }
                            this@drawWithContent.drawContent()
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val s = motion.contentScaleFor(index)
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center
                ) {
                    PortraitTabLabelContent(
                        tab = tab,
                        color = colors.accent1,
                        iconSize = iconSize
                    )
                }
            }
        }
    }
}

private fun buildClampedPillPath(
    motion: NavPillMotion,
    width: Float,
    height: Float,
    bleedPx: Float,
    outPath: Path
): Path {
    val rect = motion.computePillRect(width, height, 0f)
    val top = rect.top.coerceAtLeast(-bleedPx)
    val bottom = rect.bottom.coerceAtMost(height + bleedPx)
    val left = rect.left.coerceAtLeast(-bleedPx)
    val right = rect.right.coerceAtMost(width + bleedPx)
    val maxR = minOf((bottom - top) * 0.5f, (right - left) * 0.5f).coerceAtLeast(0f)
    outPath.reset()
    outPath.addRoundRect(
        RoundRect(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            cornerRadius = CornerRadius(rect.radiusX.coerceIn(0f, maxR), rect.radiusY.coerceIn(0f, maxR))
        )
    )
    return outPath
}

@Composable
private fun PortraitTabLabelContent(
    tab: Section,
    color: Color,
    iconSize: Dp
) {
    Text(
        text = tab.icon,
        fontFamily = LocalIconFont.current,
        color = color,
        fontSize = fsSp(iconSize),
        lineHeight = fsSp(iconSize) * 1.1f
    )
}

@Composable
private fun PortraitNavIcon(
    icon: String,
    active: Boolean,
    transparentTabs: Boolean,
    width: Dp,
    height: Dp,
    unitVh: Dp = LocalAnimeTvTokens.current.vh,
    pressHighlight: Boolean = false,
    iconSizeDp: Dp? = null,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val playClickSound = LocalNavigationSound.current

    val iconColor = if (transparentTabs) {
        when {
            active || hovered || pressed -> Color.White
            pressHighlight -> Color.White.copy(alpha = 0.85f)
            else -> FloatingPillMutedInk
        }
    } else {
        if (hovered || pressed) Color.White else Color.White.copy(alpha = 0.8f)
    }
    val bgColor = if (transparentTabs) {
        when {
            pressHighlight && pressed -> FloatingPillActiveTint
            hovered -> FloatingPillFocusBg
            else -> Color.Transparent
        }
    } else {
        if (pressed) Color.Black.copy(alpha = 0.4f) else Color.Transparent
    }
    val clipShape = if (transparentTabs) {
        CircleShape
    } else {
        remember(unitVh) { RoundedCornerShape(unitVh * 4f) }
    }
    val baseModifier = if (transparentTabs) {
        Modifier.size(width = width, height = height)
    } else {
        Modifier
            .padding(start = unitVh * 0.5f)
            .drawHeaderUnderline(
                lineThickness = unitVh * 0.25f,
                topOffset = unitVh * 0.25f
            ) { if (active) 1f else 0f }
            .size(width = width, height = height)
    }
    val resolvedIconDp = iconSizeDp ?: tokens.fs25

    Box(
        modifier = baseModifier
            .clip(clipShape)
            .background(bgColor)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                playClickSound()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = icon,
            fontFamily = LocalIconFont.current,
            color = iconColor,
            fontSize = fsSp(resolvedIconDp),
            lineHeight = fsSp(resolvedIconDp) * 1.15f
        )
    }
}

@Composable
private fun TvHeader(
    selected: Section,
    tvLayout: Boolean,
    headerScrolled: Boolean,
    showClock: Boolean,
    directPageSwitch: Boolean,
    directSidebar: Boolean,
    sidebarOpen: Boolean,
    showVoiceSearch: Boolean,
    onOpenSidebar: () -> Unit,
    onVoiceSearchResult: (String) -> Unit,
    onSelect: (Section) -> Unit,
    onSectionActionRequest: (Section) -> Unit,
    onRefreshSchedule: () -> Unit,
    headerFocusRequester: FocusRequester? = null,
    onNavigateDown: (() -> Boolean)? = null,
    lastFocusedSection: Section? = null,
    onHeaderSectionFocused: ((Section) -> Unit)? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val density = LocalDensity.current
    val perfEffects = LocalPerformanceEffects.current
    val shadowsDisabled = perfEffects.performanceEffectDisabled(2)
    val textShadowDisabled = perfEffects.performanceEffectDisabled(4)
    val transparentTabs = LocalTransparentTabs.current
    val glassGlow = LocalGlassGlow.current
    val animEnabled = tokens.tim3s > 0
    val headerShadow = remember(textShadowDisabled, tokens.vw) {
        if (textShadowDisabled) null
        else Shadow(
            color = Color.Black,
            offset = Offset(0f, with(density) { (tokens.vw * 0.1f).toPx() }),
            blurRadius = with(density) { (tokens.vw * 0.2f).toPx() }
        )
    }

    val scrollOffsetYState = animateDpAsState(
        targetValue = if (headerScrolled) -tokens.vw * 10f else 0.dp,
        animationSpec = if (animEnabled) {
            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        } else {
            snap()
        }
    )

    var logoFocused by remember { mutableStateOf(false) }
    val logoInteraction = remember { MutableInteractionSource() }
    val logoHovered by logoInteraction.collectIsHoveredAsState()
    var autoOpenedSidebar by remember { mutableStateOf(false) }

    LaunchedEffect(sidebarOpen, logoFocused) {
        if (!sidebarOpen && !logoFocused) {
            autoOpenedSidebar = false
        }
    }

    val logoActive = logoFocused || logoHovered
    val logoOpacityState = animateFloatAsState(
        targetValue = if (logoActive) 1f else 0.7f,
        animationSpec = tween(durationMillis = tokens.tim2s, easing = tokens.easing)
    )
    val menuIconAlphaState = animateFloatAsState(
        targetValue = if (logoActive) 1f else 0f,
        animationSpec = tween(durationMillis = tokens.tim2s, easing = tokens.easing)
    )
    val menuIconRotationState = animateFloatAsState(
        targetValue = if (logoActive) 0f else -90f,
        animationSpec = tween(durationMillis = tokens.tim2s, easing = tokens.easing)
    )
    val showMenuIcon by remember { derivedStateOf { menuIconAlphaState.value > 0.01f } }
    var internalLastSection by remember { mutableStateOf<Section?>(null) }
    val effectiveLastSection = lastFocusedSection ?: internalLastSection
    val targetReturnSection = effectiveLastSection ?: selected.takeIf { it != Section.Settings } ?: Section.Home
    val mainSections = remember { listOf(Section.Search, Section.Home, Section.MyList) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = with(density) { scrollOffsetYState.value.toPx() }
            }
            .focusProperties { canFocus = !headerScrolled }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    event.key == Key.DirectionDown &&
                    onNavigateDown != null
                ) {
                    onNavigateDown()
                } else false
            }
            .padding(
                start = tokens.vw * 5f,
                end = tokens.vw * 5f,
                top = if (transparentTabs) tokens.vw * 2.5f else tokens.vw * 3f,
                bottom = 0.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .padding(end = tokens.vw * 0.4f)
                .hoverable(logoInteraction)
                .onFocusChanged { focusState ->
                    val active = focusState.hasFocus
                    logoFocused = active
                    if (active && tvLayout && directSidebar && !sidebarOpen && !autoOpenedSidebar) {
                        autoOpenedSidebar = true
                        onOpenSidebar()
                    }
                }
                .navigationClickable(onClick = onOpenSidebar),
            contentAlignment = Alignment.CenterStart
        ) {
            if (showMenuIcon) {
                Text(
                    text = IconGlyphs.Menu,
                    fontFamily = LocalIconFont.current,
                    color = Color.White,
                    fontSize = fsSp(tokens.fs12),
                    lineHeight = fsSp(tokens.fs12) * 1.15f,
                    style = TextStyle(shadow = headerShadow),
                    modifier = Modifier
                        .offset(x = -(tokens.vw * 0.2f + tokens.fs20))
                        .graphicsLayer {
                            alpha = menuIconAlphaState.value
                            rotationZ = menuIconRotationState.value
                        }
                )
            }
            Text(
                text = "AnimeTV",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = fsSp(tokens.fs20),
                lineHeight = fsSp(tokens.fs20) * 1.15f,
                style = TextStyle(shadow = headerShadow),
                modifier = Modifier.graphicsLayer { alpha = logoOpacityState.value }
            )
        }

        if (showVoiceSearch) {
            Spacer(Modifier.width(tokens.vw * 0.5f))
            PlatformVoiceSearchButton(
                onResult = onVoiceSearchResult,
                inlineSearchBar = true,
                iconColor = Color.White,
                iconSize = fsSp(tokens.fs17)
            )
        }

        if (transparentTabs) {
            val navHazeState = LocalNavHazeState.current
            val headerGlowStrength by animateFloatAsState(
                targetValue = if (glassGlow) 1f else 0f,
                animationSpec = if (animEnabled) {
                    tween(durationMillis = 420, easing = tokens.easing)
                } else {
                    snap()
                }
            )
            val tabBounds = remember { mutableStateListOf<Pair<Float, Float>?>(null, null, null) }
            val selectedTabIndex = mainSections.indexOf(selected)
            val activeTabSpan = if (selectedTabIndex in mainSections.indices) tabBounds[selectedTabIndex] else null
            val tabPillState = rememberNavSlidingPillState(
                targetStartPx = activeTabSpan?.first,
                targetEndPx = activeTabSpan?.second,
                lifted = false,
                animEnabled = animEnabled,
                fadeDurationMs = tokens.tim2s,
                easing = tokens.easing
            )

            Spacer(Modifier.width(tokens.vw * 1.45f))

            Box(
                modifier = Modifier
                    .then(
                        if (!shadowsDisabled) {
                            Modifier.shadow(tokens.vw * 0.5f, CircleShape, clip = false)
                        } else Modifier
                    )
            ) {
                PlatformGlassBarSurface(
                    hazeState = navHazeState,
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape),
                    glowStrength = headerGlowStrength
                )
                Row(
                    modifier = Modifier
                        .padding(horizontal = tokens.vw * 0.45f, vertical = tokens.vw * 0.35f)
                        .drawBehind {
                            drawNavSlidingPill(
                                state = tabPillState,
                                pillColor = colors.accent1,
                                showInnerRim = glassGlow
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(tokens.vw * 0.65f)
                ) {
                    TvHeaderMainTabs(
                        mainSections = mainSections,
                        selected = selected,
                        transparentTabs = true,
                        directPageSwitch = directPageSwitch,
                        headerShadow = headerShadow,
                        targetReturnSection = targetReturnSection,
                        headerFocusRequester = headerFocusRequester,
                        onFocused = { item ->
                            internalLastSection = item
                            onHeaderSectionFocused?.invoke(item)
                        },
                        onSelect = onSelect,
                        onSectionActionRequest = onSectionActionRequest,
                        onTabBoundsChanged = { index, span ->
                            if (tabBounds[index] != span) {
                                tabBounds[index] = span
                            }
                        }
                    )
                }
            }
        } else {
            TvHeaderMainTabs(
                mainSections = mainSections,
                selected = selected,
                transparentTabs = false,
                directPageSwitch = directPageSwitch,
                headerShadow = headerShadow,
                targetReturnSection = targetReturnSection,
                headerFocusRequester = headerFocusRequester,
                onFocused = { item ->
                    internalLastSection = item
                    onHeaderSectionFocused?.invoke(item)
                },
                onSelect = onSelect,
                onSectionActionRequest = onSectionActionRequest
            )
        }

        Spacer(Modifier.weight(1f))
        val rightItemGap = if (transparentTabs) tokens.vw * 1.45f else tokens.vw * 1f

        TvHeaderIconItem(
            section = Section.Schedule,
            tooltip = "Airing Schedule",
            selected = selected == Section.Schedule,
            transparentTabs = transparentTabs,
            directPageSwitch = directPageSwitch,
            shadowsDisabled = shadowsDisabled,
            headerShadow = headerShadow,
            focusRequester = if (targetReturnSection == Section.Schedule) headerFocusRequester else null,
            onFocused = {
                internalLastSection = Section.Schedule
                onHeaderSectionFocused?.invoke(Section.Schedule)
            },
            onFocusSelect = {
                if (directPageSwitch && selected != Section.Schedule) {
                    onSelect(Section.Schedule)
                }
            },
            onClick = {
                if (selected == Section.Schedule) onRefreshSchedule()
                else onSelect(Section.Schedule)
            }
        )

        Spacer(Modifier.width(rightItemGap))

        TvHeaderIconItem(
            section = Section.Settings,
            tooltip = "Settings",
            selected = false,
            transparentTabs = transparentTabs,
            directPageSwitch = false,
            shadowsDisabled = shadowsDisabled,
            headerShadow = headerShadow,
            focusRequester = if (targetReturnSection == Section.Settings) headerFocusRequester else null,
            onFocused = {
                internalLastSection = Section.Settings
                onHeaderSectionFocused?.invoke(Section.Settings)
            },
            onFocusSelect = {},
            onClick = { onSelect(Section.Settings) }
        )

        if (showClock) {
            Spacer(Modifier.width(rightItemGap))
            ClockLabel(headerShadow = headerShadow)
        }
    }
}

@Composable
private fun TvHeaderMainTabs(
    mainSections: List<Section>,
    selected: Section,
    transparentTabs: Boolean,
    directPageSwitch: Boolean,
    headerShadow: Shadow?,
    targetReturnSection: Section,
    headerFocusRequester: FocusRequester?,
    onFocused: (Section) -> Unit,
    onSelect: (Section) -> Unit,
    onSectionActionRequest: (Section) -> Unit,
    onTabBoundsChanged: ((Int, Pair<Float, Float>) -> Unit)? = null
) {
    mainSections.forEachIndexed { index, item ->
        val isSelected = selected == item
        TvHeaderItem(
            section = item,
            selected = isSelected,
            transparentTabs = transparentTabs,
            directPageSwitch = directPageSwitch,
            headerShadow = headerShadow,
            focusRequester = if (targetReturnSection == item) headerFocusRequester else null,
            modifier = if (onTabBoundsChanged != null) {
                Modifier.onGloballyPositioned { coords ->
                    val left = coords.positionInParent().x
                    val right = left + coords.size.width.toFloat()
                    onTabBoundsChanged(index, left to right)
                }
            } else Modifier,
            onFocused = { onFocused(item) },
            onFocusSelect = {
                if (item != Section.Search && directPageSwitch && !isSelected) {
                    onSelect(item)
                }
            },
            onClick = {
                when {
                    item == Section.Search -> onSelect(Section.Search)
                    isSelected -> onSectionActionRequest(item)
                    else -> onSelect(item)
                }
            }
        )
    }
}

@Composable
private fun ClockLabel(headerShadow: Shadow?) {
    val tokens = LocalAnimeTvTokens.current
    var time by remember { mutableStateOf(platformClockLabel()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            time = platformClockLabel()
        }
    }
    Text(
        text = time,
        color = Color.White,
        fontSize = fsSp(tokens.fs20),
        lineHeight = fsSp(tokens.fs20) * 1.15f,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.End,
        style = TextStyle(shadow = headerShadow),
        modifier = Modifier.widthIn(min = tokens.vw * 8f)
    )
}

@Composable
private fun TvHeaderItem(
    section: Section,
    selected: Boolean,
    transparentTabs: Boolean,
    directPageSwitch: Boolean,
    headerShadow: Shadow?,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    onFocusSelect: () -> Unit,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val isActive = focused || hovered
    val underlineProgressState = if (!transparentTabs) {
        animateFloatAsState(
            targetValue = if (selected && !isActive) 1f else 0f,
            animationSpec = if (tokens.tim3s > 0) {
                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
            } else {
                snap()
            }
        )
    } else null

    val pillShape = if (transparentTabs) {
        CircleShape
    } else {
        remember(tokens.vw) { RoundedCornerShape(tokens.vw * 2f) }
    }
    val pillBg = if (transparentTabs) {
        when {
            focused -> Color.White
            hovered -> FloatingPillFocusBg
            else -> Color.Transparent
        }
    } else {
        if (isActive) Color.White else Color.Transparent
    }
    val fgColor = when {
        focused -> colors.primary1
        hovered && transparentTabs -> Color.White
        hovered -> colors.accent1
        transparentTabs && selected -> colors.accent1
        transparentTabs -> FloatingPillMutedInk
        else -> Color.White
    }
    val fontWeight = if (transparentTabs && (selected || focused)) FontWeight.SemiBold else FontWeight.Normal
    val textShadow = if (transparentTabs || isActive) null else headerShadow
    val textStyle = LocalTextStyle.current.let { base ->
        if (textShadow != null) base.copy(shadow = textShadow) else base
    }
    val outerModifier = if (transparentTabs) {
        modifier
    } else {
        modifier
            .padding(end = tokens.vw * 0.4f)
            .drawHeaderUnderline(
                lineThickness = tokens.vw * 0.25f,
                topOffset = tokens.vw * 0.25f
            ) { underlineProgressState?.value ?: 0f }
    }

    Box(
        modifier = outerModifier
            .clip(pillShape)
            .background(pillBg)
            .hoverable(interactionSource)
            .onFocusChanged { state ->
                val active = state.hasFocus
                focused = active
                if (active) {
                    onFocused()
                    if (directPageSwitch) {
                        onFocusSelect()
                    }
                }
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .navigationClickable(onClick = onClick)
            .padding(
                horizontal = if (transparentTabs) tokens.vw * 1.15f else tokens.vw * 1f,
                vertical = if (transparentTabs) tokens.vw * 0.25f else tokens.vw * 0.2f
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.vw * 0.35f)
        ) {
            if (section == Section.Search) {
                Text(
                    text = section.icon,
                    color = fgColor,
                    fontFamily = LocalIconFont.current,
                    fontSize = fsSp(tokens.fs12),
                    lineHeight = fsSp(tokens.fs20) * 1.15f,
                    style = textStyle
                )
            }
            Text(
                text = section.label,
                color = fgColor,
                fontSize = fsSp(tokens.fs12),
                lineHeight = fsSp(tokens.fs20) * 1.15f,
                fontWeight = fontWeight,
                maxLines = 1,
                softWrap = false,
                style = textStyle
            )
        }
    }
}

@Composable
private fun TvHeaderIconItem(
    section: Section,
    tooltip: String,
    selected: Boolean,
    transparentTabs: Boolean,
    directPageSwitch: Boolean,
    shadowsDisabled: Boolean,
    headerShadow: Shadow?,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onFocusSelect: () -> Unit,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val blurDisabled = LocalPerformanceEffects.current.performanceEffectDisabled(0)
    val pillSurface = if (blurDisabled) FloatingPillBgSolid else FloatingPillBg
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val isActive = focused || hovered
    val glassGlow = LocalGlassGlow.current
    val underlineProgressState = if (!transparentTabs) {
        animateFloatAsState(
            targetValue = if (selected && !isActive) 1f else 0f,
            animationSpec = if (tokens.tim3s > 0) {
                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
            } else {
                snap()
            }
        )
    } else null
    val tooltipProgressState = animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = if (tokens.tim3s > 0) {
            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        } else {
            snap()
        }
    )
    val showTooltip by remember { derivedStateOf { tooltipProgressState.value > 0.01f } }

    val fgColor = when {
        focused -> colors.primary1
        hovered && transparentTabs -> Color.White
        hovered -> colors.accent1
        transparentTabs && selected -> colors.accent1
        transparentTabs -> FloatingPillMutedInk
        else -> Color.White
    }
    val iconShadow = if (transparentTabs || isActive) null else headerShadow
    val iconStyle = LocalTextStyle.current.let { base ->
        if (iconShadow != null) base.copy(shadow = iconShadow) else base
    }
    val clipShape = if (transparentTabs) {
        CircleShape
    } else {
        remember(tokens.vw) { RoundedCornerShape(tokens.vw * 2f) }
    }
    val outerModifier = if (transparentTabs) {
        Modifier.size(tokens.vw * 4f)
    } else {
        Modifier
            .size(tokens.vw * 4f)
            .drawHeaderUnderline(
                lineThickness = tokens.vw * 0.25f,
                topOffset = tokens.vw * 0.25f
            ) { underlineProgressState?.value ?: 0f }
    }
    val chromeModifier = if (transparentTabs) {
        val shadowMod = if (!shadowsDisabled) {
            Modifier.shadow(tokens.vw * 0.5f, CircleShape, clip = false)
        } else Modifier
        when {
            focused -> shadowMod
                .clip(CircleShape)
                .background(Color.White)
                .border(1.5.dp, Color.White, CircleShape)
            hovered -> shadowMod
                .clip(CircleShape)
                .background(FloatingPillFocusBg.compositeOver(pillSurface))
            selected -> shadowMod
                .clip(CircleShape)
                .background(colors.accent1.copy(alpha = 0.16f).compositeOver(pillSurface))
                .then(
                    if (glassGlow) Modifier.border(0.75.dp, colors.accent1.copy(alpha = 0.45f), CircleShape)
                    else Modifier
                )
            else -> shadowMod.clip(CircleShape)
        }
    } else {
        Modifier
            .clip(clipShape)
            .background(if (isActive) Color.White else Color.Transparent)
    }
    val navHazeState = if (transparentTabs) LocalNavHazeState.current else null
    val iconGlowStrength by animateFloatAsState(
        targetValue = if (glassGlow) 1f else 0f,
        animationSpec = if (tokens.tim3s > 0) {
            tween(durationMillis = 420, easing = tokens.easing)
        } else {
            snap()
        }
    )

    Box(
        modifier = outerModifier,
        contentAlignment = Alignment.Center
    ) {
        if (transparentTabs && !focused && !hovered && !selected) {
            PlatformGlassBarSurface(
                hazeState = navHazeState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (!shadowsDisabled) Modifier.shadow(tokens.vw * 0.5f, CircleShape, clip = false)
                        else Modifier
                    )
                    .clip(CircleShape),
                glowStrength = iconGlowStrength
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (transparentTabs && !focused && !hovered && !selected) Modifier.clip(CircleShape) else chromeModifier)
                .hoverable(interactionSource)
                .onFocusChanged { state ->
                    val active = state.hasFocus
                    focused = active
                    if (active) {
                        onFocused()
                        if (directPageSwitch) {
                            onFocusSelect()
                        }
                    }
                }
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .navigationClickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = section.icon,
                color = fgColor,
                fontFamily = LocalIconFont.current,
                fontSize = fsSp(tokens.fs22),
                lineHeight = if (transparentTabs) fsSp(tokens.fs22) * 1.15f else fsSp(tokens.vw * 4f),
                style = iconStyle
            )
        }

        if (showTooltip) {
            Text(
                text = tooltip,
                color = Color.White,
                fontSize = fsSp(tokens.fs11),
                lineHeight = fsSp(tokens.fs11) * 1.2f,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(shadow = headerShadow),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = tokens.vw * 2.5f)
                    .requiredWidth(tokens.vw * 16f)
                    .graphicsLayer {
                        val p = tooltipProgressState.value
                        val scale = 0.5f + 0.5f * p
                        alpha = p
                        scaleX = scale
                        scaleY = scale
                    }
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SidebarDialog(
    visible: Boolean,
    settings: AppSettings,
    profile: UserProfile,
    onDismiss: () -> Unit,
    onDisarmExit: () -> Unit = {},
    onOpenProfileMenu: () -> Unit,
    onSourceSelected: (Int) -> Unit,
    onConfigureSource: (Int) -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val density = LocalDensity.current
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val maskDisabled = LocalPerformanceEffects.current.getOrElse(3) { true }

    val animProgressState = if (tokens.tim3s > 0) {
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        )
    } else {
        remember(visible) { mutableFloatStateOf(if (visible) 1f else 0f) }
    }
    val drawerVisible by remember(visible) {
        derivedStateOf { visible || animProgressState.value > 0.001f }
    }
    if (!drawerVisible) return

    val isTouch = tokens.isTouch
    var activeIndex by remember(visible, isTouch) { mutableIntStateOf(if (isTouch) -1 else 0) }
    val profileRequester = remember { FocusRequester() }
    val sourceRequesters = remember(SourceCatalog.sources.size) {
        SourceCatalog.sources.map { FocusRequester() }
    }

    LaunchedEffect(visible, isTouch) {
        if (visible) {
            if (isTouch) {
                activeIndex = -1
            } else {
                activeIndex = 0
                yield()
                runCatching { profileRequester.requestFocus() }
            }
        }
    }

    val scrimBrush = remember(tokens.portrait) {
        if (tokens.portrait) {
            Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.05f to Color.Black,
                    0.35f to Color.Black.copy(alpha = 0.80f),
                    0.70f to Color.Black.copy(alpha = 0.60f),
                    1.00f to Color.Black.copy(alpha = 0.30f)
                )
            )
        } else {
            Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.05f to Color.Black,
                    0.20f to Color.Black.copy(alpha = 0.95f),
                    0.50f to Color.Black.copy(alpha = 0.60f),
                    1.00f to Color.Transparent
                )
            )
        }
    }

    val drawerWidth = if (tokens.portrait) tokens.vw * 50f + tokens.vh * 4f else tokens.vw * 22f
    val sidePad = if (tokens.portrait) tokens.vh * 2f else tokens.vw * 2f
    val topPad = if (tokens.portrait) tokens.vh * 4f + tokens.sysStatHeight else tokens.vw * 2f
    val closedSlideOffsetPx = with(density) { (-tokens.u * 5f).toPx() }

    val maskModifier = if (!tokens.portrait && !maskDisabled) {
        Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fadeHeight = (tokens.vw * 2f).toPx()
                val fraction = (fadeHeight / size.height).coerceIn(0f, 1f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        fraction to Color.Black,
                        1f to Color.Black
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    } else Modifier

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusProperties { canFocus = visible }
            .drawBehind {
                drawRect(brush = scrimBrush, alpha = animProgressState.value)
            }
            .pointerInput(visible) {
                if (visible) {
                    detectTapGestures {
                        onDisarmExit()
                        onDismiss()
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (!visible || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionRight, Key.Escape -> {
                        onDisarmExit()
                        onDismiss()
                        true
                    }
                    Key.DirectionLeft -> true
                    Key.DirectionDown -> {
                        val next = (activeIndex + 1).coerceAtMost(SourceCatalog.sources.size)
                        if (next != activeIndex) {
                            onDisarmExit()
                            activeIndex = next
                            val target = if (next == 0) profileRequester else sourceRequesters[next - 1]
                            runCatching { target.requestFocus() }
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        val prev = (activeIndex - 1).coerceAtLeast(0)
                        if (prev != activeIndex) {
                            onDisarmExit()
                            activeIndex = prev
                            val target = if (prev == 0) profileRequester else sourceRequesters[prev - 1]
                            runCatching { target.requestFocus() }
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        val drawerScrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxHeight()
                .width(drawerWidth)
                .graphicsLayer {
                    val p = animProgressState.value
                    translationX = closedSlideOffsetPx * (1f - p)
                    alpha = p
                }
                .then(maskModifier)
                .then(
                    if (visible) {
                        Modifier
                            .focusProperties { onExit = { cancelFocusChange() } }
                            .focusGroup()
                    } else {
                        Modifier.focusProperties { canFocus = false }
                    }
                )
                .pointerInput(visible) {
                    if (visible) {
                        detectTapGestures {}
                    }
                }
                .pointerInput(visible) {
                    if (!visible) return@pointerInput
                    detectHorizontalDragGestures { change, dragAmount ->
                        if (dragAmount < -15f) {
                            change.consume()
                            onDisarmExit()
                            onDismiss()
                        }
                    }
                }
                .verticalScroll(drawerScrollState)
                .padding(start = sidePad, end = sidePad, top = topPad, bottom = sidePad)
        ) {
            val profileInteraction = remember { MutableInteractionSource() }
            val profileHovered by profileInteraction.collectIsHoveredAsState()
            val profilePressed by profileInteraction.collectIsPressedAsState()
            var profileFocused by remember { mutableStateOf(false) }
            val profileActive = (!isTouch && activeIndex == 0) || profileFocused

            val profileBg = when {
                profileActive -> Color.White
                profilePressed -> blendColors(colors.primary1, Color.Black, 0.25f)
                profileHovered -> blendColors(colors.primary1, Color.Black, 0.50f)
                else -> Color.Transparent
            }
            val profileNameColor = when {
                profileActive && profilePressed -> colors.primary1
                profileActive -> Color.Black
                else -> Color.White
            }
            val profileSub = when {
                profile.prefix.isEmpty() -> "admin"
                profile.parentalRating in 0..5 -> "user - ${parentalRatingShortNames[profile.parentalRating]}"
                else -> "user"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = tokens.u * 2f)
                    .clip(RoundedCornerShape(tokens.u * 8f))
                    .background(profileBg)
                    .hoverable(profileInteraction)
                    .onFocusChanged { state ->
                        val active = state.hasFocus
                        profileFocused = active
                        if (active) activeIndex = 0
                    }
                    .focusRequester(profileRequester)
                    .navigationClickable(enabled = visible) {
                        activeIndex = 0
                        onDisarmExit()
                        onOpenProfileMenu()
                    }
                    .padding(tokens.u * 1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = tokens.u * 1f)
                        .size(tokens.u * 4f)
                        .then(
                            if (!shadowsDisabled) {
                                Modifier.shadow(tokens.u * 0.28f, CircleShape, clip = false)
                            } else Modifier
                        )
                        .clip(CircleShape)
                ) {
                    ProfileAvatar(profile, tokens.u * 4f)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.displayName,
                        color = profileNameColor,
                        fontSize = fsSp(tokens.fs15),
                        lineHeight = fsSp(tokens.fs15) * 1.2f,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = profileSub,
                        color = profileNameColor,
                        fontSize = fsSp(tokens.fs10),
                        lineHeight = fsSp(tokens.fs10) * 1.2f,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(modifier = Modifier.padding(bottom = tokens.u * 2f)) {
                Text(
                    text = "Sources",
                    color = Color(0xFF999999),
                    fontSize = fsSp(tokens.fs11),
                    lineHeight = fsSp(tokens.fs11) * 1.2f,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(
                        start = tokens.u * 1f,
                        bottom = tokens.u * 0.5f
                    )
                )

                SourceCatalog.sources.forEachIndexed { idx, source ->
                    val itemIdx = idx + 1
                    val isCurrentSource = settings.selectedSource == source.index
                    val activeDomain = SourceCatalog.activeDomain(
                        source.index,
                        settings.sourceDomains[source.index]
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    val hovered by interactionSource.collectIsHoveredAsState()
                    val pressed by interactionSource.collectIsPressedAsState()
                    var rowFocused by remember { mutableStateOf(false) }
                    val isRowActive = (!isTouch && activeIndex == itemIdx) || rowFocused

                    val rowBg = when {
                        isRowActive -> Color.White
                        pressed -> blendColors(colors.primary1, Color.Black, 0.25f)
                        hovered -> blendColors(colors.primary1, Color.Black, 0.50f)
                        else -> Color.Transparent
                    }
                    val titleColor = when {
                        isRowActive -> Color.Black
                        isCurrentSource -> colors.accent1
                        else -> Color.White
                    }
                    val itemPad = if (tokens.portrait) tokens.vh * 2f else tokens.vw * 1f
                    val itemRadius = if (tokens.portrait) tokens.vh * 8f else tokens.vw * 5f
                    val itemBottomGap = if (tokens.portrait) tokens.vh * 0.4f else tokens.vw * 0.2f

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = itemBottomGap)
                            .clip(RoundedCornerShape(itemRadius))
                            .background(rowBg)
                            .hoverable(interactionSource)
                            .onFocusChanged { state ->
                                val active = state.hasFocus
                                rowFocused = active
                                if (active) {
                                    activeIndex = itemIdx
                                    onDisarmExit()
                                }
                            }
                            .focusRequester(sourceRequesters[idx])
                            .navigationClickable(enabled = visible) {
                                onDisarmExit()
                                activeIndex = itemIdx
                                if (isCurrentSource) {
                                    onConfigureSource(source.index)
                                } else {
                                    onSourceSelected(source.index)
                                }
                            }
                            .padding(itemPad),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconBadgeBg = if (isRowActive && isCurrentSource) colors.primary3 else Color.Transparent
                        val iconFg = when {
                            isRowActive && isCurrentSource -> Color.White
                            isRowActive -> colors.primary3
                            isCurrentSource -> colors.accent1
                            else -> Color.White
                        }
                        Box(
                            modifier = Modifier
                                .padding(end = tokens.u * 0.5f)
                                .size(tokens.fs14 + tokens.u * 1f)
                                .clip(RoundedCornerShape(tokens.u * 5f))
                                .background(iconBadgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isRowActive || isCurrentSource) IconGlyphs.Settings else IconGlyphs.Cloud,
                                fontFamily = LocalIconFont.current,
                                color = iconFg,
                                fontSize = fsSp(tokens.fs14),
                                lineHeight = fsSp(tokens.fs14) * 1.15f
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.displayName,
                                color = titleColor,
                                fontSize = fsSp(tokens.fs14),
                                lineHeight = fsSp(tokens.fs14) * 1.2f,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isRowActive || isCurrentSource) {
                                Text(
                                    text = "@$activeDomain",
                                    color = if (isRowActive) colors.primary1 else colors.accent1,
                                    fontSize = fsSp(tokens.fs7),
                                    lineHeight = fsSp(tokens.fs7) * 1.2f,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
