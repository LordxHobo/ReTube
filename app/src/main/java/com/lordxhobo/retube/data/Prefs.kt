package com.lordxhobo.retube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class UiStyle(val label: String) {
    YouTubeTV("YouTube TV"),
    DriftBolt("Drift / Bolt")
}

/** Max quality the player starts at. 0 = automatic. */
val QUALITY_CHOICES = listOf(0, 2160, 1440, 1080, 720, 480)

enum class SkipMode(val label: String) {
    Auto("Skip automatically"),
    Ask("Show a skip button"),
    Off("Off")
}

/** SponsorBlock categories we offer, with their API names. */
val SPONSOR_CATEGORIES = listOf(
    "sponsor" to "Sponsors",
    "selfpromo" to "Self-promotion",
    "interaction" to "Like/subscribe reminders",
    "intro" to "Intros",
    "outro" to "Endcards / credits",
    "preview" to "Previews / recaps",
    "music_offtopic" to "Non-music in music videos",
    "filler" to "Filler tangents"
)

object Prefs {
    private lateinit var sp: SharedPreferences

    var style by mutableStateOf(UiStyle.YouTubeTV)
        private set
    var maxQuality by mutableStateOf(1080)
        private set
    var preferHdr by mutableStateOf(true)
        private set
    var skipMode by mutableStateOf(SkipMode.Auto)
        private set
    var enabledCategories by mutableStateOf(setOf("sponsor", "selfpromo", "interaction"))
        private set
    var dark by mutableStateOf(true)
        private set
    var hideShorts by mutableStateOf(false)
        private set
    var showStats by mutableStateOf(false)
        private set

    fun init(context: Context) {
        sp = context.getSharedPreferences("retube", Context.MODE_PRIVATE)
        style = runCatching { UiStyle.valueOf(sp.getString("style", null)!!) }.getOrDefault(UiStyle.YouTubeTV)
        maxQuality = sp.getInt("maxQuality", 1080)
        preferHdr = sp.getBoolean("preferHdr", true)
        skipMode = runCatching { SkipMode.valueOf(sp.getString("skipMode", null)!!) }.getOrDefault(SkipMode.Auto)
        enabledCategories = sp.getStringSet("sbCategories", null)?.toSet() ?: enabledCategories
        dark = sp.getBoolean("dark", true)
        hideShorts = sp.getBoolean("hideShorts", false)
        showStats = sp.getBoolean("showStats", false)
    }

    fun updateStyle(v: UiStyle) { style = v; sp.edit().putString("style", v.name).apply() }
    fun updateMaxQuality(v: Int) { maxQuality = v; sp.edit().putInt("maxQuality", v).apply() }
    fun updatePreferHdr(v: Boolean) { preferHdr = v; sp.edit().putBoolean("preferHdr", v).apply() }
    fun updateSkipMode(v: SkipMode) { skipMode = v; sp.edit().putString("skipMode", v.name).apply() }
    fun updateDark(v: Boolean) { dark = v; sp.edit().putBoolean("dark", v).apply() }
    fun updateHideShorts(v: Boolean) { hideShorts = v; sp.edit().putBoolean("hideShorts", v).apply() }
    fun updateShowStats(v: Boolean) { showStats = v; sp.edit().putBoolean("showStats", v).apply() }
    fun toggleCategory(id: String) {
        enabledCategories = if (id in enabledCategories) enabledCategories - id else enabledCategories + id
        sp.edit().putStringSet("sbCategories", enabledCategories).apply()
    }

    // Raw storage used by the account code.
    fun getString(key: String): String? = sp.getString(key, null)
    fun putString(key: String, value: String?) { sp.edit().putString(key, value).apply() }
    fun getLong(key: String): Long = sp.getLong(key, 0L)
    fun putLong(key: String, value: Long) { sp.edit().putLong(key, value).apply() }
}
