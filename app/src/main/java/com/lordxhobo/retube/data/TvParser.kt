package com.lordxhobo.retube.data

import org.json.JSONArray
import org.json.JSONObject

/** Turns the TV client's browse responses into shelves of videos. */
object TvParser {

    fun parseFeed(res: JSONObject): Feed {
        val raw = mutableListOf<Shelf>()
        collectShelves(res, raw)
        // Subscriptions come as many small untitled grids; join neighbours into one shelf.
        val merged = mutableListOf<Shelf>()
        for (s in raw) {
            val last = merged.lastOrNull()
            if (last != null && s.title.isEmpty() && last.title.isEmpty()) {
                merged[merged.size - 1] = last.copy(items = last.items + s.items)
            } else merged += s
        }
        val section = (Json.findFirst(res, "sectionListRenderer") ?: Json.findFirst(res, "sectionListContinuation")) as? JSONObject
        val token = section?.optJSONArray("continuations")?.optJSONObject(0)?.let {
            it.optJSONObject("nextContinuationData")?.optString("continuation")
                ?: it.optJSONObject("reloadContinuationData")?.optString("continuation")
        }
        return Feed(merged, token?.ifEmpty { null })
    }

    private fun collectShelves(o: Any?, out: MutableList<Shelf>) {
        when (o) {
            is JSONObject -> {
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = o.opt(k)
                    if ((k == "shelfRenderer" || k == "gridRenderer") && v is JSONObject) {
                        val header = v.optJSONObject("headerRenderer") ?: v.optJSONObject("header")
                        val title = header?.let { Json.text(Json.findFirst(it, "title")) } ?: ""
                        val items = mutableListOf<VideoItem>()
                        Json.forEach(v, "tileRenderer") { t -> parseTile(t)?.let(items::add) }
                        // Older/unsigned layouts use video renderers instead of tiles.
                        for (key in listOf("gridVideoRenderer", "videoRenderer", "compactVideoRenderer")) {
                            Json.forEach(v, key) { r -> parseVideoRenderer(r)?.let(items::add) }
                        }
                        if (items.isNotEmpty()) out += Shelf(title, items)
                    } else collectShelves(v, out)
                }
            }
            is JSONArray -> for (i in 0 until o.length()) collectShelves(o.opt(i), out)
        }
    }

    private fun parseVideoRenderer(r: JSONObject): VideoItem? {
        val id = r.optString("videoId").ifEmpty { return null }
        var duration: String? = null
        var live = false
        for (ov in Json.objects(r.optJSONArray("thumbnailOverlays"))) {
            ov.optJSONObject("thumbnailOverlayTimeStatusRenderer")?.let {
                duration = Json.text(it.opt("text"))
                if (it.optString("style") == "LIVE") live = true
            }
        }
        val badges = r.optJSONArray("badges")?.toString() ?: ""
        if ("BADGE_STYLE_TYPE_LIVE_NOW" in badges) live = true
        val channel = Json.text(r.opt("shortBylineText")) ?: Json.text(r.opt("longBylineText")) ?: ""
        val meta = listOfNotNull(
            Json.text(r.opt("shortViewCountText")) ?: Json.text(r.opt("viewCountText")),
            Json.text(r.opt("publishedTimeText"))
        ).joinToString(" · ")
        return VideoItem(
            kind = if (live) ItemKind.Live else ItemKind.Video,
            id = id,
            title = Json.text(r.opt("title")) ?: "",
            channel = channel,
            meta = meta,
            duration = if (live) "LIVE" else duration
        )
    }

    private fun parseTile(t: JSONObject): VideoItem? {
        val raw = t.toString()
        if ("adBadgeViewModel" in raw || "googleadservices" in raw) return null // ads

        val cmd = t.optJSONObject("onSelectCommand")
        val watch = Json.findFirst(cmd, "watchEndpoint") as? JSONObject
        val reel = Json.findFirst(cmd, "reelWatchEndpoint") as? JSONObject
        val browse = Json.findFirst(cmd, "browseEndpoint") as? JSONObject
        val videoId = watch?.optString("videoId")?.ifEmpty { null }
            ?: reel?.optString("videoId")?.ifEmpty { null }
        val browseId = browse?.optString("browseId")?.ifEmpty { null }

        val header = t.optJSONObject("header")?.optJSONObject("tileHeaderRenderer")
        val md = t.optJSONObject("metadata")?.optJSONObject("tileMetadataRenderer")
            ?: Json.objects(header?.optJSONArray("thumbnailOverlays"))
                .firstNotNullOfOrNull { it.optJSONObject("tileMetadataRenderer") }
        val title = Json.text(md?.opt("title")) ?: ""

        val lines = Json.objects(md?.optJSONArray("lines")).mapNotNull { line ->
            Json.objects(line.optJSONObject("lineRenderer")?.optJSONArray("items"))
                .mapNotNull { Json.text(it.optJSONObject("lineItemRenderer")?.opt("text"))?.trim() }
                .filter { it.isNotEmpty() && it != "•" }
                .joinToString(" · ")
                .ifEmpty { null }
        }

        val thumbs = Json.objects(header?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))
        var duration: String? = null
        var live = false
        var progress: Int? = null
        for (ov in Json.objects(header?.optJSONArray("thumbnailOverlays"))) {
            ov.optJSONObject("thumbnailOverlayTimeStatusRenderer")?.let {
                duration = Json.text(it.opt("text"))
                if (it.optString("style") == "LIVE") live = true
            }
            ov.optJSONObject("thumbnailOverlayResumePlaybackRenderer")?.let {
                progress = it.optInt("percentDurationWatched")
            }
        }
        val isShort = reel != null || t.optString("style") == "TILE_STYLE_YTLR_SHORTS"

        // Playlist tiles: open the playlist instead of playing its first video.
        val contentType = t.optString("contentType")
        val playlistId = (Json.findFirst(cmd, "watchPlaylistEndpoint") as? JSONObject)?.optString("playlistId")?.ifEmpty { null }
            ?: watch?.optString("playlistId")?.ifEmpty { null }
        if (contentType == "TILE_CONTENT_TYPE_PLAYLIST" || (videoId == null && playlistId != null)) {
            val pid = browseId ?: playlistId?.let { "VL$it" } ?: t.optString("contentId").ifEmpty { null } ?: return null
            return VideoItem(
                kind = ItemKind.Playlist, id = pid, title = title,
                channel = lines.getOrNull(0) ?: "", meta = lines.drop(1).joinToString(" · "),
                thumbnail = thumbs.lastOrNull()?.optString("url")?.ifEmpty { null }
            )
        }

        val kind = when {
            videoId != null && isShort -> ItemKind.Short
            videoId != null && live -> ItemKind.Live
            videoId != null -> ItemKind.Video
            browseId != null && browseId.startsWith("UC") -> ItemKind.Channel
            browseId != null -> ItemKind.Playlist
            else -> return null
        }
        return VideoItem(
            kind = kind,
            id = videoId ?: browseId!!,
            title = title,
            channel = lines.getOrNull(0) ?: "",
            meta = lines.drop(1).joinToString(" · "),
            thumbnail = thumbs.lastOrNull()?.optString("url")?.ifEmpty { null },
            duration = duration,
            progress = progress
        )
    }
}
