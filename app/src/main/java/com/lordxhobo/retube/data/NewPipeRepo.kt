package com.lordxhobo.retube.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** Everything that works without an account, through NewPipeExtractor. */
object NewPipeRepo {
    private val yt get() = ServiceList.YouTube

    private val KIOSKS = listOf(
        "live" to "Live now",
        "trending_gaming" to "Trending in gaming",
        "trending_music" to "Trending in music",
        "trending_movies_and_shows" to "Movie & show trailers",
        "trending_podcasts_episodes" to "Trending podcasts"
    )

    fun kiosk(id: String): List<VideoItem> {
        val extractor = yt.kioskList.getExtractorById(id, null)
        extractor.fetchPage()
        return KioskInfo.getInfo(extractor).relatedItems.mapNotNull(::toItem)
    }

    /** Signed-out Home: one row per YouTube chart. Rows that fail are skipped. */
    fun homeShelves(): List<Shelf> = runBlocking {
        // All charts at once instead of one after another.
        KIOSKS.map { (id, title) ->
            async(Dispatchers.IO) { runCatching { Shelf(title, kiosk(id)) }.getOrNull() }
        }.awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
    }

    class SearchPage(val items: List<VideoItem>, val next: Page?)

    fun search(query: String, filter: String = "videos"): SearchPage {
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(yt, handler)
        return SearchPage(info.relatedItems.mapNotNull(::toItem), info.nextPage)
    }

    fun searchMore(query: String, page: Page, filter: String = "videos"): SearchPage {
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter), "")
        val more = SearchInfo.getMoreItems(yt, handler, page)
        return SearchPage(more.items.mapNotNull(::toItem), more.nextPage)
    }

    /** Shorts without an account: a search for #shorts, keeping only short-form results. */
    fun shorts(): List<VideoItem> =
        search("#shorts").items.filter { it.kind == ItemKind.Short }

    class Channel(val name: String, val avatar: String?, val subscribers: Long, val videos: List<VideoItem>)

    fun channel(idOrUrl: String): Channel {
        val url = if (idOrUrl.startsWith("http")) idOrUrl else "https://www.youtube.com/channel/$idOrUrl"
        val info = ChannelInfo.getInfo(yt, url)
        val videosTab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters } ?: info.tabs.firstOrNull()
        val videos = videosTab?.let { tab ->
            runCatching { ChannelTabInfo.getInfo(yt, tab).relatedItems.mapNotNull(::toItem) }.getOrNull()
        } ?: emptyList()
        return Channel(
            name = info.name,
            avatar = info.avatars.maxByOrNull { it.height }?.url,
            subscribers = info.subscriberCount,
            videos = videos
        )
    }

    fun videoId(url: String): String? = runCatching { yt.streamLHFactory.getId(url) }.getOrNull()

    fun toItem(item: InfoItem): VideoItem? = when (item) {
        is StreamInfoItem -> {
            val id = videoId(item.url) ?: return null
            val live = item.streamType == StreamType.LIVE_STREAM || item.streamType == StreamType.AUDIO_LIVE_STREAM
            VideoItem(
                kind = when {
                    live -> ItemKind.Live
                    item.isShortFormContent -> ItemKind.Short
                    else -> ItemKind.Video
                },
                id = id,
                title = item.name ?: "",
                channel = item.uploaderName ?: "",
                meta = listOfNotNull(
                    item.viewCount.takeIf { it >= 0 }?.let { formatViews(it, live) },
                    item.textualUploadDate
                ).joinToString(" · "),
                thumbnail = item.thumbnails.maxByOrNull { it.height }?.url,
                duration = if (live) "LIVE" else item.duration.takeIf { it > 0 }?.let(::formatDuration),
                channelUrl = item.uploaderUrl
            )
        }
        is ChannelInfoItem -> VideoItem(
            kind = ItemKind.Channel,
            id = item.url,
            title = item.name ?: "",
            meta = item.subscriberCount.takeIf { it >= 0 }?.let { "${compact(it)} subscribers" } ?: "",
            thumbnail = item.thumbnails.maxByOrNull { it.height }?.url
        )
        is PlaylistInfoItem -> VideoItem(
            kind = ItemKind.Playlist,
            id = item.url,
            title = item.name ?: "",
            channel = item.uploaderName ?: "",
            thumbnail = item.thumbnails.maxByOrNull { it.height }?.url
        )
        else -> null
    }

    fun formatDuration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun compact(n: Long): String = when {
        n >= 1_000_000_000 -> "%.1fB".format(n / 1e9)
        n >= 1_000_000 -> "%.1fM".format(n / 1e6)
        n >= 1_000 -> "%.1fK".format(n / 1e3)
        else -> n.toString()
    }.replace(".0", "")

    private fun formatViews(n: Long, live: Boolean) = if (live) "${compact(n)} watching" else "${compact(n)} views"
}
