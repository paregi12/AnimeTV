package com.paregi.animetv.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.isRepeatKeyDown
import com.paregi.animetv.core.theme.AnimeTvThemeColors
import com.paregi.animetv.core.theme.AnimeTvTokens
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.domain.AppUpdateDownloadProgress
import com.paregi.animetv.domain.AppUpdateInfo
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.navigationFocusable
import com.paregi.animetv.platformImagePainter
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

private val DIALOG_BR_REGEX = Regex("(?i)<br\\s*/?>")
private val DIALOG_C_TAG_REGEX = Regex("(?i)<c>.*?</c>")
private const val BYTES_PER_KIB = 1024L
private const val BYTES_PER_MIB = 1024L * 1024L

internal val ModalWindowBg = Color(0xFF0E0E10)
internal val ModalCardBg = Color(0xFF1C1C1E)
internal val ModalBorderColor = Color(0xFF2A2A2E)
internal val ModalRowFocusBg = Color(0xFF2C2C32)
internal val ModalRowHoverBg = Color(0xFF252528)
internal val ModalButtonBg = Color(0xFF26262C)
internal val ModalIconBadgeBg = Color(0xFFE5E5EA)
internal val ModalIconTint = Color(0xFF1C1C1E)

internal fun modalDialogRadius(tokens: AnimeTvTokens): Dp = (tokens.u * 2.2f).coerceIn(18.dp, 26.dp)
internal fun modalCardRadius(tokens: AnimeTvTokens): Dp = (tokens.u * 1.8f).coerceIn(14.dp, 22.dp)

enum class ListOrderMode { LIST, MENU, MULTI, THEME, ORDER }

@Immutable
data class ListOrderItem(
    val id: String,
    val title: String,
    val value: String? = null,
    val inlineValue: Boolean = false,
    val icon: String? = null,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val rightBadge: String? = null,
    val rightBadgeIcon: String? = null,
    val swatches: List<Color> = emptyList(),
    val disabledByOther: Boolean = false,
    val avatarUrl: String? = null,
    val avatarDrawable: String? = null,
    val disablingIds: List<String> = emptyList()
)

@Immutable
data class ImgPickerItem(
    val id: String,
    val title: String,
    val imageUrl: String? = null,
    val drawableName: String? = null,
    val icon: String? = null,
    val selected: Boolean = false
)

@Composable
internal fun AnimeTvModalScrim(
    onDismiss: () -> Unit,
    content: @Composable (animProgress: State<Float>, tokens: AnimeTvTokens, colors: AnimeTvThemeColors) -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val playClickSound = LocalNavigationSound.current
    val animEnabled = tokens.tim3s > 0
    var visible by remember { mutableStateOf(!animEnabled) }
    if (animEnabled) {
        LaunchedEffect(Unit) { visible = true }
    }
    val animProgress = if (animEnabled) {
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
    val keyboardControllerHolder = remember { arrayOfNulls<SoftwareKeyboardController?>(1) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val dismissWithKeyboardHide = remember {
        {
            keyboardControllerHolder[0]?.hide()
            currentOnDismiss()
        }
    }
    Dialog(
        onDismissRequest = dismissWithKeyboardHide,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogKeyboardController = LocalSoftwareKeyboardController.current
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        SideEffect { keyboardControllerHolder[0] = dialogKeyboardController }
        val fallbackFocusRequester = remember { FocusRequester() }
        var modalHasFocus by remember { mutableStateOf(false) }
        var fallbackFocused by remember { mutableStateOf(false) }

        LaunchedEffect(isWindowFocused, modalHasFocus) {
            if (isWindowFocused && !modalHasFocus) {
                yield()
                withFrameNanos {}
                withFrameNanos {}
                if (!modalHasFocus) {
                    runCatching { fallbackFocusRequester.requestFocus() }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { modalHasFocus = it.hasFocus }
                .drawBehind {
                    drawRect(Color.Black, alpha = 0.7f * animProgress.value)
                }
                .pointerInput(Unit) {
                    detectTapGestures { dismissWithKeyboardHide() }
                }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Back || event.key == Key.Escape)
                    ) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            dismissWithKeyboardHide()
                        }
                        true
                    } else {
                        false
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(0.dp)
                    .focusRequester(fallbackFocusRequester)
                    .onFocusChanged { fallbackFocused = it.isFocused }
                    .focusProperties { canFocus = fallbackFocused || !modalHasFocus }
                    .focusable()
            )
            content(animProgress, tokens, colors)
        }
    }
}

@Composable
private fun ModalWindowFocusRequestEffect(
    focusKey: Any?,
    enabled: Boolean = true,
    isWindowFocused: Boolean,
    isTouch: Boolean,
    requester: FocusRequester
) {
    var attempted by remember(focusKey, enabled) { mutableStateOf(false) }
    LaunchedEffect(focusKey, enabled, isWindowFocused) {
        if (!enabled || attempted || !isWindowFocused) return@LaunchedEffect
        yield()
        val acquired = runCatching { requester.requestFocus() }.getOrDefault(false)
        if (!acquired && !isTouch) {
            withFrameNanos {}
            runCatching { requester.requestFocus() }
        }
        attempted = true
    }
}

internal fun Modifier.modalWindowSurface(
    width: Dp,
    cornerRadius: Dp,
    animProgress: State<Float>,
    minScale: Float,
    backgroundColor: Color,
    shadowEnabled: Boolean,
    shadowElevation: Dp,
    borderColor: Color? = ModalBorderColor
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .width(width)
        .graphicsLayer {
            val p = animProgress.value
            val s = minScale + (1f - minScale) * p
            scaleX = s
            scaleY = s
            alpha = p
        }
        .then(
            if (shadowEnabled) Modifier.shadow(shadowElevation, shape, clip = false)
            else Modifier
        )
        .clip(shape)
        .background(backgroundColor)
        .then(
            if (borderColor != null) Modifier.border(1.dp, borderColor, shape)
            else Modifier
        )
        .pointerInput(Unit) {
            detectTapGestures {}
        }
}

