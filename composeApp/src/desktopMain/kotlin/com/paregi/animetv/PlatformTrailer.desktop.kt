package com.paregi.animetv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paregi.animetv.player.DesktopMpvController
import com.paregi.animetv.player.DesktopYouTubeExtractor
import com.paregi.animetv.player.LibMpvLoadResult
import com.paregi.animetv.player.LibMpvLoader
import com.paregi.animetv.player.TrailerPlaybackSource
import com.paregi.animetv.player.mpvTrailerPlaybackSource
import java.awt.Desktop
import java.net.URI

private val YOUTUBE_ID_REGEX = Regex("^[A-Za-z0-9_-]{6,32}$")

@Composable
actual fun PlatformTrailer(
    youtubeId: String,
    muted: Boolean,
    modifier: Modifier,
    onPlaybackState: ((String) -> Unit)?,
    controller: PlatformTrailerController?,
    hideUntilPlaying: Boolean
) {
    val validId = youtubeId.takeIf { YOUTUBE_ID_REGEX.matches(it) }
    val latestOnState by rememberUpdatedState(onPlaybackState)
    val loadResult = remember { LibMpvLoader.load() }

    val openInBrowser = {
        if (validId != null) {
            Thread({
                runCatching {
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().browse(URI("https://www.youtube.com/watch?v=$validId"))
                    }
                }
            }, "DesktopTrailerBrowse").apply {
                isDaemon = true
                start()
            }
        }
    }

    var resolvedSource by remember(validId) { mutableStateOf<TrailerPlaybackSource?>(null) }
    var resolving by remember(validId) { mutableStateOf(validId != null && loadResult is LibMpvLoadResult.Available) }

    LaunchedEffect(validId, loadResult) {
        if (validId == null || loadResult !is LibMpvLoadResult.Available) {
            resolvedSource = null
            resolving = false
            latestOnState?.invoke("yt-error")
            return@LaunchedEffect
        }
        resolving = true
        val extracted = DesktopYouTubeExtractor.resolveFromYouTubeId(validId)
        resolvedSource = extracted
        resolving = false
        if (extracted == null) {
            latestOnState?.invoke("yt-error")
        }
    }

    val activeSource = resolvedSource
    if (loadResult is LibMpvLoadResult.Available && activeSource != null) {
        val mpvController = remember(loadResult.library, activeSource) {
            DesktopMpvController(loadResult.library)
        }
        val started = remember(mpvController) {
            mpvController.start(progressiveCache = false, cacheSizeMb = 24)
        }
        var currentMuted by remember(mpvController) { mutableStateOf(muted) }
        var hasPlayed by remember(mpvController) { mutableStateOf(false) }
        var lastEmittedState by remember(mpvController) { mutableStateOf<String?>(null) }

        fun emitState(state: String) {
            if (state != lastEmittedState) {
                lastEmittedState = state
                if (state == "yt-play") hasPlayed = true
                latestOnState?.invoke(state)
            }
        }

        DisposableEffect(mpvController) {
            onDispose { mpvController.close() }
        }

        LaunchedEffect(mpvController, started, activeSource) {
            if (!started) {
                emitState("yt-error")
                return@LaunchedEffect
            }
            mpvController.setLoopFile(true)
            mpvController.setMuted(currentMuted)
            mpvController.load(
                url = mpvTrailerPlaybackSource(activeSource.videoUrl, activeSource.audioUrl),
                headers = DesktopYouTubeExtractor.defaultHeaders,
                subtitles = emptyList(),
                startPositionMs = 0L,
                subtitleLanguage = "nosub",
                subtitleVariant = "",
                selectedSubtitleIndexOverride = -1,
                audioLanguage = "",
                skipRanges = emptyList(),
                autoSkipIntro = false,
                skipFiller = false
            )
        }

        LaunchedEffect(mpvController, started, muted) {
            currentMuted = muted
            if (started) mpvController.setMuted(muted)
        }

        DisposableEffect(controller, mpvController, started) {
            controller?.commandDispatcher = { command ->
                if (started) {
                    when (command) {
                        "play" -> mpvController.requestPlaying(true)
                        "pause" -> mpvController.requestPlaying(false)
                        "toggle" -> mpvController.requestPlaying(!mpvController.isPlaying)
                        "mute" -> {
                            val next = !currentMuted
                            currentMuted = next
                            mpvController.setMuted(next)
                        }
                    }
                }
            }
            onDispose { controller?.commandDispatcher = null }
        }

        val err = mpvController.errorMessage
        val isPlaying = mpvController.isPlaying
        val isEnded = mpvController.isEnded
        val isBuffering = mpvController.isBuffering
        val firstFrame = mpvController.firstFrameRendered
        LaunchedEffect(err, isPlaying, isEnded, isBuffering, firstFrame) {
            when {
                err != null -> emitState("yt-error")
                isEnded -> emitState("yt-end")
                firstFrame && isPlaying -> emitState("yt-play")
                hasPlayed && !isPlaying && !isBuffering -> emitState("yt-pause")
            }
        }

        if (started && err == null) {
            val density = LocalDensity.current
            BoxWithConstraints(
                modifier = modifier
                    .fillMaxSize()
                    .background(if (hideUntilPlaying) Color.Transparent else Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val wPx = with(density) { maxWidth.roundToPx() }
                val hPx = with(density) { maxHeight.roundToPx() }
                LaunchedEffect(mpvController, wPx, hPx) {
                    if (wPx > 0 && hPx > 0) {
                        mpvController.setRenderSize(wPx, hPx)
                    }
                }
                val bitmap = mpvController.frameBitmap
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            return
        }
    }

    DisposableEffect(controller, validId) {
        controller?.commandDispatcher = { command ->
            if (command == "play" || command == "toggle") {
                openInBrowser()
            }
        }
        onDispose { controller?.commandDispatcher = null }
    }

    if (hideUntilPlaying) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF10131A)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Text(
                text = if (resolving) "Loading trailer..." else "Trailer playback is unavailable on desktop.",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp
            )
            if (validId != null && !resolving) {
                Box(
                    modifier = Modifier
                        .background(Color(0xFF2B6CB0), RoundedCornerShape(8.dp))
                        .clickable { openInBrowser() }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Open Trailer in Browser",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
