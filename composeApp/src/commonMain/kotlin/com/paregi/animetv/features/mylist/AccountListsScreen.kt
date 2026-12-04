package com.paregi.animetv.features.mylist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.paregi.animetv.PlatformHighRefreshWhile
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.ui.AnimeTvInlineTabs
import com.paregi.animetv.core.ui.AnimeTvShelfPlaceholder
import com.paregi.animetv.core.ui.AnimeTvTitledShelf
import com.paregi.animetv.core.ui.CardBadgeMode
import com.paregi.animetv.core.ui.CardDimensions
import com.paregi.animetv.core.ui.FocusCard
import com.paregi.animetv.core.ui.RegisterShelfScrollState
import com.paregi.animetv.core.ui.calculateCardDimensions
import com.paregi.animetv.core.ui.pbMenuEdgeFadeMask
import com.paregi.animetv.domain.AccountProvider
import com.paregi.animetv.domain.AccountRepository
import com.paregi.animetv.domain.AccountState
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.MyListLayout
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.domain.TrackedAnimeEntry
import com.paregi.animetv.domain.WatchProgress
import com.paregi.animetv.domain.allowedForRating
import com.paregi.animetv.navigationClickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun myListSectionTitle(
    id: String,
    accountState: AccountState = AccountState(),
    forLayoutDialog: Boolean = false
): String = when (id) {
    "maltab" -> {
        val user = accountState.malUsername?.takeIf { it.isNotBlank() }
        if (forLayoutDialog) listOfNotNull("MAL Tabbed", user).joinToString(" ")
        else listOfNotNull("MAL", user).joinToString(" ")
    }
    "mal" -> listOfNotNull("MAL", accountState.malUsername?.takeIf { it.isNotBlank() }).joinToString(" ")
    "malplan" -> listOfNotNull("MAL Plan to Watch", accountState.malUsername?.takeIf { it.isNotBlank() }).joinToString(" ")
    "anilisttab" -> {
        val user = accountState.aniListUsername?.takeIf { it.isNotBlank() }
        if (forLayoutDialog) listOfNotNull("AniList Tabbed", user).joinToString(" ")
        else listOfNotNull("AniList", user).joinToString(" ")
    }
    "anilist" -> listOfNotNull("AniList", accountState.aniListUsername?.takeIf { it.isNotBlank() }).joinToString(" ")
    "anilistplan" -> listOfNotNull("AniList Plan to Watch", accountState.aniListUsername?.takeIf { it.isNotBlank() }).joinToString(" ")
    "fav", "watchlist" -> "Watchlist"
    "history" -> "History"
    else -> id
}

private val MAL_TAB_STATUSES = listOf(
    "watching" to "Watching",
    "plan_to_watch" to "Planning",
    "completed" to "Completed",
    "dropped" to "Dropped",
    "on_hold" to "On Hold"
)

private val ANILIST_TAB_STATUSES = listOf(
    "CURRENT" to "Current",
    "PLANNING" to "Planning",
    "COMPLETED" to "Completed",
    "DROPPED" to "Dropped",
    "PAUSED" to "Paused",
    "REPEATING" to "Repeating"
)

@Composable
internal fun OriginalStyleMyListScreen(
    watchlist: List<Anime>,
    watchHistory: List<WatchProgress>,
    accountRepository: AccountRepository,
    accountState: AccountState,
    profileRating: Int,
    myListLayout: MyListLayout,
    onMyListLayoutChange: (MyListLayout) -> Unit,
    onOpenAnime: (Anime) -> Unit,
    onRemoveFromWatchlist: (Anime) -> Unit,
    onHistorySelected: (WatchProgress) -> Unit,
    onClearWatchHistory: () -> Unit,
    onScrollOffsetChange: (Dp) -> Unit = {},
    selectedSource: Int? = null,
    isActiveSection: Boolean = true,
    firstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    headerDownRequestNonce: Int = 0,
    onNavigateUpToHeader: (() -> Unit)? = null
) {
    UnifiedMyListScreen(
        watchlist = watchlist,
        watchHistory = watchHistory,
        accountRepository = accountRepository,
        accountState = accountState,
        profileRating = profileRating,
        myListLayout = myListLayout,
        onMyListLayoutChange = onMyListLayoutChange,
        onOpenAnime = onOpenAnime,
        onRemoveFromWatchlist = onRemoveFromWatchlist,
        onHistorySelected = onHistorySelected,
        onClearWatchHistory = onClearWatchHistory,
        onScrollOffsetChange = onScrollOffsetChange,
        selectedSource = selectedSource,
        isActiveSection = isActiveSection,
        firstShelfFocusRequester = firstShelfFocusRequester,
        headerDownRequestNonce = headerDownRequestNonce,
        onNavigateUpToHeader = onNavigateUpToHeader
    )
}

