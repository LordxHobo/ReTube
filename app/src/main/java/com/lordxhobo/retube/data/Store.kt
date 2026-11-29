package com.lordxhobo.retube.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Last loaded feeds on disk, so Home shows something instantly on launch while it refreshes. */
object FeedStore {
    private lateinit var dir: File

    fun init(context: Context) {
        dir = File(context.filesDir, "feeds").apply { mkdirs() }
    }

    private fun file(key: String) = File(dir, key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    fun save(key: String, shelves: List<Shelf>) {
        runCatching {
            val arr = JSONArray()
            shelves.forEach { s -> arr.put(JSONObject().put("title", s.title).put("items", VideoItem.listToJson(s.items))) }
            file(key).writeText(arr.toString())
        }
    }

    fun load(key: String): List<Shelf>? = runCatching {
        val f = file(key)
        if (!f.exists()) return null
        Json.objects(JSONArray(f.readText())).map { Shelf(it.optString("title"), VideoItem.listFromJson(it.optJSONArray("items"))) }
    }.getOrNull()

    fun clear() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }
}

/**
 * Videos watched in ReTube, kept on the TV: resume positions, "Continue watching", and
 * "Because you watched" rows on Home.
 */
object History {
    data class Entry(
        val item: VideoItem,
        val positionMs: Long,
        val durationMs: Long,
        val at: Long,
        val related: List<VideoItem>
    ) {
        val fraction get() = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    }

    private lateinit var file: File
    private val entries = mutableListOf<Entry>()
    private const val MAX = 60

    /** Bumps on every change, so Compose re-reads the rows. */
    var version by mutableIntStateOf(0)
        private set

    fun init(context: Context) {
        file = File(context.filesDir, "history.json")
        runCatching {
            if (!file.exists()) return
            Json.objects(JSONArray(file.readText())).forEach { o ->
                val item = VideoItem.fromJson(o.getJSONObject("item")) ?: return@forEach
                entries += Entry(item, o.optLong("pos"), o.optLong("dur"), o.optLong("at"),
                    VideoItem.listFromJson(o.optJSONArray("rel")))
            }
        }
    }

    private fun persist() {
        val snapshot = synchronized(entries) { entries.toList() }
        runCatching {
            val arr = JSONArray()
            snapshot.forEach { e ->
                arr.put(JSONObject().put("item", e.item.toJson()).put("pos", e.positionMs).put("dur", e.durationMs)
                    .put("at", e.at).put("rel", VideoItem.listToJson(e.related.take(15))))
            }
            file.writeText(arr.toString())
        }
        version++
    }

    fun record(item: VideoItem, positionMs: Long, durationMs: Long) {
        if (item.kind != ItemKind.Video) return
        synchronized(entries) {
            val old = entries.firstOrNull { it.item.id == item.id }
            entries.removeAll { it.item.id == item.id }
            entries.add(0, Entry(item.copy(progress = null), positionMs, durationMs, System.currentTimeMillis(), old?.related ?: emptyList()))
            while (entries.size > MAX) entries.removeAt(entries.size - 1)
        }
        persist()
    }

    fun setRelated(videoId: String, related: List<VideoItem>) {
        synchronized(entries) {
            val i = entries.indexOfFirst { it.item.id == videoId }
            if (i < 0) return
            entries[i] = entries[i].copy(related = related.filter { it.kind == ItemKind.Video }.take(15))
        }
        persist()
    }

    /** Where to resume, if the video was left part-way through. */
    fun resumePosition(videoId: String): Long {
        val e = synchronized(entries) { entries.firstOrNull { it.item.id == videoId } } ?: return 0
        return if (e.fraction in 0.03f..0.92f) e.positionMs else 0
    }

    /** Rows for the top of Home, built from what was watched here. No network needed. */
    fun homeRows(includeBecause: Boolean): List<Shelf> {
        val list = synchronized(entries) { entries.toList() }
        val rows = mutableListOf<Shelf>()
        val cont = list.filter { it.fraction in 0.03f..0.92f }.take(12)
            .map { it.item.copy(progress = (it.fraction * 100).toInt().coerceIn(1, 99)) }
        if (cont.isNotEmpty()) rows += Shelf("Continue watching", cont)
        if (includeBecause) {
            val seen = list.map { it.item.id }.toMutableSet()
            for (e in list.filter { it.related.isNotEmpty() }.take(3)) {
                val fresh = e.related.filter { it.id !in seen }
                if (fresh.size >= 4) {
                    rows += Shelf("Because you watched ${e.item.title}", fresh)
                    seen += fresh.map { it.id }
                }
            }
        }
        return rows
    }

    fun clear() {
        synchronized(entries) { entries.clear() }
        persist()
    }
}
