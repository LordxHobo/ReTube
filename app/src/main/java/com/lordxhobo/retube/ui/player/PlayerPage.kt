package com.lordxhobo.retube.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lordxhobo.retube.data.ItemKind
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.player.JsSolver
import com.lordxhobo.retube.player.StreamResolver
import com.lordxhobo.retube.data.UiStyle
import com.lordxhobo.retube.data.VideoItem
import com.lordxhobo.retube.ui.Icons
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav
import com.lordxhobo.retube.ui.Page
import com.lordxhobo.retube.ui.components.Message
import com.lordxhobo.retube.ui.components.PillButton
import com.lordxhobo.retube.ui.components.VideoCard
import kotlinx.coroutines.delay

private enum class Panel { Quality, Speed, UpNext }

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

@Composable
fun PlayerPage(page: Page.Player) {
    val state = rememberPlayerState()
    val look = LocalLook.current
    var current by remember { mutableStateOf(page.item) }
    var queue by remember { mutableStateOf(page.queue) }
    var overlay by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var lastInput by remember { mutableLongStateOf(0L) }
    var swallowCenterUp by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }

    fun playNext(): Boolean {
        val next = queue.firstOrNull()
            ?: state.related.firstOrNull { it.kind == ItemKind.Video && it.id != current.id }
            ?: return false
        queue = queue.drop(1)
        current = next
        panel = null
        overlay = true
        return true
    }

    LaunchedEffect(current.id, attempt) { state.load(current) }
    LaunchedEffect(Unit) {
        while (true) {
            state.tick()
            delay(250)
        }
    }
    // Hide the controls after a few seconds without input while playing.
    LaunchedEffect(overlay, panel, lastInput, state.playing) {
        if (overlay && panel == null && state.playing) {
            delay(4500)
            overlay = false
        }
    }
    LaunchedEffect(overlay) {
        delay(40)
        runCatching { if (overlay) playFocus.requestFocus() else rootFocus.requestFocus() }
    }
    LaunchedEffect(state.error) {
        if (state.error != null) {
            delay(60)
            runCatching { playFocus.requestFocus() }
        }
    }
    // Look up what plays next while this one plays, so it starts instantly.
    LaunchedEffect(state.resolved, state.related) {
        if (state.resolved == null) return@LaunchedEffect
        (queue.firstOrNull() ?: state.related.firstOrNull { it.kind == ItemKind.Video })
            ?.let { StreamResolver.prefetch(it.id) }
    }
    LaunchedEffect(state.ended) {
        if (state.ended && !playNext()) overlay = true
    }

    BackHandler {
        when {
            panel != null -> panel = null
            overlay && state.error == null && !state.loading -> overlay = false
            else -> Nav.back()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                lastInput = System.currentTimeMillis()
                val isCenter = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
                if (swallowCenterUp && isCenter && ev.type == KeyEventType.KeyUp) {
                    swallowCenterUp = false
                    return@onPreviewKeyEvent true
                }
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { state.togglePlay(); overlay = true; return@onPreviewKeyEvent true }
                    Key.MediaFastForward -> { state.seekBy(30_000); return@onPreviewKeyEvent true }
                    Key.MediaRewind -> { state.seekBy(-30_000); return@onPreviewKeyEvent true }
                    Key.MediaNext -> { playNext(); return@onPreviewKeyEvent true }
                }
                if (overlay || state.error != null) return@onPreviewKeyEvent false
                // Controls hidden: the remote acts directly on the video.
                when {
                    isCenter -> {
                        swallowCenterUp = true
                        if (state.askSegment != null) state.skipAsked() else { state.togglePlay(); overlay = true }
                        true
                    }
                    ev.key == Key.DirectionLeft -> { state.seekBy(-10_000); overlay = true; true }
                    ev.key == Key.DirectionRight -> { state.seekBy(10_000); overlay = true; true }
                    ev.key == Key.DirectionUp || ev.key == Key.DirectionDown -> {
                        if (ev.key == Key.DirectionUp && state.toast != null && state.lastSkip != null) state.undoSkip()
                        overlay = true
                        true
                    }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable()
    ) {
        VideoSurface(state, Modifier.fillMaxSize())

        if (Prefs.showStats) {
            @Suppress("UNUSED_VARIABLE") val tick = state.position
            Text(
                state.stats(), color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    .background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        if (state.loading || (state.buffering && !overlay)) {
            CircularProgressIndicator(color = look.accent, modifier = Modifier.align(Alignment.Center).size(44.dp))
            if (state.loading && JsSolver.preparing) {
                Text(
                    "Getting YouTube's player ready. This only happens after YouTube updates it.",
                    color = Color(0xFFCCCCCC), fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center).padding(top = 90.dp)
                )
            }
        }

        val err = state.error
        if (err != null) {
            Box(Modifier.fillMaxSize().background(Color(0xE6000000))) {
                Message("Can't play this video", err) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Try again", { state.error = null; attempt++; overlay = true }, primary = true,
                            modifier = Modifier.focusRequester(playFocus))
                        PillButton("Back", { Nav.back() })
                    }
                }
            }
        } else {
            SponsorNotes(state, overlay)
        }

        if (err == null && overlay) {
            if (look.style == UiStyle.DriftBolt) {
                OverlayDriftBolt(state, current, playFocus, seekFocus, panel, { panel = it }, ::playNext)
            } else {
                OverlayYouTubeTv(state, current, playFocus, seekFocus, panel, { panel = it }, ::playNext)
            }
            val openPanel = panel
            if (openPanel != null) {
                PanelSheet(
                    openPanel, state, queue + state.related,
                    onPick = { item ->
                        queue = queue.filter { it != item }
                        current = item
                        panel = null
                    },
                    onClose = { panel = null }
                )
            }
        }
    }
}

