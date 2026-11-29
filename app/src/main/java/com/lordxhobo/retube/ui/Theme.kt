package com.lordxhobo.retube.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.data.UiStyle

/** Colours and shapes for one of the two looks. */
data class Look(
    val style: UiStyle,
    val bg: Color,
    val surface: Color,
    val surfaceHi: Color,
    val text: Color,
    val textDim: Color,
    val accent: Color,
    val onAccent: Color,
    /** Border around the focused card. */
    val focusRing: Color,
    val cardRadius: Dp,
    val chipRadius: Dp,
    val focusScale: Float
)

val YouTubeTvLook = Look(
    style = UiStyle.YouTubeTV,
    bg = Color(0xFF0F0F0F),
    surface = Color(0xFF272727),
    surfaceHi = Color(0xFF3A3A3A),
    text = Color(0xFFF1F1F1),
    textDim = Color(0xFFAAAAAA),
    accent = Color(0xFFFF0033),
    onAccent = Color.White,
    focusRing = Color.White,
    cardRadius = 12.dp,
    chipRadius = 8.dp,
    focusScale = 1.05f
)

val DriftBoltLook = Look(
    style = UiStyle.DriftBolt,
    bg = Color(0xFF0B0B0E),
    surface = Color(0xFF17171C),
    surfaceHi = Color(0xFF26262E),
    text = Color(0xFFF4F4F6),
    textDim = Color(0xFF9A9AA3),
    accent = Color(0xFFFF0033),
    onAccent = Color(0xFF0B0B0E),
    focusRing = Color(0xFFFF0033),
    cardRadius = 16.dp,
    chipRadius = 999.dp,
    focusScale = 1.04f
)

val LocalLook = staticCompositionLocalOf { YouTubeTvLook }

/** False while something is drawn on top, so focus can't wander underneath it. */
val LocalFocusEnabled = staticCompositionLocalOf { true }

@Composable
fun ReTubeTheme(content: @Composable () -> Unit) {
    val look = if (Prefs.style == UiStyle.DriftBolt) DriftBoltLook else YouTubeTvLook
    CompositionLocalProvider(LocalLook provides look, content = content)
}
