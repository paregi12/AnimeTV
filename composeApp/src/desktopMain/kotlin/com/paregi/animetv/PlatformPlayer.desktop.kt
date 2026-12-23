package com.paregi.animetv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.LiveSubtitleCue
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SkipRange
import com.paregi.animetv.domain.SubtitleTrack
import com.paregi.animetv.features.player.PlaybackOsdContent
import com.paregi.animetv.features.player.PlayerOsdHudState
import com.paregi.animetv.features.player.VttSubtitleCueOverlay
import com.paregi.animetv.features.player.activeLiveSubtitleLines
import com.paregi.animetv.features.player.isLiveTranslatedOverlayActive
import com.paregi.animetv.player.DesktopMpvController
import com.paregi.animetv.player.LibMpvLoadResult
import com.paregi.animetv.player.LibMpvLoader
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val playbackCacheCleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private object DesktopSubtitleFontCache {
    private val cache = HashMap<Int, FontFamily>()
    private val files = listOf(
        null,
        "subtitle-fonts/fira_sans.ttf",
        "subtitle-fonts/itim.ttf",
        "subtitle-fonts/salsa.ttf",
        "subtitle-fonts/outfit.ttf",
        "subtitle-fonts/merriweather.ttf",
        "subtitle-fonts/cantora_one.ttf",
        "subtitle-fonts/open_sans.ttf",
        "subtitle-fonts/ruluko.ttf",
        "subtitle-fonts/comic_neue.ttf"
    )

    @Synchronized
    fun get(fontIndex: Int, weightIndex: Int): FontFamily {
        val normalizedWeight = weightIndex.coerceIn(0, 3)
        val cacheKey = fontIndex * 10 + normalizedWeight
        cache[cacheKey]?.let { return it }
        val family = when (fontIndex) {
            0 -> FontFamily.Serif
            1 -> loadMultiWeight(
                listOf(
                    "subtitle-fonts/fira_sans_300.ttf" to FontWeight.Light,
                    "subtitle-fonts/fira_sans.ttf" to FontWeight.Normal,
                    "subtitle-fonts/fira_sans_700.ttf" to FontWeight.Bold,
                    "subtitle-fonts/fira_sans_900.ttf" to FontWeight.Black
                ),
                fallback = FontFamily.SansSerif
            )
            9 -> loadMultiWeight(
                listOf(
                    "subtitle-fonts/comic_neue_300.ttf" to FontWeight.Light,
                    "subtitle-fonts/comic_neue.ttf" to FontWeight.Normal,
                    "subtitle-fonts/comic_neue_700.ttf" to FontWeight.Bold,
                    "subtitle-fonts/comic_neue_700.ttf" to FontWeight.Black
                ),
                fallback = FontFamily.Cursive
            )
            else -> {
                val path = files.getOrNull(fontIndex)
                val targetWeight = when (normalizedWeight) {
                    1 -> FontWeight.Bold
                    2 -> FontWeight.Black
                    3 -> FontWeight.Light
                    else -> FontWeight.Normal
                }
                if (path != null) {
                    loadDesktopResourceBytes(path)?.let { bytes ->
                        runCatching {
                            FontFamily(Font(identity = "$path:$normalizedWeight", data = bytes, weight = targetWeight))
                        }.getOrNull()
                    } ?: FontFamily.SansSerif
                } else {
                    FontFamily.SansSerif
                }
            }
        }
        cache[cacheKey] = family
        return family
    }

    private fun loadMultiWeight(specs: List<Pair<String, FontWeight>>, fallback: FontFamily): FontFamily {
        val fonts = specs.mapNotNull { (path, weight) ->
            loadDesktopResourceBytes(path)?.let { bytes ->
                runCatching { Font(identity = path, data = bytes, weight = weight) }.getOrNull()
            }
        }
        return if (fonts.isNotEmpty()) FontFamily(fonts) else fallback
    }
}