/** SponsorBlock toast (top right) and the "Skip" prompt. */
@Composable
private fun BoxScope.SponsorNotes(state: PlayerState, overlay: Boolean) {
    val look = LocalLook.current
    val toast = state.toast
    if (toast != null) {
        Row(
            Modifier.align(Alignment.TopEnd).padding(28.dp)
                .background(Color(0xE60F0F0F), RoundedCornerShape(if (look.style == UiStyle.DriftBolt) 50 else 10))
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(8.dp).background(Color(0xFF00D400), RoundedCornerShape(50)))
            Text(toast, color = Color.White, fontSize = 13.sp)
            if (state.lastSkip != null) Text("▲ to undo", color = Color(0xFFAAAAAA), fontSize = 12.sp)
        }
    }
    val ask = state.askSegment
    if (ask != null && !overlay) {
        Text(
            "Skip ${ask.label}  ·  press OK",
            color = look.onAccent,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(32.dp)
                .background(look.accent, RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 10.dp)
        )
    }
}

/** Progress bar with SponsorBlock segments; Left/Right seek while it has focus. */
@Composable
fun SeekBar(state: PlayerState, focus: FocusRequester, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val dur = state.duration.coerceAtLeast(1)
    Box(
        modifier
            .height(22.dp)
            .focusRequester(focus)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.key) {
                    Key.DirectionLeft -> { state.seekBy(-10_000); true }
                    Key.DirectionRight -> { state.seekBy(10_000); true }
                    Key.DirectionCenter, Key.Enter -> { state.togglePlay(); true }
                    else -> false
                }
            }
            .focusable(interactionSource = interaction),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val h = if (focused) 8.dp.toPx() else 5.dp.toPx()
            val top = (size.height - h) / 2
            val r = CornerRadius(h / 2, h / 2)
            fun x(ms: Long) = (ms.toFloat() / dur).coerceIn(0f, 1f) * size.width
            drawRoundRect(Color(0x4DFFFFFF), Offset(0f, top), Size(size.width, h), r)
            drawRoundRect(Color(0x66FFFFFF), Offset(0f, top), Size(x(state.buffered), h), r)
            drawRoundRect(look.accent, Offset(0f, top), Size(x(state.position), h), r)
            for (s in state.segments) {
                drawRect(Color(0xFF00D400), Offset(x(s.startMs), top), Size((x(s.endMs) - x(s.startMs)).coerceAtLeast(2f), h))
            }
            val thumb = if (focused) 9.dp.toPx() else 7.dp.toPx()
            drawCircle(if (focused) Color.White else look.accent, thumb, Offset(x(state.position), size.height / 2))
        }
    }
}

