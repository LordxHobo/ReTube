package com.lordxhobo.retube.data

import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

/**
 * Signed-in feeds (Home, Subscriptions, History, Watch later) straight from YouTube's TV
 * client API, using the account's token. Signed-out content comes from NewPipe instead.
 */
object InnerTube {
    const val TV_UA =
        "Mozilla/5.0 (Linux armeabi-v7a; Android 7.1.2; Fire OS 6.0) Cobalt/22.lts.3.306369-gold " +
            "(unlike Gecko) v8/8.8.278.8-jit gles Starboard/13, Amazon_ATV_mediatek8695_2019/NS6294 " +
            "(Amazon, AFTMM, Wireless) com.amazon.firetv.youtube/22.3.r2.v66.0"
    private const val CLIENT_NAME = "TVHTML5"
    private const val CLIENT_VERSION = "7.20260901.15.00"
    private const val BASE = "https://www.youtube.com/youtubei/v1/"

    const val HOME = "FEwhat_to_watch"
    const val SUBSCRIPTIONS = "FEsubscriptions"
    const val HISTORY = "FEhistory"
    const val WATCH_LATER = "VLWL"
    const val LIBRARY = "FEmy_youtube"
    const val PLAYLISTS = "FEplaylist_aggregation"
    const val LIKED = "VLLL"

    private fun context(): JSONObject {
        val locale = Locale.getDefault()
        val client = JSONObject()
            .put("clientName", CLIENT_NAME)
            .put("clientVersion", CLIENT_VERSION)
            .put("clientScreen", "WATCH")
            .put("userAgent", TV_UA)
            .put("browserName", "Cobalt")
            .put("browserVersion", "22.lts.3.306369-gold")
            .put("tvAppInfo", JSONObject()
                .put("appQuality", "TV_APP_QUALITY_FULL_ANIMATION")
                .put("zylonLeftNav", true))
            .put("webpSupport", false)
            .put("animatedWebpSupport", true)
            .put("hl", locale.language.ifBlank { "en" })
            .put("gl", locale.country.ifBlank { "US" })
            .put("utcOffsetMinutes", TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000)
        return JSONObject()
            .put("client", client)
            .put("user", JSONObject().put("enableSafetyMode", false).put("lockedSafetyMode", false))
    }

    /**
     * POSTs to an InnerTube endpoint as the TV app. With [requireAuth] it returns null when not
     * signed in; otherwise it asks anonymously, like SmartTube does for signed-out Home. Blocking.
     */
    fun call(endpoint: String, body: JSONObject, requireAuth: Boolean = true): JSONObject? {
        val token = Account.bearer()
        if (token == null && requireAuth) return null
        body.put("context", context())
        body.put("racyCheckOk", true)
        body.put("contentCheckOk", true)
        val (code, text) = Http.postJson(
            "$BASE$endpoint?prettyPrint=false",
            body.toString(),
            listOfNotNull(
                token?.let { "Authorization" to "Bearer $it" },
                "User-Agent" to TV_UA,
                "X-Youtube-Client-Name" to "7",
                "X-Youtube-Client-Version" to CLIENT_VERSION,
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/tv"
            ).toMap()
        )
        if (code !in 200..299) throw IllegalStateException("YouTube returned HTTP $code")
        return JSONObject(text)
    }

    fun browse(browseId: String): Feed {
        val res = call("browse", JSONObject().put("browseId", browseId), requireAuth = false) ?: return Feed(emptyList())
        return TvParser.parseFeed(res)
    }

    /**
     * Tells YouTube the video was watched, so it lands in your history and shapes your
     * recommendations. Best effort. Blocking.
     */
    fun markWatched(trackingBaseUrl: String) {
        val token = Account.bearer() ?: return
        val cpn = (1..16).map { "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_".random() }.joinToString("")
        val sep = if ('?' in trackingBaseUrl) "&" else "?"
        Http.getText(
            "$trackingBaseUrl${sep}ver=2&cpn=$cpn&cmt=0&el=detailpage&fs=0&rt=0",
            mapOf("Authorization" to "Bearer $token", "User-Agent" to TV_UA)
        )
    }

    /** The signed-in account's own channel id (UC…), if YouTube tells us. Blocking. */
    fun ownChannelId(): String? {
        val name = Account.name
        for (endpoint in listOf("guide", "browse")) {
            val body = if (endpoint == "browse") JSONObject().put("browseId", LIBRARY) else JSONObject()
            val res = runCatching { call(endpoint, body) }.getOrNull() ?: continue
            var found: String? = null
            // An entry titled with the account's name that links to a channel.
            Json.forEach(res, "guideEntryRenderer") { e ->
                if (found != null) return@forEach
                val id = (Json.findFirst(e, "browseEndpoint") as? JSONObject)?.optString("browseId") ?: return@forEach
                val title = Json.text(e.opt("formattedTitle")) ?: Json.text(e.opt("title"))
                if (id.startsWith("UC") && (name == null || title == name)) found = id
            }
            if (found == null) {
                Json.forEach(res, "avatarLockupRenderer") { e ->
                    if (found != null) return@forEach
                    val id = (Json.findFirst(e, "browseEndpoint") as? JSONObject)?.optString("browseId") ?: return@forEach
                    if (id.startsWith("UC")) found = id
                }
            }
            if (found != null) return found
        }
        return null
    }

    fun more(continuation: String): Feed {
        val res = call("browse", JSONObject().put("continuation", continuation), requireAuth = false) ?: return Feed(emptyList())
        return TvParser.parseFeed(res)
    }

}
