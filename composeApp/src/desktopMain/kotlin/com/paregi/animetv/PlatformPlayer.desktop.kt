package com.paregi.animetv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SkipRange
import com.paregi.animetv.domain.SubtitleTrack
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
                        runCatching { FontFamily(Font(identity = "$path:$normalizedWeight", data = bytes, weight = targetWeight)) }
                            .getOrNull()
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
    autoClearPlaybackCache: Boolean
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
                text = "Embedded desktop video playback (libmpv/VLCJ) is not yet implemented.",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PlayerActionButton("Back", onBack)
                if (hasPrevious) {
                    PlayerActionButton("Previous", onPreviousEpisode)
                }
                if (hasNext) {
                    PlayerActionButton("Next", onNextEpisode)
                }
                if (url.isNotBlank()) {
                    PlayerActionButton(if (copied) "Copied URL" else "Copy Stream URL") {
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
private fun PlayerActionButton(label: String, onClick: () -> Unit) {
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
