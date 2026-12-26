package com.paregi.animetv.features.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paregi.animetv.core.theme.ANIME_TV_THEME_IDS
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.ui.AnimeTvSwitch
import com.paregi.animetv.navigationClickable

internal data class SettingToggle(
    val label: String,
    val checked: Boolean,
    val description: String? = null,
    val enabled: Boolean = true,
    val onChange: (Boolean) -> Unit
) {
    constructor(label: String, checked: Boolean, onChange: (Boolean) -> Unit) :
        this(label, checked, null, true, onChange)
}

internal data class SettingValue(
    val label: String,
    val value: String = "",
    val description: String? = null,
    val icon: String? = null,
    val valueIcon: String? = null,
    val valueBadge: String? = null,
    val onClick: () -> Unit
) {
    constructor(label: String, value: String, onClick: () -> Unit) :
        this(label, value, null, null, null, null, onClick)
}

internal fun settingIcon(label: String): String? = when (label) {
    "Subtitle Language" -> IconGlyphs.ClosedCaption
    "Subtitle Style" -> IconGlyphs.BrandFamily
    "Prefer DUB Stream" -> IconGlyphs.SpeechToText
    "Audio Language" -> IconGlyphs.TextToSpeech
    "Auto Next" -> IconGlyphs.StepOver
    "Auto Skip Intro" -> IconGlyphs.Footprint
    "Skip Filler" -> IconGlyphs.MoveSelectionLeft
    "Video Scaling" -> IconGlyphs.AspectRatio
    "Video Quality" -> IconGlyphs.Hd
    "Seek Value" -> IconGlyphs.FastForward
    "Video Buffer" -> IconGlyphs.MotionPhotosPaused
    "Close Confirmation" -> IconGlyphs.CancelPresentation
    "Disable Touch Gesture" -> IconGlyphs.DoNotTouch
    "Preload Next Episode" -> IconGlyphs.CloudDownload
    "Font Size" -> IconGlyphs.FormatSize
    "Interface Color" -> IconGlyphs.Palette
    "Wallpaper" -> IconGlyphs.Wallpaper
    "Large UI" -> IconGlyphs.SettingsOverscan
    "Transparent Tabs" -> IconGlyphs.Tune
    "Glass Glow" -> IconGlyphs.BlurOn
    "Login Style" -> IconGlyphs.ShieldPerson
    "Transition Animation" -> IconGlyphs.Animation
    "Performance UI" -> IconGlyphs.ReadinessScore
    "Navigation Sound" -> IconGlyphs.BrandAwareness
    "MyList Main Page" -> IconGlyphs.Dvr
    "Show Clock" -> IconGlyphs.Clock
    "Switch page on select" -> IconGlyphs.SwitchAccess
    "Show sidebar directly" -> IconGlyphs.ThumbnailBar
    "Exit Mode" -> IconGlyphs.DoorOpen
    "AniList Slideshow" -> IconGlyphs.PlaylistAddCheckCircle
    "HiRes AniList Banner" -> IconGlyphs.HighRes
    "Play Trailer" -> IconGlyphs.Movie
    "Chinese Anime" -> IconGlyphs.EmojiNature
    "Japanese Titles" -> IconGlyphs.JapaneseKana
    "HTTP Client" -> IconGlyphs.Public
    "Use DoH" -> IconGlyphs.Encrypted
    "Cache Size" -> IconGlyphs.DiscFull
    "Progressive Cache" -> IconGlyphs.FactCheck
    "Auto-Clear Playback Cache" -> IconGlyphs.DeleteForever
    "Use Image CDN" -> IconGlyphs.CleaningBucket
    "HLS Stream Proxy" -> IconGlyphs.Bolt
    "Debug Logging" -> IconGlyphs.Build
    "View Logs", "MAL Login" -> IconGlyphs.ListAlt
    "MAL Logout", "AniList Logout" -> IconGlyphs.LockOpen
    "AniList Login" -> IconGlyphs.Hub
    "Update watch progress" -> IconGlyphs.CloudSync
    "Auto Tracking" -> IconGlyphs.DataExploration
    "Donation" -> IconGlyphs.VolunteerActivism
    "Discord Server" -> IconGlyphs.SportsEsports
    "Check for Update" -> IconGlyphs.Update
    else -> null
}

