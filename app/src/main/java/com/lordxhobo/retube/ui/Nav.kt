package com.lordxhobo.retube.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import com.lordxhobo.retube.data.ItemKind
import com.lordxhobo.retube.data.VideoItem

enum class Tab(val label: String) { Search("Search"), Home("Home"), Subscriptions("Subscriptions"), Shorts("Shorts"), Live("Live"), Library("Library"), Settings("Settings") }

/** Full-screen pages drawn over the tabs. */
sealed class Page {
    data class Player(val item: VideoItem, val queue: List<VideoItem>) : Page()
    data class ShortsPlayer(val items: List<VideoItem>, val start: Int) : Page()
    data class Channel(val id: String, val name: String) : Page()
    data class Playlist(val browseId: String, val title: String) : Page()
    data object SignIn : Page()
    data object Profile : Page()
    data class Update(val info: com.lordxhobo.retube.data.UpdateInfo) : Page()
}

/** Tabs to show; Shorts can be hidden in Settings. */
fun visibleTabs(): List<Tab> = Tab.entries.filter { it != Tab.Shorts || !com.lordxhobo.retube.data.Prefs.hideShorts }

object Nav {
    var tab by mutableStateOf(Tab.Home)
    val pages = mutableStateListOf<Page>()

    /** The card that opened the current page, so focus can go back to it. */
    var returnFocus: FocusRequester? = null

    fun push(page: Page) { pages.add(page) }

    /** Returns false when there's nothing to close (so Back can leave the app). */
    fun back(): Boolean {
        if (pages.isEmpty()) return false
        pages.removeAt(pages.size - 1)
        return true
    }

    fun open(item: VideoItem, context: List<VideoItem>) {
        when (item.kind) {
            ItemKind.Short -> {
                val shorts = context.filter { it.kind == ItemKind.Short }
                push(Page.ShortsPlayer(shorts.ifEmpty { listOf(item) }, shorts.indexOf(item).coerceAtLeast(0)))
            }
            ItemKind.Video, ItemKind.Live -> {
                val after = context.dropWhile { it != item }.drop(1).filter { it.kind == ItemKind.Video }
                push(Page.Player(item, after))
            }
            ItemKind.Channel -> push(Page.Channel(item.id, item.title))
            ItemKind.Playlist -> push(Page.Playlist(item.id, item.title))
        }
    }
}
