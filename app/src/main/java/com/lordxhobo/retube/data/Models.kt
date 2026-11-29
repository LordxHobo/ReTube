package com.lordxhobo.retube.data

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

    /** Best-effort thumbnail: the one we were given, else YouTube's standard image for the id. */
    val image: String?
        get() = thumbnail ?: if (isPlayable) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else null
}

data class Shelf(val title: String, val items: List<VideoItem>)

/** A page of shelves plus what to ask for to get more. */
data class Feed(val shelves: List<Shelf>, val continuation: String? = null)