@Composable
private fun ModalIconBadge(
    icon: String,
    size: Dp,
    iconSize: TextUnit,
    backgroundColor: Color,
    iconColor: Color
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = icon,
            fontFamily = LocalIconFont.current,
            color = iconColor,
            fontSize = iconSize,
            lineHeight = iconSize,
            letterSpacing = 0.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun ModalHeaderBar(
    title: String,
    titleIcon: String? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val badgeSize = (tokens.u * 2.6f).coerceIn(22.dp, 30.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = tokens.u * 1.6f, top = tokens.u * 1.3f, end = tokens.u * 1.6f, bottom = tokens.u * 0.8f),
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.7f, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!titleIcon.isNullOrBlank()) {
            ModalIconBadge(
                icon = titleIcon,
                size = badgeSize,
                iconSize = fsSp(tokens.fs13),
                backgroundColor = ModalButtonBg,
                iconColor = Color.White
            )
        }
        Text(
            text = title,
            color = Color.White,
            fontSize = fsSp(tokens.fs15),
            lineHeight = fsSp(tokens.fs15) * 1.2f,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
fun ListOrderDialog(
    title: String,
    items: List<ListOrderItem>,
    mode: ListOrderMode,
    onDismiss: () -> Unit,
    onSelect: (Int, ListOrderItem) -> Unit = { _, _ -> },
    onReorder: ((List<ListOrderItem>) -> Unit)? = null,
    headerAvatar: (@Composable () -> Unit)? = null,
    headerTrailingIcon: String? = null,
    footerTip: String? = null,
    initialSelectedIndex: Int = 0,
    bottomClearance: Dp = 0.dp
) {
    val playClickSound = LocalNavigationSound.current
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }

    var workingItems by remember(items) { mutableStateOf(items) }
    val hasDistinctIds = remember(workingItems) {
        workingItems.all { it.id.isNotBlank() } &&
            workingItems.map { it.id }.distinct().size == workingItems.size
    }
    val startIndex = remember(items, initialSelectedIndex) {
        if (items.isEmpty()) 0
        else {
            val candidate = initialSelectedIndex.coerceIn(0, items.lastIndex)
            if (items[candidate].enabled) candidate
            else items.indexOfFirst { it.enabled }.let { if (it >= 0) it else candidate }
        }
    }
    var focusedIndex by remember { mutableIntStateOf(startIndex) }
    var focusedItemId by remember { mutableStateOf<String?>(items.getOrNull(startIndex)?.id) }
    var pendingFocusIndex by remember {
        mutableStateOf<Int?>(if (items.any { it.enabled }) startIndex else null)
    }
    var draggingId by remember { mutableStateOf<String?>(null) }
    val emptyListFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(workingItems) {
        if (workingItems.none { it.enabled }) {
            focusedItemId = null
            pendingFocusIndex = null
            return@LaunchedEffect
        }
        val activeId = focusedItemId
        if (activeId != null && hasDistinctIds) {
            val matchedIndex = workingItems.indexOfFirst { it.id == activeId && it.enabled }
            if (matchedIndex >= 0) {
                focusedIndex = matchedIndex
            } else {
                val clamped = focusedIndex.coerceIn(0, workingItems.lastIndex)
                val fallback = (clamped..workingItems.lastIndex).firstOrNull { workingItems[it].enabled }
                    ?: (clamped downTo 0).firstOrNull { workingItems[it].enabled }
                if (fallback != null) {
                    focusedIndex = fallback
                    focusedItemId = workingItems[fallback].id
                    pendingFocusIndex = fallback
                }
            }
        } else if (activeId == null) {
            val target = startIndex.coerceIn(0, workingItems.lastIndex).let { candidate ->
                if (workingItems[candidate].enabled) candidate
                else workingItems.indexOfFirst { it.enabled }.let { if (it >= 0) it else candidate }
            }
            if (workingItems[target].enabled) {
                focusedIndex = target
                focusedItemId = workingItems[target].id
                pendingFocusIndex = target
            }
        }
    }

    LaunchedEffect(pendingFocusIndex) {
        val target = pendingFocusIndex ?: return@LaunchedEffect
        if (target in workingItems.indices) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val fullyVisible = visible.any {
                it.index == target && it.offset >= 0 &&
                    it.offset + it.size <= listState.layoutInfo.viewportEndOffset
            }
            if (!fullyVisible) {
                listState.scrollToItem(target)
            }
        }
    }

    fun moveOrderItem(fromIndex: Int, delta: Int) {
        val toIndex = (fromIndex + delta).coerceIn(0, workingItems.lastIndex)
        if (toIndex == fromIndex) return
        val mutable = workingItems.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        workingItems = mutable
        focusedIndex = toIndex
        if (!hasDistinctIds) {
            pendingFocusIndex = toIndex
        } else {
            val visible = listState.layoutInfo.visibleItemsInfo
            val isVisible = visible.any {
                it.index == toIndex && it.offset >= 0 &&
                    it.offset + it.size <= listState.layoutInfo.viewportEndOffset
            }
            if (!isVisible) pendingFocusIndex = toIndex
        }
        playClickSound()
        onReorder?.invoke(mutable)
    }

    fun toggleOrderItem(index: Int) {
        val item = workingItems.getOrNull(index) ?: return
        if (!item.enabled) return
        val newSelected = !item.selected
        val updated = workingItems.mapIndexed { idx, entry ->
            when {
                idx == index -> entry.copy(selected = newSelected, disabledByOther = false)
                newSelected && entry.id in item.disablingIds -> entry.copy(selected = false)
                else -> entry
            }
        }
        workingItems = updated
        if (mode == ListOrderMode.MULTI) {
            onSelect(index, updated[index])
            onReorder?.invoke(updated)
        } else {
            onReorder?.invoke(updated)
        }
    }

    AnimeTvModalScrim(onDismiss = onDismiss) { animProgress, tokens, colors ->
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        val hasEnabledItems = workingItems.any { it.enabled }
        ModalWindowFocusRequestEffect(
            focusKey = workingItems,
            enabled = !hasEnabledItems,
            isWindowFocused = isWindowFocused,
            isTouch = tokens.isTouch,
            requester = emptyListFocusRequester
        )
        val dialogWidth = (tokens.u * 40f).coerceAtMost(tokens.screenWidth * 0.90f)
        val dialogRadius = modalDialogRadius(tokens)
        val cardShape = RoundedCornerShape(modalCardRadius(tokens))
        val rowShape = RoundedCornerShape((tokens.u * 1.4f).coerceIn(10.dp, 16.dp))
        val badgeSize = (tokens.u * 2.8f).coerceIn(24.dp, 32.dp)
        val iconSlotWidth = maxOf(tokens.u * 4f, badgeSize + tokens.u * 1.0f)
        val hasHeader = title.isNotBlank() || headerAvatar != null || headerTrailingIcon != null
        val maxListHeight = if (bottomClearance > 0.dp) {
            (tokens.vh * 75f).coerceAtMost((tokens.screenHeight - bottomClearance - tokens.u * 8f).coerceAtLeast(tokens.vh * 25f))
        } else {
            tokens.vh * 75f
        }

        Column(
            modifier = Modifier
                .padding(bottom = bottomClearance)
                .modalWindowSurface(
                    width = dialogWidth,
                    cornerRadius = dialogRadius,
                    animProgress = animProgress,
                    minScale = 0.8f,
                    backgroundColor = ModalWindowBg,
                    shadowEnabled = !shadowsDisabled,
                    shadowElevation = tokens.u * 0.6f,
                    borderColor = ModalBorderColor
                )
                .focusRequester(emptyListFocusRequester)
                .focusProperties { canFocus = workingItems.none { it.enabled } }
                .focusable(enabled = workingItems.none { it.enabled })
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Back, Key.Escape -> if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            onDismiss()
                            true
                        } else true
                        Key.DirectionLeft -> {
                            if (workingItems.isEmpty()) return@onPreviewKeyEvent false
                            if (mode == ListOrderMode.ORDER) {
                                if (focusedIndex in workingItems.indices && workingItems[focusedIndex].enabled) {
                                    moveOrderItem(focusedIndex, -1)
                                }
                            } else {
                                val rawNext = (focusedIndex - 5).coerceAtLeast(0)
                                val next = (rawNext downTo 0).firstOrNull { workingItems[it].enabled }
                                    ?: (rawNext until focusedIndex).firstOrNull { workingItems[it].enabled }
                                    ?: focusedIndex
                                if (next != focusedIndex) {
                                    focusedIndex = next
                                    focusedItemId = workingItems[next].id
                                    pendingFocusIndex = next
                                    playClickSound()
                                }
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            if (workingItems.isEmpty()) return@onPreviewKeyEvent false
                            if (mode == ListOrderMode.ORDER) {
                                if (focusedIndex in workingItems.indices && workingItems[focusedIndex].enabled) {
                                    moveOrderItem(focusedIndex, 1)
                                }
                            } else {
                                val rawNext = (focusedIndex + 5).coerceAtMost(workingItems.lastIndex)
                                val next = (rawNext..workingItems.lastIndex).firstOrNull { workingItems[it].enabled }
                                    ?: (rawNext downTo (focusedIndex + 1)).firstOrNull { workingItems[it].enabled }
                                    ?: focusedIndex
                                if (next != focusedIndex) {
                                    focusedIndex = next
                                    focusedItemId = workingItems[next].id
                                    pendingFocusIndex = next
                                    playClickSound()
                                }
                            }
                            true
                        }
                        else -> false
                    }
                }
        ) {
            if (hasHeader) {
                if (headerAvatar != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = tokens.u * 1.6f, top = tokens.u * 1.3f, end = tokens.u * 1.6f, bottom = tokens.u * 0.8f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(tokens.u * 1f)
                    ) {
                        Box(modifier = Modifier.size(tokens.u * 3f).clip(CircleShape)) {
                            headerAvatar()
                        }
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = fsSp(tokens.fs15),
                            lineHeight = fsSp(tokens.fs15) * 1.2f,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (headerTrailingIcon != null) {
                            ModalIconBadge(
                                icon = headerTrailingIcon,
                                size = (tokens.u * 2.6f).coerceIn(22.dp, 30.dp),
                                iconSize = fsSp(tokens.fs13),
                                backgroundColor = ModalButtonBg,
                                iconColor = Color.White
                            )
                        }
                    }
                } else {
                    ModalHeaderBar(title = title)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = tokens.u * 1.0f,
                        end = tokens.u * 1.0f,
                        top = if (hasHeader) 0.dp else tokens.u * 1.0f,
                        bottom = if (footerTip.isNullOrBlank()) tokens.u * 1.0f else tokens.u * 0.5f
                    )
                    .clip(cardShape)
                    .background(ModalCardBg)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxListHeight)
                ) {
                    itemsIndexed(
                        workingItems,
                        key = { index, item -> if (hasDistinctIds) item.id else "${item.id}:$index" }
                    ) { index, item ->
                        val requester = remember { FocusRequester() }
                        var rowFocused by remember { mutableStateOf(false) }
                        val interactionSource = remember { MutableInteractionSource() }
                        val rowHovered by interactionSource.collectIsHoveredAsState()
                        var rowHeightPx by remember { mutableFloatStateOf(0f) }

                        LaunchedEffect(pendingFocusIndex, isWindowFocused) {
                            if (isWindowFocused && pendingFocusIndex == index) {
                                yield()
                                val focusAcquired = runCatching { requester.requestFocus() }.getOrDefault(false)
                                if (!focusAcquired && !tokens.isTouch) {
                                    withFrameNanos {}
                                    runCatching { requester.requestFocus() }
                                }
                                pendingFocusIndex = null
                            }
                        }

                        val rowBackground = when {
                            rowFocused -> ModalRowFocusBg
                            rowHovered -> ModalRowHoverBg
                            else -> Color.Transparent
                        }
                        val rowEnabled = item.enabled && !item.disabledByOther
                        val contentAlpha = if (!rowEnabled) 0.4f else 1f
                        val badgeBg = if (rowEnabled) ModalIconBadgeBg else Color(0xFF6C6C70)
                        val verticalPad = (if (tokens.portrait) tokens.vh * 1.5f else tokens.vw * 1.0f).coerceIn(9.dp, 15.dp)

                        val currentIndex by rememberUpdatedState(index)
                        var dragDeltaY by remember(item.id) { mutableFloatStateOf(0f) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { rowHeightPx = it.height.toFloat() }
                                .clip(rowShape)
                                .background(rowBackground, rowShape)
                                .then(
                                    if (rowFocused) Modifier.border(1.5.dp, colors.accent1, rowShape)
                                    else Modifier
                                )
                                .hoverable(interactionSource = interactionSource, enabled = item.enabled)
                                .onFocusChanged { state ->
                                    val active = state.hasFocus
                                    rowFocused = active
                                    if (active) {
                                        focusedIndex = index
                                        focusedItemId = item.id
                                    }
                                }
                                .focusRequester(requester)
                                .navigationClickable(enabled = item.enabled) {
                                    when (mode) {
                                        ListOrderMode.MULTI, ListOrderMode.ORDER -> toggleOrderItem(index)
                                        ListOrderMode.LIST, ListOrderMode.MENU, ListOrderMode.THEME -> onSelect(index, item)
                                    }
                                }
                                .padding(
                                    start = tokens.u * 1.4f,
                                    end = tokens.u * 1.4f,
                                    top = verticalPad,
                                    bottom = verticalPad
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val iconSlotModifier = Modifier.width(iconSlotWidth)
                            when (mode) {
                                ListOrderMode.LIST, ListOrderMode.THEME -> {
                                    Box(modifier = iconSlotModifier, contentAlignment = Alignment.CenterStart) {
                                        if (item.icon != null) {
                                            ModalIconBadge(
                                                icon = item.icon,
                                                size = badgeSize,
                                                iconSize = fsSp(tokens.fs14),
                                                backgroundColor = badgeBg,
                                                iconColor = ModalIconTint.copy(alpha = contentAlpha)
                                            )
                                        } else {
                                            Text(
                                                text = if (item.selected) IconGlyphs.RadioChecked else IconGlyphs.RadioUnchecked,
                                                fontFamily = LocalIconFont.current,
                                                color = (if (item.selected) colors.accent1 else Color(0xFF8E8E93)).copy(alpha = contentAlpha),
                                                fontSize = fsSp(tokens.fs17)
                                            )
                                        }
                                    }
                                }
                                ListOrderMode.MENU, ListOrderMode.MULTI -> {
                                    Box(modifier = iconSlotModifier, contentAlignment = Alignment.CenterStart) {
                                        when {
                                            item.avatarDrawable != null -> Image(
                                                painter = platformImagePainter(item.avatarDrawable),
                                                contentDescription = item.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(tokens.u * 3f).clip(CircleShape)
                                            )
                                            !item.avatarUrl.isNullOrBlank() -> {
                                                val platformContext = LocalPlatformContext.current
                                                val density = LocalDensity.current
                                                val avatarSize = tokens.u * 3f
                                                val avatarPx = with(density) { avatarSize.roundToPx().coerceAtLeast(1) }
                                                val avatarRequest = remember(platformContext, item.avatarUrl, avatarPx) {
                                                    ImageRequest.Builder(platformContext)
                                                        .data(item.avatarUrl)
                                                        .size(avatarPx, avatarPx)
                                                        .precision(Precision.INEXACT)
                                                        .build()
                                                }
                                                AsyncImage(
                                                    model = avatarRequest,
                                                    contentDescription = item.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.size(avatarSize).clip(CircleShape)
                                                )
                                            }
                                            else -> ModalIconBadge(
                                                icon = item.icon ?: IconGlyphs.ArrowRight,
                                                size = badgeSize,
                                                iconSize = fsSp(tokens.fs14),
                                                backgroundColor = badgeBg,
                                                iconColor = ModalIconTint.copy(alpha = contentAlpha)
                                            )
                                        }
                                    }
                                }
                                ListOrderMode.ORDER -> {
                                    Box(
                                        modifier = iconSlotModifier.pointerInput(item.id) {
                                            detectVerticalDragGestures(
                                                onDragStart = {
                                                    dragDeltaY = 0f
                                                    draggingId = item.id
                                                },
                                                onDragEnd = {
                                                    dragDeltaY = 0f
                                                    draggingId = null
                                                },
                                                onDragCancel = {
                                                    dragDeltaY = 0f
                                                    draggingId = null
                                                },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    val step = (rowHeightPx * 0.7f).coerceAtLeast(32f)
                                                    dragDeltaY += dragAmount
                                                    while (dragDeltaY > step) {
                                                        dragDeltaY -= step
                                                        moveOrderItem(currentIndex, 1)
                                                    }
                                                    while (dragDeltaY < -step) {
                                                        dragDeltaY += step
                                                        moveOrderItem(currentIndex, -1)
                                                    }
                                                }
                                            )
                                        },
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = IconGlyphs.DragIndicator,
                                            fontFamily = LocalIconFont.current,
                                            color = if (draggingId == item.id) colors.accent1 else Color.White.copy(alpha = contentAlpha),
                                            fontSize = fsSp(tokens.fs17),
                                            lineHeight = fsSp(tokens.fs17) * 1.15f
                                        )
                                    }
                                }
                            }

                            if (item.inlineValue && !item.value.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.title,
                                        color = Color.White.copy(alpha = contentAlpha),
                                        fontSize = fsSp(tokens.fs15),
                                        lineHeight = fsSp(tokens.fs15) * 1.15f,
                                        modifier = Modifier
                                            .width(minOf(tokens.u * 15f, dialogWidth * 0.40f))
                                            .padding(end = tokens.u * 0.6f)
                                    )
                                    Text(
                                        text = item.value,
                                        color = colors.accent1.copy(alpha = contentAlpha),
                                        fontSize = fsSp(tokens.fs14),
                                        lineHeight = fsSp(tokens.fs14) * 1.15f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            } else {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = Color.White.copy(alpha = contentAlpha),
                                        fontSize = fsSp(tokens.fs15),
                                        lineHeight = fsSp(tokens.fs15) * 1.15f
                                    )
                                    if (!item.value.isNullOrBlank()) {
                                        Text(
                                            text = item.value,
                                            color = colors.accent1.copy(alpha = contentAlpha),
                                            fontSize = fsSp(tokens.fs12),
                                            lineHeight = fsSp(tokens.fs12) * 1.2f
                                        )
                                    }
                                }
                            }

                            if (!item.rightBadge.isNullOrBlank()) {
                                Spacer(Modifier.width(tokens.u * 0.8f))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.3f)
                                ) {
                                    if (!item.rightBadgeIcon.isNullOrBlank()) {
                                        Text(
                                            text = item.rightBadgeIcon,
                                            fontFamily = LocalIconFont.current,
                                            color = colors.accent1,
                                            fontSize = fsSp(tokens.fs10),
                                            lineHeight = fsSp(tokens.fs10) * 1.2f
                                        )
                                    }
                                    Text(
                                        text = item.rightBadge,
                                        color = colors.accent1,
                                        fontSize = fsSp(tokens.fs10),
                                        lineHeight = fsSp(tokens.fs10) * 1.2f
                                    )
                                }
                            }

                            if (mode == ListOrderMode.THEME && item.swatches.isNotEmpty()) {
                                Spacer(Modifier.width(tokens.u * 0.8f))
                                Row(horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.35f)) {
                                    item.swatches.forEach { swatch ->
                                        Box(
                                            modifier = Modifier
                                                .size(tokens.fs13)
                                                .clip(CircleShape)
                                                .background(swatch)
                                        )
                                    }
                                }
                            }

                            if (mode == ListOrderMode.MULTI) {
                                Spacer(Modifier.width(tokens.u * 0.8f))
                                Text(
                                    text = if (item.selected) IconGlyphs.Check else IconGlyphs.Clear,
                                    fontFamily = LocalIconFont.current,
                                    color = (if (item.selected) colors.accent1 else Color(0xFF8E8E93)).copy(alpha = contentAlpha),
                                    fontSize = fsSp(tokens.fs17),
                                    lineHeight = fsSp(tokens.fs17) * 1.15f
                                )
                            }

                            if (mode == ListOrderMode.ORDER) {
                                Spacer(Modifier.width(tokens.u * 0.8f))
                                AnimeTvSwitch(
                                    checked = item.selected,
                                    enabled = item.enabled && !item.disabledByOther
                                )
                            }
                        }
                    }
                }
            }

            if (!footerTip.isNullOrBlank()) {
                Text(
                    text = footerTip,
                    color = Color(0xFF9E9EA6),
                    fontSize = fsSp(tokens.fs8),
                    lineHeight = fsSp(tokens.fs8) * 1.25f,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = tokens.u * 1.2f,
                            end = tokens.u * 1.2f,
                            top = tokens.u * 0.2f,
                            bottom = tokens.u * 1.0f
                        )
                )
            }
        }
    }
}