// region Look A — YouTube TV

@Composable
private fun BoxScope.OverlayYouTubeTv(
    state: PlayerState,
    item: VideoItem,
    playFocus: FocusRequester,
    seekFocus: FocusRequester,
    panel: Panel?,
    setPanel: (Panel?) -> Unit,
    next: () -> Boolean
) {
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(130.dp)
        .background(Brush.verticalGradient(listOf(Color(0xC0000000), Color.Transparent))))
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(230.dp)
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))))

    Row(
        Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 40.dp, vertical = 28.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(state.resolved?.title?.ifBlank { null } ?: item.title, color = Color.White, fontSize = 20.sp,
                fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle(state, item), color = Color(0xFFCCCCCC), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
        val q = state.qualityLabel
        if (q != null) {
            Text(q, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.background(Color(0x33FFFFFF), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }

    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (state.resolved?.isLive != true) {
            SeekBar(state, seekFocus, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(state.position), color = Color(0xFFDDDDDD), fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(formatTime(state.duration), color = Color(0xFFDDDDDD), fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(null, { state.player.seekTo(0) }, icon = Icons.Previous, round = true, height = 44.dp)
                PillButton(null, { state.togglePlay() }, icon = if (state.playing) Icons.Pause else Icons.Play,
                    round = true, height = 44.dp, modifier = Modifier.focusRequester(playFocus))
                PillButton(null, { next() }, icon = Icons.Next, round = true, height = 44.dp)
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(null, { setPanel(if (panel == Panel.Speed) null else Panel.Speed) }, icon = Icons.Speed, round = true, height = 44.dp, selected = panel == Panel.Speed)
                if (state.qualities.size > 1) {
                    PillButton(null, { setPanel(if (panel == Panel.Quality) null else Panel.Quality) }, icon = Icons.Quality, round = true, height = 44.dp, selected = panel == Panel.Quality)
                }
                PillButton(null, { setPanel(if (panel == Panel.UpNext) null else Panel.UpNext) }, icon = Icons.UpNext, round = true, height = 44.dp, selected = panel == Panel.UpNext)
                ChannelButton(state, item, round = true)
            }
        }
    }
}
// endregion

// region Look B — Drift / Bolt

@Composable
private fun BoxScope.OverlayDriftBolt(
    state: PlayerState,
    item: VideoItem,
    playFocus: FocusRequester,
    seekFocus: FocusRequester,
    panel: Panel?,
    setPanel: (Panel?) -> Unit,
    next: () -> Boolean
) {
    val look = LocalLook.current
    Column(
        Modifier.align(Alignment.BottomCenter).padding(horizontal = 36.dp, vertical = 28.dp).fillMaxWidth()
            .background(Color(0xE60B0B0E), RoundedCornerShape(20.dp))
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(state.resolved?.title?.ifBlank { null } ?: item.title, color = look.text, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle(state, item), color = look.textDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            }
            val q = state.qualityLabel
            if (q != null) {
                Text(q, color = look.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(look.surface, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        if (state.resolved?.isLive != true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatTime(state.position), color = Color(0xFFC8C8CE), fontSize = 12.sp, modifier = Modifier.width(48.dp))
                SeekBar(state, seekFocus, Modifier.weight(1f))
                Text(formatTime(state.duration), color = Color(0xFFC8C8CE), fontSize = 12.sp, modifier = Modifier.width(48.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(null, { state.seekBy(-10_000) }, icon = Icons.Back10, round = true, height = 40.dp)
                PillButton(null, { state.togglePlay() }, icon = if (state.playing) Icons.Pause else Icons.Play,
                    round = true, height = 40.dp, primary = true, modifier = Modifier.focusRequester(playFocus))
                PillButton(null, { state.seekBy(10_000) }, icon = Icons.Forward10, round = true, height = 40.dp)
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("${trimSpeed(state.speed)}×", { setPanel(if (panel == Panel.Speed) null else Panel.Speed) }, round = true, height = 36.dp, selected = panel == Panel.Speed)
                if (state.qualities.size > 1) {
                    PillButton("Quality", { setPanel(if (panel == Panel.Quality) null else Panel.Quality) }, round = true, height = 36.dp, selected = panel == Panel.Quality)
                }
                PillButton("Up next", { setPanel(if (panel == Panel.UpNext) null else Panel.UpNext) }, round = true, height = 36.dp, selected = panel == Panel.UpNext)
                PillButton("Next", { next() }, round = true, height = 36.dp)
                ChannelButton(state, item, round = true)
            }
        }
    }
}
// endregion

@Composable
private fun ChannelButton(state: PlayerState, item: VideoItem, round: Boolean) {
    val url = state.resolved?.channelUrl ?: item.channelUrl ?: return
    val name = state.resolved?.channel?.ifBlank { null } ?: item.channel
    if (LocalLook.current.style == UiStyle.DriftBolt) {
        PillButton("Channel", { Nav.push(Page.Channel(url, name)) }, round = round, height = 36.dp)
    } else {
        PillButton(null, { Nav.push(Page.Channel(url, name)) }, icon = Icons.Channel, round = round, height = 44.dp)
    }
}

/** Quality / speed / up-next choices, shown above the controls. */
@Composable
private fun BoxScope.PanelSheet(
    panel: Panel,
    state: PlayerState,
    upNext: List<VideoItem>,
    onPick: (VideoItem) -> Unit,
    onClose: () -> Unit
) {
    val look = LocalLook.current
    val first = remember { FocusRequester() }
    LaunchedEffect(panel) {
        delay(40)
        runCatching { first.requestFocus() }
    }
    Column(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp).fillMaxWidth()
            .padding(horizontal = 36.dp)
            .background(Color(0xF20F0F0F), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val title = when (panel) {
            Panel.Quality -> "Quality"
            Panel.Speed -> "Playback speed"
            Panel.UpNext -> "Up next"
        }
        Text(title, color = look.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        when (panel) {
            Panel.Quality -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.qualities) { q ->
                    val selected = state.currentQuality == q
                    PillButton(q.label, { state.selectQuality(q); onClose() }, selected = selected,
                        modifier = if (selected) Modifier.focusRequester(first) else Modifier)
                }
            }
            Panel.Speed -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SPEEDS) { v ->
                    val selected = state.speed == v
                    PillButton("${trimSpeed(v)}×", { state.changeSpeed(v); onClose() }, selected = selected,
                        modifier = if (selected) Modifier.focusRequester(first) else Modifier)
                }
            }
            Panel.UpNext -> {
                val list = upNext.filter { it.kind == ItemKind.Video }.distinctBy { it.id }.take(20)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
                    items(list.size) { i ->
                        val v = list[i]
                        VideoCard(
                            v, list, width = 180.dp,
                            focusRequester = if (i == 0) first else remember { FocusRequester() },
                            onClick = { onPick(v) }
                        )
                    }
                }
            }
        }
    }
}

private fun subtitle(state: PlayerState, item: VideoItem): String {
    val info = state.resolved
    val channel = info?.channel?.ifBlank { null } ?: item.channel
    val views = info?.viewCount?.takeIf { it >= 0 }?.let {
        com.lordxhobo.retube.data.NewPipeRepo.compact(it) + if (state.resolved?.isLive == true) " watching" else " views"
    }
    return listOfNotNull(channel.takeIf { it.isNotBlank() }, views).joinToString(" · ")
}

private fun trimSpeed(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()
