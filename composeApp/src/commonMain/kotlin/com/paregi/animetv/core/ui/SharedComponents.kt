package com.paregi.animetv.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.LocalGlassGlow
import com.paregi.animetv.core.theme.LocalTransparentTabs
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.navigationClickable

internal val FloatingPillBg = Color(0xCC1C1C1E)
internal val FloatingPillBgSolid = Color(0xEB1C1C1E)
internal val FloatingPillHairline = Color.White.copy(alpha = 0.14f)
internal val FloatingPillActiveTint = Color.White.copy(alpha = 0.15f)
internal val FloatingPillFocusBg = Color.White.copy(alpha = 0.11f)
internal val FloatingPillMutedInk = Color(0xFF969CA3)
internal val FloatingPillRimBrush: Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.27f),
    0.35f to Color.White.copy(alpha = 0.10f),
    1f to Color.White.copy(alpha = 0.02f)
)
internal val FloatingPillSheenBrush: Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.09f),
    0.45f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.14f)
)

internal fun Modifier.floatingGlassSurface(
    shape: Shape = CircleShape,
    baseColor: Color = FloatingPillBg,
    showRim: Boolean = true,
    borderWidth: Dp = 0.75.dp,
    rimBrush: Brush = FloatingPillRimBrush,
    showSheen: Boolean = true
): Modifier = this
    .clip(shape)
    .background(baseColor)
    .then(if (showSheen) Modifier.background(FloatingPillSheenBrush) else Modifier)
    .then(if (showRim) Modifier.floatingGlassRim(shape, borderWidth, rimBrush) else Modifier)

internal fun Modifier.floatingGlassRim(
    shape: Shape = CircleShape,
    borderWidth: Dp = 0.75.dp,
    rimBrush: Brush = FloatingPillRimBrush
): Modifier = border(borderWidth, rimBrush, shape)

private val ChipInactiveBg = Color(0x59A0A5A7)
private val ChipMutedLabel = Color.White.copy(alpha = 0.78f)

@Composable
internal fun FilterChip(
    label: String,
    value: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val transparentTabs = LocalTransparentTabs.current
    val glassGlow = LocalGlassGlow.current
    val blurDisabled = LocalPerformanceEffects.current.performanceEffectDisabled(0)
    var focused by remember { mutableStateOf(false) }

    val chipShape = if (transparentTabs) {
        CircleShape
    } else {
        remember(tokens.u) { RoundedCornerShape(tokens.u * 0.2f) }
    }
    val chromeModifier = if (transparentTabs) {
        when {
            focused -> Modifier
                .clip(chipShape)
                .background(colors.primary1)
                .border(1.5.dp, Color.White, chipShape)
            selected -> Modifier
                .clip(chipShape)
                .background(colors.accent1.copy(alpha = 0.15f))
                .border(1.dp, colors.accent1.copy(alpha = 0.55f), chipShape)
            else -> Modifier.floatingGlassSurface(
                shape = chipShape,
                baseColor = if (blurDisabled) FloatingPillBgSolid else FloatingPillBg,
                showRim = glassGlow,
                borderWidth = 0.75.dp,
                rimBrush = FloatingPillRimBrush,
                showSheen = glassGlow
            )
        }
    } else {
        Modifier
            .clip(chipShape)
            .background(if (focused || selected) colors.primary1 else ChipInactiveBg)
    }
    val chipLineHeight = fsSp(tokens.fs12) * 1.2f
    Row(
        modifier = Modifier
            .then(chromeModifier)
            .onFocusChanged { focused = it.hasFocus }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .navigationClickable(onClick = onClick)
            .padding(
                horizontal = if (transparentTabs) tokens.u * 1.0f else tokens.u * 0.8f,
                vertical = if (transparentTabs) tokens.u * 0.4f else tokens.u * 0.25f
            ),
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.4f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Text(
                text = IconGlyphs.Check,
                fontFamily = LocalIconFont.current,
                color = Color.White,
                fontSize = fsSp(tokens.fs12),
                lineHeight = chipLineHeight
            )
        }
        if (label.isNotBlank()) {
            Text(
                text = label,
                color = when {
                    transparentTabs && !selected && !focused -> FloatingPillMutedInk
                    value.isNotBlank() && !selected -> ChipMutedLabel
                    else -> Color.White
                },
                fontSize = fsSp(tokens.fs12),
                lineHeight = chipLineHeight
            )
        }
        if (value.isNotBlank()) {
            Text(
                text = value,
                color = Color.White,
                fontSize = fsSp(tokens.fs12),
                lineHeight = chipLineHeight
            )
        }
    }
}

@Composable
internal fun SettingsGroupTitle(title: String) {
    val tokens = LocalAnimeTvTokens.current
    Text(
        text = title,
        color = Color.White,
        fontSize = fsSp(tokens.fs13),
        lineHeight = fsSp(tokens.fs13) * 1.2f,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = tokens.u * 0.6f,
                end = tokens.u * 0.6f,
                top = tokens.u * 0.6f,
                bottom = tokens.u * 0.5f
            )
    )
}
