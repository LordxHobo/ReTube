package com.lordxhobo.retube.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.eclipsesource.v8.V8
import com.lordxhobo.retube.data.Http
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Solves YouTube's "n" and signature challenges the way SmartTube does: yt-dlp's solver script
 * running in V8 (a real, fast JavaScript engine) instead of NewPipe's Rhino interpreter, which
 * was taking minutes on the Fire TV.
 *
 * The player script is parsed once per YouTube player version and the result is kept on disk,
 * so after the first time it's ready within a second of launch.
 */
object JsSolver {
    private const val PLAYER_URL = "https://www.youtube.com/s/player/%s/player_ias.vflset/en_US/base.js"
    private val HASH_PATTERN = Regex("player\\\\/([a-z0-9]{8})\\\\/")

    // V8 must always be used from the thread that created it.
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "retube-js").apply { isDaemon = true } }
    private lateinit var dir: File
    private lateinit var appContext: Context

    private var v8: V8? = null
    private var loadedHash: String? = null
    private var hash: String? = null
    private var hashAt = 0L

    private val nCache = ConcurrentHashMap<String, String>()
    private val sigCache = ConcurrentHashMap<String, String>()

    /** How long the last preparation took, for the stats overlay. */
    @Volatile var lastPrepareMs = 0L
        private set

    /** True while YouTube's player is being prepared, so the player can say why it's waiting. */
    var preparing by mutableStateOf(false)
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        dir = File(context.filesDir, "player").apply { mkdirs() }
    }

    /**
     * Gets everything ready in the background, a few seconds after launch so it doesn't slow
     * down the first screen. A video played before then simply does the same work itself.
     */
    fun warmUp() {
        Executors.newSingleThreadScheduledExecutor().schedule(Runnable {
            thread.execute { runCatching { prepare() } }
        }, 4, TimeUnit.SECONDS)
    }

    /** Returns solved values for the given n and signature challenges. Blocking. */
    fun solve(n: Collection<String>, sig: Collection<String>): Pair<Map<String, String>, Map<String, String>> {
        val needN = n.filter { !nCache.containsKey(it) }.distinct()
        val needSig = sig.filter { !sigCache.containsKey(it) }.distinct()
        if (needN.isNotEmpty() || needSig.isNotEmpty()) {
            thread.submit(Callable {
                prepare()
                val rt = v8!!
                if (needN.isNotEmpty()) {
                    val out = JSONArray(rt.executeStringScript(
                        "JSON.stringify(${JSONArray(needN)}.map(function(c){return __retube.n(c)}))"))
                    needN.forEachIndexed { i, c -> nCache[c] = out.getString(i) }
                }
                if (needSig.isNotEmpty()) {
                    val out = JSONArray(rt.executeStringScript(
                        "JSON.stringify(${JSONArray(needSig)}.map(function(c){return __retube.sig(c)}))"))
                    needSig.forEachIndexed { i, c -> sigCache[c] = out.getString(i) }
                }
            }).get()
        }
        return n.associateWith { nCache[it]!! } to sig.associateWith { sigCache[it]!! }
    }

    /** Runs on the JS thread: makes sure V8 has the current player's solvers loaded. */
    private fun prepare() {
        val started = System.currentTimeMillis()
        val current = currentHash()
        if (v8 != null && loadedHash == current) return
        preparing = true
        try {
            prepareFor(current, started)
        } finally {
            preparing = false
        }
    }

    private fun prepareFor(current: String, started: Long) {

        val rt = v8 ?: V8.createV8Runtime().also { runtime ->
            runtime.executeVoidScript(asset("polyfill.js") + "\n" + asset("meriyah-6.1.4.min.js") + "\n" +
                asset("astring-1.9.0.min.js") + "\n" + asset("yt.solver.core.js"))
            v8 = runtime
        }

        val preFile = File(dir, "$current.pre.js")
        val preprocessed = if (preFile.exists()) preFile.readText() else {
            val player = Http.getText(PLAYER_URL.format(current))
            val input = JSONObject()
                .put("type", "player")
                .put("player", player)
                .put("requests", JSONArray())
                .put("output_preprocessed", true)
            val out = JSONObject(rt.executeStringScript("JSON.stringify(jsc($input))"))
            if (out.optString("type") != "result") throw IllegalStateException(out.optString("error", "Solver failed"))
            val pre = out.getString("preprocessed_player")
            dir.listFiles()?.forEach { it.delete() } // old player versions
            preFile.writeText(pre)
            pre
        }
        rt.executeVoidScript(
            "var __retube = {n: null, sig: null}; Function('_result', ${JSONObject.quote(preprocessed)})(__retube);"
        )
        loadedHash = current
        nCache.clear()
        sigCache.clear()
        lastPrepareMs = System.currentTimeMillis() - started
    }

    /** The current YouTube player version, checked at most every 30 minutes. */
    private fun currentHash(): String {
        val now = System.currentTimeMillis()
        hash?.let { if (now - hashAt < 30 * 60 * 1000L) return it }
        val fresh = runCatching {
            HASH_PATTERN.find(Http.getText("https://www.youtube.com/iframe_api"))?.groupValues?.get(1)
        }.getOrNull()
        val value = fresh
            ?: hash
            ?: dir.listFiles()?.firstOrNull { it.name.endsWith(".pre.js") }?.name?.removeSuffix(".pre.js")
            ?: throw IllegalStateException("Couldn't find YouTube's player version")
        hash = value
        hashAt = now
        return value
    }

    private fun asset(name: String) = appContext.assets.open("solver/$name").bufferedReader().use { it.readText() }
}
