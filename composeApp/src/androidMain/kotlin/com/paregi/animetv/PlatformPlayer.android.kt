package com.paregi.animetv

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.graphics.Rect as AndroidRect
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface as ComposeTypeface
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.paregi.animetv.core.theme.AnimeTvTokens
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalAppToast
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.LiveSubtitleCue
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SkipRange
import com.paregi.animetv.domain.SubtitleStyleCatalog
import com.paregi.animetv.domain.SubtitleTrack
import com.paregi.animetv.features.player.PlaybackOsdContent
import com.paregi.animetv.features.player.PlayerOsdHudState
import com.paregi.animetv.features.player.VttSubtitleCueOverlay
import com.paregi.animetv.features.player.activeLiveSubtitleLines
import com.paregi.animetv.features.player.isLiveTranslatedOverlayActive
import com.paregi.animetv.features.player.subtitleBoldSpanWeight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private val LOCALHOST_PORT_REGEX = Regex("^http://127\\.0\\.0\\.1:\\d+")

private class LazyCacheDataSourceFactory(
    context: Context,
    private val sizeMb: Int,
    private val upstreamFactory: DataSource.Factory
) : DataSource.Factory {
    private val appContext = context.applicationContext

    @Volatile
    private var cachedFactory: Pair<Cache, CacheDataSource.Factory>? = null

    override fun createDataSource(): DataSource {
        val activeCache = PlaybackCache.get(appContext, sizeMb)
        val current = cachedFactory
        val factory = if (current != null && current.first === activeCache) {
            current.second
        } else {
            synchronized(this) {
                val syncedCache = PlaybackCache.get(appContext, sizeMb)
                val syncedCurrent = cachedFactory
                if (syncedCurrent != null && syncedCurrent.first === syncedCache) {
                    syncedCurrent.second
                } else {
                    CacheDataSource.Factory()
                        .setCache(syncedCache)
                        .setUpstreamDataSourceFactory(upstreamFactory)
                        .setCacheKeyFactory { dataSpec ->
                            dataSpec.key ?: dataSpec.uri.toString().replaceFirst(LOCALHOST_PORT_REGEX, "http://127.0.0.1")
                        }
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                        .also { created -> cachedFactory = syncedCache to created }
                }
            }
        }
        return factory.createDataSource()
    }
}

private class SchemeBypassDataSource(
    private val cached: DataSource,
    private val direct: DataSource
) : DataSource {
    private var active: DataSource = cached

    override fun addTransferListener(transferListener: TransferListener) {
        cached.addTransferListener(transferListener)
        direct.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme
        active = if (scheme.equals("file", ignoreCase = true) || scheme.equals("content", ignoreCase = true)) {
            direct
        } else {
            cached
        }
        return active.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active.read(buffer, offset, length)

    override fun getUri(): Uri? = active.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders

    override fun close() {
        active.close()
    }
}

private object PlaybackCache {
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var cache: SimpleCache? = null
    private var maxBytes: Long = -1
    private var appContext: Context? = null
    private var clearEpoch: Long = 0L
    private var pendingClear: Boolean = false
    private var activePlayers: Int = 0

    @Synchronized
    fun acquirePlayer() {
        activePlayers += 1
    }

    @Synchronized
    fun releasePlayer(): Boolean {
        activePlayers = (activePlayers - 1).coerceAtLeast(0)
        return pendingClear
    }

    @Synchronized
    fun get(context: Context, sizeMb: Int): Cache {
        if (pendingClear) {
            clearNowLocked(context)
        }
        val desiredMaxBytes = (sizeMb.coerceIn(5, 150) * 60L / 100L).coerceAtLeast(3L) * 1024L * 1024L
        cache?.takeIf { maxBytes == desiredMaxBytes }?.let { return it }

        cache?.release()
        val appContext = context.applicationContext
        this.appContext = appContext
        val directory = File(appContext.cacheDir, "playback-cache")
        directory.mkdirs()
        return SimpleCache(
            directory,
            LeastRecentlyUsedCacheEvictor(desiredMaxBytes),
            StandaloneDatabaseProvider(appContext)
        ).also {
            cache = it
            maxBytes = desiredMaxBytes
        }
    }

    private fun clearNowLocked(context: Context? = null) {
        val targetContext = context?.applicationContext ?: appContext
        if (targetContext != null) {
            appContext = targetContext
        }
        pendingClear = false
        clearEpoch += 1L
        runCatching { cache?.release() }
        cache = null
        maxBytes = -1
        targetContext?.cacheDir?.resolve("playback-cache")?.deleteRecursively()
    }

    @Synchronized
    fun clear(context: Context? = null) {
        val targetContext = context?.applicationContext ?: appContext
        if (targetContext != null) {
            appContext = targetContext
        }
        if (activePlayers > 0) {
            pendingClear = true
            return
        }
        clearNowLocked(targetContext)
    }

    @Synchronized
    private fun clearIfPending(
        context: Context?,
        scheduledClearEpoch: Long,
        scheduledCache: SimpleCache?
    ) {
        if (activePlayers > 0 || !pendingClear || clearEpoch != scheduledClearEpoch || cache !== scheduledCache) {
            return
        }
        clearNowLocked(context)
    }

    @Synchronized
    fun seedContext(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    @Synchronized
    fun clearAsync(context: Context? = null) {
        val targetContext = context?.applicationContext ?: appContext
        if (targetContext != null) {
            appContext = targetContext
        }
        pendingClear = true
        val scheduledClearEpoch = clearEpoch
        val scheduledCache = cache
        cleanupScope.launch {
            clearIfPending(targetContext, scheduledClearEpoch, scheduledCache)
        }
    }
}

fun seedPlatformPlaybackCacheContext(context: Context) {
    PlaybackCache.seedContext(context)
}

actual fun clearPlatformPlaybackCache() {
    PlaybackCache.clear()
}

actual fun clearPlatformPlaybackCacheAsync() {
    PlaybackCache.clearAsync()
}

private object SubtitleFontFamilyCache {
    private val cache = mutableMapOf<Int, FontFamily>()

    @Synchronized
    fun get(context: Context, fontIndex: Int, weightIndex: Int): FontFamily {
        val normalizedWeight = weightIndex.coerceIn(0, 3)
        val cacheKey = fontIndex * 10 + normalizedWeight
        cache[cacheKey]?.let { return it }
        val appContext = context.applicationContext
        val assets = appContext.assets
        val family = when (fontIndex) {
            0 -> FontFamily.Serif
            1 -> runCatching {
                FontFamily(
                    Font("subtitle-fonts/fira_sans_300.ttf", assets, FontWeight.Light),
                    Font("subtitle-fonts/fira_sans.ttf", assets, FontWeight.Normal),
                    Font("subtitle-fonts/fira_sans_700.ttf", assets, FontWeight.Bold),
                    Font("subtitle-fonts/fira_sans_900.ttf", assets, FontWeight.Black)
                )
            }.getOrDefault(FontFamily.SansSerif)
            9 -> if (normalizedWeight != 2) {
                runCatching {
                    FontFamily(
                        Font("subtitle-fonts/comic_neue_300.ttf", assets, FontWeight.Light),
                        Font("subtitle-fonts/comic_neue.ttf", assets, FontWeight.Normal),
                        Font("subtitle-fonts/comic_neue_700.ttf", assets, FontWeight.Bold),
                        Font("subtitle-fonts/comic_neue_700.ttf", assets, FontWeight.Black)
                    )
                }.getOrDefault(FontFamily.Cursive)
            } else {
                FontFamily(ComposeTypeface(SubtitleTypefaceCache.get(appContext, fontIndex, normalizedWeight)))
            }
            else -> {
                val path = SubtitleTypefaceCache.assetPath(fontIndex)
                if (path != null) {
                    if (normalizedWeight == 0) {
                        runCatching { FontFamily(Font(path, assets, FontWeight.Normal)) }
                            .getOrDefault(FontFamily.SansSerif)
                    } else {
                        FontFamily(ComposeTypeface(SubtitleTypefaceCache.get(appContext, fontIndex, normalizedWeight)))
                    }
                } else FontFamily.SansSerif
            }
        }
        cache[cacheKey] = family
        return family
    }
}

@Composable
actual fun platformSubtitleFontFamily(fontIndex: Int, weightIndex: Int): FontFamily {
    val context = LocalContext.current
    return remember(fontIndex, weightIndex) {
        SubtitleFontFamilyCache.get(context, fontIndex, weightIndex)
    }
}

@Composable
actual fun PlatformSubtitlePreviewOverlay(
    recreateKey: Any?,
    content: @Composable () -> Unit
) {
    key(recreateKey) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val view = LocalView.current
            remember(view) {
                (view.parent as? DialogWindowProvider)?.window?.let(::configureSubtitlePreviewWindow)
                true
            }
            SideEffect {
                val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
                configureSubtitlePreviewWindow(window)
            }
            Box(Modifier.fillMaxSize().focusProperties { canFocus = false }) {
                content()
            }
        }
    }
}