internal fun settingDescription(label: String): String? = when (label) {
    "Subtitle Language" -> "Select language priority for video subtitle and audio"
    "Prefer DUB Stream" -> "Always use DUB stream when available"
    "Audio Language" -> "Select prefered stream audio language (only for supported source only)"
    "Video Quality" -> "Select preferred streaming quality"
    "Video Buffer" -> "Set video buffer duration in memory. Lower values reduce RAM usage on low-end devices."
    "Close Confirmation" -> "Action to close the playback"
    "Preload Next Episode" -> "Prepare episode data before video finished for faster next episode load"
    "Large UI" -> "Use bigger UI on anime list"
    "Transparent Tabs" -> "Use transparent floating style for navigation tabs and pills"
    "Glass Glow" -> "Show glass sheen, rim highlight, and touch glow on transparent tabs"
    "Login Style" -> "Change Who's Watching screen style"
    "Performance UI" -> "Enable/disable some effects for better performance gain"
    "Navigation Sound" -> "Enable navigation audio, only for supported devices"
    "MyList Main Page" -> "Set MyList as main page when AnimeTV started"
    "Show Clock" -> "Show clock in homescreen"
    "Switch page on select" -> "No need to press ok to switch page"
    "Show sidebar directly" -> "No need to press ok key to show sidebar"
    "Exit Mode" -> "Set back key to exit behavior"
    "AniList Slideshow" -> "Use AniList trending now anime list on home slideshow"
    "HiRes AniList Banner" -> "Get higher quality AniList banner image for slideshow and more info"
    "Play Trailer" -> "Play trailer on AniList slideshow"
    "Chinese Anime" -> "Also show and search chinese anime"
    "Japanese Titles" -> "Show anime titles in japanese name"
    "HTTP Client" -> "Select HTTP Client that works for your connection"
    "Use DoH" -> "Use dns over https for securely resolving domain name. Enable if your ISP blocked source domain (Only works with OkHttp)"
    "Cache Size" -> "Set maximum disk cache size for HTTP Client. Only works for okHttp and Cronet"
    "Progressive Cache" -> "Cache streamed video segments on storage during playback for smoother seeking. Turn off to buffer in RAM only."
    "Auto-Clear Playback Cache" -> "Automatically delete temporary playback cache when the stream ends, switches episodes, or exits."
    "Use Image CDN" -> "Use image CDN from wsrv.nl to improve cache and performance"
    "HLS Stream Proxy" -> "Use hls streaming proxy if you have a problem with streaming"
    "Update watch progress" -> "Set on what state it should update MAL/AniList watch progress"
    "Auto Tracking" -> "Action to do when playing untracked anime"
    else -> null
}

internal fun normalizeThemeId(theme: String): String = when (theme) {
    "theme_purple", "theme_violet" -> "theme_purple"
    "theme_blue", "theme_ocean", "theme_arctic_blue" -> "theme_blue"
    "theme_teal", "theme_jade" -> "theme_teal"
    "theme_green", "theme_emerald" -> "theme_green"
    "theme_brown", "theme_amber", "theme_gold" -> "theme_brown"
    "theme_red", "theme_crimson", "theme_rose", "theme_rose_gold" -> "theme_red"
    "theme_grey", "theme_graphite", "theme_white" -> "theme_grey"
    "theme_dark" -> "theme_dark"
    else -> "theme_purple"
}

internal fun formatThemeName(theme: String): String {
    val normalized = normalizeThemeId(theme)
    return ANIME_TV_THEME_IDS.firstOrNull { it.first == normalized }?.second ?: "Purple"
}

internal val SettingsScreenBg = Color.Black
internal val SettingsCardBg = Color(0xFF1C1C1E)
internal val SettingsClusterBg = Color(0xFF282830)
internal val SettingsIconBadgeBg = Color(0xFFE5E5EA)
internal val SettingsIconTint = Color(0xFF1C1C1E)