@Composable
internal fun AccountListsScreen(
    watchlist: List<Anime>,
    watchHistory: List<WatchProgress>,
    accountRepository: AccountRepository,
    accountState: AccountState,
    profileRating: Int,
    myListLayout: MyListLayout,
    onMyListLayoutChange: (MyListLayout) -> Unit,
    onOpenAnime: (Anime) -> Unit,
    onRemoveFromWatchlist: (Anime) -> Unit,
    onHistorySelected: (WatchProgress) -> Unit,
    onClearWatchHistory: () -> Unit,
    onScrollOffsetChange: (Dp) -> Unit = {},
    selectedSource: Int? = null,
    isActiveSection: Boolean = true,
    firstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    headerDownRequestNonce: Int = 0,
    onNavigateUpToHeader: (() -> Unit)? = null
) {
    UnifiedMyListScreen(
        watchlist = watchlist,
        watchHistory = watchHistory,
        accountRepository = accountRepository,
        accountState = accountState,
        profileRating = profileRating,
        myListLayout = myListLayout,
        onMyListLayoutChange = onMyListLayoutChange,
        onOpenAnime = onOpenAnime,
        onRemoveFromWatchlist = onRemoveFromWatchlist,
        onHistorySelected = onHistorySelected,
        onClearWatchHistory = onClearWatchHistory,
        onScrollOffsetChange = onScrollOffsetChange,
        selectedSource = selectedSource,
        isActiveSection = isActiveSection,
        firstShelfFocusRequester = firstShelfFocusRequester,
        headerDownRequestNonce = headerDownRequestNonce,
        onNavigateUpToHeader = onNavigateUpToHeader
    )
}

