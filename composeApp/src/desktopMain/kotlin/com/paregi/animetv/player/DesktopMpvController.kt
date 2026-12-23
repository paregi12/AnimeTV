package com.paregi.animetv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.paregi.animetv.domain.SkipRange
import com.paregi.animetv.domain.SubtitleStyleCatalog
import com.paregi.animetv.domain.SubtitleTrack
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.io.Closeable
import java.io.File
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantReadWriteLock
import javax.swing.SwingUtilities
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

internal class DesktopMpvController(
    private val lib: LibMpvLibrary
) : Closeable {
    var frameBitmap by mutableStateOf<ImageBitmap?>(null)
        private set
    var firstFrameRendered by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var bufferedPositionMs by mutableLongStateOf(0L)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(true)
        private set
    var isEnded by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var volumePercent by mutableIntStateOf(100)
        private set
    var brightnessLevel by mutableIntStateOf(0)
        private set
    var detectedVideoHeight by mutableIntStateOf(0)
        private set
    var selectedSubtitleLabel by mutableStateOf<String?>(null)
        private set
    var effectiveSubtitleIndex by mutableIntStateOf(-1)
        private set

    private data class TrackPrefs(
        val subtitles: List<SubtitleTrack> = emptyList(),
        val subtitleLanguage: String = "",
        val subtitleVariant: String = "",
        val selectedSubtitleIndexOverride: Int? = null,
        val audioLanguage: String = ""
    )

    private data class SkipConfig(
        val ranges: List<SkipRange> = emptyList(),
        val autoSkipIntro: Boolean = false,
        val skipFiller: Boolean = false
    )

    private data class Callbacks(
        val onProgress: (Long, Long) -> Unit = { _, _ -> },
        val onEnded: () -> Unit = {},
        val onAudioLanguagesChanged: ((Set<String>) -> Unit)? = null,
        val onVideoHeightsChanged: ((Int, List<Int>) -> Unit)? = null
    )

    private val handleLock = ReentrantReadWriteLock()
    @Volatile private var mpv: Pointer? = null
    @Volatile private var renderCtx: Pointer? = null
    @Volatile private var initialized = false
    private val closed = AtomicBoolean(false)
    private val renderRequested = AtomicBoolean(false)
    private val renderSignal = Object()

    // Keep strong reference so JVM GC cannot collect the callback while libmpv holds it.
    private val updateCallback = object : MpvRenderUpdateCallback {
        override fun onUpdate(ctx: Pointer?) {
            requestRender()
        }
    }

    private var eventThread: Thread? = null
    private var renderThread: Thread? = null

    @Volatile private var targetWidth = 1280
    @Volatile private var targetHeight = 720
    @Volatile private var callbacks = Callbacks()
    @Volatile private var trackPrefs = TrackPrefs()
    @Volatile private var skipConfig = SkipConfig()
    @Volatile private var currentUrl: String = ""
    @Volatile private var currentHeaders: Map<String, String> = emptyMap()
    private val loadGeneration = AtomicLong(0L)
    private val skippedRangeKeys = ConcurrentHashMap.newKeySet<String>()
    private val externalSubTrackIds = ConcurrentHashMap<Int, Int>()
    private val addedSubUrls = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var pendingSubTrackPath: String? = null
    private val lastProgressEmitMs = AtomicLong(0L)
    private val endReported = AtomicBoolean(false)
    private val lastNonZeroVolume = AtomicLong(100L)

    // Accessed only on the render thread.
    private val swApiTypeMem = cStringMemory(MpvConst.RENDER_API_TYPE_SW)
    private val swFormatMem = cStringMemory("bgr0")
    private val swSizeMem = Memory(8L)
    private val swStrideMem = Memory(Native.SIZE_T_SIZE.toLong())
    private var pixelMem: Memory? = null
    private var pixelBytes: ByteArray = ByteArray(0)

    @Volatile private var videoPaused = false
    @Volatile private var pausedForCache = false
    @Volatile private var coreIdle = true
    @Volatile private var endedFlag = false
    @Volatile private var latestPosMs = 0L
    @Volatile private var latestDurationMs = 0L

    fun updateCallbacks(
        onProgress: (Long, Long) -> Unit,
        onEnded: () -> Unit,
        onAvailableAudioLanguagesChanged: ((Set<String>) -> Unit)?,
        onDetectedVideoHeightsChanged: ((Int, List<Int>) -> Unit)?
    ) {
        callbacks = Callbacks(
            onProgress = onProgress,
            onEnded = onEnded,
            onAudioLanguagesChanged = onAvailableAudioLanguagesChanged,
            onVideoHeightsChanged = onDetectedVideoHeightsChanged
        )
    }

    fun start(progressiveCache: Boolean, cacheSizeMb: Int): Boolean {
        handleLock.write {
            if (closed.get() || initialized) return initialized
            val handle = lib.mpv_create() ?: run {
                errorMessage = "Could not create libmpv instance"
                return false
            }
            mpv = handle
            setOptionUnsafe(handle, "vo", "libmpv")
            setOptionUnsafe(handle, "hwdec", "auto-safe")
            setOptionUnsafe(handle, "terminal", "no")
            setOptionUnsafe(handle, "osc", "no")
            setOptionUnsafe(handle, "osd-level", "0")
            setOptionUnsafe(handle, "input-default-bindings", "no")
            setOptionUnsafe(handle, "input-vo-keyboard", "no")
            setOptionUnsafe(handle, "keep-open", "no")
            setOptionUnsafe(handle, "audio-display", "no")
            setOptionUnsafe(handle, "sub-auto", "no")
            setOptionUnsafe(handle, "ytdl", "no")
            setOptionUnsafe(handle, "cache", "yes")
            val cacheBytes = (cacheSizeMb.coerceIn(5, 150) * 1024L * 1024L).toString()
            setOptionUnsafe(handle, "demuxer-max-bytes", cacheBytes)
            setOptionUnsafe(
                handle,
                "demuxer-max-back-bytes",
                if (progressiveCache) cacheBytes else (24L * 1024L * 1024L).toString()
            )

            val initCode = lib.mpv_initialize(handle)
            if (initCode < 0) {
                errorMessage = "libmpv init failed: ${lib.mpv_error_string(initCode) ?: initCode}"
                lib.mpv_terminate_destroy(handle)
                mpv = null
                return false
            }

            lib.mpv_observe_property(handle, OBS_TIME_POS, "time-pos", MpvConst.FORMAT_DOUBLE)
            lib.mpv_observe_property(handle, OBS_DURATION, "duration", MpvConst.FORMAT_DOUBLE)
            lib.mpv_observe_property(handle, OBS_CACHE_TIME, "demuxer-cache-time", MpvConst.FORMAT_DOUBLE)
            lib.mpv_observe_property(handle, OBS_PAUSE, "pause", MpvConst.FORMAT_FLAG)
            lib.mpv_observe_property(handle, OBS_CACHE_PAUSE, "paused-for-cache", MpvConst.FORMAT_FLAG)
            lib.mpv_observe_property(handle, OBS_CORE_IDLE, "core-idle", MpvConst.FORMAT_FLAG)
            lib.mpv_observe_property(handle, OBS_VIDEO_HEIGHT, "height", MpvConst.FORMAT_INT64)
            lib.mpv_observe_property(handle, OBS_VOLUME, "volume", MpvConst.FORMAT_DOUBLE)
            lib.mpv_observe_property(handle, OBS_TRACK_LIST_COUNT, "track-list/count", MpvConst.FORMAT_INT64)

            val createParams = MpvRenderParam().toArray(2) as Array<MpvRenderParam>
            createParams[0].type = MpvConst.RENDER_PARAM_API_TYPE
            createParams[0].data = swApiTypeMem
            createParams[1].type = MpvConst.RENDER_PARAM_INVALID
            createParams[1].data = null
            createParams.forEach { it.write() }

            val ctxRef = PointerByReference()
            val renderCode = lib.mpv_render_context_create(ctxRef, handle, createParams[0].pointer)
            val createdCtx = ctxRef.value
            if (renderCode < 0 || createdCtx == null) {
                errorMessage = "libmpv SW renderer init failed: ${lib.mpv_error_string(renderCode) ?: renderCode}"
                lib.mpv_terminate_destroy(handle)
                mpv = null
                return false
            }
            renderCtx = createdCtx
            lib.mpv_render_context_set_update_callback(createdCtx, updateCallback, null)
            initialized = true

            eventThread = Thread(::eventLoop, "DesktopMpv-Events").apply {
                isDaemon = true
                start()
            }
            renderThread = Thread(::renderLoop, "DesktopMpv-Render").apply {
                isDaemon = true
                start()
            }
            return true
        }
    }

    fun setRenderSize(widthPx: Int, heightPx: Int) {
        val w = widthPx.coerceIn(2, MAX_RENDER_WIDTH).let { it and 1.inv() }.coerceAtLeast(2)
        val h = heightPx.coerceIn(2, MAX_RENDER_HEIGHT).let { it and 1.inv() }.coerceAtLeast(2)
        if (w != targetWidth || h != targetHeight) {
            targetWidth = w
            targetHeight = h
            requestRender()
        }
    }

    fun load(
        url: String,
        headers: Map<String, String>,
        subtitles: List<SubtitleTrack>,
        startPositionMs: Long,
        subtitleLanguage: String,
        subtitleVariant: String,
        selectedSubtitleIndexOverride: Int?,
        audioLanguage: String,
        skipRanges: List<SkipRange>,
        autoSkipIntro: Boolean,
        skipFiller: Boolean
    ) {
        if (closed.get()) return
        trackPrefs = TrackPrefs(
            subtitles = subtitles,
            subtitleLanguage = subtitleLanguage,
            subtitleVariant = subtitleVariant,
            selectedSubtitleIndexOverride = selectedSubtitleIndexOverride,
            audioLanguage = audioLanguage
        )
        skipConfig = SkipConfig(skipRanges, autoSkipIntro, skipFiller)
        if (url == currentUrl && headers == currentHeaders) return

        currentUrl = url
        currentHeaders = headers
        loadGeneration.incrementAndGet()
        val startMs = startPositionMs.coerceAtLeast(0L)
        latestPosMs = startMs
        latestDurationMs = 0L
        endedFlag = false
        firstFrameRendered = false
        frameBitmap = null
        positionMs = startMs
        durationMs = 0L
        bufferedPositionMs = 0L
        isBuffering = true
        isEnded = false
        errorMessage = null
        detectedVideoHeight = 0
        selectedSubtitleLabel = null
        effectiveSubtitleIndex = -1
        skippedRangeKeys.clear()
        externalSubTrackIds.clear()
        addedSubUrls.clear()
        pendingSubTrackPath = null
        endReported.set(false)
        lastProgressEmitMs.set(0L)

        withHandle { handle ->
            applyHeadersUnsafe(handle, headers)
            lib.mpv_set_property_string(handle, "start", if (startMs > 0L) "+${startMs / 1000.0}" else "none")
            setPropertyFlagUnsafe(handle, "pause", false)
            lib.mpv_command_async(handle, 0L, arrayOf("loadfile", url, "replace", null))
        }
    }

    fun updateSkipConfig(skipRanges: List<SkipRange>, autoSkipIntro: Boolean, skipFiller: Boolean) {
        skipConfig = SkipConfig(skipRanges, autoSkipIntro, skipFiller)
    }

    fun updateTrackPreferences(
        subtitles: List<SubtitleTrack>,
        subtitleLanguage: String,
        subtitleVariant: String,
        selectedSubtitleIndexOverride: Int?,
        audioLanguage: String
    ) {
        val prev = trackPrefs
        val next = TrackPrefs(
            subtitles = subtitles,
            subtitleLanguage = subtitleLanguage,
            subtitleVariant = subtitleVariant,
            selectedSubtitleIndexOverride = selectedSubtitleIndexOverride,
            audioLanguage = audioLanguage
        )
        trackPrefs = next
        val subChanged = prev.subtitles != next.subtitles ||
            prev.subtitleLanguage != next.subtitleLanguage ||
            prev.subtitleVariant != next.subtitleVariant ||
            prev.selectedSubtitleIndexOverride != next.selectedSubtitleIndexOverride
        val audioChanged = prev.audioLanguage != next.audioLanguage
        if (subChanged && initialized && !closed.get()) {
            applySubtitleSelection(next)
        }
        if (audioChanged && initialized && !closed.get()) {
            applyAudioSelection(next.audioLanguage)
        }
    }

    fun setSpeed(speed: Float) {
        setPropertyDouble("speed", speed.toDouble().coerceIn(0.25, 4.0))
    }

    fun setLoopFile(loop: Boolean) {
        setPropertyString("loop-file", if (loop) "inf" else "no")
    }

    fun setMuted(muted: Boolean) {
        setPropertyFlag("mute", muted)
    }

    fun setSubtitlesVisible(visible: Boolean) {
        setPropertyFlag("sub-visibility", visible)
    }

    fun setVideoScale(videoScale: Int) {
        when (videoScale) {
            1 -> {
                setPropertyString("keepaspect", "yes")
                setPropertyDouble("panscan", 1.0)
            }
            2 -> {
                setPropertyString("keepaspect", "no")
                setPropertyDouble("panscan", 0.0)
            }
            else -> {
                setPropertyString("keepaspect", "yes")
                setPropertyDouble("panscan", 0.0)
            }
        }
    }

    fun applySubtitleStyle(style: Int, primary1: Color, accent1: Color) {
        val fontIdx = SubtitleStyleCatalog.selectedIndex(style, 0)
        val sizeIdx = SubtitleStyleCatalog.selectedIndex(style, 1)
        val weightIdx = SubtitleStyleCatalog.selectedIndex(style, 2)
        val bgIdx = SubtitleStyleCatalog.selectedIndex(style, 3)
        val colorIdx = SubtitleStyleCatalog.selectedIndex(style, 4)
        val opacityIdx = SubtitleStyleCatalog.selectedIndex(style, 5)
        val outlineIdx = SubtitleStyleCatalog.selectedIndex(style, 6)

        val fontName = when (fontIdx) {
            0 -> "Serif"
            1 -> "Fira Sans"
            2 -> "Itim"
            3 -> "Salsa"
            4 -> "Outfit"
            5 -> "Merriweather"
            6 -> "Cantora One"
            7 -> "Open Sans"
            8 -> "Ruluko"
            9 -> "Comic Neue"
            else -> "Sans"
        }
        val fontSize = when (sizeIdx) {
            0 -> 50
            1 -> 42
            2 -> 34
            3 -> 58
            else -> 42
        }
        val textColor = SubtitleStyleCatalog.resolveColor(colorIdx, primary1, accent1)
        val textOpacity = SubtitleStyleCatalog.resolveTextOpacity(opacityIdx)
        val bgOpacity = SubtitleStyleCatalog.resolveBackgroundOpacity(bgIdx)
        val outlineColor = SubtitleStyleCatalog.resolveOutlineColor(colorIdx)
        val borderSize = when (outlineIdx) {
            0 -> 0.0
            1 -> 1.5
            2 -> 2.5
            3 -> 3.5
            4 -> 4.5
            else -> 2.0
        }

        withHandle { handle ->
            lib.mpv_set_property_string(handle, "sub-font", fontName)
            setPropertyIntUnsafe(handle, "sub-font-size", fontSize)
            setPropertyFlagUnsafe(handle, "sub-bold", weightIdx == 1 || weightIdx == 2)
            lib.mpv_set_property_string(
                handle,
                "sub-border-style",
                if (bgIdx > 0) "background-box" else "outline-and-shadow"
            )
            lib.mpv_set_property_string(handle, "sub-color", toMpvHex(textColor, textOpacity))
            lib.mpv_set_property_string(handle, "sub-back-color", toMpvHex(Color.Black, bgOpacity))
            lib.mpv_set_property_string(handle, "sub-border-color", toMpvHex(outlineColor, 1f))
            setPropertyDoubleUnsafe(handle, "sub-border-size", borderSize)
        }
    }

    fun requestPlaying(play: Boolean) {
        if (endedFlag && play) {
            seekTo(0L)
            endedFlag = false
            endReported.set(false)
            postUi { isEnded = false }
        }
        setPropertyFlag("pause", !play)
    }

    fun seekTo(targetMs: Long) {
        val dur = latestDurationMs
        val clamped = if (dur > 0L) targetMs.coerceIn(0L, dur) else targetMs.coerceAtLeast(0L)
        latestPosMs = clamped
        postUi { positionMs = clamped }
        commandAsync("seek", (clamped / 1000.0).toString(), "absolute")
    }

    fun adjustVolume(direction: Int): Int {
        val next = (volumePercent + direction * 5).coerceIn(0, 100)
        if (next > 0) lastNonZeroVolume.set(next.toLong())
        volumePercent = next
        setPropertyDouble("volume", next.toDouble())
        return next
    }

    fun toggleMute(): Int {
        val next = if (volumePercent > 0) {
            lastNonZeroVolume.set(volumePercent.toLong())
            0
        } else {
            lastNonZeroVolume.get().toInt().coerceIn(5, 100)
        }
        volumePercent = next
        setPropertyDouble("volume", next.toDouble())
        return next
    }

    fun adjustBrightness(direction: Int): Int {
        val next = (brightnessLevel + direction * 10).coerceIn(-100, 100)
        brightnessLevel = next
        setPropertyInt("brightness", next)
        return ((next + 100) / 2).coerceIn(0, 100)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val eThread: Thread?
        val rThread: Thread?
        val rCtx: Pointer?
        val handle: Pointer?
        synchronized(renderSignal) { renderSignal.notifyAll() }
        handleLock.write {
            eThread = eventThread
            rThread = renderThread
            rCtx = renderCtx
            handle = mpv
            initialized = false
            eventThread = null
            renderThread = null
        }
        if (rCtx != null) {
            runCatching { lib.mpv_render_context_set_update_callback(rCtx, null, null) }
        }
        if (handle != null) {
            runCatching { lib.mpv_wakeup(handle) }
        }
        if (SwingUtilities.isEventDispatchThread()) {
            frameBitmap = null
        } else {
            SwingUtilities.invokeLater { frameBitmap = null }
        }
        // Wait for both native loops off the UI thread so handles are never freed while in use.
        Thread({
            joinUninterruptibly(rThread)
            joinUninterruptibly(eThread)
            handleLock.write {
                val ctxToFree = renderCtx
                val handleToFree = mpv
                renderCtx = null
                mpv = null
                if (ctxToFree != null) {
                    runCatching { lib.mpv_render_context_free(ctxToFree) }
                }
                if (handleToFree != null) {
                    runCatching { lib.mpv_terminate_destroy(handleToFree) }
                }
            }
            pixelMem = null
            pixelBytes = ByteArray(0)
        }, "DesktopMpv-Shutdown").apply {
            isDaemon = true
            start()
        }
    }

    private fun joinUninterruptibly(thread: Thread?) {
        if (thread == null || thread === Thread.currentThread()) return
        while (thread.isAlive) {
            try {
                thread.join()
            } catch (_: InterruptedException) {
                // Keep waiting until native thread exits before freeing handles.
            }
        }
    }

    private fun requestRender() {
        if (closed.get()) return
        renderRequested.set(true)
        synchronized(renderSignal) { renderSignal.notifyAll() }
    }

    private fun renderLoop() {
        val renderParams = MpvRenderParam().toArray(5) as Array<MpvRenderParam>
        renderParams[0].type = MpvConst.RENDER_PARAM_SW_SIZE
        renderParams[0].data = swSizeMem
        renderParams[1].type = MpvConst.RENDER_PARAM_SW_FORMAT
        renderParams[1].data = swFormatMem
        renderParams[2].type = MpvConst.RENDER_PARAM_SW_STRIDE
        renderParams[2].data = swStrideMem
        renderParams[3].type = MpvConst.RENDER_PARAM_SW_POINTER
        renderParams[4].type = MpvConst.RENDER_PARAM_INVALID
        renderParams[4].data = null

        while (!closed.get()) {
            synchronized(renderSignal) {
                while (!closed.get() && !renderRequested.getAndSet(false)) {
                    runCatching { renderSignal.wait(200L) }
                }
            }
            if (closed.get()) break
            val ctx = renderCtx ?: continue
            val gen = loadGeneration.get()
            val flags = lib.mpv_render_context_update(ctx)
            if ((flags and MpvConst.RENDER_UPDATE_FRAME) == 0L) continue

            val w = targetWidth
            val h = targetHeight
            val stride = w * 4
            val byteCount = stride * h
            var mem = pixelMem
            if (mem == null || mem.size() < byteCount.toLong()) {
                mem = Memory(byteCount.toLong())
                pixelMem = mem
            }
            if (pixelBytes.size != byteCount) {
                pixelBytes = ByteArray(byteCount)
            }
            swSizeMem.setInt(0L, w)
            swSizeMem.setInt(4L, h)
            if (Native.SIZE_T_SIZE == 8) {
                swStrideMem.setLong(0L, stride.toLong())
            } else {
                swStrideMem.setInt(0L, stride)
            }
            renderParams[3].data = mem
            renderParams.forEach { it.write() }

            val rc = lib.mpv_render_context_render(ctx, renderParams[0].pointer)
            if (rc < 0 || closed.get()) continue

            mem.read(0L, pixelBytes, 0, byteCount)
            val info = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            val image = runCatching { Image.makeRaster(info, pixelBytes, stride).toComposeImageBitmap() }
                .getOrNull() ?: continue
            postUiForGen(gen) {
                frameBitmap = image
                if (!firstFrameRendered) {
                    firstFrameRendered = true
                }
            }
        }
    }

    private fun eventLoop() {
        while (!closed.get()) {
            val handle = mpv ?: break
            val ptr = lib.mpv_wait_event(handle, 0.05) ?: continue
            val event = MpvEvent(ptr)
            val gen = loadGeneration.get()
            when (event.eventId) {
                MpvConst.EVENT_NONE -> continue
                MpvConst.EVENT_SHUTDOWN -> break
                MpvConst.EVENT_START_FILE -> {
                    endedFlag = false
                    endReported.set(false)
                    postUiForGen(gen) {
                        isBuffering = true
                        isEnded = false
                    }
                }
                MpvConst.EVENT_FILE_LOADED -> {
                    postUiForGen(gen) { isBuffering = false }
                    onFileLoaded(gen)
                }
                MpvConst.EVENT_SEEK -> {
                    postUiForGen(gen) { isBuffering = true }
                }
                MpvConst.EVENT_PLAYBACK_RESTART -> {
                    postUiForGen(gen) { isBuffering = false }
                    updatePlayingState(gen)
                    requestRender()
                }
                MpvConst.EVENT_VIDEO_RECONFIG -> {
                    inspectTracksAndVideo(gen)
                    requestRender()
                }
                MpvConst.EVENT_END_FILE -> {
                    val dataPtr = event.data ?: continue
                    val endFile = MpvEventEndFile(dataPtr)
                    when (endFile.reason) {
                        MpvConst.END_FILE_REASON_EOF -> {
                            endedFlag = true
                            emitProgress(gen, force = true)
                            val shouldEnd = endReported.compareAndSet(false, true)
                            postUiForGen(gen) {
                                isPlaying = false
                                isBuffering = false
                                isEnded = true
                                if (shouldEnd) callbacks.onEnded()
                            }
                        }
                        MpvConst.END_FILE_REASON_ERROR -> {
                            val detail = lib.mpv_error_string(endFile.error) ?: "code ${endFile.error}"
                            postUiForGen(gen) {
                                isPlaying = false
                                isBuffering = false
                                errorMessage = "Playback failed ($detail)"
                            }
                        }
                    }
                }
                MpvConst.EVENT_PROPERTY_CHANGE -> {
                    val dataPtr = event.data ?: continue
                    handlePropertyChange(gen, event.replyUserdata, MpvEventProperty(dataPtr))
                }
            }
        }
    }

    private fun onFileLoaded(gen: Long) {
        val prefs = trackPrefs
        externalSubTrackIds.clear()
        addedSubUrls.clear()
        pendingSubTrackPath = null
        val subs = prefs.subtitles
        val targetIndex = resolveSubtitleIndex(prefs)
        val targetPath = subs.getOrNull(targetIndex)?.let { resolveMpvSubPath(it.url) }
        // Queue the target track last with "select" so earlier "auto" adds cannot override it.
        subs.forEachIndexed { index, track ->
            if (index == targetIndex) return@forEachIndexed
            val mpvPath = resolveMpvSubPath(track.url)
            if (mpvPath == targetPath) return@forEachIndexed
            if (addedSubUrls.add(mpvPath)) {
                commandAsync("sub-add", mpvPath, "auto", track.label, track.language)
            }
        }
        if (targetIndex in subs.indices && targetPath != null && addedSubUrls.add(targetPath)) {
            val target = subs[targetIndex]
            pendingSubTrackPath = targetPath
            commandAsync("sub-add", targetPath, "select", target.label, target.language)
        } else if (targetIndex < 0) {
            commandAsync("set", "sid", "no")
        }
        inspectTracksAndVideo(gen)
        val targetLabel = subs.getOrNull(targetIndex)?.let { it.label.ifBlank { it.language } }
        postUiForGen(gen) {
            selectedSubtitleLabel = targetLabel
            effectiveSubtitleIndex = targetIndex
        }
        applyAudioSelection(prefs.audioLanguage)
        updatePlayingState(gen)
    }

    private fun handlePropertyChange(gen: Long, replyUserdata: Long, prop: MpvEventProperty) {
        val data = prop.data
        when (replyUserdata) {
            OBS_TIME_POS -> if (prop.format == MpvConst.FORMAT_DOUBLE && data != null) {
                val seconds = data.getDouble(0L)
                if (!seconds.isFinite()) return
                val ms = (seconds * 1000.0).roundToLong().coerceAtLeast(0L)
                latestPosMs = ms
                postUiForGen(gen) { positionMs = ms }
                maybeAutoSkip(ms)
                emitProgress(gen, force = false)
            }
            OBS_DURATION -> if (prop.format == MpvConst.FORMAT_DOUBLE && data != null) {
                val seconds = data.getDouble(0L)
                if (!seconds.isFinite()) return
                val ms = (seconds * 1000.0).roundToLong().coerceAtLeast(0L)
                latestDurationMs = ms
                postUiForGen(gen) { durationMs = ms }
            }
            OBS_CACHE_TIME -> if (prop.format == MpvConst.FORMAT_DOUBLE && data != null) {
                val seconds = data.getDouble(0L)
                if (!seconds.isFinite()) return
                val ms = (seconds * 1000.0).roundToLong().coerceAtLeast(0L)
                postUiForGen(gen) { bufferedPositionMs = ms }
            }
            OBS_PAUSE -> if (prop.format == MpvConst.FORMAT_FLAG && data != null) {
                videoPaused = data.getInt(0L) != 0
                updatePlayingState(gen)
            }
            OBS_CACHE_PAUSE -> if (prop.format == MpvConst.FORMAT_FLAG && data != null) {
                val buffering = data.getInt(0L) != 0
                pausedForCache = buffering
                postUiForGen(gen) { isBuffering = buffering }
                updatePlayingState(gen)
            }
            OBS_CORE_IDLE -> if (prop.format == MpvConst.FORMAT_FLAG && data != null) {
                coreIdle = data.getInt(0L) != 0
                updatePlayingState(gen)
            }
            OBS_VIDEO_HEIGHT -> if (prop.format == MpvConst.FORMAT_INT64 && data != null) {
                val h = data.getLong(0L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                if (h > 0) {
                    postUiForGen(gen) {
                        if (h != detectedVideoHeight) {
                            detectedVideoHeight = h
                            callbacks.onVideoHeightsChanged?.invoke(h, listOf(h))
                        }
                    }
                }
            }
            OBS_VOLUME -> if (prop.format == MpvConst.FORMAT_DOUBLE && data != null) {
                val raw = data.getDouble(0L)
                if (!raw.isFinite()) return
                val vol = raw.roundToInt().coerceIn(0, 100)
                if (vol > 0) lastNonZeroVolume.set(vol.toLong())
                postUiForGen(gen) { volumePercent = vol }
            }
            OBS_TRACK_LIST_COUNT -> if (gen == loadGeneration.get()) {
                val subs = trackPrefs.subtitles
                if (subs.isNotEmpty()) {
                    refreshExternalSubTrackIds(subs)
                    val pendingPath = pendingSubTrackPath
                    if (pendingPath != null) {
                        val pendingIdx = subs.indexOfFirst { resolveMpvSubPath(it.url) == pendingPath }
                        val pendingId = if (pendingIdx >= 0) externalSubTrackIds[pendingIdx]?.takeIf { it > 0 } else null
                        if (pendingId != null) {
                            pendingSubTrackPath = null
                            commandAsync("set", "sid", pendingId.toString())
                        }
                    }
                }
            }
        }
    }

    private fun updatePlayingState(gen: Long) {
        val nextPlaying = !videoPaused && !pausedForCache && !coreIdle && !endedFlag
        postUiForGen(gen) { isPlaying = nextPlaying }
    }

    private fun emitProgress(gen: Long, force: Boolean) {
        val now = System.currentTimeMillis()
        val prev = lastProgressEmitMs.get()
        if (!force && now - prev < 500L) return
        if (force || lastProgressEmitMs.compareAndSet(prev, now)) {
            if (force) lastProgressEmitMs.set(now)
            val pos = latestPosMs
            val dur = latestDurationMs
            postUiForGen(gen) { callbacks.onProgress(pos, dur) }
        }
    }

    private fun maybeAutoSkip(posMs: Long) {
        // PlaybackOsdContent already handles INTRO/OUTRO prompts and auto-skip; only FILLER skips here.
        val cfg = skipConfig
        if (!cfg.skipFiller) return
        for (range in cfg.ranges) {
            if (range.kind != SkipRange.Kind.FILLER) continue
            val startMs = (range.startSeconds * 1000.0).roundToLong()
            val endMs = (range.endSeconds * 1000.0).roundToLong()
            if (endMs <= startMs) continue
            if (posMs >= startMs && posMs + 1000L < endMs) {
                val key = "FILLER:$startMs:$endMs"
                if (skippedRangeKeys.add(key)) {
                    seekTo(endMs)
                }
                break
            }
        }
    }

    private fun inspectTracksAndVideo(gen: Long) {
        val count = getPropertyString("track-list/count")?.toIntOrNull() ?: return
        val subs = trackPrefs.subtitles
        val audioLangs = LinkedHashSet<String>()
        val heights = LinkedHashSet<Int>()
        var currentHeight = 0
        for (i in 0 until count) {
            val type = getPropertyString("track-list/$i/type") ?: continue
            when (type) {
                "audio" -> {
                    getPropertyString("track-list/$i/lang")?.takeIf { it.isNotBlank() }?.let {
                        audioLangs.add(it.lowercase(Locale.ROOT))
                    }
                }
                "video" -> {
                    val h = getPropertyString("track-list/$i/demux-h")?.toIntOrNull() ?: 0
                    if (h > 0) {
                        heights.add(h)
                        if (getPropertyString("track-list/$i/selected") == "yes") {
                            currentHeight = h
                        }
                    }
                }
                "sub" -> recordExternalSubTrack(i, subs)
            }
        }
        val selectedHeight = if (heights.isNotEmpty()) {
            if (currentHeight > 0) currentHeight else heights.maxOrNull() ?: 0
        } else {
            0
        }
        val sortedHeights = heights.sortedDescending()
        postUiForGen(gen) {
            if (audioLangs.isNotEmpty()) {
                callbacks.onAudioLanguagesChanged?.invoke(audioLangs)
            }
            if (selectedHeight > 0) {
                detectedVideoHeight = selectedHeight
                callbacks.onVideoHeightsChanged?.invoke(selectedHeight, sortedHeights)
            }
        }
    }

    private fun refreshExternalSubTrackIds(subs: List<SubtitleTrack>) {
        val count = getPropertyString("track-list/count")?.toIntOrNull() ?: return
        for (i in 0 until count) {
            if (getPropertyString("track-list/$i/type") != "sub") continue
            recordExternalSubTrack(i, subs)
        }
    }

    private fun recordExternalSubTrack(index: Int, subs: List<SubtitleTrack>) {
        val id = getPropertyString("track-list/$index/id")?.toIntOrNull() ?: return
        val extUrl = getPropertyString("track-list/$index/external-filename").orEmpty()
        val title = getPropertyString("track-list/$index/title").orEmpty()
        val lang = getPropertyString("track-list/$index/lang").orEmpty()
        val pathMatchIndex = subs.indexOfFirst { track ->
            matchesExternalFilename(track.url, resolveMpvSubPath(track.url), extUrl)
        }
        val matchIndex = if (pathMatchIndex >= 0) {
            pathMatchIndex
        } else {
            subs.indices.firstOrNull { i ->
                val track = subs[i]
                !externalSubTrackIds.containsKey(i) &&
                    track.label == title &&
                    (track.language == lang || lang.isEmpty())
            } ?: -1
        }
        if (matchIndex >= 0 && (pathMatchIndex >= 0 || !externalSubTrackIds.containsKey(matchIndex))) {
            externalSubTrackIds[matchIndex] = id
        }
    }

    private fun resolveSubtitleIndex(prefs: TrackPrefs): Int {
        val subs = prefs.subtitles
        if (prefs.subtitleLanguage == "nosub" || prefs.subtitleLanguage == "hard" || subs.isEmpty()) return -1
        val overrideIdx = prefs.selectedSubtitleIndexOverride
        return when {
            overrideIdx != null && overrideIdx in subs.indices -> overrideIdx
            overrideIdx == -1 -> -1
            else -> pickSubtitleIndex(subs, prefs.subtitleLanguage, prefs.subtitleVariant)
        }.takeIf { it in subs.indices } ?: -1
    }

    private fun resolveMpvSubPath(url: String): String {
        if (!url.startsWith("file:", ignoreCase = true)) return url
        return runCatching { File(URI(url)).absolutePath }.getOrElse { url }
    }

    private fun matchesExternalFilename(trackUrl: String, resolvedPath: String, extUrl: String): Boolean {
        if (extUrl.isEmpty()) return false
        if (trackUrl == extUrl || resolvedPath == extUrl) return true
        return resolvedPath.replace('\\', '/') == extUrl.replace('\\', '/')
    }

    private fun applySubtitleSelection(prefs: TrackPrefs) {
        val subs = prefs.subtitles
        val index = resolveSubtitleIndex(prefs)
        if (index !in subs.indices) {
            pendingSubTrackPath = null
            commandAsync("set", "sid", "no")
            postUi {
                selectedSubtitleLabel = null
                effectiveSubtitleIndex = -1
            }
            return
        }
        val track = subs[index]
        val mpvPath = resolveMpvSubPath(track.url)
        var mpvId = externalSubTrackIds[index]?.takeIf { it > 0 }
        if (mpvId == null) {
            if (addedSubUrls.add(mpvPath)) {
                pendingSubTrackPath = mpvPath
                commandAsync("sub-add", mpvPath, "select", track.label, track.language)
            } else {
                refreshExternalSubTrackIds(subs)
                mpvId = externalSubTrackIds[index]?.takeIf { it > 0 }
                if (mpvId == null) {
                    pendingSubTrackPath = mpvPath
                }
            }
        }
        if (mpvId != null) {
            pendingSubTrackPath = null
            commandAsync("set", "sid", mpvId.toString())
        }
        val label = track.label.ifBlank { track.language }
        postUi {
            selectedSubtitleLabel = label
            effectiveSubtitleIndex = index
        }
    }

    private fun applyAudioSelection(audioLanguage: String) {
        val lang = audioLanguage.trim().lowercase(Locale.ROOT)
        if (lang.isEmpty()) return
        setPropertyString("alang", lang)
    }

    private fun applyHeadersUnsafe(handle: Pointer, headers: Map<String, String>) {
        var referer = ""
        var userAgent = ""
        val custom = ArrayList<String>()
        for ((key, value) in headers) {
            when {
                key.equals("Referer", ignoreCase = true) -> referer = value
                key.equals("User-Agent", ignoreCase = true) -> userAgent = value
                else -> custom.add("$key: $value")
            }
        }
        lib.mpv_set_property_string(handle, "referrer", referer)
        lib.mpv_set_property_string(handle, "user-agent", userAgent)
        lib.mpv_set_property_string(handle, "http-header-fields", "")
        // Use change-list append so header values containing commas are never split.
        for (entry in custom) {
            lib.mpv_command_async(handle, 0L, arrayOf("change-list", "http-header-fields", "append", entry, null))
        }
    }

    private fun pickSubtitleIndex(
        subtitles: List<SubtitleTrack>,
        language: String,
        variant: String
    ): Int {
        val normLang = language.trim().lowercase(Locale.ROOT).replace('_', '-')
        val normVariant = variant.lowercase(Locale.ROOT)
        if (normVariant.isNotBlank()) {
            val exactTagVariant = subtitles.indexOfFirst {
                matchesExactLang(it.language, normLang) && it.label.lowercase(Locale.ROOT).contains(normVariant)
            }
            if (exactTagVariant >= 0) return exactTagVariant
            val exactVariant = subtitles.indexOfFirst {
                matchesLang(it.language, normLang) && it.label.lowercase(Locale.ROOT).contains(normVariant)
            }
            if (exactVariant >= 0) return exactVariant
        }
        val exactLangMatch = subtitles.indexOfFirst { matchesExactLang(it.language, normLang) }
        if (exactLangMatch >= 0) return exactLangMatch
        val langMatch = subtitles.indexOfFirst { matchesLang(it.language, normLang) }
        if (langMatch >= 0) return langMatch
        val defaultIdx = subtitles.indexOfFirst { it.defaultSelected }
        return if (defaultIdx >= 0) defaultIdx else 0
    }

    private fun matchesExactLang(trackLang: String, targetLang: String): Boolean {
        if (targetLang.isBlank()) return false
        return trackLang.trim().lowercase(Locale.ROOT).replace('_', '-') == targetLang
    }

    private fun matchesLang(trackLang: String, targetLang: String): Boolean {
        if (targetLang.isBlank()) return false
        val t = trackLang.trim().lowercase(Locale.ROOT).replace('_', '-')
        return t == targetLang || t.substringBefore('-') == targetLang.substringBefore('-')
    }

    private inline fun withHandle(block: (Pointer) -> Unit) {
        handleLock.read {
            if (closed.get()) return
            val handle = mpv ?: return
            block(handle)
        }
    }

    private fun postUi(block: () -> Unit) {
        if (closed.get()) return
        if (SwingUtilities.isEventDispatchThread()) {
            block()
        } else {
            SwingUtilities.invokeLater {
                if (!closed.get()) block()
            }
        }
    }

    private fun postUiForGen(gen: Long, block: () -> Unit) {
        postUi {
            if (loadGeneration.get() == gen) block()
        }
    }

    private fun setOptionUnsafe(handle: Pointer, name: String, value: String) {
        lib.mpv_set_option_string(handle, name, value)
    }

    private fun setPropertyString(name: String, value: String) {
        withHandle { handle -> lib.mpv_set_property_string(handle, name, value) }
    }

    private fun setPropertyFlag(name: String, value: Boolean) {
        withHandle { handle -> setPropertyFlagUnsafe(handle, name, value) }
    }

    private fun setPropertyFlagUnsafe(handle: Pointer, name: String, value: Boolean) {
        val mem = Memory(4L).apply { setInt(0L, if (value) 1 else 0) }
        lib.mpv_set_property(handle, name, MpvConst.FORMAT_FLAG, mem)
    }

    private fun setPropertyInt(name: String, value: Int) {
        withHandle { handle -> setPropertyIntUnsafe(handle, name, value) }
    }

    private fun setPropertyIntUnsafe(handle: Pointer, name: String, value: Int) {
        val mem = Memory(8L).apply { setLong(0L, value.toLong()) }
        lib.mpv_set_property(handle, name, MpvConst.FORMAT_INT64, mem)
    }

    private fun setPropertyDouble(name: String, value: Double) {
        withHandle { handle -> setPropertyDoubleUnsafe(handle, name, value) }
    }

    private fun setPropertyDoubleUnsafe(handle: Pointer, name: String, value: Double) {
        val mem = Memory(8L).apply { setDouble(0L, value) }
        lib.mpv_set_property(handle, name, MpvConst.FORMAT_DOUBLE, mem)
    }

    private fun getPropertyString(name: String): String? {
        handleLock.read {
            if (closed.get()) return null
            val handle = mpv ?: return null
            val ptr = lib.mpv_get_property_string(handle, name) ?: return null
            return try {
                ptr.getString(0L, "UTF-8")
            } finally {
                lib.mpv_free(ptr)
            }
        }
    }

    private fun commandAsync(vararg args: String) {
        withHandle { handle -> lib.mpv_command_async(handle, 0L, arrayOf(*args, null)) }
    }

    private fun toMpvHex(color: Color, opacity: Float): String {
        val argb = color.toArgb()
        val alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return String.format(Locale.ROOT, "#%02X%02X%02X%02X", alpha, r, g, b)
    }

    private companion object {
        const val MAX_RENDER_WIDTH = 1920
        const val MAX_RENDER_HEIGHT = 1080

        const val OBS_TIME_POS = 1L
        const val OBS_DURATION = 2L
        const val OBS_CACHE_TIME = 3L
        const val OBS_PAUSE = 4L
        const val OBS_CACHE_PAUSE = 5L
        const val OBS_CORE_IDLE = 6L
        const val OBS_VIDEO_HEIGHT = 7L
        const val OBS_VOLUME = 8L
        const val OBS_TRACK_LIST_COUNT = 9L

        fun cStringMemory(value: String): Memory {
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            return Memory((bytes.size + 1).toLong()).apply {
                write(0L, bytes, 0, bytes.size)
                setByte(bytes.size.toLong(), 0.toByte())
            }
        }
    }
}
