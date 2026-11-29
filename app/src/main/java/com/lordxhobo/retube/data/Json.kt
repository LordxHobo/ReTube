package com.lordxhobo.retube.data

import org.json.JSONArray
import org.json.JSONObject

/** Small helpers for walking YouTube's deeply nested JSON. */
object Json {
    fun findFirst(o: Any?, key: String): Any? {
        when (o) {
            is JSONObject -> {
                if (o.has(key)) return o.get(key)
                val keys = o.keys()
                while (keys.hasNext()) {
                    val r = findFirst(o.opt(keys.next()), key)
                    if (r != null) return r
                }
            }
            is JSONArray -> for (i in 0 until o.length()) {
                val r = findFirst(o.opt(i), key)
                if (r != null) return r
            }
        }
        return null
    }

    /** Text from a {simpleText} / {runs:[{text}]} / {content} object. */
    fun text(o: Any?): String? {
        if (o !is JSONObject) return null
        if (o.has("simpleText")) return o.optString("simpleText")
        o.optJSONArray("runs")?.let { runs ->
            return buildString { for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text") ?: "") }
        }
        val content = o.opt("content")
        if (content is String) return content
        return null
    }

    fun objects(arr: JSONArray?): List<JSONObject> =
        if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }

    /** Calls [action] for every value stored under [key], at any depth, without descending into matches. */
    fun forEach(o: Any?, key: String, action: (JSONObject) -> Unit) {
        when (o) {
            is JSONObject -> {
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = o.opt(k)
                    if (k == key && v is JSONObject) action(v) else forEach(v, key, action)
                }
            }
            is JSONArray -> for (i in 0 until o.length()) forEach(o.opt(i), key, action)
        }
    }
}