@Composable
actual fun PlatformPlayer(
    url: String,
    metadataTitle: String,
    metadataArtist: String,
    metadataDescription: String,
    metadataGenres: List<String>,
    artworkUrl: String?,
    hasNext: Boolean,
    hasPrevious: Boolean,
    episodePickerLabel: String?,
    onEpisodePickerRequest: (() -> Unit)?,
    onNextEpisode: () -> Unit,
    onPreviousEpisode: () -> Unit,
    headers: Map<String, String>,
    subtitles: List<SubtitleTrack>,
    playbackSpeed: Float,
    onPlaybackSpeedDialogRequest: () -> Unit,
    currentStreamType: PlaybackStreamType,
    hasSubStream: Boolean,
    hasDubStream: Boolean,
    subStreamLabel: String,
    onStreamTypeDialogRequest: () -> Unit,
    streamServerLabel: String?,
    onStreamServerDialogRequest: () -> Unit,
    subtitleLanguage: String,
    subtitleVariant: String,
    onSubtitleVariantSelected: (String) -> Unit,
    audioLanguage: String,
    audioLanguageLabel: String,
    onAudioLanguageDialogRequest: () -> Unit,
    subtitleStyle: Int,
    playbackQuality: Int,
    onPlaybackQualityChange: (Int) -> Unit,
    onPlaybackQualityDialogRequest: (() -> Unit)?,
    skipRanges: List<SkipRange>,
    autoSkipIntro: Boolean,
    skipFiller: Boolean,
    startPositionMs: Long,
    seekSeconds: Int,
    videoScale: Int,
    videoBuffer: Int,
    progressiveCache: Boolean,
    cacheSizeMb: Int,
    disableTouchGestures: Boolean,
    onProgress: (Long, Long) -> Unit,
    onEnded: () -> Unit,
    onBack: () -> Unit,
    episodes: List<Episode>,
    selectedEpisodeId: String,
    onEpisodeSelected: ((Episode) -> Unit)?,
    seasons: List<Anime>,
    related: List<Anime>,
    recommendations: List<Anime>,
    onAnimeSelected: ((Anime) -> Unit)?,
    onOpenSettings: (() -> Unit)?,
    inWatchlist: Boolean,
    onToggleWatchlist: (() -> Unit)?,
    isTracked: Boolean,
    onTrackingClick: (() -> Unit)?,
    onSearchGenre: ((String) -> Unit)?,
    onSubtitlesDialogRequest: ((Int) -> Unit)?,
    selectedSubtitleIndexOverride: Int?,
    onAvailableAudioLanguagesChanged: ((Set<String>) -> Unit)?,
    onDetectedVideoHeightsChanged: ((Int, List<Int>) -> Unit)?,
    showBackHint: Boolean,
    currentAnimeId: String,
    metadataFormat: String?,
    metadataQuality: String?,
    metadataRating: String?,
    settingsOverlayOpen: Boolean,
    autoClearPlaybackCache: Boolean,
    liveTranslatedCues: List<LiveSubtitleCue>
) {
    val loadResult = remember { LibMpvLoader.load() }
    when (loadResult) {
        is LibMpvLoadResult.Unavailable -> {
            MissingLibMpvFallback(
                url = url,
                metadataTitle = metadataTitle,
                metadataArtist = metadataArtist,
                installHint = loadResult.hint,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                onBack = onBack,
                onPreviousEpisode = onPreviousEpisode,
                onNextEpisode = onNextEpisode
            )
            return
        }
        is LibMpvLoadResult.Available -> {
            val colors = LocalAnimeTvColors.current
            val controller = remember(loadResult.library) { DesktopMpvController(loadResult.library) }
            val started = remember(controller) {
                controller.start(progressiveCache = progressiveCache, cacheSizeMb = cacheSizeMb)
            }
            var osdHudState by remember { mutableStateOf<PlayerOsdHudState?>(null) }
            var osdHudTick by remember { mutableIntStateOf(0) }
            var seekIndicatorSide by remember { mutableStateOf<Int?>(null) }

            fun showOsdHud(state: PlayerOsdHudState) {
                osdHudState = state
                osdHudTick += 1
            }

            LaunchedEffect(osdHudTick) {
                if (osdHudTick > 0 && osdHudState != null) {
                    delay(1_200L)
                    osdHudState = null
                }
            }

            LaunchedEffect(seekIndicatorSide) {
                if (seekIndicatorSide != null) {
                    delay(600L)
                    seekIndicatorSide = null
                }
            }

            DisposableEffect(controller) {
                onDispose {
                    controller.close()
                    if (autoClearPlaybackCache && !progressiveCache) {
                        clearPlatformPlaybackCacheAsync()
                    }
                }
            }

            controller.updateCallbacks(
                onProgress = onProgress,
                onEnded = onEnded,
                onAvailableAudioLanguagesChanged = onAvailableAudioLanguagesChanged,
                onDetectedVideoHeightsChanged = onDetectedVideoHeightsChanged
            )

            LaunchedEffect(controller, started, url, headers) {
                if (started && url.isNotBlank()) {
                    controller.load(
                        url = url,
                        headers = headers,
                        subtitles = subtitles,
                        startPositionMs = startPositionMs,
                        subtitleLanguage = subtitleLanguage,
                        subtitleVariant = subtitleVariant,
                        selectedSubtitleIndexOverride = selectedSubtitleIndexOverride,
                        audioLanguage = audioLanguage,
                        skipRanges = skipRanges,
                        autoSkipIntro = autoSkipIntro,
                        skipFiller = skipFiller
                    )
                }
            }

            LaunchedEffect(controller, started, playbackSpeed) {
                if (started) controller.setSpeed(playbackSpeed)
            }

            LaunchedEffect(controller, started, videoScale) {
                if (started) controller.setVideoScale(videoScale)
            }

            LaunchedEffect(controller, started, subtitleStyle, colors.primary1, colors.accent1) {
                if (started) controller.applySubtitleStyle(subtitleStyle, colors.primary1, colors.accent1)
            }

            LaunchedEffect(
                controller,
                started,
                subtitles,
                subtitleLanguage,
                subtitleVariant,
                selectedSubtitleIndexOverride,
                audioLanguage
            ) {
                if (started) {
                    controller.updateTrackPreferences(
                        subtitles = subtitles,
                        subtitleLanguage = subtitleLanguage,
                        subtitleVariant = subtitleVariant,
                        selectedSubtitleIndexOverride = selectedSubtitleIndexOverride,
                        audioLanguage = audioLanguage
                    )
                }
            }

            val useLiveTranslatedOverlay = isLiveTranslatedOverlayActive(
                liveTranslatedCues = liveTranslatedCues,
                subtitles = subtitles,
                subtitleLanguage = subtitleLanguage,
                selectedSubtitleIndexOverride = selectedSubtitleIndexOverride
            )
            val liveCueLines = remember(useLiveTranslatedOverlay, liveTranslatedCues, controller.positionMs) {
                if (useLiveTranslatedOverlay) {
                    activeLiveSubtitleLines(liveTranslatedCues, controller.positionMs)
                } else {
                    emptyList()
                }
            }
            LaunchedEffect(controller, started, useLiveTranslatedOverlay) {
                if (started) controller.setSubtitlesVisible(!useLiveTranslatedOverlay)
            }

            LaunchedEffect(controller, skipRanges, autoSkipIntro, skipFiller) {
                controller.updateSkipConfig(skipRanges, autoSkipIntro, skipFiller)
            }

            val contentScale = when (videoScale) {
                1 -> ContentScale.Crop
                2 -> ContentScale.FillBounds
                else -> ContentScale.Fit
            }

            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (settingsOverlayOpen || event.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        when (event.key) {
                            Key.Spacebar, Key.K -> {
                                controller.requestPlaying(!controller.isPlaying)
                                true
                            }
                            Key.M -> {
                                val next = controller.toggleMute()
                                showOsdHud(
                                    PlayerOsdHudState(
                                        icon = if (next == 0) IconGlyphs.VolumeOff else IconGlyphs.VolumeUp,
                                        text = "Volume",
                                        progressPercent = next.toFloat()
                                    )
                                )
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                PlaybackOsdContent(
                    metadataTitle = metadataTitle,
                    episodeLabel = metadataArtist,
                    metadataDescription = metadataDescription,
                    metadataGenres = metadataGenres,
                    artworkUrl = artworkUrl,
                    firstFrameRendered = controller.firstFrameRendered,
                    hasNext = hasNext,
                    hasPrevious = hasPrevious,
                    positionMs = 0L,
                    durationMs = 0L,
                    bufferedPositionMs = 0L,
                    positionMsProvider = { controller.positionMs },
                    durationMsProvider = { controller.durationMs },
                    bufferedPositionMsProvider = { controller.bufferedPositionMs },
                    isPlaying = controller.isPlaying,
                    isLoading = controller.isBuffering,
                    isEnded = controller.isEnded,
                    statusTextOverride = if (showBackHint) "Press Escape again to exit playback" else null,
                    errorMessage = controller.errorMessage,
                    skipRanges = skipRanges,
                    autoSkipIntro = autoSkipIntro,
                    seekSeconds = seekSeconds,
                    playbackSpeed = playbackSpeed,
                    currentStreamType = currentStreamType,
                    hasSubStream = hasSubStream,
                    hasDubStream = hasDubStream,
                    subStreamLabel = subStreamLabel,
                    streamServerLabel = streamServerLabel,
                    subtitleLanguage = subtitleLanguage,
                    selectedSubtitleLabel = if (useLiveTranslatedOverlay) {
                        subtitles.firstOrNull { it.id.contains(":translated:") }?.label
                            ?: "${subtitleLanguage.uppercase()} (translating)"
                    } else {
                        controller.selectedSubtitleLabel
                    },
                    subtitlesCount = subtitles.size,
                    audioLanguageLabel = audioLanguageLabel,
                    playbackQuality = playbackQuality,
                    detectedVideoHeight = controller.detectedVideoHeight,
                    disableTouchGestures = disableTouchGestures,
                    episodes = episodes,
                    selectedEpisodeId = selectedEpisodeId,
                    seasons = seasons,
                    related = related,
                    recommendations = recommendations,
                    inWatchlist = inWatchlist,
                    isTracked = isTracked,
                    osdHudState = osdHudState,
                    seekIndicatorSide = seekIndicatorSide,
                    onShowOsdHud = ::showOsdHud,
                    onShowSeekIndicator = { seekIndicatorSide = it },
                    onDebouncedSeek = { targetMs -> controller.seekTo(targetMs) },
                    onImmediateSeek = { targetMs -> controller.seekTo(targetMs) },
                    onTogglePlay = { _ -> controller.requestPlaying(!controller.isPlaying) },
                    onNextEpisode = onNextEpisode,
                    onPreviousEpisode = onPreviousEpisode,
                    onEpisodeSelected = onEpisodeSelected,
                    onAnimeSelected = onAnimeSelected,
                    onOpenSettings = onOpenSettings,
                    onPlaybackSpeedDialogRequest = onPlaybackSpeedDialogRequest,
                    onStreamServerDialogRequest = onStreamServerDialogRequest,
                    onPlaybackQualityDialogRequest = onPlaybackQualityDialogRequest,
                    onStreamTypeDialogRequest = onStreamTypeDialogRequest,
                    onSubtitlesDialogRequest = { onSubtitlesDialogRequest?.invoke(controller.effectiveSubtitleIndex) },
                    onAudioLanguageDialogRequest = onAudioLanguageDialogRequest,
                    onToggleWatchlist = onToggleWatchlist,
                    onTrackingClick = onTrackingClick,
                    onSearchGenre = onSearchGenre,
                    onAdjustBrightness = { direction ->
                        val percent = controller.adjustBrightness(direction)
                        showOsdHud(
                            PlayerOsdHudState(
                                icon = IconGlyphs.LightMode,
                                text = "Brightness",
                                progressPercent = percent.toFloat()
                            )
                        )
                    },
                    onAdjustVolume = { direction ->
                        val volume = controller.adjustVolume(direction)
                        val icon = when {
                            volume == 0 -> IconGlyphs.VolumeOff
                            volume < 40 -> IconGlyphs.VolumeMute
                            volume < 70 -> IconGlyphs.VolumeDown
                            else -> IconGlyphs.VolumeUp
                        }
                        showOsdHud(
                            PlayerOsdHudState(
                                icon = icon,
                                text = "Volume",
                                progressPercent = volume.toFloat()
                            )
                        )
                    },
                    onBack = onBack,
                    currentAnimeId = currentAnimeId,
                    metadataFormat = metadataFormat,
                    metadataQuality = metadataQuality,
                    metadataRating = metadataRating,
                    settingsOverlayOpen = settingsOverlayOpen,
                    subtitles = subtitles,
                    videoContent = {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            val wPx = with(density) { maxWidth.roundToPx() }
                            val hPx = with(density) { maxHeight.roundToPx() }
                            LaunchedEffect(controller, wPx, hPx) {
                                if (wPx > 0 && hPx > 0) {
                                    controller.setRenderSize(wPx, hPx)
                                }
                            }
                            val bitmap = controller.frameBitmap
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = null,
                                    contentScale = contentScale,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (useLiveTranslatedOverlay && liveCueLines.isNotEmpty()) {
                                VttSubtitleCueOverlay(
                                    cueLines = liveCueLines,
                                    style = subtitleStyle,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun MissingLibMpvFallback(
    url: String,
    metadataTitle: String,
    metadataArtist: String,
    installHint: String,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onBack: () -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit
) {
    var copied by remember(url) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0C10)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Text(
                text = metadataTitle.ifBlank { "Desktop Player" },
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (metadataArtist.isNotBlank()) {
                Text(
                    text = metadataArtist,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
            }
            Text(
                text = "libmpv was not found on this system.\n$installHint",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FallbackActionButton("Back", onBack)
                if (hasPrevious) FallbackActionButton("Previous", onPreviousEpisode)
                if (hasNext) FallbackActionButton("Next", onNextEpisode)
                if (url.isNotBlank()) {
                    FallbackActionButton(if (copied) "Copied URL" else "Copy Stream URL") {
                        runCatching {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(url), null)
                            copied = true
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FallbackActionButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(Color(0xFF232936), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(text = label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
actual fun platformSubtitleFontFamily(fontIndex: Int, weightIndex: Int): FontFamily {
    return remember(fontIndex, weightIndex) {
        DesktopSubtitleFontCache.get(fontIndex, weightIndex)
    }
}

@Composable
actual fun PlatformSubtitlePreviewOverlay(
    recreateKey: Any?,
    content: @Composable () -> Unit
) {
    key(recreateKey) {
        Box(Modifier.fillMaxSize()) {
            content()
        }
    }
}

actual fun clearPlatformPlaybackCache() {
    runCatching { File(resolveDesktopCacheDir(), "playback_cache").deleteRecursively() }
}

actual fun clearPlatformPlaybackCacheAsync() {
    playbackCacheCleanupScope.launch { clearPlatformPlaybackCache() }
}
