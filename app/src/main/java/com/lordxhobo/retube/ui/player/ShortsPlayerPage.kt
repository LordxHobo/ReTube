package com.lordxhobo.retube.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.lordxhobo.retube.player.StreamResolver
import com.lordxhobo.retube.ui.Icons
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav
import com.lordxhobo.retube.ui.Page
import kotlinx.coroutines.delay

/** Vertical Shorts: Up/Down for the previous/next Short, OK to pause, Left/Right to seek. */
@Composable
fun ShortsPlayerPage(page: Page.ShortsPlayer) {
    val state = rememberPlayerState()
    val look = LocalLook.current
    var index by remember { mutableIntStateOf(page.start.coerceIn(0, (page.items.size - 1).coerceAtLeast(0))) }
    val focus = remember { FocusRequester() }
    val item = page.items.getOrNull(index) ?: return

    LaunchedEffect(index) {
        // Look up the next two Shorts right away, so moving down is instant.
        page.items.drop(index + 1).take(2).forEach { StreamResolver.prefetch(it.id) }
        state.player.repeatMode = Player.REPEAT_MODE_ONE
        state.load(item)
    }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { focus.requestFocus() }
        while (true) {
            state.tick()
            delay(250)
        }
    }
    BackHandler { Nav.back() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.key) {
                    Key.DirectionDown -> { if (index < page.items.size - 1) index++; true }
                    Key.DirectionUp -> { if (index > 0) index--; true }
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause -> { state.togglePlay(); true }
                    Key.DirectionLeft -> { state.seekBy(-5_000); true }
                    Key.DirectionRight -> { state.seekBy(5_000); true }
                    else -> false
                }
            }
            .focusRequester(focus)
            .focusable()
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center) {
            Box(Modifier.fillMaxHeight().aspectRatio(9f / 16f).clip(RoundedCornerShape(0.dp))) {
                VideoSurface(state, Modifier.fillMaxSize())
                if (state.loading || state.buffering) {
                    CircularProgressIndicator(color = look.accent, modifier = Modifier.align(Alignment.Center).size(40.dp))
                }
                if (!state.playing && !state.loading && !state.buffering) {
                    Icon(Icons.Play, "Paused", tint = Color.White, modifier = Modifier.align(Alignment.Center).size(56.dp))
                }
                // Thin progress line along the bottom.
                val d = state.duration.coerceAtLeast(1)
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x40FFFFFF))) {
                    Box(Modifier.fillMaxWidth((state.position.toFloat() / d).coerceIn(0f, 1f)).fillMaxHeight().background(look.accent))
                }
            }
            Column(
                Modifier.width(260.dp).fillMaxHeight().padding(start = 28.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    state.resolved?.title?.ifBlank { null } ?: item.title,
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 4, overflow = TextOverflow.Ellipsis
                )
                val channel = state.resolved?.channel?.ifBlank { null } ?: item.channel
                if (channel.isNotBlank()) Text(channel, color = Color(0xFFBBBBBB), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Text(
                    "${index + 1} / ${page.items.size}   ▲▼ to browse",
                    color = Color(0xFF888888), fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp)
                )
            }
        }
        val err = state.error
        if (err != null) {
            Text(
                "Can't play this Short — press ▼ for the next one",
                color = Color.White, fontSize = 14.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(24.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(10.dp)).padding(12.dp)
            )
        }
    }
}
