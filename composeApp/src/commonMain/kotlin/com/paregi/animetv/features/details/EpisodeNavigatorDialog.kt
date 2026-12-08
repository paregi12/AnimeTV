package com.paregi.animetv.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.core.theme.AnimeTvThemeColors
import com.paregi.animetv.core.theme.AnimeTvTokens
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalImageCdn
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.ui.AnimeTvModalScrim
import com.paregi.animetv.core.ui.DialogActionButton
import com.paregi.animetv.core.ui.ModalBorderColor
import com.paregi.animetv.core.ui.ModalButtonBg
import com.paregi.animetv.core.ui.ModalCardBg
import com.paregi.animetv.core.ui.ModalRowFocusBg
import com.paregi.animetv.core.ui.ModalRowHoverBg
import com.paregi.animetv.core.ui.ModalWindowBg
import com.paregi.animetv.core.ui.imageCdnUrl
import com.paregi.animetv.core.ui.modalCardRadius
import com.paregi.animetv.core.ui.modalDialogRadius
import com.paregi.animetv.core.ui.modalWindowSurface
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.isRepeatKeyDown
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.navigationFocusable
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.yield

private val EPISODE_NUMBER_REGEX = Regex("\\d+(?:\\.\\d+)?")
private val JUMP_ROW_NEG = listOf(-100, -50, -20)
private val JUMP_ROW_POS = listOf(20, 50, 100)

private data class PendingScrollTarget(
    val episode: Episode? = null,
    val filteredIndex: Int = -1,
    val animate: Boolean = true,
    val forceScroll: Boolean = false,
    val focusItem: Boolean = false,
    val nonce: Int = 0
)

