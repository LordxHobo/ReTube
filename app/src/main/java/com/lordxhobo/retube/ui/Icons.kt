package com.lordxhobo.retube.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Simple line icons drawn from SVG paths (24×24), so we don't ship a whole icon library. */
object Icons {
    private fun line(name: String, d: String, filled: Boolean = false) = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(d),
        fill = if (filled) SolidColor(Color.White) else null,
        stroke = if (filled) null else SolidColor(Color.White),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()

    val Search = line("search", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM21 21l-5-5")
    val Home = line("home", "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z")
    val Shorts = line("shorts", "M8 3h8a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3zM10 9l5 3-5 3z")
    val Subscriptions = line("subs", "M4 6h16M6 3h12M3 9h18v11H3zM10 12l5 3-5 3z")
    val Live = line("live", "M12 10a2 2 0 1 0 0 4 2 2 0 0 0 0-4zM7.8 7.8a6 6 0 0 0 0 8.4M16.2 7.8a6 6 0 0 1 0 8.4M4.9 4.9a10 10 0 0 0 0 14.2M19.1 4.9a10 10 0 0 1 0 14.2")
    val Library = line("library", "M4 4v16M9 4v16M14 4l6 16")
    val Settings = line(
        "settings",
        "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z" +
            "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 " +
            "1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06" +
            "a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 " +
            "2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06" +
            "a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 " +
            "1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9" +
            "a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z"
    )
    val Play = line("play", "M7 4l13 8-13 8z", filled = true)
    val Pause = line("pause", "M7 4h3v16H7zM14 4h3v16h-3z", filled = true)
    val Previous = line("prev", "M19 5L9 12l10 7zM5 5v14")
    val Next = line("next", "M5 5l10 7-10 7zM19 5v14")
    val Back10 = line("back10", "M4 12a8 8 0 1 0 3-6.2M4 4v5h5")
    val Forward10 = line("fwd10", "M20 12a8 8 0 1 1-3-6.2M20 4v5h-5")
    val Quality = line("quality", "M3 6h18v12H3zM7 10v4M7 12h3M10 10v4M14 10h2a2 2 0 0 1 0 4h-2z")
    val Speed = line("speed", "M12 4a9 9 0 1 0 9 9M12 13l5-5")
    val UpNext = line("upnext", "M4 6h16M4 12h16M4 18h10")
    val Account = line("account", "M12 4a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM4 21a8 8 0 0 1 16 0")
    val Channel = line("channel", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM10 9l5 3-5 3z")
}
