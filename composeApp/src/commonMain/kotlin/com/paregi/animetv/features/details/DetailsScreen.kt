package com.paregi.animetv.features.details

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.PlatformBackHandler
import com.paregi.animetv.isRepeatKeyDown
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalImageCdn
import com.paregi.animetv.core.theme.LocalJapaneseTitles
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.LocalGlassGlow
import com.paregi.animetv.core.theme.LocalTransparentTabs
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.ui.AnimeTvSpinner
import com.paregi.animetv.core.ui.FloatingPillBg
import com.paregi.animetv.core.ui.FloatingPillBgSolid
import com.paregi.animetv.core.ui.FloatingPillFocusBg
import com.paregi.animetv.core.ui.floatingGlassSurface
import com.paregi.animetv.core.ui.displayAnimeSynopsis
import com.paregi.animetv.core.ui.displayAnimeTitle
import com.paregi.animetv.core.ui.imageCdnUrl
import com.paregi.animetv.domain.AccountProvider
import com.paregi.animetv.domain.AniListAnimeInfo
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.AnimeDetails
import com.paregi.animetv.domain.AnimeTrackingState
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.WatchProgress
import com.paregi.animetv.domain.displayRPlusRating
import com.paregi.animetv.domain.isAdultAgeRating
import com.paregi.animetv.domain.normalizeAgeRating
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.navigationFocusable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DetailsScreen(
    anime: Anime,
    tvLayout: Boolean,
    details: AnimeDetails?,
    synopsis: String?,
    aniListInfo: AniListAnimeInfo?,
    aniListInfoLoading: Boolean,
    aniListInfoLoaded: Boolean,
    aniListInfoError: String?,
    onRequestAniListInfo: (Boolean) -> Unit,
    watchProgress: WatchProgress?,
    inHistory: Boolean,
    skipFiller: Boolean,
    inWatchlist: Boolean,
    tracking: AnimeTrackingState,
    trackingLoading: Boolean,
    trackingBusy: Boolean,
    trackingMessage: String?,
    onTrackingStatusChange: (AccountProvider, String?) -> Unit,
    onConnectAccounts: () -> Unit,
    onWatchlistChange: (Boolean) -> Unit,
    onHistoryChange: (Boolean) -> Unit,
    onEpisodeSelected: (Episode, Long?) -> Unit,
    onDismiss: () -> Unit = {},
    loading: Boolean = false,
    openedFromCard: Boolean = true,
    directAniListInfoOnly: Boolean = false
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val performanceEffects = LocalPerformanceEffects.current
    val portrait = tokens.portrait
    val isTouch = tokens.isTouch
    val blurEnabled = !performanceEffects.getOrElse(0) { true }
    val shadowDisabled = performanceEffects.getOrElse(2) { true }
    val isBigFont = if (portrait) tokens.fs10 > tokens.u * 1.25f else tokens.fs10 > tokens.u * 1.05f

    var sawLoading by remember(anime.id) { mutableStateOf(loading) }
    var fallbackLoading by remember(anime.id) { mutableStateOf(details == null) }
    LaunchedEffect(anime.id, details, loading) {
        if (loading) {
            sawLoading = true
        }
        if (details != null || (!loading && sawLoading)) {
            fallbackLoading = false
        } else if (!loading) {
            delay(300)
            fallbackLoading = false
        }
    }
    val isLoading = loading || (details == null && fallbackLoading)

    val detailAnime = remember(details?.anime, anime) {
        details?.anime?.let { loaded ->
            val mergedRating = normalizeAgeRating(loaded.rating) ?: normalizeAgeRating(anime.rating)
            loaded.copy(
                rating = mergedRating,
                adult = loaded.adult || anime.adult || isAdultAgeRating(mergedRating)
            )
        } ?: anime
    }
    val episodes = details?.episodes.orEmpty()
    val episodeIndexById = remember(episodes) {
        HashMap<String, Int>(episodes.size).apply {
            episodes.forEachIndexed { idx, ep -> put(ep.id, idx) }
        }
    }
    val episodeIndexByNumber = remember(episodes) {
        HashMap<String, Int>(episodes.size).apply {
            episodes.forEachIndexed { idx, ep -> putIfAbsent(ep.number, idx) }
        }
    }
    val firstPlayableEpisode = remember(episodes, skipFiller) {
        episodes.firstOrNull { !skipFiller || !it.filler }
    }
    val recordedResumeEpisode = remember(episodes, episodeIndexById, episodeIndexByNumber, watchProgress?.episodeId, anime.id) {
        watchProgress?.let { progress ->
            episodeIndexById[progress.episodeId]?.let { episodes.getOrNull(it) }
                ?: progress.episodeId.takeIf { it.startsWith("${anime.id}|") }
                    ?.substringAfterLast('|')
                    ?.let { number -> episodeIndexByNumber[number]?.let { episodes.getOrNull(it) } }
        }
    }
    val resumeInfo = remember(episodes, episodeIndexById, recordedResumeEpisode, watchProgress?.positionMs, watchProgress?.durationMs, skipFiller) {
        val resumeEp = recordedResumeEpisode?.let { recorded ->
            if (!skipFiller || !recorded.filler) recorded
            else {
                val index = episodeIndexById[recorded.id] ?: -1
                if (index >= 0) {
                    var found: Episode? = null
                    for (i in (index + 1) until episodes.size) {
                        val candidate = episodes[i]
                        if (!candidate.filler) {
                            found = candidate
                            break
                        }
                    }
                    found
                } else null
            }
        }
        val posMs = if (resumeEp?.id == recordedResumeEpisode?.id) {
            watchProgress?.positionMs ?: 0L
        } else 0L
        val pct = watchProgress?.takeIf {
            resumeEp != null && it.durationMs > 0L && posMs > 0L
        }?.let { (posMs.toDouble() * 100.0 / it.durationMs).toInt().coerceIn(0, 100) }
        val resumeIdx = resumeEp?.let { episodeIndexById[it.id] } ?: -1
        val nextEp = if (resumeIdx >= 0) {
            var found: Episode? = null
            for (i in (resumeIdx + 1) until episodes.size) {
                val candidate = episodes[i]
                if (!skipFiller || !candidate.filler) {
                    found = candidate
                    break
                }
            }
            found
        } else null
        ResumeEpisodeInfo(resumeEp, posMs, pct, nextEp)
    }
    val resumeEpisode = resumeInfo.resumeEpisode
    val resumePositionMs = resumeInfo.positionMs
    val resumePercent = resumeInfo.percent
    val nextEpisode = resumeInfo.nextEpisode

    var episodePickerId by remember(anime.id, episodes, resumeEpisode?.id, skipFiller) {
        mutableStateOf((resumeEpisode ?: firstPlayableEpisode ?: episodes.firstOrNull())?.id)
    }
    val episodePickerIndex = remember(episodeIndexById, episodePickerId) {
        episodePickerId?.let { episodeIndexById[it] } ?: -1
    }
    val episodePickerEpisode = episodes.getOrNull(episodePickerIndex) ?: firstPlayableEpisode

    val playClickSound = LocalNavigationSound.current
    var showAniListInfo by remember(anime.id) { mutableStateOf(directAniListInfoOnly) }
    var selectedTrailerId by remember(anime.id) { mutableStateOf<String?>(null) }
    var episodeNavigatorOpen by remember(anime.id) { mutableStateOf(false) }
    var wasEpisodeNavigatorOpen by remember(anime.id) { mutableStateOf(false) }
    val loadingFocusRequester = remember(anime.id) { FocusRequester() }
    val initialDetailsFocusRequester = remember(anime.id) { FocusRequester() }
    val aniListInfoFocusRequester = remember(anime.id) { FocusRequester() }
    val episodeStepperFocusRequester = remember(anime.id) { FocusRequester() }
    var hasPanelFocus by remember(anime.id) { mutableStateOf(false) }

    fun handleBack() {
        when {
            episodeNavigatorOpen -> episodeNavigatorOpen = false
            showAniListInfo && selectedTrailerId != null -> selectedTrailerId = null
            showAniListInfo && !directAniListInfoOnly -> showAniListInfo = false
            else -> onDismiss()
        }
    }

    LaunchedEffect(anime.id, directAniListInfoOnly) {
        if (directAniListInfoOnly) {
            showAniListInfo = true
        }
    }

    LaunchedEffect(showAniListInfo, episodes.isEmpty()) {
        if (showAniListInfo || episodes.isEmpty()) {
            episodeNavigatorOpen = false
        }
    }

    LaunchedEffect(isTouch, showAniListInfo, isLoading) {
        if (isTouch) return@LaunchedEffect
        val requester = when {
            showAniListInfo -> aniListInfoFocusRequester
            isLoading -> loadingFocusRequester
            !episodeNavigatorOpen && !wasEpisodeNavigatorOpen -> initialDetailsFocusRequester
            else -> null
        }
        if (requester != null) {
            yield()
            runCatching { requester.requestFocus() }
        }
    }

    LaunchedEffect(
        isTouch,
        showAniListInfo,
        aniListInfoLoading,
        aniListInfoLoaded,
        aniListInfo != null
    ) {
        if (!isTouch && showAniListInfo) {
            yield()
            runCatching { aniListInfoFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isTouch, showAniListInfo, isLoading, firstPlayableEpisode?.id, resumeEpisode?.id) {
        if (!isTouch && !showAniListInfo && !isLoading && !episodeNavigatorOpen && !wasEpisodeNavigatorOpen && !hasPanelFocus) {
            yield()
            runCatching { initialDetailsFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(episodeNavigatorOpen, isTouch, showAniListInfo, isLoading) {
        if (episodeNavigatorOpen) {
            wasEpisodeNavigatorOpen = true
        } else if (wasEpisodeNavigatorOpen) {
            wasEpisodeNavigatorOpen = false
            if (!isTouch && !showAniListInfo && !isLoading) {
                yield()
                val requester = if (episodes.isNotEmpty()) {
                    episodeStepperFocusRequester
                } else {
                    initialDetailsFocusRequester
                }
                runCatching { requester.requestFocus() }
            }
        }
    }

    PlatformBackHandler(enabled = showAniListInfo || episodeNavigatorOpen) {
        handleBack()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .pointerInput(onDismiss) {
                detectTapGestures { onDismiss() }
            },
        contentAlignment = if (portrait && showAniListInfo) Alignment.BottomCenter else Alignment.Center
    ) {
        val cornerRadius = tokens.u * 0.5f
        val cardShape = RoundedCornerShape(cornerRadius)
        val panelWidth = when {
            showAniListInfo && portrait -> maxWidth
            showAniListInfo -> if (isBigFont) tokens.vw * 72f else tokens.vw * 64f
            portrait -> tokens.vw * 92f
            isBigFont -> tokens.vw * 78f
            else -> tokens.vw * 64f
        }
        val panelHeight = when {
            showAniListInfo && portrait -> tokens.vh * 80f
            showAniListInfo -> tokens.vh * 90f
            portrait -> tokens.vh * 60f
            else -> tokens.vw * 22f
        }
        val surfaceColor = when {
            showAniListInfo && blurEnabled -> Color(0x99181818)
            showAniListInfo -> Color(0xFF181818)
            blurEnabled -> Color(0x99202020)
            else -> Color(0xFF222222)
        }

        val containerModifier = Modifier
            .then(
                if (portrait && showAniListInfo) Modifier.padding(bottom = tokens.vh * 10f)
                else Modifier
            )
            .width(panelWidth)
            .height(panelHeight)
            .then(
                if (!shadowDisabled) Modifier.shadow(tokens.u * 0.56f, cardShape, clip = false)
                else Modifier
            )
            .clip(cardShape)
            .background(surfaceColor)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .onFocusChanged { hasPanelFocus = it.hasFocus }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Back || event.key == Key.Escape)
                ) {
                    if (!event.isRepeatKeyDown()) {
                        playClickSound()
                        handleBack()
                    }
                    true
                } else false
            }
            .pointerInput(Unit) { detectTapGestures {} }

        if (showAniListInfo) {
            AniListInfoDialog(
                modifier = containerModifier,
                info = aniListInfo,
                loading = aniListInfoLoading,
                loaded = aniListInfoLoaded,
                error = aniListInfoError,
                onRetry = { onRequestAniListInfo(true) },
                tracking = tracking,
                trackingLoading = trackingLoading,
                trackingBusy = trackingBusy,
                trackingMessage = trackingMessage,
                onTrackingStatusChange = onTrackingStatusChange,
                onConnectAccounts = onConnectAccounts,
                selectedTrailerId = selectedTrailerId,
                initialFocusRequester = aniListInfoFocusRequester.takeIf { !isTouch },
                onPlayTrailer = { trailer -> selectedTrailerId = trailer }
            )
        } else if (isLoading) {
            Box(containerModifier, contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(loadingFocusRequester)
                        .focusable(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.8f)
                    ) {
                        AnimeTvSpinner(
                            size = tokens.u * 2f,
                            strokeWidth = tokens.u * 0.25f,
                            color = Color.White
                        )
                        Text(
                            text = "Loading Data...",
                            color = Color.White,
                            fontSize = fsSp(tokens.fs14)
                        )
                    }
                }
            }
        } else {
            val infoSurfaceColor = if (blurEnabled) Color(0x80000000) else Color(0xFF121212)
            val posterWidth = if (portrait) tokens.vh * 17f else tokens.vw * 16f
            val posterHeight = if (portrait) tokens.vh * 22f else tokens.vw * 22f
            val actionsWidth = if (isBigFont) tokens.vw * 22.5f else tokens.vw * 16f
            val infoRightPadding = if (isBigFont) tokens.vw * 23.5f else tokens.vw * 17f
            val moreInfoRightOffset = if (isBigFont) tokens.vw * 24.3f else tokens.vw * 17.8f

            Box(containerModifier) {
                if (portrait) {
                    DetailInformation(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = tokens.vh * 22f)
                            .background(infoSurfaceColor),
                        anime = detailAnime,
                        title = displayAnimeTitle(detailAnime, LocalJapaneseTitles.current),
                        synopsis = synopsis,
                        isPortrait = true,
                        isBigFont = isBigFont
                    )
                    DetailPoster(
                        anime = detailAnime,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .width(posterWidth)
                            .height(posterHeight)
                            .drawBehind {
                                drawLine(
                                    Color(0xFF333333),
                                    Offset(size.width, 0f),
                                    Offset(size.width, size.height),
                                    strokeWidth = 1f
                                )
                            }
                    )
                    DetailPlaybackActions(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .fillMaxWidth()
                            .padding(
                                start = tokens.vh * 17.5f,
                                end = tokens.vh * 0.5f,
                                top = tokens.vh * 0.1f,
                                bottom = if (isBigFont) tokens.vh * 25f else tokens.vh * 28f
                            ),
                        isPortrait = true,
                        openedFromCard = openedFromCard,
                        firstEpisode = firstPlayableEpisode,
                        resumeEpisode = resumeEpisode,
                        resumePercent = resumePercent,
                        resumePositionMs = resumePositionMs,
                        nextEpisode = nextEpisode,
                        episodes = episodes,
                        episode = episodePickerEpisode,
                        episodeIndex = episodePickerIndex,
                        inWatchlist = inWatchlist,
                        inHistory = inHistory,
                        isTouch = isTouch,
                        navigatorOpen = episodeNavigatorOpen,
                        onStepEpisode = { episodePickerId = it.id },
                        onPlay = onEpisodeSelected,
                        onOpenNavigator = { if (episodes.isNotEmpty()) episodeNavigatorOpen = true },
                        onWatchlistChange = onWatchlistChange,
                        onHistoryChange = onHistoryChange,
                        initialFocusRequester = initialDetailsFocusRequester.takeIf {
                            !isTouch && firstPlayableEpisode != null
                        },
                        stepperFocusRequester = episodeStepperFocusRequester
                    )
                    FloatingMoreInfoButton(
                        portrait = true,
                        onClick = { showAniListInfo = true; onRequestAniListInfo(false) },
                        focusRequester = initialDetailsFocusRequester.takeIf {
                            !isTouch && firstPlayableEpisode == null
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(
                                top = if (isBigFont) tokens.vh * 23.5f else tokens.vh * 23f,
                                end = tokens.vh * 1f
                            )
                    )
                } else {
                    DetailPoster(
                        anime = detailAnime,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .width(posterWidth)
                            .height(posterHeight)
                            .drawBehind {
                                drawLine(
                                    Color(0xFF333333),
                                    Offset(size.width, 0f),
                                    Offset(size.width, size.height),
                                    strokeWidth = 1f
                                )
                            }
                    )
                    DetailInformation(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = posterWidth, end = infoRightPadding)
                            .background(infoSurfaceColor)
                            .drawBehind {
                                drawLine(
                                    Color(0xFF333333),
                                    Offset(size.width, 0f),
                                    Offset(size.width, size.height),
                                    strokeWidth = 1f
                                )
                            },
                        anime = detailAnime,
                        title = displayAnimeTitle(detailAnime, LocalJapaneseTitles.current),
                        synopsis = synopsis,
                        isPortrait = false,
                        isBigFont = isBigFont
                    )
                    DetailPlaybackActions(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .width(actionsWidth)
                            .heightIn(max = panelHeight)
                            .padding(end = tokens.vw * 0.5f, bottom = tokens.vw * 0.5f),
                        isPortrait = false,
                        openedFromCard = openedFromCard,
                        firstEpisode = firstPlayableEpisode,
                        resumeEpisode = resumeEpisode,
                        resumePercent = resumePercent,
                        resumePositionMs = resumePositionMs,
                        nextEpisode = nextEpisode,
                        episodes = episodes,
                        episode = episodePickerEpisode,
                        episodeIndex = episodePickerIndex,
                        inWatchlist = inWatchlist,
                        inHistory = inHistory,
                        isTouch = isTouch,
                        navigatorOpen = episodeNavigatorOpen,
                        onStepEpisode = { episodePickerId = it.id },
                        onPlay = onEpisodeSelected,
                        onOpenNavigator = { if (episodes.isNotEmpty()) episodeNavigatorOpen = true },
                        onWatchlistChange = onWatchlistChange,
                        onHistoryChange = onHistoryChange,
                        initialFocusRequester = initialDetailsFocusRequester.takeIf {
                            !isTouch && firstPlayableEpisode != null
                        },
                        stepperFocusRequester = episodeStepperFocusRequester
                    )
                    FloatingMoreInfoButton(
                        portrait = false,
                        onClick = { showAniListInfo = true; onRequestAniListInfo(false) },
                        focusRequester = initialDetailsFocusRequester.takeIf {
                            !isTouch && firstPlayableEpisode == null
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = tokens.vw * 0.8f, end = moreInfoRightOffset)
                    )
                }
            }
        }
    }

    if (episodeNavigatorOpen && episodes.isNotEmpty() && !showAniListInfo) {
        EpisodeNavigatorDialog(
            animeTitle = displayAnimeTitle(detailAnime, LocalJapaneseTitles.current),
            posterUrl = detailAnime.posterUrl,
            episodes = episodes,
            selectedEpisodeId = episodePickerEpisode?.id,
            onSelectEpisode = { episodePickerId = it.id },
            onPlayEpisode = { ep ->
                episodePickerId = ep.id
                episodeNavigatorOpen = false
                onEpisodeSelected(ep, null)
            },
            onDismiss = { episodeNavigatorOpen = false }
        )
    }
}

