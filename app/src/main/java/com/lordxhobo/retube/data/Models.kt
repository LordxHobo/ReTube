package com.lordxhobo.retube.data

import org.json.JSONArray
import org.json.JSONObject

enum class ItemKind { Video, Short, Live, Channel, Playlist }

data class VideoItem(
    val kind: ItemKind,
    /** Video id, channel id (UC…) or playlist/browse id. */
    val id: String,
    val title: String,
    val channel: String = "",
    val meta: String = "",
    val thumbnail: String? = null,
    val duration: String? = null,
    /** 0–100 watched, when the account reports it. */
    val progress: Int? = null,
    val channelUrl: String? = null
) {
    val isPlayable get() = kind == ItemKind.Video || kind == ItemKind.Short || kind == ItemKind.Live
    val watchUrl get() = "https://www.youtube.com/watch?v=$id"

    /**
     * Small thumbnail for cards. Videos use YouTube's 320×180 image (a fraction of the size of
     * the HD ones feeds hand out), which loads and decodes much faster on the Fire TV.
     */
    val image: String?
        get() = when (kind) {
            ItemKind.Video, ItemKind.Live -> "https://i.ytimg.com/vi/$id/mqdefault.jpg"
            ItemKind.Short -> thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
            else -> thumbnail
        }

    /** Bigger image for the featured video. */
    val imageLarge: String?
        get() = if (kind == ItemKind.Video || kind == ItemKind.Live) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else thumbnail

    fun toJson(): JSONObject = JSONObject()
        .put("k", kind.name).put("id", id).put("t", title).put("c", channel).put("m", meta)
        .put("th", thumbnail).put("d", duration).put("p", progress).put("cu", channelUrl)

    companion object {
        fun fromJson(o: JSONObject): VideoItem? = runCatching {
            VideoItem(
                kind = ItemKind.valueOf(o.getString("k")),
                id = o.getString("id"),
                title = o.optString("t"),
                channel = o.optString("c"),
                meta = o.optString("m"),
                thumbnail = o.optString("th").ifEmpty { null },
                duration = o.optString("d").ifEmpty { null },
                progress = if (o.has("p")) o.optInt("p") else null,
                channelUrl = o.optString("cu").ifEmpty { null }
            )
        }.getOrNull()

        fun listToJson(items: List<VideoItem>): JSONArray = JSONArray().apply { items.forEach { put(it.toJson()) } }
        fun listFromJson(arr: JSONArray?): List<VideoItem> = Json.objects(arr).mapNotNull(::fromJson)
    }
}

data class Shelf(val title: String, val items: List<VideoItem>)

/** A page of shelves plus what to ask for to get more. */
data class Feed(val shelves: List<Shelf>, val continuation: String? = null)
