package com.paregi.animetv.features.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paregi.animetv.PlatformAiringInfo
import com.paregi.animetv.PlatformHighRefreshWhile
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.ui.AnimeTvSpinner
import com.paregi.animetv.core.ui.AnimeTvTitledShelf
import com.paregi.animetv.core.ui.FocusCard
import com.paregi.animetv.core.ui.calculateCardDimensions
import com.paregi.animetv.domain.AiringEntry
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.platformAiringInfo
import com.paregi.animetv.platformScheduleDays
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ScheduleEntry(
    val airing: AiringEntry,
    val info: PlatformAiringInfo
) {
    val anime: Anime get() = airing.anime
    val episodeNumber: String get() = airing.episodeNumber
    val airingAtEpochSeconds: Long get() = airing.airingAtEpochSeconds
    val hasAired: Boolean get() = info.hasAired
    val timeLabel: String get() = info.timeLabel
}

@Composable
internal fun ScheduleScreen(
    entries: List<AiringEntry>,
    loading: Boolean,
    largeUi: Boolean,
    onAnimeSelected: (Anime) -> Unit,
    onScrollOffsetChange: (Dp) -> Unit = {},
    isActiveSection: Boolean = true,
    firstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    headerDownRequestNonce: Int = 0,
    onNavigateUpToHeader: (() -> Unit)? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val density = LocalDensity.current
    val maskEnabled = !LocalPerformanceEffects.current.performanceEffectDisabled(3)
    var todayDateKey by remember {
        mutableStateOf(platformScheduleDays().firstOrNull { it.isToday }?.dateLabel.orEmpty())
    }
    var minuteTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isActiveSection) {
        if (!isActiveSection) return@LaunchedEffect
        while (true) {
            val currentDate = platformScheduleDays().firstOrNull { it.isToday }?.dateLabel.orEmpty()
            if (currentDate != todayDateKey) {
                todayDateKey = currentDate
            }
            delay(60_000L)
            minuteTick += 1L
        }
    }
    val scheduleDays = remember(todayDateKey) { platformScheduleDays() }

    val entriesByOffset = remember(entries, todayDateKey, minuteTick) {
        entries.sortedBy { it.airingAtEpochSeconds }
            .distinctBy { it.anime.id to it.airingAtEpochSeconds }
            .map { ScheduleEntry(it, platformAiringInfo(it.airingAtEpochSeconds)) }
            .groupBy { it.info.dayOffset }
    }

    val todayOffset = remember(scheduleDays) {
        scheduleDays.firstOrNull { it.isToday }?.offset ?: 0
    }
    val todayEntries = remember(entriesByOffset, todayOffset) {
        entriesByOffset[todayOffset].orEmpty()
    }

    var todayInitialScrollApplied by remember(todayOffset) { mutableStateOf(todayEntries.isNotEmpty()) }
    val todayShelfState = remember(todayOffset) {
        val initialIdx = if (todayEntries.isNotEmpty()) {
            todayEntries.indexOfFirst { !it.hasAired }.coerceAtLeast(0)
        } else 0
        LazyListState(firstVisibleItemIndex = initialIdx)
    }
    LaunchedEffect(todayOffset, todayEntries) {
        if (!todayInitialScrollApplied && todayEntries.isNotEmpty()) {
            val firstUnairIndex = todayEntries.indexOfFirst { !it.hasAired }.coerceAtLeast(0)
            if (firstUnairIndex > 0) {
                todayShelfState.scrollToItem(firstUnairIndex)
            }
            todayInitialScrollApplied = true
        }
    }
    val dayShelfStates = remember(scheduleDays) {
        scheduleDays.associate { it.offset to LazyListState() }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var hasContentFocus by remember { mutableStateOf(false) }
    var pendingHeaderDownFocus by remember { mutableStateOf(false) }

    PlatformHighRefreshWhile {
        isActiveSection && (
            listState.isScrollInProgress ||
                todayShelfState.isScrollInProgress ||
                dayShelfStates.values.any { it.isScrollInProgress }
            )
    }

    val firstFocusableDayIndex = scheduleDays.indexOfFirst { day ->
        entriesByOffset[day.offset].orEmpty().isNotEmpty()
    }
    val firstFocusableLazyIndex = if (firstFocusableDayIndex >= 0) {
        (if (tokens.portrait) 1 else 0) + firstFocusableDayIndex
    } else -1

    val navigateUpFromFirstShelf: (() -> Boolean)? = remember(
        isActiveSection,
        onNavigateUpToHeader,
        listState,
        coroutineScope,
        onScrollOffsetChange
    ) {
        if (isActiveSection && onNavigateUpToHeader != null) {
            {
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    coroutineScope.launch {
                        listState.animateScrollToItem(0)
                        onScrollOffsetChange(0.dp)
                        withFrameNanos {}
                        onNavigateUpToHeader()
                    }
                } else {
                    onScrollOffsetChange(0.dp)
                    onNavigateUpToHeader()
                }
                true
            }
        } else null
    }

    LaunchedEffect(headerDownRequestNonce) {
        if (headerDownRequestNonce > 0 && isActiveSection) {
            if (firstFocusableLazyIndex >= 0 && !(loading && entries.isEmpty())) {
                pendingHeaderDownFocus = false
                if (listState.firstVisibleItemIndex > firstFocusableLazyIndex) {
                    listState.animateScrollToItem(firstFocusableLazyIndex)
                    withFrameNanos {}
                }
                if (!runCatching { firstShelfFocusRequester.requestFocus() }.getOrDefault(false)) {
                    listState.animateScrollToItem(firstFocusableLazyIndex)
                    withFrameNanos {}
                    runCatching { firstShelfFocusRequester.requestFocus() }
                }
            } else if (loading) {
                pendingHeaderDownFocus = true
            }
        }
    }

    LaunchedEffect(pendingHeaderDownFocus, firstFocusableLazyIndex, loading, entries.isEmpty(), isActiveSection) {
        if (!isActiveSection) {
            pendingHeaderDownFocus = false
            return@LaunchedEffect
        }
        if (!pendingHeaderDownFocus) return@LaunchedEffect
        if (firstFocusableLazyIndex >= 0 && !(loading && entries.isEmpty())) {
            pendingHeaderDownFocus = false
            if (!hasContentFocus) {
                if (listState.firstVisibleItemIndex > firstFocusableLazyIndex) {
                    listState.animateScrollToItem(firstFocusableLazyIndex)
                    withFrameNanos {}
                }
                if (!runCatching { firstShelfFocusRequester.requestFocus() }.getOrDefault(false)) {
                    listState.animateScrollToItem(firstFocusableLazyIndex)
                    withFrameNanos {}
                    runCatching { firstShelfFocusRequester.requestFocus() }
                }
            }
        } else if (!loading) {
            pendingHeaderDownFocus = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portrait = tokens.portrait
        val horizontalInset = if (portrait) tokens.vh * 2f else tokens.vw * 5f
        val topPad = if (portrait) tokens.vh * 2f + tokens.sysStatHeight else tokens.vw * 8f
        val bottomPad = if (portrait) tokens.sysNavHeight + tokens.vh * 10f else tokens.vw * 4f
        val cardDims = calculateCardDimensions(maxWidth, maxHeight, portrait, largeUi)
        val estimatedRowPx = with(density) { (cardDims.cardHeight + tokens.fs13 + tokens.u * 2.5f).toPx() }

        val scrollOffsetDp by remember(estimatedRowPx) {
            derivedStateOf {
                val px = if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    listState.firstVisibleItemIndex * estimatedRowPx + listState.firstVisibleItemScrollOffset
                }
                with(density) { px.toDp() }
            }
        }
        LaunchedEffect(scrollOffsetDp) {
            onScrollOffsetChange(scrollOffsetDp)
        }

        if (loading && entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPad),
                contentAlignment = Alignment.Center
            ) {
                AnimeTvSpinner(
                    size = tokens.u * 8f,
                    strokeWidth = tokens.u * 0.8f,
                    color = colors.primary2
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { hasContentFocus = it.hasFocus },
                contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
                verticalArrangement = Arrangement.spacedBy(tokens.u * 1f)
            ) {
                if (portrait) {
                    item(key = "schedule_title", contentType = "schedule_title") {
                        Text(
                            text = "Airing Schedule",
                            color = Color.White,
                            fontSize = fsSp(tokens.fs40),
                            lineHeight = fsSp(tokens.fs40) * 1.3f,
                            modifier = Modifier
                                .padding(start = tokens.vw * 5f, end = tokens.vw * 5f, bottom = tokens.vh * 2f)
                        )
                    }
                }

                scheduleDays.forEachIndexed { dayIdx, day ->
                    val dayEntries = entriesByOffset[day.offset].orEmpty()
                    val headerTitle = if (day.isToday) "${day.dayName} (Today)" else day.dayName
                    val isFirstFocusableDay = isActiveSection && dayIdx == firstFocusableDayIndex
                    item(key = "schedule_day_${day.offset}", contentType = "schedule_day") {
                        ScheduleDayShelf(
                            title = headerTitle,
                            entries = dayEntries,
                            shelfState = if (day.isToday) todayShelfState else (dayShelfStates[day.offset] ?: rememberLazyListState()),
                            horizontalInset = horizontalInset,
                            cardDims = cardDims,
                            largeUi = largeUi && !portrait,
                            maskEnabled = maskEnabled,
                            firstFocusRequester = if (isFirstFocusableDay) firstShelfFocusRequester else null,
                            onNavigateUpFromTopShelf = if (isFirstFocusableDay) navigateUpFromFirstShelf else null,
                            onAnimeSelected = onAnimeSelected
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleDayShelf(
    title: String,
    entries: List<ScheduleEntry>,
    shelfState: LazyListState,
    horizontalInset: Dp,
    cardDims: com.paregi.animetv.core.ui.CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    firstFocusRequester: FocusRequester? = null,
    onNavigateUpFromTopShelf: (() -> Boolean)? = null,
    onAnimeSelected: (Anime) -> Unit
) {
    val firstVisibleIdx by remember(shelfState) {
        derivedStateOf { shelfState.firstVisibleItemIndex }
    }
    AnimeTvTitledShelf(
        title = title,
        horizontalInset = horizontalInset,
        empty = entries.isEmpty(),
        loading = false,
        emptyText = "No schedule",
        cardHeight = cardDims.cardHeight,
        cardGap = cardDims.cardGap,
        rowState = shelfState,
        maskEnabled = maskEnabled,
        onRowUpKey = onNavigateUpFromTopShelf
    ) {
        itemsIndexed(
            items = entries,
            key = { idx, it -> "${it.anime.id}_${it.airingAtEpochSeconds}_$idx" },
            contentType = { _, _ -> "anime_card" }
        ) { idx, entry ->
            FocusCard(
                anime = entry.anime,
                cardWidth = cardDims.cardWidth,
                cardHeight = cardDims.cardHeight,
                posterWidth = cardDims.posterWidth,
                posterHeight = cardDims.posterHeight,
                cardTitleSize = cardDims.titleSize,
                cardTitleLineHeight = cardDims.titleLineHeight,
                onClick = { onAnimeSelected(entry.anime) },
                progressEpisode = entry.episodeNumber.takeIf { it.isNotBlank() },
                posterBottomLabel = entry.timeLabel,
                posterBottomIcon = if (entry.hasAired) IconGlyphs.Done else IconGlyphs.Schedule,
                posterBottomAired = entry.hasAired,
                largeUi = largeUi,
                useScheduleBadges = true,
                firstItemFocusRequester = if (idx == firstVisibleIdx) firstFocusRequester else null
            )
        }
    }
}
