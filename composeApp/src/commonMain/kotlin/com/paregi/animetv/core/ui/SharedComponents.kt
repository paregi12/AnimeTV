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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalTransparentTabs
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.navigationFocusable

internal val FloatingPillBg = Color(0xE6141416)
internal val FloatingPillHairline = Color.White.copy(alpha = 0.10f)
internal val FloatingPillActiveTint = Color.White.copy(alpha = 0.16f)
internal val FloatingPillFocusBg = Color(0xFF2C2C32)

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
    var focused by remember { mutableStateOf(false) }

    val chipShape = if (transparentTabs) {
        CircleShape
    } else {
        remember(tokens.u) { RoundedCornerShape(tokens.u * 0.2f) }
    }
    val chipBackground = if (transparentTabs) {
        when {
            focused -> colors.primary1
            selected -> Color(0xFF2A2A32)
            else -> FloatingPillBg
        }
    } else {
        if (focused || selected) colors.primary1 else ChipInactiveBg
    }
    val borderModifier = if (transparentTabs) {
        val borderWidth = if (focused) 1.5.dp else 1.dp
        val borderColor = when {
            focused -> Color.White
            selected -> colors.accent1
            else -> FloatingPillHairline
        }
        Modifier.border(borderWidth, borderColor, chipShape)
    } else {
        Modifier
    }
    val chipLineHeight = fsSp(tokens.fs12) * 1.2f
    Row(
        modifier = Modifier
            .clip(chipShape)
            .background(chipBackground)
            .then(borderModifier)
            .onFocusChanged { focused = it.hasFocus }
            .navigationClickable(onClick = onClick)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .navigationFocusable()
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
                color = if (value.isNotBlank() && !selected) ChipMutedLabel else Color.White,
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
