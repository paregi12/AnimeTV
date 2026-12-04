package com.paregi.animetv.features.home

import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.PlatformTrailer
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalImageCdn
import com.paregi.animetv.core.theme.LocalJapaneseTitles
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.ui.displayAnimeTitle
import com.paregi.animetv.core.ui.formatAnimeDuration
import com.paregi.animetv.core.ui.imageCdnUrl
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.displayRPlusRating
import com.paregi.animetv.domain.normalizeAgeRating
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.platformCurrentTimeMillis
import com.paregi.animetv.platformIsLowRamDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val HERO_BACKGROUND_PARALLAX = 0.055f
private const val HERO_BACKGROUND_SCALE = 1.14f
private const val HERO_CONTENT_PARALLAX = 0.18f
private const val HERO_SCROLL_PARALLAX = 0.3f
private const val HERO_SCROLL_DOWN_SCALE_MULTIPLIER = 0.0001f
private const val HERO_SCROLL_UP_SCALE_MULTIPLIER = 0.002f
private const val HERO_SCROLL_MAX_SCALE = 1.3f
private const val HERO_SWIPE_THRESHOLD_FRACTION = 0.16f
private const val HERO_SWIPE_VELOCITY_THRESHOLD = 300f
private const val HERO_AUTO_SCROLL_INTERVAL_MS = 8_000L
private const val HERO_TOUCH_COOLDOWN_MS = 5_000L

private val HeroShape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
private val HeroMetaBadgeShape = RoundedCornerShape(6.dp)
private val HeroWatchNowShape = RoundedCornerShape(40.dp)
private val HeroScoreYellow = Color(0xFFF5C518)