private fun configureSubtitlePreviewWindow(window: Window) {
    window.setFlags(
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    )
    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    window.setLayout(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT
    )
    window.setDimAmount(0f)
    window.setBackgroundDrawableResource(android.R.color.transparent)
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
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = LocalAnimeTvColors.current
    val tokens = LocalAnimeTvTokens.current
    val showToast = LocalAppToast.current
    val coroutineScope = rememberCoroutineScope()
    val brightnessController = remember(context) { PlayerBrightnessController(context) }
    val volumeController = remember(context) { PlayerVolumeController(context) }
    val isLowRam = remember(context) {
        (context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.isLowRamDevice == true
    }
    val (autoMaxWidth, autoMaxHeight) = remember(context, isLowRam) {
        val dm = context.resources.displayMetrics
        val longSide = maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(1280)
        val shortSide = minOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(720)
        if (isLowRam) {
            minOf(longSide, 1280) to minOf(shortSide, 720)
        } else {
            minOf(longSide, 1920) to minOf(shortSide, 1080)
        }
    }

    DisposableEffect(brightnessController) {
        onDispose { brightnessController.reset() }
    }

    var positionMs by remember(selectedEpisodeId, url, headers) { mutableLongStateOf(startPositionMs) }
    var durationMs by remember(selectedEpisodeId, url, headers) { mutableLongStateOf(0L) }
    var bufferedPositionMs by remember(selectedEpisodeId, url, headers) { mutableLongStateOf(0L) }
    var playing by remember(selectedEpisodeId, url, headers) { mutableStateOf(true) }
    var isBuffering by remember(selectedEpisodeId, url, headers) { mutableStateOf(true) }
    var ended by remember(selectedEpisodeId, url, headers) { mutableStateOf(false) }
    var firstFrameRendered by remember(selectedEpisodeId, url, headers) { mutableStateOf(false) }
    var playbackErrorMessage by remember(selectedEpisodeId, url, headers) { mutableStateOf<String?>(null) }
    var statusText by remember(selectedEpisodeId, url, headers) { mutableStateOf<String?>("LOADING SERVER") }
    var detectedVideoHeight by remember(selectedEpisodeId, url, headers) { mutableIntStateOf(0) }
    var availableVideoHeights by remember(selectedEpisodeId, url, headers) { mutableStateOf<List<Int>>(emptyList()) }
    var currentTracks by remember(selectedEpisodeId, url, headers) { mutableStateOf(Tracks.EMPTY) }
    var activeCues by remember(selectedEpisodeId, url, headers) { mutableStateOf<List<Cue>>(emptyList()) }
    var retryCount by remember(selectedEpisodeId, url, headers) { mutableIntStateOf(0) }
    var lastErrorPositionMs by remember(selectedEpisodeId, url, headers) { mutableLongStateOf(-1L) }

    var osdState by remember(selectedEpisodeId, url, headers) { mutableStateOf<PlayerOsdHudState?>(null) }
    var osdNonce by remember(selectedEpisodeId, url, headers) { mutableIntStateOf(0) }
    var seekIndicatorSide by remember(selectedEpisodeId, url, headers) { mutableStateOf<Int?>(null) }
    var seekDebounceJob by remember(selectedEpisodeId, url, headers) { mutableStateOf<Job?>(null) }

    val latestShowToast = rememberUpdatedState(showToast)
    val latestOnDetectedVideoHeightsChanged = rememberUpdatedState(onDetectedVideoHeightsChanged)
    val latestOnAvailableAudioLanguagesChanged = rememberUpdatedState(onAvailableAudioLanguagesChanged)
    val latestOnProgress = rememberUpdatedState(onProgress)
    val latestOnEnded = rememberUpdatedState(onEnded)
    val latestHasNext = rememberUpdatedState(hasNext)
    val latestHasPrevious = rememberUpdatedState(hasPrevious)
    val latestPlaybackSpeed = rememberUpdatedState(playbackSpeed)
    val latestAutoClearPlaybackCache = rememberUpdatedState(autoClearPlaybackCache)
    val availableVideoHeightsState = rememberUpdatedState(availableVideoHeights)
    val detectedVideoHeightState = rememberUpdatedState(detectedVideoHeight)

    fun showOsdHud(state: PlayerOsdHudState) {
        osdState = state
        osdNonce += 1
    }

    val httpFactory = remember(context, selectedEpisodeId, url, headers, videoBuffer, progressiveCache, cacheSizeMb, isLowRam) {
        DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
    }
    val player = remember(context, selectedEpisodeId, url, headers, videoBuffer, progressiveCache, cacheSizeMb, isLowRam) {
        val upstreamFactory: DataSource.Factory = DefaultDataSource.Factory(appContext, httpFactory)
        val dataSourceFactory: DataSource.Factory = if (progressiveCache) {
            val cacheFactory = LazyCacheDataSourceFactory(appContext, cacheSizeMb, upstreamFactory)
            DataSource.Factory { SchemeBypassDataSource(cacheFactory.createDataSource(), upstreamFactory.createDataSource()) }
        } else upstreamFactory
        val mediaSourceFactory = DefaultMediaSourceFactory(appContext).setDataSourceFactory(dataSourceFactory)
        val bufferTier = videoBuffer.coerceIn(0, 4)
        val bufferDurations = if (isLowRam) {
            when (bufferTier) {
                0 -> intArrayOf(20_000, 20_000, 1_500, 3_000)
                1 -> intArrayOf(35_000, 35_000, 2_000, 4_000)
                2 -> intArrayOf(45_000, 45_000, 2_500, 5_000)
                3 -> intArrayOf(60_000, 60_000, 2_500, 5_000)
                else -> intArrayOf(90_000, 90_000, 2_500, 5_000)
            }
        } else {
            when (bufferTier) {
                0 -> intArrayOf(30_000, 30_000, 1_500, 3_000)
                1 -> intArrayOf(60_000, 60_000, 2_000, 4_000)
                2 -> intArrayOf(120_000, 120_000, 2_500, 5_000)
                3 -> intArrayOf(300_000, 300_000, 2_500, 5_000)
                else -> intArrayOf(600_000, 600_000, 2_500, 5_000)
            }
        }
        val backBufferDuration = if (isLowRam) {
            when (bufferTier) {
                0 -> 5_000
                1 -> 10_000
                2 -> 15_000
                3 -> 20_000
                else -> 30_000
            }
        } else {
            when (bufferTier) {
                0 -> 10_000
                1 -> 20_000
                2 -> 30_000
                3 -> 60_000
                else -> 120_000
            }
        }
        val targetBufferBytes = if (isLowRam) 24 * 1024 * 1024 else 48 * 1024 * 1024
        val loadControl = DefaultLoadControl.Builder()
            .setBackBuffer(backBufferDuration, true)
            .setBufferDurationsMs(bufferDurations[0], bufferDurations[1], bufferDurations[2], bufferDurations[3])
            .setTargetBufferBytes(targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val renderersFactory = DefaultRenderersFactory(appContext).setEnableDecoderFallback(true)
        val trackSelector = DefaultTrackSelector(appContext)
        ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        playing = isPlaying
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        isBuffering = playbackState == Player.STATE_BUFFERING
                        if (playbackState == Player.STATE_BUFFERING && duration <= 0L) {
                            statusText = "PREPARE VIDEO"
                        } else if (playbackState == Player.STATE_READY) {
                            statusText = null
                            isBuffering = false
                        }
                    }

                    override fun onRenderedFirstFrame() {
                        firstFrameRendered = true
                        statusText = null
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.height > 0) {
                            detectedVideoHeight = videoSize.height
                            latestOnDetectedVideoHeightsChanged.value
                                ?.invoke(videoSize.height, availableVideoHeightsState.value)
                        }
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        currentTracks = tracks
                        val audioLangs = mutableSetOf<String>()
                        val videoHeights = mutableListOf<Int>()
                        for (group in tracks.groups) {
                            when (group.type) {
                                C.TRACK_TYPE_AUDIO -> {
                                    for (i in 0 until group.length) {
                                        val fmt = group.getTrackFormat(i)
                                        fmt.language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let(audioLangs::add)
                                        fmt.label?.trim()?.lowercase()?.take(3)?.takeIf { it.isNotEmpty() }?.let(audioLangs::add)
                                    }
                                }
                                C.TRACK_TYPE_VIDEO -> {
                                    for (i in 0 until group.length) {
                                        val h = group.getTrackFormat(i).height
                                        if (h > 0) videoHeights += h
                                    }
                                }
                            }
                        }
                        val sortedHeights = videoHeights.distinct().sortedDescending()
                        availableVideoHeights = sortedHeights
                        latestOnDetectedVideoHeightsChanged.value
                            ?.invoke(detectedVideoHeightState.value, sortedHeights)
                        if (audioLangs.isNotEmpty()) {
                            latestOnAvailableAudioLanguagesChanged.value?.invoke(audioLangs)
                        }
                    }

                    override fun onCues(cueGroup: CueGroup) {
                        activeCues = cueGroup.cues
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        if (retryCount < 2) {
                            retryCount++
                            val shouldResume = playWhenReady
                            val resumePos = currentPosition.coerceAtLeast(0L)
                            lastErrorPositionMs = resumePos
                            seekTo(resumePos)
                            playWhenReady = shouldResume
                            prepare()
                        } else {
                            isBuffering = false
                            val msg = "Playback error: ${error.errorCodeName}"
                            playbackErrorMessage = msg
                            statusText = "PLAYBACK ERROR"
                            latestShowToast.value(msg)
                        }
                    }
                })
            }
    }

    val playerDisposed = remember(player) { AtomicBoolean(false) }
    var activePlayerOnProgress by remember(player) { mutableStateOf(onProgress) }
    SideEffect {
        if (!playerDisposed.get()) {
            activePlayerOnProgress = onProgress
        }
    }
    val skippedFillerRanges = remember(player, selectedEpisodeId, url) { mutableSetOf<SkipRange>() }

    DisposableEffect(player) {
        if (progressiveCache) {
            PlaybackCache.acquirePlayer()
        }
        onDispose {
            playerDisposed.set(true)
            seekDebounceJob?.cancel()
            seekDebounceJob = null
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.coerceAtLeast(0L)
            if (player.playbackState != Player.STATE_ENDED && dur > 0L && pos > 0L) {
                activePlayerOnProgress(pos, dur)
            }
            player.release()
            if (progressiveCache) {
                val hasPendingClear = PlaybackCache.releasePlayer()
                if (latestAutoClearPlaybackCache.value || hasPendingClear) {
                    PlaybackCache.clearAsync(appContext)
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val pos = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration.coerceAtLeast(0L)
                if (dur > 0L && pos > 0L) {
                    activePlayerOnProgress(pos, dur)
                }
                player.playWhenReady = false
                player.pause()
                playing = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun currentPosition(): Long = player.currentPosition.coerceAtLeast(0)
    fun currentDuration(): Long = player.duration.coerceAtLeast(0)

    fun clearSkippedFillersOutside(targetMs: Long) {
        val targetSec = targetMs / 1000.0
        skippedFillerRanges.removeAll { targetSec < it.startSeconds || targetSec >= it.endSeconds }
    }

    fun seekToImmediate(targetMs: Long, userInitiated: Boolean = true) {
        if (playerDisposed.get()) return
        seekDebounceJob?.cancel()
        seekDebounceJob = null
        val duration = currentDuration()
        val target = targetMs.coerceAtLeast(0).let { if (duration > 0) it.coerceAtMost(duration) else it }
        if (userInitiated) {
            clearSkippedFillersOutside(target)
        }
        positionMs = target
        player.seekTo(target)
    }

    fun seekToDebounced(targetMs: Long) {
        if (playerDisposed.get()) return
        val duration = currentDuration()
        val target = targetMs.coerceAtLeast(0).let { if (duration > 0) it.coerceAtMost(duration) else it }
        clearSkippedFillersOutside(target)
        positionMs = target
        seekDebounceJob?.cancel()
        seekDebounceJob = coroutineScope.launch {
            val currentJob = coroutineContext[Job]
            try {
                delay(500L)
                if (playerDisposed.get()) return@launch
                player.seekTo(target)
            } finally {
                if (seekDebounceJob === currentJob) {
                    seekDebounceJob = null
                }
            }
        }
    }

    fun setPlaying(shouldPlay: Boolean) {
        if (playerDisposed.get()) return
        player.playWhenReady = shouldPlay
    }

    val mediaSession = remember(context) { MediaSession(context, context.packageName) }
    val latestSetPlaying = rememberUpdatedState(newValue = { shouldPlay: Boolean -> setPlaying(shouldPlay) })
    val latestSeekTo = rememberUpdatedState(newValue = { targetMs: Long -> seekToImmediate(targetMs) })
    val latestEnded = rememberUpdatedState(ended)
    val latestOnNext = rememberUpdatedState(onNextEpisode)
    val latestOnPrevious = rememberUpdatedState(onPreviousEpisode)
    DisposableEffect(mediaSession) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            mediaSession.setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
        }
        mediaSession.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                if (latestEnded.value) {
                    latestSeekTo.value(0L)
                }
                latestSetPlaying.value(true)
            }
            override fun onPause() = latestSetPlaying.value(false)
            override fun onStop() = latestSetPlaying.value(false)
            override fun onSeekTo(pos: Long) = latestSeekTo.value(pos)
            override fun onSkipToNext() = latestOnNext.value.invoke()
            override fun onSkipToPrevious() = latestOnPrevious.value.invoke()
        })
        mediaSession.isActive = true
        onDispose {
            mediaSession.isActive = false
            mediaSession.release()
        }
    }

    LaunchedEffect(mediaSession, metadataTitle, metadataArtist, artworkUrl, durationMs) {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, metadataTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, metadataArtist)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, "$metadataTitle · $metadataArtist")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
        artworkUrl?.let {
            metadata.putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, it)
            metadata.putString(MediaMetadata.METADATA_KEY_ART_URI, it)
        }
        mediaSession.setMetadata(metadata.build())
    }

    LaunchedEffect(player, playbackSpeed) {
        player.setPlaybackSpeed(playbackSpeed)
    }

    var appliedUrl by remember(player) { mutableStateOf<String?>(null) }
    var appliedHeaders by remember(player) { mutableStateOf<Map<String, String>?>(null) }
    var appliedSubtitleUrls by remember(player) { mutableStateOf<List<String>>(emptyList()) }
    var appliedNonTranslatedUrls by remember(player) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(player, url, headers, subtitles, liveTranslatedCues.isNotEmpty()) {
        val subtitleUrls = subtitles.map { it.url }
        val nonTranslatedUrls = subtitles.filterNot { it.id.contains(":translated:") }.map { it.url }
        if (appliedUrl != url || appliedHeaders != headers) {
            val targetPos = positionMs.coerceAtLeast(0L)
            durationMs = 0L
            bufferedPositionMs = 0L
            playing = true
            isBuffering = true
            ended = false
            firstFrameRendered = false
            playbackErrorMessage = null
            statusText = "LOADING SERVER"
            detectedVideoHeight = 0
            availableVideoHeights = emptyList()
            currentTracks = Tracks.EMPTY
            activeCues = emptyList()
            osdState = null
            seekIndicatorSide = null
            seekDebounceJob?.cancel()
            seekDebounceJob = null
            retryCount = 0
            lastErrorPositionMs = -1L

            httpFactory.setDefaultRequestProperties(headers)
            player.setMediaItem(buildPlaybackMediaItem(url, subtitles), targetPos)
            player.playWhenReady = true
            player.prepare()
            appliedUrl = url
            appliedHeaders = headers
            appliedSubtitleUrls = subtitleUrls
            appliedNonTranslatedUrls = nonTranslatedUrls
        } else if (subtitleUrls != appliedSubtitleUrls &&
            !(liveTranslatedCues.isNotEmpty() && nonTranslatedUrls == appliedNonTranslatedUrls)
        ) {
            val resumeMs = player.currentPosition.coerceAtLeast(0L)
            val shouldPlay = player.playWhenReady
            player.setMediaItem(buildPlaybackMediaItem(url, subtitles), resumeMs)
            player.playWhenReady = shouldPlay
            player.prepare()
            appliedSubtitleUrls = subtitleUrls
            appliedNonTranslatedUrls = nonTranslatedUrls
        }
    }

    fun updateMediaSessionState(state: Int, position: Long, speed: Float) {
        val actions = PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_SEEK_TO or
            (if (latestHasNext.value) PlaybackState.ACTION_SKIP_TO_NEXT else 0L) or
            (if (latestHasPrevious.value) PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0L)
        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, position, speed, SystemClock.elapsedRealtime())
                .build()
        )
    }

    val effectiveSubtitleIndex = remember(
        subtitles,
        subtitleLanguage,
        subtitleVariant,
        selectedSubtitleIndexOverride
    ) {
        if (selectedSubtitleIndexOverride != null) {
            selectedSubtitleIndexOverride.takeIf { it in subtitles.indices } ?: -1
        } else {
            resolveAutoSubtitleIndex(subtitles, subtitleLanguage, subtitleVariant)
        }
    }

    LaunchedEffect(
        player, subtitles, subtitleLanguage, effectiveSubtitleIndex, audioLanguage,
        playbackQuality, currentTracks, availableVideoHeights, autoMaxWidth, autoMaxHeight
    ) {
        val disableTextTracks = subtitleLanguage.equals("nosub", ignoreCase = true) ||
            (subtitles.isNotEmpty() && effectiveSubtitleIndex < 0)
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, disableTextTracks)

        if (effectiveSubtitleIndex in subtitles.indices) {
            val targetTrack = subtitles[effectiveSubtitleIndex]
            builder.setPreferredTextLanguage(
                normalizeIsoLanguage(targetTrack.language).takeIf { it.isNotEmpty() }
            )
            findMatchingTextGroup(
                currentTracks,
                targetTrack,
                effectiveSubtitleIndex,
                subtitles.size
            )?.let { (group, trackIdx) ->
                builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIdx))
            }
        } else if (!disableTextTracks &&
            subtitleLanguage.isNotBlank() &&
            !subtitleLanguage.equals("hard", ignoreCase = true)
        ) {
            builder.setPreferredTextLanguage(
                normalizeIsoLanguage(subtitleLanguage).takeIf { it.isNotEmpty() }
            )
        }

        builder.setPreferredAudioLanguage(audioLanguage.takeIf { it.isNotBlank() })

        builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        val qualityTier = playbackQuality.coerceIn(0, 3)
        if (qualityTier == 0) {
            builder.setMinVideoSize(0, 0)
            builder.setMaxVideoSize(autoMaxWidth, autoMaxHeight)
        } else if (availableVideoHeights.isNotEmpty()) {
            val targetHeight = when (qualityTier) {
                1 -> availableVideoHeights.first()
                2 -> availableVideoHeights.firstOrNull { it <= 720 } ?: availableVideoHeights.last()
                else -> availableVideoHeights.firstOrNull { it <= 480 } ?: availableVideoHeights.last()
            }
            findMatchingVideoGroup(currentTracks, targetHeight)?.let { (group, trackIndices) ->
                builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndices))
            }
            builder.setMinVideoSize(0, 0)
            builder.setMaxVideoSize(Int.MAX_VALUE, targetHeight)
        } else {
            val fallbackMaxHeight = when (qualityTier) {
                1 -> Int.MAX_VALUE
                2 -> 720
                3 -> 480
                else -> Int.MAX_VALUE
            }
            builder.setMinVideoSize(0, 0)
            builder.setMaxVideoSize(Int.MAX_VALUE, fallbackMaxHeight)
        }
        val nextParams = builder.build()
        if (player.trackSelectionParameters != nextParams) {
            player.trackSelectionParameters = nextParams
        }
    }

    var endedReported by remember(player, selectedEpisodeId) { mutableStateOf(false) }
    LaunchedEffect(player, url, skipRanges, autoSkipIntro, skipFiller) {
        var lastReport = 0L
        var lastSessionState = -1
        var lastSessionSpeed = -1f
        var lastSessionNavMask = -1
        var lastSessionPos = -1L
        var lastSessionElapsedMs = 0L
        while (true) {
            delay(500)
            val isEnded = player.playbackState == Player.STATE_ENDED
            if (isEnded) {
                ended = true
                if (lastSessionState != PlaybackState.STATE_STOPPED) {
                    updateMediaSessionState(PlaybackState.STATE_STOPPED, currentPosition(), 0f)
                    lastSessionState = PlaybackState.STATE_STOPPED
                    lastSessionSpeed = 0f
                }
                if (!endedReported) {
                    latestOnProgress.value(currentPosition(), currentDuration())
                    latestOnEnded.value()
                    endedReported = true
                }
                continue
            }
            endedReported = false
            ended = false
            val position = currentPosition()
            if (retryCount > 0 && player.isPlaying &&
                (lastErrorPositionMs < 0L || kotlin.math.abs(position - lastErrorPositionMs) >= 10_000L)
            ) {
                retryCount = 0
                lastErrorPositionMs = -1L
            }
            val positionSeconds = position / 1000.0
            if (skipFiller) {
                val fillerSkip = skipRanges.firstOrNull { range ->
                    range.kind == SkipRange.Kind.FILLER &&
                        range !in skippedFillerRanges &&
                        positionSeconds >= range.startSeconds &&
                        positionSeconds < range.endSeconds
                }
                if (fillerSkip != null) {
                    skippedFillerRanges.add(fillerSkip)
                    seekToImmediate(((fillerSkip.endSeconds + 1.0) * 1000.0).toLong(), userInitiated = false)
                    showOsdHud(
                        PlayerOsdHudState(
                            icon = IconGlyphs.FastForward,
                            text = "Filler skipped",
                            progressPercent = 100f
                        )
                    )
                }
            }
            if (seekDebounceJob?.isActive != true) {
                positionMs = currentPosition()
            }
            durationMs = currentDuration()
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0)
            playing = player.isPlaying
            val playbackState = player.playbackState
            if (playbackState == Player.STATE_READY) {
                if (isBuffering) {
                    isBuffering = false
                    statusText = null
                }
                if (!firstFrameRendered && playing && currentPosition() > 250L && detectedVideoHeight > 0) {
                    firstFrameRendered = true
                    statusText = null
                }
            }
            val sessionState = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            val sessionSpeed = if (playing) latestPlaybackSpeed.value else 0f
            val navMask = (if (latestHasNext.value) 1 else 0) or (if (latestHasPrevious.value) 2 else 0)
            val nowElapsed = SystemClock.elapsedRealtime()
            val expectedPos = if (lastSessionState == PlaybackState.STATE_PLAYING && lastSessionPos >= 0L) {
                lastSessionPos + ((nowElapsed - lastSessionElapsedMs) * lastSessionSpeed).toLong()
            } else lastSessionPos
            if (
                sessionState != lastSessionState ||
                sessionSpeed != lastSessionSpeed ||
                navMask != lastSessionNavMask ||
                lastSessionPos < 0L ||
                abs(positionMs - expectedPos) >= 1_500L ||
                nowElapsed - lastSessionElapsedMs >= 5_000L
            ) {
                updateMediaSessionState(sessionState, positionMs, sessionSpeed)
                lastSessionState = sessionState
                lastSessionSpeed = sessionSpeed
                lastSessionNavMask = navMask
                lastSessionPos = positionMs
                lastSessionElapsedMs = nowElapsed
            }
            if (durationMs > 0L && (position - lastReport >= 10_000 || position < lastReport)) {
                latestOnProgress.value(position, durationMs)
                lastReport = position
            }
        }
    }

    LaunchedEffect(osdState, osdNonce) {
        if (osdState != null) {
            delay(1_500L)
            osdState = null
        }
    }

    LaunchedEffect(seekIndicatorSide) {
        if (seekIndicatorSide != null) {
            delay(400L)
            seekIndicatorSide = null
        }
    }

    val useLiveTranslatedOverlay = isLiveTranslatedOverlayActive(
        liveTranslatedCues = liveTranslatedCues,
        subtitles = subtitles,
        subtitleLanguage = subtitleLanguage,
        selectedSubtitleIndexOverride = selectedSubtitleIndexOverride
    )
    var livePosMs by remember(player, url) { mutableLongStateOf(positionMs.coerceAtLeast(0L)) }
    LaunchedEffect(player, url, useLiveTranslatedOverlay) {
        if (!useLiveTranslatedOverlay) return@LaunchedEffect
        while (true) {
            livePosMs = currentPosition()
            delay(150L)
        }
    }
    val selectedSubtitleLabel = if (useLiveTranslatedOverlay) {
        subtitles.firstOrNull { it.id.contains(":translated:") }?.label
            ?: "${subtitleLanguage.uppercase(Locale.ROOT)} (translating)"
    } else {
        subtitles.getOrNull(effectiveSubtitleIndex)?.let { track ->
            track.label.ifBlank { track.language.uppercase().ifBlank { "CC" } }
        }
    }
    val boldSpanWeight = subtitleBoldSpanWeight(subtitleStyle)
    val visibleRawCues = if (!useLiveTranslatedOverlay && effectiveSubtitleIndex >= 0) activeCues else emptyList()
    val hasBitmapCue = visibleRawCues.any { it.bitmap != null }
    val cueLines = remember(visibleRawCues, hasBitmapCue, boldSpanWeight, useLiveTranslatedOverlay, liveTranslatedCues, livePosMs) {
        when {
            useLiveTranslatedOverlay -> activeLiveSubtitleLines(liveTranslatedCues, livePosMs)
            hasBitmapCue -> emptyList()
            else -> visibleRawCues.mapNotNull { cue ->
                cue.text?.takeIf { it.isNotBlank() }?.toSubtitleAnnotatedString(boldSpanWeight)
            }
        }
    }
    val useComposeCueOverlay = cueLines.isNotEmpty() && (useLiveTranslatedOverlay || !hasBitmapCue)
    val showNativeSubtitleViewState = rememberUpdatedState(!useLiveTranslatedOverlay && !useComposeCueOverlay)
    val rootView = LocalView.current
    val density = LocalDensity.current
    var playerBoundsInRoot by remember { mutableStateOf<AndroidRect?>(null) }

    DisposableEffect(rootView, playerBoundsInRoot, disableTouchGestures) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bounds = playerBoundsInRoot
            if (!disableTouchGestures && bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                val edgeWidthPx = minOf(
                    with(density) { 40.dp.roundToPx() },
                    (bounds.width() * 0.15f).roundToInt()
                ).coerceAtLeast(1)
                val maxBandPx = with(density) { 200.dp.roundToPx() }
                val bandHeight = minOf(maxBandPx, bounds.height())
                val top = bounds.top + (bounds.height() - bandHeight) / 2
                val bottom = top + bandHeight
                rootView.systemGestureExclusionRects = listOf(
                    AndroidRect(bounds.left, top, bounds.left + edgeWidthPx, bottom),
                    AndroidRect(bounds.right - edgeWidthPx, top, bounds.right, bottom)
                )
            } else {
                rootView.systemGestureExclusionRects = emptyList()
            }
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                rootView.systemGestureExclusionRects = emptyList()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val rect = coords.boundsInRoot()
                val updated = AndroidRect(
                    rect.left.roundToInt(),
                    rect.top.roundToInt(),
                    rect.right.roundToInt(),
                    rect.bottom.roundToInt()
                )
                if (playerBoundsInRoot != updated) {
                    playerBoundsInRoot = updated
                }
            }
    ) {
        PlaybackOsdContent(
        metadataTitle = metadataTitle,
        episodeLabel = metadataArtist,
        metadataDescription = metadataDescription,
        metadataGenres = metadataGenres,
        artworkUrl = artworkUrl,
        firstFrameRendered = firstFrameRendered,
        hasNext = hasNext,
        hasPrevious = hasPrevious,
        positionMs = 0L,
        durationMs = 0L,
        bufferedPositionMs = 0L,
        positionMsProvider = { positionMs },
        durationMsProvider = { durationMs },
        bufferedPositionMsProvider = { bufferedPositionMs },
        isPlaying = playing,
        isLoading = isBuffering,
        isEnded = ended,
        statusTextOverride = statusText,
        errorMessage = playbackErrorMessage,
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
        selectedSubtitleLabel = selectedSubtitleLabel,
        subtitlesCount = subtitles.size,
        audioLanguageLabel = audioLanguageLabel,
        playbackQuality = playbackQuality,
        detectedVideoHeight = detectedVideoHeight,
        disableTouchGestures = disableTouchGestures,
        episodes = episodes,
        selectedEpisodeId = selectedEpisodeId,
        seasons = seasons,
        related = related,
        recommendations = recommendations,
        inWatchlist = inWatchlist,
        isTracked = isTracked,
        osdHudState = osdState,
        seekIndicatorSide = seekIndicatorSide,
        onShowOsdHud = { state -> showOsdHud(state) },
        onShowSeekIndicator = { seekIndicatorSide = it },
        onDebouncedSeek = { targetMs -> seekToDebounced(targetMs) },
        onImmediateSeek = { targetMs -> seekToImmediate(targetMs) },
        onTogglePlay = { _ ->
            if (ended) {
                seekToImmediate(0L)
                setPlaying(true)
            } else {
                setPlaying(!playing)
            }
        },
        onNextEpisode = onNextEpisode,
        onPreviousEpisode = onPreviousEpisode,
        onEpisodeSelected = onEpisodeSelected,
        onAnimeSelected = onAnimeSelected,
        onOpenSettings = onOpenSettings,
        onPlaybackSpeedDialogRequest = onPlaybackSpeedDialogRequest,
        onStreamServerDialogRequest = onStreamServerDialogRequest,
        onPlaybackQualityDialogRequest = onPlaybackQualityDialogRequest,
        onStreamTypeDialogRequest = onStreamTypeDialogRequest,
        onSubtitlesDialogRequest = { onSubtitlesDialogRequest?.invoke(effectiveSubtitleIndex) },
        onAudioLanguageDialogRequest = onAudioLanguageDialogRequest,
        onToggleWatchlist = onToggleWatchlist,
        onTrackingClick = onTrackingClick,
        onSearchGenre = onSearchGenre,
        onAdjustBrightness = { direction ->
            val brightnessLevel = brightnessController.adjust(direction)
            showOsdHud(
                PlayerOsdHudState(
                    icon = IconGlyphs.LightMode,
                    text = "Brightness",
                    progressPercent = floor((brightnessLevel / 255.0) * 100.0).toFloat().coerceIn(0f, 100f)
                )
            )
        },
        onAdjustVolume = { direction ->
            val volume = volumeController.adjust(direction)
            val volIcon = when {
                volume == 0 -> IconGlyphs.VolumeOff
                volume < 40 -> IconGlyphs.VolumeMute
                volume < 70 -> IconGlyphs.VolumeDown
                else -> IconGlyphs.VolumeUp
            }
            showOsdHud(
                PlayerOsdHudState(
                    icon = volIcon,
                    text = "Volume",
                    progressPercent = volume.toFloat().coerceIn(0f, 100f)
                )
            )
        },
        onBack = onBack,
        currentAnimeId = currentAnimeId,
        metadataFormat = metadataFormat,
        metadataQuality = metadataQuality,
        metadataRating = metadataRating,
        settingsOverlayOpen = settingsOverlayOpen,
        videoContent = {
            val primary1Argb = colors.primary1.toArgb()
            val accent1Argb = colors.accent1.toArgb()
            val screenHeightDp = tokens.screenHeight.value
            val showNativeSubtitles = !useLiveTranslatedOverlay && !useComposeCueOverlay
            Box(Modifier.fillMaxSize()) {
                key(selectedEpisodeId, url, headers) {
                    val appliedState = remember { PlayerViewAppliedState() }
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                this.player = player
                                useController = false
                                subtitleView?.visibility =
                                    if (showNativeSubtitleViewState.value) View.VISIBLE else View.GONE
                                applySubtitleStyle(this, subtitleStyle, primary1Argb, accent1Argb, tokens)
                                resizeMode = when (videoScale) {
                                    1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                setKeepContentOnPlayerReset(false)
                                isFocusable = false
                                isFocusableInTouchMode = false
                                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                                appliedState.player = player
                                appliedState.showNativeSubtitles = showNativeSubtitleViewState.value
                                appliedState.subtitleStyle = subtitleStyle
                                appliedState.primary1Argb = primary1Argb
                                appliedState.accent1Argb = accent1Argb
                                appliedState.screenHeightDp = screenHeightDp
                                appliedState.videoScale = videoScale
                                post {
                                    subtitleView?.visibility =
                                        if (showNativeSubtitleViewState.value) View.VISIBLE else View.GONE
                                    applySubtitleStyle(this, subtitleStyle, primary1Argb, accent1Argb, tokens)
                                }
                            }
                        },
                        update = {
                            if (appliedState.player !== player) {
                                it.player = player
                                appliedState.player = player
                            }
                            if (appliedState.showNativeSubtitles != showNativeSubtitles) {
                                it.subtitleView?.visibility =
                                    if (showNativeSubtitles) View.VISIBLE else View.GONE
                                appliedState.showNativeSubtitles = showNativeSubtitles
                            }
                            if (
                                appliedState.subtitleStyle != subtitleStyle ||
                                appliedState.primary1Argb != primary1Argb ||
                                appliedState.accent1Argb != accent1Argb ||
                                appliedState.screenHeightDp != screenHeightDp
                            ) {
                                applySubtitleStyle(it, subtitleStyle, primary1Argb, accent1Argb, tokens)
                                appliedState.subtitleStyle = subtitleStyle
                                appliedState.primary1Argb = primary1Argb
                                appliedState.accent1Argb = accent1Argb
                                appliedState.screenHeightDp = screenHeightDp
                            }
                            if (appliedState.videoScale != videoScale) {
                                it.resizeMode = when (videoScale) {
                                    1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                appliedState.videoScale = videoScale
                            }
                        },
                        onRelease = { it.player = null },
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties { canFocus = false }
                    )
                }
                if (useComposeCueOverlay) {
                    VttSubtitleCueOverlay(
                        cueLines = cueLines,
                        style = subtitleStyle,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    )
    }
}

private fun buildPlaybackMediaItem(
    url: String,
    subtitles: List<SubtitleTrack>
): MediaItem {
    val subtitleConfigs = subtitles.map { track ->
        val ext = track.url.substringBefore('?').substringAfterLast('.').lowercase(Locale.ROOT)
        val explicitMime = when (track.mimeType?.lowercase(Locale.ROOT)) {
            "text/x-ssa", "text/x-ass", "text/ssa", "text/ass", "application/x-ssa", "application/x-ass" ->
                MimeTypes.TEXT_SSA
            "application/x-subrip", "text/srt" -> MimeTypes.APPLICATION_SUBRIP
            "text/vtt" -> MimeTypes.TEXT_VTT
            else -> null
        }
        val mimeType = when (ext) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            else -> explicitMime ?: MimeTypes.TEXT_VTT
        }
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.url))
            .setMimeType(mimeType)
            .setLanguage(track.language)
            .setLabel(track.label)
            .setSelectionFlags(if (track.defaultSelected) C.SELECTION_FLAG_DEFAULT else 0)
            .build()
    }
    return MediaItem.Builder()
        .setUri(url)
        .apply {
            if (url.contains(".m3u8", ignoreCase = true) || url.contains("m3u8=1", ignoreCase = true)) {
                setMimeType(MimeTypes.APPLICATION_M3U8)
            }
        }
        .setSubtitleConfigurations(subtitleConfigs)
        .build()
}