@Composable
internal fun AnimeTvSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val density = LocalDensity.current
    val trackWidth = tokens.u * 4.2f
    val trackHeight = tokens.u * 2.4f
    val thumbSize = tokens.u * 1.8f
    val thumbInset = (trackHeight - thumbSize) / 2f
    val alpha = if (enabled) 1f else 0.38f
    val animEnabled = tokens.tim2s > 0
    val colorSpec = if (animEnabled) {
        tween<Color>(durationMillis = tokens.tim2s, easing = tokens.easing)
    } else {
        snap()
    }
    val targetTrackColor = when {
        !enabled && checked -> colors.dimm1
        checked -> colors.primary3.copy(alpha = alpha)
        else -> Color.Transparent
    }
    val targetBorderColor = if (checked) {
        Color.Transparent
    } else {
        Color(0xFF8E8E93).copy(alpha = 0.45f * alpha)
    }
    val targetThumbColor = if (checked) {
        Color.White.copy(alpha = alpha)
    } else {
        Color(0xFF8E8E93).copy(alpha = alpha)
    }
    val trackColor by animateColorAsState(
        targetValue = targetTrackColor,
        animationSpec = colorSpec
    )
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = colorSpec
    )
    val thumbColor by animateColorAsState(
        targetValue = targetThumbColor,
        animationSpec = colorSpec
    )
    val targetThumbOffsetPx = with(density) {
        (if (checked) trackWidth - thumbSize - thumbInset else thumbInset).toPx()
    }
    val thumbOffsetPx by animateFloatAsState(
        targetValue = targetThumbOffsetPx,
        animationSpec = if (animEnabled) {
            tween(durationMillis = tokens.tim2s, easing = tokens.easing)
        } else {
            snap()
        }
    )

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, borderColor, CircleShape)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer { translationX = thumbOffsetPx }
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
fun ConfirmDialog(
    title: String?,
    message: String,
    titleIcon: String? = null,
    yesLabel: String = "YES",
    noLabel: String = "NO",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val playClickSound = LocalNavigationSound.current
    val yesRequester = remember { FocusRequester() }
    val noRequester = remember { FocusRequester() }

    AnimeTvModalScrim(onDismiss = onDismiss) { animProgress, tokens, _ ->
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        ModalWindowFocusRequestEffect(
            focusKey = Unit,
            isWindowFocused = isWindowFocused,
            isTouch = tokens.isTouch,
            requester = yesRequester
        )
        val baseWidth = if (tokens.portrait) tokens.vh * 36f else tokens.vw * 40f
        val dialogWidth = baseWidth.coerceAtMost(tokens.screenWidth * 0.90f)
        val btnWidth = dialogWidth * (if (tokens.portrait) 0.40f else 0.45f)
        val dialogRadius = modalDialogRadius(tokens)
        val cardShape = RoundedCornerShape(modalCardRadius(tokens))
        val hasTitle = !title.isNullOrBlank()

        Column(
            modifier = Modifier
                .modalWindowSurface(
                    width = dialogWidth,
                    cornerRadius = dialogRadius,
                    animProgress = animProgress,
                    minScale = 0.8f,
                    backgroundColor = ModalWindowBg,
                    shadowEnabled = !shadowsDisabled,
                    shadowElevation = tokens.u * 0.6f,
                    borderColor = ModalBorderColor
                )
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Back || event.key == Key.Escape)
                    ) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            onDismiss()
                        }
                        true
                    } else false
                }
        ) {
            if (!title.isNullOrBlank()) {
                ModalHeaderBar(title = title, titleIcon = titleIcon)
            }

            val headingSize = fsSp(tokens.fs20)
            val parsedMessage = remember(message, headingSize) {
                parseDialogMarkup(message, headingSize = headingSize)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = tokens.u * 1.0f,
                        end = tokens.u * 1.0f,
                        top = if (hasTitle) 0.dp else tokens.u * 1.0f
                    )
                    .clip(cardShape)
                    .background(ModalCardBg)
                    .padding(horizontal = tokens.u * 1.4f, vertical = tokens.u * 1.3f)
            ) {
                Text(
                    text = parsedMessage,
                    color = Color(0xFFD1D1D6),
                    fontSize = fsSp(tokens.fs15),
                    lineHeight = fsSp(tokens.fs15) * 1.4f,
                    textAlign = if (hasTitle) TextAlign.Start else TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(tokens.u * 1f),
                horizontalArrangement = Arrangement.spacedBy(tokens.u * 1f, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (noLabel.isNotBlank()) {
                    DialogActionButton(
                        label = yesLabel,
                        focusRequester = yesRequester,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onConfirm
                    )
                    DialogActionButton(
                        label = noLabel,
                        focusRequester = noRequester,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onDismiss
                    )
                } else {
                    DialogActionButton(
                        label = yesLabel,
                        width = btnWidth,
                        focusRequester = yesRequester,
                        onClick = onConfirm
                    )
                }
            }
        }
    }
}