internal sealed class SettingsCardItem {
    abstract val modifier: Modifier

    data class Toggle(
        val item: SettingToggle,
        override val modifier: Modifier = Modifier
    ) : SettingsCardItem()

    data class Value(
        val item: SettingValue,
        override val modifier: Modifier = Modifier
    ) : SettingsCardItem()

    data class SubCluster(
        val parent: SettingsCardItem,
        val children: List<SettingsCardItem>,
        val expanded: Boolean = true,
        override val modifier: Modifier = Modifier
    ) : SettingsCardItem()
}

@Composable
internal fun SettingsGroupCard(
    items: List<SettingsCardItem>,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAnimeTvTokens.current
    val cardShape = RoundedCornerShape((tokens.u * 2.2f).coerceIn(18.dp, 26.dp))
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(SettingsCardBg)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        items.forEach { cardItem ->
            RenderSettingsCardItem(cardItem)
        }
    }
}

@Composable
private fun RenderSettingsCardItem(cardItem: SettingsCardItem) {
    when (cardItem) {
        is SettingsCardItem.Toggle -> SettingToggleRow(item = cardItem.item, modifier = cardItem.modifier)
        is SettingsCardItem.Value -> SettingValueRow(item = cardItem.item, modifier = cardItem.modifier)
        is SettingsCardItem.SubCluster -> RenderSettingsSubCluster(cardItem)
    }
}

@Composable
private fun RenderSettingsSubCluster(cluster: SettingsCardItem.SubCluster) {
    val tokens = LocalAnimeTvTokens.current
    val animEnabled = tokens.tim3s > 0
    val pillAlpha by animateFloatAsState(
        targetValue = if (cluster.expanded) 1f else 0f,
        animationSpec = if (animEnabled) {
            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        } else {
            snap()
        }
    )
    val pillInset by animateDpAsState(
        targetValue = if (cluster.expanded) 4.dp else 0.dp,
        animationSpec = if (animEnabled) {
            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        } else {
            snap()
        }
    )
    val clampedAlpha = pillAlpha.coerceIn(0f, 1f)
    val clampedInset = pillInset.coerceAtLeast(0.dp)
    val outerPad = clampedInset * 0.5f
    val innerPad = clampedInset * 0.5f
    val pillShape = RoundedCornerShape((tokens.u * 1.8f).coerceIn(14.dp, 22.dp))

    Box(
        modifier = cluster.modifier
            .fillMaxWidth()
            .padding(horizontal = outerPad, vertical = outerPad)
            .clip(pillShape)
            .background(SettingsClusterBg.copy(alpha = clampedAlpha))
            .padding(horizontal = innerPad, vertical = innerPad)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            RenderSettingsCardItem(cluster.parent)
            cluster.children.forEach { child ->
                RenderSettingsCardItem(child)
            }
        }
    }
}

@Composable
internal fun SettingToggleRow(
    item: SettingToggle,
    modifier: Modifier = Modifier
) {
    SettingsRowFrame(
        label = item.label,
        icon = settingIcon(item.label),
        description = item.description,
        enabled = item.enabled,
        onClick = { item.onChange(!item.checked) },
        modifier = modifier,
        trailingContent = {
            AnimeTvSwitch(checked = item.checked, enabled = item.enabled)
        }
    )
}

@Composable
internal fun SettingValueRow(
    item: SettingValue,
    modifier: Modifier = Modifier
) {
    SettingsRowFrame(
        label = item.label,
        icon = item.icon ?: settingIcon(item.label),
        value = item.value,
        valueIcon = item.valueIcon,
        valueBadge = item.valueBadge,
        description = item.description,
        enabled = true,
        onClick = item.onClick,
        modifier = modifier,
        trailingContent = { SettingsChevron() }
    )
}