private data class PendingFocusTarget(
    val index: Int,
    val nonce: Int
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun EpisodeNavigatorDialog(
    animeTitle: String,
    posterUrl: String?,
    episodes: List<Episode>,
    selectedEpisodeId: String?,
    onSelectEpisode: (Episode) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    onDismiss: () -> Unit
) {
    val playClickSound = LocalNavigationSound.current
    val shadowsDisabled = LocalPerformanceEffects.current.performanceEffectDisabled(2)

    var activeEpisodeId by remember(selectedEpisodeId) { mutableStateOf(selectedEpisodeId) }
    val currentEpisodeIndex = remember(episodes, activeEpisodeId) {
        if (episodes.isEmpty()) -1
        else activeEpisodeId?.let { id -> episodes.indexOfFirst { it.id == id } } ?: -1
    }
    val currentEpisode = episodes.getOrNull(currentEpisodeIndex)

    var goInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    val filteredEpisodes = remember(episodes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) episodes
        else episodes.filter { ep -> ep.number.contains(q, ignoreCase = true) }
    }
    val currentFilteredEpisodes by rememberUpdatedState(filteredEpisodes)

    val currentEpisodes by rememberUpdatedState(episodes)
    val currentBaseIndex by rememberUpdatedState(if (currentEpisodeIndex >= 0) currentEpisodeIndex else 0)
    val currentGoInput by rememberUpdatedState(goInput)

    val initialScrollIndex = remember {
        currentEpisode?.let { cur -> episodes.indexOfFirst { it.id == cur.id } }
            ?.takeIf { it >= 0 }
            ?: 0
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollIndex)
    val closeFocusRequester = remember { FocusRequester() }
    val goBoxRequester = remember { FocusRequester() }
    val goFieldRequester = remember { FocusRequester() }
    val goButtonRequester = remember { FocusRequester() }
    val searchBoxRequester = remember { FocusRequester() }
    val searchFieldRequester = remember { FocusRequester() }

    var pendingScrollNonce by remember { mutableIntStateOf(0) }
    var pendingScrollTarget by remember { mutableStateOf<PendingScrollTarget?>(null) }
    var focusNonce by remember { mutableIntStateOf(0) }
    var pendingFocusTarget by remember { mutableStateOf<PendingFocusTarget?>(null) }
    var listHasFocus by remember { mutableStateOf(false) }
    var keepListFocusAcrossScroll by remember { mutableStateOf(false) }

    val displayTotal = episodes.size
        .takeIf { it > 0 }
        ?.toString()
        ?: "?"

    fun jumpToEpisode(target: Episode, focusTargetItem: Boolean = false) {
        activeEpisodeId = target.id
        onSelectEpisode(target)
        val queryTrimmed = searchQuery.trim()
        if (queryTrimmed.isNotEmpty() && !target.number.contains(queryTrimmed, ignoreCase = true)) {
            searchQuery = ""
        }
        if (!focusTargetItem) {
            keepListFocusAcrossScroll = false
        }
        pendingScrollTarget = PendingScrollTarget(
            episode = target,
            animate = true,
            forceScroll = false,
            focusItem = focusTargetItem,
            nonce = ++pendingScrollNonce
        )
    }

    fun jumpByOffset(delta: Int) {
        val epList = currentEpisodes
        if (epList.isEmpty()) return
        val baseIndex = currentBaseIndex.coerceIn(0, epList.lastIndex)
        val targetIndex = (baseIndex + delta).coerceIn(0, epList.lastIndex)
        jumpToEpisode(epList[targetIndex])
    }

    fun submitGoToEpisode() {
        val epList = currentEpisodes
        val targetIndex = resolveGoTargetIndex(epList, currentGoInput) ?: return
        jumpToEpisode(epList[targetIndex])
    }

    LaunchedEffect(pendingScrollTarget) {
        val req = pendingScrollTarget ?: return@LaunchedEffect
        val list = currentFilteredEpisodes
        val targetIdx = when {
            req.episode != null -> list.indexOfFirst { it === req.episode }
                .takeIf { it >= 0 }
                ?: list.indexOfFirst { it.id == req.episode.id }
            else -> req.filteredIndex
        }
        if (targetIdx !in list.indices) {
            keepListFocusAcrossScroll = false
            pendingScrollTarget = null
            return@LaunchedEffect
        }
        val visible = listState.layoutInfo.visibleItemsInfo
        val fullyVisible = visible.any {
            it.index == targetIdx &&
                it.offset >= 0 &&
                it.offset + it.size <= listState.layoutInfo.viewportEndOffset
        }
        if (req.forceScroll || !fullyVisible) {
            if (req.animate) {
                // Teleport near distant targets first so long-list jumps animate quickly.
                val dist = abs(targetIdx - listState.firstVisibleItemIndex)
                if (dist > 30) {
                    val preJump = if (targetIdx > listState.firstVisibleItemIndex) {
                        (targetIdx - 15).coerceAtLeast(0)
                    } else {
                        (targetIdx + 15).coerceAtMost(list.lastIndex)
                    }
                    listState.scrollToItem(preJump)
                }
                listState.animateScrollToItem(targetIdx)
            } else {
                listState.scrollToItem(targetIdx)
            }
        }
        if (req.focusItem) {
            pendingFocusTarget = PendingFocusTarget(index = targetIdx, nonce = ++focusNonce)
        } else {
            keepListFocusAcrossScroll = false
        }
        pendingScrollTarget = null
    }

    AnimeTvModalScrim(onDismiss = onDismiss) { animProgress, tokens, colors ->
        val isTouch = tokens.isTouch
        val keyboardController = LocalSoftwareKeyboardController.current
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        var confirmKeyActiveInDialog by remember { mutableStateOf(false) }

        LaunchedEffect(isWindowFocused) {
            if (!isWindowFocused) {
                confirmKeyActiveInDialog = false
            }
        }

        LaunchedEffect(Unit) {
            if (isTouch) return@LaunchedEffect
            if (filteredEpisodes.isNotEmpty()) {
                pendingFocusTarget = PendingFocusTarget(
                    index = initialScrollIndex.coerceIn(0, filteredEpisodes.lastIndex),
                    nonce = ++focusNonce
                )
            } else {
                yield()
                runCatching { closeFocusRequester.requestFocus() }
            }
        }

        fun pageEpisodeList(forward: Boolean) {
            val list = currentFilteredEpisodes
            if (list.isEmpty()) return
            val layoutInfo = listState.layoutInfo
            val fullyVisibleCount = layoutInfo.visibleItemsInfo.count {
                it.offset >= 0 && it.offset + it.size <= layoutInfo.viewportEndOffset
            }
            val step = fullyVisibleCount.coerceAtLeast(5)
            val firstVisible = listState.firstVisibleItemIndex.coerceIn(0, list.lastIndex)
            val targetIdx = if (forward) {
                (firstVisible + step).coerceAtMost(list.lastIndex)
            } else {
                (firstVisible - step).coerceAtLeast(0)
            }
            val shouldFocusList = !isTouch && (listHasFocus || keepListFocusAcrossScroll)
            if (shouldFocusList) {
                keepListFocusAcrossScroll = true
            }
            pendingScrollTarget = PendingScrollTarget(
                filteredIndex = targetIdx,
                animate = !shouldFocusList,
                forceScroll = true,
                focusItem = shouldFocusList,
                nonce = ++pendingScrollNonce
            )
        }

        val onSearchQueryChange: (String) -> Unit = { next ->
            searchQuery = next
            pendingScrollTarget = null
            pendingFocusTarget = null
            keepListFocusAcrossScroll = false
        }
        val onSearchClear: () -> Unit = {
            searchQuery = ""
            pendingScrollTarget = null
            pendingFocusTarget = null
            keepListFocusAcrossScroll = false
        }
        val onSearchSubmit: () -> Unit = {
            if (!isTouch && filteredEpisodes.isNotEmpty()) {
                val topVisibleIdx = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.offset >= 0 }
                    ?.index
                    ?: listState.firstVisibleItemIndex
                pendingFocusTarget = PendingFocusTarget(
                    index = topVisibleIdx.coerceIn(0, filteredEpisodes.lastIndex),
                    nonce = ++focusNonce
                )
            }
        }

        val maxDialogWidth = tokens.screenWidth * 0.90f
        val dialogWidth = if (tokens.portrait) {
            tokens.screenWidth * 0.94f
        } else {
            (tokens.vw * 66f).coerceIn(minOf(520.dp, maxDialogWidth), maxDialogWidth)
        }
        val maxDialogHeight = if (tokens.portrait) {
            tokens.vh * 84f
        } else {
            minOf(tokens.vh * 84f, tokens.screenHeight * 0.88f)
        }
        val dialogRadius = modalDialogRadius(tokens)
        val cardShape = RoundedCornerShape(modalCardRadius(tokens))
        val firstEpisodeLabel = episodes.firstOrNull()?.number ?: "-"
        val lastEpisodeLabel = episodes.lastOrNull()?.number ?: "-"
        val hasEpisodes = episodes.isNotEmpty()
        val headerTitle = if (animeTitle.isNotBlank()) "$animeTitle - Episodes" else "Episodes"
        val fieldHeight = maxOf(tokens.u * 3.8f, tokens.fs15 * 2.25f)
        val renderJumpControls: @Composable (Boolean) -> Unit = { compact ->
            NavigatorJumpControls(
                firstEpisodeLabel = firstEpisodeLabel,
                lastEpisodeLabel = lastEpisodeLabel,
                hasEpisodes = hasEpisodes,
                goInput = goInput,
                onGoInputChange = { goInput = sanitizeEpisodeNumberInput(it) },
                onJumpBy = { delta ->
                    keyboardController?.hide()
                    jumpByOffset(delta)
                },
                onJumpStart = {
                    keyboardController?.hide()
                    currentEpisodes.firstOrNull()?.let { jumpToEpisode(it) }
                },
                onJumpEnd = {
                    keyboardController?.hide()
                    currentEpisodes.lastOrNull()?.let { jumpToEpisode(it) }
                },
                onSubmitGo = {
                    keyboardController?.hide()
                    submitGoToEpisode()
                },
                isTouch = isTouch,
                compact = compact,
                fieldHeight = fieldHeight,
                goBoxRequester = goBoxRequester,
                goFieldRequester = goFieldRequester,
                goButtonRequester = goButtonRequester,
                tokens = tokens
            )
        }
        val renderSearchField: @Composable () -> Unit = {
            NavigatorTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = "Search episode...",
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search,
                isTouch = isTouch,
                boxRequester = searchBoxRequester,
                fieldRequester = searchFieldRequester,
                leadingIcon = IconGlyphs.Search,
                showClearButton = searchQuery.isNotEmpty(),
                onClear = onSearchClear,
                returnFocusOnEnter = filteredEpisodes.isEmpty(),
                onSubmit = onSearchSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(fieldHeight)
            )
        }
        val renderEpisodeList: @Composable () -> Unit = {
            NavigatorEpisodeList(
                episodes = episodes,
                filteredEpisodes = filteredEpisodes,
                searchQuery = searchQuery,
                currentEpisodeId = currentEpisode?.id,
                listState = listState,
                pendingFocusTarget = pendingFocusTarget,
                onFocusTargetHandled = {
                    pendingFocusTarget = null
                    keepListFocusAcrossScroll = false
                },
                onFallbackFocus = { runCatching { closeFocusRequester.requestFocus() } },
                onListFocusChange = { listHasFocus = it },
                onPlayEpisode = { ep ->
                    keyboardController?.hide()
                    onPlayEpisode(ep)
                },
                tokens = tokens,
                colors = colors
            )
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
                .heightIn(max = maxDialogHeight)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .onPreviewKeyEvent { event ->
                    when (event.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> when (event.type) {
                            KeyEventType.KeyDown -> {
                                if (event.isRepeatKeyDown()) {
                                    true
                                } else {
                                    confirmKeyActiveInDialog = true
                                    false
                                }
                            }
                            KeyEventType.KeyUp -> {
                                val wasFreshPress = confirmKeyActiveInDialog
                                confirmKeyActiveInDialog = false
                                !wasFreshPress
                            }
                            else -> false
                        }
                        else -> {
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    if (!event.isRepeatKeyDown()) {
                                        keyboardController?.hide()
                                        playClickSound()
                                        onDismiss()
                                    }
                                    true
                                }
                                Key.PageUp, Key.ChannelUp -> {
                                    playClickSound()
                                    pageEpisodeList(forward = false)
                                    true
                                }
                                Key.PageDown, Key.ChannelDown -> {
                                    playClickSound()
                                    pageEpisodeList(forward = true)
                                    true
                                }
                                else -> false
                            }
                        }
                    }
                }
        ) {
            NavigatorHeaderRow(
                title = headerTitle,
                badgeText = "${currentEpisode?.number ?: "-"} / $displayTotal",
                closeFocusRequester = closeFocusRequester,
                onClose = {
                    keyboardController?.hide()
                    onDismiss()
                },
                tokens = tokens,
                colors = colors
            )

            if (tokens.portrait) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(
                            start = tokens.u * 1.0f,
                            end = tokens.u * 1.0f,
                            bottom = tokens.u * 1.0f
                        ),
                    verticalArrangement = Arrangement.spacedBy(tokens.u * 0.8f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = tokens.vh * 44f)
                            .clip(cardShape)
                            .background(ModalCardBg)
                            .verticalScroll(rememberScrollState())
                            .padding(tokens.u * 0.9f),
                        verticalArrangement = Arrangement.spacedBy(tokens.u * 0.55f)
                    ) {
                        renderJumpControls(true)
                        renderSearchField()
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(cardShape)
                            .background(ModalCardBg)
                            .padding(6.dp)
                    ) {
                        renderEpisodeList()
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(
                            start = tokens.u * 1.0f,
                            end = tokens.u * 1.0f,
                            bottom = tokens.u * 1.0f
                        ),
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.9f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .fillMaxHeight()
                            .clip(cardShape)
                            .background(ModalCardBg)
                            .verticalScroll(rememberScrollState())
                            .padding(tokens.u * 1.0f),
                        verticalArrangement = Arrangement.spacedBy(tokens.u * 0.75f)
                    ) {
                        NavigatorPosterHeader(
                            animeTitle = animeTitle,
                            posterUrl = posterUrl,
                            tokens = tokens
                        )
                        renderJumpControls(false)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(cardShape)
                            .background(ModalCardBg)
                            .padding(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = tokens.u * 0.35f,
                                    end = tokens.u * 0.35f,
                                    top = tokens.u * 0.3f,
                                    bottom = tokens.u * 0.45f
                                )
                        ) {
                            renderSearchField()
                        }

                        HorizontalDivider(
                            thickness = 1.dp,
                            color = ModalBorderColor,
                            modifier = Modifier.padding(
                                horizontal = tokens.u * 0.35f,
                                vertical = tokens.u * 0.15f
                            )
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(top = tokens.u * 0.2f)
                        ) {
                            renderEpisodeList()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigatorHeaderRow(
    title: String,
    badgeText: String,
    closeFocusRequester: FocusRequester,
    onClose: () -> Unit,
    tokens: AnimeTvTokens,
    colors: AnimeTvThemeColors
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = tokens.u * 1.3f,
                top = tokens.u * 1.1f,
                end = tokens.u * 1.1f,
                bottom = tokens.u * 0.8f
            ),
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.7f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = fsSp(tokens.fs15),
            lineHeight = fsSp(tokens.fs15) * 1.2f,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(ModalButtonBg)
                .border(1.dp, ModalBorderColor, CircleShape)
                .padding(horizontal = tokens.u * 0.75f, vertical = tokens.u * 0.32f),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badgeText,
                color = colors.accent1,
                fontSize = fsSp(tokens.fs11),
                lineHeight = fsSp(tokens.fs11) * 1.15f,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }

        NavigatorClosePill(
            focusRequester = closeFocusRequester,
            onClick = onClose,
            tokens = tokens,
            colors = colors
        )
    }
}