@Composable
fun AppUpdateDialog(
    update: AppUpdateInfo,
    isDownloading: Boolean = false,
    downloadProgress: AppUpdateDownloadProgress? = null,
    downloadError: String? = null,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onDontRemind: () -> Unit,
    onCancelDownload: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val playClickSound = LocalNavigationSound.current
    val updateNowRequester = remember { FocusRequester() }
    val laterRequester = remember { FocusRequester() }
    val dontRemindRequester = remember { FocusRequester() }
    val hideRequester = remember { FocusRequester() }
    val cancelRequester = remember { FocusRequester() }
    val changelogScroll = rememberScrollState()
    val changelogScope = rememberCoroutineScope()
    var changelogFocused by remember { mutableStateOf(false) }
    val secondaryActions = remember(laterRequester, dontRemindRequester, onLater, onDontRemind) {
        listOf(
            Triple("Later", laterRequester, onLater),
            Triple("Don't Remind Me", dontRemindRequester, onDontRemind)
        )
    }
    val allActions = remember(updateNowRequester, onUpdateNow, secondaryActions) {
        listOf(Triple("Update Now", updateNowRequester, onUpdateNow)) + secondaryActions
    }

    AnimeTvModalScrim(onDismiss = onDismiss) { animProgress, tokens, colors ->
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        ModalWindowFocusRequestEffect(
            focusKey = isDownloading,
            isWindowFocused = isWindowFocused,
            isTouch = tokens.isTouch,
            requester = if (isDownloading) hideRequester else updateNowRequester
        )
        val baseWidth = if (tokens.portrait) tokens.vh * 40f else tokens.vw * 48f
        val dialogWidth = baseWidth.coerceAtMost(tokens.screenWidth * 0.90f)
        val dialogRadius = modalDialogRadius(tokens)
        val cardShape = RoundedCornerShape(modalCardRadius(tokens))
        val density = LocalDensity.current
        val scrollStepPx = with(density) { (tokens.fs14 * 4f).toPx() }

        Column(
            modifier = Modifier
                .modalWindowSurface(
                    width = dialogWidth,
                    cornerRadius = dialogRadius,
                    animProgress = animProgress,
                    minScale = 0.8f,
                    backgroundColor = ModalWindowBg,
                    shadowEnabled = !shadowsDisabled,
                    shadowElevation = tokens.u * 0.6f,
                    borderColor = ModalBorderColor
                )
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Back || event.key == Key.Escape)
                    ) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            onDismiss()
                        }
                        true
                    } else false
                }
        ) {
            ModalHeaderBar(
                title = "Update Available - Version ${update.versionName}",
                titleIcon = IconGlyphs.Update
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.u * 1.0f)
                    .heightIn(max = tokens.vh * 42f)
                    .clip(cardShape)
                    .background(ModalCardBg)
                    .then(
                        if (changelogFocused) Modifier.border(1.5.dp, colors.accent1, cardShape)
                        else Modifier
                    )
                    .onFocusChanged { changelogFocused = it.hasFocus }
                    .focusProperties { canFocus = changelogScroll.maxValue > 0 }
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || changelogScroll.maxValue <= 0) {
                            return@onPreviewKeyEvent false
                        }
                        when (event.key) {
                            Key.DirectionUp -> {
                                if (changelogScroll.value > 0) {
                                    changelogScope.launch { changelogScroll.animateScrollBy(-scrollStepPx) }
                                }
                                true
                            }
                            Key.DirectionDown -> {
                                if (changelogScroll.value < changelogScroll.maxValue) {
                                    changelogScope.launch { changelogScroll.animateScrollBy(scrollStepPx) }
                                    true
                                } else false
                            }
                            else -> false
                        }
                    }
                    .verticalScroll(changelogScroll)
                    .padding(horizontal = tokens.u * 1.4f, vertical = tokens.u * 1.3f),
                verticalArrangement = Arrangement.spacedBy(tokens.u * 0.6f)
            ) {
                Text(
                    text = "Download Size: ${update.sizeLabel}",
                    color = Color.White,
                    fontSize = fsSp(tokens.fs15),
                    lineHeight = fsSp(tokens.fs15) * 1.25f,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Changelogs:",
                    color = Color.White,
                    fontSize = fsSp(tokens.fs15),
                    lineHeight = fsSp(tokens.fs15) * 1.25f,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = update.changelog,
                    color = Color(0xFFD1D1D6),
                    fontSize = fsSp(tokens.fs14),
                    lineHeight = fsSp(tokens.fs14) * 1.4f
                )
            }

            if (isDownloading) {
                AppUpdateDownloadProgressPanel(
                    downloadProgress = downloadProgress,
                    tokens = tokens,
                    colors = colors,
                    cardShape = cardShape
                )
            } else if (!downloadError.isNullOrBlank()) {
                Text(
                    text = downloadError,
                    color = Color(0xFFFF7A7A),
                    fontSize = fsSp(tokens.fs13),
                    lineHeight = fsSp(tokens.fs13) * 1.25f,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.u * 1.2f, vertical = tokens.u * 0.4f)
                )
            }

            if (isDownloading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(tokens.u * 1f),
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.8f, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DialogActionButton(
                        label = "Hide",
                        focusRequester = hideRequester,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onDismiss
                    )
                    DialogActionButton(
                        label = "Cancel",
                        focusRequester = cancelRequester,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onCancelDownload
                    )
                }
            } else if (tokens.portrait) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.u * 1f),
                    verticalArrangement = Arrangement.spacedBy(tokens.u * 0.8f)
                ) {
                    DialogActionButton(
                        label = "Update Now",
                        focusRequester = updateNowRequester,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onUpdateNow
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.8f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        secondaryActions.forEach { (label, requester, action) ->
                            DialogActionButton(
                                label = label,
                                focusRequester = requester,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onClick = action
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(tokens.u * 1f),
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.8f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    allActions.forEach { (label, requester, action) ->
                        DialogActionButton(
                            label = label,
                            focusRequester = requester,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = action
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppUpdateDownloadProgressPanel(
    downloadProgress: AppUpdateDownloadProgress?,
    tokens: AnimeTvTokens,
    colors: AnimeTvThemeColors,
    cardShape: RoundedCornerShape
) {
    val trackHeight = (tokens.u * 0.65f).coerceIn(6.dp, 10.dp)
    val statusLabel = formatUpdateProgressLabel(downloadProgress)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = tokens.u * 1.0f, end = tokens.u * 1.0f, top = tokens.u * 0.8f)
            .clip(cardShape)
            .background(ModalCardBg)
            .border(1.dp, ModalBorderColor, cardShape)
            .padding(horizontal = tokens.u * 1.4f, vertical = tokens.u * 1.0f),
        verticalArrangement = Arrangement.spacedBy(tokens.u * 0.65f)
    ) {
        Text(
            text = statusLabel,
            color = Color.White,
            fontSize = fsSp(tokens.fs14),
            lineHeight = fsSp(tokens.fs14) * 1.25f,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(Color(0xFF2C2C32))
        ) {
            if (downloadProgress != null && downloadProgress.totalBytes > 0L) {
                val targetFraction =
                    (downloadProgress.downloadedBytes.toDouble() / downloadProgress.totalBytes.toDouble())
                        .toFloat()
                        .coerceIn(0f, 1f)
                val animatedFraction by animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = if (tokens.tim2s > 0) {
                        tween(durationMillis = tokens.tim2s, easing = tokens.easing)
                    } else {
                        snap()
                    },
                    label = "app-update-progress"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(colors.accent1)
                )
            } else {
                val sweepFraction = 0.36f
                val sweepProgressState: State<Float> = if (tokens.tim10s > 0) {
                    val transition = rememberInfiniteTransition(label = "app-update-indeterminate")
                    transition.animateFloat(
                        initialValue = -sweepFraction,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1200, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "app-update-sweep"
                    )
                } else {
                    remember { mutableFloatStateOf(0.32f) }
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val barWidth = size.width * sweepFraction
                    val startX = size.width * sweepProgressState.value
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(
                        color = colors.accent1,
                        topLeft = Offset(startX, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = corner
                    )
                }
            }
        }
    }
}

private fun formatUpdateProgressLabel(progress: AppUpdateDownloadProgress?): String {
    if (progress == null) return "Starting download..."
    val downloaded = progress.downloadedBytes.coerceAtLeast(0L)
    val total = progress.totalBytes
    if (total > 0L) {
        val clamped = downloaded.coerceAtMost(total)
        val percent = ((clamped.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        return if (total >= BYTES_PER_MIB) {
            "Downloading update... $percent% (${formatUpdateMegabytes(clamped)} / ${formatUpdateMegabytes(total)} MB)"
        } else {
            val downloadedKb = if (clamped == 0L) 0L else maxOf(1L, clamped / BYTES_PER_KIB)
            val totalKb = maxOf(1L, total / BYTES_PER_KIB)
            "Downloading update... $percent% ($downloadedKb / $totalKb KB)"
        }
    }
    if (downloaded <= 0L) return "Starting download..."
    return if (downloaded >= BYTES_PER_MIB) {
        "Downloading update... ${formatUpdateMegabytes(downloaded)} MB"
    } else {
        "Downloading update... ${maxOf(1L, downloaded / BYTES_PER_KIB)} KB"
    }
}

private fun formatUpdateMegabytes(bytes: Long): String {
    val clamped = bytes.coerceAtLeast(0L)
    val whole = clamped / BYTES_PER_MIB
    val rem = clamped % BYTES_PER_MIB
    val tenths = (rem * 10L + BYTES_PER_MIB / 2L) / BYTES_PER_MIB
    val adjustedWhole = whole + tenths / 10L
    val adjustedTenth = tenths % 10L
    return "$adjustedWhole.$adjustedTenth"
}

@Composable
fun TextPromptDialog(
    title: String,
    initialValue: String = "",
    placeholder: String = "",
    maxLength: Int = 18,
    isPin: Boolean = false,
    okLabel: String = "OK",
    cancelLabel: String = "Cancel",
    promptKey: Any? = Unit,
    shouldHideKeyboardOnConfirm: (String) -> Boolean = { true },
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    AnimeTvModalScrim(onDismiss = currentOnDismiss) { animProgress, tokens, colors ->
        key(promptKey) {
            TextPromptDialogContent(
                animProgress = animProgress,
                tokens = tokens,
                colors = colors,
                title = title,
                initialValue = initialValue,
                placeholder = placeholder,
                maxLength = maxLength,
                isPin = isPin,
                okLabel = okLabel,
                cancelLabel = cancelLabel,
                shouldHideKeyboardOnConfirm = shouldHideKeyboardOnConfirm,
                onConfirm = onConfirm,
                onDismiss = currentOnDismiss
            )
        }
    }
}

@Composable
internal fun TextPromptDialogContent(
    animProgress: State<Float>,
    tokens: AnimeTvTokens,
    colors: AnimeTvThemeColors,
    title: String,
    initialValue: String = "",
    placeholder: String = "",
    maxLength: Int = 18,
    isPin: Boolean = false,
    okLabel: String = "OK",
    cancelLabel: String = "Cancel",
    shouldHideKeyboardOnConfirm: (String) -> Boolean = { true },
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val playClickSound = LocalNavigationSound.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    val isTouch = tokens.isTouch
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentShouldHideKeyboardOnConfirm by rememberUpdatedState(shouldHideKeyboardOnConfirm)

    var boxFocused by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var pendingReturnFocus by remember { mutableStateOf(false) }
    var appliedInitialFocusForMode by remember { mutableStateOf<Boolean?>(null) }
    var value by remember(initialValue, isPin) {
        mutableStateOf(
            if (isPin) initialValue.filter { it.isDigit() }.take(maxLength)
            else initialValue.take(maxLength)
        )
    }
    var textFieldValue by remember(initialValue, isPin) {
        mutableStateOf(TextFieldValue(value, TextRange(value.length)))
    }
    val activeFieldValue = if (textFieldValue.text == value) {
        textFieldValue
    } else {
        TextFieldValue(value, TextRange(value.length))
    }
    val boxRequester = remember { FocusRequester() }
    val inputRequester = remember { FocusRequester() }
    val okRequester = remember { FocusRequester() }
    val cancelRequester = remember { FocusRequester() }

    val dismissPrompt: () -> Unit = {
        keyboardController?.hide()
        currentOnDismiss()
    }
    val submitPrompt: (Boolean) -> Unit = { playSound ->
        if (playSound) playClickSound()
        editing = false
        if (!isTouch || currentShouldHideKeyboardOnConfirm(value)) {
            keyboardController?.hide()
        }
        currentOnConfirm(value)
    }

    // Wait for Dialog window focus so initial focus and IME show do not drop during window swaps.
    LaunchedEffect(isTouch, isWindowFocused) {
        if (!isWindowFocused) return@LaunchedEffect
        if (appliedInitialFocusForMode == isTouch) return@LaunchedEffect
        yield()
        if (isTouch) {
            var focused = runCatching { inputRequester.requestFocus() }.getOrDefault(false)
            if (!focused) {
                withFrameNanos {}
                focused = runCatching { inputRequester.requestFocus() }.getOrDefault(false)
            }
            if (focused || inputFocused) {
                appliedInitialFocusForMode = true
                keyboardController?.show()
            }
        } else {
            val switchingFromTouch = appliedInitialFocusForMode == true
            if (switchingFromTouch) {
                editing = false
                keyboardController?.hide()
            }
            if (!editing) {
                var focused = runCatching { boxRequester.requestFocus() }.getOrDefault(false)
                if (!focused) {
                    withFrameNanos {}
                    if (!editing) {
                        focused = runCatching { boxRequester.requestFocus() }.getOrDefault(false)
                    }
                }
                if (focused || boxFocused) {
                    appliedInitialFocusForMode = false
                }
            }
        }
    }

    LaunchedEffect(editing, isWindowFocused) {
        if (editing && isWindowFocused) {
            yield()
            var focused = runCatching { inputRequester.requestFocus() }.getOrDefault(false)
            if (!focused) {
                withFrameNanos {}
                focused = runCatching { inputRequester.requestFocus() }.getOrDefault(false)
            }
            if (focused || inputFocused) {
                keyboardController?.show()
            } else {
                editing = false
            }
        }
    }

    LaunchedEffect(pendingReturnFocus, isWindowFocused) {
        if (pendingReturnFocus && isWindowFocused) {
            yield()
            var focused = runCatching { boxRequester.requestFocus() }.getOrDefault(false)
            if (!focused) {
                withFrameNanos {}
                runCatching { boxRequester.requestFocus() }
            }
            pendingReturnFocus = false
        }
    }

    val baseWidth = if (tokens.portrait) tokens.vh * 36f else tokens.vw * 40f
    val dialogWidth = baseWidth.coerceAtMost(tokens.screenWidth * 0.90f)
    val dialogRadius = modalDialogRadius(tokens)
    val cardShape = RoundedCornerShape(modalCardRadius(tokens))
    val inputShape = RoundedCornerShape((tokens.u * 1.2f).coerceIn(10.dp, 16.dp))
    val fieldActive = boxFocused || inputFocused

    Column(
        modifier = Modifier
            .modalWindowSurface(
                width = dialogWidth,
                cornerRadius = dialogRadius,
                animProgress = animProgress,
                minScale = 0.8f,
                backgroundColor = ModalWindowBg,
                shadowEnabled = !shadowsDisabled,
                shadowElevation = tokens.u * 0.6f,
                borderColor = ModalBorderColor
            )
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Back || event.key == Key.Escape)
                ) {
                    if (!event.isRepeatKeyDown()) {
                        playClickSound()
                        dismissPrompt()
                    }
                    true
                } else false
            }
    ) {
        ModalHeaderBar(title = title)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.u * 1.0f)
                .clip(cardShape)
                .background(ModalCardBg)
                .padding(horizontal = tokens.u * 1.2f, vertical = tokens.u * 1.2f),
            verticalArrangement = Arrangement.spacedBy(tokens.u * 0.9f)
        ) {
            if (placeholder.isNotBlank()) {
                val headingSize = fsSp(tokens.fs20)
                val parsedPlaceholder = remember(placeholder, headingSize) {
                    parseDialogMarkup(placeholder, headingSize = headingSize)
                }
                Text(
                    text = parsedPlaceholder,
                    color = Color(0xFFD1D1D6),
                    fontSize = fsSp(tokens.fs15),
                    lineHeight = fsSp(tokens.fs15) * 1.4f,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(inputShape)
                    .background(Color(0xFF101012))
                    .border(
                        width = if (fieldActive) 1.5.dp else 1.dp,
                        color = if (fieldActive) colors.accent1 else ModalBorderColor,
                        shape = inputShape
                    )
                    .then(
                        if (isTouch) {
                            Modifier.pointerInput(keyboardController) {
                                detectTapGestures {
                                    runCatching { inputRequester.requestFocus() }
                                    keyboardController?.show()
                                }
                            }
                        } else Modifier
                    )
                    .padding(horizontal = tokens.u * 1.0f, vertical = tokens.u * 0.8f),
                contentAlignment = Alignment.Center
            ) {
                BasicTextField(
                    value = activeFieldValue,
                    onValueChange = { raw ->
                        val filtered = if (isPin) raw.text.filter { it.isDigit() } else raw.text
                        val clamped = filtered.take(maxLength)
                        textFieldValue = if (clamped == raw.text) {
                            raw
                        } else {
                            TextFieldValue(
                                text = clamped,
                                selection = TextRange(raw.selection.end.coerceIn(0, clamped.length))
                            )
                        }
                        value = clamped
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = fsSp(tokens.fs15),
                        lineHeight = fsSp(tokens.fs15) * 1.2f,
                        textAlign = TextAlign.Center
                    ),
                    cursorBrush = SolidColor(colors.accent1),
                    visualTransformation = if (isPin) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Text,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        submitPrompt(false)
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputRequester)
                        .focusProperties { canFocus = isTouch || editing || pendingReturnFocus }
                        .onFocusChanged { state ->
                            val wasFocused = inputFocused
                            inputFocused = state.hasFocus
                            if (isTouch && state.hasFocus && isWindowFocused) {
                                keyboardController?.show()
                            } else if (wasFocused && !state.hasFocus) {
                                val wasEditing = editing
                                editing = false
                                if (!isTouch && wasEditing) keyboardController?.hide()
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.Enter, Key.NumPadEnter -> {
                                        submitPrompt(true)
                                        true
                                    }
                                    Key.DirectionCenter -> {
                                        playClickSound()
                                        keyboardController?.show()
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        keyboardController?.hide()
                                        editing = false
                                        if (!runCatching { okRequester.requestFocus() }.getOrDefault(false)) {
                                            focusManager.moveFocus(FocusDirection.Down)
                                        }
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        if (!isTouch) {
                                            keyboardController?.hide()
                                            editing = false
                                            pendingReturnFocus = true
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                )

                // Gate TV IME behind OK/tap while avoiding 1-frame focus escape before fieldRequester focuses.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .focusRequester(boxRequester)
                        .focusProperties { canFocus = !isTouch && (!editing || !inputFocused) }
                        .onFocusChanged { boxFocused = it.isFocused }
                        .navigationFocusable(enabled = !isTouch && (!editing || !inputFocused))
                        .then(
                            if (!isTouch && !editing) {
                                Modifier
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                                playClickSound()
                                                editing = true
                                                true
                                            }
                                            Key.DirectionDown -> {
                                                runCatching { okRequester.requestFocus() }
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .pointerInput(Unit) {
                                        detectTapGestures {
                                            playClickSound()
                                            editing = true
                                        }
                                    }
                            } else Modifier
                        )
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(tokens.u * 1f),
            horizontalArrangement = Arrangement.spacedBy(tokens.u * 1f, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DialogActionButton(
                label = okLabel,
                focusRequester = okRequester,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = { submitPrompt(false) }
            )
            DialogActionButton(
                label = cancelLabel,
                focusRequester = cancelRequester,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = dismissPrompt
            )
        }
    }
}

@Composable
internal fun DialogActionButton(
    label: String,
    width: Dp? = null,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor = when {
        focused -> colors.primary1
        hovered -> colors.primary2
        else -> ModalButtonBg
    }

    Box(
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .clip(CircleShape)
            .background(bgColor)
            .then(
                if (focused) Modifier.border(1.5.dp, colors.accent1, CircleShape)
                else Modifier
            )
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .focusRequester(focusRequester)
            .navigationClickable(onClick = onClick)
            .padding(horizontal = tokens.u * 1.2f, vertical = tokens.u * 0.7f),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = fsSp(tokens.fs15),
            lineHeight = fsSp(tokens.fs15) * 1.15f,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AboutPopupDialog(
    visible: Boolean,
    loadingText: String? = null,
    qrImageUrl: String? = null,
    qrContent: (@Composable () -> Unit)? = null,
    caption: String? = null,
    onClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val playClickSound = LocalNavigationSound.current
    val cardFocusRequester = remember { FocusRequester() }
    var cardFocused by remember { mutableStateOf(false) }

    val hasClickAction = onClick != null
    AnimeTvModalScrim(onDismiss = onDismiss) { animProgress, tokens, colors ->
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        ModalWindowFocusRequestEffect(
            focusKey = hasClickAction,
            isWindowFocused = isWindowFocused,
            isTouch = tokens.isTouch,
            requester = cardFocusRequester
        )
        val cardShape = RoundedCornerShape((tokens.u * 1.6f).coerceIn(14.dp, 22.dp))
        Column(
            modifier = Modifier
                .widthIn(min = tokens.u * 15f)
                .graphicsLayer {
                    val p = animProgress.value
                    val cardScale = 0.5f + 0.5f * p
                    scaleX = cardScale
                    scaleY = cardScale
                    alpha = p
                }
                .then(
                    if (!shadowsDisabled) {
                        Modifier.shadow(tokens.u * 0.3f, cardShape, clip = false)
                    } else Modifier
                )
                .clip(cardShape)
                .background(Color.White)
                .then(
                    if (onClick != null && cardFocused) {
                        Modifier.border((tokens.u * 0.2f).coerceAtLeast(2.dp), colors.accent1, cardShape)
                    } else Modifier
                )
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Back || event.key == Key.Escape)
                    ) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            onDismiss()
                        }
                        true
                    } else false
                }
                .then(
                    if (onClick != null) {
                        Modifier
                            .onFocusChanged { cardFocused = it.hasFocus }
                            .focusRequester(cardFocusRequester)
                            .navigationClickable(onClick = onClick)
                    } else {
                        Modifier
                            .pointerInput(Unit) { detectTapGestures {} }
                            .focusRequester(cardFocusRequester)
                            .focusable()
                    }
                )
                .padding(tokens.u * 2f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (loadingText != null) {
                AnimeTvSpinner(
                    size = tokens.u * 4f,
                    strokeWidth = tokens.u * 0.4f,
                    color = colors.primary2
                )
                Spacer(Modifier.height(tokens.u * 0.8f))
                Text(
                    text = loadingText,
                    color = colors.primary1,
                    fontSize = fsSp(tokens.fs14),
                    lineHeight = fsSp(tokens.fs14) * 1.25f,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
            if (qrContent != null) {
                Box(modifier = Modifier.padding(bottom = tokens.u * 1f)) {
                    qrContent()
                }
            } else if (!qrImageUrl.isNullOrBlank()) {
                val platformContext = LocalPlatformContext.current
                val density = LocalDensity.current
                val qrSize = tokens.u * 20f
                val qrPx = with(density) { qrSize.roundToPx().coerceAtLeast(1) }
                val qrRequest = remember(platformContext, qrImageUrl, qrPx) {
                    ImageRequest.Builder(platformContext)
                        .data(qrImageUrl)
                        .size(qrPx, qrPx)
                        .precision(Precision.INEXACT)
                        .build()
                }
                AsyncImage(
                    model = qrRequest,
                    contentDescription = caption,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .padding(bottom = tokens.u * 1f)
                        .size(qrSize)
                )
            }
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    color = colors.primary1,
                    fontSize = fsSp(tokens.fs14),
                    lineHeight = fsSp(tokens.fs14) * 1.25f,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun ImgPickerDialog(
    title: String,
    items: List<ImgPickerItem>,
    onSelect: (ImgPickerItem) -> Unit,
    onDismiss: () -> Unit
) {
    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
    val playClickSound = LocalNavigationSound.current
    var initialFocusApplied by remember { mutableStateOf(false) }
    var focusedBySelectedMatch by remember { mutableStateOf(false) }
    var userMovedFocus by remember { mutableStateOf(false) }
    var focusedItemId by remember { mutableStateOf<String?>(null) }
    var focusedItemIndex by remember { mutableIntStateOf(0) }
    var pendingFocusIndex by remember { mutableStateOf<Int?>(null) }
    val hasDistinctIds = remember(items) {
        items.map { it.id }.distinct().size == items.size
    }
    val gridState = rememberLazyGridState()

    LaunchedEffect(items) {
        if (items.isEmpty()) return@LaunchedEffect
        val selectedIndex = items.indexOfFirst { it.selected }
        if (!initialFocusApplied) {
            initialFocusApplied = true
            if (selectedIndex >= 0) {
                focusedBySelectedMatch = true
                pendingFocusIndex = selectedIndex
            } else {
                focusedBySelectedMatch = false
                pendingFocusIndex = 0
            }
        } else if (!focusedBySelectedMatch && !userMovedFocus && selectedIndex >= 0) {
            focusedBySelectedMatch = true
            pendingFocusIndex = selectedIndex
        } else {
            val currentId = focusedItemId
            if (currentId != null) {
                val newIndex = items.indexOfFirst { it.id == currentId }
                if (newIndex >= 0 && newIndex != focusedItemIndex) {
                    pendingFocusIndex = newIndex
                }
            }
        }
    }

    LaunchedEffect(pendingFocusIndex) {
        val target = pendingFocusIndex ?: return@LaunchedEffect
        if (target in items.indices) {
            gridState.scrollToItem(target)
        }
    }

    AnimeTvModalScrim(onDismiss = onDismiss) { animProgress, tokens, colors ->
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        val baseWidth = if (tokens.portrait) tokens.vw * 84f else tokens.vw * 43f
        val dialogWidth = baseWidth.coerceAtMost(tokens.screenWidth * 0.94f)
        val dialogRadius = modalDialogRadius(tokens)
        val cardShape = RoundedCornerShape(modalCardRadius(tokens))
        val gridShape = RoundedCornerShape((tokens.u * 1.3f).coerceIn(10.dp, 16.dp))
        val tileShape = RoundedCornerShape(tokens.u * 0.6f)
        val gridMaxHeight = if (tokens.portrait) tokens.vw * 64f else tokens.vw * 33f
        val platformContext = LocalPlatformContext.current
        val density = LocalDensity.current
        val cellPx = with(density) {
            ((dialogWidth - tokens.vw * 0.5f) / 4f).roundToPx().coerceAtLeast(1)
        }

        Column(
            modifier = Modifier
                .modalWindowSurface(
                    width = dialogWidth,
                    cornerRadius = dialogRadius,
                    animProgress = animProgress,
                    minScale = 0.8f,
                    backgroundColor = ModalWindowBg,
                    shadowEnabled = !shadowsDisabled,
                    shadowElevation = tokens.u * 0.6f,
                    borderColor = ModalBorderColor
                )
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Back || event.key == Key.Escape)
                    ) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            onDismiss()
                        }
                        true
                    } else false
                }
        ) {
            ModalHeaderBar(title = title)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = tokens.u * 1.0f, end = tokens.u * 1.0f, bottom = tokens.u * 1.0f)
                    .clip(cardShape)
                    .background(ModalCardBg)
                    .padding(6.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    contentPadding = PaddingValues(tokens.u * 0.6f),
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.5f),
                    verticalArrangement = Arrangement.spacedBy(tokens.u * 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = gridMaxHeight)
                        .clip(gridShape)
                        .background(Color(0xFF141416))
                ) {
                    itemsIndexed(items, key = { index, item -> if (hasDistinctIds) item.id else "${item.id}_$index" }) { index, item ->
                        val requester = remember { FocusRequester() }
                        var focused by remember { mutableStateOf(false) }
                        val interactionSource = remember { MutableInteractionSource() }
                        val hovered by interactionSource.collectIsHoveredAsState()

                        LaunchedEffect(pendingFocusIndex, isWindowFocused) {
                            if (isWindowFocused && pendingFocusIndex == index) {
                                yield()
                                val focusAcquired = runCatching { requester.requestFocus() }.getOrDefault(false)
                                if (!focusAcquired && !tokens.isTouch) {
                                    withFrameNanos {}
                                    runCatching { requester.requestFocus() }
                                }
                                pendingFocusIndex = null
                            }
                        }

                        val outerBorderColor = when {
                            focused -> Color.White
                            hovered -> colors.primary3
                            else -> Color.Transparent
                        }
                        val focusBorderWidth = (tokens.u * 0.25f).coerceIn(2.dp, 3.dp)
                        val selectedBorderWidth = (tokens.u * 0.2f).coerceIn(1.5.dp, 2.5.dp)
                        val innerShape = RoundedCornerShape((tokens.u * 0.6f - focusBorderWidth).coerceAtLeast(2.dp))

                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(tileShape)
                                .hoverable(interactionSource = interactionSource)
                                .onFocusChanged {
                                    val active = it.hasFocus
                                    focused = active
                                    if (active) {
                                        if (focusedItemId != null && focusedItemId != item.id) {
                                            userMovedFocus = true
                                        }
                                        focusedItemId = item.id
                                        focusedItemIndex = index
                                    }
                                }
                                .focusRequester(requester)
                                .navigationClickable { onSelect(item) }
                        ) {
                            when {
                                item.drawableName != null -> Image(
                                    painter = platformImagePainter(item.drawableName),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                !item.imageUrl.isNullOrBlank() -> {
                                    val cellRequest = remember(platformContext, item.imageUrl, cellPx) {
                                        ImageRequest.Builder(platformContext)
                                            .data(item.imageUrl)
                                            .size(cellPx, cellPx)
                                            .precision(Precision.INEXACT)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = cellRequest,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> Box(
                                    modifier = Modifier.fillMaxSize().background(Color(0xFF26262C)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = item.icon ?: IconGlyphs.Block,
                                        fontFamily = LocalIconFont.current,
                                        color = Color(0xFF9E9EA6),
                                        fontSize = fsSp(tokens.vw * 5f)
                                    )
                                }
                            }

                            if ((focused || hovered) && item.title.isNotBlank()) {
                                Text(
                                    text = item.title,
                                    color = Color.White,
                                    fontSize = fsSp(tokens.fs10),
                                    lineHeight = fsSp(tokens.fs10) * 1.2f,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.4f))
                                        .padding(tokens.vw * 0.2f)
                                )
                            }

                            if (item.selected) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (focused || hovered) {
                                                Modifier
                                                    .padding(focusBorderWidth)
                                                    .border(selectedBorderWidth, colors.accent1, innerShape)
                                            } else {
                                                Modifier.border(selectedBorderWidth, colors.accent1, tileShape)
                                            }
                                        )
                                )
                            }

                            if (outerBorderColor != Color.Transparent) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(focusBorderWidth, outerBorderColor, tileShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppToastOverlay(message: String?) {
    val tokens = LocalAnimeTvTokens.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = tokens.screenHeight * 0.04f),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = !message.isNullOrBlank(),
            enter = fadeIn(tween(durationMillis = tokens.tim3s, easing = tokens.easing)),
            exit = fadeOut(tween(durationMillis = tokens.tim3s, easing = tokens.easing))
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = tokens.screenWidth * 0.90f)
                    .clip(RoundedCornerShape(tokens.fs40))
                    .background(Color(0xE6141414))
                    .padding(horizontal = tokens.fs10, vertical = tokens.fs15 * 0.4f)
            ) {
                Text(
                    text = message.orEmpty(),
                    color = Color.White,
                    fontSize = fsSp(tokens.fs15),
                    lineHeight = fsSp(tokens.fs15) * 1.2f,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun AnimeTvSpinner(
    size: Dp,
    strokeWidth: Dp = size * 0.1f,
    color: Color = LocalAnimeTvColors.current.primary2
) {
    val animEnabled = LocalAnimeTvTokens.current.tim10s > 0
    val outerAngleState: State<Float>
    val innerOffsetState: State<Float>
    if (animEnabled) {
        val transition = rememberInfiniteTransition(label = "z-loader")
        // Outer ring replicates .z-loader's net -270deg per 2.5s (-1080deg over 10s).
        outerAngleState = transition.animateFloat(
            initialValue = 0f,
            targetValue = -1080f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 10000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "z-loader-outer"
        )
        // Inner arc replicates z-loader-innerani oscillating 90deg <-> 270deg every 0.5s.
        innerOffsetState = transition.animateFloat(
            initialValue = 90f,
            targetValue = 270f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "z-loader-inner"
        )
    } else {
        outerAngleState = remember { mutableFloatStateOf(0f) }
        innerOffsetState = remember { mutableFloatStateOf(180f) }
    }

    Canvas(modifier = Modifier.size(size)) {
        val outerAngle = outerAngleState.value
        val innerOffset = innerOffsetState.value
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val arcSize = androidx.compose.ui.geometry.Size(
            (this.size.width - strokePx).coerceAtLeast(1f),
            (this.size.height - strokePx).coerceAtLeast(1f)
        )
        val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Butt)

        drawArc(
            color = color,
            startAngle = outerAngle - 45f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        drawArc(
            color = color,
            startAngle = outerAngle + innerOffset - 45f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
    }
}

private fun parseDialogMarkup(raw: String, headingSize: TextUnit): AnnotatedString {
    val normalized = raw
        .replace(DIALOG_BR_REGEX, "\n")
        .replace(DIALOG_C_TAG_REGEX, "")
    return buildAnnotatedString {
        var i = 0
        while (i < normalized.length) {
            when {
                normalized.startsWith("<h6>", i, ignoreCase = true) -> {
                    val end = normalized.indexOf("</h6>", i + 4, ignoreCase = true)
                    if (end != -1) {
                        val content = normalized.substring(i + 4, end).trim()
                        val startIdx = length
                        append(content)
                        addStyle(
                            SpanStyle(
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = headingSize
                            ),
                            startIdx,
                            length
                        )
                        if (end + 5 < normalized.length) append('\n')
                        i = end + 5
                    } else {
                        append(normalized[i])
                        i++
                    }
                }
                normalized.startsWith("<b>", i, ignoreCase = true) -> {
                    val end = normalized.indexOf("</b>", i + 3, ignoreCase = true)
                    if (end != -1) {
                        val content = normalized.substring(i + 3, end)
                        val startIdx = length
                        append(content)
                        addStyle(
                            SpanStyle(color = Color.White, fontWeight = FontWeight.Bold),
                            startIdx,
                            length
                        )
                        i = end + 4
                    } else {
                        append(normalized[i])
                        i++
                    }
                }
                else -> {
                    append(normalized[i])
                    i++
                }
            }
        }
    }
}
