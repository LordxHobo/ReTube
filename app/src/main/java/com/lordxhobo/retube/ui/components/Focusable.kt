package com.lordxhobo.retube.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lordxhobo.retube.ui.LocalFocusEnabled
import com.lordxhobo.retube.ui.LocalLook

/**
 * A remote-friendly clickable box: grows and gets a ring when focused, and OK/Enter clicks it.
 * [content] gets whether it's focused so it can restyle itself.
 */
@Composable
fun TvFocusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(LocalLook.current.cardRadius),
    ring: Boolean = true,
    scaleOnFocus: Boolean = true,
    focusedBackground: Color? = null,
    background: Color = Color.Transparent,
    onFocus: (() -> Unit)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit
) {
    val look = LocalLook.current
    val enabled = LocalFocusEnabled.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused && scaleOnFocus) look.focusScale else 1f, label = "focusScale")
    LaunchedEffect(focused) { if (focused) onFocus?.invoke() }
    Box(
        modifier = modifier
            .scale(scale)
            .focusProperties { canFocus = enabled }
            .clip(shape)
            .background(if (focused && focusedBackground != null) focusedBackground else background, shape)
            .then(if (focused && ring) Modifier.border(3.dp, look.focusRing, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        content = { content(this, focused) }
    )
}

/** Pill / chip button with an optional icon, used for chips, tabs and player buttons. */
@Composable
fun PillButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    primary: Boolean = false,
    height: Dp = 36.dp,
    round: Boolean = false
) {
    val look = LocalLook.current
    val shape = if (round) RoundedCornerShape(50) else RoundedCornerShape(look.chipRadius)
    TvFocusable(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = shape,
        ring = false,
        background = when {
            primary -> look.accent
            selected -> look.text
            else -> look.surface
        },
        focusedBackground = look.text
    ) { focused ->
        val fg = when {
            focused || selected -> look.bg
            primary -> look.onAccent
            else -> look.text
        }
        Row(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = if (text == null) 9.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) Icon(icon, contentDescription = text, tint = fg, modifier = Modifier.size(18.dp))
            if (text != null) Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}