private data class PagedAccountShelfState(
    val entries: List<TrackedAnimeEntry> = emptyList(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val loading: Boolean = false
)

@Composable
private fun UnifiedMyListScreen(
    watchlist: List<Anime>,
    watchHistory: List<WatchProgress>,
    accountRepository: AccountRepository,
    accountState: AccountState,
    profileRating: Int,
    myListLayout: MyListLayout,
    onMyListLayoutChange: (MyListLayout) -> Unit,
    onOpenAnime: (Anime) -> Unit,
    onRemoveFromWatchlist: (Anime) -> Unit,
    onHistorySelected: (WatchProgress) -> Unit,
    onClearWatchHistory: () -> Unit,
    onScrollOffsetChange: (Dp) -> Unit = {},
    selectedSource: Int? = null,
    isActiveSection: Boolean = true,
    firstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    headerDownRequestNonce: Int = 0,
    onNavigateUpToHeader: (() -> Unit)? = null
) {
    @Suppress("UNUSED_VARIABLE")
    val unusedLayoutCb = onMyListLayoutChange
    @Suppress("UNUSED_VARIABLE")
    val unusedRemoveCb = onRemoveFromWatchlist

    val tokens = LocalAnimeTvTokens.current
    val density = LocalDensity.current
    val maskEnabled = !LocalPerformanceEffects.current.performanceEffectDisabled(3)

    var malTabStatus by rememberSaveable { mutableStateOf("watching") }
    var aniListTabStatus by rememberSaveable { mutableStateOf("CURRENT") }

    val pagedCache = remember(
        accountState.malUsername,
        accountState.aniListUsername,
        profileRating,
        selectedSource
    ) {
        mutableStateMapOf<String, PagedAccountShelfState>()
    }

    val visibleSections = remember(myListLayout.sections, accountState.malUsername, accountState.aniListUsername) {
        val seen = mutableSetOf<String>()
        myListLayout.sections.mapNotNull { sec ->
            val normId = if (sec.id == "watchlist") "fav" else sec.id
            if (!sec.enabled || !seen.add(normId)) return@mapNotNull null
            val allowed = when (normId) {
                "maltab", "mal", "malplan" -> accountState.malUsername != null
                "anilisttab", "anilist", "anilistplan" -> accountState.aniListUsername != null
                "fav", "history" -> true
                else -> false
            }
            if (allowed) normId else null
        }
    }

    fun shelfKey(provider: AccountProvider, status: String) = "${provider.name}:$status"

    suspend fun loadShelfPage(provider: AccountProvider, status: String, page: Int) {
        val key = shelfKey(provider, status)
        val prev = pagedCache[key] ?: PagedAccountShelfState()
        if (prev.loading) return
        pagedCache[key] = prev.copy(loading = true)
        val loaded = try {
            accountRepository.loadAccountList(provider, status, page)
        } catch (cancelled: CancellationException) {
            val current = pagedCache[key]
            if (page == 1 && prev.entries.isEmpty()) {
                if (current != null && current.entries.isEmpty()) {
                    pagedCache.remove(key)
                }
            } else if (current != null && current.loading) {
                pagedCache[key] = current.copy(loading = false)
            }
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val current = pagedCache[key] ?: PagedAccountShelfState()
        if (loaded != null) {
            val filtered = loaded.entries.filter { it.anime.allowedForRating(profileRating) }.distinctBy { it.anime.id }
            val merged = if (page == 1) filtered else (current.entries + filtered).distinctBy { it.anime.id }
            pagedCache[key] = PagedAccountShelfState(
                entries = merged,
                page = page,
                hasNextPage = loaded.hasNextPage,
                loading = false
            )
        } else {
            pagedCache[key] = current.copy(loading = false, hasNextPage = false)
        }
    }

    // Trigger initial page loads for active MAL/AniList shelves and active tab statuses.
    val activeProviderRequests = remember(visibleSections, malTabStatus, aniListTabStatus) {
        buildList {
            visibleSections.forEach { id ->
                when (id) {
                    "maltab" -> add(AccountProvider.MAL to malTabStatus)
                    "mal" -> add(AccountProvider.MAL to "watching")
                    "malplan" -> add(AccountProvider.MAL to "plan_to_watch")
                    "anilisttab" -> add(AccountProvider.ANILIST to aniListTabStatus)
                    "anilist" -> add(AccountProvider.ANILIST to "CURRENT")
                    "anilistplan" -> add(AccountProvider.ANILIST to "PLANNING")
                }
            }
        }.distinct()
    }

    activeProviderRequests.forEach { (provider, status) ->
        val key = shelfKey(provider, status)
        key(key) {
            LaunchedEffect(
                pagedCache,
                key,
                accountRepository,
                accountState.malUsername,
                accountState.aniListUsername,
                profileRating,
                selectedSource
            ) {
                if (pagedCache[key] == null) {
                    loadShelfPage(provider, status, 1)
                }
            }
        }
    }

    val paginationScope = rememberCoroutineScope()
    fun requestNextPage(provider: AccountProvider, status: String) {
        val key = shelfKey(provider, status)
        val state = pagedCache[key]
        if (state != null && state.hasNextPage && !state.loading) {
            paginationScope.launch {
                val latest = pagedCache[key]
                if (latest != null && latest.hasNextPage && !latest.loading) {
                    loadShelfPage(provider, status, latest.page + 1)
                }
            }
        }
    }

    val listState = rememberLazyListState()
    val shelfStates = remember { mutableStateMapOf<String, LazyListState>() }
    PlatformHighRefreshWhile {
        isActiveSection && (listState.isScrollInProgress || shelfStates.values.any { it.isScrollInProgress })
    }
    val currentRequestNextPage by rememberUpdatedState { provider: AccountProvider, status: String ->
        requestNextPage(provider, status)
    }
    val onSelectMalStatus = remember { { status: String -> malTabStatus = status } }
    val onSelectAniListStatus = remember { { status: String -> aniListTabStatus = status } }
    val onNearEndMalTab = remember(malTabStatus) { { currentRequestNextPage(AccountProvider.MAL, malTabStatus) } }
    val onNearEndMalWatching = remember { { currentRequestNextPage(AccountProvider.MAL, "watching") } }
    val onNearEndMalPlan = remember { { currentRequestNextPage(AccountProvider.MAL, "plan_to_watch") } }
    val onNearEndAniListTab = remember(aniListTabStatus) { { currentRequestNextPage(AccountProvider.ANILIST, aniListTabStatus) } }
    val onNearEndAniListCurrent = remember { { currentRequestNextPage(AccountProvider.ANILIST, "CURRENT") } }
    val onNearEndAniListPlan = remember { { currentRequestNextPage(AccountProvider.ANILIST, "PLANNING") } }
    val visibleWatchlist = remember(watchlist, profileRating, selectedSource) {
        watchlist.filter {
            (selectedSource == null || it.sourceIndex == selectedSource) &&
                it.allowedForRating(profileRating)
        }
    }
    val visibleHistory = remember(watchHistory, profileRating, selectedSource) {
        watchHistory
            .sortedByDescending { it.updatedAtEpochMs }
            .filter {
                (selectedSource == null || (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == selectedSource) &&
                    it.anime?.allowedForRating(profileRating) == true
            }
            .distinctBy { it.animeId to (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) }
    }
    val historyByAnimeKey = remember(visibleHistory) {
        visibleHistory.associateBy { it.animeId to (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) }
    }

    val firstFocusableSectionIndex = visibleSections.indexOfFirst { sectionId ->
        when (sectionId) {
            "maltab", "anilisttab" -> true
            "mal" -> pagedCache[shelfKey(AccountProvider.MAL, "watching")]?.entries.orEmpty().isNotEmpty()
            "malplan" -> pagedCache[shelfKey(AccountProvider.MAL, "plan_to_watch")]?.entries.orEmpty().isNotEmpty()
            "anilist" -> pagedCache[shelfKey(AccountProvider.ANILIST, "CURRENT")]?.entries.orEmpty().isNotEmpty()
            "anilistplan" -> pagedCache[shelfKey(AccountProvider.ANILIST, "PLANNING")]?.entries.orEmpty().isNotEmpty()
            "fav" -> visibleWatchlist.isNotEmpty()
            "history" -> visibleHistory.isNotEmpty()
            else -> false
        }
    }
    val firstFocusableLazyIndex = if (firstFocusableSectionIndex >= 0) {
        (if (tokens.portrait) 1 else 0) + firstFocusableSectionIndex
    } else -1

    val navigateUpFromFirstShelf: (() -> Boolean)? = remember(
        isActiveSection,
        onNavigateUpToHeader,
        listState,
        paginationScope,
        onScrollOffsetChange
    ) {
        if (isActiveSection && onNavigateUpToHeader != null) {
            {
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    paginationScope.launch {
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

    val anyAccountLoading = activeProviderRequests.any { (provider, status) ->
        val entry = pagedCache[shelfKey(provider, status)]
        entry == null || entry.loading
    }
    var hasContentFocus by remember { mutableStateOf(false) }
    var pendingHeaderDownFocus by remember { mutableStateOf(false) }

    LaunchedEffect(headerDownRequestNonce) {
        if (headerDownRequestNonce > 0 && isActiveSection) {
            if (firstFocusableLazyIndex >= 0) {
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
            } else if (anyAccountLoading) {
                pendingHeaderDownFocus = true
            }
        }
    }

    LaunchedEffect(pendingHeaderDownFocus, firstFocusableLazyIndex, anyAccountLoading, isActiveSection) {
        if (!isActiveSection) {
            pendingHeaderDownFocus = false
            return@LaunchedEffect
        }
        if (!pendingHeaderDownFocus) return@LaunchedEffect
        if (firstFocusableLazyIndex >= 0) {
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
        } else if (!anyAccountLoading) {
            pendingHeaderDownFocus = false
        }
    }

    var historyHasFocus by remember { mutableStateOf(false) }
    var prevHistoryNonEmpty by remember { mutableStateOf(visibleHistory.isNotEmpty()) }
    LaunchedEffect(visibleHistory.isEmpty()) {
        val wasNonEmpty = prevHistoryNonEmpty
        prevHistoryNonEmpty = visibleHistory.isNotEmpty()
        if (wasNonEmpty && visibleHistory.isEmpty() && historyHasFocus && isActiveSection) {
            historyHasFocus = false
            if (firstFocusableLazyIndex >= 0) {
                listState.animateScrollToItem(firstFocusableLazyIndex)
                withFrameNanos {}
                if (!runCatching { firstShelfFocusRequester.requestFocus() }.getOrDefault(false)) {
                    listState.scrollToItem(0)
                    onScrollOffsetChange(0.dp)
                    withFrameNanos {}
                    onNavigateUpToHeader?.invoke()
                }
            } else {
                listState.animateScrollToItem(0)
                onScrollOffsetChange(0.dp)
                withFrameNanos {}
                onNavigateUpToHeader?.invoke()
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portrait = tokens.portrait
        val horizontalInset = if (portrait) tokens.vh * 2f else tokens.vw * 5f
        val topPad = if (portrait) tokens.vh * 2f + tokens.sysStatHeight else tokens.vw * 8f
        val bottomPad = if (portrait) tokens.sysNavHeight + tokens.vh * 10f else tokens.vw * 4f
        val cardDims = calculateCardDimensions(maxWidth, maxHeight, portrait, tokens.largeUi)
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

        val openAccountAnime: (Anime) -> Unit = remember(onOpenAnime, selectedSource) {
            { anime ->
                onOpenAnime(selectedSource?.let { anime.copy(sourceIndex = it) } ?: anime)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { hasContentFocus = it.hasFocus },
            contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(tokens.u * 1f)
        ) {
            if (portrait) {
                item(key = "mylist_title", contentType = "mylist_title") {
                    Text(
                        text = "MyList",
                        color = Color.White,
                        fontSize = fsSp(tokens.fs40),
                        lineHeight = fsSp(tokens.fs40) * 1.3f,
                        modifier = Modifier
                            .padding(start = tokens.vw * 5f, end = tokens.vw * 5f, bottom = tokens.vh * 2f)
                    )
                }
            }

            if (visibleSections.isEmpty()) {
                item(key = "mylist_empty", contentType = "mylist_empty") {
                    AnimeTvShelfPlaceholder(
                        loading = false,
                        emptyText = "No lists enabled",
                        cardHeight = cardDims.cardHeight
                    )
                }
            } else {
                visibleSections.forEachIndexed { shelfIdx, sectionId ->
                    val isFirstFocusableShelf = isActiveSection && shelfIdx == firstFocusableSectionIndex
                    val rowRequester = if (isFirstFocusableShelf) firstShelfFocusRequester else null
                    val rowUpHandler = if (isFirstFocusableShelf) navigateUpFromFirstShelf else null
                    when (sectionId) {
                        "maltab" -> {
                            item(key = "mylist_maltab", contentType = "mylist_tabbed_shelf") {
                                val state = pagedCache[shelfKey(AccountProvider.MAL, malTabStatus)] ?: PagedAccountShelfState()
                                AccountTabbedShelf(
                                    shelfKey = "maltab",
                                    title = myListSectionTitle("maltab", accountState, forLayoutDialog = false),
                                    tabs = MAL_TAB_STATUSES,
                                    selectedStatus = malTabStatus,
                                    onSelectStatus = onSelectMalStatus,
                                    state = state,
                                    isAniList = false,
                                    horizontalInset = horizontalInset,
                                    cardDims = cardDims,
                                    largeUi = tokens.largeUi,
                                    maskEnabled = maskEnabled,
                                    firstFocusRequester = rowRequester,
                                    onNavigateUpFromTopShelf = rowUpHandler,
                                    onOpenAnime = openAccountAnime,
                                    onNearEnd = onNearEndMalTab,
                                    shelfStates = shelfStates
                                )
                            }
                        }
                        "mal" -> {
                            item(key = "mylist_mal", contentType = "mylist_account_shelf") {
                                val state = pagedCache[shelfKey(AccountProvider.MAL, "watching")] ?: PagedAccountShelfState()
                                AccountShelf(
                                    shelfKey = "mal",
                                    title = myListSectionTitle("mal", accountState),
                                    state = state,
                                    isAniList = false,
                                    horizontalInset = horizontalInset,
                                    cardDims = cardDims,
                                    largeUi = tokens.largeUi,
                                    maskEnabled = maskEnabled,
                                    firstFocusRequester = rowRequester,
                                    onNavigateUpFromTopShelf = rowUpHandler,
                                    onOpenAnime = openAccountAnime,
                                    onNearEnd = onNearEndMalWatching,
                                    shelfStates = shelfStates
                                )
                            }
                        }
                        "malplan" -> {
                            item(key = "mylist_malplan", contentType = "mylist_account_shelf") {
                                val state = pagedCache[shelfKey(AccountProvider.MAL, "plan_to_watch")] ?: PagedAccountShelfState()
                                AccountShelf(
                                    shelfKey = "malplan",
                                    title = myListSectionTitle("malplan", accountState),
                                    state = state,
                                    isAniList = false,
                                    horizontalInset = horizontalInset,
                                    cardDims = cardDims,
                                    largeUi = tokens.largeUi,
                                    maskEnabled = maskEnabled,
                                    firstFocusRequester = rowRequester,
                                    onNavigateUpFromTopShelf = rowUpHandler,
                                    onOpenAnime = openAccountAnime,
                                    onNearEnd = onNearEndMalPlan,
                                    shelfStates = shelfStates
                                )
                            }
                        }
                        "anilisttab" -> {
                            item(key = "mylist_anilisttab", contentType = "mylist_tabbed_shelf") {
                                val state = pagedCache[shelfKey(AccountProvider.ANILIST, aniListTabStatus)] ?: PagedAccountShelfState()
                                AccountTabbedShelf(
                                    shelfKey = "anilisttab",
                                    title = myListSectionTitle("anilisttab", accountState, forLayoutDialog = false),
                                    tabs = ANILIST_TAB_STATUSES,
                                    selectedStatus = aniListTabStatus,
                                    onSelectStatus = onSelectAniListStatus,
                                    state = state,
                                    isAniList = true,
                                    horizontalInset = horizontalInset,
                                    cardDims = cardDims,
                                    largeUi = tokens.largeUi,
                                    maskEnabled = maskEnabled,
                                    firstFocusRequester = rowRequester,
                                    onNavigateUpFromTopShelf = rowUpHandler,
                                    onOpenAnime = openAccountAnime,
                                    onNearEnd = onNearEndAniListTab,
                                    shelfStates = shelfStates
                                )
                            }
                        }
                        "anilist" -> {
                            item(key = "mylist_anilist", contentType = "mylist_account_shelf") {
                                val state = pagedCache[shelfKey(AccountProvider.ANILIST, "CURRENT")] ?: PagedAccountShelfState()
                                AccountShelf(
                                    shelfKey = "anilist",
                                    title = myListSectionTitle("anilist", accountState),
                                    state = state,
                                    isAniList = true,
                                    horizontalInset = horizontalInset,
                                    cardDims = cardDims,
                                    largeUi = tokens.largeUi,
                                    maskEnabled = maskEnabled,
                                    firstFocusRequester = rowRequester,
                                    onNavigateUpFromTopShelf = rowUpHandler,
                                    onOpenAnime = openAccountAnime,
                                    onNearEnd = onNearEndAniListCurrent,
                                    shelfStates = shelfStates
                                )
                            }
                        }
                        "anilistplan" -> {
                            item(key = "mylist_anilistplan", contentType = "mylist_account_shelf") {
                                val state = pagedCache[shelfKey(AccountProvider.ANILIST, "PLANNING")] ?: PagedAccountShelfState()
                                AccountShelf(
                                    shelfKey = "anilistplan",
                                    title = myListSectionTitle("anilistplan", accountState),
                                    state = state,
                                    isAniList = true,
                                    horizontalInset = horizontalInset,
                                    cardDims = cardDims,
                                    largeUi = tokens.largeUi,
                                    maskEnabled = maskEnabled,
                                    firstFocusRequester = rowRequester,
                                    onNavigateUpFromTopShelf = rowUpHandler,
                                    onOpenAnime = openAccountAnime,
                                    onNearEnd = onNearEndAniListPlan,
                                    shelfStates = shelfStates
                                )
                            }
                        }
                        "fav" -> {
                            item(key = "mylist_fav", contentType = "mylist_local_shelf") {
                                LocalListShelf(
                                    title = myListSectionTitle("fav"),
                                    emptyText = "Watchlist is empty",
                                    animes = visibleWatchlist,
                                    historyByAnimeKey = historyByAnimeKey,
                                    horizontalInset = horizontalInset,
                                    cardDims = cardDims,
                                    largeUi = tokens.largeUi,
                                    maskEnabled = maskEnabled,
                                    firstFocusRequester = rowRequester,
                                    onNavigateUpFromTopShelf = rowUpHandler,
                                    onOpenAnime = onOpenAnime,
                                    shelfStates = shelfStates
                                )
                            }
                        }
                        "history" -> {
                            item(key = "mylist_history", contentType = "mylist_history_shelf") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { historyHasFocus = it.hasFocus }
                                ) {
                                    HistoryListShelf(
                                        title = myListSectionTitle("history"),
                                        history = visibleHistory,
                                        horizontalInset = horizontalInset,
                                        cardDims = cardDims,
                                        largeUi = tokens.largeUi,
                                        maskEnabled = maskEnabled,
                                        firstFocusRequester = rowRequester,
                                        onNavigateUpFromTopShelf = rowUpHandler,
                                        onHistorySelected = onHistorySelected,
                                        onRequestClear = onClearWatchHistory,
                                        shelfStates = shelfStates
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountNearEndEffect(
    rowState: LazyListState,
    statusKey: String,
    entryCount: Int,
    hasNextPage: Boolean,
    loading: Boolean,
    settled: Boolean = true,
    onNearEnd: () -> Unit
) {
    val currentOnNearEnd by rememberUpdatedState(onNearEnd)
    var lastRequestedCount by remember(statusKey) { mutableIntStateOf(-1) }
    LaunchedEffect(hasNextPage, statusKey) {
        if (!hasNextPage) lastRequestedCount = -1
    }
    val nearEnd by remember(rowState, statusKey, entryCount, hasNextPage, loading, settled) {
        derivedStateOf {
            if (!settled || !hasNextPage || loading || entryCount == 0) false
            else {
                val visible = rowState.layoutInfo.visibleItemsInfo
                if (visible.isEmpty()) false
                else visible.last().index >= (entryCount - 1 - 3).coerceAtLeast(0)
            }
        }
    }
    LaunchedEffect(nearEnd, statusKey, entryCount) {
        if (!nearEnd) return@LaunchedEffect
        if (lastRequestedCount == entryCount) {
            delay(3_000L)
        }
        lastRequestedCount = entryCount
        currentOnNearEnd()
    }
}

@Composable
private fun AccountShelf(
    shelfKey: String,
    title: String,
    state: PagedAccountShelfState,
    isAniList: Boolean,
    horizontalInset: Dp,
    cardDims: CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    firstFocusRequester: FocusRequester? = null,
    onNavigateUpFromTopShelf: (() -> Boolean)? = null,
    onOpenAnime: (Anime) -> Unit,
    onNearEnd: () -> Unit,
    shelfStates: MutableMap<String, LazyListState>? = null
) {
    val rowState = rememberLazyListState()
    RegisterShelfScrollState(shelfStates, shelfKey, rowState)
    val firstVisibleIdx by remember(rowState) {
        derivedStateOf { rowState.firstVisibleItemIndex }
    }
    AccountNearEndEffect(
        rowState = rowState,
        statusKey = shelfKey,
        entryCount = state.entries.size,
        hasNextPage = state.hasNextPage,
        loading = state.loading,
        onNearEnd = onNearEnd
    )

    AnimeTvTitledShelf(
        title = title,
        horizontalInset = horizontalInset,
        empty = state.entries.isEmpty(),
        loading = state.loading,
        emptyText = "No data...",
        cardHeight = cardDims.cardHeight,
        cardGap = cardDims.cardGap,
        rowState = rowState,
        maskEnabled = maskEnabled,
        onRowUpKey = onNavigateUpFromTopShelf
    ) {
        accountEntryCards(
            entries = state.entries,
            cardDims = cardDims,
            largeUi = largeUi,
            isAniList = isAniList,
            firstFocusRequester = firstFocusRequester,
            firstVisibleIdx = firstVisibleIdx,
            onOpenAnime = onOpenAnime
        )
    }
}

@Composable
private fun AccountTabbedShelf(
    shelfKey: String,
    title: String,
    tabs: List<Pair<String, String>>,
    selectedStatus: String,
    onSelectStatus: (String) -> Unit,
    state: PagedAccountShelfState,
    isAniList: Boolean,
    horizontalInset: Dp,
    cardDims: CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    firstFocusRequester: FocusRequester? = null,
    onNavigateUpFromTopShelf: (() -> Boolean)? = null,
    onOpenAnime: (Anime) -> Unit,
    onNearEnd: () -> Unit,
    shelfStates: MutableMap<String, LazyListState>? = null
) {
    var contentActive by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (contentActive) 2f else 1f)
    ) {
        AnimeTvInlineTabs(
            title = title,
            tabs = tabs,
            selectedTabId = selectedStatus,
            contentActive = contentActive,
            horizontalInset = horizontalInset,
            onTabSelected = onSelectStatus,
            tabFocusRequester = firstFocusRequester,
            onUpKey = onNavigateUpFromTopShelf
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { contentActive = it.hasFocus }
        ) {
            AccountEntriesRow(
                shelfKey = shelfKey,
                selectedStatus = selectedStatus,
                entries = state.entries,
                loading = state.loading,
                hasNextPage = state.hasNextPage,
                isAniList = isAniList,
                horizontalInset = horizontalInset,
                cardDims = cardDims,
                largeUi = largeUi,
                maskEnabled = maskEnabled,
                onOpenAnime = onOpenAnime,
                onNearEnd = onNearEnd,
                shelfStates = shelfStates
            )
        }
    }
}

@Composable
private fun AccountEntriesRow(
    shelfKey: String,
    selectedStatus: String,
    entries: List<TrackedAnimeEntry>,
    loading: Boolean,
    hasNextPage: Boolean,
    isAniList: Boolean,
    horizontalInset: Dp,
    cardDims: CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    onOpenAnime: (Anime) -> Unit,
    onNearEnd: () -> Unit,
    shelfStates: MutableMap<String, LazyListState>? = null
) {
    val rowState = rememberLazyListState()
    RegisterShelfScrollState(shelfStates, shelfKey, rowState)
    var lastScrolledStatus by rememberSaveable(shelfKey) { mutableStateOf(selectedStatus) }
    var settledStatus by remember(shelfKey) { mutableStateOf(selectedStatus) }
    LaunchedEffect(selectedStatus) {
        if (lastScrolledStatus != selectedStatus) {
            settledStatus = ""
            rowState.scrollToItem(0)
            withFrameNanos {}
            lastScrolledStatus = selectedStatus
        }
        settledStatus = selectedStatus
    }
    if (entries.isEmpty()) {
        AnimeTvShelfPlaceholder(
            loading = loading,
            emptyText = "No data...",
            cardHeight = cardDims.cardHeight
        )
        return
    }
    AccountNearEndEffect(
        rowState = rowState,
        statusKey = "${shelfKey}_$selectedStatus",
        entryCount = entries.size,
        hasNextPage = hasNextPage,
        loading = loading,
        settled = settledStatus == selectedStatus,
        onNearEnd = onNearEnd
    )

    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .pbMenuEdgeFadeMask(rowState, enabled = maskEnabled),
        contentPadding = PaddingValues(horizontal = horizontalInset),
        horizontalArrangement = Arrangement.spacedBy(cardDims.cardGap)
    ) {
        accountEntryCards(
            entries = entries,
            cardDims = cardDims,
            largeUi = largeUi,
            isAniList = isAniList,
            onOpenAnime = onOpenAnime
        )
    }
}

private fun LazyListScope.accountEntryCards(
    entries: List<TrackedAnimeEntry>,
    cardDims: CardDimensions,
    largeUi: Boolean,
    isAniList: Boolean,
    firstFocusRequester: FocusRequester? = null,
    firstVisibleIdx: Int = 0,
    onOpenAnime: (Anime) -> Unit
) {
    val badgeMode = if (isAniList) CardBadgeMode.AniListMyList else CardBadgeMode.MalMyList
    itemsIndexed(
        entries,
        key = { idx, it -> "${it.status}_${it.anime.id}_$idx" },
        contentType = { _, _ -> "anime_card" }
    ) { idx, entry ->
        val epLabel = if (entry.progress > 0) "${entry.progress}" else "-"
        FocusCard(
            anime = entry.anime,
            cardWidth = cardDims.cardWidth,
            cardHeight = cardDims.cardHeight,
            posterWidth = cardDims.posterWidth,
            posterHeight = cardDims.posterHeight,
            cardTitleSize = cardDims.titleSize,
            cardTitleLineHeight = cardDims.titleLineHeight,
            onClick = { onOpenAnime(entry.anime) },
            progressEpisode = epLabel,
            largeUi = largeUi,
            isAniListCard = isAniList,
            badgeMode = badgeMode,
            firstItemFocusRequester = if (idx == firstVisibleIdx) firstFocusRequester else null
        )
    }
}

@Composable
private fun LocalListShelf(
    title: String,
    emptyText: String,
    animes: List<Anime>,
    historyByAnimeKey: Map<Pair<String, Int>, WatchProgress>,
    horizontalInset: Dp,
    cardDims: CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    firstFocusRequester: FocusRequester? = null,
    onNavigateUpFromTopShelf: (() -> Boolean)? = null,
    onOpenAnime: (Anime) -> Unit,
    shelfStates: MutableMap<String, LazyListState>? = null
) {
    val rowState = rememberLazyListState()
    RegisterShelfScrollState(shelfStates, "fav", rowState)
    val firstVisibleIdx by remember(rowState) {
        derivedStateOf { rowState.firstVisibleItemIndex }
    }
    AnimeTvTitledShelf(
        title = title,
        horizontalInset = horizontalInset,
        empty = animes.isEmpty(),
        loading = false,
        emptyText = emptyText,
        cardHeight = cardDims.cardHeight,
        cardGap = cardDims.cardGap,
        rowState = rowState,
        maskEnabled = maskEnabled,
        onRowUpKey = onNavigateUpFromTopShelf
    ) {
        itemsIndexed(
            animes,
            key = { idx, it -> "fav_${it.sourceIndex}_${it.id}_$idx" },
            contentType = { _, _ -> "anime_card" }
        ) { idx, anime ->
            val progress = historyByAnimeKey[anime.id to anime.sourceIndex]
            val progressFormat = progress?.anime?.format?.takeIf { it.isNotBlank() }
            val cardAnime = if (anime.format.isNullOrBlank() && progressFormat != null) {
                anime.copy(format = progressFormat)
            } else anime
            val pct = progress?.takeIf { it.durationMs > 0 }?.let {
                (it.positionMs.toFloat() / it.durationMs.toFloat()).coerceIn(0f, 1f)
            }
            val epLabel = progress?.episodeNumber?.takeIf { it.isNotBlank() }
                ?: progress?.episodeId?.let(::extractEpisodeNumber)
            FocusCard(
                anime = cardAnime,
                cardWidth = cardDims.cardWidth,
                cardHeight = cardDims.cardHeight,
                posterWidth = cardDims.posterWidth,
                posterHeight = cardDims.posterHeight,
                cardTitleSize = cardDims.titleSize,
                cardTitleLineHeight = cardDims.titleLineHeight,
                onClick = { onOpenAnime(cardAnime) },
                progressPercent = pct,
                progressEpisode = epLabel,
                largeUi = largeUi,
                badgeMode = CardBadgeMode.LocalMyList,
                firstItemFocusRequester = if (idx == firstVisibleIdx) firstFocusRequester else null
            )
        }
    }
}

@Composable
private fun HistoryListShelf(
    title: String,
    history: List<WatchProgress>,
    horizontalInset: Dp,
    cardDims: CardDimensions,
    largeUi: Boolean,
    maskEnabled: Boolean,
    firstFocusRequester: FocusRequester? = null,
    onNavigateUpFromTopShelf: (() -> Boolean)? = null,
    onHistorySelected: (WatchProgress) -> Unit,
    onRequestClear: () -> Unit,
    shelfStates: MutableMap<String, LazyListState>? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val rowState = rememberLazyListState()
    RegisterShelfScrollState(shelfStates, "history", rowState)
    val firstVisibleIdx by remember(rowState) {
        derivedStateOf { rowState.firstVisibleItemIndex }
    }
    var clearFocused by remember { mutableStateOf(false) }
    val clearHistoryRequester = remember { FocusRequester() }
    val localCardRequester = remember { FocusRequester() }
    val rowCardRequester = firstFocusRequester ?: localCardRequester

    AnimeTvTitledShelf(
        title = title,
        horizontalInset = horizontalInset,
        empty = history.isEmpty(),
        loading = false,
        emptyText = "Watch history is empty",
        cardHeight = cardDims.cardHeight,
        cardGap = cardDims.cardGap,
        rowState = rowState,
        maskEnabled = maskEnabled,
        onRowUpKey = if (history.isNotEmpty()) {
            { runCatching { clearHistoryRequester.requestFocus() }.getOrDefault(false) }
        } else onNavigateUpFromTopShelf,
        trailingHeaderContent = if (history.isNotEmpty()) {
            {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(tokens.u * 0.4f))
                        .background(if (clearFocused) Color(0xFF880000) else Color(0x22FF5555))
                        .onFocusChanged { clearFocused = it.hasFocus }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionUp -> onNavigateUpFromTopShelf?.invoke() ?: false
                                Key.DirectionDown -> runCatching { rowCardRequester.requestFocus() }.getOrDefault(false)
                                else -> false
                            }
                        }
                        .focusRequester(clearHistoryRequester)
                        .navigationClickable(onClick = onRequestClear)
                        .padding(horizontal = tokens.u * 0.8f, vertical = tokens.u * 0.35f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.3f)
                ) {
                    Text(
                        text = IconGlyphs.DeleteForever,
                        fontFamily = LocalIconFont.current,
                        color = if (clearFocused) Color.White else Color(0xFFFF7A7A),
                        fontSize = fsSp(tokens.fs10),
                        lineHeight = fsSp(tokens.fs10) * 1.2f
                    )
                    Text(
                        text = "Clear History",
                        color = if (clearFocused) Color.White else Color(0xFFFF7A7A),
                        fontSize = fsSp(tokens.fs10),
                        lineHeight = fsSp(tokens.fs10) * 1.2f,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        } else null
    ) {
        itemsIndexed(
            history,
            key = { idx, it -> "history_${it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX}_${it.animeId}_${it.episodeId}_$idx" },
            contentType = { _, _ -> "anime_card" }
        ) { idx, progress ->
            val anime = progress.anime ?: return@itemsIndexed
            val pct = progress.durationMs.takeIf { it > 0 }?.let {
                (progress.positionMs.toFloat() / it.toFloat()).coerceIn(0f, 1f)
            }
            val epLabel = progress.episodeNumber?.takeIf { it.isNotBlank() }
                ?: extractEpisodeNumber(progress.episodeId)
            FocusCard(
                anime = anime,
                cardWidth = cardDims.cardWidth,
                cardHeight = cardDims.cardHeight,
                posterWidth = cardDims.posterWidth,
                posterHeight = cardDims.posterHeight,
                cardTitleSize = cardDims.titleSize,
                cardTitleLineHeight = cardDims.titleLineHeight,
                onClick = { onHistorySelected(progress) },
                progressPercent = pct,
                progressEpisode = epLabel,
                largeUi = largeUi,
                badgeMode = CardBadgeMode.LocalMyList,
                firstItemFocusRequester = if (idx == firstVisibleIdx) rowCardRequester else null
            )
        }
    }
}

private val EPISODE_NUMBER_REGEX = Regex("""^\d+(?:\.\d+)?$""")
private val UUID_REGEX = Regex("""^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$""")

private fun extractEpisodeNumber(episodeId: String): String? {
    val pipeTail = episodeId.substringAfterLast('|', "")
    if (EPISODE_NUMBER_REGEX.matches(pipeTail)) return pipeTail
    if (!UUID_REGEX.matches(episodeId)) {
        val dashTail = episodeId.substringAfterLast('-', "")
        if (dashTail.length <= 5 && EPISODE_NUMBER_REGEX.matches(dashTail)) return dashTail
    }
    return null
}
