package com.paregi.animetv.features.search

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.PlatformHighRefreshWhile
import com.paregi.animetv.PlatformVoiceSearchButton
import com.paregi.animetv.isRepeatKeyDown
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.theme.blendColors
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.ui.AnimeTvShelfLoadMoreCard
import com.paregi.animetv.core.ui.ConfirmDialog
import com.paregi.animetv.core.ui.FilterChip
import com.paregi.animetv.core.ui.FocusCard
import com.paregi.animetv.core.ui.calculateCardDimensions
import com.paregi.animetv.core.ui.pbMenuEdgeFadeMask
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.AnimeRepository
import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.domain.SearchHistoryRepository
import com.paregi.animetv.domain.allowedForRating
import com.paregi.animetv.navigationClickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

@Composable
internal fun SearchScreen(
    repository: AnimeRepository,
    tvLayout: Boolean,
    selectedSource: Int,
    searchHistoryRepository: SearchHistoryRepository,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onVoiceSearchResult: (String) -> Unit,
    profileRating: Int,
    profileActivation: Int,
    onAnimeSelected: (Anime) -> Unit,
    largeUi: Boolean = false,
    pendingFilterRequest: Pair<Int, String>? = null,
    onPendingFilterConsumed: () -> Unit = {},
    isActiveOverlay: Boolean = true
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val performanceEffects = LocalPerformanceEffects.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val playClickSound = LocalNavigationSound.current

    val portrait = tokens.portrait
    val isTouch = tokens.isTouch
    val effectiveLargeUi = (largeUi || tokens.largeUi) && !portrait
    val maskDisabled = performanceEffects.performanceEffectDisabled(3)
    val textShadowDisabled = performanceEffects.performanceEffectDisabled(4)

    var history by remember { mutableStateOf(emptyList<String>()) }
    var clearHistoryConfirmation by remember { mutableStateOf(false) }
    var pendingDeleteHistoryTerm by remember { mutableStateOf<String?>(null) }
    var selectedFilterKeys by remember { mutableStateOf(emptySet<String>()) }
    var page by remember { mutableIntStateOf(1) }
    var hasNextPage by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<Anime>()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var aniListSearch by remember { mutableStateOf(false) }
    var remoteTypingActive by remember { mutableStateOf(false) }
    var searchSubmitNonce by remember { mutableIntStateOf(0) }
    var lastSubmittedNonce by remember { mutableIntStateOf(0) }
    var searchSettledNonce by remember { mutableIntStateOf(0) }
    var searchPending by remember { mutableStateOf(false) }
    var pendingFocusResults by remember { mutableStateOf(false) }
    var hasAnySearchFocus by remember { mutableStateOf(false) }
    var searchMuted by rememberSaveable { mutableStateOf(SearchRemotePadPrefs.muted) }

    var kwFocused by remember { mutableStateOf(false) }
    var genresFocused by remember { mutableStateOf(false) }
    var resultsFocused by remember { mutableStateOf(false) }
    var remoteKeyboardFocused by remember { mutableStateOf(false) }
    var remoteKeypadFocused by remember { mutableStateOf(false) }

    val searchFocusRequester = remember { FocusRequester() }
    val remoteKeyboardRequester = remember { FocusRequester() }
    val genreRowRequester = remember { FocusRequester() }
    val resultsRowRequester = remember { FocusRequester() }
    val historyScope = rememberCoroutineScope()
    val genresListState = rememberLazyListState()
    val resultsListState = rememberLazyListState()

    LaunchedEffect(searchHistoryRepository, profileActivation) {
        history = try {
            searchHistoryRepository.load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            emptyList()
        }
        aniListSearch = try {
            searchHistoryRepository.loadAniListSearchEnabled()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    LaunchedEffect(query, selectedSource) {
        page = 1
    }

    val allowedResults = remember(results, profileRating) {
        results.filter { it.allowedForRating(profileRating) }
    }

    LaunchedEffect(isActiveOverlay, isTouch, tvLayout) {
        if (isActiveOverlay && !isTouch && pendingFilterRequest == null) {
            if (!hasAnySearchFocus) {
                yield()
                withFrameNanos {}
                if (!hasAnySearchFocus) {
                    if (allowedResults.isNotEmpty() && (query.isNotBlank() || selectedFilterKeys.isNotEmpty())) {
                        if (!runCatching { resultsRowRequester.requestFocus() }.getOrDefault(false)) {
                            runCatching { remoteKeyboardRequester.requestFocus() }
                        }
                    } else {
                        runCatching { remoteKeyboardRequester.requestFocus() }
                    }
                }
            }
            if ((query.isNotBlank() || selectedFilterKeys.isNotEmpty()) &&
                results.isEmpty() && !loading && !searchPending && searchSettledNonce == 0 && errorMessage == null
            ) {
                searchSubmitNonce += 1
                pendingFocusResults = true
            }
        }
    }

    val filterOptions = remember(selectedSource, aniListSearch) {
        searchFilterOptions(selectedSource, aniListSearch)
    }

    LaunchedEffect(pendingFilterRequest, filterOptions) {
        val (_, rawFilter) = pendingFilterRequest ?: return@LaunchedEffect
        val matchedKey = resolveSearchFilterKey(rawFilter, filterOptions)
        if (matchedKey != null) {
            selectedFilterKeys = setOf(matchedKey)
            if (query.isNotBlank()) onQueryChange("")
        } else if (rawFilter.isNotBlank()) {
            selectedFilterKeys = emptySet()
            onQueryChange(rawFilter.trim())
        }
        page = 1
        searchSubmitNonce += 1
        pendingFocusResults = !isTouch
        onPendingFilterConsumed()
        if (!isTouch && !hasAnySearchFocus) {
            runCatching { remoteKeyboardRequester.requestFocus() }
        }
    }

    val currentHistory by rememberUpdatedState(history)
    fun recordSearch(value: String) {
        val term = value.trim()
        if (term.isBlank()) return
        historyScope.launch {
            history = try {
                searchHistoryRepository.record(term)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                currentHistory
            }
        }
    }

    val currentQuery by rememberUpdatedState(query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    val currentIsTouch by rememberUpdatedState(isTouch)
    val currentSelectedFilterKeys by rememberUpdatedState(selectedFilterKeys)
    val onRemoteKeyAction: (String) -> Unit = remember {
        { key ->
            pendingFocusResults = false
            remoteTypingActive = true
            val q = currentQuery
            val next = when (key) {
                "backspace" -> q.dropLast(1)
                "clear" -> ""
                "space" -> "$q "
                else -> q + key.lowercase()
            }
            currentOnQueryChange(next)
            page = 1
        }
    }
    val onRemoteSearch: () -> Unit = remember {
        {
            remoteTypingActive = false
            val q = currentQuery
            val cleaned = q.trim()
            if (cleaned != q) currentOnQueryChange(cleaned)
            if (cleaned.isNotBlank()) recordSearch(cleaned)
            page = 1
            searchSubmitNonce += 1
            pendingFocusResults = !currentIsTouch && (cleaned.isNotBlank() || currentSelectedFilterKeys.isNotEmpty())
        }
    }
    val onToggleRemoteMute: () -> Unit = remember {
        {
            val next = !searchMuted
            searchMuted = next
            SearchRemotePadPrefs.muted = next
        }
    }

    fun triggerSearch(focusResults: Boolean = false, recordQuery: Boolean = false) {
        remoteTypingActive = false
        val cleaned = query.trim()
        if (cleaned != query) onQueryChange(cleaned)
        if (recordQuery && cleaned.isNotBlank()) recordSearch(cleaned)
        page = 1
        searchSubmitNonce += 1
        pendingFocusResults = focusResults && !isTouch && (cleaned.isNotBlank() || selectedFilterKeys.isNotEmpty())
    }

    LaunchedEffect(
        selectedSource,
        query,
        selectedFilterKeys,
        page,
        profileRating,
        aniListSearch,
        searchSubmitNonce,
        remoteTypingActive
    ) {
        errorMessage = null
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank() && selectedFilterKeys.isEmpty()) {
            lastSubmittedNonce = searchSubmitNonce
            results = emptyList()
            hasNextPage = false
            loading = false
            searchPending = false
            searchSettledNonce += 1
            return@LaunchedEffect
        }
        if (remoteTypingActive && page == 1) {
            loading = false
            searchPending = false
            hasNextPage = false
            return@LaunchedEffect
        }
        val isExplicitSubmit = searchSubmitNonce != lastSubmittedNonce
        lastSubmittedNonce = searchSubmitNonce
        if (page == 1) {
            hasNextPage = false
        }
        if (page == 1 && !isExplicitSubmit) {
            searchPending = true
            try {
                delay(350)
            } finally {
                searchPending = false
            }
        } else {
            searchPending = false
        }
        if (page == 1) {
            results = emptyList()
            if (resultsListState.firstVisibleItemIndex > 0 || resultsListState.firstVisibleItemScrollOffset > 0) {
                resultsListState.scrollToItem(0)
            }
        }
        loading = true
        try {
            val response = try {
                repository.search(
                    SearchFilters(
                        query = trimmedQuery,
                        types = selectedFilterKeys.filter { it.startsWith("_") }
                            .map { it.removePrefix("_").uppercase() }.toSet(),
                        genres = selectedFilterKeys.filterNot { it.startsWith("_") }.toSet(),
                        aniList = aniListSearch
                    ),
                    page = page
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                errorMessage = error.message ?: "Search failed"
                null
            }
            if (response != null) {
                results = if (page == 1) response.results.distinctBy { it.id } else (results + response.results).distinctBy { it.id }
                hasNextPage = response.hasNextPage
                if (page == 1 && trimmedQuery.isNotBlank() && response.results.isNotEmpty()) {
                    recordSearch(trimmedQuery)
                }
            } else if (page == 1) {
                results = emptyList()
                hasNextPage = false
            }
            if (page == 1) {
                searchSettledNonce += 1
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(pendingFocusResults, searchSettledNonce, isTouch, loading, searchPending, remoteTypingActive) {
        if (!pendingFocusResults) return@LaunchedEffect
        if (isTouch) {
            pendingFocusResults = false
            return@LaunchedEffect
        }
        if (loading || searchPending || remoteTypingActive || searchSubmitNonce != lastSubmittedNonce) return@LaunchedEffect
        pendingFocusResults = false
        if (allowedResults.isNotEmpty()) {
            resultsListState.scrollToItem(0)
            withFrameNanos {}
            val moved = runCatching { resultsRowRequester.requestFocus() }.getOrDefault(false)
            if (!moved && !hasAnySearchFocus) {
                runCatching { remoteKeyboardRequester.requestFocus() }
            }
        } else if (!hasAnySearchFocus) {
            runCatching { remoteKeyboardRequester.requestFocus() }
        }
    }

    LaunchedEffect(resultsListState, allowedResults.size, hasNextPage, loading, searchPending, remoteTypingActive, errorMessage) {
        snapshotFlow {
            val info = resultsListState.layoutInfo
            val isEmpty = info.visibleItemsInfo.isEmpty()
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(isEmpty, lastVisible, info.totalItemsCount)
        }
            .distinctUntilChanged()
            .collect { (isEmpty, lastVisible, total) ->
                if (!isEmpty && hasNextPage && !loading && !searchPending && !remoteTypingActive && errorMessage == null && total > 0 && page < 60 && lastVisible >= total - 4) {
                    page += 1
                }
            }
    }

    LaunchedEffect(allowedResults.size, hasNextPage, loading, searchPending, errorMessage, page, remoteTypingActive) {
        if (allowedResults.isEmpty() && hasNextPage && !loading && !searchPending && errorMessage == null && !remoteTypingActive && page < 5) {
            page += 1
        }
    }

    val matchingHistory = remember(history, query) {
        val fkw = query.trim()
        if (fkw.isEmpty()) {
            history.take(4)
        } else {
            history
                .mapNotNull { item ->
                    val idx = item.indexOf(fkw, ignoreCase = true)
                    if (idx >= 0) item to idx else null
                }
                .sortedBy { it.second }
                .take(5)
                .map { it.first }
        }
    }

    val rootBackgroundModifier = remember(portrait, colors.primary1, colors.primaryBg) {
        if (portrait) {
            Modifier.background(blendColors(colors.primary1, Color.Black, 0.25f))
        } else {
            Modifier.background(Brush.verticalGradient(listOf(Color.Black, colors.primaryBg)))
        }
    }

    val portraitHeaderColor = remember(colors.primary1) {
        Color(
            red = colors.primary1.red * 0.4f,
            green = colors.primary1.green * 0.4f,
            blue = colors.primary1.blue * 0.4f,
            alpha = 0.88f
        )
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(rootBackgroundModifier)
            .onFocusChanged { hasAnySearchFocus = it.hasFocus }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (!kwFocused && !clearHistoryConfirmation && pendingDeleteHistoryTerm == null &&
                    (event.key == Key.Back || event.key == Key.Escape)
                ) {
                    if (!event.isRepeatKeyDown()) {
                        playClickSound()
                        onBack()
                    }
                    return@onPreviewKeyEvent true
                }
                val remotePadFocused = remoteKeyboardFocused || remoteKeypadFocused
                if (isTouch || kwFocused ||
                    (!remotePadFocused && hasAnySearchFocus) ||
                    event.isCtrlPressed || event.isAltPressed || event.isMetaPressed
                ) {
                    return@onPreviewKeyEvent false
                }
                val ch = hardwareKeyChar(event.key)
                when {
                    ch != null -> {
                        playClickSound()
                        pendingFocusResults = false
                        remoteTypingActive = true
                        onQueryChange(query + ch)
                        page = 1
                        true
                    }
                    event.key == Key.Spacebar -> {
                        playClickSound()
                        pendingFocusResults = false
                        remoteTypingActive = true
                        onQueryChange(query + " ")
                        page = 1
                        true
                    }
                    event.key == Key.Backspace -> {
                        if (query.isNotEmpty()) {
                            playClickSound()
                            pendingFocusResults = false
                            remoteTypingActive = true
                            onQueryChange(query.dropLast(1))
                            page = 1
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        val cardDims = calculateCardDimensions(maxWidth, maxHeight, portrait, largeUi = effectiveLargeUi)
        val headerShadow = remember(textShadowDisabled) {
            if (!textShadowDisabled) Shadow(Color.Black, Offset(0f, 1.5f), 3f) else null
        }

        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (portrait) {
                            Modifier
                                .background(portraitHeaderColor)
                                .padding(
                                    top = tokens.sysStatHeight + tokens.vw * 0.5f,
                                    bottom = tokens.vw * 2f,
                                    start = tokens.vw * 2f,
                                    end = tokens.vw * 2f
                                )
                        } else {
                            Modifier
                                .background(Color.Transparent)
                                .padding(
                                    start = tokens.vw * 5f,
                                    end = tokens.vw * 5f,
                                    top = tokens.vw * 3f
                                )
                        }
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SearchLogoButton(
                        portrait = portrait,
                        textShadow = headerShadow,
                        onClick = onBack
                    )

                    Spacer(Modifier.width(tokens.u * 0.5f))

                    PlatformVoiceSearchButton(
                        onResult = { voiceText ->
                            remoteTypingActive = false
                            val normalized = voiceText.trim()
                            page = 1
                            onVoiceSearchResult(normalized)
                            if (normalized.isNotBlank()) {
                                recordSearch(normalized)
                                searchSubmitNonce += 1
                                pendingFocusResults = !isTouch
                            }
                        },
                        inlineSearchBar = true,
                        iconColor = if (portrait) Color.White.copy(alpha = 0.8f) else Color.White,
                        iconSize = fsSp(if (portrait) tokens.fs25 else tokens.fs17)
                    )

                    if (!portrait) {
                        Spacer(Modifier.width(tokens.vw * 0.4f))
                        SearchHeaderKbdButton(
                            textShadow = headerShadow,
                            onClick = {
                                if (!kwFocused) {
                                    remoteTypingActive = false
                                    runCatching { searchFocusRequester.requestFocus() }
                                    keyboardController?.show()
                                } else {
                                    keyboardController?.hide()
                                    triggerSearch(focusResults = true, recordQuery = true)
                                }
                            }
                        )
                        Spacer(Modifier.width(tokens.vw * 0.5f))
                        SearchQueryField(
                            query = query,
                            showRemoteCursor = remoteTypingActive && !kwFocused && !isTouch,
                            portrait = false,
                            onQueryChange = { raw ->
                                pendingFocusResults = false
                                remoteTypingActive = false
                                val next = if (!isTouch) sanitizeRemoteQuery(raw) else raw.lowercase()
                                onQueryChange(next)
                                page = 1
                            },
                            focusRequester = searchFocusRequester,
                            onFocusChange = { focused ->
                                kwFocused = focused
                                if (focused) {
                                    remoteTypingActive = false
                                    if (isTouch) keyboardController?.show()
                                }
                            },
                            onSearch = {
                                keyboardController?.hide()
                                triggerSearch(focusResults = !isTouch, recordQuery = true)
                            },
                            onEscape = {
                                if (!isTouch) {
                                    runCatching { remoteKeyboardRequester.requestFocus() }
                                } else if (!focusManager.moveFocus(FocusDirection.Down)) {
                                    focusManager.clearFocus()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(max = tokens.vw * 56f)
                                .padding(end = tokens.vw * 0.8f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }

                    SearchAniListToggleButton(
                        enabled = aniListSearch,
                        portrait = portrait,
                        isTouch = isTouch,
                        textShadow = headerShadow,
                        onClick = {
                            val next = !aniListSearch
                            aniListSearch = next
                            selectedFilterKeys = emptySet()
                            remoteTypingActive = false
                            page = 1
                            if (query.isNotBlank()) {
                                searchSubmitNonce += 1
                            }
                            historyScope.launch {
                                searchHistoryRepository.saveAniListSearchEnabled(next)
                            }
                        }
                    )
                }

                if (portrait) {
                    Spacer(Modifier.height(tokens.vh * 1f))
                    SearchQueryField(
                        query = query,
                        showRemoteCursor = false,
                        portrait = true,
                        onQueryChange = { raw ->
                            pendingFocusResults = false
                            remoteTypingActive = false
                            val next = if (!isTouch) sanitizeRemoteQuery(raw) else raw.lowercase()
                            onQueryChange(next)
                            page = 1
                        },
                        focusRequester = searchFocusRequester,
                        onFocusChange = { focused ->
                            kwFocused = focused
                            if (focused && isTouch) keyboardController?.show()
                        },
                        onSearch = {
                            keyboardController?.hide()
                            triggerSearch(focusResults = !isTouch, recordQuery = true)
                        },
                        onEscape = {
                            if (!isTouch) {
                                runCatching { remoteKeyboardRequester.requestFocus() }
                            } else if (!focusManager.moveFocus(FocusDirection.Down)) {
                                focusManager.clearFocus()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = tokens.vw * 1f)
                    )
                }
            }

            if (!isTouch) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = tokens.vw * 5f,
                            end = tokens.vw * 5f,
                            top = tokens.vw * 2f,
                            bottom = tokens.vw * 1f
                        ),
                    verticalAlignment = Alignment.Top
                ) {
                    SearchHistoryColumn(
                        history = matchingHistory,
                        hasAnyHistory = history.isNotEmpty(),
                        queryBlank = query.isBlank(),
                        modifier = Modifier
                            .width(tokens.vw * 24f)
                            .padding(end = tokens.vw * 2f)
                            .focusGroup(),
                        onSelect = { term ->
                            remoteTypingActive = false
                            onQueryChange(term)
                            recordSearch(term)
                            page = 1
                            searchSubmitNonce += 1
                            pendingFocusResults = !isTouch
                        },
                        onRequestDelete = { term -> pendingDeleteHistoryTerm = term },
                        onRequestClearAll = { clearHistoryConfirmation = true }
                    )

                    SearchKeyboardTools(
                        onKeyAction = onRemoteKeyAction,
                        onSearch = onRemoteSearch,
                        muted = searchMuted,
                        initialFocusRequester = remoteKeyboardRequester,
                        modifier = Modifier
                            .width(tokens.vw * 45f)
                            .onFocusChanged { remoteKeyboardFocused = it.hasFocus }
                            .focusGroup()
                    )

                    Spacer(Modifier.weight(1f))

                    SearchKeypadTools(
                        onKeyAction = onRemoteKeyAction,
                        muted = searchMuted,
                        onToggleMute = onToggleRemoteMute,
                        modifier = Modifier
                            .width(tokens.vw * 13f)
                            .onFocusChanged { remoteKeypadFocused = it.hasFocus }
                            .focusGroup()
                    )
                }
            } else {
                TouchHistoryStrip(
                    history = matchingHistory,
                    hasAnyHistory = history.isNotEmpty(),
                    query = query,
                    portrait = portrait,
                    onReset = {
                        onQueryChange("")
                        page = 1
                        runCatching { searchFocusRequester.requestFocus() }
                        keyboardController?.show()
                    },
                    onSelect = { term ->
                        onQueryChange(term)
                        recordSearch(term)
                        page = 1
                        searchSubmitNonce += 1
                    },
                    onRequestDelete = { term -> pendingDeleteHistoryTerm = term },
                    onRequestClearAll = { clearHistoryConfirmation = true }
                )
            }

            val resultsScrollState = rememberScrollState()
            PlatformHighRefreshWhile {
                resultsScrollState.isScrollInProgress ||
                    resultsListState.isScrollInProgress ||
                    genresListState.isScrollInProgress
            }
            LaunchedEffect(resultsFocused) {
                if (!resultsFocused && resultsScrollState.value > 0) {
                    resultsScrollState.animateScrollTo(0)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(resultsScrollState)
                    .padding(bottom = if (portrait) tokens.sysNavHeight + tokens.vh * 10f else tokens.vw * 2f)
            ) {
                val hideGenres = effectiveLargeUi && !isTouch && resultsFocused
                val genreAlpha by animateFloatAsState(
                    targetValue = if (hideGenres) 0f else 1f,
                    animationSpec = tween(durationMillis = tokens.tim2s, easing = tokens.easing)
                )
                val targetGenreFocusIdx by remember(filterOptions.size) {
                    derivedStateOf {
                        if (filterOptions.isEmpty()) -1
                        else {
                            val visible = genresListState.layoutInfo.visibleItemsInfo
                            val idx = visible.firstOrNull { it.offset >= 0 }?.index
                                ?: visible.firstOrNull()?.index
                                ?: genresListState.firstVisibleItemIndex
                            idx.coerceIn(0, filterOptions.lastIndex)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds()
                        .then(
                            if (hideGenres) {
                                Modifier.layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, 1) {
                                        placeable.placeRelative(0, 1 - placeable.height)
                                    }
                                }
                            } else Modifier
                        )
                        .graphicsLayer { alpha = genreAlpha }
                        .padding(bottom = if (hideGenres) 0.dp else tokens.u * 1f)
                ) {
                    Text(
                        text = "Type & Genres",
                        color = if (genresFocused) Color.White else Color(0xFFAAAAAA),
                        fontSize = fsSp(tokens.fs13),
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(shadow = headerShadow),
                        modifier = Modifier.padding(
                            start = tokens.vw * 5f,
                            end = tokens.vw * 5f,
                            bottom = tokens.u * 0.5f
                        )
                    )
                    LazyRow(
                        state = genresListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pbMenuEdgeFadeMask(genresListState, !maskDisabled)
                            .onFocusChanged {
                                genresFocused = it.hasFocus
                                if (it.hasFocus && remoteTypingActive) {
                                    remoteTypingActive = false
                                }
                            },
                        contentPadding = PaddingValues(horizontal = tokens.vw * 5f),
                        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.5f)
                    ) {
                        itemsIndexed(
                            filterOptions,
                            key = { _, option -> option.key },
                            contentType = { _, _ -> "filter_chip" }
                        ) { idx, option ->
                            FilterChip(
                                label = option.label,
                                value = "",
                                selected = option.key in selectedFilterKeys,
                                focusRequester = genreRowRequester.takeIf { idx == targetGenreFocusIdx },
                                onClick = {
                                    remoteTypingActive = false
                                    selectedFilterKeys = if (option.key in selectedFilterKeys) {
                                        selectedFilterKeys - option.key
                                    } else {
                                        selectedFilterKeys + option.key
                                    }
                                    page = 1
                                    searchSubmitNonce += 1
                                }
                            )
                        }
                    }
                }

                val resultEmptyHeight = if (effectiveLargeUi) tokens.vw * 21f else tokens.u * 20f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = tokens.u * 1f)
                        .onFocusChanged {
                            resultsFocused = it.hasFocus
                            if (it.hasFocus && remoteTypingActive) {
                                remoteTypingActive = false
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            if (!isTouch && resultsFocused &&
                                event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp
                            ) {
                                if (resultsScrollState.value > 0) {
                                    historyScope.launch { resultsScrollState.scrollTo(0) }
                                }
                                runCatching { genreRowRequester.requestFocus() }.getOrDefault(false)
                            } else false
                        }
                ) {
                    Text(
                        text = if (aniListSearch) "AniList Search Result" else "Search Result",
                        color = if (resultsFocused) Color.White else Color(0xFFAAAAAA),
                        fontSize = fsSp(tokens.fs13),
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(shadow = headerShadow),
                        modifier = Modifier.padding(
                            start = tokens.vw * 5f,
                            end = tokens.vw * 5f,
                            bottom = tokens.u * 0.5f
                        )
                    )

                    if (allowedResults.isNotEmpty()) {
                        LazyRow(
                            state = resultsListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .pbMenuEdgeFadeMask(resultsListState, !maskDisabled),
                            contentPadding = PaddingValues(horizontal = tokens.vw * 5f),
                            horizontalArrangement = Arrangement.spacedBy(cardDims.cardGap)
                        ) {
                            itemsIndexed(
                                allowedResults,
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
                                    showBottomBadges = aniListSearch && anime.id.startsWith("anilist:"),
                                    firstItemFocusRequester = resultsRowRequester.takeIf { idx == 0 },
                                    onClick = { onAnimeSelected(anime) }
                                )
                            }
                            if (loading && page > 1) {
                                item(key = "load-more", contentType = "load_more") {
                                    AnimeTvShelfLoadMoreCard(
                                        cardWidth = cardDims.cardWidth,
                                        cardHeight = cardDims.cardHeight
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(resultEmptyHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            val err = errorMessage
                            when {
                                loading -> {
                                    val pulse = rememberInfiniteTransition(label = "search-loading")
                                    val pulseAlpha by pulse.animateFloat(
                                        initialValue = 0.4f,
                                        targetValue = 0.8f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(800),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "search-loading-alpha"
                                    )
                                    Text(
                                        text = "Searching...",
                                        color = Color.White.copy(alpha = pulseAlpha),
                                        fontSize = fsSp(tokens.fs20)
                                    )
                                }
                                err != null -> Text(
                                    text = err,
                                    color = Color(0xFFFF7A8A),
                                    fontSize = fsSp(tokens.fs14)
                                )
                                else -> Text(
                                    text = "No Result",
                                    color = Color.White.copy(alpha = 0.5f),
                                    fontSize = fsSp(tokens.fs20)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteHistoryTerm?.let { term ->
        ConfirmDialog(
            title = "Delete History",
            message = "Delete <b>$term</b> from search history?",
            onConfirm = {
                pendingDeleteHistoryTerm = null
                historyScope.launch {
                    history = try {
                        searchHistoryRepository.remove(term)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        currentHistory
                    }
                    if (!isTouch) {
                        yield()
                        if (!hasAnySearchFocus) {
                            runCatching { remoteKeyboardRequester.requestFocus() }
                        }
                    }
                }
            },
            onDismiss = { pendingDeleteHistoryTerm = null }
        )
    }

    if (clearHistoryConfirmation) {
        ConfirmDialog(
            title = "Clear Search History",
            message = "Are you sure you want to <b>clear all</b> search history?",
            onConfirm = {
                clearHistoryConfirmation = false
                historyScope.launch {
                    searchHistoryRepository.clear()
                    history = emptyList()
                    if (!isTouch) {
                        yield()
                        if (!hasAnySearchFocus) {
                            runCatching { remoteKeyboardRequester.requestFocus() }
                        }
                    }
                }
            },
            onDismiss = { clearHistoryConfirmation = false }
        )
    }
}

@Composable
private fun SearchLogoButton(
    portrait: Boolean,
    textShadow: Shadow?,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val active = focused || hovered

    Box(
        modifier = Modifier
            .then(
                if (portrait) Modifier.size(maxOf(tokens.vh * 4f, tokens.fs25 * 1.35f)) else Modifier
            )
            .clip(RoundedCornerShape(tokens.u * 4f))
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .navigationClickable(onClick = onClick)
            .padding(
                horizontal = if (portrait) 0.dp else tokens.vw * 0.2f,
                vertical = if (portrait) 0.dp else tokens.vw * 0.2f
            ),
        contentAlignment = Alignment.Center
    ) {
        if (portrait) {
            Text(
                text = IconGlyphs.Back,
                fontFamily = LocalIconFont.current,
                color = if (active) Color.White else Color.White.copy(alpha = 0.8f),
                fontSize = fsSp(tokens.fs25),
                style = TextStyle(shadow = textShadow)
            )
        } else {
            Text(
                text = "AnimeTV",
                color = Color.White.copy(alpha = if (active) 1f else 0.7f),
                fontSize = fsSp(tokens.fs20),
                fontWeight = FontWeight.Bold,
                style = TextStyle(shadow = textShadow)
            )
        }
    }
}

@Composable
private fun SearchHeaderKbdButton(
    textShadow: Shadow?,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bg = if (focused || hovered) Color.White else Color.Transparent
    val fg = when {
        focused -> colors.primary1
        hovered -> colors.accent1
        else -> Color.White
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(tokens.vw * 2f))
            .background(bg)
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .navigationClickable(onClick = onClick)
            .padding(horizontal = tokens.vw * 1f, vertical = tokens.vw * 0.3f),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = IconGlyphs.Keyboard,
            fontFamily = LocalIconFont.current,
            color = fg,
            fontSize = fsSp(tokens.fs14),
            style = TextStyle(shadow = if (focused || hovered) null else textShadow)
        )
    }
}

@Composable
private fun SearchAniListToggleButton(
    enabled: Boolean,
    portrait: Boolean,
    isTouch: Boolean,
    textShadow: Shadow?,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val highlighted = focused || hovered

    val bg = when {
        portrait -> Color.Transparent
        highlighted -> Color.White
        else -> Color.Transparent
    }
    val fg = when {
        portrait -> if (highlighted) Color.White else Color.White.copy(alpha = 0.8f)
        focused -> colors.primary1
        hovered -> colors.accent1
        else -> Color.White
    }
    val showShadow = !highlighted && (!portrait || !isTouch)

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(tokens.u * 2f))
            .background(bg)
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .navigationClickable(onClick = onClick)
            .padding(
                horizontal = if (portrait) tokens.vh * 1f else tokens.vw * 1f,
                vertical = if (portrait) tokens.vh * 0.5f else tokens.vw * 0.3f
            ),
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.4f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (enabled) IconGlyphs.Check else IconGlyphs.Close,
            fontFamily = LocalIconFont.current,
            color = fg,
            fontSize = fsSp(if (portrait) tokens.fs17 else tokens.fs12),
            style = TextStyle(shadow = if (showShadow) textShadow else null)
        )
        Text(
            text = "Search from AniList",
            color = fg,
            fontSize = fsSp(tokens.fs12),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(shadow = if (showShadow) textShadow else null),
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
private fun SearchQueryField(
    query: String,
    showRemoteCursor: Boolean,
    portrait: Boolean,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onFocusChange: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onEscape: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val playClickSound = LocalNavigationSound.current
    val cornerRadius = if (portrait) tokens.vh * 5f else tokens.vw * 5f
    val pillHeight = maxOf(if (portrait) tokens.vh * 4f else tokens.vw * 4f, tokens.fs17 * 1.9f)
    val fieldShape = RoundedCornerShape(cornerRadius)
    var fieldFocused by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val activeValue = if (textFieldValue.text == query) {
        textFieldValue
    } else {
        TextFieldValue(query, TextRange(query.length))
    }
    LaunchedEffect(query) {
        if (textFieldValue.text != query) {
            textFieldValue = TextFieldValue(query, TextRange(query.length))
        }
    }
    val cursorVisual = remember(showRemoteCursor) {
        if (!showRemoteCursor) VisualTransformation.None
        else VisualTransformation { text ->
            val withCursor = AnnotatedString(text.text + "_")
            val mapping = object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = offset.coerceIn(0, text.length)
                override fun transformedToOriginal(offset: Int): Int = offset.coerceIn(0, text.length)
            }
            TransformedText(withCursor, mapping)
        }
    }

    Row(
        modifier = modifier
            .height(pillHeight)
            .clip(fieldShape)
            .background(Color.White)
            .then(
                if (fieldFocused) {
                    Modifier.border(
                        width = (tokens.u * 0.2f).coerceAtLeast(2.dp),
                        color = colors.accent1,
                        shape = fieldShape
                    )
                } else Modifier
            )
            .padding(
                start = if (portrait) tokens.vh * 1f else tokens.vw * 1f,
                end = if (portrait) tokens.vh * 2f else tokens.vw * 2f
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (portrait) Arrangement.Center else Arrangement.Start
    ) {
        Text(
            text = IconGlyphs.Search,
            fontFamily = LocalIconFont.current,
            color = Color(0xFF333333),
            fontSize = fsSp(tokens.fs17)
        )
        Spacer(Modifier.width(if (portrait) tokens.vh * 0.5f else tokens.vw * 0.5f))
        BasicTextField(
            value = activeValue,
            onValueChange = { nextValue ->
                textFieldValue = nextValue
                if (nextValue.text != query) {
                    onQueryChange(nextValue.text)
                }
            },
            singleLine = true,
            textStyle = TextStyle(
                color = Color.Black,
                fontSize = fsSp(tokens.fs17),
                lineHeight = fsSp(tokens.fs17) * 1.2f
            ),
            cursorBrush = SolidColor(Color.Black),
            visualTransformation = cursorVisual,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onFocusChanged {
                    fieldFocused = it.isFocused
                    onFocusChange(it.isFocused)
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Enter, Key.NumPadEnter -> {
                            playClickSound()
                            onSearch()
                            true
                        }
                        Key.DirectionCenter -> {
                            playClickSound()
                            keyboardController?.show()
                            true
                        }
                        Key.Escape -> {
                            playClickSound()
                            keyboardController?.hide()
                            onEscape()
                            true
                        }
                        Key.DirectionDown -> {
                            val moved = focusManager.moveFocus(FocusDirection.Down)
                            if (moved) keyboardController?.hide()
                            moved
                        }
                        Key.DirectionUp -> {
                            val moved = focusManager.moveFocus(FocusDirection.Up)
                            if (moved) keyboardController?.hide()
                            moved
                        }
                        Key.DirectionLeft -> {
                            if (activeValue.selection.collapsed && activeValue.selection.start == 0) {
                                val moved = focusManager.moveFocus(FocusDirection.Left)
                                if (moved) keyboardController?.hide()
                                moved
                            } else false
                        }
                        Key.DirectionRight -> {
                            if (activeValue.selection.collapsed && activeValue.selection.end == activeValue.text.length) {
                                val moved = focusManager.moveFocus(FocusDirection.Right)
                                if (moved) keyboardController?.hide()
                                moved
                            } else false
                        }
                        else -> false
                    }
                },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty() && !showRemoteCursor) {
                        Text(
                            text = "Search Anime...",
                            color = Color(0xFF888888),
                            fontSize = fsSp(tokens.fs17),
                            lineHeight = fsSp(tokens.fs17) * 1.2f,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            }
        )
    }
}

@Composable
private fun SearchHistoryColumn(
    history: List<String>,
    hasAnyHistory: Boolean,
    queryBlank: Boolean,
    modifier: Modifier,
    onSelect: (String) -> Unit,
    onRequestDelete: (String) -> Unit,
    onRequestClearAll: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val playClickSound = LocalNavigationSound.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(tokens.vw * 0.4f)
    ) {
        if (history.isEmpty() && !hasAnyHistory) {
            Text(
                text = "No search history...",
                color = Color(0xFF888888),
                fontSize = fsSp(tokens.fs12),
                modifier = Modifier.padding(vertical = tokens.vw * 0.6f)
            )
        } else {
            history.forEach { term ->
                var focused by remember { mutableStateOf(false) }
                var deleteArmed by remember { mutableStateOf(false) }
                val interactionSource = remember { MutableInteractionSource() }
                val hovered by interactionSource.collectIsHoveredAsState()

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(tokens.vw * 4f))
                        .background(if (focused || hovered) colors.primary2 else Color(0xFF111111))
                        .hoverable(interactionSource = interactionSource)
                        .onFocusChanged { state ->
                            val active = state.hasFocus
                            focused = active
                            if (!active) deleteArmed = false
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    if (!deleteArmed) {
                                        playClickSound()
                                        deleteArmed = true
                                        true
                                    } else {
                                        deleteArmed = false
                                        false
                                    }
                                }
                                Key.Delete -> {
                                    playClickSound()
                                    onRequestDelete(term)
                                    true
                                }
                                Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                                    deleteArmed = false
                                    false
                                }
                                else -> false
                            }
                        }
                        .navigationClickable {
                            if (deleteArmed) onRequestDelete(term) else onSelect(term)
                        }
                        .padding(horizontal = tokens.vw * 1f, vertical = tokens.vw * 0.25f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (deleteArmed) IconGlyphs.Clear else IconGlyphs.Update,
                        fontFamily = LocalIconFont.current,
                        color = if (deleteArmed || focused || hovered) Color.White else Color(0xFFAAAAAA),
                        fontSize = fsSp(tokens.fs12),
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.vw * 4f))
                            .background(if (deleteArmed) Color(0xFF990000) else Color.Transparent)
                            .pointerInput(term) {
                                detectTapGestures {
                                    playClickSound()
                                    onRequestDelete(term)
                                }
                            }
                            .padding(horizontal = if (deleteArmed) tokens.vw * 0.35f else 0.dp)
                            .padding(end = if (deleteArmed) 0.dp else tokens.vw * 0.5f)
                    )
                    if (deleteArmed) Spacer(Modifier.width(tokens.vw * 0.4f))
                    Text(
                        text = term,
                        color = if (focused || hovered) Color.White else Color(0xFFAAAAAA),
                        fontSize = fsSp(tokens.fs12),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            if (queryBlank && hasAnyHistory) {
                var clearFocused by remember { mutableStateOf(false) }
                val clearInteraction = remember { MutableInteractionSource() }
                val clearHovered by clearInteraction.collectIsHoveredAsState()

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(tokens.vw * 4f))
                        .background(if (clearFocused || clearHovered) Color(0xFF660000) else Color.Transparent)
                        .hoverable(interactionSource = clearInteraction)
                        .onFocusChanged { clearFocused = it.hasFocus }
                        .navigationClickable(onClick = onRequestClearAll)
                        .padding(horizontal = tokens.vw * 1f, vertical = tokens.vw * 0.25f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = IconGlyphs.DeleteForever,
                        fontFamily = LocalIconFont.current,
                        color = if (clearFocused || clearHovered) Color.White else Color(0xFFAAAAAA),
                        fontSize = fsSp(tokens.fs12),
                        modifier = Modifier.padding(end = tokens.vw * 0.5f)
                    )
                    Text(
                        text = "Clear search history",
                        color = if (clearFocused || clearHovered) Color.White else Color(0xFFAAAAAA),
                        fontSize = fsSp(tokens.fs12),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
        }
    }
}

@Composable
private fun TouchHistoryStrip(
    history: List<String>,
    hasAnyHistory: Boolean,
    query: String,
    portrait: Boolean,
    onReset: () -> Unit,
    onSelect: (String) -> Unit,
    onRequestDelete: (String) -> Unit,
    onRequestClearAll: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val playClickSound = LocalNavigationSound.current
    val stripHeight = maxOf(
        if (portrait) tokens.vh * 4f else tokens.vh * 7f,
        tokens.fs12 * 2.2f + tokens.u * 1.3f
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(stripHeight)
            .padding(top = tokens.u * 0.3f),
        contentAlignment = Alignment.Center
    ) {
        if (history.isEmpty() && query.isBlank()) {
            Text(
                text = "No search history...",
                color = Color(0xFF888888),
                fontSize = fsSp(tokens.fs12)
            )
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = tokens.vw * 2f),
                horizontalArrangement = Arrangement.spacedBy(
                    if (portrait) tokens.vh * 0.4f else tokens.vw * 0.4f,
                    Alignment.CenterHorizontally
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (query.isNotBlank()) {
                    item(key = "__reset__", contentType = "history_reset") {
                        var focused by remember { mutableStateOf(false) }
                        val interactionSource = remember { MutableInteractionSource() }
                        val hovered by interactionSource.collectIsHoveredAsState()
                        val active = focused || hovered
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(tokens.u * 4f))
                                .background(if (active) Color(0xFF660000) else Color.Transparent)
                                .hoverable(interactionSource = interactionSource)
                                .onFocusChanged { focused = it.hasFocus }
                                .navigationClickable(onClick = onReset)
                                .padding(horizontal = tokens.u * 1.2f, vertical = tokens.u * 0.5f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.4f)
                        ) {
                            Text(
                                text = IconGlyphs.Clear,
                                fontFamily = LocalIconFont.current,
                                color = if (active) Color.White else Color(0xFFAAAAAA),
                                fontSize = fsSp(tokens.fs12)
                            )
                            Text(
                                text = "Reset",
                                color = if (active) Color.White else Color(0xFFAAAAAA),
                                fontSize = fsSp(tokens.fs12)
                            )
                        }
                    }
                }

                items(history, key = { it }, contentType = { "history_chip" }) { term ->
                    var focused by remember { mutableStateOf(false) }
                    val interactionSource = remember { MutableInteractionSource() }
                    val hovered by interactionSource.collectIsHoveredAsState()
                    val active = focused || hovered
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.u * 4f))
                            .background(if (active) colors.primary1 else Color(0xFF111111))
                            .hoverable(interactionSource = interactionSource)
                            .onFocusChanged { focused = it.hasFocus }
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.Delete) {
                                    playClickSound()
                                    onRequestDelete(term)
                                    true
                                } else false
                            }
                            .navigationClickable { onSelect(term) }
                            .padding(horizontal = tokens.u * 1.2f, vertical = tokens.u * 0.5f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.5f)
                    ) {
                        Text(
                            text = IconGlyphs.Update,
                            fontFamily = LocalIconFont.current,
                            color = if (active) Color.White else Color(0xFFAAAAAA),
                            fontSize = fsSp(tokens.fs12),
                            modifier = Modifier.pointerInput(term) {
                                detectTapGestures {
                                    playClickSound()
                                    onRequestDelete(term)
                                }
                            }
                        )
                        Text(
                            text = term,
                            color = if (active) Color.White else Color(0xFFAAAAAA),
                            fontSize = fsSp(tokens.fs12),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = tokens.u * 20f)
                        )
                    }
                }

                if (query.isBlank() && hasAnyHistory) {
                    item(key = "__clear_all__", contentType = "history_clear") {
                        var focused by remember { mutableStateOf(false) }
                        val interactionSource = remember { MutableInteractionSource() }
                        val hovered by interactionSource.collectIsHoveredAsState()
                        val active = focused || hovered
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(tokens.u * 4f))
                                .background(if (active) Color(0xFF660000) else Color.Transparent)
                                .hoverable(interactionSource = interactionSource)
                                .onFocusChanged { focused = it.hasFocus }
                                .navigationClickable(onClick = onRequestClearAll)
                                .padding(horizontal = tokens.u * 1.2f, vertical = tokens.u * 0.5f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.5f)
                        ) {
                            Text(
                                text = IconGlyphs.DeleteForever,
                                fontFamily = LocalIconFont.current,
                                color = if (active) Color.White else Color(0xFFAAAAAA),
                                fontSize = fsSp(tokens.fs12)
                            )
                            Text(
                                text = "Clear search history",
                                color = if (active) Color.White else Color(0xFFAAAAAA),
                                fontSize = fsSp(tokens.fs12)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun resolveSearchFilterKey(raw: String, options: List<SearchFilterOption>): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val normalized = trimmed.lowercase().replace('-', '_').replace(' ', '_')
    fun matches(option: SearchFilterOption, isFormat: Boolean): Boolean {
        val keyBody = if (isFormat) option.key.removePrefix("_") else option.key
        return option.label.equals(trimmed, ignoreCase = true) ||
            keyBody.equals(normalized, ignoreCase = true) ||
            keyBody.equals(trimmed, ignoreCase = true)
    }
    return options.firstOrNull { !it.key.startsWith("_") && matches(it, isFormat = false) }?.key
        ?: options.firstOrNull { it.key.startsWith("_") && matches(it, isFormat = true) }?.key
}

private fun sanitizeRemoteQuery(raw: String): String {
    val sb = StringBuilder(raw.length)
    var prevSpace = false
    for (ch in raw.lowercase()) {
        val allowed = ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == ':' || ch == '\'' || ch == '?'
        if (allowed) {
            sb.append(ch)
            prevSpace = false
        } else if (ch.isWhitespace() || !ch.isISOControl()) {
            if (!prevSpace) {
                sb.append(' ')
                prevSpace = true
            }
        }
    }
    return sb.toString()
}

private fun hardwareKeyChar(key: Key): Char? = when (key) {
    Key.A -> 'a'; Key.B -> 'b'; Key.C -> 'c'; Key.D -> 'd'; Key.E -> 'e'
    Key.F -> 'f'; Key.G -> 'g'; Key.H -> 'h'; Key.I -> 'i'; Key.J -> 'j'
    Key.K -> 'k'; Key.L -> 'l'; Key.M -> 'm'; Key.N -> 'n'; Key.O -> 'o'
    Key.P -> 'p'; Key.Q -> 'q'; Key.R -> 'r'; Key.S -> 's'; Key.T -> 't'
    Key.U -> 'u'; Key.V -> 'v'; Key.W -> 'w'; Key.X -> 'x'; Key.Y -> 'y'
    Key.Z -> 'z'
    Key.Zero, Key.NumPad0 -> '0'; Key.One, Key.NumPad1 -> '1'
    Key.Two, Key.NumPad2 -> '2'; Key.Three, Key.NumPad3 -> '3'
    Key.Four, Key.NumPad4 -> '4'; Key.Five, Key.NumPad5 -> '5'
    Key.Six, Key.NumPad6 -> '6'; Key.Seven, Key.NumPad7 -> '7'
    Key.Eight, Key.NumPad8 -> '8'; Key.Nine, Key.NumPad9 -> '9'
    else -> null
}