@Composable
private fun SettingsChevron() {
    val tokens = LocalAnimeTvTokens.current
    val chevronSize = (tokens.u * 1.2f).coerceIn(12.dp, 18.dp)
    val path = remember { Path() }
    Canvas(modifier = Modifier.size(chevronSize)) {
        path.reset()
        path.moveTo(size.width * 0.34f, size.height * 0.22f)
        path.lineTo(size.width * 0.68f, size.height * 0.5f)
        path.lineTo(size.width * 0.34f, size.height * 0.78f)
        drawPath(
            path = path,
            color = Color.White.copy(alpha = 0.45f),
            style = Stroke(
                width = (size.minDimension * 0.14f).coerceAtLeast(1.5.dp.toPx()),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
private fun SettingsRowFrame(
    label: String,
    icon: String?,
    value: String = "",
    valueIcon: String? = null,
    valueBadge: String? = null,
    description: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()

    val showFocus = focused && enabled
    val rowShape = RoundedCornerShape((tokens.u * 1.6f).coerceIn(12.dp, 18.dp))
    val rowBackground = when {
        showFocus -> Color(0xFF2C2C32)
        pressed && enabled -> Color(0xFF323236)
        hovered && enabled -> Color(0xFF252528)
        else -> Color.Transparent
    }
    val contentAlpha = if (enabled) 1f else 0.38f
    val horizontalPad = (tokens.u * 1.4f).coerceIn(12.dp, 18.dp)
    val verticalPad = (if (tokens.portrait) tokens.vh * 1.45f else tokens.vw * 1.15f).coerceIn(10.dp, 16.dp)
    val badgeSize = (tokens.u * 3.2f).coerceIn(28.dp, 36.dp)
    val resolvedDesc = description ?: settingDescription(label)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBackground, rowShape)
            .then(
                if (showFocus) Modifier.border(1.5.dp, colors.accent1, rowShape)
                else Modifier
            )
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .onFocusChanged { focused = it.hasFocus }
            .navigationClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = horizontalPad, vertical = verticalPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!icon.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(SettingsIconBadgeBg.copy(alpha = contentAlpha)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = icon,
                    color = SettingsIconTint.copy(alpha = contentAlpha),
                    fontFamily = LocalIconFont.current,
                    fontSize = fsSp(tokens.fs15),
                    lineHeight = fsSp(tokens.fs15),
                    letterSpacing = 0.sp,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.width((tokens.u * 1.3f).coerceIn(10.dp, 16.dp)))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = Color.White.copy(alpha = contentAlpha),
                fontSize = fsSp(tokens.fs14),
                lineHeight = fsSp(tokens.fs14) * 1.2f,
                fontWeight = FontWeight.SemiBold
            )
            if (value.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.4f)
                ) {
                    if (!valueIcon.isNullOrBlank()) {
                        Text(
                            text = valueIcon,
                            fontFamily = LocalIconFont.current,
                            color = colors.accent1.copy(alpha = contentAlpha),
                            fontSize = fsSp(tokens.fs12),
                            lineHeight = fsSp(tokens.fs12) * 1.2f,
                            letterSpacing = 0.sp
                        )
                    }
                    Text(
                        text = value,
                        color = colors.accent1.copy(alpha = contentAlpha),
                        fontSize = fsSp(tokens.fs12),
                        lineHeight = fsSp(tokens.fs12) * 1.2f,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!valueBadge.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(tokens.u * 0.2f))
                                .background(colors.primaryBg.copy(alpha = contentAlpha))
                                .padding(horizontal = tokens.u * 0.4f)
                        ) {
                            Text(
                                text = valueBadge,
                                color = Color.White.copy(alpha = contentAlpha),
                                fontSize = fsSp(tokens.fs8),
                                fontWeight = FontWeight.Bold,
                                lineHeight = fsSp(tokens.fs8) * 1.2f
                            )
                        }
                    }
                }
            }
            if (!resolvedDesc.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = resolvedDesc,
                    color = Color(0xFF9E9EA6).copy(alpha = contentAlpha),
                    fontSize = fsSp(tokens.fs10),
                    lineHeight = fsSp(tokens.fs10) * 1.25f,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (trailingContent != null) {
            Spacer(Modifier.width((tokens.u * 1.0f).coerceIn(8.dp, 14.dp)))
            trailingContent()
        }
    }
}