@Composable
internal fun HomeHeroSection(
    items: List<Anime>,
    listState: LazyListState,
    heroHeight: Dp,
    trailerMode: Int,
    wallpaperActive: Boolean,
    isActiveSection: Boolean,
    heroFocusRequester: FocusRequester,
    onFocusFirstShelf: () -> Boolean,
    onNavigateUpToHeader: (() -> Unit)?,
    onResetScrollOffset: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onAnimeSelected: (Anime) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    val tokens = LocalAnimeTvTokens.current
    val density = LocalDensity.current
    val platformContext = LocalPlatformContext.current
    val imageCdn = LocalImageCdn.current
    val japaneseTitles = LocalJapaneseTitles.current
    val performanceEffects = LocalPerformanceEffects.current
    val playClickSound = LocalNavigationSound.current

    val portrait = tokens.portrait
    val maskEnabled = !performanceEffects.performanceEffectDisabled(3)
    val textShadowDisabled = performanceEffects.performanceEffectDisabled(4)
    val useAlphaMask = wallpaperActive && maskEnabled
    val isLowRam = platformIsLowRamDevice()
    val allowTrailer = !portrait && trailerMode > 0 && !(isLowRam && trailerMode == 1)

    val pagerState = key(items.size) {
        rememberPagerState(
            initialPage = if (items.size > 1) {
                Int.MAX_VALUE / 2 - (Int.MAX_VALUE / 2) % items.size
            } else {
                0
            },
            pageCount = { if (items.size > 1) Int.MAX_VALUE else 1 }
        )
    }
    val coroutineScope = rememberCoroutineScope()
    val autoScrollPage = pagerState.settledPage

    var featuredFocused by remember { mutableStateOf(false) }
    var lastHeroTouchMs by remember { mutableStateOf(0L) }
    var keyTargetPage by remember(pagerState) { mutableStateOf<Int?>(null) }
    val loadedHeroUrls = remember { HashSet<String>() }

    LaunchedEffect(pagerState) {
        pagerState.scrollToPage(pagerState.currentPage)
    }

    LaunchedEffect(pagerState, isActiveSection) {
        if (!isActiveSection) {
            keyTargetPage = null
            pagerState.stopScroll(MutatePriority.PreventUserInput)
            pagerState.scrollToPage(pagerState.currentPage)
        }
    }

    LaunchedEffect(autoScrollPage, items.size, isActiveSection, featuredFocused, pagerState) {
        if (!isActiveSection || items.size <= 1 || featuredFocused) return@LaunchedEffect
        delay(HERO_AUTO_SCROLL_INTERVAL_MS)
        while (true) {
            val elapsedSinceTouch = platformCurrentTimeMillis() - lastHeroTouchMs
            if (pagerState.isScrollInProgress) {
                delay(100L)
            } else if (elapsedSinceTouch < HERO_TOUCH_COOLDOWN_MS) {
                delay((HERO_TOUCH_COOLDOWN_MS - elapsedSinceTouch).coerceAtLeast(100L))
            } else {
                break
            }
        }
        val nextPage = (pagerState.currentPage + 1).coerceAtMost(pagerState.pageCount - 1)
        if (nextPage != pagerState.currentPage) {
            pagerState.animateScrollToPage(nextPage)
        }
    }

    val activeItemIndex by remember(pagerState, items.size) {
        derivedStateOf { pagerState.currentPage % items.size }
    }
    val visiblePages by remember(pagerState, items.size) {
        derivedStateOf {
            val cur = pagerState.currentPage
            val frac = pagerState.currentPageOffsetFraction
            val neighbor = when {
                items.size <= 1 || abs(frac) <= 0.001f -> null
                frac > 0f -> (cur + 1).takeIf { it < pagerState.pageCount }
                else -> (cur - 1).takeIf { it >= 0 }
            }
            listOfNotNull(neighbor, cur)
        }
    }
    val currentItem = items[activeItemIndex]

    var mountTrailer by remember { mutableStateOf(false) }
    var ytPlaying by remember { mutableStateOf(false) }

    LaunchedEffect(featuredFocused, currentItem.id, currentItem.trailerId, allowTrailer, isActiveSection) {
        ytPlaying = false
        mountTrailer = false
        if (allowTrailer && !currentItem.trailerId.isNullOrEmpty() && isActiveSection && featuredFocused) {
            delay(600)
            mountTrailer = true
        }
    }

    val trailerCrossfadeAlpha by animateFloatAsState(
        targetValue = if (ytPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = tokens.tim10s, easing = tokens.easing)
    )

    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    var btnPressed by remember { mutableStateOf(false) }
    val heroActive = featuredFocused || hovered

    val latestCurrentItem = rememberUpdatedState(currentItem)
    val latestOnFocusChanged = rememberUpdatedState(onFocusChanged)
    val latestOnAnimeSelected = rememberUpdatedState(onAnimeSelected)
    val latestOnFocusFirstShelf = rememberUpdatedState(onFocusFirstShelf)
    val latestOnNavigateUpToHeader = rememberUpdatedState(onNavigateUpToHeader)
    val latestOnResetScrollOffset = rememberUpdatedState(onResetScrollOffset)

    val titleShadow = remember(textShadowDisabled, density, tokens.u) {
        if (!textShadowDisabled) {
            val offsetPx = with(density) { (tokens.u * 0.2f).toPx() }
            Shadow(Color.Black, Offset(0f, offsetPx), offsetPx)
        } else null
    }
    val metaShadow = remember(textShadowDisabled, density, tokens.u) {
        if (!textShadowDisabled) {
            val offsetPx = with(density) { (tokens.u * 0.1f).toPx() }
            val blurPx = with(density) { (tokens.u * 0.2f).toPx() }
            Shadow(Color.Black.copy(alpha = 0.8f), Offset(offsetPx, offsetPx), blurPx)
        } else null
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight)
            .clip(HeroShape)
            .then(if (useAlphaMask) Modifier else Modifier.background(Color.Black))
            .homeHeroPagerGesture(
                pagerState = pagerState,
                itemCount = items.size,
                coroutineScope = coroutineScope,
                onTouch = { lastHeroTouchMs = platformCurrentTimeMillis() }
            )
            .hoverable(interactionSource)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    items.size > 1 && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) -> {
                        val basePage = if (pagerState.isScrollInProgress) {
                            keyTargetPage ?: pagerState.currentPage
                        } else {
                            pagerState.currentPage
                        }
                        val delta = if (event.key == Key.DirectionRight) 1 else -1
                        val nextPage = (basePage + delta).coerceIn(0, pagerState.pageCount - 1)
                        keyTargetPage = nextPage
                        lastHeroTouchMs = platformCurrentTimeMillis()
                        playClickSound()
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(nextPage)
                            if (keyTargetPage == nextPage) keyTargetPage = null
                        }
                        true
                    }
                    event.key == Key.DirectionUp && latestOnNavigateUpToHeader.value != null -> {
                        val navigateUp = latestOnNavigateUpToHeader.value
                        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                            coroutineScope.launch {
                                listState.scrollToItem(0)
                                latestOnResetScrollOffset.value()
                                withFrameNanos {}
                                navigateUp?.invoke()
                            }
                        } else {
                            latestOnResetScrollOffset.value()
                            navigateUp?.invoke()
                        }
                        true
                    }
                    event.key == Key.DirectionDown -> latestOnFocusFirstShelf.value()
                    else -> false
                }
            }
            .onFocusChanged { state ->
                val active = state.hasFocus
                featuredFocused = active
                latestOnFocusChanged.value(active)
            }
            .focusRequester(heroFocusRequester)
            .navigationClickable { latestOnAnimeSelected.value(latestCurrentItem.value) }
    ) {
        val heroWidth = maxWidth
        val heroWidthPx = with(density) { heroWidth.toPx().coerceAtLeast(1f) }
        val heroHeightPx = with(density) { heroHeight.toPx().coerceAtLeast(1f) }
        val scrollOffsetPx by remember(listState, heroHeightPx) {
            derivedStateOf {
                when {
                    listState.firstVisibleItemIndex > 0 -> heroHeightPx
                    else -> listState.firstVisibleItemScrollOffset.toFloat()
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 0.01f }
        ) {
            Box(modifier = Modifier.fillMaxSize())
        }

        val visualModifier = if (useAlphaMask) {
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.linearGradient(
                            0.0f to Color.Transparent,
                            0.5f to Color.Black,
                            1.0f to Color.Black,
                            start = Offset(0f, size.height * 0.54f),
                            end = Offset(size.width, size.height * 0.45f)
                        ),
                        blendMode = BlendMode.DstIn
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Black,
                            0.90f to Color.Black,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        } else {
            Modifier.fillMaxSize()
        }

        Box(modifier = visualModifier) {
            visiblePages.forEach { page ->
                val itemIndex = page % items.size
                key(itemIndex) {
                    val layerAnime = items[itemIndex]
                    val titleDesc = remember(layerAnime.id, layerAnime.title, layerAnime.originalTitle, japaneseTitles) {
                        displayAnimeTitle(layerAnime, japaneseTitles)
                    }
                    val rawUrl = layerAnime.bannerUrl ?: layerAnime.posterUrl
                    val resolvedUrl = remember(rawUrl, imageCdn) { imageCdnUrl(rawUrl, imageCdn) }
                    val heroImageRequest = remember(resolvedUrl, heroWidth, heroHeight, portrait, isLowRam, platformContext) {
                        val rawW = with(density) { heroWidth.roundToPx().coerceAtLeast(1) }
                        val rawH = with(density) { heroHeight.roundToPx().coerceAtLeast(1) }
                        val capW = if (portrait) (if (isLowRam) 720 else 1080) else (if (isLowRam) 1280 else 1920)
                        val capH = if (portrait) (if (isLowRam) 1280 else 1920) else (if (isLowRam) 720 else 1080)
                        ImageRequest.Builder(platformContext)
                            .data(resolvedUrl)
                            .size(rawW.coerceAtMost(capW), rawH.coerceAtMost(capH))
                            .precision(Precision.INEXACT)
                            .build()
                    }
                    var imageLoaded by remember(resolvedUrl) {
                        mutableStateOf(resolvedUrl != null && resolvedUrl in loadedHeroUrls)
                    }
                    val imageLoadAlpha by animateFloatAsState(
                        targetValue = if (imageLoaded) 1f else 0f,
                        animationSpec = tween(durationMillis = if (imageLoaded) 450 else 0, easing = LinearEasing)
                    )
                    val backdropAlignment = remember(layerAnime.bannerUrl) {
                        if (layerAnime.bannerUrl == null) BiasAlignment(0f, -0.35f) else Alignment.Center
                    }
                    AsyncImage(
                        model = heroImageRequest,
                        contentDescription = titleDesc,
                        contentScale = ContentScale.Crop,
                        alignment = backdropAlignment,
                        onSuccess = {
                            if (resolvedUrl != null) {
                                if (loadedHeroUrls.size > 32) loadedHeroUrls.clear()
                                loadedHeroUrls.add(resolvedUrl)
                            }
                            imageLoaded = true
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pageOffset = heroPageOffset(pagerState, page)
                                val visibility = (1f - abs(pageOffset)).coerceIn(0f, 1f)
                                val offset = scrollOffsetPx
                                val scrollScale = heroBackgroundScrollScale(offset)
                                val trailerFade = if (itemIndex == activeItemIndex) 1f - trailerCrossfadeAlpha else 1f
                                alpha = visibility * imageLoadAlpha * trailerFade
                                translationX = -pageOffset * heroWidthPx * HERO_BACKGROUND_PARALLAX
                                translationY = heroBackgroundScrollTranslationY(offset)
                                scaleX = HERO_BACKGROUND_SCALE * scrollScale
                                scaleY = HERO_BACKGROUND_SCALE * scrollScale
                            }
                    )
                }
            }

            if (allowTrailer && mountTrailer && !currentItem.trailerId.isNullOrEmpty()) {
                key(currentItem.id, currentItem.trailerId) {
                    PlatformTrailer(
                        youtubeId = currentItem.trailerId,
                        muted = trailerMode == 1,
                        onPlaybackState = { state ->
                            when (state) {
                                "yt-play" -> ytPlaying = true
                                "yt-pause", "yt-end", "yt-error" -> {
                                    ytPlaying = false
                                    mountTrailer = false
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = trailerCrossfadeAlpha }
                    )
                }
            }
        }

        if (!useAlphaMask) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.02f),
                                Color.Black.copy(alpha = 0.12f),
                                Color.Black.copy(alpha = 0.34f),
                                Color.Black.copy(alpha = 0.78f)
                            )
                        )
                    )
            )
            if (!portrait) {
                val leftFadeBrush = remember(density, tokens.vw) {
                    val leftFadeEndPx = with(density) { (tokens.vw * 48f).toPx().coerceAtLeast(1f) }
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.9f),
                            Color.Black.copy(alpha = 0.45f),
                            Color.Transparent
                        ),
                        endX = leftFadeEndPx
                    )
                }
                Box(modifier = Modifier.fillMaxSize().background(leftFadeBrush))
            }
            val bottomFadeHeight = if (portrait) {
                (heroHeight * 0.48f).coerceAtMost(240.dp)
            } else {
                (heroHeight * 0.46f).coerceAtMost(210.dp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bottomFadeHeight)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black)
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .align(if (portrait) Alignment.BottomCenter else Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = if (portrait) 24.dp else tokens.vw * 5f,
                    end = if (portrait) 24.dp else tokens.vw * 5f,
                    top = if (portrait) 12.dp else 14.dp,
                    bottom = if (portrait) 12.dp else 14.dp
                ),
            horizontalAlignment = if (portrait) Alignment.CenterHorizontally else Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (portrait) 1f else 0.58f)
                    .widthIn(max = if (portrait) 480.dp else 640.dp),
                contentAlignment = if (portrait) Alignment.BottomCenter else Alignment.BottomStart
            ) {
                visiblePages.forEach { page ->
                    val itemIndex = page % items.size
                    key(itemIndex) {
                        val item = items[itemIndex]
                        Box(
                            modifier = Modifier.graphicsLayer {
                                val pageOffset = heroPageOffset(pagerState, page)
                                val visibility = (1f - abs(pageOffset)).coerceIn(0f, 1f)
                                alpha = visibility
                                translationX = -pageOffset * heroWidthPx * HERO_CONTENT_PARALLAX
                            }
                        ) {
                            HeroContentBlock(
                                anime = item,
                                portrait = portrait,
                                japaneseTitles = japaneseTitles,
                                titleShadow = titleShadow,
                                metaShadow = metaShadow
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HeroWatchNowButton(
                active = heroActive || btnPressed,
                onPressChanged = { btnPressed = it },
                onClick = {
                    playClickSound()
                    latestOnAnimeSelected.value(latestCurrentItem.value)
                }
            )

            if (items.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                HeroPagerDots(
                    itemCount = items.size,
                    pagerState = pagerState,
                    onSelectIndex = { index ->
                        lastHeroTouchMs = platformCurrentTimeMillis()
                        playClickSound()
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(
                                heroPageForItem(pagerState.currentPage, index, items.size)
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun HeroContentBlock(
    anime: Anime,
    portrait: Boolean,
    japaneseTitles: Boolean,
    titleShadow: Shadow?,
    metaShadow: Shadow?
) {
    val tokens = LocalAnimeTvTokens.current
    val titleText = remember(anime.id, anime.title, anime.originalTitle, japaneseTitles) {
        displayAnimeTitle(anime, japaneseTitles)
    }
    val titleDp = if (portrait) tokens.fs25 else tokens.fs30

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (portrait) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Text(
            text = titleText,
            color = Color.White,
            fontSize = fsSp(titleDp),
            lineHeight = fsSp(titleDp) * 1.15f,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.sp,
            textAlign = if (portrait) TextAlign.Center else TextAlign.Start,
            style = LocalTextStyle.current.copy(shadow = titleShadow, letterSpacing = 0.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        HomeHeroMetaRows(
            anime = anime,
            portrait = portrait,
            metaShadow = metaShadow
        )
    }
}

@Composable
private fun HomeHeroMetaRows(
    anime: Anime,
    portrait: Boolean,
    metaShadow: Shadow?
) {
    val typeLabel = remember(anime.format) { formatHeroType(anime.format) }
    val genre = anime.genres.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
    val durationText = remember(anime.duration) {
        formatAnimeDuration(anime.duration)
    }
    val yearText = anime.year?.takeIf { it > 0 }?.toString()

    val ageRatingBadge = remember(anime.rating, anime.adult) {
        normalizeAgeRating(anime.rating) ?: displayRPlusRating(anime.rating, anime.adult)
    }
    val statusBadge = remember(anime.status) {
        anime.status?.trim()?.takeIf { it.isNotBlank() }?.replace('_', ' ')?.uppercase()
    }
    val episodesBadge = remember(ageRatingBadge, anime.episodeCount) {
        if (ageRatingBadge == null) anime.episodeCount?.takeIf { it > 0 }?.let { "$it EP" } else null
    }
    val badgeParts = remember(ageRatingBadge, statusBadge, episodesBadge) {
        listOfNotNull(ageRatingBadge, statusBadge, episodesBadge).take(2)
    }

    val scoreText = remember(anime.score) { anime.score?.let(::formatHeroScore) }
    val primaryScore = scoreText?.takeIf { badgeParts.isEmpty() }
    val secondaryScore = scoreText?.takeIf { badgeParts.isNotEmpty() }

    val horizontalAlignment = if (portrait) Alignment.CenterHorizontally else Alignment.Start
    val rowArrangement = Arrangement.spacedBy(8.dp, horizontalAlignment)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val hasRow1 = typeLabel != null || genre != null || durationText != null || yearText != null || primaryScore != null
        if (hasRow1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = rowArrangement,
                verticalAlignment = Alignment.CenterVertically
            ) {
                var needsDot = false
                typeLabel?.let {
                    HeroMetaText(text = it, metaShadow = metaShadow)
                    needsDot = true
                }
                genre?.let {
                    if (needsDot) HeroMetaDot()
                    HeroMetaText(
                        text = it,
                        metaShadow = metaShadow,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    needsDot = true
                }
                durationText?.let {
                    if (needsDot) HeroMetaDot()
                    HeroMetaText(text = it, metaShadow = metaShadow)
                    needsDot = true
                }
                yearText?.let {
                    if (needsDot) HeroMetaDot()
                    HeroMetaText(text = it, metaShadow = metaShadow)
                    needsDot = true
                }
                primaryScore?.let {
                    if (needsDot) HeroMetaDot()
                    HeroScoreText(score = it, metaShadow = metaShadow)
                }
            }
        }

        if (badgeParts.isNotEmpty() || secondaryScore != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = rowArrangement,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (badgeParts.isNotEmpty()) {
                    HeroMetaBadge(
                        text = badgeParts.first(),
                        secondaryText = badgeParts.getOrNull(1),
                        metaShadow = metaShadow
                    )
                }
                secondaryScore?.let {
                    if (badgeParts.isNotEmpty()) HeroMetaDot()
                    HeroScoreText(score = it, metaShadow = metaShadow)
                }
            }
        }
    }
}

@Composable
private fun HeroMetaText(
    text: String,
    metaShadow: Shadow?,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAnimeTvTokens.current
    Text(
        text = text,
        color = Color.White,
        fontSize = fsSp(tokens.fs12),
        lineHeight = fsSp(tokens.fs12) * 1.2f,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
        style = LocalTextStyle.current.copy(shadow = metaShadow, letterSpacing = 0.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
private fun HeroScoreText(
    score: String,
    metaShadow: Shadow?
) {
    val tokens = LocalAnimeTvTokens.current
    Text(
        text = "★ $score",
        color = HeroScoreYellow,
        fontSize = fsSp(tokens.fs12),
        lineHeight = fsSp(tokens.fs12) * 1.2f,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
        style = LocalTextStyle.current.copy(shadow = metaShadow, letterSpacing = 0.sp),
        maxLines = 1,
        softWrap = false
    )
}

@Composable
private fun HeroMetaBadge(
    text: String,
    secondaryText: String?,
    metaShadow: Shadow?
) {
    val borderColor = Color.White.copy(alpha = 0.55f)
    Row(
        modifier = Modifier
            .border(BorderStroke(1.dp, borderColor), HeroMetaBadgeShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HeroMetaBadgeText(text = text, metaShadow = metaShadow)
        secondaryText?.let { secondary ->
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(12.dp)
                    .background(borderColor)
            )
            HeroMetaBadgeText(text = secondary, metaShadow = metaShadow)
        }
    }
}

@Composable
private fun HeroMetaBadgeText(
    text: String,
    metaShadow: Shadow?
) {
    val tokens = LocalAnimeTvTokens.current
    Text(
        text = text,
        color = Color.White,
        fontSize = fsSp(tokens.fs11),
        lineHeight = fsSp(tokens.fs11) * 1.15f,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
        style = LocalTextStyle.current.copy(shadow = metaShadow, letterSpacing = 0.sp),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun HeroMetaDot() {
    Box(
        modifier = Modifier
            .size(4.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.7f))
    )
}

@Composable
private fun HeroWatchNowButton(
    active: Boolean,
    onPressChanged: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val latestOnPressChanged = rememberUpdatedState(onPressChanged)
    val latestOnClick = rememberUpdatedState(onClick)
    val bgColorState = animateColorAsState(
        targetValue = if (active) Color(0xFF006600) else Color.White.copy(alpha = 0.18f),
        animationSpec = tween(durationMillis = tokens.tim3s, easing = tokens.easing)
    )
    val pulseBorderState = if (active && tokens.tim10s > 0) {
        val pulse = rememberInfiniteTransition(label = "home_hero_play_pulse")
        pulse.animateColor(
            initialValue = Color(0xFF004400),
            targetValue = Color.White,
            animationSpec = infiniteRepeatable(tween(700, easing = tokens.easing), RepeatMode.Reverse),
            label = "home_hero_play_border"
        )
    } else null

    val borderWidth = (tokens.u * 0.18f).coerceAtLeast(1.dp)
    val restBorderColor = Color.White.copy(alpha = 0.3f)
    Box(
        modifier = Modifier
            .clip(HeroWatchNowShape)
            .drawBehind { drawRect(bgColorState.value) }
            .drawWithContent {
                drawContent()
                val borderColor = when {
                    !active -> restBorderColor
                    pulseBorderState != null -> pulseBorderState.value
                    else -> Color.White
                }
                val strokePx = borderWidth.toPx()
                val half = strokePx / 2f
                val cornerPx = size.height / 2f
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(half, half),
                    size = Size(
                        (size.width - strokePx).coerceAtLeast(0f),
                        (size.height - strokePx).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = strokePx)
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        latestOnPressChanged.value(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            latestOnPressChanged.value(false)
                        }
                    },
                    onTap = { latestOnClick.value() }
                )
            }
            .padding(
                horizontal = maxOf(tokens.u * 1.6f, 20.dp),
                vertical = maxOf(tokens.u * 0.45f, 8.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Watch Now ▶",
            color = Color.White,
            fontSize = fsSp(tokens.fs13),
            lineHeight = fsSp(tokens.fs13) * 1.25f,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun HeroPagerDots(
    itemCount: Int,
    pagerState: PagerState,
    onSelectIndex: (Int) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(itemCount) { index ->
            Box(
                modifier = Modifier
                    .pointerInput(index, itemCount) {
                        detectTapGestures { onSelectIndex(index) }
                    }
                    .layout { measurable, _ ->
                        val activeFraction = heroItemVisibility(pagerState, index, itemCount)
                        val widthPx = (8.dp + 24.dp * activeFraction).roundToPx()
                        val heightPx = 8.dp.roundToPx()
                        val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
                        layout(widthPx, heightPx) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    .clip(CircleShape)
                    .background(Color.White)
                    .graphicsLayer {
                        val activeFraction = heroItemVisibility(pagerState, index, itemCount)
                        alpha = 0.35f + (0.57f * activeFraction)
                    }
            )
        }
    }
}

private fun heroItemVisibility(pagerState: PagerState, itemIndex: Int, itemCount: Int): Float {
    val cur = pagerState.currentPage
    val frac = pagerState.currentPageOffsetFraction
    val curVis = if (cur % itemCount == itemIndex) (1f - abs(frac)).coerceIn(0f, 1f) else 0f
    val neighborVis = if (itemCount > 1 && abs(frac) > 0.001f) {
        val neighborPage = if (frac > 0f) cur + 1 else (cur - 1).coerceAtLeast(0)
        if (neighborPage % itemCount == itemIndex) abs(frac).coerceIn(0f, 1f) else 0f
    } else 0f
    return maxOf(curVis, neighborVis)
}

private fun formatHeroType(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        ?: return null
    return when (trimmed.uppercase()) {
        "TV", "TV_SHORT" -> "TV"
        "MOVIE" -> "Movie"
        "OVA" -> "OVA"
        "ONA" -> "ONA"
        "SPECIAL" -> "Special"
        "MUSIC" -> "Music"
        else -> if (trimmed.length <= 3) trimmed.uppercase() else trimmed.lowercase().replaceFirstChar(Char::uppercase)
    }
}

private fun formatHeroScore(rawScore: Float): String? {
    if (rawScore <= 0f) return null
    val scaled = if (rawScore > 10f) rawScore / 10f else rawScore
    val rounded = (scaled * 10f).roundToInt()
    if (rounded <= 0) return null
    val whole = rounded / 10
    val decimal = rounded % 10
    return "$whole.$decimal"
}

private fun heroPageOffset(pagerState: PagerState, page: Int): Float =
    (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction

private fun heroPageForItem(currentPage: Int, itemIndex: Int, itemCount: Int): Int {
    val page = currentPage.toLong() - currentPage % itemCount + itemIndex
    return listOf(page - itemCount, page, page + itemCount)
        .filter { it in 0L until Int.MAX_VALUE.toLong() }
        .minBy { abs(it - currentPage) }
        .toInt()
}

private fun heroBackgroundScrollScale(scrollOffsetPx: Float): Float {
    val scaleIncrease = if (scrollOffsetPx < 0f) {
        abs(scrollOffsetPx) * HERO_SCROLL_UP_SCALE_MULTIPLIER
    } else {
        scrollOffsetPx * HERO_SCROLL_DOWN_SCALE_MULTIPLIER
    }
    return (1f + scaleIncrease).coerceAtMost(HERO_SCROLL_MAX_SCALE)
}

private fun heroBackgroundScrollTranslationY(scrollOffsetPx: Float): Float =
    scrollOffsetPx * HERO_SCROLL_PARALLAX

private fun Modifier.homeHeroPagerGesture(
    pagerState: PagerState,
    itemCount: Int,
    coroutineScope: CoroutineScope,
    onTouch: () -> Unit
): Modifier {
    if (itemCount <= 1) return this

    return pointerInput(pagerState, itemCount) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val widthPx = size.width.toFloat().takeIf { it > 0f } ?: return@awaitEachGesture
            val velocityTracker = VelocityTracker().apply {
                addPosition(down.uptimeMillis, down.position)
            }
            val startPage = pagerState.currentPage
            var totalDx = 0f
            var totalDy = 0f
            var dragging = false
            var settled = false

            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    velocityTracker.addPosition(change.uptimeMillis, change.position)

                    if (!change.pressed) {
                        if (dragging) {
                            settled = true
                            onTouch()
                            val targetPage = resolveHeroTargetPage(
                                startPage = startPage,
                                pageCount = pagerState.pageCount,
                                totalDx = totalDx,
                                velocityX = velocityTracker.calculateVelocity().x,
                                widthPx = widthPx
                            )
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(targetPage)
                            }
                        }
                        break
                    }

                    val delta = change.position - change.previousPosition
                    totalDx += delta.x
                    totalDy += delta.y

                    if (!dragging) {
                        val horizontalDrag =
                            abs(totalDx) > viewConfiguration.touchSlop && abs(totalDx) > abs(totalDy)
                        val verticalDrag =
                            abs(totalDy) > viewConfiguration.touchSlop && abs(totalDy) > abs(totalDx)

                        when {
                            verticalDrag -> break
                            horizontalDrag -> {
                                onTouch()
                                dragging = true
                            }
                            else -> continue
                        }
                    }

                    pagerState.dispatchRawDelta(-delta.x)
                    change.consume()
                }
            } finally {
                if (dragging && !settled) {
                    onTouch()
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(startPage.coerceIn(0, pagerState.pageCount - 1))
                    }
                }
            }
        }
    }
}

private fun resolveHeroTargetPage(
    startPage: Int,
    pageCount: Int,
    totalDx: Float,
    velocityX: Float,
    widthPx: Float
): Int {
    val thresholdPassed = abs(totalDx) > widthPx * HERO_SWIPE_THRESHOLD_FRACTION ||
        abs(velocityX) > HERO_SWIPE_VELOCITY_THRESHOLD
    if (!thresholdPassed) return startPage

    val currentPage = startPage.coerceIn(0, pageCount - 1)
    return when {
        totalDx > 0f -> (currentPage - 1).coerceAtLeast(0)
        totalDx < 0f -> (currentPage + 1).coerceAtMost(pageCount - 1)
        else -> currentPage
    }
}
