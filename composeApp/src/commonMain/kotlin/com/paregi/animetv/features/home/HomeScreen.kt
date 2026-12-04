package com.paregi.animetv.features.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.paregi.animetv.PlatformHighRefreshWhile
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.ui.AnimeTvInlineTabs
import com.paregi.animetv.core.ui.AnimeTvShelfLoadMoreCard
import com.paregi.animetv.core.ui.AnimeTvShelfPlaceholder
import com.paregi.animetv.core.ui.AnimeTvSpinner
import com.paregi.animetv.core.ui.AnimeTvTitledShelf
import com.paregi.animetv.core.ui.CardDimensions
import com.paregi.animetv.core.ui.FocusCard
import com.paregi.animetv.core.ui.RegisterShelfScrollState
import com.paregi.animetv.core.ui.animeTvTextShadow
import com.paregi.animetv.core.ui.calculateCardDimensions
import com.paregi.animetv.core.ui.pbMenuEdgeFadeMask
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.HomeFeed
import com.paregi.animetv.domain.HomeLayout
import com.paregi.animetv.domain.WatchProgress
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.platformScheduleDays
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal fun HomeLayout.visibleHomeSections() =
    sections.filter { it.enabled && it.id != "continue_watching" }

internal fun HomeFeed.firstFocusableShelfIndex(homeLayout: HomeLayout): Int {
    val sectionById = sections.associateBy { it.id }
    return homeLayout.visibleHomeSections().indexOfFirst { pref ->
        pref.id == "altab" || sectionById[pref.id]?.items.orEmpty().isNotEmpty()
    }
}

