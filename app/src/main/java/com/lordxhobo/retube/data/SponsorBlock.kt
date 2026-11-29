package com.lordxhobo.retube.data

import org.json.JSONArray
import java.net.URLEncoder

data class Segment(val startMs: Long, val endMs: Long, val category: String) {
    val label get() = SPONSOR_CATEGORIES.firstOrNull { it.first == category }?.second ?: category
}

object SponsorBlock {
    /** Skippable segments for a video, limited to the categories turned on in Settings. Blocking. */
    fun segments(videoId: String, categories: Set<String>): List<Segment> {
        if (categories.isEmpty()) return emptyList()
        val cats = URLEncoder.encode(JSONArray(categories.toList()).toString(), "UTF-8")
        val url = "https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&categories=$cats"
        val text = runCatching { Http.getText(url) }.getOrNull() ?: return emptyList() // 404 = none
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return Json.objects(arr).mapNotNull { o ->
            if (o.optString("actionType", "skip") != "skip") return@mapNotNull null
            val seg = o.optJSONArray("segment") ?: return@mapNotNull null
            val start = (seg.optDouble(0) * 1000).toLong()
            val end = (seg.optDouble(1) * 1000).toLong()
            if (end - start < 1000) null else Segment(start, end, o.optString("category"))
        }.sortedBy { it.startMs }
    }
}