private fun CharSequence.toSubtitleAnnotatedString(boldWeight: FontWeight): AnnotatedString {
    val rawText = toString()
    if (this !is Spanned) return AnnotatedString(rawText)
    return buildAnnotatedString {
        append(rawText)
        getSpans(0, rawText.length, Any::class.java).forEach { span ->
            val start = getSpanStart(span).coerceIn(0, rawText.length)
            val end = getSpanEnd(span).coerceIn(start, rawText.length)
            if (start >= end) return@forEach
            when (span) {
                is StyleSpan -> when (span.style) {
                    Typeface.BOLD -> addStyle(SpanStyle(fontWeight = boldWeight), start, end)
                    Typeface.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
                    Typeface.BOLD_ITALIC -> addStyle(
                        SpanStyle(fontWeight = boldWeight, fontStyle = FontStyle.Italic),
                        start,
                        end
                    )
                }
                is UnderlineSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, end)
            }
        }
    }
}

private fun findMatchingVideoGroup(
    tracks: Tracks,
    targetHeight: Int
): Pair<Tracks.Group, List<Int>>? {
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        val indices = (0 until group.length).filter { i ->
            group.getTrackFormat(i).height == targetHeight
        }
        if (indices.isNotEmpty()) {
            return group to indices
        }
    }
    return null
}