@Composable
private fun NavigatorClosePill(
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    tokens: AnimeTvTokens,
    colors: AnimeTvThemeColors
) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bgColor = when {
        focused -> colors.primary1
        hovered -> colors.primary2
        else -> ModalButtonBg
    }

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .then(
                if (focused) Modifier.border(1.5.dp, colors.accent1, CircleShape)
                else Modifier.border(1.dp, ModalBorderColor, CircleShape)
            )
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .focusRequester(focusRequester)
            .navigationClickable(onClick = onClick)
            .padding(horizontal = tokens.u * 0.9f, vertical = tokens.u * 0.42f),
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.35f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = IconGlyphs.Close,
            fontFamily = LocalIconFont.current,
            color = Color.White,
            fontSize = fsSp(tokens.fs12),
            lineHeight = fsSp(tokens.fs12),
            letterSpacing = 0.sp
        )
        Text(
            text = "Close",
            color = Color.White,
            fontSize = fsSp(tokens.fs12),
            lineHeight = fsSp(tokens.fs12) * 1.15f,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun NavigatorPosterHeader(
    animeTitle: String,
    posterUrl: String?,
    tokens: AnimeTvTokens
) {
    val platformContext = LocalPlatformContext.current
    val density = LocalDensity.current
    val imageCdn = LocalImageCdn.current
    val posterWidth = (tokens.u * 4.2f).coerceIn(36.dp, 54.dp)
    val posterShape = RoundedCornerShape((tokens.u * 0.7f).coerceIn(6.dp, 10.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.75f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .width(posterWidth)
                .aspectRatio(0.72f)
                .clip(posterShape)
                .background(Color(0xFF101012))
                .border(1.dp, ModalBorderColor, posterShape),
            contentAlignment = Alignment.Center
        ) {
            if (!posterUrl.isNullOrBlank()) {
                val request = remember(posterUrl, imageCdn, maxWidth, maxHeight, platformContext) {
                    val wPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
                    val hPx = with(density) { maxHeight.roundToPx().coerceAtLeast(1) }
                    ImageRequest.Builder(platformContext)
                        .data(imageCdnUrl(posterUrl, imageCdn))
                        .size(wPx, hPx)
                        .precision(Precision.INEXACT)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = animeTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = IconGlyphs.Movie,
                    fontFamily = LocalIconFont.current,
                    color = Color(0xFF8E8E93),
                    fontSize = fsSp(tokens.fs17)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(tokens.u * 0.2f)
        ) {
            Text(
                text = "Episode Navigator",
                color = Color.White,
                fontSize = fsSp(tokens.fs14),
                lineHeight = fsSp(tokens.fs14) * 1.2f,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Jump through episodes quickly",
                color = Color(0xFF9E9EA6),
                fontSize = fsSp(tokens.fs10),
                lineHeight = fsSp(tokens.fs10) * 1.25f,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NavigatorJumpControls(
    firstEpisodeLabel: String,
    lastEpisodeLabel: String,
    hasEpisodes: Boolean,
    goInput: String,
    onGoInputChange: (String) -> Unit,
    onJumpBy: (Int) -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onSubmitGo: () -> Unit,
    isTouch: Boolean,
    compact: Boolean,
    fieldHeight: Dp,
    goBoxRequester: FocusRequester,
    goFieldRequester: FocusRequester,
    goButtonRequester: FocusRequester,
    tokens: AnimeTvTokens
) {
    val gap = if (compact) tokens.u * 0.45f else tokens.u * 0.55f

    if (!compact) {
        Text(
            text = "Jump by",
            color = Color(0xFFB8B8C0),
            fontSize = fsSp(tokens.fs11),
            lineHeight = fsSp(tokens.fs11) * 1.2f,
            fontWeight = FontWeight.SemiBold
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            JUMP_ROW_NEG.forEach { delta ->
                NavigatorActionButton(
                    label = delta.toString(),
                    enabled = hasEpisodes,
                    onClick = { onJumpBy(delta) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            JUMP_ROW_POS.forEach { delta ->
                NavigatorActionButton(
                    label = "+$delta",
                    enabled = hasEpisodes,
                    onClick = { onJumpBy(delta) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        NavigatorActionButton(
            label = "Start (EP-$firstEpisodeLabel)",
            enabled = hasEpisodes,
            fontSize = fsSp(tokens.fs11),
            onClick = onJumpStart,
            modifier = Modifier.weight(1f)
        )
        NavigatorActionButton(
            label = "End (EP-$lastEpisodeLabel)",
            enabled = hasEpisodes,
            fontSize = fsSp(tokens.fs11),
            onClick = onJumpEnd,
            modifier = Modifier.weight(1f)
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.u * 0.35f)
    ) {
        Text(
            text = "Go to episode",
            color = Color(0xFFB8B8C0),
            fontSize = fsSp(tokens.fs11),
            lineHeight = fsSp(tokens.fs11) * 1.2f,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavigatorTextField(
                value = goInput,
                onValueChange = onGoInputChange,
                placeholder = "e.g. 500",
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Go,
                isTouch = isTouch,
                boxRequester = goBoxRequester,
                fieldRequester = goFieldRequester,
                returnFocusOnEnter = true,
                onSubmit = onSubmitGo,
                modifier = Modifier
                    .weight(1f)
                    .height(fieldHeight)
            )
            DialogActionButton(
                label = "Go",
                focusRequester = goButtonRequester,
                modifier = Modifier
                    .height(fieldHeight)
                    .alpha(if (hasEpisodes) 1f else 0.45f),
                onClick = { if (hasEpisodes) onSubmitGo() }
            )
        }
    }
}

@Composable
private fun NavigatorActionButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = fsSp(LocalAnimeTvTokens.current.fs12)
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor = when {
        !enabled -> ModalButtonBg.copy(alpha = 0.55f)
        focused -> colors.primary1
        hovered -> colors.primary2
        else -> ModalButtonBg
    }

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(bgColor)
            .then(
                if (focused && enabled) Modifier.border(1.5.dp, colors.accent1, CircleShape)
                else Modifier
            )
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .onFocusChanged { focused = it.hasFocus }
            .navigationClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = tokens.u * 0.55f, vertical = tokens.u * 0.55f),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NavigatorTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    isTouch: Boolean,
    boxRequester: FocusRequester,
    fieldRequester: FocusRequester,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: String? = null,
    showClearButton: Boolean = false,
    onClear: () -> Unit = {},
    returnFocusOnEnter: Boolean = true
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val playClickSound = LocalNavigationSound.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var boxFocused by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var pendingReturnFocus by remember { mutableStateOf(false) }
    var clearFocused by remember { mutableStateOf(false) }
    val clearInteraction = remember { MutableInteractionSource() }
    val clearHovered by clearInteraction.collectIsHoveredAsState()

    var textFieldValue by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val activeValue = if (textFieldValue.text == value) {
        textFieldValue
    } else {
        TextFieldValue(value, TextRange(value.length))
    }
    LaunchedEffect(value) {
        if (textFieldValue.text != value) {
            textFieldValue = TextFieldValue(value, TextRange(value.length))
        }
    }

    // Gate BasicTextField focus behind editing on TV so D-pad traversal never triggers IME.
    LaunchedEffect(editing) {
        if (editing) {
            yield()
            runCatching { fieldRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    LaunchedEffect(pendingReturnFocus) {
        if (pendingReturnFocus) {
            yield()
            runCatching { boxRequester.requestFocus() }
            pendingReturnFocus = false
        }
    }

    val fieldActive = boxFocused || fieldFocused
    val inputShape = RoundedCornerShape((tokens.u * 1.2f).coerceIn(10.dp, 16.dp))
    val fontSize = fsSp(tokens.fs13)
    val handleImeSubmit: () -> Unit = {
        keyboardController?.hide()
        if (!isTouch) {
            editing = false
            if (returnFocusOnEnter) pendingReturnFocus = true
        }
        onSubmit()
    }
    val moveOutOfField: (FocusDirection) -> Unit = { direction ->
        keyboardController?.hide()
        editing = false
        val moved = focusManager.moveFocus(direction)
        if (!moved && !isTouch) pendingReturnFocus = true
    }

    Row(
        modifier = modifier
            .clip(inputShape)
            .background(Color(0xFF101012))
            .border(
                width = if (fieldActive) 1.5.dp else 1.dp,
                color = if (fieldActive) colors.accent1 else ModalBorderColor,
                shape = inputShape
            )
            .padding(horizontal = tokens.u * 0.75f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.45f)
    ) {
        if (!leadingIcon.isNullOrBlank()) {
            Text(
                text = leadingIcon,
                fontFamily = LocalIconFont.current,
                color = if (fieldActive) colors.accent1 else Color(0xFF8E8E93),
                fontSize = fsSp(tokens.fs14),
                lineHeight = fsSp(tokens.fs14),
                letterSpacing = 0.sp
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(
                    if (isTouch) {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures {
                                playClickSound()
                                runCatching { fieldRequester.requestFocus() }
                                keyboardController?.show()
                            }
                        }
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            BasicTextField(
                value = activeValue,
                onValueChange = { next ->
                    textFieldValue = next
                    if (next.text != value) {
                        onValueChange(next.text)
                    }
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = fontSize,
                    lineHeight = fontSize * 1.2f
                ),
                cursorBrush = SolidColor(colors.accent1),
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(
                    onGo = { handleImeSubmit() },
                    onSearch = { handleImeSubmit() },
                    onDone = { handleImeSubmit() }
                ),
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                color = Color(0xFF7A7A82),
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.2f,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldRequester)
                    .focusProperties { canFocus = isTouch || editing || pendingReturnFocus }
                    .onFocusChanged { state ->
                        val wasFocused = fieldFocused
                        fieldFocused = state.hasFocus
                        if (isTouch && state.hasFocus) {
                            keyboardController?.show()
                        } else if (wasFocused && !state.hasFocus) {
                            editing = false
                            if (!isTouch) keyboardController?.hide()
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.NumPadEnter -> {
                                playClickSound()
                                handleImeSubmit()
                                true
                            }
                            Key.DirectionCenter -> {
                                playClickSound()
                                keyboardController?.show()
                                true
                            }
                            Key.DirectionDown -> {
                                moveOutOfField(FocusDirection.Down)
                                true
                            }
                            Key.DirectionUp -> {
                                moveOutOfField(FocusDirection.Up)
                                true
                            }
                            Key.DirectionLeft -> {
                                if (activeValue.selection.collapsed && activeValue.selection.start == 0) {
                                    moveOutOfField(FocusDirection.Left)
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionRight -> {
                                if (activeValue.selection.collapsed && activeValue.selection.end == activeValue.text.length) {
                                    moveOutOfField(FocusDirection.Right)
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }
            )

            // Non-overlapping sibling shield keeps Clear focusable while blocking TV IME until OK/tap.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .focusRequester(boxRequester)
                    .focusProperties { canFocus = !isTouch && (!editing || !fieldFocused) }
                    .onFocusChanged { boxFocused = it.isFocused }
                    .navigationFocusable(enabled = !isTouch && (!editing || !fieldFocused))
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
                                        else -> false
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures {
                                        playClickSound()
                                        editing = true
                                    }
                                }
                        } else {
                            Modifier
                        }
                    )
            )
        }

        if (showClearButton) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        when {
                            clearFocused -> colors.primary1
                            clearHovered -> colors.primary2
                            else -> ModalButtonBg
                        }
                    )
                    .then(
                        if (clearFocused) Modifier.border(1.5.dp, colors.accent1, CircleShape)
                        else Modifier
                    )
                    .hoverable(interactionSource = clearInteraction)
                    .onFocusChanged { clearFocused = it.hasFocus }
                    .navigationClickable {
                        if (!isTouch) pendingReturnFocus = true
                        onClear()
                    }
                    .padding(tokens.u * 0.35f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = IconGlyphs.Clear,
                    fontFamily = LocalIconFont.current,
                    color = Color.White,
                    fontSize = fsSp(tokens.fs11),
                    lineHeight = fsSp(tokens.fs11),
                    letterSpacing = 0.sp
                )
            }
        }
    }
}

@Composable
private fun NavigatorEpisodeList(
    episodes: List<Episode>,
    filteredEpisodes: List<Episode>,
    searchQuery: String,
    currentEpisodeId: String?,
    listState: LazyListState,
    pendingFocusTarget: PendingFocusTarget?,
    onFocusTargetHandled: () -> Unit,
    onFallbackFocus: () -> Unit,
    onListFocusChange: (Boolean) -> Unit,
    onPlayEpisode: (Episode) -> Unit,
    tokens: AnimeTvTokens,
    colors: AnimeTvThemeColors
) {
    if (filteredEpisodes.isEmpty()) {
        val emptyText = if (episodes.isEmpty()) {
            "No episodes available"
        } else {
            "No episodes match \"${searchQuery.trim()}\""
        }
        Box(
            modifier = Modifier.fillMaxSize().padding(tokens.u * 1.2f),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyText,
                color = Color(0xFF9E9EA6),
                fontSize = fsSp(tokens.fs13),
                lineHeight = fsSp(tokens.fs13) * 1.25f,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val rowShape = RoundedCornerShape((tokens.u * 1.4f).coerceIn(10.dp, 16.dp))
    val verticalPad = (if (tokens.portrait) tokens.vh * 1.35f else tokens.vw * 0.95f).coerceIn(8.dp, 14.dp)

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = tokens.u * 0.25f),
        verticalArrangement = Arrangement.spacedBy(tokens.u * 0.25f),
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { onListFocusChange(it.hasFocus) }
    ) {
        itemsIndexed(
            items = filteredEpisodes,
            key = { idx, ep -> "${ep.id}_$idx" },
            contentType = { _, _ -> "episode_row" }
        ) { idx, ep ->
            val requester = remember { FocusRequester() }
            var rowFocused by remember { mutableStateOf(false) }
            val interactionSource = remember { MutableInteractionSource() }
            val rowHovered by interactionSource.collectIsHoveredAsState()
            val isCurrent = currentEpisodeId != null && ep.id == currentEpisodeId

            LaunchedEffect(pendingFocusTarget) {
                val target = pendingFocusTarget
                if (target != null && target.index == idx) {
                    yield()
                    var ok = runCatching { requester.requestFocus() }.getOrDefault(false)
                    if (!ok) {
                        yield()
                        ok = runCatching { requester.requestFocus() }.getOrDefault(false)
                    }
                    if (!ok) {
                        onFallbackFocus()
                    }
                    onFocusTargetHandled()
                }
            }

            val rowBg = when {
                rowFocused -> ModalRowFocusBg
                rowHovered -> ModalRowHoverBg
                else -> Color.Transparent
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(rowBg, rowShape)
                    .then(
                        when {
                            rowFocused -> Modifier.border(1.5.dp, colors.accent1, rowShape)
                            isCurrent -> Modifier.border(1.dp, colors.accent1.copy(alpha = 0.5f), rowShape)
                            else -> Modifier
                        }
                    )
                    .hoverable(interactionSource = interactionSource)
                    .onFocusChanged { rowFocused = it.hasFocus }
                    .focusRequester(requester)
                    .navigationClickable { onPlayEpisode(ep) }
                    .padding(
                        horizontal = tokens.u * 1.2f,
                        vertical = verticalPad
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.7f)
            ) {
                Text(
                    text = "EP-${ep.number}",
                    color = if (isCurrent && !rowFocused) colors.accent1 else Color.White,
                    fontSize = fsSp(tokens.fs14),
                    lineHeight = fsSp(tokens.fs14) * 1.2f,
                    fontWeight = if (rowFocused || isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.primary1)
                            .border(1.dp, colors.accent1, CircleShape)
                            .padding(horizontal = tokens.u * 0.65f, vertical = tokens.u * 0.2f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Current",
                            color = Color.White,
                            fontSize = fsSp(tokens.fs10),
                            lineHeight = fsSp(tokens.fs10) * 1.15f,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

private fun sanitizeEpisodeNumberInput(raw: String): String {
    val filtered = buildString {
        var dotSeen = false
        for (ch in raw) {
            if (ch.isDigit()) {
                append(ch)
            } else if (ch == '.' && !dotSeen) {
                dotSeen = true
                append(ch)
            }
        }
    }
    return filtered.take(8)
}

private fun parseEpisodeNumeric(number: String): Double? {
    val trimmed = number.trim()
    return trimmed.toDoubleOrNull()
        ?: EPISODE_NUMBER_REGEX.find(trimmed)?.value?.toDoubleOrNull()
}

private fun resolveGoTargetIndex(episodes: List<Episode>, rawQuery: String): Int? {
    if (episodes.isEmpty()) return null
    val trimmed = rawQuery.trim()
    if (trimmed.isEmpty()) return null

    val exactIndex = episodes.indexOfFirst { it.number.trim().equals(trimmed, ignoreCase = true) }
    if (exactIndex >= 0) return exactIndex

    val targetNumeric = parseEpisodeNumeric(trimmed) ?: return null

    val numericEqualIndex = episodes.indexOfFirst { ep ->
        parseEpisodeNumeric(ep.number)?.let { abs(it - targetNumeric) < 1e-6 } == true
    }
    if (numericEqualIndex >= 0) return numericEqualIndex

    var bestIndex = -1
    var bestDiff = Double.POSITIVE_INFINITY
    for (i in episodes.indices) {
        val epNum = parseEpisodeNumeric(episodes[i].number) ?: continue
        val diff = abs(epNum - targetNumeric)
        if (diff < bestDiff) {
            bestDiff = diff
            bestIndex = i
        }
    }
    if (bestIndex >= 0) return bestIndex

    return (targetNumeric.roundToInt() - 1).coerceIn(0, episodes.lastIndex)
}
