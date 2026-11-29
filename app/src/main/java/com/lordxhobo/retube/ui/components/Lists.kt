package com.lordxhobo.retube.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lordxhobo.retube.data.ItemKind
import com.lordxhobo.retube.data.Prefs
import com.lordxhobo.retube.data.Shelf
import com.lordxhobo.retube.data.VideoItem
import kotlinx.coroutines.delay

/** Vertical list of rows, with an optional header (chips, hero…) on top. */
@Composable
fun ShelfList(
    shelves: List<Shelf>,
    startPadding: Dp,
    modifier: Modifier = Modifier,
    firstFocus: FocusRequester? = null,
    onEnd: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null
) {
    val hide = Prefs.hideShorts
    val shown = if (!hide) shelves else shelves
        .filter { it.title != "Shorts" }
        .map { s -> s.copy(items = s.items.filter { it.kind != ItemKind.Short }) }
        .filter { it.items.isNotEmpty() }
    LazyColumn(
        modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)
    ) {
        if (header != null) item("header") { header() }
        itemsIndexed(shown, key = { i, s -> "$i-${s.title}" }) { i, shelf ->
            ShelfRow(shelf, startPadding = startPadding, firstFocus = if (i == 0) firstFocus else null)
            if (onEnd != null && i == shown.size - 1) {
                LaunchedEffect(shown.size) { onEnd() }
            }
        }
    }
}

/** Grid of cards; [onEnd] is called when the last row comes into view (for loading more). */
@Composable
fun VideoGrid(
    items: List<VideoItem>,
    columns: Int,
    startPadding: Dp,
    modifier: Modifier = Modifier,
    firstFocus: FocusRequester? = null,
    onEnd: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null
) {
    val items = if (Prefs.hideShorts) items.filter { it.kind != ItemKind.Short } else items
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(start = startPadding, end = 40.dp, top = 10.dp, bottom = 40.dp)
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        itemsIndexed(items, key = { i, it -> "$i-${it.id}" }) { i, item ->
            if (i == 0 && firstFocus != null) VideoCard(item, items, focusRequester = firstFocus)
            else VideoCard(item, items)
            if (onEnd != null && i == items.size - 1) {
                LaunchedEffect(items.size) { onEnd() }
            }
        }
    }
}

/** Moves focus to [requester] once, shortly after it appears. */
@Composable
fun FocusOnce(requester: FocusRequester, key: Any?) {
    LaunchedEffect(key) {
        delay(120)
        runCatching { requester.requestFocus() }
    }
}
