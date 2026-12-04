package com.paregi.animetv.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import com.paregi.animetv.PlatformTrailer
import com.paregi.animetv.rememberPlatformTrailerController
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalAppToast
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalImageCdn
import com.paregi.animetv.core.theme.LocalJapaneseTitles
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.TextSecondary
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.ui.AnimeTvSpinner
import com.paregi.animetv.core.ui.ConfirmDialog
import com.paregi.animetv.core.ui.ListOrderDialog
import com.paregi.animetv.core.ui.ListOrderItem
import com.paregi.animetv.core.ui.ListOrderMode
import com.paregi.animetv.core.ui.displayAnimeSynopsis
import com.paregi.animetv.core.ui.imageCdnUrl
import com.paregi.animetv.domain.AccountProvider
import com.paregi.animetv.domain.AniListAnimeInfo
import com.paregi.animetv.domain.AniListReview
import com.paregi.animetv.domain.AnimeTrackingState
import com.paregi.animetv.domain.ProviderTrackingState
import com.paregi.animetv.navigationClickable
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun AniListInfoDialog(
    modifier: Modifier,
    info: AniListAnimeInfo?,
    loading: Boolean,
    loaded: Boolean,
    error: String?,
    onRetry: () -> Unit,
    tracking: AnimeTrackingState,
    trackingLoading: Boolean,
    trackingBusy: Boolean,
    trackingMessage: String?,
    onTrackingStatusChange: (AccountProvider, String?) -> Unit,
    onConnectAccounts: () -> Unit,
    selectedTrailerId: String?,
    initialFocusRequester: FocusRequester?,
    onPlayTrailer: (String?) -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val toast = LocalAppToast.current
    val japaneseTitles = LocalJapaneseTitles.current
    val textShadowDisabled = LocalPerformanceEffects.current.getOrElse(4) { false }
    val portrait = tokens.portrait
    val isBigFont = if (portrait) tokens.fs10 > tokens.u * 1.25f else tokens.fs10 > tokens.u * 1.05f

    var statusProvider by remember { mutableStateOf<AccountProvider?>(null) }
    var pendingRemovalProvider by remember { mutableStateOf<AccountProvider?>(null) }
    var pendingTrackingToast by remember { mutableStateOf<String?>(null) }
    var sawTrackingBusy by remember { mutableStateOf(false) }
    var trailerState by remember(selectedTrailerId) { mutableStateOf<String?>(null) }
    val trailerController = rememberPlatformTrailerController()
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val platformContext = LocalPlatformContext.current
    val imageCdn = LocalImageCdn.current

    LaunchedEffect(trackingBusy, trackingMessage) {
        if (trackingBusy) {
            sawTrackingBusy = true
        } else if (sawTrackingBusy) {
            sawTrackingBusy = false
            val msg = pendingTrackingToast
            pendingTrackingToast = null
            if (trackingMessage == null && msg != null) {
                toast(msg)
            }
        }
    }

    val titleShadow = if (!textShadowDisabled) Shadow(Color.Black, Offset(0f, 1.5f), 3f) else null

    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(letterSpacing = 0.sp)) {
        Column(
            modifier = modifier
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown ||
                        info == null ||
                        statusProvider != null ||
                        pendingRemovalProvider != null ||
                        scrollState.maxValue <= 0
                    ) {
                        return@onPreviewKeyEvent false
                    }
                    val step = with(density) { (tokens.screenHeight * 0.20f).roundToPx().coerceAtLeast(1) }
                    when (event.key) {
                        Key.DirectionUp -> {
                            coroutineScope.launch { scrollState.animateScrollTo((scrollState.value - step).coerceAtLeast(0)) }
                            true
                        }
                        Key.DirectionDown -> {
                            coroutineScope.launch { scrollState.animateScrollTo((scrollState.value + step).coerceAtMost(scrollState.maxValue)) }
                            true
                        }
                        Key.PageUp -> {
                            coroutineScope.launch { scrollState.animateScrollTo((scrollState.value - step * 2).coerceAtLeast(0)) }
                            true
                        }
                        Key.PageDown -> {
                            coroutineScope.launch { scrollState.animateScrollTo((scrollState.value + step * 2).coerceAtMost(scrollState.maxValue)) }
                            true
                        }
                        else -> false
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0x66080808))
            ) {
                when {
                    loading -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(initialFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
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
                            Text("Loading Data...", color = Color.White, fontSize = fsSp(tokens.fs14))
                        }
                    }
                    info == null -> Column(
                        modifier = Modifier.align(Alignment.Center).padding(tokens.u * 2f),
                        verticalArrangement = Arrangement.spacedBy(tokens.u * 1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        var retryFocused by remember { mutableStateOf(false) }
                        val retryInteraction = remember { MutableInteractionSource() }
                        val retryHovered by retryInteraction.collectIsHoveredAsState()
                        val retryShape = RoundedCornerShape(tokens.u * 0.5f)
                        val retryBg = when {
                            retryFocused -> colors.primary1
                            retryHovered -> colors.primary3
                            else -> Color(0xFF333333)
                        }
                        Text(
                            text = error ?: if (loaded) "Matching AniList Not Found." else "AniList details are unavailable.",
                            color = if (error != null) Color(0xFFFF7A8A) else TextSecondary,
                            fontSize = fsSp(tokens.fs14),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Retry",
                            color = Color.White,
                            fontSize = fsSp(tokens.fs13),
                            modifier = Modifier
                                .clip(retryShape)
                                .background(retryBg)
                                .then(
                                    if (retryFocused) {
                                        Modifier.border((tokens.u * 0.15f).coerceAtLeast(1.dp), Color.White, retryShape)
                                    } else Modifier
                                )
                                .hoverable(retryInteraction)
                                .onFocusChanged { retryFocused = it.hasFocus }
                                .then(initialFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                                .navigationClickable(onClick = onRetry)
                                .padding(horizontal = tokens.u * 1.4f, vertical = tokens.u * 0.5f)
                        )
                    }
                    else -> {
                        val primaryTitle = remember(info, japaneseTitles) {
                            if (japaneseTitles) {
                                info.titleRomaji ?: info.titleEnglish ?: info.titleNative.orEmpty()
                            } else {
                                info.titleEnglish ?: info.titleRomaji ?: info.titleNative.orEmpty()
                            }
                        }
                        val otherTitle = remember(info, japaneseTitles) {
                            if (japaneseTitles) {
                                info.titleEnglish ?: info.titleRomaji
                            } else {
                                info.titleRomaji ?: info.titleEnglish
                            }
                        }
                        val bannerUrl = remember(info.bannerUrl, info.trailerId) {
                            info.bannerUrl?.takeIf { it.isNotBlank() }
                                ?: info.trailerId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                        }
                        val aniListStatusText = remember(tracking.aniList.status) {
                            tracking.aniList.status
                                ?.replace('_', ' ')
                                ?.lowercase()
                                ?.replaceFirstChar { it.uppercase() }
                                ?: "Not on your list"
                        }
                        val formattedSource = remember(info.source) {
                            info.source?.replace('_', ' ')?.takeIf { it.isNotBlank() } ?: "-"
                        }
                        val formattedSeason = remember(info.season) {
                            info.season?.takeIf { it.isNotBlank() } ?: "-"
                        }
                        val genresValue = remember(info.genres) {
                            info.genres.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "-"
                        }
                        val synonymsValue = remember(info.synonyms) {
                            info.synonyms.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: "-"
                        }
                        val studiosValue = remember(info.studios) {
                            info.studios.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: "-"
                        }
                        val displayDescription = remember(info.description) {
                            info.description?.takeIf { it.isNotBlank() }?.let { displayAnimeSynopsis(it, preserveParagraphs = true) }
                        }

                        if (portrait) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                            ) {
                                val activeTrailerId = selectedTrailerId
                                if (activeTrailerId != null) {
                                    key(activeTrailerId) {
                                        PlatformTrailer(
                                            youtubeId = activeTrailerId,
                                            muted = false,
                                            controller = trailerController,
                                            hideUntilPlaying = false,
                                            onPlaybackState = { state -> trailerState = state },
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .zIndex(20f)
                                                .fillMaxWidth()
                                                .height(tokens.vh * 26.8f)
                                        )
                                    }
                                } else if (bannerUrl != null) {
                                    val portraitBannerRequest = remember(platformContext, bannerUrl, imageCdn, tokens.screenWidth, tokens.vh) {
                                        val wPx = with(density) { tokens.screenWidth.roundToPx().coerceIn(1, 1280) }
                                        val hPx = with(density) { (tokens.vh * 26.8f).roundToPx().coerceIn(1, 720) }
                                        ImageRequest.Builder(platformContext)
                                            .data(imageCdnUrl(bannerUrl, imageCdn))
                                            .size(wPx, hPx)
                                            .precision(Precision.INEXACT)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = portraitBannerRequest,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .fillMaxWidth()
                                            .height(tokens.vh * 26.8f)
                                            .background(Color.Black)
                                            .alpha(0.35f)
                                    )
                                }
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = Color.Black,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .zIndex(21f)
                                        .padding(top = tokens.vh * 26.8f)
                                )

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(tokens.vh * 1.5f)
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        val portraitCoverRequest = remember(platformContext, info.coverUrl, imageCdn, tokens.vh) {
                                            val wPx = with(density) { (tokens.vh * 16f).roundToPx().coerceAtLeast(1) }
                                            val hPx = with(density) { (tokens.vh * 22f).roundToPx().coerceAtLeast(1) }
                                            ImageRequest.Builder(platformContext)
                                                .data(imageCdnUrl(info.coverUrl, imageCdn))
                                                .size(wPx, hPx)
                                                .precision(Precision.INEXACT)
                                                .build()
                                        }
                                        AsyncImage(
                                            model = portraitCoverRequest,
                                            contentDescription = primaryTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(tokens.vh * 16f)
                                                .height(tokens.vh * 22f)
                                                .clip(RoundedCornerShape(tokens.vh * 0.8f))
                                                .border(tokens.vw * 0.2f, Color.White, RoundedCornerShape(tokens.vh * 0.8f))
                                                .background(Color.Black)
                                        )
                                        Text(
                                            text = primaryTitle,
                                            color = Color.White,
                                            fontSize = fsSp(tokens.fs22),
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = fsSp(tokens.fs22) * 1.15f,
                                            style = LocalTextStyle.current.copy(shadow = titleShadow),
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = tokens.vh * 17.5f, top = tokens.vh * 1.5f)
                                        )
                                    }

                                    Spacer(Modifier.height(tokens.vh * 3.5f))

                                    AniListKeyValCell(
                                        icon = IconGlyphs.Interests,
                                        label = "Genres",
                                        value = genresValue,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(Modifier.fillMaxWidth()) {
                                        AniListKeyValCell(
                                            icon = IconGlyphs.CalendarClock,
                                            label = "Start Date",
                                            value = info.startDate ?: "-",
                                            modifier = Modifier.weight(1f)
                                        )
                                        AniListKeyValCell(
                                            icon = IconGlyphs.EventAvailable,
                                            label = "End Date",
                                            value = info.endDate ?: "-",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth()) {
                                        AniListKeyValCell(
                                            icon = IconGlyphs.MenuBook,
                                            label = "Source",
                                            value = formattedSource,
                                            modifier = Modifier.weight(1f)
                                        )
                                        AniListKeyValCell(
                                            icon = IconGlyphs.CaptivePortal,
                                            label = "Country",
                                            value = info.countryOfOrigin ?: "-",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth()) {
                                        AniListKeyValCell(
                                            icon = IconGlyphs.Routine,
                                            label = "Season",
                                            value = formattedSeason,
                                            modifier = Modifier.weight(1f)
                                        )
                                        AniListKeyValCell(
                                            icon = IconGlyphs.Schedule,
                                            label = "Year",
                                            value = info.year?.toString() ?: "-",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    AniListInfoboxRow(info = info, textShadow = titleShadow)

                                    info.description?.takeIf { it.isNotBlank() }?.let { _ ->
                                        Text(
                                            text = displayDescription.orEmpty(),
                                            color = Color.White,
                                            fontSize = fsSp(tokens.fs13),
                                            lineHeight = fsSp(tokens.fs13) * 1.2f,
                                            modifier = Modifier.padding(tokens.vh * 0.5f)
                                        )
                                    }

                                    Spacer(Modifier.height(tokens.vw * 2f))

                                    AniListMetricsAndDetails(
                                        info = info,
                                        otherTitle = otherTitle,
                                        synonymsValue = synonymsValue,
                                        studiosValue = studiosValue
                                    )

                                    AniListReviewsBlock(reviews = info.reviews)
                                }
                            }
                        } else {
                            val mediaWidth = if (isBigFont) tokens.vw * 50f else tokens.vw * 42f
                            val trailerHeight = if (isBigFont) tokens.vw * 28f else tokens.vw * 22f
                            val bannerHeight = tokens.vw * 22f

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(tokens.vw * 1.5f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(tokens.vw * 2f),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.width(tokens.vw * 16f)) {
                                        val coverRequest = remember(platformContext, info.coverUrl, imageCdn, tokens.vw) {
                                            val wPx = with(density) { (tokens.vw * 16f).roundToPx().coerceAtLeast(1) }
                                            val hPx = with(density) { (tokens.vw * 22f).roundToPx().coerceAtLeast(1) }
                                            ImageRequest.Builder(platformContext)
                                                .data(imageCdnUrl(info.coverUrl, imageCdn))
                                                .size(wPx, hPx)
                                                .precision(Precision.INEXACT)
                                                .build()
                                        }
                                        AsyncImage(
                                            model = coverRequest,
                                            contentDescription = primaryTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(tokens.vw * 16f)
                                                .height(tokens.vw * 22f)
                                                .clip(RoundedCornerShape(tokens.vw * 0.8f))
                                                .background(Color.Black)
                                        )
                                        Spacer(Modifier.height(tokens.vw * 1f))
                                        Text(
                                            text = aniListStatusText,
                                            color = Color.White,
                                            fontSize = fsSp(tokens.fs13),
                                            lineHeight = fsSp(tokens.fs13) * 1.6f,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(tokens.vw * 0.5f))
                                                .background(Color(0x66282828))
                                                .padding(horizontal = tokens.vw * 0.8f, vertical = tokens.vw * 0.25f)
                                        )
                                        Spacer(Modifier.height(tokens.vw * 1f))
                                        AniListKeyValCell(IconGlyphs.Interests, "Genres", genresValue, Modifier.fillMaxWidth())
                                        AniListKeyValCell(IconGlyphs.CalendarClock, "Start Date", info.startDate ?: "-", Modifier.fillMaxWidth())
                                        AniListKeyValCell(IconGlyphs.EventAvailable, "End Date", info.endDate ?: "-", Modifier.fillMaxWidth())
                                        AniListKeyValCell(IconGlyphs.MenuBook, "Source", formattedSource, Modifier.fillMaxWidth())
                                        AniListKeyValCell(IconGlyphs.CaptivePortal, "Country", info.countryOfOrigin ?: "-", Modifier.fillMaxWidth())
                                        AniListKeyValCell(IconGlyphs.Routine, "Season", formattedSeason, Modifier.fillMaxWidth())
                                        AniListKeyValCell(IconGlyphs.Schedule, "Year", info.year?.toString() ?: "-", Modifier.fillMaxWidth())
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        val activeTrailerId = selectedTrailerId
                                        if (activeTrailerId != null) {
                                            Box(
                                                modifier = Modifier
                                                    .width(mediaWidth)
                                                    .height(trailerHeight)
                                                    .clip(RoundedCornerShape(tokens.vw * 0.8f))
                                                    .background(Color.Black)
                                            ) {
                                                key(activeTrailerId) {
                                                    PlatformTrailer(
                                                        youtubeId = activeTrailerId,
                                                        muted = false,
                                                        controller = trailerController,
                                                        hideUntilPlaying = false,
                                                        onPlaybackState = { state -> trailerState = state },
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(tokens.vw * 1f))
                                        } else if (bannerUrl != null) {
                                            val bannerRequest = remember(platformContext, bannerUrl, imageCdn, mediaWidth, bannerHeight) {
                                                val wPx = with(density) { mediaWidth.roundToPx().coerceIn(1, 1920) }
                                                val hPx = with(density) { bannerHeight.roundToPx().coerceIn(1, 1080) }
                                                ImageRequest.Builder(platformContext)
                                                    .data(imageCdnUrl(bannerUrl, imageCdn))
                                                    .size(wPx, hPx)
                                                    .precision(Precision.INEXACT)
                                                    .build()
                                            }
                                            AsyncImage(
                                                model = bannerRequest,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .width(mediaWidth)
                                                    .height(bannerHeight)
                                                    .clip(RoundedCornerShape(tokens.vw * 0.8f))
                                                    .background(Color.Black)
                                            )
                                            Spacer(Modifier.height(tokens.vw * 1f))
                                        }

                                        Text(
                                            text = primaryTitle,
                                            color = colors.accent1,
                                            fontSize = fsSp(tokens.fs22),
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = fsSp(tokens.fs22) * 1.15f,
                                            modifier = Modifier.padding(bottom = tokens.vw * 0.8f)
                                        )

                                        AniListInfoboxRow(info = info, textShadow = null)

                                        info.description?.takeIf { it.isNotBlank() }?.let { _ ->
                                            Text(
                                                text = displayDescription.orEmpty(),
                                                color = Color.White,
                                                fontSize = fsSp(tokens.fs13),
                                                lineHeight = fsSp(tokens.fs13) * 1.25f,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = tokens.vw * 5f)
                                                    .padding(bottom = tokens.vw * 0.5f)
                                            )
                                        }

                                        Spacer(Modifier.height(tokens.vw * 1.5f))

                                        AniListMetricsAndDetails(
                                            info = info,
                                            otherTitle = otherTitle,
                                            synonymsValue = synonymsValue,
                                            studiosValue = studiosValue
                                        )

                                        Spacer(Modifier.height(tokens.vw * 1.5f))

                                        AniListReviewsBlock(reviews = info.reviews)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = (tokens.u * 0.1f).coerceAtLeast(1.dp),
                color = Color(0x1AFFFFFF)
            )

            trackingMessage?.let { message ->
                Text(
                    text = message,
                    color = Color(0xFFFF7A8A),
                    fontSize = fsSp(tokens.fs11),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.u * 1f, vertical = tokens.u * 0.25f)
                )
            }

            if (info != null) {
                var selectedToolIdx by remember(info.id) { mutableStateOf(0) }
                val hasTrailer = info.trailerId != null
                val aniListButtonIndex = if (hasTrailer) 1 else 0
                val malButtonIndex = aniListButtonIndex + 1

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.u * 0.6f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    info.trailerId?.let { trailerId ->
                        val (trailerIcon, trailerLabel) = when {
                            selectedTrailerId == null -> IconGlyphs.Play to if (portrait) "Trailer" else "Play Trailer"
                            trailerState == "yt-error" -> IconGlyphs.Close to if (portrait) "Close" else "Close Trailer"
                            trailerState == "yt-play" -> IconGlyphs.Pause to if (portrait) "Pause" else "Pause Trailer"
                            else -> IconGlyphs.Play to if (portrait) "Trailer" else "Play Trailer"
                        }
                        AniListToolButton(
                            icon = trailerIcon,
                            text = trailerLabel,
                            selected = tokens.isTouch && selectedToolIdx == 0,
                            focusRequester = initialFocusRequester,
                            onClick = {
                                selectedToolIdx = 0
                                when {
                                    selectedTrailerId == null -> {
                                        trailerState = null
                                        onPlayTrailer(trailerId)
                                    }
                                    trailerState == "yt-error" -> {
                                        trailerState = null
                                        onPlayTrailer(null)
                                    }
                                    else -> {
                                        trailerController.toggle()
                                    }
                                }
                            }
                        )
                        Spacer(Modifier.width(tokens.u * 0.5f))
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.5f, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AniListToolButton(
                            icon = if (tracking.aniList.isTracked) IconGlyphs.Bookmark else IconGlyphs.BookmarkAdd,
                            text = aniListButtonLabel(tracking.aniList, trackingLoading, trackingBusy, portrait),
                            selected = tokens.isTouch && selectedToolIdx == aniListButtonIndex,
                            focusRequester = initialFocusRequester.takeIf { info.trailerId == null },
                            modifier = Modifier.weight(1f, fill = false),
                            onClick = {
                                selectedToolIdx = aniListButtonIndex
                                when {
                                    trackingLoading || trackingBusy -> Unit
                                    !tracking.aniList.connected -> toast("Please login to AniList first...")
                                    tracking.aniList.mediaId == null -> toast("AniList entry unavailable")
                                    else -> statusProvider = AccountProvider.ANILIST
                                }
                            }
                        )

                        AniListToolButton(
                            icon = if (tracking.mal.isTracked) IconGlyphs.Bookmark else IconGlyphs.BookmarkAdd,
                            text = malButtonLabel(tracking.mal, trackingLoading, trackingBusy, portrait),
                            selected = tokens.isTouch && selectedToolIdx == malButtonIndex,
                            modifier = Modifier.weight(1f, fill = false),
                            onClick = {
                                selectedToolIdx = malButtonIndex
                                when {
                                    trackingLoading || trackingBusy -> Unit
                                    !tracking.mal.connected -> toast("Please login to MAL first...")
                                    tracking.mal.mediaId == null -> toast("MAL entry unavailable")
                                    else -> statusProvider = AccountProvider.MAL
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    statusProvider?.let { provider ->
        val providerName = if (provider == AccountProvider.ANILIST) "AniList" else "MAL"
        val state = if (provider == AccountProvider.ANILIST) tracking.aniList else tracking.mal
        val statusOptions = if (provider == AccountProvider.ANILIST) ANILIST_STATUS_OPTIONS else MAL_STATUS_OPTIONS
        val selectedIndex = remember(statusOptions, state.status) {
            statusOptions.indexOfFirst { it.first.equals(state.status, ignoreCase = true) }
        }
        val currentLabel = statusOptions.getOrNull(selectedIndex)?.second
        val dialogItems = remember(statusOptions, state.status, state.isTracked, currentLabel) {
            buildList {
                statusOptions.forEach { (status, label) ->
                    add(
                        ListOrderItem(
                            id = status,
                            title = "Add to $label",
                            selected = status.equals(state.status, ignoreCase = true)
                        )
                    )
                }
                if (state.isTracked && currentLabel != null) {
                    add(
                        ListOrderItem(
                            id = "__remove__",
                            title = "Remove from $currentLabel",
                            icon = IconGlyphs.DeleteForever
                        )
                    )
                }
            }
        }

        ListOrderDialog(
            title = providerName,
            items = dialogItems,
            mode = ListOrderMode.LIST,
            initialSelectedIndex = selectedIndex.coerceAtLeast(0),
            onDismiss = { statusProvider = null },
            onSelect = { _, item ->
                statusProvider = null
                if (item.id == "__remove__") {
                    pendingRemovalProvider = provider
                } else {
                    val label = statusOptions.firstOrNull { it.first == item.id }?.second ?: item.id
                    pendingTrackingToast = "Saved to $providerName $label"
                    sawTrackingBusy = trackingBusy
                    onTrackingStatusChange(provider, item.id)
                }
            }
        )
    }

    pendingRemovalProvider?.let { provider ->
        val providerName = if (provider == AccountProvider.ANILIST) "AniList" else "MAL"
        ConfirmDialog(
            title = "Remove from $providerName",
            message = "Are you sure you want to remove it from $providerName?",
            onConfirm = {
                pendingRemovalProvider = null
                pendingTrackingToast = "Deleted from $providerName..."
                sawTrackingBusy = trackingBusy
                onTrackingStatusChange(provider, null)
            },
            onDismiss = { pendingRemovalProvider = null }
        )
    }
}

private val ANILIST_STATUS_OPTIONS = listOf(
    "CURRENT" to "Current",
    "PLANNING" to "Planning",
    "COMPLETED" to "Completed",
    "DROPPED" to "Dropped",
    "PAUSED" to "Paused",
    "REPEATING" to "Repeating"
)

private val MAL_STATUS_OPTIONS = listOf(
    "watching" to "Watching",
    "completed" to "Completed",
    "on_hold" to "On Hold",
    "dropped" to "Dropped",
    "plan_to_watch" to "Plan to Watch"
)

private sealed interface InfoboxChip {
    data class Score(val value: Int) : InfoboxChip
    data object Adult : InfoboxChip
    data class Label(val text: String, val color: Color) : InfoboxChip
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AniListInfoboxRow(info: AniListAnimeInfo, textShadow: Shadow?) {
    val tokens = LocalAnimeTvTokens.current
    val items = remember(info) {
        buildList {
            info.score?.let { add(InfoboxChip.Score(it)) }
            if (info.adult) add(InfoboxChip.Adult)
            val fmtYear = listOfNotNull(
                info.format?.replace("TV_SHORT", "TV")?.takeIf { it.isNotBlank() },
                info.year?.toString()
            ).joinToString(" · ")
            if (fmtYear.isNotBlank()) add(InfoboxChip.Label(fmtYear, Color.White.copy(alpha = 0.7f)))
            info.status?.takeIf { it.isNotBlank() }?.let { st ->
                add(InfoboxChip.Label(st.replace('_', ' '), Color(0xFF11AA11)))
            }
            info.durationMinutes?.let { dur ->
                add(InfoboxChip.Label("$dur min", Color(0xFF66BBDD)))
            }
            val airedEp = info.nextAiringEpisode?.minus(1)?.takeIf { it > 0 }
            val episodeText = when {
                airedEp != null && info.episodeCount != null -> "$airedEp of ${info.episodeCount} Episodes"
                airedEp != null -> "$airedEp Episodes"
                info.episodeCount != null -> "${info.episodeCount} Episodes"
                else -> null
            }
            episodeText?.let { epTxt -> add(InfoboxChip.Label(epTxt, Color.White.copy(alpha = 0.9f))) }
        }
    }

    if (items.isNotEmpty()) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = if (tokens.portrait) tokens.vh * 0.7f else tokens.vw * 0.5f,
                    bottom = if (tokens.portrait) tokens.vh * 0.9f else tokens.vw * 1.5f
                ),
            verticalArrangement = Arrangement.spacedBy(tokens.u * 0.35f)
        ) {
            items.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = tokens.u * 0.8f)
                                .width((tokens.u * 0.1f).coerceAtLeast(1.dp))
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.2f))
                        )
                    }
                    when (item) {
                        is InfoboxChip.Score -> {
                            Box {
                                Text(
                                    text = "★★★★★",
                                    color = Color.White.copy(alpha = 0.25f),
                                    fontSize = fsSp(tokens.fs11),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = "★★★★★",
                                    color = Color(0xFFFFD76A),
                                    fontSize = fsSp(tokens.fs11),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.drawWithContent {
                                        clipRect(right = size.width * (item.value.coerceIn(0, 100) / 100f)) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                )
                            }
                        }
                        InfoboxChip.Adult -> {
                            Text(
                                text = "18+",
                                color = Color(0xFFFF3333),
                                fontSize = fsSp(tokens.fs13),
                                style = LocalTextStyle.current.copy(shadow = textShadow)
                            )
                        }
                        is InfoboxChip.Label -> {
                            Text(
                                text = item.text,
                                color = item.color,
                                fontSize = fsSp(tokens.fs13),
                                style = LocalTextStyle.current.copy(shadow = textShadow)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AniListMetricsAndDetails(
    info: AniListAnimeInfo,
    otherTitle: String?,
    synonymsValue: String,
    studiosValue: String
) {
    val portrait = LocalAnimeTvTokens.current.portrait

    Column(modifier = Modifier.fillMaxWidth()) {
        if (portrait) {
            Row(Modifier.fillMaxWidth()) {
                AniListKeyValCell(
                    icon = IconGlyphs.Star,
                    label = "Score",
                    value = "${info.score ?: "-"}\u00A0/\u00A0100",
                    modifier = Modifier.weight(1f)
                )
                AniListKeyValCell(
                    icon = IconGlyphs.Celebration,
                    label = "Popularity",
                    value = info.popularity?.toString() ?: "-",
                    modifier = Modifier.weight(1f)
                )
            }
            Row(Modifier.fillMaxWidth()) {
                AniListKeyValCell(
                    icon = IconGlyphs.Favorite,
                    label = "Favorites",
                    value = info.favourites?.toString() ?: "-",
                    modifier = Modifier.weight(1f)
                )
                AniListKeyValCell(
                    icon = IconGlyphs.TrendingUp,
                    label = "Trend",
                    value = info.trending?.toString() ?: "-",
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Row(Modifier.fillMaxWidth()) {
                AniListKeyValCell(
                    icon = IconGlyphs.Star,
                    label = "Score",
                    value = "${info.score ?: "-"}\u00A0/\u00A0100",
                    modifier = Modifier.weight(1f)
                )
                AniListKeyValCell(
                    icon = IconGlyphs.Celebration,
                    label = "Popularity",
                    value = info.popularity?.toString() ?: "-",
                    modifier = Modifier.weight(1f)
                )
                AniListKeyValCell(
                    icon = IconGlyphs.Favorite,
                    label = "Favorites",
                    value = info.favourites?.toString() ?: "-",
                    modifier = Modifier.weight(1f)
                )
                AniListKeyValCell(
                    icon = IconGlyphs.TrendingUp,
                    label = "Trend",
                    value = info.trending?.toString() ?: "-",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        AniListKeyValCell(
            icon = IconGlyphs.ShoppingMode,
            label = "Other Name",
            value = otherTitle?.takeIf { it.isNotBlank() } ?: "-",
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth()) {
            AniListKeyValCell(
                icon = IconGlyphs.Package,
                label = "Synonyms",
                value = synonymsValue,
                modifier = Modifier.weight(1f)
            )
            AniListKeyValCell(
                icon = IconGlyphs.SourceEnvironment,
                label = "Studios",
                value = studiosValue,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AniListKeyValCell(
    icon: String,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val padUnit = if (tokens.portrait) tokens.u else tokens.vw

    Column(modifier = modifier) {
        HorizontalDivider(
            thickness = (tokens.u * 0.1f).coerceAtLeast(1.dp),
            color = Color(0xFF222222)
        )
        Column(
            modifier = Modifier.padding(top = padUnit * 0.5f, bottom = padUnit * 0.5f, start = padUnit * 0.5f)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = icon,
                    fontFamily = LocalIconFont.current,
                    color = Color(0xFF999999),
                    fontSize = fsSp(tokens.fs12),
                    modifier = Modifier.padding(end = padUnit * 0.6f)
                )
                Text(
                    text = label,
                    color = Color(0xFF999999),
                    fontSize = fsSp(tokens.fs12),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                color = colors.accent1,
                fontSize = fsSp(tokens.fs13),
                lineHeight = fsSp(tokens.fs13) * 1.25f,
                modifier = Modifier.padding(
                    horizontal = padUnit * 1f,
                    vertical = padUnit * 0.1f
                )
            )
        }
    }
}

private val ReviewWhitespaceRegex = Regex("\\s+")

private data class NormalizedReviewEntry(
    val summary: String,
    val score: Int?
)

@Composable
private fun AniListReviewsBlock(reviews: List<AniListReview>) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current

    if (reviews.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(tokens.u * 2f),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No review available...",
                color = Color(0xFF777777),
                fontSize = fsSp(tokens.fs14)
            )
        }
    } else {
        val density = LocalDensity.current
        val textStyle = LocalTextStyle.current
        val textMeasurer = rememberTextMeasurer()
        val scoreFontSize = fsSp(tokens.fs13)
        val suffixFontSize = fsSp(tokens.fs7)
        val badgeHorizontalPadding = tokens.u * 0.5f
        val badgeVerticalPadding = tokens.u * 0.15f
        fun buildScoreLabel(value: String) = buildAnnotatedString {
            withStyle(SpanStyle(fontSize = scoreFontSize, fontWeight = FontWeight.Bold)) {
                append(value)
            }
            withStyle(SpanStyle(fontSize = suffixFontSize, fontWeight = FontWeight.Bold)) {
                append("/100")
            }
        }
        val normalizedReviews = remember(reviews) {
            reviews.map { review ->
                NormalizedReviewEntry(
                    summary = review.summary.replace(ReviewWhitespaceRegex, " ").trim(),
                    score = review.score
                )
            }
        }
        val badgeMinWidth = remember(
            scoreFontSize,
            suffixFontSize,
            badgeHorizontalPadding,
            textStyle,
            density,
            textMeasurer
        ) {
            val maxScoreWidthPx = textMeasurer.measure(
                text = buildScoreLabel("100"),
                style = textStyle.copy(fontSize = scoreFontSize, lineHeight = scoreFontSize * 1.2f),
                maxLines = 1,
                softWrap = false
            ).size.width
            val horizontalPaddingPx = with(density) { badgeHorizontalPadding.roundToPx() }
            val measuredBadgeDp = with(density) { (maxScoreWidthPx + horizontalPaddingPx * 2).toDp() }
            maxOf(tokens.u * 4.8f, measuredBadgeDp)
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(tokens.u * 0.3f)
        ) {
            Text(
                text = "Reviews",
                color = colors.primary3,
                fontSize = fsSp(tokens.fs17),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = tokens.u * 0.2f)
            )
            normalizedReviews.forEach { review ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = tokens.u * 0.8f, bottom = tokens.u * 0.3f),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "•",
                        color = Color.White,
                        fontSize = scoreFontSize,
                        lineHeight = scoreFontSize * 1.4f,
                        modifier = Modifier
                            .padding(end = tokens.u * 0.6f)
                            .alignByBaseline()
                    )
                    Text(
                        text = review.summary,
                        color = Color.White,
                        fontSize = scoreFontSize,
                        lineHeight = scoreFontSize * 1.4f,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline()
                    )
                    review.score?.let { score ->
                        val scoreLabel = remember(score, scoreFontSize, suffixFontSize) {
                            buildScoreLabel(score.toString())
                        }
                        Spacer(Modifier.width(tokens.u * 1f))
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = badgeMinWidth)
                                .clip(RoundedCornerShape(tokens.u * 0.4f))
                                .background(Color(0xFF008800))
                                .padding(horizontal = badgeHorizontalPadding, vertical = badgeVerticalPadding),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = scoreLabel,
                                color = Color.White,
                                fontSize = scoreFontSize,
                                lineHeight = scoreFontSize * 1.2f,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AniListToolButton(
    text: String,
    icon: String? = null,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bg = when {
        focused || selected -> colors.primary1
        hovered -> colors.primary3
        else -> Color.Transparent
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(tokens.u * 0.5f))
            .background(bg)
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .navigationClickable(onClick = onClick)
            .padding(
                start = if (tokens.portrait) tokens.vh * 0.6f else tokens.vw * 1f,
                end = if (tokens.portrait) tokens.vh * 0.6f else tokens.vw * 1.5f,
                top = tokens.u * 0.05f,
                bottom = tokens.u * 0.05f
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Text(
                text = icon,
                fontFamily = LocalIconFont.current,
                color = Color.White,
                fontSize = fsSp(tokens.fs14)
            )
            Spacer(Modifier.width(if (tokens.portrait) tokens.vh * 0.25f else tokens.vw * 0.4f))
        }
        Text(
            text = text,
            color = Color.White,
            fontSize = fsSp(tokens.fs13),
            lineHeight = fsSp(tokens.fs13) * 1.6f,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

private fun aniListButtonLabel(
    state: ProviderTrackingState,
    loading: Boolean,
    busy: Boolean,
    portrait: Boolean
): String = when {
    loading || busy -> if (portrait) "AniList" else "AniList..."
    state.isTracked -> {
        val status = state.status?.replace('_', ' ')?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Current"
        if (portrait) status else "AniList $status"
    }
    else -> if (portrait) "AniList" else "Add to AniList"
}

private fun malButtonLabel(
    state: ProviderTrackingState,
    loading: Boolean,
    busy: Boolean,
    portrait: Boolean
): String = when {
    loading || busy -> if (portrait) "MAL" else "MAL..."
    state.isTracked -> {
        val status = state.status?.replace('_', ' ')?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Watching"
        "MAL $status"
    }
    else -> if (portrait) "MAL" else "Add to MAL"
}
