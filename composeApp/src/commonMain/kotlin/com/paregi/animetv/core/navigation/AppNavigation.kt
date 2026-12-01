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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.PlatformVoiceSearchButton
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.LocalTransparentTabs
import com.paregi.animetv.core.theme.blendColors
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.ui.FloatingPillActiveTint
import com.paregi.animetv.core.ui.FloatingPillBg
import com.paregi.animetv.core.ui.FloatingPillFocusBg
import com.paregi.animetv.core.ui.FloatingPillHairline
import com.paregi.animetv.domain.AppSettings
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.domain.UserProfile
import com.paregi.animetv.features.profile.ProfileAvatar
import com.paregi.animetv.features.profile.parentalRatingShortNames
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.navigationFocusable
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
            val leadSpec = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
            val trailSpec = spring<Float>(dampingRatio = 0.82f, stiffness = 320f)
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
    swellPx: Float = 0f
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
    val tintAlpha = (FloatingPillActiveTint.alpha + 0.08f * liftValue) * alphaProgress
    drawRoundRect(
        color = FloatingPillActiveTint.copy(alpha = tintAlpha),
        topLeft = Offset(pillLeft, pillTop),
        size = Size(pillWidth, pillHeight),
        cornerRadius = CornerRadius(radius, radius)
    )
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
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val transparentTabs = LocalTransparentTabs.current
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

    val capsuleShape = if (transparentTabs) {
        CircleShape
    } else {
        remember(tokens.vh) { RoundedCornerShape(tokens.vh * 10f) }
    }
    val shadowElevation = if (transparentTabs) tokens.vh * 0.6f else tokens.vh * 0.08f
    val capsuleBg = if (transparentTabs) FloatingPillBg else Color(0xFF222222)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = tokens.sysNavHeight + tokens.vh * 2f)
            .graphicsLayer {
                translationY = with(density) { scrollOffsetYState.value.toPx() }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        val navVh = minOf(
            tokens.vh,
            ((maxWidth - 16.dp).coerceAtLeast(160.dp)) / (if (transparentTabs) 38.2f else 35.5f)
        )
        Row(
            modifier = Modifier
                .then(
                    if (!shadowsDisabled) {
                        Modifier.shadow(shadowElevation, capsuleShape, clip = false)
                    } else Modifier
                )
                .clip(capsuleShape)
                .background(capsuleBg)
                .then(
                    if (transparentTabs) {
                        Modifier
                            .border(1.dp, FloatingPillHairline, CircleShape)
                            .padding(horizontal = navVh * 1.0f, vertical = navVh * 0.65f)
                    } else {
                        Modifier.padding(
                            start = navVh * 0.3f,
                            top = navVh * 0.9f,
                            end = navVh * 0.7f,
                            bottom = navVh * 0.6f
                        )
                    }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val slotHeight = navVh * 4.6f
            val originalIconSize = navVh * 5f
            PortraitNavIcon(
                icon = IconGlyphs.Menu,
                active = false,
                transparentTabs = transparentTabs,
                width = if (transparentTabs) slotHeight else originalIconSize,
                height = if (transparentTabs) slotHeight else originalIconSize,
                unitVh = navVh,
                pressHighlight = transparentTabs,
                onClick = onOpenSidebar
            )

            if (transparentTabs) {
                Spacer(Modifier.width(navVh * 0.85f))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(navVh * 2.4f)
                        .background(FloatingPillHairline)
                )
                Spacer(Modifier.width(navVh * 0.85f))

                TransparentPortraitTabStrip(
                    tabs = tabs,
                    selected = selected,
                    slotWidth = navVh * 5.9f,
                    slotHeight = slotHeight,
                    animEnabled = animEnabled,
                    onSelect = onSelect,
                    onTabClick = handleTabClick
                )
            } else {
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
    slotWidth: Dp,
    slotHeight: Dp,
    animEnabled: Boolean,
    onSelect: (Section) -> Unit,
    onTabClick: (Section) -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val density = LocalDensity.current
    val playClickSound = LocalNavigationSound.current
    val selectedIndex = tabs.indexOf(selected)
    var dragTargetIndex by remember { mutableStateOf<Int?>(null) }
    var isStripTouched by remember { mutableStateOf(false) }
    var stripWidthPx by remember { mutableFloatStateOf(0f) }

    val slotWidthPx = if (stripWidthPx > 0f) {
        stripWidthPx / tabs.size
    } else {
        with(density) { slotWidth.toPx() }
    }
    val activeIndex = dragTargetIndex ?: selectedIndex
    val targetStartPx = if (activeIndex in tabs.indices) activeIndex * slotWidthPx else null
    val targetEndPx = if (activeIndex in tabs.indices) (activeIndex + 1) * slotWidthPx else null
    val pillState = rememberNavSlidingPillState(
        targetStartPx = targetStartPx,
        targetEndPx = targetEndPx,
        lifted = isStripTouched,
        animEnabled = animEnabled,
        fadeDurationMs = tokens.tim2s,
        easing = tokens.easing
    )

    val currentTabs by rememberUpdatedState(tabs)
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentPlayClickSound by rememberUpdatedState(playClickSound)

    Row(
        modifier = Modifier
            .onSizeChanged { stripWidthPx = it.width.toFloat() }
            .drawBehind {
                drawNavSlidingPill(
                    state = pillState,
                    swellPx = (tokens.vh * 0.22f).toPx()
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    val slotW = (size.width.toFloat() / currentTabs.size)
                        .takeIf { it > 0f }
                        ?: return@awaitEachGesture
                    isStripTouched = true
                    var totalDx = 0f
                    var totalDy = 0f
                    var dragging = false
                    var hoverIdx = (down.position.x / slotW)
                        .toInt()
                        .coerceIn(0, currentTabs.lastIndex)

                    try {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (dragging) {
                                    hoverIdx = (change.position.x / slotW)
                                        .toInt()
                                        .coerceIn(0, currentTabs.lastIndex)
                                    change.consume()
                                    val targetTab = currentTabs[hoverIdx]
                                    if (targetTab != currentSelected) {
                                        currentPlayClickSound()
                                        currentOnSelect(targetTab)
                                    }
                                }
                                break
                            }
                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y
                            if (!dragging) {
                                val slop = viewConfiguration.touchSlop
                                if (abs(totalDy) > slop && abs(totalDy) > abs(totalDx)) {
                                    break
                                }
                                if (abs(totalDx) > slop && abs(totalDx) >= abs(totalDy)) {
                                    dragging = true
                                    hoverIdx = (change.position.x / slotW)
                                        .toInt()
                                        .coerceIn(0, currentTabs.lastIndex)
                                    dragTargetIndex = hoverIdx
                                    change.consume()
                                }
                            } else {
                                change.consume()
                                val nextIdx = (change.position.x / slotW)
                                    .toInt()
                                    .coerceIn(0, currentTabs.lastIndex)
                                if (nextIdx != hoverIdx) {
                                    hoverIdx = nextIdx
                                    dragTargetIndex = nextIdx
                                }
                            }
                        }
                    } finally {
                        isStripTouched = false
                        dragTargetIndex = null
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, tab ->
            PortraitNavIcon(
                icon = tab.icon,
                active = index == activeIndex,
                transparentTabs = true,
                width = slotWidth,
                height = slotHeight,
                pressHighlight = false,
                onClick = { onTabClick(tab) }
            )
        }
    }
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
            else -> Color.White.copy(alpha = 0.72f)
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
            fontSize = fsSp(tokens.fs25),
            lineHeight = fsSp(tokens.fs25) * 1.15f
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
    val density = LocalDensity.current
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val textShadowDisabled = LocalPerformanceEffects.current.getOrElse(4) { false }
    val transparentTabs = LocalTransparentTabs.current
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
                .navigationClickable(onClick = onOpenSidebar)
                .navigationFocusable(),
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
                    .clip(CircleShape)
                    .background(FloatingPillBg)
                    .border(1.dp, FloatingPillHairline, CircleShape)
                    .padding(horizontal = tokens.vw * 0.45f, vertical = tokens.vw * 0.35f)
            ) {
                Row(
                    modifier = Modifier.drawBehind {
                        drawNavSlidingPill(state = tabPillState)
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
        hovered -> colors.accent1
        transparentTabs && !selected -> Color.White.copy(alpha = 0.82f)
        else -> Color.White
    }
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
            .navigationClickable(onClick = onClick)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .navigationFocusable()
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
    val tooltipProgressState = animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = if (tokens.tim3s > 0) {
            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        } else {
            snap()
        }
    )
    val showTooltip by remember { derivedStateOf { tooltipProgressState.value > 0.01f } }

    val pillBg = if (transparentTabs) {
        when {
            focused -> Color.White
            hovered -> FloatingPillFocusBg
            else -> FloatingPillBg
        }
    } else {
        if (isActive) Color.White else Color.Transparent
    }
    val fgColor = when {
        focused -> colors.primary1
        hovered -> colors.accent1
        transparentTabs && !selected -> Color.White.copy(alpha = 0.85f)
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
        Modifier
            .then(
                if (!shadowsDisabled) {
                    Modifier.shadow(tokens.vw * 0.5f, CircleShape, clip = false)
                } else Modifier
            )
            .clip(CircleShape)
            .background(pillBg)
            .then(
                if (selected && !isActive) Modifier.background(FloatingPillActiveTint) else Modifier
            )
            .border(
                width = 1.dp,
                color = if (focused) Color.White else FloatingPillHairline,
                shape = CircleShape
            )
    } else {
        Modifier
            .clip(clipShape)
            .background(pillBg)
    }

    Box(
        modifier = outerModifier,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(chromeModifier)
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
                .navigationClickable(onClick = onClick)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .navigationFocusable(),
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

    var activeIndex by remember(visible) { mutableIntStateOf(0) }
    val profileRequester = remember { FocusRequester() }
    val sourceRequesters = remember(SourceCatalog.sources.size) {
        SourceCatalog.sources.map { FocusRequester() }
    }

    LaunchedEffect(visible) {
        if (visible) {
            activeIndex = 0
            yield()
            runCatching { profileRequester.requestFocus() }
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
                        detectTapGestures {
                            onDisarmExit()
                            onDismiss()
                        }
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
            val profileActive = activeIndex == 0 || profileFocused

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
                    .navigationClickable(enabled = visible) {
                        activeIndex = 0
                        onDisarmExit()
                        onOpenProfileMenu()
                    }
                    .focusRequester(profileRequester)
                    .navigationFocusable(enabled = visible)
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
                    val isRowActive = activeIndex == itemIdx || rowFocused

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
                            .navigationClickable(enabled = visible) {
                                onDisarmExit()
                                if (activeIndex != itemIdx) {
                                    activeIndex = itemIdx
                                    runCatching { sourceRequesters[idx].requestFocus() }
                                } else if (isCurrentSource) {
                                    onConfigureSource(source.index)
                                } else {
                                    onSourceSelected(source.index)
                                }
                            }
                            .focusRequester(sourceRequesters[idx])
                            .navigationFocusable(enabled = visible)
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
                                .background(iconBadgeBg)
                                .then(
                                    if (visible && isRowActive) {
                                        Modifier.navigationClickable {
                                            onDisarmExit()
                                            onConfigureSource(source.index)
                                        }
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isRowActive) IconGlyphs.Settings else IconGlyphs.Cloud,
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
                            if (isRowActive) {
                                Text(
                                    text = "@$activeDomain",
                                    color = colors.primary1,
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