private val ISO3_TO_ISO2: Map<String, String> by lazy {
    buildMap {
        for (iso2 in Locale.getISOLanguages()) {
            runCatching { Locale.forLanguageTag(iso2).isO3Language.lowercase() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?.let { put(it, iso2) }
        }
        put("fre", "fr")
        put("ger", "de")
        put("chi", "zh")
        put("cze", "cs")
        put("dut", "nl")
        put("gre", "el")
        put("rum", "ro")
        put("slo", "sk")
        put("alb", "sq")
        put("arm", "hy")
        put("baq", "eu")
        put("bur", "my")
        put("geo", "ka")
        put("ice", "is")
        put("mac", "mk")
        put("mao", "mi")
        put("may", "ms")
        put("per", "fa")
        put("tib", "bo")
        put("wel", "cy")
    }
}

private val SUBTITLE_PAREN_VARIANT_REGEX = Regex("^.+?\\s*\\((.*)\\)$")

private fun normalizeIsoLanguageTag(raw: String?): String {
    val code = raw?.trim()?.lowercase()?.replace('_', '-').orEmpty()
    if (code.isEmpty()) return ""
    val parts = code.split('-')
    val primary = parts.firstOrNull().orEmpty()
    if (primary.isEmpty()) return ""
    val normalizedPrimary = ISO3_TO_ISO2[primary] ?: primary
    val subtags = parts.drop(1).filter { it.isNotEmpty() }
    return if (subtags.isEmpty()) normalizedPrimary else "$normalizedPrimary-${subtags.joinToString("-")}"
}

private fun normalizeIsoLanguage(raw: String?): String {
    val code = raw?.trim()?.lowercase()?.replace('_', '-').orEmpty()
    if (code.isEmpty()) return ""
    val primary = code.substringBefore('-')
    return ISO3_TO_ISO2[primary] ?: primary
}

private fun resolveAutoSubtitleIndex(
    subtitles: List<SubtitleTrack>,
    subtitleLanguage: String,
    subtitleVariant: String
): Int {
    if (subtitles.isEmpty() || subtitleLanguage.equals("nosub", ignoreCase = true)) return -1
    fun matchesVariant(track: SubtitleTrack): Boolean {
        val parenVariant = SUBTITLE_PAREN_VARIANT_REGEX.matchEntire(track.label.trim())
            ?.groupValues
            ?.getOrNull(1)
        return when (subtitleVariant.lowercase()) {
            "full" -> track.label.contains("full", ignoreCase = true) ||
                !track.label.contains("sign", ignoreCase = true)
            "signs only" -> track.label.contains("sign", ignoreCase = true)
            else -> subtitleVariant.isNotBlank() && (
                track.label.equals(subtitleVariant, ignoreCase = true) ||
                    parenVariant?.equals(subtitleVariant, ignoreCase = true) == true
                )
        }
    }
    val automaticEnglish = subtitleLanguage.isBlank() || subtitleLanguage.equals("hard", ignoreCase = true)
    val requestedTag = if (automaticEnglish) "en" else normalizeIsoLanguageTag(subtitleLanguage)
    val requestedNorm = if (automaticEnglish) "en" else normalizeIsoLanguage(subtitleLanguage)
    val hasRegionalTag = requestedTag.contains('-')
    fun matchesExactLanguage(track: SubtitleTrack): Boolean {
        val trackTag = normalizeIsoLanguageTag(track.language)
        return trackTag.isNotEmpty() && trackTag == requestedTag
    }
    fun matchesLanguage(track: SubtitleTrack): Boolean {
        val trackNorm = normalizeIsoLanguage(track.language)
        return trackNorm.isNotEmpty() && trackNorm == requestedNorm
    }
    val exactVariantIndex = subtitles.indexOfFirst { matchesExactLanguage(it) && matchesVariant(it) }
    val exactPreferredIndex = subtitles.indexOfFirst { !automaticEnglish && subtitleLanguage.isNotBlank() && matchesExactLanguage(it) }
    val variantIndex = subtitles.indexOfFirst { matchesLanguage(it) && matchesVariant(it) }
    val preferredIndex = subtitles.indexOfFirst { !automaticEnglish && subtitleLanguage.isNotBlank() && matchesLanguage(it) }
    val englishIndex = subtitles.indexOfFirst(::matchesLanguage)
    val defaultIndex = subtitles.indexOfFirst { it.defaultSelected }
    return when {
        exactVariantIndex >= 0 -> exactVariantIndex
        hasRegionalTag && exactPreferredIndex >= 0 -> exactPreferredIndex
        variantIndex >= 0 -> variantIndex
        exactPreferredIndex >= 0 -> exactPreferredIndex
        preferredIndex >= 0 -> preferredIndex
        automaticEnglish && englishIndex >= 0 -> englishIndex
        defaultIndex >= 0 -> defaultIndex
        subtitleLanguage.isBlank() -> 0
        else -> -1
    }
}

private fun findMatchingTextGroup(
    tracks: Tracks,
    target: SubtitleTrack,
    targetIndex: Int,
    externalSubtitlesCount: Int
): Pair<Tracks.Group, Int>? {
    val textPairs = mutableListOf<Pair<Tracks.Group, Int>>()
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_TEXT) continue
        for (i in 0 until group.length) {
            textPairs += group to i
        }
    }
    if (textPairs.isEmpty()) return null
    val externalPairs = if (externalSubtitlesCount > 0 && textPairs.size >= externalSubtitlesCount) {
        textPairs.subList(textPairs.size - externalSubtitlesCount, textPairs.size)
    } else {
        textPairs
    }
    val targetLangNorm = normalizeIsoLanguage(target.language)
    fun formatMatches(pair: Pair<Tracks.Group, Int>, requireLabel: Boolean): Boolean {
        val fmt = pair.first.getTrackFormat(pair.second)
        val labelMatches = !fmt.label.isNullOrBlank() && fmt.label.equals(target.label, ignoreCase = true)
        val fmtLangNorm = normalizeIsoLanguage(fmt.language)
        val langMatches = fmtLangNorm.isNotEmpty() && fmtLangNorm == targetLangNorm
        return if (requireLabel) {
            labelMatches && (langMatches || targetLangNorm.isEmpty())
        } else {
            labelMatches || (langMatches && target.label.isBlank())
        }
    }
    externalPairs.getOrNull(targetIndex)?.takeIf { formatMatches(it, requireLabel = false) }?.let { return it }
    externalPairs.firstOrNull { formatMatches(it, requireLabel = true) }?.let { return it }
    externalPairs.firstOrNull { formatMatches(it, requireLabel = false) }?.let { return it }
    textPairs.firstOrNull { formatMatches(it, requireLabel = true) }?.let { return it }
    return externalPairs.getOrNull(targetIndex) ?: textPairs.getOrNull(targetIndex)
}