@Composable
private fun DetailPoster(anime: Anime, modifier: Modifier) {
    val tokens = LocalAnimeTvTokens.current
    val density = LocalDensity.current
    val platformContext = LocalPlatformContext.current
    val imageCdn = LocalImageCdn.current
    val japaneseTitles = LocalJapaneseTitles.current
    val displayRating = remember(anime.rating, anime.adult) { displayRPlusRating(anime.rating, anime.adult) }
    val titleText = remember(anime.id, anime.title, anime.originalTitle, japaneseTitles) {
        displayAnimeTitle(anime, japaneseTitles)
    }

    BoxWithConstraints(modifier.background(Color.Black)) {
        val posterRequest = remember(anime.posterUrl, imageCdn, maxWidth, maxHeight, platformContext) {
            val wPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
            val hPx = with(density) { maxHeight.roundToPx().coerceAtLeast(1) }
            ImageRequest.Builder(platformContext)
                .data(imageCdnUrl(anime.posterUrl, imageCdn))
                .size(wPx, hPx)
                .precision(Precision.INEXACT)
                .build()
        }
        AsyncImage(
            model = posterRequest,
            contentDescription = titleText,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        displayRating?.let { rating ->
            Text(
                text = rating,
                color = Color.White,
                fontSize = fsSp(tokens.fs10),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(tokens.u * 0.5f)
                    .clip(RoundedCornerShape(tokens.u * 0.2f))
                    .background(Color(0xFFAA0000))
                    .padding(horizontal = tokens.u * 0.4f, vertical = tokens.u * 0.2f)
            )
        }
    }
}

private data class ResumeEpisodeInfo(
    val resumeEpisode: Episode?,
    val positionMs: Long,
    val percent: Int?,
    val nextEpisode: Episode?
)

@Composable
private fun FloatingMoreInfoButton(
    portrait: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val transparentTabs = LocalTransparentTabs.current
    val glassGlow = LocalGlassGlow.current
    val blurDisabled = LocalPerformanceEffects.current.performanceEffectDisabled(0)
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val expanded = portrait || focused || hovered

    val expandedWidth = maxOf(tokens.fs15 * 4.3f, tokens.u * 1.3f + tokens.fs17 + tokens.fs10 * 5.4f)
    val collapsedWidth = tokens.fs17 + tokens.u * 0.8f
    val pillWidth by animateDpAsState(
        targetValue = if (expanded) expandedWidth else collapsedWidth,
        animationSpec = if (tokens.tim2s == 0) {
            snap()
        } else {
            tween(durationMillis = tokens.tim2s, easing = tokens.easing)
        }
    )
    val pillShape = if (transparentTabs) CircleShape else RoundedCornerShape(tokens.u * 4f)
    val chromeModifier = if (transparentTabs) {
        if (focused) {
            Modifier
                .clip(CircleShape)
                .background(colors.primary1)
                .border(1.5.dp, Color.White, CircleShape)
        } else {
            val glassBase = if (blurDisabled) FloatingPillBgSolid else FloatingPillBg
            Modifier.floatingGlassSurface(
                shape = CircleShape,
                baseColor = if (hovered) FloatingPillFocusBg.compositeOver(glassBase) else glassBase,
                showRim = glassGlow,
                showSheen = glassGlow
            )
        }
    } else {
        val bgColor = when {
            focused -> colors.primary1
            hovered -> colors.primary3
            else -> Color(0xFF333333)
        }
        Modifier
            .clip(pillShape)
            .background(bgColor)
    }

    Row(
        modifier = modifier
            .width(pillWidth)
            .then(chromeModifier)
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .navigationClickable(onClick = onClick)
            .padding(tokens.u * 0.4f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Text(
            text = IconGlyphs.Info,
            fontFamily = LocalIconFont.current,
            color = Color.White,
            fontSize = fsSp(tokens.fs15),
            textAlign = TextAlign.Center,
            modifier = Modifier.width(tokens.fs17)
        )
        if (expanded) {
            Spacer(Modifier.width(tokens.u * 0.35f))
            Text(
                text = "More Info",
                color = Color.White,
                fontSize = fsSp(tokens.fs10),
                lineHeight = fsSp(tokens.fs10) * 1.2f,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DetailPlaybackActions(
    modifier: Modifier,
    isPortrait: Boolean,
    openedFromCard: Boolean,
    firstEpisode: Episode?,
    resumeEpisode: Episode?,
    resumePercent: Int?,
    resumePositionMs: Long,
    nextEpisode: Episode?,
    episodes: List<Episode>,
    episode: Episode?,
    episodeIndex: Int,
    inWatchlist: Boolean,
    inHistory: Boolean,
    isTouch: Boolean,
    navigatorOpen: Boolean,
    onStepEpisode: (Episode) -> Unit,
    onPlay: (Episode, Long?) -> Unit,
    onOpenNavigator: () -> Unit,
    onWatchlistChange: (Boolean) -> Unit,
    onHistoryChange: (Boolean) -> Unit,
    initialFocusRequester: FocusRequester?,
    stepperFocusRequester: FocusRequester
) {
    val tokens = LocalAnimeTvTokens.current
    val rowSpacing = tokens.u * 0.45f
    val resumeLabel = if (openedFromCard && resumeEpisode == null) "Play Episode" else "Resume"
    val watchlistFocusRequester = remember { FocusRequester() }
    var historyFocused by remember { mutableStateOf(false) }

    LaunchedEffect(inHistory, isTouch) {
        if (!inHistory && historyFocused) {
            historyFocused = false
            if (!isTouch) {
                runCatching { watchlistFocusRequester.requestFocus() }
            }
        }
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(rowSpacing, Alignment.Bottom)
    ) {
        DetailPlaybackAction(
            icon = IconGlyphs.Replay,
            title = "Play from Beginning",
            enabled = firstEpisode != null,
            isPortrait = isPortrait,
            focusRequester = initialFocusRequester.takeIf { resumeEpisode == null },
            onClick = { firstEpisode?.let { onPlay(it, null) } }
        )

        DetailPlaybackAction(
            icon = IconGlyphs.Play,
            title = resumeLabel,
            subLabel = resumeEpisode?.let { "EP-${it.number}" },
            progressPercent = resumePercent,
            enabled = resumeEpisode != null,
            isPortrait = isPortrait,
            focusRequester = initialFocusRequester.takeIf { resumeEpisode != null },
            onClick = { resumeEpisode?.let { onPlay(it, resumePositionMs) } }
        )

        DetailPlaybackAction(
            icon = IconGlyphs.NextPlan,
            title = "Play Next",
            subLabel = nextEpisode?.let { "EP-${it.number}" },
            enabled = nextEpisode != null,
            isPortrait = isPortrait,
            onClick = { nextEpisode?.let { onPlay(it, null) } }
        )

        DetailEpisodeStepper(
            episodes = episodes,
            episode = episode,
            episodeIndex = episodeIndex,
            isPortrait = isPortrait,
            isTouch = isTouch,
            navigatorOpen = navigatorOpen,
            stepperFocusRequester = stepperFocusRequester,
            onStepEpisode = onStepEpisode,
            onPlay = { ep -> onPlay(ep, null) },
            onOpenNavigator = onOpenNavigator
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.35f)
        ) {
            DetailWatchlistChip(
                inWatchlist = inWatchlist,
                isPortrait = isPortrait,
                focusRequester = watchlistFocusRequester,
                onClick = { onWatchlistChange(!inWatchlist) },
                modifier = Modifier.weight(1f)
            )
            DetailHistoryChip(
                inHistory = inHistory,
                isPortrait = isPortrait,
                onFocusChange = { historyFocused = it },
                onClick = {
                    if (!isTouch) {
                        runCatching { watchlistFocusRequester.requestFocus() }
                    }
                    onHistoryChange(false)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DetailPlaybackAction(
    icon: String,
    title: String,
    subLabel: String? = null,
    progressPercent: Int? = null,
    enabled: Boolean = true,
    isPortrait: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor = when {
        !enabled -> Color(0xFF252525)
        focused -> colors.primary1
        hovered -> colors.primary2
        else -> Color(0xFF2A2A2A)
    }
    val contentColor = if (enabled) Color.White else Color(0xFF666666)
    val fontSize = fsSp(tokens.fs12)
    val rowHeight = maxOf(tokens.u * if (isPortrait) 3.8f else 3.7f, tokens.fs12 * 1.9f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(tokens.u * 0.5f))
            .background(bgColor)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .onFocusChanged { focused = it.hasFocus }
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .navigationClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = tokens.u * 0.5f),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = icon,
                fontFamily = LocalIconFont.current,
                color = contentColor,
                fontSize = fontSize,
                modifier = Modifier.padding(horizontal = tokens.u * 0.45f)
            )
            Text(
                text = title,
                color = contentColor,
                fontSize = fontSize,
                lineHeight = fontSize * 1.2f,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (enabled && !subLabel.isNullOrBlank()) {
                Text(
                    text = subLabel,
                    color = colors.accent1,
                    fontSize = fsSp(tokens.fs11),
                    lineHeight = fsSp(tokens.fs11) * 1.2f,
                    maxLines = 1,
                    modifier = Modifier.padding(end = tokens.u * 0.3f)
                )
            }
        }

        if (enabled && progressPercent != null && progressPercent > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = tokens.u * 0.28f)
                    .height(tokens.u * 0.36f)
                    .clip(RoundedCornerShape(tokens.u * 0.2f))
                    .background(Color.Black)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressPercent.coerceIn(0, 100) / 100f)
                        .fillMaxHeight()
                        .background(colors.accent1)
                )
            }
        }
    }
}

@Composable
private fun DetailEpisodeStepper(
    episodes: List<Episode>,
    episode: Episode?,
    episodeIndex: Int,
    isPortrait: Boolean,
    isTouch: Boolean,
    navigatorOpen: Boolean,
    stepperFocusRequester: FocusRequester,
    onStepEpisode: (Episode) -> Unit,
    onPlay: (Episode) -> Unit,
    onOpenNavigator: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val playClickSound = LocalNavigationSound.current
    val coroutineScope = rememberCoroutineScope()
    val activeEpisode = episode?.takeIf { episodes.isNotEmpty() }
    val enabled = activeEpisode != null
    val activeIndex = episodeIndex.takeIf { it in episodes.indices }
        ?: activeEpisode?.let { ep -> episodes.indexOfFirst { it.id == ep.id } }
        ?: -1
    val canStepPrev = activeIndex > 0
    val canStepNext = activeIndex in 0 until episodes.lastIndex
    var focused by remember { mutableStateOf(false) }
    var centerHoldJob by remember { mutableStateOf<Job?>(null) }
    var centerHoldTriggered by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val currentEpisodes = rememberUpdatedState(episodes)
    val currentActiveIndex = rememberUpdatedState(activeIndex)
    val currentActiveEpisode = rememberUpdatedState(activeEpisode)
    val currentPlayClickSound = rememberUpdatedState(playClickSound)
    val currentOnStepEpisode = rememberUpdatedState(onStepEpisode)
    val currentOnPlay = rememberUpdatedState(onPlay)
    val currentOnOpenNavigator = rememberUpdatedState(onOpenNavigator)
    fun cancelCenterHold() {
        centerHoldJob?.cancel()
        centerHoldJob = null
        centerHoldTriggered = false
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            cancelCenterHold()
        }
    }
    LaunchedEffect(navigatorOpen) {
        cancelCenterHold()
    }
    DisposableEffect(Unit) {
        onDispose {
            cancelCenterHold()
        }
    }
    val stepEpisodeBy: (Int) -> Unit = { delta ->
        val epList = currentEpisodes.value
        val idx = currentActiveIndex.value
        if (idx in epList.indices) {
            val targetIdx = (idx + delta).coerceIn(0, epList.lastIndex)
            if (targetIdx != idx) {
                currentPlayClickSound.value()
                currentOnStepEpisode.value(epList[targetIdx])
            }
        }
    }

    val bgColor = when {
        !enabled -> Color(0xFF252525)
        focused -> colors.primary1
        hovered -> colors.primary2
        else -> Color(0xFF2A2A2A)
    }

    val rowHeight = maxOf(tokens.u * if (isPortrait) 3.8f else 3.7f, tokens.fs12 * 1.9f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(tokens.u * 0.5f))
            .background(bgColor)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .onPreviewKeyEvent { event ->
                if (!enabled) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> when (event.type) {
                        KeyEventType.KeyDown -> {
                            if (!navigatorOpen &&
                                !event.isRepeatKeyDown() &&
                                centerHoldJob?.isActive != true &&
                                !centerHoldTriggered
                            ) {
                                centerHoldJob = coroutineScope.launch {
                                    delay(450L)
                                    centerHoldJob = null
                                    centerHoldTriggered = true
                                    currentPlayClickSound.value()
                                    currentOnOpenNavigator.value()
                                }
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            val hadPress = centerHoldJob != null || centerHoldTriggered
                            val wasTriggered = centerHoldTriggered
                            cancelCenterHold()
                            if (!navigatorOpen && hadPress && !wasTriggered) {
                                currentPlayClickSound.value()
                                currentActiveEpisode.value?.let(currentOnPlay.value)
                            }
                            true
                        }
                        else -> false
                    }
                    else -> {
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> {
                                stepEpisodeBy(-1)
                                true
                            }
                            Key.DirectionRight -> {
                                stepEpisodeBy(1)
                                true
                            }
                            Key.PageUp, Key.ChannelUp -> {
                                stepEpisodeBy(-10)
                                true
                            }
                            Key.PageDown, Key.ChannelDown -> {
                                stepEpisodeBy(10)
                                true
                            }
                            else -> false
                        }
                    }
                }
            }
            .onFocusChanged {
                focused = it.hasFocus
                if (!it.hasFocus) {
                    cancelCenterHold()
                }
            }
            .focusRequester(stepperFocusRequester)
            .navigationClickable(enabled = enabled) { activeEpisode?.let(onPlay) }
            .padding(horizontal = tokens.u * 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        DetailEpisodeStepIcon(
            glyph = IconGlyphs.Remove,
            enabled = enabled,
            canStep = canStepPrev,
            episodes = episodes,
            isTouch = isTouch,
            tapDelta = -1,
            longDelta = -10,
            onStepBy = stepEpisodeBy
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(
                    if (enabled) {
                        Modifier.pointerInput(enabled, activeEpisode?.id) {
                            detectTapGestures(
                                onTap = {
                                    currentPlayClickSound.value()
                                    currentActiveEpisode.value?.let(currentOnPlay.value)
                                },
                                onLongPress = {
                                    currentPlayClickSound.value()
                                    currentOnOpenNavigator.value()
                                }
                            )
                        }
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (activeEpisode != null) {
                    "Episode ${activeEpisode.number} / ${episodes.size}"
                } else "-",
                color = if (enabled) Color.White else Color(0xFF666666),
                fontSize = fsSp(tokens.fs12),
                lineHeight = fsSp(tokens.fs12) * 1.2f,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        DetailEpisodeStepIcon(
            glyph = IconGlyphs.Add,
            enabled = enabled,
            canStep = canStepNext,
            episodes = episodes,
            isTouch = isTouch,
            tapDelta = 1,
            longDelta = 10,
            onStepBy = stepEpisodeBy
        )
    }
}

@Composable
private fun DetailEpisodeStepIcon(
    glyph: String,
    enabled: Boolean,
    canStep: Boolean,
    episodes: List<Episode>,
    isTouch: Boolean,
    tapDelta: Int,
    longDelta: Int,
    onStepBy: (Int) -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    var pressed by remember { mutableStateOf(false) }
    val currentCanStep = rememberUpdatedState(canStep)
    val currentOnStepBy = rememberUpdatedState(onStepBy)

    Text(
        text = glyph,
        fontFamily = LocalIconFont.current,
        color = when {
            !enabled -> Color(0xFF666666)
            (hovered || pressed) && canStep -> colors.accent1
            else -> Color.White
        },
        fontSize = fsSp(tokens.fs13),
        modifier = Modifier
            .hoverable(interactionSource = hoverSource, enabled = enabled && canStep)
            .then(
                if (enabled) {
                    Modifier.pointerInput(enabled, episodes) {
                        try {
                            detectTapGestures(
                                onPress = {
                                    if (currentCanStep.value) pressed = true
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        pressed = false
                                    }
                                },
                                onLongPress = { currentOnStepBy.value(longDelta) },
                                onTap = { currentOnStepBy.value(tapDelta) }
                            )
                        } finally {
                            pressed = false
                        }
                    }
                } else Modifier
            )
            .padding(
                horizontal = if (isTouch) tokens.u * 0.8f else tokens.u * 0.45f,
                vertical = tokens.u * 0.3f
            )
    )
}

@Composable
private fun DetailWatchlistChip(
    inWatchlist: Boolean,
    isPortrait: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor = when {
        focused -> if (inWatchlist) Color(0xFF880000) else Color(0xFF006600)
        hovered -> colors.primary2
        else -> Color(0xFF2A2A2A)
    }

    val rowHeight = maxOf(tokens.u * if (isPortrait) 3.8f else 3.7f, tokens.fs12 * 1.9f)

    Row(
        modifier = modifier
            .height(rowHeight)
            .clip(RoundedCornerShape(tokens.u * 0.5f))
            .background(bgColor)
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .navigationClickable(onClick = onClick)
            .padding(horizontal = tokens.u * 0.4f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (inWatchlist) IconGlyphs.Close else IconGlyphs.Bookmark,
            fontFamily = LocalIconFont.current,
            color = Color.White,
            fontSize = fsSp(tokens.fs12)
        )
        Spacer(Modifier.width(tokens.u * 0.35f))
        Text(
            text = "Watchlist",
            color = Color.White,
            fontSize = fsSp(tokens.fs12),
            lineHeight = fsSp(tokens.fs12) * 1.2f,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
private fun DetailHistoryChip(
    inHistory: Boolean,
    isPortrait: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {}
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor = when {
        !inHistory -> Color(0xFF252525)
        focused -> Color(0xFF880000)
        hovered -> colors.primary2
        else -> Color(0xFF2A2A2A)
    }
    val fgColor = if (inHistory) Color.White else Color(0xFF666666)
    val rowHeight = maxOf(tokens.u * if (isPortrait) 3.8f else 3.7f, tokens.fs12 * 1.9f)

    Row(
        modifier = modifier
            .height(rowHeight)
            .alpha(if (inHistory) 1f else 0.6f)
            .clip(RoundedCornerShape(tokens.u * 0.5f))
            .background(bgColor)
            .hoverable(interactionSource = interactionSource, enabled = inHistory)
            .onFocusChanged {
                val active = it.hasFocus
                focused = active
                onFocusChange(active)
            }
            .navigationClickable(enabled = inHistory, onClick = onClick)
            .padding(horizontal = tokens.u * 0.4f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = IconGlyphs.Close,
            fontFamily = LocalIconFont.current,
            color = fgColor,
            fontSize = fsSp(tokens.fs12)
        )
        Spacer(Modifier.width(tokens.u * 0.35f))
        Text(
            text = "History",
            color = fgColor,
            fontSize = fsSp(tokens.fs12),
            lineHeight = fsSp(tokens.fs12) * 1.2f,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
private fun DetailInformation(
    modifier: Modifier,
    anime: Anime,
    title: String,
    synopsis: String?,
    isPortrait: Boolean,
    isBigFont: Boolean
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val titleFontSize = fsSp(if (isPortrait) tokens.fs17 else tokens.fs14)
    val bodyFontSize = fsSp(tokens.fs11)
    val rightLabel = remember(anime.duration, anime.format) {
        when {
            !anime.duration.isNullOrBlank() -> "Duration:" to anime.duration
            !anime.format.isNullOrBlank() -> "Type:" to anime.format
            else -> null
        }
    }
    val statusText = remember(anime.status) { anime.status?.takeIf { it.isNotBlank() } ?: "-" }
    val genreText = remember(anime.genres) { anime.genres.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "-" }
    val formattedSynopsis = remember(synopsis) {
        synopsis?.takeIf { it.isNotBlank() }?.let(::displayAnimeSynopsis) ?: " "
    }
    val statusAnnotated = remember(statusText, colors.accent1) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White)) { append("Status: ") }
            withStyle(SpanStyle(color = colors.accent1)) { append(statusText) }
        }
    }
    val rightAnnotated = remember(rightLabel, colors.accent1) {
        rightLabel?.let { (label, value) ->
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White)) { append("$label ") }
                withStyle(SpanStyle(color = colors.accent1)) { append(value) }
            }
        }
    }
    val genreAnnotated = remember(genreText, colors.accent1) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White)) { append("Genre: ") }
            withStyle(SpanStyle(color = colors.accent1)) { append(genreText) }
        }
    }

    val scrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val scrollStepPx = with(density) { (bodyFontSize * 3f).toPx() }
    var infoFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .then(
                if (infoFocused && scrollState.maxValue > 0) {
                    Modifier.border(1.5.dp, colors.accent1)
                } else Modifier
            )
            .onFocusChanged { infoFocused = it.hasFocus }
            .focusProperties { canFocus = scrollState.maxValue > 0 }
            .navigationFocusable(enabled = scrollState.maxValue > 0)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || scrollState.maxValue <= 0) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.DirectionUp -> {
                        if (scrollState.value > 0) {
                            scrollScope.launch { scrollState.animateScrollBy(-scrollStepPx) }
                            true
                        } else false
                    }
                    Key.DirectionDown -> {
                        if (scrollState.value < scrollState.maxValue) {
                            scrollScope.launch { scrollState.animateScrollBy(scrollStepPx) }
                            true
                        } else false
                    }
                    Key.PageUp -> {
                        if (scrollState.value > 0) {
                            scrollScope.launch { scrollState.animateScrollBy(-scrollStepPx * 3f) }
                            true
                        } else false
                    }
                    Key.PageDown -> {
                        if (scrollState.value < scrollState.maxValue) {
                            scrollScope.launch { scrollState.animateScrollBy(scrollStepPx * 3f) }
                            true
                        } else false
                    }
                    else -> false
                }
            }
            .verticalScroll(scrollState)
            .padding(
                start = tokens.u * 1f,
                end = tokens.u * 0.5f,
                top = tokens.u * 0.5f,
                bottom = tokens.u * 0.5f
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                color = colors.accent1,
                fontSize = titleFontSize,
                fontWeight = FontWeight.Normal,
                lineHeight = titleFontSize * (if (isPortrait) 1.3f else 1.2f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = if (isPortrait) {
                    Modifier.fillMaxWidth().padding(
                        end = maxOf(tokens.fs15 * 4.6f, tokens.u * 1.6f + tokens.fs17 + tokens.fs10 * 5.4f)
                    )
                } else {
                    Modifier.fillMaxWidth(0.90f)
                }
            )

            Text(
                text = formattedSynopsis,
                color = Color(0xFFAAAAAA),
                fontSize = bodyFontSize,
                lineHeight = bodyFontSize * (if (isPortrait) 1.5f else 1.2f),
                maxLines = when {
                    isPortrait -> 5
                    isBigFont && tokens.fs14 >= tokens.vw * 1.8f -> 4
                    else -> 5
                },
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = tokens.u * (if (isPortrait) 1f else 0.8f), bottom = tokens.u * (if (isPortrait) 1f else 0.8f))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusAnnotated,
                    fontSize = bodyFontSize,
                    lineHeight = bodyFontSize * 1.4f,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                rightAnnotated?.let { labelText ->
                    Text(
                        text = labelText,
                        fontSize = bodyFontSize,
                        lineHeight = bodyFontSize * 1.4f,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = tokens.u * 1f)
                    )
                }
            }

            Text(
                text = genreAnnotated,
                fontSize = bodyFontSize,
                lineHeight = bodyFontSize * (if (isBigFont && !isPortrait) 1.2f else 1.4f),
                maxLines = if (isBigFont && !isPortrait) 2 else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
