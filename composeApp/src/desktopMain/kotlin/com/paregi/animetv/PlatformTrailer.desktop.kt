package com.paregi.animetv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    DisposableEffect(controller, validId) {
        if (controller != null) {
            controller.commandDispatcher = { command ->
                if (command == "play" || command == "toggle") {
                    openInBrowser()
                }
            }
        }
        onPlaybackState?.invoke("unavailable")
        onDispose {
            controller?.commandDispatcher = null
        }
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
                text = "Embedded trailers are not yet available on desktop.",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp
            )
            if (validId != null) {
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