private class PlayerViewAppliedState(
    var player: ExoPlayer? = null,
    var showNativeSubtitles: Boolean? = null,
    var subtitleStyle: Int = Int.MIN_VALUE,
    var primary1Argb: Int = 0,
    var accent1Argb: Int = 0,
    var screenHeightDp: Float = -1f,
    var videoScale: Int = -1
)

private class PlayerVolumeController(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager by lazy { appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var lastAppliedStreamVolume: Int = -1
    private var trackedPercent: Float = -1f

    fun adjust(direction: Int): Int {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val minimum = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maximum)
        } else 0
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(minimum, maximum)
        val span = (maximum - minimum).coerceAtLeast(1)

        // Preserve sub-step virtual percent while avoiding drift after hardware volume key presses.
        val basePercent = if (trackedPercent >= 0f && current == lastAppliedStreamVolume) {
            trackedPercent
        } else {
            ((current - minimum) * 100f / span).coerceIn(0f, 100f)
        }

        val updatedPercent = (basePercent + direction * 2f).coerceIn(0f, 100f)
        val updatedStream = (minimum + (updatedPercent * span / 100f).roundToInt())
            .coerceIn(minimum, maximum)

        if (updatedStream != current) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, updatedStream, 0)
        }
        val actualAfter = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(minimum, maximum)
        if (updatedStream != current && actualAfter == current) {
            lastAppliedStreamVolume = actualAfter
            val actualPercent = ((actualAfter - minimum) * 100f / span).coerceIn(0f, 100f)
            trackedPercent = actualPercent
            return actualPercent.roundToInt().coerceIn(0, 100)
        }
        lastAppliedStreamVolume = actualAfter
        trackedPercent = updatedPercent
        return updatedPercent.roundToInt().coerceIn(0, 100)
    }
}