@Composable
internal fun HomeScreen(
    feed: HomeFeed,
    loading: Boolean,
    largeUi: Boolean,
    trailerMode: Int,
    onAnimeSelected: (Anime) -> Unit,
    onContinueWatching: (Anime) -> Unit,
    watchHistory: List<WatchProgress> = emptyList(),
    homeLayout: HomeLayout = HomeLayout.default(),
    onScrollOffsetChange: (Dp) -> Unit = {},
    onRefreshRequested: () -> Unit = {},
    onAboutFooterClick: (() -> Unit)? = null,
    wallpaperUrl: String = "",
    sourceName: String = "Gotaku",
    isActiveSection: Boolean = true,
    heroFocusRequester: FocusRequester = remember { FocusRequester() },
    firstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    headerDownRequestNonce: Int = 0,
    onNavigateUpToHeader: (() -> Unit)? = null,
    loadingMoreSections: Set<String> = emptySet(),
    exhaustedSections: Set<String> = emptySet(),
    onLoadMoreSection: (String) -> Unit = {}
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val density = LocalDensity.current
    val maskEnabled = !LocalPerformanceEffects.current.performanceEffectDisabled(3)

    val featuredCount = feed.featured.size

    val listState = rememberLazyListState()
    val shelfStates = remember { mutableStateMapOf<String, LazyListState>() }
    val coroutineScope = rememberCoroutineScope()
    var hasContentFocus by remember { mutableStateOf(false) }
    var pendingHeaderDownFocus by remember { mutableStateOf(false) }

    PlatformHighRefreshWhile {
        isActiveSection && (listState.isScrollInProgress || shelfStates.values.any { it.isScrollInProgress })
    }

    val portrait = tokens.portrait
    val enabledHomeSections = remember(homeLayout.sections) {
        homeLayout.visibleHomeSections()
    }
    val sectionById = remember(feed.sections) {
        feed.sections.associateBy { it.id }
    }
    val firstFocusableShelfSectionIndex = remember(feed.sections, homeLayout.sections) {
        feed.firstFocusableShelfIndex(homeLayout)
    }
    val firstFocusableShelfLazyIndex = if (firstFocusableShelfSectionIndex >= 0) {
        (if (featuredCount > 0 || loading) 1 else 0) + firstFocusableShelfSectionIndex
    } else -1

    val focusFirstShelf: () -> Boolean = remember(
        firstFocusableShelfLazyIndex,
        firstShelfFocusRequester,
        listState,
        coroutineScope
    ) {
        {
            if (firstFocusableShelfLazyIndex < 0) {
                false
            } else if (runCatching { firstShelfFocusRequester.requestFocus() }.getOrDefault(false)) {
                true
            } else {
                coroutineScope.launch {
                    listState.animateScrollToItem(firstFocusableShelfLazyIndex)
                    withFrameNanos {}
                    runCatching { firstShelfFocusRequester.requestFocus() }
                }
                true
            }
        }
    }

    val navigateUpFromFirstShelf: () -> Boolean = remember(
        featuredCount,
        listState,
        heroFocusRequester,
        firstFocusableShelfLazyIndex,
        onNavigateUpToHeader,
        onScrollOffsetChange
    ) {
        {
            if (featuredCount > 0) {
                if (listState.firstVisibleItemIndex > 0 ||
                    listState.firstVisibleItemScrollOffset > 0 ||
                    !runCatching { heroFocusRequester.requestFocus() }.getOrDefault(false)
                ) {
                    coroutineScope.launch {
                        listState.animateScrollToItem(0)
                        onScrollOffsetChange(0.dp)
                        withFrameNanos {}
                        runCatching { heroFocusRequester.requestFocus() }
                    }
                }
                true
            } else if (onNavigateUpToHeader != null) {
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
            } else {
                false
            }
        }
    }

    LaunchedEffect(headerDownRequestNonce) {
        if (headerDownRequestNonce > 0 && isActiveSection) {
            if (featuredCount > 0) {
                pendingHeaderDownFocus = false
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    listState.animateScrollToItem(0)
                    withFrameNanos {}
                }
                runCatching { heroFocusRequester.requestFocus() }
            } else if (firstFocusableShelfLazyIndex >= 0) {
                pendingHeaderDownFocus = false
                if (listState.firstVisibleItemIndex > firstFocusableShelfLazyIndex) {
                    listState.animateScrollToItem(firstFocusableShelfLazyIndex)
                    withFrameNanos {}
                }
                if (!runCatching { firstShelfFocusRequester.requestFocus() }.getOrDefault(false)) {
                    listState.animateScrollToItem(firstFocusableShelfLazyIndex)
                    withFrameNanos {}
                    runCatching { firstShelfFocusRequester.requestFocus() }
                }
            } else if (loading) {
                pendingHeaderDownFocus = true
            }
        }
    }

    LaunchedEffect(pendingHeaderDownFocus, featuredCount, firstFocusableShelfLazyIndex, loading, isActiveSection) {
        if (!isActiveSection) {
            pendingHeaderDownFocus = false
            return@LaunchedEffect
        }
        if (!pendingHeaderDownFocus) return@LaunchedEffect
        if (featuredCount > 0) {
            pendingHeaderDownFocus = false
            if (!hasContentFocus) {
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    listState.animateScrollToItem(0)
                    withFrameNanos {}
                }
                runCatching { heroFocusRequester.requestFocus() }
            }
        } else if (firstFocusableShelfLazyIndex >= 0) {
            pendingHeaderDownFocus = false
            if (!hasContentFocus) {
                if (listState.firstVisibleItemIndex > firstFocusableShelfLazyIndex) {
                    listState.animateScrollToItem(firstFocusableShelfLazyIndex)
                    withFrameNanos {}
                }
                if (!runCatching { firstShelfFocusRequester.requestFocus() }.getOrDefault(false)) {
                    listState.animateScrollToItem(firstFocusableShelfLazyIndex)
                    withFrameNanos {}
                    runCatching { firstShelfFocusRequester.requestFocus() }
                }
            }
        } else if (!loading) {
            pendingHeaderDownFocus = false
        }
    }
    val effectiveLargeUi = largeUi && !portrait
    val horizontalInset = if (portrait) tokens.vh * 2f else tokens.vw * 5f
    val shelfSpacing = tokens.u * 1f
    val heroHeight = when {
        portrait -> (tokens.vh * 50f).coerceAtLeast(280.dp)
        effectiveLargeUi -> (tokens.vw * 40f).coerceAtLeast(300.dp)
        else -> (tokens.vw * 33f).coerceAtLeast(240.dp)
    }

    // Pull-to-refresh state for portrait / touch screens (#home_pull_refresh).
    val pullEnabled = portrait || tokens.isTouch
    val maxPullPx = with(density) { (tokens.vh * 24f).toPx().coerceAtLeast(120f) }
    val triggerPullPx = with(density) { (tokens.vh * 14f).toPx().coerceAtLeast(80f) }
    var pullDistancePx by remember { mutableFloatStateOf(0f) }
    var isRefreshingAnim by remember { mutableStateOf(false) }

    LaunchedEffect(isRefreshingAnim) {
        if (isRefreshingAnim) {
            delay(1300)
            isRefreshingAnim = false
        }
    }

    val pullNestedScroll = remember(pullEnabled, maxPullPx, triggerPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!pullEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                if (pullDistancePx > 0f && available.y < 0f) {
                    val consumedY = available.y.coerceAtLeast(-pullDistancePx)
                    pullDistancePx = (pullDistancePx + consumedY).coerceAtLeast(0f)
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (!pullEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                if (atTop && available.y > 0f && !isRefreshingAnim) {
                    pullDistancePx = (pullDistancePx + available.y * 0.6f).coerceIn(0f, maxPullPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullEnabled && pullDistancePx > 0f) {
                    if (pullDistancePx >= triggerPullPx && !isRefreshingAnim) {
                        isRefreshingAnim = true
                        onRefreshRequested()
                    }
                    pullDistancePx = 0f
                }
                return Velocity.Zero
            }
        }
    }

    val estimatedHeroPx = with(density) { heroHeight.toPx() }
    val alYearLabel = remember(feed.sections) {
        val fromFeed = feed.sections.firstOrNull { it.id == "alyear" }?.title
            ?.let { Regex("\\d{4}").find(it)?.value }
        fromFeed ?: currentYearFallback()
    }
    var alTabSelected by rememberSaveable { mutableStateOf("altop") }
    val resetScrollOffset = remember(onScrollOffsetChange) { { onScrollOffsetChange(0.dp) } }
    val onHeroFocusChanged: (Boolean) -> Unit = remember { {} }
    val onSelectAlTab = remember { { tabId: String -> alTabSelected = tabId } }

    @Suppress("UNUSED_VARIABLE")
    val unusedWatchHistoryRef = watchHistory
    @Suppress("UNUSED_VARIABLE")
    val unusedContinueRef = onContinueWatching

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(if (pullEnabled) Modifier.nestedScroll(pullNestedScroll) else Modifier)
    ) {
        val cardDims = calculateCardDimensions(maxWidth, maxHeight, portrait, largeUi)
        val estimatedShelfPx = with(density) { (cardDims.cardHeight + tokens.fs13 + tokens.u * 2.5f).toPx() }
        val estimatedFirstItemPx = if (featuredCount > 0 || loading) estimatedHeroPx else estimatedShelfPx
        val scrollOffsetDp by remember(estimatedFirstItemPx, estimatedShelfPx) {
            derivedStateOf {
                val idx = listState.firstVisibleItemIndex
                val off = listState.firstVisibleItemScrollOffset.toFloat()
                val px = if (idx == 0) off else estimatedFirstItemPx + (idx - 1) * estimatedShelfPx + off
                with(density) { px.toDp() }
            }
        }
        LaunchedEffect(scrollOffsetDp) {
            onScrollOffsetChange(scrollOffsetDp)
        }
        val showPullIndicator by remember(pullEnabled) {
            derivedStateOf { pullEnabled && (pullDistancePx > 0f || isRefreshingAnim) }
        }
        val topPad = if (featuredCount == 0 && !loading) {
            if (portrait) tokens.vh * 2f + tokens.sysStatHeight else tokens.vw * 8f
        } else 0.dp

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { hasContentFocus = it.hasFocus },
            contentPadding = PaddingValues(top = topPad),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing)
        ) {
            if (featuredCount > 0) {
                item(key = "home_featured", contentType = "home_featured") {
                    HomeHeroSection(
                        items = feed.featured,
                        listState = listState,
                        heroHeight = heroHeight,
                        trailerMode = trailerMode,
                        wallpaperActive = wallpaperUrl.isNotBlank(),
                        isActiveSection = isActiveSection,
                        heroFocusRequester = heroFocusRequester,
                        onFocusFirstShelf = focusFirstShelf,
                        onNavigateUpToHeader = onNavigateUpToHeader,
                        onResetScrollOffset = resetScrollOffset,
                        onFocusChanged = onHeroFocusChanged,
                        onAnimeSelected = onAnimeSelected
                    )
                }
            } else if (loading) {
                item(key = "home_featured_loader", contentType = "home_featured_loader") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimeTvSpinner(
                            size = tokens.u * 8f,
                            strokeWidth = tokens.u * 0.8f,
                            color = colors.primary2
                        )
                    }
                }
            }

            enabledHomeSections.forEachIndexed { shelfIdx, pref ->
                val isFirstFocusableShelf = isActiveSection && shelfIdx == firstFocusableShelfSectionIndex
                val rowRequester = if (isFirstFocusableShelf) firstShelfFocusRequester else null
                val rowUpHandler = if (isFirstFocusableShelf) navigateUpFromFirstShelf else null
                if (pref.id == "altab") {
                    val tabItems = sectionById[alTabSelected]?.items.orEmpty()
                    val isTabLoadingMore = alTabSelected in loadingMoreSections
                    val tabHasMore = alTabSelected !in exhaustedSections
                    item(key = "home_shelf_altab", contentType = "home_tabbed_shelf") {
                        HomeTabbedAniListShelf(
                            yearLabel = alYearLabel,
                            selectedTabId = alTabSelected,
                            onSelectTab = onSelectAlTab,
                            items = tabItems,
                            loading = loading,
                            loadingMore = isTabLoadingMore,
                            hasMore = tabHasMore,
                            horizontalInset = horizontalInset,
                            cardDims = cardDims,
                            largeUi = effectiveLargeUi,
                            maskEnabled = maskEnabled,
                            firstFocusRequester = rowRequester,
                            onNavigateUpFromTopShelf = rowUpHandler,
                            onLoadMore = remember(onLoadMoreSection, alTabSelected) { { onLoadMoreSection(alTabSelected) } },
                            isActiveSection = isActiveSection,
                            shelfStates = shelfStates,
                            onAnimeSelected = onAnimeSelected
                        )
                    }
                } else {
                    val shelf = sectionById[pref.id]
                    val title = shelf?.title ?: homeSectionTitle(pref.id, sourceName)
                    val items = shelf?.items.orEmpty()
                    val isLoadingMore = pref.id in loadingMoreSections
                    val hasMore = pref.id !in exhaustedSections
                    item(key = "home_shelf_${pref.id}", contentType = "home_standard_shelf") {
                        HomeStandardShelf(
                            sectionId = pref.id,
                            title = title,
                            animes = items,
                            loading = loading,
                            loadingMore = isLoadingMore,
                            hasMore = hasMore,
                            horizontalInset = horizontalInset,
                            cardDims = cardDims,
                            largeUi = effectiveLargeUi,
                            maskEnabled = maskEnabled,
                            isAniListCatalogShelf = pref.id.startsWith("al"),
                            firstFocusRequester = rowRequester,
                            onNavigateUpFromTopShelf = rowUpHandler,
                            onLoadMore = remember(onLoadMoreSection, pref.id) { { onLoadMoreSection(pref.id) } },
                            isActiveSection = isActiveSection,
                            shelfStates = shelfStates,
                            onAnimeSelected = onAnimeSelected
                        )
                    }
                }
            }

            item(key = "home_about", contentType = "home_about") {
                val resolvedSource = sourceName.ifBlank { "Gotaku" }
                val aboutShadow = animeTvTextShadow(blurMultiplier = 0.2f, offsetMultiplier = 0.2f)
                var aboutFocused by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (onAboutFooterClick != null) {
                                Modifier
                                    .onFocusChanged { aboutFocused = it.hasFocus }
                                    .navigationClickable(onClick = onAboutFooterClick)
                            } else Modifier
                        )
                        .padding(
                            top = tokens.u * 0.5f,
                            bottom = if (portrait) tokens.sysNavHeight + tokens.vh * 10f else tokens.vw * 2f
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "AnimeTV",
                        color = if (aboutFocused) colors.accent1 else Color.White.copy(alpha = 0.65f),
                        fontSize = fsSp(tokens.fs12),
                        fontWeight = if (aboutFocused) FontWeight.Bold else FontWeight.Normal,
                        style = LocalTextStyle.current.copy(shadow = aboutShadow),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Source $resolvedSource",
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = fsSp(tokens.fs10),
                        style = LocalTextStyle.current.copy(shadow = aboutShadow),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (showPullIndicator) {
            PullRefreshIndicator(
                pullDistanceProvider = { pullDistancePx },
                maxPullPx = maxPullPx,
                triggerPullPx = triggerPullPx,
                refreshing = isRefreshingAnim,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

@Composable
private fun PullRefreshIndicator(
    pullDistanceProvider: () -> Float,
    maxPullPx: Float,
    triggerPullPx: Float,
    refreshing: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val density = LocalDensity.current

    val spinDeg = if (refreshing) {
        val spinTransition = rememberInfiniteTransition(label = "pull_spin")
        val deg by spinTransition.animateFloat(
            initialValue = 0f,
            targetValue = 720f,
            animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
            label = "pull_deg"
        )
        deg
    } else 0f

    val minOffsetPx = with(density) { (tokens.vh * 10f).toPx() }
    val restingOffsetPx = with(density) { (tokens.vh * 10f + tokens.sysStatHeight).toPx() }
    val reached by remember(triggerPullPx) {
        derivedStateOf { pullDistanceProvider() >= triggerPullPx }
    }

    val circleSize = tokens.fs25 + tokens.fs10 * 2f
    Box(
        modifier = modifier
            .offset {
                val yPx = if (refreshing) restingOffsetPx else (pullDistanceProvider() - minOffsetPx)
                IntOffset(0, yPx.roundToInt())
            }
            .size(circleSize)
            .graphicsLayer {
                val progress = (pullDistanceProvider() / maxPullPx).coerceIn(0f, 1f)
                alpha = if (refreshing) 1f else progress
                rotationZ = if (refreshing) spinDeg else (progress * 360f - 360f)
            }
            .clip(CircleShape)
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (refreshing) IconGlyphs.ProgressActivity else IconGlyphs.Refresh,
            fontFamily = LocalIconFont.current,
            color = if (refreshing || reached) colors.accent1 else Color.Black,
            fontSize = fsSp(tokens.fs25)
        )
    }
}

private val YEAR_FOUR_DIGITS_REGEX = Regex("\\d{4}")

@Composable
private fun ShelfLoadMoreEffect(
    rowState: LazyListState,
    sectionKey: String,
    itemCount: Int,
    loading: Boolean,
    loadingMore: Boolean,
    hasMore: Boolean,
    isActiveSection: Boolean,
    settled: Boolean = true,
    onLoadMore: () -> Unit
) {
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    var lastRequestedCount by remember(sectionKey) { mutableIntStateOf(-1) }
    LaunchedEffect(loading) {
        if (loading) lastRequestedCount = -1
    }
    LaunchedEffect(rowState, sectionKey, isActiveSection, settled, itemCount, loading, loadingMore, hasMore) {
        if (!isActiveSection || !settled || itemCount == 0 || loading || loadingMore || !hasMore) return@LaunchedEffect
        if (lastRequestedCount == itemCount) {
            delay(3_000)
        }
        val triggerIndex = (itemCount - 1 - 3).coerceAtLeast(0)
        snapshotFlow { rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .first { it >= triggerIndex }
        lastRequestedCount = itemCount
        currentOnLoadMore()
    }
}

@Composable
private fun HomeStandardShelf(
    sectionId: String,
    title: String,
    animes: List<Anime>,
    loading: Boolean,
    loadingMore: Boolean = false,
    hasMore: Boolean = false,
    horizontalInset: Dp,
    cardDims: CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    isAniListCatalogShelf: Boolean = false,
    firstFocusRequester: FocusRequester? = null,
    onNavigateUpFromTopShelf: (() -> Boolean)? = null,
    onLoadMore: () -> Unit = {},
    isActiveSection: Boolean = true,
    shelfStates: MutableMap<String, LazyListState>? = null,
    onAnimeSelected: (Anime) -> Unit
) {
    val rowState = rememberLazyListState()
    RegisterShelfScrollState(shelfStates, sectionId, rowState)
    val firstVisibleIdx by remember(rowState) {
        derivedStateOf { rowState.firstVisibleItemIndex }
    }
    ShelfLoadMoreEffect(
        rowState = rowState,
        sectionKey = sectionId,
        itemCount = animes.size,
        loading = loading,
        loadingMore = loadingMore,
        hasMore = hasMore,
        isActiveSection = isActiveSection,
        onLoadMore = onLoadMore
    )
    AnimeTvTitledShelf(
        title = title,
        horizontalInset = horizontalInset,
        empty = animes.isEmpty(),
        loading = loading,
        emptyText = "No data...",
        cardHeight = cardDims.cardHeight,
        cardGap = cardDims.cardGap,
        rowState = rowState,
        maskEnabled = maskEnabled,
        onRowUpKey = onNavigateUpFromTopShelf
    ) {
        itemsIndexed(
            animes,
            key = { idx, anime -> "${anime.id}_$idx" },
            contentType = { _, _ -> "anime_card" }
        ) { idx, anime ->
            FocusCard(
                anime = anime,
                cardWidth = cardDims.cardWidth,
                cardHeight = cardDims.cardHeight,
                posterWidth = cardDims.posterWidth,
                posterHeight = cardDims.posterHeight,
                cardTitleSize = cardDims.titleSize,
                cardTitleLineHeight = cardDims.titleLineHeight,
                onClick = { onAnimeSelected(anime) },
                largeUi = largeUi,
                showBottomBadges = isAniListCatalogShelf && anime.id.startsWith("anilist:"),
                firstItemFocusRequester = if (idx == firstVisibleIdx) firstFocusRequester else null
            )
        }
        if (loadingMore) {
            item(key = "load_more_$sectionId", contentType = "load_more") {
                AnimeTvShelfLoadMoreCard(cardDims.cardWidth, cardDims.cardHeight)
            }
        }
    }
}

@Composable
private fun HomeTabbedAniListShelf(
    yearLabel: String,
    selectedTabId: String,
    onSelectTab: (String) -> Unit,
    items: List<Anime>,
    loading: Boolean,
    loadingMore: Boolean = false,
    hasMore: Boolean = false,
    horizontalInset: Dp,
    cardDims: CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    firstFocusRequester: FocusRequester? = null,
    onNavigateUpFromTopShelf: (() -> Boolean)? = null,
    onLoadMore: () -> Unit = {},
    isActiveSection: Boolean = true,
    shelfStates: MutableMap<String, LazyListState>? = null,
    onAnimeSelected: (Anime) -> Unit
) {
    val rowState = rememberLazyListState()
    RegisterShelfScrollState(shelfStates, "altab", rowState)
    var contentActive by remember { mutableStateOf(false) }
    var lastScrolledTabId by rememberSaveable { mutableStateOf(selectedTabId) }
    var settledTabId by remember { mutableStateOf(selectedTabId) }
    LaunchedEffect(selectedTabId) {
        if (lastScrolledTabId != selectedTabId) {
            settledTabId = ""
            rowState.scrollToItem(0)
            withFrameNanos {}
            lastScrolledTabId = selectedTabId
        }
        settledTabId = selectedTabId
    }
    ShelfLoadMoreEffect(
        rowState = rowState,
        sectionKey = selectedTabId,
        itemCount = items.size,
        loading = loading,
        loadingMore = loadingMore,
        hasMore = hasMore,
        isActiveSection = isActiveSection,
        settled = settledTabId == selectedTabId,
        onLoadMore = onLoadMore
    )
    val tabs = remember(yearLabel) {
        listOf(
            "altop" to "Top Anime",
            "alpopular" to "All Time Popular",
            "alyear" to "Top $yearLabel",
            "alupcoming" to "Upcoming"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (contentActive) 2f else 1f)
    ) {
        AnimeTvInlineTabs(
            title = "AniList",
            tabs = tabs,
            selectedTabId = selectedTabId,
            contentActive = contentActive,
            horizontalInset = horizontalInset,
            onTabSelected = onSelectTab,
            tabFocusRequester = firstFocusRequester,
            onUpKey = onNavigateUpFromTopShelf
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { contentActive = it.hasFocus }
        ) {
            if (items.isEmpty()) {
                AnimeTvShelfPlaceholder(
                    loading = loading,
                    emptyText = "No data...",
                    cardHeight = cardDims.cardHeight
                )
            } else {
                LazyRow(
                    state = rowState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pbMenuEdgeFadeMask(rowState, enabled = maskEnabled),
                    contentPadding = PaddingValues(horizontal = horizontalInset),
                    horizontalArrangement = Arrangement.spacedBy(cardDims.cardGap)
                ) {
                    itemsIndexed(
                        items,
                        key = { idx, anime -> "${selectedTabId}_${anime.id}_$idx" },
                        contentType = { _, _ -> "anime_card" }
                    ) { _, anime ->
                        FocusCard(
                            anime = anime,
                            cardWidth = cardDims.cardWidth,
                            cardHeight = cardDims.cardHeight,
                            posterWidth = cardDims.posterWidth,
                            posterHeight = cardDims.posterHeight,
                            cardTitleSize = cardDims.titleSize,
                            cardTitleLineHeight = cardDims.titleLineHeight,
                            onClick = { onAnimeSelected(anime) },
                            largeUi = largeUi,
                            showBottomBadges = true
                        )
                    }
                    if (loadingMore) {
                        item(key = "load_more_$selectedTabId", contentType = "load_more") {
                            AnimeTvShelfLoadMoreCard(cardDims.cardWidth, cardDims.cardHeight)
                        }
                    }
                }
            }
        }
    }
}

private fun currentYearFallback(): String {
    val firstDate = platformScheduleDays().firstOrNull()?.dateLabel.orEmpty()
    val match = YEAR_FOUR_DIGITS_REGEX.find(firstDate)?.value
    return match ?: "Year"
}
