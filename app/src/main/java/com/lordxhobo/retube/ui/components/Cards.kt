package com.lordxhobo.retube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lordxhobo.retube.data.ItemKind
import com.lordxhobo.retube.data.Shelf
import com.lordxhobo.retube.data.UiStyle
import com.lordxhobo.retube.data.VideoItem
import com.lordxhobo.retube.ui.LocalLook
import com.lordxhobo.retube.ui.Nav

/** Thumbnail with duration/LIVE badge and watch progress. */
@Composable
fun Thumbnail(item: VideoItem, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(look.cardRadius)
    Box(modifier.clip(shape).background(look.surface)) {
        AsyncImage(
            model = item.image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        val badge = item.duration
        if (badge != null) {
            val live = item.kind == ItemKind.Live || badge.equals("LIVE", true)
            Text(
                text = if (live) "LIVE" else badge,
                color = if (live && look.style == UiStyle.DriftBolt) look.onAccent else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(if (live) look.accent else Color(0xCC000000), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        val p = item.progress
        if (p != null && p > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
                Box(Modifier.fillMaxWidth(p / 100f).fillMaxHeight().background(look.accent))
            }
        }
    }
}

/** A video/channel/playlist card for rows and grids. */
@Composable
fun VideoCard(
    item: VideoItem,
    context: List<VideoItem>,
    width: Dp = Dp.Unspecified,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onClick: (() -> Unit)? = null
) {
    val look = LocalLook.current
    val isShort = item.kind == ItemKind.Short
    val isChannel = item.kind == ItemKind.Channel
    Column(
        if (width == Dp.Unspecified) modifier.fillMaxWidth() else modifier.width(width),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TvFocusable(
            onClick = onClick ?: {
                Nav.returnFocus = focusRequester
                Nav.open(item, context)
            },
            modifier = Modifier
                .focusRequester(focusRequester)
                .fillMaxWidth()
                .aspectRatio(if (isShort) 9f / 16f else 16f / 9f),
            shape = if (isChannel) CircleShape else RoundedCornerShape(look.cardRadius),
            onFocus = { Prefetch.onFocus(item) }
        ) {
            if (isChannel) {
                AsyncImage(
                    model = item.image, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape).background(look.surface)
                )
            } else Thumbnail(item, Modifier.fillMaxSize())
        }
        Text(
            item.title,
            color = look.text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp
        )
        val sub = listOf(item.channel, item.meta).filter { it.isNotBlank() }.joinToString(" · ")
        if (sub.isNotEmpty()) {
            Text(
                sub, color = look.textDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A titled horizontal row of cards. */
@Composable
fun ShelfRow(
    shelf: Shelf,
    modifier: Modifier = Modifier,
    startPadding: Dp = 0.dp,
    firstFocus: FocusRequester? = null
) {
    val look = LocalLook.current
    val hasShorts = shelf.items.any { it.kind == ItemKind.Short }
    val width = when {
        hasShorts -> 116.dp
        look.style == UiStyle.DriftBolt -> 196.dp
        else -> 210.dp
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (shelf.title.isNotEmpty()) {
            Text(
                shelf.title, color = look.text, fontSize = 17.sp,
                fontWeight = if (look.style == UiStyle.DriftBolt) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier.padding(start = startPadding)
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(start = startPadding, end = 40.dp, top = 6.dp, bottom = 6.dp)
        ) {
            itemsIndexed(shelf.items, key = { i, it -> "$i-${it.id}" }) { i, item ->
                if (i == 0 && firstFocus != null) VideoCard(item, shelf.items, width, focusRequester = firstFocus)
                else VideoCard(item, shelf.items, width)
            }
        }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = LocalLook.current.accent, modifier = Modifier.size(40.dp))
    }
}

@Composable
fun Message(title: String, body: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val look = LocalLook.current
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = look.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (body != null) Text(body, color = look.textDim, fontSize = 14.sp, modifier = Modifier.width(460.dp))
            if (action != null) {
                Spacer(Modifier.height(8.dp))
                action()
            }
        }
    }
}