private class PlayerBrightnessController(private val context: Context) {
    private var brightnessLevel: Int? = null

    fun adjust(direction: Int): Int {
        val activity = context.findActivity() ?: return 127
        val window = activity.window
        val attributes = window.attributes
        val current = brightnessLevel ?: resolveInitialBrightnessLevel(context, attributes)
        val updated = (current + direction * 5).coerceIn(0, 255)
        brightnessLevel = updated
        attributes.screenBrightness = updated / 255f
        window.attributes = attributes
        return updated
    }

    fun reset() {
        if (brightnessLevel == null) return
        val activity = context.findActivity() ?: return
        val window = activity.window
        val attributes = window.attributes
        if (attributes.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            attributes.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = attributes
        }
        brightnessLevel = null
    }
}

private fun resolveInitialBrightnessLevel(
    context: Context,
    attributes: WindowManager.LayoutParams
): Int {
    if (attributes.screenBrightness >= 0f) {
        return (attributes.screenBrightness.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    }
    val floatBrightness = runCatching {
        Settings.System.getFloat(context.contentResolver, "screen_brightness_float", Float.NaN)
    }.getOrDefault(Float.NaN)
    if (!floatBrightness.isNaN() && floatBrightness in 0f..1f) {
        return (floatBrightness * 255f).roundToInt().coerceIn(0, 255)
    }
    val intBrightness = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(-1)
    if (intBrightness >= 0) {
        val maxResId = Resources.getSystem().getIdentifier(
            "config_screenBrightnessSettingMaximum",
            "integer",
            "android"
        )
        val configMax = if (maxResId != 0) {
            runCatching { Resources.getSystem().getInteger(maxResId) }.getOrDefault(255)
        } else 255
        // Vendor panels (e.g., 12-bit 0..4095) may exceed framework configMax.
        val effectiveMax = when {
            intBrightness <= configMax -> configMax.coerceAtLeast(1)
            intBrightness <= 1023 -> 1023
            intBrightness <= 2047 -> 2047
            intBrightness <= 4095 -> 4095
            intBrightness <= 8191 -> 8191
            intBrightness <= 10000 -> 10000
            else -> intBrightness
        }
        val normalized = (intBrightness.toFloat() / effectiveMax).coerceIn(0f, 1f)
        return (normalized * 255f).roundToInt().coerceIn(0, 255)
    }
    return 127
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun applySubtitleStyle(
    playerView: PlayerView,
    style: Int,
    primary1Argb: Int,
    accent1Argb: Int,
    tokens: AnimeTvTokens
) {
    val subtitles = playerView.subtitleView ?: return
    val fontIndex = SubtitleStyleCatalog.selectedIndex(style, 0)
    val sizeIndex = SubtitleStyleCatalog.selectedIndex(style, 1)
    val weightIndex = SubtitleStyleCatalog.selectedIndex(style, 2)
    val backgroundIndex = SubtitleStyleCatalog.selectedIndex(style, 3)
    val colorIndex = SubtitleStyleCatalog.selectedIndex(style, 4)
    val opacityIndex = SubtitleStyleCatalog.selectedIndex(style, 5)
    val outlineIndex = SubtitleStyleCatalog.selectedIndex(style, 6)
    val typeface = SubtitleTypefaceCache.get(playerView.context, fontIndex, weightIndex)
    val palette = intArrayOf(
        AndroidColor.WHITE,
        AndroidColor.BLACK,
        AndroidColor.CYAN,
        AndroidColor.YELLOW,
        AndroidColor.RED,
        AndroidColor.GREEN,
        AndroidColor.rgb(102, 102, 255),
        primary1Argb,
        accent1Argb
    )
    val textOpacity = SubtitleStyleCatalog.resolveTextOpacity(opacityIndex)
    val baseTextColor = palette[colorIndex.coerceIn(palette.indices)]
    val foreground = AndroidColor.argb(
        (255 * textOpacity).toInt(),
        AndroidColor.red(baseTextColor),
        AndroidColor.green(baseTextColor),
        AndroidColor.blue(baseTextColor)
    )
    val backgroundOpacity = SubtitleStyleCatalog.resolveBackgroundOpacity(backgroundIndex)
    val background = AndroidColor.argb((255 * backgroundOpacity).toInt(), 0, 0, 0)
    val edgeType = if (outlineIndex == 0) CaptionStyleCompat.EDGE_TYPE_NONE
    else CaptionStyleCompat.EDGE_TYPE_OUTLINE
    val edgeColor = if (colorIndex in listOf(1, 6, 7)) AndroidColor.WHITE else AndroidColor.BLACK
    subtitles.setApplyEmbeddedFontSizes(false)
    subtitles.setStyle(
        CaptionStyleCompat(
            foreground,
            background,
            AndroidColor.TRANSPARENT,
            edgeType,
            edgeColor,
            typeface
        )
    )
    val subtitleSizeDp = when (sizeIndex) {
        0 -> tokens.fs30
        1 -> tokens.fs25
        2 -> tokens.fs20
        else -> tokens.fs30 + (tokens.fs7 / 3f)
    }
    val screenHeightDp = tokens.screenHeight.value.coerceAtLeast(1f)
    subtitles.setFractionalTextSize(subtitleSizeDp.value / screenHeightDp)
}

private object SubtitleTypefaceCache {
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
    private val firaSansWeights = listOf(
        "subtitle-fonts/fira_sans.ttf",
        "subtitle-fonts/fira_sans_700.ttf",
        "subtitle-fonts/fira_sans_900.ttf",
        "subtitle-fonts/fira_sans_300.ttf"
    )
    private val comicNeueWeights = listOf(
        "subtitle-fonts/comic_neue.ttf",
        "subtitle-fonts/comic_neue_700.ttf",
        "subtitle-fonts/comic_neue_700.ttf",
        "subtitle-fonts/comic_neue_300.ttf"
    )
    private val cache = mutableMapOf<Int, Typeface>()

    fun assetPath(fontIndex: Int): String? = files.getOrNull(fontIndex)

    @Synchronized
    fun get(context: Context, fontIndex: Int, weightIndex: Int): Typeface {
        val familyIndex = fontIndex.coerceIn(files.indices)
        val normalizedWeight = weightIndex.coerceIn(0, 3)
        val cacheKey = familyIndex * 10 + normalizedWeight
        cache[cacheKey]?.let { return it }
        val asset = when (familyIndex) {
            1 -> firaSansWeights[normalizedWeight]
            9 -> comicNeueWeights[normalizedWeight]
            else -> files[familyIndex]
        }
        val base = asset?.let { assetPath ->
            runCatching { Typeface.createFromAsset(context.assets, assetPath) }.getOrNull()
        } ?: Typeface.SERIF
        val weight = intArrayOf(400, 700, 900, 300)[normalizedWeight]
        val typeface = when {
            familyIndex == 1 -> base
            familyIndex == 9 && normalizedWeight != 2 -> base
            Build.VERSION.SDK_INT >= 28 -> Typeface.create(base, weight, false)
            else -> Typeface.create(base, if (normalizedWeight == 1 || normalizedWeight == 2) Typeface.BOLD else Typeface.NORMAL)
        }
        cache[cacheKey] = typeface
        return typeface
    }
}
